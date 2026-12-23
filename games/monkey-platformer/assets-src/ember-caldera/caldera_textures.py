"""Generates the tileable surfaces of Ember Caldera: ash, cinder, sulphur, basalt, and the noise that lava flows with.

Usage: python caldera_textures.py <resources directory of the platformer>
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import SURFACES, blur, build, cells, grid, mix, noise, normalize, ramp, rgb, smoothstep  # noqa: E402


def ash(rng):
    """Soft grey-violet drifts with a fine grain and a few cinders."""
    soft = noise(rng, 1, 14, 1.5)
    grain = noise(rng, 90, 340, 0.0)
    x, y = grid()
    drift = (0.5 + 0.5 * np.sin(2 * np.pi * (6 * y - 2 * x + 2.2 * noise(rng, 1, 4, 1.6)))) ** 1.6
    h = 0.5 * soft + 0.35 * drift + 0.15 * grain
    d, _, i = cells(rng, 900)
    pebble = (rng.random(900)[i] > 0.82) * smoothstep(0.32, 0.12, d)
    c = ramp(0.5 * soft + 0.3 * drift + 0.2 * grain, "4a4350", "6a6069", "8d8285")
    c = mix(c, rgb("352c30"), pebble * 0.8)
    return c, h + 0.35 * pebble, 0.96 - 0.05 * soft, 2.8


def cinder(rng):
    """Loose, rusty red slag."""
    warp = [(noise(rng, 3, 24) - 0.5) * 0.03 for _ in range(2)]
    d1, d2, i = cells(rng, 1300, warp)
    e1, _, j = cells(rng, 5200)
    size = rng.random(1300)[i]
    stone = smoothstep(0.0, 0.35, d2 - d1) ** 0.6 * (0.45 + 0.55 * size)
    holes = smoothstep(0.22, 0.05, e1) * (rng.random(5200)[j] > 0.5)
    h = 0.8 * stone - 0.25 * holes + 0.2 * noise(rng, 20, 160, 0.8)
    c = ramp(0.55 * size + 0.45 * noise(rng, 2, 30), "3a201c", "6b3327", "96503a")
    c = mix(rgb("1f1416"), c, 0.25 + 0.75 * stone)
    return c, h, 0.95 - 0.1 * size, 6.0


def sulphur(rng):
    """Yellow crust that grew in rosettes around hot vents."""
    warp = [(noise(rng, 2, 20, 1.3) - 0.5) * 0.06 for _ in range(2)]
    d1, d2, i = cells(rng, 150, warp)
    rings = 0.5 + 0.5 * np.cos(2 * np.pi * d1 * 5)
    fine = noise(rng, 30, 220, 0.6)
    h = 0.45 * (1 - d1) + 0.22 * rings + 0.2 * fine + 0.2 * smoothstep(0, 0.12, d2 - d1)
    c = ramp(0.45 * (1 - d1) + 0.3 * fine + 0.25 * rng.random(150)[i], "8a5a1f", "c99a35", "ead27a")
    c = mix(c, rgb("b5562a"), smoothstep(0.62, 0.9, noise(rng, 2, 10)) * 0.55)
    return c, h, 0.86 - 0.15 * fine, 4.0


def basalt(rng):
    """A cliff of upright columns: rounded faces, thin shadows between them, and level cracks that differ per column."""
    x, y = grid()
    count = 9
    width = rng.uniform(0.7, 1.3, count)
    edges = np.concatenate([[0], np.cumsum(width) / width.sum()])
    u = (x + (noise(rng, 1, 5, 1.6, (0.3, 1.0)) - 0.5) * 0.035) % 1
    i = np.clip(np.searchsorted(edges, u.ravel(), side="right") - 1, 0, count - 1).reshape(u.shape)
    t = (u - edges[i]) / (edges[i + 1] - edges[i])
    # Three flat faces per column catch the light differently
    face = np.minimum((t * 3).astype(int), 2)
    bulge = np.choose(face, [t * 3, np.ones_like(t), (1 - t) * 3])
    seam = smoothstep(0.0, 0.07, np.minimum(t, 1 - t))
    level = np.zeros_like(x)
    crack = np.ones_like(x)
    wobble = (noise(rng, 3, 30, 1.0) - 0.5) * 0.02
    for k in range(count):
        cuts = np.sort(rng.random(rng.integers(3, 6)))
        d = np.abs((y + wobble)[..., None] - cuts)
        d = np.minimum(d, 1 - d).min(-1)
        block = np.searchsorted(cuts, y.ravel()).reshape(y.shape) % len(cuts)
        level = np.where(i == k, rng.random(len(cuts))[block], level)
        crack = np.where(i == k, smoothstep(0.0, 0.009, d), crack)
    rough = noise(rng, 6, 200, 0.9)
    broad = noise(rng, 1, 7, 1.4)
    h = (0.55 * bulge + 0.12 * level + 0.22 * rough + 0.11) * seam * (0.55 + 0.45 * crack)
    c = ramp(0.30 * level + 0.40 * rough + 0.30 * broad, "24262f", "3b3f4b", "5d626d")
    c = c * (0.86 + 0.07 * face)[..., None]
    c = mix(rgb("101118"), c, seam * (0.4 + 0.6 * crack))
    c = mix(c, rgb("6d4534"), smoothstep(0.66, 0.95, noise(rng, 2, 14)) * 0.4)
    return c, h, 0.84 - 0.18 * level, 5.0


def basalt_top(rng):
    """The worn end of a column: pores, fine cracks and a little ash."""
    rough = noise(rng, 5, 200, 0.9)
    broad = noise(rng, 1, 8, 1.5)
    p, _, j = cells(rng, 3600)
    pores = smoothstep(0.26, 0.08, p) * (rng.random(3600)[j] > 0.6)
    warp = [(noise(rng, 2, 18, 1.2) - 0.5) * 0.12 for _ in range(2)]
    d1, d2, _ = cells(rng, 40, warp)
    crack = smoothstep(0.0, 0.035, d2 - d1)
    h = 0.5 * rough + 0.3 * broad + 0.2 * crack - 0.22 * pores
    c = ramp(0.55 * rough + 0.45 * broad, "343742", "4f535f", "787b85")
    c = mix(rgb("1d1e27"), c, 0.35 + 0.65 * crack)
    c = mix(c, rgb("1d1e27"), pores * 0.6)
    return c, h, 0.80 - 0.12 * broad, 3.6


def lava_noise(out):
    """r plates (distance to the nearest crack), g flow, b slow glow, a fine grain. All of them tile."""
    rng = np.random.default_rng(41)
    warp = [(noise(rng, 2, 12, 1.3) - 0.5) * 0.10 for _ in range(2)]
    d1, d2, _ = cells(rng, 46, warp)
    f1, f2, _ = cells(rng, 260, warp)
    plates = np.minimum((d2 - d1) * 1.15, 0.25 + (f2 - f1) * 1.4)
    flow = normalize(noise(rng, 2, 40, 1.4) * 0.7 + 0.3 * (1 - cells(rng, 160, warp)[0]))
    image = np.stack([np.clip(plates, 0, 1), flow, noise(rng, 1, 6, 1.5), noise(rng, 24, 160, 0.7)], -1)
    Image.fromarray((image * 255 + 0.5).astype(np.uint8)).resize((512, 512), Image.BOX).save(out / "LavaNoise.png")


def main():
    out = Path(sys.argv[1]) / "Textures" / "Caldera"
    out.mkdir(parents=True, exist_ok=True)
    mine = {"Ash": ash, "Cinder": cinder, "Sulphur": sulphur, "Basalt": basalt, "BasaltTop": basalt_top}
    SURFACES.update(mine)
    for name in mine:
        print("wrote", build((name, out)))
    lava_noise(out)
    print("wrote LavaNoise")


if __name__ == "__main__":
    main()
