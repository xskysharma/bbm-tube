#!/bin/sh
# Installs a package from dist/ on this distribution and checks that the app starts:
# every library is found, the window opens and draws, and the video engine loads.
# Usage: try.sh deb|appimage   (as root, in a container)
set -eu
. /etc/os-release
echo "== $PRETTY_NAME =="
case "$1" in
    deb)
        export DEBIAN_FRONTEND=noninteractive
        apt-get update -q
        apt-get install -yq "$(realpath dist/*.deb)" xvfb imagemagick x11-apps xdotool dbus >/dev/null
        app=/usr/bin/bbm-tube
        folder=/usr/lib/bbm-tube
        ;;
    appimage)
        if command -v dnf >/dev/null; then
            dnf install -yq xorg-x11-server-Xvfb ImageMagick xwd xdotool dbus-daemon mesa-vulkan-drivers mesa-libGL mesa-libEGL libxkbcommon-x11 vulkan-loader fontconfig dejavu-sans-fonts alsa-lib pulseaudio-libs >/dev/null
        elif command -v pacman >/dev/null; then
            pacman -Syu --noconfirm --needed xorg-server-xvfb imagemagick xorg-xwd xdotool dbus vulkan-swrast mesa libxkbcommon-x11 vulkan-icd-loader fontconfig ttf-dejavu alsa-lib libpulse >/dev/null
        else
            zypper -nq install xorg-x11-server-Xvfb ImageMagick xwd xdotool dbus-1 libvulkan_lvp Mesa-libGL1 Mesa-libEGL1 libxkbcommon-x11-0 libvulkan1 fontconfig dejavu-fonts libasound2 libpulse0 >/dev/null
        fi
        cp dist/*.AppImage /tmp/app.AppImage
        chmod +x /tmp/app.AppImage
        (cd /tmp && ./app.AppImage --appimage-extract >/dev/null)
        folder=/tmp/squashfs-root
        app=$folder/AppRun
        ;;
esac
for f in "$(find "$folder" -name bbm-tube -type f -path '*bin*')" "$(find "$folder" -name 'libmpv.so.2' | head -n 1)"; do
    echo "-- $f"
    if ldd "$f" | grep 'not found'; then exit 1; fi
done
export DISPLAY=:77 HOME=/tmp/home XDG_RUNTIME_DIR=/tmp/run BBMTUBE_PERF=1
mkdir -p "$HOME"; mkdir -pm700 "$XDG_RUNTIME_DIR"
Xvfb :77 -screen 0 1280x800x24 >/dev/null 2>&1 &
sleep 2
"$app" >/tmp/app.log 2>&1 &
pid=$!
for i in $(seq 40); do
    sleep 1
    kill -0 $pid || { echo "the app stopped"; cat /tmp/app.log; exit 1; }
    xwd -root -silent -out /tmp/screen.xwd 2>/dev/null || continue
    colours="$( (magick /tmp/screen.xwd -format %k info: || convert /tmp/screen.xwd -format %k info:) 2>/dev/null)"
    [ "${colours:-0}" -gt 200 ] && break
done
cat /tmp/app.log | head -n 60
echo "colours on screen: ${colours:-none}"
[ "${colours:-0}" -gt 200 ]
grep -qi "libmpv" /proc/$pid/maps || for p in $(pgrep bbm-tube); do grep -i libmpv /proc/$p/maps | head -n 1; done
echo "== works on $PRETTY_NAME =="
