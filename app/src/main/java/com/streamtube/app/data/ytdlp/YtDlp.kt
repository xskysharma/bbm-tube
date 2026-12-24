package com.streamtube.app.data.ytdlp

import android.content.Context
import com.streamtube.app.data.net.NetworkOptions
import com.streamtube.app.data.account.AccountRepository
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.prefs.SettingsRepository
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.IOException
import java.util.UUID

/** What the engine is doing, for Settings. */
data class EngineState(val version: String? = null, val updating: Boolean = false, val message: String? = null)

/**
 * yt-dlp itself (with its own Python, FFmpeg and QuickJS) running on the phone. It does three jobs:
 * a second opinion when the built-in extractor can't play a video, high quality downloads, and
 * videos from the other sites it supports. It updates itself from yt-dlp's GitHub releases, so a
 * change on YouTube's side is fixed without a new version of this app.
 */
class YtDlp(
    private val context: Context,
    private val settings: SettingsRepository,
    private val account: AccountRepository,
) {
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val lock = Mutex()
    @Volatile private var ready = false

    /** Unpacks the engine the first time (a few seconds), then costs nothing. */
    suspend fun ensureReady() {
        if (ready) return
        lock.withLock {
            if (ready) return
            withContext(Dispatchers.IO) {
                // Left behind if Android stopped the app in the middle of a run.
                context.noBackupFilesDir.listFiles { f -> f.name.startsWith("cookies-") }?.forEach { it.delete() }
                YoutubeDL.init(context)
                FFmpeg.init(context)
            }
            ready = true
            _state.value = _state.value.copy(version = installedVersion())
        }
    }

    private fun installedVersion(): String? =
        runCatching { YoutubeDL.versionName(context) ?: YoutubeDL.version(context) }.getOrNull() ?: BUNDLED

    /** Fetches the newest yt-dlp. Returns true when a newer one was installed. */
    suspend fun update(): Boolean {
        ensureReady()
        _state.value = _state.value.copy(updating = true, message = null)
        return try {
            val channel = if (settings.current.ytdlpNightly) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
            val status = withContext(Dispatchers.IO) { YoutubeDL.updateYoutubeDL(context, channel) }
            settings.set(K.ytdlpCheckedAt, System.currentTimeMillis())
            val changed = status == YoutubeDL.UpdateStatus.DONE
            _state.value = EngineState(installedVersion(), message = if (changed) "Updated" else "Up to date")
            changed
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(updating = false)
            throw e
        } catch (e: Exception) {
            _state.value = _state.value.copy(updating = false, message = "Update failed: ${cleanError(e.message)}")
            false
        }
    }

    /** Updates when the last check was over a day ago. */
    suspend fun updateIfStale() {
        val s = settings.current
        if (!s.ytdlpAutoUpdate || System.currentTimeMillis() - s.ytdlpCheckedAt < DAY) return
        update()
    }

    /** yt-dlp's full description of [url], as JSON. */
    suspend fun info(url: String): JsonElement {
        val out = run(url) {
            addOption("--dump-single-json")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--skip-download")
        }
        val line = out.lineSequence().lastOrNull { it.startsWith("{") } ?: throw IOException("yt-dlp gave no answer for this video")
        return json.parseToJsonElement(line)
    }

    /** Runs yt-dlp on [url]. Cancelling the coroutine stops the process. */
    suspend fun run(
        url: String,
        onProgress: ((percent: Float, etaSec: Long, line: String) -> Unit)? = null,
        options: YoutubeDLRequest.() -> Unit,
    ): String {
        ensureReady()
        val id = UUID.randomUUID().toString()
        val cookies = writeCookies(id, url)
        try {
            val request = YoutubeDLRequest(url).apply {
                networkOptions(settings.current)
                cookies?.let { addOption("--cookies", it.absolutePath) }
                options()
            }
            return runInterruptible(Dispatchers.IO) { YoutubeDL.execute(request, id, onProgress).out }
        } catch (e: YoutubeDL.CanceledException) {
            throw CancellationException("Cancelled")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IOException(cleanError(e.message), e)
        } finally {
            YoutubeDL.destroyProcessById(id)
            cookies?.delete()
        }
    }

    private fun YoutubeDLRequest.networkOptions(s: AppSettings) {
        if (s.ipv4Only) addOption("--force-ipv4")
        val login = NetworkOptions.proxyUser.takeIf { it.isNotEmpty() }?.let { "${android.net.Uri.encode(it)}:${android.net.Uri.encode(NetworkOptions.proxyPassword)}@" }.orEmpty()
        if (s.proxyHost.isNotBlank() && s.proxyPort in 1..65535) when (s.proxyType) {
            "http" -> addOption("--proxy", "http://$login${s.proxyHost}:${s.proxyPort}")
            "socks" -> addOption("--proxy", "socks5h://$login${s.proxyHost}:${s.proxyPort}")
        }
    }

    /** The browser sign-in's cookies, only for YouTube, in a private file that lives as long as the run. */
    private fun writeCookies(id: String, url: String): File? {
        if (!isYouTube(url)) return null
        val auth = account.webAuth() ?: return null
        return File(context.noBackupFilesDir, "cookies-$id.txt").apply { writeText(cookieFile(auth.cookies)) }
    }

    companion object {
        /** The release in res/raw/ytdlp (from yt-dlp's GitHub, checksum checked), used until the first update. */
        const val BUNDLED = "2026.12.12"
        private const val DAY = 86_400_000L
        internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun isYouTube(url: String): Boolean {
            val host = url.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase()
            return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
        }

        /** Netscape cookies.txt, the format yt-dlp reads. */
        internal fun cookieFile(cookies: Map<String, String>): String = buildString {
            append("# Netscape HTTP Cookie File\n")
            for ((name, value) in cookies) {
                if (name.any { it == '\t' || it == '\n' } || value.any { it == '\t' || it == '\n' }) continue
                append(".youtube.com\tTRUE\t/\tTRUE\t2147483647\t").append(name).append('\t').append(value).append('\n')
            }
        }

        /** The last ERROR line of yt-dlp's output, without its prefix and its bug-report footer. */
        internal fun cleanError(raw: String?): String {
            val line = raw.orEmpty().lineSequence().lastOrNull { it.startsWith("ERROR:") } ?: raw.orEmpty().lineSequence().lastOrNull { it.isNotBlank() }.orEmpty()
            return line.removePrefix("ERROR:").trim()
                .replace(Regex("^\\[[^]]+]\\s*[\\w-]+:\\s*"), "")
                .substringBefore("; please report this issue")
                .substringBefore(". Use --cookies")
                .take(240)
                .ifBlank { "yt-dlp couldn't read this link" }
        }
    }
}
