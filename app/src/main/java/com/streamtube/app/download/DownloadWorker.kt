package com.streamtube.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.streamtube.app.MainActivity
import com.streamtube.app.R
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.model.MediaStream
import com.streamtube.app.data.net.Http
import com.streamtube.app.data.ytdlp.DownloadPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

/**
 * Makes the file the user picked. Simple ones are made here: it downloads a video's separate video and audio streams in byte ranges, then joins them
 * into a regular MP4 (or an M4A for audio) with MediaMuxer: no re-encoding, no FFmpeg.
 * The rest (4K, Opus, MP3, subtitles, cutting sponsors, other sites) is yt-dlp's work.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val container = (context.applicationContext as StreamTubeApp).container
    private val dao = container.db.downloads()
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1)
        val entity = dao.get(id) ?: return Result.failure()
        val plan = DownloadPlan.decode(entity.plan) ?: DownloadPlan()
        ensureChannel()
        if (entity.status == DownloadEntity.PAUSED) return Result.success()
        setForegroundSafely(entity, entity.progress)
        // What a paused or interrupted download already has is still here.
        val work = container.downloads.workFolder(id).apply { mkdirs() }
        var keep = false
        return try {
            dao.progress(id, entity.progress, DownloadEntity.RUNNING, entity.totalBytes)
            val made = make(entity, plan, work)
            val (path, uri) = publish(made.file, made.name, made.mime)
            val row = dao.get(id)
            if (row == null) { // removed from the list while it was being saved
                path?.let { File(it).delete() }
                uri?.let { runCatching { Folders.delete(applicationContext, android.net.Uri.parse(it)) } }
                return Result.success()
            }
            dao.update(row.copy(status = DownloadEntity.DONE, progress = 1f, totalBytes = made.file.length(), title = made.title ?: row.title,
                filePath = path, contentUri = uri, mimeType = made.mime, qualityLabel = made.label, error = null))
            notifyDone(entity, true, null)
            Result.success()
        } catch (e: CancellationException) {
            // Paused by the user, or stopped by Android (no network, say), which starts it again by itself.
            withContext(NonCancellable) {
                val row = dao.get(id)
                keep = row != null
                if (row != null && row.status in setOf(DownloadEntity.RUNNING, DownloadEntity.MERGING)) dao.update(row.copy(status = DownloadEntity.QUEUED))
            }
            throw e
        } catch (e: Exception) {
            dao.get(id)?.let { dao.update(it.copy(status = DownloadEntity.FAILED, error = e.message ?: e.javaClass.simpleName)) }
            notifyDone(entity, false, e.message)
            Result.failure()
        } finally {
            if (!keep) work.deleteRecursively()
            container.downloads.setPace(id, null)
            withContext(NonCancellable) { container.downloads.pump() }
        }
    }

    /** A finished file, still in the work folder. */
    private class Made(val file: File, val name: String, val mime: String, val label: String, val title: String? = null)

    /** Simple files come from the built-in downloader, with yt-dlp behind it; everything else from yt-dlp. */
    private suspend fun make(entity: DownloadEntity, plan: DownloadPlan, work: File): Made {
        val otherSite = entity.videoId.contains("://")
        // Without yt-dlp there is no honest substitute for a cut, 4K, Opus or MP3 file.
        if (otherSite || !plan.simple) return withEngine(entity, plan, work)
        return try {
            builtIn(entity, plan, work)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("DownloadWorker", "built-in download failed, trying yt-dlp", e)
            work.listFiles()?.forEach { it.deleteRecursively() }
            try { withEngine(entity, plan, work) } catch (c: CancellationException) { throw c } catch (_: Exception) { throw e }
        }
    }

    private suspend fun withEngine(entity: DownloadEntity, plan: DownloadPlan, work: File): Made {
        val url = if (entity.videoId.contains("://")) entity.videoId else "https://www.youtube.com/watch?v=" + entity.videoId
        val template = File(work, "%(title).150B [%(id).40B].%(ext)s").absolutePath
        suspend fun attempt(p: DownloadPlan) {
            var best = 0f
            container.ytdlp.run(url, onProgress = { percent, eta, line ->
                // The picture and the sound are separate downloads: never let the bar run backwards.
                if (percent > 0f && percent / 100f > best) best = percent / 100f
                val merging = line.startsWith("[Merger]") || line.startsWith("[Extract") || line.startsWith("[ModifyChapters]") || line.startsWith("[Metadata]")
                report(entity, if (merging) 0.98f else best * 0.95f)
                if (!isStopped && merging) container.downloads.setPace(entity.id, null)
                else if (!isStopped && line.contains("[download]")) {
                    val size = SpeedMeter.partSize(line) ?: -1L
                    val received = if (size > 0 && percent in 0f..100f) (size * (percent / 100.0)).toLong() else -1L
                    container.downloads.setPace(entity.id, Pace(SpeedMeter.read(line) ?: 0L, eta, received, size, part = true))
                }
            }) { DownloadPlan.apply(this, p.options(template, container.settings.current.sbServer)) }
        }
        try {
            attempt(plan)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // The cover picture is a nicety: some files can't hold one, which is no reason to lose the download.
            if (!plan.embedArt || !Regex("thumbnail|mutagen|image", RegexOption.IGNORE_CASE).containsMatchIn(e.message.orEmpty())) throw e
            attempt(plan.copy(embedArt = false))
        }
        val file = work.listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() !in SIDE_FILES }.maxByOrNull { it.length() }
            ?: throw IOException("yt-dlp finished without making a file")
        val ext = file.extension.lowercase()
        val mime = MIMES[ext] ?: plan.format.mime
        val label = if (plan.format.audio) "Audio • ${ext.uppercase()}" else measure(file)?.let { "${it}p • ${ext.uppercase()}" } ?: ext.uppercase()
        val title = file.nameWithoutExtension.replace(Regex(" \\[[^\\[\\]]*]$"), "")
        return Made(file, DownloadRepository.sanitize(file.nameWithoutExtension) + "." + ext, mime, label, title.takeIf { entity.videoId.contains("://") })
    }

    /** The shorter side of the picture, as "1080" in 1080p. */
    private fun measure(file: File): Int? = runCatching {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt()
            val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt()
            if (w == null || h == null) null else minOf(w, h)
        } finally { r.release() }
    }.getOrNull()

    private suspend fun builtIn(entity: DownloadEntity, plan: DownloadPlan, work: File): Made {
        val id = entity.id
        val details = container.youtube.video(entity.videoId, forceRefresh = true)
        val audio = pickAudio(details.audioStreams)
        val video = if (entity.audioOnly) null else pickVideo(details.videoStreams, plan.height)
        val muxed = if (!entity.audioOnly && (video == null || audio == null)) details.muxedStreams.maxByOrNull { it.height } else null

        val parts = listOfNotNull(if (muxed == null) video else muxed, if (muxed == null) audio else null)
        if (parts.isEmpty()) throw IOException("No downloadable streams for this video")
        val total = if (parts.all { it.contentLength > 0 }) parts.sumOf { it.contentLength } else 0L
        var doneBytes = 0L
        val files = parts.mapIndexed { i, s ->
            val f = File(work, "part$i")
            fetch(s, f) { got ->
                val received = doneBytes + got
                val p = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
                updateProgress(entity, p * 0.97f, total, received)
            }
            doneBytes += f.length()
            f
        }
        dao.progress(id, 0.98f, DownloadEntity.MERGING, total)
        val audioFile = entity.audioOnly
        val ext = if (audioFile) "m4a" else "mp4"
        val mime = if (audioFile) "audio/mp4" else "video/mp4"
        val merged = File(work, "out.$ext")
        withContext(Dispatchers.IO) { if (muxed != null) files[0].copyTo(merged, overwrite = true) else mux(files, merged) }
        val label = when {
            audioFile -> "Audio • ${audio?.bitrate?.div(1000) ?: 128} kbps"
            muxed != null -> "${muxed.height}p"
            else -> "${minOf(video!!.width, video.height)}p"
        }
        return Made(merged, DownloadRepository.sanitize(details.title) + " [" + details.id + "].$ext", mime, label)
    }

    /** Progress from yt-dlp, which reports on its own thread. */
    private fun report(entity: DownloadEntity, p: Float) {
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 500) return
        lastUpdate = now
        container.scope.launch {
            // Finished or removed in the meantime: leave the row alone.
            if (!isStopped && dao.get(entity.id)?.status in setOf(DownloadEntity.RUNNING, DownloadEntity.MERGING)) {
                dao.progress(entity.id, p, if (p >= 0.97f) DownloadEntity.MERGING else DownloadEntity.RUNNING, 0)
                setForegroundSafely(entity, p)
            }
        }
    }

    @Volatile private var lastUpdate = 0L
    private val meter = SpeedMeter()
    private suspend fun updateProgress(entity: DownloadEntity, p: Float, total: Long, received: Long) {
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 500) return
        lastUpdate = now
        container.downloads.setPace(entity.id, meter.add(received, total, android.os.SystemClock.elapsedRealtime()))
        dao.progress(entity.id, p, DownloadEntity.RUNNING, total)
        setForegroundSafely(entity, p)
    }

    private fun pickAudio(list: List<MediaStream>): MediaStream? {
        val mp4 = list.filter { it.mimeType.contains("mp4") && it.codec.startsWith("mp4a") }
        return (mp4.filter { it.isOriginalAudio }.ifEmpty { mp4 }).maxByOrNull { it.bitrate }
    }

    private fun pickVideo(list: List<MediaStream>, quality: Int): MediaStream? {
        val h264 = list.filter { it.codec.startsWith("avc1") }
        fun q(s: MediaStream) = minOf(s.width, s.height)
        return h264.filter { q(it) <= quality }.maxWithOrNull(compareBy({ q(it) }, { it.fps }))
            ?: h264.minByOrNull { q(it) }
    }

    /** Several connections when the length is known; otherwise one, range after range. */
    private suspend fun fetch(s: MediaStream, out: File, onProgress: suspend (Long) -> Unit) = withContext(Dispatchers.IO) {
        if (s.contentLength > 0) return@withContext RangeFetch.fetch(Http.mediaClient, s.url, s.contentLength, out, onProgress = onProgress)
        val chunk = RangeFetch.CHUNK
        var pos = 0L
        FileOutputStream(out).use { fos ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val req = Request.Builder().url(s.url).header("Range", "bytes=$pos-${pos + chunk - 1}").header("User-Agent", Http.BROWSER_UA).build()
                var got = 0L
                var wholeResponse = false
                var expected = -1L
                var resourceSize = -1L
                Http.mediaClient.newCall(req).execute().use { r ->
                    if (r.code == 416 && pos > 0) return@withContext
                    if (!r.isSuccessful) throw IOException("Server answered HTTP ${r.code}")
                    wholeResponse = r.code == 200
                    if (wholeResponse && pos != 0L) throw IOException("Server stopped honoring ranges")
                    if (r.code == 206) {
                        val range = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""").matchEntire(r.header("Content-Range").orEmpty())
                            ?: throw IOException("Missing byte range")
                        val start = range.groupValues[1].toLongOrNull()
                        val end = range.groupValues[2].toLongOrNull()
                        resourceSize = range.groupValues[3].toLongOrNull() ?: -1L
                        if (start != pos || end == null || end < pos || end - pos >= chunk ||
                            (resourceSize >= 0 && end >= resourceSize)) throw IOException("Unexpected byte range")
                        expected = end - pos + 1
                    } else if (!wholeResponse) throw IOException("Unexpected download response")
                    r.body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            fos.write(buf, 0, n)
                            got += n
                            pos += n
                            onProgress(pos)
                        }
                    }
                }
                if (got == 0L && pos == 0L) throw IOException("The download stopped before it was complete")
                if (expected >= 0 && got != expected) throw IOException("Truncated download range")
                if (wholeResponse || pos == resourceSize || got == 0L) break
            }
        }
    }

    private fun mux(inputs: List<File>, out: File) {
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val extractors = mutableListOf<Pair<MediaExtractor, Int>>()
        try {
            for (f in inputs) {
                val ex = MediaExtractor().apply { setDataSource(f.absolutePath) }
                for (t in 0 until ex.trackCount) {
                    val fmt = ex.getTrackFormat(t)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        ex.selectTrack(t)
                        extractors += ex to muxer.addTrack(fmt)
                        break
                    }
                }
            }
            muxer.start()
            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            for ((ex, track) in extractors) {
                while (true) {
                    buffer.clear()
                    val size = ex.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.set(0, size, ex.sampleTime, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(track, buffer, info)
                    ex.advance()
                }
            }
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
            extractors.forEach { runCatching { it.first.release() } }
        }
    }

    /** Moves the finished file to the chosen folder or Downloads/BBM-Tube, or the app's own folder before Android 10. */
    private fun publish(file: File, name: String, mime: String): Pair<String?, String?> {
        val ctx = applicationContext
        val folder = container.settings.current.dlFolder
        if (folder.isNotEmpty()) try {
            if (!Folders.usable(ctx, folder)) throw IOException("The chosen folder can't be reached")
            return null to Folders.save(ctx, folder, file, name, mime).toString()
        } catch (e: Exception) {
            // A removed SD card or a full one is no reason to lose the file: it goes to the usual place.
            android.util.Log.w("DownloadWorker", "couldn't save to the chosen folder", e)
            misplaced = true
        }
        if (container.settings.current.dlPublicFolder && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = DownloadRepository.publicOutput(ctx, name, mime)
            if (uri != null) {
                try {
                    val os = ctx.contentResolver.openOutputStream(uri) ?: throw IOException("Couldn't write to the Downloads folder")
                    os.use { file.inputStream().use { input -> input.copyTo(it) } }
                } catch (e: Exception) {
                    ctx.contentResolver.delete(uri, null, null)
                    throw e
                }
                ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                return null to uri.toString()
            }
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir, "BBM-Tube").apply { mkdirs() }
        val dest = File(dir, name)
        file.copyTo(dest, overwrite = true)
        return dest.absolutePath to null
    }

    /** Whether the file went to the usual place because the chosen folder couldn't take it. */
    private var misplaced = false

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notifications.getNotificationChannel(CHANNEL) == null) {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        applicationContext, 1,
        Intent(applicationContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private suspend fun setForegroundSafely(e: DownloadEntity, p: Float) {
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(e.title)
            .setContentText(if (p >= 0.97f) "Finishing…" else "Downloading • ${(p * 100).toInt()}%")
            // Android 16 draws this as a live update, with the percentage in the status bar.
            .setStyle(NotificationCompat.ProgressStyle().setProgress((p * 100).toInt()).setProgressIndeterminate(p <= 0f))
            .setShortCriticalText("${(p * 100).toInt()}%")
            .setRequestPromotedOngoing(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .build()
        runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(e.id.toInt() + 1000, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(e.id.toInt() + 1000, n)
            setForeground(info)
        }
    }

    private fun notifyDone(e: DownloadEntity, ok: Boolean, error: String?) {
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(e.title)
            .setContentText(if (ok) (if (misplaced) "Saved to Download/BBM-Tube: the chosen folder couldn't be used" else "Download complete") else "Download failed${error?.let { ": $it" } ?: ""}")
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        runCatching { notifications.notify(e.id.toInt() + 5000, n) }
    }

    companion object {
        const val KEY_ID = "id"
        const val CHANNEL = "downloads"
        private val SIDE_FILES = setOf("jpg", "jpeg", "png", "webp", "vtt", "srt", "part", "ytdl", "json", "temp")
        private val MIMES = mapOf(
            "mp4" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime",
            "m4a" to "audio/mp4", "mp3" to "audio/mpeg", "opus" to "audio/ogg", "ogg" to "audio/ogg", "flac" to "audio/flac",
        )
    }
}
