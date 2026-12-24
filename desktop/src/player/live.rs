//! Live rewind. YouTube's live playlists reach back up to four hours, but FFmpeg
//! treats a playlist that is still growing as unseekable, so mpv alone can only go
//! back through what it has already buffered. The local proxy serves each live
//! stream through a session kept here instead: the session measures the rewind
//! window, and gives mpv a playlist that begins at the moment to play from. Going
//! further back than the buffer opens a new session at that moment.
use parking_lot::Mutex;
use std::collections::HashMap;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Instant;

/// Behind the newest second by no more than this still counts as live.
pub const EDGE_SLACK: f64 = 30.0;
/// Streams that keep less than this have rewinding turned off by the channel.
const MIN_WINDOW: f64 = 60.0;
/// FFmpeg joins a live stream this many segments before its end...
const EDGE_SEGMENTS: usize = 3;
/// ...and this many are listed, so a slow start doesn't run off the front of the list.
const LISTED_SEGMENTS: usize = 12;
const MAX_SESSIONS: usize = 16;

struct Session {
    /// how far behind the live edge to begin, or None to join it
    back: Option<f64>,
    /// seconds of video YouTube still serves
    window: f64,
    /// how far behind the live edge playback began, and when that was measured
    began: Option<(f64, Instant)>,
    /// first segment served from each rendition's playlist
    pins: HashMap<String, u64>,
}

fn sessions() -> &'static Mutex<HashMap<u64, Session>> {
    static S: OnceLock<Mutex<HashMap<u64, Session>>> = OnceLock::new();
    S.get_or_init(Default::default)
}

/// Starts a session that plays from `back` seconds behind the live edge.
pub fn open(back: Option<f64>) -> u64 {
    static NEXT: AtomicU64 = AtomicU64::new(1);
    let id = NEXT.fetch_add(1, Ordering::Relaxed);
    let mut all = sessions().lock();
    while all.len() >= MAX_SESSIONS {
        let Some(oldest) = all.keys().min().copied() else { break };
        all.remove(&oldest);
    }
    all.insert(id, Session { back, window: 0.0, began: None, pins: HashMap::new() });
    id
}

pub fn close(id: u64) {
    sessions().lock().remove(&id);
}

/// The length of the rewind window, and what to add to mpv's clock to get the
/// position inside it. None while unknown, or when the channel allows no rewind.
pub fn timeline(id: u64) -> Option<(f64, f64)> {
    let all = sessions().lock();
    let s = all.get(&id)?;
    let (behind, at) = s.began?;
    (s.window >= MIN_WINDOW).then(|| (s.window, s.window - behind - at.elapsed().as_secs_f64()))
}

struct Segment {
    seconds: f64,
    /// lines of the playlist that belong to it, URI included
    lines: std::ops::Range<usize>,
}

/// The playlist of one rendition as this session should see it: from the pinned
/// segment on. Playlists that are complete or not live pass through unchanged.
pub fn trim(id: u64, rendition: &str, text: &str) -> Option<String> {
    if text.contains("#EXT-X-ENDLIST") || text.contains("#EXT-X-STREAM-INF") {
        return None;
    }
    let lines: Vec<&str> = text.lines().map(str::trim).filter(|l| !l.is_empty()).collect();
    let mut first = 0u64;
    let mut header = Vec::new();
    let mut segments: Vec<Segment> = Vec::new();
    let (mut begin, mut seconds) = (None, None);
    for (i, line) in lines.iter().enumerate() {
        if let Some(n) = line.strip_prefix("#EXT-X-MEDIA-SEQUENCE:") {
            first = n.trim().parse().ok()?;
        } else if let Some(d) = line.strip_prefix("#EXTINF:") {
            seconds = d.split(',').next().and_then(|d| d.trim().parse::<f64>().ok());
            begin.get_or_insert(i);
        } else if !line.starts_with('#') {
            segments.push(Segment { seconds: seconds.take()?, lines: begin.take()?..i + 1 });
        } else if segments.is_empty() && begin.is_none() && !per_segment(line) {
            header.push(*line);
        } else {
            begin.get_or_insert(i);
        }
    }
    if segments.is_empty() {
        return None;
    }
    let mut all = sessions().lock();
    let session = all.get_mut(&id)?;
    session.window = segments.iter().map(|s| s.seconds).sum();
    let last = first + segments.len() as u64 - 1;
    let tail = |from: usize| segments[from..].iter().map(|s| s.seconds).sum::<f64>();
    let pin = match session.pins.get(rendition) {
        Some(pin) => *pin,
        None => {
            // sound and picture number their segments alike, so both begin at the same one
            let shared = session.pins.values().next().copied().filter(|p| (first..=last).contains(p));
            let pin = shared.unwrap_or_else(|| first + match session.back {
                Some(back) => start_index(&segments, back) as u64,
                None => segments.len().saturating_sub(LISTED_SEGMENTS) as u64,
            });
            session.pins.insert(rendition.to_owned(), pin);
            if session.began.is_none() {
                let from = match session.back {
                    Some(_) => (pin - first) as usize,
                    None => segments.len().saturating_sub(EDGE_SEGMENTS),
                };
                session.began = Some((tail(from), Instant::now()));
            }
            pin
        }
    };
    // segments YouTube has dropped since then are gone; play on from the oldest left
    let skip = (pin.clamp(first, last) - first) as usize;
    let mut out = String::with_capacity(text.len());
    let mut push = |line: &str| {
        out.push_str(line);
        out.push('\n');
    };
    header.iter().for_each(|l| push(l));
    push(&format!("#EXT-X-MEDIA-SEQUENCE:{}", first + skip as u64));
    // the initialisation segment and key in force where the list now begins
    for tag in ["#EXT-X-MAP:", "#EXT-X-KEY:"] {
        let before = &lines[..segments[skip].lines.start];
        if let Some(line) = before.iter().rev().find(|l| l.starts_with(tag)) {
            push(line);
        }
    }
    for line in &lines[segments[skip].lines.start..] {
        push(line);
    }
    Some(out)
}

/// Tags that describe the segment after them rather than the whole playlist.
fn per_segment(line: &str) -> bool {
    ["#EXT-X-MAP:", "#EXT-X-KEY:", "#EXT-X-PROGRAM-DATE-TIME:", "#EXT-X-BYTERANGE:", "#EXT-X-GAP", "#EXT-X-DATERANGE:"].iter().any(|t| line.starts_with(t))
        || line == "#EXT-X-DISCONTINUITY"
}

/// The segment playing `back` seconds before the end of the list.
fn start_index(segments: &[Segment], back: f64) -> usize {
    let mut left = back;
    for (i, s) in segments.iter().enumerate().rev() {
        left -= s.seconds;
        if left <= 0.0 {
            return i;
        }
    }
    0
}

#[cfg(test)]
mod tests {
    use super::*;

    fn playlist(first: u64, count: u64) -> String {
        let mut s = format!("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:{first}\n#EXT-X-DISCONTINUITY-SEQUENCE:2\n#EXT-X-PROGRAM-DATE-TIME:2026-12-24T10:00:00+00:00\n");
        for n in first..first + count {
            s.push_str(&format!("#EXTINF:5.0,\nhttps://a.googlevideo.com/sq/{n}/seg.ts\n"));
        }
        s
    }

    fn first_segment(text: &str) -> &str {
        text.lines().find(|l| l.starts_with("https")).unwrap()
    }

    #[test]
    fn rewinding_starts_the_list_at_that_moment_and_stays_there() {
        let id = open(Some(3600.0));
        let out = trim(id, "video", &playlist(1000, 2880)).unwrap();
        // 14400 s listed, 3600 s from the end is 720 segments
        assert!(out.contains("#EXT-X-MEDIA-SEQUENCE:3160\n"));
        assert!(first_segment(&out).contains("/sq/3160/"));
        assert!(out.contains("#EXT-X-DISCONTINUITY-SEQUENCE:2"));
        assert_eq!(out.matches("#EXTINF").count(), 720);
        // the sound begins at the same segment, and later reloads don't move the start
        assert!(first_segment(&trim(id, "audio", &playlist(1000, 2881)).unwrap()).contains("/sq/3160/"));
        let later = trim(id, "video", &playlist(1100, 2880)).unwrap();
        assert!(first_segment(&later).contains("/sq/3160/"));
        assert_eq!(later.matches("#EXTINF").count(), 820);
        let (window, offset) = timeline(id).unwrap();
        assert_eq!(window, 14400.0);
        assert!((offset - 10800.0).abs() < 1.0, "{offset}");
        close(id);
        assert!(timeline(id).is_none());
    }

    #[test]
    fn joining_live_lists_only_the_newest_segments() {
        let id = open(None);
        let out = trim(id, "video", &playlist(0, 2880)).unwrap();
        assert_eq!(out.matches("#EXTINF").count(), LISTED_SEGMENTS);
        // three segments behind the edge, as FFmpeg does by itself
        let (window, offset) = timeline(id).unwrap();
        assert!((window - offset - 15.0).abs() < 1.0);
    }

    #[test]
    fn a_pause_longer_than_the_window_goes_on_from_the_oldest_segment() {
        let id = open(Some(100.0));
        trim(id, "video", &playlist(0, 100)).unwrap();
        let out = trim(id, "video", &playlist(500, 100)).unwrap();
        assert!(first_segment(&out).contains("/sq/500/"));
    }

    #[test]
    fn asking_for_more_than_there_is_starts_at_the_oldest() {
        let id = open(Some(1e9));
        assert!(first_segment(&trim(id, "v", &playlist(7, 100)).unwrap()).contains("/sq/7/"));
    }

    #[test]
    fn the_initialisation_segment_survives() {
        let mut text = playlist(0, 100);
        text = text.replacen("#EXTINF", "#EXT-X-MAP:URI=\"https://a/init.mp4\"\n#EXTINF", 1);
        let id = open(Some(50.0));
        let out = trim(id, "v", &text).unwrap();
        assert_eq!(out.matches("#EXT-X-MAP").count(), 1);
        assert!(out.find("#EXT-X-MAP").unwrap() < out.find("#EXTINF").unwrap());
        let id = open(Some(1e9));
        assert_eq!(trim(id, "v", &text).unwrap().matches("#EXT-X-MAP").count(), 1);
    }

    #[test]
    fn finished_videos_masters_and_short_windows_are_left_alone() {
        let id = open(None);
        assert!(trim(id, "v", &format!("{}#EXT-X-ENDLIST\n", playlist(0, 5))).is_none());
        assert!(trim(id, "v", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nhttps://a/b.m3u8\n").is_none());
        trim(id, "v", &playlist(0, 6)).unwrap();
        assert!(timeline(id).is_none(), "30 s is no rewind window");
    }

    /// A broadcast of 2 s segments with a 200 s window, one new segment every 2 s.
    /// FOLDER holds s000.ts, s001.ts, ... of one long recording. Returns its playlist's
    /// address and the segments asked for so far.
    fn broadcast(folder: std::path::PathBuf) -> (String, std::sync::Arc<Mutex<Vec<u64>>>) {
        use std::io::{BufRead, BufReader, Write};
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        let asked = std::sync::Arc::new(Mutex::new(Vec::new()));
        let (log, start) = (asked.clone(), Instant::now());
        std::thread::spawn(move || {
            for mut conn in listener.incoming().flatten() {
                let mut request = String::new();
                let mut reader = BufReader::new(conn.try_clone().unwrap());
                reader.read_line(&mut request).unwrap();
                let mut line = String::new();
                while reader.read_line(&mut line).is_ok_and(|n| n > 2) {
                    line.clear();
                }
                let path = request.split_whitespace().nth(1).unwrap_or_default().to_string();
                let body = if path == "/live.m3u8" {
                    let first = start.elapsed().as_secs() / 2;
                    let mut text = format!("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:{first}\n");
                    for n in first..first + 100 {
                        text.push_str(&format!("#EXTINF:2.0,\ns{n:03}.ts\n"));
                    }
                    text.into_bytes()
                } else {
                    log.lock().push(path[2..5].parse().unwrap());
                    std::fs::read(folder.join(&path[1..])).unwrap()
                };
                let _ = write!(conn, "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len()).and_then(|_| conn.write_all(&body));
            }
        });
        (format!("{base}/live.m3u8"), asked)
    }

    /// The real video engine rewinding a live broadcast.
    #[test]
    #[ignore = "needs libmpv and BBMTUBE_TEST_SEGMENTS=<folder of 2 s segments>"]
    fn mpv_rewinds_and_returns_to_live() {
        use std::time::Duration;
        let (url, asked) = broadcast(std::env::var_os("BBMTUBE_TEST_SEGMENTS").expect("BBMTUBE_TEST_SEGMENTS").into());
        let mpv = crate::player::mpv::Mpv::new(
            &[("vo", "libmpv"), ("ao", "null"), ("config", "no"), ("cache", "yes"), ("force-seekable", "yes"), ("demuxer-readahead-secs", "40")],
            |_| {},
        )
        .expect("libmpv");
        mpv.set_render_size(64, 36);
        let latest = Mutex::new(0);
        // opens like the player does, and gives the position in the window and what was fetched first
        let play = |back: Option<f64>| {
            asked.lock().clear();
            let id = open(back);
            *latest.lock() = id;
            let src = crate::player::proxy::live_hls(&url, 0, None, id).unwrap();
            let options = crate::player::controller::live_options(back.is_some()).join(",");
            mpv.command(&["loadfile", &src, "replace", "-1", &options]).or_else(|_| mpv.command(&["loadfile", &src, "replace", &options])).unwrap();
            let end = Instant::now() + Duration::from_secs(20);
            std::thread::sleep(Duration::from_millis(500));
            while mpv.get_f64("time-pos").unwrap_or(0.0) < 3.0 {
                assert!(Instant::now() < end, "nothing played from {back:?}");
                std::thread::sleep(Duration::from_millis(100));
            }
            let (window, offset) = timeline(id).unwrap();
            let first = asked.lock()[0];
            (window, offset + mpv.get_f64("time-pos").unwrap(), first)
        };
        let (window, live, newest) = play(None);
        assert_eq!(window, 200.0);
        assert!(window - live < EDGE_SLACK, "joined {} s behind live", window - live);
        let (_, position, segment) = play(Some(150.0));
        assert!((window - position - 150.0).abs() < 5.0, "{} s behind live instead of 150", window - position);
        assert!((65..=80).contains(&(newest - segment)), "began at segment {segment}, live was {newest}");
        // it keeps its distance, playing real pictures
        std::thread::sleep(Duration::from_secs(8));
        assert!(mpv.get_f64("time-pos").unwrap() > 10.0);
        assert!(mpv.get_f64("video-params/w").unwrap_or(0.0) > 0.0);
        // "Catch up": half a second closer to live for each second watched
        let behind = || {
            let (window, offset) = timeline(*latest.lock()).unwrap();
            window - offset - mpv.get_f64("time-pos").unwrap()
        };
        let before = behind();
        mpv.set_f64("speed", crate::player::controller::CATCH_UP_SPEED);
        std::thread::sleep(Duration::from_secs(8));
        let gained = before - behind();
        assert!((2.5..5.5).contains(&gained), "gained {gained} s on the live edge in 8 s");
        mpv.set_f64("speed", 1.0);
        let (_, live, _) = play(None);
        assert!(window - live < EDGE_SLACK);
    }

    /// How far back real live streams go, through the app's own client and proxy.
    #[test]
    #[ignore = "network"]
    fn real_streams_have_a_window() {
        let ids = std::env::var("BBMTUBE_TEST_LIVE").unwrap_or_else(|_| "jfKfPfyJRdk".into());
        for id in ids.split(',') {
            let info = match crate::api::streams::get_streams(id) {
                Ok(info) => info,
                Err(e) => {
                    println!("{id}: {e}");
                    continue;
                }
            };
            let Some(master) = info.hls_url.filter(|_| info.is_live) else {
                println!("{id}: not live");
                continue;
            };
            let session = open(Some(3600.0));
            let get = |url: &str| ureq::get(url).call().unwrap().body_mut().read_to_string().unwrap();
            let picked = get(&crate::player::proxy::live_hls(&master, 720, None, session).unwrap());
            let child = picked.lines().find(|l| l.starts_with("http")).unwrap();
            let list = get(child);
            println!("{id}: window {:?} min, {} segments from an hour ago", timeline(session).map(|t| (t.0 / 60.0).round()), list.matches("#EXTINF").count());
            assert!(list.contains("#EXTINF"));
        }
    }
}
