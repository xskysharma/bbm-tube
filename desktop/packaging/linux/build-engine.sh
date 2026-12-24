#!/bin/bash
# Builds libmpv and the FFmpeg it plays through, for the packages to carry.
# Usage: build-engine.sh <output folder>   (needs root for the installs into /usr/local)
#
# Pinned sources: FFmpeg 9.1 seeks reliably in YouTube's HLS video, which 4.4 and 7.1
# don't. libmpv draws in software here, so libplacebo needs no graphics backend.
set -euo pipefail
out="$(realpath -m "$1")"
mkdir -p "$out/licences"
work="$(mktemp -d)"
cd "$work"
export PKG_CONFIG_PATH=/usr/local/lib/pkgconfig

# get <name> <repository> <tag> <commit>
get() {
    git clone -q --depth 1 --branch "$3" "$2" "$1"
    test "$(git -C "$1" rev-parse HEAD)" = "$4"
    echo "$1 $3, $2, commit $4" >> "$out/licences/SOURCES.txt"
}
licence() { install -Dm644 "$1/$2" "$out/licences/$1-$2"; }

sudo pip3 install -q 'meson==1.9.1'

get dav1d https://github.com/videolan/dav1d 1.5.1 42b2b24fb8819f1ed3643aa9cf2a62f03868e3aa
licence dav1d COPYING
meson setup dav1d/build dav1d --buildtype release -Dprefix=/usr/local -Dlibdir=lib -Denable_tools=false -Denable_tests=false -Denable_examples=false
sudo ninja -C dav1d/build install
sudo ldconfig

# header files only: lets NVIDIA's driver decode video
get nv-codec-headers https://github.com/FFmpeg/nv-codec-headers n12.2.72.0 c69278340ab1d5559c7d7bf0edf615dc33ddbba7
sudo make -C nv-codec-headers install PREFIX=/usr/local

get FFmpeg https://github.com/FFmpeg/FFmpeg n9.1 74e4393595cf2b5857f0da925c4e0dd74ea306e5
licence FFmpeg COPYING.GPLv3
(
    cd FFmpeg
    ./configure --prefix=/usr/local --libdir=/usr/local/lib --enable-shared --disable-static --disable-programs --disable-doc \
        --enable-gpl --enable-version3 --enable-openssl --enable-libdav1d
    make -j"$(nproc)"
    sudo make install
)
sudo ldconfig

get libplacebo https://github.com/haasn/libplacebo v7.387.0 275f7dea27924cdd34ab2e6c20e448b6bc4fab65
licence libplacebo LICENSE
git -C libplacebo submodule update -q --init --depth 1 3rdparty/fast_float
meson setup libplacebo/build libplacebo --buildtype release -Dprefix=/usr/local -Dlibdir=lib -Dvulkan=disabled -Dopengl=disabled -Ddemos=false -Dtests=false
sudo ninja -C libplacebo/build install
sudo ldconfig

# draws YouTube's styled captions; mpv uses it when it is there
get subrandr https://github.com/afishhh/subrandr v1.5.0 3a57b71b680bf97ad467b94ea4d655fa8787fe1b
licence subrandr LICENSE
(cd subrandr && cargo xtask install --prefix /usr/local --destdir "$work/subrandr-out")
sudo cp -a subrandr-out/. /usr/local/
# it asks for newer HarfBuzz and FreeType than it uses
sudo sed -i -E 's/(freetype2|harfbuzz) >= [0-9]+/\1/g' /usr/local/lib/pkgconfig/subrandr.pc
sudo ldconfig

get mpv https://github.com/mpv-player/mpv v0.42.0 b0841e8c4d156b8403dc1876c4cbd9011eb583f3
licence mpv LICENSE.GPL
meson setup mpv/build mpv --buildtype release -Dprefix=/usr/local -Dlibdir=lib -Dlibmpv=true -Dcplayer=false -Dvulkan=disabled \
    -Dlua=disabled -Djavascript=disabled -Dmanpage-build=disabled -Dhtml-build=disabled -Dlibarchive=disabled -Duchardet=disabled -Dsubrandr=enabled
sudo ninja -C mpv/build install
sudo ldconfig

mkdir -p "$out/lib"
cp -a /usr/local/lib/lib{mpv,avcodec,avdevice,avfilter,avformat,avutil,swresample,swscale,placebo,dav1d,subrandr}*.so* "$out/lib/"
ls -l "$out/lib"
