package com.streamtube.app.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Panorama
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.PictureInPicture
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwipeDown
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import com.streamtube.app.ui.icons.AppIcons

/**
 * Every setting gets an icon, as in ReVanced's settings. The first rule whose words appear in the
 * title wins, so specific rules come before general ones.
 */
private val RULES: List<Pair<List<String>, () -> ImageVector>> = listOf(
    listOf("incognito") to { Icons.Outlined.VisibilityOff },
    listOf("small window") to { Icons.Outlined.PictureInPicture },
    listOf("ambient") to { Icons.Outlined.LightMode },
    listOf("big picture") to { Icons.Outlined.Panorama },
    listOf("video cards") to { Icons.Outlined.ViewAgenda },
    listOf("blocked") to { Icons.Outlined.Block },
    listOf("not interested") to { Icons.Outlined.Block },
    listOf("channel bells") to { Icons.Outlined.Notifications },
    listOf("coloured pages") to { Icons.Outlined.Palette },
    listOf("cut out sponsors") to { Icons.Outlined.ContentCut },
    listOf("sponsorblock") to { Icons.Outlined.Block },
    listOf("dearrow") to { Icons.Outlined.Image },
    listOf("download buttons") to { Icons.Outlined.Download },
    listOf("one-tap downloads") to { Icons.Outlined.Download },
    listOf("new uploads") to { Icons.Outlined.Download },
    listOf("download folder") to { Icons.Outlined.FolderOpen },
    listOf("downloads folder") to { Icons.Outlined.FolderOpen },
    listOf("default format") to { Icons.Outlined.VideoFile },
    listOf("end screen") to { Icons.Outlined.Dashboard },
    listOf("screen edges") to { Icons.Outlined.Fullscreen },
    listOf("fill the screen") to { Icons.Outlined.Fullscreen },
    listOf("fit this screen") to { Icons.Outlined.FitScreen },
    listOf("glass") to { Icons.Outlined.BlurOn },
    listOf("haze") to { Icons.Outlined.BlurOn },
    listOf("refresh rate") to { Icons.Outlined.Speed },
    listOf("interface size") to { Icons.Outlined.ZoomIn },
    listOf("keep it up to date") to { Icons.Outlined.SystemUpdate },
    listOf("ml kit") to { Icons.Outlined.Translate },
    listOf("mini player") to { Icons.Outlined.PictureInPicture },
    listOf("most replayed") to { Icons.Outlined.BarChart },
    listOf("names in the side") to { Icons.Outlined.Menu },
    listOf("progress line") to { Icons.Outlined.LinearScale },
    listOf("rescue") to { Icons.Outlined.Healing },
    listOf("size in the app") to { Icons.Outlined.PhotoSizeSelectLarge },
    listOf("skip silence") to { Icons.Outlined.GraphicEq },
    listOf("test the connection") to { Icons.Outlined.NetworkCheck },
    listOf("tv goes off") to { Icons.Outlined.PowerSettingsNew },
    listOf("nightly") to { Icons.Outlined.DarkMode },
    listOf("youtubedl") to { Icons.Outlined.Terminal },
    listOf("yt-dlp") to { Icons.Outlined.Terminal },
    listOf("dislikes on") to { Icons.Outlined.ThumbDown },
    listOf("server", "host") to { Icons.Outlined.Dns },
    listOf("pure black") to { Icons.Outlined.Contrast },
    listOf("material you") to { Icons.Outlined.Wallpaper },
    listOf("theme") to { Icons.Outlined.DarkMode },
    listOf("rounded") to { Icons.Outlined.RoundedCorner },
    listOf("start page") to { Icons.Outlined.Home },
    listOf("grid") to { Icons.Outlined.GridView },
    listOf("navigation bar") to { Icons.AutoMirrored.Outlined.Label },
    listOf("caption size") to { Icons.Outlined.FormatSize },
    listOf("caption", "captions") to { Icons.Outlined.ClosedCaption },
    listOf("language") to { Icons.Outlined.Translate },
    listOf("region") to { Icons.Outlined.Public },
    listOf("home feed") to { Icons.Outlined.DynamicFeed },
    listOf("explore") to { Icons.Outlined.Explore },
    listOf("shorts") to { AppIcons.ShortsOutlined },
    listOf("live") to { Icons.Outlined.LiveTv },
    listOf("upcoming") to { Icons.Outlined.Schedule },
    listOf("watched") to { Icons.Outlined.VisibilityOff },
    listOf("avatar") to { Icons.Outlined.AccountCircle },
    listOf("view count") to { Icons.Outlined.Visibility },
    listOf("subscriber") to { Icons.Outlined.Group },
    listOf("comment") to { Icons.AutoMirrored.Outlined.Comment },
    listOf("related") to { Icons.Outlined.VideoLibrary },
    listOf("description") to { Icons.Outlined.Description },
    listOf("chapter") to { Icons.Outlined.Bookmarks },
    listOf("seek bar preview", "dearrow thumbnails", "thumbnail") to { Icons.Outlined.Image },
    listOf("dearrow titles", "title") to { Icons.Outlined.Title },
    listOf("codec") to { Icons.Outlined.Memory },
    listOf("hold") to { Icons.Outlined.FastForward },
    listOf("speed") to { Icons.Outlined.Speed },
    listOf("audio only", "background") to { Icons.Outlined.Headphones },
    listOf("original audio") to { Icons.Outlined.RecordVoiceOver },
    listOf("wi-fi only") to { Icons.Outlined.Wifi },
    listOf("quality") to { Icons.Outlined.HighQuality },
    listOf("autoplay", "play next") to { Icons.Outlined.SkipNext },
    listOf("picture-in-picture") to { Icons.Outlined.PictureInPicture },
    listOf("resume") to { Icons.Outlined.Restore },
    listOf("loop") to { Icons.Outlined.Repeat },
    listOf("rotate") to { Icons.Outlined.ScreenRotation },
    listOf("hide controls", "minimum segment") to { Icons.Outlined.Timer },
    listOf("double-tap") to { Icons.Outlined.TouchApp },
    listOf("brightness") to { Icons.Outlined.BrightnessMedium },
    listOf("volume") to { Icons.AutoMirrored.Outlined.VolumeUp },
    listOf("swipe down") to { Icons.Outlined.SwipeDown },
    listOf("percentage") to { Icons.Outlined.Percent },
    listOf("dislike") to { Icons.Outlined.ThumbDown },
    listOf("notification") to { Icons.Outlined.Notifications },
    listOf("generate") to { Icons.Outlined.Refresh },
    listOf("user id") to { Icons.Outlined.Key },
    listOf("stats") to { Icons.Outlined.BarChart },
    listOf("enable sponsorblock") to { Icons.Outlined.Block },
    listOf("password") to { Icons.Outlined.Key },
    listOf("encrypted dns") to { Icons.Outlined.VpnLock },
    listOf("orbot") to { Icons.Outlined.VpnLock },
    listOf("port") to { Icons.Outlined.SettingsEthernet },
    listOf("proxy") to { Icons.Outlined.VpnLock },
    listOf("ipv4") to { Icons.Outlined.Lan },
    listOf("open downloads") to { Icons.Outlined.FolderOpen },
    listOf("clear") to { Icons.Outlined.DeleteSweep },
    listOf("search history") to { Icons.Outlined.Search },
    listOf("watch history") to { Icons.Outlined.History },
    listOf("restore") to { Icons.Outlined.Restore },
    listOf("equaliser") to { Icons.Outlined.Equalizer },
    listOf("app updates", "update source") to { Icons.Outlined.SystemUpdate },
    listOf("full backup", "automatic backup") to { Icons.Outlined.Backup },
    listOf("export") to { Icons.Outlined.FileUpload },
    listOf("import") to { Icons.Outlined.FileDownload },
    listOf("reset") to { Icons.Outlined.RestartAlt },
    listOf("privacy") to { Icons.Outlined.PrivacyTip },
    listOf("preview") to { Icons.Outlined.Preview },
    listOf("newpipe", "jetpack", "library", "libraries") to { Icons.Outlined.Code },
    listOf("about", "stream tube", "version") to { Icons.Outlined.Info },
)

/** The icon for a settings row with this title. */
fun settingIcon(title: String): ImageVector {
    val t = title.lowercase()
    return RULES.firstOrNull { (words, _) -> words.any { it in t } }?.second?.invoke() ?: Icons.Outlined.Tune
}
