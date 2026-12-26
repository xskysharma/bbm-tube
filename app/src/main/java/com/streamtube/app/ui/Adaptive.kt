package com.streamtube.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

/**
 * How pages arrange themselves, from a flip phone's cover screen to a tablet or a television.
 * Only the window's size counts, never the kind of device: split screen and folding just work.
 */
object Adaptive {
    /** Video and details on the left, related videos on the right. Near-square screens keep one column. */
    fun watchBeside(width: Dp, height: Dp): Boolean = width > 700.dp && height >= 360.dp && width > height * 1.15f

    /**
     * An upright tablet or an open fold: opening the comments (or any other panel) puts them under a
     * smaller video, and the details move to a column of their own on the right.
     */
    fun watchSplits(width: Dp, height: Dp): Boolean = width >= 700.dp && !watchBeside(width, height)

    /** The video's width while an upright page is split; the details keep at least 270 dp. */
    fun splitVideoWidth(width: Dp): Dp = min(width * 0.62f, width - 270.dp)

    /** The video's width in the side-by-side watch page: most of the window, unless that leaves no room under it. */
    fun watchVideoWidth(width: Dp, height: Dp): Dp = min(
        min(width * 0.70f, width - 280.dp),
        min(height * 0.72f, height - 144.dp).coerceAtLeast(1.dp) * (16f / 9f)
    )

    /** Columns of related videos under a video that has the full width. */
    fun relatedColumns(width: Dp): Int = (width / 310.dp).toInt().coerceIn(1, 4)

    /** Settings show their list and the open page side by side. */
    fun settingsBeside(width: Dp): Boolean = width >= 720.dp

    /** Room on each side that keeps rows of text from stretching over a wide screen. */
    fun sideRoom(width: Dp, most: Dp = 960.dp): Dp = ((width - most) / 2).coerceAtLeast(0.dp)

    /** Width of the bottom bar, and how far it moves aside. */
    data class Bar(val width: Dp, val shift: Dp)

    private val BarMax = 420.dp
    private val BarMin = 300.dp
    private val Gap = 12.dp
    /** What the bar keeps free on each side: enough to see that it floats. */
    private val BarSide = 22.dp

    /** Whether the mini player fits next to the bottom bar, instead of above it. */
    fun miniBesideBar(width: Dp, mini: Dp): Boolean = width - mini - Gap * 3 >= BarMin && width >= 600.dp

    /** The bar with the mini player resting at [side] (-1 left, 1 right, 0 elsewhere): it moves to the middle of the room that is left. */
    fun bar(width: Dp, mini: Dp, side: Int): Bar {
        val centred = (width - BarSide * 2).coerceIn(0.dp, BarMax)
        if (side == 0 || !miniBesideBar(width, mini)) return Bar(centred, 0.dp)
        val w = (width - mini - Gap * 3).coerceAtMost(BarMax)
        return Bar(w, (mini + 10.dp) / 2 * -side.toFloat())
    }
}

/** [Adaptive.sideRoom] for the current window. */
@Composable
fun sideRoom(most: Dp = 960.dp): Dp = Adaptive.sideRoom(LocalConfiguration.current.screenWidthDp.dp, most)
