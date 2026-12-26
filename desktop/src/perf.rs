//! Lightweight performance counters (enabled with FERROTUBE_PERF=1), printed every 2 s.
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::OnceLock;
use std::time::Instant;

pub static MPV_FRAMES: AtomicU64 = AtomicU64::new(0);
pub static MPV_RENDER_US: AtomicU64 = AtomicU64::new(0);
pub static UI_FRAMES: AtomicU64 = AtomicU64::new(0);
pub static UI_HANDLE_US: AtomicU64 = AtomicU64::new(0);
pub static VIEW_RENDERS: AtomicU64 = AtomicU64::new(0);
pub static APP_RENDERS: AtomicU64 = AtomicU64::new(0);
pub static PAGE_RENDERS: AtomicU64 = AtomicU64::new(0);
static ON: AtomicBool = AtomicBool::new(false);
static START: OnceLock<Instant> = OnceLock::new();

pub fn on() -> bool {
    ON.load(Ordering::Relaxed)
}

pub fn add(c: &AtomicU64, v: u64) {
    if on() {
        c.fetch_add(v, Ordering::Relaxed);
    }
}

pub fn init() {
    if std::env::var("BBMTUBE_PERF").is_ok() {
        ON.store(true, Ordering::Relaxed);
        START.get_or_init(Instant::now);
        std::thread::spawn(|| loop {
            std::thread::sleep(std::time::Duration::from_secs(2));
            let t = |c: &AtomicU64| c.swap(0, Ordering::Relaxed);
            let (mf, mr, uf, uh, vr, ar, pr) =
                (t(&MPV_FRAMES), t(&MPV_RENDER_US), t(&UI_FRAMES), t(&UI_HANDLE_US), t(&VIEW_RENDERS), t(&APP_RENDERS), t(&PAGE_RENDERS));
            eprintln!(
                "[perf] mpv {:.1} fps ({:.2} ms/render) | ui frames {:.1}/s ({:.2} ms/handle) | player renders {:.1}/s | app renders {:.1}/s | page renders {:.1}/s",
                mf as f64 / 2.0,
                if mf > 0 { mr as f64 / mf as f64 / 1000.0 } else { 0.0 },
                uf as f64 / 2.0,
                if uf > 0 { uh as f64 / uf as f64 / 1000.0 } else { 0.0 },
                vr as f64 / 2.0,
                ar as f64 / 2.0,
                pr as f64 / 2.0,
            );
        });
    }
}

/// Startup timeline (with BBMTUBE_PERF set): milliseconds since launch at each step.
pub fn mark(what: &str) {
    static T0: OnceLock<Instant> = OnceLock::new();
    let t0 = *T0.get_or_init(Instant::now);
    if std::env::var_os("BBMTUBE_PERF").is_some() {
        eprintln!("[startup] {:>6.1} ms  {what}", t0.elapsed().as_secs_f64() * 1000.0);
    }
}

/// Under `BBMTUBE_PERF`: says when the window's thread did not come by for more than 100 ms.
pub fn watch_stalls(cx: &mut gpui_kit::App) {
    if !on() {
        return;
    }
    const BEAT: std::time::Duration = std::time::Duration::from_millis(20);
    cx.spawn(async move |cx| {
        let mut last = Instant::now();
        loop {
            cx.background_executor().timer(BEAT).await;
            let late = last.elapsed().saturating_sub(BEAT);
            if late.as_millis() > 100 {
                eprintln!("[perf] window blocked for {} ms", late.as_millis());
            }
            last = Instant::now();
        }
    })
    .detach();
}

// ───── when the window stops answering ─────

static DOING: parking_lot::Mutex<String> = parking_lot::Mutex::new(String::new());
static LAST_BEAT: AtomicU64 = AtomicU64::new(0);

/// Names the last thing the person did, for the report of a freeze: a page or a setting, never a video or a search.
pub fn doing(what: String) {
    *DOING.lock() = what;
}

fn report() -> std::path::PathBuf {
    crate::store::data_dir().join("last-freeze.txt")
}

/// The last time the window did not answer, if it ever happened. It stays on this computer.
pub fn frozen() -> Option<String> {
    std::fs::read_to_string(report()).ok()
}

/// Watches from a thread of its own whether the window's thread still comes by, and writes down when it does not.
pub fn watch_freezes(cx: &mut gpui_kit::App) {
    use std::time::Duration;
    const LONG: Duration = Duration::from_millis(2500);
    let started = Instant::now();
    let now = move || started.elapsed().as_millis() as u64;
    LAST_BEAT.store(now(), Ordering::Relaxed);
    cx.spawn(async move |cx| loop {
        cx.background_executor().timer(Duration::from_secs(1)).await;
        LAST_BEAT.store(now(), Ordering::Relaxed);
    })
    .detach();
    let _ = std::thread::Builder::new().name("freeze-watch".into()).spawn(move || {
        let mut told = 0;
        let mut looked = Instant::now();
        loop {
            std::thread::sleep(Duration::from_secs(1));
            // the whole computer slept, or was too busy even for this: not the app's doing
            let slept = looked.elapsed() > Duration::from_secs(3);
            looked = Instant::now();
            let beat = LAST_BEAT.load(Ordering::Relaxed);
            let late = now().saturating_sub(beat);
            if slept {
                told = beat;
                continue;
            }
            if late < LONG.as_millis() as u64 + 1000 || told == beat {
                continue;
            }
            told = beat;
            let s = crate::store::settings_snapshot();
            let text = format!(
                "BBM-Tube {} stopped answering\n{} {}\n{}\nLast: {}\nGlass: {} ({}), decoder: {}\n",
                env!("CARGO_PKG_VERSION"),
                std::env::consts::OS,
                std::env::consts::ARCH,
                chrono::Local::now().format("%Y-%m-%d %H:%M:%S"),
                DOING.lock(),
                s.glass_theme,
                s.glass_look,
                s.hwdec,
            );
            let _ = std::fs::write(report(), text);
        }
    });
}
