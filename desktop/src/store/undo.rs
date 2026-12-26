//! Removals that can be taken back: what was removed is handed out, and goes back in as it was.
use super::*;

type Row = Vec<rusqlite::types::Value>;

fn rows(conn: &Connection, sql: &str, args: impl rusqlite::Params) -> Vec<Row> {
    let Ok(mut st) = conn.prepare(sql) else { return Vec::new() };
    let n = st.column_count();
    st.query_map(args, |r| (0..n).map(|i| r.get(i)).collect()).map(|rows| rows.filter_map(Result::ok).collect()).unwrap_or_default()
}

fn put(conn: &Connection, table: &str, rows: &[Row]) {
    for row in rows {
        let marks = vec!["?"; row.len()].join(",");
        let _ = conn.execute(&format!("INSERT OR IGNORE INTO {table} VALUES ({marks})"), rusqlite::params_from_iter(row));
    }
}

/// Counts what came back, so that an open list knows to read itself again.
static CAME_BACK: AtomicU64 = AtomicU64::new(0);

pub fn came_back() -> u64 {
    CAME_BACK.load(Ordering::Relaxed)
}

fn back() {
    CAME_BACK.fetch_add(1, Ordering::Relaxed);
    bump_generation();
}

/// Videos taken out of a playlist, with their places in it.
pub struct FromPlaylist(Vec<Row>);

impl FromPlaylist {
    pub fn take(playlist: i64, videos: &[String]) -> Self {
        let conn = db().lock();
        let mut taken = Vec::new();
        for id in videos {
            taken.extend(rows(&conn, "SELECT * FROM playlist_items WHERE playlist_id=?1 AND video_id=?2", params![playlist, id]));
            let _ = conn.execute("DELETE FROM playlist_items WHERE playlist_id=?1 AND video_id=?2", params![playlist, id]);
        }
        drop(conn);
        bump_generation();
        Self(taken)
    }

    pub fn put_back(&self) {
        put(&db().lock(), "playlist_items", &self.0);
        back();
    }
}

/// A video taken out of this device's watch history.
pub struct FromHistory {
    id: String,
    entry: Vec<Row>,
    sync: Vec<Row>,
}

impl FromHistory {
    pub fn take(video: &str) -> Self {
        let (entry, sync) = {
            let conn = db().lock();
            (rows(&conn, "SELECT * FROM history WHERE video_id=?1", [video]), rows(&conn, "SELECT * FROM history_sync WHERE video_id=?1", [video]))
        };
        history_remove(video);
        Self { id: video.to_string(), entry, sync }
    }

    pub fn put_back(&self) {
        let conn = db().lock();
        // the note that it was removed goes, or the next sync would remove it again
        let _ = conn.execute("DELETE FROM history_sync WHERE video_id=?1", [&self.id]);
        put(&conn, "history_sync", &self.sync);
        put(&conn, "history", &self.entry);
        drop(conn);
        history_changed();
        back();
    }

    /// Where it was watched to, and how long it is.
    pub fn progress(&self) -> Option<(f64, f64)> {
        use rusqlite::types::Value::Real;
        match self.entry.first()?.get(3..5)? {
            [Real(at), Real(of)] => Some((*at, *of)),
            _ => None,
        }
    }
}

/// A channel that is no longer followed, with the profiles it was in.
pub struct Unfollowed {
    channel: Vec<Row>,
    profiles: Vec<Row>,
    feed: Vec<Row>,
    seen: Vec<Row>,
}

impl Unfollowed {
    pub fn take(channel: &str) -> Self {
        let taken = {
            let conn = db().lock();
            let of = |table: &str| rows(&conn, &format!("SELECT * FROM {table} WHERE channel_id=?1"), [channel]);
            Self { channel: of("subscriptions"), profiles: of("profile_channels"), feed: of("feed_cache"), seen: of("notice_seen") }
        };
        unsubscribe(channel);
        taken
    }

    pub fn put_back(&self) {
        let conn = db().lock();
        put(&conn, "subscriptions", &self.channel);
        put(&conn, "profile_channels", &self.profiles);
        put(&conn, "feed_cache", &self.feed);
        // or its last videos would all be news again
        put(&conn, "notice_seen", &self.seen);
        drop(conn);
        back();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn video(id: &str) -> VideoItem {
        VideoItem { id: id.into(), title: format!("title of {id}"), ..Default::default() }
    }

    #[test]
    fn a_video_goes_back_to_its_place_in_the_playlist() {
        let list = playlist_create("undo");
        for id in ["undo-a", "undo-b", "undo-c"] {
            playlist_add(list, &video(id));
        }
        let ids = || playlist_items(list).into_iter().map(|v| v.id).collect::<Vec<_>>();
        let taken = FromPlaylist::take(list, &["undo-b".into()]);
        assert_eq!(ids(), ["undo-a", "undo-c"]);
        taken.put_back();
        assert_eq!(ids(), ["undo-a", "undo-b", "undo-c"]);
        // twice changes nothing
        taken.put_back();
        assert_eq!(ids().len(), 3);
    }

    #[test]
    fn a_history_entry_comes_back_with_its_position() {
        history_add(&video("undo-h"));
        history_progress("undo-h", 30., 100.);
        let taken = FromHistory::take("undo-h");
        assert!(!in_history("undo-h"));
        assert_eq!(taken.progress(), Some((30., 100.)));
        taken.put_back();
        assert_eq!(playback_position("undo-h"), Some((30., 100.)));
        let removed: i64 = db().lock().query_row("SELECT COUNT(*) FROM history_sync WHERE video_id='undo-h' AND removed=1", [], |r| r.get(0)).unwrap();
        assert_eq!(removed, 0);
    }

    #[test]
    fn a_channel_comes_back_with_its_profiles() {
        subscribe("undo-ch", "Undo", None);
        let profile = create_profile("undo-profile", 1);
        set_profile_channel(profile, "undo-ch", true);
        let taken = Unfollowed::take("undo-ch");
        assert!(!is_subscribed("undo-ch"));
        taken.put_back();
        assert!(is_subscribed("undo-ch"));
        assert!(profiles().into_iter().any(|p| p.id == profile && p.channels == ["undo-ch"]));
    }
}
