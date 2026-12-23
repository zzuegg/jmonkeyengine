"""Draws the pictures of the airship circus: python textures.py. Needs numpy and pillow."""
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/Textures/Circus"


def swirl(size=512, fine=2):
    """What glows inside a hat: arms that wind into the middle, white, so that the material gives them a color."""
    n = size * fine
    a = (np.arange(n) + .5) / n * 2 - 1
    x, y = np.meshgrid(a, -a)
    r, t = np.hypot(x, y), np.arctan2(y, x)
    arms = .5 + .5 * np.sin(5 * t + 9 * np.log(r + .06))
    light = .10 + .75 * arms ** 3 * np.clip(r * 2.2, 0, 1) + 1.1 * np.exp(-(r / .16) ** 2)
    light *= np.clip((1.02 - r) * 8, .35, 1)
    light = light.reshape(size, fine, size, fine).mean((1, 3))
    Image.fromarray(np.round(np.clip(light, 0, 1) * 255).astype(np.uint8)).convert("RGB").save(OUT / "Swirl.png")


def satin(size=1024):
    """The lining of the baron's hat: plum satin with stars, the same after every edge."""
    rng = np.random.default_rng(3)
    a = (np.arange(size) + .5) / size
    x, y = np.meshgrid(a, a)
    fold = .5 + .5 * np.sin(2 * np.pi * (8 * x + .35 * np.sin(2 * np.pi * y) + .2 * np.sin(4 * np.pi * (y + x))))
    base = np.array([.13, .035, .19]) * (.55 + .9 * fold[..., None] ** 2)
    glow = np.zeros((size, size))
    for k in range(46):
        cx, cy, big = rng.random(), rng.random(), rng.uniform(.010, .026)
        dx, dy = (x - cx + .5) % 1 - .5, (y - cy + .5) % 1 - .5
        t, r = np.arctan2(dy, dx) + rng.uniform(0, 6), np.hypot(dx, dy)
        edge = big * (.62 + .38 * np.cos(5 * t))
        glow = np.maximum(glow, np.clip((edge - r) * size * .8, 0, 1))
    soft = gaussian_filter(glow, 6, mode="wrap")
    color = base + glow[..., None] * np.array([.95, .70, .28]) + soft[..., None] * np.array([.30, .16, .10])
    Image.fromarray(np.round(np.clip(color, 0, 1) ** (1 / 2.2) * 255).astype(np.uint8)).save(OUT / "Satin.png")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    swirl()
    satin()
