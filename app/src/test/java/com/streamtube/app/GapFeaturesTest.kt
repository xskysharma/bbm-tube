package com.streamtube.app

import com.streamtube.app.data.ContentFilter
import com.streamtube.app.data.KeywordFilter
import com.streamtube.app.data.SubscriptionGroups
import com.streamtube.app.data.backup.AutoBackup
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.player.SoundPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class GapFeaturesTest {
    @Test fun keywordsAndPatternsHideVideos() {
        val f = ContentFilter(AppSettings(blockedKeywords = setOf("Prank", "/part \\d+/", "/broken(/")), emptySet(), emptySet())
        fun allows(title: String, channel: String = "Someone") = f.allowsVideo(VideoItem("id", title, channelName = channel))
        assertFalse(allows("A PRANK gone right"))
        assertFalse(allows("fine", channel = "Prank House"))
        assertFalse(allows("My trip, Part 12"))
        assertTrue(allows("Part one of my trip"))
        assertTrue(allows("A broken( title"))
        assertNull(KeywordFilter.compile("/broken(/"))
        assertFalse("a lone slash is a plain word", KeywordFilter.isPattern("//"))
    }

    @Test fun groupsSurviveBeingStored() {
        val groups = linkedMapOf("News \"daily\"" to setOf("https://a", "https://b"), "Empty" to emptySet())
        assertEquals(groups, SubscriptionGroups.decode(SubscriptionGroups.encode(groups)))
        assertEquals(emptyMap<String, Set<String>>(), SubscriptionGroups.decode(""))
        assertEquals(emptyMap<String, Set<String>>(), SubscriptionGroups.decode("{not json"))
    }

    @Test fun soundPresetsFollowTheirCurves() {
        assertEquals(0f, SoundPreset.Off.gainAt(1000), 0f)
        assertEquals(6f, SoundPreset.Bass.gainAt(30), 0f)
        assertEquals(0f, SoundPreset.Bass.gainAt(16000), 0f)
        assertTrue(SoundPreset.Bass.gainAt(120) in 3.5f..6f)
        for (p in SoundPreset.entries) for (hz in 20..20000 step 50) assertTrue("${p.key} at $hz", p.gainAt(hz) in -12f..12f)
        assertEquals(SoundPreset.Off, SoundPreset.of("gone"))
    }

    @Test fun onlyOldAutomaticBackupsAreRemoved() {
        val names = (1..8).map { AutoBackup.fileName(LocalDateTime.of(2026, 12, it, 9, 0)) }
        val old = AutoBackup.outdated((names + "bbm_tube_backup.json").shuffled())
        assertEquals(names.take(3).toSet(), old.toSet())
    }
}
