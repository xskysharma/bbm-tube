//! What moves in and beside the sidebar: the picture behind its glass, the pill that glides to
//! the chosen place, the fainter one under the pointer, the list that springs out beside a row,
//! and the two quick switches. Each of them asks for frames only until it has settled.
use super::*;
use std::time::{Duration, Instant};

/// About 250 ms to its place, with a hint of overshoot.
const GLIDE: SpringConfig = SpringConfig::new(420., 34., 1.);
/// About 180 ms, without any.
const SPRING_OUT: SpringConfig = SpringConfig::new(900., 60., 1.);
/// How long the pointer rests on a row before its list opens, and how long after leaving it closes.
const REST: Duration = Duration::from_millis(350);
const LEAVE: Duration = Duration::from_millis(250);
const FLY_ROWS: usize = 6;
const FLY_ROW: f32 = 3.25;
const FLY_HEAD: f32 = 3.;
const FLY_FOOT: f32 = 2.875;

pub(super) fn spring(to: f32, epsilon: f32) -> SpringAnimation<f32> {
    SpringAnimation::new(GLIDE).to(to).with_epsilon(epsilon)
}

/// Fades with a switch or a state: 1 when `on`.
pub(super) fn fade(on: bool) -> SpringAnimation<f32> {
    fade_to(if on { 1. } else { 0. })
}

fn fade_to(strength: f32) -> SpringAnimation<f32> {
    SpringAnimation::new(SPRING_OUT).to(strength).with_epsilon(0.004)
}

// ───── the picture behind the glass ─────

/// The blurred picture: small, made once, and stretched by the graphics card.
const SOFT_SIZE: (u32, u32) = (40, 80);

#[derive(Default)]
struct Behind {
    want: Option<(String, bool)>,
    shown: Option<(u64, std::sync::Arc<RenderImage>)>,
    before: Option<std::sync::Arc<RenderImage>>,
    serial: u64,
    task: Option<Task<()>>,
}
impl Global for Behind {}

static FIRST_CARD: parking_lot::Mutex<Option<String>> = parking_lot::Mutex::new(None);

/// The Home page tells which video its first card shows.
pub fn set_first_card(id: Option<String>, cx: &mut App) {
    if id.is_some() && std::mem::replace(&mut *FIRST_CARD.lock(), id.clone()) != id {
        // the page can be loading inside an update of the shell itself
        cx.defer(|cx| {
            if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
                app.update(cx, |_, cx| cx.notify());
            }
        });
    }
}

/// Blurs a picture and holds its brightness within what text on the glass can bear.
fn soften(img: image::DynamicImage, dark: bool) -> image::RgbaImage {
    // the middle of it: the whole width in so narrow a pane would turn into stripes
    let (w, h) = (img.width(), img.height());
    let keep = w.min((h as f32 * 0.8) as u32).max(1);
    let img = img.crop_imm((w - keep) / 2, 0, keep, h);
    let small = image::imageops::resize(&img.into_rgba8(), SOFT_SIZE.0, SOFT_SIZE.1, image::imageops::FilterType::Triangle);
    let mut soft = image::imageops::blur(&small, 2.6);
    for px in soft.pixels_mut() {
        let [r, g, b, _] = px.0.map(|v| v as f32 / 255.);
        let [r, g, b] = liquid::within_glass([r, g, b], dark);
        // blue first, as GPUI wants it
        px.0 = [(b * 255.) as u8, (g * 255.) as u8, (r * 255.) as u8, 255];
    }
    soft
}

/// Asks for the picture of a video; it is there a moment later.
fn want_behind(video: Option<String>, dark: bool, cx: &mut App) {
    let Some(want) = video.filter(|id| id.len() == 11).map(|id| (id, dark)) else { return };
    let b = cx.default_global::<Behind>();
    if b.want.as_ref() == Some(&want) {
        return;
    }
    b.want = Some(want.clone());
    let task = cx.spawn(async move |cx| {
        let url = format!("https://i.ytimg.com/vi/{}/mqdefault.jpg", want.0);
        let made = blocking(move || -> anyhow::Result<image::RgbaImage> { Ok(soften(image::load_from_memory(&crate::api::http::get_bytes(&url, &[])?)?, want.1)) }).await;
        cx.update(|cx| {
            let Ok(made) = made else { return };
            let b = cx.default_global::<Behind>();
            b.serial += 1;
            let new = std::sync::Arc::new(RenderImage::new(smallvec::smallvec![image::Frame::new(made)]));
            let last = b.shown.replace((b.serial, new)).map(|(_, i)| i);
            let gone = std::mem::replace(&mut b.before, last);
            if let Some(gone) = gone {
                cx.drop_image(gone, None);
            }
            if let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) {
                app.update(cx, |_, cx| cx.notify());
            }
        });
    });
    cx.default_global::<Behind>().task = Some(task);
}

// ───── the list beside a row ─────

#[derive(Clone, Copy, PartialEq, Debug)]
pub(super) enum FlyKind {
    Subscriptions,
    You,
}

struct FlyRow {
    title: String,
    detail: String,
    picture: Option<String>,
    icon: &'static str,
    route: Route,
}

pub(super) struct Flyout {
    kind: FlyKind,
    /// top of its row, measured from the top of the sidebar
    y: f32,
    rows: Vec<FlyRow>,
    count: usize,
    chosen: Option<usize>,
    closing: bool,
    /// the pointer is over the list
    over: bool,
    epoch: usize,
}

#[derive(Default)]
pub(super) struct Side {
    /// the pill: whether it is the full menu's, where it came from, where it is
    pill: Option<(bool, f32, f32)>,
    /// the row under the pointer, the last one there, and a number for each time the pointer comes in
    hover: Option<f32>,
    hover_last: f32,
    hover_epoch: usize,
    hover_left: Option<Instant>,
    pub(super) fly: Option<Flyout>,
    fly_plan: Option<Task<()>>,
    epoch: usize,
    pub(super) scroll: ScrollHandle,
    pub(super) fold: fold::Folds,
}

/// Where a list of `rows` rows starts so that it ends inside the window. All in pixels.
fn fly_top(row: f32, height: f32, room: f32) -> f32 {
    row.min(room - height - liquid::GAP).max(0.)
}

/// The row the arrow keys go to.
fn step(chosen: Option<usize>, rows: usize, down: bool) -> Option<usize> {
    if rows == 0 {
        return None;
    }
    Some(match (chosen, down) {
        (None, true) => 0,
        (None, false) => rows - 1,
        (Some(i), true) => (i + 1) % rows,
        (Some(i), false) => (i + rows - 1) % rows,
    })
}

/// An icon of the sidebar; on the white pill it takes the accent.
pub(super) fn side_icon(name: &'static str, size: impl Into<Length> + Clone, active: bool, p: &Pal) -> AnyElement {
    let el = icon(name).size(size).text_color(p.text);
    if !active {
        return el.into_any_element();
    }
    let (from, to) = (p.text, p.pill_tint());
    el.with_animation("on-icon", Animation::new(Duration::from_millis(160)), move |d, k| d.text_color(mix(from, to, k))).into_any_element()
}

/// The name beside it, which turns dark as the pill arrives.
pub(super) fn side_text(el: Div, active: bool, p: &Pal) -> AnyElement {
    if !active {
        return el.text_color(p.text).into_any_element();
    }
    let from = p.text;
    el.with_animation("on-text", Animation::new(Duration::from_millis(160)), move |d, k| d.text_color(mix(from, liquid::PILL_TEXT, k))).into_any_element()
}

fn mix(from: Hsla, to: Hsla, k: f32) -> Hsla {
    liquid::over(to.opacity(k), from)
}

/// The arrow of a row that has a list.
pub(super) fn fly_arrow(kind: FlyKind, y: f32, active: bool, cx: &mut Context<AppView>) -> AnyElement {
    let p = pal(cx);
    div()
        .id(if kind == FlyKind::You { "fly-you" } else { "fly-subs" })
        .flex()
        .flex_none()
        .items_center()
        .justify_center()
        .size(rems(1.75))
        .mr(px(-6.))
        .rounded_full()
        .cursor_pointer()
        .hover(move |s| s.bg(p.hover))
        .child(icon("chevron-right").size_4().text_color(if active { liquid::PILL_TEXT } else { p.text2 }))
        .on_click(cx.listener(move |this, _, _, cx| {
            cx.stop_propagation();
            this.toggle_fly(kind, y, cx);
        }))
        .into_any_element()
}

impl AppView {
    /// The picture and its tint, to lie inside a pane with `radius`. None without glass or a picture.
    pub(super) fn render_behind(&mut self, radius: f32, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let s = store::settings_snapshot();
        if !s.glass_theme {
            return None;
        }
        let playing = player(cx).read(cx).video.as_ref().map(|v| v.id.clone());
        want_behind(playing.or_else(|| FIRST_CARD.lock().clone()), p.dark, cx);
        let b = cx.try_global::<Behind>()?;
        let (serial, now) = b.shown.clone()?;
        let r = px(radius - 1.);
        let layer = move |i: std::sync::Arc<RenderImage>| img(ImageSource::Render(i)).absolute().inset_0().size_full().object_fit(ObjectFit::Fill).rounded(r);
        Some(
            div()
                .absolute()
                .inset_0()
                .children(b.before.clone().map(layer))
                .child(div().absolute().inset_0().child(layer(now)).with_animation(
                    SharedString::from(format!("behind-{serial}")),
                    Animation::new(Duration::from_millis(500)).with_easing(ease_in_out),
                    |d, k| d.opacity(k),
                ))
                .child(
                    p.veil(div().absolute().inset_0().rounded(r))
                        .with_spring("behind-veil", fade_to(liquid::veil_strength(&s.glass_look)), |d, k| d.opacity(k)),
                )
                .child(p.veil_rim(div().absolute().inset_0().rounded(r)))
                .into_any_element(),
        )
    }

    /// The two pills under the rows: the faint one follows the pointer, the white one the chosen place.
    pub(super) fn render_pills(&mut self, full: bool, chosen: Option<f32>, inset: f32, height: f32, cx: &mut Context<Self>) -> Vec<AnyElement> {
        let p = pal(cx);
        let mut out = Vec::new();
        let bar = move || div().absolute().left(px(inset)).right(px(inset)).rounded(px(liquid::LENS_RADIUS));
        let side = &mut self.side;
        if side.hover_epoch > 0 {
            let (on, y) = (side.hover.is_some(), side.hover_last);
            out.push(
                div()
                    .absolute()
                    .top_0()
                    .left_0()
                    .right_0()
                    .child(bar().h(px(height)).bg(p.hover).with_spring(SharedString::from(format!("hover-{full}-{}", side.hover_epoch)), spring(y, 0.2), |d, y| d.top(px(y))))
                    .with_spring("hover-fade", fade(on), |d, k| d.opacity(k))
                    .into_any_element(),
            );
        }
        if let Some(y) = chosen {
            let (from, to) = match side.pill {
                Some((f, from, to)) if f == full => if to == y { (from, to) } else { (to, y) },
                _ => (y, y),
            };
            side.pill = Some((full, from, to));
            let way = (to - from).abs().max(1.);
            out.push(
                p.pill(bar())
                    .with_spring(SharedString::from(format!("pill-{full}")), spring(to, 0.2), move |d, at| {
                        // longest halfway, like a drop that lets go and lands
                        let k = 1. - ((at - to).abs() / way).clamp(0., 1.);
                        let stretch = 4. * k * (1. - k) * (way * 0.14).min(16.);
                        d.top(px(at - stretch / 2.)).h(px(height + stretch))
                    })
                    .into_any_element(),
            );
        }
        out
    }

    /// The pointer came to the row at `y`, or left it.
    pub(super) fn hover_row(&mut self, y: f32, on: bool, fly: Option<FlyKind>, window: &Window, cx: &mut Context<Self>) {
        let fly = fly.filter(|_| on || !window.last_input_was_keyboard());
        let side = &mut self.side;
        if on {
            // from row to row the pill glides; when the pointer comes from elsewhere it appears in place
            let gliding = side.hover.is_some() || side.hover_left.is_some_and(|t| t.elapsed() < Duration::from_millis(80));
            if !gliding {
                side.hover_epoch += 1;
            }
            side.hover = Some(y);
            side.hover_last = y;
            match fly {
                Some(kind) => self.plan_fly(Some((kind, y)), REST, cx),
                None => self.plan_fly(None, LEAVE, cx),
            }
        } else {
            if side.hover == Some(y) {
                side.hover = None;
                side.hover_left = Some(Instant::now());
            }
            if fly.is_some() {
                self.plan_fly(None, LEAVE, cx);
            }
        }
        cx.notify();
    }

    /// The same for a heading, which has a list but no pill.
    pub(super) fn hover_fly_only(&mut self, y: f32, on: bool, kind: FlyKind, window: &Window, cx: &mut Context<Self>) {
        if on {
            self.plan_fly(Some((kind, y)), REST, cx);
        } else if !window.last_input_was_keyboard() {
            self.plan_fly(None, LEAVE, cx);
        }
    }

    fn plan_fly(&mut self, open: Option<(FlyKind, f32)>, after: Duration, cx: &mut Context<Self>) {
        let is = self.side.fly.as_ref().filter(|f| !f.closing).map(|f| f.kind);
        // the row can hear that the pointer left it after the list heard that it came
        let over = open.is_none() && self.side.fly.as_ref().is_some_and(|f| f.over);
        if over || is == open.map(|(k, _)| k) {
            self.side.fly_plan = None;
            return;
        }
        self.side.fly_plan = Some(cx.spawn(async move |this, cx| {
            cx.background_executor().timer(after).await;
            let _ = this.update(cx, |this, cx| match open {
                Some((kind, y)) => this.open_fly(kind, y, cx),
                None => this.close_fly(cx),
            });
        }));
    }

    pub(super) fn toggle_fly(&mut self, kind: FlyKind, y: f32, cx: &mut Context<Self>) {
        self.side.fly_plan = None;
        if self.side.fly.as_ref().is_some_and(|f| f.kind == kind && !f.closing) {
            self.close_fly(cx);
        } else {
            self.open_fly(kind, y, cx);
        }
    }

    fn open_fly(&mut self, kind: FlyKind, y: f32, cx: &mut Context<Self>) {
        if crate::incognito::active() || self.dialog.is_some() || self.drawer_open {
            return;
        }
        let latest = |id: &str| store::feed_cache_get(id).and_then(|(v, _)| v.into_iter().next()).map(|v| v.title);
        let (rows, count) = match kind {
            FlyKind::Subscriptions => {
                let subs = self.sidebar_data().subs;
                let rows = subs
                    .iter()
                    .take(FLY_ROWS)
                    .map(|c| FlyRow {
                        title: c.name.clone(),
                        detail: latest(&c.channel_id).unwrap_or_else(|| t("Channel").into()),
                        picture: c.avatar.clone(),
                        icon: "circle-user",
                        route: Route::Channel(c.channel_id.clone()),
                    })
                    .collect::<Vec<_>>();
                (rows, subs.len())
            }
            FlyKind::You => {
                let lists = store::playlists();
                let mut rows = Vec::new();
                if let Some(last) = store::history_list("", 1).into_iter().next() {
                    rows.push(FlyRow { title: t("History").into(), detail: last.video.title, picture: Some(last.video.thumbnail), icon: "history", route: Route::History });
                }
                let count = lists.len();
                rows.extend(lists.into_iter().map(|l| FlyRow {
                    title: if l.protected { t(&l.name).to_string() } else { l.name.clone() },
                    detail: tf!("{0} videos", l.count),
                    picture: l.thumbnail.clone(),
                    icon: match l.name.as_str() {
                        "Watch later" => "clock",
                        "Favorites" => "heart",
                        _ => "list-video",
                    },
                    route: Route::LocalPlaylist(l.id),
                }));
                rows.truncate(FLY_ROWS);
                (rows, count)
            }
        };
        if rows.is_empty() {
            return;
        }
        self.side.epoch += 1;
        self.side.fly = Some(Flyout { kind, y, rows, count, chosen: None, closing: false, over: false, epoch: self.side.epoch });
        cx.notify();
    }

    /// Lets the list fade, then takes it away.
    pub(super) fn close_fly(&mut self, cx: &mut Context<Self>) {
        let Some(f) = self.side.fly.as_mut().filter(|f| !f.closing) else { return };
        f.closing = true;
        let epoch = f.epoch;
        self.side.fly_plan = Some(cx.spawn(async move |this, cx| {
            cx.background_executor().timer(Duration::from_millis(180)).await;
            let _ = this.update(cx, |this, cx| {
                if this.side.fly.as_ref().is_some_and(|f| f.closing && f.epoch == epoch) {
                    this.side.fly = None;
                    cx.notify();
                }
            });
        }));
        cx.notify();
    }

    /// Escape and the arrow keys, while the list is open. True when the key was for it.
    pub(super) fn fly_key(&mut self, key: &str, typing: bool, window: &mut Window, cx: &mut Context<Self>) -> bool {
        let Some(f) = self.side.fly.as_mut().filter(|f| !f.closing) else { return false };
        match key {
            "escape" => self.close_fly(cx),
            _ if typing => return false,
            "down" | "up" => {
                f.chosen = step(f.chosen, f.rows.len(), key == "down");
                cx.notify();
            }
            "left" => self.close_fly(cx),
            "enter" | "right" => {
                let Some(route) = f.chosen.map(|i| f.rows[i].route.clone()) else { return false };
                self.close_fly(cx);
                self.go(route, window, cx);
            }
            _ => return false,
        }
        true
    }

    /// The list, for the part of the window below the top bar. `left` is the sidebar's right edge.
    pub(super) fn render_fly(&mut self, left: f32, full: bool, window: &Window, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let focus = store::settings_snapshot().focus_mode;
        let f = self.side.fly.as_ref()?;
        let rem = f32::from(window.rem_size());
        let height = rem * (FLY_HEAD + FLY_ROW * f.rows.len() as f32 + FLY_FOOT) + 2.;
        let room = f32::from(window.viewport_size().height) - 56.;
        let scrolled = if full { f32::from(self.side.scroll.offset().y) } else { 0. };
        let top = fly_top(f.y + scrolled, height, room);
        let (title, all) = match f.kind {
            FlyKind::Subscriptions => ("Subscriptions", Route::Subscriptions),
            FlyKind::You => ("You", Route::Library),
        };
        let mut list = div().flex().flex_col().px_2();
        for (i, r) in f.rows.iter().enumerate() {
            let route = r.route.clone();
            let picture = match (&r.picture, f.kind) {
                (pic, FlyKind::Subscriptions) => avatar(pic.as_deref(), px(rem * 2.125), &r.title, cx),
                (Some(url), _) if !url.is_empty() => img(SharedString::from(url.clone())).w(rems(3.5)).h(rems(1.96875)).object_fit(ObjectFit::Cover).rounded(px(7.)).into_any_element(),
                _ => div().flex().flex_none().items_center().justify_center().w(rems(3.5)).h(rems(1.96875)).rounded(px(7.)).bg(p.chip).child(icon(r.icon).size_4().text_color(p.text)).into_any_element(),
            };
            let wait = 25 * i as u64;
            let whole = 170 + wait;
            list = list.child(
                div()
                    .id(("fly", i))
                    .relative()
                    .flex()
                    .flex_none()
                    .items_center()
                    .gap_3()
                    .h(rems(FLY_ROW))
                    .px_2p5()
                    .rounded(px(liquid::LENS_RADIUS))
                    .cursor_pointer()
                    .when(f.chosen == Some(i), |d| d.bg(p.hover))
                    .hover(move |s| s.bg(p.hover))
                    .child(div().flex_none().child(picture))
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .flex_1()
                            .min_w_0()
                            .child(div().truncate().text_size(rems(0.9375)).font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(r.title.clone()))
                            .child(div().truncate().text_size(rems(0.8125)).text_color(p.text2).child(r.detail.clone())),
                    )
                    .child(icon("chevron-right").size_4().text_color(p.text2))
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.close_fly(cx);
                        navigate(route.clone(), window, cx);
                        cx.notify();
                    }))
                    .with_animation(
                        SharedString::from(format!("fly-in-{}-{i}", f.epoch)),
                        Animation::new(Duration::from_millis(whole)),
                        move |d, k| {
                            let k = ease_out_quint()(((k * whole as f32 - wait as f32) / 170.).clamp(0., 1.));
                            d.opacity(k).top(px(6. * (1. - k)))
                        },
                    ),
            );
        }
        let panel = p
            .float(div().id("flyout").relative().occlude().flex().flex_col().w(rems(20.)).h(px(height)).rounded(px(liquid::CARD_RADIUS)))
            .overflow_hidden()
            .map(|d| p.denser(d))
            .on_hover(cx.listener(|this, over: &bool, window, cx| {
                // a key press ends every hover, though the pointer is still there
                if !*over && window.last_input_was_keyboard() {
                    return;
                }
                if let Some(f) = this.side.fly.as_mut() {
                    f.over = *over;
                }
                if *over {
                    this.side.fly_plan = None;
                } else {
                    this.plan_fly(None, LEAVE, cx);
                }
            }))
            .child(
                div()
                    .flex()
                    .flex_none()
                    .items_center()
                    .gap_2()
                    .h(rems(FLY_HEAD))
                    .px(rems(1.125))
                    .child(div().font_weight(FontWeight::BOLD).text_color(p.text).child(t(title)))
                    .when(!focus, |d| d.child(div().text_sm().text_color(p.text2).child(f.count.to_string()))),
            )
            .child(list)
            .child(
                div()
                    .id("fly-all")
                    .flex()
                    .flex_none()
                    .items_center()
                    .justify_between()
                    .h(rems(FLY_FOOT - 0.5))
                    .mt_2()
                    .px(rems(1.125))
                    .border_t_1()
                    .border_color(p.border)
                    .cursor_pointer()
                    .text_sm()
                    .font_weight(FontWeight::SEMIBOLD)
                    .text_color(p.text)
                    .hover(move |s| s.bg(p.hover))
                    .child(t("See all"))
                    .child(icon("arrow-right").size_4().text_color(p.text2))
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.close_fly(cx);
                        navigate(all.clone(), window, cx);
                    })),
            );
        let shown = fade(!f.closing).from(0.);
        Some(
            deferred(
                div()
                    .absolute()
                    .inset_0()
                    .child(
                        div()
                            .id("fly-scrim")
                            .absolute()
                            .top_0()
                            .bottom_0()
                            .right_0()
                            .left(px(left))
                            .occlude()
                            .on_click(cx.listener(|this, _, _, cx| this.close_fly(cx)))
                            .with_spring(SharedString::from(format!("fly-scrim-{}", f.epoch)), shown.clone(), |d, k| d.bg(black().opacity(0.34 * k.clamp(0., 1.)))),
                    )
                    .child(div().absolute().top(px(top)).child(panel).with_spring(SharedString::from(format!("fly-out-{}", f.epoch)), shown, move |d, k| {
                        // it comes out of its row; GPUI cannot scale an element, so it slides
                        d.left(px(left + 6. - 14. * (1. - k))).opacity(k.clamp(0., 1.))
                    })),
            )
            .into_any_element(),
        )
    }

    /// Clear glass and Focus mode, at the foot of the sidebar.
    pub(super) fn render_quick(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let s = store::settings_snapshot();
        let line = |id: &'static str, ic: &'static str, label: &'static str, on: bool, set: fn(&mut store::Settings, bool)| {
            div()
                .id(id)
                .flex()
                .flex_none()
                .items_center()
                .gap_3()
                .pl_2()
                .pr_2()
                .h(rems(2.5))
                .rounded(px(liquid::LENS_RADIUS))
                .cursor_pointer()
                .text_size(rems(0.9375))
                .font_weight(FontWeight::MEDIUM)
                .text_color(p.text)
                .hover(move |s| s.bg(p.hover))
                .child(div().flex().flex_none().items_center().justify_center().size(rems(1.875)).child(icon(ic).size(rems(1.25)).text_color(p.text)))
                .child(div().flex_1().min_w_0().truncate().child(t(label)))
                .child(liquid::knob(on, 0.8, cx))
                .on_click(move |_, window, cx| {
                    store::update_settings(|s| set(s, !on));
                    apply_theme(Some(window), cx);
                    refresh_all_pages(cx);
                })
        };
        let clear = s.glass_theme && s.glass_look == "clear";
        div()
            .flex()
            .flex_col()
            .flex_none()
            .child(line("q-clear", "droplet", "Clear glass", clear, |s, on| {
                s.glass_look = if on { "clear" } else { "balanced" }.into();
                s.glass_theme |= on;
            }))
            .child(line("q-focus", "moon", "Focus mode", s.focus_mode, |s, on| s.focus_mode = on))
            .into_any_element()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    // GPUI has a `test` attribute too
    use std::prelude::v1::test;

    #[test]
    fn list_stays_inside_the_window() {
        assert_eq!(fly_top(90., 400., 800.), 90.);
        assert_eq!(fly_top(700., 400., 800.), 390.);
        assert_eq!(fly_top(700., 900., 800.), 0.);
    }

    #[test]
    fn arrow_keys_go_round() {
        assert_eq!(step(None, 3, true), Some(0));
        assert_eq!(step(None, 3, false), Some(2));
        assert_eq!(step(Some(2), 3, true), Some(0));
        assert_eq!(step(Some(0), 3, false), Some(2));
        assert_eq!(step(None, 0, true), None);
    }

    #[test]
    fn soft_picture_is_small_and_never_too_bright_or_dark() {
        for (colour, dark) in [([255u8, 255, 255, 255], true), ([0, 0, 0, 255], false), ([255, 230, 0, 255], true), ([0, 0, 160, 255], false)] {
            let made = soften(image::DynamicImage::ImageRgba8(image::RgbaImage::from_pixel(320, 180, image::Rgba(colour))), dark);
            assert_eq!(made.dimensions(), SOFT_SIZE);
            let limit = liquid::glass_limit(dark);
            for px in made.pixels() {
                let c: Hsla = Rgba { r: px.0[2] as f32 / 255., g: px.0[1] as f32 / 255., b: px.0[0] as f32 / 255., a: 1. }.into();
                let l = luminance(c);
                assert!(if dark { l <= luminance(limit) + 0.01 } else { l >= luminance(limit) - 0.01 }, "{colour:?}: {l}");
            }
        }
    }

    #[test]
    fn springs_settle_quickly() {
        let time = |c: SpringConfig| c.settle_time(SpringState { position: 0., velocity: 0. }, 1., 0.02).as_millis();
        assert!((150..=400).contains(&time(GLIDE)), "{}", time(GLIDE));
        assert!((80..=260).contains(&time(SPRING_OUT)), "{}", time(SPRING_OUT));
    }
}
