//! Picture-in-picture: the player in a small always-on-top window that stays
//! visible over other apps.
use crate::player::controller::{KeyboardFeedback, Player, player};
use crate::player::view::PlayerView;
use crate::ui::*;

#[derive(Default)]
pub struct PipWindow(Option<(AnyWindowHandle, Entity<Player>)>);
impl Global for PipWindow {}

/// The PiP window was opened because the main window was minimized (Settings >
/// Player > Automatic picture-in-picture), so the main window coming back closes
/// it again, as in Chrome. One opened by hand stays.
#[derive(Default)]
struct AutoOpened(bool);
impl Global for AutoOpened {}

fn auto_opened(cx: &App) -> bool {
    cx.try_global::<AutoOpened>().is_some_and(|a| a.0)
}

pub struct PipView {
    view: Entity<PlayerView>,
    player: Entity<Player>,
    focus: FocusHandle,
    _bounds: Subscription,
    save_bounds: Option<Task<()>>,
}

/// Where the window was last: its bounds as GPUI gives them and its display, kept
/// across openings and restarts.
const BOUNDS_KEY: &str = "pip_window";
const MIN_SIZE: Size<Pixels> = Size { width: px(256.), height: px(144.) };

/// The three sizes the window has, smallest first.
pub(crate) const SIZES: [(&str, f32); 3] = [("small", 336.), ("medium", 512.), ("large", 800.)];

fn preset(name: &str) -> Size<Pixels> {
    let w = SIZES.iter().find(|(n, _)| *n == name).map_or(SIZES[1].1, |(_, w)| *w);
    size(px(w), px((w * 9. / 16.).round()))
}

/// The size after the one the window is nearest to now.
fn next_size(width: f32) -> &'static str {
    let at = SIZES.iter().enumerate().min_by(|a, b| (a.1.1 - width).abs().total_cmp(&(b.1.1 - width).abs())).map_or(0, |(i, _)| i);
    SIZES[(at + 1) % SIZES.len()].0
}

/// The next window takes its size from Settings and its usual corner again.
pub(crate) fn forget_bounds() {
    crate::store::kv_set(BOUNDS_KEY, "");
}

/// Where the window goes when it changes to `to`: the corner nearest the display's own stays put.
fn resized(b: Bounds<Pixels>, display: Bounds<Pixels>, to: Size<Pixels>) -> Bounds<Pixels> {
    let mid = display.center();
    let keep = |start: Pixels, old: Pixels, new: Pixels, mid: Pixels, lo: Pixels, hi: Pixels| {
        let at = if start + old * 0.5 > mid { start + old - new } else { start };
        at.min(hi - new).max(lo)
    };
    let d = display;
    Bounds::new(
        point(
            keep(b.origin.x, b.size.width, to.width, mid.x, d.origin.x, d.origin.x + d.size.width),
            keep(b.origin.y, b.size.height, to.height, mid.y, d.origin.y, d.origin.y + d.size.height),
        ),
        to,
    )
}

/// Goes to the next of the three sizes and remembers it.
fn cycle_size(window: &mut Window, cx: &mut App) {
    let b = window.bounds();
    let name = next_size(b.size.width.into());
    crate::store::update_settings(|s| s.pip_size = name.into());
    let to = window.display(cx).map_or(Bounds::new(b.origin, preset(name)), |d| resized(b, d.bounds(), preset(name)));
    if to.origin == b.origin {
        window.resize(to.size);
        return;
    }
    #[cfg(windows)]
    {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        #[link(name = "user32")]
        unsafe extern "system" {
            fn GetWindowRect(hwnd: isize, r: *mut [i32; 4]) -> i32;
            fn SetWindowPos(hwnd: isize, after: isize, x: i32, y: i32, w: i32, h: i32, flags: u32) -> i32;
        }
        const SWP_NOZORDER_NOACTIVATE: u32 = 0x0014;
        let scale = window.scale_factor();
        let step = |v: Pixels| (f32::from(v) * scale).round() as i32;
        let (dx, dy) = (step(to.origin.x - b.origin.x), step(to.origin.y - b.origin.y));
        let (dw, dh) = (step(to.size.width - b.size.width), step(to.size.height - b.size.height));
        if let Ok(RawWindowHandle::Win32(w)) = HasWindowHandle::window_handle(window).map(|h| h.as_raw()) {
            let hwnd = w.hwnd.get();
            // later, not here: Windows calls straight back into GPUI, which is busy with this click
            cx.spawn(async move |_| {
                let mut r = [0i32; 4];
                // SAFETY: plain Win32 calls; a handle that is gone by now only makes them fail
                unsafe {
                    if GetWindowRect(hwnd, &mut r) != 0 {
                        SetWindowPos(hwnd, 0, r[0] + dx, r[1] + dy, r[2] - r[0] + dw, r[3] - r[1] + dh, SWP_NOZORDER_NOACTIVATE);
                    }
                }
            })
            .detach();
        }
    }
    #[cfg(not(windows))]
    {
        // other systems can't move a window that is open: it comes back at its new place
        let auto = auto_opened(cx);
        close(window, cx);
        store_bounds(to, window.display(cx).and_then(|d| d.uuid().ok()).map(|id| id.to_string()));
        cx.defer(move |cx| {
            open_pip(cx, true);
            cx.set_global(AutoOpened(auto));
        });
    }
}

fn save_bounds(window: &Window, cx: &App) {
    let b = window.bounds();
    if b.size.width < MIN_SIZE.width || b.size.height < MIN_SIZE.height {
        return;
    }
    store_bounds(b, window.display(cx).and_then(|d| d.uuid().ok()).map(|id| id.to_string()));
}

fn store_bounds(b: Bounds<Pixels>, display: Option<String>) {
    let v = serde_json::json!({
        "x": f32::from(b.origin.x), "y": f32::from(b.origin.y),
        "w": f32::from(b.size.width), "h": f32::from(b.size.height),
        "display": display,
    });
    crate::store::kv_set_later(BOUNDS_KEY, v.to_string());
}

/// The saved place, if its display is still connected and the window's middle
/// is on it.
fn saved_bounds(cx: &App) -> Option<(Bounds<Pixels>, DisplayId)> {
    let v: serde_json::Value = serde_json::from_str(&crate::store::kv_get(BOUNDS_KEY)?).ok()?;
    let f = |k: &str| v.get(k).and_then(|x| x.as_f64()).map(|x| px(x as f32));
    let b = Bounds::new(point(f("x")?, f("y")?), size(f("w")?, f("h")?));
    if b.size.width < MIN_SIZE.width || b.size.height < MIN_SIZE.height {
        return None;
    }
    let display = match v.get("display").and_then(|d| d.as_str()) {
        Some(id) => cx.displays().into_iter().find(|d| d.uuid().is_ok_and(|u| u.to_string() == id))?,
        None => cx.primary_display()?,
    };
    display.bounds().contains(&b.center()).then(|| (b, display.id()))
}

/// The bottom right corner of the primary display.
fn default_bounds(cx: &App) -> Bounds<Pixels> {
    let size = preset(&crate::store::settings_snapshot().pip_size);
    let origin = cx
        .primary_display()
        .map(|d| {
            let b = d.bounds();
            point(
                b.origin.x + b.size.width - size.width - px(24.),
                b.origin.y + b.size.height - size.height - px(72.),
            )
        })
        .unwrap_or(point(px(80.), px(80.)));
    Bounds::new(origin, size)
}

pub fn handle(cx: &App) -> Option<AnyWindowHandle> {
    cx.try_global::<PipWindow>().and_then(|p| p.0.as_ref().map(|(handle, _)| *handle))
}

/// The main app window: any open window that isn't the picture-in-picture one.
/// Works while the app is minimized, hidden to the tray or behind another app,
/// when `cx.active_window()` is `None`.
pub fn main_window(cx: &App) -> Option<AnyWindowHandle> {
    let pip = handle(cx);
    cx.windows().into_iter().find(|w| Some(*w) != pip)
}

pub(crate) fn owner(cx: &App) -> Option<Entity<Player>> {
    cx.try_global::<PipWindow>().and_then(|p| p.0.as_ref().map(|(_, player)| player.clone()))
}

pub fn open(cx: &mut App) {
    open_pip(cx, true);
}

/// Automatic picture-in-picture: the player that moves to a PiP window when the
/// main window is minimized now (a video with a picture plays, no PiP window yet),
/// which the caller must leave playing.
pub(crate) fn auto_pip_player(cx: &App) -> Option<Entity<Player>> {
    if !crate::store::settings_snapshot().auto_pip || handle(cx).is_some() {
        return None;
    }
    let active = player(cx);
    let p = active.read(cx);
    (p.video.is_some() && !p.paused && !p.audio_only).then(|| active.clone())
}

/// The main window was minimized (`minimized`) or shown again. Minimizing opens
/// PiP when [`auto_pip_player`] has one, without taking the focus; showing the
/// window again closes a PiP window opened this way. Only minimizing counts, not
/// switching to another app, as in Chrome.
pub(crate) fn main_window_minimized(minimized: bool, cx: &mut App) {
    if !minimized {
        if auto_opened(cx) {
            if let Some(h) = handle(cx) {
                let _ = h.update(cx, |_, window, cx| close(window, cx));
            }
        }
        return;
    }
    if auto_pip_player(cx).is_none() {
        return;
    }
    open_pip(cx, false);
    if handle(cx).is_some() {
        cx.set_global(AutoOpened(true));
    }
}

fn open_pip(cx: &mut App, take_focus: bool) {
    cx.set_global(AutoOpened(false));
    let active = player(cx);
    if let Some(h) = handle(cx) {
        if owner(cx).as_ref() == Some(&active) {
            if !take_focus || h.update(cx, |_, window, _| window.activate_window()).is_ok() { return; }
        } else {
            let _ = h.update(cx, |_, window, cx| close(window, cx));
        }
    }
    let (bounds, display_id) = match saved_bounds(cx) {
        Some((b, display)) => (b, Some(display)),
        None => (default_bounds(cx), None),
    };
    let opts = WindowOptions {
        window_bounds: Some(WindowBounds::Windowed(bounds)),
        display_id,
        titlebar: None,
        kind: WindowKind::PopUp,
        // Windows gives this kind of window no edges to drag, only a dead strip along the top;
        // `grips` does the resizing there
        is_resizable: !cfg!(windows),
        is_minimizable: false,
        // opened automatically, the app the user switched to keeps the focus
        focus: take_focus,
        window_min_size: Some(MIN_SIZE),
        // never the active window on macOS (see focus), which GPUI otherwise limits to ~30 fps
        inactive_frame_interval: None,
        // no 30 fps cap in the "power-saver" profile either (see main.rs)
        low_power_frame_interval: None,
        ..Default::default()
    };
    let res = gpui_kit::open_window(opts, cx, |window, cx| {
        // Some Windows backends only keep a popup above its owner.
        // Promote just this native PiP after GPUI finishes creating it.
        #[cfg(windows)]
        {
            use raw_window_handle::{HasWindowHandle, RawWindowHandle};
            #[link(name = "user32")]
            unsafe extern "system" {
                fn SetWindowPos(hwnd: isize, after: isize, x: i32, y: i32, w: i32, h: i32, flags: u32) -> i32;
            }
            if let Ok(RawWindowHandle::Win32(w)) = HasWindowHandle::window_handle(&*window).map(|h| h.as_raw()) {
                let hwnd = w.hwnd.get();
                cx.spawn(async move |_| {
                    // SAFETY: HWND_TOPMOST, no move, resize or focus change.
                    unsafe { SetWindowPos(hwnd, -1, 0, 0, 0, 0, 0x0013); }
                }).detach();
            }
        }
        let pl = active.clone();
        let view = cx.new(|cx| {
            let mut v = PlayerView::new(pl.clone(), false, cx);
            v.pip = true;
            v
        });
        let focus = cx.focus_handle();
        window.focus(&focus, cx);
        cx.new(|cx| {
            // saved a moment after the user stops moving or resizing it (not on every
            // step of a drag), and on close
            let _bounds = cx.observe_window_bounds(window, |this: &mut PipView, window, cx| {
                this.save_bounds = Some(cx.spawn_in(window, async move |_, cx| {
                    cx.background_executor().timer(std::time::Duration::from_millis(300)).await;
                    let _ = cx.update(|window, cx| save_bounds(window, cx));
                }));
            });
            PipView { view, player: pl, focus, _bounds, save_bounds: None }
        })
    });
    match res {
        Ok((h, _)) => {
            cx.set_global(PipWindow(Some((h, active.clone()))));
            let _ = h.update(cx, |_, window, cx| {
                crate::idle_inhibit::set_pip_window(cx, Some(window));
            });
            active.update(cx, |p, cx| p.set_in_pip(true, cx));
        }
        Err(e) => toast(cx, crate::ui::friendly_error(&e.to_string())),
    }
    cx.refresh_windows();
}

pub fn close(window: &mut Window, cx: &mut App) {
    save_bounds(window, cx);
    clear(cx);
    window.remove_window();
    cx.refresh_windows();
}

fn clear(cx: &mut App) {
    let previous = owner(cx);
    cx.set_global(PipWindow(None));
    cx.set_global(AutoOpened(false));
    if let Some(previous) = previous {
        previous.update(cx, |p, cx| p.set_in_pip(false, cx));
    }
    crate::idle_inhibit::set_pip_window(cx, None);
    player(cx).update(cx, |p, cx| p.refresh_idle_guard(cx));
}

/// Starts moving the window under the pointer, as if its title bar was pressed.
/// GPUI's Windows backend has no `start_window_move`, so Windows asks the
/// system directly. The request is posted, not sent: the system's move loop
/// must start from the message loop, not inside this event handler (it calls
/// back into GPUI, which is busy handling the event).
pub(crate) fn begin_window_move(window: &Window) {
    #[cfg(windows)]
    {
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        #[repr(C)]
        struct Pt {
            x: i32,
            y: i32,
        }
        #[link(name = "user32")]
        unsafe extern "system" {
            fn ReleaseCapture() -> i32;
            fn GetCursorPos(p: *mut Pt) -> i32;
            fn PostMessageW(hwnd: isize, msg: u32, wparam: usize, lparam: isize) -> i32;
        }
        const WM_NCLBUTTONDOWN: u32 = 0x00A1;
        const HTCAPTION: usize = 2;
        if let Ok(h) = HasWindowHandle::window_handle(window) {
            if let RawWindowHandle::Win32(w) = h.as_raw() {
                // SAFETY: plain Win32 calls on a live window owned by this process
                unsafe {
                    let mut p = Pt { x: 0, y: 0 };
                    GetCursorPos(&mut p);
                    let lparam = ((p.y as u16 as isize) << 16) | (p.x as u16 as isize);
                    ReleaseCapture();
                    PostMessageW(w.hwnd.get(), WM_NCLBUTTONDOWN, HTCAPTION, lparam);
                }
            }
        }
    }
    #[cfg(not(windows))]
    if !drag::begin(None, window) {
        window.start_window_move();
    }
}

/// Dragging the window's edges and corners. The systems do this for windows with a frame, which this one
/// has not: Windows and X11 are told the new place on every step, Wayland resizes by itself.
mod drag {
    use super::MIN_SIZE;
    use gpui_kit::*;
    use std::cell::{Cell, RefCell};

    /// Left, top, width and height in the screen's own pixels.
    pub(super) type Rect = [i32; 4];

    #[derive(Clone, Copy)]
    struct Grab {
        /// `None` moves the window.
        edge: Option<ResizeEdge>,
        handle: isize,
        pointer: (i32, i32),
        start: Rect,
        min: (i32, i32),
        max: (i32, i32),
    }

    thread_local! {
        static GRAB: RefCell<Option<Grab>> = const { RefCell::new(None) };
        static PENDING: Cell<Option<(isize, Rect)>> = const { Cell::new(None) };
    }

    /// Where the window goes when `edge` was dragged by `d`. It keeps its shape unless `free`; the opposite
    /// edge stays where it is.
    pub(super) fn dragged(start: Rect, edge: ResizeEdge, d: (i32, i32), free: bool, min: (i32, i32), max: (i32, i32)) -> Rect {
        use ResizeEdge::*;
        let sx = match edge { Left | TopLeft | BottomLeft => -1, Right | TopRight | BottomRight => 1, _ => 0 };
        let sy = match edge { Top | TopLeft | TopRight => -1, Bottom | BottomLeft | BottomRight => 1, _ => 0 };
        let [x, y, w0, h0] = start;
        let (fw, fh) = (w0.max(1) as f32, h0.max(1) as f32);
        let (w, h) = ((w0 + sx * d.0) as f32, (h0 + sy * d.1) as f32);
        let (w, h) = if free {
            (w.clamp(min.0 as f32, max.0.max(min.0) as f32), h.clamp(min.1 as f32, max.1.max(min.1) as f32))
        } else {
            let k = match (sx, sy) { (0, _) => h / fh, (_, 0) => w / fw, _ => (w / fw).max(h / fh) };
            let least = (min.0 as f32 / fw).max(min.1 as f32 / fh);
            let most = (max.0 as f32 / fw).min(max.1 as f32 / fh).max(least);
            let k = k.clamp(least, most);
            (fw * k, fh * k)
        };
        let (w, h) = (w.round() as i32, h.round() as i32);
        [if sx < 0 { x + w0 - w } else { x }, if sy < 0 { y + h0 - h } else { y }, w, h]
    }

    /// False where the system has to do it.
    pub(super) fn begin(edge: Option<ResizeEdge>, window: &Window) -> bool {
        let Some(handle) = native::handle(window) else { return false };
        let (Some(pointer), Some(start)) = (native::pointer(), native::rect(handle)) else { return false };
        let px_of = |s: Size<Pixels>| {
            let k = window.scale_factor();
            ((f32::from(s.width) * k).round() as i32, (f32::from(s.height) * k).round() as i32)
        };
        GRAB.set(Some(Grab { edge, handle, pointer, start, min: px_of(MIN_SIZE), max: native::screen(handle).unwrap_or((i32::MAX / 4, i32::MAX / 4)) }));
        true
    }

    pub(super) fn active() -> bool {
        GRAB.with_borrow(|g| g.is_some())
    }

    pub(super) fn end() {
        GRAB.set(None);
    }

    /// The pointer moved while the button is held.
    pub(super) fn step(free: bool, cx: &mut App) {
        let Some(g) = GRAB.with_borrow(|g| *g) else { return };
        let Some(p) = native::pointer() else { return };
        let d = (p.0 - g.pointer.0, p.1 - g.pointer.1);
        let to = match g.edge {
            Some(edge) => dragged(g.start, edge, d, free, g.min, g.max),
            None => [g.start[0] + d.0, g.start[1] + d.1, g.start[2], g.start[3]],
        };
        // Later, not here: Windows calls straight back into GPUI, which is busy with this event.
        // Steps that arrive in between are one.
        if PENDING.replace(Some((g.handle, to))).is_none() {
            cx.spawn(async move |_| {
                if let Some((handle, to)) = PENDING.take() {
                    native::place(handle, to);
                }
            })
            .detach();
        }
    }

    #[cfg(windows)]
    pub(super) mod native {
        use super::Rect;
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};

        #[repr(C)]
        struct Info { size: u32, monitor: [i32; 4], work: [i32; 4], flags: u32 }
        #[link(name = "user32")]
        unsafe extern "system" {
            fn GetCursorPos(p: *mut [i32; 2]) -> i32;
            fn GetWindowRect(hwnd: isize, r: *mut [i32; 4]) -> i32;
            fn MonitorFromWindow(hwnd: isize, flags: u32) -> isize;
            fn GetMonitorInfoW(monitor: isize, info: *mut Info) -> i32;
            fn SetWindowPos(hwnd: isize, after: isize, x: i32, y: i32, w: i32, h: i32, flags: u32) -> i32;
        }

        pub fn handle(window: &gpui_kit::Window) -> Option<isize> {
            match HasWindowHandle::window_handle(window).ok()?.as_raw() {
                RawWindowHandle::Win32(w) => Some(w.hwnd.get()),
                _ => None,
            }
        }

        // SAFETY, all of these: plain Win32 calls with room for what they write; a handle that is
        // gone by now only makes them fail.
        pub fn pointer() -> Option<(i32, i32)> {
            let mut p = [0; 2];
            (unsafe { GetCursorPos(&mut p) } != 0).then_some((p[0], p[1]))
        }

        pub fn rect(hwnd: isize) -> Option<Rect> {
            let mut r = [0; 4];
            (unsafe { GetWindowRect(hwnd, &mut r) } != 0).then(|| [r[0], r[1], r[2] - r[0], r[3] - r[1]])
        }

        pub fn screen(hwnd: isize) -> Option<(i32, i32)> {
            let mut i = Info { size: size_of::<Info>() as u32, monitor: [0; 4], work: [0; 4], flags: 0 };
            (unsafe { GetMonitorInfoW(MonitorFromWindow(hwnd, 2), &mut i) } != 0).then(|| (i.work[2] - i.work[0], i.work[3] - i.work[1]))
        }

        pub fn place(hwnd: isize, [x, y, w, h]: Rect) {
            const SWP_NOZORDER_NOACTIVATE: u32 = 0x0014;
            unsafe { SetWindowPos(hwnd, 0, x, y, w, h, SWP_NOZORDER_NOACTIVATE) };
        }
    }

    #[cfg(target_os = "linux")]
    mod native {
        use super::Rect;
        use raw_window_handle::{HasWindowHandle, RawWindowHandle};
        use x11rb::connection::Connection as _;
        use x11rb::protocol::xproto::{ConfigureWindowAux, ConnectionExt as _};
        use x11rb::rust_connection::RustConnection;

        thread_local! {
            static X: Option<(RustConnection, usize)> = x11rb::connect(None).ok();
        }

        fn with<T>(f: impl FnOnce(&RustConnection, usize) -> Option<T>) -> Option<T> {
            X.with(|x| x.as_ref().and_then(|(c, n)| f(c, *n)))
        }

        pub fn handle(window: &gpui_kit::Window) -> Option<isize> {
            match HasWindowHandle::window_handle(window).ok()?.as_raw() {
                RawWindowHandle::Xcb(w) => Some(w.window.get() as isize),
                RawWindowHandle::Xlib(w) => Some(w.window as isize),
                _ => None,
            }
        }

        pub fn pointer() -> Option<(i32, i32)> {
            with(|c, n| {
                let p = c.query_pointer(c.setup().roots[n].root).ok()?.reply().ok()?;
                Some((p.root_x as i32, p.root_y as i32))
            })
        }

        pub fn rect(window: isize) -> Option<Rect> {
            with(|c, n| {
                let g = c.get_geometry(window as u32).ok()?.reply().ok()?;
                let at = c.translate_coordinates(window as u32, c.setup().roots[n].root, 0, 0).ok()?.reply().ok()?;
                Some([at.dst_x as i32, at.dst_y as i32, g.width as i32, g.height as i32])
            })
        }

        pub fn screen(_: isize) -> Option<(i32, i32)> {
            with(|c, n| {
                let s = &c.setup().roots[n];
                Some((s.width_in_pixels as i32, s.height_in_pixels as i32))
            })
        }

        pub fn place(window: isize, [x, y, w, h]: Rect) {
            with(|c, _| {
                c.configure_window(window as u32, &ConfigureWindowAux::new().x(x).y(y).width(w as u32).height(h as u32)).ok()?;
                c.flush().ok()
            });
        }
    }

    #[cfg(not(any(windows, target_os = "linux")))]
    mod native {
        use super::Rect;
        pub fn handle(_: &gpui_kit::Window) -> Option<isize> { None }
        pub fn pointer() -> Option<(i32, i32)> { None }
        pub fn rect(_: isize) -> Option<Rect> { None }
        pub fn screen(_: isize) -> Option<(i32, i32)> { None }
        pub fn place(_: isize, _: Rect) {}
    }
}

/// The edges and corners to drag, over everything else, with a mark in each corner while the pointer is on
/// the window.
fn grips() -> impl IntoElement {
    use ResizeEdge::*;
    const EDGE: Pixels = px(6.);
    const CORNER: Pixels = px(14.);
    let grip = |edge: ResizeEdge| {
        let d = div().id(("pip-grip", edge as usize)).absolute().on_mouse_down(MouseButton::Left, move |_, window, cx| {
            cx.stop_propagation();
            if !drag::begin(Some(edge), window) {
                window.start_window_resize(edge);
            }
        });
        let mark = || div().absolute().size(px(11.)).border_color(hsla(0., 0., 1., 0.75)).invisible().group_hover("pip", |s| s.visible());
        match edge {
            Top => d.top_0().left(CORNER).right(CORNER).h(EDGE).cursor(CursorStyle::ResizeUpDown),
            Bottom => d.bottom_0().left(CORNER).right(CORNER).h(EDGE).cursor(CursorStyle::ResizeUpDown),
            Left => d.left_0().top(CORNER).bottom(CORNER).w(EDGE).cursor(CursorStyle::ResizeLeftRight),
            Right => d.right_0().top(CORNER).bottom(CORNER).w(EDGE).cursor(CursorStyle::ResizeLeftRight),
            TopLeft => d.top_0().left_0().size(CORNER).cursor(CursorStyle::ResizeUpLeftDownRight).child(mark().top(px(3.)).left(px(3.)).border_t_2().border_l_2().rounded_tl(px(6.))),
            TopRight => d.top_0().right_0().size(CORNER).cursor(CursorStyle::ResizeUpRightDownLeft).child(mark().top(px(3.)).right(px(3.)).border_t_2().border_r_2().rounded_tr(px(6.))),
            BottomLeft => d.bottom_0().left_0().size(CORNER).cursor(CursorStyle::ResizeUpRightDownLeft).child(mark().bottom(px(3.)).left(px(3.)).border_b_2().border_l_2().rounded_bl(px(6.))),
            BottomRight => d.bottom_0().right_0().size(CORNER).cursor(CursorStyle::ResizeUpLeftDownRight).child(mark().bottom(px(3.)).right(px(3.)).border_b_2().border_r_2().rounded_br(px(6.))),
        }
    };
    // the pointer runs ahead of the edge it drags, so moves count wherever they are
    let follow = canvas(
        |_, _, _| {},
        |_, _, window, _| {
            window.on_mouse_event(|ev: &MouseMoveEvent, phase, _, cx| {
                if phase != DispatchPhase::Capture || !drag::active() {
                    return;
                }
                if ev.pressed_button == Some(MouseButton::Left) {
                    drag::step(ev.modifiers.shift, cx);
                    cx.stop_propagation();
                } else {
                    drag::end();
                }
            });
            window.on_mouse_event(|_: &MouseUpEvent, phase, _, _| {
                if phase == DispatchPhase::Capture {
                    drag::end();
                }
            });
        },
    )
    .absolute()
    .size_full();
    div().absolute().inset_0().child(follow).children([Top, Bottom, Left, Right, TopLeft, TopRight, BottomLeft, BottomRight].map(grip))
}

/// The PiP window was closed some other way (e.g. Alt+F4): forget it so the
/// main window shows the video again.
pub fn window_closed(id: WindowId, cx: &mut App) {
    if handle(cx).is_some_and(|h| h.window_id() == id) {
        clear(cx);
        cx.refresh_windows();
    }
}

/// What the main window shows where the player sits: the video, or while
/// the PiP window plays it, a placeholder (like YouTube) so the picture
/// isn't drawn twice.
pub(super) fn main_surface(view: &Entity<PlayerView>, cx: &App) -> super::slot::SlotFollower {
    let content = if handle(cx).is_some() {
        placeholder().into_any_element()
    } else {
        view.clone().into_any_element()
    };
    super::slot::SlotFollower::new(cx, content)
}

fn placeholder() -> impl IntoElement {
    div()
        .size_full()
        .bg(black())
        .text_color(white())
        .flex()
        .flex_col()
        .items_center()
        .justify_center()
        .gap_3()
        .child(icon("picture-in-picture").size_8().text_color(white()))
        .child(crate::i18n::t("Playing in picture-in-picture").to_string())
        .child(
            div()
                .id("return-from-pip")
                .px_4()
                .py_2()
                .rounded_full()
                .bg(hsla(0., 0., 1., 0.15))
                .hover(|s| s.bg(hsla(0., 0., 1., 0.25)))
                .cursor_pointer()
                .text_sm()
                .child(crate::i18n::t("Return to player").to_string())
                .on_click(|_, _, cx| {
                    if let Some(h) = handle(cx) {
                        let _ = h.update(cx, |_, window, cx| close(window, cx));
                    }
                }),
        )
}

/// A small button in the strip along the top.
fn strip_button(id: &'static str, glyph: &str, tip: &'static str) -> Stateful<Div> {
    div()
        .id(id)
        .flex()
        .items_center()
        .justify_center()
        .size(px(28.))
        .mx(px(2.))
        .rounded_full()
        .map(crate::player::view::glass)
        .cursor_pointer()
        .hover(|s| s.bg(hsla(0., 0., 1., 0.24)))
        .tooltip(move |window, cx| component::tooltip::Tooltip::new(crate::i18n::t(tip)).build(window, cx))
        .child(icon(glyph).size_4().text_color(white()))
}

impl PipView {
    /// The main window's playback keys, for when the PiP window has the focus.
    fn on_key(&mut self, ev: &KeyDownEvent, window: &mut Window, cx: &mut Context<Self>) {
        let m = &ev.keystroke.modifiers;
        if m.control || m.platform || m.alt {
            return;
        }
        let k = super::app::shortcut_key(&ev.keystroke.key);
        if k == "escape" {
            close(window, cx);
            return;
        }
        if k == "s" && !m.shift {
            if !ev.is_held {
                cycle_size(window, cx);
            }
            return;
        }
        let key = match ev.keystroke.key_char.as_deref() {
            Some(c @ ("-" | "+" | "<" | ">")) => c,
            _ => k,
        };
        let step = crate::store::settings_snapshot().seek_step;
        let handled = self.player.update(cx, |pl, cx| {
            if pl.video.is_none() {
                return false;
            }
            match (key, m.shift) {
                ("space", _) | ("k", false) => {
                    if !ev.is_held {
                        pl.toggle_pause_with_feedback(cx);
                    }
                }
                ("j", false) => pl.seek_by_with_feedback(-10.0, cx),
                ("l", false) => pl.seek_by_with_feedback(10.0, cx),
                ("left" | "right", _) => pl.seek_by_with_feedback(if key == "left" { -step } else { step }, cx),
                ("up" | "down", _) => {
                    pl.set_volume(pl.volume + if key == "up" { 5.0 } else { -5.0 });
                    pl.show_keyboard_feedback(KeyboardFeedback::Volume(pl.volume), cx);
                }
                ("m", false) => pl.toggle_mute_with_feedback(cx),
                ("," | "." | "=", true) | ("<" | ">" | "-" | "+", _) => {
                    pl.step_speed_with_feedback(matches!(key, "." | "=" | ">" | "+"), cx);
                }
                _ => return false,
            }
            cx.notify();
            true
        });
        if handled {
            cx.stop_propagation();
        }
    }
}

impl Render for PipView {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        // the player's right-click menu opens here, at the pointer (#280)
        let menu = crate::ui::app::menu_element(window, cx);
        div()
            .id("pip")
            .group("pip")
            .track_focus(&self.focus)
            .on_key_down(cx.listener(Self::on_key))
            .on_mouse_down(MouseButton::Left, cx.listener(|this, _, window, cx| window.focus(&this.focus, cx)))
            .relative()
            .size_full()
            .bg(black())
            .child(self.view.clone())
            // top strip: the mini player's expand button, drag to move, close button
            .child(
                div()
                    .absolute()
                    .top_0()
                    .left_0()
                    .right_0()
                    .h(px(34.))
                    .flex()
                    .items_center()
                    .justify_end()
                    // Make return and resize discoverable without a mouse.
                    .bg(linear_gradient(
                        180.,
                        linear_color_stop(hsla(0., 0., 0., 0.6), 0.),
                        linear_color_stop(hsla(0., 0., 0., 0.), 1.),
                    ))
                    .child(div().ml_1().child(crate::player::view::expand_button(self.player.clone())))
                    .child(strip_button("pip-stop", "stop-fill", "Stop and close").on_click(cx.listener(|this, _, window, cx| {
                        cx.stop_propagation();
                        this.player.update(cx, |p, cx| p.stop(cx));
                        close(window, cx);
                    })))
                    .child(
                        div()
                            .id("pip-drag")
                            .flex_1()
                            // below the edge that resizes
                            .mt(px(6.))
                            .h(px(28.))
                            .window_control_area(WindowControlArea::Drag),
                    )
                    .child(
                        div()
                            .id("pip-size")
                            .flex()
                            .items_center()
                            .justify_center()
                            .size(px(28.))
                            .mx(px(2.))
                            .rounded_full()
                            .map(crate::player::view::glass)
                            .cursor_pointer()
                            .hover(|s| s.bg(hsla(0., 0., 1., 0.24)))
                            .tooltip(|window, cx| component::tooltip::Tooltip::new(crate::i18n::t("Next size")).build(window, cx))
                            .child(icon("scaling").size_4().text_color(white()))
                            .on_click(|_, window, cx| {
                                cx.stop_propagation();
                                cycle_size(window, cx);
                            }),
                    )
                    .child(
                        div()
                            .id("pip-close")
                            .flex()
                            .items_center()
                            .justify_center()
                            .size(px(28.))
                            .mx(px(2.))
                            .rounded_full()
                            .map(crate::player::view::glass)
                            .cursor_pointer()
                            .hover(|s| s.bg(hsla(0., 0., 1., 0.24)))
                            .child(icon("x").size_4().text_color(white()))
                            .on_click(|_, window, cx| {
                                cx.stop_propagation();
                                close(window, cx);
                            }),
                    ),
            )
            .child(grips())
            .children(menu)
    }
}

#[cfg(test)]
mod size_tests {
    use super::{MIN_SIZE, next_size, preset, resized};
    use gpui_kit::{Bounds, Pixels, point, px, size};

    fn b(x: f32, y: f32, w: f32, h: f32) -> Bounds<Pixels> {
        Bounds::new(point(px(x), px(y)), size(px(w), px(h)))
    }

    #[test]
    fn three_sizes_go_round_from_any_width() {
        assert_eq!(next_size(336.), "medium");
        assert_eq!(next_size(500.), "large");
        assert_eq!(next_size(2000.), "small");
        assert!(preset("small").width < preset("medium").width && preset("medium").width < preset("large").width);
        assert!(preset("small").width >= MIN_SIZE.width && preset("small").height >= MIN_SIZE.height);
        assert_eq!(preset("an old value"), preset("medium"));
    }

    #[test]
    fn the_nearest_corner_stays_and_nothing_leaves_the_display() {
        let screen = b(0., 0., 1920., 1080.);
        let grown = resized(b(1560., 819., 336., 189.), screen, preset("large"));
        assert_eq!((grown.right(), grown.bottom()), (px(1896.), px(1008.)));
        assert_eq!(resized(b(20., 30., 336., 189.), screen, preset("large")).origin, point(px(20.), px(30.)));
        let small = b(0., 0., 1024., 600.);
        let r = resized(b(400., 300., 512., 288.), small, preset("large"));
        assert!(r.left() >= px(0.) && r.right() <= px(1024.) && r.top() >= px(0.) && r.bottom() <= px(600.));
    }

    #[test]
    fn dragging_keeps_the_shape_and_the_opposite_corner() {
        use super::drag::dragged;
        use gpui_kit::ResizeEdge::*;
        let (start, min, max) = ([1000, 500, 512, 288], (256, 144), (1920, 1080));
        assert_eq!(dragged(start, BottomRight, (128, 0), false, min, max), [1000, 500, 640, 360]);
        assert_eq!(dragged(start, TopLeft, (-128, -72), false, min, max), [872, 428, 640, 360]);
        assert_eq!(dragged(start, Right, (-128, 40), false, min, max), [1000, 500, 384, 216]);
        assert_eq!(dragged(start, Top, (99, 72), false, min, max), [1000, 572, 384, 216]);
        // no smaller than the smallest, no larger than the screen
        assert_eq!(dragged(start, BottomLeft, (900, -900), false, min, max), [1256, 500, 256, 144]);
        assert_eq!(dragged(start, BottomRight, (9000, 9000), false, min, max), [1000, 500, 1920, 1080]);
        // Shift changes the shape
        assert_eq!(dragged(start, BottomRight, (100, -50), true, min, max), [1000, 500, 612, 238]);
    }

    #[cfg(windows)]
    #[test]
    fn windows_takes_the_new_place() {
        use super::drag::native::{place, rect, screen};
        #[link(name = "user32")]
        unsafe extern "system" {
            fn CreateWindowExA(ex: u32, class: *const u8, name: *const u8, style: u32, x: i32, y: i32, w: i32, h: i32, parent: isize, menu: isize, instance: isize, data: isize) -> isize;
            fn DestroyWindow(hwnd: isize) -> i32;
        }
        // SAFETY: a plain hidden pop-up window without a frame, as the small window is
        let hwnd = unsafe { CreateWindowExA(0x88, c"STATIC".as_ptr().cast(), c"t".as_ptr().cast(), 0x8000_0000, 10, 20, 512, 288, 0, 0, 0, 0) };
        assert_ne!(hwnd, 0);
        place(hwnd, [30, 40, 640, 360]);
        assert_eq!(rect(hwnd), Some([30, 40, 640, 360]));
        assert!(screen(hwnd).is_some_and(|(w, h)| w > 0 && h > 0));
        unsafe { DestroyWindow(hwnd) };
    }
}
