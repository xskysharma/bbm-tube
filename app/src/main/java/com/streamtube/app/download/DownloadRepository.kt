package com.streamtube.app.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.SettingsRepository
import com.streamtube.app.data.ytdlp.DownloadPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class DownloadRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    val downloads: Flow<List<DownloadEntity>> = db.downloads().all()

    /** The speed of the downloads running now, by id. Only kept in memory: it means nothing later. */
    val pace = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, Pace>>(emptyMap())

    internal fun setPace(id: Long, p: Pace?) = pace.update { if (p == null) it - id else it + (id to p) }

    /** Where a download is put together. A paused one keeps its files here. */
    internal fun workFolder(id: Long) = File(context.cacheDir, "dl-$id")

    /** Queues a download. For a link to another site, [video]'s id is the link itself. */
    suspend fun enqueue(video: VideoItem, plan: DownloadPlan): Long {
        val id = db.downloads().insert(row(video, plan, DownloadEntity.QUEUED))
        start(id)
        return id
    }

    /** Queues a whole playlist; two at a time run, so neither the phone nor YouTube is flooded. */
    suspend fun enqueueAll(videos: List<VideoItem>, plan: DownloadPlan) {
        videos.forEach { db.downloads().insert(row(it, plan, DownloadEntity.WAITING)) }
        pump()
    }

    private val pumping = Mutex()

    /** Starts waiting downloads while there is room. Called whenever one ends, and at start. */
    suspend fun pump() = pumping.withLock {
        while (db.downloads().active() < MAX_AT_ONCE) {
            val next = db.downloads().nextWaiting() ?: break
            db.downloads().update(next.copy(status = DownloadEntity.QUEUED))
            start(next.id)
        }
    }

    private fun row(video: VideoItem, plan: DownloadPlan, status: String): DownloadEntity {
        val label = if (plan.format.audio) "Audio" else "${plan.height}p"
        return DownloadEntity(
            videoId = video.id, title = video.title, channelName = video.channelName,
            thumbnail = video.thumbnail, durationSec = video.durationSec, audioOnly = plan.format.audio,
            qualityLabel = label, status = status, plan = plan.encode(),
        )
    }

    private fun start(id: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.current.dlWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            .setConstraints(constraints)
            .addTag("download")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("download-$id", ExistingWorkPolicy.REPLACE, request)
    }

    /** Stops a download but keeps what it has. */
    suspend fun pause(d: DownloadEntity) {
        val now = db.downloads().get(d.id) ?: return
        // A file that is being put together is as good as done.
        if (now.status !in setOf(DownloadEntity.WAITING, DownloadEntity.QUEUED, DownloadEntity.RUNNING)) return
        db.downloads().update(now.copy(status = DownloadEntity.PAUSED))
        WorkManager.getInstance(context).cancelUniqueWork("download-${d.id}")
        setPace(d.id, null)
        pump()
    }

    suspend fun resume(d: DownloadEntity) = resumeAll(listOf(d))

    /** Puts paused downloads back in the line, in the order they were added. */
    suspend fun resumeAll(list: List<DownloadEntity>) {
        list.sortedBy { it.id }.forEach { d ->
            val now = db.downloads().get(d.id) ?: return@forEach
            if (now.status == DownloadEntity.PAUSED) db.downloads().update(now.copy(status = DownloadEntity.WAITING))
        }
        pump()
    }

    suspend fun retry(d: DownloadEntity) {
        db.downloads().update(d.copy(status = DownloadEntity.QUEUED, progress = 0f, error = null))
        start(d.id)
    }

    suspend fun delete(d: DownloadEntity) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork("download-${d.id}")
        d.contentUri?.let { runCatching { Folders.delete(context, Uri.parse(it)) } }
        d.filePath?.let { runCatching { File(it).delete() } }
        db.downloads().delete(d.id)
        setPace(d.id, null)
        workFolder(d.id).deleteRecursively()
        pump()
    }

    /** A URI other apps (and the in-app player) can open. */
    fun uriFor(d: DownloadEntity): Uri? = when {
        d.contentUri != null -> Uri.parse(d.contentUri)
        d.filePath != null -> runCatching { androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", File(d.filePath)) }.getOrNull()
        else -> null
    }

    companion object {
        private const val MAX_AT_ONCE = 2

        fun sanitize(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120).let(::fitBytes).ifBlank { "video" }

        /** File names are limited to 255 bytes; leaves room for the video's id and the extension. */
        private fun fitBytes(name: String): String {
            var end = name.length
            while (name.substring(0, end).toByteArray().size > 200) end = name.offsetByCodePoints(end, -1)
            return name.substring(0, end).trim()
        }

        /** Inserts a pending entry in the public Downloads/BBM-Tube folder (Android 10+). */
        fun publicOutput(context: Context, fileName: String, mime: String): Uri? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/BBM-Tube")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            return context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }
    }
}
