package com.streamtube.app.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.streamtube.app.data.model.VideoDetails
import java.io.File

/**
 * Keeps watched parts of videos on disk, so rewinding, looping and rewatching cost no data and
 * start at once. YouTube's stream addresses change on every visit, so parts are filed under the
 * video, format and file revision instead of the address.
 */
@UnstableApi
object MediaCache {
    private var cache: SimpleCache? = null
    private val keys = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 600
    }

    @Synchronized
    fun init(context: Context, megabytes: Int) {
        if (cache != null || megabytes <= 0) return
        cache = SimpleCache(
            File(context.cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(megabytes * 1024L * 1024L),
            StandaloneDatabaseProvider(context),
        )
    }

    /** Remembers what each of the video's addresses is, before they are played. */
    fun register(d: VideoDetails) = synchronized(keys) {
        for (s in d.videoStreams + d.audioStreams + d.muxedStreams) keyFor(d.id, s.itag, s.audioTrackId, s.url)?.let { keys[s.url] = it }
    }

    internal fun keyFor(videoId: String, itag: Int, track: String?, url: String): String? {
        // Without the revision ("lmt") a re-encoded file could be mixed with the old one.
        val revision = Regex("[?&]lmt=(\\d+)").find(url)?.groupValues?.get(1) ?: return null
        return "$videoId.$itag.${track.orEmpty()}.$revision"
    }

    private val keyFactory = CacheKeyFactory { spec -> synchronized(keys) { keys[spec.uri.toString()] } ?: spec.uri.toString() }

    fun wrap(upstream: DataSource.Factory): DataSource.Factory {
        val c = cache ?: return upstream
        return CacheDataSource.Factory().setCache(c).setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory(keyFactory).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    val sizeBytes: Long get() = cache?.cacheSpace ?: 0

    fun clear() { cache?.let { c -> c.keys.toList().forEach { runCatching { c.removeResource(it) } } } }
}
