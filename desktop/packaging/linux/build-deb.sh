#!/bin/sh
# Makes the Debian package from a built program.
# Usage: build-deb.sh <program> <output folder> [<folder with libmpv.so.2 and its libraries>]
# With the third argument the package carries its own video engine, so it behaves the
# same on every distribution; without it, the distribution's libmpv is used.
set -eu
here="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)"
top="$here/../.."
program="$(realpath "$1")"
out="$2"
libs="${3:-}"
version="$(sed -n 's/^version = "\(.*\)"/\1/p' "$top/Cargo.toml" | head -n 1)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
root="$work/root"
home="$root/usr/lib/bbm-tube"

# the program sits beside its libraries; /usr/bin has a link to it
install -Dm755 "$program" "$home/bin/bbm-tube"
strip "$home/bin/bbm-tube"
mkdir -p "$root/usr/bin"
ln -s ../lib/bbm-tube/bin/bbm-tube "$root/usr/bin/bbm-tube"
install -Dm644 "$here/bbm-tube.desktop" "$root/usr/share/applications/bbm-tube.desktop"
install -Dm644 "$here/io.github.xskysharma.BBMTube.metainfo.xml" "$root/usr/share/metainfo/io.github.xskysharma.BBMTube.metainfo.xml"
for icon in "$top"/assets/icons/*.png; do
    n="$(basename "$icon" .png)"
    install -Dm644 "$icon" "$root/usr/share/icons/hicolor/${n}x${n}/apps/bbm-tube.png"
done
mkdir -p "$root/usr/share/man/man1"
gzip -9n < "$here/bbm-tube.1" > "$root/usr/share/man/man1/bbm-tube.1.gz"
doc="$root/usr/share/doc/bbm-tube"
install -Dm644 "$top/LICENSE" "$doc/copyright"
printf 'bbm-tube (%s) stable; urgency=medium\n\n  * See https://github.com/xskysharma/bbm-tube/releases\n\n -- BBM-Tube <noreply@github.com>  %s\n' "$version" "$(date -uR -d "@${SOURCE_DATE_EPOCH:-$(date +%s)}")" | gzip -9n > "$doc/changelog.gz"

engine="libmpv2 | libmpv1"
if [ -n "$libs" ]; then
    mkdir -p "$home/lib"
    cp -a "$libs"/. "$home/lib/"
    find "$home/lib" -type f -exec chmod 644 {} +
    engine=""
    if [ -d "$here/licences" ]; then cp -r "$here/licences" "$doc/"; fi
fi

# the distribution packages that hold the libraries used from the system
mkdir -p "$work/debian"
printf "Source: bbm-tube\n\nPackage: bbm-tube\nArchitecture: amd64\n" > "$work/debian/control"
set -- "$home/bin/bbm-tube"
if [ -n "$libs" ]; then
    for f in "$home"/lib/*; do [ -L "$f" ] || set -- "$@" "$f"; done
fi
depends="$(cd "$work" && dpkg-shlibdeps -O --ignore-missing-info -l"$home/lib" "$@" 2>"$work/shlibs.log" | sed -n 's/^shlibs:Depends=//p')"
[ -n "$depends" ] || { cat "$work/shlibs.log" >&2; exit 1; }
# dpkg-shlibdeps also names the packages of libraries carried here, and later releases
# no longer have some of those: keep only what is really taken from the system
objdump -p "$@" | sed -n 's/^ *NEEDED *//p' | sort -u | while read -r lib; do
    [ -e "$home/lib/$lib" ] || dpkg -S "*/$lib" 2>/dev/null | cut -d: -f1
done | sort -u > "$work/used"
depends="$(echo "$depends" | tr ',' '\n' | sed 's/^ *//' | while read -r d; do
    if grep -qxF "${d%% *}" "$work/used"; then printf '%s, ' "$d"; fi
done | sed 's/, $//')"
# opened at run time, so not seen above: the window (Wayland, X11, Vulkan or OpenGL)
depends="$depends, libwayland-client0, libxkbcommon0, libxkbcommon-x11-0, libvulkan1, libegl1, libgl1, fontconfig, ca-certificates"
[ -z "$engine" ] || depends="$depends, $engine"

mkdir -p "$root/DEBIAN"
cat > "$root/DEBIAN/control" <<CONTROL
Package: bbm-tube
Version: $(echo "$version" | sed 's/-/~/')
Architecture: amd64
Maintainer: BBM-Tube <noreply@github.com>
Installed-Size: $(du -sk "$root/usr" | cut -f1)
Depends: $depends
Recommends: pulseaudio-utils | alsa-utils, mesa-vulkan-drivers, pkexec | policykit-1, xdg-utils, xdg-desktop-portal, fonts-noto-color-emoji
Suggests: ffmpeg, yt-dlp
Section: video
Priority: optional
Homepage: https://github.com/xskysharma/bbm-tube
Description: YouTube without ads or an account
 BBM-Tube plays the video streams directly, so there are no ads, and it needs
 no Google account. Live streams can be rewound, sponsor reads are skipped, and
 subscriptions, groups and history stay on this computer.
CONTROL
for when in postinst postrm; do install -m755 "$here/postinst.sh" "$root/DEBIAN/$when"; done
find "$root" -type d -exec chmod 755 {} +
(cd "$root" && find usr -type f -exec md5sum {} + > DEBIAN/md5sums && chmod 644 DEBIAN/md5sums)
mkdir -p "$out"
dpkg-deb --root-owner-group -Zxz --build "$root" "$out/bbm-tube_${version}_amd64.deb"
