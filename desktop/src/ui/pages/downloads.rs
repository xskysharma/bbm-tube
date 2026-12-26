use crate::downloads::{Downloads, GRAPH_POINTS, Job, JobStatus};
use crate::i18n::{t, tf};
use crate::store;
use crate::ui::app::{Route, navigate};
use crate::ui::widgets::*;
use crate::ui::*;
use gpui_kit::component::input::{Input, InputEvent, InputState};

#[derive(Clone, Copy, PartialEq)]
enum Kind {
    All,
    Videos,
    Audio,
}

#[derive(Clone, Copy, PartialEq)]
enum Order {
    Newest,
    Largest,
    Name,
}

pub struct DownloadsPage {
    scroll: ScrollHandle,
    kind: Kind,
    order: Order,
    search: Entity<InputState>,
    _sub: Subscription,
}

impl DownloadsPage {
    pub fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
        let search = cx.new(|cx| InputState::new(window, cx).placeholder(t("Search downloads")));
        let _sub = cx.subscribe_in(&search, window, |_, _, ev: &InputEvent, _, cx| {
            if matches!(ev, InputEvent::Change) {
                cx.notify();
            }
        });
        Self { scroll: ScrollHandle::new(), kind: Kind::All, order: Order::Newest, search, _sub }
    }

    /// The jobs the search, the chips and the order leave, in the order they show in.
    fn shown<'a>(jobs: &'a [Job], kind: Kind, order: Order, query: &str) -> Vec<&'a Job> {
        let q = query.trim().to_lowercase();
        let mut list: Vec<&Job> = jobs
            .iter()
            .rev()
            .filter(|j| match kind {
                Kind::All => true,
                Kind::Videos => !j.is_audio(),
                Kind::Audio => j.is_audio(),
            })
            .filter(|j| q.is_empty() || j.video.title.to_lowercase().contains(&q) || j.video.channel_name.to_lowercase().contains(&q))
            .collect();
        match order {
            Order::Newest => {}
            Order::Largest => list.sort_by_key(|j| std::cmp::Reverse(j.bytes)),
            Order::Name => list.sort_by_cached_key(|j| j.video.title.to_lowercase()),
        }
        list
    }
}

/// "1.4 GB", with the decimals a glance needs.
pub(crate) fn size_label(bytes: u64) -> String {
    let b = bytes as f64;
    if b >= 1e9 {
        format!("{:.1} GB", b / 1e9)
    } else if b >= 1e6 {
        format!("{:.0} MB", b / 1e6)
    } else {
        format!("{:.0} KB", b / 1e3)
    }
}

pub(crate) fn rate_label(bytes_per_second: f64) -> String {
    if !bytes_per_second.is_finite() || bytes_per_second <= 0. {
        return "—".to_string();
    }
    if bytes_per_second < 1e3 { format!("{:.0} B/s", bytes_per_second) }
    else if bytes_per_second < 1e6 { format!("{:.1} KB/s", bytes_per_second / 1e3) }
    else { format!("{:.1} MB/s", bytes_per_second / 1e6) }
}


/// Snapshot for the inline shelf. Only numbers leave the lock, never full jobs or paths.
#[derive(Default)]
pub(crate) struct Shelf {
    pub active: usize,
    pub paused: usize,
    pub saved: usize,
    pub completed_bytes: u64,
    pub progress: f32,
    pub speed: f64,
}

impl Shelf {
    pub fn current(cx: &App) -> Option<Self> {
        let downloads = cx.try_global::<Downloads>()?;
        let jobs = downloads.jobs.lock();
        (!jobs.is_empty()).then(|| Self::summarize(&jobs))
    }

    fn summarize(jobs: &[Job]) -> Self {
        let mut shelf = Self::default();
        for job in jobs {
            match &job.status {
                JobStatus::Running | JobStatus::Queued | JobStatus::Paused => {
                    if job.status == JobStatus::Paused {
                        shelf.paused += 1;
                    } else {
                        shelf.active += 1;
                    }
                    if job.progress.is_finite() {
                        shelf.progress += job.progress.clamp(0., 1.);
                    }
                    if job.status == JobStatus::Running && job.speed.is_finite() {
                        shelf.speed += job.speed.max(0.);
                    }
                }
                JobStatus::Done(_) => {
                    shelf.saved += 1;
                    shelf.completed_bytes = shelf.completed_bytes.saturating_add(job.bytes);
                }
                _ => {}
            }
        }
        shelf.progress /= (shelf.active + shelf.paused).max(1) as f32;
        shelf
    }
}

/// The big card on top: how much is saved, the folder, and the speed while something runs.
fn hero(jobs: &[Job], graph: &[f64], dir: String, cx: &App) -> Div {
    let p = pal(cx);
    let done: Vec<&Job> = jobs.iter().filter(|j| matches!(j.status, JobStatus::Done(_))).collect();
    let sum = |audio: bool| done.iter().filter(|j| j.is_audio() == audio).map(|j| j.bytes).sum::<u64>();
    let (video, audio) = (sum(false), sum(true));
    let speed: f64 = jobs.iter().filter(|j| j.status == JobStatus::Running).map(|j| j.speed).sum();
    let top = graph.iter().copied().fold(1., f64::max);
    let legend = |color: Hsla, label: &str, n: u64| {
        div()
            .flex()
            .items_center()
            .gap_2()
            .text_xs()
            .text_color(p.text2)
            .child(div().size(px(9.)).rounded_full().bg(color))
            .child(t(label).to_string())
            .child(div().text_color(p.text).font_weight(FontWeight::SEMIBOLD).child(size_label(n)))
    };
    let whole = (video + audio).max(1) as f32;
    let dir2 = dir.clone();
    div()
        .flex()
        .flex_col()
        .gap_3()
        .p_4()
        .rounded_2xl()
        .bg(p.wash(if p.dark { 0.20 } else { 0.12 }))
        .border_1()
        .border_color(p.rim())
        .child(
            div()
                .flex()
                .items_center()
                .gap_3()
                .flex_wrap()
                .child(woven("downloads", rems(3.5)))
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .min_w_0()
                        .child(div().text_3xl().font_weight(FontWeight::EXTRA_BOLD).text_color(p.text).child(if video + audio > 0 { size_label(video + audio) } else { t("Nothing saved yet").to_string() }))
                        .child(div().text_sm().text_color(p.text2).child(if done.is_empty() { t("Videos and music you save stay on this computer").to_string() } else { tf!("{0} files on this computer", done.len()) })),
                )
                .when(!graph.is_empty() && jobs.iter().any(|j| j.status == JobStatus::Running), |d| {
                    d.child(
                        div()
                            .flex()
                            .flex_col()
                            .items_end()
                            .gap_1()
                            .child(div().text_xl().font_weight(FontWeight::BOLD).text_color(p.text).child(rate_label(speed)))
                            .child(
                                div().flex().items_end().justify_end().gap(px(2.)).h(px(46.)).w(px(GRAPH_POINTS as f32 * 5.)).children(graph.iter().map(|v| {
                                    let h = (*v / top) as f32;
                                    div().w(px(3.)).h(px(3. + 43. * h)).rounded_full().bg(linear_gradient(0., linear_color_stop(p.accent2, 0.), linear_color_stop(p.accent, 1.)))
                                })),
                            ),
                    )
                }),
        )
        .when(video + audio > 0, |d| {
            d.child(
                div()
                    .flex()
                    .gap(px(3.))
                    .h(px(6.))
                    .w_full()
                    .rounded_full()
                    .overflow_hidden()
                    .when(video > 0, |d| d.child(div().h_full().w(relative(video as f32 / whole)).rounded_full().bg(p.accent)))
                    .when(audio > 0, |d| d.child(div().h_full().w(relative(audio as f32 / whole)).rounded_full().bg(p.accent2))),
            )
            .child(div().flex().gap_6().child(legend(p.accent, "Videos", video)).child(legend(p.accent2, "Audio", audio)))
        })
        .child(
            div()
                .flex()
                .flex_wrap()
                .items_center()
                .gap_2()
                .child(icon("folder-open").size_5().text_color(p.text2))
                .child(selectable_text("dl-dir-info", if dir.is_empty() { t("The first download asks where to save").to_string() } else { dir }).flex_1().min_w(px(160.)).text_sm().text_color(p.text).truncate())
                .child(pill("dl-change", Some("folder-cog"), "Change folder", cx).on_click(|_, _, cx| {
                    let rx = cx.prompt_for_paths(PathPromptOptions { files: false, directories: true, multiple: false, prompt: Some(t("Save downloads here").into()) });
                    cx.spawn(async move |cx| {
                        if let Ok(Ok(Some(paths))) = rx.await {
                            if let Some(d) = paths.into_iter().next() {
                                store::update_settings(|s| {
                                    s.download_dir = d.to_string_lossy().into_owned();
                                    s.download_dir_chosen = true;
                                });
                                let _ = cx.update(|cx| cx.refresh_windows());
                            }
                        }
                    })
                    .detach();
                }))
                .child(pill("dl-folder", Some("folder-open"), "Open folder", cx).on_click(move |_, _, _| {
                    let _ = std::fs::create_dir_all(&dir2);
                    let _ = open::that(&dir2);
                })),
        )
}

/// Plays the saved file in the app, with no need for a connection.
fn play(id: &str, window: &mut Window, cx: &mut App) {
    crate::downloads::prefer_saved(id);
    navigate(Route::Watch { id: id.to_string(), playlist: None, start: None }, window, cx);
}

fn job_card(j: &Job, cx: &App) -> Div {
    let p = pal(cx);
    let id = j.id;
    let vid = j.video.id.clone();
    let radius = rems(0.875 * thumbnail_corner_scale());
    let running = matches!(j.status, JobStatus::Running | JobStatus::Queued);
    let paused = j.status == JobStatus::Paused;
    let (status, color): (String, Hsla) = match &j.status {
        JobStatus::Queued => (t("Queued").into(), p.text2),
        JobStatus::Running => (if j.detail.is_empty() { t("Starting…").into() } else { j.detail.clone() }, p.text2),
        JobStatus::Paused => (t("Paused. It goes on from where it stopped").into(), p.text2),
        JobStatus::Done(path) => (path.clone(), p.text3),
        JobStatus::Failed(e) => (tf!("Failed: {0}", e), rgb(if p.dark { 0xff7a72 } else { 0xc62828 }).into()),
        JobStatus::Cancelled => (t("Cancelled").into(), p.text3),
    };
    let done_path = if let JobStatus::Done(path) = &j.status { Some(path.clone()) } else { None };
    let quality = if j.is_audio() { t("Audio").to_string() } else { crate::downloads::FORMATS.iter().find(|(f, ..)| *f == j.format).map_or(j.format.clone(), |(_, label, _)| t(label).to_string()) };
    let facts = [j.video.channel_name.clone(), quality, if j.bytes > 0 { size_label(j.bytes) } else { String::new() }].into_iter().filter(|s| !s.is_empty()).collect::<Vec<_>>().join("  •  ");
    div()
        .flex()
        .items_center()
        .gap_4()
        .p_3()
        .rounded_2xl()
        .border_1()
        .border_color(if running { p.accent.opacity(0.42) } else { p.rim() })
        .map(|d| if running { d.bg(p.wash(0.14)) } else if p.light > 0. { p.lens(d) } else { d.bg(p.surface) })
        .child(
            div()
                .id(SharedString::from(format!("dlt-{id}")))
                .flex_none()
                .w(px(144.))
                .h(px(81.))
                .overflow_hidden()
                .cursor_pointer()
                .on_click(move |_, window, cx| play(&vid, window, cx))
                .child(img(SharedString::from(j.video.thumbnail.clone())).size_full().aspect_ratio(16. / 9.).rounded(radius).object_fit(ObjectFit::Cover)),
        )
        .child(
            div()
                .flex()
                .flex_col()
                .flex_1()
                .min_w_0()
                .gap_1p5()
                .child(selectable_text(SharedString::from(format!("dl-title-{id}")), j.video.title.clone()).text_base().font_weight(FontWeight::SEMIBOLD).text_color(p.text).truncate())
                .child(selectable_text(SharedString::from(format!("dl-meta-{id}")), facts).text_xs().text_color(p.text2).truncate())
                .when(running || (paused && j.progress > 0.), |d| {
                    d.child(
                        div()
                            .w_full()
                            .h(px(5.))
                            .mt_1()
                            .rounded_full()
                            .bg(p.hover)
                            .child(div().h_full().rounded_full().w(relative(j.progress.clamp(0.01, 1.0))).map(|d| if paused { d.bg(p.text3) } else { d.bg(p.sheen()) })),
                    )
                })
                .child(selectable_text(SharedString::from(format!("dl-status-{id}")), status).text_xs().text_color(color).truncate()),
        )
        .when(running, |d| {
            d.child(tip(icon_button(SharedString::from(format!("dlp-{id}")), "pause", cx), "Pause").on_click(move |_, _, cx| crate::downloads::pause(id, cx)))
                .child(tip(icon_button(SharedString::from(format!("dlc-{id}")), "x", cx), "Cancel").on_click(move |_, _, cx| crate::downloads::cancel(id, cx)))
        })
        .when(paused || matches!(j.status, JobStatus::Failed(_) | JobStatus::Cancelled), |d| {
            d.child(
                pill(SharedString::from(format!("dla-{id}")), Some(if paused { "play" } else { "rotate-cw" }), if paused { "Resume" } else { "Try again" }, cx)
                    .on_click(move |_, _, cx| crate::downloads::resume(id, cx)),
            )
        })
        .when_some(done_path, |d, path| {
            let (p2, vid) = (path.clone(), j.video.id.clone());
            // sound and transcripts open in the system's own app; a video plays right here
            let here = !j.is_audio() && !crate::downloads::TRANSCRIPTS.iter().any(|(f, _)| *f == j.format);
            let file = path.clone();
            d.child(pill(SharedString::from(format!("dlo-{id}")), Some("play"), if here { "Play" } else { "Open" }, cx).on_click(move |_, window, cx| {
                if here && std::path::Path::new(&file).is_file() { play(&vid, window, cx) } else { crate::downloads::open_file(&file, cx) }
            }))
                .when(here, |d| d.child(tip(icon_button(SharedString::from(format!("dle-{id}")), "external-link", cx), "Open in another player").on_click(move |_, _, cx| crate::downloads::open_file(&path, cx))))
                .child(tip(icon_button(SharedString::from(format!("dlf-{id}")), "folder-open", cx), "Show in folder").on_click(move |_, _, cx| crate::ui::app::reveal_in_folder(&p2, cx)))
                .child(tip(icon_button(SharedString::from(format!("dld-{id}")), "trash-2", cx), "Delete file").on_click(move |_, _, cx| crate::downloads::delete_file(id, cx)))
        })
        .when(!running, |d| d.child(tip(icon_button(SharedString::from(format!("dlr-{id}")), "x", cx), "Remove from the list").on_click(move |_, _, cx| crate::downloads::remove(id, cx))))
}

fn tip(button: Stateful<Div>, text: &'static str) -> Stateful<Div> {
    button.tooltip(move |window, cx| component::tooltip::Tooltip::new(t(text)).build(window, cx))
}

impl Render for DownloadsPage {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        // read, not `default_global` (that counts as a change and redrew the
        // window on every frame while this page was open)
        let (jobs, graph) = cx.try_global::<Downloads>().map(|d| (d.jobs.lock().clone(), d.graph.iter().copied().collect::<Vec<_>>())).unwrap_or_default();
        let dir = store::settings_snapshot().download_dir.clone();
        let ytdlp = crate::api::streams::ytdlp_path().is_some();
        let list = Self::shown(&jobs, self.kind, self.order, &self.search.read(cx).value());
        let is = |f: fn(&JobStatus) -> bool| list.iter().copied().filter(|j| f(&j.status)).collect::<Vec<_>>();
        let active = is(|s| matches!(s, JobStatus::Queued | JobStatus::Running | JobStatus::Paused));
        let failed = is(|s| matches!(s, JobStatus::Failed(_) | JobStatus::Cancelled));
        let done = is(|s| matches!(s, JobStatus::Done(_)));
        let any_running = active.iter().any(|j| j.status != JobStatus::Paused);
        let any_paused = active.iter().any(|j| j.status == JobStatus::Paused);

        let heading = |title: &str, n: usize| {
            div()
                .flex()
                .items_center()
                .gap_2()
                .pt_2()
                .child(div().text_lg().font_weight(FontWeight::BOLD).text_color(p.text).child(t(title).to_string()))
                .child(div().px_2().rounded_full().bg(p.chip).text_xs().text_color(p.text2).child(n.to_string()))
                .child(div().flex_1())
        };
        let kind_chip = |id: &'static str, label: &'static str, k: Kind, cx: &mut Context<Self>| {
            chip(id, t(label), self.kind == k, cx).on_click(cx.listener(move |this, _, _, cx| {
                this.kind = k;
                cx.notify();
            }))
        };
        let (order_icon, order_label) = match self.order {
            Order::Newest => ("clock", "Newest first"),
            Order::Largest => ("hard-drive", "Largest first"),
            Order::Name => ("arrow-down-a-z", "By name"),
        };
        let bar = div()
            .p_2()
            .rounded_2xl()
            .border_1()
            .border_color(p.rim())
            .bg(p.surface)
            .flex()
            .flex_wrap()
            .items_center()
            .gap_2()
            .child(kind_chip("dl-all", "All", Kind::All, cx))
            .child(kind_chip("dl-videos", "Videos", Kind::Videos, cx))
            .child(kind_chip("dl-audio", "Audio", Kind::Audio, cx))
            .child(pill("dl-order", Some(order_icon), order_label, cx).on_click(cx.listener(|this, _, _, cx| {
                this.order = match this.order {
                    Order::Newest => Order::Largest,
                    Order::Largest => Order::Name,
                    Order::Name => Order::Newest,
                };
                cx.notify();
            })))
            .child(
                div()
                    .flex()
                    .flex_1()
                    .min_w(px(180.))
                    .items_center()
                    .gap_2()
                    .px_3()
                    .h_9()
                    .rounded_full()
                    .border_1()
                    .border_color(p.border)
                    .bg(p.surface)
                    .child(icon("search").size_4().text_color(p.text2))
                    .child(div().flex_1().min_w_0().child(Input::new(&self.search).appearance(false).cleanable(true))),
            );

        let mut body = div().flex().flex_col().gap_3();
        if !active.is_empty() {
            body = body.child(
                heading("In progress", active.len())
                    .when(any_running, |d| d.child(pill("dl-pause-all", Some("pause"), "Pause all", cx).on_click(|_, _, cx| crate::downloads::pause_all(cx))))
                    .when(any_paused, |d| d.child(pill("dl-resume-all", Some("play"), "Resume all", cx).on_click(|_, _, cx| crate::downloads::resume_all(cx)))),
            );
            body = body.children(active.iter().map(|j| job_card(j, cx)));
        }
        if !failed.is_empty() {
            body = body.child(heading("Couldn't finish", failed.len())).children(failed.iter().map(|j| job_card(j, cx)));
        }
        if !done.is_empty() {
            body = body
                .child(heading("Saved", done.len()).child(pill("dl-clear", Some("list-x"), "Clear list", cx).on_click(|_, _, cx| crate::downloads::clear_history(cx))))
                .children(done.iter().map(|j| job_card(j, cx)));
        }
        if jobs.is_empty() {
            body = body.child(empty_state("download", "No downloads yet", t("Use the Download button under any video. Finished files stay here, and play without a connection."), cx));
        } else if list.is_empty() {
            body = body.child(empty_state("search", "Nothing matches", "", cx));
        }
        page_scroll("dl-scroll", &self.scroll).child(
            div().flex().justify_center().px_6().pt_6().pb_24().child(
                div()
                    .w_full()
                    .max_w(px(1040.))
                    .flex()
                    .flex_col()
                    .gap_4()
                    .child(section_title(t("Downloads"), cx).text_3xl())
                    .child(hero(&jobs, &graph, dir, cx))
                    .when(!ytdlp, |d| d.child(div().text_sm().text_color(p.text2).child(t("Without yt-dlp only 360p or audio can be saved. The first larger download offers to get it."))))
                    .when(!jobs.is_empty(), |d| d.child(bar))
                    .child(body),
            ),
        )
    }
}

#[cfg(test)]
mod tests {
    use super::{DownloadsPage, Job, JobStatus, Kind, Order, size_label};

    #[test]
    fn slow_downloads_are_distinct_from_idle() {
        assert_eq!(super::rate_label(0.), "—");
        assert_eq!(super::rate_label(400.), "400 B/s");
        assert_eq!(super::rate_label(12800.), "12.8 KB/s");
        assert_eq!(super::rate_label(2200000.), "2.2 MB/s");
    }

    fn job(id: u64, title: &str, format: &str, bytes: u64) -> Job {
        Job {
            id,
            video: crate::api::types::VideoItem { id: id.to_string(), title: title.into(), ..Default::default() },
            format: format.into(),
            status: JobStatus::Paused,
            progress: 0.,
            detail: String::new(),
            speed: 0.,
            bytes,
            cancel: Default::default(),
            pause: Default::default(),
        }
    }

    #[test]
    fn shelf_counts_only_active_rates_and_averages_pending_work() {
        let mut jobs = [job(1, "one", "audio", 7), job(2, "two", "mp4", 5), job(3, "three", "audio", 10)];
        jobs[0].status = JobStatus::Running;
        jobs[0].speed = 20.;
        jobs[0].progress = 0.5;
        jobs[1].speed = 120.;
        jobs[1].progress = f32::NAN;
        jobs[2].status = JobStatus::Done("file".into());
        let s = super::Shelf::summarize(&jobs);
        assert_eq!((s.active, s.paused, s.saved, s.completed_bytes), (1, 1, 1, 10));
        assert_eq!((s.progress, s.speed), (0.25, 20.));
    }

    #[test]
    fn the_list_can_be_filtered_searched_and_ordered() {
        let jobs = [job(1, "Beta", "1080", 5), job(2, "alpha", "audio", 9), job(3, "Gamma", "mp4", 7)];
        let ids = |k, o, q: &str| DownloadsPage::shown(&jobs, k, o, q).iter().map(|j| j.id).collect::<Vec<_>>();
        assert_eq!(ids(Kind::All, Order::Newest, ""), [3, 2, 1]);
        assert_eq!(ids(Kind::All, Order::Largest, ""), [2, 3, 1]);
        assert_eq!(ids(Kind::All, Order::Name, ""), [2, 1, 3]);
        assert_eq!(ids(Kind::Videos, Order::Newest, ""), [3, 1]);
        assert_eq!(ids(Kind::Audio, Order::Newest, ""), [2]);
        assert_eq!(ids(Kind::All, Order::Newest, " ALPHA "), [2]);
        assert_eq!(size_label(1_400_000_000), "1.4 GB");
    }
}
