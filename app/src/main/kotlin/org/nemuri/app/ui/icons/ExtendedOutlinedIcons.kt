package androidx.compose.material.icons.outlined

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector

private var _autoAwesome: ImageVector? = null

val Icons.Outlined.AutoAwesome: ImageVector
	get() {
		_autoAwesome?.let { return it }
		_autoAwesome = materialIcon(name = "Outlined.AutoAwesome") {
			materialPath {
				moveTo(19.0f, 9.0f)
				lineToRelative(1.25f, -2.75f)
				lineToRelative(2.75f, -1.25f)
				lineToRelative(-2.75f, -1.25f)
				lineToRelative(-1.25f, -2.75f)
				lineToRelative(-1.25f, 2.75f)
				lineToRelative(-2.75f, 1.25f)
				lineToRelative(2.75f, 1.25f)
				close()
			}
			materialPath {
				moveTo(19.0f, 15.0f)
				lineToRelative(-1.25f, 2.75f)
				lineToRelative(-2.75f, 1.25f)
				lineToRelative(2.75f, 1.25f)
				lineToRelative(1.25f, 2.75f)
				lineToRelative(1.25f, -2.75f)
				lineToRelative(2.75f, -1.25f)
				lineToRelative(-2.75f, -1.25f)
				close()
			}
			materialPath {
				moveTo(11.5f, 9.5f)
				lineTo(9.0f, 4.0f)
				lineTo(6.5f, 9.5f)
				lineTo(1.0f, 12.0f)
				lineToRelative(5.5f, 2.5f)
				lineTo(9.0f, 20.0f)
				lineToRelative(2.5f, -5.5f)
				lineTo(17.0f, 12.0f)
				lineTo(11.5f, 9.5f)
				close()
				moveTo(9.99f, 12.99f)
				lineTo(9.0f, 15.17f)
				lineToRelative(-0.99f, -2.18f)
				lineTo(5.83f, 12.0f)
				lineToRelative(2.18f, -0.99f)
				lineTo(9.0f, 8.83f)
				lineToRelative(0.99f, 2.18f)
				lineTo(12.17f, 12.0f)
				lineTo(9.99f, 12.99f)
				close()
			}
		}
		return _autoAwesome!!
	}

private var _explore: ImageVector? = null

val Icons.Outlined.Explore: ImageVector
	get() {
		_explore?.let { return it }
		_explore = materialIcon(name = "Outlined.Explore") {
			materialPath {
				moveTo(12.0f, 2.0f)
				curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
				reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
				reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
				reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
				close()
				moveTo(12.0f, 20.0f)
				curveToRelative(-4.41f, 0.0f, -8.0f, -3.59f, -8.0f, -8.0f)
				reflectiveCurveToRelative(3.59f, -8.0f, 8.0f, -8.0f)
				reflectiveCurveToRelative(8.0f, 3.59f, 8.0f, 8.0f)
				reflectiveCurveToRelative(-3.59f, 8.0f, -8.0f, 8.0f)
				close()
				moveTo(6.5f, 17.5f)
				lineToRelative(7.51f, -3.49f)
				lineTo(17.5f, 6.5f)
				lineTo(9.99f, 9.99f)
				lineTo(6.5f, 17.5f)
				close()
				moveTo(12.0f, 10.9f)
				curveToRelative(0.61f, 0.0f, 1.1f, 0.49f, 1.1f, 1.1f)
				reflectiveCurveToRelative(-0.49f, 1.1f, -1.1f, 1.1f)
				reflectiveCurveToRelative(-1.1f, -0.49f, -1.1f, -1.1f)
				reflectiveCurveToRelative(0.49f, -1.1f, 1.1f, -1.1f)
				close()
			}
		}
		return _explore!!
	}

private var _history: ImageVector? = null

val Icons.Outlined.History: ImageVector
	get() {
		_history?.let { return it }
		_history = materialIcon(name = "Outlined.History") {
			materialPath {
				moveTo(13.0f, 3.0f)
				curveToRelative(-4.97f, 0.0f, -9.0f, 4.03f, -9.0f, 9.0f)
				lineTo(1.0f, 12.0f)
				lineToRelative(3.89f, 3.89f)
				lineToRelative(0.07f, 0.14f)
				lineTo(9.0f, 12.0f)
				lineTo(6.0f, 12.0f)
				curveToRelative(0.0f, -3.87f, 3.13f, -7.0f, 7.0f, -7.0f)
				reflectiveCurveToRelative(7.0f, 3.13f, 7.0f, 7.0f)
				reflectiveCurveToRelative(-3.13f, 7.0f, -7.0f, 7.0f)
				curveToRelative(-1.93f, 0.0f, -3.68f, -0.79f, -4.94f, -2.06f)
				lineToRelative(-1.42f, 1.42f)
				curveTo(8.27f, 19.99f, 10.51f, 21.0f, 13.0f, 21.0f)
				curveToRelative(4.97f, 0.0f, 9.0f, -4.03f, 9.0f, -9.0f)
				reflectiveCurveToRelative(-4.03f, -9.0f, -9.0f, -9.0f)
				close()
				moveTo(12.0f, 8.0f)
				verticalLineToRelative(5.0f)
				lineToRelative(4.25f, 2.52f)
				lineToRelative(0.77f, -1.28f)
				lineToRelative(-3.52f, -2.09f)
				lineTo(13.5f, 8.0f)
				close()
			}
		}
		return _history!!
	}

private var _localLibrary: ImageVector? = null

val Icons.Outlined.LocalLibrary: ImageVector
	get() {
		_localLibrary?.let { return it }
		_localLibrary = materialIcon(name = "Outlined.LocalLibrary") {
			materialPath {
				moveTo(12.0f, 9.0f)
				curveToRelative(2.21f, 0.0f, 4.0f, -1.79f, 4.0f, -4.0f)
				reflectiveCurveToRelative(-1.79f, -4.0f, -4.0f, -4.0f)
				reflectiveCurveToRelative(-4.0f, 1.79f, -4.0f, 4.0f)
				reflectiveCurveToRelative(1.79f, 4.0f, 4.0f, 4.0f)
				close()
				moveTo(12.0f, 3.0f)
				curveToRelative(1.1f, 0.0f, 2.0f, 0.9f, 2.0f, 2.0f)
				reflectiveCurveToRelative(-0.9f, 2.0f, -2.0f, 2.0f)
				reflectiveCurveToRelative(-2.0f, -0.9f, -2.0f, -2.0f)
				reflectiveCurveToRelative(0.9f, -2.0f, 2.0f, -2.0f)
				close()
				moveTo(12.0f, 11.55f)
				curveTo(9.64f, 9.35f, 6.48f, 8.0f, 3.0f, 8.0f)
				verticalLineToRelative(11.0f)
				curveToRelative(3.48f, 0.0f, 6.64f, 1.35f, 9.0f, 3.55f)
				curveToRelative(2.36f, -2.19f, 5.52f, -3.55f, 9.0f, -3.55f)
				lineTo(21.0f, 8.0f)
				curveToRelative(-3.48f, 0.0f, -6.64f, 1.35f, -9.0f, 3.55f)
				close()
				moveTo(19.0f, 17.13f)
				curveToRelative(-2.53f, 0.34f, -4.93f, 1.3f, -7.0f, 2.82f)
				curveToRelative(-2.06f, -1.52f, -4.47f, -2.49f, -7.0f, -2.83f)
				verticalLineToRelative(-6.95f)
				curveToRelative(2.1f, 0.38f, 4.05f, 1.35f, 5.64f, 2.83f)
				lineTo(12.0f, 14.28f)
				lineToRelative(1.36f, -1.27f)
				curveToRelative(1.59f, -1.48f, 3.54f, -2.45f, 5.64f, -2.83f)
				verticalLineToRelative(6.95f)
				close()
			}
		}
		return _localLibrary!!
	}

private var _memory: ImageVector? = null

val Icons.Outlined.Memory: ImageVector
	get() {
		_memory?.let { return it }
		_memory = materialIcon(name = "Outlined.Memory") {
			materialPath {
				moveTo(15.0f, 9.0f)
				lineTo(9.0f, 9.0f)
				verticalLineToRelative(6.0f)
				horizontalLineToRelative(6.0f)
				lineTo(15.0f, 9.0f)
				close()
				moveTo(13.0f, 13.0f)
				horizontalLineToRelative(-2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(2.0f)
				close()
				moveTo(21.0f, 11.0f)
				lineTo(21.0f, 9.0f)
				horizontalLineToRelative(-2.0f)
				lineTo(19.0f, 7.0f)
				curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
				horizontalLineToRelative(-2.0f)
				lineTo(15.0f, 3.0f)
				horizontalLineToRelative(-2.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(-2.0f)
				lineTo(11.0f, 3.0f)
				lineTo(9.0f, 3.0f)
				verticalLineToRelative(2.0f)
				lineTo(7.0f, 5.0f)
				curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
				verticalLineToRelative(2.0f)
				lineTo(3.0f, 9.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(2.0f)
				lineTo(3.0f, 13.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(2.0f)
				curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(-2.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				close()
				moveTo(17.0f, 17.0f)
				lineTo(7.0f, 17.0f)
				lineTo(7.0f, 7.0f)
				horizontalLineToRelative(10.0f)
				verticalLineToRelative(10.0f)
				close()
			}
		}
		return _memory!!
	}

private var _pushPin: ImageVector? = null

val Icons.Outlined.PushPin: ImageVector
	get() {
		_pushPin?.let { return it }
		_pushPin = materialIcon(name = "Outlined.PushPin") {
			materialPath {
				moveTo(14.0f, 4.0f)
				verticalLineToRelative(5.0f)
				curveToRelative(0.0f, 1.12f, 0.37f, 2.16f, 1.0f, 3.0f)
				horizontalLineTo(9.0f)
				curveToRelative(0.65f, -0.86f, 1.0f, -1.9f, 1.0f, -3.0f)
				verticalLineTo(4.0f)
				horizontalLineTo(14.0f)
				moveTo(17.0f, 2.0f)
				horizontalLineTo(7.0f)
				curveTo(6.45f, 2.0f, 6.0f, 2.45f, 6.0f, 3.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				curveToRelative(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
				lineToRelative(1.0f, 0.0f)
				verticalLineToRelative(5.0f)
				curveToRelative(0.0f, 1.66f, -1.34f, 3.0f, -3.0f, 3.0f)
				verticalLineToRelative(2.0f)
				horizontalLineToRelative(5.97f)
				verticalLineToRelative(7.0f)
				lineToRelative(1.0f, 1.0f)
				lineToRelative(1.0f, -1.0f)
				verticalLineToRelative(-7.0f)
				horizontalLineTo(19.0f)
				verticalLineToRelative(-2.0f)
				curveToRelative(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
				curveToRelative(-1.66f, 0.0f, -3.0f, -1.34f, -3.0f, -3.0f)
				verticalLineTo(4.0f)
				lineToRelative(1.0f, 0.0f)
				curveToRelative(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				curveTo(18.0f, 2.45f, 17.55f, 2.0f, 17.0f, 2.0f)
				lineTo(17.0f, 2.0f)
				close()
			}
		}
		return _pushPin!!
	}

private var _radioButtonUnchecked: ImageVector? = null

val Icons.Outlined.RadioButtonUnchecked: ImageVector
	get() {
		_radioButtonUnchecked?.let { return it }
		_radioButtonUnchecked = materialIcon(name = "Outlined.RadioButtonUnchecked") {
			materialPath {
				moveTo(12.0f, 2.0f)
				curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
				reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
				reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
				reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
				close()
				moveTo(12.0f, 20.0f)
				curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
				reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
				reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
				reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
				close()
			}
		}
		return _radioButtonUnchecked!!
	}

private var _rssFeed: ImageVector? = null

val Icons.Outlined.RssFeed: ImageVector
	get() {
		_rssFeed?.let { return it }
		_rssFeed = materialIcon(name = "Outlined.RssFeed") {
			materialPath {
				moveTo(6.18f, 17.82f)
				moveToRelative(-2.18f, 0.0f)
				arcToRelative(2.18f, 2.18f, 0.0f, true, true, 4.36f, 0.0f)
				arcToRelative(2.18f, 2.18f, 0.0f, true, true, -4.36f, 0.0f)
			}
			materialPath {
				moveTo(4.0f, 4.44f)
				verticalLineToRelative(2.83f)
				curveToRelative(7.03f, 0.0f, 12.73f, 5.7f, 12.73f, 12.73f)
				horizontalLineToRelative(2.83f)
				curveToRelative(0.0f, -8.59f, -6.97f, -15.56f, -15.56f, -15.56f)
				close()
				moveTo(4.0f, 10.1f)
				verticalLineToRelative(2.83f)
				curveToRelative(3.9f, 0.0f, 7.07f, 3.17f, 7.07f, 7.07f)
				horizontalLineToRelative(2.83f)
				curveToRelative(0.0f, -5.47f, -4.43f, -9.9f, -9.9f, -9.9f)
				close()
			}
		}
		return _rssFeed!!
	}
