"""Generates the tileable nature textures used by the sample games.

Every surface is written as two images, ready for the packed material
definitions in MatDefs/Nature:
  <Name>_Color.png   RGB base color (sRGB), A height
  <Name>_Surface.png RG normal (OpenGL, tangent space), B roughness, A ambient occlusion

The games use them as KTX2 files: run ../gradlew :shared:compressTextures afterwards.

Usage: python textures.py <output directory> [name ...]
Needs numpy, scipy and pillow. Output is deterministic.
"""
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter
from scipy.spatial import cKDTree

SIZE = 1024


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def normalize(x):
    lo, hi = np.percentile(x, (0.2, 99.8))
    return np.clip((x - lo) / (hi - lo), 0, 1)


def grid():
    a = (np.arange(SIZE) + 0.5) / SIZE
    return np.meshgrid(a, a)


def noise(rng, low, high, slope=1.0, stretch=(1, 1)):
    """Periodic band-limited noise in 0..1. low and high are cycles per tile."""
    f = np.fft.fftfreq(SIZE, 1 / SIZE)
    fx, fy = np.meshgrid(f * stretch[0], f * stretch[1])
    r = np.hypot(fx, fy)
    r[0, 0] = 1
    amp = r ** -slope * smoothstep(low * 0.5, low, r) * (1 - smoothstep(high, high * 1.6, r))
    amp[0, 0] = 0
    spectrum = np.fft.fft2(rng.standard_normal((SIZE, SIZE)).astype(np.float32)) * amp
    return normalize(np.fft.ifft2(spectrum).real)


def cells(rng, count, warp=None, stretch=(1, 1)):
    """Periodic Worley noise: nearest and second distance in cell widths, cell id."""
    box = np.array([1.0 / stretch[0], 1.0 / stretch[1]])
    pts = rng.random((count, 2)) * box
    x, y = grid()
    if warp is not None:
        x, y = x + warp[0], y + warp[1]
    q = np.stack([(x % 1) * box[0], (y % 1) * box[1]], -1).reshape(-1, 2) % box
    d, i = cKDTree(pts, boxsize=box).query(q, k=2, workers=1)
    d *= np.sqrt(count / box.prod())
    return d[:, 0].reshape(SIZE, SIZE), d[:, 1].reshape(SIZE, SIZE), i[:, 0].reshape(SIZE, SIZE)


def blur(x, sigma):
    return gaussian_filter(x, sigma, mode="wrap")


def occlusion(height, strength=1.0):
    ao = np.zeros_like(height)
    for s in (3, 9, 27):
        ao += np.clip(blur(height, s) - height, 0, 1)
    return np.clip(1 - ao * strength, 0.15, 1)


def mix(a, b, t):
    t = np.asarray(t)
    return np.asarray(a) * (1 - t[..., None]) + np.asarray(b) * t[..., None]


def rgb(hex_color):
    return np.array([int(hex_color[i:i + 2], 16) for i in (0, 2, 4)]) / 255.0


def ramp(t, *colors):
    t = np.clip(t, 0, 1) * (len(colors) - 1)
    c = np.array([rgb(c) for c in colors])
    i = np.minimum(t.astype(int), len(colors) - 2)
    return c[i] + (c[i + 1] - c[i]) * (t - i)[..., None]


def strokes(rng, count, length, width, angle, spread, curve):
    """Paints tapered strokes over each other. Returns height, random id and position along the stroke."""
    steps = int(length * SIZE * 1.3)
    across = np.linspace(-1, 1, max(3, int(width * SIZE * 2.6)))
    t = np.linspace(0, 1, steps)
    height = np.full(SIZE * SIZE, -1.0)
    ident = np.zeros(SIZE * SIZE)
    along = np.zeros(SIZE * SIZE)
    for start in range(0, count, 500):
        n = min(500, count - start)
        p = rng.random((n, 2))
        a = angle + rng.normal(0, spread, n)
        k = rng.normal(0, curve, n)
        s = length * rng.uniform(0.6, 1.0, n)
        heading = a[:, None] + k[:, None] * t
        x = p[:, :1] + np.cumsum(np.cos(heading), 1) / steps * s[:, None]
        y = p[:, 1:] + np.cumsum(np.sin(heading), 1) / steps * s[:, None]
        w = width * np.sin(np.pi * np.clip(t * 0.85 + 0.15, 0, 1)) ** 0.7
        ox = -np.sin(heading)[..., None] * w[None, :, None] * across
        oy = np.cos(heading)[..., None] * w[None, :, None] * across
        layer = rng.random(n)[:, None, None] * 0.55
        h = layer + 0.45 * np.sin(np.pi * t)[None, :, None] * (1 - 0.55 * across ** 2)
        px = ((x[..., None] + ox) * SIZE).astype(int) % SIZE
        py = ((y[..., None] + oy) * SIZE).astype(int) % SIZE
        flat = (py * SIZE + px).ravel()
        h = np.broadcast_to(h, px.shape).ravel()
        r = np.broadcast_to(rng.random(n)[:, None, None], px.shape).ravel()
        v = np.broadcast_to(t[None, :, None], px.shape).ravel()
        order = np.argsort(h, kind="stable")
        flat, h, r, v = flat[order], h[order], r[order], v[order]
        win = h > height[flat]
        flat = flat[win]
        height[flat], ident[flat], along[flat] = h[win], r[win], v[win]
    shape = (SIZE, SIZE)
    return np.clip(height, 0, 1).reshape(shape), ident.reshape(shape), along.reshape(shape)


def grass(rng):
    h, ident, along = strokes(rng, 15000, 0.085, 0.0034, -np.pi / 2, 0.9, 0.9)
    h = blur(h, 0.8)
    patch = noise(rng, 2, 8)
    c = ramp(0.55 * h + 0.25 * ident + 0.2 * patch, "274716", "3d6a20", "5c8a30", "8fae4e")
    c = mix(c, rgb("c0c468"), smoothstep(0.90, 0.99, ident) * 0.45)
    return c, h, 0.92 - 0.22 * h, 5.0


def sand(rng):
    x, y = grid()
    w = noise(rng, 1, 5, 1.6)
    ripple = 0.5 + 0.5 * np.sin(2 * np.pi * (9 * y + 2 * x + 2.6 * w))
    ripple = ripple ** 1.4
    grain = noise(rng, 90, 340, 0.0)
    soft = noise(rng, 2, 24, 1.2)
    h = 0.45 * ripple + 0.40 * soft + 0.15 * grain
    c = ramp(0.55 * soft + 0.22 * ripple + 0.23 * grain, "bd9661", "d6b47e", "ead0a0")
    # A few shells and pebbles, each with its own size, shape and color.
    d, _, i = cells(rng, 150, [(noise(rng, 5, 30) - 0.5) * 0.02 for _ in range(2)])
    size = rng.uniform(0.05, 0.13, 150)
    found = rng.random(150) > 0.93
    shell = found[i] * smoothstep(size[i], size[i] * 0.7, d)
    tint = rng.random(150)[i]
    c = mix(c, ramp(tint, "8d8377", "d9a98c", "f3e3cb"), shell * 0.75)
    return c, h + shell * 0.30, 0.93 - 0.1 * soft, 2.6


def dirt(rng):
    warp = [(noise(rng, 3, 20) - 0.5) * 0.02 for _ in range(2)]
    d1, d2, i = cells(rng, 420, warp)
    pick = rng.random(420)
    size = 0.22 + 0.2 * rng.random(420)
    stone = (pick[i] > 0.52) * smoothstep(size[i], size[i] * 0.45, d1)
    d3, _, i3 = cells(rng, 3800)
    grit = (rng.random(3800)[i3] > 0.6) * smoothstep(0.34, 0.1, d3)
    soil = noise(rng, 2, 60, 1.1)
    h = 0.34 * soil + 0.5 * stone ** 0.6 + 0.12 * grit
    c = ramp(soil * 0.8 + 0.2 * grit, "69492d", "875f3b", "a67f55")
    c = mix(c, ramp(0.1 + 0.7 * pick[i] + 0.3 * (soil - 0.5), "776a59", "93856f", "b0a288"), smoothstep(0.1, 0.5, stone))
    return c, h, 0.95 - 0.18 * stone, 4.5


def rock(rng):
    warp = [(noise(rng, 2, 12, 1.4) - 0.5) * 0.09 for _ in range(2)]
    big1, big2, bi = cells(rng, 34, warp, (1, 1.7))
    small1, small2, si = cells(rng, 240, warp, (1, 1.5))
    # Each cell is a tilted facet, which reads as chiselled stylised rock.
    y = grid()[1]
    facet = normalize(rng.normal(0, 1, 240)[si] * small1 + rng.random(240)[si])
    level = blur(rng.random(34)[bi], 3)
    # Cracks fade in and out, so the surface reads as fractured rock and not as paving.
    fade = smoothstep(0.35, 0.65, noise(rng, 2, 9))
    crack = 1 - (1 - smoothstep(0.02, 0.17, big2 - big1)) * (0.25 + 0.75 * fade)
    fine = smoothstep(0.0, 0.14, small2 - small1)
    strata = 0.5 + 0.5 * np.sin(2 * np.pi * (7 * y + 1.6 * noise(rng, 1, 6, 1.5)))
    rough = noise(rng, 8, 160, 1.0)
    h = (0.30 * level + 0.2 * blur(facet, 2) + 0.20 * strata + 0.18 * rough + 0.12) * (0.45 + 0.55 * crack) \
        * (0.82 + 0.18 * fine)
    tone = 0.24 * level + 0.2 * facet + 0.3 * strata + 0.26 * rough
    c = ramp(tone, "5b4a3b", "7f6a53", "a48b6b", "c9b189")
    c = mix(rgb("43362b"), c, 0.35 + 0.65 * crack * (0.7 + 0.3 * fine))
    c = mix(c, rgb("8d9270"), smoothstep(0.66, 0.9, noise(rng, 2, 14)) * 0.35)
    return c, h, 0.9 - 0.15 * level, 7.0


def bark(rng):
    warp = [(noise(rng, 2, 14, 1.2) - 0.5) * 0.09, (noise(rng, 2, 10, 1.2) - 0.5) * 0.10]
    d1, d2, i = cells(rng, 130, warp, (1, 4.2))
    plate = smoothstep(0.02, 0.30, d2 - d1)
    fibre = noise(rng, 6, 200, 0.7, (0.12, 1))
    # noise() stretches in frequency space, so fibres run along V
    h = plate * (0.62 + 0.3 * rng.random(130)[i]) * 0.8 + 0.2 * fibre
    c = ramp(0.6 * h + 0.4 * fibre, "33211a", "583b27", "7c5a3a", "a07f56")
    return c, h, np.full_like(h, 0.9) - 0.1 * plate, 7.0


def palm_bark(rng):
    x, y = grid()
    wob = noise(rng, 1, 8, 1.3)
    t = (8 * y + 0.28 * wob) % 1
    ring = smoothstep(0, 0.12, t) * (1 - 0.55 * t)
    fibre = noise(rng, 6, 220, 0.6, (0.10, 1))
    h = 0.72 * ring + 0.28 * fibre
    c = ramp(0.55 * h + 0.45 * fibre, "4a3627", "785c40", "a0815b", "c0a578")
    c = mix(rgb("4a3627"), c, smoothstep(0.0, 0.13, t) * 0.75 + 0.25)
    return c, h, 0.93 - 0.08 * ring, 5.0


def planks(rng):
    """Four planks side by side, grain along V."""
    x, y = grid()
    n = 4
    i = (x * n).astype(int)
    t = (x * n) % 1
    edge = smoothstep(0.0, 0.055, t) * smoothstep(1.0, 0.945, t)
    shift = rng.random(n)[i]
    base = noise(rng, 2, 9, 1.4, (1, 5))
    rings = 0.5 + 0.5 * np.sin(2 * np.pi * (t * 3.1 + 2.4 * base + shift * 7))
    fibre = noise(rng, 10, 240, 0.5, (0.35, 7))
    split = smoothstep(0.80, 0.93, noise(rng, 6, 60, 0.9, (0.7, 9)))
    h = (0.62 + 0.14 * rings + 0.16 * fibre - 0.3 * split) * edge
    c = ramp(0.42 * rings + 0.38 * fibre + 0.2 * shift, "633d21", "8a5a30", "ae7d48", "cda06a")
    c = mix(rgb("3a2616"), c, edge * (1 - 0.6 * split))
    for k in range(n):
        for v in (0.06, 0.94):
            r = np.hypot((x - (k + 0.5) / n) * 1.0, y - v)
            nail = smoothstep(0.0085, 0.006, r)
            c = mix(c, rgb("3d3a38"), nail)
            h = h + nail * 0.12
    return c, h, 0.86 - 0.1 * rings, 4.5


def ruin(rng):
    """Dressed stone blocks in a running bond, worn at the edges."""
    x, y = grid()
    rows, cols = 4, 2
    wx, wy = [(noise(rng, 2, 26, 1.1) - 0.5) * 0.016 for _ in range(2)]
    v = ((y + wy) * rows) % rows
    r = v.astype(int)
    u = ((x + wx) * cols + 0.5 * (r % 2)) % cols
    i = r * cols + u.astype(int)
    fu, fv = np.minimum(u % 1, 1 - u % 1) / cols, np.minimum(v % 1, 1 - v % 1) / rows
    corner = 0.018
    d = np.minimum(np.minimum(fu, fv), np.hypot(np.minimum(fu, corner), np.minimum(fv, corner)) / 1.35)
    block = smoothstep(0.002, 0.018, d)
    pits = smoothstep(0.62, 0.9, noise(rng, 14, 90, 0.8))
    wear = noise(rng, 3, 120, 1.1)
    h = block * (0.66 + 0.12 * rng.random(rows * cols)[i] + 0.16 * wear - 0.2 * pits)
    c = ramp(0.55 * wear + 0.45 * rng.random(rows * cols)[i], "a8987c", "cdbd9c", "e9dcbd")
    c = mix(c, rgb("8b7b62"), pits * 0.5)
    c = mix(rgb("6b6248"), c, block)
    moss = smoothstep(0.55, 0.85, noise(rng, 2, 20, 1.2) + 0.32 * (1 - block))
    c = mix(c, ramp(wear, "57702f", "8aa24a"), moss * 0.75)
    return c, h + 0.05 * moss, 0.9 - 0.12 * block, 5.5


def thatch(rng):
    h, ident, along = strokes(rng, 9000, 0.17, 0.0021, np.pi / 2, 0.10, 0.12)
    x, y = grid()
    t = (4 * y + 0.12 * noise(rng, 3, 30)) % 1
    h = blur(h, 0.6) * (0.55 + 0.45 * t)
    c = ramp(0.6 * h + 0.4 * ident, "5c421d", "916d33", "bd964b", "dcbf73")
    return c, h, np.full_like(h, 0.95), 5.0


SURFACES = {"Grass": grass, "Sand": sand, "Dirt": dirt, "Rock": rock, "Bark": bark, "PalmBark": palm_bark,
            "Planks": planks, "RuinStone": ruin, "Thatch": thatch}
RESOLUTION = {"Bark": 512, "PalmBark": 512, "Planks": 512, "Thatch": 512}


def save(path, data, size):
    img = Image.fromarray((np.clip(data, 0, 1) * 255 + 0.5).astype(np.uint8))
    if size != SIZE:
        img = img.resize((size, size), Image.BOX)
    img.save(path)


def build(job):
    name, out = job
    index = list(SURFACES).index(name)
    color, h, rough, depth = SURFACES[name](np.random.default_rng(1000 + index))
    h = normalize(h)
    ao = occlusion(h, 0.9)
    s = blur(h, 0.7)
    dx = (np.roll(s, -1, 1) - np.roll(s, 1, 1)) * depth
    dy = (np.roll(s, 1, 0) - np.roll(s, -1, 0)) * depth  # image rows run downwards, V upwards
    inv = 1 / np.sqrt(dx * dx + dy * dy + 1)
    surface = np.stack([0.5 - 0.5 * dx * inv, 0.5 - 0.5 * dy * inv, rough, ao], -1)
    size = RESOLUTION.get(name, SIZE)
    save(out / f"{name}_Color.png", np.concatenate([color, h[..., None]], -1), size)
    save(out / f"{name}_Surface.png", surface, size)
    return name


def cloud_noise(out):
    """r billows, g detail, b coverage. Read by the sky and by running water."""
    rng = np.random.default_rng(77)
    d1 = cells(rng, 70)[0]
    d2 = cells(rng, 420)[0]
    billow = normalize(1 - d1 * 0.75 - d2 * 0.3 + 0.35 * noise(rng, 2, 12))
    detail = normalize(0.6 * (1 - cells(rng, 900)[0]) + 0.5 * noise(rng, 6, 90, 1.0))
    save(out / "CloudNoise.png", np.stack([billow, detail, noise(rng, 2, 9, 1.4)], -1), 512)
    return "CloudNoise"


def main():
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    names = sys.argv[2:] or list(SURFACES) + ["CloudNoise"]
    if "CloudNoise" in names:
        names.remove("CloudNoise")
        print("wrote", cloud_noise(out))
    with ProcessPoolExecutor(3) as pool:
        for name in pool.map(build, [(n, out) for n in names]):
            print("wrote", name)


if __name__ == "__main__":
    main()
