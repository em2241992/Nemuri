package org.nemuri.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nemuri.app.ui.theme.NemuriTheme
import org.nemuri.app.ui.theme.nemuriEffectsSpring

@Immutable
data class NemuriSegmentedTabItem(
	val label: String,
	val icon: ImageVector,
	val selectedIcon: ImageVector = icon,
	val badgeCount: Int = 0,
)

/**
 * Unified 42.dp single-track segmented bar used across Feed, Explore, and Enhance Hub.
 * Distributes all tabs evenly edge-to-edge when they fit, falls back to proportional full-width
 * distribution when slightly tight, and only enables horizontal scrolling on true overflow.
 * Respects YoRHa v1 (all rounded) vs YoRHa v2 (all 0dp square) via [NemuriTheme.shapes].
 */
@Composable
fun NemuriSegmentedTabBar(
	items: List<NemuriSegmentedTabItem>,
	selectedIndex: Int,
	onSelect: (Int) -> Unit,
	modifier: Modifier = Modifier,
	scrollable: Boolean = true,
) {
	if (items.isEmpty()) return
	val containerShape = NemuriTheme.shapes.pillOrSquare
	val itemShape = NemuriTheme.shapes.pillOrSquare
	val isCompact = items.size >= 5
	Surface(
		color = NemuriTheme.colors.card.copy(alpha = 0.72f),
		shape = containerShape,
		modifier = modifier
			.fillMaxWidth()
			.height(42.dp)
			.border(1.dp, NemuriTheme.colors.border.copy(alpha = 0.7f), containerShape),
	) {
		BoxWithConstraints(
			modifier = Modifier
				.fillMaxSize()
				.padding(3.dp),
		) {
			val viewportWidthPx = constraints.maxWidth.coerceAtLeast(1)
			val heightPx = constraints.maxHeight.coerceAtLeast(1)
			val scrollState = rememberScrollState()
			LaunchedEffect(selectedIndex, items.size, scrollState.maxValue) {
				if (scrollState.maxValue > 0 && items.size > 1) {
					val targetPx = (selectedIndex.toFloat() / (items.size - 1).toFloat() * scrollState.maxValue).toInt()
					scrollState.animateScrollTo(targetPx)
				}
			}

			Layout(
				modifier = Modifier
					.fillMaxHeight()
					.horizontalScroll(scrollState, enabled = scrollable && scrollState.maxValue > 0),
				content = {
					items.forEachIndexed { index, item ->
						val selected = index == selectedIndex
						val bg by animateColorAsState(
							targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
							animationSpec = nemuriEffectsSpring(),
							label = "segmented_tab_bg_$index",
						)
						val fg by animateColorAsState(
							targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else NemuriTheme.colors.textMuted,
							animationSpec = nemuriEffectsSpring(),
							label = "segmented_tab_fg_$index",
						)
						Box(
							modifier = Modifier
								.fillMaxHeight()
								.clip(itemShape)
								.background(bg)
								.clickable { onSelect(index) }
								.padding(horizontal = if (isCompact) 3.dp else 4.dp),
							contentAlignment = Alignment.Center,
						) {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(if (isCompact) 3.dp else 4.dp),
							) {
								Icon(
									imageVector = if (selected) item.selectedIcon else item.icon,
									contentDescription = null,
									tint = fg,
									modifier = Modifier.size(if (isCompact) 14.dp else 15.dp),
								)
								Text(
									text = item.label,
									style = MaterialTheme.typography.labelMedium,
									fontSize = if (isCompact) 11.sp else 11.5.sp,
									fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
									color = fg,
									maxLines = 1,
									softWrap = false,
									overflow = TextOverflow.Ellipsis,
								)
								if (item.badgeCount > 0) {
									Box(
										modifier = Modifier
											.clip(NemuriTheme.shapes.pillOrSquare)
											.background(
												if (selected) {
													MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
												} else {
													MaterialTheme.colorScheme.primary
												},
											)
											.padding(horizontal = 4.dp, vertical = 1.dp),
										contentAlignment = Alignment.Center,
									) {
										Text(
											text = if (item.badgeCount > 99) "99+" else item.badgeCount.toString(),
											style = MaterialTheme.typography.labelSmall,
											fontSize = 9.sp,
											fontWeight = FontWeight.Bold,
											color = MaterialTheme.colorScheme.onPrimary,
											maxLines = 1,
										)
									}
								}
							}
						}
					}
				},
			) { measurables, _ ->
				val n = measurables.size
				val gapPx = 2.dp.roundToPx()
				val totalGaps = gapPx * (n - 1).coerceAtLeast(0)
				val usableWidth = (viewportWidthPx - totalGaps).coerceAtLeast(1)
				val naturalWidths = measurables.map { it.maxIntrinsicWidth(heightPx) }
				val maxNatural = naturalWidths.maxOrNull() ?: 0
				val totalNatural = naturalWidths.sum()

				val slotWidths = when {
					maxNatural * n <= usableWidth || !scrollable -> {
						val base = usableWidth / n
						val rem = usableWidth % n
						List(n) { i -> base + if (i < rem) 1 else 0 }
					}
					totalNatural <= usableWidth -> {
						val slack = usableWidth - totalNatural
						val extraBase = slack / n
						val extraRem = slack % n
						List(n) { i -> naturalWidths[i] + extraBase + if (i < extraRem) 1 else 0 }
					}
					else -> {
						val padPx = 8.dp.roundToPx()
						List(n) { i -> naturalWidths[i] + padPx }
					}
				}

				val placeables = measurables.mapIndexed { i, measurable ->
					measurable.measure(Constraints.fixed(width = slotWidths[i].coerceAtLeast(1), height = heightPx))
				}
				val totalLayoutWidth = (slotWidths.sum() + totalGaps).coerceAtLeast(viewportWidthPx)
				layout(totalLayoutWidth, heightPx) {
					var x = 0
					placeables.forEach { placeable ->
						placeable.placeRelative(x = x, y = 0)
						x += placeable.width + gapPx
					}
				}
			}
		}
	}
}
