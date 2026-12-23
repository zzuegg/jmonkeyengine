"""Textures for particles: python effects.py"""
import os
import numpy as np
from PIL import Image
from scipy import ndimage

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/Effects")
os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(1)
N = 128
y, x = (np.mgrid[0:N, 0:N] + .5) / N * 2 - 1
r, a = np.hypot(x, y), np.arctan2(y, x)


def save(name, rgb, alpha):
    im = np.concatenate([np.broadcast_to(rgb, (N, N, 3)), alpha[..., None]], 2)
    Image.fromarray((np.clip(im, 0, 1) * 255 + .5).astype("uint8")).save(os.path.join(OUT, name + ".png"))


def noise(size):
    n = ndimage.gaussian_filter(rng.standard_normal((N, N)), size)
    return n / n.std()


def puff():
    blobs = np.full((N, N), 9.)
    for i in range(9):
        t = i * 2 * np.pi / 8
        c = (0, 0, .52) if i == 8 else (np.cos(t) * .42, np.sin(t) * .42, .34 + .10 * rng.random())
        blobs = np.minimum(blobs, np.hypot(x - c[0], y - c[1]) - c[2])
    shade = .82 + .18 * np.clip(.5 - (y + .3 * x) * .7, 0, 1)
    save("puff", np.repeat(shade[..., None], 3, 2), 
         ndimage.gaussian_filter(np.clip(-blobs / .30, 0, 1), 3) * (.72 + .28 * np.clip(noise(9) * .5 + .5, 0, 1)))


def spark():
    star = np.maximum(np.exp(-np.abs(x) * 26) * np.exp(-np.abs(y) * 3.2), np.exp(-np.abs(y) * 26) * np.exp(-np.abs(x) * 3.2))
    save("spark", np.ones(3), np.clip(star + np.exp(-r * r * 22), 0, 1) * np.clip((1 - r) * 4, 0, 1))


def flame():
    d = np.hypot(x * (1.25 + .75 * -y), y * .95 + .05) + noise(7) * .045
    save("flame", np.ones(3), np.clip((.78 - d) / .5, 0, 1) ** 1.3)


def ring():
    save("ring", np.ones(3), np.exp(-((r - .80) / .07) ** 2) + .25 * np.clip(r / .8, 0, 1) ** 3 * (r < .8))


def shadow():
    save("blob", np.zeros(3), np.clip(1 - r, 0, 1) ** 1.2 * .75)


for f in (puff, spark, flame, ring, shadow):
    f()
