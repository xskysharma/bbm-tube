//! The rows of the sidebar that open in place: Subscriptions with the newest videos, Downloads with
//! what is running. One is open at a time, and which one is remembered.
use super::*;
use crate::api::types::VideoItem;
use crate::downloads::{Job, JobStatus};

#[derive(Clone, Copy, PartialEq, Debug)]
pub(super) enum Fold {
    Subscriptions,
    Downloads,
}

impl Fold {
    fn name(self) -> &'static str {
        match self {
            Fold::Subscriptions => "subscriptions",
            Fold::Downloads => "downloads",
        }
    }

    fn saved() -> Option<Self> {
        let name = store::kv_get("side_fold")?;
        [Fold::Subscriptions, Fold::Downloads].into_iter().find(|f| f.name() == name)
    }
}

pub(super) struct Folds {
    pub open: Option<Fold>,
    /// the newest videos of the followed channels, and the state of the lists they were read at
    newest: Option<(u64, Vec<VideoItem>)>,
    reading: Option<Task<()>>,
}

impl Default for Folds {
    fn default() -> Self {
        Self { open: Fold::saved(), newest: None, reading: None }
    }
}

const VIDEOS: usize = 4;
const JOBS: usize = 3;
/// Heights in rem. The rows below have to know them before anything is laid out.
const ROW: f32 = 3.25;
const LINE: f32 = 2.5;
const PAD: f32 = 0.75;

fn height(rows: usize) -> f32 {
    PAD + if rows == 0 { LINE } else { rows as f32 * ROW }
}

/// The seconds a download still needs, while that can be told.
fn seconds_left(j: &Job) -> Option<u64> {
    let left = j.bytes as f64 * (1. - j.progress.clamp(0., 1.) as f64) / j.speed;
    (j.status == JobStatus::Running && j.bytes > 0 && j.speed > 0. && left.is_finite()).then_some(left.ceil() as u64)
}

/// "45%, 2.1 MB/s, 1:20", as far as it is known.
fn progress_line(j: &Job) -> String {
    match j.status {
        JobStatus::Paused => format!("{} {:.0}%", t("Paused"), j.progress * 100.),
        JobStatus::Queued => t("Waiting…").into(),
        _ => {
            let mut parts = vec![format!("{:.0}%", j.progress * 100.)];
            if j.speed > 0. {
                parts.push(downloads::rate_label(j.speed));
            }
            parts.extend(seconds_left(j).map(crate::api::json::format_duration));
            parts.join(", ")
        }
    }
}

impl AppView {
    /// The arrow of a row that opens in place.
    pub(super) fn fold_arrow(&self, fold: Fold, chosen: bool, cx: &mut Context<Self>) -> AnyElement {
        let p = pal(cx);
        let open = self.side.fold.open == Some(fold);
        div()
            .id(SharedString::from(format!("fold-{}", fold.name())))
            .flex()
            .flex_none()
            .items_center()
            .justify_center()
            .size(rems(1.75))
            .mr(px(-6.))
            .rounded_full()
            .cursor_pointer()
            .hover(move |s| s.bg(p.hover))
            .tooltip(move |window, cx| gpui_kit::component::tooltip::Tooltip::new(t(if open { "Show fewer" } else { "Show more" })).build(window, cx))
            .child(icon(if open { "chevron-down" } else { "chevron-right" }).size_4().text_color(if chosen { liquid::PILL_TEXT } else { p.text2 }))
            .on_click(cx.listener(move |this, _, _, cx| {
                cx.stop_propagation();
                let f = &mut this.side.fold;
                f.open = if f.open == Some(fold) { None } else { Some(fold) };
                store::kv_set_later("side_fold", f.open.map_or("", Fold::name).into());
                cx.notify();
            }))
            .into_any_element()
    }

    /// Reads the newest videos on another thread: it means going through every channel's list.
    fn read_newest(&mut self, cx: &mut Context<Self>) {
        let now = store::generation();
        if self.side.fold.reading.is_some() || self.side.fold.newest.as_ref().is_some_and(|(at, _)| *at == now) {
            return;
        }
        self.side.fold.reading = Some(cx.spawn(async move |this, cx| {
            let list = blocking(|| {
                let s = store::settings_snapshot();
                let mut list = crate::feed::cached_feed(None).0;
                list.retain(|v| !v.is_short && !store::is_filtered(v, &s));
                list.truncate(VIDEOS);
                list
            })
            .await;
            let _ = this.update(cx, |this, cx| {
                this.side.fold.newest = Some((now, list));
                this.side.fold.reading = None;
                cx.notify();
            });
        }));
    }

    /// What lies under an open row, and its height in rem.
    pub(super) fn render_fold(&mut self, fold: Fold, cx: &mut Context<Self>) -> Option<(AnyElement, f32)> {
        if self.side.fold.open != Some(fold) || crate::incognito::active() {
            return None;
        }
        let p = pal(cx);
        let note = |text: &'static str| div().flex().items_center().h(rems(LINE)).px_2().text_size(rems(0.8125)).text_color(p.text2).child(div().truncate().child(t(text))).into_any_element();
        let rows: Vec<AnyElement> = match fold {
            Fold::Subscriptions => {
                self.read_newest(cx);
                let list = self.side.fold.newest.as_ref().map(|n| n.1.clone());
                match list {
                    None => return Some((div().h(rems(height(0))).into_any_element(), height(0))),
                    Some(list) => list.iter().map(|v| video_row(v, cx)).collect(),
                }
            }
            Fold::Downloads => {
                let jobs: Vec<Job> = cx
                    .try_global::<crate::downloads::Downloads>()
                    .map(|d| d.jobs.lock().iter().filter(|j| matches!(j.status, JobStatus::Running | JobStatus::Queued | JobStatus::Paused)).take(JOBS).cloned().collect())
                    .unwrap_or_default();
                jobs.iter().map(|j| job_row(j, cx)).collect()
            }
        };
        let tall = height(rows.len());
        let empty = rows.is_empty().then(|| note(if fold == Fold::Downloads { "Nothing is downloading" } else { "No videos yet" }));
        let card = div()
            .flex()
            .flex_col()
            .w_full()
            .h(rems(tall - 0.25))
            .p(rems(0.25))
            .rounded(px(liquid::LENS_RADIUS))
            .border_1()
            .border_color(p.border)
            .bg(p.chip)
            .children(rows)
            .children(empty);
        let frame = div().flex_none().w_full().h(rems(tall)).child(card);
        Some((liquid::arrive(frame, SharedString::from(format!("fold-in-{}", fold.name())), 0).into_any_element(), tall))
    }
}

fn row(id: String, cx: &App) -> Stateful<Div> {
    let p = pal(cx);
    div().id(SharedString::from(id)).flex().flex_none().items_center().gap_2().h(rems(ROW)).px(rems(0.375)).rounded(px(10.)).hover(move |s| s.bg(p.hover))
}

fn video_row(v: &VideoItem, cx: &App) -> AnyElement {
    let p = pal(cx);
    let route = Route::Watch { id: v.id.clone(), playlist: None, start: None };
    let group = SharedString::from(format!("fold-v-{}", v.id));
    row(format!("fold-video-{}", v.id), cx)
        .group(group.clone())
        .cursor_pointer()
        .child(
            div()
                .relative()
                .flex_none()
                .w(rems(4.))
                .h(rems(2.25))
                .child(img(SharedString::from(v.thumbnail.clone())).size_full().object_fit(ObjectFit::Cover).rounded(px(7.)))
                .child(
                    div()
                        .absolute()
                        .inset_0()
                        .flex()
                        .items_center()
                        .justify_center()
                        .rounded(px(7.))
                        .bg(black().opacity(0.5))
                        .invisible()
                        .group_hover(group, |s| s.visible())
                        .child(icon("play-fill").size_4().text_color(white())),
                ),
        )
        .child(
            div()
                .flex_1()
                .min_w_0()
                .child(div().truncate().text_size(rems(0.8125)).font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(v.title.clone()))
                .child(div().truncate().text_size(rems(0.75)).text_color(p.text2).child(v.channel_name.clone())),
        )
        .on_click(move |_, window, cx| navigate(route.clone(), window, cx))
        .into_any_element()
}

fn job_row(j: &Job, cx: &App) -> AnyElement {
    let p = pal(cx);
    let (id, paused) = (j.id, j.status == JobStatus::Paused);
    let title = if j.video.title.is_empty() { &j.video.id } else { &j.video.title };
    row(format!("fold-job-{id}"), cx)
        .child(
            div()
                .flex()
                .flex_col()
                .gap(px(3.))
                .flex_1()
                .min_w_0()
                .child(div().truncate().text_size(rems(0.8125)).font_weight(FontWeight::SEMIBOLD).text_color(p.text).child(title.clone()))
                .child(
                    div()
                        .w_full()
                        .h(px(3.))
                        .rounded_full()
                        .bg(p.border)
                        .child(div().h_full().rounded_full().w(relative(j.progress.clamp(0.01, 1.))).bg(if paused { p.text3 } else { p.accent })),
                )
                .child(div().truncate().text_size(rems(0.75)).text_color(p.text2).child(progress_line(j))),
        )
        .child(
            icon_button(SharedString::from(format!("fold-go-{id}")), if paused { "play" } else { "pause" }, cx)
                .size(rems(2.))
                .tooltip(move |window, cx| gpui_kit::component::tooltip::Tooltip::new(t(if paused { "Resume" } else { "Pause" })).build(window, cx))
                .on_click(move |_, _, cx| if paused { crate::downloads::resume(id, cx) } else { crate::downloads::pause(id, cx) }),
        )
        .into_any_element()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::prelude::v1::test;

    fn job(status: JobStatus, progress: f32, speed: f64) -> Job {
        Job { id: 1, video: Default::default(), format: "mp4".into(), status, progress, detail: String::new(), speed, bytes: 100_000_000, cancel: Default::default(), pause: Default::default() }
    }

    #[test]
    fn a_running_download_says_how_long_it_takes() {
        let j = job(JobStatus::Running, 0.5, 1_000_000.);
        assert_eq!(seconds_left(&j), Some(50));
        assert_eq!(progress_line(&j), "50%, 1.0 MB/s, 0:50");
        assert_eq!(seconds_left(&job(JobStatus::Running, 0.5, 0.)), None);
        assert_eq!(progress_line(&job(JobStatus::Running, 0.5, 0.)), "50%");
        assert_eq!(seconds_left(&job(JobStatus::Paused, 0.5, 1.)), None);
    }

    #[test]
    fn an_empty_row_still_has_room_for_its_line() {
        assert_eq!(height(0), PAD + LINE);
        assert_eq!(height(3), PAD + 3. * ROW);
    }
}
