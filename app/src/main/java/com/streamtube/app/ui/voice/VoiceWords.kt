package com.streamtube.app.ui.voice

/** What someone asked for by voice. */
sealed interface VoiceAsk {
    data class Search(val words: String) : VoiceAsk
    /** Find it and play the first video. */
    data class Play(val words: String) : VoiceAsk
    data class Open(val page: Page) : VoiceAsk
    data class Skip(val seconds: Int) : VoiceAsk
    data object Pause : VoiceAsk
    data object Resume : VoiceAsk
    data object Next : VoiceAsk
    data object Previous : VoiceAsk
    data object Stop : VoiceAsk

    enum class Page { Home, Shorts, Subscriptions, Library, History, Downloads, Settings }

    companion object {
        private val numbers = mapOf("five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "sixty" to 60, "a" to 1, "one" to 1, "two" to 2, "three" to 3)
        private val polite = Regex("^((please|hey|ok|okay|can you|could you),? )+|(,? (please|for me))+$")
        private val skip = Regex("^(?:go |skip |jump |seek |move )?(forward|forwards|ahead|back|backward|backwards)(?: by)? (\\d+|[a-z]+) (seconds?|minutes?)$")
        private val skipTurned = Regex("^(?:go|skip|jump|seek|move) (\\d+|[a-z]+) (seconds?|minutes?) (forward|forwards|ahead|back|backward|backwards)$")

        /** The controls count only while [playing] something; without a video "next" is a search like any other. */
        fun of(said: String, playing: Boolean): VoiceAsk? {
            val words = said.trim().trim('.', ',', '!', '?', '"', '\u201c', '\u201d', '\u0964').trim()
            if (words.isEmpty()) return null
            val plain = words.lowercase().replace(Regex("\\s+"), " ").replace(polite, "").trim()
            if (playing) {
                when (plain) {
                    "pause", "pause video", "pause the video", "pause it" -> return Pause
                    "play", "resume", "continue", "unpause", "play video", "play the video", "continue playing" -> return Resume
                    "next", "next video", "play next", "play the next video", "skip" -> return Next
                    "previous", "previous video", "play previous", "last video" -> return Previous
                    "stop", "stop video", "stop the video", "stop playing", "close video" -> return Stop
                }
                val m = skip.find(plain)?.groupValues?.let { Triple(it[1], it[2], it[3]) } ?: skipTurned.find(plain)?.groupValues?.let { Triple(it[3], it[1], it[2]) }
                if (m != null) (m.second.toIntOrNull() ?: numbers[m.second])?.let { n ->
                    val seconds = n.coerceAtMost(600) * if (m.third.startsWith("minute")) 60 else 1
                    return Skip(if (m.first.startsWith("back")) -seconds else seconds)
                }
            }
            page(plain.removePrefix("open ").removePrefix("go to ").removePrefix("show ").removePrefix("show me ").removePrefix("my ").removePrefix("the "))
                // "history" alone is more likely a search than a page.
                ?.takeIf { Regex("^(open|go to|show)( me)? ").containsMatchIn(plain) }?.let { return Open(it) }
            // The words themselves keep the capitals they were heard with.
            fun after(vararg starts: String): String? = starts.firstOrNull { plain.startsWith("$it ") }?.let { s ->
                val rest = plain.substring(s.length + 1)
                words.takeIf { it.lowercase().contains(rest) }?.let { it.substring(it.lowercase().indexOf(rest), it.lowercase().indexOf(rest) + rest.length) } ?: rest
            }
            after("search youtube for", "search for", "search", "find", "look for", "look up")?.let { return Search(it) }
            after("play")?.let { return Play(it) }
            return Search(words)
        }

        private fun page(name: String) = when {
            name == "home" || name == "home page" -> Page.Home
            name == "shorts" -> Page.Shorts
            near(name, "subscriptions") -> Page.Subscriptions
            near(name, "library") || near(name, "playlists") -> Page.Library
            near(name, "history") || near(name, "watch history") -> Page.History
            near(name, "downloads") -> Page.Downloads
            near(name, "settings") -> Page.Settings
            else -> null
        }

        /** The same word but for one letter, as in "download" or a misheard "town loads". */
        private fun near(heard: String, name: String): Boolean {
            val said = heard.replace(" ", "")
            val word = name.replace(" ", "")
            val start = said.commonPrefixWith(word).length
            val end = said.drop(start).commonSuffixWith(word.drop(start)).length
            return said.length - start - end <= 1 && word.length - start - end <= 1
        }
    }
}
