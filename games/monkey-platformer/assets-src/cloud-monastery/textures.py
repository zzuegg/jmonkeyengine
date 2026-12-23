"""Paints the textures of the Cloud Monastery: pale cliffs, paving, raked gravel, roof tiles and the strokes of the wind.

Usage: python textures.py <resources directory of the platformer> [name ...]
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import RESOLUTION, SURFACES, blur, build, cells, grid, mix, noise, ramp, rgb, smoothstep  # noqa: E402


def karst(rng):
    """Pale limestone: tall fluted faces with dark rain streaks and level ledges."""
    x, y = grid()
    warp = 0.03 * (noise(rng, 2, 12, 1.4) - 0.5)
    flute = noise(rng, 3, 60, 1.1, (1, 5))
    rough = noise(rng, 8, 170, 1.0)
    level = (5 * y + 1.1 * noise(rng, 1, 7, 1.5)) % 1
    ledge = smoothstep(0, 0.10, level) * (1 - 0.35 * level)
    d1, d2, i = cells(rng, 60, [warp, warp], (1, 2.4))
    crack = smoothstep(0.01, 0.12, d2 - d1 + 0.25 * smoothstep(0.4, 0.7, noise(rng, 2, 9)))
    h = (0.40 * flute + 0.25 * ledge + 0.2 * rough + 0.15 * rng.random(60)[i]) * (0.45 + 0.55 * crack)
    c = ramp(0.45 * flute + 0.25 * ledge + 0.2 * rough + 0.1 * rng.random(60)[i], "776f70", "a39a92", "c9beaf", "e6dccb")
    rain = smoothstep(0.62, 0.9, noise(rng, 5, 40, 0.8, (1, 9)))
    c = mix(c, rgb("575560"), rain * 0.45)
    c = mix(rgb("5a5358"), c, 0.35 + 0.65 * crack)
    c = mix(c, rgb("8b9a72"), smoothstep(0.7, 0.95, noise(rng, 2, 12)) * 0.4)
    return c, h, 0.92 - 0.1 * flute, 6.0


def paving(rng):
    """Flagstones of many sizes, polished by many feet."""
    warp = [(noise(rng, 2, 16, 1.2) - 0.5) * 0.02 for _ in range(2)]
    d1, d2, i = cells(rng, 46, warp)
    stone = smoothstep(0.03, 0.14, d2 - d1)
    rough = noise(rng, 6, 170, 0.9)
    tint = rng.random(46)[i]
    h = stone * (0.72 + 0.14 * tint + 0.14 * rough)
    c = ramp(0.6 * tint + 0.4 * rough, "8f8780", "b0a698", "cfc4b0")
    c = mix(mix(rgb("55503f"), rgb("64793e"), noise(rng, 2, 20)), c, stone)
    return c, h, 0.88 - 0.22 * stone, 4.0


def gravel(rng):
    """White gravel, raked into waves."""
    x, y = grid()
    ridge = 0.5 + 0.5 * np.cos(2 * np.pi * (10 * y + 0.35 * np.sin(2 * np.pi * x)))
    d1, _, i = cells(rng, 9000)
    pebble = smoothstep(0.55, 0.1, d1)
    h = 0.62 * ridge + 0.38 * pebble * (0.5 + 0.5 * rng.random(9000)[i])
    c = ramp(0.35 * ridge + 0.35 * rng.random(9000)[i] + 0.3 * pebble, "a8a29c", "d3ccc0", "f1ebdf")
    return c, h, np.full_like(h, 0.95), 3.0


def tiles(rng):
    """A roof of glazed pantiles: ten rows of round tiles that run down along V, each course over the next."""
    x, y = grid()
    column = (x * 8) % 1
    row = (y * 6) % 1
    i = (x * 8).astype(int) + 8 * (y * 6).astype(int)
    cover = smoothstep(0.34, 0.26, np.abs(column - 0.5))
    round_ = np.sqrt(np.clip(1 - ((column - 0.5) / 0.33) ** 2, 0, 1))
    hollow = 0.32 * (np.abs(column - 0.5) * 2) ** 2
    step = 0.22 * row
    h = np.where(cover > 0.5, 0.35 + 0.5 * round_, hollow) + step
    wear = noise(rng, 3, 60, 1.0)
    c = ramp(0.45 * rng.random(48)[i] + 0.35 * wear + 0.2 * round_, "1c5560", "2b7a7c", "4aa093")
    c = mix(c, rgb("8f8a5a"), smoothstep(0.72, 0.95, noise(rng, 2, 16)) * 0.5)
    c = mix(rgb("12292f"), c, 0.3 + 0.7 * smoothstep(0, 0.09, row) * (0.45 + 0.55 * cover))
    return c, h, 0.42 + 0.25 * wear, 5.0


def soft_noise(width, height, cells_x, cells_y, rng):
    """Smooth noise from 0 to 1 that repeats in both directions."""
    knots = rng.random((cells_y, cells_x))
    x = np.arange(width) * cells_x / width
    y = np.arange(height) * cells_y / height
    x0, y0 = x.astype(int), y.astype(int)
    fx, fy = x - x0, (y - y0)[:, None]
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    x1, y1 = (x0 + 1) % cells_x, (y0 + 1) % cells_y
    top = knots[y0][:, x0] * (1 - fx) + knots[y0][:, x1] * fx
    low = knots[y1][:, x0] * (1 - fx) + knots[y1][:, x1] * fx
    return top * (1 - fy) + low * fy


def brush(out):
    """Long bristle marks along x, for the ribbon of wind."""
    rng = np.random.default_rng(8)
    w, h = 1024, 128
    picture = np.zeros((h, w))
    for cells_x, cells_y, share in ((5, 10, .40), (9, 26, .35), (22, 52, .25)):
        picture += soft_noise(w, h, cells_x, cells_y, rng) * share
    low, high = np.percentile(picture, (4, 96))
    picture = np.clip((picture - low) / (high - low), 0, 1)
    Image.fromarray((picture * 255).astype(np.uint8)).save(out / "Brush.png", optimize=True)


MINE = {"Karst": karst, "Paving": paving, "Gravel": gravel, "Tiles": tiles}
SURFACES.update(MINE)
RESOLUTION["Tiles"] = 512


def main():
    out = Path(sys.argv[1]) / "Textures" / "Monastery"
    out.mkdir(parents=True, exist_ok=True)
    names = sys.argv[2:] or [*MINE, "Brush"]
    for name in names:
        if name == "Brush":
            brush(out)
        else:
            build((name, out))
        print("wrote", name)


if __name__ == "__main__":
    main()
