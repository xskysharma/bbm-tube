package com.streamtube.app

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings

/** On a TV, the small window over other apps leads back into the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvWindowTest {
    private fun <T> Any.hidden(name: String): T = javaClass.getDeclaredField(name).run { isAccessible = true; @Suppress("UNCHECKED_CAST") (get(this@hidden) as T) }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    @Test fun theWindowLeadsBackToTheApp() {
        assumeTrue(BuildConfig.TELEVISION)
        ShadowSettings.setCanDrawOverlays(true)
        val c = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
        assertTrue(c.floating.show(byRemote = true))
        try {
            val shown = c.floating.hidden<Any>("window")
            val root = shown.hidden<View>("root"); val p = shown.hidden<WindowManager.LayoutParams>("params")
            root.measure(View.MeasureSpec.makeMeasureSpec(p.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(p.height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, p.width, p.height)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
            val b = android.graphics.Bitmap.createBitmap(p.width, p.height, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(b))
            java.io.File("screenshots").mkdirs()
            java.io.File("screenshots/tv_window.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val back = all(root).filterIsInstance<TextView>().first { it.text == "Back to BBM-Tube" }
            assertTrue("the remote starts on it", back.isFocused)
            assertTrue("all of its name shows", back.layout.getEllipsisCount(0) == 0 && back.width < p.width)
            back.performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val opened = shadowOf(ApplicationProvider.getApplicationContext<StreamTubeApp>()).nextStartedActivity
            assertEquals(MainActivity::class.java.name, opened?.component?.className)
        } finally { c.floating.hide() }
    }
}
