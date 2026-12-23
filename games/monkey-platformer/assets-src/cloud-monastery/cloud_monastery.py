"""Builds the level Cloud Monastery: a monastery and its islands above a sea of clouds.

Usage: python cloud_monastery.py <resources directory of the platformer>
Everything here is written in the axes of the game (X east, Y up, south is +Z, metres). place() turns them into Blender's.

Every puzzle was proven in the grey level (TestLevel.java) and keeps its measures. A Station says where the plan of the
grey level lies in the world; the same numbers are in the test class Stations. Gameplay nodes carry glTF extras, see the
classes in org.jmonkeyengine.games.jaime.worlds.monastery.
"""
import sys
import time
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, bake_ao, box, join, smooth_normals, tube, unit  # noqa: E402
from monastery_models import (BRONZE, INK, LACQUER, M, PAPER, PLASTER, SHOJI, STONE, TILES, WOOD, ball, bamboo_cane, lathe, merge,  # noqa: E402
                              roof_parts, sheet)
from volume import Volume, chunks, polyline_distance, smoothstep, waves  # noqa: E402

START = time.time()
GROUND, SEA = M + "Ground", M + "CloudSea"
CLOUDS = -13.0                                                 # the height of the sea of clouds


def place(x, y, z):
    return np.array([x, -z, y], float)


class Station:
    """A puzzle of the grey level: its point (lx, lz) lies at (x, y, z), and its way forward turns by turn degrees."""

    def __init__(self, x, y, z, lx, lz, turn):
        self.at, self.local = (x, y, z), (lx, lz)
        a = np.radians(turn)
        self.c, self.s, self.turn = round(np.cos(a)), round(np.sin(a)), a

    def __call__(self, x, y, z):
        dx, dz = x - self.local[0], z - self.local[1]
        return self.at[0] + dx * self.c + dz * self.s, self.at[1] + y, self.at[2] - dx * self.s + dz * self.c

    def rect(self, x0, z0, x1, z1):
        (ax, _, az), (bx, _, bz) = self(x0, 0, z0), self(x1, 0, z1)
        return (ax + bx) / 2, (az + bz) / 2, abs(ax - bx) / 2, abs(az - bz) / 2


BELLS = Station(0, 0, 92, 0, 1, 180)
GATE = Station(0, 8, 0, -4, 288, 180)
FERRY = Station(58, 3, 58, -4, 98, 180)
STORM = Station(-40, 8, 4, -4, 218, -90)
CLOUD = Station(-40, 2, 62, -84, 107, -90)
BAMBOO = Station(-2, 8, -62, 2, 49, 180)

PAGODA = (27.0, -21.0)
CROSSING = (0.0, 50.0)
#          x, z, half width, half depth, roundness, top, how fast it narrows below
ISLANDS = [(*BELLS.rect(-8, -8, 8, 10), 5, 0, 0.62), (*CROSSING, 8.5, 7.5, 7, 2, 0.75),
           (0, -4, 17.5, 25, 5, 8, 0.22), (*PAGODA, 11, 11, 10, 8, 0.42), (-19, -19, 8, 9, 7, 8, 0.45), (0, -36.5, 9, 11.5, 7, 8, 0.45),
           (*FERRY.rect(-14, 90, 6, 106), 5, 3, 0.6), (*FERRY.rect(-14, 146, 6, 160), 5, 3, 0.6),
           (*STORM.rect(-14, 212, 6, 224), 4, 8, 0.7), (*STORM.rect(-12, 232, 4, 248), 6, 8, 0.7), (*STORM.rect(10, 236, 18, 244), 3.5, 8, 1.1),
           (*CLOUD.rect(-94, 100, -74, 114), 5, 2, 0.65), (*BAMBOO.rect(-8, 42, 13, 56), 4, 8, 0.6),
           (*BAMBOO.rect(5.4, 78, 11.5, 86.6), 1.5, 10, 0.55),
           # small ones off the way
           (31, 84, 2.6, 2.6, 2.4, 7, 1.0), (-76, -28, 3.0, 3.0, 2.8, 15, 0.9), (34, 26, 3.2, 3.2, 3.0, 6, 0.9), (-24, 36, 3.4, 3.4, 3.2, 6, 0.85)]
SPIRES = [(12, -47, 2.6, 17), (40, -27, 3.0, 24), (-29, -27, 2.4, 19), (-14, 106, 2.6, 9), (74, 66, 3.0, 14), (-44, 80, 2.4, 9), (68, -2, 2.2, 10), (-14, -74, 2.6, 18)]
#          where the feet of pilgrims have polished the stone; x, z along the way
PATHS = [[(0, 100), (0, 83)], [(0, 58), (0, 42)], [(-8, 50), (9, 50)], [(0, 22), (0, 12)], [(-17, 4), (0, 6)], [(13.4, 10), (14.6, -12), (14.6, -26), (5, -31), (0, -48)],
         [(14, -10), (27, -12)], [(17, 3), (8, 6)], [(50, 58), (58, 58), (58, 50)], [(58, 10), (58, 4), (47, 3)], [(-34, 4), (-46, 4)], [(-33, 60), (-47, 62)],
         [(0, -55), (0, -60), (-10, -64), (-10, -69)]]
BRIDGES = [((0, 0.05, 83.4), (0, 2.05, 57)), ((0, 2.05, 43), (0, 8.05, 20.6)), ((8, 2.05, 51), (48.6, 3.05, 58)), ((48.6, 3.05, 3), (17, 8.05, 3)),
           ((-17, 8.05, 4), (-34.6, 8.05, 4)), ((-8, 2.05, 51), (-33.6, 2.05, 60)), ((0, 8.05, -47.4), (0, 8.05, -55.6))]
COURTS = [(0, 0, 12.0), (*PAGODA, 8.4)]                        # paved

_edge, _roll, _fine, _tilt = waves(31), waves(32), waves(33), waves(34)


def footprint(x, z, shape):
    """Distance to the rim of an island seen from above."""
    cx, cz, hx, hz, r = shape[:5]
    r = min(r, hx, hz)
    qx, qz = np.abs(x - cx) - (hx - r), np.abs(z - cz) - (hz - r)
    return np.hypot(np.maximum(qx, 0), np.maximum(qz, 0)) + np.minimum(np.maximum(qx, qz), 0) - r


def path_distance(x, z):
    return np.minimum.reduce([polyline_distance(x, z, p)[0] for p in PATHS])


def sculpt():
    v = Volume((-92, -104, -27), (76, 108, 34), 0.6)
    gx, minus_z, y = v.grids()
    gz = -minus_z
    big, small = v.noise(5, 11.0), v.noise(6, 3.8)
    # limestone wears into upright flutes and level ledges
    flutes = np.abs(((gx * 0.7 + gz * 0.7 + 1.1 * big) / 2.9) % 1 - 0.5) + np.abs(((gx * 0.7 - gz * 0.7 + 1.1 * big) / 3.3) % 1 - 0.5)
    ledges = np.abs(((y + 1.3 * big) / 3.4) % 1 - 0.5)
    rough = 1.0 * big + 0.5 * small + 1.3 * (flutes - 0.5) + 0.7 * ledges
    v.d = np.full(v.shape, 9.0, np.float32)
    x2, z2 = np.broadcast_arrays(gx[:, :, 0], gz[:, :, 0])
    wobble = 0.5 * _edge(x2 / 3.2, z2 / 3.2) + 0.4 * _roll(x2 / 9, z2 / 9)
    for shape in ISLANDS:
        cx, cz, hx, hz, _, top, narrow = shape
        reach = max(hx, hz) + 6
        i = (np.abs(v.axes[0] - cx) < reach).nonzero()[0]
        j = (np.abs(-v.axes[1] - cz) < reach).nonzero()[0]
        s = np.s_[i[0]:i[-1] + 1, j[0]:j[-1] + 1]
        f = (footprint(x2[s], z2[s], shape) - 0.9 + np.minimum(wobble[s], 0.35))[..., None]
        deep = top - y
        below = np.maximum(deep - 0.7, 0)
        side = f + narrow * below ** 1.08 - 0.9 * smoothstep(0, 2.5, deep) + rough[s] * 0.75 * smoothstep(0.3, 2.2, deep)
        d = np.maximum(side * 0.8, y - top)
        v.d[s] = np.minimum(v.d[s], d)
    for cx, cz, r, top in SPIRES:
        i = (np.abs(v.axes[0] - cx) < r + 7).nonzero()[0]
        j = (np.abs(-v.axes[1] - cz) < r + 7).nonzero()[0]
        s = np.s_[i[0]:i[-1] + 1, j[0]:j[-1] + 1]
        lean = 0.6 * np.sin(y / 9 + cx)
        f = np.hypot(gx[i[0]:i[-1] + 1] - cx - lean, gz[:, j[0]:j[-1] + 1] - cz) - r * (1 + 0.35 * np.sin(y / 5.3 + cz)) + 0.10 * (y - top + 12)
        v.d[s] = np.minimum(v.d[s], np.maximum((f + 0.9 * rough[s]) * 0.75, y - top - 0.6 * big[s] + 0.25 * np.maximum(f + 1.5, 0)))
    return v


def paint(v, pos, normal):
    x, z, y = pos[:, 0], -pos[:, 1], pos[:, 2]
    n1, n2 = _fine(x / 1.7, z / 1.7), _roll(x / 5, z / 5)
    flat = smoothstep(0.75, 0.92, normal[:, 2])
    way = smoothstep(1.7, 1.1, path_distance(x, z) + 0.25 * n1)
    for cx, cz, r in COURTS:
        way = np.maximum(way, smoothstep(r + 0.3, r - 0.3, np.hypot(x - cx, z - cz) + 0.3 * n1))
    gx_, gz_ = STORM(-4, 0, 240)[0], STORM(-4, 0, 240)[2]
    gravel = np.maximum(smoothstep(5.9, 5.4, np.hypot(x - gx_, z - gz_)) * smoothstep(1.9, 2.4, np.hypot(x - gx_, z - gz_)),
                        smoothstep(6.2, 5.8, np.hypot(x + 19, z + 19)))
    rim = np.minimum.reduce([footprint(x, z, s) + 50 * (np.abs(y - s[5]) > 1.2) for s in ISLANDS])
    bare = smoothstep(-0.7, 0.4, rim + 0.5 * n1)                # the rim is worn down to the rock
    ao = v.occlusion(pos, normal, rays=16, reach=12.0)
    indoors = (np.abs(x) < 12.8) & (z < -10.6) & (z > -25.2)
    indoors |= (x < -5.8) & (x > -11.1) & (z < -90.9) & (z > -99.3)    # the tea house behind the bamboo
    way = np.maximum(way, indoors)
    sand = gravel * (1 - way)
    dirt = way
    grass = (1 - dirt) * (1 - sand) * np.clip(0.95 + 0.2 * n2, 0, 1) * (1 - 0.9 * bare)
    return np.stack([grass * flat, sand * flat, dirt * flat, ao], 1)


class Level:
    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()
        self.full = []                                          # x, z, radius of what stands somewhere

    def ground(self, x, z, below=1e9):
        y = self.v.ground(x, -z, below)
        if y is None:
            raise ValueError(f"no ground at {x}, {z}")
        return y

    def marker(self, kind, x, y, z, /, turn=None, name=None, **extras):
        if kind in ("mango", "lantern", "chime") and self.v.sample(place(x, y, z)[None])[0] < 0.2:
            raise ValueError(f"{kind} is inside the ground at {x}, {y}, {z}")
        self.g.node(name or kind, pos=place(x, y, z), rot=turn, extras={"kind": kind, **extras})

    def lantern(self, id, title, at, group=None):
        self.marker("lantern", *at, id=id, **({} if group is None else {"group": group}))
        self.g.nodes[-1]["extras"]["name"] = title              # the marker's own "name" is that of the node

    def prop(self, asset, x, y, z, turn=0.0, scale=1.0, clear=0.0, **extras):
        if clear:
            self.full.append((x, z, clear))
        self.g.node(asset.split("/")[-1], pos=place(x, y, z), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def meshes(self, name, parts, at=None, **extras):
        """Parts are in the place where they belong; with "at" they become a node there that can move."""
        parts = [(m, p) for m, p in merge(parts) if len(p.tri)]
        if at is not None:
            parts = [(m, p.moved(-place(*at))) for m, p in parts]
        self.g.node(name, self.g.mesh(name, parts), pos=None if at is None else place(*at), extras=extras or None)

    def mangoes(self, points, lift=0.9, below=1e9):
        for x, z in points:
            self.marker("mango", x, self.ground(x, z, below) + lift, z)

    def line(self, a, b, count, lift=0.9, below=1e9):
        self.mangoes([(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for t in np.linspace(0, 1, count)], lift, below)

    def air(self, points):
        for p in points:
            self.marker("mango", *p)

    def free(self, x, z, r):
        return all(np.hypot(x - a, z - b) > r + c for a, b, c in self.full)


def corner_box(x0, y0, z0, x1, y1, z1, bevel=0.03, uv=1.0):
    return box((abs(x1 - x0), abs(z1 - z0), abs(y1 - y0)), place((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), bevel, uv_scale=uv)


def bridge(level, number, a, b):
    """Planks on ropes. The deck below them is what he walks on."""
    a, b = np.array(a, float), np.array(b, float)
    length = np.linalg.norm(b - a)
    way = (b - a) / length
    side = unit(np.cross(way, [0, 1, 0]))
    rng = np.random.default_rng(100 + number)

    def at(t, across=0.0, up=0.0):
        return a + (b - a) * t + side * across + np.array([0, up - 0.022 * length * 4 * t * (1 - t), 0])
    n = int(length / 0.36)
    planks, ropes, posts, cloth = [], [], [], []
    for i in range(n):
        t = (i + 0.5) / n
        p, q = at(t, -1.25 - 0.07 * rng.random(), -0.06), at(t, 1.25 + 0.07 * rng.random(), -0.06)
        slope = at(t + 0.01) - at(t - 0.01)
        up = unit(np.cross(side, slope))
        up = up if up[1] > 0 else -up
        m = np.stack([place(*unit(slope)), place(*up), place(*side)], 1)
        plank = box((0.30, 0.09, np.linalg.norm(q - p)), bevel=0, uv_scale=0.6, uv_offset=(rng.integers(4) * 0.25 + 0.02, rng.random()), grain=2)
        if np.linalg.det(m) < 0:
            m[:, 0] *= -1
        planks.append(plank.moved(place(*((p + q) / 2)), m).with_color(r=0.9, b=rng.random()))
    ts = np.linspace(0, 1, max(8, int(length / 2)))
    for e in (-1.28, 1.28):
        rail = [place(*at(t, e, 0.95 + 0.10 * np.sin(t * (len(ts) - 1) / 2 * np.pi) ** 2 * -1)) for t in np.linspace(0, 1, len(ts) * 2)]
        ropes.append(tube(rail, 0.045, 6))
        ropes.append(tube([place(*at(t, e, -0.1)) for t in ts], 0.06, 6))
        for t in ts[1:-1]:
            ropes.append(tube([place(*at(t, e, -0.1)), place(*at(t, e, 0.93))], 0.028, 5, cap=False))
        for t in (0, 1):
            foot = at(t, e * 1.06, -0.6)
            posts.append(tube([place(*foot), place(*(foot + [0, 1.95, 0]))], 0.13, 10))
            posts.append(ball(0.17, place(*(foot + [0, 2.0, 0])), 2).with_color(g=1.0))
    # little flags along one rope
    for i, t in enumerate(np.linspace(0.06, 0.94, int(length / 0.9))):
        p = at(t, 1.28, 0.9)
        w, h = 0.17, 0.30
        q = np.array([p - way * w, p + way * w, p + way * w * 0.9 - [0, h, 0], p - way * w * 0.9 - [0, h, 0]])
        flag = Part([place(*c) for c in q], [(0, 1, 2), (0, 2, 3)], np.tile([0.5, i % 2], (4, 1)))
        flag.color = np.array([[0, 0, i * 0.37 % 1, 1], [0, 0, i * 0.37 % 1, 1], [0.35, 0.8, i * 0.37 % 1, 1], [0.35, 0.8, i * 0.37 % 1, 1]])
        cloth.append(flag)
    deck = sheet(np.array([[place(*at(t, e, -0.09)) for e in (-1.22, 1.22)] for t in np.linspace(0, 1, 24)]), 0.12)
    if deck.normal[:48, 2].mean() < 0:
        deck = sheet(np.array([[place(*at(t, e, -0.09)) for e in (1.22, -1.22)] for t in np.linspace(0, 1, 24)]), 0.12)
    level.meshes(f"deck {number}", [(M + "Horn", deck.with_color(r=0.5, g=1.0))])
    level.meshes(f"bridge {number}", [(WOOD, join(planks)), ("Nature/Rope", join(ropes)), (LACQUER, join(posts)), (M + "Flag", join(cloth))], collide=False)


def hall(level):
    """The great hall. Its walls stand where the grey level has them, so that the goat finds the gate."""
    s = GATE
    y0 = s.at[1]

    def b(x0, y, z0, x1, y1, z1, bevel=0.0, uv=1.0):
        p, q = s(x0, y, z0), s(x1, y1, z1)
        return corner_box(*p, *q, bevel, uv)
    walls = [b(-16, 0, 300, -6, 7, 301), b(-2, 0, 300, 8, 7, 301), b(-6, 4, 300, -2, 7, 301), b(-16, 0, 311.6, 8, 7, 312), b(-16, 0, 301, -15.6, 7, 311.6),
             b(7.6, 0, 301, 8, 7, 311.6)]
    floor = [b(-16.8, -0.5, 299.2, 8.8, 0.06, 312.8, 0.04)]
    ceiling = [b(-16, 6.6, 300.5, 8, 7, 311.8)]
    red, gold, light = [], [], []
    for z, out in ((299.86, -1), (312.14, 1)):
        for x in np.linspace(-15.8, 7.8, 7):
            if z < 305 and -6.3 < x < -1.7:
                continue
            p, q = s(x, 0, z), s(x, 7, z)
            red.append(tube([place(*p), place(*q)], 0.26, 14, cap=False))
            gold += [tube([place(p[0], p[1] + h, p[2]), place(p[0], p[1] + h + 0.16, p[2])], 0.285, 14) for h in (0.1, 6.0)]
        red += [b(-16.4, 6.2, z - 0.18, 8.4, 6.62, z + 0.18, 0.03), b(-16.4, 0.05, z - 0.12, -6.3 if z < 305 else 8.4, 0.35, z + 0.12)]
        if z < 305:
            red.append(b(-1.7, 0.05, z - 0.12, 8.4, 0.35, z + 0.12))
    for x in (-6.15, -1.85):                                    # the frame of the gate
        red.append(b(x - 0.2, 0, 299.6, x + 0.2, 4.3, 301.1, 0.03))
    red.append(b(-6.8, 4.02, 299.55, -1.2, 4.5, 301.1, 0.03))
    gold.append(b(-6.8, 4.5, 299.6, -1.2, 4.6, 300.6))
    for x in (-13.9, -9.9, 2.0, 6.0):                           # windows, seen from outside and inside
        for z in (299.97, 301.03):
            light.append(b(x - 1.15, 1.7, z - 0.03, x + 1.15, 4.7, z + 0.03))
            red += [b(x - 1.3, h, z - 0.08, x + 1.3, h + 0.14, z + 0.08) for h in (1.6, 2.65, 3.7, 4.65)]
            red += [b(x + d - 0.05, 1.6, z - 0.08, x + d + 0.05, 4.75, z + 0.08) for d in (-1.2, -0.6, 0, 0.6, 1.2)]
    for x in (-11.0, 3.0):                                      # inside: columns and a dais for the lantern
        for z in (304.0, 309.0):
            p, q = s(x, 0, z), s(x, 6.7, z)
            red.append(tube([place(*p), place(*q)], 0.3, 14, cap=False))
            gold.append(tube([place(*s(x, 5.6, z)), place(*s(x, 5.85, z))], 0.33, 14))
    dais = lathe([(2.6, 0), (2.6, 0.14), (2.4, 0.2), (0, 0.2)], 40, place(*s(-4, 0.02, 307)))
    wood = b(-15.6, 0.02, 301, 7.6, 0.075, 311.6, 0, 0.5)
    drum = [ball((0.9, 0.55, 0.9), place(*s(4.6, 1.5, 309.6)), 3)]
    red.append(b(3.8, 0, 309.3, 4.1, 1.0, 309.9))
    red.append(b(5.1, 0, 309.3, 5.4, 1.0, 309.9))
    solid = [(PLASTER, join(walls)), (STONE, join(floor)), (WOOD, wood), (WOOD, join(ceiling)), (STONE, dais)]
    bake_ao([p for _, p in solid], 2.2, 20, extra=[join(red)])
    level.meshes("hall", [*solid, (LACQUER, join(red)), (LACQUER, join(gold).with_color(g=1.0)), (SHOJI, join(light)), (BRONZE, join(drum))])
    # paintings behind the lantern: the gust of the monastery, and bamboo on both sides of it
    ink, rods, scrolls = [], [], []
    for x, wide, low, up in ((-4, 1.35, 1.3, 5.4), (-9.0, 0.75, 1.7, 5.1), (1.0, 0.75, 1.7, 5.1)):
        rods += [b(x - wide - 0.14, h - 0.07, 311.42, x + wide + 0.14, h + 0.07, 311.56, 0.03) for h in (low, up)]
        scrolls.append(b(x - wide, low, 311.50, x + wide, up, 311.56))
    u = np.linspace(0, 1, 60)
    curl = [place(*s(-4 + np.cos(5.2 * np.pi * v) * 0.95 * (1 - 0.86 * v), 3.45 + np.sin(5.2 * np.pi * v) * 0.95 * (1 - 0.86 * v), 311.49)) for v in u]
    ink.append(tube(curl, 0.12 * np.sin(np.pi * (0.06 + 0.9 * u)) ** 0.6, 8))
    for x, lean in ((-9.0, 1), (1.0, -1)):
        for off, top, thick in ((-0.22, 4.75, 0.05), (0.18, 4.3, 0.035)):
            cane = [(x + off * lean + lean * 0.10 * v * v, 1.95 + (top - 1.95) * v) for v in np.linspace(0, 1, 12)]
            ink.append(tube([place(*s(px, py, 311.49)) for px, py in cane], thick, 8))
            for v, side in ((0.45, 1), (0.62, -1), (0.8, 1), (0.95, -1), (1.0, 1)):
                px, py = x + off * lean + lean * 0.10 * v * v, 1.95 + (top - 1.95) * v
                leaf_at = np.linspace(0, 1, 10)
                ink.append(tube([place(*s(px + side * 0.36 * w, py - 0.30 * w * w + 0.04 * w, 311.49)) for w in leaf_at], 0.045 * np.sin(np.pi * (0.04 + 0.93 * leaf_at)), 6))
    level.meshes("paintings", [(PAPER, join(scrolls)), (INK, join(ink)), (LACQUER, join(rods))], collide=False)
    cx, _, cz = s(-4, 0, 306)
    # two roofs above each other, with a band of lit windows between them
    low = roof_parts(6.75, (12.6, 6.9), (8.4, 3.4), 2.3, 0.7, 1.9, 9, 33)
    band = [(PLASTER, box((16.6, 6.6, 2.4), (0, 0, 9.6), 0)), (SHOJI, box((14.8, 6.75, 0.9), (0, 0, 10.0), 0)), (SHOJI, box((16.75, 5.0, 0.9), (0, 0, 10.0), 0))]
    band += [(LACQUER, box((0.18, 6.85, 1.1), (x, 0, 10.0), 0)) for x in np.linspace(-7.4, 7.4, 13)]
    high = roof_parts(10.5, (8.6, 3.7), (6.2, 0.0), 3.4, 0.8, 1.9, 9, 33)
    level.meshes("hall roof", [(m, p.moved(place(cx, y0, cz))) for m, p in [*low, *band, *high]])
    # a lookout on the ridge: the last breath before the top of the pagoda
    top = y0 + 14.15
    deck = [(WOOD, corner_box(cx - 1.9, top - 0.16, cz - 1.7, cx + 1.9, top, cz + 1.7, 0, 0.5))]
    deck += [(LACQUER, corner_box(cx - 2.0, top - 0.42, cz + d - 0.1, cx + 2.0, top - 0.161, cz + d + 0.1)) for d in (-1.5, 0, 1.5)]
    deck += [(LACQUER, corner_box(cx + a * 1.7 - 0.1, top - 2.6, cz + d * 1.5 - 0.1, cx + a * 1.7 + 0.1, top - 0.421, cz + d * 1.5 + 0.1)) for a in (-1, 1) for d in (-1, 1)]
    level.meshes("lookout", deck)
    level.marker("glowflower", cx + 1.2, top, cz + 0.9)
    level.marker("light", *s(-4, 4.4, 306.5), radius=11.0, r=16.0, g=8.6, b=3.6)
    # the old gate
    x, y, z = s(-4, 0, 300.5)
    leaf = [(WOOD, corner_box(x - 2, y + 0.02, z - 0.10, x + 2, y + 4, z + 0.10, 0, 0.7))]
    leaf += [(LACQUER, corner_box(x - 2, y + h, z - 0.16, x + 2, y + h + 0.22, z + 0.16)) for h in (0.3, 1.9, 3.5)]
    leaf += [(BRONZE, ball((0.10, 0.07, 0.10), place(x + dx, y + h + 0.11, z + e * 0.17), 1)) for h in (0.3, 1.9, 3.5) for dx in np.linspace(-1.7, 1.7, 8) for e in (-1, 1)]
    ring = [(np.cos(a) * 0.24, np.sin(a) * 0.24) for a in np.linspace(0, 2 * np.pi, 15)]
    leaf += [(BRONZE, tube([place(x + e * 0.5 + c, y + 1.5 + d, z + 0.2) for c, d in ring], 0.035, 6)) for e in (-1, 1)]
    leaf.append((INK, corner_box(x - 0.02, y, z - 0.115, x + 0.02, y + 4, z + 0.115, 0)))
    level.meshes("old gate", leaf, (x, y, z), kind="oldgate", group="gate", width=1.6, collide=False)


def bells(level):
    s = BELLS
    for x, y, z, note in ((0, 6.5, 16, 0), (9, 7, 26, 4), (0, 7.5, 36, 7), (-9, 8, 26, 12)):
        level.marker("windbell", *s(x, y, z), turn=s.turn, group="bells", note=note)
        px, py, pz = s(x, y, z)
        level.prop("Monastery/Cloudlet", px, py + 0.75, pz, turn=note * 0.9, scale=0.85, collide=False, shadow=False)
    level.marker("spawn", *s(0, 0.02, -5), turn=np.pi)
    level.marker("glowflower", *s(0, 0, 5))
    level.lantern("bells", "Four Bells, One Breath", s(4, 1.4, 0), "bells")
    level.lantern("mangoes", "A Hundred Patient Mangoes", s(-5.5, 1.1, 5.5), "mangoes")
    level.marker("hint", *s(0, 0, 1), radius=6.0, says="The air here remembers how you fly.|Four bells, and one breath of wind for all of them.")
    level.marker("travel", *s(-5, 0, -4), world="LanternHarbor")
    level.prop("Monastery/WindGate", *s(0, -0.05, 9.0), turn=0, clear=2.5)


def bamboo_way(level, rng):
    s = BAMBOO
    canes, leaves = [], []
    for side in (9.56, 10.44):
        for i, z in enumerate(np.arange(56.3, 78.2, 0.24)):
            x, y, w = s(side + 0.06 * np.sin(i * 1.7), -2.0, z)
            c, green = bamboo_cane(rng, place(x, y, w), 10.6 + 1.6 * rng.random(), 0.125, 0.0)
            canes += c[:1] + c[1::2]
            leaves += green[::3]
    for k in range(3):                                          # in thirds, so that parts out of view are skipped
        level.meshes(f"bamboo {k}", [(M + "Bamboo", join(canes[k * len(canes) // 3:(k + 1) * len(canes) // 3]))])
        level.meshes(f"bamboo leaves {k}", [(M + "BambooLeaf", join(leaves[k * len(leaves) // 3:(k + 1) * len(leaves) // 3]))], collide=False)

    def b(x0, y, z0, x1, y1, z1, bevel=0.0):
        return corner_box(*s(x0, y, z0), *s(x1, y1, z1), bevel)
    level.meshes("bamboo floor", [(STONE, b(9.4, -0.5, 56, 10.6, 0, 62))])
    # the way in is only high enough for a small one
    door = [b(8, 1.1, 55.6, 11, 8, 56), b(7.4, -0.2, 55.5, 9.7, 1.12, 56.02), b(10.3, -0.2, 55.5, 12.0, 1.12, 56.02)]
    level.meshes("bamboo door", [(PLASTER, join(door)), (LACQUER, join([b(9.5, 1.05, 55.45, 10.5, 1.22, 56.05), b(9.6, 0, 55.45, 9.72, 1.1, 56.05), b(10.28, 0, 55.45, 10.4, 1.1, 56.05),
                                                                          b(7.8, 7.8, 55.4, 11.2, 8.1, 56.2)])),
                                 (WOOD, b(9.5, 8, 55.6, 10.5, 8.4, 84))])
    # the sign of the monastery: a gust that curls up
    u = np.linspace(0, 1, 60)
    curl = [place(*s(9.5 + np.cos(5.2 * np.pi * t) * 0.92 * (1 - 0.86 * t), 5.2 + np.sin(5.2 * np.pi * t) * 0.92 * (1 - 0.86 * t), 55.58)) for t in u]
    level.meshes("sign", [(INK, tube(curl, 0.13 * np.sin(np.pi * (0.06 + 0.9 * u)) ** 0.6, 8)),
                          (LACQUER, join([b(8, h, 55.5, 11, h + 0.16, 55.7) for h in (3.4, 6.9)] + [b(x, 1.2, 55.52, x + 0.16, 7.9, 55.7) for x in (7.98, 10.86)]))], collide=False)
    for i in range(4):
        level.marker("pinwheel", *s(9.2, 2.2 + i * 0.7, 59 + i * 5), turn=s.turn)
    # the tea house at the end
    house = [b(6, 2, 78.2, 6.3, 8, 86), b(10.6, 2, 78.2, 10.9, 8, 86), b(6, 2, 85.7, 10.9, 8, 86), b(6, 2, 78.2, 9.5, 8, 78.5), b(10.5, 2, 78.2, 10.9, 8, 78.5), b(6, 8, 78.2, 10.9, 8.3, 86)]
    trim = [b(x - 0.14, 2, z - 0.14, x + 0.14, 8, z + 0.14) for x in (6.05, 10.85) for z in (78.3, 82.1, 85.95)]
    glow = [b(5.95, 3.6, 79.4, 6.35, 5.6, 81.2), b(5.95, 3.6, 83.0, 6.35, 5.6, 84.8), b(7.2, 3.6, 85.65, 9.6, 5.6, 86.05)]
    bake_ao(house, 1.6, 20)
    cx, cy, cz = s(8.45, 8.1, 82.1)
    roof = [(m, p.moved(place(cx, cy, cz))) for m, p in roof_parts(0, (2.6, 4.1), (0.0, 1.6), 1.9, 0.45, 0.8, 8, 21)]
    level.meshes("tea house", [(PLASTER, join(house)), (LACQUER, join(trim)), (SHOJI, join(glow)), (WOOD, b(6.2, 1.9, 78.3, 10.7, 2.03, 85.8)), *roof])
    level.marker("light", *s(8.4, 5.6, 82), radius=7.0, r=9.0, g=5.0, b=2.2)
    level.marker("glowflower", *s(11.6, 0, 47))
    level.marker("checkpoint", *s(4, 0, 46))
    level.marker("hint", *s(9, 0, 52), radius=5.0, says="Too narrow for me, but not for the wind.|If only I were as small as Pip!")
    level.marker("light", *s(8.4, 5.6, 81), radius=7.0, r=9.0, g=5.0, b=2.2)
    level.lantern("bamboo", "Through the Bamboo", s(8.4, 3.4, 83))
    level.air([s(10, 2.6, z) for z in np.arange(60, 77, 3.4)])


def ferry(level):
    s = FERRY
    level.marker("glowflower", *s(-4, 0, 95))
    level.marker("glowflower", *s(-4, 0, 155))
    level.marker("checkpoint", *s(3.5, 0, 98))
    level.marker("checkpoint", *s(3, 0, 151))
    level.marker("boat", *s(-4, 1, 111), group="ferry")
    level.marker("dock", *s(-4, 1, 142), group="ferry")
    level.lantern("ferry", "The Paper Ferry", s(0, 1.4, 149), "ferry")
    level.marker("hint", *s(-4, 0, 101), radius=5.0, says="A boat without a sail. It goes wherever the wind goes.")
    level.marker("hint", *s(-4, 0, 157), radius=5.0, says="An island is sleeping down there in the clouds.|A whirl of wind around it would lift it.")
    for z, e in ((106.3, 1), (145.7, -1)):                      # jetties beside the way of the boat
        for x in (-6.2, -1.8):
            a, b_ = s(x - 0.45, -0.12, z - 1.5 * e), s(x + 0.45, 0.03, z + 1.7 * e)
            level.meshes("jetty", [(WOOD, corner_box(*a, *b_, 0.02, 0.7)), (LACQUER, join([tube([place(*s(x + d, -1.6, z + 1.4 * e)), place(*s(x + d, 0.9, z + 1.4 * e))], 0.09, 8) for d in (-0.45, 0.45)]))])
    level.air([s(-4, 3.2, z) for z in (112, 118, 124, 130, 136)])
    # the island that overslept: a small copy of the others, with a tree and a shrine
    x, y, z = s(-4, -13, 186)
    v = Volume((-9, -9, -11), (9, 9, 2), 0.4)
    gx, my, h = v.grids()
    f = np.hypot(np.maximum(np.abs(gx) - 1.5, 0), np.maximum(np.abs(my) - 1.5, 0)) - 5.0 + 0.35 * v.noise(9, 5.0)
    v.d = np.maximum((f + 0.62 * np.maximum(-h - 0.6, 0) ** 1.1 + 0.9 * v.noise(4, 4.0) * smoothstep(0.2, 1.6, -h)) * 0.8, h * np.ones_like(f)).astype(np.float32)
    pos, tri = v.mesh()
    n = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    flat = smoothstep(0.75, 0.92, n[:, 2])
    r = np.hypot(pos[:, 0], pos[:, 1])
    stone = smoothstep(2.4, 1.9, r + 0.3 * _fine(pos[:, 0], pos[:, 1]))
    body = Part(pos, tri, None, n, np.stack([(1 - stone) * flat, 0 * flat, stone * flat, v.occlusion(pos, n, 16, 8.0)], 1))
    node_at = (x, y, z)
    level.g.node("sleeper", level.g.mesh("sleeper", [(M + "Island", body)]), pos=place(*node_at),
                 extras={"kind": "sleeper", "group": "sleeper", "rise": 13.0, "radius": 15.0, "turns": 1.75, "collide": False})
    parent = len(level.g.nodes) - 1
    for asset, dx, dz, turn, scale in (("Monastery/BlossomTree", 3.5, -3.1, 0.6, 0.55), ("Monastery/StoneLantern", -2.7, -1.6, 0.3, 0.9), ("Monastery/StoneLantern", -2.7, 1.9, 0.0, 0.9)):
        level.g.node("tree", pos=place(dx, -0.02, dz), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", "moves": True}, parent=parent)
    level.lantern("sleeper", "The Island That Overslept", s(-4, 1.4, 186), "sleeper")
    level.air([(s(-4, 0, 186)[0] + 11 * np.cos(a), s(-4, 6, 186)[1], s(-4, 0, 186)[2] + 11 * np.sin(a)) for a in np.arange(10) * np.pi / 5 + 0.3])


def storm(level):
    s = STORM
    level.marker("glowflower", *s(-4, 0, 217))
    level.marker("checkpoint", *s(3, 0, 214.5))
    level.marker("garden", *s(-4, 0, 240), radius=8.0)
    level.marker("storm", *s(-22, 7, 240), group="storm")
    level.marker("basin", *s(14, 0, 240))
    level.lantern("storm", "Rain in the Right Place", s(-4, 1.4, 221), "storm")
    level.marker("hint", *s(-4, 0, 221), radius=5.0, says="That storm is after the garden, and the pond is dry.|Lead it around on the wind. Not across!")
    x, y, z = s(14, 0, 240)
    bowl = lathe([(3.1, -0.6), (3.1, 0.42), (2.95, 0.52), (2.7, 0.5), (2.55, 0.12), (0, 0.08)], 40, place(x, y, z))
    bake_ao([bowl], 1.0, 24)
    level.meshes("basin", [(STONE, bowl)])
    x, y, z = s(-4, 0, 240)
    level.prop("Monastery/BlossomTree", x, y - 0.05, z, 0.8, 0.9)
    for a in np.arange(8) * np.pi / 4 + 0.2:
        level.prop("Nature/FlowersWhite" if int(a * 4) % 2 else "Nature/FlowersYellow", x + 4.4 * np.cos(a), y, z + 4.4 * np.sin(a), a, 1.1, collide=False, shadow=False)
    level.mangoes([(x + 6.8 * np.cos(a), z + 6.8 * np.sin(a)) for a in np.arange(6) * np.pi / 3 + 0.5])


def clouds(level):
    s = CLOUD
    level.marker("glowflower", *s(-84, 0, 108))
    level.marker("checkpoint", *s(-77.5, 0, 111))
    level.marker("cloudchild", *s(-84, 5, 120), group="cloud")
    for i, (x, y, z) in enumerate(((-94, 7, 126), (-84, 9, 132), (-74, 6, 126), (-98, 10, 146), (-88, 7, 152), (-78, 11, 152), (-68, 8, 146))):
        level.marker("hideout", *s(x, y, z), round=1 if i < 3 else 2)
    level.lantern("cloud", "Caught a Cloud", s(-78, 1.4, 104), "cloud")


def courtyard(level):
    s = GATE
    level.marker("glowflower", *s(-4, 0, 274))
    level.marker("checkpoint", *s(6.5, 0, 271.5))
    level.marker("goat", *s(-4, 0, 288), radius=8.0, turn=s.turn)
    level.marker("kite", *s(-12, 8, 285), group="kites", phase=0.0)
    level.marker("kite", *s(5, 8, 285), group="kites", phase=0.5)
    level.lantern("gate", "Knock, Goat, Knock", s(-4, 1.6, 307))
    level.marker("hint", *s(-4, 0, 275), radius=5.0, says="An old gate, and an old goat. Both are stubborn.|A gust from behind turns even a goat around.")
    # the pagoda and what is hidden on top of it
    x, z = PAGODA
    y = 8.0
    level.prop("Monastery/Pagoda", x, y - 0.05, z, clear=8.5)
    level.marker("glowflower", x - 8.2, y, z + 5.0)
    level.marker("goat", x + 8.0, y, z + 6.0, radius=5.0)
    # the terrace behind the hall
    level.marker("glowflower", 4.5, 8, -40)
    level.marker("checkpoint", -4.5, 8, -40)
    level.lantern("chimes", "What the Wind Hums", (0, 9.1, -39), "chimes")
    level.prop("Monastery/WindGate", *(0, 7.95, -46.4), clear=2)
    level.prop("Monastery/WindGate", 0, 7.95, 19.4, clear=2)
    level.prop("Monastery/WindGate", *CROSSING[:1], 1.95, 56.2, clear=2)
    level.marker("glowflower", 4.4, 2, 47.5)
    level.marker("checkpoint", -4.4, 2, 47.5)


def chimes(level):
    level.marker("chime", PAGODA[0], 42.5, PAGODA[1], note=5)
    level.marker("chime", 31, 7 + 1.3, 84, note=1)
    level.marker("chime", -76, 15 + 1.3, -28, note=2)
    level.marker("chime", *GATE(-4, 15.6, 306), note=3)
    level.marker("chime", *FERRY(-4, -8.5, 128), note=4)
    # mangoes show the way up around the pagoda, from the lookout on the hall
    for i in range(10):
        a, up = -1.9 - i * 0.55, i / 9
        level.marker("mango", PAGODA[0] + np.sin(a) * (14.5 - 3 * up), 27 + 14.5 * up, PAGODA[1] + np.cos(a) * (14.5 - 3 * up))
    for x, z, y in ((31, 84, 7), (-76, -28, 15), (34, 26, 6), (-24, 36, 6)):
        level.mangoes([(x + 1.5 * np.cos(a), z + 1.5 * np.sin(a)) for a in np.arange(4) * np.pi / 2 + 0.4], below=y + 1)
        level.prop("Monastery/PineLow", x - 0.6, y - 0.05, z - 1.3, x, 0.7, clear=1)


def mangoes(level):
    for a, b in BRIDGES[:6]:
        a, b = np.array(a), np.array(b)
        n = int(np.linalg.norm(b - a) / 4.5)
        for t in np.linspace(0.12, 0.88, n):
            level.marker("mango", *(a + (b - a) * t + [0, 0.95 - 0.088 * np.linalg.norm(b - a) * t * (1 - t), 0]))
    level.line((-4, 96), (4, 96), 3)
    level.mangoes([(CROSSING[0] + 5.6 * np.cos(a), CROSSING[1] + 4.6 * np.sin(a)) for a in np.arange(6) * np.pi / 3 + 0.5])
    level.line((-10, 12), (10, 12), 5)
    level.line((14.4, -14), (14.4, -25), 4)
    level.line((-14.4, -8), (-14.4, -22), 4)
    level.mangoes([(PAGODA[0] + 9.2 * np.cos(a), PAGODA[1] + 9.2 * np.sin(a)) for a in np.arange(8) * np.pi / 4 + 0.2])
    level.mangoes([(6 * np.cos(a), -39 + 6 * np.sin(a)) for a in np.arange(5) * np.pi * 0.4 + 0.3])
    level.line((52, 62), (52, 54), 3)
    level.mangoes([(-42, 56), (-36, 68), (-44, 68)])
    level.line((-8, -60), (4, -60), 4)
    # on the way of the bells, where the first ribbon carries him
    level.air([BELLS(4.3, 6.2, 20), BELLS(5.2, 6.8, 31), BELLS(-5.0, 7.3, 31.5), BELLS(-5.2, 6.8, 20)])


def scenery(level, rng):
    """Plants, lanterns and banners. Nothing with a trunk stands where a puzzle needs room."""
    p = level.prop
    y = level.ground
    for x, z in ((3.4, 99), (-3.4, 86), (3.4, 86), (2.9, 44.5), (-2.9, 44.5), (3.2, 20.4), (-3.2, 20.4), (12.9, 15), (-12.9, 15), (52, 65), (52, 52), (-35, 1), (-35, 7), (-34.5, 56), (3, -48), (-3, -48),
                 (-16, 30 - 46), (60, 9), (-23, -13), (-15, -25)):
        p("Monastery/StoneLantern", x, y(x, z) - 0.03, z, rng.uniform(0, 1), 1.0, clear=1.0)
    for x, z, t in ((-5.8, 99.5, 0.2), (6.6, 97, 0.4), (15.4, 17, 0), (-15.4, 17, 0), (-15.8, -1, 0), (15.8, -2, 0), (66, 65, 0.3), (49.8, 51.5, 0), (-45.5, 10, 0), (-46, 70, 0), (6.6, -59, 0)):
        p("Monastery/Banner", x, y(x, z), z, t, clear=0.8)
    trees = [("BlossomTree", 6.6, 90, 1.0), ("PineTall", -7.0, 94.5, 1.0), ("PineLow", -6.6, 86.5, 1.1), ("MapleTree", 5.8, 53.6, 1.0), ("PineLow", -6.4, 53.2, 1.0),
             ("PineTall", 16.4, -7.5, 1.05), ("PineLow", -16.2, -8.5, 1.2), ("BlossomTree", -20.5, -20, 1.15), ("PineTall", -24.6, -15.6, 1.0), ("MapleTree", -15, -14.8, 0.8),
             ("PineTall", -15.0, -25.6, 0.9), ("MapleTree", 34.5, -14.2, 1.0), ("BlossomTree", 19.2, -28.6, 0.95), ("PineLow", 34, -28.5, 1.2),
             ("MapleTree", 6.2, -44.2, 0.95), ("PineTall", -6.4, -44, 1.0), ("PineTall", 65.6, 52, 1.0), ("BlossomTree", 65, 62.5, 0.85), ("PineLow", 49.8, 66, 1.0),
             ("MapleTree", 65.6, 8.6, 0.8), ("PineLow", 50, -2.6, 0.9), ("PineTall", -37, -4.6, 0.75), ("MapleTree", -36, 12.4, 0.75),
             ("PineTall", -36, 70, 0.9), ("BlossomTree", -34.8, 53.4, 0.8), ("BambooTall", 6.5, -66.5, 1.0), ("BambooTall", 3.6, -67.5, 0.9), ("BambooTall", -4.6, -67.6, 0.95), ("BambooYoung", 6.9, -62, 1.0),
             ("BambooYoung", 1.2, -67, 1.1), ("BambooTall", -12.4, -57.4, 0.8), ("BambooYoung", 6.6, -57, 1.0)]
    for name, x, z, scale in trees:
        p("Monastery/" + name, x, y(x, z) - 0.06, z, rng.uniform(0, 6.28), scale, clear=1.3)
    # keep the ways and the puzzles open
    level.full += [*[(*BAMBOO(a, 0, b)[::2], 1.6) for a, b in ((6, 48), (7.5, 50), (9, 52), (10, 54), (11.6, 44), (11.6, 46), (11.6, 48))], (0, 0, 13.5), (GATE.at[0], -18, 8), (-8.4, -93, 3.2), (-8.4, -97, 3.2), *[(n["translation"][0], n["translation"][2], 1.1) for n in level.g.nodes
                                                       if n.get("extras", {}).get("kind") in ("glowflower", "checkpoint", "lantern", "travel", "spawn", "mango", "chime")]]
    counts = {}
    for kinds, count, spacing, scale, options in ((("RockSmall", "RockMedium"), 60, 1.2, (0.35, 0.8), {}), (("BushGreen", "BushRed", "Fern", "Fern"), 90, 1.0, (0.55, 0.95), dict(collide=False)),
                                                  (("FlowersWhite", "FlowersYellow"), 120, 0.6, (0.7, 1.1), dict(collide=False, shadow=False))):
        placed = 0
        for _ in range(count * 60):
            shape = ISLANDS[rng.choice(len(ISLANDS), p=AREA)]
            x, z = shape[0] + rng.uniform(-1, 1) * shape[2], shape[1] + rng.uniform(-1, 1) * shape[3]
            f = footprint(x, z, shape)
            if f > -0.5 or path_distance(x, z) < 1.8 or not level.free(x, z, spacing * 0.6) or any(np.hypot(x - a, z - b) < r + 0.4 for a, b, r in COURTS) and spacing > 1:
                continue
            if rng.random() > smoothstep(-6.5, -0.8, f) + 0.12 or abs(x) < 12.6 and -25 < z < -11:
                continue
            h = level.ground(x, z)
            if abs(h - shape[5]) > 0.4:
                continue
            p("Nature/" + kinds[rng.integers(len(kinds))], x, h - 0.05, z, rng.uniform(0, 6.28), rng.uniform(*scale), **options)
            level.full.append((x, z, spacing * 0.5))
            placed += 1
            if placed == count:
                break
        counts[kinds[0]] = placed
    print("scattered", counts)


AREA = np.array([s[2] * s[3] for s in ISLANDS], float)
AREA /= AREA.sum()


def far_islands(level, rng):
    """Islands that nobody can reach. One mesh each for three shapes, set around the world at many sizes."""
    shapes = []
    for k in range(3):
        v = Volume((-11, -11, -20), (11, 11, 14), 0.75)
        gx, gy, h = v.grids()
        n1, n2 = v.noise(40 + k, 9.0), v.noise(50 + k, 3.6)
        f = np.hypot(gx * (1 + 0.25 * k), gy) - 7.5 + 0.8 * n1
        d = np.maximum((f + 0.55 * np.maximum(-h - 0.5, 0) + 1.1 * n2 * smoothstep(0, 2, -h)) * 0.8, h * np.ones_like(f))
        for _ in range(2 + k):
            a, r = rng.uniform(0, 6.28), rng.uniform(1, 4)
            tall = rng.uniform(5, 11)
            q = np.hypot(gx - np.cos(a) * r, gy - np.sin(a) * r) - 1.9 + 0.17 * h + 0.6 * n2
            d = np.minimum(d, np.maximum(q * 0.8, h - tall))
        v.d = d.astype(np.float32)
        pos, tri = v.mesh()
        n = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
        flat = smoothstep(0.7, 0.9, n[:, 2])
        shapes.append(level.g.mesh(f"far island {k}", [(M + "Island", Part(pos, tri, None, n, np.stack([flat, 0 * flat, 0 * flat, v.occlusion(pos, n, 14, 9.0)], 1)))]))
    for i in range(26):
        a = i * 2.39996 + rng.uniform(-0.2, 0.2)
        r = 135 + 13 * i * (0.6 + 0.4 * rng.random())
        size = rng.uniform(0.9, 2.0) * (0.8 + r / 260)
        y = rng.uniform(-8, 34) if i % 3 else rng.uniform(20, 70)
        level.g.node("far island", shapes[i % 3], pos=place(np.sin(a) * r, y, np.cos(a) * r), rot=rng.uniform(0, 6.28), scale=size, extras={"collide": False, "shadow": False})
        if i in (5, 14, 20):
            level.prop("Monastery/Pagoda", np.sin(a) * r, y - 0.5, np.cos(a) * r, rng.uniform(0, 1.5), 0.42 * size, collide=False, shadow=False)


def cloud_sea(level):
    """A wide disc whose rings get wider with the distance. Its shader makes the clouds."""
    r = np.concatenate([np.linspace(0, 150, 61), 150 * (1100 / 150) ** np.linspace(0.04, 1, 34)])
    a = np.linspace(0, 2 * np.pi, 129)
    pos = np.stack([np.cos(a)[None] * r[:, None], np.sin(a)[None] * r[:, None], np.full((len(r), len(a)), CLOUDS)], -1).reshape(-1, 3)
    from artlib import grid_faces
    tri = grid_faces(len(r), len(a))
    p = Part(pos, tri, None, np.tile([0, 0, 1.0], (len(pos), 1)))
    good = np.linalg.norm(np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]]), axis=1) > 1e-9
    face = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])[good][:, 2].mean()
    p.tri = tri[good] if face > 0 else tri[good][:, ::-1]
    level.meshes("cloud sea", [(SEA, p)], collide=False, shadow=False)


def main():
    resources = Path(sys.argv[1])
    rng = np.random.default_rng(8)
    v = sculpt()
    print(f"sculpted {v.d.shape} in {time.time() - START:.0f} s")
    level = Level(v)
    level.marker("killzone", 0, -26, 0, height=-26.0)
    for i, (a, b) in enumerate(BRIDGES):
        bridge(level, i, a, b)
    bells(level)
    courtyard(level)
    hall(level)
    bamboo_way(level, rng)
    ferry(level)
    storm(level)
    clouds(level)
    chimes(level)
    mangoes(level)
    scenery(level, rng)
    far_islands(level, rng)
    cloud_sea(level)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    pos, tri = v.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    for (i, j), chunk in chunks(terrain, 28.0):
        level.meshes(f"terrain {i} {j}", [(GROUND, chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    level.g.write(resources / "Levels" / "CloudMonastery" / "CloudMonastery.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
