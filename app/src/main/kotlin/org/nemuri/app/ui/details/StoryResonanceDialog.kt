package org.nemuri.app.ui.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.ai.domain.ResonanceParallel
import org.koitharu.kotatsu.ai.domain.StoryResonanceResult
import org.koitharu.kotatsu.parsers.model.Manga
import org.nemuri.app.ui.components.MangaCoverImage
import org.nemuri.app.ui.components.NemuriCenteredDialog
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Centered Pop-Up Card displaying Story Resonance % Match, 2-sentence crossover analysis,
 * and 2–3 tappable Closest Parallels in the user's library.
 */
@Composable
fun StoryResonanceDialog(
	mangaTitle: String,
	resonance: StoryResonanceResult?,
	isLoading: Boolean,
	onRefresh: () -> Unit,
	onOpenParallel: (Manga) -> Unit,
	onDismiss: () -> Unit,
) {
	val pillShape = NemuriTheme.pillShape()
	val cardShape = NemuriTheme.shape(14.dp)

	NemuriCenteredDialog(
		title = "Story Resonance & Parallels",
		subtitle = mangaTitle,
		onDismiss = onDismiss,
		footer = {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				TextButton(
					onClick = onRefresh,
					enabled = !isLoading,
				) {
					Icon(
						imageVector = Icons.Default.Refresh,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(16.dp),
					)
					Spacer(Modifier.width(5.dp))
					Text("Refresh", color = NemuriTheme.colors.cyan, fontWeight = FontWeight.SemiBold)
				}
				TextButton(onClick = onDismiss) {
					Text("Close", color = NemuriTheme.colors.textSecondary, fontWeight = FontWeight.Bold)
				}
			}
		},
	) {
		val matchPct = resonance?.matchPercent ?: 0
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Surface(
				color = NemuriTheme.colors.tealContainer,
				shape = pillShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.cyan.copy(alpha = 0.7f)),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(5.dp),
				) {
					Icon(
						imageVector = Icons.Rounded.GraphicEq,
						contentDescription = null,
						tint = NemuriTheme.colors.cyan,
						modifier = Modifier.size(14.dp),
					)
					Text(
						text = if (isLoading && resonance == null) {
							"RESONANCE • ANALYZING…"
						} else {
							"RESONANCE • $matchPct% TASTE MATCH"
						},
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.cyan,
					)
				}
			}
			resonance?.engineUsed?.takeIf { it.isNotBlank() }?.let { engine ->
				Surface(
					color = NemuriTheme.colors.surfaceElevated,
					shape = pillShape,
					border = BorderStroke(1.dp, NemuriTheme.colors.border),
				) {
					Text(
						text = engine,
						style = MaterialTheme.typography.labelSmall,
						color = NemuriTheme.colors.textMuted,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
					)
				}
			}
		}

		if (isLoading && resonance == null) {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.padding(vertical = 22.dp),
				contentAlignment = Alignment.Center,
			) {
				CircularProgressIndicator(
					color = NemuriTheme.colors.cyan,
					strokeWidth = 2.5.dp,
					modifier = Modifier.size(28.dp),
				)
			}
		} else if (resonance != null) {
			Surface(
				color = NemuriTheme.colors.card,
				shape = cardShape,
				border = BorderStroke(1.dp, NemuriTheme.colors.border),
				modifier = Modifier.fillMaxWidth(),
			) {
				Text(
					text = resonance.analysisText,
					style = MaterialTheme.typography.bodyMedium,
					color = NemuriTheme.colors.textPrimary,
					modifier = Modifier.padding(12.dp),
				)
			}

			if (resonance.parallels.isNotEmpty()) {
				Text(
					text = "CLOSEST PARALLELS IN LIBRARY",
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.Bold,
					color = NemuriTheme.colors.cyan,
					modifier = Modifier.padding(top = 6.dp),
				)
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.horizontalScroll(rememberScrollState()),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					resonance.parallels.forEach { parallel ->
						ParallelLibraryChip(
							parallel = parallel,
							onClick = { onOpenParallel(parallel.manga) },
						)
					}
				}
			}
		}
	}
}

@Composable
private fun ParallelLibraryChip(
	parallel: ResonanceParallel,
	onClick: () -> Unit,
) {
	val chipShape = NemuriTheme.shape(12.dp)
	Surface(
		color = NemuriTheme.colors.card,
		shape = chipShape,
		border = BorderStroke(1.dp, NemuriTheme.colors.border),
		modifier = Modifier
			.width(108.dp)
			.clip(chipShape)
			.clickable(onClick = onClick),
	) {
		Column(
			modifier = Modifier.padding(6.dp),
			verticalArrangement = Arrangement.spacedBy(5.dp),
		) {
			Box {
				MangaCoverImage(
					manga = parallel.manga,
					coverUrl = parallel.manga.coverUrl,
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(0.70f)
						.clip(NemuriTheme.shape(8.dp)),
				)
				Surface(
					color = NemuriTheme.colors.dock.copy(alpha = 0.90f),
					shape = NemuriTheme.pillShape(),
					modifier = Modifier
						.align(Alignment.TopEnd)
						.padding(4.dp),
				) {
					Text(
						text = "${parallel.similarityPercent}%",
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.Bold,
						color = NemuriTheme.colors.cyan,
						modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
					)
				}
			}
			Text(
				text = parallel.manga.title,
				style = MaterialTheme.typography.labelSmall,
				fontWeight = FontWeight.SemiBold,
				color = NemuriTheme.colors.textPrimary,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			val trait = parallel.sharedTraits.firstOrNull()
			if (!trait.isNullOrBlank()) {
				Text(
					text = trait,
					style = MaterialTheme.typography.labelSmall,
					color = NemuriTheme.colors.textMuted,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
	}
}
