"""Builds Frostcap Springs: the landing, the meadow, the steam terraces, the warm grotto, the boiling lake and the peak.

Usage: python frostcap_springs.py <resources directory of the platformer>
Everything here is written in the axes of the game (X east, Y up, south is +Z, metres). place() turns them into Blender's.
Gameplay nodes carry glTF extras, see the classes in org.jmonkeyengine.games.jaime.worlds.frostcap.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, box, join, smooth_normals, tube, unit  # noqa: E402
from volume import Volume, chunks, polyline_distance, smoothstep, waves  # noqa: E402

START = time.time()
GROUND, ROCK, ICE, WOOD, BRASS, SINTER = "Frost/Ground", "Frost/Rock", "Frost/Ice", "Nature/Planks", "Cove/Brass", "Frost/Sinter"

# x, z, radius, height: places that are level, so that a ball stays where it is put
LANDING = (0, 82, 13, 1.7)
MEADOW = (0, 48, 25, 5.0)
TERRACE = (-46, 41, 14.5, 8.0)
COURT = (35, 14, 7.5, 10.5)
CAMP = (48, -2, 14.5, 15.0)
FIELD = (-45, -7, 13.5, 14.0)
PEAK = (0, -62, 11, 34.0)
PLACES = [LANDING, MEADOW, TERRACE, COURT, CAMP, FIELD, PEAK]
SHELF = (-20, 20, -5.2, 13, 7.0)                               # x0, x1, z0, z1, height
LAKE = (-12, 12, -32, -4, 6.5)
FAR_BANK = (-14, 14, -45, -30.8, 7.0)
STEAM_LEDGE = (-46, 20.5, 7.5, 15.0)
FRIEND_LEDGE = (-46, -26.5, 6.5, 22.5)
ALCOVE = (43.5, 14.0)                                          # below the camp, behind the door of ice

TRAILS = [  # x, z, height of the middle, and half the width
    ([(0, 74, 2.0), (0, 69, 5.0)], 4.0),
    ([(-22, 46, 5.0), (-33, 43, 8.0)], 3.2),
    ([(21, 46, 5.0), (31, 46, 5.0)], 3.4),
    ([(0, 26, 5.0), (0, 10, 7.0)], 2.75),
    ([(0, -56, 34.0), (0, -46, 33.4)], 3.0),
    ([(18, 6, 7.0), (29, 12, 10.5)], 2.8),
    ([(40, 11.0, 10.5), (42, 4.0, 15.0)], 2.4),
    ([(-16, 7, 7.0), (-28, 9, 10.5), (-35, 2, 14.0)], 2.8),
    ([(52, -13, 15.0), (55, -32, 19.5), (42, -50, 25.0), (23, -60, 30.0), (6, -62, 34.0)], 2.6),
]
RACE = [(-5, -66, 34), (-20, -76, 32), (-38, -75, 29.6), (-52, -63, 27.2), (-58, -48, 25), (-71, -37, 22.6), (-79, -20, 20), (-70, -4, 17.6),
        (-67, 12, 15.4), (-78, 27, 12.8), (-77, 45, 10.4), (-67, 58, 8.2), (-62, 71, 6.2), (-46, 80, 4.2), (-28, 79, 2.6), (-14, 82, 1.7)]
TRACK_HALF = 3.4
GROTTO = (36, 62, 33, 59, 5.0)

_edge, _roll, _peak, _fine = waves(21), waves(22), waves(23), waves(24)


def place(x, y, z):
    """From the axes of the game to Blender's."""
    return np.array([x, -z, y], float)


def spline(points, steps=14):
    """A smooth way through all points (Catmull-Rom). The game reads the result as it is."""
    p = np.array(points, float)
    p = np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    t = np.linspace(0, 1, steps, endpoint=False)[:, None]
    out = [0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3)
           for a, b, c, d in zip(p, p[1:], p[2:], p[3:])]
    return np.vstack([*out, p[-2]])


TRACK = spline(RACE)


def rect(x, z, x0, x1, z0, z1):
    """Distance to a rectangle, negative inside."""
    dx, dz = np.maximum(x0 - x, x - x1), np.maximum(z0 - z, z - z1)
    return np.where((dx > 0) & (dz > 0), np.hypot(np.maximum(dx, 0), np.maximum(dz, 0)), np.maximum(dx, dz))


def height(x, z):
    """The ground without caves."""
    wild = 1.6 * _edge(x / 7, z / 7) + 0.6 * _edge(x / 2.5, z / 2.5)
    r = np.hypot(x, z + 48) + wild
    h = np.interp(r, [0, 10, 18, 30, 45, 62, 90, 130], [35, 34, 29, 22, 16, 11, 7, 5])
    h = h + 3.5 * np.maximum(_peak(x / 22, z / 22), -0.4) * smoothstep(14, 30, r)
    # ridges between the places
    h = np.where(np.abs(z - 19) < 14, np.maximum(h, 15.5 + 1.5 * _roll(x / 9, z / 9) - 0.35 * np.maximum(np.abs(z - 19 + 0.5 * wild) - 4.0, 0) ** 2
                                                 - 14 * smoothstep(30, 44, np.abs(x))), h)
    h = np.maximum(h, 21 - 0.05 * np.maximum(np.hypot(x - 53, z - 46) + wild - 12, 0) ** 2)
    # the coast
    coast = np.hypot(x / 88, (z - 3) / 91) + 0.012 * wild
    h = np.where(coast > 0.93, np.minimum(h, 9 - 170 * (coast - 0.93)), h)
    south = smoothstep(62, 74, z) * smoothstep(62, 34, np.abs(x + 12) + 2.5 * wild)
    h = h + (np.interp(z + 0.6 * wild, [70, 90, 95, 101], [4, 1.5, -0.8, -5]) + 0.004 * np.maximum(np.abs(x + 12) - 20, 0) ** 2 - h) * south

    for cx, cz, radius, top in PLACES:
        d = np.hypot(x - cx, z - cz) + 0.5 * wild
        h = h + (top - h) * smoothstep(radius + 1.6, radius - 0.2, d)
    # a bank around the camp keeps balls and imps inside
    d = np.hypot(x - CAMP[0], z - CAMP[1])
    h = h + (np.maximum(h, CAMP[3] + 2.0 * smoothstep(CAMP[2] - 3.5, CAMP[2] - 0.5, d)) - h) * smoothstep(CAMP[2] + 3.0, CAMP[2] + 1.4, d + 0.3 * wild)
    x0, x1, z0, z1, top = SHELF
    h = h + (top - h) * smoothstep(1.2, -0.6, rect(x, z, x0, x1, z0, z1) + 0.4 * wild)
    x0, x1, z0, z1, top = FAR_BANK
    h = h + (top - h) * smoothstep(1.2, -0.6, rect(x, z, x0, x1, z0, z1) + 0.4 * wild * (z < -34))
    x0, x1, z0, z1, top = LAKE
    h = np.where(rect(x, z, x0, x1, z0, z1) < 2, np.minimum(h, np.interp(rect(x, z, x0, x1, z0, z1) + 0.12 * wild, [-1.6, -0.2, 0.35, 0.5], [2.5, 3.5, 7.0, 60])), h)
    for cx, cz, radius, top in (STEAM_LEDGE, FRIEND_LEDGE):
        d = np.hypot(x - cx, z - cz) + 0.3 * wild
        h = h + (top - h) * smoothstep(radius + 0.7, radius - 0.2, d)
    for points, half in TRAILS:
        d, y = polyline_distance(x, z, points)
        h = h + (y - h) * smoothstep(half + 1.5, half - 0.1, d)
    # the race: a groove with banks
    d, y = polyline_distance(x, z, TRACK)
    groove = y + 0.035 * d ** 2 + 0.9 * smoothstep(TRACK_HALF, TRACK_HALF + 1.1, d)
    mine = smoothstep(TRACK_HALF + 3.2, TRACK_HALF + 1.4, d)
    ends = smoothstep(9.0, 13.0, np.hypot(x - PEAK[0], z - PEAK[1])) * smoothstep(6, 13, np.hypot(x + 14, z - 82))
    h = h + (np.where(ends < 1, np.minimum(groove, y + (groove - y) * ends), groove) - h) * mine
    return h


def room(x, y, z, x0, x1, y0, y1, z0, z1):
    """Distance to a box."""
    return np.maximum(np.maximum(np.maximum(x0 - x, x - x1), np.maximum(z0 - z, z - z1)), np.maximum(y0 - y, y - y1))


def sculpt():
    v = Volume((-94, -103, -6), (94, 96, 44), 0.6)
    x, minus_z, y = v.grids()
    z = -minus_z
    h = height(*np.broadcast_arrays(x[:, :, 0], z[:, :, 0]))
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    cliff = smoothstep(0.8, 2.0, slope)
    for axis in (0, 1):
        cliff = np.maximum(cliff, np.maximum(np.roll(cliff, 1, axis), np.roll(cliff, -1, axis)))
    ways = np.min([polyline_distance(x[:, :, 0], z[:, :, 0], p)[0] - half for p, half in TRAILS]
                  + [polyline_distance(x[:, :, 0], z[:, :, 0], TRACK)[0] - TRACK_HALF - 0.6], axis=0)
    cliff = cliff * smoothstep(0.2, 1.2, ways)
    big, small = v.noise(5, 11.0), v.noise(6, 3.8)
    layers = np.abs(((y + 0.18 * x + 1.2 * big) / 2.6) % 1 - 0.5)  # tilted beds of rock
    carve = 1.0 * big + 0.4 * small + 0.9 * (layers - 0.25)
    d = (y - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + carve * cliff[..., None] * 0.8
    rough = 0.8 * big + 0.4 * small

    def cut(distance, floor):
        nonlocal d
        d = np.maximum(d, -(distance + rough * smoothstep(floor + 0.6, floor + 2.6, y)))

    # the warm grotto: a gate that is 2 m wide, a hall, and a hole in its roof
    x0, x1, z0, z1, floor = GROTTO
    d = np.maximum(d, -room(x, y, z, 24, 32.5, floor, floor + 6, 42, 50))
    d = np.maximum(d, -room(x, y, z, 31, 38, floor, floor + 3.6, 44.4, 47.6))
    cut(room(x, y, z, x0, x1, floor, 17, z0, z1), floor)
    ledge = room(x, y, z, 55, 66, 0, 11, 30, 62)
    d = np.minimum(d, np.maximum(ledge, y - 11))
    d = np.maximum(d, -(np.hypot(x - 49, z - 45) - 4.5 + 0.6 * small) * np.where(y > 13, 1, 0) - 99 * (y <= 13))
    # the alcove below the camp
    d = np.maximum(d, -room(x, y, z, ALCOVE[0] - 4.5, ALCOVE[0] + 3, 10.5, 13.2, ALCOVE[1] - 1.7, ALCOVE[1] + 1.7))
    v.d = gaussian_filter(d.astype(np.float32), 0.5)
    return v


# Where no snow lies: x, z, half sizes, and whether it is warm there and how fast it melts a ball
BARE = [(-54, 47, 3.2, 3.2), (-38, 47, 3.2, 3.2), (-46, 31, 3.4, 3.4), (49, 46, 14, 14), (43.5, 14, 4, 2.2), (0, -38.5, 3, 3)]
WARM = [(28.5, 46, 4.0, 3.6, 0.16)]


def bare(x, z):
    """1 in the middle of a place without snow, 0 where snow lies. Softer than the rules of the game."""
    out = np.zeros(np.shape(x))
    for cx, cz, hx, hz, *_ in BARE + WARM:
        out = np.maximum(out, smoothstep(0.7, -0.5, rect(x, z, cx - hx, cx + hx, cz - hz, cz + hz) + 0.5 * _fine(x / 1.7, z / 1.7)))
    return out


def paint(v, pos, normal):
    """Vertex weights for the ground: snow, sinter, trodden or icy snow, and baked occlusion."""
    x, z, y = pos[:, 0], -pos[:, 1], pos[:, 2]
    ao = v.occlusion(pos, normal, rays=16, reach=14.0)
    n1 = _fine(x / 2.4, z / 2.4)
    warm = bare(x, z)
    cave = (rect(x, z, 32, 68, 30, 62) < 0) & (height(x, z) > y + 1.5)
    sinter = np.maximum(warm, cave * 0.8)
    lake = smoothstep(1.4, 0.2, rect(x, z, *LAKE[:4]) + 0.3 * n1)
    sinter = np.maximum(sinter, lake)
    shore = smoothstep(1.5, 0.9, y + 0.25 * n1)
    ice = smoothstep(2.6, 1.9, polyline_distance(x, z, TRACK)[0]) * (y > 1.9)
    sinter = np.clip(np.maximum(sinter, shore), 0, 1)
    ice = np.clip(ice, 0, 1) * (1 - sinter)
    snow = np.clip(1 - sinter - ice, 0, 1)
    return np.stack([snow, sinter, ice, ao], 1)


def slab(x0, x1, y0, y1, z0, z1, bevel=0.08):
    """A box between two corners."""
    return box((x1 - x0, z1 - z0, y1 - y0), place((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), bevel)


class Level:
    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()

    def ground(self, x, z, below=1e9):
        y = self.v.ground(x, -z, below)
        if y is None:
            raise ValueError(f"no ground at {x}, {z}")
        return y

    def marker(self, kind, x, y, z, /, turn=None, name=None, **extras):
        if kind in ("mango", "lantern", "chime") and self.v.sample(place(x, y, z)[None])[0] < 0.25:
            raise ValueError(f"{kind} is inside the ground at {x}, {y}, {z}")
        if name:
            extras["name"] = name
        self.g.node(name or kind, pos=place(x, y, z), rot=turn, extras={"kind": kind, **extras})

    def on(self, kind, x, z, lift=0.0, below=1e9, **extras):
        self.marker(kind, x, self.ground(x, z, below) + lift, z, **extras)

    def prop(self, asset, x, y, z, turn=0.0, scale=1.0, **extras):
        self.g.node(asset.split("/")[-1], pos=place(x, y, z), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def meshes(self, name, parts, at=None, **extras):
        """Parts are in the place where they belong; with "at" they become a node there that can move."""
        parts = [(m, p) for m, p in parts if len(p.tri)]
        if at is not None:
            parts = [(m, p.moved(-place(*at))) for m, p in parts]
        self.g.node(name, self.g.mesh(name, parts), pos=None if at is None else place(*at), extras=extras or None)

    def mangoes(self, points, lift=0.9, below=1e9):
        for x, z in points:
            self.on("mango", x, z, lift, below)

    def line(self, a, b, count, lift=0.9, below=1e9):
        self.mangoes([(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for t in np.linspace(0, 1, count)], lift, below)

    def ring(self, x, z, radius, count, lift=0.9, below=1e9):
        self.mangoes([(x + radius * np.sin(a), z + radius * np.cos(a)) for a in np.arange(count) * 2 * np.pi / count], lift, below)

    def ice(self, x0, x1, y0, y1, z0, z1, **extras):
        """A wall of ice that the rules take away."""
        at = ((x0 + x1) / 2, y0, (z0 + z1) / 2)
        self.meshes("ice", [(ICE, slab(x0, x1, y0 - 0.4, y1, z0, z1, 0.12))], at, kind="ice", collide=False, **extras)


def everywhere(level, _):
    level.marker("sea", 0, 0, 0, height=0.0)
    level.marker("killzone", 0, -5, 0, height=-5.0)
    for x, z, hx, hz in BARE:
        y = min(level.ground(x, z, 13 if 30 < x < 64 and z > 8 else 1e9), 40)
        level.marker("bare", x, y - 2, z, x=2.0 * hx, y=6.0, z=2.0 * hz)
    for x, z, hx, hz, heat in WARM:
        level.marker("warm", x, level.ground(x, z, 9) - 2, z, x=2.0 * hx, y=6.0, z=2.0 * hz, heat=heat)
    level.marker("bare", 0, -8, 90, x=190.0, y=9.2, z=30.0)    # the beach


def clearance(x, z):
    """How far a point is from everything that is played on, in metres."""
    d = np.full(np.shape(x), 1e9)
    for cx, cz, radius, _ in [*PLACES, STEAM_LEDGE, FRIEND_LEDGE]:
        d = np.minimum(d, np.hypot(x - cx, z - cz) - radius)
    for x0, x1, z0, z1, _ in (SHELF, LAKE, FAR_BANK):
        d = np.minimum(d, rect(x, z, x0, x1, z0, z1))
    for points, half in TRAILS:
        d = np.minimum(d, polyline_distance(x, z, points)[0] - half)
    return np.minimum(d, polyline_distance(x, z, TRACK)[0] - TRACK_HALF - 1)


def woods(level, rng):
    """Pines and rocks on the slopes. Groves thin out towards the peak, and nothing stands where he plays."""
    n = 9000
    x, z = rng.uniform(-88, 88, n), rng.uniform(-98, 92, n)
    grove = 0.5 + 0.5 * _peak(x / 13 + 40, z / 13)
    free = clearance(x, z)
    x, z, grove, free = (a[free > 0.5] for a in (x, z, grove, free))
    taken = []
    count = {}
    for i in range(len(x)):
        y = level.v.ground(x[i], -z[i], 1e9)
        if y is None or y < 1.7:
            continue
        if y < 17 and rect(x[i], z[i], 32, 66, 30, 62) < 0:
            continue                                           # seen through the hole in the roof of the grotto
        normal = unit(level.v.gradient(place(x[i], y, z[i])[None])[0])
        steep = np.sqrt(max(0, 1 - normal[2] ** 2))
        tree = steep < 0.62 and y < 29 and rng.random() < 1.25 * grove[i] - 0.25 - 0.012 * max(0, y - 15)
        if tree:
            size = rng.choice(["PineTall", "PineMedium", "PineSmall"], p=[0.38, 0.36, 0.26])
            room, scale, sink = {"PineTall": (2.7, 1, 0.3), "PineMedium": (2.1, 1, 0.25), "PineSmall": (1.3, 1, 0.15)}[size]
            if free[i] < room * 0.8:
                size, room = "PineSmall", 1.3
            scale = rng.uniform(0.8, 1.18)
            sink += 1.2 * steep * 0.25
        elif rng.random() < 0.10 and steep < 0.8:
            size = rng.choice(["RockLarge", "RockMedium", "RockSmall"], p=[0.25, 0.4, 0.35])
            room, sink = {"RockLarge": (3.2, 0.7), "RockMedium": (1.9, 0.4), "RockSmall": (1.0, 0.2)}[size]
            if free[i] < room * 0.9:
                continue
            scale = rng.uniform(0.75, 1.3)
        else:
            continue
        if any((x[i] - a) ** 2 + (z[i] - b) ** 2 < (room + r) ** 2 * 0.62 for a, b, r in taken):
            continue
        taken.append((x[i], z[i], room))
        count[str(size)] = count.get(str(size), 0) + 1
        level.prop("Frost/" + size, x[i], y - sink * scale, z[i], rng.uniform(0, 6.28), scale)
    print("woods", count)


def caves(level, rng):
    """Crystals that catch the light along the walls of the grotto, and rocks around the boiling lake."""
    level.marker("roof", 48, 5, 46, x=32.0, y=30.0, z=34.0)
    for x, z, s in ((38.5, 35.5, 1.0), (40, 57, 0.9), (47, 34.5, 1.2), (52, 58, 1.1), (45.5, 58.5, 0.8)):
        level.prop("Frost/CrystalsLarge" if s > 0.95 else "Frost/Crystals", x, level.ground(x, z, 9) - 0.15, z, rng.uniform(0, 6.28), s)
    for x, z in ((61.2, 36.5), (61.5, 57)):
        level.prop("Frost/CrystalsLarge", x, level.ground(x, z, 13.5) - 0.15, z, rng.uniform(0, 6.28), 0.9)
    for x, z in ((-12.8, -36), (12.6, -43.6), (-12.4, -43.5), (-18.8, 12), (19, -2.6), (-18.7, -2.5)):
        level.prop("Frost/RockMedium", x, level.ground(x, z) - 0.4, z, rng.uniform(0, 6.28), rng.uniform(0.8, 1.1))


def landing(level, rng):
    level.marker("spawn", 0, level.ground(0, 86) + 0.02, 86, turn=np.pi)
    level.marker("travel", -5, 1.7, 83.5, turn=1.57, world="LanternHarbor")
    level.on("checkpoint", 5, 66.5)
    level.line((0, 82), (0, 76), 4)
    level.line((8, 84), (14, 80), 4)


def meadow(level, rng):
    level.ring(0, 48, 15, 10)
    # A pillar for a snow monkey, or for good jumps from a big ball
    x, z = 13, 58
    y = level.ground(x, z)
    level.meshes("pillar", [(ROCK, stone_tower(x, z, y - 0.6, y + 6.4, 1.5, rng))])
    level.marker("chime", x, y + 7.6, z, note=1)
    # The wall of ice in the gorge
    y = level.ground(0, 20)
    level.ice(-3.6, 3.6, y, y + 5.2, 19.2, 20.4, breaks=1.0)
    level.meshes("lintel", [(ROCK, slab(-6, 6, y + 5.0, y + 8.6, 18.6, 21.0, 0.3))])
    level.on("checkpoint", -4.5, 27.5)


def stone_tower(x, z, low, high, radius, rng):
    """Slabs of rock on top of each other."""
    parts, y = [], low
    while y < high - 0.05:
        h = min(rng.uniform(0.7, 1.3), high - y)
        if high - y - h < 0.5:
            h = high - y
        turn = rng.uniform(0, np.pi)
        c, s = np.cos(turn), np.sin(turn)
        p = box((2 * radius * rng.uniform(0.86, 1.0), 2 * radius * rng.uniform(0.86, 1.0), h), (0, 0, h / 2), 0.16)
        parts.append(p.moved(place(x, y, z), np.array([[c, -s, 0], [s, c, 0], [0, 0, 1.0]])).with_color(b=rng.random()))
        y += h
    return join(parts)


def steam_terrace(level, rng):
    g = level.ground
    for x, z, height in ((-54, 47, 1.9), (-38, 47, 1.9), (-46, 31, 1.9)):
        level.on("vent", x, z, radius=0.62, pipe="three", height=height)
    level.on("lantern", -48, 20, 1.2, id="steam", name="Under Pressure")
    level.on("checkpoint", -35, 39)
    level.on("vent", -56.5, 36.5, radius=0.55, pipe="small", height=5.2)
    y = g(-53.5, 33.5)
    level.meshes("pillar", [(ROCK, stone_tower(-54, 33, y - 0.6, y + 3.6, 1.3, rng))])
    level.marker("chime", -54, y + 4.8, 33, note=4)
    level.ring(-46, 41, 6, 6)
    level.line((-50, 22), (-42, 22), 4)
    level.line((-26, 45), (-32, 43.5), 3)


def grotto(level, rng):
    for x, z in ((50.5, 39), (50.5, 53)):
        level.on("vent", x, z, below=12, radius=0.62, pipe="two", height=3.4)
    level.on("lantern", 59, 46, 1.2, below=14, id="gate", name="Slim Fit")
    level.line((38, 46), (52, 46), 5, below=10)
    level.line((58.5, 37), (58.5, 42), 3, below=14)
    level.line((58.5, 50), (58.5, 55), 3, below=14)
    for x, y, z, r in ((29.5, 8, 46, 14), (43, 9.5, 41, 26), (48, 9, 53, 26), (57, 14, 46, 22)):
        level.marker("light", x, y, z, radius=float(r), r=3.4 * r, g=2.0 * r, b=1.0 * r)


def shelf_and_lake(level, rng):
    level.on("checkpoint", 10, 8)
    level.line((-14, 0), (14, 0), 6)
    x0, x1, z0, z1, y = LAKE
    level.marker("kettle", (x0 + x1) / 2, y, (z0 + z1) / 2, x=float(x1 - x0) + 0.6, z=float(z1 - z0) + 0.6, deep=4.5, shown=0)
    level.marker("chime", 8.0, 10.0, -18, note=3)
    for z in (-10, -15, -21, -26):
        level.marker("mango", 0, 9.8, z)
    level.on("lantern", -8, -40, 1.2, id="lake", name="A Boat for One Trip")
    level.on("vent", 0, -38.5, radius=0.8, pipe="back", height=29.5)    # the way out, over the cliff
    level.line((5, -40), (11, -40), 3)


def court_and_camp(level, rng):
    x, z = ALCOVE
    level.on("porcupine", 33, 13, radius=6.5)
    level.ice(39.6, 40.4, 10.5, 13.4, z - 1.9, z + 1.9, breaks=0.0, melts=2.5, group="door")
    level.on("chime", x + 1, z, 1.2, below=12.8, note=2)
    level.on("checkpoint", 31, 18)
    level.ring(33, 13, 4, 5)
    cx, cz, _, _ = CAMP
    for i in range(3):
        level.on("imp", cx + (7.5, 5.0, 7.5)[i], cz - 8 + 7.5 * i, group="imps", radius=11.0, sight=8.5)
    level.on("lantern", cx + 9, cz, 1.2, id="imps", name="Rolled Up", group="imps")
    level.on("checkpoint", 45, 8)
    level.ring(cx, cz, 10.5, 8)


def friend_field(level, rng):
    level.on("lantern", FRIEND_LEDGE[0], FRIEND_LEDGE[1] - 1, 1.2, id="friend", name="A Friend of Snow")
    level.on("checkpoint", -34, -1)
    level.ring(-45, -7, 8, 7)
    level.line((-49, -25.5), (-43, -25.5), 3)


def peak(level, rng):
    points, _ = TRAILS[-1]
    for i in range(1, len(points) - 1):
        a, b = np.array(points[i]), np.array(points[i + 1])
        for t in (0.0, 0.33, 0.66):
            x, z, _ = a + (b - a) * t
            level.on("mango", x, z, 0.9)
    level.on("checkpoint", 55, -27)
    # A ledge beside the trail, a long jump away
    x, z = 63.0, -34
    level.meshes("pillar", [(ROCK, stone_tower(x, z, 6, 18.8, 1.8, rng))])
    level.marker("chime", x, 20.0, z, note=5)
    level.on("checkpoint", 9, -64)
    # The horn that only sounds in a strong wind looks over the whole island. The scrap hangs on a board behind it.
    x, z = 5.0, -58.5
    y = level.ground(x, z)
    level.on("horn", x, z, group="horn")
    level.meshes("board", [(WOOD, join([slab(x - 0.95, x + 0.95, y - 0.3, y + 2.1, z - 2.65, z - 2.5, 0.03),
                                        slab(x - 1.1, x - 0.92, y - 0.4, y + 2.3, z - 2.7, z - 2.45, 0.03),
                                        slab(x + 0.92, x + 1.1, y - 0.4, y + 2.3, z - 2.7, z - 2.45, 0.03)]))])
    level.marker("scrap", x, y + 1.05, z - 2.5)
    level.g.nodes[-1]["rotation"] = [0.707107, 0, 0, 0.707107]  # it works towards the south
    level.on("lantern", 5.0, -67, 1.2, id="horn", name="The Giant's Horn", group="horn")
    # Dash and his trays
    way = " ".join(f"{p[0]:.2f},{p[1]:.2f}" for p in TRACK)
    x, z = TRACK[0][:2]
    level.on("tray", x, z, group="race", way=way, half=TRACK_HALF - 0.6)
    level.on("lantern", -8, 78, 1.2, id="race", name="Stripes on Ice", group="race")
    for s in np.linspace(0.06, 0.94, 15):
        p = TRACK[int(s * (len(TRACK) - 1))]
        level.on("mango", p[0], p[1], 0.8)
    level.on("lantern", 9, 48, 1.2, id="mangoes", name="A Hundred Frozen Mangoes", group="mangoes")
    level.on("lantern", -9, 48, 1.2, id="chimes", name="Icicles in Tune", group="chimes")


def whole(pos, tri):
    """Only the island itself, without the crumbs that carving left in the air."""
    links = np.concatenate([tri[:, [0, 1]], tri[:, [1, 2]]])
    _, part = connected_components(coo_matrix((np.ones(len(links)), links.T), shape=(len(pos), len(pos))), directed=False)
    keep = part == np.bincount(part).argmax()
    at = np.cumsum(keep) - 1
    print("crumbs", len(np.unique(part)) - 1)
    return pos[keep], at[tri[keep[tri[:, 0]]]]


def main():
    resources = Path(sys.argv[1])
    rng = np.random.default_rng(31)
    v = sculpt()
    print(f"sculpted {v.d.shape} in {time.time() - START:.0f} s")
    level = Level(v)
    for area in (everywhere, landing, meadow, steam_terrace, grotto, shelf_and_lake, court_and_camp, friend_field, peak, woods, caves):
        area(level, rng)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    pos, tri = whole(*v.mesh())
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    for (i, j), chunk in chunks(terrain, 25.0):
        chunk.uv = None
        level.meshes(f"terrain {i} {j}", [(GROUND, chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    level.g.write(resources / "Levels" / "FrostcapSprings" / "FrostcapSprings.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
