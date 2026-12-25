//! Notifications: the list behind the bell, and the pop-ups of Windows and the Linux desktops.
//!
//! What has been announced is remembered per channel, so nothing is announced twice, not even
//! after a restart, and following a channel never floods the list with its older videos.
use crate::api::types::{Item, VideoItem};
use crate::api::{auth, http, innertube, json, services};
use crate::i18n::{t, tf};
use crate::store::{self, Settings};
use gpui_kit::*;
use parking_lot::Mutex;
use rusqlite::{Connection, params};
use std::collections::HashSet;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicUsize, Ordering};

/// How the system knows whose notifications these are. On Linux it is the name of the desktop entry.
pub const APP_ID: &str = if cfg!(windows) { "BBMTube.Desktop" } else { "bbm-tube" };
/// The list keeps this many.
const MOST: usize = 200;
/// Only videos from the last two days are news; what came out while the app was closed longer isn't.
const NEWS: i64 = 48 * 3600;
/// A video can show up in a channel's list a little after a later one, and "2 hours ago" is rounded.
const LATE: i64 = 3 * 3600;
/// This many new videos get a pop-up each; more share one.
const ONE_BY_ONE: usize = 2;
const CHECKED_AT: &str = "notices_checked_at";
const LINK: &str = "bbm-tube://notice/";

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Video,
    Download,
    Update,
}

impl Kind {
    fn name(self) -> &'static str {
        match self {
            Kind::Video => "video",
            Kind::Download => "download",
            Kind::Update => "update",
        }
    }

    fn wanted(self, s: &Settings) -> bool {
        s.notify
            && match self {
                Kind::Video => s.notify_videos,
                Kind::Download => s.notify_downloads,
                Kind::Update => s.notify_updates,
            }
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct Notice {
    /// `v:<video>`, `d:<video>:<format>` or `u:<tag>`: one entry each
    pub key: String,
    pub kind: Kind,
    /// the video's title, or the version
    pub title: String,
    /// the channel's name, or for the other kinds what happened ("done", "failed", "available", "ready")
    pub text: String,
    pub image: String,
    /// the video to open, or the version's tag
    pub target: String,
    pub at: i64,
    pub read: bool,
}

/// The list as the bell and its panel show it, newest first.
#[derive(Default)]
pub struct Notices {
    pub list: Vec<Notice>,
    pub unread: usize,
}
impl Global for Notices {}

static PENDING: Mutex<Vec<Notice>> = Mutex::new(Vec::new());
static SIGNAL: OnceLock<futures::channel::mpsc::UnboundedSender<()>> = OnceLock::new();

// ───────────────────────── the list ─────────────────────────

fn load(conn: &Connection) -> Vec<Notice> {
    let Ok(mut st) = conn.prepare("SELECT key, kind, title, text, image, target, at, read FROM notices ORDER BY at DESC, rowid DESC") else { return vec![] };
    let Ok(rows) = st.query_map([], |r| {
        let kind = match r.get::<_, String>(1)?.as_str() {
            "download" => Kind::Download,
            "update" => Kind::Update,
            _ => Kind::Video,
        };
        Ok(Notice { key: r.get(0)?, kind, title: r.get(2)?, text: r.get(3)?, image: r.get(4)?, target: r.get(5)?, at: r.get(6)?, read: r.get(7)? })
    }) else {
        return vec![];
    };
    rows.filter_map(Result::ok).collect()
}

/// Puts a notice in the list, unless the same is there already. True when it is news.
fn add(conn: &Connection, n: &Notice) -> bool {
    let changed = conn
        .execute(
            "INSERT INTO notices(key, kind, title, text, image, target, at, read) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, 0)
             ON CONFLICT(key) DO UPDATE SET title=excluded.title, text=excluded.text, image=excluded.image, at=excluded.at, read=0
             WHERE kind<>'video' AND (kind='download' OR text<>excluded.text)",
            params![n.key, n.kind.name(), n.title, n.text, n.image, n.target, n.at],
        )
        .unwrap_or(0);
    if changed > 0 {
        let _ = conn.execute("DELETE FROM notices WHERE key NOT IN (SELECT key FROM notices ORDER BY at DESC, rowid DESC LIMIT ?1)", [MOST as i64]);
    }
    changed > 0
}

fn reload(cx: &mut App) {
    let list = load(&store::db().lock());
    let unread = list.iter().filter(|n| !n.read).count();
    cx.set_global(Notices { list, unread });
}

pub fn mark_read(key: &str, cx: &mut App) {
    if !cx.try_global::<Notices>().is_some_and(|n| n.list.iter().any(|n| n.key == key && !n.read)) {
        return;
    }
    let _ = store::db().lock().execute("UPDATE notices SET read=1 WHERE key=?1", [key]);
    reload(cx);
}

/// A video that was opened from anywhere is no longer news.
pub fn mark_opened(video: &str, cx: &mut App) {
    mark_read(&format!("v:{video}"), cx);
}

pub fn mark_all_read(cx: &mut App) {
    let _ = store::db().lock().execute("UPDATE notices SET read=1 WHERE read=0", []);
    reload(cx);
}

pub fn remove(key: &str, cx: &mut App) {
    let _ = store::db().lock().execute("DELETE FROM notices WHERE key=?1", [key]);
    reload(cx);
}

/// Empties the list, or one kind of it.
pub fn clear(kind: Option<Kind>, cx: &mut App) {
    let _ = match kind {
        Some(k) => store::db().lock().execute("DELETE FROM notices WHERE kind=?1", [k.name()]),
        None => store::db().lock().execute("DELETE FROM notices", []),
    };
    reload(cx);
}

// ───────────────────────── new videos ─────────────────────────

/// Which videos of a channel's list are news, given what was seen of it before.
fn pick_new<'a>(list: &'a [VideoItem], seen: &HashSet<String>, now: i64, s: &Settings) -> Vec<&'a VideoItem> {
    let at = |v: &VideoItem| v.published_ts.or(v.is_live.then_some(now));
    // further down than something already seen: an older video that wasn't listed before
    let newest_seen = list.iter().filter(|v| seen.contains(&v.id)).filter_map(at).filter(|at| *at <= now).max().unwrap_or(0);
    list.iter()
        .filter(|v| !v.id.is_empty() && !seen.contains(&v.id) && !v.is_upcoming && !v.is_members_only)
        .filter(|v| at(v).is_some_and(|at| at > now - NEWS && at >= newest_seen - LATE))
        .filter(|v| !(v.is_short && !s.feed_include_shorts) && !(v.is_live && !s.feed_include_live) && !store::is_filtered(v, s))
        .collect()
}

/// Remembers what a channel has, and returns what is new since last time (nothing the first time).
fn note(conn: &mut Connection, channel: &str, list: &[VideoItem], now: i64, s: &Settings) -> rusqlite::Result<Vec<Notice>> {
    let tx = conn.transaction()?;
    let known = tx.query_row("SELECT COUNT(*) FROM notice_seen WHERE channel_id=?1 AND video_id=''", [channel], |r| r.get::<_, i64>(0))? > 0;
    let mut news = Vec::new();
    {
        let mut find = tx.prepare_cached("SELECT 1 FROM notice_seen WHERE video_id=?1 LIMIT 1")?;
        let mut seen = HashSet::new();
        for v in list {
            if find.exists([&v.id])? {
                seen.insert(v.id.clone());
            }
        }
        if known && Kind::Video.wanted(s) {
            for v in pick_new(list, &seen, now, s) {
                let n = Notice {
                    key: format!("v:{}", v.id),
                    kind: Kind::Video,
                    title: v.title.clone(),
                    text: v.channel_name.clone(),
                    image: v.thumbnail.clone(),
                    target: v.id.clone(),
                    at: v.published_ts.unwrap_or(now).min(now),
                    read: false,
                };
                if add(&tx, &n) {
                    news.push(n);
                }
            }
        }
        let mut put = tx.prepare_cached("INSERT OR IGNORE INTO notice_seen(channel_id, video_id, at) VALUES (?1, ?2, ?3)")?;
        if !known {
            put.execute(params![channel, "", now])?;
        }
        // a premiere counts once it can be watched
        for v in list.iter().filter(|v| !v.is_upcoming && !seen.contains(&v.id)) {
            put.execute(params![channel, v.id, now])?;
        }
    }
    tx.commit()?;
    Ok(news)
}

/// Takes in a channel's newest videos, from any thread. [`flush`] announces what was new.
pub fn note_channel(channel: &str, list: &[VideoItem]) {
    // a private window leaves no traces; what is new is still new afterwards
    if list.is_empty() || crate::incognito::active() {
        return;
    }
    let s = store::settings_snapshot();
    if let Ok(news) = note(&mut store::db().lock(), channel, list, json::now(), &s) {
        PENDING.lock().extend(news);
    }
}

/// Announces everything that was found since the last call, together.
pub fn flush() {
    if !PENDING.lock().is_empty() {
        if let Some(tx) = SIGNAL.get() {
            let _ = tx.unbounded_send(());
        }
    }
}

pub fn checked_now() {
    store::kv_set(CHECKED_AT, &json::now().to_string());
}

/// Looks at every followed channel's short public list. False when nothing could be reached.
fn check_videos() -> bool {
    let subs = store::subscriptions();
    let (next, good, bad) = (AtomicUsize::new(0), AtomicUsize::new(0), AtomicUsize::new(0));
    std::thread::scope(|scope| {
        for _ in 0..4.min(subs.len()) {
            scope.spawn(|| {
                while let Some(sub) = subs.get(next.fetch_add(1, Ordering::SeqCst)) {
                    // no connection: the rest would only fail as well
                    if good.load(Ordering::SeqCst) == 0 && bad.load(Ordering::SeqCst) >= 4 {
                        return;
                    }
                    let list = services::channel_rss(&sub.channel_id).map(|r| r.1).ok().filter(|l| !l.is_empty()).or_else(|| {
                        let page = innertube::channel(&sub.channel_id, Some(crate::feed::VIDEOS_TAB)).ok()?;
                        Some(page.page.items.into_iter().filter_map(|i| if let Item::Video(v) = i { Some(v) } else { None }).collect())
                    });
                    let Some(mut list) = list else {
                        bad.fetch_add(1, Ordering::SeqCst);
                        continue;
                    };
                    good.fetch_add(1, Ordering::SeqCst);
                    for v in &mut list {
                        if v.channel_name.is_empty() {
                            v.channel_name = sub.name.clone();
                        }
                        v.channel_id.get_or_insert(sub.channel_id.clone());
                    }
                    note_channel(&sub.channel_id, &list);
                    std::thread::sleep(std::time::Duration::from_millis(120));
                }
            });
        }
    });
    let mut reached = good.load(Ordering::SeqCst) > 0;
    if auth::signed_in() {
        // the account's own list, in one request
        if let Ok((list, _)) = auth::subscriptions_videos(1) {
            note_channel("account", &list);
            reached = true;
        }
    }
    flush();
    reached
}

// ───────────────────────── downloads and updates ─────────────────────────

/// Downloads that just ended: (video, format, whether it worked).
pub fn downloads_ended(ended: Vec<(VideoItem, String, bool)>, cx: &mut App) {
    let s = store::settings_snapshot();
    if ended.is_empty() || !Kind::Download.wanted(&s) {
        return;
    }
    let now = json::now();
    let notices: Vec<Notice> = ended
        .iter()
        .map(|(v, format, ok)| Notice {
            key: format!("d:{}:{format}", v.id),
            kind: Kind::Download,
            title: if v.title.is_empty() { v.id.clone() } else { v.title.clone() },
            text: if *ok { "done" } else { "failed" }.into(),
            image: v.thumbnail.clone(),
            target: v.id.clone(),
            at: now,
            read: false,
        })
        .collect();
    let private = crate::incognito::active();
    if !private {
        let conn = store::db().lock();
        for n in &notices {
            add(&conn, n);
        }
        drop(conn);
        reload(cx);
    }
    let done = notices.iter().filter(|n| n.text == "done").count();
    let (title, body) = match &notices[..] {
        [n] => (if done == 1 { t("Download finished").to_string() } else { t("Download failed").to_string() }, n.title.clone()),
        _ if done == notices.len() => (tf!("{0} downloads finished", done), titles(&notices)),
        _ => (tf!("{0} downloads finished, {1} failed", done, notices.len() - done), titles(&notices)),
    };
    if cx.active_window().is_some() {
        let open: std::sync::Arc<dyn Fn(&mut Window, &mut App)> = std::sync::Arc::new(|window, cx| crate::ui::app::navigate(crate::ui::app::Route::Downloads, window, cx));
        crate::ui::toast_with_action(cx, format!("{title} · {body}"), Some((t("Show").into(), open)));
        return;
    }
    let link = if let ([n], false) = (&notices[..], private) { link(&n.key) } else { format!("{LINK}downloads") };
    pop_up(&title, &body, link, cx);
}

/// A new version is there (`ready` once it is downloaded and checked). Said once each.
pub fn update(tag: &str, ready: bool, cx: &mut App) {
    let s = store::settings_snapshot();
    if !Kind::Update.wanted(&s) {
        return;
    }
    let n = Notice {
        key: format!("u:{tag}"),
        kind: Kind::Update,
        title: format!("BBM-Tube {}", tag.trim_start_matches(['v', 'V'])),
        text: if ready { "ready" } else { "available" }.into(),
        image: String::new(),
        target: tag.to_string(),
        at: json::now(),
        read: false,
    };
    // said before, also when it was taken out of the list since
    if store::kv_get("notice_update").is_some_and(|said| said_already(&said, tag, ready)) {
        return;
    }
    store::kv_set("notice_update", &format!("{} {tag}", n.text));
    add(&store::db().lock(), &n);
    reload(cx);
    if cx.active_window().is_none() {
        pop_up(&n.title, update_line(&n.text), link(&n.key), cx);
    }
}

/// `said` is what was announced last: "available v1" or "ready v1".
fn said_already(said: &str, tag: &str, ready: bool) -> bool {
    said.split_once(' ').is_some_and(|(state, of)| of == tag && (!ready || state == "ready"))
}

pub fn update_line(state: &str) -> &'static str {
    if state == "ready" { t("Downloaded and checked. Restart when it suits you.") } else { t("A new version is available") }
}

// ───────────────────────── pop-ups ─────────────────────────

fn link(key: &str) -> String {
    format!("{LINK}{}", http::urlencode(key))
}

/// The notice a clicked notification stands for; empty for the whole list.
pub fn key_from_link(arg: &str) -> Option<String> {
    let rest = arg.trim().trim_matches('"').strip_prefix(LINK)?;
    Some(http::urldecode(rest.trim_end_matches('/')))
}

fn titles(list: &[Notice]) -> String {
    list.iter().take(3).map(|n| n.title.as_str()).collect::<Vec<_>>().join("\n")
}

fn is_quiet(hour: u32, from: u32, to: u32) -> bool {
    if from <= to { (from..to).contains(&hour) } else { hour >= from || hour < to }
}

/// Whether pop-ups wait for now. The list behind the bell gets everything all the same.
pub(crate) fn held_back(s: &Settings, cx: &App) -> bool {
    use chrono::Timelike;
    if s.notify_quiet && is_quiet(chrono::Local::now().hour(), s.notify_quiet_from, s.notify_quiet_to) {
        return true;
    }
    s.notify_fullscreen_hold
        && cx.try_global::<crate::ui::app::UiState>().is_some_and(|u| u.fullscreen)
        && !crate::player::controller::player(cx).read(cx).paused
}

fn pop_up(title: &str, body: &str, link: String, cx: &mut App) {
    let s = store::settings_snapshot();
    if s.notify && !held_back(&s, cx) {
        show(title, body, link, s.notify_sound, cx);
    }
}

fn show(title: &str, body: &str, link: String, sound: bool, cx: &mut App) {
    // the Linux desktops read the text as markup
    let body = if cfg!(target_os = "linux") { body.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;") } else { body.to_string() };
    let shown = SystemNotification {
        tag: link.clone().into(),
        title: title.to_string().into(),
        body: body.into(),
        actions: vec![],
    };
    cx.show_system_notification_with(shown, SystemNotificationExtras { sound, link: Some(link.into()) });
}

/// The "Send a test" button: shown whatever the hour.
pub fn test(cx: &mut App) {
    let sound = store::settings_snapshot().notify_sound;
    show(t("Notifications work"), t("This is how BBM-Tube tells you about new videos, downloads and updates."), LINK.to_string(), sound, cx);
}

fn announce(news: Vec<Notice>, cx: &mut App) {
    reload(cx);
    // the bell is in view: a number on it is enough
    if news.is_empty() || cx.active_window().is_some() {
        return;
    }
    if news.len() <= ONE_BY_ONE {
        for n in &news {
            pop_up(&n.text, &n.title, link(&n.key), cx);
        }
        return;
    }
    let mut from: Vec<&str> = Vec::new();
    for n in &news {
        if !n.text.is_empty() && !from.contains(&n.text.as_str()) {
            from.push(&n.text);
        }
    }
    let more = from.len().saturating_sub(3);
    let mut body = from[..from.len().min(3)].join(", ");
    if more > 0 {
        body = tf!("{0} and {1} more", body, more);
    }
    pop_up(&tf!("{0} new videos", news.len()), &body, LINK.to_string(), cx);
}

pub fn init(cx: &mut App) {
    cx.set_app_identity(APP_ID, "BBM-Tube");
    crate::feed::load_newest();
    {
        let conn = store::db().lock();
        let _ = conn.execute("DELETE FROM notice_seen WHERE video_id<>'' AND at<?1", [json::now() - 60 * 86400]);
        // the version that runs now is no news
        for n in load(&conn).iter().filter(|n| n.kind == Kind::Update && !crate::updater::is_newer(&n.target, crate::updater::current_version())) {
            let _ = conn.execute("DELETE FROM notices WHERE key=?1", [&n.key]);
        }
    }
    reload(cx);
    // Linux reports a click here; on Windows the link is opened, see main.rs
    cx.on_system_notification_response(|response, cx| {
        let Some(key) = key_from_link(&response.tag) else { return };
        let pip = crate::ui::pip::handle(cx);
        let Some(main) = cx.windows().into_iter().find(|w| Some(*w) != pip) else { return };
        let _ = main.update(cx, |_, window, cx| {
            crate::ui::app::restore_window(window);
            window.activate_window();
            crate::ui::app::open_notice(&key, window, cx);
        });
    });
    let (tx, mut rx) = futures::channel::mpsc::unbounded();
    let _ = SIGNAL.set(tx);
    cx.spawn(async move |cx| {
        use futures::StreamExt;
        while rx.next().await.is_some() {
            cx.update(|cx| {
                let news = std::mem::take(&mut *PENDING.lock());
                announce(news, cx);
            });
        }
    })
    .detach();
    cx.spawn(async move |cx| {
        // the first page comes first
        cx.background_executor().timer(std::time::Duration::from_secs(25)).await;
        let mut updates_at = json::now();
        let mut wait_until = 0;
        loop {
            let s = store::settings_snapshot();
            let now = json::now();
            let last = store::kv_get(CHECKED_AT).and_then(|v| v.parse::<i64>().ok()).unwrap_or(0);
            // a clock that was set back doesn't stop the checks
            let due = now - last >= s.notify_every as i64 * 60 || last > now;
            if Kind::Video.wanted(&s) && due && now >= wait_until && !crate::incognito::active() {
                if crate::ui::blocking(check_videos).await {
                    checked_now();
                } else {
                    wait_until = now + 5 * 60;
                }
            }
            if s.check_updates && now - updates_at >= 6 * 3600 {
                updates_at = now;
                cx.update(crate::updater::check_quietly);
            }
            cx.background_executor().timer(std::time::Duration::from_secs(60)).await;
        }
    })
    .detach();
}

#[cfg(test)]
mod tests {
    use super::*;
    // not the one of the interface library
    use core::prelude::v1::test;

    const NOW: i64 = 1_800_000_000;

    fn db() -> Connection {
        let conn = Connection::open_in_memory().unwrap();
        conn.execute_batch(store::TABLES).unwrap();
        conn
    }

    fn video(id: &str, hours_ago: i64) -> VideoItem {
        VideoItem { id: id.into(), title: format!("Video {id}"), channel_name: "Channel".into(), channel_id: Some("c".into()), published_ts: Some(NOW - hours_ago * 3600), ..Default::default() }
    }

    fn keys(n: &[Notice]) -> Vec<&str> {
        n.iter().map(|n| n.key.as_str()).collect()
    }

    #[test]
    fn the_first_look_at_a_channel_says_nothing() {
        let (mut c, s) = (db(), Settings::default());
        let list = [video("a", 1), video("b", 5)];
        assert!(note(&mut c, "c", &list, NOW, &s).unwrap().is_empty());
        assert!(load(&c).is_empty());
        // the same again, as after a restart
        assert!(note(&mut c, "c", &list, NOW, &s).unwrap().is_empty());
        let list = [video("n", 0), video("a", 1), video("b", 5)];
        assert_eq!(keys(&note(&mut c, "c", &list, NOW, &s).unwrap()), ["v:n"]);
        assert!(note(&mut c, "c", &list, NOW, &s).unwrap().is_empty());
        assert_eq!(load(&c).len(), 1);
    }

    #[test]
    fn a_removed_video_stays_away_and_two_channels_share_one() {
        let (mut c, s) = (db(), Settings::default());
        for ch in ["c", "d"] {
            note(&mut c, ch, &[video("a", 9)], NOW, &s).unwrap();
        }
        assert_eq!(note(&mut c, "c", &[video("n", 0), video("a", 9)], NOW, &s).unwrap().len(), 1);
        assert!(note(&mut c, "d", &[video("n", 0), video("a", 9)], NOW, &s).unwrap().is_empty());
        c.execute("DELETE FROM notices", []).unwrap();
        assert!(note(&mut c, "c", &[video("n", 0), video("a", 9)], NOW, &s).unwrap().is_empty());
        assert!(load(&c).is_empty());
    }

    #[test]
    fn old_hidden_and_coming_videos_are_not_news() {
        let (mut c, mut s) = (db(), Settings::default());
        s.feed_include_shorts = false;
        s.blocked_keywords = vec!["spoiler".into()];
        note(&mut c, "c", &[video("a", 30)], NOW, &s).unwrap();
        let mut short = video("short", 0);
        short.is_short = true;
        let mut soon = video("soon", 0);
        soon.is_upcoming = true;
        let mut word = video("word", 0);
        word.title = "A spoiler".into();
        // "deep" is older than what was seen already, "old" is no longer news
        let list = [short, soon.clone(), word, video("deep", 40), video("old", 60), video("a", 30)];
        assert!(note(&mut c, "c", &list, NOW, &s).unwrap().is_empty());
        // the premiere starts
        soon.is_upcoming = false;
        assert_eq!(keys(&note(&mut c, "c", &[soon, video("a", 30)], NOW, &s).unwrap()), ["v:soon"]);
    }

    #[test]
    fn switched_off_it_still_keeps_up() {
        let (mut c, mut s) = (db(), Settings::default());
        note(&mut c, "c", &[video("a", 9)], NOW, &s).unwrap();
        s.notify_videos = false;
        assert!(note(&mut c, "c", &[video("n", 0), video("a", 9)], NOW, &s).unwrap().is_empty());
        s.notify_videos = true;
        assert!(note(&mut c, "c", &[video("n", 0), video("a", 9)], NOW, &s).unwrap().is_empty());
    }

    #[test]
    fn the_list_is_capped_and_states_replace_each_other() {
        let c = db();
        let n = |key: String, kind, text: &str, at| Notice { key, kind, title: "x".into(), text: text.into(), image: String::new(), target: "x".into(), at, read: false };
        for i in 0..MOST as i64 + 20 {
            assert!(add(&c, &n(format!("v:{i}"), Kind::Video, "", NOW + i)));
        }
        let list = load(&c);
        assert_eq!(list.len(), MOST);
        assert_eq!((list[0].key.as_str(), list[MOST - 1].key.as_str()), ("v:219", "v:20"));
        assert!(add(&c, &n("u:v9".into(), Kind::Update, "available", NOW + 900)));
        assert!(!add(&c, &n("u:v9".into(), Kind::Update, "available", NOW + 901)));
        c.execute("UPDATE notices SET read=1", []).unwrap();
        assert!(add(&c, &n("u:v9".into(), Kind::Update, "ready", NOW + 902)));
        let first = &load(&c)[0];
        assert_eq!((first.text.as_str(), first.read), ("ready", false));
    }

    #[test]
    fn an_update_is_said_once_and_again_when_it_is_ready() {
        assert!(!said_already("", "v2", false));
        assert!(said_already("available v2", "v2", false) && !said_already("available v2", "v2", true));
        assert!(said_already("ready v2", "v2", true) && said_already("ready v2", "v2", false));
        assert!(!said_already("ready v2", "v3", false));
    }

    #[test]
    fn quiet_hours_go_past_midnight() {
        assert!(is_quiet(23, 22, 8) && is_quiet(3, 22, 8) && !is_quiet(8, 22, 8) && !is_quiet(21, 22, 8));
        assert!(is_quiet(13, 12, 14) && !is_quiet(14, 12, 14));
        assert!(!is_quiet(5, 5, 5));
    }

    #[test]
    fn a_clicked_notification_finds_its_notice() {
        let l = link("d:abc_-1:mp4 720");
        assert_eq!(key_from_link(&l).as_deref(), Some("d:abc_-1:mp4 720"));
        assert_eq!(key_from_link(LINK).as_deref(), Some(""));
        assert_eq!(key_from_link("bbm-tube://open?url=x"), None);
        assert!(crate::ui::app::route_from_link(&l).is_none());
    }
}
