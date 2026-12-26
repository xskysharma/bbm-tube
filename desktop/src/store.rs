//! Persistent storage: settings (JSON) + SQLite for subscriptions, history, playlists, caches.
use crate::api::types::VideoItem;
use crate::i18n::AppLanguage;
use anyhow::Result;
use parking_lot::{Mutex, RwLock};
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{Arc, OnceLock};
use std::sync::atomic::{AtomicU64, Ordering};

pub mod undo;

/// Interface scale (1.0 = 100%): smallest, largest, step and default.
pub const UI_SCALE_MIN: f32 = 0.5;
pub const UI_SCALE_MAX: f32 = 1.5;
pub const UI_SCALE_STEP: f32 = 0.05;
pub const UI_SCALE_DEFAULT: f32 = 1.0;

/// `cur` snapped to the `UI_SCALE_STEP` grid, moved `steps`, clamped to [UI_SCALE_MIN, UI_SCALE_MAX].
pub fn ui_scale_step(cur: f32, steps: i32) -> f32 {
    let step_percent = (UI_SCALE_STEP * 100.0).round() as i32;
    let percent = (cur * 100.0).round() as i32;
    let grid = ((percent as f32 / step_percent as f32).round() as i32) * step_percent;
    let lo = (UI_SCALE_MIN * 100.0).round() as i32;
    let hi = (UI_SCALE_MAX * 100.0).round() as i32;
    (grid + steps * step_percent).clamp(lo, hi) as f32 / 100.0
}

pub const DEFAULT_UP_NEXT_THUMBNAIL_WIDTH: u32 = 168;
pub const UP_NEXT_THUMBNAIL_SIZES: &[(u32, &str)] = &[(128, "Small"), (DEFAULT_UP_NEXT_THUMBNAIL_WIDTH, "Medium"), (208, "Large")];

#[derive(Clone, Copy, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum SubscriptionFilter {
    #[default]
    All,
    Videos,
    Shorts,
    Live,
}

/// The order of the subscribed channels, on every page that lists them.
#[derive(Clone, Copy, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum SubscriptionOrder {
    #[default]
    Name,
    NameBack,
    Latest,
    Added,
    Oldest,
    /// an order from a later version
    #[serde(other)]
    Other,
}

impl SubscriptionOrder {
    pub const ALL: [(Self, &'static str, &'static str); 5] = [
        (Self::Name, "A to Z", "arrow-down-a-z"),
        (Self::NameBack, "Z to A", "arrow-down-z-a"),
        (Self::Latest, "Newest videos", "sparkles"),
        (Self::Added, "Recently followed", "user-plus"),
        (Self::Oldest, "First followed", "history"),
    ];

    pub fn known(self) -> (Self, &'static str, &'static str) {
        Self::ALL.into_iter().find(|(o, ..)| *o == self).unwrap_or(Self::ALL[0])
    }

    pub fn by_name(self) -> bool {
        matches!(self.known().0, Self::Name | Self::NameBack)
    }

    /// `latest` gives the time of a channel's newest video.
    pub fn sort(self, channels: &mut [Subscription], latest: impl Fn(&str) -> i64) {
        channels.sort_by_cached_key(|c| (channel_letter(&c.name) == '#', fold_name(&c.name)));
        match self.known().0 {
            Self::NameBack => channels.reverse(),
            Self::Latest => channels.sort_by_key(|c| std::cmp::Reverse(latest(&c.channel_id))),
            Self::Added => channels.sort_by_key(|c| std::cmp::Reverse(c.added_at)),
            Self::Oldest => channels.sort_by_key(|c| c.added_at),
            _ => {}
        }
    }
}

/// Small letters without accents or leading signs, so that É sorts beside E.
fn fold_name(name: &str) -> String {
    name.trim_start_matches(|c: char| !c.is_alphanumeric()).chars().flat_map(char::to_lowercase).map(plain_letter).collect()
}

/// The heading a name goes under: its first letter, or # for digits and signs.
pub fn channel_letter(name: &str) -> char {
    match fold_name(name).chars().next() {
        Some(c) if c.is_alphabetic() => c.to_uppercase().next().unwrap_or(c),
        _ => '#',
    }
}

fn plain_letter(c: char) -> char {
    match c {
        'à'..='å' | 'ā' | 'ă' | 'ą' | 'ǎ' | 'ạ'..='ặ' | 'æ' => 'a',
        'ç' | 'ć' | 'ĉ' | 'ċ' | 'č' => 'c',
        'ď' | 'đ' | 'ð' => 'd',
        'è'..='ë' | 'ē' | 'ĕ' | 'ė' | 'ę' | 'ě' | 'ẹ'..='ệ' => 'e',
        'ĝ' | 'ğ' | 'ġ' | 'ģ' => 'g',
        'ĥ' | 'ħ' => 'h',
        'ì'..='ï' | 'ĩ' | 'ī' | 'ĭ' | 'į' | 'ı' | 'ỉ' | 'ị' => 'i',
        'ĵ' => 'j',
        'ķ' => 'k',
        'ĺ' | 'ļ' | 'ľ' | 'ł' => 'l',
        'ñ' | 'ń' | 'ņ' | 'ň' => 'n',
        'ò'..='ö' | 'ø' | 'ō' | 'ŏ' | 'ő' | 'œ' | 'ơ' | 'ọ'..='ợ' => 'o',
        'ŕ' | 'ŗ' | 'ř' => 'r',
        'ś' | 'ŝ' | 'ş' | 'š' | 'ș' | 'ß' => 's',
        'ţ' | 'ť' | 'ț' => 't',
        'ù'..='ü' | 'ũ' | 'ū' | 'ŭ' | 'ů' | 'ű' | 'ų' | 'ư' | 'ụ'..='ự' => 'u',
        'ŵ' => 'w',
        'ý' | 'ÿ' | 'ŷ' | 'ỳ'..='ỹ' => 'y',
        'ź' | 'ż' | 'ž' => 'z',
        c => c,
    }
}

#[cfg(test)]
mod order_tests {
    use super::*;

    #[test]
    fn channels_in_each_order() {
        let mut list: Vec<_> = ["zebra", "Éclair", "eagle", "10 News", "Ábaco", "🎬 Movies", "Mango"]
            .iter()
            .enumerate()
            .map(|(i, n)| Subscription { channel_id: format!("c{i}"), name: n.to_string(), avatar: None, added_at: i as i64 })
            .collect();
        let names = |l: &[Subscription]| l.iter().map(|s| s.name.clone()).collect::<Vec<_>>();
        SubscriptionOrder::Name.sort(&mut list, |_| 0);
        assert_eq!(names(&list), ["Ábaco", "eagle", "Éclair", "Mango", "🎬 Movies", "zebra", "10 News"]);
        SubscriptionOrder::NameBack.sort(&mut list, |_| 0);
        assert_eq!(names(&list)[1], "zebra");
        SubscriptionOrder::Added.sort(&mut list, |_| 0);
        assert_eq!(names(&list)[0], "Mango");
        SubscriptionOrder::Latest.sort(&mut list, |id| if id == "c3" { 9 } else { 0 });
        assert_eq!(names(&list)[..2], ["10 News", "Ábaco"]);
        assert_eq!(list.iter().map(|s| channel_letter(&s.name)).collect::<String>(), "#AEEMMZ");
        assert!(serde_json::from_str::<SubscriptionOrder>("\"later\"").unwrap().by_name());
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    // Appearance
    pub theme: String,
    pub app_language: AppLanguage,
    pub accent: u32,
    pub glass_theme: bool,
    /// how much shows through the glass: "clear", "balanced" or "solid"
    pub glass_look: String,
    /// hides counts, badges and the dot on the bell
    pub focus_mode: bool,
    /// changes show at once; on as well when the system asks for it
    pub reduce_motion: bool,
    pub start_page: String,
    pub minimize_to_tray: bool,
    /// start the app when Windows starts (an entry under HKCU\...\Run)
    pub start_with_windows: bool,
    pub grid_columns: u32,
    pub up_next_thumbnail_width: u32,
    // Region
    pub region: String,
    pub language: String,
    pub original_video_titles: bool,
    // Backend
    pub stream_backend: String,
    /// Linux: "auto", "x11" or "wayland" (see display.rs)
    pub display_server: String,
    pub ytdlp_path: String,
    pub proxy: String,
    /// The proxy waits until a video turns out to be blocked where this connection comes out
    pub proxy_only_blocked: bool,
    // Player
    pub theater_mode: bool,
    pub theater_full_height: bool,
    pub pip_always_on_top: bool,
    /// Whether the window over other apps has been made the usual one (1.0.7); older files lack this.
    #[serde(default)]
    pub pip_floats: bool,
    /// open picture-in-picture when the main window loses focus while a video plays,
    /// and close it again when the window gets it back (like Chrome)
    pub auto_pip: bool,
    /// The picture-in-picture window's size: small, medium or large
    pub pip_size: String,
    /// show the mini player when the watch page's video is scrolled off screen
    pub scroll_mini_player: bool,
    pub default_quality: u32,
    pub codec_pref: String,
    pub default_speed: f64,
    pub remember_speed_per_channel: bool,
    /// start the next video at the speed last picked
    pub remember_speed: bool,
    pub last_speed: Option<f64>,
    pub autoplay_next: bool,
    pub resume_playback: bool,
    pub volume: f64,
    /// libmpv `hwdec`: "auto" (direct where supported), "auto-copy" or "no"
    #[serde(default = "default_hwdec", deserialize_with = "deserialize_hwdec")]
    pub hwdec: String,
    /// render video at its native size instead of downscaling it to the player
    pub full_resolution: bool,
    pub audio_only: bool,
    pub captions_enabled: bool,
    pub captions_lang: String,
    /// language YouTube translates the chosen caption track into ("" = off)
    pub caption_translate: String,
    pub loop_video: bool,
    pub seek_step: f64,
    // SponsorBlock / DeArrow / RYD
    pub sponsorblock: bool,
    pub sponsorblock_server: String,
    /// category -> "skip" | "ask" | "show" | "off"
    pub sb_actions: HashMap<String, String>,
    pub sb_min_duration: f64,
    pub sb_notify: bool,
    pub dearrow_titles: bool,
    pub dearrow_thumbnails: bool,
    pub ryd: bool,
    // Distraction-free / content filtering
    pub hide_home_feed: bool,
    /// Takes a lower quality for a video this computer or the connection can't keep up with.
    pub keep_smooth: bool,
    /// How much of Home comes from followed channels: "few", "some" or "many".
    pub home_share: String,
    pub hide_shorts: bool,
    pub hide_live: bool,
    pub hide_upcoming: bool,
    /// leave out videos only channel members can watch (#327)
    pub hide_members_only: bool,
    pub hide_comments: bool,
    pub hide_related: bool,
    pub hide_watched_in_feed: bool,
    pub hide_view_counts: bool,
    pub hide_subscriber_counts: bool,
    pub hide_description: bool,
    pub hide_channel_avatars: bool,
    pub hide_chapters: bool,
    pub hide_explore: bool,
    pub blocked_keywords: Vec<String>,
    /// (channel_id, name)
    pub blocked_channels: Vec<(String, String)>,
    /// (video_id, title) hidden from feeds
    pub hidden_videos: Vec<(String, String)>,
    /// draw a × on video cards that hides the video
    pub hide_button_on_cards: bool,
    // Privacy
    pub history_enabled: bool,
    pub search_history_enabled: bool,
    /// look for a new version on GitHub at startup
    pub check_updates: bool,
    // Subscriptions
    pub subscription_filter: SubscriptionFilter,
    pub subscription_order: SubscriptionOrder,
    pub feed_source: String,
    pub feed_include_shorts: bool,
    pub feed_include_live: bool,
    // Downloads / external
    pub download_dir: String,
    /// The user picked (or accepted) the download folder; until then the first download asks.
    pub download_dir_chosen: bool,
    pub download_format: String,
    /// File name for downloads, with {title}, {channel} and {id}; empty is "{title} [{id}]"
    pub download_name: String,
    pub external_player: String,
    // appearance / player customization
    pub ui_scale: f32,
    pub density: String,
    pub thumb_radius: f32,
    pub caption_size: u32,
    pub caption_background: bool,
    /// "sans", "serif", "mono" or "casual"
    pub caption_font: String,
    /// 0xRRGGBB
    pub caption_color: u32,
    /// percent
    pub caption_opacity: u32,
    pub caption_bg_color: u32,
    pub caption_bg_opacity: u32,
    /// edge around the text when there's no background:
    /// "outline-shadow", "outline", "shadow" or "none"
    pub caption_edge: String,
    pub caption_align: String,
    pub controls_hide_ms: u64,
    pub show_storyboard: bool,
    // SponsorBlock account (private ID, used for voting)
    pub sb_user_id: String,
    // Premium-style features
    pub show_heatmap: bool,
    pub jump_ahead: bool,
    pub enhanced_bitrate: bool,
    /// Connect to YouTube over IPv4 only. Many ISPs' IPv6 ranges get the
    /// "confirm you're not a bot" wall while IPv4 from the same line doesn't.
    pub ipv4_only: bool,
    /// Encrypted DNS: auto (when the network hides YouTube), cloudflare, google or off
    pub secure_dns: String,
    pub background_play: bool,
    pub independent_tab_playback: bool,
    /// keep playing in the mini player when leaving a video page or closing its tab
    pub miniplayer_on_leave: bool,
    // Tweaks (from YouTube patch sets like Morphe/ReVanced)
    pub ambient_mode: bool,
    pub shorts_in_player: bool,
    pub shorts_autoadvance: bool,
    pub shorts_preload: u8,
    pub shorts_yt_layout: bool,
    pub shorts_edge_nav: bool,
    pub shorts_show_subscribe: bool,
    pub shorts_show_dislike: bool,
    pub remember_quality: bool,
    pub exit_fullscreen_at_end: bool,
    /// "light" | "default" | "strong": gradient behind the player controls
    pub controls_shade: String,
    pub double_click_fullscreen: bool,
    pub video_wheel_volume: bool,
    pub original_audio: bool,
    /// play a muted preview when the pointer rests on a thumbnail
    pub hover_preview: bool,
    /// show archived annotations (notes and links YouTube removed in 2019)
    pub annotations: bool,
    /// crop or zoom of the picture, a value of `player::aspect::MODES` ("original", "auto", "21:9"...)
    pub aspect_mode: String,
    /// keep page scrollbars on screen instead of showing them on hover
    pub always_scrollbars: bool,
    pub middle_click_scroll: bool,
    /// glide the page after each mouse-wheel notch or scroll key instead of jumping a step
    pub smooth_scrolling: bool,
    /// show the video title in the upper-left corner of the player when controls are visible
    pub show_player_title: bool,
    /// group subscriptions feed videos into day buckets (Today, Yesterday, ...)
    pub feed_group_by_day: bool,
    /// audio equalizer preset ("flat", "bass", "voice", "treble", "warm")
    pub eq_preset: String,
    /// buffer about 20 minutes ahead instead of 40 seconds
    pub read_ahead: bool,
    /// picture look from the player's Picture panel ("normal", a preset, or "custom")
    pub picture_preset: String,
    /// brightness, tint hue, tint strength and an unused slot, used when custom
    pub picture_adjust: [i32; 4],
    /// the speed button on the player bar
    pub speed_button: bool,
    /// the Picture button on the player bar
    pub picture_button: bool,
    /// turn loud videos down to YouTube's static loudness reference
    pub normalize_volume: bool,
    /// keep the tab bar visible even when only one tab is open
    pub always_show_tab_bar: bool,
    /// hide local playlists in the "Save to playlist" menu when signed in (#335)
    #[serde(default)]
    pub only_youtube_playlists_in_save: bool,
    /// delete the downloaded installer/package after updating
    pub delete_installer_after_update: bool,
    /// days between automatic backups, 0 for none
    pub auto_backup_days: u32,
    // Notifications
    pub notify: bool,
    pub notify_videos: bool,
    pub notify_downloads: bool,
    pub notify_updates: bool,
    pub notify_sound: bool,
    /// no pop-ups between `notify_quiet_from` and `notify_quiet_to` (hours of the day)
    pub notify_quiet: bool,
    pub notify_quiet_from: u32,
    pub notify_quiet_to: u32,
    /// minutes between looks for new videos
    pub notify_every: u32,
    /// no pop-ups while a video fills the screen
    pub notify_fullscreen_hold: bool,
}

fn default_hwdec() -> String {
    "auto-copy".into()
}

/// The value passed to mpv's `hwdec`; an unknown stored value falls back to
/// auto-copy, the mode that worked on the widest range of GPUs.
pub(crate) fn hwdec_value(mode: &str) -> &str {
    match mode {
        "auto" | "auto-copy" | "no" => mode,
        _ => "auto-copy",
    }
}

/// Older settings stored a boolean (`true` = auto-copy, `false` = no). Accept both
/// so an update keeps the choice instead of resetting it (#593).
fn deserialize_hwdec<'de, D>(deserializer: D) -> std::result::Result<String, D::Error>
where
    D: serde::Deserializer<'de>,
{
    #[derive(Deserialize)]
    #[serde(untagged)]
    enum Stored {
        Enabled(bool),
        Mode(String),
    }
    Ok(match Stored::deserialize(deserializer)? {
        Stored::Enabled(true) => "auto-copy".into(),
        Stored::Enabled(false) => "no".into(),
        Stored::Mode(mode) if matches!(mode.as_str(), "auto" | "auto-copy" | "no") => mode,
        Stored::Mode(_) => default_hwdec(),
    })
}

impl Default for Settings {
    fn default() -> Self {
        let mut sb = HashMap::new();
        for (c, _, _) in crate::api::services::SB_CATEGORIES {
            let a = match *c {
                "sponsor" | "selfpromo" | "interaction" => "skip",
                "poi_highlight" | "intro" | "outro" | "preview" | "filler" | "music_offtopic" | "hook" => "show",
                _ => "off",
            };
            sb.insert(c.to_string(), a.to_string());
        }
        Self {
            theme: "dark".into(),
            app_language: AppLanguage::default(),
            accent: 0xff0033,
            glass_theme: true,
            glass_look: "balanced".into(),
            focus_mode: false,
            reduce_motion: false,
            start_page: "home".into(),
            minimize_to_tray: false,
            start_with_windows: false,
            grid_columns: 0,
            up_next_thumbnail_width: DEFAULT_UP_NEXT_THUMBNAIL_WIDTH,
            region: "US".into(),
            language: "en".into(),
            original_video_titles: false,
            stream_backend: "auto".into(),
            display_server: "auto".into(),
            ytdlp_path: String::new(),
            proxy: String::new(),
            proxy_only_blocked: false,
            theater_mode: false,
            theater_full_height: false,
            pip_always_on_top: true,
            pip_floats: true,
            auto_pip: true,
            pip_size: "medium".into(),
            scroll_mini_player: true,
            default_quality: 1080,
            codec_pref: "vp9".into(),
            default_speed: 1.0,
            remember_speed_per_channel: true,
            remember_speed: true,
            last_speed: None,
            autoplay_next: true,
            resume_playback: true,
            volume: 80.0,
            hwdec: default_hwdec(),
            full_resolution: false,
            audio_only: false,
            captions_enabled: false,
            captions_lang: "en".into(),
            caption_translate: String::new(),
            loop_video: false,
            seek_step: 5.0,
            sponsorblock: true,
            sponsorblock_server: "https://sponsor.ajay.app".into(),
            sb_actions: sb,
            sb_min_duration: 0.0,
            sb_notify: true,
            annotations: true,
            aspect_mode: "original".into(),
            always_scrollbars: false,
            middle_click_scroll: false,
            smooth_scrolling: true,
            dearrow_titles: false,
            dearrow_thumbnails: false,
            ryd: true,
            hide_home_feed: false,
            keep_smooth: true,
            home_share: "many".into(),
            hide_shorts: false,
            hide_live: false,
            hide_upcoming: false,
            hide_members_only: false,
            hide_comments: false,
            hide_related: false,
            hide_watched_in_feed: false,
            hide_view_counts: false,
            hide_subscriber_counts: false,
            hide_description: false,
            hide_channel_avatars: false,
            hide_chapters: false,
            hide_explore: false,
            blocked_keywords: Vec::new(),
            blocked_channels: Vec::new(),
            hidden_videos: Vec::new(),
            hide_button_on_cards: true,
            history_enabled: true,
            search_history_enabled: true,
            check_updates: true,
            feed_source: "full".into(),
            feed_include_shorts: false,
            feed_include_live: true,
            subscription_filter: SubscriptionFilter::All,
            subscription_order: SubscriptionOrder::Name,
            feed_group_by_day: true,
            show_player_title: false,
            eq_preset: "flat".into(),
            read_ahead: false,
            picture_preset: "normal".into(),
            picture_adjust: [0; 4],
            speed_button: false,
            picture_button: false,
            normalize_volume: false,
            always_show_tab_bar: false,
            only_youtube_playlists_in_save: false,
            delete_installer_after_update: true,
            auto_backup_days: 7,
            notify: true,
            notify_videos: true,
            notify_downloads: true,
            notify_updates: true,
            notify_sound: true,
            notify_quiet: false,
            notify_quiet_from: 22,
            notify_quiet_to: 8,
            notify_every: 30,
            notify_fullscreen_hold: true,
            download_dir: dirs::download_dir()
                .map(|d| d.join("BBM-Tube").to_string_lossy().into_owned())
                .unwrap_or_default(),
            download_dir_chosen: false,
            download_format: "1080".into(),
            download_name: String::new(),
            external_player: String::new(),
            ui_scale: UI_SCALE_DEFAULT,
            density: "default".into(),
            thumb_radius: 12.0,
            caption_size: 40,
            caption_background: true,
            caption_font: "sans".into(),
            caption_color: 0xFFFFFF,
            caption_opacity: 100,
            caption_bg_color: 0x000000,
            caption_bg_opacity: 75,
            caption_edge: "outline-shadow".into(),
            caption_align: "center".into(),
            controls_hide_ms: 1500,
            show_storyboard: true,
            sb_user_id: String::new(),
            show_heatmap: true,
            jump_ahead: true,
            enhanced_bitrate: false,
            ipv4_only: true,
            secure_dns: "auto".into(),
            background_play: true,
            independent_tab_playback: false,
            miniplayer_on_leave: true,
            ambient_mode: true,
            shorts_in_player: false,
            shorts_autoadvance: false,
            shorts_preload: 1,
            shorts_yt_layout: false,
            shorts_edge_nav: true,
            shorts_show_subscribe: true,
            shorts_show_dislike: true,
            remember_quality: false,
            exit_fullscreen_at_end: true,
            controls_shade: "default".into(),
            double_click_fullscreen: true,
            video_wheel_volume: false,
            original_audio: true,
            hover_preview: true,
        }
    }
}

fn settings_lock() -> &'static RwLock<Arc<Settings>> {
    static S: OnceLock<RwLock<Arc<Settings>>> = OnceLock::new();
    S.get_or_init(|| {
        let mut s = load_settings();
        normalize_settings(&mut s);
        float_pip_once(&mut s);
        RwLock::new(Arc::new(s))
    })
}

/// Up to 1.0.6 the small window stayed inside the app unless chosen otherwise. Now it goes over other
/// apps; settings from before are changed once, and what is chosen after that stays.
fn float_pip_once(s: &mut Settings) {
    if !std::mem::replace(&mut s.pip_floats, true) {
        s.pip_always_on_top = true;
        s.auto_pip = true;
    }
}

#[cfg(test)]
#[test]
fn the_small_window_floats_after_an_update() {
    let mut old = settings_from_value(serde_json::json!({ "pip_always_on_top": false, "auto_pip": false }));
    float_pip_once(&mut old);
    assert!(old.pip_always_on_top && old.auto_pip);
    old.auto_pip = false;
    let mut later = settings_from_value(serde_json::to_value(&old).unwrap());
    float_pip_once(&mut later);
    assert!(!later.auto_pip && later.pip_always_on_top);
}

fn settings_file() -> PathBuf {
    data_dir().join("settings.json")
}

/// Settings live in settings.json (written atomically) and are mirrored into the
/// database. The file is read first, so a damaged or replaced database never
/// takes the settings with it, and a field that no longer parses (a type changed
/// between versions) only resets that one field instead of all of them.
fn load_settings() -> Settings {
    let from_file = std::fs::read_to_string(settings_file())
        .ok()
        .and_then(|t| serde_json::from_str::<serde_json::Value>(&t).ok())
        .filter(|v| v.is_object());
    let raw = from_file.or_else(|| {
        load_setting_json::<serde_json::Value>("settings").map(|v| match v {
            serde_json::Value::String(t) => serde_json::from_str(&t).unwrap_or(serde_json::Value::Null),
            v => v,
        })
    });
    let Some(raw) = raw else { return Settings::default() };
    let s = settings_from_value(raw);
    // the file is the copy that survives; write it the first time
    if !settings_file().exists() {
        let _ = write_settings_file(&s);
    }
    s
}

/// Builds settings from stored JSON, keeping every field that parses.
pub(crate) fn settings_from_value(raw: serde_json::Value) -> Settings {
    if let Ok(s) = serde_json::from_value::<Settings>(raw.clone()) {
        return s;
    }
    let serde_json::Value::Object(stored) = raw else { return Settings::default() };
    let Ok(serde_json::Value::Object(mut merged)) = serde_json::to_value(Settings::default()) else {
        return Settings::default();
    };
    for (k, v) in stored {
        if !merged.contains_key(&k) {
            continue;
        }
        let prev = merged.insert(k.clone(), v);
        if serde_json::from_value::<Settings>(serde_json::Value::Object(merged.clone())).is_err() {
            // this field doesn't fit the current type: keep the default
            if let Some(p) = prev {
                merged.insert(k, p);
            }
        }
    }
    serde_json::from_value(serde_json::Value::Object(merged)).unwrap_or_default()
}

fn write_settings_file(s: &Settings) -> Result<()> {
    let path = settings_file();
    let tmp = path.with_extension("json.tmp");
    std::fs::write(&tmp, serde_json::to_vec_pretty(s)?)?;
    std::fs::rename(&tmp, &path)?;
    Ok(())
}

fn normalize_settings(s: &mut Settings) {
    if !UP_NEXT_THUMBNAIL_SIZES.iter().any(|&(width, _)| width == s.up_next_thumbnail_width) {
        s.up_next_thumbnail_width = DEFAULT_UP_NEXT_THUMBNAIL_WIDTH;
    }
    const LADDER: [u32; 7] = [144, 240, 360, 480, 720, 1080, 1440];
    if s.default_quality != 2160 && s.default_quality != 4320 && !LADDER.contains(&s.default_quality) {
        s.default_quality = LADDER.iter().copied().filter(|l| *l <= s.default_quality.max(144)).max().unwrap_or(1080);
        if s.default_quality < 720 {
            s.default_quality = 1080;
        }
    }
    // a stored 0 means unset; reset to 100% before clamping
    if s.ui_scale == 0.0 {
        s.ui_scale = UI_SCALE_DEFAULT;
    }
    s.ui_scale = s.ui_scale.clamp(UI_SCALE_MIN, UI_SCALE_MAX);
    if let Some(sp) = &mut s.last_speed {
        *sp = sp.clamp(0.1, 5.0);
    }
    if !matches!(s.hwdec.as_str(), "auto" | "auto-copy" | "no") {
        s.hwdec = default_hwdec();
    }
    s.notify_quiet_from = s.notify_quiet_from.min(23);
    s.notify_quiet_to = s.notify_quiet_to.min(23);
    s.notify_every = s.notify_every.clamp(15, 24 * 60);
}

pub fn settings_snapshot() -> Arc<Settings> {
    settings_lock().read().clone()
}

static HISTORY_RECORDING_REVISION: AtomicU64 = AtomicU64::new(0);

pub(crate) fn bump_history_recording_revision() {
    HISTORY_RECORDING_REVISION.fetch_add(1, Ordering::Relaxed);
}

pub(crate) fn history_recording_revision() -> Option<u64> {
    if crate::incognito::active() {
        return None;
    }
    let settings = settings_lock().read();
    settings.history_enabled.then(|| HISTORY_RECORDING_REVISION.load(Ordering::Relaxed))
}

pub fn update_settings(f: impl FnOnce(&mut Settings)) {
    // one writer at a time, so two quick changes from different threads
    // can't both start from the same old copy and drop one of them
    static WRITE: Mutex<()> = Mutex::new(());
    let _w = WRITE.lock();
    let mut s = (*settings_snapshot()).clone();
    f(&mut s);
    {
        let mut current = settings_lock().write();
        if current.history_enabled != s.history_enabled {
            HISTORY_RECORDING_REVISION.fetch_add(1, Ordering::Relaxed);
        }
        *current = Arc::new(s);
    }
    SETTINGS_UNSAVED.store(true, Ordering::SeqCst);
    wake_saver();
}

/// The settings file and the database are written by a thread of their own: a slow disk or a virus
/// scan must not hold the window for every step of the volume. Quick changes end in one write.
fn wake_saver() {
    static SAVER: OnceLock<Option<std::sync::mpsc::SyncSender<()>>> = OnceLock::new();
    let saver = SAVER.get_or_init(|| {
        let (tx, rx) = std::sync::mpsc::sync_channel::<()>(1);
        std::thread::Builder::new()
            .name("settings-saver".into())
            .spawn(move || {
                while rx.recv().is_ok() {
                    std::thread::sleep(std::time::Duration::from_millis(250));
                    flush();
                }
            })
            .ok()
            .map(|_| tx)
    });
    match saver {
        // a full channel means that a write is on its way, and it takes the newest settings
        Some(tx) => drop(tx.try_send(())),
        None => flush(),
    }
}

/// Values that [`kv_set_later`] took and the saver hasn't written yet.
static KV_UNSAVED: Mutex<Option<HashMap<String, String>>> = Mutex::new(None);

/// Like [`kv_set`], written by the saver: for what the window changes itself.
pub fn kv_set_later(key: &str, v: String) {
    KV_UNSAVED.lock().get_or_insert_default().insert(key.to_string(), v);
    wake_saver();
}

static SETTINGS_UNSAVED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

/// Writes everything that is still waiting, playback positions included. For the end of the app.
pub fn flush_all() {
    history_progress_queued("", 0.0, 0.0, true);
    flush();
    checkpoint();
}

/// Writes settings and small values that are still waiting to disk now.
pub fn flush() {
    static WRITE: Mutex<()> = Mutex::new(());
    let _w = WRITE.lock();
    if SETTINGS_UNSAVED.swap(false, Ordering::SeqCst) {
        let s = settings_snapshot();
        if let Err(e) = write_settings_file(&s) {
            eprintln!("bbm-tube: could not save the settings: {e}");
        }
        let _ = save_setting_json("settings", &*s);
    }
    // written before they are forgotten, so that a read in between finds one or the other
    let waiting = KV_UNSAVED.lock().clone().unwrap_or_default();
    for (key, v) in waiting {
        let _ = save_setting_json(&key, &v);
        if let Some(all) = &mut *KV_UNSAVED.lock() {
            if all.get(&key) == Some(&v) {
                all.remove(&key);
            }
        }
    }
}

/// Whether mpv can use this proxy itself (it only speaks HTTP proxies).
pub fn mpv_http_proxy(p: &str) -> bool {
    let p = p.trim().to_ascii_lowercase();
    p.starts_with("http://") || p.starts_with("https://")
}

/// Set while a video that is blocked here plays through the proxy.
static DETOUR: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

pub fn set_detour(on: bool) {
    DETOUR.store(on, Ordering::Relaxed);
}

/// Whether a blocked video can be tried again through a proxy that isn't in use yet.
pub fn can_detour() -> bool {
    let s = settings_snapshot();
    s.proxy_only_blocked && !s.proxy.trim().is_empty() && !DETOUR.load(Ordering::Relaxed)
}

fn proxy_of(s: &Settings, detour: bool) -> Option<String> {
    (!s.proxy.trim().is_empty() && (!s.proxy_only_blocked || detour)).then(|| s.proxy.clone())
}

/// The proxy that requests go through now.
pub fn proxy_setting() -> Option<String> {
    proxy_now(&settings_snapshot())
}

pub fn proxy_now(s: &Settings) -> Option<String> {
    proxy_of(s, DETOUR.load(Ordering::Relaxed))
}

/// The profile holds the sign-in (OAuth tokens and Google cookies), so on Linux and
/// macOS only its owner may open it: the folder is 0700 and the files already in it
/// 0600. Windows keeps %APPDATA% per user already.
#[cfg(unix)]
fn make_private(dir: &std::path::Path) {
    use std::os::unix::fs::PermissionsExt;
    let _ = std::fs::set_permissions(dir, std::fs::Permissions::from_mode(0o700));
    if let Ok(entries) = std::fs::read_dir(dir) {
        for e in entries.flatten() {
            if e.file_type().is_ok_and(|t| t.is_file()) {
                // programs kept here stay runnable (#663)
                let program = e.file_name() == "yt-dlp" || e.metadata().is_ok_and(|m| m.permissions().mode() & 0o100 != 0);
                let _ = std::fs::set_permissions(e.path(), std::fs::Permissions::from_mode(if program { 0o700 } else { 0o600 }));
            }
        }
    }
}

#[cfg(not(unix))]
fn make_private(_dir: &std::path::Path) {}

/// The "Data" folder next to the executable, when a `portable.txt` sits beside it.
/// (The release zip's `bbm-tube.portable` only tells the updater how the app
/// was installed; it doesn't move the profile.)
#[cfg_attr(test, allow(dead_code))]
pub fn portable_data_dir() -> Option<PathBuf> {
    let exe = std::env::current_exe().ok()?;
    let dir = exe.parent()?;
    dir.join("portable.txt").is_file().then(|| dir.join("Data"))
}

pub fn data_dir() -> PathBuf {
    static DIR: OnceLock<PathBuf> = OnceLock::new();
    DIR.get_or_init(|| {
        // a separate profile (portable use, clean test runs)
        if let Some(d) = std::env::var_os("BBMTUBE_DATA_DIR").filter(|d| !d.is_empty()) {
            let d = PathBuf::from(d);
            let _ = std::fs::create_dir_all(&d);
            make_private(&d);
            return d;
        }
        // tests never touch the real profile
        #[cfg(test)]
        {
            let d = std::env::temp_dir().join(format!("bbm-tube-test-{}", std::process::id()));
            let _ = std::fs::create_dir_all(&d);
            return d;
        }
        #[cfg(not(test))]
        {
            system_data_dir()
        }
    })
    .clone()
}

#[cfg(not(test))]
fn system_data_dir() -> PathBuf {
    // portable mode (#371): with a portable.txt next to the executable, everything
    // stays in a "Data" folder beside it, so the folder can move between drives
    // and computers
    if let Some(d) = portable_data_dir() {
        let _ = std::fs::create_dir_all(&d);
        return d;
    }
    let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
    let d = base.join("BBM-Tube");
    // carry over data from the app's previous name
    let old = base.join("Ferrotube");
    if !d.exists() && old.exists() {
        let _ = std::fs::rename(&old, &d);
    }
    let _ = std::fs::create_dir_all(&d);
    make_private(&d);
    // A -wal/-shm left without its database belongs to some other copy of it;
    // SQLite would replay it onto whatever database is put there next and
    // damage it, so drop it before anything opens the database.
    if !d.join("bbm-tube.db").exists() {
        let _ = std::fs::remove_file(d.join("bbm-tube.db-wal"));
        let _ = std::fs::remove_file(d.join("bbm-tube.db-shm"));
    }
    if !d.join("bbm-tube.db").exists() && d.join("ferrotube.db").exists() {
        for ext in ["", "-wal", "-shm"] {
            let _ = std::fs::rename(d.join(format!("ferrotube.db{ext}")), d.join(format!("bbm-tube.db{ext}")));
        }
    }
    d
}

pub(crate) const TABLES: &str = "CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL);
     CREATE TABLE IF NOT EXISTS subscriptions (channel_id TEXT PRIMARY KEY, name TEXT NOT NULL, avatar TEXT, added_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS profiles (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, color INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS profile_channels (profile_id INTEGER NOT NULL, channel_id TEXT NOT NULL, PRIMARY KEY(profile_id, channel_id));
     CREATE TABLE IF NOT EXISTS history (video_id TEXT PRIMARY KEY, json TEXT NOT NULL, watched_at INTEGER NOT NULL, progress REAL NOT NULL DEFAULT 0, duration REAL NOT NULL DEFAULT 0);
     CREATE TABLE IF NOT EXISTS history_sync (video_id TEXT PRIMARY KEY, account TEXT, remote_progress REAL, local_updated_at INTEGER NOT NULL DEFAULT 0, removed INTEGER NOT NULL DEFAULT 0, local_min REAL, local_max REAL, remote_observed_at INTEGER NOT NULL DEFAULT 0);
     CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL, protected INTEGER NOT NULL DEFAULT 0, yt_id TEXT);
     CREATE TABLE IF NOT EXISTS playlist_items (playlist_id INTEGER NOT NULL, video_id TEXT NOT NULL, json TEXT NOT NULL, added_at INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlist_id, video_id));
     CREATE TABLE IF NOT EXISTS search_history (query TEXT PRIMARY KEY, at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS feed_cache (channel_id TEXT PRIMARY KEY, json TEXT NOT NULL, fetched_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS channel_speed (channel_id TEXT PRIMARY KEY, speed REAL NOT NULL);
     CREATE TABLE IF NOT EXISTS saved_playlists (playlist_id TEXT PRIMARY KEY, json TEXT NOT NULL, added_at INTEGER NOT NULL);
     CREATE TABLE IF NOT EXISTS notices (key TEXT PRIMARY KEY, kind TEXT NOT NULL, title TEXT NOT NULL, text TEXT NOT NULL, image TEXT NOT NULL, target TEXT NOT NULL, at INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0);
     CREATE TABLE IF NOT EXISTS notice_seen (channel_id TEXT NOT NULL, video_id TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY(channel_id, video_id));
     CREATE INDEX IF NOT EXISTS notice_seen_video ON notice_seen(video_id);";

/// Opens the database and checks it. A damaged one (its pages no longer agree
/// with each other, so lookups can return another row's data) is rebuilt from
/// every row that can still be read, and the damaged file is kept beside it.
fn open_checked(path: &std::path::Path) -> Connection {
    let conn = Connection::open(path).expect("open db");
    if !check_says_damaged(conn.query_row("PRAGMA quick_check(1)", [], |r| r.get::<_, String>(0))) {
        return conn;
    }
    // Another copy of the app has the database open: moving the file away under it
    // would split its writes from ours. Repair at the next start instead.
    if crate::links::other_instance_running() {
        eprintln!("bbm-tube: the database failed its check; it is repaired when no other copy is running");
        return conn;
    }
    eprintln!("bbm-tube: the database failed its check, rebuilding it");
    let fresh = path.with_extension("db.rebuild");
    let _ = std::fs::remove_file(&fresh);
    if let Err(e) = rebuild_into(&conn, &fresh) {
        eprintln!("bbm-tube: couldn't rebuild the database: {e}");
        let _ = std::fs::remove_file(&fresh);
        return conn;
    }
    drop(conn);
    let stamp = chrono::Local::now().format("%Y%m%d-%H%M%S");
    let damaged = path.with_extension(format!("db.damaged-{stamp}"));
    let side = |base: &std::path::Path, ext: &str| PathBuf::from(format!("{}{ext}", base.display()));
    let reopen = |why: &str| {
        eprintln!("bbm-tube: {why}; keeping the database as it is");
        Connection::open(path).expect("open db")
    };
    if std::fs::rename(path, &damaged).is_err() {
        let _ = std::fs::remove_file(&fresh);
        return reopen("couldn't move the damaged database aside");
    }
    // A -wal left in place would be replayed onto the rebuilt database and damage it.
    for ext in ["-wal", "-shm"] {
        let from = side(path, ext);
        if from.exists() && std::fs::rename(&from, side(&damaged, ext)).is_err() {
            for back in ["-wal", "-shm"] {
                let _ = std::fs::rename(side(&damaged, back), side(path, back));
            }
            let _ = std::fs::rename(&damaged, path);
            let _ = std::fs::remove_file(&fresh);
            return reopen("couldn't move the damaged database's journal aside");
        }
    }
    if std::fs::rename(&fresh, path).is_err() {
        for ext in ["-wal", "-shm"] {
            let _ = std::fs::rename(side(&damaged, ext), side(path, ext));
        }
        let _ = std::fs::rename(&damaged, path);
        let _ = std::fs::remove_file(&fresh);
        return reopen("couldn't put the rebuilt database in place");
    }
    Connection::open(path).expect("open db")
}

/// Whether the result of `PRAGMA quick_check` means the file is damaged. A check
/// that couldn't run (the database is busy or locked by another copy) says nothing.
fn check_says_damaged(result: rusqlite::Result<String>) -> bool {
    match result {
        Ok(r) => r != "ok",
        Err(rusqlite::Error::SqliteFailure(e, _)) => {
            matches!(e.code, rusqlite::ErrorCode::DatabaseCorrupt | rusqlite::ErrorCode::NotADatabase)
        }
        Err(_) => false,
    }
}

fn rebuild_into(old: &Connection, fresh: &std::path::Path) -> Result<()> {
    let new = Connection::open(fresh)?;
    new.execute_batch(TABLES)?;
    let tables: Vec<String> = {
        let mut st = new.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")?;
        st.query_map([], |r| r.get(0))?.filter_map(Result::ok).collect()
    };
    new.execute_batch("BEGIN")?;
    for t in tables {
        let Ok(st) = old.prepare(&format!("SELECT * FROM \"{t}\" LIMIT 0")) else { continue };
        let n = st.column_count();
        let cols: Vec<String> = st.column_names().map(|c| format!("\"{c}\"")).collect();
        drop(st);
        let marks = vec!["?"; n].join(",");
        let insert = format!("INSERT OR IGNORE INTO \"{t}\"({}) VALUES ({marks})", cols.join(","));
        // Walk the table itself in rowid order (not an index: a damaged index points
        // keys at the wrong rows). When a page can't be read, start again a little
        // past the last good row, so one bad page doesn't lose everything after it.
        let select = format!("SELECT rowid, * FROM \"{t}\" NOT INDEXED WHERE rowid > ?1 ORDER BY rowid");
        let mut after = i64::MIN;
        let mut skip = 1i64;
        let mut tries = 0;
        while tries < 64 {
            let Ok(mut st) = old.prepare(&select) else { break };
            let Ok(mut rows) = st.query([after]) else { break };
            let mut progressed = false;
            let finished = loop {
                match rows.next() {
                    Ok(Some(r)) => {
                        let Ok(id) = r.get::<_, i64>(0) else { continue };
                        after = id;
                        progressed = true;
                        let vals: Vec<rusqlite::types::Value> =
                            (1..=n).map(|i| r.get(i).unwrap_or(rusqlite::types::Value::Null)).collect();
                        let _ = new.execute(&insert, rusqlite::params_from_iter(vals));
                    }
                    Ok(None) => break true,
                    Err(_) => break false,
                }
            };
            if finished {
                break;
            }
            // jump over the unreadable part, further each time it fails again
            skip = if progressed { 1 } else { skip.saturating_mul(4) };
            after = after.saturating_add(skip);
            tries += 1;
        }
    }
    new.execute_batch("COMMIT")?;
    Ok(())
}

pub(crate) fn db() -> &'static Mutex<Connection> {
    static DB: OnceLock<Mutex<Connection>> = OnceLock::new();
    DB.get_or_init(|| {
        let conn = open_checked(&data_dir().join("bbm-tube.db"));
        // WAL mode is crash-safe with synchronous=NORMAL and avoids an fsync
        // on every 5-second playback progress save.
        conn.execute_batch(&format!("PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL; PRAGMA wal_autocheckpoint=8000; {TABLES}"))
        .expect("init db");
        migrate_history_sync(&conn);
        // built-in playlists
        let n: i64 = conn
            .query_row("SELECT COUNT(*) FROM playlists WHERE protected=1", [], |r| r.get(0))
            .unwrap_or(0);
        if n == 0 {
            let now = crate::api::json::now();
            let _ = conn.execute("INSERT INTO playlists(name, created_at, protected) VALUES ('Watch later', ?1, 1)", [now]);
            let _ = conn.execute("INSERT INTO playlists(name, created_at, protected) VALUES ('Favorites', ?1, 1)", [now + 1]);
        }
        Mutex::new(conn)
    })
}

/// A connection for reading. The window reads while other threads write (a history merge, the
/// feed of hundreds of channels), and with the one writing connection every read waited for them.
/// In WAL mode readers see the last finished write and never wait.
pub(crate) fn reader() -> parking_lot::MutexGuard<'static, Connection> {
    static POOL: OnceLock<Vec<Mutex<Connection>>> = OnceLock::new();
    let main = db();
    let pool = POOL.get_or_init(|| {
        let path = data_dir().join("bbm-tube.db");
        let flags = rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_NO_MUTEX;
        (0..3)
            .map_while(|_| {
                let conn = Connection::open_with_flags(&path, flags).ok()?;
                // the first read shows whether this connection works at all
                conn.query_row("SELECT COUNT(*) FROM playlists", [], |r| r.get::<_, i64>(0)).ok()?;
                Some(Mutex::new(conn))
            })
            .collect()
    });
    pool.iter().find_map(|c| c.try_lock()).unwrap_or_else(|| pool.first().unwrap_or(main).lock())
}

/// Moves finished writes from the log into the database file. It waits for the disk, so it runs on
/// background threads; the limit in [`db`] is only there for when none of them comes by.
pub(crate) fn checkpoint() {
    if let Ok(conn) = Connection::open(data_dir().join("bbm-tube.db")) {
        let _ = conn.query_row("PRAGMA wal_checkpoint(PASSIVE)", [], |_| Ok(()));
    }
}

pub fn init() {
    let _ = db();
    let _ = settings_snapshot();
}

fn load_setting_json<T: for<'de> Deserialize<'de>>(key: &str) -> Option<T> {
    let conn = reader();
    let v: Option<String> = conn
        .query_row("SELECT value FROM kv WHERE key=?1", [key], |r| r.get(0))
        .optional()
        .ok()
        .flatten();
    v.and_then(|s| serde_json::from_str(&s).ok())
}

fn save_setting_json<T: Serialize>(key: &str, v: &T) -> Result<()> {
    db().lock().execute(
        "INSERT INTO kv(key, value) VALUES (?1, ?2) ON CONFLICT(key) DO UPDATE SET value=excluded.value",
        params![key, serde_json::to_string(v)?],
    )?;
    Ok(())
}

/// Moves on every write that can change what the sidebar lists (subscriptions,
/// playlists), so readers can cache those queries.
static GENERATION: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);

pub fn generation() -> u64 {
    GENERATION.load(std::sync::atomic::Ordering::Relaxed)
}

pub fn bump_generation() {
    GENERATION.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
}

pub fn kv_get(key: &str) -> Option<String> {
    if let Some(v) = KV_UNSAVED.lock().as_ref().and_then(|all| all.get(key).cloned()) {
        return Some(v);
    }
    load_setting_json(key)
}

pub fn kv_set(key: &str, v: &str) {
    if let Some(all) = &mut *KV_UNSAVED.lock() {
        all.remove(key);
    }
    let _ = save_setting_json(key, &v);
}

// ───────────────────────── subscriptions & profiles ─────────────────────────

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Subscription {
    pub channel_id: String,
    pub name: String,
    pub avatar: Option<String>,
    pub added_at: i64,
}

type Followed = (u64, Arc<(Vec<Subscription>, HashSet<String>)>);

/// The followed channels as they were last read. Pages ask for them on every frame while they are
/// scrolled, and a read would wait for whatever a background thread is writing at that moment.
/// Everything that changes them ends with [`bump_generation`].
fn followed() -> Arc<(Vec<Subscription>, HashSet<String>)> {
    static CACHE: Mutex<Option<Followed>> = Mutex::new(None);
    let now = generation();
    if let Some((at, list)) = &*CACHE.lock() {
        if *at == now {
            return list.clone();
        }
    }
    let list = read_subscriptions();
    let ids = list.iter().map(|s| s.channel_id.clone()).collect();
    let list = Arc::new((list, ids));
    *CACHE.lock() = Some((now, list.clone()));
    list
}

pub fn subscriptions() -> Vec<Subscription> {
    followed().0.clone()
}

/// Whether any channel is followed.
pub fn follows_any() -> bool {
    !followed().0.is_empty()
}

fn read_subscriptions() -> Vec<Subscription> {
    let conn = reader();
    let mut st = conn
        .prepare("SELECT channel_id, name, avatar, added_at FROM subscriptions ORDER BY name COLLATE NOCASE")
        .unwrap();
    st.query_map([], |r| Ok(Subscription { channel_id: r.get(0)?, name: r.get(1)?, avatar: r.get(2)?, added_at: r.get(3)? }))
        .unwrap()
        .filter_map(Result::ok)
        .collect()
}

pub fn is_subscribed(channel_id: &str) -> bool {
    followed().1.contains(channel_id)
}

pub fn subscribe(channel_id: &str, name: &str, avatar: Option<&str>) {
    let _ = db().lock().execute(
        "INSERT INTO subscriptions(channel_id, name, avatar, added_at) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT(channel_id) DO UPDATE SET name=excluded.name, avatar=COALESCE(excluded.avatar, avatar)",
        params![channel_id, name, avatar, crate::api::json::now()],
    );
    bump_generation();
}

/// Takes over a followed channel's current name and picture. One that isn't followed (any more:
/// it can be unfollowed while its videos are being fetched) stays that way, and the lists are
/// only read again when something changed.
pub fn update_channel(channel_id: &str, name: &str, avatar: Option<&str>) {
    let changed = db().lock().execute(
        "UPDATE subscriptions SET name=?2, avatar=COALESCE(?3, avatar) WHERE channel_id=?1 AND ?2<>'' AND (name<>?2 OR (?3 IS NOT NULL AND avatar IS NOT ?3))",
        params![channel_id, name, avatar],
    );
    if changed.unwrap_or(0) > 0 {
        bump_generation();
    }
}

/// Adds channels that aren't followed yet, with the day they were followed elsewhere; how many were new.
pub fn subscribe_all(list: &[Subscription]) -> usize {
    let mut conn = db().lock();
    let Ok(tx) = conn.transaction() else { return 0 };
    let added = list
        .iter()
        .filter(|s| {
            tx.execute("INSERT OR IGNORE INTO subscriptions(channel_id, name, avatar, added_at) VALUES (?1, ?2, ?3, ?4)", params![s.channel_id, s.name, s.avatar, s.added_at]).unwrap_or(0) > 0
        })
        .count();
    let added = if tx.commit().is_ok() { added } else { 0 };
    drop(conn);
    if added > 0 {
        bump_generation();
    }
    added
}

/// Adds the picture of a channel that was followed without one. Says nothing to the pages yet.
pub fn set_channel_picture(channel_id: &str, avatar: &str) {
    let _ = db().lock().execute("UPDATE subscriptions SET avatar=?2 WHERE channel_id=?1 AND avatar IS NULL", params![channel_id, avatar]);
}

pub fn unsubscribe(channel_id: &str) {
    let conn = db().lock();
    let _ = conn.execute("DELETE FROM subscriptions WHERE channel_id=?1", [channel_id]);
    let _ = conn.execute("DELETE FROM profile_channels WHERE channel_id=?1", [channel_id]);
    let _ = conn.execute("DELETE FROM feed_cache WHERE channel_id=?1", [channel_id]);
    let _ = conn.execute("DELETE FROM notice_seen WHERE channel_id=?1", [channel_id]);
    bump_generation();
}

#[derive(Clone, Debug, PartialEq)]
pub struct Profile {
    pub id: i64,
    pub name: String,
    pub color: u32,
    pub channels: Vec<String>,
}

pub fn profiles() -> Vec<Profile> {
    let conn = reader();
    let mut st = conn.prepare("SELECT id, name, color FROM profiles ORDER BY id").unwrap();
    let mut ps: Vec<Profile> = st
        .query_map([], |r| Ok(Profile { id: r.get(0)?, name: r.get(1)?, color: r.get::<_, i64>(2)? as u32, channels: vec![] }))
        .unwrap()
        .filter_map(Result::ok)
        .collect();
    for p in ps.iter_mut() {
        let mut st = conn.prepare("SELECT channel_id FROM profile_channels WHERE profile_id=?1").unwrap();
        p.channels = st.query_map([p.id], |r| r.get(0)).unwrap().filter_map(Result::ok).collect();
    }
    ps
}

pub fn create_profile(name: &str, color: u32) -> i64 {
    let conn = db().lock();
    let _ = conn.execute("INSERT INTO profiles(name, color) VALUES (?1, ?2)", params![name, color as i64]);
    conn.last_insert_rowid()
}

pub fn delete_profile(id: i64) {
    let conn = db().lock();
    let _ = conn.execute("DELETE FROM profiles WHERE id=?1", [id]);
    let _ = conn.execute("DELETE FROM profile_channels WHERE profile_id=?1", [id]);
}

pub fn set_profile_channel(profile_id: i64, channel_id: &str, member: bool) {
    let conn = db().lock();
    let _ = if member {
        conn.execute("INSERT OR IGNORE INTO profile_channels VALUES (?1, ?2)", params![profile_id, channel_id])
    } else {
        conn.execute("DELETE FROM profile_channels WHERE profile_id=?1 AND channel_id=?2", params![profile_id, channel_id])
    };
}

// ───────────────────────── feed cache ─────────────────────────

pub fn feed_cache_get(channel_id: &str) -> Option<(Vec<VideoItem>, i64)> {
    let conn = reader();
    conn.query_row(
        "SELECT json, fetched_at FROM feed_cache WHERE channel_id=?1",
        [channel_id],
        |r| Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?)),
    )
    .optional()
    .ok()
    .flatten()
    .and_then(|(j, t)| serde_json::from_str(&j).ok().map(|v| (v, t)))
}

pub fn feed_cache_put(channel_id: &str, videos: &[VideoItem]) {
    if let Ok(j) = serde_json::to_string(videos) {
        let _ = db().lock().execute(
            "INSERT INTO feed_cache VALUES (?1, ?2, ?3) ON CONFLICT(channel_id) DO UPDATE SET json=excluded.json, fetched_at=excluded.fetched_at",
            params![channel_id, j, crate::api::json::now()],
        );
    }
}

// ───────────────────────── history ─────────────────────────

#[derive(Clone, Debug)]
pub struct HistoryEntry {
    pub video: VideoItem,
    pub watched_at: i64,
    pub progress: f64,
    pub duration: f64,
}

/// A Short played in the watch page comes back without `is_short`: it stays a Short.
const HISTORY_ADD: &str = "INSERT INTO history(video_id, json, watched_at) VALUES (?1, ?2, ?3)
     ON CONFLICT(video_id) DO UPDATE SET watched_at=excluded.watched_at,
         json=CASE WHEN json_extract(history.json, '$.is_short') THEN json_set(excluded.json, '$.is_short', json('true'))
              ELSE excluded.json END";

static HISTORY_REVISION: AtomicU64 = AtomicU64::new(0);

/// Changes whenever the watch history list does, so pages can keep what they read.
pub fn history_revision() -> u64 {
    HISTORY_REVISION.load(Ordering::Relaxed)
}

fn history_changed() {
    HISTORY_REVISION.fetch_add(1, Ordering::Relaxed);
}

/// Like `history_add`, on the thread that writes the positions, and before any of the same video.
pub fn history_add_later(v: &VideoItem) {
    if crate::incognito::active() || !settings_snapshot().history_enabled {
        return;
    }
    let _ = history_worker().lock().send(HistoryJob::Add(Box::new(v.clone())));
}

pub fn history_add(v: &VideoItem) {
    if crate::incognito::active() || !settings_snapshot().history_enabled {
        return;
    }
    let result = (|| -> Result<()> {
        let j = serde_json::to_string(v)?;
        let mut conn = db().lock();
        let tx = conn.transaction()?;
        tx.execute(
            HISTORY_ADD,
            params![v.id, j, crate::api::json::now()],
        )?;
        tx.execute("UPDATE history_sync SET removed=0 WHERE video_id=?1 AND removed<>0", [&v.id])?;
        tx.commit()?;
        history_changed();
        Ok(())
    })();
    if let Err(error) = result {
        eprintln!("bbm-tube: could not save watch history: {error}");
    }
}

/// Adds an entry from a backup or another app with the time it was watched. The later
/// of two visits wins, and importing works with history off: the user asked for it.
pub fn history_import(v: &VideoItem, watched_at: Option<i64>, progress: f64, duration: f64) -> bool {
    let result = (|| -> Result<()> {
        let j = serde_json::to_string(v)?;
        let ok = |n: f64| if n.is_finite() && n > 0.0 { n } else { 0.0 };
        let mut conn = db().lock();
        let tx = conn.transaction()?;
        tx.execute(
            "INSERT INTO history(video_id, json, watched_at, progress, duration) VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(video_id) DO UPDATE SET
                 progress = CASE WHEN excluded.progress > 0 AND excluded.watched_at >= watched_at THEN excluded.progress ELSE progress END,
                 duration = CASE WHEN excluded.duration > 0 AND excluded.watched_at >= watched_at THEN excluded.duration ELSE duration END,
                 watched_at = MAX(watched_at, excluded.watched_at)",
            params![v.id, j, watched_at.unwrap_or_else(crate::api::json::now), ok(progress), ok(duration)],
        )?;
        tx.execute("UPDATE history_sync SET removed=0 WHERE video_id=?1 AND removed<>0", [&v.id])?;
        tx.commit()?;
        Ok(())
    })();
    if let Err(error) = &result {
        eprintln!("bbm-tube: could not import a history entry: {error}");
    }
    result.is_ok()
}

/// Fills in a history entry saved before its details were known (a Short from
/// the Shorts feed has no title until its page loads), keeping when it was
/// watched. Entries that already have a title are left alone.
pub fn history_fill_details(v: &VideoItem) {
    if !settings_snapshot().history_enabled || v.title.is_empty() {
        return;
    }
    let Ok(j) = serde_json::to_string(v) else { return };
    let conn = db().lock();
    if let Err(error) = conn.execute(
        "UPDATE history SET json=?2 WHERE video_id=?1 AND json_extract(json, '$.title') = ''",
        params![v.id, j],
    ) {
        eprintln!("bbm-tube: could not update watch history: {error}");
    }
    history_changed();
}

fn migrate_history_sync(conn: &Connection) {
    for col in [
        "local_min REAL",
        "local_max REAL",
        "remote_observed_at INTEGER NOT NULL DEFAULT 0",
    ] {
        let _ = conn.execute(&format!("ALTER TABLE history_sync ADD COLUMN {col}"), []);
    }
}

fn write_local_progress(conn: &mut Connection, video_id: &str, progress: f64, duration: f64, now_ms: i64) -> Result<()> {
    let tx = conn.transaction()?;
    let updated = tx.execute(
        "UPDATE history SET progress=?2, duration=?3
         WHERE video_id=?1 AND (progress<>?2 OR duration<>?3)",
        params![video_id, progress, duration],
    )?;
    if updated > 0 {
        tx.execute(
            "INSERT INTO history_sync(video_id, local_updated_at, local_min, local_max) VALUES (?1, ?2, ?3, ?3)
             ON CONFLICT(video_id) DO UPDATE SET
                 local_updated_at=excluded.local_updated_at,
                 local_min=MIN(COALESCE(history_sync.local_min, excluded.local_min), excluded.local_min),
                 local_max=MAX(COALESCE(history_sync.local_max, excluded.local_max), excluded.local_max)",
            params![video_id, now_ms, progress],
        )?;
    }
    tx.commit()?;
    Ok(())
}

pub fn history_progress(video_id: &str, progress: f64, duration: f64) {
    if crate::incognito::active() || !settings_snapshot().history_enabled || !progress.is_finite() || progress < 0.0 || !duration.is_finite() || duration < 0.0 {
        return;
    }
    let result = write_local_progress(&mut db().lock(), video_id, progress, duration, chrono::Utc::now().timestamp_millis());
    if let Err(error) = result {
        eprintln!("bbm-tube: could not save playback position: {error}");
    }
}

/// Positions on their way to the disk; a read in between must not find the older one.
static PROGRESS_UNSAVED: std::sync::LazyLock<Mutex<HashMap<String, (f64, f64)>>> = std::sync::LazyLock::new(Default::default);

enum HistoryJob {
    Add(Box<VideoItem>),
    Progress(String, f64, f64, Option<std::sync::mpsc::Sender<()>>),
}

/// The one thread that writes what was watched, in the order it came.
fn history_worker() -> &'static Mutex<std::sync::mpsc::Sender<HistoryJob>> {
    static WORKER: OnceLock<Mutex<std::sync::mpsc::Sender<HistoryJob>>> = OnceLock::new();
    WORKER.get_or_init(|| {
        let (tx, rx) = std::sync::mpsc::channel::<HistoryJob>();
        let _ = std::thread::Builder::new().name("history-progress".into()).spawn(move || {
            for (n, job) in rx.into_iter().enumerate() {
                let (id, p, d, done) = match job {
                    HistoryJob::Add(v) => {
                        history_add(&v);
                        continue;
                    }
                    HistoryJob::Progress(id, p, d, done) => (id, p, d, done),
                };
                history_progress(&id, p, d);
                let mut waiting = PROGRESS_UNSAVED.lock();
                if waiting.get(&id) == Some(&(p, d)) {
                    waiting.remove(&id);
                }
                drop(waiting);
                if let Some(done) = done {
                    let _ = done.send(());
                }
                if n % 60 == 30 {
                    checkpoint();
                }
            }
        });
        Mutex::new(tx)
    })
}

/// Like `history_progress`, on a background thread: the player saves progress every
/// few seconds, and a slow disk must not stall the UI thread (it draws the video).
/// Writes keep their order; with `wait`, this returns once the write (and every
/// one queued before it) is done.
pub fn history_progress_queued(video_id: &str, progress: f64, duration: f64, wait: bool) {
    let tx = history_worker();
    if !video_id.is_empty() && !crate::incognito::active() && settings_snapshot().history_enabled {
        PROGRESS_UNSAVED.lock().insert(video_id.to_string(), (progress, duration));
    }
    let (done_tx, done_rx) = std::sync::mpsc::channel();
    if tx.lock().send(HistoryJob::Progress(video_id.to_string(), progress, duration, wait.then_some(done_tx))).is_err() {
        history_progress(video_id, progress, duration);
        return;
    }
    if wait {
        let _ = done_rx.recv_timeout(std::time::Duration::from_secs(3));
    }
}

pub fn history_list(query: &str, limit: usize) -> Vec<HistoryEntry> {
    let conn = reader();
    let mut st = conn
        .prepare("SELECT json, watched_at, progress, duration FROM history ORDER BY watched_at DESC")
        .unwrap();
    let q = query.to_lowercase();
    st.query_map([], |r| {
        Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?, r.get::<_, f64>(2)?, r.get::<_, f64>(3)?))
    })
    .unwrap()
    .filter_map(Result::ok)
    .filter_map(|(j, t, p, d)| {
        let mut v: VideoItem = serde_json::from_str(&j).ok()?;
        // entries saved before names were kept on one line
        crate::api::json::one_line(&mut v.title);
        crate::api::json::one_line(&mut v.channel_name);
        Some(HistoryEntry { video: v, watched_at: t, progress: p, duration: d })
    })
    .filter(|h| q.is_empty() || h.video.title.to_lowercase().contains(&q) || h.video.channel_name.to_lowercase().contains(&q))
    .take(limit)
    .collect()
}

/// The videos the watch history has saved as Shorts.
pub fn history_short_ids() -> std::collections::HashSet<String> {
    let conn = reader();
    let Ok(mut st) = conn.prepare("SELECT video_id FROM history WHERE json_extract(json, '$.is_short')") else {
        return Default::default();
    };
    st.query_map([], |r| r.get::<_, String>(0)).map(|rows| rows.filter_map(Result::ok).collect()).unwrap_or_default()
}

/// video_id -> (progress, duration)
pub fn progress_map() -> HashMap<String, (f64, f64)> {
    let conn = reader();
    let mut st = conn.prepare("SELECT video_id, progress, duration FROM history").unwrap();
    st.query_map([], |r| Ok((r.get::<_, String>(0)?, (r.get::<_, f64>(1)?, r.get::<_, f64>(2)?))))
        .unwrap()
        .filter_map(Result::ok)
        .collect()
}

/// How many videos the watch history has.
pub fn history_count() -> usize {
    reader().query_row("SELECT COUNT(*) FROM history", [], |r| r.get::<_, i64>(0)).unwrap_or(0) as usize
}

pub fn in_history(video_id: &str) -> bool {
    reader().query_row("SELECT 1 FROM history WHERE video_id=?1", [video_id], |_| Ok(())).is_ok()
}

/// A video counts as watched once 90% of its length has played. A video with
/// no known length (a live stream, or metadata that never arrived) never does.
pub fn is_watched(progress: f64, duration: f64) -> bool {
    duration.is_finite() && duration > 0.0 && progress.is_finite() && progress >= duration * 0.9
}

/// IDs of watched videos, for "Remove watched" in the queue. Reading the
/// history table can take a moment, so callers do this off the UI thread.
pub fn watched_ids() -> HashSet<String> {
    let conn = reader();
    let mut st = conn
        .prepare("SELECT video_id FROM history WHERE duration > 0 AND progress >= duration * 0.9")
        .unwrap();
    st.query_map([], |r| r.get::<_, String>(0)).unwrap().filter_map(Result::ok).collect()
}

pub fn playback_position(video_id: &str) -> Option<(f64, f64)> {
    if let Some(p) = PROGRESS_UNSAVED.lock().get(video_id) {
        return Some(*p);
    }
    reader().query_row(
        "SELECT progress, duration FROM history WHERE video_id=?1",
        [video_id],
        |row| Ok((row.get(0)?, row.get(1)?)),
    ).ok()
}

pub fn resume_position(video_id: &str) -> Option<f64> {
    if crate::incognito::active() {
        return None;
    }
    let (progress, duration) = playback_position(video_id)?;
    (progress > 10.0 && (duration <= 0.0 || progress < duration - 15.0)).then_some(progress)
}

pub fn history_merge_remote(
    account: u64,
    entries: &[crate::api::history::Entry],
    protected_video: Option<&str>,
    requested_at: i64,
    offset: usize,
    recording_revision: u64,
) -> Result<()> {
    if history_recording_revision() != Some(recording_revision) {
        return Ok(());
    }
    merge_remote_history(&mut db().lock(), &account.to_string(), entries, protected_video, requested_at, offset)?;
    history_changed();
    Ok(())
}

fn merge_remote_history(
    conn: &mut Connection,
    account: &str,
    entries: &[crate::api::history::Entry],
    protected_video: Option<&str>,
    requested_at: i64,
    offset: usize,
) -> Result<()> {
    const LOCAL_GRACE_MS: i64 = 30_000;
    const LOCAL_ECHO_WINDOW_MS: i64 = 15 * 60 * 1000;
    const LOCAL_ECHO_MARGIN_SECS: f64 = 10.0;
    let tx = conn.transaction()?;
    {
        let mut local = tx.prepare("SELECT progress FROM history WHERE video_id=?1")?;
        let mut state = tx.prepare(
            "SELECT account, remote_progress, local_updated_at, removed, local_min, local_max, remote_observed_at
             FROM history_sync WHERE video_id=?1",
        )?;
        let mut observe = tx.prepare(
            "INSERT INTO history_sync(video_id, account, remote_progress, removed, local_min, local_max, remote_observed_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
             ON CONFLICT(video_id) DO UPDATE SET account=excluded.account,
                 remote_progress=excluded.remote_progress, removed=excluded.removed,
                 local_min=excluded.local_min, local_max=excluded.local_max,
                 remote_observed_at=excluded.remote_observed_at",
        )?;
        let mut save = tx.prepare(
            "INSERT INTO history(video_id, json, watched_at, progress, duration) VALUES (?1, ?2, ?3, COALESCE(?4, 0), ?5)
             ON CONFLICT(video_id) DO UPDATE SET progress=COALESCE(?4, history.progress),
                 duration=CASE WHEN history.duration > 0 THEN history.duration ELSE excluded.duration END",
        )?;
        for (index, entry) in entries.iter().enumerate() {
            let id = entry.video.id.as_str();
            if Some(id) == protected_video {
                continue;
            }
            let (observed_account, previous_remote, local_at, removed, local_min, local_max, remote_observed_at): (
                Option<String>,
                Option<f64>,
                i64,
                bool,
                Option<f64>,
                Option<f64>,
                i64,
            ) = state
                .query_row([id], |row| {
                    Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?, row.get(4)?, row.get(5)?, row.get(6)?))
                })
                .optional()?
                .unwrap_or_default();
            if local_at > requested_at.saturating_sub(LOCAL_GRACE_MS) {
                continue;
            }
            let local_progress: Option<f64> = local.query_row([id], |row| row.get(0)).optional()?;
            let same_account = observed_account.as_deref() == Some(account);
            let previous_remote = previous_remote.filter(|_| same_account);
            let remote_observed_at = if same_account { remote_observed_at } else { 0 };
            let remote_changed = entry.progress.zip(previous_remote)
                .is_some_and(|(remote, previous)| (remote.seconds - previous).abs() >= remote.precision);
            let still_removed = removed && !remote_changed;

            // Watchtime pings from this device can show up in YouTube's history
            // late, rounded, or shifted back by a few seconds. Don't mistake
            // those echoes for playback on another device.
            let settled_echo_window = remote_observed_at > local_at
                && requested_at.saturating_sub(local_at) >= LOCAL_ECHO_WINDOW_MS;
            let local_echo = entry.progress.zip(local_progress).is_some_and(|(remote, position)| {
                if settled_echo_window {
                    return false;
                }
                let Some((min, max)) = local_min.zip(local_max) else {
                    return false;
                };
                let margin = remote.precision.max(LOCAL_ECHO_MARGIN_SECS);
                let in_local_range = remote.seconds >= (min - margin).max(0.0)
                    && remote.seconds <= max + remote.precision;
                let catching_up = previous_remote.is_some_and(|prev| {
                    prev < position && remote.seconds >= prev && remote.seconds <= position + remote.precision
                });
                in_local_range || catching_up
            });

            let accepted = (!still_removed).then_some(()).and_then(|()| {
                entry.progress.filter(|remote| {
                    // Without a prior server observation, its age is unknown. Keep
                    // meaningful local progress until the server position changes.
                    local_progress.is_none_or(|position| {
                        (position == 0.0 && local_at == 0 && previous_remote.is_none())
                            || (remote_changed
                                && !local_echo
                                && (remote.seconds - position).abs() >= remote.precision)
                    })
                })
            });

            let converged = entry.progress.zip(local_progress).is_some_and(|(remote, position)| {
                (remote.seconds - position).abs() < remote.precision
            });
            let (next_min, next_max) = if accepted.is_some() || converged || settled_echo_window {
                (None, None)
            } else {
                (local_min, local_max)
            };
            let observation = entry.progress.map(|p| p.seconds).or(previous_remote);
            let next_observed_at = if entry.progress.is_some() { requested_at } else { remote_observed_at };
            observe.execute(params![id, account, observation, still_removed, next_min, next_max, next_observed_at])?;
            if still_removed {
                continue;
            }
            let json = serde_json::to_string(&entry.video)?;
            let duration = entry.video.duration_secs.unwrap_or(0) as f64;
            // History responses are ordered but don't give a per-video date.
            let watched_at = requested_at / 1000 - (offset + index) as i64;
            save.execute(params![id, json, watched_at, accepted.map(|p| p.seconds), duration])?;
        }
    }
    tx.commit()?;
    Ok(())
}

pub fn history_remove(video_id: &str) {
    if let Err(error) = try_history_remove(video_id) {
        eprintln!("bbm-tube: could not remove watch history: {error}");
    }
}

pub(crate) fn try_history_remove(video_id: &str) -> Result<()> {
    let mut conn = db().lock();
    let tx = conn.transaction()?;
    tx.execute(
        "INSERT INTO history_sync(video_id, local_updated_at, removed, local_min, local_max) VALUES (?1, ?2, 1, NULL, NULL)
         ON CONFLICT(video_id) DO UPDATE SET removed=1, local_updated_at=excluded.local_updated_at, local_min=NULL, local_max=NULL",
        params![video_id, chrono::Utc::now().timestamp_millis()],
    )?;
    tx.execute("DELETE FROM history WHERE video_id=?1", [video_id])?;
    tx.commit()?;
    history_changed();
    Ok(())
}

pub fn history_clear() {
    let result = (|| -> Result<()> {
        let mut conn = db().lock();
        let tx = conn.transaction()?;
        tx.execute(
            "INSERT INTO history_sync(video_id, local_updated_at, removed, local_min, local_max)
             SELECT video_id, ?1, 1, NULL, NULL FROM history WHERE true
             ON CONFLICT(video_id) DO UPDATE SET removed=1, local_updated_at=excluded.local_updated_at, local_min=NULL, local_max=NULL",
            [chrono::Utc::now().timestamp_millis()],
        )?;
        tx.execute("DELETE FROM history", [])?;
        tx.commit()?;
        history_changed();
        Ok(())
    })();
    if let Err(error) = result {
        eprintln!("bbm-tube: could not clear watch history: {error}");
    }
}

#[cfg(test)]
mod history_merge_tests {
    use super::*;
    use crate::api::history::{Entry, Position};

    const NOW: i64 = 1_700_000_000_000;
    const VIDEO_ID: &str = "test-video";

    fn entry(seconds: Option<f64>) -> Entry {
        Entry {
            video: VideoItem { id: VIDEO_ID.into(), duration_secs: Some(600), ..Default::default() },
            progress: seconds.map(|seconds| Position { seconds, precision: 1.0 }),
            removal_token: None,
            day: None,
        }
    }

    fn progress(conn: &Connection) -> Option<f64> {
        conn.query_row("SELECT progress FROM history WHERE video_id=?1", [VIDEO_ID], |row| row.get(0))
            .optional().unwrap()
    }

    #[test]
    fn a_short_watched_again_in_the_watch_page_stays_a_short() {
        let conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        let add = |v: &VideoItem, at: i64| conn.execute(HISTORY_ADD, params![v.id, serde_json::to_string(v).unwrap(), at]).unwrap();
        let short = VideoItem { id: VIDEO_ID.into(), is_short: true, ..Default::default() };
        add(&short, 1);
        add(&VideoItem { title: "Full details".into(), is_short: false, ..short.clone() }, 2);
        let (json, at): (String, i64) = conn.query_row("SELECT json, watched_at FROM history", [], |r| Ok((r.get(0)?, r.get(1)?))).unwrap();
        let saved: VideoItem = serde_json::from_str(&json).unwrap();
        assert!(saved.is_short);
        assert_eq!((saved.title.as_str(), at), ("Full details", 2));
    }

    #[test]
    fn uses_a_changed_remote_position_even_when_it_moves_backwards() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(300.0))], None, NOW, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));

        merge_remote_history(&mut conn, "web", &[entry(None)], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));

        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], None, NOW + 120_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(80.0));
    }

    #[test]
    fn first_observation_and_in_flight_refresh_keep_local_progress() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        conn.execute("INSERT INTO history VALUES (?1, '{}', 123, 300, 600)", [VIDEO_ID]).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(450.0))], None, NOW, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));

        conn.execute("UPDATE history_sync SET local_updated_at=?1 WHERE video_id=?2", params![NOW + 61_000, VIDEO_ID]).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));

        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], Some(VIDEO_ID), NOW + 120_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));
        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], None, NOW + 120_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(80.0));
    }

    #[test]
    fn an_unchanged_remote_entry_does_not_reappear_after_local_removal() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(300.0))], None, NOW, 0).unwrap();
        conn.execute("DELETE FROM history", []).unwrap();
        conn.execute("UPDATE history_sync SET removed=1", []).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(300.0))], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), None);

        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], None, NOW + 120_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(80.0));
    }

    #[test]
    fn does_not_treat_a_different_account_as_a_new_view_or_overwrite_a_local_replay() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(300.0))], None, NOW, 0).unwrap();
        merge_remote_history(&mut conn, "another-account", &[entry(Some(450.0))], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));
        conn.execute("UPDATE history SET progress=0 WHERE video_id=?1", [VIDEO_ID]).unwrap();
        conn.execute("UPDATE history_sync SET local_updated_at=?1 WHERE video_id=?2", params![NOW + 65_000, VIDEO_ID]).unwrap();
        merge_remote_history(&mut conn, "another-account", &[entry(Some(450.0))], None, NOW + 120_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(0.0));
    }

    #[test]
    fn lagging_remote_pings_after_pause_do_not_rewind_local_progress() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(60.0))], None, NOW, 0).unwrap();

        // User watches locally from 60s to 600s and pauses.
        for t in [65.0, 200.0, 420.0, 600.0] {
            write_local_progress(&mut conn, VIDEO_ID, t, 600.0, NOW + 10_000).unwrap();
        }

        // After the 30s grace period, YouTube first reflects an older ping (420s),
        // then catches up to 595s (shifted back a few seconds). Neither should rewind.
        merge_remote_history(&mut conn, "web", &[entry(Some(420.0))], None, NOW + 70_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(600.0));

        merge_remote_history(&mut conn, "web", &[entry(Some(595.0))], None, NOW + 130_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(600.0));
    }

    #[test]
    fn new_video_across_multiple_pauses_ignores_delayed_remote_echoes() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        conn.execute("INSERT INTO history VALUES (?1, '{}', 123, 0, 600)", [VIDEO_ID]).unwrap();

        write_local_progress(&mut conn, VIDEO_ID, 10.0, 600.0, NOW).unwrap();
        write_local_progress(&mut conn, VIDEO_ID, 120.0, 600.0, NOW + 5_000).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(90.0))], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(120.0));

        write_local_progress(&mut conn, VIDEO_ID, 300.0, 600.0, NOW + 70_000).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(240.0))], None, NOW + 130_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));
    }

    #[test]
    fn local_rewind_does_not_jump_forward_to_earlier_ping_but_accepts_remote_advance() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(60.0))], None, NOW, 0).unwrap();

        write_local_progress(&mut conn, VIDEO_ID, 630.0, 1200.0, NOW + 10_000).unwrap();
        write_local_progress(&mut conn, VIDEO_ID, 600.0, 1200.0, NOW + 12_000).unwrap();

        // Echo of the earlier 630s ping must not push the paused player forward.
        merge_remote_history(&mut conn, "web", &[entry(Some(630.0))], None, NOW + 70_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(600.0));

        // Watching further on another device (900s) is accepted immediately.
        merge_remote_history(&mut conn, "web", &[entry(Some(900.0))], None, NOW + 130_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(900.0));
    }

    #[test]
    fn seeking_backwards_locally_ignores_local_echo_but_accepts_remote_progress_beyond_it() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(500.0))], None, NOW, 0).unwrap();

        write_local_progress(&mut conn, VIDEO_ID, 100.0, 600.0, NOW + 5_000).unwrap();
        write_local_progress(&mut conn, VIDEO_ID, 150.0, 600.0, NOW + 10_000).unwrap();

        // Delayed echo of our local watch between 100s and 150s must not rewind.
        merge_remote_history(&mut conn, "web", &[entry(Some(130.0))], None, NOW + 70_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(150.0));

        // Watching ahead on another device to 400s is accepted.
        merge_remote_history(&mut conn, "web", &[entry(Some(400.0))], None, NOW + 130_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(400.0));
    }

    #[test]
    fn long_pause_without_sync_keeps_local_progress_and_later_remote_restart_is_accepted() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(TABLES).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(60.0))], None, NOW, 0).unwrap();

        write_local_progress(&mut conn, VIDEO_ID, 65.0, 600.0, NOW + 5_000).unwrap();
        write_local_progress(&mut conn, VIDEO_ID, 600.0, 600.0, NOW + 10_000).unwrap();

        // Two hours pass with no sync (e.g., app closed): the first sync seeing a stale
        // 420s echo still must not overwrite local progress.
        let two_hours = 2 * 60 * 60 * 1000;
        merge_remote_history(&mut conn, "web", &[entry(Some(420.0))], None, NOW + two_hours, 0).unwrap();
        assert_eq!(progress(&conn), Some(600.0));

        // Once the server state has been observed and the echo window has elapsed,
        // a genuine restart on another device (80s) is accepted.
        merge_remote_history(&mut conn, "web", &[entry(Some(80.0))], None, NOW + two_hours + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(80.0));
    }

    #[test]
    fn migrates_existing_history_sync_table_without_losing_rows() {
        let mut conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(
            "CREATE TABLE history (video_id TEXT PRIMARY KEY, json TEXT NOT NULL, watched_at INTEGER NOT NULL, progress REAL NOT NULL DEFAULT 0, duration REAL NOT NULL DEFAULT 0);
             CREATE TABLE history_sync (video_id TEXT PRIMARY KEY, account TEXT, remote_progress REAL, local_updated_at INTEGER NOT NULL DEFAULT 0, removed INTEGER NOT NULL DEFAULT 0);",
        ).unwrap();
        conn.execute("INSERT INTO history VALUES (?1, '{}', 123, 60, 600)", [VIDEO_ID]).unwrap();
        conn.execute("INSERT INTO history_sync VALUES (?1, 'web', 60, 0, 0)", [VIDEO_ID]).unwrap();

        migrate_history_sync(&conn);
        migrate_history_sync(&conn);

        write_local_progress(&mut conn, VIDEO_ID, 300.0, 600.0, NOW).unwrap();
        merge_remote_history(&mut conn, "web", &[entry(Some(180.0))], None, NOW + 60_000, 0).unwrap();
        assert_eq!(progress(&conn), Some(300.0));
    }
}

// ───────────────────────── search history ─────────────────────────

pub fn search_history_add(q: &str) {
    if crate::incognito::active() || !settings_snapshot().search_history_enabled || q.trim().is_empty() {
        return;
    }
    let _ = db().lock().execute(
        "INSERT INTO search_history VALUES (?1, ?2) ON CONFLICT(query) DO UPDATE SET at=excluded.at",
        params![q.trim(), crate::api::json::now()],
    );
}

pub fn search_history(prefix: &str, limit: usize) -> Vec<String> {
    let conn = reader();
    let mut st = conn
        .prepare("SELECT query FROM search_history WHERE query LIKE ?1 ORDER BY at DESC LIMIT ?2")
        .unwrap();
    st.query_map(params![format!("{}%", prefix.replace('%', "")), limit as i64], |r| r.get(0))
        .unwrap()
        .filter_map(Result::ok)
        .collect()
}

/// Adds searches made on other devices without moving existing entries;
/// `at` is when they should sort (older than anything searched here).
pub fn search_history_merge_remote(q: &str, at: i64) -> bool {
    if crate::incognito::active() || !settings_snapshot().search_history_enabled || q.trim().is_empty() {
        return false;
    }
    db().lock().execute("INSERT OR IGNORE INTO search_history VALUES (?1, ?2)", params![q.trim(), at]).map(|n| n > 0).unwrap_or(false)
}

pub fn search_history_remove(q: &str) {
    let _ = db().lock().execute("DELETE FROM search_history WHERE query=?1", [q]);
}

pub fn search_history_clear() {
    let _ = db().lock().execute("DELETE FROM search_history", []);
}

// ───────────────────────── local playlists ─────────────────────────

#[derive(Clone, Debug, PartialEq)]
pub struct LocalPlaylist {
    pub id: i64,
    pub name: String,
    pub protected: bool,
    pub count: usize,
    pub thumbnail: Option<String>,
}

pub fn playlists() -> Vec<LocalPlaylist> {
    let conn = reader();
    let mut st = conn
        .prepare(
            "SELECT p.id, p.name, p.protected, (SELECT COUNT(*) FROM playlist_items i WHERE i.playlist_id=p.id),
                    (SELECT json FROM playlist_items i WHERE i.playlist_id=p.id ORDER BY position LIMIT 1)
             FROM playlists p ORDER BY p.protected DESC, p.created_at",
        )
        .unwrap();
    st.query_map([], |r| {
        let j: Option<String> = r.get(4)?;
        Ok(LocalPlaylist {
            id: r.get(0)?,
            name: r.get(1)?,
            protected: r.get::<_, i64>(2)? != 0,
            count: r.get::<_, i64>(3)? as usize,
            thumbnail: j.and_then(|j| serde_json::from_str::<VideoItem>(&j).ok()).map(|v| v.thumbnail),
        })
    })
    .unwrap()
    .filter_map(Result::ok)
    .collect()
}

pub fn playlist_create(name: &str) -> i64 {
    let conn = db().lock();
    let _ = conn.execute(
        "INSERT INTO playlists(name, created_at) VALUES (?1, ?2)",
        params![name, crate::api::json::now()],
    );
    let id = conn.last_insert_rowid();
    bump_generation();
    id
}

pub fn playlist_rename(id: i64, name: &str) {
    let _ = db().lock().execute("UPDATE playlists SET name=?2 WHERE id=?1", params![id, name]);
    bump_generation();
}

pub fn playlist_delete(id: i64) {
    let conn = db().lock();
    let _ = conn.execute("DELETE FROM playlists WHERE id=?1 AND protected=0", [id]);
    let _ = conn.execute("DELETE FROM playlist_items WHERE playlist_id=?1", [id]);
    bump_generation();
}

pub fn playlist_items(id: i64) -> Vec<VideoItem> {
    let conn = reader();
    let mut st = conn
        .prepare("SELECT json FROM playlist_items WHERE playlist_id=?1 ORDER BY position")
        .unwrap();
    st.query_map([id], |r| r.get::<_, String>(0))
        .unwrap()
        .filter_map(Result::ok)
        .filter_map(|j| serde_json::from_str(&j).ok())
        .collect()
}

pub fn playlist_add(id: i64, v: &VideoItem) {
    let conn = db().lock();
    let pos: i64 = conn
        .query_row("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlist_id=?1", [id], |r| r.get(0))
        .unwrap_or(0);
    if let Ok(j) = serde_json::to_string(v) {
        let _ = conn.execute(
            "INSERT OR IGNORE INTO playlist_items VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, v.id, j, crate::api::json::now(), pos],
        );
    }
}

pub fn playlist_remove(id: i64, video_id: &str) {
    let _ = db().lock().execute(
        "DELETE FROM playlist_items WHERE playlist_id=?1 AND video_id=?2",
        params![id, video_id],
    );
}

pub fn playlist_contains(id: i64, video_id: &str) -> bool {
    reader()
        .query_row(
            "SELECT 1 FROM playlist_items WHERE playlist_id=?1 AND video_id=?2",
            params![id, video_id],
            |_| Ok(()),
        )
        .optional()
        .ok()
        .flatten()
        .is_some()
}

/// Moves an item up (-1) or down (+1).
pub fn playlist_move(id: i64, video_id: &str, delta: i64) {
    let items = playlist_items(id);
    let Some(idx) = items.iter().position(|v| v.id == video_id) else { return };
    let target = idx as i64 + delta;
    if target < 0 || target >= items.len() as i64 {
        return;
    }
    let mut ids: Vec<String> = items.iter().map(|v| v.id.clone()).collect();
    ids.swap(idx, target as usize);
    let conn = db().lock();
    for (i, vid) in ids.iter().enumerate() {
        let _ = conn.execute(
            "UPDATE playlist_items SET position=?3 WHERE playlist_id=?1 AND video_id=?2",
            params![id, vid, i as i64],
        );
    }
}

pub fn saved_playlists() -> Vec<crate::api::types::PlaylistItem> {
    let conn = reader();
    let mut st = conn.prepare("SELECT json FROM saved_playlists ORDER BY added_at DESC").unwrap();
    st.query_map([], |r| r.get::<_, String>(0))
        .unwrap()
        .filter_map(Result::ok)
        .filter_map(|j| serde_json::from_str(&j).ok())
        .collect()
}

pub fn save_playlist(p: &crate::api::types::PlaylistItem, save: bool) {
    let conn = db().lock();
    let _ = if save {
        conn.execute(
            "INSERT OR REPLACE INTO saved_playlists VALUES (?1, ?2, ?3)",
            params![p.id, serde_json::to_string(p).unwrap_or_default(), crate::api::json::now()],
        )
    } else {
        conn.execute("DELETE FROM saved_playlists WHERE playlist_id=?1", [&p.id])
    };
}

pub fn is_playlist_saved(id: &str) -> bool {
    reader()
        .query_row("SELECT 1 FROM saved_playlists WHERE playlist_id=?1", [id], |_| Ok(()))
        .optional()
        .ok()
        .flatten()
        .is_some()
}

// ───────────────────────── per-channel speed ─────────────────────────

pub fn channel_speed(channel_id: &str) -> Option<f64> {
    if crate::incognito::active() {
        return None;
    }
    reader()
        .query_row("SELECT speed FROM channel_speed WHERE channel_id=?1", [channel_id], |r| r.get(0))
        .optional()
        .ok()
        .flatten()
}

pub fn set_channel_speed(channel_id: &str, speed: f64) {
    if crate::incognito::active() {
        return;
    }
    let _ = db().lock().execute(
        "INSERT INTO channel_speed VALUES (?1, ?2) ON CONFLICT(channel_id) DO UPDATE SET speed=excluded.speed",
        params![channel_id, speed],
    );
}

pub fn speed_reset_available(channel_id: &str) -> bool {
    channel_speed(channel_id).is_some()
}

pub fn clear_channel_speed(channel_id: &str) {
    let _ = db().lock().execute("DELETE FROM channel_speed WHERE channel_id=?1", [channel_id]);
}

// ───────────────────────── content filter ─────────────────────────

/// Returns true if the video should be hidden according to filtering settings.
pub fn is_filtered(v: &VideoItem, s: &Settings) -> bool {
    if s.hide_shorts && v.is_short {
        return true;
    }
    if s.hide_live && v.is_live {
        return true;
    }
    if s.hide_upcoming && v.is_upcoming {
        return true;
    }
    if s.hide_members_only && v.is_members_only {
        return true;
    }
    if s.hidden_videos.iter().any(|(id, _)| id == &v.id) {
        return true;
    }
    if let Some(cid) = &v.channel_id {
        if is_blocked_channel(cid, s) {
            return true;
        }
    }
    if !s.blocked_keywords.is_empty() {
        if blocked_by_words(&s.blocked_keywords, &v.title) || blocked_by_words(&s.blocked_keywords, &v.channel_name) {
            return true;
        }
    }
    false
}

/// A blocked word written between slashes is a pattern, as in the phone app.
pub fn is_pattern(word: &str) -> bool {
    word.len() > 2 && word.starts_with('/') && word.ends_with('/')
}

/// None when the pattern isn't valid.
pub fn compile_pattern(word: &str) -> Option<regex::Regex> {
    regex::RegexBuilder::new(&word[1..word.len() - 1]).case_insensitive(true).size_limit(1 << 20).build().ok()
}

pub(crate) fn blocked_by_words(words: &[String], text: &str) -> bool {
    // feeds check hundreds of cards on every redraw, so patterns are compiled once
    static PATTERNS: parking_lot::Mutex<Option<HashMap<String, Option<regex::Regex>>>> = parking_lot::Mutex::new(None);
    let lower = text.to_lowercase();
    words.iter().map(|w| w.trim()).filter(|w| !w.is_empty()).any(|word| {
        if !is_pattern(word) {
            return lower.contains(&word.to_lowercase());
        }
        let mut cache = PATTERNS.lock();
        let cache = cache.get_or_insert_with(HashMap::new);
        if !cache.contains_key(word) {
            cache.insert(word.to_owned(), compile_pattern(word));
        }
        cache[word].as_ref().is_some_and(|re| re.is_match(text))
    })
}

/// Whether "Block channel" was used on this channel: its cards leave the feed
/// and the search results, the way its videos do.
pub fn is_blocked_channel(channel_id: &str, s: &Settings) -> bool {
    s.blocked_channels.iter().any(|(id, _)| id == channel_id)
}

/// Local like state of a video: 1 liked, -1 disliked, 0 none.
pub fn rating(video_id: &str) -> i8 {
    if crate::incognito::active() {
        return 0;
    }
    kv_get(&format!("rating:{video_id}")).and_then(|s| s.parse().ok()).unwrap_or(0)
}

pub fn set_rating(video_id: &str, r: i8) {
    if crate::incognito::active() {
        return;
    }
    kv_set(&format!("rating:{video_id}"), &r.to_string());
}

#[cfg(test)]
mod settings_tests {
    #[test]
    fn hide_home_feed_is_opt_in() {
        assert!(!settings_from_value(serde_json::json!({})).hide_home_feed);
        let settings = Settings { hide_home_feed: true, ..Settings::default() };
        assert!(settings_from_value(serde_json::to_value(settings).unwrap()).hide_home_feed);
    }

    use super::*;

    #[test]
    fn blocked_words_can_be_patterns() {
        let words = |w: &str| vec![w.to_string()];
        assert!(blocked_by_words(&words("Spoiler"), "BIG spoilers inside"));
        assert!(blocked_by_words(&words("/^top \\d+/"), "Top 10 goals"));
        assert!(!blocked_by_words(&words("/^top \\d+/"), "The top 10 goals"));
        // a broken pattern blocks nothing, and a lone slash is an ordinary word
        assert!(!blocked_by_words(&words("/(/"), "anything ("));
        assert!(blocked_by_words(&words("//"), "a // b"));
    }

    #[test]
    fn ui_scale_step_snaps_to_grid_and_clamps() {
        assert_eq!(ui_scale_step(1.0, 1), 1.05);
        assert_eq!(ui_scale_step(1.0, -1), 0.95);
        assert_eq!(ui_scale_step(1.0, 0), 1.0);
        assert_eq!(ui_scale_step(1.02, 1), 1.05);
        assert_eq!(ui_scale_step(1.02, -1), 0.95);
        assert_eq!(ui_scale_step(1.5, 1), UI_SCALE_MAX);
        assert_eq!(ui_scale_step(0.5, -1), UI_SCALE_MIN);
        assert_eq!(ui_scale_step(1.0, 100), UI_SCALE_MAX);
        assert_eq!(ui_scale_step(1.0, -100), UI_SCALE_MIN);
    }

    #[test]
    fn ui_scale_defaults_to_100_percent_and_clamps_to_50_150() {
        let s = settings_from_value(serde_json::json!({}));
        assert_eq!(s.ui_scale, UI_SCALE_DEFAULT);
        let mut lo = settings_from_value(serde_json::json!({ "ui_scale": 0.1 }));
        normalize_settings(&mut lo);
        assert_eq!(lo.ui_scale, UI_SCALE_MIN);
        let mut hi = settings_from_value(serde_json::json!({ "ui_scale": 9.0 }));
        normalize_settings(&mut hi);
        assert_eq!(hi.ui_scale, UI_SCALE_MAX);
    }

    #[test]
    fn theater_settings_round_trip_and_default_to_off() {
        let old = settings_from_value(serde_json::json!({}));
        assert!(!old.theater_mode);
        assert!(!old.theater_full_height);

        let enabled = Settings { theater_mode: true, theater_full_height: true, ..old };
        let saved = serde_json::to_value(enabled).unwrap();
        let restored = settings_from_value(saved);
        assert!(restored.theater_mode);
        assert!(restored.theater_full_height);
    }

    #[test]
    fn a_blocked_channel_is_found_by_its_id() {
        let s = Settings { blocked_channels: vec![("UCa".into(), "A channel".into())], ..Settings::default() };
        assert!(is_blocked_channel("UCa", &s));
        assert!(!is_blocked_channel("UCb", &s));
        assert!(!is_blocked_channel("UCa", &Settings::default()));
    }

    #[test]
    fn miniplayer_on_leave_defaults_to_on_and_round_trips() {
        let old = settings_from_value(serde_json::json!({}));
        assert!(old.miniplayer_on_leave);

        let off = Settings { miniplayer_on_leave: false, ..old };
        let restored = settings_from_value(serde_json::to_value(off).unwrap());
        assert!(!restored.miniplayer_on_leave);
    }

    #[test]
    fn hardware_decoding_keeps_the_old_boolean_and_new_modes() {
        assert_eq!(settings_from_value(serde_json::json!({})).hwdec, "auto-copy");
        assert_eq!(settings_from_value(serde_json::json!({"hwdec": true})).hwdec, "auto-copy");
        assert_eq!(settings_from_value(serde_json::json!({"hwdec": false})).hwdec, "no");
        assert_eq!(settings_from_value(serde_json::json!({"hwdec": "auto"})).hwdec, "auto");
        assert_eq!(settings_from_value(serde_json::json!({"hwdec": "bogus"})).hwdec, "auto-copy");
        assert_eq!(hwdec_value("auto"), "auto");
        assert_eq!(hwdec_value("no"), "no");
        assert_eq!(hwdec_value("bogus"), "auto-copy");
    }

    #[test]
    fn a_bad_field_keeps_the_others() {
        let raw = serde_json::json!({
            "hide_shorts": true,
            "blocked_keywords": ["spoiler"],
            "sb_actions": { "sponsor": "ask" },
            // wrong type, e.g. from another version
            "default_quality": "high",
            "not_a_setting": 1
        });
        let s = settings_from_value(raw);
        assert!(s.hide_shorts);
        assert_eq!(s.blocked_keywords, vec!["spoiler".to_string()]);
        assert_eq!(s.sb_actions.get("sponsor").map(String::as_str), Some("ask"));
        assert_eq!(s.default_quality, Settings::default().default_quality);
    }

    #[test]
    fn video_wheel_volume_is_opt_in() {
        let old = settings_from_value(serde_json::json!({}));
        assert!(!old.video_wheel_volume);
        let enabled = Settings { video_wheel_volume: true, ..old };
        assert!(settings_from_value(serde_json::to_value(enabled).unwrap()).video_wheel_volume);
    }

    #[test]
    fn damaged_database_is_rebuilt() {
        let dir = std::env::temp_dir().join(format!("st-rebuild-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("bbm-tube.db");
        {
            let c = Connection::open(&path).unwrap();
            c.execute_batch(TABLES).unwrap();
            for i in 0..300 {
                c.execute("INSERT INTO kv VALUES (?1, ?2)", params![format!("k{i}"), "x".repeat(200)]).unwrap();
            }
            c.execute("INSERT INTO subscriptions VALUES ('UC1', 'One', NULL, 1)", []).unwrap();
        }
        // scribble over a page in the middle of the file, as a damaged write would
        {
            use std::io::{Seek, SeekFrom, Write};
            let mut f = std::fs::OpenOptions::new().write(true).open(&path).unwrap();
            // the header of a page in the middle of the kv table
            f.seek(SeekFrom::Start(4096 * 6)).unwrap();
            f.write_all(&[0xAB; 64]).unwrap();
        }
        let c = open_checked(&path);
        let ok: String = c.query_row("PRAGMA integrity_check", [], |r| r.get(0)).unwrap();
        assert_eq!(ok, "ok");
        let n: i64 = c.query_row("SELECT COUNT(*) FROM kv", [], |r| r.get(0)).unwrap();
        assert!(n > 100, "kept {n} rows");
        let damaged = std::fs::read_dir(&dir).unwrap().filter_map(Result::ok).any(|e| e.file_name().to_string_lossy().contains("damaged"));
        assert!(damaged, "the damaged file is kept");
        drop(c);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn a_check_that_could_not_run_is_not_damage() {
        let fail = |code| Err(rusqlite::Error::SqliteFailure(rusqlite::ffi::Error::new(code), None));
        assert!(!check_says_damaged(Ok("ok".into())));
        assert!(check_says_damaged(Ok("*** in database main ***".into())));
        assert!(check_says_damaged(fail(rusqlite::ffi::SQLITE_CORRUPT)));
        assert!(check_says_damaged(fail(rusqlite::ffi::SQLITE_NOTADB)));
        assert!(!check_says_damaged(fail(rusqlite::ffi::SQLITE_BUSY)));
        assert!(!check_says_damaged(fail(rusqlite::ffi::SQLITE_LOCKED)));
    }

    /// A damaged database left with its -wal (the app was closed mid-session): the
    /// rebuilt file must not get the old journal replayed onto it.
    #[test]
    fn damaged_database_with_its_journal_is_rebuilt() {
        let dir = std::env::temp_dir().join(format!("st-rebuild-wal-{}", std::process::id()));
        let live = dir.join("live");
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&live).unwrap();
        let path = dir.join("bbm-tube.db");
        {
            let c = Connection::open(live.join("bbm-tube.db")).unwrap();
            c.execute_batch("PRAGMA journal_mode=WAL; PRAGMA wal_autocheckpoint=0;").unwrap();
            c.execute_batch(TABLES).unwrap();
            c.execute_batch("PRAGMA wal_checkpoint(TRUNCATE)").unwrap();
            for i in 0..300 {
                c.execute("INSERT INTO kv VALUES (?1, ?2)", params![format!("k{i}"), "x".repeat(200)]).unwrap();
            }
            c.execute_batch("PRAGMA wal_checkpoint(PASSIVE)").unwrap();
            for i in 0..50 {
                c.execute("INSERT INTO history(video_id, json, watched_at) VALUES (?1, '{}', ?2)", params![format!("v{i}"), i]).unwrap();
            }
            // copy the files as they are on disk while the connection still has them open
            for ext in ["", "-wal"] {
                std::fs::copy(live.join(format!("bbm-tube.db{ext}")), dir.join(format!("bbm-tube.db{ext}"))).unwrap();
            }
        }
        {
            use std::io::{Seek, SeekFrom, Write};
            let mut f = std::fs::OpenOptions::new().write(true).open(&path).unwrap();
            f.seek(SeekFrom::Start(4096 * 6)).unwrap();
            f.write_all(&[0xAB; 64]).unwrap();
        }
        assert!(dir.join("bbm-tube.db-wal").exists());
        let c = open_checked(&path);
        let ok: String = c.query_row("PRAGMA integrity_check", [], |r| r.get(0)).unwrap();
        assert_eq!(ok, "ok");
        let n: i64 = c.query_row("SELECT COUNT(*) FROM history", [], |r| r.get(0)).unwrap();
        assert_eq!(n, 50, "rows that were only in the journal are kept");
        let names: Vec<String> = std::fs::read_dir(&dir).unwrap().filter_map(Result::ok).map(|e| e.file_name().to_string_lossy().into_owned()).collect();
        assert!(names.iter().any(|n| n.contains("damaged")), "the damaged file is kept: {names:?}");
        drop(c);
        let _ = std::fs::remove_dir_all(&dir);
    }
}

#[cfg(test)]
mod watched_tests {
    use super::is_watched;

    #[test]
    fn ninety_percent_of_the_length_counts_as_watched() {
        assert!(!is_watched(0.0, 600.0));
        assert!(!is_watched(539.9, 600.0));
        assert!(is_watched(540.0, 600.0));
        assert!(is_watched(600.0, 600.0));
    }

    #[test]
    fn an_unknown_length_never_counts_as_watched() {
        assert!(!is_watched(120.0, 0.0));
        assert!(!is_watched(120.0, f64::NAN));
        assert!(!is_watched(f64::NAN, 600.0));
    }
}

#[cfg(test)]
mod progress_queue_tests {
    use super::*;

    #[test]
    fn queued_progress_writes_land_in_order() {
        let v = crate::api::types::VideoItem { id: "queued-progress".into(), ..Default::default() };
        history_add(&v);
        for i in 1..=50 {
            history_progress_queued(&v.id, i as f64, 100.0, false);
        }
        history_progress_queued(&v.id, 77.0, 100.0, true);
        // `wait` gives up after 5 s so shutdown can't hang; on a busy CI runner other
        // tests can hold the database longer than that, so give the worker more time here
        let read = || history_list("", 500).into_iter().find(|h| h.video.id == v.id).map(|h| h.progress);
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(60);
        while read() != Some(77.0) && std::time::Instant::now() < deadline {
            std::thread::sleep(std::time::Duration::from_millis(100));
        }
        assert_eq!(read(), Some(77.0));
    }
}

pub const AUTOSTART_ARG: &str = "--autostart";

/// Whether Windows started this run at sign-in ("Start with Windows").
pub fn started_by_autostart() -> bool {
    std::env::args().any(|a| a == AUTOSTART_ARG)
}

/// Adds or removes the app in Windows' per-user startup list to match the
/// "Start with Windows" setting, pointing at this exe (so a moved exe is fixed
/// on the next start). Runs `reg.exe` on a background thread.
pub fn sync_autostart() {
    #[cfg(windows)]
    {
        let on = settings_snapshot().start_with_windows;
        let exe = std::env::current_exe().ok();
        std::thread::spawn(move || {
            use std::os::windows::process::CommandExt;
            const KEY: &str = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";
            let mut cmd = std::process::Command::new("reg");
            match (on, exe) {
                (true, Some(exe)) => cmd.args(["add", KEY, "/v", "BBM-Tube", "/t", "REG_SZ", "/f", "/d"]).arg(format!("\"{}\" {}", exe.display(), AUTOSTART_ARG)),
                _ => cmd.args(["delete", KEY, "/v", "BBM-Tube", "/f"]),
            };
            let _ = cmd.creation_flags(0x0800_0000).output(); // CREATE_NO_WINDOW
        });
    }
}

#[cfg(test)]
mod detour_tests {
    use super::{Settings, proxy_of};

    #[test]
    fn the_proxy_can_wait_for_a_blocked_video() {
        let mut s = Settings { proxy: "http://127.0.0.1:8080".into(), ..Default::default() };
        assert!(proxy_of(&s, false).is_some());
        s.proxy_only_blocked = true;
        assert!(proxy_of(&s, false).is_none());
        assert!(proxy_of(&s, true).is_some());
        s.proxy = " ".into();
        assert!(proxy_of(&s, true).is_none());
    }
}

#[cfg(test)]
mod followed_tests {
    use super::*;

    #[test]
    fn a_channel_unfollowed_during_a_refresh_stays_unfollowed() {
        subscribe("UCrefresh", "Old name", None);
        assert!(is_subscribed("UCrefresh"));
        update_channel("UCrefresh", "New name", Some("pic"));
        assert!(subscriptions().iter().any(|s| s.channel_id == "UCrefresh" && s.name == "New name" && s.avatar.as_deref() == Some("pic")));
        unsubscribe("UCrefresh");
        update_channel("UCrefresh", "New name", Some("pic"));
        assert!(!is_subscribed("UCrefresh"));
        assert!(!subscriptions().iter().any(|s| s.channel_id == "UCrefresh"));
    }
}

#[cfg(test)]
mod quick_tests {
    use super::*;
    use std::time::{Duration, Instant};

    /// The window reads and changes settings while another thread holds the writing connection,
    /// as a merge of thousands of history entries does. None of that may wait for it.
    #[test]
    fn a_long_write_does_not_hold_the_window() {
        init();
        let _ = reader();
        kv_set("quick_read", "before");
        let (held, ready) = std::sync::mpsc::channel();
        let writer = std::thread::spawn(move || {
            let mut conn = db().lock();
            let tx = conn.transaction().unwrap();
            tx.execute("INSERT INTO kv(key, value) VALUES ('quick_long', '1') ON CONFLICT(key) DO UPDATE SET value='1'", []).unwrap();
            held.send(()).unwrap();
            std::thread::sleep(Duration::from_millis(1500));
            tx.commit().unwrap();
        });
        ready.recv().unwrap();
        let start = Instant::now();
        assert_eq!(kv_get("quick_read").as_deref(), Some("before"));
        let _ = (playlists(), history_list("", 5), progress_map(), profiles());
        kv_set_later("quick_later", "now".into());
        assert_eq!(kv_get("quick_later").as_deref(), Some("now"));
        history_progress_queued("quick_video", 12.0, 100.0, false);
        update_settings(|_| {});
        assert!(start.elapsed() < Duration::from_millis(700), "waited {:?}", start.elapsed());
        writer.join().unwrap();
        flush_all();
        assert!(KV_UNSAVED.lock().as_ref().is_none_or(|all| !all.contains_key("quick_later")));
        assert_eq!(kv_get("quick_later").as_deref(), Some("now"));
        assert!(!SETTINGS_UNSAVED.load(Ordering::SeqCst) || settings_file().exists());
    }

    /// A position on its way to the disk is the one that counts, or going on right after a pause
    /// would jump back to the one before it.
    #[test]
    fn a_position_counts_before_it_is_written() {
        let v = VideoItem { id: "quick_position".into(), title: "x".into(), ..Default::default() };
        history_add(&v);
        history_progress(&v.id, 10.0, 100.0);
        let _writing = db().lock();
        history_progress_queued(&v.id, 40.0, 100.0, false);
        assert_eq!(playback_position(&v.id), Some((40.0, 100.0)));
    }
}
