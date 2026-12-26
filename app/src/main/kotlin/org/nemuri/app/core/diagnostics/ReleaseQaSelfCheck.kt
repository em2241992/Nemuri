package org.nemuri.app.core.diagnostics

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import org.koitharu.kotatsu.core.db.DatabaseHealthSnapshot
import org.koitharu.kotatsu.core.db.DatabaseMaintenanceManager
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.nemuri.app.BuildConfig
import java.security.MessageDigest
import java.util.Locale

enum class QaCheckStatus {
	PASS,
	WARN,
	FAIL,
}

data class QaCheckItem(
	val label: String,
	val status: QaCheckStatus,
	val detail: String,
)

data class ReleaseQaReport(
	val items: List<QaCheckItem>,
	val checkedAtMs: Long = System.currentTimeMillis(),
) {
	val passCount: Int get() = items.count { it.status == QaCheckStatus.PASS }
	val warnCount: Int get() = items.count { it.status == QaCheckStatus.WARN }
	val failCount: Int get() = items.count { it.status == QaCheckStatus.FAIL }

	fun toCopyableText(): String = buildString {
		appendLine("Nemuri Pre-Release QA Report")
		appendLine("Version: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) • ${BuildConfig.FLAVOR}/${BuildConfig.BUILD_TYPE}")
		appendLine("Summary: $passCount pass, $warnCount warn, $failCount fail")
		appendLine()
		items.forEach { item ->
			appendLine("[${item.status.name}] ${item.label}: ${item.detail}")
		}
	}.trimEnd()
}

object ReleaseQaSelfCheck {

	suspend fun run(
		context: Context,
		settings: AppSettings,
		maintenanceManager: DatabaseMaintenanceManager,
		brokenSourcesCount: Int,
		libraryCount: Int,
		hasLastCrashReport: Boolean,
	): ReleaseQaReport {
		val items = mutableListOf<QaCheckItem>()

		val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
		val isBetaName = BuildConfig.VERSION_NAME.contains("beta", ignoreCase = true)
		items += QaCheckItem(
			label = "Build Type & Version",
			status = if (!isDebuggable && !isBetaName) QaCheckStatus.PASS else QaCheckStatus.WARN,
			detail = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • ${BuildConfig.FLAVOR}/${BuildConfig.BUILD_TYPE}" +
				if (isDebuggable) " • debuggable" else "",
		)

		val certInfo = readSigningCertificate(context)
		items += QaCheckItem(
			label = "Signing Certificate",
			status = when {
				certInfo.sha256 == null -> QaCheckStatus.WARN
				certInfo.isDebugKey -> QaCheckStatus.WARN
				else -> QaCheckStatus.PASS
			},
			detail = when {
				certInfo.sha256 == null -> "Unavailable"
				certInfo.isDebugKey -> "Debug/default key (${certInfo.sha256.take(16)}…) — configure release keystore before v1.0"
				else -> "Release key (${certInfo.sha256.take(16)}…)"
			},
		)

		val dbSnap = maintenanceManager.inspectHealth()
		items += evaluateStorageItem(dbSnap, settings.isDbBackupBeforeCompactEnabled)

		val safetyCount = runCatching { maintenanceManager.listSafetyBackups().size }.getOrDefault(0)
		val hasScheduledBackup = settings.periodicalBackupDirectory != null && settings.isPeriodicalBackupEnabled
		items += QaCheckItem(
			label = "Backup & Safety Vault",
			status = when {
				hasScheduledBackup -> QaCheckStatus.PASS
				settings.isDbBackupBeforeCompactEnabled || safetyCount > 0 -> QaCheckStatus.WARN
				else -> QaCheckStatus.FAIL
			},
			detail = buildString {
				append(if (hasScheduledBackup) "Scheduled backup ON" else "No scheduled backup folder")
				append(" • Pre-compact backup: ${if (settings.isDbBackupBeforeCompactEnabled) "ON" else "OFF"}")
				append(" • Safety vault: $safetyCount snapshot(s)")
			},
		)

		items += QaCheckItem(
			label = "Library & Sources",
			status = if (brokenSourcesCount == 0) QaCheckStatus.PASS else QaCheckStatus.WARN,
			detail = "$libraryCount titles • $brokenSourcesCount disabled/broken source(s)",
		)

		items += QaCheckItem(
			label = "Recent Crash Log",
			status = if (!hasLastCrashReport) QaCheckStatus.PASS else QaCheckStatus.WARN,
			detail = if (!hasLastCrashReport) "No crash report recorded" else "Previous crash report present — review banner in Care tab",
		)

		items += QaCheckItem(
			label = "Smart Search & Alias Capture",
			status = if (settings.isSmartSearchAliasesEnabled && settings.isAutoCaptureAliasesOnAddEnabled) {
				QaCheckStatus.PASS
			} else {
				QaCheckStatus.WARN
			},
			detail = "Smart search: ${if (settings.isSmartSearchAliasesEnabled) "ON" else "OFF"} • Auto-capture on add: ${if (settings.isAutoCaptureAliasesOnAddEnabled) "ON" else "OFF"}",
		)

		items += QaCheckItem(
			label = "Device & Android Version",
			status = QaCheckStatus.PASS,
			detail = "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
		)

		return ReleaseQaReport(items = items)
	}

	internal fun evaluateStorageItem(
		snapshot: DatabaseHealthSnapshot,
		includeBackup: Boolean,
	): QaCheckItem {
		val required = snapshot.requiredStorageBytes(includeBackup)
		return when {
			!snapshot.isStorageMeasured -> QaCheckItem(
				label = "DB Compact Storage Headroom",
				status = QaCheckStatus.WARN,
				detail = "Free storage not measured yet",
			)
			snapshot.hasEnoughStorage(includeBackup) -> QaCheckItem(
				label = "DB Compact Storage Headroom",
				status = QaCheckStatus.PASS,
				detail = "${formatMb(snapshot.availableStorageBytes)} free vs ${formatMb(required)} required (DB ${formatMb(snapshot.totalBytes)})",
			)
			else -> QaCheckItem(
				label = "DB Compact Storage Headroom",
				status = QaCheckStatus.FAIL,
				detail = "Only ${formatMb(snapshot.availableStorageBytes)} free — needs ${formatMb(required)} for safe VACUUM",
			)
		}
	}

	private data class CertInfo(val sha256: String?, val isDebugKey: Boolean)

	@Suppress("DEPRECATION")
	private fun readSigningCertificate(context: Context): CertInfo = runCatching {
		val pm = context.packageManager
		val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
		} else {
			pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
		}
		val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()
		} else {
			pkgInfo.signatures?.firstOrNull()
		} ?: return@runCatching CertInfo(null, false)

		val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
		val hex = digest.joinToString(":") { "%02X".format(Locale.US, it) }
		val subject = runCatching {
			val certFactory = java.security.cert.CertificateFactory.getInstance("X.509")
			val cert = certFactory.generateCertificate(sig.toByteArray().inputStream()) as? java.security.cert.X509Certificate
			cert?.subjectX500Principal?.name.orEmpty()
		}.getOrDefault("")
		CertInfo(
			sha256 = hex,
			isDebugKey = subject.contains("Android Debug", ignoreCase = true) ||
				subject.contains("CN=Android Debug", ignoreCase = true),
		)
	}.getOrElse { CertInfo(null, false) }

	private fun formatMb(bytes: Long): String {
		if (bytes <= 0L) return "0 MB"
		val mb = bytes.toFloat() / (1024f * 1024f)
		return when {
			mb >= 1024f -> String.format(Locale.US, "%.1f GB", mb / 1024f)
			mb >= 10f -> "${mb.toInt()} MB"
			else -> String.format(Locale.US, "%.1f MB", mb)
		}
	}
}
