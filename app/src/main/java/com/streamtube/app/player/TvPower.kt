package com.streamtube.app.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.core.content.ContextCompat

/**
 * Notices that nobody can be watching any more: the TV went to standby, its panel went dark, or a TV
 * box lost the television at the other end of the HDMI cable. [onOff] then pauses the video.
 */
internal class TvPower(private val context: Context, private val onOff: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var connected = false
    // A change of picture mode takes the cable's signal away for a moment too.
    private val unplugged = Runnable { if (!connected) onOff() }

    fun watch() {
        val events = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> onOff()
                    AudioManager.ACTION_HDMI_AUDIO_PLUG -> hdmi(intent.getIntExtra(AudioManager.EXTRA_AUDIO_PLUG_STATE, 0) == 1)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(AudioManager.ACTION_HDMI_AUDIO_PLUG) }
        ContextCompat.registerReceiver(context, events, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val displays = context.getSystemService(DisplayManager::class.java) ?: return
        displays.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) {
                if (id == Display.DEFAULT_DISPLAY && displays.getDisplay(id)?.state == Display.STATE_OFF) onOff()
            }
        }, main)
    }

    /** Only a cable that was live and stays dead counts: a TV with its own speakers reports none from the start. */
    internal fun hdmi(live: Boolean) {
        val was = connected
        connected = live
        main.removeCallbacks(unplugged)
        if (was && !live) main.postDelayed(unplugged, 4_000)
    }
}
