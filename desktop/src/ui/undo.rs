//! What is removed goes at once and says so, with an Undo beside it for a few seconds.
use super::*;
use crate::store::undo::{FromHistory, FromPlaylist, Unfollowed};
use std::time::Duration;

const LIFE: Duration = Duration::from_secs(7);

fn offer(text: impl Into<SharedString>, undo: impl Fn(&mut App) + 'static, cx: &mut App) {
    let action: Arc<dyn Fn(&mut Window, &mut App)> = Arc::new(move |_, cx| {
        undo(cx);
        cx.defer(crate::ui::app::refresh_all_pages);
        cx.refresh_windows();
    });
    toast_with_actions_for(cx, text, vec![(crate::i18n::t("Undo").into(), action)], LIFE);
    // later: the click can come from inside the view that this updates
    cx.defer(crate::ui::app::refresh_all_pages);
    cx.refresh_windows();
}

/// Takes videos out of a playlist of this device.
pub fn remove_from_playlist(playlist: i64, videos: &[String], text: impl Into<SharedString>, cx: &mut App) {
    let taken = FromPlaylist::take(playlist, videos);
    offer(text, move |_| taken.put_back(), cx);
}

/// Takes a video out of this device's watch history.
pub fn remove_from_history(id: &str, cx: &mut App) {
    let taken = FromHistory::take(id);
    cx.default_global::<cards::Watched>().0.remove(id);
    let id = id.to_string();
    offer(
        crate::i18n::t("Removed from watch history"),
        move |cx| {
            taken.put_back();
            if let Some(at) = taken.progress() {
                cx.default_global::<cards::Watched>().0.insert(id.clone(), at);
            }
        },
        cx,
    );
}

/// Unfollows a channel, on the account too.
pub fn unsubscribe(id: &str, name: &str, cx: &mut App) {
    let taken = Unfollowed::take(id);
    cards::sync_subscription(id.to_string(), false, cx);
    let id = id.to_string();
    offer(
        crate::i18n::tf!("Unsubscribed from {0}", name),
        move |cx| {
            taken.put_back();
            cards::sync_subscription(id.clone(), true, cx);
        },
        cx,
    );
}
