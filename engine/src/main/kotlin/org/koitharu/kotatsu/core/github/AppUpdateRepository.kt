package org.koitharu.kotatsu.core.github

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.ext.asArrayList
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.json.mapJSONNotNull
import org.koitharu.kotatsu.parsers.util.parseJsonArray
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

private const val CONTENT_TYPE_APK = "application/vnd.android.package-archive"
private val AUTO_CHECK_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(15)

@Singleton
class AppUpdateRepository @Inject constructor(
	@BaseHttpClient private val okHttpProvider: Provider<OkHttpClient>,
	@ApplicationContext private val context: Context,
	private val settings: AppSettings,
) {

	private val availableUpdate = MutableStateFlow<AppVersion?>(null)
	private val updatePromptVersion = MutableStateFlow<AppVersion?>(null)
	private val downloadProgress = MutableStateFlow<Float?>(null)
	private val downloadedBytes = MutableStateFlow(0L)
	private val isDownloading = MutableStateFlow(false)
	private val pendingInstall = MutableStateFlow<Pair<AppVersion, File>?>(null)
	private val activeDownloadCall = AtomicReference<Call?>(null)
	private val wasUserCancelled = AtomicBoolean(false)
	private val fetchMutex = Mutex()

	@Volatile
	private var promptedVersionIdInSession: Long = 0L

	private val configuredRepo: String = context.getString(R.string.github_updates_repo).trim()
	private val releasesUrl = buildString {
		append("https://api.github.com/repos/")
		append(configuredRepo)
		append("/releases?page=1&per_page=10")
	}
	private val currentVersionName = runCatching {
		context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
	}.getOrDefault("")

	val isUpdateAvailable: Boolean
		get() = availableUpdate.value != null

	fun observeAvailableUpdate() = availableUpdate.asStateFlow()

	fun observeUpdatePromptVersion() = updatePromptVersion.asStateFlow()

	fun observeDownloadProgress() = downloadProgress.asStateFlow()

	fun observeDownloadedBytes() = downloadedBytes.asStateFlow()

	fun observeIsDownloading() = isDownloading.asStateFlow()

	fun observePendingInstall() = pendingInstall.asStateFlow()

	fun openUpdatePrompt(version: AppVersion) {
		promptedVersionIdInSession = version.id
		updatePromptVersion.value = version
	}

	fun snoozeUpdatePrompt() {
		updatePromptVersion.value = null
	}

	fun consumePendingInstall() {
		pendingInstall.value = null
	}

	fun cancelDownload() {
		wasUserCancelled.set(true)
		activeDownloadCall.getAndSet(null)?.cancel()
	}

	fun dismissUpdate(versionId: Long) {
		settings.dismissedUpdateId = versionId
		if (availableUpdate.value?.id == versionId) {
			availableUpdate.value = null
		}
		if (updatePromptVersion.value?.id == versionId) {
			updatePromptVersion.value = null
		}
	}

	fun isApkCachedAndValid(version: AppVersion): Boolean {
		val apkFile = File(File(context.cacheDir, "updates"), "nemuri-${version.id}.apk")
		if (!apkFile.isFile || apkFile.length() <= 0L) return false
		if (version.apkSize > 0L && apkFile.length() != version.apkSize) return false
		return isValidUpdateApk(apkFile)
	}

	@Suppress("DEPRECATION")
	private fun isValidUpdateApk(apkFile: File): Boolean = runCatching {
		val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			context.packageManager.getPackageArchiveInfo(
				apkFile.absolutePath,
				PackageManager.PackageInfoFlags.of(0L),
			)
		} else {
			context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
		}
		pkgInfo?.packageName == context.packageName
	}.getOrDefault(false)

	suspend fun getAvailableVersions(): List<AppVersion> {
		if (!isUpdateSupported()) {
			return emptyList()
		}
		val request = Request.Builder()
			.get()
			.header("Accept", "application/vnd.github+json")
			.url(releasesUrl)
		val response = okHttpProvider.get().newCall(request.build()).await()
		val jsonArray = response.use { resp ->
			if (!resp.isSuccessful) {
				error("GitHub API returned HTTP ${resp.code}")
			}
			resp.parseJsonArray()
		}
		return jsonArray.mapJSONNotNull { json ->
			if (json.optBoolean("draft", false)) return@mapJSONNotNull null
			val asset = selectBestApkAsset(json.optJSONArray("assets")) ?: return@mapJSONNotNull null
			val resolvedVersion = extractReleaseVersionName(
				assetName = asset.optString("name"),
				tagName = json.optString("tag_name"),
				releaseName = json.optString("name"),
			) ?: return@mapJSONNotNull null
			val uniqueId = asset.optLong("id").takeIf { it > 0L } ?: json.getLong("id")
			AppVersion(
				id = uniqueId,
				url = json.getString("html_url"),
				name = resolvedVersion,
				apkSize = asset.optLong("size", 0L),
				apkUrl = asset.getString("browser_download_url"),
				description = json.optString("body", ""),
			)
		}
	}

	suspend fun fetchUpdate(force: Boolean = false): AppVersion? =
		fetchUpdateResult(force = force).getOrNull()

	suspend fun fetchUpdateResult(force: Boolean = false): Result<AppVersion?> = withContext(Dispatchers.IO) {
		fetchMutex.withLock {
			if (!isUpdateSupported()) {
				availableUpdate.value = null
				updatePromptVersion.value = null
				return@withLock Result.success(null)
			}
			val now = System.currentTimeMillis()
			if (!force && (now - settings.lastUpdateCheckAt) < AUTO_CHECK_COOLDOWN_MS) {
				return@withLock Result.success(availableUpdate.value)
			}
			runCatchingCancellable {
				val currentVersion = VersionId(currentVersionName)
				val available = getAvailableVersions().asArrayList()
				available.sortBy { it.versionId }
				if (currentVersion.isStable) {
					available.retainAll { it.versionId.isStable }
				}
				val best = available.maxByOrNull { it.versionId }
					?.takeIf { it.versionId > currentVersion }
				if (!force && best != null && best.id == settings.dismissedUpdateId) {
					null
				} else {
					best
				}
			}.onFailure {
				it.printStackTraceDebug()
			}.onSuccess { best ->
				settings.lastUpdateCheckAt = now
				availableUpdate.value = best
				if (best != null) {
					if (force || promptedVersionIdInSession != best.id) {
						promptedVersionIdInSession = best.id
						updatePromptVersion.value = best
					}
				} else {
					updatePromptVersion.value = null
				}
			}
		}
	}

	suspend fun downloadAndInstallUpdate(version: AppVersion): Result<Unit> = withContext(Dispatchers.IO) {
		if (isDownloading.value) {
			return@withContext Result.failure(IllegalStateException("Download already in progress"))
		}
		val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
		val apkFile = File(updatesDir, "nemuri-${version.id}.apk")
		val partFile = File(updatesDir, "nemuri-${version.id}.apk.part")
		if (isApkCachedAndValid(version)) {
			pendingInstall.value = version to apkFile
			return@withContext Result.success(Unit)
		}
		updatesDir.listFiles()?.forEach { file ->
			if (file.isFile && file.name != apkFile.name) {
				file.delete()
			}
		}
		isDownloading.value = true
		downloadProgress.value = 0f
		downloadedBytes.value = 0L
		wasUserCancelled.set(false)
		try {
			partFile.delete()
			val client = okHttpProvider.get().newBuilder()
				.connectTimeout(30, TimeUnit.SECONDS)
				.readTimeout(120, TimeUnit.SECONDS)
				.followRedirects(true)
				.followSslRedirects(true)
				.build()
			val req = Request.Builder().url(version.apkUrl).get().build()
			val call = client.newCall(req)
			activeDownloadCall.set(call)
			call.execute().use { resp ->
				if (!resp.isSuccessful) {
					error("HTTP ${resp.code} downloading update APK")
				}
				val body = resp.body
				val total = body.contentLength().takeIf { it > 0L } ?: version.apkSize
				var copied = 0L
				var lastEmit = 0L
				val buf = ByteArray(64 * 1024)
				body.byteStream().use { input ->
					FileOutputStream(partFile).use { out ->
						while (true) {
							val n = input.read(buf)
							if (n < 0) break
							out.write(buf, 0, n)
							copied += n
							val now = System.currentTimeMillis()
							if (now - lastEmit >= 120L) {
								lastEmit = now
								downloadedBytes.value = copied
								downloadProgress.value = if (total > 0L) {
									(copied.toFloat() / total.toFloat()).coerceIn(0f, 1f)
								} else {
									null
								}
							}
						}
						out.flush()
					}
				}
				downloadedBytes.value = copied
			}
			if (apkFile.exists()) apkFile.delete()
			if (!partFile.renameTo(apkFile)) {
				partFile.copyTo(apkFile, overwrite = true)
				partFile.delete()
			}
			if (!isValidUpdateApk(apkFile)) {
				apkFile.delete()
				error("Downloaded APK does not match installed Nemuri build (${context.packageName})")
			}
			downloadProgress.value = 1f
			pendingInstall.value = version to apkFile
			Result.success(Unit)
		} catch (e: CancellationException) {
			partFile.delete()
			throw e
		} catch (t: Throwable) {
			partFile.delete()
			if (wasUserCancelled.get()) {
				throw CancellationException("Update download canceled")
			}
			Result.failure(t)
		} finally {
			wasUserCancelled.set(false)
			activeDownloadCall.set(null)
			isDownloading.value = false
			downloadProgress.value = null
			downloadedBytes.value = 0L
		}
	}

	/**
	 * Strictly guarded so F-Droid builds never phone home to GitHub and upstream Kotatsu/DropSauce
	 * repositories can never be queried over a Nemuri installation.
	 */
	fun isUpdateSupported(): Boolean {
		if (BuildConfig.FLAVOR == "fdroid") {
			return false
		}
		if (configuredRepo.isBlank() || '/' !in configuredRepo) {
			return false
		}
		val lower = configuredRepo.lowercase()
		if ("kotatsu" in lower || "dropsauce" in lower || "haziffe" in lower) {
			return false
		}
		return true
	}

	private fun selectBestApkAsset(assets: JSONArray?): JSONObject? {
		if (assets == null || assets.length() == 0) return null
		val apkObjects = ArrayList<JSONObject>(assets.length())
		val apkNames = ArrayList<String>(assets.length())
		for (i in 0 until assets.length()) {
			val jo = assets.optJSONObject(i) ?: continue
			val name = jo.optString("name")
			val contentType = jo.optString("content_type")
			val isApk = contentType == CONTENT_TYPE_APK || name.lowercase().endsWith(".apk")
			if (!isApk || name.isBlank()) continue
			apkObjects.add(jo)
			apkNames.add(name)
		}
		if (apkObjects.isEmpty()) return null
		val isPreviewInstall = context.packageName.endsWith(".preview") || BuildConfig.BUILD_TYPE == "preview"
		val isDebugInstall = !isPreviewInstall && (context.packageName.endsWith(".debug") || BuildConfig.DEBUG)
		val chosenName = pickBestApkAssetName(
			assetNames = apkNames,
			supportedAbis = Build.SUPPORTED_ABIS.toList(),
			isDebugInstall = isDebugInstall,
			isPreviewInstall = isPreviewInstall,
		) ?: return null
		return apkObjects.firstOrNull { it.optString("name") == chosenName }
	}

	companion object {
		private val SEMVER_TOKEN_REGEX = Regex(
			"""(?i)(?:^|[-_\s])v?(\d+\.\d+(?:\.\d+)?(?:-(?:alpha|beta|rc|preview|dev|a|b)\d*)?)(?=$|[-_.\s])""",
		)

		internal fun extractReleaseVersionName(
			assetName: String?,
			tagName: String?,
			releaseName: String?,
		): String? {
			val candidates = listOf(
				assetName?.removeSuffix(".apk")?.removeSuffix(".APK"),
				tagName,
				releaseName,
			)
			for (raw in candidates) {
				val trimmed = raw?.trim().orEmpty()
				if (trimmed.isEmpty()) continue
				val match = SEMVER_TOKEN_REGEX.find(trimmed) ?: continue
				return match.groupValues[1]
			}
			return null
		}

		internal fun pickBestApkAssetName(
			assetNames: List<String>,
			supportedAbis: List<String>,
			isDebugInstall: Boolean,
			isPreviewInstall: Boolean = false,
		): String? {
			val candidates = assetNames.filter { raw ->
				val lower = raw.lowercase()
				lower.endsWith(".apk") && "fdroid" !in lower
			}
			if (candidates.isEmpty()) return null

			val buildMatched = when {
				isPreviewInstall -> {
					candidates.filter { "-preview" in it.lowercase() || "preview.apk" in it.lowercase() }
						.ifEmpty { return null }
				}
				isDebugInstall -> {
					candidates.filter { "-debug" in it.lowercase() || "debug.apk" in it.lowercase() }
						.ifEmpty { return null }
				}
				else -> {
					// Never feed a debug or preview APK to a release installation (different applicationId/signing).
					val nonDebugOrPreview = candidates.filterNot { name ->
						val lower = name.lowercase()
						"-debug" in lower || "debug.apk" in lower || "-preview" in lower || "preview.apk" in lower
					}
					if (nonDebugOrPreview.isEmpty()) return null
					nonDebugOrPreview.filter { "-release" in it.lowercase() }.ifEmpty { nonDebugOrPreview }
				}
			}.sortedWith(
				compareByDescending<String> { name ->
					extractReleaseVersionName(name, null, null)?.let(::VersionId) ?: VersionId(0, 0, 0, "z", 0)
				},
			)

			val abisLower = supportedAbis.map { it.lowercase() }
			for (abi in abisLower) {
				buildMatched.firstOrNull { name ->
					val lower = name.lowercase()
					"github" in lower && abi in lower
				}?.let { return it }
			}
			for (abi in abisLower) {
				buildMatched.firstOrNull { abi in it.lowercase() }?.let { return it }
			}
			return buildMatched.firstOrNull { name ->
				val lower = name.lowercase()
				"github" in lower && ("universal" in lower || !hasSpecificAbiToken(lower))
			} ?: buildMatched.firstOrNull { name ->
				val lower = name.lowercase()
				"universal" in lower || !hasSpecificAbiToken(lower)
			}
		}

		private fun hasSpecificAbiToken(name: String): Boolean =
			"arm64-v8a" in name || "armeabi-v7a" in name || "x86_64" in name || "x86" in name
	}
}
