//! Icon assets: the gpui-kit Lucide subset plus a few icons it lacks.
use gpui_kit::{AssetSource, SharedString};
use std::borrow::Cow;

const SVG_HEAD: &str = r#"<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">"#;

const EXTRA: &[(&str, &str)] = &[
    // solid versions of Lucide icons, as youtube.com draws them: the player's
    // play / pause feedback and a video you liked or disliked
    // youtube.com's subtitles button: an outlined box with text lines while captions are off, a filled one while on
    ("icons/cc-outline.svg", r##"<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M7 15h4M15 15h2M7 11h2M13 11h4"/>"##),
    ("icons/cc-fill.svg", r##"<mask id="cc"><rect x="2" y="4" width="20" height="16" rx="3" fill="#fff" stroke="none"/><path stroke="#000" d="M7 15h4M15 15h2M7 11h2M13 11h4"/></mask><rect x="2" y="4" width="20" height="16" rx="3" fill="currentColor" stroke="none" mask="url(#cc)"/>"##),
    ("icons/play-fill.svg", r#"<path fill="currentColor" d="M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z"/>"#),
    ("icons/stop-fill.svg", r#"<rect fill="currentColor" x="5" y="5" width="14" height="14" rx="2"/>"#),
    ("icons/pause-fill.svg", r#"<rect fill="currentColor" x="14" y="3" width="5" height="18" rx="1"/><rect fill="currentColor" x="5" y="3" width="5" height="18" rx="1"/>"#),
    ("icons/thumbs-up-fill.svg", r#"<path fill="currentColor" d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88Z"/>"#),
    ("icons/thumbs-down-fill.svg", r#"<path fill="currentColor" d="M9 18.12 10 14H4.17a2 2 0 0 1-1.92-2.56l2.33-8A2 2 0 0 1 6.5 2H20a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-2.76a2 2 0 0 0-1.79 1.11L12 22a3.13 3.13 0 0 1-3-3.88Z"/>"#),
    ("icons/qr-code.svg", r#"<rect x="3" y="3" width="6" height="6" rx="1.5"/><rect x="15" y="3" width="6" height="6" rx="1.5"/><rect x="3" y="15" width="6" height="6" rx="1.5"/><path d="M13 3v5a5 5 0 0 1-5 5H3"/><path d="M13 17v4"/><path d="M13 13h3v3"/><path d="M21 13v2"/><path d="M17 21h4v-2"/>"#),
    ("icons/x-logo.svg", r#"<path fill="currentColor" stroke="none" d="M18.901 1.153h3.68l-8.04 9.19L24 22.846h-7.406l-5.8-7.584-6.638 7.584H.474l8.6-9.83L0 1.154h7.594l5.243 6.932ZM17.61 20.644h2.039L6.486 3.24H4.298Z"/>"#),
    // the microphone with the sound around it, as in the phone app
    ("icons/mic-wave.svg", r#"<g transform="scale(.857)"><path fill="currentColor" stroke="none" d="M14 3.5a3.6 3.6 0 0 1 3.6 3.6v6.2a3.6 3.6 0 0 1-7.2 0V7.1A3.6 3.6 0 0 1 14 3.5z"/><path d="M7.6 13.4a6.4 6.4 0 0 0 12.8 0M14 19.8v3.6M11 23.9h6"/><path opacity=".85" d="M4.4 8.8V13M23.6 8.8V13"/><path stroke-width="1.7" opacity=".6" d="M1.5 10v1.8M26.5 10v1.8"/></g>"#),
    ("icons/mic.svg", r#"<path d="M12 19v3"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><rect x="9" y="2" width="6" height="13" rx="3"/>"#),
    ("icons/user-plus.svg", r#"<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><line x1="19" x2="19" y1="8" y2="14"/><line x1="22" x2="16" y1="11" y2="11"/>"#),
    ("icons/history.svg", r#"<path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l4 2"/>"#),
    ("icons/incognito.svg", r#"<path d="M14 18a2 2 0 0 0-4 0"/><path d="m19 11-2.11-6.657a2 2 0 0 0-2.752-1.148l-1.276.61A2 2 0 0 1 12 4H8.5a2 2 0 0 0-1.925 1.456L5 11"/><path d="M2 11h20"/><circle cx="17" cy="18" r="3"/><circle cx="7" cy="18" r="3"/>"#),
    ("icons/trash-2.svg", r#"<path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/><line x1="10" x2="10" y1="11" y2="17"/><line x1="14" x2="14" y1="11" y2="17"/>"#),
];

/// The stitched icons, drawn like the logo.
const WOVEN: &[(&str, &[u8])] = &[
    ("about", include_bytes!("../assets/woven/about.webp")),
    ("account", include_bytes!("../assets/woven/account.webp")),
    ("backup", include_bytes!("../assets/woven/backup.webp")),
    ("bells", include_bytes!("../assets/woven/bells.webp")),
    ("captions", include_bytes!("../assets/woven/captions.webp")),
    ("content", include_bytes!("../assets/woven/content.webp")),
    ("dearrow", include_bytes!("../assets/woven/dearrow.webp")),
    ("downloads", include_bytes!("../assets/woven/downloads.webp")),
    ("engine", include_bytes!("../assets/woven/engine.webp")),
    ("fashion", include_bytes!("../assets/woven/fashion.webp")),
    ("favorites", include_bytes!("../assets/woven/favorites.webp")),
    ("gaming", include_bytes!("../assets/woven/gaming.webp")),
    ("general", include_bytes!("../assets/woven/general.webp")),
    ("gestures", include_bytes!("../assets/woven/gestures.webp")),
    ("history", include_bytes!("../assets/woven/history.webp")),
    ("home", include_bytes!("../assets/woven/home.webp")),
    ("later", include_bytes!("../assets/woven/later.webp")),
    ("learning", include_bytes!("../assets/woven/learning.webp")),
    ("library", include_bytes!("../assets/woven/library.webp")),
    ("liked", include_bytes!("../assets/woven/liked.webp")),
    ("listen", include_bytes!("../assets/woven/listen.webp")),
    ("live", include_bytes!("../assets/woven/live.webp")),
    ("movies", include_bytes!("../assets/woven/movies.webp")),
    ("music", include_bytes!("../assets/woven/music.webp")),
    ("network", include_bytes!("../assets/woven/network.webp")),
    ("news", include_bytes!("../assets/woven/news.webp")),
    ("offline", include_bytes!("../assets/woven/offline.webp")),
    ("player", include_bytes!("../assets/woven/player.webp")),
    ("playlists", include_bytes!("../assets/woven/playlists.webp")),
    ("podcasts", include_bytes!("../assets/woven/podcasts.webp")),
    ("privacy", include_bytes!("../assets/woven/privacy.webp")),
    ("ryd", include_bytes!("../assets/woven/ryd.webp")),
    ("search", include_bytes!("../assets/woven/search.webp")),
    ("voice", include_bytes!("../assets/woven/voice.webp")),
    ("settings", include_bytes!("../assets/woven/settings.webp")),
    ("shorts", include_bytes!("../assets/woven/shorts.webp")),
    ("sponsorblock", include_bytes!("../assets/woven/sponsorblock.webp")),
    ("sports", include_bytes!("../assets/woven/sports.webp")),
    ("subscriptions", include_bytes!("../assets/woven/subscriptions.webp")),
    ("trending", include_bytes!("../assets/woven/trending.webp")),
    ("window", include_bytes!("../assets/woven/window.webp")),
];

pub struct Assets;

impl AssetSource for Assets {
    fn load(&self, path: &str) -> anyhow::Result<Option<Cow<'static, [u8]>>> {
        if path == "brand/logo.png" {
            return Ok(Some(Cow::Borrowed(include_bytes!("../assets/logo.png"))));
        }
        if let Some(name) = path.strip_prefix("woven/").and_then(|n| n.strip_suffix(".webp")) {
            return Ok(WOVEN.iter().find(|(n, _)| *n == name).map(|(_, bytes)| Cow::Borrowed(*bytes)));
        }
        if let Some((_, body)) = EXTRA.iter().find(|(p, _)| *p == path) {
            return Ok(Some(Cow::Owned(format!("{SVG_HEAD}{body}</svg>").into_bytes())));
        }
        gpui_kit::assets::AllAssets.load(path)
    }

    fn list(&self, path: &str) -> anyhow::Result<Vec<SharedString>> {
        gpui_kit::assets::AllAssets.list(path)
    }
}
