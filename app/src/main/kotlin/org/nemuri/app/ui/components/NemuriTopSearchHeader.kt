package org.nemuri.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.nemuri.app.ui.theme.NemuriTheme

/**
 * Keeps [TextFieldValue] (cursor selection & IME composing region) synchronized immediately on the
 * UI thread while ignoring delayed echoes from async `StateFlow` ViewModels so rapid typing on
 * the first character never jumps the cursor backwards.
 */
@Stable
class SyncedTextFieldController internal constructor(
	initialText: String,
	private val onTextChange: (String) -> Unit,
) {
	var fieldValue by mutableStateOf(
		TextFieldValue(text = initialText, selection = TextRange(initialText.length)),
	)
		private set

	private val pendingDispatched = ArrayDeque<String>(8)

	fun onValueChange(next: TextFieldValue) {
		val textChanged = next.text != fieldValue.text
		fieldValue = next
		if (textChanged) {
			if (pendingDispatched.size >= 32) {
				pendingDispatched.removeFirst()
			}
			pendingDispatched.addLast(next.text)
			onTextChange(next.text)
		}
	}

	fun clear() {
		if (fieldValue.text.isNotEmpty() || pendingDispatched.isNotEmpty()) {
			fieldValue = TextFieldValue("")
			if (pendingDispatched.size >= 32) {
				pendingDispatched.removeFirst()
			}
			pendingDispatched.addLast("")
			onTextChange("")
		}
	}

	internal fun syncFromExternal(externalText: String) {
		val idx = pendingDispatched.indexOf(externalText)
		if (idx >= 0) {
			repeat(idx + 1) { pendingDispatched.removeFirst() }
			return
		}
		if (externalText != fieldValue.text) {
			pendingDispatched.clear()
			fieldValue = TextFieldValue(
				text = externalText,
				selection = TextRange(externalText.length),
			)
		}
	}
}

@Composable
fun DismissKeyboardOnScroll(isScrollInProgress: () -> Boolean) {
	val keyboardController = LocalSoftwareKeyboardController.current
	val focusManager = LocalFocusManager.current
	val latestIsScrolling by rememberUpdatedState(isScrollInProgress)
	LaunchedEffect(Unit) {
		snapshotFlow { latestIsScrolling() }
			.distinctUntilChanged()
			.collect { scrolling ->
				if (scrolling) {
					keyboardController?.hide()
					focusManager.clearFocus()
				}
			}
	}
}

@Composable
fun rememberSyncedTextField(
	externalText: String,
	onTextChange: (String) -> Unit,
): SyncedTextFieldController {
	val latestOnTextChange by rememberUpdatedState(onTextChange)
	val controller = remember {
		SyncedTextFieldController(
			initialText = externalText,
			onTextChange = { latestOnTextChange(it) },
		)
	}
	LaunchedEffect(externalText) {
		controller.syncFromExternal(externalText)
	}
	return controller
}

@Composable
fun NemuriTopSearchHeader(
	query: String,
	onQueryChange: (String) -> Unit,
	placeholder: String,
	activeFilterCount: Int = 0,
	onSearchSubmit: () -> Unit = {},
	onSearchIconClick: () -> Unit = onSearchSubmit,
	queryActionIcon: ImageVector? = null,
	queryActionContentDescription: String? = null,
	onQueryActionClick: (() -> Unit)? = null,
	pillTrailingIcon: ImageVector? = null,
	pillTrailingContentDescription: String? = null,
	onPillTrailingClick: (() -> Unit)? = null,
	onTuneClick: (() -> Unit)? = null,
	onSettingsClick: () -> Unit,
	searchFocusRequester: FocusRequester? = null,
	modifier: Modifier = Modifier,
) {
	Surface(
		color = NemuriTheme.colors.background,
		modifier = modifier.fillMaxWidth(),
	) {
		val searchField = rememberSyncedTextField(query, onQueryChange)
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.statusBarsPadding()
				.padding(horizontal = 16.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			val hasActiveFilters = activeFilterCount > 0
			val searchBarShape = NemuriTheme.shape(24.dp)
			val innerButtonShape = NemuriTheme.shape(17.dp)
			Surface(
				color = NemuriTheme.colors.surfaceElevated.copy(alpha = 0.78f),
				shape = searchBarShape,
				modifier = Modifier
					.weight(1f)
					.height(44.dp)
					.border(
						width = 1.dp,
						color = when {
							hasActiveFilters -> NemuriTheme.colors.cyan
							NemuriTheme.isSharpTacticalGeometry -> NemuriTheme.colors.border
							else -> NemuriTheme.colors.border.copy(alpha = 0.45f)
						},
						shape = searchBarShape,
					),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					val keyboardController = LocalSoftwareKeyboardController.current
					Box(
						modifier = Modifier
							.size(40.dp)
							.clip(innerButtonShape)
							.clickable {
								if (searchField.fieldValue.text.isBlank() && searchFocusRequester != null) {
									runCatching { searchFocusRequester.requestFocus() }
									keyboardController?.show()
								} else {
									onSearchIconClick()
								}
							},
						contentAlignment = Alignment.Center,
					) {
						Icon(
							imageVector = Icons.Default.Search,
							contentDescription = "Search",
							tint = if (hasActiveFilters) NemuriTheme.colors.cyan else NemuriTheme.colors.textMuted,
							modifier = Modifier.size(20.dp),
						)
					}

					Box(
						modifier = Modifier
							.weight(1f)
							.padding(horizontal = 6.dp),
						contentAlignment = Alignment.CenterStart,
					) {
						if (searchField.fieldValue.text.isEmpty()) {
							Text(
								text = placeholder,
								style = MaterialTheme.typography.bodyMedium,
								color = NemuriTheme.colors.textDim,
								maxLines = 1,
								overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
							)
						}
						BasicTextField(
							value = searchField.fieldValue,
							onValueChange = searchField::onValueChange,
							singleLine = true,
							textStyle = MaterialTheme.typography.bodyMedium.copy(
								color = NemuriTheme.colors.textPrimary,
							),
							cursorBrush = SolidColor(NemuriTheme.colors.cyan),
							keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
							keyboardActions = KeyboardActions(
								onSearch = {
									keyboardController?.hide()
									onSearchSubmit()
								},
							),
							modifier = Modifier
								.fillMaxWidth()
								.let { base ->
									if (searchFocusRequester != null) base.focusRequester(searchFocusRequester) else base
								},
						)
					}

					if (searchField.fieldValue.text.isNotEmpty()) {
						Box(
							modifier = Modifier
								.size(40.dp)
								.clip(innerButtonShape)
								.clickable { searchField.clear() },
							contentAlignment = Alignment.Center,
						) {
							Icon(
								imageVector = Icons.Default.Close,
								contentDescription = "Clear search",
								tint = NemuriTheme.colors.textMuted,
								modifier = Modifier.size(18.dp),
							)
						}
					}

					if (searchField.fieldValue.text.isNotBlank() && queryActionIcon != null && onQueryActionClick != null) {
						Box(
							modifier = Modifier
								.size(40.dp)
								.clip(innerButtonShape)
								.clickable(onClick = onQueryActionClick),
							contentAlignment = Alignment.Center,
						) {
							Icon(
								imageVector = queryActionIcon,
								contentDescription = queryActionContentDescription,
								tint = MaterialTheme.colorScheme.primary,
								modifier = Modifier.size(18.dp),
							)
						}
					}

					if (pillTrailingIcon != null && onPillTrailingClick != null) {
						Box(
							modifier = Modifier
								.size(40.dp)
								.clip(innerButtonShape)
								.clickable(onClick = onPillTrailingClick),
							contentAlignment = Alignment.Center,
						) {
							Icon(
								imageVector = pillTrailingIcon,
								contentDescription = pillTrailingContentDescription,
								tint = NemuriTheme.colors.textMuted,
								modifier = Modifier.size(18.dp),
							)
						}
					}
				}
			}

			if (onTuneClick != null) {
				HeaderSquareAction(
					icon = Icons.Default.Tune,
					contentDescription = "Display & filter options",
					onClick = onTuneClick,
					badgeCount = activeFilterCount,
					tint = if (hasActiveFilters) NemuriTheme.colors.cyan else NemuriTheme.colors.textSecondary,
				)
			}

			HeaderSquareAction(
				icon = Icons.Default.Settings,
				contentDescription = "Settings",
				onClick = onSettingsClick,
			)
		}
	}
}

@Composable
fun HeaderSquareAction(
	icon: ImageVector,
	contentDescription: String,
	onClick: () -> Unit,
	showBadgeDot: Boolean = false,
	badgeCount: Int = 0,
	tint: androidx.compose.ui.graphics.Color = NemuriTheme.colors.textSecondary,
) {
	val actionShape = NemuriTheme.shape(14.dp)
	val isSharp = NemuriTheme.isSharpTacticalGeometry
	Surface(
		color = NemuriTheme.colors.surfaceElevated.copy(alpha = 0.78f),
		shape = actionShape,
		modifier = Modifier
			.size(44.dp)
			.border(
				width = 1.dp,
				color = if (isSharp) NemuriTheme.colors.border else NemuriTheme.colors.border.copy(alpha = 0.45f),
				shape = actionShape,
			)
			.clip(actionShape)
			.clickable(onClick = onClick),
	) {
		Box(contentAlignment = Alignment.Center) {
			BadgedBox(
				badge = {
					when {
						badgeCount > 0 -> {
							Badge(
								containerColor = NemuriTheme.colors.cyan,
								contentColor = NemuriTheme.colors.onCyan,
							) {
								Text(badgeCount.toString())
							}
						}
						showBadgeDot -> {
							Badge(
								containerColor = NemuriTheme.colors.cyan,
								modifier = Modifier.size(6.dp),
							)
						}
					}
				},
			) {
				Icon(
					imageVector = icon,
					contentDescription = contentDescription,
					tint = tint,
					modifier = Modifier.size(19.dp),
				)
			}
		}
	}
}
