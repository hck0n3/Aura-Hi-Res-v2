"""Every raster of Aura's logo, from the owner's image (row 1970). Run from the repository root; needs Pillow and numpy."""

import os

import numpy as np
from PIL import Image

R = "app/src/main/res/"
s = Image.open(R + "drawable-nodpi/aura_cover.jpg").convert("RGB")
L = Image.LANCZOS


def on_ground(w, h):
    ground = np.asarray(s)[:30, :30].reshape(-1, 3).mean(0).round().astype(int)
    return Image.new("RGB", (w, h), tuple(int(v) for v in ground))


def framed(w, h, cx, cy, src_px):
    """[src_px] source pixels span the canvas width; the image's own edge melts into the flat ground."""
    k = w / src_px
    n = round(2048 * k)
    line = np.minimum(np.arange(n), np.arange(n)[::-1])
    edge = np.minimum.outer(line, line)
    mask = Image.fromarray((np.clip(edge / (n * 0.08), 0, 1) * 255).astype("uint8"))
    canvas = on_ground(w, h)
    canvas.paste(s.resize((n, n), L), (round(w / 2 - cx * k), round(h / 2 - cy * k)), mask)
    return canvas


def banner(w):
    h = w * 9 // 16
    return framed(w, h, 1024, 1055, w * (1391 / (h * 0.806)))


# Launcher: 2457 source px across the 108 dp canvas (row 633: air around it, nothing in the corners).
framed(1080, 1080, 1024, 1024, 2457).save(R + "drawable-nodpi/ic_launcher_art.webp", quality=94, method=6)
# Small covers: a closer crop, so the rings read at 40 dp.
small = s.crop((250, 281, 1798, 1829)).resize((512, 512), L)
small.save(R + "drawable-nodpi/aura_cover_small.webp", quality=95, method=6)
small.save("app/src/main/ic_launcher-playstore.png")
banner(320).save(R + "mipmap-xhdpi/tv_banner.png")
os.makedirs(R + "mipmap-xxxhdpi", exist_ok=True)
banner(640).save(R + "mipmap-xxxhdpi/tv_banner.png")
