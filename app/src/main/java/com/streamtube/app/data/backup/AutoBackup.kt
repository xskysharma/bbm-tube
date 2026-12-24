package com.streamtube.app.data.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.prefs.K
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Full backups made by themselves, in Download/BBM-Tube/Backups, where they outlive the app. */
object AutoBackup {
    private const val WORK = "auto-backup"
    private const val PREFIX = "bbm-tube-auto-"
    const val KEEP = 5

    /** [days] between backups; 0 turns them off. */
    fun schedule(context: Context, days: Int) {
        val wm = WorkManager.getInstance(context)
        if (days <= 0) { wm.cancelUniqueWork(WORK); return }
        val request = PeriodicWorkRequestBuilder<BackupWorker>(days.toLong(), TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun fileName(at: LocalDateTime) = PREFIX + at.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")) + ".json"

    /** Which of [names] to remove: all but the newest [KEEP]. Only files made here are considered. */
    fun outdated(names: List<String>): List<String> = names.filter { it.startsWith(PREFIX) }.sortedDescending().drop(KEEP)

    suspend fun run(context: Context, text: String) = withContext(Dispatchers.IO) {
        val name = fileName(LocalDateTime.now())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) save(context, name, text) else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "BBM-Tube/Backups").apply { mkdirs() }
            File(dir, name).writeText(text)
            outdated(dir.list().orEmpty().toList()).forEach { File(dir, it).delete() }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun save(context: Context, name: String, text: String) {
        val table = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val resolver = context.contentResolver
        val uri = resolver.insert(table, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/BBM-Tube/Backups")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }) ?: throw IOException("Couldn't create the backup file")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Couldn't write the backup file")).use { it.write(text.toByteArray()) }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        // Android shows an app only its own files here, so nobody else's can be touched.
        val mine = HashMap<String, Long>()
        resolver.query(table, arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME), "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("$PREFIX%"), null)?.use { c ->
            while (c.moveToNext()) mine[c.getString(1)] = c.getLong(0)
        }
        outdated(mine.keys.toList()).forEach { old -> resolver.delete(ContentUris.withAppendedId(table, mine.getValue(old)), null, null) }
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as StreamTubeApp).container
        return try {
            AutoBackup.run(applicationContext, FullBackup.export(c.db, c.settings))
            c.settings.set(K.lastAutoBackup, System.currentTimeMillis())
            Result.success()
        } catch (_: IOException) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
