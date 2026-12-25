//! Recommendations without an account: videos related to what was watched and
//! searched in BBM-Tube. Everything it starts from is the local history; the
//! only requests are YouTube's ordinary "related videos" and search calls.
use crate::api::innertube;
use crate::api::types::{Item, VideoItem};
use parking_lot::Mutex;
use std::collections::HashSet;
use std::time::{Duration, Instant};

/// Recent videos the feed is built from, and how many come from further back.
const RECENT_SEEDS: usize = 6;
const OLDER_SEEDS: usize = 2;
const SEARCHES: usize = 3;
/// A finished feed is reused for a while; building one takes ~8 requests.
const KEEP: Duration = Duration::from_secs(20 * 60);
/// At most this many videos of one channel: YouTube's related lists lean on the
/// channel being watched, and one busy channel used to fill the feed (#309).
const PER_CHANNEL: usize = 4;

static CACHE: Mutex<Option<(Vec<Item>, Instant, u64)>> = Mutex::new(None);

/// Whether there's anything to base recommendations on.
pub fn available() -> bool {
    !crate::incognito::active()
        && crate::store::settings_snapshot().history_enabled
        && !crate::store::history_list("", 1).is_empty()
}

/// A fingerprint of the newest history entries, so a fresh watch rebuilds the feed.
fn history_mark() -> u64 {
    crate::store::history_list("", 3).iter().map(|h| h.watched_at as u64).sum()
}

/// Videos related to the local watch and search history, newest interests first,
/// without anything already watched. Empty when there's no history.
pub fn for_you() -> Vec<Item> {
    let mark = history_mark();
    if let Some((items, at, m)) = CACHE.lock().as_ref() {
        if at.elapsed() < KEEP && *m == mark {
            return items.clone();
        }
    }
    let history = crate::store::history_list("", 400);
    if history.is_empty() {
        return Vec::new();
    }
    let watched: HashSet<String> = history.iter().map(|h| h.video.id.clone()).collect();
    // seeds: the latest long videos (one per channel, for variety) plus a couple older ones
    let mut channels = HashSet::new();
    let longs: Vec<&VideoItem> = history
        .iter()
        .map(|h| &h.video)
        .filter(|v| !v.is_short)
        .filter(|v| channels.insert(v.channel_id.clone().unwrap_or_else(|| v.channel_name.clone())))
        .collect();
    let mut seeds: Vec<String> = longs.iter().take(RECENT_SEEDS).map(|v| v.id.clone()).collect();
    {
        use rand::seq::IndexedRandom;
        let older: Vec<&&VideoItem> = longs.iter().skip(RECENT_SEEDS).collect();
        seeds.extend(older.choose_multiple(&mut rand::rng(), OLDER_SEEDS).map(|v| v.id.clone()));
    }
    let queries = crate::store::search_history("", SEARCHES);
    let lists: Vec<Vec<VideoItem>> = std::thread::scope(|s| {
        let mut hs = Vec::new();
        for id in &seeds {
            hs.push(s.spawn(move || innertube::watch_next(id, None).map(|w| videos(w.related)).unwrap_or_default()));
        }
        for q in &queries {
            hs.push(s.spawn(move || {
                innertube::search(q, &Default::default()).map(|p| videos(p.items).into_iter().take(8).collect()).unwrap_or_default()
            }));
        }
        hs.into_iter().map(|h| h.join().unwrap_or_default()).collect()
    });
    // round robin across the lists, so every interest shows up near the top
    let mut out = Vec::new();
    let mut seen = watched;
    let mut per_channel: std::collections::HashMap<String, usize> = std::collections::HashMap::new();
    let mut iters: Vec<_> = lists.into_iter().map(|l| l.into_iter()).collect();
    loop {
        let mut any = false;
        for it in iters.iter_mut() {
            // up to two from each list per round
            for _ in 0..2 {
                if let Some(v) = it.next() {
                    any = true;
                    if seen.insert(v.id.clone()) {
                        let count = per_channel.entry(channel_key(&v)).or_default();
                        if *count < PER_CHANNEL {
                            *count += 1;
                            out.push(Item::Video(v));
                        }
                    }
                }
            }
        }
        if !any {
            break;
        }
    }
    let out = spread_by_channel(out);
    if !out.is_empty() {
        *CACHE.lock() = Some((out.clone(), Instant::now(), mark));
    }
    out
}

fn channel_key(v: &VideoItem) -> String {
    v.channel_id.clone().filter(|id| !id.is_empty()).unwrap_or_else(|| v.channel_name.clone())
}

/// Home's picks with videos of followed channels in between, as many as Settings says.
pub fn with_followed(picks: Vec<Item>) -> Vec<Item> {
    let history = crate::store::history_list("", 1000);
    let mut watches: std::collections::HashMap<String, usize> = std::collections::HashMap::new();
    for h in &history {
        *watches.entry(channel_key(&h.video)).or_default() += 1;
    }
    let mut skip: HashSet<String> = history.into_iter().map(|h| h.video.id).collect();
    skip.extend(picks.iter().filter_map(|i| i.as_video()).map(|v| v.id.clone()));
    let (feed, _) = crate::feed::cached_feed(None);
    let line = followed_line(feed, &crate::store::subscriptions(), &skip, &watches, crate::api::json::now());
    let every = match crate::store::settings_snapshot().home_share.as_str() { "few" => 5, "some" => 3, _ => 2 };
    weave(picks, line, every)
}

/// Followed channels' videos in the order Home brings them: new ones first, more from channels that are
/// watched often or were just followed, and a channel's third video far behind its first.
fn followed_line(feed: Vec<VideoItem>, subs: &[crate::store::Subscription], skip: &HashSet<String>, watches: &std::collections::HashMap<String, usize>, now: i64) -> Vec<Item> {
    const DAY: f64 = 86400.;
    let weights: std::collections::HashMap<&str, (f64, bool)> = subs
        .iter()
        .map(|s| {
            let just = ((now - s.added_at) as f64) < 7. * DAY;
            let often = (1. + watches.get(&s.channel_id).copied().unwrap_or(0) as f64).ln().min(3.);
            (s.channel_id.as_str(), (1. + often + if just { 2. } else { 0. }, just))
        })
        .collect();
    let mut nth: std::collections::HashMap<String, i32> = std::collections::HashMap::new();
    let mut scored: Vec<(f64, VideoItem)> = Vec::new();
    // the feed comes newest first
    for v in feed {
        if v.is_short || v.is_upcoming || skip.contains(&v.id) {
            continue;
        }
        let Some(&(weight, just)) = v.channel_id.as_deref().and_then(|id| weights.get(id)) else { continue };
        let n = nth.entry(channel_key(&v)).or_default();
        let age = v.published_ts.map_or(30. * DAY, |at| ((now - at) as f64).max(0.));
        let turn = *n;
        *n += 1;
        // the latest two always count: a channel that rarely uploads would never be seen otherwise
        if age > 45. * DAY && !just && turn > 1 {
            continue;
        }
        scored.push((weight * 0.55f64.powi(turn) / (1. + age / (4. * DAY)), v));
    }
    scored.sort_by(|a, b| b.0.total_cmp(&a.0));
    spread_by_channel(scored.into_iter().map(|(_, v)| Item::Video(v)).collect())
}

/// One of `mine` in every `every`; of what is left of `mine`, a few more rows follow.
fn weave(others: Vec<Item>, mine: Vec<Item>, every: usize) -> Vec<Item> {
    let mut out = Vec::with_capacity(others.len() + mine.len());
    let mut mine = mine.into_iter();
    for (i, item) in others.into_iter().enumerate() {
        out.push(item);
        if (i + 1) % (every - 1).max(1) == 0 {
            out.extend(mine.next());
        }
    }
    out.extend(mine.take(24));
    out
}

/// Keeps the order, but holds a channel's video back while that channel already
/// has two among the last eight, so one channel that uploads a lot can't fill the
/// screen (#309). Nothing is dropped: held-back videos come once there's room.
pub fn spread_by_channel(items: Vec<Item>) -> Vec<Item> {
    const WINDOW: usize = 8;
    const MAX_IN_WINDOW: usize = 2;
    let mut pending: std::collections::VecDeque<Item> = items.into();
    let mut out: Vec<Item> = Vec::with_capacity(pending.len());
    while !pending.is_empty() {
        let recent: Vec<String> = out
            .iter()
            .rev()
            .take(WINDOW)
            .filter_map(|i| match i {
                Item::Video(v) => Some(channel_key(v)),
                _ => None,
            })
            .collect();
        let fits = pending.iter().position(|i| match i {
            Item::Video(v) => {
                let key = channel_key(v);
                recent.iter().filter(|k| **k == key).count() < MAX_IN_WINDOW
            }
            _ => true,
        });
        // every channel left is crowded: take the next one anyway
        let next = pending.remove(fits.unwrap_or(0)).expect("not empty");
        out.push(next);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn v(id: &str, channel: &str) -> Item {
        Item::Video(VideoItem { id: id.into(), channel_id: Some(channel.into()), ..Default::default() })
    }

    fn channels(items: &[Item]) -> String {
        items.iter().filter_map(|i| i.as_video()).map(|v| v.channel_id.clone().unwrap()).collect()
    }

    #[test]
    fn a_busy_channel_is_spread_out_without_losing_videos() {
        let items = vec![v("1", "a"), v("2", "a"), v("3", "a"), v("4", "a"), v("5", "b"), v("6", "c"), v("7", "a")];
        let out = spread_by_channel(items);
        assert_eq!(out.len(), 7);
        // two of "a", then the others get a turn before more of "a"
        assert_eq!(channels(&out), "aabcaaa");
    }

    #[test]
    fn varied_feeds_keep_their_order() {
        let items = vec![v("1", "a"), v("2", "b"), v("3", "a"), v("4", "c")];
        assert_eq!(channels(&spread_by_channel(items)), "abac");
    }

    #[test]
    fn followed_channels_share_home() {
        let now = 1_000_000_000;
        let video = |ch: &str, n: i64, days: i64| VideoItem { id: format!("{ch}{n}"), channel_id: Some(ch.into()), published_ts: Some(now - days * 86400), ..Default::default() };
        let sub = |id: &str, days: i64| crate::store::Subscription { channel_id: id.into(), name: id.into(), avatar: None, added_at: now - days * 86400 };
        let mut feed: Vec<VideoItem> = (0..20).map(|n| video("busy", n, 0)).collect();
        feed.extend((0..5).map(|n| video("new", n, 60 + n)));
        feed.extend((0..5).map(|n| video("rare", n, 300 + n)));
        feed.push(video("gone", 0, 0));
        let subs = [sub("busy", 100), sub("new", 1), sub("rare", 100)];
        let line = followed_line(feed, &subs, &HashSet::from(["busy0".to_string()]), &Default::default(), now);
        let ids: Vec<&str> = line.iter().filter_map(|i| i.as_video()).map(|v| v.id.as_str()).collect();
        assert!(!ids.contains(&"busy0") && !ids.contains(&"gone0"), "{ids:?}");
        assert_eq!(ids.iter().filter(|i| i.starts_with("new")).count(), 5);
        assert_eq!(ids.iter().filter(|i| i.starts_with("rare")).count(), 2);
        assert!(ids[..4].iter().any(|i| i.starts_with("new")), "{ids:?}");
        let page = weave((0..6).map(|n| v(&format!("o{n}"), "x")).collect(), line, 2);
        let from: Vec<bool> = page[..8].iter().filter_map(|i| i.as_video()).map(|v| v.channel_id.as_deref() == Some("x")).collect();
        assert_eq!(from, [true, false, true, false, true, false, true, false]);
    }
}

fn videos(items: Vec<Item>) -> Vec<VideoItem> {
    items
        .into_iter()
        .filter_map(|i| match i {
            Item::Video(v) if !v.is_short && !v.is_upcoming => Some(v),
            _ => None,
        })
        .collect()
}
