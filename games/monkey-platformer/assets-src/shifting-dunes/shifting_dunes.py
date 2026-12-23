"""Builds Shifting Dunes: a lake of light around a giant sundial, and what its shadow leads to at each time of the day.

Usage: python shifting_dunes.py <resources directory of the platformer> [--level-only]
Places are given as x (east) and s (south) and a height in metres, which are X, Z and Y in the game. Shadows fall to the
east in the morning, to the south in the middle of the course and to the west at dusk; they never fall to the north.

Markers of this world are described in DunesRules. Casters bring their model with "asset"; its "proxy" meshes are what is
solid and what the walkable shadows are made from.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter
from scipy.spatial import ConvexHull, Delaunay

import dune_props as props
from artlib import Gltf, Part, grid_faces, smooth_normals, unit, write_model
from volume import Volume, chunks, polyline_distance, smooth_min, smoothstep, waves
import nature_models as nature

START = time.time()
FLOOR = 0.5
_roll, _rough, _edge, _far = waves(11), waves(12), waves(13), waves(14)

GNOMON = 24.0
HUB = 5.6
SEA = (-55.0, 65.0, 86.0, 178.0)  # x0, x1, s0, s1 of the moving dunes
MARKET_LIGHT = (24.0, 46.0, -20.0, -6.0)
KITE_LIGHT = (24.0, 58.0, 2.0, 21.0)
ARRIVAL_LIGHT = (-18.0, 18.0, -38.0, -23.5)
WEST_PATH = [(-42, 14), (-51, 11), (-54, 0), (-55, -10), (-61, -13)]


def at(x, s, h=0.0):
    """A place in Blender coordinates."""
    return np.array([x, -s, h], float)


def box2(x, s, area, r=3.0):
    x0, x1, s0, s1 = area
    dx, ds = np.abs(x - (x0 + x1) / 2) - (x1 - x0) / 2 + r, np.abs(s - (s0 + s1) / 2) - (s1 - s0) / 2 + r
    return np.hypot(np.maximum(dx, 0), np.maximum(ds, 0)) + np.minimum(np.maximum(dx, ds), 0) - r


def shadow(day, h=1.0):
    """How far the shadow of something of the height h reaches, as x and s. The same course as in Course.java."""
    e = np.radians(60 - 44 * day)
    return np.array([np.cos(np.pi * day), np.sin(np.pi * day)]) * h / np.tan(e)


def lake_radius(x, s):
    a = np.degrees(np.arctan2(s, x))
    a = np.where(a < -90, a + 360, a)
    return np.interp(a, [-20, 25, 45, 68, 95, 112, 132, 150, 200], [15.5, 15.5, 25, 29, 29, 33, 41, 44, 45])


def great_lake(x, s):
    """Negative inside of the lake around the sundial."""
    d = np.hypot(x, s) - lake_radius(x, s) + 0.5 * _edge(x / 4, s / 4)
    return np.maximum(np.maximum(d, -6.5 - s + 0.9 * _roll(x / 7, s / 7)), -(np.hypot(x, s) - HUB))


def height(x, s):
    """The ground without caves."""
    n = 0.9 * _edge(x / 5, s / 5) + 0.35 * _rough(x / 1.7, s / 1.7)
    walk = np.min([box2(x, s, (-17, 17, -57, -8), 6), box2(x, s, (-4, 4, -12, 3)), np.hypot(x, s) - HUB - 0.5, box2(x, s, (13.5, 61, -25, 25), 5),
                   box2(x, s, (-25, 52, 25, 60), 5), box2(x, s, (-58, -38, 2, 27), 5)], 0)
    walk = walk + n * smoothstep(-1.5, 0.5, walk) * 0.8
    walk = np.minimum(walk, np.minimum(box2(x, s, (22.5, 49.5, 48, 60.9), 0.5), box2(x, s, (-11, 11, 48, 60.2), 0.5)))
    # The market and the court are not neighbours: a ridge keeps them apart.
    ridge = box2(x, s, (17, 70, 25, 33), 2) + 0.6 * n
    walk = np.maximum(walk, -ridge)
    mesa = 13.2 + 1.6 * _roll(x / 14, s / 14) + 6.5 * smoothstep(-46, -52, x)
    h = FLOOR + np.interp(walk, [0, 0.9, 2.2, 4.5, 7.5], [0, 2.6, 7.2, 10.5, 13.2]) / 13.2 * (mesa - FLOOR)
    h = h + 0.10 * _roll(x / 5, s / 5) * smoothstep(0, -3, walk)
    h = np.where((h > 0) & (h < 3) & (s > 6) & (x < 17), h + 0.0, h)

    # Terrace above the pale wall, and the way down to the sand sea
    top = box2(x, s, (23, 49, 60.9, 77), 0.4)
    way = np.interp(s, [69.5, 84, 86.3, 87.6], [9.0, 0.45, 0.35, -1.4])
    h = np.where(top < 0.5, h + (9.0 - h) * smoothstep(0.5, 0.0, top), h)
    out = smoothstep(2.0, 0.5, np.abs(x - 36) - 11) * (s > 69.5)
    h = h + (way - h) * out
    h = np.minimum(h, np.interp(s, [80, 88.5], [15.0, -1.2]) + 0.6 * n * (s < 86))

    lake = great_lake(x, s)
    bed = np.interp(lake, [-3, -0.6, 0.6, 1.4], [-3.2, -1.5, 0.35, 0.5])
    h = np.where(lake < 1.4, np.minimum(h, bed + 40 * (lake > 1.39)), h)
    for area in (ARRIVAL_LIGHT, MARKET_LIGHT, KITE_LIGHT):
        d = box2(x, s, area, 1.0 if area is ARRIVAL_LIGHT else 2.5) + 0.25 * _edge(x / 3, s / 3)
        h = np.where(d < 1.2, np.minimum(h, np.interp(d, [-3, -0.7, 0.5, 1.2], [-3.2, -1.5, 0.35, 0.5])), h)
    hub = np.hypot(x, s)
    h = np.where(hub < HUB + 1.2, np.maximum(h, np.interp(hub, [HUB - 0.5, HUB, HUB + 1.2], [FLOOR, 0.3, -3])), h)
    neck = np.maximum(np.abs(x) - 3.4, s)
    h = np.where((s < 1) & (s > -9), np.maximum(h, np.interp(neck, [-0.6, 0, 1.2], [FLOOR, 0.3, -3])), h)
    for ix, is_, r, top in ISLETS:
        d = np.hypot(x - ix, s - is_) + 0.2 * _edge(x, s)
        h = np.maximum(h, np.interp(d, [r - 0.4, r, r + 0.5, r + 1.6], [top, top - 0.15, top - 1.4, -3.4]))
    return h


# Rocks in the light: the lantern that the great shadow points to between east and south, a chime, and the kite pillar.
ISLETS = [(13.4, 14.8, 1.9, 1.3), (-15.5, 27.0, 1.5, 0.9), (52.0, 12.0, 2.9, 3.2)]


def room(x, s, z, area, low, high, r=1.4):
    """A hollow with rounded corners."""
    x0, x1, s0, s1 = area
    q = [np.abs(x - (x0 + x1) / 2) - (x1 - x0) / 2 + r, np.abs(s - (s0 + s1) / 2) - (s1 - s0) / 2 + r, np.abs(z - (low + high) / 2) - (high - low) / 2 + r]
    q = np.broadcast_arrays(*q)
    return np.sqrt(sum(np.maximum(v, 0) ** 2 for v in q)) + np.minimum(np.max(q, 0), 0) - r


def tube_way(x, s, z, points, radius):
    d = 1e9
    for a, b in zip(points[:-1], points[1:]):
        a, b = np.array([*a, FLOOR + radius * 0.72]), np.array([*b, FLOOR + radius * 0.72])
        w = b - a
        t = np.clip(((x - a[0]) * w[0] + (s - a[1]) * w[1]) / w.dot(w), 0, 1)
        d = np.minimum(d, np.sqrt((x - a[0] - t * w[0]) ** 2 + (s - a[1] - t * w[1]) ** 2 + (z - a[2]) ** 2) - radius)
    return d


def sculpt():
    v = Volume((-86, -91, -5), (70, 66, 24), 0.5)
    x, y, z = v.grids()
    s = -y
    h = height(x[:, :, 0], s[:, :, 0])
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    cliff = smoothstep(0.9, 2.2, slope)
    for axis in (0, 1):
        cliff = np.maximum(cliff, np.maximum(np.roll(cliff, 1, axis), np.roll(cliff, -1, axis)))
    cliff *= smoothstep(0.9, 2.2, h)
    xx, ss = x[:, :, 0], s[:, :, 0]
    # the masonry of the palace and the pale wall need straight cliffs behind them
    straight = np.minimum(box2(xx, ss, (-13, 13, 54, 66), 1), box2(xx, ss, (21, 51, 55, 66), 1))
    cliff = cliff * smoothstep(0.0, 2.0, straight)
    big, small = v.noise(5, 11.0), v.noise(6, 3.6)
    ledges = np.abs(((z + 0.5 * big) / 1.9) % 1 - 0.5) * 2
    carve = 0.85 * big + 0.30 * small + 0.75 * (ledges - 0.5)
    d = (z - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + carve * cliff[..., None] * 0.85
    d = np.maximum(d, z - np.maximum(h[..., None], 0) - 0.9)

    # The canyon of lamps, where it is always night
    lamps = np.minimum(room(x, s, z, (-76, -56, -17.5, 16.5), FLOOR, 10.5), room(x, s, z, (-76, -56, -8, 8), -4, 8, 0.6))
    theatre = np.minimum(room(x, s, z, (-76, -56, 20.5, 38.0), FLOOR, 13), room(x, s, z, (-73.5, -58.5, 36, 42.5), 8.1, 13))
    cave = smooth_min(lamps, theatre, 0.1)
    cave = np.minimum(cave, room(x, s, z, (-68.1, -63.9, 13, 23), FLOOR, 4.5, 0.4))
    cave = smooth_min(cave, np.maximum(tube_way(x, s, z, WEST_PATH, 2.3), FLOOR - z), 0.6)
    # The sunken hall behind the front of the palace
    hall = np.minimum(room(x, s, z, (-3.1, 3.1, 56, 66), FLOOR, 4.9, 0.1), room(x, s, z, (-11, 11, 62.5, 78), FLOOR, 9.0, 1.2))
    hall = np.minimum(hall, room(x, s, z, (-10, 10, 65.2, 77.2), -3.5, 6, 0.6))
    cave = np.minimum(cave, hall)
    rough = (0.32 * big + 0.16 * small) * smoothstep(FLOOR + 0.3, FLOOR + 2.5, z) * smoothstep(0.5, 3.0, np.abs(s - 60) + 0 * x)
    d = np.maximum(d, -(cave + rough))
    for px, ps, r, top in ((0, 73.4, 2.1, 1.0), (-2.4, 67.3, 1.5, 0.7), (2.8, 68.8, 1.3, 0.9)):  # what still stands in the hall
        d = np.minimum(d, np.maximum(np.hypot(x - px, s - ps) - r, z - top))
    v.d = gaussian_filter(d.astype(np.float32), 0.55)
    return v


def paint(v, pos, normal):
    """Vertex weights of the ground: worn paving (in the place of grass), sand, dirt and baked occlusion."""
    x, s, z = pos[:, 0], -pos[:, 1], pos[:, 2]
    ao = v.occlusion(pos, normal)
    night = smoothstep(0.8, -2.5, np.minimum(room(x, s, z, (-76, -56, -17.5, 16.5), -5, 10.5), room(x, s, z, (-76, -56, 20.5, 42), -5, 13)))
    dusk = smoothstep(0.8, -2.0, room(x, s, z, (-11, 11, 62.5, 78), -4, 9))
    ao = ao * (1 - 0.86 * night) * (1 - 0.6 * dusk)
    n1 = _rough(x / 2.2, s / 2.2)
    paved = np.min([np.hypot(x, s) - 5.0, box2(x, s, (-2.6, 2.6, -21, -3), 0.5), box2(x, s, (-4, 4, 33, 60), 0.5), box2(x, s, (29, 43, 53, 60), 0.5),
                    box2(x, s, (15, 23, -15.5, -10.5), 0.5), box2(x, s, (-10, 10, 60, 78), 0.5)], 0)
    paved = smoothstep(0.35, -0.35, paved + 0.8 * n1) * (z > 0.2) * (z < 1.6)
    paved = paved * smoothstep(0.75, 0.2, _roll(x / 3.3, s / 3.3) + 0.3 * n1)
    sand = 1 - paved
    return np.stack([paved, sand, 0 * x, ao], 1)


FLAT = [-0.70710678, 0, 0, 0.70710678]


class Level:
    """Collects the nodes of the level."""

    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()
        self.taken = []

    def ground(self, x, s, below=1e9):
        z = self.v.ground(x, -s, below)
        return 0.0 if z is None else z

    def marker(self, kind, x, s, /, h=None, turn=None, name=None, **extras):
        """h is a height; without it the marker stands on the ground."""
        h = self.ground(x, s) if h is None else h
        if kind in ("mango", "lantern", "chime", "hook") and self.v.sample([at(x, s, h)])[0] < 0.25:
            raise ValueError(f"{name or kind} is inside the ground at {x}, {s}, {h}")
        if kind == "lantern":
            extras["name"] = name                              # the title that the game shows
        return self.g.node(name or kind, pos=at(x, s, h), rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, x, s, /, h=None, turn=0.0, scale=1.0, **extras):
        h = self.ground(x, s) - 0.05 if h is None else h
        self.g.node(asset.split("/")[-1], pos=at(x, s, h), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def caster(self, asset, x, s, /, h=None, turn=0.0, **extras):
        self.prop("Dunes/" + asset, x, s, h, turn, kind="caster", moves=True, **extras)
        self.keep_clear(x, s, 2.2)

    def meshes(self, name, parts, **extras):
        self.g.node(name, self.g.mesh(name, parts), extras=extras or None)

    def lake(self, name, area, h=0.0, light=None):
        """A surface of light and the screen on it. area is x0, x1, s0, s1 of what may be seen of it."""
        x0, x1, s0, s1 = area
        quad = Part([at(x0, s1, h - 0.03), at(x1, s1, h - 0.03), at(x1, s0, h - 0.03), at(x0, s0, h - 0.03)], [(0, 1, 2), (0, 2, 3)])
        self.meshes(name, [("Dunes/Light", quad)], collide=False)
        i = self.marker("screen", (x0 + x1) / 2, (s0 + s1) / 2, h, name="screen " + name, width=x1 - x0, height=s1 - s0, **({"light": light} if light else {}))
        self.g.nodes[i]["rotation"] = FLAT

    def dial(self, x, s, look, /, below=1e9, **extras):
        """look is the place that the camera shows while it is turned."""
        h = self.ground(x, s, below)
        self.marker("dial", x, s, h, lookX=float(look[0] - x), lookY=1.0, lookZ=float(look[1] - s), **extras)
        self.keep_clear(x, s, 2.6)

    def keep_clear(self, x, s, r):
        self.taken.append((x, s, r))

    def free(self, x, s, r):
        return all(np.hypot(x - a, s - b) > r + c for a, b, c in self.taken)

    def mangoes(self, a, b, count, h=None, lift=0.8):
        for t in np.linspace(0, 1, count):
            x, s = np.asarray(a) * (1 - t) + np.asarray(b) * t
            self.marker("mango", x, s, (self.ground(x, s) if h is None else h) + lift)

    def ring(self, x, s, radius, count, h=None, lift=0.8):
        for a in np.arange(count) * 2 * np.pi / count:
            mx, ms = x + np.cos(a) * radius, s + np.sin(a) * radius
            self.marker("mango", mx, ms, (self.ground(mx, ms) if h is None else h) + lift)


# ------------------------------------------------------------------------------------------------- puzzles with the sun

def covers(proxies, x, s, h, turn, day, point):
    """True if a caster shades a point. The same question as in Shade.java."""
    for p in proxies:
        c, n = np.cos(turn), np.sin(turn)
        q = p.pos @ np.array([[c, -n, 0], [n, c, 0], [0, 0, 1]]).T + at(x, s, h)
        over = q[:, 2] >= point[2]
        if not over.any():
            continue
        if not over.all():  # cuts the part at the height of the point
            a, b = q[over], q[~over]
            t = (a[:, None, 2] - point[2]) / (a[:, None, 2] - b[None, :, 2])
            q = np.vstack([a, (a[:, None] + (b[None] - a[:, None]) * t[..., None]).reshape(-1, 3)])
        off = shadow(day, 1.0)
        flat = np.stack([q[:, 0] + off[0] * (q[:, 2] - point[2]), q[:, 1] - off[1] * (q[:, 2] - point[2])], 1)
        if Delaunay(flat[ConvexHull(flat).vertices]).find_simplex(point[:2]) >= 0:
            return True
    return False


def hours(casters, x, s, h, share):
    """The times of the day at which the shaded share of an eye, from 0 to 1, passes a test."""
    a = np.arange(5) * 1.2566
    days = np.linspace(0, 1, 201)
    out = []
    for d in days:
        n = np.mean([any(covers(*c, d, at(x + np.sin(k) * 0.45, s + np.cos(k) * 0.45, h + 0.5)) for c in casters) for k in a])
        if share(n):
            out.append(d)
    return np.array(out)


def arrival(level):
    """The first bridge: a statue, a dial and a strip of light."""
    level.marker("spawn", 0, -53, turn=0.0)
    level.marker("travel", -5, -51, 0.53, turn=1.57, world="LanternHarbor")
    level.marker("killzone", 0, 0, -30)
    level.lake("arrival light", ARRIVAL_LIGHT)
    level.caster("Obelisk", 6.5, -40.6, FLOOR)
    level.dial(0, -42, (0, -30))
    level.caster("Guardian", -10, -41.5, FLOOR, 0.35)
    tip = np.array([6.5, -40.6]) + shadow(0.62, 12)
    level.mangoes(np.array([6.5, -40.6]) + shadow(0.62, 3.2), tip - (0, 0.6), 6, 0.0)
    level.mangoes((0, -50), (0, -45), 4)
    level.marker("checkpoint", 5, -17)
    level.marker("lantern", 9, -51, level.ground(9, -51) + 0.95, id="mangoes", name="A Hundred Desert Mangoes", group="mangoes")
    level.marker("lantern", -10, -14, level.ground(-10, -14) + 0.95, id="chimes", name="Five Voices in the Wind", group="chimes")
    level.keep_clear(-10, -14, 2)
    level.keep_clear(9, -51, 2)
    level.keep_clear(0, -53, 4)
    level.keep_clear(0, -15, 6)


def sundial(level):
    """The middle of the world. Its shadow is the only way to the three shores."""
    area = (-47.0, 17.5, -7.5, 34.0)
    level.lake("great lake", area)
    level.caster("Gnomon", 0, 0, FLOOR)
    level.dial(0, -5.2, (0, 12))
    level.mangoes((-1.8, -20), (-1.8, -9), 5)
    # what the shadow passes at each time
    for day, a, b, n in ((0.05, 7.5, 13.0, 3), (0.5, 9, 26, 6), (0.87, 9, 42, 9)):
        d = shadow(day)
        d = d / np.hypot(*d)
        level.mangoes(d * a, d * b, n, 0.0)
    x, s, _, top = ISLETS[0]
    level.marker("lantern", x, s, top + 0.95, id="hand", name="The Hand of the Sundial")
    x, s, _, top = ISLETS[1]
    level.marker("chime", x, s, top + 1.1, note=3)
    d = shadow(0.9)
    level.marker("cat", *(d / np.hypot(*d) * 27), 0.0)


def market(level, rng):
    """Cloth roofs whose shadows are stepping stones at one time of the day, and kites to swing from."""
    level.lake("market light", MARKET_LIGHT)
    level.dial(20.5, -13, (35, -13))
    day = 0.32
    for i, (height_, x, s) in enumerate(zip(props.AWNINGS, (26.8, 31.0, 35.2, 39.4, 43.4), (-13.5, -11.6, -14.4, -12.0, -13.4))):
        away = shadow(day, height_ - 0.09)
        level.caster(f"Awning{i + 1}", x - away[0], s - away[1], 0.0)
        level.marker("mango", x, s, 0.8)
    level.marker("cat", 39.4, -12.0, 0.0)
    level.marker("lantern", 50, -13, level.ground(50, -13) + 0.95, id="market", name="The Market in Line")
    level.keep_clear(50, -13, 3)
    level.dial(48.5, -17.5, (35, -13))
    level.marker("checkpoint", 19, -5)

    level.lake("kite light", KITE_LIGHT)
    for i, (x, s) in enumerate(((28.6, 11.5), (37.0, 12.0), (45.0, 12.0))):
        level.prop("Dunes/Kite", x, s, 10.6, 0.0, kind="caster", moves=True, collide=False, circle=1.6, period=7.0 + i, phase=i * 0.3, hook=9.5)
    x, s, _, top = ISLETS[2]
    level.marker("lantern", x, s, top + 0.95, id="kites", name="From Kite to Kite")
    level.mangoes((30, 11.8), (46, 11.8), 5, 5.0)

    for x, s, turn in ((19.0, 18.5, 1.9), (29.0, -1.8, 0.0), (36.0, -2.0, 0.1), (53.0, -7.0, -1.2), (56.0, -19.0, -0.9)):
        level.prop("Dunes/Stall", x, s, None, turn)
        level.keep_clear(x, s, 2.6)
    for x, s in ((22.6, -21.5), (43.0, -2.4), (57.5, -9.6), (17.4, 14.3)):
        level.prop("Dunes/Jars", x, s, None, rng.uniform(0, 6))
        level.keep_clear(x, s, 1.4)
    level.ring(20, 11.5, 1.8, 6)
    level.ring(53, -20.5, 1.6, 6)
    level.marker("chime", 58.6, 23.0, level.ground(58.6, 23.0) + 1.1, note=2)
    level.keep_clear(58.6, 23, 1.5)


def palace(level, rng):
    """Eyes that all have to be content at one time: two want to sleep in the shade, one wants the light."""
    floor = FLOOR
    level.dial(0, 38, (0, 50))
    _, guardian = props.guardian(np.random.default_rng(3))
    _, needle = props.obelisk(12.0, 1.0, np.random.default_rng(2))
    day = 0.70
    statues = {"a": ("Guardian", guardian, 14.0, 41.5, 0.0), "b": ("Guardian", guardian, 4.6, 45.0, 0.5), "c": ("Obelisk", needle, 21.0, 40.5, 0.0)}
    casters = [(p, x, s, floor, t) for _, p, x, s, t in statues.values()]
    for name, _, x, s, t in statues.values():
        level.caster(name, x, s, floor, t)
    eyes = []
    for (_, _, x, s, _), rate, early in ((statues["a"], 2.2, -0.015), (statues["b"], 2.2, 0.03)):
        # an eye a little before and one a little after the hour, so that only one hour suits both
        p = np.array([x, s]) + shadow(day + early, rate)
        eyes.append(("shade", *p))
    eyes.append(("light", *(np.array([21.0, 40.5]) + shadow(day - 0.035, 7.0))))
    good = None
    for wants, x, s in eyes:
        h = level.ground(x, s)
        level.marker("eye", x, s, h, turn=np.pi, group="eyes", wants=wants)
        level.keep_clear(x, s, 1.6)
        fits = hours(casters, x, s, h, (lambda n: n > 0.9) if wants == "shade" else (lambda n: n < 0.3))
        print(f"eye at {x:.1f}, {s:.1f} wants {wants}: {fits.min():.3f} to {fits.max():.3f}, {len(fits)} of 201")
        good = set(fits) if good is None else good & set(fits)
    print("all eyes are content at", sorted(np.round(list(good), 3)))
    if not 3 <= len(good) <= 24:
        raise ValueError("The riddle of the eyes has no solution or is too easy")
    level.marker("scarab", -8.5, 51.0, None, turn=np.pi / 2, x=9.0)
    level.prop("Dunes/Facade", 0, 59.0, floor, np.pi)
    level.prop("Dunes/EyeDoor", 0, 60.6, floor, np.pi, kind="gate", moves=True, collide=False, group="eyes", height=4.3)
    level.marker("checkpoint", -6, 35)
    # A lamp without casters: neither the sun nor any shadow of the court gets in here.
    level.marker("lamp", 0, 71, 6.8, name="lamp hall", id="hall")
    level.marker("night", 0, 70, FLOOR, name="night hall", width=23.0, depth=17.0, height=9.0)
    level.lake("sunken hall", (-11.0, 11.0, 64.8, 77.6), light="hall")
    level.marker("lantern", 0, 73.4, 1.95, id="eyes", name="While the Eyes Sleep", group=None)
    for x, s in ((-7.5, 64.2), (7.5, 64.2), (-8.4, 69.5), (8.4, 69.5), (-6.5, 76.4), (6.5, 76.4)):
        level.prop("Dunes/Pillar", x, s, -0.9 if s > 65 else 0.4, 0.3)
    for x, s in ((-7.6, 73.5), (7.6, 73.5)):
        level.marker("light", x, s, 2.2, radius=13.0, r=11.0, g=6.6, b=2.8)
    level.mangoes((0, 61.5), (0, 64.2), 3, FLOOR)
    for x, s, _, top in ((-2.4, 67.3, 0, 0.7), (2.8, 68.8, 0, 0.9)):
        level.marker("mango", x, s, top + 0.9)

    for x, s, name in ((-15, 40, "Pillar"), (-20, 46, "PillarBroken"), (-15.5, 53, "Pillar"), (-9.5, 33.5, "PillarBroken"), (9.0, 33.5, "Pillar"), (16.5, 53.5, "PillarBroken")):
        level.prop("Dunes/" + name, x, s, level.ground(x, s) - rng.uniform(0.2, 1.3), rng.uniform(0, 6))
        level.keep_clear(x, s, 1.4)
    level.prop("Dunes/Jars", -11.5, 57.0, None, 2.0)
    level.ring(-20, 40, 1.8, 6)
    level.marker("chime", -22.0, 56.5, level.ground(-22, 56.5) + 1.1, note=4)

    # The pale wall: the shadow of a floating slab climbs it while the sun sinks.
    x, s = 36.0, 60.0
    level.prop("Dunes/PaleWall", x, s, floor, np.pi)
    level.marker("screen", x, s - 0.02, floor + 4.25, turn=np.pi, name="screen pale wall", width=24.0, height=8.5, rise=1.5, sink=0.2)
    level.caster("Capstone", x, s - 5, floor + 12.2)
    level.marker("hourglass", x + 4, s - 3, floor, seconds=8.0, **{"from": 0.17, "to": 0.66}, lookX=-4.0, lookY=5.0, lookZ=3.0)
    level.keep_clear(x, s - 4, 6)
    level.keep_clear(x + 11, s - 3, 5)                         # the camera looks along the wall from here
    level.marker("checkpoint", 31, 50)
    level.marker("lantern", x, 65, level.ground(x, 65) + 0.95, id="wall", name="Carried by the Sunset")
    level.mangoes((26, 40), (33, 52), 6)
    level.ring(42, 65.5, 2.0, 6)
    level.marker("chime", 47.0, 63.5, level.ground(47, 63.5) + 1.1, note=5)


GATES = [(36, 103), (24, 120), (0, 130), (-24, 118), (-40, 138), (-20, 158), (8, 148), (30, 162), (50, 142), (46, 116), (36, 97)]


def regatta(level):
    """The race against the sun over dunes that move."""
    x0, x1, s0, s1 = SEA
    level.marker("sandsea", (x0 + x1) / 2, (s0 + s1) / 2, 0.0, width=x1 - x0, depth=s1 - s0)
    level.marker("glider", 36, 87.6, 0.0, turn=0.0, group="regatta", seconds=48.0)
    level.marker("checkpoint", 41.5, 82.5)
    level.marker("lantern", 31, 83.6, level.ground(31, 83.6) + 0.95, id="regatta", name="Faster than the Sun", group="regatta")
    points = np.array([(36, 88), *GATES], float)
    for i, (x, s) in enumerate(GATES):
        d = unit(points[min(i + 2, len(points) - 1)] - points[i])
        level.marker("buoy", x, s, 0.0, name=f"buoy {i + 1}", order=i + 1)
        for side in (-1, 1):
            level.prop("Dunes/GatePost", x + d[1] * 4.4 * side, s - d[0] * 4.4 * side, 0.6, np.arctan2(d[0], d[1]), 1.0, collide=False)
    level.mangoes((36, 78), (36, 84), 3)


def canyon(level):
    """Night, two lamps, and a cat that has to be brought to bed."""
    level.dial(-41.5, 19.5, (-15, 6))
    level.marker("checkpoint", -44, 10)
    level.mangoes((-46, 13), (-53, 3), 5)
    level.marker("chime", -52.5, 24.0, level.ground(-52.5, 24.0) + 1.1, note=1)
    level.ring(-46, 22, 1.7, 6)
    level.marker("scarab", -47, 7.5, None, turn=0.0, z=9.0)

    x, h = -66.0, FLOOR
    level.lake("lamp light", (x - 10.5, x + 10.5, -8.4, 8.4), light="lamp")
    level.marker("lamp", x, -12.5, 5.5, name="lamp one", id="lamp", y=-2.2)
    level.caster("Figure", x, -9.4, h, light="lamp")
    level.dial(x - 4, -12, (x, 2), below=9, light="lamp")
    level.marker("cat", x, 0.0, 0.0, group="cat", z=-5.5)
    level.prop("Dunes/CatDoor", x, 18.3, h, np.pi, kind="gate", moves=True, collide=False, group="cat", height=3.9)
    level.marker("captive", x + 6.5, 12.6, h, turn=np.pi, group="cat")
    level.marker("checkpoint", x - 5, 12.5, h)
    level.mangoes((x, -4.0), (x, 6.0), 4, 0.0)

    level.prop("Dunes/TheatreWall", x, 37.0, h, np.pi, moves=True)
    level.marker("screen", x, 36.98, h + 4.4 - 0.6, turn=np.pi, name="screen theatre", width=14.0, height=7.6, rise=1.2, sink=0.2, light="stage")
    level.marker("lamp", x, 24.5, 6.2, name="lamp two", id="stage", y=-5.0)
    for name, dx in (("DancerA", 2.05), ("DancerB", 0.75), ("DancerC", -0.70), ("DancerD", -2.25)):
        level.caster(name, x + dx, 29.5, h, light="stage")
    level.dial(x + 6, 24, (x, 37), below=9, light="stage")
    level.marker("lantern", x, 39.8, level.ground(x, 39.8, 12) + 0.95, id="theatre", name="The Shadow Theatre")
    level.mangoes((x - 3.5, 23.5), (x + 3.5, 23.5), 5, h)
    level.marker("night", x, -0.5, h, name="night lamps", width=21.0, depth=34.0, height=11.0)
    level.marker("night", x, 31.0, h, name="night theatre", width=21.0, depth=23.0, height=13.0)
    # small stars under the roof, so that the night has depth
    rng = np.random.default_rng(5)
    stars = []
    from artlib import icosphere
    for area, top in (((-75, -57, -16, 15), 9.6), ((-75, -57, 22, 36), 12.2)):
        for _ in range(26):
            sx, ss = rng.uniform(area[0], area[1]), rng.uniform(area[2], area[3])
            stars.append(icosphere(1, rng.uniform(0.05, 0.12)).moved(at(sx, ss, top - rng.uniform(0, 1.6))))
    level.meshes("stars", [("Dunes/Star", props.join(stars))], collide=False, shadow=False)


def plants(level, rng):
    """An oasis at the arrival, rocks at the feet of the cliffs, and a few tough plants."""
    def scatter(count, assets, areas, spacing, scale, near=None, sink=0.08, **extras):
        placed = 0
        for _ in range(count * 200):
            x0, x1, s0, s1 = areas[rng.integers(len(areas))]
            x, s = rng.uniform(x0, x1), rng.uniform(s0, s1)
            z = level.ground(x, s)
            around = [level.ground(x + a, s + b) - z for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))]
            if not 0.35 < z < 1.2 or max(map(abs, around)) > 0.7 or not level.free(x, s, spacing):
                continue
            if near is not None:
                wall = max(level.ground(x + a * near, s + b * near) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                if wall < 3:
                    continue
            level.prop(assets[rng.integers(len(assets))], x, s, z - sink, rng.uniform(0, 6.28), rng.uniform(*scale), **extras)
            level.keep_clear(x, s, spacing * 0.5)
            placed += 1
            if placed == count:
                break
        return placed
    arrival_ = [(-16, 16, -56, -39), (-16, 16, -22, -9)]
    everywhere = [*arrival_, (14, 60, -24, 24), (-24, 51, 28, 59), (-57, -40, 3, 26)]
    print("scattered", scatter(11, ["Nature/PalmTall", "Nature/PalmMedium", "Nature/PalmYoung"], arrival_, 2.6, (0.8, 1.1), None, 0.15),
          scatter(9, ["Nature/PalmMedium", "Nature/PalmYoung"], everywhere[2:], 3.0, (0.7, 1.0), 5, 0.15),
          scatter(44, ["Dunes/RockA", "Dunes/RockB", "Dunes/RockC"], everywhere, 1.9, (0.6, 1.5), 3.2, 0.25),
          scatter(46, ["Dunes/Agave"], everywhere, 1.2, (0.6, 1.25), None, 0.05))


def rocks_and_plants(resources):
    out = Path(resources) / "Models" / "Dunes"
    for name, seed, *size in (("RockA", 61, 1.4, 0.75), ("RockB", 62, 1.1, 1.6), ("RockC", 63, 0.8, 0.6)):
        part = nature.rock(seed, size[0], size[1], 14, 0.8)[0][2][0][1]
        write_model(out / name, [(name, True, [(props.RED, part)])])
    rng = np.random.default_rng(64)
    leaves = []
    for k in range(26):
        up = k / 25
        leaf = nature.leaf(0.85 - 0.25 * up, 0.17, 0.10 + 0.25 * (1 - up), 0.35, 5)
        tilt = np.radians(18 + 62 * up)
        c, n = np.cos(tilt), np.sin(tilt)
        leaves.append(leaf.moved((0, 0, 0.03), props.rot_z(k * 2.4) @ np.array([[1, 0, 0], [0, c, -n], [0, n, c]]), rng.uniform(0.85, 1.1)))
    part = props.join(leaves)
    part.with_color(r=0.0, g=0.0, b=0.5)
    part.color[:, 3] = np.clip(0.35 + np.hypot(part.pos[:, 0], part.pos[:, 1]) * 1.2, 0, 1)
    write_model(out / "Agave", [("Agave", False, [("Dunes/AgaveLeaf", part)])])


def far_dunes(level):
    """The desert up to the horizon, with room for the level and for the moving dunes."""
    n = 141
    a = np.linspace(-1, 1, n)
    a = np.sign(a) * np.abs(a) ** 1.6 * 620
    x, s = np.meshgrid(a, a + 45, indexing="ij")
    ridge = 1 - np.abs(np.sin(x / 47 + 1.3 * _far(x / 90, s / 90) + s / 130))
    h = 5 + 11 * ridge ** 1.6 + 5 * _far(x / 60, s / 60)
    x0, x1, s0, s1 = SEA
    sea = np.maximum(np.maximum(x0 - x, x - x1), np.maximum(s0 - s, s - s1))
    h = h * smoothstep(-2, 45, sea) - 0.35 * smoothstep(6, -4, sea) - 6 * smoothstep(-3, -12, sea)
    inside = np.maximum(np.maximum(-84 - x, x - 68), np.maximum(-64 - s, s - 84))
    h = np.where(inside < 0, -9, h)
    pos = np.stack([x, -s, h], -1)
    if Part(pos.reshape(-1, 3), grid_faces(n, n)).normal[:, 2].mean() < 0:
        raise ValueError("The desert is upside down")
    normal = smooth_normals(pos.reshape(-1, 3), grid_faces(n, n)).reshape(pos.shape)
    cuts = [0, 45, 62, 78, 95, n - 1]                          # in tiles, so that few lights reach each of them
    for i, i1 in zip(cuts, cuts[1:]):
        for j, j1 in zip(cuts, cuts[1:]):
            tile = np.s_[i:i1 + 1, j:j1 + 1]
            p, faces = pos[tile].reshape(-1, 3), grid_faces(i1 - i + 1, j1 - j + 1)
            faces = faces[p[faces][:, :, 2].max(1) > -8.5]     # nothing is seen of what lies below the level
            if not len(faces):
                continue
            used, faces = np.unique(faces, return_inverse=True)
            part = Part(p[used], faces.reshape(-1, 3), None, normal[tile].reshape(-1, 3)[used])
            level.meshes(f"far dunes {i} {j}", [("Dunes/Ground", part.with_color(r=0.0, g=1.0, b=0.0, a=1.0))], collide=False, shadow=False)


def main():
    resources = Path(sys.argv[1])
    if "--level-only" not in sys.argv:
        props.write_models(resources)
        rocks_and_plants(resources)
    rng = np.random.default_rng(7)
    v = sculpt()
    pos, tri = v.mesh()
    tri = tri[pos[tri][:, :, 2].max(1) > -1.6]                 # nobody sees the beds of the lakes or the underside
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    level = Level(v)
    for (i, j), chunk in chunks(terrain, 36.0):
        chunk.uv = None
        level.meshes(f"terrain {i} {j}", [("Dunes/Ground", chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    arrival(level)
    sundial(level)
    market(level, rng)
    palace(level, rng)
    regatta(level)
    canyon(level)
    far_dunes(level)
    plants(level, rng)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        n.get("extras", {}).pop("group", None) if n.get("extras", {}).get("group", 0) is None else None
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    level.g.write(resources / "Levels" / "ShiftingDunes" / "ShiftingDunes.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
