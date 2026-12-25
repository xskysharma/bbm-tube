//! In-app updates from the project's GitHub releases. A release also carries the
//! phone app; only a file for the way this copy was installed counts here.
use crate::api::http::{self, Stopped};
use crate::i18n::{t, tf};
use crate::store;
use crate::ui::{blocking, toast};
use gpui_kit::*;
use anyhow::{Result, anyhow};
use serde_json::Value;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

const REPO: &str = "xskysharma/bbm-tube";
pub const RELEASES_PAGE: &str = "https://github.com/xskysharma/bbm-tube/releases";

#[derive(Clone, Debug)]
pub struct Release {
    pub tag: String,
    pub name: String,
    pub notes: String,
    pub page: String,
    pub prerelease: bool,
    /// installer (Windows) or archive (Linux) for this platform
    pub asset: Option<Asset>,
}

#[derive(Clone, Debug)]
pub struct Asset {
    pub name: String,
    pub url: String,
    pub size: u64,
    /// SHA-256 that GitHub reports for the file (lowercase hex)
    pub sha256: Option<String>,
}

#[derive(Clone, Debug, Default)]
pub enum Status {
    #[default]
    Idle,
    Checking,
    UpToDate,
    Available(Release),
    /// comes in the background; nothing else waits for it
    Downloading(Release, f32),
    /// downloaded and checked: installed when the user says so
    Ready(Release),
    Installing(Release),
    Error(String),
}

#[derive(Default)]
pub struct Updates {
    pub status: Status,
    /// stops the download that is running
    cancel: Arc<AtomicBool>,
}
impl Global for Updates {}

static BUSY: AtomicBool = AtomicBool::new(false);

pub fn current_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

/// (major, minor, patch, stage, stage number). A plain release ranks above any
/// alpha / beta / rc of the same number.
fn parse_version(v: &str) -> (u64, u64, u64, u32, u64) {
    let v = v.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = v.split_once('-').unwrap_or((v, ""));
    let mut n = core.split('.').map(|p| p.parse::<u64>().unwrap_or(0));
    let (a, b, c) = (n.next().unwrap_or(0), n.next().unwrap_or(0), n.next().unwrap_or(0));
    let pre = pre.to_ascii_lowercase();
    let stage = if pre.is_empty() {
        9
    } else if pre.starts_with("rc") {
        3
    } else if pre.starts_with("beta") {
        2
    } else if pre.starts_with("alpha") {
        1
    } else {
        0
    };
    let num = pre.chars().filter(|c| c.is_ascii_digit()).collect::<String>().parse().unwrap_or(0);
    (a, b, c, stage, num)
}

pub fn is_newer(tag: &str, current: &str) -> bool {
    parse_version(tag) > parse_version(current)
}

/// How this copy of the app was installed, which decides how it is replaced.
#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Install {
    Windows,
    /// a Debian package, replaced by apt
    Deb,
    /// a single file, swapped for the new one
    AppImage,
    /// anything else: the releases page has the downloads
    Other,
}

impl Install {
    pub fn current() -> Self {
        static KIND: std::sync::OnceLock<Install> = std::sync::OnceLock::new();
        *KIND.get_or_init(|| {
            if cfg!(windows) {
                Install::Windows
            } else if appimage().is_some() {
                Install::AppImage
            } else if std::env::current_exe().is_ok_and(|exe| exe.starts_with("/usr/")) && std::path::Path::new("/var/lib/dpkg/info/bbm-tube.list").is_file() {
                Install::Deb
            } else {
                Install::Other
            }
        })
    }

    pub fn updates_itself(self) -> bool {
        self != Install::Other
    }

    fn wants(self, name: &str) -> bool {
        let n = name.to_ascii_lowercase();
        n.starts_with("bbm-tube") && match self {
            Install::Windows => n.ends_with(".exe") && n.contains("setup"),
            Install::Deb => n.ends_with("amd64.deb"),
            Install::AppImage => n.ends_with("x86_64.appimage"),
            Install::Other => n.ends_with(".deb") || n.ends_with(".appimage"),
        }
    }
}

/// The AppImage this copy runs from. The variable is inherited by programs an
/// AppImage starts, so it only counts when the app really runs from its mount.
fn appimage() -> Option<std::path::PathBuf> {
    let file = std::path::PathBuf::from(std::env::var_os("APPIMAGE")?);
    let mount = std::env::var_os("APPDIR")?;
    (std::env::current_exe().ok()?.starts_with(mount) && file.is_file()).then_some(file)
}

fn pick_asset(assets: &[Value], kind: Install) -> Option<Asset> {
    assets.iter().find_map(|a| {
        let name = a.get("name")?.as_str()?;
        if !kind.wants(name) {
            return None;
        }
        let url = a.get("browser_download_url")?.as_str()?;
        // only files of this project's releases, saved under a plain file name
        let plain = !name.is_empty() && !name.contains(['/', '\\', ':']) && !name.starts_with('.');
        let ours = url.starts_with(&format!("https://github.com/{REPO}/releases/download/"));
        if !plain || !ours {
            return None;
        }
        let sha256 = a
            .get("digest")
            .and_then(Value::as_str)
            .and_then(|d| d.strip_prefix("sha256:"))
            .filter(|h| h.len() == 64 && h.bytes().all(|b| b.is_ascii_hexdigit()))
            .map(str::to_ascii_lowercase);
        Some(Asset { name: name.to_string(), url: url.to_string(), size: a.get("size").and_then(Value::as_u64).unwrap_or(0), sha256 })
    })
}

/// SHA-256 of a file, as lowercase hex.
pub(crate) fn file_sha256(path: &std::path::Path) -> Result<String> {
    use sha2::{Digest, Sha256};
    use std::io::Read;
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha256::new();
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(h.finalize().iter().map(|b| format!("{b:02x}")).collect())
}

/// The newest published release, if it is newer than this build.
pub fn check() -> Result<Option<Release>> {
    let v = http::get_json_patiently(&format!("https://api.github.com/repos/{REPO}/releases?per_page=15"))?;
    let list = v.as_array().ok_or_else(|| anyhow!("unexpected reply from GitHub"))?;
    Ok(newest_release(list, current_version(), Install::current()))
}

/// The newest release after `current` that has a file for this kind of install.
fn newest_release(list: &[Value], current: &str, kind: Install) -> Option<Release> {
    let flag = |r: &Value, k: &str| r.get(k).and_then(Value::as_bool).unwrap_or(false);
    list.iter()
        .filter(|r| !flag(r, "draft") && !flag(r, "prerelease"))
        .filter_map(|r| {
            let s = |k: &str| r.get(k).and_then(Value::as_str).unwrap_or_default().to_string();
            let tag = s("tag_name");
            let asset = pick_asset(r.get("assets")?.as_array()?, kind)?;
            is_newer(&tag, current).then(|| Release {
                name: Some(s("name")).filter(|n| !n.is_empty()).unwrap_or_else(|| tag.clone()),
                tag,
                notes: s("body"),
                page: s("html_url"),
                prerelease: false,
                asset: Some(asset),
            })
        })
        .max_by_key(|r| parse_version(&r.tag))
}

fn set_status(st: Status, cx: &mut App) {
    // observed by the top bar; a page only draws anew when it shows this
    cx.default_global::<Updates>().status = st;
    crate::ui::app::notify_page(&crate::ui::app::Route::Settings, cx);
}

pub fn status(cx: &App) -> Status {
    cx.try_global::<Updates>().map(|u| u.status.clone()).unwrap_or_default()
}

/// Checks GitHub. `manual` reports "up to date" and errors; the startup check stays
/// quiet unless there is something new (and not skipped).
pub fn check_now(manual: bool, cx: &mut App) {
    look(manual, true, cx);
}

/// The check while the app stays open for days: what is new goes behind the bell,
/// and no window opens in the middle of something.
pub fn check_quietly(cx: &mut App) {
    look(false, false, cx);
}

fn look(manual: bool, dialog: bool, cx: &mut App) {
    if matches!(status(cx), Status::Downloading(..) | Status::Ready(_) | Status::Installing(_)) || BUSY.swap(true, Ordering::SeqCst) {
        return;
    }
    if manual {
        set_status(Status::Checking, cx);
    }
    cx.spawn(async move |cx| {
        let res = blocking(|| {
            let found = check()?;
            // what an earlier run downloaded is used, not downloaded again
            let have = found.as_ref().and_then(|r| r.asset.as_ref()).map(|a| Have::of(&update_dir(), a)).unwrap_or(Have::Nothing);
            anyhow::Ok((found, have))
        })
        .await;
        BUSY.store(false, Ordering::SeqCst);
        cx.update(|cx| match res {
            Ok((Some(rel), have)) => {
                let tag = rel.tag.clone();
                let skipped = store::kv_get("update_skip").as_deref() == Some(rel.tag.as_str());
                if !skipped {
                    crate::notify::update(&rel.tag, have == Have::All, cx);
                }
                set_status(if have == Have::All { Status::Ready(rel) } else { Status::Available(rel) }, cx);
                // asked for before, and cut short by closing the app
                let goes_on = have == Have::Part && store::kv_get("update_file").as_deref() == Some(tag.as_str());
                if goes_on {
                    download(cx);
                }
                if manual || (dialog && !skipped && !goes_on) {
                    show_dialog(cx);
                }
            }
            Ok((None, _)) => {
                set_status(Status::UpToDate, cx);
                if manual {
                    toast(cx, tf!("BBM-Tube {0} is the latest version", current_version()));
                }
            }
            Err(e) => {
                if manual {
                    let why = check_failed(&format!("{e:#}"));
                    set_status(Status::Error(why.clone()), cx);
                    toast(cx, tf!("Could not check for updates: {0}", why));
                }
            }
        });
    })
    .detach();
}

/// Why a check failed and what helps, in a few words.
fn check_failed(e: &str) -> String {
    if e.contains("HTTP 403") || e.contains("HTTP 429") {
        "GitHub is busy. Try again in an hour".into()
    } else if e.starts_with("HTTP ") {
        format!("GitHub had a problem ({e})")
    } else {
        "GitHub can't be reached. Check your connection, or open Releases below".into()
    }
}

/// Startup check, as soon as the first page is up. Also cleans up the installer of the
/// version that runs now, if `delete_installer_after_update` is on.
pub fn check_on_startup(cx: &mut App) {
    if store::settings_snapshot().delete_installer_after_update {
        std::thread::spawn(|| {
            // one that still has to be installed is kept
            let newer = store::kv_get("update_file").is_some_and(|tag| is_newer(&tag, current_version()));
            let dir = update_dir();
            if !newer && dir.exists() {
                let _ = std::fs::remove_dir_all(&dir);
            }
        });
    }
    if !store::settings_snapshot().check_updates {
        return;
    }
    cx.spawn(async move |cx| {
        cx.background_executor().timer(std::time::Duration::from_millis(1500)).await;
        cx.update(|cx| check_now(false, cx));
    })
    .detach();
}

fn show_dialog(cx: &mut App) {
    if let Some(w) = cx.active_window().or_else(|| cx.windows().into_iter().next()) {
        let _ = w.update(cx, |_, window, cx| crate::ui::app::open_dialog(crate::ui::app::Dialog::Update, window, cx));
    }
}

pub fn skip(cx: &mut App) {
    if let Status::Available(r) | Status::Ready(r) = status(cx) {
        store::kv_set("update_skip", &r.tag);
        // the top bar no longer asks for it either
        set_status(Status::Idle, cx);
    }
}

/// The app's own folder, not a predictable path in a shared temp folder.
fn update_dir() -> PathBuf {
    store::data_dir().join("update")
}

fn part_path(dir: &Path, asset: &Asset) -> PathBuf {
    // named after its content, so that it is never continued with another file
    dir.join(format!("{}.part", asset.sha256.as_deref().and_then(|h| h.get(..16)).unwrap_or("update")))
}

#[derive(Debug, PartialEq)]
enum Have {
    Nothing,
    Part,
    All,
}

impl Have {
    fn of(dir: &Path, asset: &Asset) -> Have {
        if verified(&dir.join(&asset.name), asset).is_ok() {
            Have::All
        } else if asset.sha256.is_some() && part_path(dir, asset).is_file() {
            Have::Part
        } else {
            Have::Nothing
        }
    }
}

/// Whether the file is exactly the one GitHub has on the release.
fn verified(path: &Path, asset: &Asset) -> Result<()> {
    let Some(want) = &asset.sha256 else { anyhow::bail!("GitHub gave no checksum for the file. Download it from the releases page") };
    if asset.size > 0 && std::fs::metadata(path)?.len() != asset.size {
        anyhow::bail!("the download is incomplete");
    }
    if file_sha256(path)? != *want {
        anyhow::bail!("the download doesn't match the release's checksum");
    }
    Ok(())
}

/// Downloads the file in the background, going on after an interruption, and checks it.
/// `pauses` are the seconds before each new try. None when it was cancelled.
fn fetch(dir: &Path, asset: &Asset, pauses: &[u64], cancel: &AtomicBool, progress: impl Fn(u64)) -> Result<Option<PathBuf>> {
    if asset.sha256.is_none() {
        anyhow::bail!("GitHub gave no checksum for the file. Download it from the releases page");
    }
    std::fs::create_dir_all(dir)?;
    let (path, part) = (dir.join(&asset.name), part_path(dir, asset));
    // files of other versions
    for e in std::fs::read_dir(dir)?.flatten().filter(|e| e.path() != path && e.path() != part) {
        let _ = std::fs::remove_file(e.path());
    }
    if verified(&path, asset).is_ok() {
        return Ok(Some(path));
    }
    let length = || std::fs::metadata(&part).map(|m| m.len()).unwrap_or(0);
    let (mut tries, mut damaged) = (0, false);
    loop {
        let before = length();
        let ended = http::download_resumed(&asset.url, &part, asset.size, |have| {
            progress(have);
            !cancel.load(Ordering::SeqCst)
        });
        match ended {
            Ok(()) => match verified(&part, asset) {
                Ok(()) => {
                    let _ = std::fs::remove_file(&path);
                    std::fs::rename(&part, &path)?;
                    return Ok(Some(path));
                }
                Err(e) => {
                    let _ = std::fs::remove_file(&part);
                    // once more from the start: a part can be damaged by a crash
                    if damaged {
                        return Err(e);
                    }
                    damaged = true;
                }
            },
            Err(Stopped::Cancelled) => return Ok(None),
            Err(Stopped::Broken(e)) => {
                // a slow line that keeps giving something isn't a reason to stop
                if length() > before {
                    tries = 0;
                }
                let Some(pause) = pauses.get(tries) else { return Err(e.context("download failed")) };
                tries += 1;
                for _ in 0..pause * 10 {
                    if cancel.load(Ordering::SeqCst) {
                        return Ok(None);
                    }
                    std::thread::sleep(std::time::Duration::from_millis(100));
                }
            }
        }
    }
}

/// Downloads the new version in the background and checks it. Nothing is installed yet.
pub fn download(cx: &mut App) {
    let Status::Available(rel) = status(cx) else { return };
    let Some(asset) = rel.asset.clone().filter(|_| Install::current().updates_itself()) else {
        // no installer for this platform: the release page has the downloads
        let _ = open::that(&rel.page);
        return;
    };
    let cancel = Arc::new(AtomicBool::new(false));
    cx.default_global::<Updates>().cancel = cancel.clone();
    store::kv_set("update_file", &rel.tag);
    set_status(Status::Downloading(rel.clone(), 0.0), cx);
    let have = Arc::new(std::sync::atomic::AtomicU64::new(0));
    let (h2, size) = (have.clone(), asset.size.max(1));
    let mut result = Box::pin(blocking(move || fetch(&update_dir(), &asset, &[2, 5, 10, 20, 40, 60], &cancel, |n| h2.store(n, Ordering::Relaxed))));
    cx.spawn(async move |cx| {
        let mut shown = 0;
        let res = loop {
            let tick = cx.background_executor().timer(std::time::Duration::from_millis(400));
            match futures::future::select(result, Box::pin(tick)).await {
                futures::future::Either::Left((r, _)) => break r,
                futures::future::Either::Right((_, still)) => result = still,
            }
            // drawn once for each whole per cent
            let percent = (have.load(Ordering::Relaxed).min(size) * 100 / size) as u32;
            if percent != shown {
                shown = percent;
                let rel = rel.clone();
                cx.update(|cx| set_status(Status::Downloading(rel, percent as f32 / 100.0), cx));
            }
        };
        cx.update(|cx| match res {
            Ok(Some(_)) => {
                let tag = rel.tag.clone();
                set_status(Status::Ready(rel), cx);
                crate::notify::update(&tag, true, cx);
            }
            Ok(None) => set_status(Status::Available(rel), cx),
            Err(e) => {
                set_status(Status::Available(rel), cx);
                let again: Arc<dyn Fn(&mut Window, &mut App)> = Arc::new(|_, cx| download(cx));
                crate::ui::toast_with_action(cx, tf!("Update failed: {0}", format_args!("{e:#}")), Some((t("Try again").into(), again)));
            }
        });
    })
    .detach();
}

/// Stops the download. What is there is kept until the app closes, for when it is asked for again.
pub fn cancel(cx: &mut App) {
    // not taken up again by the next start
    store::kv_set("update_file", "");
    if let Some(u) = cx.try_global::<Updates>() {
        u.cancel.store(true, Ordering::SeqCst);
    }
}

/// Installs the version that was downloaded. The app then opens again.
pub fn install(cx: &mut App) {
    let Status::Ready(rel) = status(cx) else { return };
    let Some(asset) = rel.asset.clone() else { return };
    set_status(Status::Installing(rel.clone()), cx);
    cx.spawn(async move |cx| {
        // checked again: it may have been lying there for days
        let checked = blocking(move || {
            let path = update_dir().join(&asset.name);
            verified(&path, &asset).map(|_| path.clone()).inspect_err(|_| {
                let _ = std::fs::remove_file(&path);
            })
        })
        .await;
        cx.update(|cx| match checked {
            Ok(path) => run_installer(&path, rel, cx),
            Err(e) => {
                set_status(Status::Available(rel), cx);
                toast(cx, tf!("Update failed: {0}", e));
            }
        });
    })
    .detach();
}

fn installer_command(path: &std::path::Path, executable: Option<&std::path::Path>) -> std::process::Command {
    let mut command = std::process::Command::new(path);
    command.args(["/SP-", "/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/CLOSEAPPLICATIONS", "/RESTARTAPPLICATIONS"]);
    if let Some(dir) = executable.and_then(portable_dir) {
        let mut destination = std::ffi::OsString::from("/DIR=");
        destination.push(dir);
        command.arg("/PORTABLEUPDATE=1").arg(destination);
    }
    command
}

fn portable_dir(executable: &std::path::Path) -> Option<&std::path::Path> {
    let dir = executable.parent()?;
    let name = executable.file_name()?.to_str()?;
    let portable = dir.join("bbm-tube.portable").is_file() || dir.join("README.md").is_file();
    (name.eq_ignore_ascii_case("bbm-tube.exe") && portable && dir.join("libmpv-2.dll").is_file()).then_some(dir)
}

fn run_installer(path: &std::path::Path, rel: Release, cx: &mut App) {
    #[cfg(target_os = "linux")]
    {
        let path = path.to_path_buf();
        cx.spawn(async move |cx| {
            let res = blocking(move || linux::install(&path)).await;
            cx.update(|cx| match res {
                Ok(program) => {
                    store::kv_set("update_skip", "");
                    crate::flush_watch_history(cx);
                    linux::reopen(&program);
                    cx.quit();
                }
                Err(e) => {
                    set_status(Status::Ready(rel), cx);
                    toast(cx, tf!("Update failed: {0}", format_args!("{e:#}")));
                }
            });
        })
        .detach();
    }
    #[cfg(not(target_os = "linux"))]
    run_setup(path, rel, cx);
}

#[cfg(target_os = "linux")]
mod linux {
    use super::{Install, appimage};
    use anyhow::{Context as _, Result, anyhow, bail};
    use std::path::{Path, PathBuf};
    use std::process::Command;

    /// Puts the checked download in place and returns what to start.
    pub fn install(new: &Path) -> Result<PathBuf> {
        match Install::current() {
            Install::Deb => {
                // asks for the password in the desktop's own window; apt sees to
                // libraries a new version may need
                let out = Command::new("pkexec")
                    .args(["apt-get", "install", "-y", "-o", "DPkg::Lock::Timeout=120"])
                    .arg(new)
                    .output()
                    .context("pkexec, which asks for your password, isn't installed")?;
                match out.status.code() {
                    Some(0) => Ok(PathBuf::from("/usr/bin/bbm-tube")),
                    Some(126 | 127) => bail!("permission wasn't given"),
                    _ => {
                        let err = String::from_utf8_lossy(&out.stderr);
                        bail!("{}", err.lines().rev().find(|l| l.starts_with("E:")).unwrap_or("apt could not install the package"))
                    }
                }
            }
            Install::AppImage => {
                let current = appimage().ok_or_else(|| anyhow!("the AppImage has moved"))?;
                replace(new, &current)?;
                Ok(current)
            }
            _ => bail!("this copy can't update itself"),
        }
    }

    /// Swaps in the new file in one step: whatever goes wrong, one whole version is left.
    pub fn replace(new: &Path, current: &Path) -> Result<()> {
        use std::os::unix::fs::PermissionsExt;
        let part = current.with_extension("update-part");
        let done = std::fs::copy(new, &part)
            .and_then(|_| std::fs::set_permissions(&part, std::fs::Permissions::from_mode(0o755)))
            .and_then(|_| std::fs::rename(&part, current));
        if done.is_err() {
            let _ = std::fs::remove_file(&part);
        }
        done.with_context(|| format!("can't write to {}", current.display()))
    }

    /// Starts the new version once this one has let go of the profile.
    pub fn reopen(program: &Path) {
        let wait = "while kill -0 \"$1\" 2>/dev/null; do sleep 0.2; done; exec \"$2\"";
        let mut c = Command::new("sh");
        c.args(["-c", wait, "sh", &std::process::id().to_string()]).arg(program);
        // these point into the old AppImage, which is about to be unmounted
        for v in ["APPIMAGE", "APPDIR", "LD_LIBRARY_PATH", "ARGV0"] {
            c.env_remove(v);
        }
        c.stdin(std::process::Stdio::null());
        let _ = c.spawn();
    }
}

#[cfg_attr(target_os = "linux", allow(dead_code))]
fn run_setup(path: &std::path::Path, rel: Release, cx: &mut App) {
    let executable = std::env::current_exe().ok();
    let mut command = installer_command(path, executable.as_deref());
    match command.spawn() {
        Ok(_) => {
            store::kv_set("update_skip", "");
            crate::flush_watch_history(cx);
            cx.quit();
        }
        Err(e) => {
            set_status(Status::Ready(rel), cx);
            toast(cx, tf!("Could not start the installer: {0}", e));
        }
    }
}

/// The changes alone, from a release's Markdown, each as a title and a line about it: the points under
/// "What's new", or every point, or the lines as they are. Who made the app, download tables and other
/// parts of the page don't belong in the update window. The Android app reads them the same way.
pub fn changes(markdown: &str) -> Vec<(String, String)> {
    use regex::Regex;
    use std::sync::LazyLock;
    static CREDIT: LazyLock<Regex> = LazyLock::new(|| {
        Regex::new(r"(?i)(developed|maintained|created|made|built|designed|released|published) (and \w+ )?by|copyright|\u{a9}|not affiliated|star(ring)? the repo").unwrap()
    });
    static LINK: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"\[([^\]]+)\]\([^)]+\)").unwrap());
    static TAG: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"<[^>]+>").unwrap());
    static CUT: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"[^.\d]([:.] +)\S").unwrap());
    let level = |l: &str| l.chars().take_while(|c| *c == '#').count();
    let point = |l: &str| ["- ", "* ", "\u{2022} "].iter().find_map(|m| l.strip_prefix(m)).map(|l| l.trim().to_string()).filter(|l| !l.is_empty());
    let lines: Vec<&str> = markdown.lines().map(str::trim).collect();
    let from = lines.iter().position(|l| l.trim_start_matches('#').trim().to_lowercase().replace('\u{2019}', "'").starts_with("what's new"));
    let part: Vec<&str> = match from {
        None => lines.clone(),
        Some(i) if level(lines[i]) == 0 => lines[i + 1..].iter().copied().take_while(|l| l.is_empty() || point(l).is_some()).collect(),
        Some(i) => lines[i + 1..].iter().copied().take_while(|l| level(l) == 0 || level(l) > level(lines[i])).collect(),
    };
    let mut points: Vec<String> = part.iter().filter_map(|l| point(l)).collect();
    if points.is_empty() {
        points = lines.iter().filter_map(|l| point(l)).collect();
    }
    if points.is_empty() {
        points = lines.iter().filter(|l| !l.is_empty() && !l.starts_with(['#', '|', '<', '>', '-'])).map(|l| l.to_string()).collect();
    }
    points
        .into_iter()
        .filter(|p| !CREDIT.is_match(p))
        .map(|p| {
            let plain = LINK.replace_all(&TAG.replace_all(&p, ""), "$1").replace("**", "").replace('`', "").trim().to_string();
            match CUT.captures(&plain).and_then(|c| c.get(1)).filter(|m| (3..=60).contains(&plain[..m.start()].chars().count())) {
                Some(m) => {
                    let rest = &plain[m.end()..];
                    let first = rest.chars().next().map(|c| c.to_uppercase().collect::<String>()).unwrap_or_default();
                    (plain[..m.start()].to_string(), first + rest.chars().next().map(|c| &rest[c.len_utf8()..]).unwrap_or(""))
                }
                None => (plain, String::new()),
            }
        })
        .filter(|(title, _)| !title.is_empty())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    // not the one of the interface library
    use core::prelude::v1::test;
    use std::io::{BufRead, BufReader, Write};

    /// A server for one file: answers each request with the next of `answers`, given the range asked for.
    fn serve(answers: Vec<fn(&[u8], usize) -> (String, Vec<u8>)>, body: Vec<u8>) -> (String, std::thread::JoinHandle<Vec<usize>>) {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}/f", l.local_addr().unwrap());
        let h = std::thread::spawn(move || {
            answers
                .into_iter()
                .map(|answer| {
                    let (mut c, _) = l.accept().unwrap();
                    let mut from = 0;
                    for line in BufReader::new(c.try_clone().unwrap()).lines().map(Result::unwrap).take_while(|l| !l.is_empty()) {
                        if let Some(r) = line.to_lowercase().strip_prefix("range: bytes=") {
                            from = r.trim_end_matches('-').parse().unwrap();
                        }
                    }
                    let (head, data) = answer(&body, from);
                    let _ = c.write_all(head.as_bytes());
                    let _ = c.write_all(&data);
                    from
                })
                .collect()
        });
        (url, h)
    }

    fn whole(b: &[u8], _: usize) -> (String, Vec<u8>) {
        (format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", b.len()), b.to_vec())
    }
    fn cut(b: &[u8], _: usize) -> (String, Vec<u8>) {
        (whole(b, 0).0, b[..b.len() / 3].to_vec())
    }
    fn rest(b: &[u8], from: usize) -> (String, Vec<u8>) {
        let head = format!("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {from}-{}/{}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", b.len() - 1, b.len(), b.len() - from);
        (head, b[from..].to_vec())
    }
    fn none(_: &[u8], _: usize) -> (String, Vec<u8>) {
        ("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".into(), vec![])
    }

    fn file(name: &str) -> (PathBuf, Vec<u8>, Asset) {
        use sha2::{Digest, Sha256};
        let body: Vec<u8> = (0..600_000u32).map(|i| (i * 7 % 251) as u8).collect();
        let dir = crate::store::data_dir().join(name);
        let _ = std::fs::remove_dir_all(&dir);
        let sha = Sha256::digest(&body).iter().map(|b| format!("{b:02x}")).collect();
        let a = Asset { name: "bbm-tube-setup.exe".into(), url: String::new(), size: body.len() as u64, sha256: Some(sha) };
        (dir, body, a)
    }

    #[test]
    fn a_check_is_tried_again_and_its_failure_explained() {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}/r", l.local_addr().unwrap());
        let h = std::thread::spawn(move || {
            // the first connection is dropped, the second one answered
            drop(l.accept().unwrap());
            let (mut c, _) = l.accept().unwrap();
            for _ in BufReader::new(c.try_clone().unwrap()).lines().map(Result::unwrap).take_while(|l| !l.is_empty()) {}
            c.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n[]").unwrap();
        });
        assert_eq!(http::get_json_patiently(&url).unwrap(), serde_json::json!([]));
        h.join().unwrap();
        assert!(check_failed("HTTP 403").contains("busy"));
        assert!(!check_failed("GET https://api.github.com/x: io: timed out").contains("https"));
    }

    #[test]
    fn a_broken_download_goes_on_where_it_stopped() {
        let (dir, body, mut a) = file("resume test");
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("older-setup.exe"), "old").unwrap();
        let (url, server) = serve(vec![cut, rest], body.clone());
        a.url = url;
        let path = fetch(&dir, &a, &[0, 0], &AtomicBool::new(false), |_| {}).unwrap().unwrap();
        assert_eq!(std::fs::read(&path).unwrap(), body);
        let asked = server.join().unwrap();
        assert_eq!(asked, [0, 200_000]);
        // the older version's file and the part are gone, and the file is found again
        assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 1);
        assert_eq!(Have::of(&dir, &a), Have::All);
        // no server any more: nothing is downloaded a second time
        assert!(fetch(&dir, &a, &[], &AtomicBool::new(false), |_| {}).unwrap().is_some());
        // changed on the disk: not installed
        std::fs::write(&path, vec![0; body.len()]).unwrap();
        assert!(verified(&path, &a).is_err());
        assert_eq!(Have::of(&dir, &a), Have::Nothing);
    }

    #[test]
    fn a_server_that_cant_resume_starts_over() {
        for second in [whole, none] {
            let (dir, body, mut a) = file("restart test");
            let (url, server) = serve(vec![cut, second, whole], body.clone());
            a.url = url;
            let path = fetch(&dir, &a, &[0, 0], &AtomicBool::new(false), |_| {}).unwrap().unwrap();
            assert_eq!(std::fs::read(path).unwrap(), body);
            let _ = std::net::TcpStream::connect(a.url[7..].trim_end_matches("/f")).map(|mut c| c.write_all(b"GET /f HTTP/1.1\r\n\r\n"));
            server.join().unwrap();
        }
    }

    #[test]
    fn a_wrong_file_is_refused_and_a_cancelled_one_kept() {
        let (dir, body, mut a) = file("wrong test");
        let (url, server) = serve(vec![whole, whole], body.iter().map(|b| b ^ 1).collect());
        a.url = url;
        assert!(fetch(&dir, &a, &[0], &AtomicBool::new(false), |_| {}).unwrap_err().to_string().contains("checksum"));
        server.join().unwrap();
        assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 0);

        let (url, server) = serve(vec![whole], body);
        a.url = url;
        let stop = AtomicBool::new(false);
        assert!(fetch(&dir, &a, &[0], &stop, |n| if n > 0 { stop.store(true, Ordering::SeqCst) }).unwrap().is_none());
        drop(server);
        assert_eq!(Have::of(&dir, &a), Have::Part);
        a.sha256 = None;
        assert!(fetch(&dir, &a, &[], &stop, |_| {}).is_err());
    }

    #[test]
    fn only_the_changes_are_listed() {
        let titles = |t: &str| changes(t).into_iter().map(|c| c.0).collect::<Vec<_>>();
        let notes = "# App\r\n## What\u{2019}s New\r\n### Lists\r\n- **Sorting:** by name\r\n### Rings\r\n- Upload rings\r\n## Security\r\n- Signed\r\n\r\nIndependently developed and maintained by **Somebody**.";
        assert_eq!(changes(notes), [("Sorting".to_string(), "By name".to_string()), ("Upload rings".into(), String::new())]);
        assert_eq!(titles("Hello\n* One\n- Two"), ["One", "Two"]);
        assert_eq!(titles("- Works on Windows 10.0 and later"), ["Works on Windows 10.0 and later"]);
        assert_eq!(titles("Fixes\n\nIndependently developed and maintained by **Somebody**."), ["Fixes"]);
        assert!(changes("").is_empty());
    }

    #[test]
    fn portable_update_targets_the_running_copy() {
        let dir = crate::store::data_dir().join("Папка BBM-Tube");
        std::fs::create_dir_all(&dir).unwrap();
        let executable = dir.join("bbm-tube.exe");
        let setup = std::path::Path::new("update-setup.exe");
        std::fs::write(dir.join("libmpv-2.dll"), []).unwrap();
        assert!(!installer_command(setup, Some(&executable)).get_args().any(|arg| arg == "/PORTABLEUPDATE=1"));

        // ZIPs released before the marker shipped include the README.
        std::fs::write(dir.join("README.md"), []).unwrap();
        let command = installer_command(setup, Some(&executable));
        let mut destination = std::ffi::OsString::from("/DIR=");
        destination.push(dir);
        assert!(command.get_args().any(|arg| arg == "/PORTABLEUPDATE=1"));
        assert!(command.get_args().any(|arg| arg == destination));
    }
    #[test]
    fn versions() {
        assert!(is_newer("v0.1.0", "0.1.0-alpha"));
        assert!(is_newer("v0.1.0-beta", "0.1.0-alpha"));
        assert!(is_newer("v0.1.0-alpha.2", "0.1.0-alpha"));
        assert!(is_newer("v0.2.0-alpha", "0.1.0"));
        assert!(!is_newer("v0.1.0-alpha", "0.1.0-alpha"));
        assert!(!is_newer("v0.1.0-alpha", "0.1.0"));
    }

    fn asset(name: &str, repo: &str) -> serde_json::Value {
        serde_json::json!({ "name": name, "browser_download_url": format!("https://github.com/{repo}/releases/download/v1.0.0/{name}"), "size": 5, "digest": format!("sha256:{}", "AB".repeat(32)) })
    }

    #[test]
    fn assets_come_from_this_repo_with_a_checksum() {
        let deb = "bbm-tube_1.0.0_amd64.deb";
        let ok = pick_asset(&[asset(deb, super::REPO)], Install::Deb).unwrap();
        assert_eq!(ok.sha256.as_deref(), Some("ab".repeat(32).as_str()));
        // another repository, or a name that is a path
        assert!(pick_asset(&[asset(deb, "someone/else")], Install::Deb).is_none());
        assert!(pick_asset(&[asset(deb, &format!("{}-fork", super::REPO))], Install::Deb).is_none());
        assert!(pick_asset(&[asset(&format!("bbm-tube/../{deb}"), super::REPO)], Install::Deb).is_none());
    }

    #[test]
    fn each_install_takes_its_own_kind_of_file() {
        let all = ["BBM-Tube-1.0.2-arm64-v8a.apk", "bbm-tube_1.0.2_amd64.deb", "BBM-Tube-1.0.2-x86_64.AppImage", "BBM-Tube-1.0.2-setup.exe"].map(|n| asset(n, super::REPO));
        let name = |kind| pick_asset(&all, kind).unwrap().name;
        assert_eq!(name(Install::Deb), "bbm-tube_1.0.2_amd64.deb");
        assert_eq!(name(Install::AppImage), "BBM-Tube-1.0.2-x86_64.AppImage");
        assert_eq!(name(Install::Windows), "BBM-Tube-1.0.2-setup.exe");
    }

    #[test]
    fn a_release_without_a_file_for_this_system_is_no_update() {
        let release = |tag: &str, files: &[&str], pre: bool| {
            serde_json::json!({ "tag_name": tag, "draft": false, "prerelease": pre, "assets": files.iter().map(|f| asset(f, super::REPO)).collect::<Vec<_>>() })
        };
        let list = [
            release("v1.0.4", &["bbm-tube_1.0.4_amd64.deb"], true),
            release("v1.0.3", &["BBM-Tube-1.0.3-arm64-v8a.apk"], false),
            release("v1.0.2", &["bbm-tube_1.0.2_amd64.deb"], false),
            release("v1.0.1", &["bbm-tube_1.0.1_amd64.deb"], false),
        ];
        assert_eq!(newest_release(&list, "1.0.1", Install::Deb).unwrap().tag, "v1.0.2");
        assert!(newest_release(&list, "1.0.2", Install::Deb).is_none());
        assert!(newest_release(&list, "1.0.1", Install::AppImage).is_none());
    }

    #[cfg(target_os = "linux")]
    #[test]
    fn an_appimage_is_swapped_whole() {
        use std::os::unix::fs::PermissionsExt;
        let dir = crate::store::data_dir().join("swap test");
        std::fs::create_dir_all(&dir).unwrap();
        let (new, current) = (dir.join("new"), dir.join("BBM-Tube.AppImage"));
        std::fs::write(&new, "new").unwrap();
        std::fs::write(&current, "old").unwrap();
        super::linux::replace(&new, &current).unwrap();
        assert_eq!(std::fs::read(&current).unwrap(), b"new");
        assert_eq!(std::fs::metadata(&current).unwrap().permissions().mode() & 0o777, 0o755);
        assert!(super::linux::replace(&dir.join("missing"), &current).is_err());
        assert_eq!(std::fs::read(&current).unwrap(), b"new");
        assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 2);
    }
}
