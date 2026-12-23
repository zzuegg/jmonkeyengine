"""Generates the tileable surfaces of Frostcap Springs: snow, sinter, trodden ice, slate and clear ice.

Usage: python frost_textures.py <resources directory of the platformer>
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import RESOLUTION, SURFACES, build, cells, grid, mix, noise, rgb, smoothstep  # noqa: E402
from textures import ramp as full_ramp  # noqa: E402


def ramp(t, *colors):
    return full_ramp(np.clip(t, 0, 0.9999), *colors)


def snow(rng):
    """Soft drifts with a powdery grain. Nearly white, so that light and shadow give it its color."""
    soft = noise(rng, 1, 10, 1.6)
    crumbs = noise(rng, 40, 200, 0.5)
    x, y = grid()
    wind = 0.5 + 0.5 * np.sin(2 * np.pi * (7 * y + 2 * x + 1.6 * noise(rng, 1, 5, 1.5)))
    h = 0.62 * soft + 0.16 * wind ** 1.5 + 0.16 * crumbs
    c = ramp(0.6 * soft + 0.25 * wind + 0.15 * crumbs, "c9d9ec", "e4edf7", "f6f9fc")
    return c, h, 0.86 - 0.12 * crumbs, 1.7


def sinter(rng):
    """Mineral crust of a hot spring: little terraces with pale rims, cream with stains of rust and algae."""
    level = noise(rng, 1, 7, 1.7)
    level = level + 0.05 * (noise(rng, 8, 40, 0.8) - 0.5)
    steps = level * 9
    t = steps % 1
    rim = smoothstep(0.72, 0.94, t) * smoothstep(1.0, 0.96, t)
    fine = noise(rng, 30, 220, 0.6)
    h = 0.75 * (np.floor(steps) + smoothstep(0.75, 1, t)) / 9 + 0.10 * rim + 0.12 * fine
    c = ramp(0.75 * level + 0.25 * fine, "8a7f74", "b5a797", "d3c8b8")
    c = mix(c, rgb("c07f4a"), 0.55 * smoothstep(0.50, 0.85, noise(rng, 2, 11)))
    c = mix(c, rgb("f3ece0"), 0.55 * rim)
    c = mix(c, rgb("6f9f93"), 0.45 * smoothstep(0.55, 0.9, noise(rng, 2, 9)))
    return c, h, 0.72 - 0.25 * (1 - rim) * fine, 3.2


def icy(rng):
    """Snow that trays and paws have polished: pale blue, with long scratches."""
    soft = noise(rng, 1, 9, 1.5)
    scratch = noise(rng, 10, 160, 0.4, (6.0, 0.25))
    frost = smoothstep(0.45, 0.8, noise(rng, 3, 60, 1.0))
    h = 0.5 * soft + 0.25 * scratch + 0.25 * frost
    c = ramp(0.6 * soft + 0.4 * scratch, "8fb7da", "b3d2ea", "d6e8f5")
    c = mix(c, rgb("eef5fb"), 0.6 * frost)
    return c, h, 0.26 + 0.42 * frost, 1.4


def slate(rng):
    """A cliff of tilted, blue-grey beds with frost in its cracks."""
    x, y = grid()
    bend = (noise(rng, 1, 6, 1.6) - 0.5) * 0.10
    v = (y + bend) * 11
    bed = np.floor(v).astype(int) % 11
    t = v % 1
    tone = rng.random(11)[bed]
    seam = smoothstep(0.0, 0.10, t) * smoothstep(1.0, 0.93, t)
    warp = [(noise(rng, 2, 16, 1.2) - 0.5) * 0.08 for _ in range(2)]
    d1, d2, i = cells(rng, 90, warp, (1.0, 0.45))
    joint = smoothstep(0.0, 0.06, d2 - d1)
    rough = noise(rng, 5, 180, 0.9)
    h = (0.35 * tone + 0.25 * rng.random(90)[i] + 0.28 * rough + 0.12) * (0.35 + 0.65 * seam) * (0.6 + 0.4 * joint)
    c = ramp(0.35 * tone + 0.40 * rough + 0.25 * rng.random(90)[i], "39424f", "566273", "7e8a98")
    c = mix(rgb("222934"), c, (0.35 + 0.65 * seam) * (0.55 + 0.45 * joint))
    c = mix(c, rgb("c3d4e4"), 0.55 * smoothstep(0.62, 0.95, noise(rng, 3, 40, 1.1)) * smoothstep(0.35, 0.8, t))
    return c, h, 0.88 - 0.2 * tone, 4.6


def clear_ice(rng):
    """Blue ice with white fractures and trapped air."""
    warp = [(noise(rng, 2, 14, 1.3) - 0.5) * 0.16 for _ in range(2)]
    d1, d2, _ = cells(rng, 26, warp)
    crack = smoothstep(0.045, 0.0, d2 - d1)
    e1, e2, _ = cells(rng, 120, warp)
    fine = smoothstep(0.05, 0.0, e2 - e1) * smoothstep(0.45, 0.75, noise(rng, 2, 9))
    deep = noise(rng, 1, 8, 1.5)
    b, _, j = cells(rng, 1500)
    air = smoothstep(0.24, 0.10, b) * (rng.random(1500)[j] > 0.72) * smoothstep(0.4, 0.7, deep)
    h = 0.5 + 0.3 * deep - 0.4 * crack - 0.2 * fine
    c = ramp(deep, "3f86b8", "6fb4d8", "a9dcee")
    c = mix(c, rgb("eaf7fd"), np.clip(0.75 * crack + 0.5 * fine + 0.5 * air, 0, 1))
    return c, h, 0.10 + 0.35 * crack + 0.1 * fine, 1.6


def main():
    out = Path(sys.argv[1]) / "Textures" / "Frost"
    out.mkdir(parents=True, exist_ok=True)
    mine = {"Snow": snow, "Sinter": sinter, "Icy": icy, "Slate": slate, "ClearIce": clear_ice}
    SURFACES.update(mine)
    RESOLUTION.update({"ClearIce": 512, "Icy": 512})
    for name in mine:
        print("wrote", build((name, out)))


if __name__ == "__main__":
    main()
