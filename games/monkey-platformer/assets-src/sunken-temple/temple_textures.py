"""Generates the surfaces of the Sunken Temple, and the waves of its water.

Usage: python temple_textures.py <resources directory of the platformer> [names]
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import SURFACES, blur, build, cells, grid, mix, noise, ramp, rgb, smoothstep  # noqa: E402


def limestone(rng):
    """Pale beds of limestone with hollows, and dark tears where water runs down."""
    x, y = grid()
    bend = 0.030 * (noise(rng, 1, 6, 1.5) - 0.5)
    v = (y + bend) % 1
    cuts = np.sort(rng.random(9))
    edge = np.abs(v[..., None] - cuts)
    edge = np.minimum(edge, 1 - edge).min(-1)
    bed = np.searchsorted(cuts, v.ravel()).reshape(v.shape) % len(cuts)
    tone = rng.random(len(cuts))[bed]
    seam = smoothstep(0.0, 0.012 + 0.012 * tone, edge)
    warp = [(noise(rng, 2, 12, 1.4) - 0.5) * 0.08 for _ in range(2)]
    d1, d2, i = cells(rng, 90, warp, (1, 1.8))
    crack = 1 - (1 - smoothstep(0.01, 0.10, d2 - d1)) * smoothstep(0.45, 0.7, noise(rng, 2, 8))
    holes, _, j = cells(rng, 420, warp)
    holes = smoothstep(0.42, 0.12, holes) * (rng.random(420)[j] > 0.78)
    rough = noise(rng, 6, 200, 0.95)
    h = (0.36 * tone + 0.30 * rough + 0.16 * rng.random(90)[i] + 0.18) * (0.55 + 0.45 * seam) * (0.6 + 0.4 * crack) - 0.35 * holes
    c = ramp(0.40 * rough + 0.35 * tone + 0.25 * noise(rng, 1, 7, 1.5), "8d8573", "b7ae97", "d8d0b8", "ece6d2")
    c = mix(rgb("5b5546"), c, (0.4 + 0.6 * seam) * (0.55 + 0.45 * crack))
    c = mix(c, rgb("4c4638"), holes * 0.75)
    tears = smoothstep(0.55, 0.85, noise(rng, 5, 60, 0.8, (1, 0.10))) * smoothstep(0.35, 0.7, noise(rng, 1, 6))
    c = mix(c, rgb("4b5046"), tears * 0.6)
    c = mix(c, rgb("7d8a56"), smoothstep(0.62, 0.9, noise(rng, 2, 16)) * 0.45)
    return c, h, 0.92 - 0.25 * tears, 6.0


def stone(rng):
    """Large dressed blocks in courses of different height. Water has darkened the joints."""
    x, y = grid()
    wx, wy = [(noise(rng, 2, 22, 1.2) - 0.5) * 0.007 for _ in range(2)]
    v, u = (y + wy) % 1, (x + wx) % 1
    rows = np.array([0, 0.30, 0.46, 0.76, 1.0])
    r = np.clip(np.searchsorted(rows, v.ravel(), side="right") - 1, 0, 3).reshape(v.shape)
    d, ident = np.full(x.shape, 1.0), np.zeros(x.shape, int)
    for k in range(4):
        cols = np.sort((np.arange(3 if k % 2 else 2) + rng.uniform(-0.12, 0.12, 3 if k % 2 else 2)) / (3 if k % 2 else 2) + 0.21 * k) % 1
        cols = np.sort(cols)
        e = np.abs(u[..., None] - cols)
        e = np.minimum(e, 1 - e).min(-1)
        q = np.minimum(e, np.minimum(v - rows[k], rows[k + 1] - v))
        d = np.where(r == k, q, d)
        ident = np.where(r == k, k * 4 + np.searchsorted(cols, u.ravel()).reshape(u.shape) % len(cols), ident)
    tone = rng.random(20)[ident]
    chip = smoothstep(0.55, 0.9, noise(rng, 4, 40, 0.9)) * 0.010
    block = smoothstep(0.0005, 0.007, d - chip)
    wear = noise(rng, 3, 180, 1.05)
    pits = smoothstep(0.66, 0.92, noise(rng, 18, 110, 0.7))
    h = block * (0.62 + 0.10 * tone + 0.22 * wear - 0.16 * pits) + 0.06 * wear
    c = ramp(0.50 * wear + 0.5 * tone, "9c9078", "c6b896", "e6dabb")
    c = mix(c, rgb("6f6a5a"), pits * 0.5)
    c = mix(rgb("6a6248"), c, 0.15 + 0.85 * smoothstep(0.0, 0.012, d - chip))
    damp = smoothstep(0.55, 0.95, noise(rng, 2, 26, 1.2, (1, 0.4)) + 0.25 * (1 - smoothstep(0, 0.05, d)))
    c = mix(c, ramp(wear, "3f5a3a", "6d8a4e"), damp * 0.40)
    return c, h, 0.88 - 0.12 * damp, 5.0


def floor(rng):
    """Worn flagstones that do not quite fit."""
    warp = [(noise(rng, 1, 5, 1.6) - 0.5) * 0.05 for _ in range(2)]
    x, y = grid()
    n = 5
    pts = np.array([((i + 0.5 * (j % 2)) / n, j / n) for i in range(n) for j in range(n)]) + rng.uniform(-0.045, 0.045, (n * n, 2))
    p, q = (x + warp[0]) % 1, (y + warp[1]) % 1
    dist = np.sort(np.stack([np.maximum(np.minimum(np.abs(p - a % 1), 1 - np.abs(p - a % 1)) * 1.02,
                                        np.minimum(np.abs(q - b % 1), 1 - np.abs(q - b % 1))) for a, b in pts]), 0)
    ident = np.argmin(np.stack([np.maximum(np.minimum(np.abs(p - a % 1), 1 - np.abs(p - a % 1)) * 1.02,
                                           np.minimum(np.abs(q - b % 1), 1 - np.abs(q - b % 1))) for a, b in pts]), 0)
    gap = dist[1] - dist[0]
    slab = smoothstep(0.002, 0.014, gap)
    tone = rng.random(n * n)[ident]
    wear = noise(rng, 3, 160, 1.05)
    h = slab * (0.7 + 0.14 * tone + 0.16 * wear)
    c = ramp(0.45 * wear + 0.55 * tone, "948a70", "b3a88a", "cfc3a4")
    c = mix(rgb("6f6b4c"), c, 0.25 + 0.75 * slab)
    c = mix(c, rgb("6d8248"), smoothstep(0.6, 0.95, noise(rng, 3, 30) + 0.4 * (1 - slab)) * 0.4)
    return c, h, 0.80 - 0.18 * slab * wear, 4.0


def tile(rng):
    """A mosaic of small glazed tiles from turquoise to deep blue, in waves, with a few golden ones."""
    x, y = grid()
    n = 24
    wx, wy = [(noise(rng, 6, 40, 1.0) - 0.5) * 0.006 for _ in range(2)]
    u, v = ((x + wx) * n) % n, ((y + wy) * n) % n
    i, j = u.astype(int), v.astype(int)
    fu, fv = np.abs(u % 1 - 0.5), np.abs(v % 1 - 0.5)
    piece = smoothstep(0.475, 0.42, np.maximum(fu, fv)) * smoothstep(0.66, 0.60, np.hypot(fu, fv))
    seed = rng.random((n, n))[j, i]
    wave = 0.5 + 0.5 * np.sin(2 * np.pi * (3 * j / n + 0.16 * np.sin(2 * np.pi * 2 * i / n)))
    c = ramp(0.62 * wave + 0.38 * seed, "12466b", "1c7f91", "35b3a6", "a5e0c4")
    c = mix(c, rgb("d9a441"), ((seed > 0.965) | (np.abs(wave - 0.985) < 0.012) & (seed > 0.35)) * 1.0)
    c = c * (0.85 + 0.3 * rng.random((n, n))[j, i])[..., None]
    lost = (rng.random((n, n))[j, i] > 0.955) * 1.0
    piece = piece * (1 - lost)
    wear = noise(rng, 4, 200, 0.9)
    c = mix(mix(rgb("6b6a5c"), rgb("8f8d7a"), wear), c, piece)
    tilt = (rng.random((n, n))[j, i] - 0.5) * (u % 1 - 0.5) + (rng.random((n, n))[j, i] - 0.5) * (v % 1 - 0.5)
    h = piece * (0.75 + 0.22 * tilt) + 0.12 * wear
    return c, h, 0.85 - 0.62 * piece * (1 - 0.35 * wear), 3.2


def carved(rng):
    """Four reliefs in frames: a monkey, a wave, a square spiral and a gong."""
    x, y = grid()
    n = 2
    i, j = (x * n).astype(int), (y * n).astype(int)
    u, v = (x * n % 1 - 0.5) * 2, -(y * n % 1 - 0.5) * 2          # -1 to 1, up is up
    wear = noise(rng, 3, 180, 1.05)
    edge = np.maximum(np.abs(u), np.abs(v))
    frame = smoothstep(0.985, 0.955, edge) * smoothstep(0.83, 0.86, edge)

    def disc(a, b, r, soft=0.035, wide=1.0):
        return smoothstep(r + soft, r - soft, np.hypot((u - a) / wide, v - b))
    a = np.abs(u)
    head = np.maximum(disc(0, 0.02, 0.52), smoothstep(0.24, 0.18, np.hypot(a - 0.60, v - 0.12)))
    ear = smoothstep(0.14, 0.09, np.hypot(a - 0.60, v - 0.12))
    face = np.maximum(smoothstep(0.24, 0.20, np.hypot(a - 0.17, v - 0.17)), disc(0, -0.20, 0.30, wide=1.25))
    eye = smoothstep(0.10, 0.06, np.hypot(a - 0.17, v - 0.13))
    nose = smoothstep(0.05, 0.02, np.hypot((a - 0.05) * 1.2, v + 0.10))
    smile = smoothstep(0.045, 0.015, np.abs(np.hypot(u, v + 0.08) - 0.24)) * (v < -0.17)
    crown = np.clip(sum(smoothstep(0.10, 0.06, np.abs(u - k * 0.2)) for k in (-1, 0, 1)), 0, 1) * smoothstep(0.50, 0.54, v) * smoothstep(0.76, 0.72, v)
    monkey = 0.55 * head + 0.25 * face - 0.3 * ear - 0.55 * eye - 0.4 * nose - 0.45 * smile + 0.5 * crown

    t = u * 1.5 * np.pi
    crest = 0.0
    for k in range(3):
        base = -0.55 + 0.42 * k
        line = np.abs(v - base - 0.10 * np.sin(t * 2 + k * 2.1))
        crest = np.maximum(crest, smoothstep(0.10, 0.05, line))
    curl = np.zeros_like(u)
    for k in (-0.42, 0.42):
        ang, rad = np.arctan2(v - 0.52, u - k), np.hypot(u - k, v - 0.52)
        curl = np.maximum(curl, smoothstep(0.35, 0.75, np.sin(ang - rad * 26)) * smoothstep(0.27, 0.24, rad))
    wave = 0.7 * np.maximum(crest * (v < 0.36), curl)

    # a square spiral: distance along square rings plus the turn
    turn = np.where(np.abs(u) > np.abs(v), np.where(u > 0, (v / np.maximum(edge, 1e-3) + 1) / 8, (5 - v / np.maximum(edge, 1e-3)) / 8),
                    np.where(v > 0, (3 - u / np.maximum(edge, 1e-3)) / 8, (7 + u / np.maximum(edge, 1e-3)) / 8))
    ring = (edge * 4.6 - turn) % 1
    spiral = 0.7 * smoothstep(0.12, 0.20, ring) * smoothstep(0.72, 0.64, ring) * smoothstep(0.80, 0.76, edge)

    r, ang = np.hypot(u, v), np.arctan2(v, u)
    rays = smoothstep(0.0, 0.35, np.cos(ang * 12)) * smoothstep(0.78, 0.74, r) * smoothstep(0.50, 0.54, r)
    gong = 0.7 * np.maximum(rays, smoothstep(0.45, 0.42, r) * (0.6 + 0.4 * smoothstep(0.32, 0.29, r)) + 0.35 * smoothstep(0.16, 0.10, r))

    relief = np.select([(i == 0) & (j == 0), (i == 1) & (j == 0), (i == 0) & (j == 1)], [monkey, wave, spiral], gong)
    relief = blur(relief, 1.6) * (0.82 + 0.18 * wear)
    joint = smoothstep(0.985, 0.995, edge)
    h = 0.28 + 0.46 * relief + 0.42 * frame + 0.13 * wear - 0.30 * joint
    low = smoothstep(0.25, 0.02, relief) * (1 - frame)
    c = ramp(0.5 * wear + 0.5 * np.clip(relief + frame, 0, 1), "94876a", "c4b692", "ebdfbf")
    c = mix(c, rgb("2f6f6c"), low * 0.42 * smoothstep(0.25, 0.6, noise(rng, 3, 30)))  # what is left of the paint
    c = mix(c, rgb("4b4a3b"), joint * 0.7)
    c = mix(c, rgb("66814a"), smoothstep(0.66, 0.95, noise(rng, 2, 20) + 0.25 * low) * 0.45)
    return c, h, 0.86 - 0.08 * wear, 7.0


def field(rng, size, low, high, slope):
    """Tileable waves of many directions, with wave lengths between size / high and size / low."""
    f = np.fft.fftfreq(size, 1 / size)
    r = np.hypot(f[:, None], f[None])
    amp = np.where((r >= low) & (r <= high), np.maximum(r, 1) ** slope, 0)
    h = np.fft.ifft2(np.fft.fft2(rng.standard_normal((size, size))) * amp).real
    return h / h.std()


def waves(out):
    """rg slope, b light gathered by the waves, a foam."""
    size = 512
    rng = np.random.default_rng(8)
    h = field(rng, size, 2, 40, -1.7)
    dy, dx = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) / 2, (np.roll(h, -1, 1) - np.roll(h, 1, 1)) / 2
    top = np.percentile(np.hypot(dx, dy), 99.7) * 2
    # Lets parallel rays through the surface, bends them, and counts where they arrive
    c = field(rng, size, 2, 9, -1.4)
    fine = 4
    grid = np.arange(size * fine) / fine
    gy, gx = np.meshgrid(grid, grid, indexing="ij")
    cy, cx = (np.roll(c, -1, 0) - np.roll(c, 1, 0)) / 2, (np.roll(c, -1, 1) - np.roll(c, 1, 1)) / 2
    bend = 170
    px = gx + bend * map_coordinates(cx, [gy, gx], order=1, mode="wrap")
    py = gy + bend * map_coordinates(cy, [gy, gx], order=1, mode="wrap")
    light, _, _ = np.histogram2d((py % size).ravel(), (px % size).ravel(), bins=size, range=((0, size), (0, size)))
    light = gaussian_filter(light / fine ** 2, 0.8, mode="wrap")
    light = np.clip(light / 5.0, 0, 1) ** 0.8
    foam = np.abs(field(rng, size, 5, 60, -1.0))
    foam = np.clip(1 - gaussian_filter(foam, 0.7, mode="wrap") * 0.75, 0, 1)
    image = np.stack([0.5 + dx / top, 0.5 + dy / top, light, foam], -1)
    Image.fromarray((np.clip(image, 0, 1) * 255 + 0.5).astype(np.uint8)).save(out / "Waves.png")


def main():
    out = Path(sys.argv[1]) / "Textures" / "Temple"
    out.mkdir(parents=True, exist_ok=True)
    mine = {"Limestone": limestone, "Stone": stone, "Floor": floor, "Tile": tile, "Carved": carved}
    SURFACES.update(mine)
    names = sys.argv[2:] or [*mine, "Waves"]
    for name in names:
        print("wrote", waves(out) or name if name == "Waves" else build((name, out)))


if __name__ == "__main__":
    main()
