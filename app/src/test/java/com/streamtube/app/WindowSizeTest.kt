package com.streamtube.app

import com.streamtube.app.player.WindowSize
import org.junit.Assert.*
import org.junit.Test

class WindowSizeTest {
    @Test fun threeSizesThatGrowAndFitEveryScreen() {
        // Phone upright and on its side, folded-out phone, tablet, 4K tablet.
        for ((w, h, d) in listOf(Triple(1080, 2400, 3f), Triple(2400, 1080, 3f), Triple(1812, 2176, 2.6f), Triple(2560, 1600, 2f), Triple(3840, 2400, 3f)))
            for (ratio in listOf(16f / 9, 4f / 3, 1f, 9f / 16, 21f / 9)) {
                val sizes = WindowSize.entries.map { it.measure(ratio, w, h, d) }
                sizes.zipWithNext { a, b -> assertTrue("$ratio on $w x $h: $sizes", a.first * a.second < b.first * b.second) }
                sizes.forEach { (x, y) ->
                    assertTrue("$x x $y on $w x $h", x <= w && y <= h * 0.8f + 1)
                    assertEquals(ratio, x.toFloat() / y, 0.03f)
                }
            }
    }
    @Test fun resizedByHandItStaysOnTheScreenAndKeepsItsShape() {
        for ((w, h, d) in listOf(Triple(1080, 2400, 3f), Triple(2400, 1080, 3f), Triple(2560, 1600, 2f)))
            for (ratio in listOf(16f / 9, 1f, 9f / 16)) for (size in WindowSize.entries) for (zoom in listOf(0.01f, 0.7f, 1f, 1.4f, 50f)) {
                val (x, y) = size.measure(ratio, w, h, d, zoom)
                assertTrue("$size $zoom: $x x $y on $w x $h", x <= w && y <= h && x >= 100 && y >= 100)
                assertEquals(ratio, x.toFloat() / y, 0.04f)
            }
        val (a, b) = WindowSize.Small.measure(16f / 9, 1080, 2400, 3f) to WindowSize.Small.measure(16f / 9, 1080, 2400, 3f, 1.5f)
        assertEquals(1.5f, b.first.toFloat() / a.first, 0.01f)
    }
    @Test fun goesRoundAndReadsItsSetting() {
        assertEquals(WindowSize.Small, WindowSize.Large.next())
        assertEquals(WindowSize.Medium, WindowSize.of("medium"))
        assertNull(WindowSize.of("system"))
    }
}
