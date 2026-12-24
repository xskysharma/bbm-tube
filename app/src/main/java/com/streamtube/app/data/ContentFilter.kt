package com.streamtube.app.data

import com.streamtube.app.data.model.ContentItem
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.AppSettings

/** Blocked words. One between slashes, like /part \d+/, is a pattern (a regular expression). */
class KeywordFilter(words: Set<String>) {
    private val plain = words.map { it.trim() }.filter { it.isNotEmpty() && !isPattern(it) }
    private val patterns = words.map { it.trim() }.filter(::isPattern).mapNotNull(::compile)

    fun hits(vararg texts: String): Boolean = texts.any { t -> plain.any { t.contains(it, ignoreCase = true) } || patterns.any { it.containsMatchIn(t) } }

    companion object {
        fun isPattern(word: String) = word.length > 2 && word.startsWith('/') && word.endsWith('/')
        /** Null when the pattern isn't valid. */
        fun compile(word: String): Regex? = runCatching { Regex(word.substring(1, word.length - 1), RegexOption.IGNORE_CASE) }.getOrNull()
    }
}

/**
 * Applies the content filters from Settings (hidden Shorts/live/upcoming/watched videos,
 * blocked channels, blocked keywords and videos marked Not interested) to any list shown in a feed.
 */
class ContentFilter(
    private val settings: AppSettings,
    private val blockedChannels: Set<String>,
    private val watched: Set<String>,
) {
    private val keywords = KeywordFilter(settings.blockedKeywords)

    fun allows(item: ContentItem, allowShorts: Boolean = false): Boolean = when (item) {
        is VideoItem -> allowsVideo(item, allowShorts)
        is com.streamtube.app.data.model.ChannelItem -> item.url !in blockedChannels
        is com.streamtube.app.data.model.PlaylistItem -> !keywords.hits(item.name)
    }

    fun allowsVideo(v: VideoItem, allowShorts: Boolean = false): Boolean {
        if (v.channelUrl.isNotEmpty() && v.channelUrl in blockedChannels) return false
        if (v.id in settings.notInterested) return false
        if (!allowShorts && settings.hideShorts && v.isShort) return false
        if (settings.hideLive && v.isLive) return false
        if (settings.hideUpcoming && v.isUpcoming) return false
        if (settings.hideWatched && v.id in watched) return false
        return !keywords.hits(v.title, v.channelName)
    }

    fun <T : ContentItem> apply(items: List<T>, allowShorts: Boolean = false): List<T> = items.filter { allows(it, allowShorts) }
}
