package nl.frankkie.commodorephonelabs

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object MainIcons {

    val Browser: ImageVector by lazy {
        icon("MainBrowser") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Outer globe circle
                moveTo(21f, 12f)
                arcTo(
                    horizontalEllipseRadius = 9f,
                    verticalEllipseRadius = 9f,
                    theta = 0f,
                    isMoreThanHalf = false,
                    isPositiveArc = true,
                    x1 = 3f,
                    y1 = 12f
                )
                arcTo(
                    horizontalEllipseRadius = 9f,
                    verticalEllipseRadius = 9f,
                    theta = 0f,
                    isMoreThanHalf = false,
                    isPositiveArc = true,
                    x1 = 21f,
                    y1 = 12f
                )
                // Meridian ellipse
                moveTo(16f, 12f)
                arcTo(
                    horizontalEllipseRadius = 4f,
                    verticalEllipseRadius = 9f,
                    theta = 0f,
                    isMoreThanHalf = false,
                    isPositiveArc = true,
                    x1 = 8f,
                    y1 = 12f
                )
                arcTo(
                    horizontalEllipseRadius = 4f,
                    verticalEllipseRadius = 9f,
                    theta = 0f,
                    isMoreThanHalf = false,
                    isPositiveArc = true,
                    x1 = 16f,
                    y1 = 12f
                )
                // Equator
                moveTo(3.2f, 12f)
                horizontalLineTo(20.8f)
            }
        }
    }

    val Leds: ImageVector by lazy {
        icon("MainLeds") {
            path(fill = SolidColor(Color.Black)) {
                // Base cap
                moveTo(9f, 21f)
                curveTo(9f, 21.55f, 9.45f, 22f, 10f, 22f)
                horizontalLineTo(14f)
                curveTo(14.55f, 22f, 15f, 21.55f, 15f, 21f)
                verticalLineTo(20f)
                horizontalLineTo(9f)
                close()
                // Bulb body
                moveTo(12f, 2f)
                curveTo(8.14f, 2f, 5f, 5.14f, 5f, 9f)
                curveTo(5f, 11.38f, 6.19f, 13.47f, 8f, 14.74f)
                verticalLineTo(17f)
                curveTo(8f, 17.55f, 8.45f, 18f, 9f, 18f)
                horizontalLineTo(15f)
                curveTo(15.55f, 18f, 16f, 17.55f, 16f, 17f)
                verticalLineTo(14.74f)
                curveTo(17.81f, 13.47f, 19f, 11.38f, 19f, 9f)
                curveTo(19f, 5.14f, 15.86f, 2f, 12f, 2f)
                close()
            }
        }
    }

    val QrCode: ImageVector by lazy {
        icon("MainQrCode") {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Top-left finder
                moveTo(3f, 3f)
                horizontalLineTo(11f)
                verticalLineTo(11f)
                horizontalLineTo(3f)
                close()
                moveTo(5f, 5f)
                verticalLineTo(9f)
                horizontalLineTo(9f)
                verticalLineTo(5f)
                close()
                // Top-right finder
                moveTo(13f, 3f)
                horizontalLineTo(21f)
                verticalLineTo(11f)
                horizontalLineTo(13f)
                close()
                moveTo(15f, 5f)
                verticalLineTo(9f)
                horizontalLineTo(19f)
                verticalLineTo(5f)
                close()
                // Bottom-left finder
                moveTo(3f, 13f)
                horizontalLineTo(11f)
                verticalLineTo(21f)
                horizontalLineTo(3f)
                close()
                moveTo(5f, 15f)
                verticalLineTo(19f)
                horizontalLineTo(9f)
                verticalLineTo(15f)
                close()
                // Bottom-right modules
                moveTo(13f, 13f)
                horizontalLineTo(15f)
                verticalLineTo(15f)
                horizontalLineTo(13f)
                close()
                moveTo(15f, 15f)
                horizontalLineTo(17f)
                verticalLineTo(17f)
                horizontalLineTo(15f)
                close()
                moveTo(17f, 13f)
                horizontalLineTo(19f)
                verticalLineTo(15f)
                horizontalLineTo(17f)
                close()
                moveTo(19f, 15f)
                horizontalLineTo(21f)
                verticalLineTo(17f)
                horizontalLineTo(19f)
                close()
                moveTo(13f, 17f)
                horizontalLineTo(15f)
                verticalLineTo(19f)
                horizontalLineTo(13f)
                close()
                moveTo(17f, 17f)
                horizontalLineTo(19f)
                verticalLineTo(19f)
                horizontalLineTo(17f)
                close()
                moveTo(15f, 19f)
                horizontalLineTo(17f)
                verticalLineTo(21f)
                horizontalLineTo(15f)
                close()
                moveTo(19f, 19f)
                horizontalLineTo(21f)
                verticalLineTo(21f)
                horizontalLineTo(19f)
                close()
            }
        }
    }

    val Battery: ImageVector by lazy {
        icon("MainBattery") {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Battery shell with top terminal
                moveTo(15.67f, 4f)
                horizontalLineTo(14f)
                verticalLineTo(2f)
                horizontalLineTo(10f)
                verticalLineTo(4f)
                horizontalLineTo(8.33f)
                curveTo(7.6f, 4f, 7f, 4.6f, 7f, 5.33f)
                verticalLineTo(20.67f)
                curveTo(7f, 21.4f, 7.6f, 22f, 8.33f, 22f)
                horizontalLineTo(15.67f)
                curveTo(16.4f, 22f, 17f, 21.4f, 17f, 20.67f)
                verticalLineTo(5.33f)
                curveTo(17f, 4.6f, 16.4f, 4f, 15.67f, 4f)
                close()
                // Bolt cutout
                moveTo(11f, 20f)
                verticalLineTo(14.5f)
                horizontalLineTo(9f)
                lineTo(13f, 7f)
                verticalLineTo(12.5f)
                horizontalLineTo(15f)
                close()
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("MainChevronRight") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 6f)
                lineTo(8.59f, 7.41f)
                lineTo(13.17f, 12f)
                lineTo(8.59f, 16.59f)
                lineTo(10f, 18f)
                lineTo(16f, 12f)
                close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("MainRefresh") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.65f, 6.35f)
                curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
                curveTo(7.58f, 4f, 4.01f, 7.58f, 4.01f, 12f)
                curveTo(4.01f, 16.42f, 7.58f, 20f, 12f, 20f)
                curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
                horizontalLineTo(17.65f)
                curveTo(16.83f, 16.33f, 14.61f, 18f, 12f, 18f)
                curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
                curveTo(6f, 8.69f, 8.69f, 6f, 12f, 6f)
                curveTo(13.66f, 6f, 15.14f, 6.69f, 16.22f, 7.78f)
                lineTo(13f, 11f)
                horizontalLineTo(20f)
                verticalLineTo(4f)
                close()
            }
        }
    }

    private fun icon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()
}
