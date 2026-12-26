package com.streamtube.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import com.streamtube.app.AppContainer
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.AppSettings

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }
val LocalSettings = compositionLocalOf { AppSettings() }
val LocalActions = staticCompositionLocalOf<AppActions> { error("No AppActions") }

/** Room to leave at the end of a list for the floating bar that lies over it; 0 when the bar has a row of its own. */
/** Brings the round buttons back: a page calls it when what it shows is changed without scrolling. */
val LocalShowButtons = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

val LocalBarInset = compositionLocalOf { 0.dp }

/** Navigation and app-wide actions any screen can trigger. */
interface AppActions {
    fun playVideo(video: VideoItem, queue: List<VideoItem>? = null, queueTitle: String? = null, startMs: Long? = null)
    fun playOffline(video: VideoItem, uri: android.net.Uri)
    fun openShort(video: VideoItem, list: List<VideoItem> = listOf(video))
    fun openChannel(url: String, name: String? = null)
    fun openPlaylist(url: String)
    fun openLocalPlaylist(id: Long)
    fun openSearch(query: String? = null)
    /** Opens the voice window; the words of a search go to [search], or to the search page. */
    fun listen(search: ((String) -> Unit)? = null)
    fun openSettings(category: String? = null)
    /** Moves subscriptions to or from another device with a QR code; [code] is one that was opened as a link. */
    fun moveChannels(code: String? = null)
    fun openHistory()
    fun openAccount()
    fun openDownloads()
    fun openNotices()
    fun openSubscriptionsManager()
    fun showVideoMenu(video: VideoItem, playlistId: Long? = null, fromHistory: Boolean = false)
    /** Downloads with the usual choices, or asks first (Settings › Downloads). */
    fun download(video: VideoItem)
    fun share(title: String, url: String)
    /** Asks whether the link starts at [atMs], where the video is now, or at its beginning. */
    /** Copies the address of this very moment, with Share one tap away. */
    fun copyMoment(video: VideoItem, atMs: Long?) {}
    fun shareVideo(video: VideoItem, atMs: Long?) = share(video.title, video.url)
    /** Shows how to make Android open YouTube links here. */
    fun setUpLinks() {}
    fun openUrl(url: String)
    fun toast(message: String, actionLabel: String? = null, action: (() -> Unit)? = null)
    fun back()
    /** On a TV: Home at once, with the video at the foot of the page. */
    fun goHome() {}
    fun handleLink(url: String): Boolean
}

/** Taps on the bottom-bar tab that is already showing its main page (the tab's route object). */
val LocalTabReselect = staticCompositionLocalOf<kotlinx.coroutines.flow.SharedFlow<Any>> { kotlinx.coroutines.flow.MutableSharedFlow() }

/** Runs [action] when the user taps the bottom-bar tab of [route] while already on it. */
@androidx.compose.runtime.Composable
fun OnTabReselect(route: Any, action: suspend () -> Unit) {
    val flow = LocalTabReselect.current
    val latest = androidx.compose.runtime.rememberUpdatedState(action)
    androidx.compose.runtime.LaunchedEffect(flow, route) { flow.collect { if (it::class == route::class) latest.value() } }
}
