package com.streamtube.app.ui.screens.downloads

import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.download.Pace
import com.streamtube.app.util.Format

enum class DownloadFilter(val label: String) { All("All"), Videos("Videos"), Audio("Audio") }

enum class DownloadSort(val label: String) { Newest("Newest first"), Oldest("Oldest first"), Largest("Largest first"), Title("Title"), Channel("Channel") }

/** The page's three groups. */
data class DownloadGroups(val active: List<DownloadEntity>, val failed: List<DownloadEntity>, val done: List<DownloadEntity>) {
    val isEmpty get() = active.isEmpty() && failed.isEmpty() && done.isEmpty()
}

fun groupDownloads(all: List<DownloadEntity>, filter: DownloadFilter, sort: DownloadSort, query: String): DownloadGroups {
    val words = query.trim().split(' ').filter { it.isNotBlank() }
    val shown = all.filter { d ->
        (filter == DownloadFilter.All || d.audioOnly == (filter == DownloadFilter.Audio)) &&
            words.all { d.title.contains(it, true) || d.channelName.contains(it, true) }
    }
    val done = shown.filter { it.status == DownloadEntity.DONE }
    return DownloadGroups(
        // In the order they run.
        active = shown.filter { it.status in DownloadEntity.ACTIVE }.sortedWith(compareBy({ rank(it.status) }, { it.id })),
        failed = shown.filter { it.status == DownloadEntity.FAILED }.sortedByDescending { it.id },
        done = when (sort) {
            DownloadSort.Newest -> done.sortedByDescending { it.createdAt }
            DownloadSort.Oldest -> done.sortedBy { it.createdAt }
            DownloadSort.Largest -> done.sortedByDescending { it.totalBytes }
            DownloadSort.Title -> done.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            DownloadSort.Channel -> done.sortedWith(compareBy<DownloadEntity, String>(String.CASE_INSENSITIVE_ORDER) { it.channelName }.thenByDescending { it.createdAt })
        },
    )
}

private fun rank(status: String) = when (status) {
    DownloadEntity.MERGING, DownloadEntity.RUNNING -> 0
    DownloadEntity.QUEUED -> 1
    DownloadEntity.WAITING -> 2
    else -> 3
}

internal fun statusText(d: DownloadEntity, pace: Pace? = null): String = when (d.status) {
    DownloadEntity.QUEUED, DownloadEntity.WAITING -> if (d.progress > 0f) "Waiting to continue at ${percent(d)}" else "Waiting to download…"
    DownloadEntity.RUNNING -> listOfNotNull(
        if (d.totalBytes > 0) "${Format.bytes((d.progress / 0.97f * d.totalBytes).toLong().coerceAtMost(d.totalBytes))} of ${Format.bytes(d.totalBytes)}" else null,
        pace?.takeIf { it.bytesPerSec > 0 }?.let { "${Format.bytes(it.bytesPerSec)}/s" },
        pace?.takeIf { it.secondsLeft >= 0 }?.let { timeLeft(it.secondsLeft) },
    ).joinToString(" • ").ifEmpty { "Downloading…" }
    DownloadEntity.PAUSED -> "Paused at ${percent(d)}"
    DownloadEntity.MERGING -> "Finishing…"
    DownloadEntity.DONE -> Format.meta(d.qualityLabel, if (d.totalBytes > 0) Format.bytes(d.totalBytes) else null)
    DownloadEntity.FAILED -> d.error ?: "Download failed"
    else -> d.status
}

internal fun percent(d: DownloadEntity) = "${(d.progress * 100).toInt().coerceIn(0, 100)}%"

internal fun timeLeft(seconds: Long): String = when {
    seconds < 60 -> "${seconds.coerceAtLeast(1)} s left"
    seconds < 3600 -> "${(seconds + 30) / 60} min left"
    else -> "${seconds / 3600} h ${seconds % 3600 / 60} min left"
}
