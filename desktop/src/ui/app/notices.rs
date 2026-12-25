//! The bell in the top bar, the list it opens, and the small pill of an update.
use super::*;
use crate::notify::{self, Kind, Notice, Notices};
use crate::updater::Status;

/// Rows drawn at first; "Show more" adds as many again.
const STEP: usize = 40;

/// The open list: what it shows of it.
#[derive(Clone, Copy)]
pub(super) struct Panel {
    kind: Option<Kind>,
    rows: usize,
}

/// Opens what a clicked notification is about; without one, the list itself.
pub fn open_notice(key: &str, window: &mut Window, cx: &mut App) {
    let found = cx.try_global::<Notices>().and_then(|n| n.list.iter().find(|n| n.key == key).cloned());
    if key == "downloads" {
        navigate_in_current_tab(Route::Downloads, window, cx);
        return;
    }
    let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) else { return };
    match found {
        Some(n) => app.update(cx, |a, cx| a.open_notice(&n, window, cx)),
        None => app.update(cx, |a, cx| {
            a.dl_panel = false;
            a.notices = Some(Panel { kind: None, rows: STEP });
            cx.notify();
        }),
    }
}

/// Draws the page anew if it is the one that is open.
pub fn notify_page(route: &Route, cx: &mut App) {
    let route = route.clone();
    // the shell can be in the middle of an update itself, and can't be read then
    cx.defer(move |cx| {
        let Some(app) = cx.try_global::<AppHandle>().and_then(|h| h.0.upgrade()) else { return };
        let app = app.read(cx);
        if app.route == route {
            let page = app.page.entity_id();
            cx.notify(page);
        }
    });
}

/// A number in the corner of a button.
pub(super) fn badge(n: usize, cx: &App) -> impl IntoElement + use<> {
    let p = pal(cx);
    let shown = !store::settings_snapshot().focus_mode;
    div()
        .absolute()
        .top(px(1.))
        .right(px(0.))
        .min_w(px(16.))
        .h(px(16.))
        .px(px(4.))
        .flex()
        .items_center()
        .justify_center()
        .rounded_full()
        .bg(p.fill)
        .text_size(px(10.))
        .font_weight(FontWeight::BOLD)
        .text_color(p.on_accent)
        .child(if n > 99 { "99+".to_string() } else { n.to_string() })
        .with_spring("badge", super::side::fade(shown), |d, k| d.opacity(k))
}

impl AppView {
    pub(super) fn close_panels(&mut self) -> bool {
        let open = self.dl_panel || self.notices.is_some();
        self.dl_panel = false;
        self.notices = None;
        open
    }

    fn open_notice(&mut self, n: &Notice, window: &mut Window, cx: &mut Context<Self>) {
        self.notices = None;
        cx.notify();
        // this view is being updated: what reads it waits until it is done
        let (key, kind, target) = (n.key.clone(), n.kind, n.target.clone());
        window.defer(cx, move |window, cx| {
            notify::mark_read(&key, cx);
            match kind {
                Kind::Video => navigate(Route::Watch { id: target, playlist: None, start: None }, window, cx),
                Kind::Download => navigate(Route::Downloads, window, cx),
                Kind::Update => match crate::updater::status(cx) {
                    Status::Available(_) | Status::Downloading(..) | Status::Ready(_) | Status::Installing(_) => open_dialog(Dialog::Update, window, cx),
                    _ => crate::updater::check_now(true, cx),
                },
            }
        });
    }

    pub(super) fn render_bell(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let unread = cx.try_global::<Notices>().map_or(0, |n| n.unread);
        let open = self.notices.is_some();
        icon_button("bell", "bell", cx)
            .size(rems(CAPSULE - 0.5))
            .relative()
            .when(open, |d| d.bg(p.hover))
            .when(unread > 0, |d| d.child(badge(unread, cx)))
            .when(!open, |d| d.tooltip(|window, cx| gpui_kit::component::tooltip::Tooltip::new(t("Notifications")).build(window, cx)))
            .on_click(cx.listener(|this, _, _, cx| {
                let open = this.notices.is_some();
                this.close_panels();
                this.notices = (!open).then_some(Panel { kind: None, rows: STEP });
                cx.notify();
            }))
            .into_any_element()
    }

    /// An update that is on its way or waits for its restart. It never covers anything.
    pub(super) fn render_update_pill(&mut self, roomy: bool, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = pal(cx);
        let (label, done, ready) = match crate::updater::status(cx) {
            Status::Downloading(_, f) => (if roomy { tf!("Update {0}%", format_args!("{:.0}", f * 100.)) } else { format!("{:.0}%", f * 100.) }, f, false),
            Status::Ready(_) => (if roomy { t("Restart to update").to_string() } else { t("Update").to_string() }, 1., true),
            Status::Installing(_) => (t("Installing…").to_string(), 1., false),
            _ => return None,
        };
        Some(
            div()
                .id("update-pill")
                .relative()
                .flex()
                .flex_none()
                .items_center()
                .gap_1p5()
                .h(rems(2.25))
                .px_3()
                .rounded_full()
                .overflow_hidden()
                .cursor_pointer()
                .text_xs()
                .font_weight(FontWeight::SEMIBOLD)
                .map(|d| if ready { p.filled(d) } else { d.bg(p.chip).text_color(p.text) })
                .hover(|s| s.opacity(0.9))
                .when(!ready, |d| d.child(div().absolute().left_0().top_0().bottom_0().w(relative(done.clamp(0., 1.))).bg(p.wash(0.5))))
                .child(div().relative().flex().child(icon(if ready { "rotate-cw" } else { "arrow-down-to-line" }).size_3p5().text_color(if ready { p.on_accent } else { p.text2 })))
                .child(div().relative().child(label))
                .on_click(|_, window, cx| open_dialog(Dialog::Update, window, cx))
                .into_any_element(),
        )
    }

    pub(super) fn render_notices(&mut self, window: &Window, cx: &mut Context<Self>) -> Option<AnyElement> {
        let Panel { kind, rows } = self.notices?;
        let p = pal(cx);
        let (all, unread) = cx.try_global::<Notices>().map(|n| (n.list.clone(), n.unread)).unwrap_or_default();
        let mut shown: Vec<Notice> = all.iter().filter(|n| kind.is_none_or(|k| n.kind == k)).cloned().collect();
        let total = shown.len();
        shown.truncate(rows);
        let text_btn = |id: &'static str, label: &'static str| {
            div()
                .id(id)
                .flex_none()
                .px_2p5()
                .py_1()
                .rounded_full()
                .text_sm()
                .font_weight(FontWeight::MEDIUM)
                .text_color(p.link)
                .cursor_pointer()
                .hover(move |s| s.bg(p.hover))
                .child(t(label))
        };
        let filters = [(None, "All"), (Some(Kind::Video), "Videos"), (Some(Kind::Download), "Downloads"), (Some(Kind::Update), "Updates")];
        let mut tabs = div().flex().flex_none().mx_4().mb_2().p(px(3.)).gap(px(2.)).rounded_full().bg(p.chip);
        for (i, (k, label)) in filters.into_iter().enumerate() {
            let active = k == kind;
            tabs = tabs.child(
                div()
                    .id(("notice-kind", i))
                    .flex()
                    .flex_1()
                    .min_w_0()
                    .items_center()
                    .justify_center()
                    .h(px(32.))
                    .rounded_full()
                    .cursor_pointer()
                    .text_sm()
                    .when(active, |d| p.lens(d).text_color(p.text).font_weight(FontWeight::BOLD))
                    .when(!active, |d| d.text_color(p.text).hover(move |s| s.bg(p.hover)))
                    .child(div().px_1().truncate().child(t(label)))
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.notices = Some(Panel { kind: k, rows: STEP });
                        cx.notify();
                    })),
            );
        }
        let slim = f32::from(window.viewport_size().width) < NO_SIDEBAR_BELOW;
        let most = (f32::from(window.viewport_size().height) - 260.).clamp(160., 520.);
        // its own list per kind, so each starts at its top
        let mut list = div().id(SharedString::from(format!("notice-list-{kind:?}"))).flex().flex_col().max_h(px(most)).overflow_y_scroll().pb_2();
        if shown.is_empty() {
            let (title, text) = match kind {
                _ if !store::settings_snapshot().notify => ("Notifications are off", "Turn them on in Settings to hear about new videos, downloads and updates."),
                None | Some(Kind::Video) => ("You're all caught up", "New videos from the channels you follow appear here."),
                Some(Kind::Download) => ("You're all caught up", "Finished downloads appear here."),
                Some(Kind::Update) => ("You're all caught up", "New versions of BBM-Tube appear here."),
            };
            list = list.child(
                div()
                    .flex()
                    .flex_col()
                    .items_center()
                    .gap_1()
                    .px_8()
                    .pt_6()
                    .pb_8()
                    .child(liquid::tile("bell", 4., cx))
                    .child(div().mt_2().font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(t(title)))
                    .child(div().text_sm().text_center().text_color(p.text2).child(t(text))),
            );
        }
        let today = |at: i64| {
            let day = |at: i64| chrono::DateTime::from_timestamp(at, 0).map(|d| d.with_timezone(&chrono::Local).date_naive());
            day(at) >= day(crate::api::json::now())
        };
        let mut group = None;
        for n in &shown {
            let now = today(n.at);
            if group != Some(now) {
                group = Some(now);
                list = list.child(div().flex_none().px_4().pt_2().pb_1().text_xs().font_weight(FontWeight::SEMIBOLD).text_color(p.text2).child(if now { t("Today") } else { t("Earlier") }));
            }
            list = list.child(self.notice_row(n, cx));
        }
        if total > shown.len() {
            list = list.child(div().flex().flex_none().justify_center().py_2().child(text_btn("notice-more", "Show more").on_click(cx.listener(move |this, _, _, cx| {
                this.notices = Some(Panel { kind, rows: rows + STEP });
                cx.notify();
            }))));
        }
        let some = total > 0;
        Some(
            deferred(
                div()
                    .absolute()
                    .inset_0()
                    .child(div().id("notice-scrim").absolute().inset_0().occlude().on_mouse_down(
                        MouseButton::Left,
                        cx.listener(|this, _, _, cx| {
                            this.notices = None;
                            cx.notify();
                        }),
                    ))
                    .child(
                        div()
                            .id("notices")
                            .occlude()
                            .absolute()
                            .top(rems(3.5))
                            .right(px(if slim { 12. } else { 120. }))
                            .w(px(420f32.min(f32::from(window.viewport_size().width) - 24.)))
                            .rounded(px(liquid::PANE_RADIUS))
                            .map(|d| p.panel(d))
                            .flex()
                            .flex_col()
                            .child(
                                div()
                                    .flex()
                                    .flex_none()
                                    .items_center()
                                    .justify_between()
                                    .gap_2()
                                    .pl_4()
                                    .pr_2()
                                    .pt_3()
                                    .pb_2()
                                    .child(div().min_w_0().truncate().text_lg().font_weight(FontWeight::BOLD).text_color(p.text).child(t("Notifications")))
                                    .when(unread > 0, |d| d.child(text_btn("notice-read", "Mark all as read").on_click(|_, _, cx| notify::mark_all_read(cx)))),
                            )
                            .child(tabs)
                            .child(list)
                            .child(
                                div()
                                    .flex()
                                    .flex_none()
                                    .items_center()
                                    .justify_between()
                                    .px_2()
                                    .py_2()
                                    .border_t_1()
                                    .border_color(p.border)
                                    .child(text_btn("notice-settings", "Notification settings").on_click(|_, window, cx| settings::open_notifications(window, cx)))
                                    .when(some, |d| d.child(text_btn("notice-clear", "Clear all").on_click(move |_, _, cx| notify::clear(kind, cx)))),
                            ),
                    ),
            )
            .with_priority(3)
            .into_any_element(),
        )
    }

    fn notice_row(&self, n: &Notice, cx: &mut Context<Self>) -> Stateful<Div> {
        let p = pal(cx);
        let radius = rems(0.375 * thumbnail_corner_scale());
        let when = crate::api::json::relative_from_ts(n.at);
        let failed = n.kind == Kind::Download && n.text == "failed";
        let what = match n.kind {
            Kind::Video => n.text.clone(),
            Kind::Download if failed => t("Download failed").to_string(),
            Kind::Download => t("Download finished").to_string(),
            Kind::Update => notify::update_line(&n.text).to_string(),
        };
        let picture = div().flex_none().w(px(88.)).h(px(50.)).rounded(radius).overflow_hidden().flex().items_center().justify_center();
        let picture = if n.image.is_empty() {
            picture.child(crate::ui::logo(px(40.)))
        } else {
            picture.bg(p.chip).child(img(n.image.clone()).size_full().rounded(radius).object_fit(ObjectFit::Cover))
        };
        let group = SharedString::from(format!("notice-{}", n.key));
        let small = |id: String, name: &'static str, tip: &'static str| {
            div()
                .id(SharedString::from(id))
                .flex()
                .flex_none()
                .items_center()
                .justify_center()
                .size_7()
                .rounded_full()
                .cursor_pointer()
                .hover(move |s| s.bg(p.pressed()))
                .tooltip(move |window, cx| gpui_kit::component::tooltip::Tooltip::new(t(tip)).build(window, cx))
                .child(icon(name).size_4().text_color(p.text2))
        };
        let (read_key, gone_key, item) = (n.key.clone(), n.key.clone(), n.clone());
        div()
            .id(group.clone())
            .group(group.clone())
            .relative()
            .flex()
            .flex_none()
            .items_center()
            .gap_3()
            .mx_2()
            .pl_4()
            .pr_3()
            .py_2()
            .rounded_xl()
            .cursor_pointer()
            .hover(move |s| s.bg(p.hover))
            .on_click(cx.listener(move |this, _, window, cx| this.open_notice(&item, window, cx)))
            // not read yet
            .when(!n.read, |d| d.child(div().absolute().left(px(5.)).top(relative(0.5)).mt(px(-3.)).size(px(6.)).rounded_full().bg(p.accent)))
            .child(picture)
            .child(
                div()
                    .flex()
                    .flex_col()
                    .flex_1()
                    .min_w_0()
                    .gap_0p5()
                    .child(div().text_sm().line_clamp(2).text_ellipsis().font_weight(if n.read { FontWeight::NORMAL } else { FontWeight::SEMIBOLD }).text_color(p.text).child(n.title.clone()))
                    .child(div().text_xs().line_clamp(2).text_ellipsis().text_color(if failed { liquid::readable(rgb(0xff4e45).into(), &p.grounds(), p.text) } else { p.text2 }).child(if what.is_empty() { when } else { format!("{what} · {when}") })),
            )
            .child(
                // over the end of the text, so that it has the whole width otherwise
                div()
                    .absolute()
                    .right_2()
                    .top(relative(0.5))
                    .mt(px(-14.))
                    .flex()
                    .rounded_full()
                    .bg(Hsla { a: 1., ..p.surface2 })
                    .opacity(0.)
                    .group_hover(group, |s| s.opacity(1.))
                    .when(!n.read, |d| {
                        d.child(small(format!("nr-{}", n.key), "check", "Mark as read").on_click(move |_, _, cx| {
                            cx.stop_propagation();
                            notify::mark_read(&read_key, cx);
                        }))
                    })
                    .child(small(format!("nx-{}", n.key), "x", "Remove from the list").on_click(move |_, _, cx| {
                        cx.stop_propagation();
                        notify::remove(&gone_key, cx);
                    })),
            )
    }
}
