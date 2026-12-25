package com.streamtube.app

import android.view.KeyEvent
import com.streamtube.app.ui.tvScale
import com.streamtube.app.ui.screens.watch.remoteSeekMs
import org.junit.Assert.*
import org.junit.Test

class TelevisionTest {
    @Test fun directionalKeysAndLongPress() {
        assertEquals(-10000L, remoteSeekMs(KeyEvent.KEYCODE_DPAD_LEFT, 0))
        assertEquals(10000L, remoteSeekMs(KeyEvent.KEYCODE_DPAD_RIGHT, 0))
        assertEquals(30000L, remoteSeekMs(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 8))
        assertEquals(-30000L, remoteSeekMs(KeyEvent.KEYCODE_MEDIA_REWIND, 12))
        assertEquals(0L, remoteSeekMs(KeyEvent.KEYCODE_BACK, 0))
    }
    @Test fun televisionLayouts() {
        for ((w,h) in listOf(640 to 360, 854 to 480, 960 to 540, 1280 to 720, 1920 to 1080, 3840 to 2160)) {
            val scale = tvScale(w,h)
            assertTrue(w / scale >= 740 && h / scale >= 420)
            assertTrue(scale in 0.85f..3f)
        }
    }
}
