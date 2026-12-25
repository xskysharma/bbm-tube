//! Every followed channel: searched, sorted, and by name under its letter with the alphabet at the side.
use crate::i18n::{t, tf};
use crate::store::{self, Subscription, SubscriptionOrder};
use crate::ui::app::{MenuItem, Route, confirm, navigate, open_menu, prompt_text};
use crate::ui::widgets::*;
use crate::ui::*;
use gpui_kit::component::input::{Input, InputState};
use std::collections::HashMap;

/// Whether a channel's newest video is from the last day.
pub fn is_fresh(newest: Option<i64>) -> bool {
    newest.is_some_and(|at| crate::api::json::now() - at < 86_400)
}

/// Each channel's newest video. What is still to come doesn't count.
pub fn newest_videos(videos: &[crate::api::types::VideoItem]) -> HashMap<String, i64> {
    let now = crate::api::json::now();
    let mut newest: HashMap<String, i64> = HashMap::new();
    for v in videos {
        if let (Some(id), Some(at)) = (&v.channel_id, v.published_ts.filter(|at| *at <= now)) {
            match newest.get_mut(id) {
                Some(e) => *e = at.max(*e),
                None => {
                    newest.insert(id.clone(), at);
                }
            }
        }
    }
    newest
}

/// A channel's picture; one with a video from the last day has a ring in the accent's colours.
pub fn ringed_avatar(s: &Subscription, size: Pixels, fresh: bool, cx: &App) -> Div {
    let p = pal(cx);
    let ring = if fresh { px(2.5) } else { px(1.) };
    div()
        .flex()
        .flex_none()
        .items_center()
        .justify_center()
        .size(size)
        .rounded_full()
        .map(|d| if fresh { d.bg(p.sheen()) } else { d.bg(p.border) })
        .child(
            div()
                .flex()
                .items_center()
                .justify_center()
                .size(size - ring * 2.)
                .rounded_full()
                .bg(p.bg)
                .child(avatar(s.avatar.as_deref(), size - ring * 2. - px(4.), &s.name, cx)),
        )
}

/// The button that says how channels are sorted and opens the other orders.
pub fn order_pill(id: &'static str, cx: &App) -> Stateful<Div> {
    let (chosen, label, icon_name) = store::settings_snapshot().subscription_order.known();
    pill(id, Some(icon_name), t(label), cx).child(icon("chevron-down").size_4().text_color(pal(cx).text2)).on_click(move |ev, window, cx| {
        let items = SubscriptionOrder::ALL
            .into_iter()
            .map(|(order, label, icon_name)| {
                MenuItem::new(icon_name, t(label), move |_, cx| {
                    store::update_settings(|s| s.subscription_order = order);
                    cx.refresh_windows();
                })
                .checked(order == chosen)
            })
            .collect();
        open_menu(ev.position(), items, window, cx);
    })
}

enum Row {
    Letter(char),
    Channels(std::ops::Range<usize>),
}

pub struct ChannelsPage {
    filter: Entity<InputState>,
    scroll: ListState,
    profile: Option<i64>,
    newest: HashMap<String, i64>,
    /// what the list was measured for
    shape: (usize, usize, Pixels),
}

impl ChannelsPage {
    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        let filter = cx.new(|cx| InputState::new(window, cx).placeholder(t("Search your channels")));
        cx.observe(&filter, |_, _, cx| cx.notify()).detach();
        let newest = if crate::incognito::active() { HashMap::new() } else { crate::feed::newest() };
        Self { filter, scroll: ListState::new(0, ListAlignment::Top, px(400.)), profile: None, newest, shape: (0, 0, px(0.)) }
    }

    fn channel_card(&self, s: &Subscription, width: Pixels, in_profile: Option<bool>, cx: &App) -> AnyElement {
        let p = pal(cx);
        let cid = s.channel_id.clone();
        let cid2 = s.channel_id.clone();
        let name = s.name.clone();
        let newest = self.newest.get(&s.channel_id).copied();
        let fresh = is_fresh(newest);
        let pid = self.profile;
        div()
            .id(SharedString::from(format!("mc-{}", s.channel_id)))
            .flex()
            .flex_none()
            .items_center()
            .gap_3()
            .w(width)
            .h(rems(4.75))
            .px_3()
            .rounded_xl()
            .border_1()
            .border_color(p.border)
            .bg(p.chip)
            .cursor_pointer()
            .hover(move |st| st.bg(p.hover))
            .on_click(move |_, window, cx| navigate(Route::Channel(cid.clone()), window, cx))
            .child(ringed_avatar(s, px(52.), fresh, cx))
            .child(
                div()
                    .flex()
                    .flex_col()
                    .flex_1()
                    .min_w_0()
                    .child(div().truncate().text_base().font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(s.name.clone()))
                    .when_some(newest, |d, at| {
                        d.child(div().truncate().text_xs().text_color(if fresh { p.accent } else { p.text2 }).child(tf!("Last video {0}", crate::api::json::relative_from_ts(at))))
                    }),
            )
            .when_some(in_profile.zip(pid), |d, (inp, pid)| {
                let cid3 = s.channel_id.clone();
                d.child(icon_button(SharedString::from(format!("mpt-{}", s.channel_id)), if inp { "square-check" } else { "square" }, cx).on_click(move |_, _, cx| {
                    cx.stop_propagation();
                    store::set_profile_channel(pid, &cid3, !inp);
                    cx.refresh_windows();
                }))
            })
            .child(
                        icon_button(SharedString::from(format!("mpm-{}", s.channel_id)), "ellipsis-vertical", cx).on_click(move |ev, window, cx| {
                            cx.stop_propagation();
                            let mut items = Vec::new();
                            for pr in store::profiles() {
                                let member = pr.channels.contains(&cid2);
                                let c = cid2.clone();
                                items.push(MenuItem::new(if member { "square-check" } else { "square" }, tf!("Profile: {0}", pr.name), move |_, cx| {
                                    store::set_profile_channel(pr.id, &c, !member);
                                    cx.refresh_windows();
                                }));
                            }
                            let c = cid2.clone();
                            let n = name.clone();
                            items.push(MenuItem::new("user-minus", t("Unsubscribe"), move |_, cx| {
                                store::unsubscribe(&c);
                                crate::ui::cards::sync_subscription(c.clone(), false, cx);
                                toast(cx, tf!("Unsubscribed from {0}", n));
                                cx.refresh_windows();
                            }));
                            open_menu(ev.position(), items, window, cx);
                        }),
            )
            .into_any_element()
    }
}

impl Render for ChannelsPage {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        if crate::incognito::active() {
            return incognito_state("Subscriptions are hidden while Incognito is on.", cx).into_any_element();
        }
        localize_placeholder(&self.filter, "Search your channels", window, cx);
        let p = pal(cx);
        let q = self.filter.read(cx).value().trim().to_lowercase();
        let order = store::settings_snapshot().subscription_order;
        let mut subs = store::subscriptions();
        let total = subs.len();
        subs.retain(|s| q.is_empty() || s.name.to_lowercase().contains(&q));
        order.sort(&mut subs, |id| self.newest.get(id).copied().unwrap_or(0));
        let profiles = store::profiles();
        let cur_profile = self.profile.and_then(|id| profiles.iter().find(|p| p.id == id).cloned());
        let mut pbar = div().flex().items_center().gap_2().flex_wrap().child(chip("mp-none", t("All"), self.profile.is_none(), cx).on_click(cx.listener(|t, _, _, cx| {
            t.profile = None;
            cx.notify();
        })));
        for pr in &profiles {
            let id = pr.id;
            pbar = pbar.child(
                chip(SharedString::from(format!("mp-{id}")), format!("{} ({})", pr.name, pr.channels.len()), self.profile == Some(id), cx).on_click(cx.listener(move |t, _, _, cx| {
                    t.profile = Some(id);
                    cx.notify();
                })),
            );
        }
        pbar = pbar
            .child(pill("mp-new", Some("plus"), "New profile", cx).on_click(|_, window, cx| {
                prompt_text("New profile", "Profile name (e.g. Music, Tech)", window, cx, |name, _, cx| {
                    let colors = [0x3ea6ff, 0xff4e45, 0x2ba640, 0xffa000, 0xab47bc, 0x26c6da];
                    let c = colors[store::profiles().len() % colors.len()];
                    store::create_profile(&name, c);
                    cx.refresh_windows();
                });
            }))
            .when_some(self.profile, |d, id| {
                d.child(pill("mp-del", Some("trash-2"), "Delete profile", cx).on_click(cx.listener(move |t, _, window, cx| {
                    let ent = cx.entity().downgrade();
                    confirm("Delete profile?", "Channels stay subscribed.", "Delete", window, cx, move |_, cx| {
                        store::delete_profile(id);
                        if let Some(e) = ent.upgrade() {
                            e.update(cx, |t, cx| {
                                t.profile = None;
                                cx.notify();
                            });
                        }
                    });
                    let _ = t;
                })))
            });
        let width = content_width(cx).min(px(1500.));
        let gap = px(12.);
        // room for the letters at the side
        let lettered = order.by_name() && q.is_empty() && subs.len() >= 8;
        let inner = width - if lettered { px(28.) } else { px(0.) };
        let columns = ((f32::from(inner) + 12.) / (f32::from(rems(20.).to_pixels(window.rem_size())) + 12.)).floor().max(1.) as usize;
        let card = (inner - gap * (columns as f32 - 1.)) / columns as f32;
        let mut rows = Vec::new();
        let mut letters: Vec<(char, usize)> = Vec::new();
        let mut from = 0;
        while from < subs.len() {
            let mut end = subs.len();
            if lettered {
                let letter = store::channel_letter(&subs[from].name);
                end = subs[from..].iter().position(|s| store::channel_letter(&s.name) != letter).map_or(subs.len(), |n| from + n);
                letters.push((letter, rows.len()));
                rows.push(Row::Letter(letter));
            }
            while from < end {
                let to = (from + columns).min(end);
                rows.push(Row::Channels(from..to));
                from = to;
            }
        }
        let shape = (rows.len(), columns, card);
        if self.shape != shape {
            self.scroll.reset(rows.len());
            self.shape = shape;
        }
        let here = letters.iter().rev().find(|(_, row)| *row <= self.scroll.logical_scroll_top().item_ix).map(|(l, _)| *l);
        let rail = (letters.len() > 1).then(|| {
            div().flex().flex_col().flex_none().items_center().justify_center().w(px(24.)).pb_4().children(letters.iter().map(|&(letter, row)| {
                let on = here == Some(letter);
                div()
                    .id(SharedString::from(format!("letter-{letter}")))
                    .flex()
                    .items_center()
                    .justify_center()
                    .flex_shrink(1.)
                    .min_h(px(12.))
                    .size(px(20.))
                    .rounded_full()
                    .cursor_pointer()
                    .text_xs()
                    .font_weight(FontWeight::BOLD)
                    .map(|d| if on { d.bg(p.sheen()).text_color(p.on_accent) } else { d.text_color(p.text2).hover(move |s| s.bg(p.hover).text_color(p.text)) })
                    .child(letter.to_string())
                    .on_click(cx.listener(move |t, _, _, cx| {
                        t.scroll.scroll_to(ListOffset { item_ix: row, offset_in_item: px(0.) });
                        cx.notify();
                    }))
            }))
        });
        let empty = subs.is_empty();
        let page = cx.entity();
        let members = cur_profile.map(|pr| pr.channels);
        let body = list(self.scroll.clone(), move |index, _, cx| match &rows[index] {
            Row::Letter(letter) => div()
                .flex()
                .items_center()
                .gap_3()
                .pt_3()
                .pb_2()
                .child(div().text_xl().font_weight(FontWeight::EXTRA_BOLD).text_color(p.accent).child(letter.to_string()))
                .child(div().flex_1().h(px(1.)).bg(p.border))
                .into_any_element(),
            Row::Channels(range) => {
                let page = page.read(cx);
                let cards: Vec<_> = subs[range.clone()].iter().map(|s| page.channel_card(s, card, members.as_ref().map(|m| m.contains(&s.channel_id)), cx)).collect();
                div().flex().gap(gap).pb(gap).children(cards).into_any_element()
            }
        })
        .absolute()
        .inset_0()
        .into_any_element();
        div()
            .size_full()
            .flex()
            .flex_col()
            .items_center()
            .child(
                div()
                    .flex()
                    .flex_none()
                    .flex_col()
                    .gap_3()
                    .w(width)
                    .pt_4()
                    .pb_2()
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap_4()
                            .child(
                                div()
                                    .flex()
                                    .flex_col()
                                    .flex_1()
                                    .min_w_0()
                                    .child(section_title(t("Your channels"), cx))
                                    .child(div().text_sm().text_color(p.text2).child(tf!("{0} followed", total))),
                            )
                            .child(
                                div()
                                    .id("channel-search")
                                    .on_click(cx.listener(|this, _, window, cx| this.filter.update(cx, |f, cx| f.focus(window, cx))))
                                    .flex()
                                    .items_center()
                                    .w(px(280.))
                                    .h_10()
                                    .px_3()
                                    .gap_1()
                                    .rounded_full()
                                    .bg(p.chip)
                                    .border_1()
                                    .border_color(p.border)
                                    .child(icon("search").size_4().text_color(p.text2))
                                    .child(Input::new(&self.filter).appearance(false).cleanable(true)),
                            )
                            .child(order_pill("channel-order", cx)),
                    )
                    .child(pbar),
            )
            .child(
                div()
                    .flex()
                    .min_h_0()
                    .flex_1()
                    .w(width)
                    .gap_1()
                    .child(if empty {
                        empty_state("search", "No channel by that name", "", cx).into_any_element()
                    } else {
                        div().relative().h_full().flex_1().child(scroll_viewport("chans-scroll", &self.scroll, body, window, cx)).into_any_element()
                    })
                    .children(rail),
            )
            .into_any_element()
    }
}
