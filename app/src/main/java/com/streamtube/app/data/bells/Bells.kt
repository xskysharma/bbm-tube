package com.streamtube.app.data.bells

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.streamtube.app.MainActivity
import com.streamtube.app.R
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.YouTubeRepository
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.Bell
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.ytdlp.DownloadPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.TimeUnit

/** Channels whose new uploads bring a notification. Checked from the phone, about once an hour. */
class Bells(private val context: Context, private val db: AppDatabase, private val yt: YouTubeRepository) {
    val all: Flow<List<Bell>> = db.bells().all()
    fun isOn(channelUrl: String): Flow<Boolean> = db.bells().isOn(channelUrl)

    suspend fun set(channelUrl: String, name: String, on: Boolean) {
        if (on) db.bells().upsert(Bell(channelUrl, name)) else db.bells().delete(channelUrl)
        schedule(db.bells().list().isNotEmpty())
    }

    /** Keeps the hourly check only while a bell is on. */
    fun schedule(needed: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!needed) { wm.cancelUniqueWork(WORK); return }
        val request = PeriodicWorkRequestBuilder<BellWorker>(1, TimeUnit.HOURS, 20, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Asks every belled channel's feed for uploads newer than the last one notified. */
    suspend fun check(): List<VideoItem> = coroutineScope {
        val gate = Semaphore(4)
        db.bells().list().map { bell ->
            async {
                gate.withPermit {
                    val feed = try { yt.channelFeed(bell.channelUrl) } catch (e: CancellationException) { throw e } catch (_: Exception) { return@withPermit emptyList() }
                    val fresh = newUploads(feed, bell.lastUploadAt)
                    if (fresh.isEmpty()) return@withPermit fresh
                    db.bells().setLast(bell.channelUrl, fresh.maxOf { it.uploadedAt ?: 0 })
                    fresh.forEach { notify(it, bell) }
                    fresh
                }
            }
        }.awaitAll().flatten()
    }

    private suspend fun notify(v: VideoItem, bell: Bell) {
        val manager = NotificationManagerCompat.from(context)
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "New videos", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Uploads from channels whose bell is on" }
        )
        val open = PendingIntent.getActivity(
            context, v.id.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(v.url), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val picture = runCatching {
            val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(v.thumbnail).allowHardware(false).size(960, 540).build())
            (r as? SuccessResult)?.image?.asDrawable(context.resources)?.toBitmap()
        }.getOrNull()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(bell.name.ifBlank { v.channelName })
            .setContentText(v.title)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setWhen(v.uploadedAt ?: System.currentTimeMillis())
            .setShowWhen(true)
            .apply {
                if (picture != null) {
                    setLargeIcon(picture)
                    setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as android.graphics.Bitmap?).setSummaryText(v.title))
                } else setStyle(NotificationCompat.BigTextStyle().bigText(v.title))
            }
            .build()
        manager.notify(v.id.hashCode(), n)
    }

    companion object {
        private const val WORK = "bells"
        private const val CHANNEL = "new_videos"

        /** Uploads after [since], oldest first. A premiere counts once it has started. */
        internal fun newUploads(feed: List<VideoItem>, since: Long, now: Long = System.currentTimeMillis()): List<VideoItem> =
            feed.filter { val t = it.uploadedAt ?: 0; t > since && t <= now }.sortedBy { it.uploadedAt }.takeLast(5)
    }
}

class BellWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as StreamTubeApp).container
        val fresh = c.bells.check()
        val s = c.settings.current
        if (s.dlNewUploads) c.downloads.enqueueAll(fresh.filter { !it.isLive }, DownloadPlan.usual(s))
        return Result.success()
    }
}
