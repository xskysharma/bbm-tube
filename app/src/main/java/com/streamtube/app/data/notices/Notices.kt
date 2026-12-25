package com.streamtube.app.data.notices

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.streamtube.app.MainActivity
import com.streamtube.app.R
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.db.Notice
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.data.prefs.SettingsRepository
import com.streamtube.app.data.ytdlp.DownloadPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Everything BBM-Tube has to tell: new videos, finished downloads and new versions. Each is kept in the
 * notification centre, and shown by Android as well when its kind is switched on in Settings.
 */
class Notices(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {
    val all: Flow<List<Notice>> = db.notices().all()
    val unread: Flow<Int> = db.notices().unread()
    private val tray get() = NotificationManagerCompat.from(context)

    suspend fun read(id: String) { db.notices().read(id); drop(id) }
    suspend fun readAll() { db.notices().readAll(); clearTray() }
    suspend fun remove(id: String) { db.notices().delete(id); drop(id) }
    suspend fun putBack(list: List<Notice>) = db.notices().upsertAll(list)
    suspend fun clear() { db.notices().clear(); clearTray() }

    /** The heading over several new videos goes with the last of them. */
    private fun drop(id: String) {
        tray.cancel(id, ID)
        runCatching { if (tray.activeNotifications.none { it.notification.group == VIDEOS && it.tag != VIDEOS && it.tag != id }) tray.cancel(VIDEOS, ID) }
    }

    /** Only what lies in the shade by a name of ours: the player and running downloads stay. */
    private fun clearTray() {
        runCatching { tray.activeNotifications.filter { it.tag != null && it.id == ID }.forEach { tray.cancel(it.tag, ID) } }
    }

    /** New uploads, with the channel each came from. One is a card of its own; several make one sound together. */
    suspend fun videos(found: List<Pair<VideoItem, String>>) {
        if (found.isEmpty()) return
        val s = settings.current
        val fresh = found.map { (v, from) ->
            Notice("v:" + v.id, Notice.VIDEO, v.title, from.ifBlank { v.channelName }, v.thumbnail, v.url, v.channelUrl, v.uploadedAt ?: System.currentTimeMillis()) to v
        }.filter { (n, _) -> db.notices().add(n) }
        db.notices().trim(KEEP)
        if (!s.noticeVideos || !allowed()) return
        channels(context)
        val several = fresh.size > 1
        fresh.takeLast(8).forEach { (n, v) ->
            val picture = if (s.noticePictures) picture(v.thumbnail) else null
            post(n.id, base(VIDEOS, n, s).apply {
                setCategory(NotificationCompat.CATEGORY_SOCIAL)
                // The channel's name on top, as other apps put the sender.
                setContentTitle(n.text); setContentText(n.title)
                setGroup(VIDEOS)
                if (several) setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                if (picture != null) {
                    setLargeIcon(picture)
                    setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?).setSummaryText(n.title))
                } else setStyle(NotificationCompat.BigTextStyle().bigText(n.title))
                addAction(0, "Watch later", answer(LATER, n))
                addAction(0, "Download", answer(DOWNLOAD, n))
                if (n.channelUrl.isNotBlank()) addAction(0, "Mute channel", answer(MUTE, n))
            })
        }
        val shown = runCatching { tray.activeNotifications.count { it.notification.group == VIDEOS && it.tag != VIDEOS } }.getOrDefault(fresh.size)
        if (several || shown > 1) post(VIDEOS, NotificationCompat.Builder(context, VIDEOS)
            .setSmallIcon(R.drawable.ic_notification).setGroup(VIDEOS).setGroupSummary(true).setAutoCancel(true)
            .setGroupAlertBehavior(if (several) NotificationCompat.GROUP_ALERT_SUMMARY else NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(quiet(s) || !several)
            .setContentTitle("New videos").setContentText(fresh.joinToString(", ") { it.first.text }.take(120))
            .setStyle(NotificationCompat.InboxStyle().also { style -> fresh.takeLast(6).forEach { style.addLine("${it.first.text}: ${it.first.title}") } })
            .setContentIntent(open(CENTRE, null)))
    }

    /** A download that ended. [note] says what is unusual about it, or why it failed. */
    suspend fun download(e: DownloadEntity, ok: Boolean, note: String?) {
        val s = settings.current
        val n = Notice("d:${e.id}", if (ok) Notice.DOWNLOAD else Notice.FAILED, e.title, note ?: if (ok) "Ready to watch offline" else "The download failed", e.thumbnail, "streamtube://open/downloads", "", System.currentTimeMillis())
        db.notices().upsertAll(listOf(n)); db.notices().trim(KEEP)
        if (!s.noticeDownloads || !allowed()) return
        channels(context)
        post(n.id, base(DONE, n, s).apply {
            // Seen on the page already, while the app is open.
            if (inFront()) setSilent(true)
            setContentTitle(if (ok) "Download finished" else "Download failed")
            setContentText(if (ok && note == null) e.title else "${e.title}: ${n.text}")
            setStyle(NotificationCompat.BigTextStyle().bigText(if (ok && note == null) e.title else "${e.title}\n${n.text}"))
            setCategory(if (ok) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_ERROR)
            if (!ok) addAction(0, "Try again", answer(RETRY, n))
        })
    }

    /** A new version: found, or ([ready]) already here and waiting to be installed. */
    suspend fun update(version: String, ready: Boolean) {
        val s = settings.current
        val n = Notice("u:$version", Notice.UPDATE, "BBM-Tube $version", if (ready) "Downloaded and checked. Open to install it" else "A new version is ready to download", "", UPDATE, "", System.currentTimeMillis())
        // Told once when it is out, and once when it is here.
        if (db.notices().get(n.id)?.text == n.text) return
        db.notices().upsertAll(listOf(n))
        // Open on the screen, the app says it itself.
        if (!s.noticeUpdates || !allowed() || inFront()) return
        channels(context)
        post(n.id, base(UPDATES, n, s).setContentTitle(if (ready) "BBM-Tube $version is ready" else "BBM-Tube $version is out")
            .setContentText(if (ready) "Tap to install. Your library stays" else "Tap to see what is new"))
    }

    /** This is the newest version: older news about it goes. */
    suspend fun upToDate() = db.notices().updates().forEach { remove(it) }

    /** Android's own question about an install, which may only open by itself while the app is in front. */
    fun askToInstall(question: Intent) {
        if (!allowed()) return
        channels(context)
        val tap = PendingIntent.getActivity(context, 77, question, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        post(INSTALL, NotificationCompat.Builder(context, UPDATES).setSmallIcon(R.drawable.ic_notification).setAutoCancel(true)
            .setContentTitle("Finish the BBM-Tube update").setContentText("Tap and choose Update").setContentIntent(tap))
    }

    fun installAsked() = tray.cancel(INSTALL, ID)

    /** From Settings: shows what a notification looks and sounds like now. False when Android holds it back. */
    fun test(): Boolean {
        channels(context)
        if (!shows(VIDEOS)) return false
        post("test", NotificationCompat.Builder(context, VIDEOS).setSmallIcon(R.drawable.ic_notification).setAutoCancel(true)
            .setContentTitle("BBM-Tube").setContentText("Notifications work").setSilent(quiet(settings.current)).setContentIntent(open(CENTRE, null)))
        return true
    }

    fun quietNow() = quiet(settings.current)

    /** Whether Android shows this kind: each has a switch of its own there. */
    fun shows(channel: String): Boolean {
        if (!allowed()) return false
        val ch = tray.getNotificationChannel(channel) ?: return true
        if (ch.importance == NotificationManager.IMPORTANCE_NONE) return false
        return Build.VERSION.SDK_INT < 28 || ch.group?.let { tray.getNotificationChannelGroup(it)?.isBlocked } != true
    }

    /** The kinds that are switched off in Android's own settings. */
    fun blockedKinds(): List<String> = listOfNotNull("New videos".takeUnless { shows(VIDEOS) }, "Finished downloads".takeUnless { shows(DONE) }, "App updates".takeUnless { shows(UPDATES) })

    fun allowed(): Boolean = tray.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun base(channel: String, n: Notice, s: AppSettings) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification).setAutoCancel(true).setWhen(n.at).setShowWhen(true)
        .setSilent(quiet(s)).setContentIntent(open(n.link, n.id))

    private fun post(tag: String, b: NotificationCompat.Builder) { runCatching { @Suppress("MissingPermission") tray.notify(tag, ID, b.build()) } }

    private fun open(link: String, notice: String?) = PendingIntent.getActivity(
        context, (notice ?: link).hashCode(),
        Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (notice != null) putExtra(MainActivity.EXTRA_NOTICE, notice) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun answer(what: String, n: Notice) = answer(context, what, n.id)

    /** The thumbnail, or null when it takes too long: the news itself doesn't wait for it. */
    private suspend fun picture(url: String): Bitmap? {
        if (url.isBlank()) return null
        val r = kotlinx.coroutines.withTimeoutOrNull(8_000) { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).allowHardware(false).size(960, 540).build()) }
        return (r as? SuccessResult)?.image?.asDrawable(context.resources)?.toBitmap()
    }

    companion object {
        const val VIDEOS = "new_videos"
        const val DONE = "downloads_done"
        const val UPDATES = "updates"
        const val PROGRESS = "downloads"
        const val CENTRE = "streamtube://open/notifications"
        const val UPDATE = "streamtube://open/update"
        private const val INSTALL = "install"
        private const val ID = 1
        private const val KEEP = 200

        const val LATER = "later"
        const val DOWNLOAD = "download"
        const val MUTE = "mute"
        const val RETRY = "retry"
        const val PAUSE = "pause"

        /** A button in the shade, handled without opening the app. */
        fun answer(context: Context, what: String, notice: String): PendingIntent = PendingIntent.getBroadcast(
            context, (what + notice).hashCode(), Intent(context, NoticeReceiver::class.java).setAction(what).putExtra("notice", notice),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Android's own page has one switch, sound and look for each of these. */
        fun channels(context: Context) {
            val m = context.getSystemService(NotificationManager::class.java)
            m.createNotificationChannelGroup(NotificationChannelGroup("watch", "Videos"))
            m.createNotificationChannelGroup(NotificationChannelGroup("app", "Downloads and app"))
            fun make(id: String, name: String, about: String, group: String, importance: Int, badge: Boolean = true) =
                NotificationChannel(id, name, importance).apply { description = about; this.group = group; setShowBadge(badge) }
            m.createNotificationChannels(listOf(
                make(VIDEOS, "New videos", "Uploads from channels whose bell is on", "watch", NotificationManager.IMPORTANCE_DEFAULT),
                make(DONE, "Finished downloads", "When a file is ready, or couldn't be saved", "app", NotificationManager.IMPORTANCE_DEFAULT),
                make(PROGRESS, "Downloads under way", "Progress of videos and app updates", "app", NotificationManager.IMPORTANCE_LOW, badge = false),
                make(UPDATES, "App updates", "When a new version of BBM-Tube is out", "app", NotificationManager.IMPORTANCE_DEFAULT),
            ))
        }

        /** Whether [hour] lies in the quiet hours, which usually run past midnight. */
        internal fun quietAt(hour: Int, from: Int, to: Int): Boolean = if (from == to) false else if (from < to) hour in from until to else hour >= from || hour < to

        private fun quiet(s: AppSettings) = s.quietHours && quietAt(Calendar.getInstance().get(Calendar.HOUR_OF_DAY), s.quietFrom, s.quietTo)

        internal fun inFront() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }
}

/** The buttons on notifications. */
class NoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val what = intent.action ?: return
        val id = intent.getStringExtra("notice") ?: return
        val c = (context.applicationContext as StreamTubeApp).container
        val pending = goAsync()
        c.scope.launch {
            try { answer(c, what, id) } finally { pending.finish() }
        }
    }

    private suspend fun answer(c: com.streamtube.app.AppContainer, what: String, id: String) {
        val download = id.removePrefix("d:").toLongOrNull()?.let { c.db.downloads().get(it) }
        when (what) {
            Notices.PAUSE -> { download?.let { c.downloads.pause(it) }; return }
            Notices.RETRY -> download?.takeIf { it.status == DownloadEntity.FAILED }?.let { c.downloads.retry(it) }
            else -> {
                val n = c.db.notices().get(id)
                if (n != null) when (what) {
                    Notices.LATER -> c.library.addToPlaylist(AppDatabase.WATCH_LATER, n.toVideo())
                    Notices.DOWNLOAD -> c.downloads.enqueueAll(listOf(n.toVideo()), DownloadPlan.usual(c.settings.current))
                    Notices.MUTE -> c.bells.set(n.channelUrl, n.text, false)
                }
            }
        }
        c.notices.read(id)
    }
}
