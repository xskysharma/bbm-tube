package com.streamtube.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The home-screen widgets, drawn at real sizes; the pictures land in app/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-night-xhdpi")
class WidgetsTest {
    private val app get() = ApplicationProvider.getApplicationContext<StreamTubeApp>()
    private val cover = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawRect(0f, 0f, 640f, 360f, Paint().apply { shader = LinearGradient(0f, 0f, 640f, 360f, intArrayOf(Color.rgb(20, 60, 160), Color.rgb(230, 60, 120), Color.rgb(250, 190, 60)), null, Shader.TileMode.CLAMP) })
    }

    private fun draw(name: String, views: RemoteViews, w: Int, h: Int): View {
        val d = app.resources.displayMetrics.density
        val v = views.apply(app, FrameLayout(app))
        val (pw, ph) = (w * d).toInt() to (h * d).toInt()
        v.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, pw, ph)
        val b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).apply { drawColor(Color.rgb(90, 110, 100)) })
        File("screenshots/widget_$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return v
    }

    private val shown = NowPlayingWidget.Shown("Never Gonna Give You Up, the official video in 4K", "Rick Astley", "", playing = true, hasPrevious = false, hasNext = true)

    @Test fun nowPlaying() {
        val (small, wide, large) = NowPlayingWidget.views(app, shown, false, cover).map { it.second }
        draw("small", small, 70, 70)
        assertEquals(shown.title, draw("wide", wide, 340, 72).findViewById<TextView>(R.id.widget_title).text)
        draw("large", large, 340, 170)
        val idle = NowPlayingWidget.views(app, null, false, null).map { it.second }
        draw("idle", idle[1], 340, 72)
    }

    @Test fun incognitoShowsNoTitle() {
        for ((_, v) in NowPlayingWidget.views(app, shown, true, null).drop(1)) {
            val t = draw("private", v, 340, 170).findViewById<TextView>(R.id.widget_title).text.toString()
            assertTrue(t, !t.contains("Gonna"))
        }
    }

    @Test fun search() {
        draw("search", RemoteViews(app.packageName, R.layout.widget_search), 340, 56)
        draw("search_tall", RemoteViews(app.packageName, R.layout.widget_search_tall), 340, 150)
    }
}
