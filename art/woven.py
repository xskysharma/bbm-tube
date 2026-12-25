#!/usr/bin/env python3
"""Draws BBM-Tube's woven icons: a stitched badge with a rope edge and a raised white symbol, like the logo.

    pip install numpy scipy pillow cairosvg
    python3 art/woven.py <folder with Material's round SVG icons> <output folder>

The symbols are Google's Material icons (Apache-2.0); the thread, light and shade are worked out here.
"""
import io
import sys
from pathlib import Path

import cairosvg
import numpy as np
from PIL import Image
from scipy import ndimage as nd

# name: (symbol, thread colour)
ICONS = {
    "general": ("palette", "#8A4FE0"), "content": ("visibility", "#2470D8"), "player": ("play_circle", "#B3202F"),
    "gestures": ("swipe", "#12868C"), "captions": ("closed_caption", "#4A5568"), "shorts": ("bolt", "#D32F6B"),
    "sponsorblock": ("block", "#17805F"), "ryd": ("thumb_down", "#3D59D6"), "dearrow": ("title", "#0F6FA8"),
    "downloads": ("download", "#168A4A"), "engine": ("build", "#AB5A12"), "bells": ("notifications", "#D2560C"),
    "privacy": ("shield", "#2F4FC4"), "backup": ("cloud_upload", "#6A3FD0"), "network": ("lan", "#0A7A8C"),
    "about": ("info", "#5B6472"), "window": ("picture_in_picture_alt", "#7A2FB8"),
    "home": ("home", "#B3202F"), "subscriptions": ("subscriptions", "#C2262F"), "library": ("video_library", "#2470D8"),
    "history": ("history", "#5B6472"), "playlists": ("playlist_play", "#6A3FD0"), "later": ("watch_later", "#0F6FA8"),
    "liked": ("thumb_up", "#2470D8"), "favorites": ("favorite", "#D32F6B"), "music": ("music_note", "#D32F6B"), "gaming": ("sports_esports", "#6A3FD0"),
    "news": ("newspaper", "#0F6FA8"), "sports": ("emoji_events", "#C27A0A"), "live": ("sensors", "#B3202F"), "trending": ("local_fire_department", "#D2560C"),
    "search": ("search", "#4A5568"), "account": ("person", "#17805F"), "settings": ("settings", "#4A5568"),
    "offline": ("cloud_off", "#4A5568"), "listen": ("headphones", "#7A2FB8"), "podcasts": ("podcasts", "#8A4FE0"), "learning": ("school", "#12868C"),
    "movies": ("movie", "#AB5A12"), "fashion": ("checkroom", "#C2438B"), "voice": ("mic", "#D32F6B"),
}
N = 768
OUT = 256


def noise(rng, sigma):
    n = nd.gaussian_filter(rng.standard_normal((N, N)), sigma)
    return n / n.std()


def threads(rng, angle, width, length):
    """Height 0..1 of straight satin stitches, and a slight colour change from one thread to the next."""
    y, x = np.mgrid[0:N, 0:N].astype(float)
    a = np.deg2rad(angle)
    along = x * np.cos(a) + y * np.sin(a) + noise(rng, 30) * 1.2
    across = -x * np.sin(a) + y * np.cos(a) + noise(rng, 24) * 1.4
    row = np.floor(across / width).astype(int)
    body = np.sqrt(np.clip(1 - (2 * (across / width - row) - 1) ** 2, 0, 1))
    shift = rng.random(4096)[(row + 2048) % 4096]
    along = along / length + shift
    end = np.abs(along - np.round(along)) * length
    twist = 0.5 + 0.5 * np.sin(2 * np.pi * (across / width * 0.9 + along * length / (width * 1.1)))
    height = body * (0.55 + 0.45 * np.clip(end / 5, 0, 1)) * (0.86 + 0.14 * twist)
    tone = rng.normal(0, 1, 4096)[(row + 2048) % 4096]
    return height, tone


def rope(mask, width, pitch):
    """A wound cord just inside the edge of a shape: its height, and where it is."""
    inside, index = nd.distance_transform_edt(mask, return_indices=True)
    edge = mask & ~nd.binary_erosion(mask)
    ys, xs = np.nonzero(edge)
    cy, cx = N / 2, N / 2
    order = np.argsort(np.arctan2(ys - cy, xs - cx))
    ys, xs = ys[order], xs[order]
    step = np.hypot(np.diff(xs, append=xs[:1]), np.diff(ys, append=ys[:1]))
    run = np.cumsum(np.minimum(step, 2.0))
    turns = np.round(run[-1] / pitch)
    # the outside point next to the edge isn't on it: find the closest edge point instead
    nearest = nd.distance_transform_edt(~edge, return_indices=True)[1]
    table = np.zeros((N, N))
    table[ys, xs] = run / run[-1] * turns
    phase = table[nearest[0], nearest[1]]
    where = (inside > 0) & (inside < width)
    round_ = np.sqrt(np.clip(1 - (2 * inside / width - 1) ** 2, 0, 1))
    strand = np.sqrt(np.clip(1 - (2 * ((phase + inside / width * 0.9) % 1) - 1) ** 2, 0, 1))
    return np.where(where, round_, 0), np.where(where, strand, 0), where, inside


def symbol(path):
    size = int(N * 0.60)
    png = cairosvg.svg2png(bytestring=path.read_bytes(), output_width=size, output_height=size)
    a = np.asarray(Image.open(io.BytesIO(png)).convert("RGBA"))[..., 3] / 255.0
    full = np.zeros((N, N))
    o = (N - size) // 2
    full[o:o + size, o:o + size] = a
    return nd.gaussian_filter(nd.grey_dilation(full, size=(5, 5)), 2.2)


def badge():
    """A soft square: between a circle and a rounded rectangle."""
    y, x = np.mgrid[0:N, 0:N].astype(float)
    r = N * 0.468
    return (np.abs((x - N / 2 + .5) / r) ** 4.2 + np.abs((y - N / 2 + .5) / r) ** 4.2) < 1


def light(height, strength):
    gy, gx = np.gradient(height)
    nx, ny, nz = -gx * strength, -gy * strength, np.ones_like(height)
    n = np.sqrt(nx * nx + ny * ny + nz * nz)
    l = np.array([-0.42, -0.62, 0.66])
    l = l / np.linalg.norm(l)
    diffuse = (nx * l[0] + ny * l[1] + nz * l[2]) / n
    return np.clip(diffuse / l[2], 0, 2)


def draw(glyph, colour, seed):
    rng = np.random.default_rng(seed)
    base = np.array([int(colour[i:i + 2], 16) for i in (1, 3, 5)]) / 255.0
    shape = badge()
    fill, tone = threads(rng, -34, 13, 92)
    cord, strand, on_cord, inside = rope(shape, N * 0.082, 15)
    g = np.clip(glyph * 1.6 - 0.3, 0, 1)
    gd = nd.distance_transform_edt(g > 0.5)
    raised = np.clip(gd / 16, 0, 1)
    raised = np.sqrt(np.clip(1 - (1 - raised) ** 2, 0, 1))
    top, top_tone = threads(rng, -34, 12, 70)
    height = np.where(on_cord, cord * 26 + strand * 5 * cord, fill * 4.5)
    height = height * (1 - g) + g * (raised * 15 + top * 4 + 4)
    lit = light(nd.gaussian_filter(height, 0.8), 0.42)
    # what the raised parts keep the light from
    shade = nd.gaussian_filter(np.roll(g, (14, 9), (0, 1)), 11) * (1 - g) * 0.62
    groove = np.exp(-np.clip(inside - N * 0.082, 0, None) / 13) * (~on_cord) * shape * 0.5
    deep = 0.50 + 0.50 * np.where(on_cord, strand, fill)
    y = np.mgrid[0:N, 0:N][0] / N
    glow = 1.12 - 0.26 * y
    cloth = base[None, None] * (deep * lit * glow * (1 + tone * 0.035 * (~on_cord)))[..., None]
    cloth = cloth * np.where(on_cord, 1.0, 0.98)[..., None] * (1 - shade - groove)[..., None]
    sheen = np.clip(lit - 1.12, 0, 1) * np.where(on_cord, 0.24, 0.16)
    cloth = cloth + sheen[..., None]
    white = np.array([0.965, 0.962, 0.955])[None, None] * ((0.74 + 0.26 * top) * np.clip(lit, 0.45, 1.12) * (1.03 - 0.08 * y) * (1 + top_tone * 0.012))[..., None]
    rgb = np.clip(cloth * (1 - g[..., None]) + white * g[..., None], 0, 1)
    alpha = nd.gaussian_filter(shape.astype(float), 1.1)
    rgba = np.dstack([rgb, alpha])
    im = Image.fromarray((rgba * 255 + 0.5).astype(np.uint8), "RGBA")
    return im.resize((OUT, OUT), Image.LANCZOS)


def main():
    src, out = Path(sys.argv[1]), Path(sys.argv[2])
    only = sys.argv[3:]
    out.mkdir(parents=True, exist_ok=True)
    for i, (name, (glyph, colour)) in enumerate(ICONS.items()):
        if only and name not in only:
            continue
        draw(symbol(src / f"{glyph}.svg"), colour, i + 1).save(out / f"woven_{name}.png")


if __name__ == "__main__":
    main()
