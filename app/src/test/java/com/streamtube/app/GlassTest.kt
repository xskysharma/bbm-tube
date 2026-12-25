package com.streamtube.app

import androidx.compose.ui.graphics.Color
import com.streamtube.app.ui.components.GlassLook
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text on glass can be read whatever picture lies behind it. */
class GlassTest {
    private val accents = listOf(0xFFFF0033, 0xFF1E88E5, 0xFF00C853, 0xFFFFD600, 0xFFFFFFFF, 0xFF7C4DFF, 0xFFFF6D00, 0xFF00E5FF).map { Color(it) }

    @Test fun textKeepsItsContrast() {
        for (look in listOf("clear", "balanced", "solid")) for (accent in accents) for (behind in listOf(Color.White, Color.Black, Color(0xFFFFEB3B), Color(0xFF808080))) {
            for (base in listOf(Color(0xFF212121), Color(0xFF121212), Color.Black)) {
                val glass = GlassLook.over(behind, base, accent, look, dark = true)
                check("dark $look $accent on $behind", Color(0xFFF1F1F1), glass)
                check("dark grey $look $accent on $behind", GlassLook.secondaryText(true), glass)
                check("accent $look $accent", GlassLook.readable(accent, glass), glass)
            }
            val glass = GlassLook.over(behind, Color(0xFFF2F2F2), accent, look, dark = false)
            check("light $look $accent on $behind", Color(0xFF0F0F0F), glass)
            check("light grey $look $accent on $behind", GlassLook.secondaryText(false), glass)
        }
    }

    private fun check(what: String, text: Color, ground: Color) {
        val c = GlassLook.contrast(text, ground)
        assertTrue("$what: $c", c >= 4.5f)
    }
}
