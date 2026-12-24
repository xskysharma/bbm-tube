package com.streamtube.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.InputStream

/**
 * YouTube's own DASH playlist of a live stream, which reaches back up to four hours
 * (HLS stops at an hour, and at 30 seconds for some clients).
 *
 * Its last segment is already half a minute or more behind the clock, so a fixed distance from
 * "now" would start past the end. This asks for a start [MARGIN_MS] before the last segment.
 */
@UnstableApi
class LiveManifestParser(private val now: () -> Long = System::currentTimeMillis) : DashManifestParser() {
    override fun parse(uri: Uri, inputStream: InputStream): DashManifest {
        val m = super.parse(uri, inputStream)
        val edge = edgeMs(m) ?: return m
        return DashManifest(
            m.availabilityStartTimeMs, m.durationMs, m.minBufferTimeMs, m.dynamic, m.minUpdatePeriodMs,
            m.timeShiftBufferDepthMs, (serverTime(m, now()) - edge).coerceAtLeast(0) + MARGIN_MS, m.publishTimeMs,
            m.programInformation, m.utcTiming, m.serviceDescription, m.location,
            List(m.periodCount) { m.getPeriod(it) },
        )
    }

    companion object {
        const val MARGIN_MS = 15_000L

        /** Version 7 numbers segments on one steady timeline and is a third of the size. */
        fun url(manifest: String): String =
            if ("/mpd_version/" in manifest) manifest else manifest.trimEnd('/') + "/mpd_version/7"

        /** YouTube sends its own time along, and the player goes by it: the phone's clock may be off. */
        private fun serverTime(m: DashManifest, fallback: Long): Long =
            m.utcTiming?.takeIf { it.schemeIdUri.startsWith("urn:mpeg:dash:utc:direct:") }
                ?.let { runCatching { Util.parseXsDateTime(it.value) }.getOrNull() } ?: fallback

        /** The time on the clock at which the last listed segment ended. */
        fun edgeMs(m: DashManifest): Long? {
            if (!m.dynamic || m.availabilityStartTimeMs == C.TIME_UNSET || m.periodCount == 0) return null
            val period = m.getPeriod(m.periodCount - 1)
            val index = period.adaptationSets.firstOrNull()?.representations?.firstOrNull()?.index ?: return null
            val count = index.getSegmentCount(C.TIME_UNSET)
            if (count <= 0) return null
            val last = index.firstSegmentNum + count - 1
            return m.availabilityStartTimeMs + period.startMs + (index.getTimeUs(last) + index.getDurationUs(last, C.TIME_UNSET)) / 1000
        }
    }
}

/**
 * A refused (403) live segment is refused in every quality and on every retry, so say so at once
 * and let the player move to another source. Anything else is retried as usual.
 */
@UnstableApi
object RefusalPolicy : DefaultLoadErrorHandlingPolicy() {
    private fun refused(info: LoadErrorHandlingPolicy.LoadErrorInfo) =
        (info.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode == 403

    override fun getFallbackSelectionFor(options: LoadErrorHandlingPolicy.FallbackOptions, info: LoadErrorHandlingPolicy.LoadErrorInfo) =
        if (refused(info)) null else super.getFallbackSelectionFor(options, info)

    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (refused(info)) C.TIME_UNSET else super.getRetryDelayMsFor(info)
}
