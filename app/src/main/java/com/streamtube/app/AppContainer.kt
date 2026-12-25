package com.streamtube.app

import android.content.Context
import com.streamtube.app.data.FeedRepository
import com.streamtube.app.data.LibraryRepository
import com.streamtube.app.data.YouTubeRepository
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.net.NetworkOptions
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.prefs.SettingsRepository
import com.streamtube.app.data.services.DeArrow
import com.streamtube.app.data.services.ReturnYouTubeDislike
import com.streamtube.app.data.services.SponsorBlock
import com.streamtube.app.download.DownloadRepository
import com.streamtube.app.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Hand-wired dependencies shared by the whole app. */
class AppContainer(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context, scope)
    val db = AppDatabase.build(context)
    val youtube = YouTubeRepository()
    val account = com.streamtube.app.data.account.AccountRepository(secureStore(context))
    val library = LibraryRepository(db, settings)
    val feed = FeedRepository(db, youtube, scope)
    val sponsorBlock = SponsorBlock()
    val dislikes = ReturnYouTubeDislike()
    val deArrow = DeArrow()
    val watchReporter = com.streamtube.app.data.account.WatchReporter(account, settings, scope)
    val player by lazy { PlayerManager(context, scope, youtube, library, settings, sponsorBlock, watchReporter, ytdlp).also { NowPlayingWidget.follow(context, scope, it.state) } }
    val floating by lazy { com.streamtube.app.player.FloatingWindow(this) }
    val downloads = DownloadRepository(context, db, settings)
    val engagement = com.streamtube.app.data.Engagement(this)
    val accountSync = com.streamtube.app.data.account.AccountSync(account, library)
    val ytdlp = com.streamtube.app.data.ytdlp.YtDlp(context, settings, account)
    val translator = com.streamtube.app.data.captions.CaptionTranslator(scope)
    val notices = com.streamtube.app.data.notices.Notices(context, db, settings)
    val updater = com.streamtube.app.data.update.AppUpdater(context, scope, settings, notices)
    val proxyLogin = com.streamtube.app.data.net.ProxyLogin(secureStore(context, "proxy"))
    val bells = com.streamtube.app.data.bells.Bells(context, db, youtube, settings, notices)

    init {
        // Before anything is requested, so that nothing goes around a proxy at start.
        NetworkOptions.use(settings.current)
        proxyLogin
        com.streamtube.app.player.MediaCache.init(context, settings.current.mediaCacheMb)
        // The other pages' icons are read once the first page is up and still.
        scope.launch(Dispatchers.Default) { settled(); com.streamtube.app.ui.components.WovenPictures.warm(context.resources) }
        scope.launch { settings.settings.map { Triple(it.skipSilence, it.volumeBoost, it.equaliser) }.distinctUntilChanged().collect { player.applySound() } }
        scope.launch { settled(); settings.settings.map { listOf(it.noticeEvery, it.checkUpdates, it.noticeUpdates) }.distinctUntilChanged().collect { runCatching { bells.schedule() } } }
        scope.launch { settled(); settings.settings.map { it.autoBackupDays }.distinctUntilChanged().collect { com.streamtube.app.data.backup.AutoBackup.schedule(context, it) } }
        com.streamtube.app.player.TvWatchNext.follow(this)
        scope.launch { settled(); downloads.pump() }
        // A new version is offered each time the app is opened, once its first screen is up.
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) { scope.launch { kotlinx.coroutines.delay(1_200); updater.opened() } }
        })
        // Keeps yt-dlp current, well after start-up so it never slows the first screen.
        scope.launch { kotlinx.coroutines.delay(20_000); if (settings.current.ytdlpFallback) runCatching { ytdlp.updateIfStale() } }
        scope.launch { settings.settings.collect(NetworkOptions::use) }
        // What a network does to names holds for that network only.
        runCatching {
            context.getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) = com.streamtube.app.data.net.Http.dns.reset()
            })
        }
        scope.launch {
            settings.settings.map { it.contentLanguage to it.region }.distinctUntilChanged().collect { (lang, region) ->
                youtube.setLocale(lang, region)
                com.streamtube.app.data.innertube.InnerTube.language = lang.ifBlank { java.util.Locale.getDefault().language }
                com.streamtube.app.data.innertube.InnerTube.region = region.ifBlank { java.util.Locale.getDefault().country.ifBlank { "US" } }
            }
        }
        scope.launch {
            settings.settings.map { listOf(it.preferredCodec, it.forceOriginalAudio, it.captionsByDefault, it.captionLanguage) }
                .distinctUntilChanged().collect { player.applyTrackPreferences() }
        }
        // Signing in (either way) brings the account's subscriptions and history in; so does each start.
        scope.launch {
            var wasSignedIn: Boolean? = null
            account.account.map { it != null }.distinctUntilChanged().collect { signedIn ->
                if (signedIn && wasSignedIn != null && wasSignedIn == false) accountSync.sync()
                else if (signedIn && wasSignedIn == null) accountSync.syncIfStale()
                wasSignedIn = signedIn
            }
        }
        scope.launch {
            if (settings.current.sbUserId.isBlank()) settings.set(K.sbUserId, SponsorBlock.newUserId())
        }
    }
}

/** Work that can wait gives the first screen the processor to itself. */
private suspend fun settled() = kotlinx.coroutines.delay(2_500)

/** The Keystore-backed store, or memory where there is no Keystore (unit tests). */
private fun secureStore(context: Context, name: String = "account"): com.streamtube.app.data.account.SecureStore =
    runCatching { java.security.KeyStore.getInstance("AndroidKeyStore"); com.streamtube.app.data.account.KeystoreSecureStore(context, name) }
        .getOrElse { com.streamtube.app.data.account.MemorySecureStore() }
