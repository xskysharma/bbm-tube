pub mod app;
pub mod app_icon;
pub mod cards;
pub(crate) mod history;
pub mod image_cache;
pub mod liquid;
pub mod music;
pub mod pages;
pub mod pip;
pub mod slot;
pub mod transcript_menu;
pub mod undo;
#[cfg(any(target_os = "linux", target_os = "windows"))]
mod topbar_drag;
pub mod widgets;

use gpui_kit::*;
pub use gpui_kit::prelude::*;
use std::sync::Arc;

// ───────────────────────── palette ─────────────────────────

#[derive(Clone, Copy)]
pub struct Pal {
    pub dark: bool,
    pub bg: Hsla,
    /// Bars and panes that lie on the window itself: clear with the glass theme
    pub pane: Hsla,
    /// Far end of the window's background gradient; the same as `bg` without the glass theme
    pub glow: Hsla,
    pub surface: Hsla,
    pub surface2: Hsla,
    pub hover: Hsla,
    pub border: Hsla,
    pub text: Hsla,
    pub text2: Hsla,
    pub text3: Hsla,
    pub accent: Hsla,
    /// The other end of the accent's gradients: a neighbouring hue, a little softer
    pub accent2: Hsla,
    /// The accent where text stands on it: both ends of its gradient, deep or bright enough for `on_accent`
    pub fill: Hsla,
    pub fill2: Hsla,
    /// The accent for the icon of the chosen place
    pub tint: Hsla,
    /// Strength of the light in the accent colour behind the page; 0 without the glass theme
    pub light: f32,
    /// Text and icons on the accent colour: black or white, whichever reads better
    pub on_accent: Hsla,
    pub link: Hsla,
    pub chip: Hsla,
    pub chip_active_bg: Hsla,
    pub chip_active_fg: Hsla,
    /// youtube.com's green for the "Members only" label
    pub members: Hsla,
}

impl Global for Pal {}

impl Pal {
    /// A button while it's held down: a step past `hover`, like youtube.com's
    /// press feedback.
    pub fn pressed(&self) -> Hsla {
        if self.dark { rgb(0x4a4a4a).into() } else { rgb(0xd4d4d4).into() }
    }

    /// The colours of the glass theme: see-through cards with a light edge, over a soft
    /// gradient in the accent colour. Menus and fields stay solid, so text on them is
    /// readable whatever lies behind.
    pub fn glass(self, look: &str) -> Self {
        self.glass_lit(look, 1.)
    }

    /// `strength`: how much of the accent's light falls on the page, up to 1.
    fn glass_lit(mut self, look: &str, strength: f32) -> Self {
        let (card, menu, light) = match look {
            "clear" => (0.09, 0.965, 0.23),
            "solid" => (0.055, 1., 0.10),
            _ => (0.08, 0.985, 0.20),
        };
        // a bright accent such as yellow or white lights the page less, or text would sink into it
        let light = light * (1. - 0.7 * luminance(self.accent)) * strength;
        self.light = light;
        let clear = |o: f32| if self.dark { hsla(0., 0., 1., o) } else { hsla(0., 0., 1., 0.45 + o) };
        self.bg = if self.dark { rgb(0x101014).into() } else { rgb(0xf7f7fa).into() };
        self.pane = hsla(0., 0., 0., 0.);
        self.glow = self.bg.blend(self.accent.opacity(light * 0.8));
        self.surface = clear(card);
        self.chip = clear(card + 0.03);
        self.surface2 = self.surface2.blend(self.accent.opacity(0.05)).opacity(menu);
        self.hover = if self.dark { hsla(0., 0., 1., 0.145) } else { hsla(0., 0., 0., 0.09) };
        self.border = if self.dark { hsla(0., 0., 1., 0.15) } else { hsla(0., 0., 0., 0.12) };
        self.text2 = if self.dark { rgb(0xd2d2d8).into() } else { rgb(0x46464c).into() };
        self.text3 = if self.dark { rgb(0xaeaeb6).into() } else { rgb(0x5c5c64).into() };
        self
    }

    /// What the window is painted with.
    pub fn backdrop(&self) -> Background {
        linear_gradient(200., linear_color_stop(self.glow, 0.), linear_color_stop(self.bg, 0.75))
    }

    pub fn from_settings(dark: bool, s: &crate::store::Settings) -> Self {
        let p = Self::new(dark, s.accent).tinted();
        if !s.glass_theme {
            return p.legible();
        }
        // an orange or yellow accent dims its light until white text is clear on the brightest spot
        let mut strength = 1.;
        loop {
            let lit = p.glass_lit(&s.glass_look, strength).legible();
            if strength < 0.2 || lit.clear() {
                return lit;
            }
            strength *= 0.94;
        }
    }

    /// The lit edge of a pane of glass.
    pub fn rim(&self) -> Hsla {
        if self.light == 0. { self.border.blend(self.accent.opacity(0.22)) } else if self.dark { hsla(0., 0., 1., 0.20) } else { hsla(0., 0., 0., 0.14) }
    }

    /// A menu, dialog or other pane that lies over the page: nearly solid glass, lighter at the
    /// top where the light falls on it, with a lit edge and a deep shadow.
    pub fn panel<E: Styled>(&self, d: E) -> E {
        let d = d.border_1().border_color(self.rim()).shadow(self.depth(true));
        if self.light == 0. {
            // solid, with the accent's light along the top
            let top = self.surface2.blend(self.accent.opacity(if self.dark { 0.13 } else { 0.08 }));
            return d.bg(linear_gradient(170., linear_color_stop(top, 0.), linear_color_stop(self.surface2, 0.6)));
        }
        let a = self.surface2.a;
        let top = Hsla { a: 1., ..self.surface2 }.blend(hsla(0., 0., 1., if self.dark { 0.07 } else { 0.6 })).opacity(a);
        d.bg(linear_gradient(180., linear_color_stop(top, 0.), linear_color_stop(self.surface2, 0.55)))
    }

    /// Two wide, soft lights behind the whole page, in the accent colour and its neighbour, which
    /// the glass on the page lets through.
    ///
    /// They are one small picture, worked out once for each look and stretched by the graphics card. As two
    /// blurred shadows over most of the window they were worked out again for every pixel of every frame, and
    /// a playing video asks for a frame up to 60 times a second: too much for a laptop's own graphics.
    pub fn lights(&self) -> Option<Div> {
        if self.light == 0. {
            return None;
        }
        thread_local! {
            static MADE: std::cell::RefCell<std::collections::HashMap<[u32; 5], std::sync::Arc<RenderImage>>> = Default::default();
        }
        let key = |c: Hsla| u32::from(Rgba::from(c));
        let picture = MADE.with(|m| {
            m.borrow_mut()
                .entry([key(self.accent), key(self.accent2), key(self.glow), key(self.bg), self.light.to_bits()])
                .or_insert_with(|| std::sync::Arc::new(RenderImage::new(smallvec::smallvec![image::Frame::new(self.lights_picture())])))
                .clone()
        });
        Some(div().absolute().inset_0().overflow_hidden().child(img(ImageSource::Render(picture)).absolute()
                // its outer half pixels stay outside: there the card would mix in whatever lies beside it in memory
                .left(relative(-0.5 / 127.)).top(relative(-0.5 / 79.)).w(relative(128. / 127.)).h(relative(80. / 79.)).object_fit(ObjectFit::Fill)))
    }

    /// The backdrop with both lights on it, for a window of 1280 by 800 and near enough for any other.
    fn lights_picture(&self) -> image::RgbaImage {
        const W: u32 = 128;
        const H: u32 = 80;
        const SCALE: f32 = 10.;
        // how much of a wide, blurred square reaches a point at (x, y) from its middle
        let reach = |x: f32, y: f32| {
            let side = |d: f32| {
                let g = |v: f32| 1. / (1. + (-1.702 * v / 230.).exp());
                g(d + 251.) - g(d - 251.)
            };
            side(x) * side(y)
        };
        let over = |low: [f32; 3], c: Rgba, k: f32| [low[0] + (c.r - low[0]) * k, low[1] + (c.g - low[1]) * k, low[2] + (c.b - low[2]) * k];
        let (glow, bg, one, two) = (Rgba::from(self.glow), Rgba::from(self.bg), Rgba::from(self.accent), Rgba::from(self.accent2));
        // the same slant as `backdrop`
        let (sin, cos) = 200f32.to_radians().sin_cos();
        let (w, h) = (W as f32 * SCALE, H as f32 * SCALE);
        let long = (w * sin).abs() + (h * cos).abs();
        image::RgbaImage::from_fn(W, H, |i, j| {
            let (x, y) = ((i as f32 + 0.5) * SCALE, (j as f32 + 0.5) * SCALE);
            let along = ((x - w / 2.) * sin - (y - h / 2.) * cos) / long + 0.5;
            let c = over([glow.r, glow.g, glow.b], bg, (along / 0.75).clamp(0., 1.));
            let c = over(c, one, self.light * reach(x - w * 0.16, y + 60.));
            let c = over(c, two, self.light * 0.85 * reach(x - w * 0.92, y - h * 0.96));
            // blue first, as GPUI wants it
            image::Rgba([(c[2] * 255.).round() as u8, (c[1] * 255.).round() as u8, (c[0] * 255.).round() as u8, 255])
        })
    }

    /// Surfaces that carry a breath of the accent colour instead of plain grey.
    fn tinted(mut self) -> Self {
        let a = self.accent;
        let mix = |c: Hsla, o: f32| c.blend(a.opacity(o));
        if self.dark {
            self.bg = mix(rgb(0x0b0b0f).into(), 0.012);
            self.surface = mix(rgb(0x18181d).into(), 0.045);
            self.surface2 = mix(rgb(0x1e1e24).into(), 0.04);
            self.chip = mix(rgb(0x222228).into(), 0.05);
            self.hover = mix(rgb(0x303038).into(), 0.08);
            self.border = mix(rgb(0x2c2c34).into(), 0.08);
            self.text2 = rgb(0xb4b4bd).into();
            self.text3 = rgb(0x85858f).into();
        } else {
            self.bg = mix(rgb(0xfcfcfe).into(), 0.012);
            self.surface = mix(rgb(0xf3f3f6).into(), 0.03);
            self.chip = mix(rgb(0xeeeef2).into(), 0.04);
            self.hover = mix(rgb(0xe3e3e9).into(), 0.06);
            self.border = mix(rgb(0xdedee5).into(), 0.05);
        }
        self.pane = self.bg;
        self.glow = self.bg;
        self
    }

    /// The accent's gradient, for what is chosen, switched on or under way.
    pub fn sheen(&self) -> Background {
        linear_gradient(100., linear_color_stop(self.fill, 0.), linear_color_stop(self.fill2, 1.))
    }

    /// The same gradient as a light wash behind text in the page's own colour.
    pub fn wash(&self, strength: f32) -> Background {
        linear_gradient(100., linear_color_stop(self.accent.opacity(strength), 0.), linear_color_stop(self.accent2.opacity(strength * 0.35), 1.))
    }

    pub fn new(dark: bool, accent: u32) -> Self {
        if dark {
            Self {
                dark,
                bg: rgb(0x0f0f0f).into(),
                pane: rgb(0x0f0f0f).into(),
                glow: rgb(0x0f0f0f).into(),
                surface: rgb(0x212121).into(),
                surface2: rgb(0x282828).into(),
                hover: rgb(0x3a3a3a).into(),
                border: rgb(0x303030).into(),
                text: rgb(0xf1f1f1).into(),
                text2: rgb(0xaaaaaa).into(),
                text3: rgb(0x717171).into(),
                accent: rgb(accent).into(),
                accent2: companion(rgb(accent).into()),
                fill: rgb(accent).into(),
                fill2: companion(rgb(accent).into()),
                tint: rgb(accent).into(),
                light: 0.,
                on_accent: white(),
                link: rgb(0x3ea6ff).into(),
                chip: rgb(0x272727).into(),
                chip_active_bg: rgb(0xf1f1f1).into(),
                chip_active_fg: rgb(0x0f0f0f).into(),
                members: rgb(0x2ba640).into(),
            }
        } else {
            Self {
                dark,
                bg: rgb(0xffffff).into(),
                pane: rgb(0xffffff).into(),
                glow: rgb(0xffffff).into(),
                surface: rgb(0xf2f2f2).into(),
                surface2: rgb(0xffffff).into(),
                hover: rgb(0xe5e5e5).into(),
                border: rgb(0xe0e0e0).into(),
                text: rgb(0x0f0f0f).into(),
                text2: rgb(0x606060).into(),
                text3: rgb(0x909090).into(),
                accent: rgb(accent).into(),
                accent2: companion(rgb(accent).into()),
                fill: rgb(accent).into(),
                fill2: companion(rgb(accent).into()),
                tint: rgb(accent).into(),
                light: 0.,
                on_accent: white(),
                link: rgb(0x065fd4).into(),
                chip: rgb(0xf2f2f2).into(),
                chip_active_bg: rgb(0x0f0f0f).into(),
                chip_active_fg: rgb(0xffffff).into(),
                members: rgb(0x2ba640).into(),
            }
        }
    }
}

/// How bright a colour looks, from 0 to 1, as the contrast guidelines count it.
pub(crate) fn luminance(c: Hsla) -> f32 {
    let c = Rgba::from(c);
    let l = |v: f32| if v <= 0.04045 { v / 12.92 } else { ((v + 0.055) / 1.055).powf(2.4) };
    0.2126 * l(c.r) + 0.7152 * l(c.g) + 0.0722 * l(c.b)
}

/// A neighbouring hue for the accent's gradients: reds go towards rose, the others further round.
fn companion(c: Hsla) -> Hsla {
    let deg = c.h * 360.;
    let to = if !(70. ..=330.).contains(&deg) { deg - 22. } else { deg + 28. };
    hsla(to.rem_euclid(360.) / 360., c.s * 0.92, (c.l + 0.06).min(0.72), 1.)
}

pub fn pal(cx: &App) -> Pal {
    *cx.global::<Pal>()
}

pub fn rem_size_for_scale(scale: f32) -> Pixels {
    px(16.0 * scale.clamp(crate::store::UI_SCALE_MIN, crate::store::UI_SCALE_MAX))
}

pub fn ui_rem_size() -> Pixels {
    rem_size_for_scale(crate::store::settings_snapshot().ui_scale)
}

/// Whether the system asks for less motion. Read once, on the first call.
fn system_reduces_motion(#[cfg_attr(windows, allow(unused_variables))] cx: &mut App) -> bool {
    static ASKED: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    #[cfg(windows)]
    return *ASKED.get_or_init(|| {
        #[link(name = "user32")]
        unsafe extern "system" {
            fn SystemParametersInfoW(action: u32, param: u32, value: *mut core::ffi::c_void, flags: u32) -> i32;
        }
        const SPI_GETCLIENTAREAANIMATION: u32 = 0x1042;
        let mut on: i32 = 1;
        // SAFETY: this action writes one BOOL to `value`, which outlives the call
        let ok = unsafe { SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, (&raw mut on).cast(), 0) };
        ok != 0 && on == 0
    });
    // GNOME and the desktops that share its settings; the answer comes a moment after the start
    #[cfg(not(windows))]
    {
        static ONCE: std::sync::Once = std::sync::Once::new();
        ONCE.call_once(|| {
            let ask = blocking(|| std::process::Command::new("gsettings").args(["get", "org.gnome.desktop.interface", "enable-animations"]).output());
            cx.spawn(async move |cx| {
                let less = ask.await.is_ok_and(|o| o.stdout.starts_with(b"false"));
                let _ = ASKED.set(less);
                if less {
                    cx.update(|cx| cx.set_reduce_motion(true));
                }
            })
            .detach();
        });
        ASKED.get().copied().unwrap_or(false)
    }
}

pub fn apply_theme(window: Option<&mut Window>, cx: &mut App) {
    let s = crate::store::settings_snapshot();
    let dark = match s.theme.as_str() {
        "light" => false,
        "system" => window.as_ref().map(|w| matches!(w.appearance(), WindowAppearance::Dark | WindowAppearance::VibrantDark)).unwrap_or(true),
        _ => true,
    };
    let p = Pal::from_settings(dark, &s);
    cx.set_global(p);
    let less = s.reduce_motion || system_reduces_motion(cx);
    cx.set_reduce_motion(less);
    let rem = rem_size_for_scale(s.ui_scale);
    gpui_kit::component::Theme::change(
        if dark { gpui_kit::component::ThemeMode::Dark } else { gpui_kit::component::ThemeMode::Light },
        window,
        cx,
    );
    // text cursor, focus rings and selections follow the accent color; font_size follows
    // ui_scale so gpui-component's Root::render keeps rem_size steady on cached frames (#337)
    gpui_kit::component::Theme::update(cx, |t| {
        t.caret = p.accent;
        t.ring = p.accent;
        t.selection = p.accent.opacity(0.35);
        t.font_size = rem;
    });
}

// ───────────────────────── icons ─────────────────────────

/// A Lucide icon. Give it a `text_color`: an svg paints only with its own colour
/// (it doesn't inherit the parent's), so one without stays invisible.
pub fn icon(name: &str) -> Svg {
    svg().path(SharedString::from(format!("icons/{name}.svg"))).flex_none().size_5()
}

/// One of the stitched icons, which look like the logo.
pub fn woven(name: &str, size: impl Into<Length> + Clone) -> Img {
    img(SharedString::from(format!("woven/{name}.webp"))).size(size).flex_none()
}

/// The stitched icon that means the same as a line icon, where there is one.
fn woven_for(icon: &str) -> Option<&'static str> {
    Some(match icon {
        "download" => "downloads",
        "history" => "history",
        "tv" => "subscriptions",
        "clock" => "later",
        "bookmark" => "favorites",
        "list-video" | "list-music" => "playlists",
        "circle-alert" | "wifi-off" => "offline",
        "search" => "search",
        "zap" => "shorts",
        "music" => "music",
        "radio" => "live",
        "bell" => "bells",
        _ => return None,
    })
}

// ───────────────────────── background work ─────────────────────────

/// Runs blocking work on a dedicated OS thread and returns a future for its result.
pub fn blocking<T: Send + 'static>(f: impl FnOnce() -> T + Send + 'static) -> impl std::future::Future<Output = T> {
    let (tx, rx) = futures::channel::oneshot::channel();
    std::thread::spawn(move || {
        let _ = tx.send(f());
    });
    async move {
        match rx.await {
            Ok(v) => v,
            // the work panicked (its message is in the log). What waits for it never gets an
            // answer; passing the panic on would take the whole app down with it
            Err(_) => std::future::pending().await,
        }
    }
}

/// Opens an address, a file or a folder in the system's own app. Never on the calling thread:
/// on Linux `xdg-open` can stay until the program it started is closed again.
pub fn open_outside(what: impl Into<std::ffi::OsString>) {
    let what = what.into();
    std::thread::spawn(move || {
        if let Err(e) = open::that_detached(&what) {
            eprintln!("bbm-tube: could not open {}: {e}", what.to_string_lossy());
        }
    });
}

/// Opens the download folder, and makes it first if it isn't there. Says so when it can't.
pub fn open_download_folder(cx: &mut App) {
    let dir = crate::store::settings_snapshot().download_dir.clone();
    cx.spawn(async move |cx| {
        let opened = blocking(move || {
            let _ = std::fs::create_dir_all(&dir);
            std::path::Path::new(&dir).is_dir() && open::that_detached(&dir).is_ok()
        });
        if !opened.await {
            cx.update(|cx| toast(cx, crate::i18n::t("Folder unavailable")));
        }
    })
    .detach();
}

// ───────────────────────── HTTP client for gpui img() ─────────────────────────

pub struct UreqHttp {
    ua: http_client::http::HeaderValue,
}

impl UreqHttp {
    pub fn new() -> Arc<Self> {
        Arc::new(Self { ua: http_client::http::HeaderValue::from_static(crate::api::http::BROWSER_UA) })
    }
}

impl http_client::HttpClient for UreqHttp {
    fn user_agent(&self) -> Option<&http_client::http::HeaderValue> {
        Some(&self.ua)
    }

    fn proxy(&self) -> Option<&http_client::Url> {
        None
    }

    fn send(
        &self,
        req: http_client::Request<http_client::AsyncBody>,
    ) -> futures::future::BoxFuture<'static, anyhow::Result<http_client::Response<http_client::AsyncBody>>> {
        let uri = req.uri().to_string();
        Box::pin(async move {
            let bytes = blocking(move || crate::api::http::get_bytes(&uri, &[])).await?;
            Ok(http_client::Response::builder()
                .status(200)
                .body(http_client::AsyncBody::from(bytes))?)
        })
    }
}

// ───────────────────────── toasts ─────────────────────────

#[derive(Clone)]
pub struct Toast {
    pub id: u64,
    pub text: SharedString,
    pub action: Option<(SharedString, Arc<dyn Fn(&mut Window, &mut App)>)>,
    /// further buttons after `action`
    pub extra: Vec<(SharedString, Arc<dyn Fn(&mut Window, &mut App)>)>,
}

#[derive(Default)]
pub struct Toasts {
    pub items: Vec<Toast>,
    pub next: u64,
}

impl Global for Toasts {}

/// Opens a web link in the browser. Links from comments, descriptions and release
/// notes are untrusted, so only http(s) goes to the system: never files, network
/// shares or other programs' URL schemes.
pub fn open_web(url: &str) {
    if is_web_url(url) {
        crate::ui::open_outside(url.trim());
    }
}

pub fn is_web_url(url: &str) -> bool {
    let u = url.trim().to_ascii_lowercase();
    (u.starts_with("https://") || u.starts_with("http://")) && !u.contains(char::is_whitespace)
}

pub fn toast(cx: &mut App, text: impl Into<SharedString>) {
    toast_with_action(cx, text, None);
}

pub fn toast_with_action(
    cx: &mut App,
    text: impl Into<SharedString>,
    action: Option<(SharedString, Arc<dyn Fn(&mut Window, &mut App)>)>,
) {
    toast_with_actions(cx, text, action.into_iter().collect());
}

pub fn toast_with_actions(cx: &mut App, text: impl Into<SharedString>, actions: Vec<(SharedString, Arc<dyn Fn(&mut Window, &mut App)>)>) {
    toast_with_actions_for(cx, text, actions, std::time::Duration::from_secs(4));
}

/// Like `toast_with_actions`, with its own lifetime: a longer one keeps an Undo
/// reachable for as long as the hide it reverses.
pub fn toast_with_actions_for(
    cx: &mut App,
    text: impl Into<SharedString>,
    mut actions: Vec<(SharedString, Arc<dyn Fn(&mut Window, &mut App)>)>,
    life: std::time::Duration,
) {
    let action = if actions.is_empty() { None } else { Some(actions.remove(0)) };
    let t = cx.default_global::<Toasts>();
    t.next += 1;
    let id = t.next;
    t.items.push(Toast { id, text: text.into(), action, extra: actions });
    if t.items.len() > 4 {
        t.items.remove(0);
    }
    cx.refresh_windows();
    cx.spawn(async move |cx| {
        cx.background_executor().timer(life).await;
        let _ = cx.update(|cx| {
            cx.default_global::<Toasts>().items.retain(|x| x.id != id);
            cx.refresh_windows();
        });
    })
    .detach();
}

// ───────────────────────── small builders ─────────────────────────

/// Circular icon button (YouTube style).
pub fn icon_button(id: impl Into<ElementId>, name: &str, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    div()
        .id(id.into())
        .flex()
        .flex_none()
        .items_center()
        .justify_center()
        .size_10()
        .rounded_full()
        .cursor_pointer()
        .text_color(p.text)
        .hover(move |s| s.bg(p.hover))
        .active(move |s| s.bg(p.pressed()))
        .child(icon(name).text_color(p.text))
}

/// Pill button with optional icon.
pub fn pill(id: impl Into<ElementId>, icon_name: Option<&str>, label: impl Into<SharedString>, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    let label: SharedString = label.into();
    let translated = crate::i18n::t(&label);
    let label = if translated != label.as_ref() { SharedString::from(translated.to_owned()) } else { label };
    div()
        .id(id.into())
        .flex()
        .flex_none()
        .items_center()
        .gap_2()
        .h_9()
        .px_4()
        .rounded_full()
        .bg(p.chip)
        .cursor_pointer()
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .text_color(p.text)
        .shadow(p.relief(false))
        .hover(move |s| s.bg(p.hover).shadow(p.relief(true)))
        .active(move |s| s.bg(p.pressed()).shadow(p.engraved()))
        .when_some(icon_name, |d, n| match woven_for(n) {
            Some(name) => d.child(woven(name, rems(1.))),
            None => d.child(icon(n).size_4().text_color(p.text)),
        })
        .when(!label.is_empty(), |d| d.child(label))
}

pub fn chip(id: impl Into<ElementId>, label: impl Into<SharedString>, active: bool, cx: &App) -> Stateful<Div> {
    chip_with(id, None, label, active, cx)
}

/// A chip with an icon in front of its text.
pub fn chip_with(id: impl Into<ElementId>, art: Option<&str>, label: impl Into<SharedString>, active: bool, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    div()
        .id(id.into())
        .flex()
        .items_center()
        .gap_2()
        .flex_none()
        .px(rems(1.))
        .h(rems(2.25))
        .rounded_full()
        .when_some(art, |d, name| d.pl_3p5().child(icon(liquid::line_icon(name)).size_4().text_color(if active { p.on_accent } else { p.text })))
        .text_sm()
        .font_weight(FontWeight::MEDIUM)
        .cursor_pointer()
        .when(active, |d| p.filled(d).font_weight(FontWeight::SEMIBOLD))
        .when(!active, move |d| d.bg(p.chip).shadow(vec![p.lit()]).text_color(p.text).hover(move |s| s.bg(p.hover)).active(move |s| s.bg(p.pressed())))
        .child(label.into())
}

pub fn spinner(cx: &App) -> impl IntoElement {
    let p = pal(cx);
    div()
        .flex()
        .w_full()
        .justify_center()
        .py_8()
        .child(
            icon("loader-circle")
                .size_8()
                .text_color(p.text2)
                .with_animation(
                    "spin",
                    Animation::new(std::time::Duration::from_millis(900)).repeat().with_max_fps(20.0),
                    |svg, delta| svg.with_transformation(Transformation::rotate(percentage(delta))),
                ),
        )
}

pub fn localize_placeholder(
    input: &Entity<gpui_kit::component::input::InputState>,
    source: &'static str,
    window: &mut Window,
    cx: &mut App,
) {
    let text = crate::i18n::t(source);
    if input.read(cx).presentation().placeholder().as_ref() != text {
        input.update(cx, |state, cx| state.set_placeholder(text, window, cx));
    }
}

pub fn empty_state(icon_name: &str, title: &str, subtitle: &str, cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex()
        .flex_col()
        .items_center()
        .justify_center()
        .gap_3()
        .py_20()
        .w_full()
        .map(|d| match woven_for(icon_name) {
            Some(name) => d.child(woven(name, px(84.))),
            None => d.child(icon(icon_name).size_16().text_color(p.text3)),
        })
        .child(div().text_xl().font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(crate::i18n::t(title).to_string()))
        .child(div().text_sm().text_color(p.text2).max_w(px(480.)).text_center().child(subtitle.to_string()))
}

/// How often the next page of a list is asked for again when it doesn't come, and the pause between.
pub const MORE_TRIES: u8 = 5;
pub const MORE_PAUSE: std::time::Duration = std::time::Duration::from_secs(4);

pub fn error_state(err: &str, cx: &App) -> Div {
    empty_state("circle-alert", "Something went wrong", &friendly_error(err), cx)
}

pub fn incognito_state(subtitle: &str, cx: &App) -> Div {
    div()
        .size_full()
        .p_6()
        .child(
            div()
                .flex()
                .flex_col()
                .items_center()
                .child(empty_state("incognito", "You're incognito", crate::i18n::t(subtitle), cx))
                .child(
                    pill("incognito-off-page", Some("incognito"), "Turn off Incognito", cx)
                        .on_click(|_, _, cx| crate::ui::app::set_incognito(false, cx)),
                ),
        )
}

/// One readable line instead of raw HTTP bodies or error chains.
pub fn friendly_error(err: &str) -> String {
    use crate::i18n::{t, tf};
    let lower = err.to_ascii_lowercase();
    let status = lower
        .split("http ")
        .nth(1)
        .and_then(|r| r.get(..3))
        .and_then(|c| c.parse::<u16>().ok());
    match status {
        Some(404) => return t("This page isn't available.").into(),
        Some(429) => return t("YouTube is rate limiting requests. Try again in a minute.").into(),
        Some(s) if (400..500).contains(&s) => return tf!("YouTube rejected the request (HTTP {0}).", s),
        Some(s) if s >= 500 => return tf!("YouTube had a problem (HTTP {0}). Try again.", s),
        _ => {}
    }
    if ["dns", "timed out", "timeout", "connect", "network", "resolve"].iter().any(|k| lower.contains(k)) {
        return t("Couldn't reach YouTube. Check your connection.").into();
    }
    if lower.contains("recording is not available") {
        return t("This live stream has ended and its recording isn't available.").into();
    }
    if lower.contains("premieres in") || lower.contains("live event will begin") {
        return t("This hasn't started yet.").into();
    }
    if lower.contains("members-only") || lower.contains("join this channel") {
        return t("This video is for channel members only.").into();
    }
    if lower.contains("private video") {
        return t("This video is private.").into();
    }
    if lower.contains("playback stopped before the end of the video") {
        return t("Playback stopped before the end of the video.").into();
    }
    let line = err.lines().next().unwrap_or(err).trim();
    // which YouTube client failed is a detail, not news
    let line = ["visionOS: ", "Android VR: ", "Innertube: ", "yt-dlp: "]
        .iter()
        .fold(line, |l, p| l.strip_prefix(p).unwrap_or(l));
    if line.chars().count() > 160 { format!("{}…", line.chars().take(160).collect::<String>()) } else { line.to_string() }
}

/// Scale each thumbnail's usual corner radius by the user's selected size.
pub(crate) fn thumbnail_corner_scale() -> f32 {
    crate::store::settings_snapshot().thumb_radius / 12.0
}

pub fn avatar(url: Option<&str>, size: Pixels, name: &str, cx: &App) -> AnyElement {
    let p = pal(cx);
    if crate::store::settings_snapshot().hide_channel_avatars {
        return div().size(size).flex_none().into_any_element();
    }
    match url {
        Some(u) if !u.is_empty() => img(SharedString::from(crate::api::json::limit_avatar(u))).lazy()
            .size(size)
            .flex_none()
            .rounded_full()
            .object_fit(ObjectFit::Cover)
            .with_fallback({
                let n = name.chars().next().unwrap_or('?').to_uppercase().to_string();
                move || div().size_full().rounded_full().bg(rgb(0x5c6bc0)).flex().items_center().justify_center().text_color(white()).child(n.clone()).into_any_element()
            })
            .into_any_element(),
        _ => div()
            .size(size)
            .flex_none()
            .rounded_full()
            .bg(p.hover)
            .flex()
            .items_center()
            .justify_center()
            .text_color(p.text)
            .child(name.chars().next().unwrap_or('?').to_uppercase().to_string())
            .into_any_element(),
    }
}

pub fn copy_to_clipboard(text: String, cx: &mut App) {
    cx.write_to_clipboard(ClipboardItem::new_string(text));
    toast(cx, crate::i18n::t("Link copied to clipboard"));
}

pub fn copy_text_to_clipboard(text: String, cx: &mut App) {
    cx.write_to_clipboard(ClipboardItem::new_string(text));
    toast(cx, crate::i18n::t("Copied to clipboard"));
}

/// The BBM-Tube app logo.
pub fn logo(size: Pixels) -> Img {
    img("brand/logo.png").size(size).flex_none()
}

/// The "BBM-Tube" wordmark next to the logo.
pub fn wordmark(cx: &App) -> Div {
    let p = pal(cx);
    div()
        .flex()
        .items_baseline()
        .text_lg()
        .font_weight(FontWeight::BOLD)
        .child(div().text_color(p.text).child("BBM-"))
        .child(div().text_color(p.accent).child("Tube"))
}

/// "Premium" on violet glass, beside the app's name.
pub fn premium_badge(cx: &App) -> Div {
    let (body, edge, ink) = if pal(cx).dark { (0x3f2369, 0x7d55c0, 0xf6f0ff) } else { (0xe8dbfd, 0xb48fee, 0x4a1f8f) };
    div()
        .flex_none()
        .px_2()
        .py_0p5()
        .rounded_full()
        .bg(rgb(body))
        .border_1()
        .border_color(rgb(edge))
        .text_xs()
        .font_weight(FontWeight::BOLD)
        .text_color(rgb(ink))
        .child("Premium")
}

#[cfg(test)]
mod tests {
    use super::rem_size_for_scale;
    use gpui_kit::px;

    #[test]
    fn neighbouring_hues_stay_soft() {
        for &c in crate::ui::app_icon::ACCENTS.iter() {
            let two = super::companion(gpui_kit::rgb(c).into());
            assert!((0. ..=1.).contains(&two.h) && two.l <= 0.72);
        }
    }

    #[test]
    fn rem_size_clamps_and_scales_base_16() {
        assert_eq!(rem_size_for_scale(0.25), px(8.0));
        assert_eq!(rem_size_for_scale(0.5), px(8.0));
        assert_eq!(rem_size_for_scale(0.9), px(14.4));
        assert_eq!(rem_size_for_scale(1.0), px(16.0));
        assert_eq!(rem_size_for_scale(1.25), px(20.0));
        assert_eq!(rem_size_for_scale(2.0), px(24.0));
    }
}

#[cfg(test)]
mod glass_tests {
    use super::{Pal, luminance};
    use gpui_kit::{Hsla, hsla};

    fn contrast(a: Hsla, b: Hsla) -> f32 {
        let (a, b) = (luminance(a) + 0.05, luminance(b) + 0.05);
        a.max(b) / a.min(b)
    }

    /// Whatever the look, theme and accent, text on cards, menus and the page can be read, also
    /// where the light behind them is at its strongest.
    #[test]
    fn text_on_glass_keeps_its_contrast() {
        for look in ["clear", "balanced", "solid"] {
            for accent in [0xff0033, 0x1e88e5, 0x00c853, 0xffd600, 0xffffff, 0x7c4dff, 0xff6d00, 0x00e5ff] {
                for dark in [true, false] {
                    let p = Pal::new(dark, accent).tinted().glass(look);
                    let page = p.glow.blend(p.accent.opacity(p.light));
                    let behind = if dark { hsla(0., 0., 1., 1.) } else { hsla(0., 0., 0., 1.) };
                    for ground in [page, page.blend(p.surface), page.blend(p.chip), behind.blend(p.surface2)] {
                        for (name, text, least) in [("text", p.text, 7.), ("text2", p.text2, 4.5), ("text3", p.text3, 3.)] {
                            let c = contrast(text, ground);
                            assert!(c >= least, "{look} {accent:06x} dark={dark} {name}: {c}");
                        }
                    }
                }
            }
        }
    }
}
