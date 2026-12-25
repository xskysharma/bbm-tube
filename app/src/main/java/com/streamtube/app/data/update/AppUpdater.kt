package com.streamtube.app.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.streamtube.app.BuildConfig
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.net.Http
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.prefs.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** One thing that is new: a few words, and a line about it if there is one. */
data class Change(val title: String, val text: String)

/** [notes] is the release's text as it stands on GitHub, in Markdown. */
data class AppRelease(val version: String, val notes: String, val apkName: String, val apkUrl: String, val apkSize: Long, val sha256: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class Installing(val release: AppRelease) : UpdateState
    data class Error(val message: String, val release: AppRelease? = null) : UpdateState
}

/**
 * Updates the app from the GitHub releases of the repository picked in Settings › About.
 *
 * A file is installed only when its SHA-256 is the one GitHub gives, it is this very app, it is
 * newer, and it carries the same signature as the app that is running.
 */
class AppUpdater(private val context: Context, private val scope: CoroutineScope, private val settings: SettingsRepository) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val _dialog = MutableStateFlow(false)
    val dialog: StateFlow<Boolean> = _dialog.asStateFlow()
    private val dir = File(context.cacheDir, "updates")

    val repo: String get() = cleanRepo(settings.current.updateRepo) ?: cleanRepo(BuildConfig.UPDATE_REPO).orEmpty()
    private val busy get() = _state.value.let { it is UpdateState.Checking || it is UpdateState.Downloading || it is UpdateState.Installing }

    fun showDialog(on: Boolean) { _dialog.value = on }

    /** Waiting for the user to let BBM-Tube install apps, on Android's own page. */
    private var waiting: AppRelease? = null
    private var lookedAt = 0L

    /**
     * The quiet check each time the app is opened, so a new version is offered straight away. Coming
     * back within a quarter of an hour doesn't ask GitHub again, which answers 60 questions an hour.
     */
    suspend fun opened() {
        waiting?.let { r ->
            waiting = null
            if (context.packageManager.canRequestPackageInstalls()) { install(r); return }
        }
        if (!settings.current.checkUpdates || repo.isEmpty() || BuildConfig.DEBUG) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lookedAt != 0L && now - lookedAt < 15 * 60_000L) return
        lookedAt = now
        check(manual = false)
        // Without a connection, the next time the app is opened counts again.
        if (_state.value is UpdateState.Idle) lookedAt = 0L
    }

    suspend fun check(manual: Boolean) {
        if (busy) return
        if (repo.isEmpty()) { _state.value = UpdateState.Error("Set the update source first"); return }
        _state.value = UpdateState.Checking
        try {
            val found = withContext(Dispatchers.IO) { latest(repo) }
            settings.set(K.updateCheckedAt, System.currentTimeMillis())
            if (found == null) _state.value = UpdateState.UpToDate
            else { _state.value = UpdateState.Available(found); _dialog.value = true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = if (manual) UpdateState.Error(e.message ?: "Couldn't check for updates") else UpdateState.Idle
        }
    }

    fun install(release: AppRelease) {
        if (busy) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            // Android asks once whether BBM-Tube may install apps; the update goes on when the user comes back.
            waiting = release
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        _state.value = UpdateState.Downloading(release, 0f)
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = download(release)
                    verify(file)
                    _state.value = UpdateState.Installing(release)
                    handOver(file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState.Error(e.message ?: "The update couldn't be downloaded", release)
            }
        }
    }

    /** Android's answer about an install; success restarts the app, so only the rest gets here. */
    internal fun installFailed(message: String?, cancelled: Boolean) {
        val release = (_state.value as? UpdateState.Installing)?.release
        _state.value = if (cancelled && release != null) UpdateState.Available(release)
        else UpdateState.Error(message ?: "Android couldn't install the update", release)
    }

    private fun latest(repo: String): AppRelease? {
        val req = Request.Builder().url("https://api.github.com/repos/$repo/releases?per_page=15")
            .header("Accept", "application/vnd.github+json").header("User-Agent", "BBM-Tube").build()
        val body = Http.client.newCall(req).execute().use { r ->
            if (r.code == 404) error("There is no public repository called $repo")
            if (!r.isSuccessful) error("GitHub answered with HTTP ${r.code}")
            r.body.string()
        }
        return pick(body, repo, BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList(), BuildConfig.TELEVISION)
    }

    private fun download(release: AppRelease): File {
        dir.deleteRecursively()
        dir.mkdirs()
        val maxBytes = 512L * 1024 * 1024
        if (release.apkSize !in 1..maxBytes) error("Invalid update size")
        val dest = File(dir, "update.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        Http.mediaClient.newCall(Request.Builder().url(release.apkUrl).header("User-Agent", "BBM-Tube").build()).execute().use { r ->
            if (!r.isSuccessful) error("The download failed (HTTP ${r.code})")
            if (!r.request.url.isHttps) error("Insecure update redirect")
            var written = 0L
            var shown = 0
            dest.outputStream().use { out ->
                r.body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n > release.apkSize - written) error("Update exceeds its expected size")
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        written += n
                        val pct = if (release.apkSize > 0) (written * 100 / release.apkSize).toInt() else 0
                        if (pct != shown) { shown = pct; _state.value = UpdateState.Downloading(release, pct / 100f) }
                    }
                }
            }
        }
        if (dest.length() != release.apkSize || digest.digest().joinToString("") { "%02x".format(it) } != release.sha256) {
            dest.delete()
            error("The download is damaged: its checksum doesn't match")
        }
        return dest
    }

    /** Android refuses a file with another signature too; checking first gives a clear reason. */
    private fun verify(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val theirs = pm.getPackageArchiveInfo(file.path, flags)
        val ours = pm.getPackageInfo(context.packageName, flags)
        val problem = problemWith(
            theirs?.packageName, theirs?.let(PackageInfoCompat::getLongVersionCode) ?: 0, theirs?.let(::signers).orEmpty(),
            ours.packageName, PackageInfoCompat.getLongVersionCode(ours), signers(ours),
        )
        if (problem != null) { file.delete(); error(problem) }
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures).orEmpty()
            .map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()

    private fun handOver(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            // Ask Android to confirm each install, even when the installer is this app.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("bbm-tube", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val done = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), mutable or PendingIntent.FLAG_UPDATE_CURRENT)
                session.commit(done.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        } finally {
            dir.deleteRecursively()
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** "owner/name" from that or from a github.com link; null when it is neither. */
        internal fun cleanRepo(text: String): String? =
            Regex("^(?:https?://)?(?:www\\.)?(?:github\\.com/)?([A-Za-z0-9-]+/[A-Za-z0-9._-]+?)(?:\\.git)?(?:/.*)?$").find(text.trim())?.groupValues?.get(1)

        /** The newest finished release above [current] with an APK for this phone. */
        internal fun pick(body: String, repo: String, current: String, abis: List<String>, television: Boolean = false): AppRelease? =
            json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
                val o = e.jsonObject
                if (o.flag("draft") || o.flag("prerelease")) null else apkOf(o, repo, abis, television)
            }.filter { compareVersions(it.version, current) > 0 }.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }

        private fun JsonObject.flag(key: String) = this[key]?.jsonPrimitive?.booleanOrNull == true
        private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull

        private val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        private fun apkOf(release: JsonObject, repo: String, abis: List<String>, television: Boolean): AppRelease? {
            val tag = release.text("tag_name") ?: return null
            val apks = (release["assets"] as? JsonArray).orEmpty().map { it.jsonObject }.filter { a ->
                val name = a.text("name").orEmpty()
                val made = ABIS.firstOrNull { name.contains(it) }
                name.endsWith(".apk", true) && name.contains("Android-TV", true) == television && (made == null || made in abis) &&
                    a.text("browser_download_url").orEmpty().startsWith("https://github.com/$repo/releases/download/", true)
            }
            val a = apks.minByOrNull { x -> abis.indexOfFirst { x.text("name").orEmpty().contains(it) }.let { if (it < 0) 99 else it } } ?: return null
            // GitHub works out this checksum itself for every uploaded file.
            val sha = a.text("digest")?.removePrefix("sha256:")?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return null
            val name = a.text("name").orEmpty()
            return AppRelease(
                version = VERSION.find(name)?.value ?: VERSION.find(tag)?.value ?: return null,
                notes = release.text("body").orEmpty(),
                apkName = name, apkUrl = a.text("browser_download_url").orEmpty(),
                apkSize = a["size"]?.jsonPrimitive?.longOrNull ?: 0, sha256 = sha,
            )
        }

        private val VERSION = Regex("\\d+\\.\\d+\\.\\d+")

        internal fun compareVersions(a: String, b: String): Int {
            fun parts(v: String) = v.trim().trimStart('v', 'V').substringBefore('-').split('.').map { it.toLongOrNull() ?: 0 }
            val x = parts(a)
            val y = parts(b)
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }

        /** Why a downloaded file can't be used, or null when it can. */
        internal fun problemWith(pkg: String?, code: Long, signers: Set<String>, ourPkg: String, ourCode: Long, ourSigners: Set<String>): String? = when {
            pkg == null -> "The download isn't an Android app"
            pkg != ourPkg -> "The download is a different app ($pkg)"
            signers.isEmpty() || signers != ourSigners -> "The update isn't signed with this app's key, so it wasn't installed"
            code <= ourCode -> "The download isn't newer than this version"
            else -> null
        }

        private val CREDIT = Regex("(developed|maintained|created|made|built|designed|released|published) (and \\w+ )?by|copyright|\u00a9|not affiliated|star(ring)? the repo", RegexOption.IGNORE_CASE)

        /**
         * The changes alone, from the release's Markdown: the points under "What's new", or every point, or the
         * lines as they are. Who made the app, download tables and other parts of the page don't belong here.
         */
        internal fun changes(markdown: String): List<Change> {
            val lines = markdown.lines().map { it.trim() }
            val from = lines.indexOfFirst { it.replace('\u2019', '\'').replace(Regex("^#+ *"), "").startsWith("what's new", true) }
            val level = lines.getOrNull(from)?.takeWhile { it == '#' }?.length ?: 0
            val part = if (from < 0) lines else lines.drop(from + 1).let { rest ->
                if (level == 0) rest.takeWhile { it.isBlank() || point(it) != null } else rest.takeWhile { l -> l.takeWhile { it == '#' }.length.let { it == 0 || it > level } }
            }
            val points = part.mapNotNull(::point).ifEmpty { lines.mapNotNull(::point) }
                .ifEmpty { lines.filterNot { it.isBlank() || it[0] in "#|<>-" } }
            return points.filterNot { CREDIT.containsMatchIn(it) }.map(::change).filter { it.title.isNotBlank() }
        }

        private fun point(line: String): String? = Regex("^[-*\u2022] +(.+)").find(line)?.groupValues?.get(1)

        /** "**Smoother player:** it follows your finger" and "Smoother player. It follows..." are a title and a line under it. */
        private fun change(point: String): Change {
            val plain = point.replace(Regex("<[^>]+>"), "").replace("**", "").replace("`", "").replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1").trim()
            val cut = Regex("(?<=[^.\\d])[:.] +(?=\\S)").find(plain)?.takeIf { it.range.first in 3..60 }
            return if (cut == null) Change(plain, "") else Change(plain.substring(0, cut.range.first), plain.substring(cut.range.last + 1).replaceFirstChar { it.uppercase() })
        }
    }
}

/** Gets Android's answer to an install, and opens its question when it has one. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as StreamTubeApp).container.updater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> updater.installFailed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), status == PackageInstaller.STATUS_FAILURE_ABORTED)
        }
    }
}
