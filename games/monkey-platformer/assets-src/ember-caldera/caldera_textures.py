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
    """Dark blue-grey rock with long vertical joints, pores and rusty stains."""
    warp = [(noise(rng, 2, 10, 1.4) - 0.5) * 0.05 for _ in range(2)]
    d1, d2, i = cells(rng, 90, warp, (1, 3.2))
    joint = smoothstep(0.01, 0.13, d2 - d1)
    rough = noise(rng, 6, 180, 0.9)
    p, _, j = cells(rng, 4200)
    pores = smoothstep(0.24, 0.08, p) * (rng.random(4200)[j] > 0.62)
    level = blur(rng.random(90)[i], 2)
    h = joint * (0.55 + 0.25 * level) + 0.28 * rough - 0.22 * pores
    c = ramp(0.4 * level + 0.6 * rough, "23262f", "3a3f4a", "5b606a")
    c = mix(rgb("14151b"), c, 0.3 + 0.7 * joint)
    c = mix(c, rgb("6a4030"), smoothstep(0.62, 0.92, noise(rng, 2, 16)) * 0.45)
    return c, h, 0.82 - 0.22 * level + 0.1 * pores, 5.5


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
    mine = {"Ash": ash, "Cinder": cinder, "Sulphur": sulphur, "Basalt": basalt}
    SURFACES.update(mine)
    for name in mine:
        print("wrote", build((name, out)))
    lava_noise(out)
    print("wrote LavaNoise")


if __name__ == "__main__":
    main()
