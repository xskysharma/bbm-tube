package com.streamtube.app

import androidx.compose.ui.unit.dp
import com.streamtube.app.download.SpeedMeter
import com.streamtube.app.ui.Adaptive
import com.streamtube.app.ui.components.Posters
import org.junit.Assert.*
import org.junit.Test

class Release105Test {
    @Test fun transferParts() {
        assertEquals(1572864L, SpeedMeter.partSize("[download] 33.0% of ~ 1.50MiB at 3.00MiB/s"))
        assertEquals(1500000L, SpeedMeter.partSize("50% of 1.5MB"))
        assertNull(SpeedMeter.partSize("45% at 20MB/s"))
        val m = SpeedMeter()
        m.add(100, 0, 1000)
        assertEquals(200L, m.add(300, 0, 2000).bytesPerSec)
        assertEquals(0L, m.add(10, 0, 3000).bytesPerSec)
    }
    @Test fun windows() {
        for (w in 240..2600 step 20) for (h in 200..1800 step 40) {
            if (!Adaptive.watchBeside(w.dp, h.dp)) continue
            val video = Adaptive.watchVideoWidth(w.dp, h.dp)
            assertTrue(w.dp - video >= 279.dp)
            assertTrue(h.dp - video * 9f / 16f >= 143.dp)
        }
    }
    @Test fun posterFallback() {
        val original = "https://i.ytimg.com/vi/abcdefghijk/hq720.jpg"
        assertEquals(original, Posters.candidates(original, 1600).last())
    }
}
