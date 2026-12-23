"""Tileable detail textures. Color maps are near white, so the material's base color decides the hue."""
import os
import numpy as np
from PIL import Image
from scipy import ndimage

rng = np.random.default_rng(3)


def noise(n, sx, sy=None):
    """Tileable smooth noise, 0 mean, unit deviation."""
    a = ndimage.gaussian_filter(rng.standard_normal((n, n)), (sy or sx, sx), mode="wrap")
    return a / a.std()


def normal_map(h, strength):
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * strength
    dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * strength
    n = np.stack([-dx, dy, np.ones_like(h)], -1)          # glTF: +Y up in texture space, rows go down
    n /= np.linalg.norm(n, axis=2, keepdims=True)
    return n * .5 + .5


def save(path, a):
    Image.fromarray((np.clip(a, 0, 1) * 255 + .5).astype("uint8")).save(path)


def fur(n=512):
    """Short strands, mostly along V, bent by a slow flow so that they do not look combed by a machine."""
    strands = noise(n, .8, 7) + .5 * noise(n, 1.3, 12)
    fx, fy = noise(n, 24) * 7, noise(n, 30) * 7
    y, x = np.mgrid[0:n, 0:n]
    h = ndimage.map_coordinates(strands, [y + fy, x + fx], order=1, mode="wrap")
    clump = noise(n, 5, 14)
    tone = .86 + .085 * h + .06 * clump
    warm = np.stack([tone * 1.02, tone * .98, tone * .95], -1)
    return warm, normal_map(h * .55 + clump * .5, .30)


def skin(n=512):
    big, small = noise(n, 9), noise(n, 1.6)
    tone = .965 + .018 * big + .010 * small
    return np.stack([tone, tone * (.985 + .008 * noise(n, 14)), tone * .975], -1), normal_map(small * .6 + big * .3, .10)


def cloth(n=256):
    y, x = np.mgrid[0:n, 0:n] * (2 * np.pi * 32 / n)
    weave = np.maximum(np.sin(x) * (np.sin((x + y) / 2) > 0), np.sin(y) * (np.sin((x + y) / 2) <= 0))
    weave = ndimage.gaussian_filter(weave, 1, mode="wrap")
    tone = .90 + .07 * weave + .02 * noise(n, 6)
    return np.repeat(tone[..., None], 3, 2), normal_map(weave, .35)


def eye(n=512):
    """Looks along +Z: the centre is the pupil, distance from it is the angle from the front."""
    y, x = (np.mgrid[0:n, 0:n] + .5) / n - .5
    a = np.hypot(x, y) * 160                   # half the angle from the front axis, stretched to give a large iris
    phi = np.arctan2(y, x)
    k = np.arange(1, 60)
    amp = rng.standard_normal(len(k)) / k ** .3
    ph = rng.random(len(k)) * 2 * np.pi
    fib = sum(A * np.cos(q * phi + p) for A, q, p in zip(amp, k, ph))
    fib = fib / fib.std()
    st = lambda lo, hi: np.clip((a - lo) / (hi - lo), 0, 1) ** 2 * (3 - 2 * np.clip((a - lo) / (hi - lo), 0, 1))
    white = np.array([.95, .94, .91]) * (1 - .10 * st(35, 90))[..., None]
    t = np.clip(a / 30, 0, 1)[..., None]
    iris = np.array([.70, .34, .10]) * (1 - t) + np.array([.36, .12, .035]) * t
    iris = iris * (1 + .16 * fib * st(12, 20))[..., None]
    iris = iris * (1.15 - .35 * y / .17 * -1)[..., None].clip(.6, 1.5)
    iris = iris * (1 - .75 * st(26, 31))[..., None]
    c = iris * (1 - st(30.5, 32))[..., None] + white * st(30.5, 32)[..., None]
    c = c * st(13.5, 15)[..., None] + np.array([.012, .008, .006]) * (1 - st(13.5, 15))[..., None]
    return c


def write(out):
    for name, f in (("fur", fur), ("skin", skin), ("cloth", cloth)):
        c, n = f()
        save(os.path.join(out, name + "_color.png"), c)
        save(os.path.join(out, name + "_normal.png"), n)
    save(os.path.join(out, "eye_color.png"), eye())
