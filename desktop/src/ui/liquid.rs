//! The one place for the look of the app's glass: its colours, radii, rims and the marks on it.
//! GPUI has no blur behind an element, so a pane that lies over a page is denser than one that
//! stands on the window's own backdrop.
use super::*;

/// Panes that hold a whole part of the window: the sidebar, dialogs.
pub const PANE_RADIUS: f32 = 26.;
/// Cards on a page, and lists that open over it.
pub const CARD_RADIUS: f32 = 22.;
/// What is chosen inside a pane.
pub const LENS_RADIUS: f32 = 14.;
/// Free space around a floating pane.
pub const GAP: f32 = 10.;
/// Height of the bar at the foot of a narrow window, as on the phone.
pub const BAR_HEIGHT: f32 = 62.;

/// Contrast of two solid colours, from 1 to 21.
pub fn contrast(a: Hsla, b: Hsla) -> f32 {
    let (a, b) = (luminance(a) + 0.05, luminance(b) + 0.05);
    a.max(b) / a.min(b)
}

/// `top` painted over `under`; unlike `Hsla::blend`, both may be see-through.
pub fn over(top: Hsla, under: Hsla) -> Hsla {
    let (t, u) = (Rgba::from(top), Rgba::from(under));
    let a = t.a + u.a * (1. - t.a);
    if a <= 0. {
        return hsla(0., 0., 0., 0.);
    }
    let mix = |t_: f32, u_: f32| (t_ * t.a + u_ * u.a * (1. - t.a)) / a;
    Rgba { r: mix(t.r, u.r), g: mix(t.g, u.g), b: mix(t.b, u.b), a }.into()
}

/// `c`, moved towards white or black just until it can be read on every one of `grounds`.
pub fn readable(c: Hsla, grounds: &[Hsla], towards: Hsla) -> Hsla {
    distinct(c, grounds, towards, 4.6)
}

fn distinct(c: Hsla, grounds: &[Hsla], towards: Hsla, least: f32) -> Hsla {
    let mut out = c;
    for _ in 0..80 {
        if grounds.iter().all(|g| contrast(out, *g) >= least) {
            break;
        }
        out = over(towards.opacity(0.04), out);
    }
    out
}

/// The brightest grey (in the dark theme) or the darkest (in the light one) that the picture
/// behind the sidebar's glass may have, so that every text on it stays readable.
pub fn glass_limit(dark: bool) -> Hsla {
    hsla(0., 0., if dark { 0.36 } else { 0.68 }, 1.)
}

/// A colour of that picture, brought within the limit.
pub fn within_glass([mut r, mut g, mut b]: [f32; 3], dark: bool) -> [f32; 3] {
    let limit = luminance(glass_limit(dark));
    for _ in 0..80 {
        let l = luminance(Rgba { r, g, b, a: 1. }.into());
        if if dark { l <= limit } else { l >= limit } {
            break;
        }
        let step = |v: f32| if dark { v * 0.95 } else { v + (1. - v) * 0.05 };
        (r, g, b) = (step(r), step(g), step(b));
    }
    [r, g, b]
}

/// How much of the glass's own colour lies over the picture.
pub fn veil_strength(look: &str) -> f32 {
    match look {
        "clear" => VEIL_CLEAR,
        "solid" => 0.82,
        _ => 0.54,
    }
}
const VEIL_CLEAR: f32 = 0.38;

fn edge(color: Hsla, x: f32, y: f32) -> BoxShadow {
    BoxShadow { color, offset: point(px(x), px(y)), blur_radius: px(0.), spread_radius: px(0.), inset: true }
}

/// The lower edge of the white pill, and what is written on it.
const PILL_LOW: Hsla = Hsla { h: 0., s: 0., l: 0.93, a: 1. };
pub(super) const PILL_TEXT: Hsla = Hsla { h: 0., s: 0., l: 0.07, a: 1. };

fn soft(color: Hsla, y: f32, blur: f32, spread: f32) -> BoxShadow {
    BoxShadow { color, offset: point(px(0.), px(y)), blur_radius: px(blur), spread_radius: px(spread), inset: false }
}

impl Pal {
    fn ink(&self) -> Hsla {
        if self.dark { white() } else { black() }
    }

    /// Light caught by the rim at two corners, and the shadow the pane throws.
    pub(super) fn depth(&self, deep: bool) -> Vec<BoxShadow> {
        let (lit, low) = if self.dark { (0.26, 0.12) } else { (0.95, 0.55) };
        let mut all = vec![edge(white().opacity(lit), 1., 1.), edge(white().opacity(low), -1., -1.)];
        let k = if self.dark { 0.42 } else { 0.13 };
        if deep {
            all.push(soft(black().opacity(k), 14., 38., -6.));
        } else {
            all.push(soft(black().opacity(k * 0.6), 4., 14., -3.));
        }
        all
    }

    // Tiny inset edges instead of blur or scaling on every tile.
    pub(super) fn relief(&self, highlighted: bool) -> Vec<BoxShadow> {
        let glint = if highlighted { 0.55 } else if self.dark { 0.20 } else { 0.46 };
        let low = if highlighted { 0.32 } else { 0.15 };
        vec![edge(white().opacity(glint), 0., 1.), edge(black().opacity(low), 0., -1.)]
    }

    pub(super) fn engraved(&self) -> Vec<BoxShadow> {
        vec![edge(black().opacity(0.26), 0., 1.), edge(white().opacity(0.24), 0., -1.)]
    }

    /// The light along the upper edge of a chip or button.
    pub fn lit(&self) -> BoxShadow {
        edge(white().opacity(if self.dark { 0.12 } else { 0.7 }), 0., 1.)
    }

    fn glass_body(&self, tint: f32) -> Background {
        let base: Hsla = if self.dark { rgb(0x15161b).into() } else { rgb(0xf7f7fa).into() };
        let base = over(self.accent.opacity(0.04), base).opacity(tint);
        let sheen = white().opacity(if self.dark { 0.08 } else { 0.55 });
        linear_gradient(180., linear_color_stop(over(sheen, base), 0.), linear_color_stop(base, 0.7))
    }

    /// A pane that floats on the window's backdrop: the sidebar, the capsules of the top bar.
    pub fn pane<E: Styled>(&self, d: E, deep: bool) -> E {
        let tint = if self.light == 0. { 1. } else { 0.60 };
        d.bg(self.glass_body(tint)).border_1().border_color(self.rim().opacity(0.7)).shadow(self.depth(deep))
    }

    /// A pane that floats over a page, whose pictures must not disturb what stands on it.
    pub fn float<E: Styled>(&self, d: E) -> E {
        d.bg(self.glass_body(if self.light == 0. { 1. } else { 0.93 })).border_1().border_color(self.rim()).shadow(self.depth(true))
    }

    /// The glass's own colour over the picture behind it.
    pub(super) fn veil<E: Styled>(&self, d: E) -> E {
        d.bg(self.glass_body(1.))
    }

    /// The light on that glass, which does not fade with its colour.
    pub(super) fn veil_rim<E: Styled>(&self, d: E) -> E {
        let mut rim = self.depth(false);
        rim.truncate(2);
        d.shadow(rim)
    }

    /// The solid mark of the chosen place in the sidebar, with dark writing in both themes.
    pub(super) fn pill<E: Styled>(&self, d: E) -> E {
        d.bg(linear_gradient(180., linear_color_stop(white(), 0.), linear_color_stop(PILL_LOW, 1.)))
            .shadow(vec![soft(black().opacity(if self.dark { 0.35 } else { 0.16 }), 3., 10., -2.), edge(white(), 0., 1.)])
    }

    /// The icon on it: the accent, dark enough to see.
    pub(super) fn pill_tint(&self) -> Hsla {
        distinct(self.accent, &[PILL_LOW], black(), 3.1)
    }

    /// For a pane over a page that holds small text of its own.
    pub(super) fn denser<E: Styled>(&self, d: E) -> E {
        d.bg(self.glass_body(if self.light == 0. { 1. } else { 0.975 }))
    }

    /// The mark of the chosen place: a neutral lens with a breath of the accent.
    pub fn lens<E: Styled>(&self, d: E) -> E {
        let [top, low] = self.lens_colors();
        d.bg(linear_gradient(180., linear_color_stop(top, 0.), linear_color_stop(low, 1.)))
            .shadow(vec![edge(white().opacity(if self.dark { 0.22 } else { 0.8 }), 1., 1.), edge(self.ink().opacity(0.07), -1., -1.)])
    }

    pub fn lens_colors(&self) -> [Hsla; 2] {
        let ink = self.ink().opacity(if self.dark { 0.12 } else { 0.055 });
        [over(self.accent.opacity(if self.dark { 0.16 * (1. - 0.8 * luminance(self.accent)) } else { 0.24 }), ink), over(self.accent.opacity(if self.dark { 0. } else { 0.06 }), ink)]
    }

    /// A bead of the accent's own light: the microphone, and nothing else but what matters most.
    pub fn bead<E: Styled>(&self, d: E) -> E {
        d.bg(self.sheen()).shadow(vec![
            edge(white().opacity(0.55), 1., 1.),
            edge(white().opacity(0.18), -1., -1.),
            soft(self.accent.opacity(if self.dark { 0.45 } else { 0.35 }), 2., 14., 0.),
        ])
    }

    /// The main button of a dialog or card.
    pub fn filled<E: Styled>(&self, d: E) -> E {
        d.bg(self.sheen()).text_color(self.on_accent).shadow(vec![edge(white().opacity(0.35), 0., 1.), soft(self.accent.opacity(0.28), 3., 12., -2.)])
    }

    /// A field one can write in, set into the glass.
    pub fn well(&self) -> Hsla {
        if self.dark { black().opacity(0.26) } else { white().opacity(0.72) }
    }

    /// Everything that text can lie on, as solid colours, brightest and darkest spots included.
    pub fn grounds(&self) -> Vec<Hsla> {
        let lit = |c: Hsla| over(self.accent2.opacity(self.light * 0.85), over(self.accent.opacity(self.light), c));
        let base: Hsla = if self.dark { rgb(0x15161b).into() } else { rgb(0xf7f7fa).into() };
        let pages = if self.light == 0. { vec![self.bg] } else { vec![self.bg, lit(self.bg), lit(self.glow)] };
        let mut out = Vec::new();
        if self.light > 0. {
            // the sidebar over its picture, at the clearest
            let veil = over(base.opacity(VEIL_CLEAR), glass_limit(self.dark));
            out.extend([veil, over(white().opacity(VEIL_CLEAR * if self.dark { 0.08 } else { 0.55 }), veil)]);
        }
        for page in pages {
            let card = over(self.surface, page);
            let pane = over(base.opacity(if self.light == 0. { 1. } else { 0.60 }), page);
            let sheet = over(self.surface2, page);
            let bright = over(white().opacity(if self.dark { 0.08 } else { 0.55 }), sheet);
            out.extend([page, card, pane, over(white().opacity(if self.dark { 0.08 } else { 0.55 }), pane), sheet, bright, over(self.chip, page), over(self.chip, sheet)]);
        }
        out
    }

    /// Whether the main text is easy to read on everything, chosen and hovered places included.
    pub(super) fn clear(&self) -> bool {
        let [top, low] = self.lens_colors();
        self.grounds().into_iter().all(|g| [top, low, self.hover].into_iter().all(|on| contrast(self.text, over(on, g)) >= 4.55))
    }

    /// Settles the colours of text once all others are known.
    pub(super) fn legible(mut self) -> Self {
        let towards = self.ink();
        let grounds = self.grounds();
        self.text2 = readable(self.text2, &grounds, towards);
        self.text3 = readable(self.text3, &grounds, towards);
        // links are the accent itself, light or dark enough to read; the icon on the lens is one too
        self.link = readable(self.accent, &grounds, towards);
        let lens: Vec<Hsla> = grounds.iter().map(|g| over(self.lens_colors()[0], *g)).collect();
        self.tint = distinct(self.accent, &lens, towards, 3.1);
        // text on the accent: white, with the accent a little deeper where that takes it, or dark on a bright one
        let dark_ink = hsla(0., 0., 0.05, 1.);
        self.on_accent = if contrast(white(), self.accent) >= 3.1 { white() } else { dark_ink };
        let away = if self.on_accent == white() { black() } else { white() };
        self.fill = readable_under(self.accent, self.on_accent, away);
        self.fill2 = readable_under(self.accent2, self.on_accent, away);
        self
    }
}

/// `c`, moved until `text` can be read on it.
fn readable_under(c: Hsla, text: Hsla, towards: Hsla) -> Hsla {
    readable(c, &[text], towards)
}

/// The line icon for a place or a page of the settings. One calm style for all of them.
pub fn line_icon(name: &str) -> &'static str {
    match name {
        "home" => "house",
        "shorts" => "zap",
        "subscriptions" => "tv",
        "library" => "circle-user",
        "history" => "history",
        "playlists" => "list-video",
        "later" => "clock",
        "favorites" => "heart",
        "liked" => "thumbs-up",
        "downloads" => "download",
        "music" => "music",
        "gaming" => "gamepad-2",
        "news" => "newspaper",
        "sports" => "trophy",
        "live" => "radio",
        "fashion" => "shirt",
        "learning" => "graduation-cap",
        "settings" => "settings",
        "general" => "palette",
        "player" => "circle-play",
        "gestures" => "sliders-horizontal",
        "sponsorblock" => "skip-forward",
        "content" => "eye",
        "privacy" => "shield",
        "network" => "globe",
        "bells" => "bell",
        "backup" => "arrow-left-right",
        "about" => "info",
        _ => "flame",
    }
}

/// A line icon in a small tile of the accent, for headings.
pub fn tile(name: &str, size: f32, cx: &App) -> Div {
    let p = pal(cx);
    p.filled(div().flex().flex_none().items_center().justify_center().size(rems(size)).rounded(rems(size * 0.3)))
        .child(icon(name).size(rems(size * 0.54)).text_color(p.on_accent))
}

/// The same tile in neutral glass, with the icon in the colour of the text.
pub fn glass_tile(name: &str, size: f32, cx: &App) -> Div {
    let p = pal(cx);
    p.pane(div().flex().flex_none().items_center().justify_center().size(rems(size)).rounded(rems(size * 0.3)), false)
        .child(icon(name).size(rems(size * 0.46)).text_color(p.text))
}

/// A switch that slides and changes colour once, then rests. `k` is its size, 1 in the settings.
pub fn knob(on: bool, k: f32, cx: &App) -> Div {
    let p = pal(cx);
    let glide = |to: f32| SpringAnimation::new(SpringConfig::new(700., 48., 1.)).to(to).with_epsilon(0.004);
    let to = if on { 1. } else { 0. };
    div()
        .relative()
        .flex_none()
        .w(rems(3.125 * k))
        .h(rems(1.75 * k))
        .rounded_full()
        .bg(p.text.opacity(if p.dark { 0.24 } else { 0.22 }))
        .child(div().absolute().inset_0().rounded_full().bg(p.sheen()).with_spring("on", glide(to), |d, v| d.opacity(v.clamp(0., 1.))))
        .child(
            div()
                .absolute()
                .top(rems(0.1875 * k))
                .w(rems(1.5625 * k))
                .h(rems(1.375 * k))
                .rounded_full()
                .bg(white())
                .shadow_md()
                .with_spring("knob", glide(to), move |d, v| d.left(rems((0.1875 + 1.1875 * v) * k))),
        )
}

/// A part of a page that has just been opened: it rises into place, `nth` after the first.
/// It runs once; a page that stays open does not repeat it.
pub fn arrive(el: Div, id: impl Into<SharedString>, nth: u64) -> impl IntoElement {
    let (wait, run) = (30. * nth as f32, 220.);
    let whole = wait + run;
    el.relative().with_animation(id.into(), Animation::new(std::time::Duration::from_millis(whole as u64)), move |d, k| {
        let k = ease_out_quint()(((k * whole - wait) / run).clamp(0., 1.));
        d.opacity(k).top(px(8. * (1. - k)))
    })
}

/// The round button of the microphone.
pub fn voice_bead(id: &'static str, size: f32, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    p.bead(div().id(id).flex().flex_none().items_center().justify_center().size(rems(size)).rounded_full().cursor_pointer())
        .hover(|s| s.opacity(0.9))
        .active(|s| s.opacity(0.75))
        .tooltip(|window, cx| gpui_kit::component::tooltip::Tooltip::new(crate::i18n::t("Search by voice")).build(window, cx))
        .child(icon("mic-wave").size(rems(size * 0.62)).text_color(p.on_accent))
}

#[cfg(test)]
mod tests {
    use super::*;
    // GPUI has a `test` attribute too
    use std::prelude::v1::test;

    fn every_look(mut f: impl FnMut(&Pal, String)) {
        for dark in [true, false] {
            for look in ["clear", "balanced", "solid", "off"] {
                for accent in crate::ui::app_icon::ACCENTS.into_iter().chain([0xFFFFFF, 0x000000, 0xFFFF00]) {
                    let mut s = crate::store::Settings { accent, glass_theme: look != "off", ..Default::default() };
                    if look != "off" {
                        s.glass_look = look.into();
                    }
                    f(&Pal::from_settings(dark, &s), format!("dark {dark}, {look}, {accent:06x}"));
                }
            }
        }
    }

    #[test]
    fn all_text_is_easy_to_read_with_every_accent() {
        every_look(|p, name| {
            for g in p.grounds() {
                for (what, c) in [("text", p.text), ("text2", p.text2), ("text3", p.text3), ("link", p.link)] {
                    assert!(contrast(c, g) >= 4.5, "{what} on {g:?}: {} ({name})", contrast(c, g));
                }
                for (what, on) in [("lens", p.lens_colors()[0]), ("lens", p.lens_colors()[1]), ("hover", p.hover)] {
                    assert!(contrast(p.text, over(on, g)) >= 4.5, "text on {what} over {:?}: {} ({name})", Rgba::from(g), contrast(p.text, over(on, g)));
                }
                assert!(contrast(PILL_TEXT, PILL_LOW) >= 4.5 && contrast(p.pill_tint(), PILL_LOW) >= 3., "white pill ({name})");
                assert!(contrast(p.tint, over(p.lens_colors()[0], g)) >= 3., "icon on lens ({name})");
            }
        });
    }

    #[test]
    fn text_on_the_accent_is_easy_to_read() {
        every_look(|p, name| {
            for i in 0..=10 {
                let g = over(p.fill2.opacity(i as f32 / 10.), p.fill);
                assert!(contrast(p.on_accent, g) >= 4.5, "{i}: {} ({name})", contrast(p.on_accent, g));
            }
        });
    }

    #[test]
    fn panes_over_pictures_stay_readable() {
        every_look(|p, name| {
            for behind in [white(), black()] {
                let base: Hsla = if p.dark { rgb(0x15161b).into() } else { rgb(0xf7f7fa).into() };
                let g = over(p.lens_colors()[0], over(base.opacity(0.93), behind));
                assert!(contrast(p.text, g) >= 4.5, "bar over {behind:?} ({name})");
                assert!(contrast(p.text2, over(p.surface2, behind)) >= 4.5, "panel over {behind:?} ({name})");
            }
        });
    }

    #[test]
    fn every_place_has_its_line_icon() {
        use gpui_kit::AssetSource;
        for name in ["home", "shorts", "subscriptions", "library", "history", "playlists", "later", "favorites", "liked", "downloads", "music", "gaming", "news", "sports", "live", "fashion", "learning", "settings", "general", "player", "gestures", "sponsorblock", "content", "privacy", "network", "bells", "backup", "about", "other"] {
            let path = format!("icons/{}.svg", line_icon(name));
            assert!(crate::assets::Assets.load(&path).ok().flatten().is_some(), "{path}");
        }
    }

    #[test]
    fn colours_mix_like_paint() {
        let c = over(white().opacity(0.5), black());
        assert!((Rgba::from(c).r - 0.5).abs() < 0.01 && c.a == 1.);
        assert_eq!(over(white().opacity(0.), black().opacity(0.)).a, 0.);
        assert!((over(white().opacity(0.5), black().opacity(0.5)).a - 0.75).abs() < 0.001);
        assert!((contrast(white(), black()) - 21.).abs() < 0.1);
    }
}
