package com.streamtube.app

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.prefs.K
import com.streamtube.app.player.FloatingWindow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import kotlin.math.abs

/** The small window over other apps, resized with real touches. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
class FloatingResizeTest {
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    private fun <T> Any.hidden(name: String): T = javaClass.getDeclaredField(name).run { isAccessible = true; @Suppress("UNCHECKED_CAST") (get(this@hidden) as T) }

    private fun touch(root: View, params: WindowManager.LayoutParams, action: Int, down: Long, vararg at: Pair<Float, Float>) {
        // The places are on the screen; the window gets them measured from its own corner.
        val e = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, at.size,
            Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } },
            Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second; pressure = 1f; size = 1f } },
            0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        e.offsetLocation(-params.x.toFloat(), -params.y.toFloat())
        root.dispatchTouchEvent(e)
        e.recycle()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
        root.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(params.height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, params.width, params.height)
    }

    private fun zoomKept(): Float { for (i in 0..60) { if (c.settings.current.pipZoom != 1f) break; Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle() }; return c.settings.current.pipZoom }

    private fun open(): Triple<FloatingWindow, View, WindowManager.LayoutParams> {
        assumeFalse(BuildConfig.TELEVISION)
        ShadowSettings.setCanDrawOverlays(true)
        // Saving needs the main thread as well, so it can't wait here.
        val save = kotlin.concurrent.thread { runBlocking { c.settings.set(K.pipSize, "medium"); c.settings.set(K.pipZoom, 1f) } }
        for (i in 0..200) { if (!save.isAlive) break; shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        for (i in 0..60) { if (c.settings.current.pipSize == "medium" && c.settings.current.pipZoom == 1f) break; Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle() }
        val w = c.floating
        assertTrue("the window opened", w.show())
        val shown = w.hidden<Any>("window")
        val root = shown.hidden<View>("root"); val params = shown.hidden<WindowManager.LayoutParams>("params")
        root.layout(0, 0, params.width, params.height)
        return Triple(w, root, params)
    }

    @Test fun aCornerMakesItLargerAndTheOtherSideStays() {
        val (w, root, p) = open()
        try {
            val (oldW, right, bottom) = Triple(p.width, p.x + p.width, p.y + p.height)
            val ratio = p.width.toFloat() / p.height
            val now = SystemClock.uptimeMillis()
            val (x, y) = p.x + 12f to p.y + p.height - 12f
            touch(root, p, MotionEvent.ACTION_DOWN, now, x to y)
            for (i in 1..10) touch(root, p, MotionEvent.ACTION_MOVE, now, x - i * 15 to y)
            assertTrue("150 px wider, was $oldW, is ${p.width}", abs(p.width - oldW - 150) <= 3)
            assertTrue(abs(p.x + p.width - right) <= 1 && abs(p.y + p.height - bottom) <= 1)
            assertEquals(ratio, p.width.toFloat() / p.height, 0.02f)
            touch(root, p, MotionEvent.ACTION_UP, now, x - 150 to y)
            assertEquals(p.width.toFloat() / oldW, zoomKept(), 0.02f)
        } finally { w.hide() }
    }

    @Test fun aPinchResizesAndAPlainDragOnlyMoves() {
        val (w, root, p) = open()
        try {
            val (oldW, oldX) = p.width to p.x
            var now = SystemClock.uptimeMillis()
            val (cx, cy) = p.x + p.width / 2f to p.y + p.height / 2f
            touch(root, p, MotionEvent.ACTION_DOWN, now, cx to cy)
            for (i in 1..5) touch(root, p, MotionEvent.ACTION_MOVE, now, cx - i * 20 to cy - i * 20)
            assertEquals(oldW, p.width); assertEquals(oldX - 100, p.x)
            touch(root, p, MotionEvent.ACTION_UP, now, cx - 100 to cy - 100)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
            now = SystemClock.uptimeMillis()
            val (mx, my) = p.x + p.width / 2f to p.y + p.height / 2f
            touch(root, p, MotionEvent.ACTION_DOWN, now, mx - 250 to my)
            touch(root, p, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), now, mx - 250 to my, mx + 250 to my)
            for (i in 1..12) touch(root, p, MotionEvent.ACTION_MOVE, now, mx - 250 + i * 10 to my, mx + 250 - i * 10 to my)
            assertTrue("smaller: $oldW to ${p.width}", p.width < oldW * 0.85f)
            touch(root, p, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), now, mx - 130 to my, mx + 130 to my)
            touch(root, p, MotionEvent.ACTION_UP, now, mx - 130 to my)
            assertTrue(zoomKept() < 0.9f)
        } finally { w.hide() }
    }
}
