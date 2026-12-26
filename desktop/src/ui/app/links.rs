//! YouTube links from anywhere: typed, pasted, dropped on the window or handed over by the
//! system; and links to share, with the time that is playing.
use super::*;

const HOSTS: [&str; 7] = ["youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be", "youtube-nocookie.com", "www.youtube-nocookie.com"];

/// `text` as a YouTube link, when it is one and nothing else.
pub fn youtube_link(text: &str) -> Option<String> {
    let link = crate::links::normalize(text.trim());
    if link.is_empty() || link.len() > 2048 || link.contains(char::is_whitespace) {
        return None;
    }
    let link = if link.contains("://") { link } else { format!("https://{link}") };
    let url = url::Url::parse(&link).ok()?;
    if !matches!(url.scheme(), "http" | "https") || !HOSTS.contains(&url.host_str()?) {
        return None;
    }
    (url.path().len() > 1 || url.query().is_some()).then_some(link)
}

/// The link in what was dropped: a web address, or a shortcut file that holds one.
fn dropped_link(paths: &[std::path::PathBuf]) -> Option<String> {
    paths.iter().find_map(|path| {
        youtube_link(&path.to_string_lossy()).or_else(|| {
            let shortcut = path.extension().is_some_and(|e| e.eq_ignore_ascii_case("url") || e.eq_ignore_ascii_case("desktop") || e.eq_ignore_ascii_case("webloc"));
            if !shortcut || path.metadata().ok()?.len() > 64 * 1024 {
                return None;
            }
            shortcut_link(&String::from_utf8_lossy(&std::fs::read(path).ok()?))
        })
    })
}

fn shortcut_link(file: &str) -> Option<String> {
    file.lines().find_map(|line| {
        let line = line.trim();
        youtube_link(line.strip_prefix("URL=").or_else(|| line.strip_prefix("<string>").and_then(|l| l.strip_suffix("</string>")))?)
    })
}

/// The short link to a video, at `at` seconds if that is not its start.
pub fn share_link(id: &str, at: Option<f64>) -> String {
    match at.map(|t| t.max(0.) as u64) {
        Some(t) if t > 0 => format!("https://youtu.be/{id}?t={t}"),
        _ => format!("https://youtu.be/{id}"),
    }
}

/// Where `id` is playing right now; nothing for a live stream, which has no fixed times.
fn playing_at(id: &str, cx: &App) -> Option<f64> {
    let p = player(cx).read(cx);
    let v = p.video.as_ref().filter(|v| v.id == id)?;
    (!p.is_live() && !v.is_live && p.time >= 1.).then_some(p.time)
}

/// Copies the link to what `player` shows at this moment, for the button on its bar.
pub fn copy_from(player: &Entity<crate::player::controller::Player>, cx: &mut App) {
    let p = player.read(cx);
    if let (Some(id), at) = (p.video.as_ref().map(|v| v.id.clone()), p.time) {
        copy_at(&id, at, cx);
    }
}

fn copy_at(id: &str, at: f64, cx: &mut App) {
    cx.write_to_clipboard(ClipboardItem::new_string(share_link(id, Some(at))));
    toast(cx, tf!("Link at {0} copied", crate::api::json::format_duration(at as u64)));
}

/// "Copy link" and, for a video that is under way, "Copy link at 1:14".
pub fn open_share_menu(id: &str, pos: Point<Pixels>, window: &mut Window, cx: &mut App) {
    let plain = id.to_string();
    let mut items = vec![MenuItem::new("link", t("Copy link"), move |_, cx| copy_to_clipboard(share_link(&plain, None), cx))];
    if let Some(at) = playing_at(id, cx) {
        let id = id.to_string();
        items.push(MenuItem::new("clock", tf!("Copy link at {0}", crate::api::json::format_duration(at as u64)), move |_, cx| copy_at(&id, at, cx)));
    }
    open_menu(pos, items, window, cx);
}

/// Ctrl+Shift+C: the link to what is playing, at this moment.
pub(super) fn copy_current(cx: &mut App) {
    let Some(id) = player(cx).read(cx).video.as_ref().map(|v| v.id.clone()) else { return };
    match playing_at(&id, cx) {
        Some(at) => copy_at(&id, at, cx),
        None => copy_to_clipboard(share_link(&id, None), cx),
    }
}

/// Opens a YouTube link in this window; false when it is none.
pub fn open_link(text: &str, window: &mut Window, cx: &mut App) -> bool {
    let Some(link) = youtube_link(text) else { return false };
    if let Some(route) = route_from_link(&link) {
        navigate(route, window, cx);
        return true;
    }
    // @name, /c/name and /user/name: YouTube says which channel that is
    let handle = window.window_handle();
    cx.spawn(async move |cx| {
        let found = blocking(move || innertube::resolve_url(&link)).await;
        let _ = handle.update(cx, |_, window, cx| match found {
            Ok(innertube::ResolvedUrl::Channel(id)) => navigate(Route::Channel(id), window, cx),
            Ok(innertube::ResolvedUrl::Playlist(id)) => navigate(Route::Playlist(id), window, cx),
            Ok(innertube::ResolvedUrl::Video(id)) => navigate(Route::Watch { id, playlist: None, start: None }, window, cx),
            Err(e) => toast(cx, tf!("Could not open link: {0}", crate::ui::friendly_error(&e.to_string()))),
        });
    })
    .detach();
    true
}

/// Opens the link on the clipboard, if there is one.
pub fn paste_link(window: &mut Window, cx: &mut App) {
    let text = cx.read_from_clipboard().and_then(|c| c.text()).unwrap_or_default();
    if !open_link(&text, window, cx) && !text.trim().is_empty() {
        toast(cx, t("There is no YouTube link on the clipboard"));
    }
}

/// Lies over the whole window, the player included, while something from another program is
/// dragged across it.
pub(super) fn drop_layer(shell: &Entity<Shell>, cx: &App) -> AnyElement {
    let p = pal(cx);
    let (done, left) = (shell.clone(), shell.clone());
    div()
        .id("drop-layer")
        .absolute()
        .inset_0()
        .occlude()
        .flex()
        .items_center()
        .justify_center()
        .bg(black().opacity(0.45))
        .on_file_drop_exit(move |_, _, cx| left.update(cx, |s, cx| s.end_drop(cx)))
        .on_drop(move |paths: &ExternalPaths, window, cx| {
            done.update(cx, |s, cx| s.end_drop(cx));
            let link = dropped_link(paths.paths());
            window.defer(cx, move |window, cx| {
                if !link.is_some_and(|l| open_link(&l, window, cx)) {
                    toast(cx, t("Only YouTube links can be dropped here"));
                }
            });
        })
        .child(
            p.panel(div().flex().flex_col().items_center().gap_3().px_10().py_8().rounded(px(liquid::PANE_RADIUS)))
                .child(liquid::tile("link", 3.5, cx))
                .child(div().text_lg().font_weight(FontWeight::BOLD).text_color(p.text).child(t("Drop a YouTube link to open it"))),
        )
        .into_any_element()
}

#[cfg(test)]
mod tests {
    use super::*;
    // GPUI has a `test` attribute too
    use std::prelude::v1::test;

    fn route(link: &str) -> Option<Route> {
        route_from_link(&youtube_link(link)?)
    }

    fn start(link: &str) -> Option<f64> {
        match route(link) {
            Some(Route::Watch { id, start, .. }) if id == "dQw4w9WgXcQ" => start,
            other => panic!("{link}: {other:?}"),
        }
    }

    #[test]
    fn times_of_every_form_are_understood() {
        for (form, seconds) in [("74", 74.), ("74s", 74.), ("1m14s", 74.), ("1m14", 74.), ("1h2m3s", 3723.), ("1h", 3600.)] {
            for link in ["https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=", "https://youtu.be/dQw4w9WgXcQ?t=", "https://youtu.be/dQw4w9WgXcQ?si=abc&start=", "https://www.youtube.com/embed/dQw4w9WgXcQ?start=", "https://www.youtube.com/watch?v=dQw4w9WgXcQ#t="] {
                assert_eq!(start(&format!("{link}{form}")), Some(seconds), "{link}{form}");
            }
        }
        for wrong in ["", "0", "abc", "inf", "nan", "-5", "s", "5x"] {
            assert_eq!(start(&format!("https://youtu.be/dQw4w9WgXcQ?t={wrong}")), None, "{wrong}");
        }
    }

    #[test]
    fn links_of_every_form_open_their_page() {
        for link in [
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "  https://m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ \n",
            "youtu.be/dQw4w9WgXcQ",
            "www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://youtube.com/live/dQw4w9WgXcQ?feature=share",
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "bbm-tube://open?url=https%3A%2F%2Fyoutu.be%2FdQw4w9WgXcQ",
        ] {
            assert_eq!(start(link), None, "{link}");
        }
        assert_eq!(route("https://www.youtube.com/playlist?list=PL123"), Some(Route::Playlist("PL123".into())));
        assert_eq!(route("https://www.youtube.com/embed/videoseries?list=PL123"), Some(Route::Playlist("PL123".into())));
        assert_eq!(route("https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw/videos"), Some(Route::Channel("UCuAXFkgsw1L7xaCfnd5JJOw".into())));
        // the name of a channel is looked up at YouTube
        for name in ["https://www.youtube.com/@blender", "youtube.com/@blender/videos", "https://www.youtube.com/c/blender"] {
            assert!(youtube_link(name).is_some() && route(name).is_none(), "{name}");
        }
    }

    #[test]
    fn other_text_is_no_link() {
        for text in ["", "lo-fi music", "https://example.com/watch?v=dQw4w9WgXcQ", "https://youtube.com.example.org/watch?v=dQw4w9WgXcQ", "https://www.youtube.com", "file:///youtube.com/watch", "javascript:youtube.com/watch?v=dQw4w9WgXcQ", "look: https://youtu.be/dQw4w9WgXcQ", "youtube"] {
            assert_eq!(youtube_link(text), None, "{text}");
        }
    }

    #[test]
    fn shared_links_hold_whole_seconds() {
        assert_eq!(share_link("dQw4w9WgXcQ", None), "https://youtu.be/dQw4w9WgXcQ");
        assert_eq!(share_link("dQw4w9WgXcQ", Some(74.9)), "https://youtu.be/dQw4w9WgXcQ?t=74");
        assert_eq!(share_link("dQw4w9WgXcQ", Some(0.4)), "https://youtu.be/dQw4w9WgXcQ");
        assert_eq!(start(&share_link("dQw4w9WgXcQ", Some(3723.))), Some(3723.));
    }

    #[test]
    fn dropped_shortcuts_are_read() {
        assert_eq!(dropped_link(&["https://youtu.be/dQw4w9WgXcQ?t=5".into()]).as_deref(), Some("https://youtu.be/dQw4w9WgXcQ?t=5"));
        assert_eq!(shortcut_link("[InternetShortcut]\r\nURL=https://youtu.be/dQw4w9WgXcQ\r\n").as_deref(), Some("https://youtu.be/dQw4w9WgXcQ"));
        assert_eq!(shortcut_link("[InternetShortcut]\r\nURL=https://example.com/\r\n"), None);
        assert_eq!(dropped_link(&["/tmp/holiday.mp4".into()]), None);
    }
}
