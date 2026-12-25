package com.streamtube.app.data.prefs

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** What SponsorBlock does with one category of segment. */
enum class SegmentAction(val label: String) {
    Skip("Skip automatically"),
    Ask("Show a skip button"),
    Show("Show in seek bar"),
    Off("Disable"),
}

enum class SbCategory(val key: String, val label: String, val description: String, val color: Long, val default: SegmentAction) {
    Sponsor("sponsor", "Sponsor", "Paid promotion, paid referrals and direct advertisements", 0xFF00D400, SegmentAction.Skip),
    SelfPromo("selfpromo", "Unpaid / self promotion", "Merchandise, donations, or information about who they collaborated with", 0xFFFFFF00, SegmentAction.Skip),
    Interaction("interaction", "Interaction reminder", "Reminders to like, subscribe or follow them in the middle of content", 0xFFCC00FF, SegmentAction.Skip),
    Intro("intro", "Intermission / intro animation", "An interval without actual content: a pause, a static frame, a repeating animation", 0xFF00FFFF, SegmentAction.Ask),
    Outro("outro", "Endcards / credits", "Credits or when the YouTube endcards appear", 0xFF0202ED, SegmentAction.Ask),
    Preview("preview", "Preview / recap", "A quick recap of previous episodes, or a preview of what's coming up", 0xFF008FD6, SegmentAction.Show),
    Filler("filler", "Filler tangent / jokes", "Tangential scenes added only for filler or humor", 0xFF7300FF, SegmentAction.Show),
    MusicOfftopic("music_offtopic", "Music: non-music section", "Only for use in music videos: parts not covered by another category", 0xFFFF9900, SegmentAction.Skip),
    Highlight("poi_highlight", "Highlight", "The part of the video most people are looking for", 0xFFFF1684, SegmentAction.Ask);

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

@Immutable
data class AppSettings(
    // Appearance
    val theme: String = "system",
    val amoled: Boolean = true,
    val dynamicColor: Boolean = false,
    val accent: Long = 0xFFFF0033,
    val roundedThumbnails: Boolean = true,
    val startPage: String = "home",
    val gridColumns: Int = 0,
    val showNavLabels: Boolean = true,
    val region: String = "",
    val contentLanguage: String = "",
    // Feed & layout
    val homeFeed: String = "foryou",
    /** How much of Home comes from followed channels, see [com.streamtube.app.data.HomeShare]. */
    val homeShare: String = "many",
    val hideShorts: Boolean = false,
    val hideLive: Boolean = false,
    val hideUpcoming: Boolean = false,
    val hideWatched: Boolean = false,
    val hideChannelAvatars: Boolean = false,
    val hideViewCounts: Boolean = false,
    val hideSubscriberCounts: Boolean = false,
    val hideExplore: Boolean = false,
    val hideShortsNavButton: Boolean = false,
    val hideComments: Boolean = false,
    val hideRelated: Boolean = false,
    val hideDescription: Boolean = false,
    val hideChapters: Boolean = false,
    val blockedKeywords: Set<String> = emptySet(),
    /** Videos the user disliked (kept on the device; sent to YouTube too when signed in). */
    val dislikedVideos: Set<String> = emptySet(),
    /** Videos marked "Not interested": kept out of every feed. */
    val notInterested: Set<String> = emptySet(),
    // Player
    val qualityWifi: Int = 0,
    val qualityMobile: Int = 720,
    val rememberQuality: Boolean = false,
    val lastQuality: Int = 0,
    val preferredCodec: String = "av1",
    val audioOnly: Boolean = false,
    val defaultSpeed: Float = 1f,
    val rememberSpeedPerChannel: Boolean = false,
    val autoplayNext: Boolean = true,
    val showEndScreens: Boolean = true,
    val loop: Boolean = false,
    val resumePlayback: Boolean = true,
    val backgroundPlay: Boolean = true,
    val autoPip: Boolean = true,
    /** The small window over other apps: "system" is Android's own; small, medium and large are the app's. */
    val pipSize: String = "system",
    /** The small window next to its [pipSize], after a pinch or a drag on its corner. */
    val pipZoom: Float = 1f,
    val doubleTapSeekSec: Int = 10,
    val holdForSpeed: Boolean = true,
    val holdSpeed: Float = 2f,
    val forceOriginalAudio: Boolean = true,
    val captionsByDefault: Boolean = false,
    val captionLanguage: String = "",
    val captionScale: Float = 1f,
    val captionBackground: Boolean = true,
    val seekbarThumbnails: Boolean = true,
    val progressWhenHidden: Boolean = true,
    val seekbarChapters: Boolean = true,
    val rotateToFullscreen: Boolean = true,
    val controlsTimeoutSec: Int = 3,
    val showTitleInPlayer: Boolean = true,
    val miniPlayerStyle: String = "youtube",
    // Swipe controls
    val swipeBrightness: Boolean = true,
    val swipeVolume: Boolean = true,
    val swipeToDismissFullscreen: Boolean = true,
    // Shorts
    val shortsAutoAdvance: Boolean = false,
    val shortsFullscreen: Boolean = false,
    val shortsInRegularPlayer: Boolean = false,
    // SponsorBlock
    val sbEnabled: Boolean = true,
    val sbActions: Map<String, SegmentAction> = SbCategory.entries.associate { it.key to it.default },
    val sbShowToast: Boolean = true,
    val sbMinDuration: Float = 0f,
    val sbServer: String = "https://sponsor.ajay.app",
    val sbUserId: String = "",
    // Return YouTube Dislike
    val rydEnabled: Boolean = true,
    val rydPercentage: Boolean = false,
    val rydShorts: Boolean = true,
    // DeArrow
    val daTitles: Boolean = false,
    val daThumbnails: Boolean = false,
    val daServer: String = "https://sponsor.ajay.app",
    val daThumbServer: String = "https://dearrow-thumb.ajay.app",
    // Downloads
    val dlQuality: Int = 720,
    val dlAudioOnly: Boolean = false,
    val dlWifiOnly: Boolean = false,
    val dlPublicFolder: Boolean = true,
    /** A folder from Android's picker, such as one on an SD card; empty for Download/BBM-Tube. */
    val dlFolder: String = "",
    /** The download buttons start at once with these choices, instead of asking. */
    val dlOneTap: Boolean = false,
    val dlButtons: Boolean = true,
    /** New uploads of channels whose bell is on are saved by themselves. */
    val dlNewUploads: Boolean = false,
    // History & privacy
    val saveWatchHistory: Boolean = true,
    val saveSearchHistory: Boolean = true,
    // Network
    val ipv4Only: Boolean = false,
    val secureDns: String = "auto",
    val proxyType: String = "none",
    val proxyHost: String = "",
    /** The proxy is used only for a video that is blocked in this country. */
    val proxyOnlyBlocked: Boolean = false,
    val proxyPort: Int = 0,
    // Added by BBM-Tube
    /** Player: videos start zoomed to fill the screen in fullscreen. */
    val zoomToFill: Boolean = false,
    /** Music always plays at 1x, whatever the default or channel speed. */
    val musicNormalSpeed: Boolean = true,
    val skipSilence: Boolean = false,
    /** Extra loudness in decibels, 0 for none. */
    val volumeBoost: Int = 0,
    val ambient: Boolean = true,
    val heatmap: Boolean = true,
    /** How much watched video to keep for instant rewinds and replays; 0 for none. */
    val mediaCacheMb: Int = 512,
    val highRefresh: Boolean = true,
    val glassBar: Boolean = true,
    /** Menus, sheets and dialogs of frosted glass, too. */
    val glassTheme: Boolean = true,
    /** How much shows through the glass: clear, balanced or solid. */
    val glassLook: String = "balanced",
    /** The size of the whole interface, in percent of the usual one. */
    val uiScale: Int = 100,
    /** Takes a lower quality for a video the device or connection can't keep up with. */
    val smooth: Boolean = true,
    // Android TV
    /** Room left free along each edge, in percent, for screens that cut the picture off. */
    val tvEdge: Int = 0,
    val tvCards: String = "medium",
    val tvHero: Boolean = true,
    /** The TV changes its own rate to the video's, so films move evenly. */
    val tvMatchRate: Boolean = false,
    val tvMenuOpen: Boolean = false,
    val tvMini: String = "small",
    /** Where the places are: "top" or "side". */
    val tvMenu: String = "top",
    val pageTint: Boolean = true,
    /** Nothing watched or searched is saved or sent while this is on. */
    val incognito: Boolean = false,
    /** The language captions were last translated into. */
    val translateTo: String = "",
    val ytdlpFallback: Boolean = true,
    val ytdlpAutoUpdate: Boolean = true,
    val ytdlpNightly: Boolean = false,
    val ytdlpCheckedAt: Long = 0,
    val dlFormat: String = "mp4",
    val dlSubtitles: Boolean = false,
    val dlCutSponsors: Boolean = false,
    /** Groups of subscriptions, as [com.streamtube.app.data.SubscriptionGroups] writes them. */
    val subGroups: String = "",
    /** The order of the subscribed channels, a [com.streamtube.app.data.SubOrder] key. */
    val subOrder: String = "az",
    /** The channel list as large pictures instead of rows. */
    val subTiles: Boolean = false,
    val filterComments: Boolean = false,
    /** A [com.streamtube.app.player.SoundPreset]'s key. */
    val equaliser: String = "",
    /** Days between automatic backups; 0 for none. */
    val autoBackupDays: Int = 0,
    val lastAutoBackup: Long = 0,
    val checkUpdates: Boolean = true,
    /** The GitHub repository updates come from, as "owner/name". */
    val updateRepo: String = "",
    val updateCheckedAt: Long = 0,
    /** "ask", "wifi" (new versions are fetched by themselves on Wi-Fi) or "any". */
    val updateFetch: String = "ask",
    /** The version put off with "Later", and until when. */
    val updateLater: String = "",
    // Notifications
    val noticeVideos: Boolean = true,
    val noticeDownloads: Boolean = true,
    val noticeUpdates: Boolean = true,
    val noticePictures: Boolean = true,
    val noticeShorts: Boolean = true,
    /** Minutes between two looks at the channels whose bell is on. */
    val noticeEvery: Int = 60,
    val quietHours: Boolean = false,
    val quietFrom: Int = 22,
    val quietTo: Int = 7,
) {
    /** Whether watches and searches may be kept: the setting, unless incognito is on. */
    val recordsWatches: Boolean get() = saveWatchHistory && !incognito
    val recordsSearches: Boolean get() = saveSearchHistory && !incognito

    fun sbAction(c: SbCategory): SegmentAction = sbActions[c.key] ?: c.default
}

object K {
    val theme = stringPreferencesKey("theme")
    val amoled = booleanPreferencesKey("amoled")
    val dynamicColor = booleanPreferencesKey("dynamic_color")
    val accent = longPreferencesKey("accent")
    val roundedThumbnails = booleanPreferencesKey("rounded_thumbnails")
    val startPage = stringPreferencesKey("start_page")
    val gridColumns = intPreferencesKey("grid_columns")
    val showNavLabels = booleanPreferencesKey("show_nav_labels")
    val region = stringPreferencesKey("region")
    val contentLanguage = stringPreferencesKey("content_language")
    val homeFeed = stringPreferencesKey("home_feed")
    val homeShare = stringPreferencesKey("home_share")
    val hideShorts = booleanPreferencesKey("hide_shorts")
    val hideLive = booleanPreferencesKey("hide_live")
    val hideUpcoming = booleanPreferencesKey("hide_upcoming")
    val hideWatched = booleanPreferencesKey("hide_watched")
    val hideChannelAvatars = booleanPreferencesKey("hide_channel_avatars")
    val hideViewCounts = booleanPreferencesKey("hide_view_counts")
    val hideSubscriberCounts = booleanPreferencesKey("hide_subscriber_counts")
    val hideExplore = booleanPreferencesKey("hide_explore")
    val hideShortsNavButton = booleanPreferencesKey("hide_shorts_nav")
    val hideComments = booleanPreferencesKey("hide_comments")
    val hideRelated = booleanPreferencesKey("hide_related")
    val hideDescription = booleanPreferencesKey("hide_description")
    val hideChapters = booleanPreferencesKey("hide_chapters")
    val blockedKeywords = stringSetPreferencesKey("blocked_keywords")
    val dislikedVideos = stringSetPreferencesKey("disliked_videos")
    val notInterested = stringSetPreferencesKey("not_interested")
    val qualityWifi = intPreferencesKey("quality_wifi")
    val qualityMobile = intPreferencesKey("quality_mobile")
    val rememberQuality = booleanPreferencesKey("remember_quality")
    val lastQuality = intPreferencesKey("last_quality")
    val preferredCodec = stringPreferencesKey("preferred_codec")
    val audioOnly = booleanPreferencesKey("audio_only")
    val defaultSpeed = floatPreferencesKey("default_speed")
    val rememberSpeedPerChannel = booleanPreferencesKey("remember_speed_channel")
    val autoplayNext = booleanPreferencesKey("autoplay_next")
    val showEndScreens = booleanPreferencesKey("show_end_screens")
    val loop = booleanPreferencesKey("loop")
    val resumePlayback = booleanPreferencesKey("resume_playback")
    val backgroundPlay = booleanPreferencesKey("background_play")
    val autoPip = booleanPreferencesKey("auto_pip")
    val pipSize = stringPreferencesKey("pip_size")
    val pipZoom = floatPreferencesKey("pip_zoom")
    val doubleTapSeekSec = intPreferencesKey("double_tap_seek")
    val holdForSpeed = booleanPreferencesKey("hold_for_speed")
    val holdSpeed = floatPreferencesKey("hold_speed")
    val forceOriginalAudio = booleanPreferencesKey("force_original_audio")
    val captionsByDefault = booleanPreferencesKey("captions_default")
    val captionLanguage = stringPreferencesKey("caption_language")
    val captionScale = floatPreferencesKey("caption_scale")
    val captionBackground = booleanPreferencesKey("caption_background")
    val seekbarThumbnails = booleanPreferencesKey("seekbar_thumbnails")
    val progressWhenHidden = booleanPreferencesKey("progress_when_hidden")
    val seekbarChapters = booleanPreferencesKey("seekbar_chapters")
    val rotateToFullscreen = booleanPreferencesKey("rotate_fullscreen")
    val controlsTimeoutSec = intPreferencesKey("controls_timeout")
    val showTitleInPlayer = booleanPreferencesKey("show_title_player")
    val miniPlayerStyle = stringPreferencesKey("mini_player_style")
    val swipeBrightness = booleanPreferencesKey("swipe_brightness")
    val swipeVolume = booleanPreferencesKey("swipe_volume")
    val swipeToDismissFullscreen = booleanPreferencesKey("swipe_dismiss_fullscreen")
    val shortsAutoAdvance = booleanPreferencesKey("shorts_auto_advance")
    val shortsFullscreen = booleanPreferencesKey("shorts_fullscreen")
    val shortsInRegularPlayer = booleanPreferencesKey("shorts_regular_player")
    val sbEnabled = booleanPreferencesKey("sb_enabled")
    val sbActions = stringPreferencesKey("sb_actions")
    val sbShowToast = booleanPreferencesKey("sb_toast")
    val sbMinDuration = floatPreferencesKey("sb_min_duration")
    val sbServer = stringPreferencesKey("sb_server")
    val sbUserId = stringPreferencesKey("sb_user_id")
    val rydEnabled = booleanPreferencesKey("ryd_enabled")
    val rydPercentage = booleanPreferencesKey("ryd_percentage")
    val rydShorts = booleanPreferencesKey("ryd_shorts")
    val daTitles = booleanPreferencesKey("da_titles")
    val daThumbnails = booleanPreferencesKey("da_thumbnails")
    val daServer = stringPreferencesKey("da_server")
    val daThumbServer = stringPreferencesKey("da_thumb_server")
    val dlQuality = intPreferencesKey("dl_quality")
    val dlAudioOnly = booleanPreferencesKey("dl_audio_only")
    val dlWifiOnly = booleanPreferencesKey("dl_wifi_only")
    val dlPublicFolder = booleanPreferencesKey("dl_public_folder")
    val dlFolder = stringPreferencesKey("dl_folder")
    val dlOneTap = booleanPreferencesKey("dl_one_tap")
    val dlButtons = booleanPreferencesKey("dl_buttons")
    val dlNewUploads = booleanPreferencesKey("dl_new_uploads")
    val saveWatchHistory = booleanPreferencesKey("save_watch_history")
    val saveSearchHistory = booleanPreferencesKey("save_search_history")
    val ipv4Only = booleanPreferencesKey("ipv4_only")
    val secureDns = stringPreferencesKey("secure_dns")
    val proxyType = stringPreferencesKey("proxy_type")
    val proxyHost = stringPreferencesKey("proxy_host")
    val proxyOnlyBlocked = booleanPreferencesKey("proxy_only_blocked")
    val proxyPort = intPreferencesKey("proxy_port")
    val zoomToFill = booleanPreferencesKey("zoom_to_fill")
    val musicNormalSpeed = booleanPreferencesKey("music_normal_speed")
    val skipSilence = booleanPreferencesKey("skip_silence")
    val volumeBoost = intPreferencesKey("volume_boost")
    val ambient = booleanPreferencesKey("ambient_glow")
    val heatmap = booleanPreferencesKey("most_replayed")
    val mediaCacheMb = intPreferencesKey("media_cache_mb")
    val highRefresh = booleanPreferencesKey("high_refresh")
    val glassBar = booleanPreferencesKey("glass_bar")
    val glassTheme = booleanPreferencesKey("glass_theme")
    val glassLook = stringPreferencesKey("glass_look")
    val uiScale = intPreferencesKey("ui_scale")
    val tvEdge = intPreferencesKey("tv_edge")
    val tvCards = stringPreferencesKey("tv_cards")
    val tvHero = booleanPreferencesKey("tv_hero")
    val tvMatchRate = booleanPreferencesKey("tv_match_rate")
    val tvMenuOpen = booleanPreferencesKey("tv_menu_open")
    val tvMini = stringPreferencesKey("tv_mini")
    val tvMenu = stringPreferencesKey("tv_menu")
    val smooth = booleanPreferencesKey("smooth_playback")
    val pageTint = booleanPreferencesKey("page_tint")
    val incognito = booleanPreferencesKey("incognito")
    val translateTo = stringPreferencesKey("translate_to")
    val ytdlpFallback = booleanPreferencesKey("ytdlp_fallback")
    val ytdlpAutoUpdate = booleanPreferencesKey("ytdlp_auto_update")
    val ytdlpNightly = booleanPreferencesKey("ytdlp_nightly")
    val ytdlpCheckedAt = longPreferencesKey("ytdlp_checked_at")
    val dlFormat = stringPreferencesKey("dl_format")
    val dlSubtitles = booleanPreferencesKey("dl_subtitles")
    val dlCutSponsors = booleanPreferencesKey("dl_cut_sponsors")
    val subGroups = stringPreferencesKey("sub_groups")
    val subOrder = stringPreferencesKey("sub_order")
    val subTiles = booleanPreferencesKey("sub_tiles")
    val filterComments = booleanPreferencesKey("filter_comments")
    val equaliser = stringPreferencesKey("equaliser")
    val autoBackupDays = intPreferencesKey("auto_backup_days")
    val lastAutoBackup = longPreferencesKey("last_auto_backup")
    val checkUpdates = booleanPreferencesKey("check_updates")
    val updateRepo = stringPreferencesKey("update_repo")
    val updateCheckedAt = longPreferencesKey("update_checked_at")
    val updateFetch = stringPreferencesKey("update_fetch")
    val updateLater = stringPreferencesKey("update_later")
    val noticeVideos = booleanPreferencesKey("notice_videos")
    val noticeDownloads = booleanPreferencesKey("notice_downloads")
    val noticeUpdates = booleanPreferencesKey("notice_updates")
    val noticePictures = booleanPreferencesKey("notice_pictures")
    val noticeShorts = booleanPreferencesKey("notice_shorts")
    val noticeEvery = intPreferencesKey("notice_every")
    val quietHours = booleanPreferencesKey("quiet_hours")
    val quietFrom = intPreferencesKey("quiet_from")
    val quietTo = intPreferencesKey("quiet_to")
    fun speedFor(channelUrl: String) = floatPreferencesKey("speed:" + channelUrl.substringAfterLast('/'))
}

fun encodeSbActions(m: Map<String, SegmentAction>) = m.entries.joinToString(",") { "${it.key}:${it.value.name}" }

fun decodeSbActions(s: String?): Map<String, SegmentAction> {
    val base = SbCategory.entries.associate { it.key to it.default }.toMutableMap()
    s?.split(',')?.forEach { pair ->
        val k = pair.substringBefore(':')
        val v = runCatching { SegmentAction.valueOf(pair.substringAfter(':')) }.getOrNull()
        if (v != null && k.isNotBlank()) base[k] = v
    }
    return base
}

fun Preferences.toSettings(): AppSettings {
    val d = AppSettings()
    return AppSettings(
        theme = this[K.theme] ?: d.theme,
        amoled = this[K.amoled] ?: d.amoled,
        dynamicColor = this[K.dynamicColor] ?: d.dynamicColor,
        accent = this[K.accent] ?: d.accent,
        roundedThumbnails = this[K.roundedThumbnails] ?: d.roundedThumbnails,
        startPage = this[K.startPage] ?: d.startPage,
        gridColumns = this[K.gridColumns] ?: d.gridColumns,
        showNavLabels = this[K.showNavLabels] ?: d.showNavLabels,
        region = this[K.region] ?: d.region,
        contentLanguage = this[K.contentLanguage] ?: d.contentLanguage,
        homeFeed = this[K.homeFeed] ?: d.homeFeed,
        homeShare = this[K.homeShare] ?: d.homeShare,
        hideShorts = this[K.hideShorts] ?: d.hideShorts,
        hideLive = this[K.hideLive] ?: d.hideLive,
        hideUpcoming = this[K.hideUpcoming] ?: d.hideUpcoming,
        hideWatched = this[K.hideWatched] ?: d.hideWatched,
        hideChannelAvatars = this[K.hideChannelAvatars] ?: d.hideChannelAvatars,
        hideViewCounts = this[K.hideViewCounts] ?: d.hideViewCounts,
        hideSubscriberCounts = this[K.hideSubscriberCounts] ?: d.hideSubscriberCounts,
        hideExplore = this[K.hideExplore] ?: d.hideExplore,
        hideShortsNavButton = this[K.hideShortsNavButton] ?: d.hideShortsNavButton,
        hideComments = this[K.hideComments] ?: d.hideComments,
        hideRelated = this[K.hideRelated] ?: d.hideRelated,
        hideDescription = this[K.hideDescription] ?: d.hideDescription,
        hideChapters = this[K.hideChapters] ?: d.hideChapters,
        blockedKeywords = this[K.blockedKeywords] ?: d.blockedKeywords,
        dislikedVideos = this[K.dislikedVideos] ?: d.dislikedVideos,
        notInterested = this[K.notInterested] ?: d.notInterested,
        qualityWifi = this[K.qualityWifi] ?: d.qualityWifi,
        qualityMobile = this[K.qualityMobile] ?: d.qualityMobile,
        rememberQuality = this[K.rememberQuality] ?: d.rememberQuality,
        lastQuality = this[K.lastQuality] ?: d.lastQuality,
        preferredCodec = this[K.preferredCodec] ?: d.preferredCodec,
        audioOnly = this[K.audioOnly] ?: d.audioOnly,
        defaultSpeed = this[K.defaultSpeed] ?: d.defaultSpeed,
        rememberSpeedPerChannel = this[K.rememberSpeedPerChannel] ?: d.rememberSpeedPerChannel,
        autoplayNext = this[K.autoplayNext] ?: d.autoplayNext,
        showEndScreens = this[K.showEndScreens] ?: d.showEndScreens,
        loop = this[K.loop] ?: d.loop,
        resumePlayback = this[K.resumePlayback] ?: d.resumePlayback,
        backgroundPlay = this[K.backgroundPlay] ?: d.backgroundPlay,
        autoPip = this[K.autoPip] ?: d.autoPip,
        pipSize = this[K.pipSize] ?: d.pipSize,
        pipZoom = this[K.pipZoom] ?: d.pipZoom,
        doubleTapSeekSec = this[K.doubleTapSeekSec] ?: d.doubleTapSeekSec,
        holdForSpeed = this[K.holdForSpeed] ?: d.holdForSpeed,
        holdSpeed = this[K.holdSpeed] ?: d.holdSpeed,
        forceOriginalAudio = this[K.forceOriginalAudio] ?: d.forceOriginalAudio,
        captionsByDefault = this[K.captionsByDefault] ?: d.captionsByDefault,
        captionLanguage = this[K.captionLanguage] ?: d.captionLanguage,
        captionScale = this[K.captionScale] ?: d.captionScale,
        captionBackground = this[K.captionBackground] ?: d.captionBackground,
        seekbarThumbnails = this[K.seekbarThumbnails] ?: d.seekbarThumbnails,
        progressWhenHidden = this[K.progressWhenHidden] ?: d.progressWhenHidden,
        seekbarChapters = this[K.seekbarChapters] ?: d.seekbarChapters,
        rotateToFullscreen = this[K.rotateToFullscreen] ?: d.rotateToFullscreen,
        controlsTimeoutSec = this[K.controlsTimeoutSec] ?: d.controlsTimeoutSec,
        showTitleInPlayer = this[K.showTitleInPlayer] ?: d.showTitleInPlayer,
        miniPlayerStyle = this[K.miniPlayerStyle] ?: d.miniPlayerStyle,
        swipeBrightness = this[K.swipeBrightness] ?: d.swipeBrightness,
        swipeVolume = this[K.swipeVolume] ?: d.swipeVolume,
        swipeToDismissFullscreen = this[K.swipeToDismissFullscreen] ?: d.swipeToDismissFullscreen,
        shortsAutoAdvance = this[K.shortsAutoAdvance] ?: d.shortsAutoAdvance,
        shortsFullscreen = this[K.shortsFullscreen] ?: d.shortsFullscreen,
        shortsInRegularPlayer = this[K.shortsInRegularPlayer] ?: d.shortsInRegularPlayer,
        sbEnabled = this[K.sbEnabled] ?: d.sbEnabled,
        sbActions = decodeSbActions(this[K.sbActions]),
        sbShowToast = this[K.sbShowToast] ?: d.sbShowToast,
        sbMinDuration = this[K.sbMinDuration] ?: d.sbMinDuration,
        sbServer = this[K.sbServer] ?: d.sbServer,
        sbUserId = this[K.sbUserId] ?: d.sbUserId,
        rydEnabled = this[K.rydEnabled] ?: d.rydEnabled,
        rydPercentage = this[K.rydPercentage] ?: d.rydPercentage,
        rydShorts = this[K.rydShorts] ?: d.rydShorts,
        daTitles = this[K.daTitles] ?: d.daTitles,
        daThumbnails = this[K.daThumbnails] ?: d.daThumbnails,
        daServer = this[K.daServer] ?: d.daServer,
        daThumbServer = this[K.daThumbServer] ?: d.daThumbServer,
        dlQuality = this[K.dlQuality] ?: d.dlQuality,
        dlAudioOnly = this[K.dlAudioOnly] ?: d.dlAudioOnly,
        dlWifiOnly = this[K.dlWifiOnly] ?: d.dlWifiOnly,
        dlPublicFolder = this[K.dlPublicFolder] ?: d.dlPublicFolder,
        dlFolder = this[K.dlFolder] ?: d.dlFolder,
        dlOneTap = this[K.dlOneTap] ?: d.dlOneTap,
        dlButtons = this[K.dlButtons] ?: d.dlButtons,
        dlNewUploads = this[K.dlNewUploads] ?: d.dlNewUploads,
        saveWatchHistory = this[K.saveWatchHistory] ?: d.saveWatchHistory,
        saveSearchHistory = this[K.saveSearchHistory] ?: d.saveSearchHistory,
        ipv4Only = this[K.ipv4Only] ?: d.ipv4Only,
        secureDns = this[K.secureDns] ?: d.secureDns,
        proxyType = this[K.proxyType] ?: d.proxyType,
        proxyHost = this[K.proxyHost] ?: d.proxyHost,
        proxyOnlyBlocked = this[K.proxyOnlyBlocked] ?: d.proxyOnlyBlocked,
        proxyPort = this[K.proxyPort] ?: d.proxyPort,
        zoomToFill = this[K.zoomToFill] ?: d.zoomToFill,
        musicNormalSpeed = this[K.musicNormalSpeed] ?: d.musicNormalSpeed,
        skipSilence = this[K.skipSilence] ?: d.skipSilence,
        volumeBoost = this[K.volumeBoost] ?: d.volumeBoost,
        ambient = this[K.ambient] ?: d.ambient,
        heatmap = this[K.heatmap] ?: d.heatmap,
        mediaCacheMb = this[K.mediaCacheMb] ?: d.mediaCacheMb,
        highRefresh = this[K.highRefresh] ?: d.highRefresh,
        glassBar = this[K.glassBar] ?: d.glassBar,
        glassTheme = this[K.glassTheme] ?: d.glassTheme,
        glassLook = this[K.glassLook] ?: d.glassLook,
        uiScale = (this[K.uiScale] ?: d.uiScale).coerceIn(70, 160),
        tvEdge = (this[K.tvEdge] ?: d.tvEdge).coerceIn(0, 8),
        tvCards = this[K.tvCards] ?: d.tvCards,
        tvHero = this[K.tvHero] ?: d.tvHero,
        tvMatchRate = this[K.tvMatchRate] ?: d.tvMatchRate,
        tvMenuOpen = this[K.tvMenuOpen] ?: d.tvMenuOpen,
        tvMini = this[K.tvMini] ?: d.tvMini,
        tvMenu = this[K.tvMenu] ?: d.tvMenu,
        smooth = this[K.smooth] ?: d.smooth,
        pageTint = this[K.pageTint] ?: d.pageTint,
        incognito = this[K.incognito] ?: d.incognito,
        translateTo = this[K.translateTo] ?: d.translateTo,
        ytdlpFallback = this[K.ytdlpFallback] ?: d.ytdlpFallback,
        ytdlpAutoUpdate = this[K.ytdlpAutoUpdate] ?: d.ytdlpAutoUpdate,
        ytdlpNightly = this[K.ytdlpNightly] ?: d.ytdlpNightly,
        ytdlpCheckedAt = this[K.ytdlpCheckedAt] ?: d.ytdlpCheckedAt,
        dlFormat = this[K.dlFormat] ?: d.dlFormat,
        dlSubtitles = this[K.dlSubtitles] ?: d.dlSubtitles,
        dlCutSponsors = this[K.dlCutSponsors] ?: d.dlCutSponsors,
        subGroups = this[K.subGroups] ?: d.subGroups,
        subOrder = this[K.subOrder] ?: d.subOrder,
        subTiles = this[K.subTiles] ?: d.subTiles,
        filterComments = this[K.filterComments] ?: d.filterComments,
        equaliser = this[K.equaliser] ?: d.equaliser,
        autoBackupDays = this[K.autoBackupDays] ?: d.autoBackupDays,
        lastAutoBackup = this[K.lastAutoBackup] ?: d.lastAutoBackup,
        checkUpdates = this[K.checkUpdates] ?: d.checkUpdates,
        updateRepo = this[K.updateRepo] ?: d.updateRepo,
        updateCheckedAt = this[K.updateCheckedAt] ?: d.updateCheckedAt,
        updateFetch = this[K.updateFetch] ?: d.updateFetch,
        updateLater = this[K.updateLater] ?: d.updateLater,
        noticeVideos = this[K.noticeVideos] ?: d.noticeVideos,
        noticeDownloads = this[K.noticeDownloads] ?: d.noticeDownloads,
        noticeUpdates = this[K.noticeUpdates] ?: d.noticeUpdates,
        noticePictures = this[K.noticePictures] ?: d.noticePictures,
        noticeShorts = this[K.noticeShorts] ?: d.noticeShorts,
        noticeEvery = (this[K.noticeEvery] ?: d.noticeEvery).coerceIn(15, 1440),
        quietHours = this[K.quietHours] ?: d.quietHours,
        quietFrom = (this[K.quietFrom] ?: d.quietFrom).coerceIn(0, 23),
        quietTo = (this[K.quietTo] ?: d.quietTo).coerceIn(0, 23),
    )
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    private val store get() = context.dataStore

    /** Read once at start so the first frame already has the right theme. */
    private val initial: AppSettings = runBlocking { store.data.first().toSettings() }

    val settings: StateFlow<AppSettings> =
        store.data.map { it.toSettings() }.stateIn(scope, SharingStarted.Eagerly, initial)

    val current: AppSettings get() = settings.value

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    suspend fun edit(block: (MutablePreferences) -> Unit) {
        store.edit { block(it) }
    }

    suspend fun setSbAction(category: SbCategory, action: SegmentAction) {
        val m = current.sbActions.toMutableMap().apply { put(category.key, action) }
        set(K.sbActions, encodeSbActions(m))
    }

    suspend fun channelSpeed(channelUrl: String): Float? = store.data.first()[K.speedFor(channelUrl)]

    suspend fun setChannelSpeed(channelUrl: String, speed: Float) = set(K.speedFor(channelUrl), speed)

    suspend fun resetAll() {
        store.edit { it.clear() }
    }

    /** All stored preferences, for a full backup. */
    suspend fun snapshot(): Map<String, Any> = store.data.first().asMap().mapKeys { it.key.name }

    suspend fun restore(values: Map<String, Any?>) {
        store.edit { prefs ->
            for ((name, v) in values) {
                when (v) {
                    is Boolean -> prefs[booleanPreferencesKey(name)] = v
                    is Int -> prefs[intPreferencesKey(name)] = v
                    is Long -> prefs[longPreferencesKey(name)] = v
                    is Float -> prefs[floatPreferencesKey(name)] = v
                    is String -> prefs[stringPreferencesKey(name)] = v
                    is Set<*> -> prefs[stringSetPreferencesKey(name)] = v.filterIsInstance<String>().toSet()
                }
            }
        }
    }
}
