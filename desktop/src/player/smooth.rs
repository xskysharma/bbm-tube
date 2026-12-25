//! Notices when a computer or a connection can't keep up with a video. The player then takes the next
//! lower quality for that video: an even 1080p is better to watch than a 4K that stutters.
use std::collections::VecDeque;
use std::time::{Duration, Instant};

/// How often the pictures left out are counted.
const LOOK: Duration = Duration::from_secs(4);
/// This much of the pictures left out is seen as stutter.
const SHARE: f64 = 0.12;

#[derive(Default)]
pub struct Smooth {
    last: Option<(Instant, f64)>,
    bad: u8,
    stalls: VecDeque<Instant>,
}

impl Smooth {
    pub fn reset(&mut self) {
        *self = Self::default();
    }

    /// After a seek or a pause the count starts anew: those leave pictures out by themselves.
    pub fn rest(&mut self) {
        self.last = None;
        self.bad = 0;
    }

    pub fn due(&self, now: Instant) -> bool {
        self.last.is_none_or(|(at, _)| now.duration_since(at) >= LOOK)
    }

    /// `dropped` pictures were left out of the video so far. True: step down.
    pub fn dropped(&mut self, dropped: f64, fps: f64, now: Instant) -> bool {
        let Some((at, before)) = self.last.replace((now, dropped)) else { return false };
        let secs = now.duration_since(at).as_secs_f64();
        // the app was held up itself, or the count began again with another file
        if secs > 12.0 || secs < 1.0 || dropped < before {
            self.bad = 0;
            return false;
        }
        let share = (dropped - before) / secs / if fps > 1.0 { fps.min(60.0) } else { 30.0 };
        self.bad = if share >= SHARE { self.bad + 1 } else { 0 };
        // three looks in a row, so another program starting doesn't count
        if self.bad < 3 {
            return false;
        }
        self.reset();
        true
    }

    /// The video had to wait for the connection. True on the third time in ninety seconds: step down.
    pub fn stalled(&mut self, now: Instant) -> bool {
        self.stalls.push_back(now);
        while self.stalls.front().is_some_and(|t| now.duration_since(*t) > Duration::from_secs(90)) {
            self.stalls.pop_front();
        }
        if self.stalls.len() < 3 {
            return false;
        }
        self.reset();
        true
    }
}

/// The next lower quality worth taking; below 480p a picture isn't worth the evenness.
pub fn lower(heights: &[u32], now: u32) -> Option<u32> {
    heights.iter().copied().filter(|h| (480..now).contains(h)).max()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn steps_down_only_when_it_goes_on() {
        let t = Instant::now();
        let at = |s: u64| t + Duration::from_secs(s);
        let mut s = Smooth::default();
        assert!(!s.dropped(0., 60., at(0)));
        assert!(!s.dropped(60., 60., at(4)));
        assert!(!s.dropped(62., 60., at(8)), "it recovered");
        assert!(!s.dropped(122., 60., at(12)));
        assert!(!s.dropped(182., 60., at(16)));
        assert!(s.dropped(242., 60., at(20)));
        assert!(!s.dropped(0., 60., at(24)) && !s.dropped(5., 60., at(28)));
    }

    #[test]
    fn waits_for_the_connection() {
        let t = Instant::now();
        let mut s = Smooth::default();
        assert!(!s.stalled(t) && !s.stalled(t + Duration::from_secs(40)) && !s.stalled(t + Duration::from_secs(100)));
        assert!(s.stalled(t + Duration::from_secs(120)));
        assert_eq!(lower(&[2160, 1440, 1080, 480, 360], 1440), Some(1080));
        assert_eq!(lower(&[480, 360], 480), None);
    }
}
