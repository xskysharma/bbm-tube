# Patches to `gpui-pre-linux`

Copy of [gpui-pre-linux 0.3.12](https://crates.io/crates/gpui-pre-linux)
(Zed's `gpui_linux` crate, Apache-2.0) with two fixes so touchscreens work:
one for Wayland (`src/linux/wayland/client.rs`) and one for X11 (below).

## Wayland: bind `wl_touch`

The Wayland client bound only `wl_keyboard` and `wl_pointer`, so a touchscreen
did nothing (issue #343). It now binds `wl_touch` when the seat has the Touch
capability and forwards each contact as a raw `PlatformInput::Touch`
(`TouchEvent`). GPUI core's portable `TouchGestureRecognizer` then turns taps
into clicks and one-finger pans into `ScrollSource::Touch` scrolls with
momentum, the same path the Windows backend relies on, instead of a drag that
selects text.

- Compositor touch ids can be reused, so each contact gets a fresh `TouchId`.
- Each contact stays with the window it started on.
- `wl_touch::Event::Cancel` sends `TouchPhase::Cancelled` for every active contact.

## X11: real touch events

The X11 client selected only XI2 pointer events, so the X server emulated a
mouse drag for every touch (a swipe selected text). Each window now also
selects `XI_TouchBegin`/`XI_TouchUpdate`/`XI_TouchEnd` (`src/linux/x11/window.rs`),
which makes the server send real touches instead, and `src/linux/x11/client.rs`
forwards them as `PlatformInput::Touch` to the same recognizer. XI2 touch ids are
unique per device, so `TouchId` is `(deviceid << 32) | detail`. This also covers
XWayland sessions and gamescope (Steam Game Mode), which gives apps only X11.

## X11: windows drawn by a software renderer

Windows are made with a 32-bit visual so client-side decorations can have a
transparent shadow. Mesa's software renderer (lavapipe) before 23.3 always sends its
pictures with a depth of 24, which the X server refuses for such a window
(`PutImage`: `BadMatch`), without any error reaching the app: the window stays blank.
Ubuntu 22.04 and Debian 12 ship such a Mesa, so this showed on every computer or
virtual machine there without a usable graphics driver.

- `X11WindowState::new` (`src/linux/x11/window.rs`) gives up with `SoftwareRendering`
  when the first window turns out to be drawn in software, and
  `open_window` (`src/linux/x11/client.rs`) opens it again. It then uses the screen's own visual
  and the window manager's decorations; later windows do so at once.
- `WgpuContext::is_software` (`gpui-pre-wgpu`) tells the two apart.

## Notifications

`src/linux/system_notifications.rs` sends the app's icon and desktop entry with a
notification, and plays the desktop's sound only when `SystemNotificationExtras::sound` is set.

## Dropped web links

Both clients turned a `text/uri-list` into file paths and threw web addresses away. `dropped_path`
(`src/linux.rs`) hands an `http(s)` address over as it stands, as a "path" in `ExternalPaths`.
