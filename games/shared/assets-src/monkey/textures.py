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


def stripes(n=256):
    """Woven cloth with broad bands along U; the dark bands take a tone that the material's vertex colors tint."""
    c, h = cloth(n)
    y = np.arange(n) / n
    band = np.clip((np.abs((y * 2) % 1 - .5) - .25) * n / 6 + .5, 0, 1)[:, None, None]
    return c * (1 - band * (1 - np.array([.16, .20, .34]))), h


def dots(n=256):
    """Woven cloth with staggered light dots on a darker ground."""
    c, h = cloth(n)
    y, x = (np.mgrid[0:n, 0:n] + .5) / n
    d = np.minimum(np.hypot((x % 1) - .25, (y % 1) - .25), np.hypot((x % 1) - .75, (y % 1) - .75))
    return c * mix3((.74, .74, .74), (1.08, 1.08, 1.08), np.clip((.13 - d) * n / 3 + .5, 0, 1)), h


def mix3(a, b, t):
    a, b = np.array(a), np.array(b)
    return a + (b - a) * t[..., None]


def strands(n=512, count=1500):
    """Fur seen from above, one channel used: the height of each hair, highest at its centre. Tiles."""
    from scipy.spatial import cKDTree
    r = np.random.default_rng(5)
    p = r.random((count, 2))
    for _ in range(12):                        # push neighbours apart, so that no bald spots appear
        d, i = cKDTree(p, boxsize=1).query(p, 7)
        v = p[:, None] - p[i[:, 1:]]
        v -= np.round(v)
        p = (p + (v / (d[:, 1:, None] + 1e-6) * np.maximum(0, .9 / np.sqrt(count) - d[:, 1:, None])).sum(1) * .35) % 1
    y, x = (np.mgrid[0:n, 0:n] + .5) / n
    d, i = cKDTree(p, boxsize=1).query(np.stack([x.ravel(), y.ravel()], 1))
    clump = noise(n, 26)
    length = (.55 + .45 * r.random(count)) * np.clip(1 + .10 * clump[(p[:, 1] * n).astype(int), (p[:, 0] * n).astype(int)], .7, 1.2)
    h = length[i] * np.clip(1.25 - (d * np.sqrt(count) / .62) ** 1.6, 0, 1)
    return h.reshape(n, n)


def leaf(n=256):
    """A leaf from its stem (V = 0) to its tip, U across it: the color, and the light in its veins."""
    v, u = (np.mgrid[0:n, 0:n] + .5) / n
    x = np.abs(u * 2 - 1)
    veins = np.clip(1 - x / (.075 * (1.15 - .75 * v)), 0, 1)
    for i in range(8):
        # side veins leave the middle at an angle and bend towards the tip
        d = np.abs(v - (.05 + .115 * i) - .14 * x ** 1.35)
        veins = np.maximum(veins, np.clip(1 - d / .013, 0, 1) * np.clip((.92 - x) / .25, 0, 1))
    veins = veins ** .8
    halo = ndimage.gaussian_filter(veins, n / 40, mode="nearest")
    ground = mix3((.50, .70, .24), (.22, .46, .19), np.clip(x * 1.1, 0, 1) ** 1.3)
    ground = mix3(ground, (.91, .64, .22), np.clip((v - .62) / .38, 0, 1) * .75) * (1 + .05 * noise(n, 3)[..., None])
    light = np.clip(veins * .95 + halo * .45, 0, 1)[..., None] * (1.0, .74, .34)
    return mix3(ground, (1.0, .92, .66), veins), light


def eye(n=512, inner=(.70, .34, .10), outer=(.36, .12, .035), iris_size=1.0, pupil_size=1.0, white_color=(.95, .94, .91)):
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
    white = np.array(white_color) * (1 - .10 * st(35, 90))[..., None]
    t = np.clip(a / (30 * iris_size), 0, 1)[..., None]
    iris = np.array(inner) * (1 - t) + np.array(outer) * t
    iris = iris * (1 + .16 * fib * st(12, 20))[..., None]
    iris = iris * (1.15 - .35 * y / .17 * -1)[..., None].clip(.6, 1.5)
    iris = iris * (1 - .75 * st(26 * iris_size, 31 * iris_size))[..., None]
    c = iris * (1 - st(31 * iris_size - .5, 31 * iris_size + 1))[..., None] + white * st(31 * iris_size - .5, 31 * iris_size + 1)[..., None]
    c = c * st(14.2 * pupil_size - .7, 14.2 * pupil_size + .8)[..., None] + np.array([.012, .008, .006]) * (1 - st(14.2 * pupil_size - .7, 14.2 * pupil_size + .8))[..., None]
    return c


def write_shared(out):
    """The detail textures that the whole cast shares."""
    for name, f in (("fur", fur), ("skin", skin), ("cloth", cloth), ("stripes", stripes), ("dots", dots)):
        c, n = f()
        save(os.path.join(out, name + "_color.png"), c)
        save(os.path.join(out, name + "_normal.png"), n)
    save(os.path.join(out, "fur_strands.png"), strands())
