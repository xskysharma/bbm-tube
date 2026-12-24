package com.streamtube.app.data.innertube

import com.streamtube.app.data.innertube.J.get
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/** The "most replayed" curve of a video: how much each stretch is replayed, 0..1. */
object Heatmap {
    suspend fun fetch(videoId: String): List<Float> =
        parse(InnerTube.call("next") { put("videoId", videoId) })

    internal fun parse(r: JsonElement): List<Float> {
        for (list in J.findAll(r, "macroMarkersListEntity")) {
            val markers = list["markersList"]
            if (J.str(markers["markerType"]) != "MARKER_TYPE_HEATMAP") continue
            val scores = J.arr(markers["markers"]).mapNotNull { J.double(it["intensityScoreNormalized"])?.toFloat()?.coerceIn(0f, 1f) }
            if (scores.size >= 10) return scores
        }
        return emptyList()
    }

    /** Where the most replayed moment starts, as a share of the video; null when the curve is flat. */
    fun peak(scores: List<Float>): Float? {
        if (scores.size < 10) return null
        // The very start is always replayed the most; it isn't a highlight.
        val from = scores.size / 20 + 1
        val best = (from until scores.size).maxByOrNull { scores[it] } ?: return null
        return if (scores[best] >= 0.5f) best.toFloat() / scores.size else null
    }
}
