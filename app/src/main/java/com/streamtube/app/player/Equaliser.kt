package com.streamtube.app.player

import android.media.audiofx.Equalizer
import kotlin.math.ln

/** Sound presets. Each is a curve of gains (dB) that is read at whatever bands the phone has. */
enum class SoundPreset(val key: String, val label: String, val detail: String?, private vararg val curve: Pair<Int, Float>) {
    Off("", "Off", null),
    Bass("bass", "More bass", "For small speakers and earbuds", 60 to 6f, 230 to 3.5f, 910 to 0f, 14000 to 0f),
    Treble("treble", "More treble", "Brighter, clearer detail", 60 to 0f, 910 to 0f, 3600 to 3f, 14000 to 6f),
    Voice("voice", "Clear voices", "Podcasts, lectures and interviews", 60 to -5f, 230 to -1f, 910 to 2f, 3600 to 4.5f, 14000 to 0f),
    Music("music", "Music", "A little more at both ends", 60 to 4f, 230 to 1.5f, 910 to -1f, 3600 to 1.5f, 14000 to 4f),
    Soft("soft", "Softer highs", "Easier on the ears for long listening", 60 to 1f, 910 to 0f, 3600 to -2.5f, 14000 to -5f);

    /** The gain in dB at [hz], in a straight line between the curve's points on a logarithmic scale. */
    fun gainAt(hz: Int): Float {
        if (curve.isEmpty()) return 0f
        if (hz <= curve.first().first) return curve.first().second
        val i = curve.indexOfFirst { it.first >= hz }
        if (i < 0) return curve.last().second
        val (f0, g0) = curve[i - 1]
        val (f1, g1) = curve[i]
        return g0 + (g1 - g0) * (ln(hz.toFloat() / f0) / ln(f1.toFloat() / f0))
    }

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: Off
    }
}

/** The phone's own equaliser on one audio session. */
internal class Equaliser(session: Int) {
    private val eq = Equalizer(0, session)

    fun apply(preset: SoundPreset) {
        if (preset == SoundPreset.Off) { eq.enabled = false; return }
        val (low, high) = eq.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
        for (band in 0 until eq.numberOfBands) {
            val b = band.toShort()
            eq.setBandLevel(b, (preset.gainAt(eq.getCenterFreq(b) / 1000) * 100).toInt().coerceIn(low, high).toShort())
        }
        eq.enabled = true
    }

    fun release() = eq.release()
}
