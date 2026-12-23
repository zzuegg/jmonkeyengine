"""Textures that only the creatures have. All of them tile, except the flame, which runs from its root (V = 0) to its tip."""
import os
import numpy as np
from scipy import ndimage
from scipy.spatial import cKDTree
import creature                                                                       # noqa: F401  finds ../monkey
import textures
from textures import mix3, noise, normal_map, save


def cells(n, count, seed):
    """Distance to the border between irregular cells, and the number of the cell."""
    r = np.random.default_rng(seed)
    p = r.random((count, 2))
    for _ in range(4):
        d, i = cKDTree(p, boxsize=1).query(p, 4)
        v = p[:, None] - p[i[:, 1:]]
        v -= np.round(v)
        p = (p + (v / (d[:, 1:, None] + 1e-6) * np.maximum(0, .8 / np.sqrt(count) - d[:, 1:, None])).sum(1) * .3) % 1
    y, x = (np.mgrid[0:n, 0:n] + .5) / n
    q = np.stack([x + .020 * noise(n, 14), y + .020 * noise(n, 14)], -1) % 1
    d, i = cKDTree(p, boxsize=1).query(q.reshape(-1, 2), 2)
    return ((d[:, 1] - d[:, 0]) * np.sqrt(count)).reshape(n, n), i[:, 0].reshape(n, n)


def ember(n=512):
    """Crusts of cooled lava with the heat between them: color, normals, light."""
    edge, cell = cells(n, 46, 4)
    crust = np.clip((edge - .10) / .16, 0, 1)
    tone = .80 + .16 * crust + .05 * np.random.default_rng(1).standard_normal(46)[cell] + .03 * noise(n, 2)
    color = mix3((1.0, .80, .62), (1, 1, 1), crust) * tone[..., None]
    height = ndimage.gaussian_filter(crust, 2, mode="wrap") * 3 + .25 * noise(n, 3)
    heat = np.clip(1 - edge / .15, 0, 1) ** 1.1
    halo = ndimage.gaussian_filter(heat, n / 45, mode="wrap")
    light = np.clip(heat[..., None] * (1.0, .50, .09) + halo[..., None] * (.75, .15, .015) + (.13, .018, .002), 0, 1)
    return color, normal_map(height, .55), light


def ice(n=512):
    """Packed snow with facets of ice."""
    edge, cell = cells(n, 60, 9)
    facet = np.random.default_rng(2).standard_normal((60, 2))[cell]
    y, x = np.mgrid[0:n, 0:n] / n
    sparkle = np.clip(noise(n, .9) - 2.6, 0, 1)
    tone = .92 + .035 * facet[..., 0] - .05 * np.clip(1 - edge / .10, 0, 1) + .02 * noise(n, 5) + .25 * sparkle
    height = 2.0 * np.clip(edge / .25, 0, 1) + .12 * noise(n, 3)
    return np.stack([tone * .985, tone, tone * 1.015], -1), normal_map(height, .32)


def flame(n=128):
    v, u = (np.mgrid[0:n, 0:n] + .5) / n
    wave = .05 * np.sin(u * 4 * np.pi) + .03 * np.sin(u * 10 * np.pi + 1)
    t = np.clip(v + wave, 0, 1)[..., None]
    stops = [(.0, (1.0, .30, .03)), (.25, (1.0, .55, .06)), (.55, (1.0, .80, .22)), (.80, (1.0, .52, .06)), (1.0, (.85, .14, .02))]
    return np.stack([np.interp(t[..., 0], [s[0] for s in stops], [s[1][c] for s in stops]) for c in range(3)], -1)


def candy(n=128):
    """Red and cream bands along V with a thin golden line between them."""
    y = (np.arange(n) + .5) / n
    edge = lambda a: np.clip((np.abs((y - a + .5) % 1 - .5) - .030) * n / 1.5 + .5, 0, 1)
    c = mix3((.965, .905, .77), (.765, .125, .185), np.clip((.25 - np.abs(y - .5)) * n / 1.5 + .5, 0, 1))
    for a in (.25, .75):
        c = mix3((.886, .675, .27), c, edge(a))
    return np.repeat(c[:, None], 16, 1)


def harlequin(n=256):
    """Tall diamonds in red and cream, with golden dots where they meet."""
    y, x = (np.mgrid[0:n, 0:n] + .5) / n
    d = np.abs(x - .5) + np.abs(y - .5) - .5
    c = mix3((.765, .125, .185), (.965, .905, .77), np.clip(d * n / 1.5 + .5, 0, 1))
    r = np.minimum(np.hypot((x + .5) % 1 - .5, y - .5), np.hypot(x - .5, (y + .5) % 1 - .5))
    return mix3((.886, .675, .27), c, np.clip((r - .075) * n / 1.5 + .5, 0, 1))


def hearts(n=256):
    """The underwear of a boss."""
    y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2
    odd = np.floor(y) % 2 * .5
    u, v = ((x + odd) % 1 - .5) * 3.1, (.46 - y % 1) * 3.1
    d = (u * u + v * v - .55) ** 3 - u * u * v ** 3 * 1.6
    return mix3((.86, .16, .26), (.97, .95, .90), np.clip(d * 40 + .5, 0, 1))


def write(out):
    os.makedirs(out, exist_ok=True)
    textures.rng = np.random.default_rng(21)
    color, normal, light = ember()
    for name, image in (("ember_color", color), ("ember_normal", normal), ("ember_light", light), ("flame_light", flame()), ("candy_color", candy()), ("harlequin_color", harlequin()), ("hearts_color", hearts())):
        save(os.path.join(out, name + ".png"), image)
    color, normal = ice()
    save(os.path.join(out, "ice_color.png"), color)
    save(os.path.join(out, "ice_normal.png"), normal)
