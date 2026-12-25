//! "Time to spare": videos that together fit the minutes someone has.
use crate::api::types::VideoItem;
use std::collections::{HashMap, HashSet};

/// The places of the dial: fine steps while the time is short, wider ones after an hour.
pub const STOPS: [u32; 22] = [5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60, 70, 80, 90, 100, 110, 120, 135, 150, 165, 180];

/// What the dial stands at and what it answered.
pub struct State {
    pub stop: usize,
    pub round: u64,
    pub loading: bool,
    pub pool: Vec<VideoItem>,
    /// Share already watched, by video
    pub progress: HashMap<String, f64>,
    pub lineup: Vec<VideoItem>,
    pub seconds: u64,
}

impl Default for State {
    fn default() -> Self {
        Self { stop: 3, round: 0, loading: false, pool: Vec::new(), progress: HashMap::new(), lineup: Vec::new(), seconds: 0 }
    }
}

impl State {
    pub fn turn(&mut self, to: usize) {
        self.stop = to.min(STOPS.len() - 1);
        self.fill();
    }

    pub fn fill(&mut self) {
        (self.lineup, self.seconds) = pick(&self.pool, STOPS[self.stop], &self.progress, self.round);
    }
}

pub fn minutes_text(m: u32) -> String {
    match (m / 60, m % 60) {
        (0, m) => format!("{m} min"),
        (h, 0) => format!("{h} h"),
        (h, m) => format!("{h} h {m} min"),
    }
}

/// How long a video is, from whichever way its page said so.
pub fn length(v: &VideoItem) -> u64 {
    v.duration_secs.or_else(|| v.duration_text.as_deref().and_then(crate::api::json::parse_duration)).unwrap_or(0)
}

fn remaining(v: &VideoItem, progress: &HashMap<String, f64>) -> u64 {
    let seen = progress.get(&v.id).copied().unwrap_or(0.);
    let all = length(v) as f64;
    (if (0.04..=0.9).contains(&seen) { all * (1. - seen) } else { all }).round() as u64
}

/// Watch later, what was left unfinished, new uploads and Home, one from each in turn.
pub fn pool() -> (Vec<VideoItem>, HashMap<String, f64>) {
    if crate::incognito::active() {
        return (crate::ui::pages::home::last_home(), HashMap::new());
    }
    let progress: HashMap<String, f64> = crate::store::progress_map().into_iter().filter(|(_, (_, d))| *d > 0.).map(|(id, (p, d))| (id, p / d)).collect();
    let later = crate::store::playlists().into_iter().find(|p| p.protected).map(|p| crate::store::playlist_items(p.id)).unwrap_or_default();
    let unfinished: Vec<VideoItem> = crate::store::history_list("", 60).into_iter().map(|h| h.video).filter(|v| progress.get(&v.id).is_some_and(|p| (0.04..=0.9).contains(p))).collect();
    let fresh: Vec<VideoItem> = if crate::store::subscriptions().is_empty() { Vec::new() } else { crate::feed::cached_feed(None).0.into_iter().take(60).collect() };
    let mut from = [later, unfinished, fresh, crate::ui::pages::home::last_home()].map(Vec::into_iter);
    let (mut out, mut seen) = (Vec::new(), HashSet::new());
    loop {
        let before = out.len();
        let mut any = false;
        for v in from.iter_mut().filter_map(Iterator::next) {
            any = true;
            if seen.insert(v.id.clone()) {
                out.push(v);
            }
        }
        if !any && out.len() == before {
            return (out, progress);
        }
    }
}

/// Fills the time as nearly as possible and never runs over it; what stands higher in `pool`
/// settles a tie. Another `round` weighs the pool differently and so gives another line-up.
pub fn pick(pool: &[VideoItem], minutes: u32, progress: &HashMap<String, f64>, round: u64) -> (Vec<VideoItem>, u64) {
    let goal = minutes as u64 * 60;
    let mut per_channel: HashMap<&str, u32> = HashMap::new();
    let mut seen = HashSet::new();
    let usable: Vec<(&VideoItem, u64)> = pool
        .iter()
        .filter(|v| !v.is_live && !v.is_upcoming && !v.is_short && !v.is_members_only && v.playlist_id.is_none() && length(v) >= 30)
        .filter(|v| progress.get(&v.id).is_none_or(|p| *p <= 0.9) && seen.insert(v.id.as_str()))
        .map(|v| (v, remaining(v, progress)))
        .filter(|(_, s)| (20..=goal).contains(s))
        .filter(|(v, _)| {
            // one channel shouldn't fill the evening by itself
            let n = per_channel.entry(v.channel_name.as_str()).or_default();
            *n += 1;
            v.channel_name.is_empty() || *n <= 3
        })
        .take(90)
        .collect();
    let step = if goal > 3600 { 20 } else { 10 };
    let room = (goal / step) as usize;
    let mut best = vec![0f64; room + 1];
    let mut taken = vec![vec![false; room + 1]; usable.len()];
    for (i, (v, secs)) in usable.iter().enumerate() {
        let cost = secs.div_ceil(step).max(1) as usize;
        let mut worth = cost as f64 * (1. - 0.12 * i as f64 / usable.len() as f64);
        if round > 0 {
            // steady for a round, so the line-up doesn't change while it is looked at
            let mix = v.id.bytes().fold(round.wrapping_mul(0x9e37_79b9_7f4a_7c15), |h, b| (h ^ b as u64).wrapping_mul(0x0100_0000_01b3));
            worth *= 0.82 + 0.18 * ((mix >> 20) % 1000) as f64 / 1000.;
        }
        for w in (cost..=room).rev() {
            let with = best[w - cost] + worth;
            if with > best[w] {
                best[w] = with;
                taken[i][w] = true;
            }
        }
    }
    let (mut w, mut picked, mut seconds) = (room, Vec::new(), 0);
    for (i, (v, secs)) in usable.iter().enumerate().rev() {
        if taken[i][w] {
            picked.push((*v).clone());
            seconds += secs;
            w -= secs.div_ceil(step).max(1) as usize;
        }
    }
    picked.reverse();
    (picked, seconds)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn v(id: usize, secs: u64) -> VideoItem {
        VideoItem { id: format!("v{id}"), channel_name: format!("c{id}"), duration_secs: Some(secs), ..Default::default() }
    }

    #[test]
    fn never_runs_over_and_fills_nearly_all() {
        let pool: Vec<_> = [613, 245, 1890, 127, 904, 3605, 333, 71, 1440, 502, 208, 760, 95, 5400].into_iter().enumerate().map(|(i, s)| v(i, s)).collect();
        for m in STOPS {
            let (l, secs) = pick(&pool, m, &HashMap::new(), 0);
            assert!(!l.is_empty() && secs <= m as u64 * 60 && secs as f64 >= m as f64 * 60. * 0.85, "{m} min: {secs}");
        }
    }

    #[test]
    fn half_watched_counts_for_what_is_left_and_live_stays_out() {
        let half = HashMap::from([("v1".to_string(), 0.5), ("v2".to_string(), 0.97)]);
        let live = VideoItem { is_live: true, ..v(3, 300) };
        let (l, secs) = pick(&[v(1, 1200), v(2, 300), live, v(4, 0)], 10, &half, 0);
        assert_eq!((l.len(), secs), (1, 600));
    }

    #[test]
    fn other_rounds_give_other_lineups() {
        let pool: Vec<_> = (0..60).map(|i| v(i, 120 + i as u64 * 13)).collect();
        let ids = |r| pick(&pool, 30, &HashMap::new(), r).0.into_iter().map(|v| v.id).collect::<Vec<_>>();
        assert_eq!(ids(1), ids(1));
        assert!((1..5).any(|r| ids(r) != ids(0)));
    }
}
