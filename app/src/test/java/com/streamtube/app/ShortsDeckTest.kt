package com.streamtube.app

import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.ui.components.Posters
import com.streamtube.app.ui.screens.shorts.ShortsDeck
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Scrolling to the next Short used to show the previous one's picture for a moment. */
@RunWith(RobolectricTestRunner::class)
class ShortsDeckTest {
    private val app get() = ApplicationProvider.getApplicationContext<StreamTubeApp>()


    @Test fun callModeKeepsVideoAndNeverStartsAPausedShort() {
        val deck = ShortsDeck(app.container)
        val mode = app.container.player.calls
        val player = deck.player("aaaaaaaaaaa").player
        try {
            val audio = androidx.media3.common.C.TRACK_TYPE_AUDIO
            val video = androidx.media3.common.C.TRACK_TYPE_VIDEO
            mode.setManual(true)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertTrue(audio in player.trackSelectionParameters.disabledTrackTypes)
            assertFalse(video in player.trackSelectionParameters.disabledTrackTypes)
            assertFalse(player.playWhenReady)
            mode.setManual(false)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertFalse(audio in player.trackSelectionParameters.disabledTrackTypes)
            assertFalse(player.playWhenReady)
        } finally {
            mode.setManual(false)
            deck.close()
        }
    }

    @Test fun restrictedPlaybackDoesNotPromptForCredentials() {
        for (reason in listOf("LOGIN_REQUIRED", "Sign in to confirm your age", "Please log in", "Use --cookies")) {
            assertEquals(com.streamtube.app.player.NO_PUBLIC_STREAM, com.streamtube.app.player.publicPlaybackMessage(reason))
        }
        assertEquals("Offline", com.streamtube.app.player.publicPlaybackMessage("Offline"))
    }

    @Test fun callAudioPolicy() {
        assertTrue(com.streamtube.app.player.silentVideo(android.media.AudioManager.MODE_IN_CALL, false))
        assertTrue(com.streamtube.app.player.silentVideo(android.media.AudioManager.MODE_IN_COMMUNICATION, false))
        assertFalse(com.streamtube.app.player.silentVideo(android.media.AudioManager.MODE_NORMAL, false))
        assertTrue(com.streamtube.app.player.silentVideo(android.media.AudioManager.MODE_NORMAL, true))
    }

    @Test fun rapidActionsOnlyLaunchOnce() {
        val gate = com.streamtube.app.ui.MediaTapGate()
        assertTrue(gate.accept(1000L))
        assertFalse(gate.accept(1001L))
        assertFalse(gate.accept(1549L))
        assertTrue(gate.accept(1550L))
    }

    @Test fun everyShortHasAPlayerAndACoverOfItsOwn() {
        val deck = ShortsDeck(app.container)
        val first = deck.player("aaaaaaaaaaa")
        val second = deck.player("bbbbbbbbbbb")
        assertNotSame(first.player, second.player)
        // The first one's frame says nothing about the second: that one keeps its cover.
        firstFrame(first.player)
        assertTrue(first.ready.value)
        assertFalse(second.ready.value)
        assertNotEquals(Posters.shortCandidates(first.id), Posters.shortCandidates(second.id))
        assertTrue(Posters.shortCandidates(second.id).all { second.id in it })
        // Coming back to a page makes a new player, covered until it has drawn.
        deck.drop(first)
        assertFalse(deck.player("aaaaaaaaaaa").ready.value)
        deck.close()
    }

    @Test fun closingTheDeckLeavesNoPlayerBehind() {
        val deck = ShortsDeck(app.container)
        val all = List(3) { deck.player("id$it") }
        deck.close()
        all.forEach { assertTrue(it.player.isReleased) }
        assertFalse(deck.busy.value)
    }

    /** What the player reports once its first picture is on the surface. */
    private fun firstFrame(p: Player) {
        val listeners = p.javaClass.getDeclaredField("listeners").apply { isAccessible = true }.get(p) as androidx.media3.common.util.ListenerSet<Player.Listener>
        listeners.sendEvent(Player.EVENT_RENDERED_FIRST_FRAME) { it.onRenderedFirstFrame() }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }
}
