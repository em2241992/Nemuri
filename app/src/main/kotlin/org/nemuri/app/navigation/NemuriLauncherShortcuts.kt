package org.nemuri.app.navigation

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.MainActivity
import org.nemuri.app.R
import java.io.File

/**
 * Publishes up to 3 dynamic Android launcher shortcuts for recently read series,
 * pausing/clearing shortcuts immediately whenever Incognito Mode is active.
 */
object NemuriLauncherShortcuts {

	const val ACTION_OPEN_SHORTCUT = "org.nemuri.app.action.OPEN_SHORTCUT"
	const val EXTRA_MANGA_ID = "org.nemuri.app.extra.SHORTCUT_MANGA_ID"
	const val EXTRA_SOURCE_NAME = "org.nemuri.app.extra.SHORTCUT_SOURCE_NAME"
	private const val MAX_DYNAMIC_SHORTCUTS = 3
	private const val SHORTCUT_ICON_PX = 108

	suspend fun syncRecentReadShortcuts(
		context: Context,
		recentReads: List<Manga>,
		isIncognito: Boolean,
		resolveCoverFile: (Manga) -> File? = { null },
	) = withContext(Dispatchers.IO) {
		runCatching {
			if (isIncognito) {
				ShortcutManagerCompat.removeAllDynamicShortcuts(context)
				return@runCatching
			}
			val distinctManga = recentReads
				.distinctBy { it.id }
				.take(MAX_DYNAMIC_SHORTCUTS)
			val shortcuts = distinctManga.mapIndexed { rank, manga ->
				val title = manga.title.trim().ifBlank { "Resume Reading" }
				val intent = Intent(context, MainActivity::class.java).apply {
					action = ACTION_OPEN_SHORTCUT
					putExtra(EXTRA_MANGA_ID, manga.id)
					putExtra(EXTRA_SOURCE_NAME, manga.source.name)
					addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
				}
				val icon = loadCoverShortcutIcon(manga, resolveCoverFile)
					?: IconCompat.createWithResource(context, R.mipmap.ic_launcher)
				ShortcutInfoCompat.Builder(context, "recent_manga_${manga.id}")
					.setShortLabel(title.take(24))
					.setLongLabel(title.take(64))
					.setIcon(icon)
					.setRank(rank)
					.setIntent(intent)
					.build()
			}
			ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
		}
	}

	private fun loadCoverShortcutIcon(
		manga: Manga,
		resolveCoverFile: (Manga) -> File?,
	): IconCompat? = runCatching {
		val localFile = resolveCoverFile(manga)?.takeIf { it.isFile && it.length() > 0L }
			?: manga.coverUrl
				?.takeIf { it.startsWith("file://", ignoreCase = true) }
				?.let { Uri.parse(it).path?.let(::File) }
				?.takeIf { it.isFile && it.length() > 0L }
			?: return null

		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		BitmapFactory.decodeFile(localFile.absolutePath, bounds)
		if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

		var sample = 1
		val minDim = minOf(bounds.outWidth, bounds.outHeight)
		while (minDim / (sample * 2) >= SHORTCUT_ICON_PX) {
			sample *= 2
		}
		val decoded = BitmapFactory.decodeFile(
			localFile.absolutePath,
			BitmapFactory.Options().apply {
				inSampleSize = sample
				inPreferredConfig = Bitmap.Config.ARGB_8888
			},
		) ?: return null

		val size = minOf(decoded.width, decoded.height)
		val x = ((decoded.width - size) / 2).coerceAtLeast(0)
		val y = ((decoded.height - size) / 3).coerceAtLeast(0).coerceAtMost((decoded.height - size).coerceAtLeast(0))
		val cropped = if (decoded.width != size || decoded.height != size) {
			Bitmap.createBitmap(decoded, x, y, size, size).also { decoded.recycle() }
		} else {
			decoded
		}
		val scaled = if (cropped.width != SHORTCUT_ICON_PX) {
			Bitmap.createScaledBitmap(cropped, SHORTCUT_ICON_PX, SHORTCUT_ICON_PX, true).also {
				if (it !== cropped) cropped.recycle()
			}
		} else {
			cropped
		}
		IconCompat.createWithAdaptiveBitmap(scaled)
	}.getOrNull()
}
