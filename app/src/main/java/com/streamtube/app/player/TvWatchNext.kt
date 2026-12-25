package com.streamtube.app.player

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.net.Uri
import com.streamtube.app.AppContainer
import com.streamtube.app.BuildConfig
import com.streamtube.app.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * The videos stopped part of the way, in "Continue watching" on the TV's own home screen.
 * Only this app's rows are touched, and incognito viewing never gets here as it isn't in the history.
 */
object TvWatchNext {
    internal data class Entry(val id: String, val title: String, val channel: String, val positionMs: Long, val durationMs: Long, val at: Long)

    @OptIn(FlowPreview::class)
    fun follow(c: AppContainer) {
        if (!BuildConfig.TELEVISION) return
        c.scope.launch {
            combine(c.library.history, c.library.progress, c.settings.settings) { history, progress, s ->
                if (!s.resumePlayback) emptyList() else history.filter { unfinished(progress[it.videoId] ?: 0f) }.take(MAX).map { h ->
                    val v = h.toVideo()
                    val length = v.durationSec * 1000
                    Entry(v.id, v.title, v.channelName, ((progress[v.id] ?: 0f) * length).toLong(), length, h.watchedAt)
                }
            }.distinctUntilChanged().debounce(4_000).flowOn(Dispatchers.Default).collect { list ->
                launch(Dispatchers.IO) { runCatching { publish(c.context, list) } }
            }
        }
    }

    internal fun unfinished(progress: Float) = progress in 0.04f..0.93f

    private fun publish(context: Context, entries: List<Entry>) {
        val table = TvContract.WatchNextPrograms.CONTENT_URI
        val resolver = context.contentResolver
        val old = HashMap<String, Long>()
        resolver.query(table, arrayOf(TvContract.WatchNextPrograms._ID, TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID), null, null, null)?.use { rows ->
            while (rows.moveToNext()) rows.getString(1)?.let { old[it] = rows.getLong(0) }
        }
        for (e in entries) {
            val values = ContentValues().apply {
                put(TvContract.WatchNextPrograms.COLUMN_TYPE, TvContract.WatchNextPrograms.TYPE_CLIP)
                put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, e.at)
                put(TvContract.WatchNextPrograms.COLUMN_TITLE, e.title)
                put(TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION, e.channel)
                put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI, "https://i.ytimg.com/vi/${e.id}/hq720.jpg")
                put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, TvContract.WatchNextPrograms.ASPECT_RATIO_16_9)
                put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, e.positionMs.toInt())
                put(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, e.durationMs.toInt())
                put(TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, e.id)
                put(TvContract.WatchNextPrograms.COLUMN_INTENT_URI, open(context, e.id).toUri(Intent.URI_INTENT_SCHEME))
            }
            val row = old.remove(e.id)
            if (row == null) resolver.insert(table, values) else resolver.update(ContentUris.withAppendedId(table, row), values, null, null)
        }
        // Watched to the end or removed from the history.
        old.values.forEach { resolver.delete(ContentUris.withAppendedId(table, it), null, null) }
    }

    private fun open(context: Context, id: String) =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id"), context, MainActivity::class.java)

    private const val MAX = 8
}
