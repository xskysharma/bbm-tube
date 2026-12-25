package com.streamtube.app

import com.streamtube.app.ui.voice.VoiceAsk
import com.streamtube.app.ui.voice.VoiceAsk.Page
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceWordsTest {
    private fun ask(said: String, playing: Boolean = false) = VoiceAsk.of(said, playing)

    @Test fun controlsNeedAVideo() {
        assertEquals(VoiceAsk.Pause, ask("Pause.", true))
        assertEquals(VoiceAsk.Next, ask("please play the next video", true))
        assertEquals(VoiceAsk.Resume, ask("play", true))
        assertEquals(VoiceAsk.Stop, ask("Stop the video please", true))
        assertEquals(VoiceAsk.Search("Pause"), ask("Pause."))
        assertEquals(VoiceAsk.Search("next"), ask("next"))
    }

    @Test fun skipping() {
        assertEquals(VoiceAsk.Skip(30), ask("Skip forward 30 seconds", true))
        assertEquals(VoiceAsk.Skip(-10), ask("go back ten seconds", true))
        assertEquals(VoiceAsk.Skip(120), ask("jump 2 minutes ahead", true))
    }

    @Test fun pages() {
        assertEquals(VoiceAsk.Open(Page.Downloads), ask("Open downloads"))
        assertEquals(VoiceAsk.Open(Page.Downloads), ask("Open townloads"))
        assertEquals(VoiceAsk.Open(Page.Downloads), ask("Open Town Loads"))
        assertEquals(VoiceAsk.Open(Page.History), ask("show watch history"))
        assertEquals(VoiceAsk.Open(Page.History), ask("show my history"))
        assertEquals(VoiceAsk.Open(Page.Subscriptions), ask("Go to subscriptions."))
        assertEquals(VoiceAsk.Search("history of Rome"), ask("history of Rome"))
        assertEquals(VoiceAsk.Search("open mic night"), ask("open mic night"))
    }

    @Test fun findingAndPlaying() {
        assertEquals(VoiceAsk.Play("Lo-Fi beats"), ask("Play Lo-Fi beats"))
        assertEquals(VoiceAsk.Play("Coldplay Yellow"), ask("Hey, play Coldplay Yellow please"))
        assertEquals(VoiceAsk.Search("cat videos"), ask("search for cat videos"))
        assertEquals(VoiceAsk.Search("how to play chess"), ask("how to play chess"))
        assertEquals(VoiceAsk.Search("\u0905\u0930\u093f\u091c\u0940\u0924 \u0938\u093f\u0902\u0939"), ask("\u0905\u0930\u093f\u091c\u0940\u0924 \u0938\u093f\u0902\u0939\u0964"))
        assertEquals(null, ask(" . "))
    }
}
