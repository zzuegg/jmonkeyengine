"""Generates the surfaces of Shifting Dunes with the tools of the shared nature textures.

Usage: python dune_textures.py <resources directory of the platformer>
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
import textures as t  # noqa: E402


def dune_sand(rng):
    """Fine wind ripples that fork and fade, in a warm apricot."""
    x, y = t.grid()
    bend = t.noise(rng, 1, 6, 1.5)
    phase = 30 * y + 3 * x + 1.7 * bend
    ripple = (phase % 1)
    ripple = np.where(ripple < 0.7, ripple / 0.7, (1 - ripple) / 0.3)  # steep on the lee side
    ripple = t.blur(ripple, 2.0) * t.smoothstep(0.30, 0.75, t.noise(rng, 2, 6, 1.2))
    grain = t.noise(rng, 120, 360, 0.0)
    soft = t.noise(rng, 2, 20, 1.3)
    h = 0.26 * ripple + 0.50 * soft + 0.14 * grain
    c = t.ramp(0.62 * soft + 0.10 * ripple + 0.28 * grain, "c98d4c", "e2ae68", "f3cd90")
    return c, h, 0.95 - 0.08 * soft, 2.4


def red_rock(rng):
    """Layers of soft and hard sandstone, carved by the wind."""
    y = t.grid()[1]
    warp = t.noise(rng, 1, 7, 1.5)
    level = (y * 13 + 1.5 * warp) % 13
    band = level.astype(int)
    hard = rng.random(13)
    at = level % 1
    ledge = t.smoothstep(0.0, 0.10, at) * t.smoothstep(1.0, 0.72, at)
    d1, d2, i = t.cells(rng, 90, [(t.noise(rng, 2, 12, 1.4) - 0.5) * 0.08 for _ in range(2)], (1, 2.4))
    crack = 1 - (1 - t.smoothstep(0.02, 0.14, d2 - d1)) * t.smoothstep(0.4, 0.7, t.noise(rng, 2, 8))
    fine = 0.5 + 0.5 * np.sin(2 * np.pi * (y * 61 + 5 * warp))
    rough = t.noise(rng, 8, 160, 1.0)
    h = (0.34 * hard[band] + 0.30 * ledge + 0.10 * fine + 0.18 * rough + 0.08 * rng.random(90)[i]) * (0.5 + 0.5 * crack)
    tone = 0.42 * hard[band] + 0.18 * ledge + 0.16 * fine + 0.24 * rough
    c = t.ramp(tone, "7a3522", "a8512f", "c97545", "e0a26c")
    c = t.mix(t.rgb("5a2719"), c, 0.35 + 0.65 * crack * (0.55 + 0.45 * ledge))
    return c, h, 0.92 - 0.1 * hard[band], 6.5


def pale_stone(rng):
    """Big, closely fitted blocks of pale sandstone, polished by sand."""
    x, y = t.grid()
    rows, cols = 3, 2
    wx, wy = [(t.noise(rng, 2, 14, 1.3) - 0.5) * 0.008 for _ in range(2)]
    v = ((y + wy) * rows) % rows
    r = v.astype(int)
    u = ((x + wx) * cols + np.array([0.0, 0.42, 0.71])[r]) % cols
    i = r * cols + u.astype(int)
    fu, fv = np.minimum(u % 1, 1 - u % 1) / cols, np.minimum(v % 1, 1 - v % 1) / rows
    block = t.smoothstep(0.001, 0.010, np.minimum(fu, fv))
    chips = t.smoothstep(0.70, 0.92, t.noise(rng, 10, 60, 0.9)) * t.smoothstep(0.05, 0.0, np.minimum(fu, fv))
    wear = t.noise(rng, 3, 140, 1.1)
    layers = 0.5 + 0.5 * np.sin(2 * np.pi * (y * 40 + 2.0 * t.noise(rng, 1, 6, 1.5)))
    h = block * (0.70 + 0.07 * rng.random(rows * cols)[i] + 0.15 * wear + 0.04 * layers) * (1 - 0.35 * chips)
    c = t.ramp(0.45 * wear + 0.35 * rng.random(rows * cols)[i] + 0.2 * layers, "c79a68", "dfba87", "f0d8ab")
    c = t.mix(t.rgb("8a6442"), c, 0.25 + 0.75 * block * (1 - 0.5 * chips))
    return c, h, 0.82 - 0.14 * block * wear, 5.0


t.SURFACES = {"DuneSand": dune_sand, "RedRock": red_rock, "PaleStone": pale_stone}

if __name__ == "__main__":
    out = Path(sys.argv[1]) / "Textures" / "Dunes"
    out.mkdir(parents=True, exist_ok=True)
    for name in sys.argv[2:] or t.SURFACES:
        print("wrote", t.build((name, out)))
