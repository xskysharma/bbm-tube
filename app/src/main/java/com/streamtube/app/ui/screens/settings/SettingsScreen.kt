package com.streamtube.app.ui.screens.settings

import com.streamtube.app.ui.components.capsule
import com.streamtube.app.ui.showChooser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.focusGroup
import com.streamtube.app.ui.isTelevision
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import com.streamtube.app.ui.Adaptive
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import com.streamtube.app.AppContainer
import com.streamtube.app.R
import com.streamtube.app.BuildConfig
import com.streamtube.app.data.backup.FullBackup
import com.streamtube.app.data.backup.SubscriptionFormats
import com.streamtube.app.data.KeywordFilter
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.player.SoundPreset
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.update.about
import com.streamtube.app.data.prefs.SbCategory
import com.streamtube.app.data.prefs.SegmentAction
import com.streamtube.app.data.services.SponsorBlock
import com.streamtube.app.ui.AppActions
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.AppLogo
import com.streamtube.app.ui.components.BackTopBar
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.theme.StreamTubeTheme
import androidx.compose.ui.platform.LocalResources
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed
import java.util.Locale
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsCategory(val key: String, val title: String, val summary: String, val icon: ImageVector)

private fun settingsCategories(context: Context) = phoneCategories(context).let { all ->
    // A TV has no touch screen to swipe on, and settings of its own.
    if (context.isTelevision()) listOf(SettingsCategory("tv", "TV screen", "Size, edges, cards, menu and small window", Icons.Outlined.Tv)) + all.filter { it.key != "gestures" } else all
}

private fun phoneCategories(context: Context) = listOf(
    SettingsCategory("general", context.getString(R.string.settings_category_general), context.getString(R.string.settings_category_general_summary), Icons.Outlined.Palette),
    SettingsCategory("content", context.getString(R.string.settings_category_content), context.getString(R.string.settings_category_content_summary), Icons.Outlined.Visibility),
    SettingsCategory("player", context.getString(R.string.settings_category_player), context.getString(R.string.settings_category_player_summary), Icons.Outlined.PlayCircle),
    SettingsCategory("gestures", context.getString(R.string.settings_category_gestures), context.getString(R.string.settings_category_gestures_summary), Icons.Outlined.SwipeVertical),
    SettingsCategory("captions", context.getString(R.string.settings_category_captions), context.getString(R.string.settings_category_captions_summary), Icons.Outlined.ClosedCaption),
    SettingsCategory("shorts", context.getString(R.string.settings_category_shorts), context.getString(R.string.settings_category_shorts_summary), com.streamtube.app.ui.icons.AppIcons.ShortsOutlined),
    SettingsCategory("sponsorblock", context.getString(R.string.settings_category_sponsorblock), context.getString(R.string.settings_category_sponsorblock_summary), Icons.Outlined.Block),
    SettingsCategory("ryd", context.getString(R.string.settings_category_ryd), context.getString(R.string.settings_category_ryd_summary), Icons.Outlined.ThumbDown),
    SettingsCategory("dearrow", context.getString(R.string.settings_category_dearrow), context.getString(R.string.settings_category_dearrow_summary), Icons.Outlined.Title),
    SettingsCategory("downloads", context.getString(R.string.settings_category_downloads), context.getString(R.string.settings_category_downloads_summary), Icons.Outlined.Download),
    SettingsCategory("engine", "yt-dlp", "Version, updates, rescuing hard videos", Icons.Outlined.Build),
    SettingsCategory("bells", "Notifications", "Bells, sounds, quiet hours and what you are told", Icons.Outlined.Notifications),
    SettingsCategory("privacy", context.getString(R.string.settings_category_privacy), context.getString(R.string.settings_category_privacy_summary), Icons.Outlined.PrivacyTip),
    SettingsCategory("backup", context.getString(R.string.settings_category_backup), context.getString(R.string.settings_category_backup_summary), Icons.Outlined.FileUpload),
    SettingsCategory("network", context.getString(R.string.settings_category_network), context.getString(R.string.settings_category_network_summary), Icons.Outlined.Lan),
    SettingsCategory("about", context.getString(R.string.settings_category_about), context.getString(R.string.settings_category_about_summary), Icons.Outlined.Info),
)

private val ACCENTS = listOf(
    0xFFFF0033 to R.string.settings_accent_red,
    0xFF3EA6FF to R.string.settings_accent_blue,
    0xFF2BA640 to R.string.settings_accent_green,
    0xFFFFA000 to R.string.settings_accent_amber,
    0xFFAB47BC to R.string.settings_accent_purple,
    0xFF00BFA5 to R.string.settings_accent_teal,
    0xFFF0307E to R.string.settings_accent_pink,
    0xFFFF6D3A to R.string.settings_accent_coral,
    0xFF7C83FF to R.string.settings_accent_indigo,
    0xFFA4D65E to R.string.settings_accent_lime,
)

private val QUALITIES = listOf(0 to "Auto", 4320 to "4320p (8K)", 2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p", 240 to "240p", 144 to "144p")
private val DL_QUALITIES = listOf(4320 to "4320p (8K)", 2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")
private val DOWNLOAD_FORMATS = com.streamtube.app.data.ytdlp.DownloadFormat.entries
private val LANGUAGES = listOf(
    "" to "", "en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch", "it" to "Italiano",
    "pt" to "Português", "ru" to "Русский", "uk" to "Українська", "pl" to "Polski", "nl" to "Nederlands", "tr" to "Türkçe",
    "ar" to "العربية", "hi" to "हिन्दी", "ja" to "日本語", "ko" to "한국어", "zh-CN" to "中文 (简体)", "zh-TW" to "中文 (繁體)",
    "id" to "Bahasa Indonesia", "vi" to "Tiếng Việt", "th" to "ไทย",
)
private val REGION_CODES = listOf(
    "", "US", "GB", "IN", "CA", "AU", "DE", "FR", "ES", "IT", "NL", "PL", "SE", "BR", "MX",
    "AR", "JP", "KR", "TW", "RU", "UA", "TR", "ID", "PH", "VN", "TH", "EG", "SA", "ZA", "NG",
)

/** What a settings page needs to change things. */
class SettingsEnv(
    val c: AppContainer,
    val actions: AppActions,
    val scope: CoroutineScope,
    val context: Context,
    val pickImport: () -> Unit,
    val moveChannels: () -> Unit,
    val pickRestore: () -> Unit,
    val export: (ExportKind) -> Unit,
) {
    fun <T> set(key: Preferences.Key<T>, value: T) { scope.launch { c.settings.set(key, value) } }
    fun copy(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) actions.toast("$label copied")
    }
}

enum class ExportKind(val fileName: String, val mime: String) {
    NewPipe("newpipe_subscriptions.json", "application/json"),
    Opml("subscriptions.opml", "text/x-opml"),
    Takeout("subscriptions.csv", "text/csv"),
    Full("bbm_tube_backup.json", "application/json"),
}

private fun qualityIndex(list: List<Pair<Int, String>>, v: Int) = list.indexOfFirst { it.first == v }.coerceAtLeast(0)
private fun <T> idx(list: List<Pair<T, *>>, v: T) = list.indexOfFirst { it.first == v }.coerceAtLeast(0)

/** Settings items of one category, built from the current settings. */
fun categoryItems(key: String, s: AppSettings, env: SettingsEnv): List<PrefItem> = when (key) {
    "tv" -> tvItems(s, env)
    "general" -> generalItems(s, env).let { items -> if (env.context.isTelevision()) items.filter { it.title !in phoneOnly(env.context) } else items }
    "content" -> contentItems(s, env)
    "player" -> playerItems(s, env).let { items -> if (env.context.isTelevision()) items.filter { it.title !in TOUCH_ONLY } else items }
    "gestures" -> gestureItems(s, env)
    "captions" -> captionItems(s, env)
    "shorts" -> shortsItems(s, env)
    "sponsorblock" -> sponsorBlockItems(s, env)
    "ryd" -> rydItems(s, env)
    "dearrow" -> deArrowItems(s, env)
    "downloads" -> downloadItems(s, env)
    "privacy" -> privacyItems(s, env)
    "backup" -> backupItems(s, env)
    "network" -> networkItems(s, env)
    "engine" -> engineItems(s, env)
    "bells" -> noticeItems(s, env)
    "about" -> aboutItems(s, env)
    else -> emptyList()
}

private fun phoneOnly(c: Context) = setOf(c.getString(R.string.settings_nav_labels), c.getString(R.string.settings_grid_columns), "Glass navigation bar", "Interface size", "Highest refresh rate")

/** Player settings that need a touch screen, or that a TV has its own version of. */
private val TOUCH_ONLY = setOf("Background & picture-in-picture", "Background play", "Picture-in-picture", "Small window size", "Allow the small window", "Mini player style", "Rotate to fullscreen", "Hide controls after", "Ambient glow", "Default quality on mobile data")

private val UI_SIZES = listOf(80 to "Extra small", 90 to "Small", 100 to "Standard", 110 to "Large", 125 to "Extra large", 140 to "Largest")
private val GLASS = listOf("clear" to "Clear", "balanced" to "Balanced", "solid" to "Deep")

private fun sizeItem(s: AppSettings, e: SettingsEnv, text: String) =
    PrefItem.Choice("Interface size", UI_SIZES.map { it.second }, UI_SIZES.indices.minBy { kotlin.math.abs(UI_SIZES[it].first - s.uiScale) }, description = text, icon = Icons.Outlined.ZoomIn) { e.set(K.uiScale, UI_SIZES[it].first) }

private fun tvItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val cards = listOf("small" to "Small", "medium" to "Medium", "large" to "Large")
    val edges = (0..8).toList()
    return listOfNotNull(
        PrefItem.Group("Fit this screen"),
        sizeItem(s, e, "Text, pictures and buttons together. Pick a larger one for a sofa further away"),
        PrefItem.Choice("Screen edges", edges.map { if (it == 0) "Full screen" else "$it% free" }, s.tvEdge, description = "If the TV cuts off the menu or the sides, raise this until everything shows", icon = Icons.Outlined.FitScreen) { e.set(K.tvEdge, edges[it]) },
        PrefItem.Group("Pages"),
        PrefItem.Choice("Video cards", cards.map { it.second }, idx(cards, s.tvCards), description = "Smaller cards put more videos in a row", icon = Icons.Outlined.GridView) { e.set(K.tvCards, cards[it].first) },
        PrefItem.Toggle("Big picture on Home", "The chosen video fills the top of Home", "Home shows rows of videos only", s.tvHero, icon = Icons.Outlined.Wallpaper) { e.set(K.tvHero, it) },
        PrefItem.Choice("Menu", listOf("Along the top", "At the side"), if (s.tvMenu == "side") 1 else 0, description = "Along the top, the places keep their names and pages have the whole width", icon = Icons.Outlined.GridView) { e.set(K.tvMenu, if (it == 1) "side" else "top") },
        if (s.tvMenu != "side") null else PrefItem.Toggle("Names in the side menu", "The menu always shows its names", "The names show while the remote is in the menu", s.tvMenuOpen, icon = Icons.AutoMirrored.Outlined.Label) { e.set(K.tvMenuOpen, it) },
        PrefItem.Group("Picture"),
        PrefItem.Toggle("Match the video's frame rate", "The TV changes to a rate that suits each video. The screen may go dark for a second as it does", "Films at 24 or 25 pictures a second may judder a little on a 60 Hz TV", s.tvMatchRate, icon = Icons.Outlined.Speed) { e.set(K.tvMatchRate, it) },
        PrefItem.Group("Small window"),
        PrefItem.Choice("Size in the app", cards.map { it.second }, idx(cards, s.tvMini), description = "Back leaves the video playing at the bottom of the page, with Pause, Full screen and Stop beside it", icon = Icons.Outlined.PictureInPictureAlt) { e.set(K.tvMini, cards[it].first) },
        PrefItem.Toggle("Picture-in-picture over other apps", "Pressing Home while a video plays opens a small window, if this TV has them", "Pressing Home pauses the video", s.autoPip, icon = Icons.Outlined.PictureInPictureAlt) { e.set(K.autoPip, it) },
        PrefItem.Action("When the TV goes off", "The video pauses and keeps its place", icon = Icons.Outlined.PowerSettingsNew) { e.actions.toast("Nothing to set: BBM-Tube always pauses when the TV goes off") },
    )
}

private fun generalItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val context = e.context
    val appLocale = context.resources.configuration.locales[0]
    val themes = listOf("system" to R.string.settings_theme_system, "light" to R.string.settings_theme_light, "dark" to R.string.settings_theme_dark)
    val starts = listOf("home" to R.string.nav_home, "shorts" to R.string.nav_shorts, "subscriptions" to R.string.nav_subs, "library" to R.string.nav_you)
    val columns = listOf(context.getString(R.string.settings_automatic)) + (1..4).map {
        context.resources.getQuantityString(R.plurals.settings_column_count, it, it)
    }
    val accents = ACCENTS.map { (color, label) -> color to context.getString(label) }
    val accentTitle = context.getString(R.string.settings_accent)
    val accentSummary = if (s.dynamicColor) context.getString(R.string.settings_accent_wallpaper)
        else accents.firstOrNull { it.first == s.accent }?.second ?: context.getString(R.string.settings_accent_custom)
    return listOf(
        PrefItem.Group(context.getString(R.string.settings_group_appearance)),
        PrefItem.Choice(
            context.getString(R.string.settings_theme), themes.map { context.getString(it.second) },
            idx(themes, s.theme), icon = Icons.Outlined.DarkMode,
        ) { e.set(K.theme, themes[it].first) },
        PrefItem.Toggle(
            context.getString(R.string.settings_amoled), context.getString(R.string.settings_amoled_on), context.getString(R.string.settings_amoled_off),
            s.amoled, enabled = s.theme != "light", icon = Icons.Outlined.Contrast,
        ) { e.set(K.amoled, it) },
        PrefItem.Toggle(
            context.getString(R.string.settings_dynamic_color), context.getString(R.string.settings_dynamic_color_on), context.getString(R.string.settings_dynamic_color_off),
            s.dynamicColor, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, icon = Icons.Outlined.Wallpaper,
        ) { e.set(K.dynamicColor, it) },
        PrefItem.Custom(accentTitle, "$accentSummary ${accents.joinToString(" ") { it.second }}") {
            AccentPicker(accentTitle, accentSummary, accents, s.accent, enabled = !s.dynamicColor) { e.set(K.accent, it) }
        },
        PrefItem.Toggle(
            context.getString(R.string.settings_rounded), context.getString(R.string.settings_rounded_on), context.getString(R.string.settings_rounded_off),
            s.roundedThumbnails, icon = Icons.Outlined.RoundedCorner,
        ) { e.set(K.roundedThumbnails, it) },
        PrefItem.Group(context.getString(R.string.settings_group_layout)),
        sizeItem(s, e, "Text, pictures and buttons together, on top of Android's own display size"),
        PrefItem.Choice(
            context.getString(R.string.settings_start_page), starts.map { context.getString(it.second) },
            idx(starts, s.startPage), description = context.getString(R.string.settings_start_page_summary), icon = Icons.Outlined.Home,
        ) { e.set(K.startPage, starts[it].first) },
        PrefItem.Choice(
            context.getString(R.string.settings_grid_columns), columns, s.gridColumns.takeIf { it in columns.indices } ?: 0,
            description = context.getString(R.string.settings_grid_columns_summary), icon = Icons.Outlined.GridView,
        ) { e.set(K.gridColumns, it) },
        PrefItem.Toggle(
            context.getString(R.string.settings_nav_labels), context.getString(R.string.settings_nav_labels_on), context.getString(R.string.settings_nav_labels_off),
            s.showNavLabels, icon = Icons.AutoMirrored.Outlined.Label,
        ) { e.set(K.showNavLabels, it) },
        PrefItem.Toggle("Glass navigation bar", "The bar floats over the page as frosted glass", "The bar has its own solid row", s.glassBar, icon = Icons.Outlined.BlurOn) { e.set(K.glassBar, it) },
        PrefItem.Toggle("Glass theme", "Menus, sheets and dialogs are frosted glass over the page", "Menus, sheets and dialogs are solid", s.glassTheme, icon = Icons.Outlined.BlurOn) { e.set(K.glassTheme, it) },
        PrefItem.Choice("Glass look", GLASS.map { it.second }, idx(GLASS, s.glassLook), enabled = s.glassTheme, icon = Icons.Outlined.BlurOn,
            description = "How much of the page shows through. Text stays readable with all three",
            optionDescriptions = listOf("Bright and see-through", "Soft and frosted", "Nearly solid, for the strongest contrast")) { e.set(K.glassLook, GLASS[it].first) },
        PrefItem.Toggle("Coloured pages", "Channel and playlist pages take on the colour of their picture", "Pages keep the plain background", s.pageTint, icon = Icons.Outlined.Palette) { e.set(K.pageTint, it) },
        PrefItem.Toggle("Keep videos smooth", "Takes the next lower quality for a video this device or the connection can't keep up with. A quality you pick yourself stays", "A video keeps its quality, even if it stutters", s.smooth, icon = Icons.Outlined.Speed) { e.set(K.smooth, it) },
        PrefItem.Toggle("Highest refresh rate", "Asks the screen for its fastest mode (120 Hz on the Find X9 Pro)", "Android picks the refresh rate", s.highRefresh, icon = Icons.Outlined.Speed) { e.set(K.highRefresh, it) },
        PrefItem.Group("Links"),
        PrefItem.Custom("YouTube links", "open links default browser share") { LinksRow(e) },
        PrefItem.Group(context.getString(R.string.settings_language_group)),
        PrefItem.Action(
            context.getString(R.string.settings_app_language),
            context.getString(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.settings_app_language_picker else R.string.settings_app_language_system),
            icon = Icons.Outlined.Translate,
            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val uri = Uri.fromParts("package", context.packageName, null)
                try {
                    context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, uri))
                } catch (_: ActivityNotFoundException) {
                    e.actions.toast(context.getString(R.string.settings_app_language_unavailable))
                }
            }
        },
        PrefItem.Choice(
            context.getString(R.string.settings_youtube_language),
            LANGUAGES.map { (code, _) ->
                if (code.isEmpty()) context.getString(R.string.settings_device_language)
                else Locale.forLanguageTag(code).getDisplayName(appLocale)
            },
            idx(LANGUAGES, s.contentLanguage), description = context.getString(R.string.settings_youtube_language_summary),
            icon = Icons.Outlined.Translate,
        ) { e.set(K.contentLanguage, LANGUAGES[it].first) },
        PrefItem.Choice(
            context.getString(R.string.settings_region),
            REGION_CODES.map { code ->
                if (code.isEmpty()) context.getString(R.string.settings_automatic)
                else Locale.Builder().setRegion(code).build().getDisplayCountry(appLocale)
            },
            REGION_CODES.indexOf(s.region).coerceAtLeast(0), description = context.getString(R.string.settings_region_summary),
            icon = Icons.Outlined.Public,
        ) { e.set(K.region, REGION_CODES[it]) },
    )
}

private fun contentItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val feeds = listOf("foryou" to "For you", "subscriptions" to "Subscriptions only")
    return listOf(
        PrefItem.Group(e.context.getString(R.string.nav_home)),
        PrefItem.Choice(
            "Home feed", feeds.map { it.second }, idx(feeds, s.homeFeed),
            optionDescriptions = listOf("Related to what you watch, mixed with new uploads from subscriptions", "Only the latest videos from channels you follow"),
        ) { e.set(K.homeFeed, feeds[it].first) },
        *(if (s.homeFeed == "subscriptions") emptyArray() else arrayOf<PrefItem>(PrefItem.Choice(
            "Your channels on Home", com.streamtube.app.data.HomeShare.entries.map { it.label }, com.streamtube.app.data.HomeShare.of(s.homeShare).ordinal,
            description = "How much of Home comes from channels you subscribe to.", optionDescriptions = com.streamtube.app.data.HomeShare.entries.map { it.detail },
        ) { e.set(K.homeShare, com.streamtube.app.data.HomeShare.entries[it].key) })),
        PrefItem.Toggle("Hide Explore chips", "Home shows only All and Recently uploaded", "Home shows Gaming, Music, Podcasts, Live and Movies", s.hideExplore) { e.set(K.hideExplore, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_hidden_videos)),
        PrefItem.Toggle("Hide Shorts", "Shorts are hidden from feeds, search and the Shorts shelf", "Shorts are shown", s.hideShorts) { e.set(K.hideShorts, it) },
        PrefItem.Toggle("Hide Shorts button", "The Shorts tab is removed from the navigation bar", "The Shorts tab is shown", s.hideShortsNavButton) { e.set(K.hideShortsNavButton, it) },
        PrefItem.Toggle("Hide live streams", "Live streams are hidden from feeds", "Live streams are shown", s.hideLive) { e.set(K.hideLive, it) },
        PrefItem.Toggle("Hide upcoming / premieres", "Scheduled videos are hidden", "Scheduled videos are shown", s.hideUpcoming) { e.set(K.hideUpcoming, it) },
        PrefItem.Toggle("Hide watched videos", "Videos in your history are hidden from feeds", "Watched videos show a progress bar", s.hideWatched) { e.set(K.hideWatched, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_video_details)),
        PrefItem.Toggle("Hide channel avatars", "Feeds show no channel pictures", "Channel pictures are shown", s.hideChannelAvatars) { e.set(K.hideChannelAvatars, it) },
        PrefItem.Toggle("Hide view counts", "View counts are hidden", "View counts are shown", s.hideViewCounts) { e.set(K.hideViewCounts, it) },
        PrefItem.Toggle("Hide subscriber counts", "Subscriber counts are hidden", "Subscriber counts are shown", s.hideSubscriberCounts) { e.set(K.hideSubscriberCounts, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_watch_page)),
        PrefItem.Toggle("Hide comments", "The comments section is hidden", "Comments are shown", s.hideComments) { e.set(K.hideComments, it) },
        PrefItem.Toggle("Hide related videos", "No suggestions under the video", "Related videos are shown", s.hideRelated) { e.set(K.hideRelated, it) },
        PrefItem.Toggle("Hide description", "The description box is hidden", "The description box is shown", s.hideDescription) { e.set(K.hideDescription, it) },
        PrefItem.Toggle("Hide chapters", "Chapters are hidden from the page and the seek bar", "Chapters are shown", s.hideChapters) { e.set(K.hideChapters, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_filters)),
        PrefItem.Custom("Blocked keywords", s.blockedKeywords.joinToString(" ")) { BlockedKeywords(s, e) },
        PrefItem.Toggle("Blocked keywords hide comments too", "Comments with a blocked word are left out", "Blocked words only hide videos", s.filterComments) { e.set(K.filterComments, it) },
        PrefItem.Custom("Blocked channels", "unblock") { BlockedChannels(e) },
        PrefItem.Action(
            "Videos marked Not interested",
            if (s.notInterested.isEmpty()) "None" else "${s.notInterested.size} hidden from your feeds. Tap to show them again.",
            Icons.Outlined.RestartAlt,
        ) {
            if (s.notInterested.isNotEmpty()) { e.set(K.notInterested, emptySet()); e.actions.toast("Those videos can show up in your feeds again") }
        },
    )
}

/** Opens Android's page where the user lets BBM-Tube show its window over other apps. */
private fun allowOverlay(e: SettingsEnv) {
    val page = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", e.context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    e.actions.toast("Allow BBM-Tube to display over other apps")
    runCatching { e.context.startActivity(page) }.onFailure { e.actions.toast("Open Android's settings and allow BBM-Tube to display over other apps") }
}

private val WINDOW_SIZES = listOf("system" to "Android's own") + com.streamtube.app.player.WindowSize.entries.map { it.key to it.label }

private fun playerItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val codecs = listOf("auto" to "Automatic", "av1" to "AV1", "vp9" to "VP9", "h264" to "H.264 (AVC)")
    val timeouts = listOf(2, 3, 4, 5, 8)
    val boosts = listOf(0, 3, 6, 9, 12, 15)
    val caches = listOf(0, 256, 512, 1024, 2048, 4096)
    val miniPlayers = listOf("classic" to "Docked bar (Classic)", "youtube" to "Floating window (YouTube)")
    return listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_quality)),
        PrefItem.Choice("Default quality on Wi-Fi", QUALITIES.map { it.second }, qualityIndex(QUALITIES, s.qualityWifi), description = "Maximum resolution to start videos at.") { e.set(K.qualityWifi, QUALITIES[it].first) },
        PrefItem.Choice("Default quality on mobile data", QUALITIES.map { it.second }, qualityIndex(QUALITIES, s.qualityMobile)) { e.set(K.qualityMobile, QUALITIES[it].first) },
        PrefItem.Toggle("Remember last quality", "The quality you pick becomes the default", "Each video starts at the default quality", s.rememberQuality) { e.set(K.rememberQuality, it) },
        PrefItem.Choice(
            "Preferred codec", codecs.map { it.second }, idx(codecs, s.preferredCodec),
            optionDescriptions = listOf("Picks what your device decodes best", "Best quality per bit; needs hardware support for smooth playback", "Widely supported, up to 4K", "Most compatible, max 1080p, least battery use"),
        ) { e.set(K.preferredCodec, codecs[it].first) },
        PrefItem.Group(e.context.getString(R.string.settings_group_playback)),
        floatChoice("Default speed", SPEEDS, s.defaultSpeed, { Format.speed(it) }) { e.set(K.defaultSpeed, it) },
        PrefItem.Toggle("Remember speed per channel", "Each channel keeps the speed you last used", "Every video starts at the default speed", s.rememberSpeedPerChannel) { e.set(K.rememberSpeedPerChannel, it) },
        PrefItem.Toggle("Autoplay next video", "The next video in the queue or Up next plays", "Playback stops at the end", s.autoplayNext) { e.set(K.autoplayNext, it) },
        PrefItem.Toggle("End screen cards", "The creator's suggested videos and channel show over the last seconds", "End screen cards are hidden", s.showEndScreens) { e.set(K.showEndScreens, it) },
        PrefItem.Toggle("Loop videos by default", "Videos repeat", "Videos play once", s.loop) { e.set(K.loop, it) },
        PrefItem.Toggle("Resume where you left off", "Videos continue from where you stopped", "Videos start from the beginning", s.resumePlayback) { e.set(K.resumePlayback, it) },
        PrefItem.Toggle("Audio only by default", "Videos start as audio, saving data", "Videos start with picture", s.audioOnly) { e.set(K.audioOnly, it) },
        PrefItem.Toggle("Force original audio", "Plays the original language instead of auto-dubbed tracks", "Uses YouTube's default audio track", s.forceOriginalAudio) { e.set(K.forceOriginalAudio, it) },
        PrefItem.Toggle("Music at normal speed", "Music videos always start at 1x, whatever the default or channel speed", "Music follows the default and channel speed", s.musicNormalSpeed) { e.set(K.musicNormalSpeed, it) },
        PrefItem.Toggle("Skip silence", "Silent gaps are skipped", "Silent gaps play", s.skipSilence) { e.set(K.skipSilence, it) },
        PrefItem.Choice("Equaliser", SoundPreset.entries.map { it.label }, SoundPreset.entries.indexOf(SoundPreset.of(s.equaliser)), description = "Shapes the sound on speakers and headphones.",
            optionDescriptions = SoundPreset.entries.map { it.detail ?: "The sound as it was made" }) { e.set(K.equaliser, SoundPreset.entries[it].key) },
        PrefItem.Choice("Volume boost", boosts.map { if (it == 0) "Off" else "+$it dB" }, boosts.indexOf(s.volumeBoost).coerceAtLeast(0), description = "Makes quiet videos louder. High values can distort.") { e.set(K.volumeBoost, boosts[it]) },
        PrefItem.Choice("Keep watched video", caches.map { if (it == 0) "Off" else if (it < 1024) "$it MB" else "${it / 1024} GB" }, caches.indexOf(s.mediaCacheMb).coerceAtLeast(0), description = "Rewinding and rewatching use no data. A new size counts from the next start.") { e.set(K.mediaCacheMb, caches[it]) },
        PrefItem.Group(e.context.getString(R.string.settings_group_background_pip)),
        PrefItem.Toggle("Background play", "Keeps playing with the screen off or in other apps", "Pauses when you leave the app", s.backgroundPlay) { e.set(K.backgroundPlay, it) },
        PrefItem.Toggle("Picture-in-picture", "Leaving the app during playback opens a small window", "Leaving the app doesn't open a window", s.autoPip) { e.set(K.autoPip, it) },
        PrefItem.Choice(
            "Small window size", WINDOW_SIZES.map { it.second }, idx(WINDOW_SIZES, s.pipSize),
            description = if (e.context.isTelevision()) "The window that stays over other apps. One of its buttons changes the size." else "The window that stays over other apps. Pinch it or drag a lower corner for any size, double-tap it for the next of these.",
            optionDescriptions = listOf("Android's own window. Pinch it to resize", "About half the screen's width", "About two thirds of the width", "Almost the whole width"),
        ) { i ->
            e.set(K.pipSize, WINDOW_SIZES[i].first)
            e.set(K.pipZoom, 1f)
            if (i > 0 && !e.c.floating.allowed) allowOverlay(e)
        },
        *(if (s.pipSize == "system" || e.c.floating.allowed) emptyArray() else arrayOf<PrefItem>(PrefItem.Action(
            "Allow the small window", "Until then Android's own window opens. If Android greys the switch out, open the app's info page, tap the three dots and choose Allow restricted settings.", Icons.Outlined.ErrorOutline,
        ) { allowOverlay(e) })),
        PrefItem.Group(e.context.getString(R.string.settings_group_player_layout)),
        PrefItem.Choice(
            "Mini player style", miniPlayers.map { it.second }, idx(miniPlayers, s.miniPlayerStyle),
            optionDescriptions = listOf("A full-width bar above the tabs, with title and buttons", "A small video you can drag, pinch to resize and tuck into the screen edge, like the YouTube app"),
        ) { e.set(K.miniPlayerStyle, miniPlayers[it].first) },
        PrefItem.Toggle("Rotate to fullscreen", "Turning the phone sideways opens fullscreen", "Fullscreen opens only from its button", s.rotateToFullscreen) { e.set(K.rotateToFullscreen, it) },
        PrefItem.Choice("Hide controls after", timeouts.map { "$it seconds" }, timeouts.indexOf(s.controlsTimeoutSec).coerceAtLeast(1)) { e.set(K.controlsTimeoutSec, timeouts[it]) },
        PrefItem.Toggle("Show video title in player", "The title shows in the top corner of the player", "The player shows no title", s.showTitleInPlayer) { e.set(K.showTitleInPlayer, it) },
        PrefItem.Toggle("Seek bar preview thumbnails", "Dragging the seek bar shows a preview frame", "Dragging shows only the time", s.seekbarThumbnails) { e.set(K.seekbarThumbnails, it) },
        PrefItem.Toggle("Progress line when controls are hidden", "A thin line stays along the bottom of the video", "The line hides with the controls", s.progressWhenHidden) { e.set(K.progressWhenHidden, it) },
        PrefItem.Toggle("Fill the screen", "Fullscreen starts zoomed in, with no black bars. Pinch to change it", "Fullscreen shows the whole picture. Pinch out to fill the screen", s.zoomToFill) { e.set(K.zoomToFill, it) },
        PrefItem.Toggle("Ambient glow", "The page under the video takes on the picture's colour in dark mode", "The page under the video stays plain", s.ambient) { e.set(K.ambient, it) },
        PrefItem.Toggle("Most replayed", "The replay curve shows over the seek bar while you drag it", "No replay curve", s.heatmap) { e.set(K.heatmap, it) },
        PrefItem.Toggle("Chapters on the seek bar", "The seek bar is split at chapters", "The seek bar is one line", s.seekbarChapters) { e.set(K.seekbarChapters, it) },
    )
}

private fun gestureItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val seeks = listOf(5, 10, 15, 20, 30)
    return listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_taps)),
        PrefItem.Choice("Double-tap to seek", seeks.map { "$it seconds" }, seeks.indexOf(s.doubleTapSeekSec).coerceAtLeast(1), description = "Double-tap the left or right side of the player to jump back or ahead. Tap again to add more.") { e.set(K.doubleTapSeekSec, seeks[it]) },
        PrefItem.Toggle("Hold for speed", "Touch and hold the player to play faster", "Holding does nothing", s.holdForSpeed) { e.set(K.holdForSpeed, it) },
        floatChoice("Hold speed", HOLD_SPEEDS, s.holdSpeed, { Format.speed(it) }, enabled = s.holdForSpeed) { e.set(K.holdSpeed, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_swipe_controls)),
        PrefItem.Toggle("Swipe for brightness", "Swipe up or down on the left side to change brightness", "Swiping on the left side does nothing", s.swipeBrightness) { e.set(K.swipeBrightness, it) },
        PrefItem.Toggle("Swipe for volume", "Swipe up or down on the right side to change volume", "Swiping on the right side does nothing", s.swipeVolume) { e.set(K.swipeVolume, it) },
        PrefItem.Toggle("Swipe down to exit fullscreen", "Swiping down in the middle leaves fullscreen", "Use the button to leave fullscreen", s.swipeToDismissFullscreen) { e.set(K.swipeToDismissFullscreen, it) },
    )
}

private fun captionItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Captions on by default", "Captions turn on when a video has them", "Turn captions on from the player", s.captionsByDefault) { e.set(K.captionsByDefault, it) },
    PrefItem.Choice("Preferred language", LANGUAGES.map { if (it.first.isEmpty()) "Same as the app" else it.second }, idx(LANGUAGES, s.captionLanguage), description = "Used when captions turn on automatically. Auto-generated captions are used if no others exist.") { e.set(K.captionLanguage, LANGUAGES[it].first) },
    floatChoice("Caption size", CAPTION_SIZES, s.captionScale, { if (it == 1f) "100% (default)" else "${(it * 100).toInt()}%" }) { e.set(K.captionScale, it) },
    PrefItem.Toggle("Caption background", "Captions sit on a dark box", "Captions have an outline and no box", s.captionBackground) { e.set(K.captionBackground, it) },
    PrefItem.Custom("Preview", "") { CaptionPreview(s) },
)

private fun shortsItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Play next automatically", "The next Short plays when one ends", "Shorts loop until you swipe", s.shortsAutoAdvance) { e.set(K.shortsAutoAdvance, it) },
    PrefItem.Toggle("Full screen Shorts", "The navigation bar and system bars hide while you watch Shorts; go back to leave", "The navigation bar stays below Shorts", s.shortsFullscreen) { e.set(K.shortsFullscreen, it) },
    PrefItem.Toggle("Open Shorts in the regular player", "Shorts open like normal videos, with the seek bar and settings", "Shorts open in the vertical Shorts player", s.shortsInRegularPlayer) { e.set(K.shortsInRegularPlayer, it) },
    PrefItem.Toggle("Dislikes on Shorts", "Return YouTube Dislike counts show on Shorts", "Shorts show no dislike count", s.rydShorts, enabled = s.rydEnabled) { e.set(K.rydShorts, it) },
    PrefItem.Toggle("Hide Shorts", "Shorts are hidden from feeds and search", "Shorts are shown", s.hideShorts) { e.set(K.hideShorts, it) },
)

private fun sponsorBlockItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val actions = SegmentAction.entries
    val mins = listOf(0f, 1f, 2f, 3f, 5f, 10f)
    val items = mutableListOf<PrefItem>(
        PrefItem.Toggle("Enable SponsorBlock", "Segments are skipped or shown as you choose below", "SponsorBlock is off", s.sbEnabled) { e.set(K.sbEnabled, it) },
        PrefItem.Custom("About SponsorBlock", "crowdsourced") {
            Text(
                "SponsorBlock is a crowdsourced database of sponsor segments, intros and other parts of videos you may want to skip. Videos are looked up by a short hash prefix, so the server never learns what you watch.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        },
        PrefItem.Group(e.context.getString(R.string.settings_group_segments)),
    )
    SbCategory.entries.forEach { cat ->
        items += PrefItem.Choice(
            cat.label, actions.map { it.label }, actions.indexOf(s.sbAction(cat)),
            summary = s.sbAction(cat).label, description = cat.description, enabled = s.sbEnabled,
            leading = Color(cat.color),
        ) { e.scope.launch { e.c.settings.setSbAction(cat, actions[it]) } }
    }
    items += listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_behavior)),
        PrefItem.Toggle("Show skip notifications", "A message with Undo appears after a skip", "Segments are skipped silently", s.sbShowToast, enabled = s.sbEnabled) { e.set(K.sbShowToast, it) },
        PrefItem.Choice("Minimum segment duration", mins.map { if (it == 0f) "No minimum" else "${it.toInt()} seconds" }, mins.indexOf(s.sbMinDuration).coerceAtLeast(0), description = "Shorter segments are ignored.", enabled = s.sbEnabled) { e.set(K.sbMinDuration, mins[it]) },
        PrefItem.Group(e.context.getString(R.string.settings_group_contributions)),
        PrefItem.Custom("Your SponsorBlock stats", "stats time saved") { SponsorBlockStats(s, e) },
        PrefItem.Action("Private user ID", "Tap to copy. Keep it secret: it lets anyone submit as you.", Icons.Outlined.ContentCopy) { e.copy("Private ID", s.sbUserId) },
        PrefItem.Input("Change private user ID", "", "Paste an ID from another device to keep your stats", "At least 30 characters") { v ->
            if (v.length >= 30) e.set(K.sbUserId, v) else e.actions.toast("A private ID has at least 30 characters")
        },
        PrefItem.Action("Generate a new ID", "Starts fresh stats", Icons.Outlined.Refresh, confirm = "Your current ID will be replaced. Copy it first if you want to keep your stats.") {
            e.set(K.sbUserId, SponsorBlock.newUserId()); e.actions.toast("New SponsorBlock ID created")
        },
        PrefItem.Input("Server", s.sbServer, s.sbServer, "https://sponsor.ajay.app") { v -> e.set(K.sbServer, v.ifBlank { AppSettings().sbServer }.trimEnd('/')) },
    )
    return items
}

private fun rydItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Show dislikes", "Dislike counts appear next to the dislike button", "Dislike counts are hidden", s.rydEnabled) { e.set(K.rydEnabled, it) },
    PrefItem.Toggle("Show as percentage", "Dislikes show as a percentage of votes", "Dislikes show as a number", s.rydPercentage, enabled = s.rydEnabled) { e.set(K.rydPercentage, it) },
    PrefItem.Toggle("Dislikes on Shorts", "Shorts show dislike counts", "Shorts show no dislike count", s.rydShorts, enabled = s.rydEnabled) { e.set(K.rydShorts, it) },
    PrefItem.Custom("About", "returnyoutubedislike.com") {
        Text(
            "Dislike counts come from returnyoutubedislikeapi.com. They're estimated from archived data and extension users' votes, so they aren't exact.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    },
)

private fun deArrowItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("DeArrow titles", "Clickbait titles are replaced with community ones", "Original video titles", s.daTitles) { e.set(K.daTitles, it) },
    PrefItem.Toggle("DeArrow thumbnails", "Thumbnails are replaced with a frame from the video", "Original thumbnails", s.daThumbnails) { e.set(K.daThumbnails, it) },
    PrefItem.Group(e.context.getString(R.string.settings_group_servers)),
    PrefItem.Input("API server", s.daServer, s.daServer, "https://sponsor.ajay.app") { e.set(K.daServer, it.ifBlank { AppSettings().daServer }.trimEnd('/')) },
    PrefItem.Input("Thumbnail server", s.daThumbServer, s.daThumbServer, "https://dearrow-thumb.ajay.app") { e.set(K.daThumbServer, it.ifBlank { AppSettings().daThumbServer }.trimEnd('/')) },
)

private fun downloadItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Choice("Default format", DOWNLOAD_FORMATS.map { it.label }, DOWNLOAD_FORMATS.indexOf(com.streamtube.app.data.ytdlp.DownloadFormat.of(s.dlFormat)), optionDescriptions = DOWNLOAD_FORMATS.map { it.detail }) { e.set(K.dlFormat, DOWNLOAD_FORMATS[it].key) },
    PrefItem.Choice("Default quality", DL_QUALITIES.map { it.second }, qualityIndex(DL_QUALITIES, s.dlQuality), description = "The closest lower one is used when a video doesn't have it.") { e.set(K.dlQuality, DL_QUALITIES[it].first) },
    PrefItem.Toggle("Audio only by default", "Downloads save just the audio (M4A)", "Downloads save video with audio", s.dlAudioOnly) { e.set(K.dlAudioOnly, it) },
    PrefItem.Toggle("Put subtitles in videos", "English and the original language, when there are any", "Videos are saved without subtitles", s.dlSubtitles) { e.set(K.dlSubtitles, it) },
    PrefItem.Toggle("Cut out sponsors", "Sponsored parts are removed from the file", "Downloads keep the whole video", s.dlCutSponsors) { e.set(K.dlCutSponsors, it) },
    PrefItem.Custom("Download folder", "sd card storage save usb location") { com.streamtube.app.ui.components.FolderRow(Modifier.padding(horizontal = 20.dp)) },
    PrefItem.Toggle("Download buttons", "Videos and Shorts have their own download button", "Download is in the ⋮ menu and under the player", s.dlButtons) { e.set(K.dlButtons, it) },
    PrefItem.Toggle("One-tap downloads", "The button starts at once, with the choices on this page", "The button asks for format and quality first", s.dlOneTap) { e.set(K.dlOneTap, it) },
    PrefItem.Toggle("Save new uploads by itself", "New videos from channels whose bell is on are downloaded as they are found", "New uploads only bring a notification", s.dlNewUploads) { e.set(K.dlNewUploads, it) },
    PrefItem.Toggle("Download on Wi-Fi only", "Downloads wait for an unmetered network", "Downloads use any network", s.dlWifiOnly) { e.set(K.dlWifiOnly, it) },
    PrefItem.Toggle(
        "Save to Downloads folder", "Files go to Download/BBM-Tube, visible to other apps", "Files stay private to BBM-Tube",
        s.dlPublicFolder, enabled = s.dlFolder.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
    ) { e.set(K.dlPublicFolder, it) },
    PrefItem.Action("Open downloads", null, Icons.AutoMirrored.Outlined.ArrowForward) { e.actions.openDownloads() },
)

private fun engineItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Custom("yt-dlp", "version update") { EngineRow(e) },
    PrefItem.Toggle("Rescue videos that won't play", "yt-dlp has a go when the built-in player can't open a video, as with age limits and bot checks", "Only the built-in extractor is used", s.ytdlpFallback) { e.set(K.ytdlpFallback, it) },
    PrefItem.Toggle("Keep it up to date", "Looks for a new version once a day", "Update by hand above", s.ytdlpAutoUpdate) { e.set(K.ytdlpAutoUpdate, it) },
    PrefItem.Toggle("Nightly versions", "Fixes arrive sooner, with a small risk of new faults", "Stable versions only", s.ytdlpNightly) { e.set(K.ytdlpNightly, it) },
    PrefItem.Custom("About yt-dlp", "cookies age") {
        Text(
            "yt-dlp also makes the 4K, Opus and MP3 downloads, and downloads from other sites: share a link to BBM-Tube. When you signed in with the browser, YouTube requests go out as you, which age-limited videos need.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    },
)

private fun privacyItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Incognito", "Nothing you watch or search is saved here or sent to your account", "Watches and searches are saved as you chose below", s.incognito) { e.set(K.incognito, it) },
    PrefItem.Group(e.context.getString(R.string.settings_group_watch_history)),
    PrefItem.Toggle("Save watch history", "Kept on this device, and in your YouTube history when signed in with the TV code", "Watch history is paused", s.saveWatchHistory) { e.set(K.saveWatchHistory, it) },
    PrefItem.Action("Clear watch history", "Removes every watched video and resume position", Icons.Outlined.DeleteOutline, destructive = true, confirm = "All watch history will be deleted. This can't be undone.") {
        e.scope.launch { e.c.library.clearHistory(); e.actions.toast("Watch history cleared") }
    },
    PrefItem.Group(e.context.getString(R.string.settings_group_search_history)),
    PrefItem.Toggle("Save search history", "Searches are suggested again later", "Searches aren't saved", s.saveSearchHistory) { e.set(K.saveSearchHistory, it) },
    PrefItem.Action("Clear search history", null, Icons.Outlined.DeleteOutline, destructive = true, confirm = "All saved searches will be deleted.") {
        e.scope.launch { e.c.library.clearSearches(); e.actions.toast("Search history cleared") }
    },
    PrefItem.Custom("Privacy", "account google") {
        Text(
            "BBM-Tube has no account of its own. Everything (subscriptions, history, playlists) stays on this device. Video pages are fetched straight from YouTube; SponsorBlock and DeArrow use hash prefixes so they don't learn what you watch.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        )
    },
)

private val BACKUP_DAYS = listOf(0 to "Off", 1 to "Every day", 7 to "Every week", 30 to "Every month")

private fun backupItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Choice(
        "Automatic backup", BACKUP_DAYS.map { it.second }, idx(BACKUP_DAYS, s.autoBackupDays),
        description = "A full backup, watch history included, " + (if (android.os.Build.VERSION.SDK_INT >= 29) "in Download/BBM-Tube/Backups" else "in the app's own folder, which goes with the app") + ". The newest five are kept." +
            if (s.lastAutoBackup > 0) " Last one: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(s.lastAutoBackup) + "." else "",
    ) { e.set(K.autoBackupDays, BACKUP_DAYS[it].first) },
    PrefItem.Group(e.context.getString(R.string.settings_group_import)),
    PrefItem.Action("Move channels by QR code", "To or from a phone, TV or computer on the same Wi-Fi", Icons.Outlined.QrCode2) { e.moveChannels() },
    PrefItem.Action("Import subscriptions", "Google Takeout CSV, NewPipe JSON, FreeTube, OPML or a BBM-Tube backup", Icons.Outlined.FileDownload) { e.pickImport() },
    PrefItem.Action("Restore full backup", "Subscriptions, history, playlists and settings", Icons.Outlined.RestartAlt) { e.pickRestore() },
    PrefItem.Group(e.context.getString(R.string.settings_group_export)),
    PrefItem.Action("Export subscriptions (NewPipe JSON)", "Works with NewPipe, LibreTube, Tubular and others", Icons.Outlined.FileUpload) { e.export(ExportKind.NewPipe) },
    PrefItem.Action("Export subscriptions (OPML)", "For RSS readers", Icons.Outlined.FileUpload) { e.export(ExportKind.Opml) },
    PrefItem.Action("Export subscriptions (YouTube CSV)", "The format of Google Takeout", Icons.Outlined.FileUpload) { e.export(ExportKind.Takeout) },
    PrefItem.Action("Export full backup", "Everything BBM-Tube stores, in one file", Icons.Outlined.FileUpload) { e.export(ExportKind.Full) },
)

private fun networkItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val types = listOf("none" to "No proxy", "http" to "HTTP", "socks" to "SOCKS5")
    val dns = listOf("auto" to "Automatic") + com.streamtube.app.data.net.DnsProvider.entries.map { it.key to it.label } + ("off" to "Off")
    val on = s.proxyType != "none"
    val login = e.c.proxyLogin
    return listOf(
        PrefItem.Custom("Test the connection", "blocked network country check test") { ConnectionRow(s) },
        PrefItem.Group("Blocked networks"),
        PrefItem.Choice(
            "Encrypted DNS", dns.map { it.second }, idx(dns, s.secureDns),
            description = when (s.secureDns) {
                "auto" -> "Steps in by itself when a network hides or fakes YouTube's address."
                "off" -> "Names are looked up the network's way, which it can read and block."
                else -> "Every name is looked up encrypted, so the network can't read or change the answers."
            },
        ) { e.set(K.secureDns, dns[it].first) },
        PrefItem.Toggle("Use IPv4 only", "New requests use IPv4. Turn off if YouTube flags your IPv4 address", "IPv4 and IPv6 are used", s.ipv4Only) { e.set(K.ipv4Only, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_proxy)),
        PrefItem.Choice("Proxy type", types.map { it.second }, idx(types, s.proxyType), description = if (on && s.proxyOnlyBlocked) "Only a blocked video goes through it." else if (on) "Lists, videos and downloads go through it, never around it. The sign-in page, caption translation and yt-dlp's own updates don't use it." else "") { e.set(K.proxyType, types[it].first) },
        PrefItem.Toggle("Only for videos blocked in your country", "Everything goes the usual way. A blocked video is tried again through the proxy", "The proxy is used for everything", s.proxyOnlyBlocked, enabled = on) { e.set(K.proxyOnlyBlocked, it) },
        PrefItem.Input("Host", s.proxyHost, s.proxyHost.ifBlank { "Not set" }, "127.0.0.1", enabled = on) { e.set(K.proxyHost, it) },
        PrefItem.Input("Port", if (s.proxyPort > 0) s.proxyPort.toString() else "", if (s.proxyPort > 0) s.proxyPort.toString() else "Not set", "8080", numeric = true, enabled = on) {
            e.set(K.proxyPort, it.toIntOrNull()?.coerceIn(0, 65535) ?: 0)
        },
        PrefItem.Input("Proxy user name", login.user, login.user.ifBlank { "None" }, enabled = on) { login.set(user = it) },
        PrefItem.Input("Proxy password", login.password, if (login.password.isEmpty()) "None" else "Set, and kept encrypted on this device", enabled = on, secret = true) { login.set(password = it) },
        PrefItem.Action("Use Orbot (Tor)", "Fills in the proxy for the free Orbot app, which must be running. It is slow, and YouTube often turns Tor away", confirm = "Send the app's traffic through Orbot on this device (SOCKS5, 127.0.0.1, port 9050)?") {
            e.scope.launch { e.c.settings.edit { it[K.proxyType] = "socks"; it[K.proxyHost] = "127.0.0.1"; it[K.proxyPort] = 9050 } }
        },
    )
}

/** Tries YouTube's servers and says what this network does to them. */
@Composable
private fun ConnectionRow(s: AppSettings) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var report by remember(s.secureDns, s.proxyType, s.proxyHost, s.proxyPort) { mutableStateOf<com.streamtube.app.data.net.ConnectionTest.Report?>(null) }
    BaseRow(
        "Test the connection",
        if (running) "Trying YouTube's servers…" else report?.advice ?: "Shows whether this network blocks YouTube, and what helps",
        enabled = !running,
        onClick = { running = true; scope.launch { try { report = com.streamtube.app.data.net.ConnectionTest.run() } finally { running = false } } },
        leading = { PrefIcon(if (report?.allWell == false) Icons.Outlined.ErrorOutline else Icons.Outlined.NetworkCheck, if (report?.allWell == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}

private fun aboutItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Custom("BBM-Tube", "version") { AboutHeader() },
    PrefItem.Custom("Follow on X", "twitter xskysharma contact developer") { FollowRow(e) },
    PrefItem.Custom("App updates", "version new check") { UpdateRow(e) },
    PrefItem.Toggle("Check for app updates", "Looks when you open the app and twice a day, and asks before installing", "Only when you check by hand", s.checkUpdates) { e.set(K.checkUpdates, it) },
    PrefItem.Choice(
        "Download new versions", listOf("Ask me first", "By themselves on Wi-Fi", "By themselves on any network"), listOf("ask", "wifi", "any").indexOf(s.updateFetch).coerceAtLeast(0),
        description = "The download runs in the background. Installing always waits for your tap.", enabled = s.checkUpdates, icon = Icons.Outlined.Download,
    ) { e.set(K.updateFetch, listOf("ask", "wifi", "any")[it]) },
    PrefItem.Action("Share a crash or freeze report", "What the app was doing the last time it closed or stopped answering. Only you see it until you share it", Icons.Outlined.BugReport) {
        e.scope.launch {
            val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                listOfNotNull(com.streamtube.app.CrashLog.freeze(e.context), com.streamtube.app.CrashLog.read(e.context)).joinToString("\n\n").ifEmpty { null }
            }
            if (report == null) e.actions.toast("No crash and no freeze has been noted") else {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "BBM-Tube report").putExtra(Intent.EXTRA_TEXT, report)
                e.context.showChooser(Intent.createChooser(send, "Share report"))
            }
        }
    },
    PrefItem.Group(e.context.getString(R.string.settings_group_built_with)),
    PrefItem.Action("NewPipe Extractor", "Reads YouTube without the official API (GPLv3)") { e.actions.openUrl("https://github.com/TeamNewPipe/NewPipeExtractor") },
    PrefItem.Action("Stream Tube", "The app this one grew from (MIT)") { e.actions.openUrl("https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop") },
    PrefItem.Action("yt-dlp", "Downloads and hard videos (Unlicense)") { e.actions.openUrl("https://github.com/yt-dlp/yt-dlp") },
    PrefItem.Action("youtubedl-android", "Python, FFmpeg and yt-dlp for Android (GPLv3)") { e.actions.openUrl("https://github.com/yausername/youtubedl-android") },
    PrefItem.Action("ML Kit Translate", "Translates captions on the phone (Google)") { e.actions.openUrl("https://developers.google.com/ml-kit/language/translation") },
    PrefItem.Action("ZXing", "Draws and reads the QR code (Apache License 2.0)") { e.actions.openUrl("https://github.com/zxing/zxing") },
    PrefItem.Action("Haze", "Frosted glass (Apache License 2.0)") { e.actions.openUrl("https://github.com/chrisbanes/haze") },
    PrefItem.Action("SponsorBlock", "sponsor.ajay.app") { e.actions.openUrl("https://sponsor.ajay.app") },
    PrefItem.Action("Return YouTube Dislike", "returnyoutubedislike.com") { e.actions.openUrl("https://returnyoutubedislike.com") },
    PrefItem.Action("DeArrow", "dearrow.ajay.app") { e.actions.openUrl("https://dearrow.ajay.app") },
    PrefItem.Action("Jetpack Compose, Media3 (ExoPlayer), Room, Coil, OkHttp", "Apache License 2.0") {},
    PrefItem.Group(e.context.getString(R.string.settings_group_reset)),
    PrefItem.Action("Reset all settings", "Subscriptions, history and playlists are kept", Icons.Outlined.RestartAlt, destructive = true, confirm = "Every setting goes back to its default. Your subscriptions, history and playlists are kept.") {
        e.scope.launch {
            val id = e.c.settings.current.sbUserId
            e.c.settings.resetAll()
            e.c.settings.set(K.sbUserId, id)
            e.actions.toast("Settings reset")
        }
    },
)

// ------------------------------------------------------------------ custom rows

/** The maker's page on X. */
@Composable
private fun FollowRow(e: SettingsEnv) = BaseRow(
    "Follow on X (Twitter)", "@xskysharma", onClick = { e.actions.openUrl("https://x.com/xskysharma") },
    leading = {
        Box(Modifier.size(38.dp).capsule(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_x), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    },
    trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
)

@Composable
private fun AboutHeader() {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppLogo(premium = true)
        Spacer(Modifier.height(10.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text("Developed by Aakash Sharma", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text("Android • Android TV • Windows • Linux", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The version of yt-dlp inside the app, and a button that brings a newer one. */
@Composable
private fun EngineRow(e: SettingsEnv) {
    val state by e.c.ytdlp.state.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { e.c.ytdlp.ensureReady() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("yt-dlp ${state.version ?: ""}".trim(), style = MaterialTheme.typography.bodyLarge)
            Text(
                when { state.updating -> "Checking for a newer version…"; state.message != null -> state.message.orEmpty(); else -> "Runs on this phone, straight from yt-dlp's own releases" },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.width(88.dp).height(48.dp), contentAlignment = Alignment.Center) {
            if (state.updating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else TextButton(onClick = { e.c.scope.launch { runCatching { e.c.ytdlp.update() } } }) { Text("Update") }
        }
    }
}

@Composable
private fun UpdateRow(e: SettingsEnv) {
    val state by e.c.updater.state.collectAsState()
    val text = com.streamtube.app.ui.screens.notices.updateLine(state)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("App updates", style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        if (state.about != null) TextButton(onClick = { e.c.updater.showDialog(true) }) { Text("View") }
        else TextButton(onClick = { e.c.scope.launch { e.c.updater.check(manual = true) } }, enabled = state != com.streamtube.app.data.update.UpdateState.Checking) { Text("Check") }
    }
}

private val EVERY = listOf(15 to "Every 15 minutes", 30 to "Every 30 minutes", 60 to "Every hour", 180 to "Every 3 hours", 360 to "Every 6 hours", 1440 to "Once a day")

private fun noticeItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = buildList {
    val tv = e.context.isTelevision()
    val hours = (0..23).map { h -> android.text.format.DateFormat.getTimeFormat(e.context).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, 0) }.time) }
    // A TV has no shade: there the list inside the app is what counts.
    if (!tv) add(PrefItem.Custom("Notifications on this device", "permission allow blocked") { com.streamtube.app.ui.screens.notices.PermissionRow() })
    add(PrefItem.Action("Open the notification centre", "Everything BBM-Tube told you, in one list", Icons.AutoMirrored.Outlined.ArrowForward) { e.actions.openNotices() })
    add(PrefItem.Group("Background updates"))
    add(PrefItem.Custom("App update progress", "update version resume install") { UpdateRow(e) })
    add(PrefItem.Choice(
        "Download new versions", listOf("Ask me first", "Wi-Fi only", "Any network"),
        listOf("ask", "wifi", "any").indexOf(s.updateFetch).coerceAtLeast(0),
        description = "Keep browsing during downloads. Installation always waits for you.",
        enabled = s.checkUpdates, icon = Icons.Outlined.Download,
    ) { e.set(K.updateFetch, listOf("ask", "wifi", "any")[it]) })
    if (!tv) {
        for ((channel, label) in listOf(
            com.streamtube.app.data.notices.Notices.PROGRESS to "Download progress",
            com.streamtube.app.data.notices.Notices.UPDATES to "Update alerts",
        )) add(PrefItem.Action(label, "Manage in Android notification settings", Icons.Outlined.Tune) {
            val ctx = e.context
            com.streamtube.app.data.notices.Notices.channels(ctx)
            val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ctx.startActivity(intent) }.onFailure {
                com.streamtube.app.ui.screens.notices.openNoticeSettings(ctx)
            }
        })
    }
    add(PrefItem.Group("Channels"))
    add(PrefItem.Custom("Bells", "channels none how many") { BellCount(e) })
    add(PrefItem.Action("Turn on every bell", "Hear about uploads from all channels in Subscriptions", Icons.Outlined.NotificationsActive) { e.scope.launch { com.streamtube.app.ui.screens.notices.bellsToast(e.c.bells.setAll(true), e.c, e.actions, e.context) } })
    add(PrefItem.Action("Turn off every bell", null, Icons.Outlined.NotificationsOff, confirm = "No channel will bring notifications until you turn its bell on again.") { e.scope.launch { e.c.bells.setAll(false); e.actions.toast("All bells are off") } })
    add(PrefItem.Group("Tell me about"))
    add(PrefItem.Toggle("New videos", "Uploads from channels whose bell is on", "Only listed in the notification centre", s.noticeVideos, icon = Icons.Outlined.PlayCircle) { e.set(K.noticeVideos, it) })
    add(PrefItem.Toggle("Shorts among them", "Shorts count as new videos", "Shorts are left out", s.noticeShorts, icon = com.streamtube.app.ui.icons.AppIcons.ShortsOutlined) { e.set(K.noticeShorts, it) })
    add(PrefItem.Toggle("Finished downloads", "When a file is ready, or couldn't be saved", "Only listed in the notification centre", s.noticeDownloads, icon = Icons.Outlined.Download) { e.set(K.noticeDownloads, it) })
    if (s.checkUpdates) add(PrefItem.Toggle("New versions of BBM-Tube", "When an update is out, and when it is ready to install", "Only shown inside the app", s.noticeUpdates, icon = Icons.Outlined.Info) { e.set(K.noticeUpdates, it) })
    else add(PrefItem.Action("New versions of BBM-Tube", "The app isn't looking for updates. Tap to look again", Icons.Outlined.Info) { e.set(K.checkUpdates, true) })
    add(PrefItem.Group("How"))
    add(PrefItem.Choice("Look for new videos", EVERY.map { it.second }, EVERY.indexOfFirst { it.first == s.noticeEvery }.coerceAtLeast(0), description = "More often uses a little more battery. Android may wait longer to save power.", icon = Icons.Outlined.Schedule) { e.set(K.noticeEvery, EVERY[it].first) })
    add(PrefItem.Custom("Look now", "check last looked bells") { LookNow(e) })
    add(PrefItem.Toggle("Show the picture", "New videos come with their thumbnail", "Text only, which uses less data", s.noticePictures, icon = Icons.Outlined.Image) { e.set(K.noticePictures, it) })
    if (!tv) {
        add(PrefItem.Toggle("Quiet hours", if (s.quietFrom == s.quietTo) "Choose two different times: these never begin" else "Notifications arrive without a sound from ${hours[s.quietFrom]} to ${hours[s.quietTo]}", "Notifications may sound at any time", s.quietHours, icon = Icons.Outlined.Bedtime) { e.set(K.quietHours, it) })
        if (s.quietHours) {
            add(PrefItem.Choice("Quiet from", hours, s.quietFrom, icon = Icons.Outlined.Bedtime) { e.set(K.quietFrom, it) })
            add(PrefItem.Choice("Quiet until", hours, s.quietTo, icon = Icons.Outlined.LightMode) { e.set(K.quietTo, it) })
        }
        add(PrefItem.Action("Sound, vibration and look", "Android's own page, with a switch for each kind", Icons.Outlined.Tune) { com.streamtube.app.ui.screens.notices.openNoticeSettings(e.context) })
        add(PrefItem.Custom("Late or missing notifications", "battery background unrestricted") { BackgroundRow(e) })
        add(PrefItem.Action("Send a test", "Shows a notification now", Icons.Outlined.NotificationsActive) {
            e.actions.toast(
                if (!e.c.notices.test()) "Android holds BBM-Tube's notifications back. Allow them at the top of this page"
                else if (e.c.notices.quietNow()) "Sent without a sound: quiet hours are on" else "Sent. Pull down from the top of the screen to see it"
            )
        })
    }
    add(PrefItem.Custom("Channel bells", "notifications uploads") { BellList(e) })
}

@Composable
private fun LinksRow(e: SettingsEnv) {
    var look by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    val ours = remember(look) { com.streamtube.app.ui.LinkSetup.ours(e.context) }
    StateRow(androidx.compose.material.icons.Icons.Outlined.Link, "Open YouTube links here", if (ours == true) "A YouTube link in any app opens in BBM-Tube" else "Tap to make links from any app open in BBM-Tube", bad = false) { e.actions.setUpLinks() }
}

/** One row that says how things stand, in the same shape as the rows around it. */
@Composable
private fun StateRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, bad: Boolean, onClick: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 18.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    PrefIcon(icon, if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f).padding(start = 16.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BellCount(e: SettingsEnv) {
    val n by remember { e.c.bells.all.map { it.size } }.collectAsState(-1)
    if (n >= 0) StateRow(
        if (n == 0) Icons.Outlined.NotificationsOff else Icons.Outlined.NotificationsActive,
        if (n == 0) "No bell is on yet" else if (n == 1) "1 channel has its bell on" else "$n channels have their bell on",
        if (n == 0) "New videos are only announced for channels whose bell is on" else "You hear about their new videos", bad = n == 0, onClick = null,
    )
}

/** When channels were last asked, and a way to ask them at once. */
@Composable
private fun LookNow(e: SettingsEnv) {
    var busy by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(e.c.bells.lookedAt) }
    val last = if (at == 0L) "Not looked yet" else "Last looked " + android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)
    StateRow(Icons.Outlined.Refresh, if (busy) "Looking…" else "Look now", last, bad = false, onClick = {
        if (!busy) e.scope.launch {
            busy = true
            try {
                val found = e.c.bells.check()
                at = e.c.bells.lookedAt
                e.actions.toast(if (e.c.bells.allFailed) "No channel could be reached. Check your connection" else if (found.isEmpty()) "No new videos" else if (found.size == 1) "1 new video" else "${found.size} new videos")
            } finally { busy = false }
        }
    })
}

/** Whether the phone lets the app work while it is closed, looked at again on each return from its settings. */
@Composable
private fun BackgroundRow(e: SettingsEnv) {
    var look by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    val held = remember(look) { android.os.Build.VERSION.SDK_INT >= 28 && e.context.getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted == true }
    val free = remember(look) { e.context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(e.context.packageName) == true }
    StateRow(
        Icons.Outlined.BatteryAlert, "Late or missing notifications",
        when {
            held -> "Android stops BBM-Tube in the background, so nothing arrives while it is closed. Tap, then Battery, then allow background activity"
            free -> "BBM-Tube may work in the background. If they are still late, allow auto-launch in the phone's settings"
            else -> "Android may delay them to save power. Tap, then Battery, then Unrestricted or Allow background activity"
        }, bad = held,
        onClick = {
            val app = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + e.context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { e.context.startActivity(app) }.onFailure { runCatching { e.context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        },
    )
}

@Composable
private fun BellList(e: SettingsEnv) {
    val bells by e.c.bells.all.collectAsState(emptyList())
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Channel bells", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            if (bells.isEmpty()) "Tap the bell on a channel or under a video to be told about new uploads." else "Checked from this device, without a Google account.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
        )
        bells.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).clickable { e.actions.openChannel(b.channelUrl, b.name) }.padding(vertical = 12.dp))
                TextButton(onClick = { e.scope.launch { e.c.bells.set(b.channelUrl, b.name, false) } }) { Text("Turn off") }
            }
        }
    }
}

@Composable
private fun CaptionPreview(s: AppSettings) {
    Box(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF3A4A5A), Color(0xFF1B2530)))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            "Captions look like this",
            color = Color.White,
            fontSize = MaterialTheme.typography.bodyLarge.fontSize * s.captionScale,
            style = if (s.captionBackground) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLarge.copy(
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f),
            ),
            modifier = Modifier.padding(bottom = 14.dp)
                .then(if (s.captionBackground) Modifier.background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 2.dp) else Modifier),
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BlockedKeywords(s: AppSettings, e: SettingsEnv) {
    var text by rememberSaveable { mutableStateOf("") }
    fun add() {
        val k = text.trim()
        if (KeywordFilter.isPattern(k) && KeywordFilter.compile(k) == null) { e.actions.toast("That pattern isn't valid"); return }
        if (k.isNotEmpty()) e.set(K.blockedKeywords, s.blockedKeywords + k)
        text = ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("Blocked keywords", style = MaterialTheme.typography.bodyLarge)
        Text("Videos whose title or channel contains one of these are hidden. Patterns go between slashes: /part \\d+/ hides every \"Part 1\", \"Part 2\" and so on.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            text, { text = it }, singleLine = true, placeholder = { Text("Add a keyword") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { TextButton(onClick = { add() }, enabled = text.isNotBlank()) { Text("Add") } },
            modifier = Modifier.fillMaxWidth(),
        )
        if (s.blockedKeywords.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            s.blockedKeywords.sorted().forEach { k ->
                InputChip(
                    selected = false, onClick = { e.set(K.blockedKeywords, s.blockedKeywords - k) }, label = { Text(k) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Remove $k", Modifier.size(16.dp)) },
                )
            }
        }
    }
}

@Composable
private fun BlockedChannels(e: SettingsEnv) {
    val blocked by e.c.library.blocked.collectAsState(emptyList())
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Blocked channels", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            if (blocked.isEmpty()) "Block channels from a video's menu or the channel page." else "Their videos are hidden everywhere.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
        )
        blocked.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).clickable { e.actions.openChannel(b.url, b.name) }.padding(vertical = 12.dp))
                TextButton(onClick = { e.scope.launch { e.c.library.unblock(b.url) } }) { Text("Unblock") }
            }
        }
    }
}

@Composable
private fun SponsorBlockStats(s: AppSettings, e: SettingsEnv) {
    var reload by remember { mutableIntStateOf(0) }
    val stats by produceState<Result<com.streamtube.app.data.services.SbUserInfo>?>(null, s.sbUserId, s.sbServer, reload) {
        value = null
        value = runCatching { e.c.sponsorBlock.userInfo(s.sbServer, s.sbUserId) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        val r = stats
        when {
            s.sbUserId.isBlank() -> Text("No ID yet.", style = MaterialTheme.typography.bodyMedium)
            r == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                Text("Loading your stats…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            r.isFailure -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn't load stats", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { reload++ }) { Text("Retry") }
            }
            else -> {
                val u = r.getOrThrow()
                if (u.segmentCount == 0) Text("No submissions yet for this ID. Segments you submit will count here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Segments", u.segmentCount.toString(), Modifier.weight(1f))
                    StatTile("Skips by others", Format.compact(LocalResources.current, u.viewCount), Modifier.weight(1f))
                    StatTile("Time saved", "${(u.minutesSaved / 60).let { if (it >= 1) "%.1f h".format(it) else "${u.minutesSaved.toInt()} min" }}", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(StreamTubeTheme.extra.chip).padding(12.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- the screen

@Composable
fun SettingsScreen(category: String?) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val s = LocalSettings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExport by remember { mutableStateOf<ExportKind?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Importing…"
            val msg = runCatching { withContext(Dispatchers.Default) { importSubscriptions(c, context, uri) } }.getOrElse { "Import failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Restoring…"
            val msg = runCatching { withContext(Dispatchers.Default) {
                val text = readText(context, uri)
                if (SubscriptionFormats.detect(text) != SubscriptionFormats.Format.StreamTube) error("This isn't a BBM-Tube backup")
                val r = FullBackup.restore(text, c.db, c.settings)
                c.bells.schedule()
                "Restored ${r.subscriptions} new subscriptions, ${r.history} history entries and ${r.playlists} playlists"
            } }.getOrElse { "Restore failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val kind = pendingExport
        pendingExport = null
        if (uri != null && kind != null) scope.launch {
            busy = "Exporting…"
            val msg = runCatching {
                val subs = c.db.subscriptions().list()
                val text = when (kind) {
                    ExportKind.NewPipe -> SubscriptionFormats.toNewPipe(subs)
                    ExportKind.Opml -> SubscriptionFormats.toOpml(subs)
                    ExportKind.Takeout -> SubscriptionFormats.toTakeoutCsv(subs)
                    ExportKind.Full -> withContext(Dispatchers.Default) { FullBackup.export(c.db, c.settings) }
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
                if (kind == ExportKind.Full) "Backup saved" else "Exported ${subs.size} subscriptions"
            }.getOrElse { "Export failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    // Some TVs have nothing to choose a file with.
    fun pick(open: () -> Unit) {
        try { open() } catch (_: ActivityNotFoundException) { pendingExport = null; actions.toast("This device has no file picker. Move your channels by QR code instead.") }
    }
    val env = SettingsEnv(
        c, actions, scope, context,
        moveChannels = { actions.moveChannels() },
        pickImport = { pick { importLauncher.launch(arrayOf("*/*")) } },
        pickRestore = { pick { restoreLauncher.launch(arrayOf("application/json", "*/*")) } },
        export = { kind -> pendingExport = kind; pick { exportLauncher.launch(kind.fileName) } },
    )

    val categories = settingsCategories(context)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val textScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
        if (com.streamtube.app.ui.LocalTelevision.current) {
            var open by rememberSaveable(category) { mutableStateOf(category ?: categories.first().key) }
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(minOf(272.dp, (LocalConfiguration.current.screenWidthDp * 0.29f).dp)).fillMaxHeight()) {
                    com.streamtube.app.ui.screens.tv.TvHeader(stringResource(R.string.settings_title))
                    com.streamtube.app.ui.screens.tv.TvMenu(categories.map { Triple(it.key, it.title, com.streamtube.app.ui.components.Woven.settings(it.key)) }, open) { open = it }
                }
                AnimatedContent(open, Modifier.weight(1f).fillMaxHeight().focusGroup(), label = "settingsPage", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) }) { key ->
                    val cat = categories.first { it.key == key }
                    Column(Modifier.fillMaxSize()) {
                        com.streamtube.app.ui.screens.tv.TvHeader(cat.title, cat.summary)
                        CategoryPage(cat, s, env)
                    }
                }
            }
        } else if (!Adaptive.settingsBeside(maxWidth / textScale)) {
            val cat = categories.firstOrNull { it.key == category }
            Column(Modifier.fillMaxSize()) {
                if (cat == null) RootSettings(s, env, categories, null) { actions.openSettings(it) } else {
                    BackTopBar(cat.title)
                    CategoryPage(cat, s, env)
                }
            }
        } else {
            // A wide window: the list stays on the left while its page changes on the right.
            var open by rememberSaveable(category) { mutableStateOf(category ?: categories.first().key) }
            val list = (maxWidth * 0.36f).coerceIn(300.dp, 420.dp)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(list).fillMaxHeight()) { RootSettings(s, env, categories, open) { open = it } }
                AnimatedContent(
                    open, Modifier.weight(1f).fillMaxHeight(), label = "settingsPage",
                    transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(90)) },
                ) { key ->
                    val cat = categories.first { it.key == key }
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 780.dp).fillMaxWidth().statusBarsPadding().padding(start = 28.dp, end = 28.dp, top = 14.dp, bottom = 4.dp)) {
                            Text(cat.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text(cat.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        CategoryPage(cat, s, env)
                    }
                }
            }
        }
        busy?.let { BusyBanner(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun CategoryPage(cat: SettingsCategory, s: AppSettings, env: SettingsEnv) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    val items = categoryItems(cat.key, s, env)
    PrefList(items, Modifier.widthIn(max = 780.dp).fillMaxSize()) { Spacer(Modifier.height(if (items.firstOrNull() is PrefItem.Group) 0.dp else 8.dp)) }
}

/** Which categories share a card in the list. */
private val CATEGORY_CARDS = listOf(
    listOf("general", "content", "player", "gestures", "captions", "shorts"),
    listOf("downloads", "engine", "bells"),
    listOf("sponsorblock", "ryd", "dearrow"),
    listOf("privacy", "backup", "network", "about"),
)

/** A category's icon, stitched like the app's badge. */
@Composable
private fun IconTile(cat: SettingsCategory) = com.streamtube.app.ui.components.WovenIcon(com.streamtube.app.ui.components.Woven.settings(cat.key), 46.dp)

@Composable
private fun BusyBanner(text: String, modifier: Modifier) {
    Row(
        modifier.padding(16.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.inverseSurface).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.inverseOnSurface)
        Spacer(Modifier.width(12.dp))
        Text(text, color = MaterialTheme.colorScheme.inverseOnSurface)
    }
}

@Composable
private fun RootSettings(s: AppSettings, env: SettingsEnv, categories: List<SettingsCategory>, open: String?, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    BackTopBar(stringResource(R.string.settings_title))
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(StreamTubeTheme.extra.chip).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.settings_search), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                query, { query = it }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { query = "" }, modifier = Modifier.size(24.dp)) { Icon(Icons.Outlined.Close, stringResource(R.string.settings_clear)) }
    }
    AnimatedContent(query.isBlank(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "settingsSearch") { browsing ->
        if (browsing) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "account") { Spacer(Modifier.height(8.dp)); CardRow(first = true, last = true) { AccountEntry(env) } }
            CATEGORY_CARDS.forEach { keys ->
                val cards = keys.mapNotNull { k -> categories.firstOrNull { it.key == k } }
                item(key = "gap:${keys.first()}") { Spacer(Modifier.height(16.dp)) }
                items(cards, key = { it.key }) { cat ->
                    CardRow(first = cat == cards.first(), last = cat == cards.last(), picked = cat.key == open, inset = 82.dp) {
                        BaseRow(cat.title, cat.summary, onClick = { onOpen(cat.key) }, leading = { IconTile(cat) })
                    }
                }
            }
        } else {
            val words = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
            val index = remember(categories, s, env) {
                categories.map { it to categoryItems(it.key, s, env) }
            }
            val results = index.flatMap { (cat, items) ->
                var group = ""
                items.mapNotNull { item ->
                    if (item is PrefItem.Group) {
                        group = item.title
                        null
                    } else {
                        val text = "${cat.title} $group ${item.search}"
                        if (words.all { text.contains(it, ignoreCase = true) }) cat to item else null
                    }
                }
            }
            if (results.isEmpty()) StateMessage(Icons.Outlined.Tune, stringResource(R.string.settings_empty))
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                var last: SettingsCategory? = null
                results.forEachIndexed { i, (cat, item) ->
                    if (cat != last) {
                        last = cat
                        item(key = "h:${cat.key}") {
                            Text(cat.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 30.dp, top = 20.dp, bottom = 9.dp))
                        }
                    }
                    item(key = "r:$i:${item.title}") {
                        CardRow(first = i == 0 || results[i - 1].first != cat, last = i == results.lastIndex || results[i + 1].first != cat) { PrefRow(item) }
                    }
                }
            }
        }
    }
}

/** The account row at the top of Settings, like ReVanced's account entry. */
@Composable
private fun AccountEntry(env: SettingsEnv) {
    val account by env.c.account.account.collectAsState(null)
    BaseRow(
        account?.name ?: stringResource(R.string.settings_sign_in),
        account?.let { listOfNotNull(it.handle, stringResource(R.string.settings_account_signed_in)).joinToString(" · ") } ?: stringResource(R.string.settings_account_signed_out),
        onClick = { env.actions.openAccount() },
        leading = {
            if (account?.avatar != null) com.streamtube.app.ui.components.Avatar(account?.avatar, 40.dp)
            else Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AccountCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        },
    )
}

internal suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
}

/** Imports subscriptions from any supported file; a full backup restores just its subscriptions. */
suspend fun importSubscriptions(c: AppContainer, context: Context, uri: Uri): String {
    val text = readText(context, uri)
    val format = SubscriptionFormats.detect(text) ?: error("Unrecognised file")
    val subs = withContext(Dispatchers.Default) { SubscriptionFormats.parse(text, format) }
    if (subs.isEmpty()) return "No YouTube channels found in this ${format.label} file"
    val added = c.library.importSubscriptions(subs)
    if (added > 0) c.scope.launch { runCatching { c.feed.refresh() } }
    return "Imported $added new of ${subs.size} channels from ${format.label}"
}


private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
private val HOLD_SPEEDS = listOf(1.5f, 2f, 2.5f, 3f, 4f)
private val CAPTION_SIZES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** A choice between fixed numbers; a stored value between two steps selects the nearest. */
private fun floatChoice(
    title: String,
    values: List<Float>,
    current: Float,
    label: (Float) -> String,
    enabled: Boolean = true,
    set: (Float) -> Unit,
) = PrefItem.Choice(
    title, values.map(label), values.indices.minBy { kotlin.math.abs(values[it] - current) }, enabled = enabled,
) { set(values[it]) }
