package com.streamtube.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The app's navigation icons. */
object AppIcons {
    /** Shorts: a portrait video card with a play mark, and the next card peeking out behind it. */
    val Shorts: ImageVector by lazy { shorts(filled = true) }
    val ShortsOutlined: ImageVector by lazy { shorts(filled = false) }
    val Home: ImageVector by lazy { home(filled = true) }
    val HomeOutlined: ImageVector by lazy { home(filled = false) }
    val Subs: ImageVector by lazy { subs(filled = true) }
    val SubsOutlined: ImageVector by lazy { subs(filled = false) }
    val Library: ImageVector by lazy { you(filled = true) }
    val LibraryOutlined: ImageVector by lazy { you(filled = false) }
    val SearchBold: ImageVector by lazy { search() }
}

/** One hand for all of them: round ends, a line of 1.9, and the chosen place filled in. */
private fun icon(name: String, build: ImageVector.Builder.(SolidColor) -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply { build(SolidColor(Color.Black)) }.build()

private fun ImageVector.Builder.line(ink: SolidColor, filled: Boolean = false, build: PathBuilder.() -> Unit) =
    path(fill = if (filled) ink else null, stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathFillType = PathFillType.EvenOdd, pathBuilder = build)

private fun home(filled: Boolean) = icon(if (filled) "HomeFilled" else "HomeOutlined") { ink ->
    line(ink, filled) {
        moveTo(3.6f, 10.9f); lineTo(10.7f, 4.4f); curveTo(11.4f, 3.7f, 12.6f, 3.7f, 13.3f, 4.4f); lineTo(20.4f, 10.9f)
        moveTo(20.4f, 10.9f); lineTo(20.4f, 10.9f)
        close()
    }
    line(ink, filled) {
        moveTo(5.4f, 9.6f); verticalLineTo(18.3f); curveTo(5.4f, 19.5f, 6.3f, 20.4f, 7.5f, 20.4f); horizontalLineTo(9.7f)
        verticalLineTo(15.6f); curveTo(9.7f, 14.9f, 10.2f, 14.4f, 10.9f, 14.4f); horizontalLineTo(13.1f); curveTo(13.8f, 14.4f, 14.3f, 14.9f, 14.3f, 15.6f)
        verticalLineTo(20.4f); horizontalLineTo(16.5f); curveTo(17.7f, 20.4f, 18.6f, 19.5f, 18.6f, 18.3f); verticalLineTo(9.6f)
        if (filled) close()
    }
}

private fun subs(filled: Boolean) = icon(if (filled) "SubsFilled" else "SubsOutlined") { ink ->
    line(ink) { moveTo(7.6f, 3.4f); horizontalLineTo(16.4f) }
    line(ink) { moveTo(5.4f, 6.5f); horizontalLineTo(18.6f) }
    line(ink, filled) {
        moveTo(6.2f, 9.8f); horizontalLineTo(17.8f); curveTo(19.4f, 9.8f, 20.6f, 11f, 20.6f, 12.6f); verticalLineTo(17.8f)
        curveTo(20.6f, 19.4f, 19.4f, 20.6f, 17.8f, 20.6f); horizontalLineTo(6.2f); curveTo(4.6f, 20.6f, 3.4f, 19.4f, 3.4f, 17.8f); verticalLineTo(12.6f)
        curveTo(3.4f, 11f, 4.6f, 9.8f, 6.2f, 9.8f); close()
        if (filled) { moveTo(10.4f, 12.9f); lineTo(14.6f, 15.2f); lineTo(10.4f, 17.5f); close() }
    }
    if (!filled) path(fill = ink) { moveTo(10.3f, 12.7f); lineTo(14.8f, 15.2f); lineTo(10.3f, 17.7f); close() }
}

private fun you(filled: Boolean) = icon(if (filled) "YouFilled" else "YouOutlined") { ink ->
    line(ink, filled) { moveTo(12f, 3.6f); arcToRelative(4.1f, 4.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = 8.2f); arcToRelative(4.1f, 4.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = -8.2f); close() }
    line(ink, filled) { moveTo(4.4f, 19.2f); curveTo(5f, 16.4f, 8.1f, 14.6f, 12f, 14.6f); curveTo(15.9f, 14.6f, 19f, 16.4f, 19.6f, 19.2f); curveTo(19.7f, 19.9f, 19.2f, 20.4f, 18.5f, 20.4f); horizontalLineTo(5.5f); curveTo(4.8f, 20.4f, 4.3f, 19.9f, 4.4f, 19.2f); close() }
}

private fun search() = icon("SearchBold") { ink ->
    path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) { moveTo(10.8f, 3.8f); arcToRelative(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = 14f); arcToRelative(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 0f, dy1 = -14f); close() }
    path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) { moveTo(15.9f, 15.9f); lineTo(20.4f, 20.4f) }
}

private fun shorts(filled: Boolean): ImageVector =
    ImageVector.Builder(if (filled) "ShortsFilled" else "ShortsOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        val ink = SolidColor(Color.Black)
        // The next card, peeking out above and to the right.
        path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(8.6f, 2.6f)
            horizontalLineTo(17.2f)
            arcTo(2.4f, 2.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 19.6f, y1 = 5f)
            verticalLineTo(16.4f)
        }
        if (filled) {
            // Solid card with the play mark cut out.
            path(fill = ink, pathFillType = PathFillType.EvenOdd) {
                roundRect(3.6f, 6f, 12.6f, 16.4f, 2.8f)
                playMark()
            }
        } else {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineJoin = StrokeJoin.Round) {
                roundRect(4.55f, 6.95f, 10.7f, 14.5f, 2.2f)
            }
            path(fill = ink, stroke = ink, strokeLineWidth = 0.8f, strokeLineJoin = StrokeJoin.Round) { playMark() }
        }
    }.build()

private fun PathBuilder.playMark() {
    moveTo(8.3f, 10.9f)
    lineTo(12.9f, 14.2f)
    lineTo(8.3f, 17.5f)
    close()
}

private fun PathBuilder.roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
    moveTo(x + r, y)
    horizontalLineTo(x + w - r)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = x + w, y1 = y + r)
    verticalLineTo(y + h - r)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = x + w - r, y1 = y + h)
    horizontalLineTo(x + r)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = x, y1 = y + h - r)
    verticalLineTo(y + r)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = x + r, y1 = y)
    close()
}
