#!/bin/bash
# Makes the AppImage, one file that runs on any distribution. AppDir/usr/lib is then
# also what the Debian package carries.
# Usage: build-appimage.sh <program> <engine folder> <linuxdeploy> <output folder>
set -euo pipefail
here="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)"
top="$here/../.."
program="$1"; engine="$(realpath "$2")"; linuxdeploy="$3"; out="$4"
version="$(sed -n 's/^version = "\(.*\)"/\1/p' "$top/Cargo.toml" | head -n 1)"
id=io.github.xskysharma.BBMTube
app=AppDir
rm -rf "$app"
mkdir -p "$out"

install -Dm755 "$program" "$app/usr/bin/bbm-tube"
strip "$app/usr/bin/bbm-tube"
install -Dm644 "$here/bbm-tube.desktop" "$app/usr/share/applications/$id.desktop"
install -Dm644 "$here/$id.metainfo.xml" "$app/usr/share/metainfo/$id.metainfo.xml"
sed -i "s|>bbm-tube.desktop<|>$id.desktop<|" "$app/usr/share/metainfo/$id.metainfo.xml"
for icon in "$top"/assets/icons/*.png; do
    n="$(basename "$icon" .png)"
    install -Dm644 "$icon" "$app/usr/share/icons/hicolor/${n}x${n}/apps/bbm-tube.png"
done
install -Dm644 "$top/LICENSE" "$app/usr/share/doc/bbm-tube/LICENSE"
cp -r "$engine/licences" "$app/usr/share/doc/bbm-tube/"

export LD_LIBRARY_PATH="$engine/lib" APPIMAGE_EXTRACT_AND_RUN=1 ARCH=x86_64
export LDAI_OUTPUT="$out/BBM-Tube-$version-x86_64.AppImage"
"$linuxdeploy" --appdir "$app" --library "$engine/lib/libmpv.so.2" --output appimage
unset LD_LIBRARY_PATH

ls "$app/usr/lib"
if LD_LIBRARY_PATH="$app/usr/lib" ldd "$app/usr/lib/libmpv.so.2" | grep "not found"; then
    echo "libmpv is missing libraries"; exit 1
fi
