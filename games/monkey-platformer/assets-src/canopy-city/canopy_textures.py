"""Generates the tileable surfaces of Canopy City: moss, honeycomb and a woven rug.

Usage: python canopy_textures.py <resources directory of the platformer>
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import RESOLUTION, SIZE, SURFACES, blur, build, cells, grid, mix, noise, ramp, rgb, smoothstep, strokes  # noqa: E402


def moss(rng):
    """Cushions of moss, made of short curly threads."""
    warp = [(noise(rng, 3, 24) - 0.5) * 0.05 for _ in range(2)]
    d1, d2, i = cells(rng, 90, warp)
    cushion = np.clip(1 - 0.8 * d1 ** 2, 0, 1) * (0.6 + 0.4 * smoothstep(0, 0.6, d2 - d1))
    thread, ident, _ = strokes(rng, 14000, 0.03, 0.0026, 0, 2.0, 2.0)
    h = 0.45 * cushion + 0.55 * blur(thread, 0.8)
    c = ramp(0.22 * cushion + 0.40 * thread + 0.20 * ident + 0.18 * noise(rng, 1, 6), "24401a", "44702a", "76a03c", "a9c65a")
    c = mix(c, rgb("c7b65c"), smoothstep(0.93, 0.99, ident) * 0.4)
    return c, h, 0.96 - 0.1 * thread, 4.0


def comb(rng):
    """Six-sided cells of wax, most of them full of honey."""
    x, y = grid()
    across, rows = 8, 10                                       # rows is even, so that the pattern repeats
    v = y * rows
    best = np.full((SIZE, SIZE), 9.0)
    second = best.copy()
    ident = np.zeros((SIZE, SIZE), int)
    for r in range(-1, rows + 1):
        for s in (-1, 0, 1):
            u = (x * across - 0.5 * (r % 2) + s * 0) % 1 - 0.5
            column = np.floor(x * across - 0.5 * (r % 2)).astype(int) % across
            d = np.hypot(u, (v - r - 0.5) * (across / rows))
            closer = d < best
            second = np.where(closer, best, np.minimum(second, np.where(d > best + 1e-9, d, 9)))
            ident = np.where(closer, (r % rows) * across + column, ident)
            best = np.minimum(best, d)
    wall = 1 - smoothstep(0.36, 0.46, best + 0.02 * (noise(rng, 6, 60) - 0.5))
    full = rng.random(across * rows)[ident] > 0.3
    dome = np.clip(1 - (best / 0.42) ** 2, 0, 1) * full
    h = 0.75 * (1 - wall) + 0.35 * dome
    c = mix(rgb("e0a347"), mix(rgb("6e3510"), ramp(0.3 + 0.6 * dome, "a8590f", "e28d1c", "ffc04a"), full * 1.0), wall)
    return c, h, 0.62 - 0.42 * wall * full, 5.0


def honey(rng):
    """Thick honey: slow swirls that are light where it is thin and dark where it is deep, and a few bubbles."""
    streaks = 1 - np.abs(2 * noise(rng, 2, 9, 0.4) - 1)        # thin lines of light, as if it had flowed there
    swirl = np.clip(0.75 * noise(rng, 1, 4) + 0.45 * smoothstep(0.80, 1.0, streaks) - 0.05, 0, 1)
    swirl = blur(swirl, 5)
    d1, d2, i = cells(rng, 46)
    size = rng.random(4096)[i % 4096]
    bubble = np.clip(1 - (d1 / (0.06 + 0.12 * size)) ** 2, 0, 1) * (size > 0.6) * smoothstep(0.0, 0.05, d2 - d1)
    h = 0.55 * swirl + 0.35 * np.sqrt(bubble)
    c = ramp(0.15 + 0.7 * swirl, "8f3f05", "cf7408", "f0a21c")
    c = mix(c, rgb("ffd070"), smoothstep(0.0, 0.5, bubble) * (1 - smoothstep(0.6, 1.0, bubble)) * 0.7)
    return np.clip(c, 0, 1), h, 0.10 + 0.10 * swirl, 1.6


def rug(rng):
    """A woven rug with stripes and diamonds. V goes along the threads."""
    x, y = grid()
    zigzag = np.abs(((x * 8) % 1) - 0.5) * 2
    stripe = (y * 8 + 0.35 * zigzag) % 4
    c = ramp(stripe / 4 * 0, "9c3126", "9c3126")
    for start, end, color in ((0.0, 0.9, "a8382a"), (0.9, 1.2, "f0dcae"), (1.2, 2.1, "2f6f72"), (2.1, 2.4, "f0b64a"), (2.4, 3.6, "7d2430"), (3.6, 4.0, "f0dcae")):
        c = mix(c, rgb(color), ((stripe >= start) & (stripe < end)) * 1.0)
    weave = (0.5 + 0.5 * np.sin(2 * np.pi * 96 * x)) * 0.5 + (0.5 + 0.5 * np.sin(2 * np.pi * 96 * y)) * 0.5
    fibre = noise(rng, 40, 300, 0.3)
    c = c * (0.72 + 0.2 * weave + 0.16 * fibre)[..., None]
    return c, 0.7 * weave + 0.3 * fibre, np.full_like(x, 0.95), 2.0


if __name__ == "__main__":
    out = Path(sys.argv[1]) / "Textures" / "Canopy"
    out.mkdir(parents=True, exist_ok=True)
    SURFACES.clear()
    SURFACES.update(Moss=moss, Comb=comb, Rug=rug, Honey=honey)
    RESOLUTION.update(Comb=512, Rug=512)
    for name in SURFACES:
        print(build((name, out)))
