package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector

private var _autoStories: ImageVector? = null

val Icons.Rounded.AutoStories: ImageVector
	get() {
		_autoStories?.let { return it }
		_autoStories = materialIcon(name = "Rounded.AutoStories") {
			materialPath {
				moveTo(18.15f, 1.35f)
				lineToRelative(-4.0f, 4.0f)
				curveTo(14.05f, 5.45f, 14.0f, 5.57f, 14.0f, 5.71f)
				verticalLineToRelative(8.17f)
				curveToRelative(0.0f, 0.43f, 0.51f, 0.66f, 0.83f, 0.37f)
				lineToRelative(4.0f, -3.6f)
				curveToRelative(0.11f, -0.09f, 0.17f, -0.23f, 0.17f, -0.37f)
				verticalLineTo(1.71f)
				curveTo(19.0f, 1.26f, 18.46f, 1.04f, 18.15f, 1.35f)
				close()
				moveTo(22.47f, 5.2f)
				curveTo(22.0f, 4.96f, 21.51f, 4.76f, 21.0f, 4.59f)
				verticalLineToRelative(12.03f)
				curveTo(19.86f, 16.21f, 18.69f, 16.0f, 17.5f, 16.0f)
				curveToRelative(-1.9f, 0.0f, -3.78f, 0.54f, -5.5f, 1.58f)
				verticalLineTo(5.48f)
				curveTo(10.38f, 4.55f, 8.51f, 4.0f, 6.5f, 4.0f)
				curveTo(4.71f, 4.0f, 3.02f, 4.44f, 1.53f, 5.2f)
				curveTo(1.2f, 5.36f, 1.0f, 5.71f, 1.0f, 6.08f)
				verticalLineToRelative(12.08f)
				curveToRelative(0.0f, 0.76f, 0.81f, 1.23f, 1.48f, 0.87f)
				curveTo(3.69f, 18.4f, 5.05f, 18.0f, 6.5f, 18.0f)
				curveToRelative(2.07f, 0.0f, 3.98f, 0.82f, 5.5f, 2.0f)
				curveToRelative(1.52f, -1.18f, 3.43f, -2.0f, 5.5f, -2.0f)
				curveToRelative(1.45f, 0.0f, 2.81f, 0.4f, 4.02f, 1.04f)
				curveTo(22.19f, 19.4f, 23.0f, 18.93f, 23.0f, 18.17f)
				verticalLineTo(6.08f)
				curveTo(23.0f, 5.71f, 22.8f, 5.36f, 22.47f, 5.2f)
				close()
			}
		}
		return _autoStories!!
	}

private var _bookmark: ImageVector? = null

val Icons.Rounded.Bookmark: ImageVector
	get() {
		_bookmark?.let { return it }
		_bookmark = materialIcon(name = "Rounded.Bookmark") {
			materialPath {
				moveTo(17.0f, 3.0f)
				horizontalLineTo(7.0f)
				curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
				verticalLineToRelative(16.0f)
				lineToRelative(7.0f, -3.0f)
				lineToRelative(7.0f, 3.0f)
				verticalLineTo(5.0f)
				curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
				close()
			}
		}
		return _bookmark!!
	}

private var _folder: ImageVector? = null

val Icons.Rounded.Folder: ImageVector
	get() {
		_folder?.let { return it }
		_folder = materialIcon(name = "Rounded.Folder") {
			materialPath {
				moveTo(10.59f, 4.59f)
				curveTo(10.21f, 4.21f, 9.7f, 4.0f, 9.17f, 4.0f)
				horizontalLineTo(4.0f)
				curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
				lineTo(2.0f, 18.0f)
				curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
				horizontalLineToRelative(16.0f)
				curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
				verticalLineTo(8.0f)
				curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
				horizontalLineToRelative(-8.0f)
				lineToRelative(-1.41f, -1.41f)
				close()
			}
		}
		return _folder!!
	}

private var _graphicEq: ImageVector? = null

val Icons.Rounded.GraphicEq: ImageVector
	get() {
		_graphicEq?.let { return it }
		_graphicEq = materialIcon(name = "Rounded.GraphicEq") {
			materialPath {
				moveTo(8.0f, 18.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				lineTo(9.0f, 7.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
				verticalLineToRelative(10.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				close()
				moveTo(12.0f, 22.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				lineTo(13.0f, 3.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
				verticalLineToRelative(18.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				close()
				moveTo(4.0f, 14.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				verticalLineToRelative(-2.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
				verticalLineToRelative(2.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				close()
				moveTo(16.0f, 18.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				lineTo(17.0f, 7.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
				verticalLineToRelative(10.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				close()
				moveTo(19.0f, 11.0f)
				verticalLineToRelative(2.0f)
				curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
				reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
				verticalLineToRelative(-2.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
				close()
			}
		}
		return _graphicEq!!
	}

private var _public: ImageVector? = null

val Icons.Rounded.Public: ImageVector
	get() {
		_public?.let { return it }
		_public = materialIcon(name = "Rounded.Public") {
			materialPath {
				moveTo(12.0f, 2.0f)
				curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
				reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
				reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
				reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
				close()
				moveTo(11.0f, 19.93f)
				curveToRelative(-3.95f, -0.49f, -7.0f, -3.85f, -7.0f, -7.93f)
				curveToRelative(0.0f, -0.62f, 0.08f, -1.21f, 0.21f, -1.79f)
				lineTo(9.0f, 15.0f)
				verticalLineToRelative(1.0f)
				curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
				verticalLineToRelative(1.93f)
				close()
				moveTo(17.9f, 17.39f)
				curveToRelative(-0.26f, -0.81f, -1.0f, -1.39f, -1.9f, -1.39f)
				horizontalLineToRelative(-1.0f)
				verticalLineToRelative(-3.0f)
				curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
				lineTo(8.0f, 12.0f)
				verticalLineToRelative(-2.0f)
				horizontalLineToRelative(2.0f)
				curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
				lineTo(11.0f, 7.0f)
				horizontalLineToRelative(2.0f)
				curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
				verticalLineToRelative(-0.41f)
				curveToRelative(2.93f, 1.19f, 5.0f, 4.06f, 5.0f, 7.41f)
				curveToRelative(0.0f, 2.08f, -0.8f, 3.97f, -2.1f, 5.39f)
				close()
			}
		}
		return _public!!
	}

private var _visibilityOff: ImageVector? = null

val Icons.Rounded.VisibilityOff: ImageVector
	get() {
		_visibilityOff?.let { return it }
		_visibilityOff = materialIcon(name = "Rounded.VisibilityOff") {
			materialPath {
				moveTo(12.0f, 6.5f)
				curveToRelative(2.76f, 0.0f, 5.0f, 2.24f, 5.0f, 5.0f)
				curveToRelative(0.0f, 0.51f, -0.1f, 1.0f, -0.24f, 1.46f)
				lineToRelative(3.06f, 3.06f)
				curveToRelative(1.39f, -1.23f, 2.49f, -2.77f, 3.18f, -4.53f)
				curveTo(21.27f, 7.11f, 17.0f, 4.0f, 12.0f, 4.0f)
				curveToRelative(-1.27f, 0.0f, -2.49f, 0.2f, -3.64f, 0.57f)
				lineToRelative(2.17f, 2.17f)
				curveToRelative(0.47f, -0.14f, 0.96f, -0.24f, 1.47f, -0.24f)
				close()
				moveTo(2.71f, 3.16f)
				curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
				lineToRelative(1.97f, 1.97f)
				curveTo(3.06f, 7.83f, 1.77f, 9.53f, 1.0f, 11.5f)
				curveTo(2.73f, 15.89f, 7.0f, 19.0f, 12.0f, 19.0f)
				curveToRelative(1.52f, 0.0f, 2.97f, -0.3f, 4.31f, -0.82f)
				lineToRelative(2.72f, 2.72f)
				curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
				curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0.0f, -1.41f)
				lineTo(4.13f, 3.16f)
				curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.42f, 0.0f)
				close()
				moveTo(12.0f, 16.5f)
				curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
				curveToRelative(0.0f, -0.77f, 0.18f, -1.5f, 0.49f, -2.14f)
				lineToRelative(1.57f, 1.57f)
				curveToRelative(-0.03f, 0.18f, -0.06f, 0.37f, -0.06f, 0.57f)
				curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
				curveToRelative(0.2f, 0.0f, 0.38f, -0.03f, 0.57f, -0.07f)
				lineTo(14.14f, 16.0f)
				curveToRelative(-0.65f, 0.32f, -1.37f, 0.5f, -2.14f, 0.5f)
				close()
				moveTo(14.97f, 11.17f)
				curveToRelative(-0.15f, -1.4f, -1.25f, -2.49f, -2.64f, -2.64f)
				lineToRelative(2.64f, 2.64f)
				close()
			}
		}
		return _visibilityOff!!
	}
