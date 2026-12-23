"""Builds the first level, Mango Cove: terrain, village, ruins, plants and gameplay markers.

Usage: python mango_cove.py <resources directory of the platformer>
Coordinates are Blender's (X east, Y north, Z up, metres). The writer turns them into Y up, so north is -Z in the game.

Gameplay nodes carry glTF extras. "kind" is one of spawn, mango, lantern (id, name), crab (radius), platform (x, y, z,
period), vine (length), checkpoint, sea (height), killzone (height), light (radius, r, g, b), splash (radius), glowflower,
ring (group, order, radius), totem (group, order, height), chime (note), bandit (radius), toucan, snapvine,
hook, shell, bell (group), tower (group, shells), bowler, magpie, friend (who, says, teaches, group) and
heavysleeper (group, x and z of the fruits that fall beside him) and travel (world). A lantern with a group appears when that group is done.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter, map_coordinates

import cove_props as props
from artlib import Gltf, Part, grid_faces, rot_z, smooth_normals, unit
from volume import Volume, chunks, polyline_distance, smooth_min, smoothstep, waves

MOUNTAIN, PLATEAU = np.array([8.0, 4.0]), np.array([-17.0, 28.0])
START = time.time()


def spiral():
    """The path up the mountain: 1.8 turns from the south foot to the summit."""
    t = np.linspace(0, 1, 160)
    a = -np.pi / 2 + t * np.radians(650)
    r = 19 - 14.6 * t
    return np.column_stack([MOUNTAIN[0] + np.cos(a) * r, MOUNTAIN[1] + np.sin(a) * r, 4 + 26 * t])


SPIRAL = spiral()
LAGOON = [(-66, 5), (-46, 4), (-33, 6), (-21, 8)]
LEDGE = [(-29.5, 9.5, 1.5), (-25, 13.2, 1.5), (-19.8, 14.0, 1.4), (-14.5, 13.0, 1.6), (-11.5, 9.0, 2.6)]
CANYON = [(4.5, 28.5), (-1, 30.0), (-9.5, 32.5)]
BROOK = [(-17, 33, 12.7), (-16.2, 29, 12.6), (-18.2, 23, 12.5), (-19.8, 13.5, 12.3)]
TRAILS = [
    [(-4, -46), (-3, -34), (2, -23), (8, -15.5)],
    [(2, -23), (14, -23), (24, -19), (33, -10), (34, 2), (30.5, 15), (20, 27), (4, 29)],
    [(-3, -33), (-14, -21), (-21, -8), (-13, 4), (-11.5, 9)],
    [(-14, -21), (-26, -23), (-35, -27)],
    [(-7.5, 18.5), (-12, 22), (-14, 27), (-13, 36)],
    [(4, 29), (6, 38), (-8, 47), (-19, 47)],
]
TREES = [dict(at=(28.0, -29.0), deck=5.6, scale=0.86, turn=0.4), dict(at=(37.0, -19.0), deck=7.2, scale=0.95, turn=2.1),
         dict(at=(44.0, -7.0), deck=9.4, scale=1.0, turn=3.9), dict(at=(40.5, 7.0), deck=11.6, scale=1.12, turn=5.0)]
SKY_ISLANDS = [(24.5, 22.5, 25.0, 3.6), (30.0, 31.8, 26.3, 3.2), (47.0, 41.3, 29.0, 9.6)]
RUINS = (46.0, 40.0)
STACK = [(10.0, -54.5, 1.2, 1.5), (14.2, -60.0, 1.5, 1.4), (19.0, -64.5, 2.6, 2.4), (22.0, -67.0, 6.3, 2.7)]

_shore, _roll, _rough, _edge = waves(1), waves(2), waves(3), waves(4)


def shore_distance(x, y):
    """Metres inland from the waterline of the round island, negative in the sea."""
    r = np.hypot(x, y) + 1e-6
    ux, uy = x / r, y / r
    return 51 + 3.8 * _shore(ux * 2.1, uy * 2.1) - r


def height(x, y):
    """Terrain height without caves, overhangs and floating parts."""
    d = shore_distance(x, y)
    h = np.interp(d, [-24, -17, -10, -4, 0, 5, 11, 20, 34], [-12, -7.6, -4.2, -1.3, 0.0, 0.8, 1.7, 3.1, 4.0])
    h = h + 0.45 * _roll(x / 8, y / 8) * smoothstep(8, 18, d) + 0.05 * _rough(x / 1.6, y / 1.6)
    trail = np.min([polyline_distance(x, y, t)[0] for t in TRAILS], 0)
    h = h - 0.14 * smoothstep(1.7, 0.7, trail) * smoothstep(4, 9, d)

    lagoon = polyline_distance(x, y, LAGOON)[0] - 4.2 - 2.4 * smoothstep(12, 2, np.hypot(x + 21, y - 8))
    lagoon = lagoon + 0.7 * _edge(x / 3.5, y / 3.5)
    h = smooth_min(h, np.interp(lagoon, [-5, -1.5, 0, 3, 7, 12], [-2.3, -1.1, 0.0, 1.3, 3.2, 9.0]), 0.8)

    rp = np.hypot(x - PLATEAU[0], (y - PLATEAU[1]) / 0.86) + 1.5 * _edge(x / 6, y / 6)
    top = smoothstep(16.6, 15.1, rp)
    h = h + (13.0 + 0.3 * _roll(x / 6, y / 6) - h) * top
    pond = np.hypot(x - BROOK[0][0], y - BROOK[0][1])
    h = h + (np.minimum(h, 11.9) - h) * smoothstep(3.1, 1.6, pond) * top
    brook = polyline_distance(x, y, BROOK)[0]
    h = h + (np.minimum(h, 12.0) - h) * smoothstep(1.8, 0.9, brook) * top

    rm = np.hypot(x - MOUNTAIN[0], y - MOUNTAIN[1])
    cone = np.interp(rm + 0.35 * _edge(x / 3, y / 3), [0, 4.9, 5.6, 19, 21.5, 23], [30, 30, 28.6, 4.2, -2, -50])
    h = np.maximum(h, cone)
    d_path, z_path = polyline_distance(x, y, SPIRAL)
    h = h + (z_path - h) * smoothstep(2.75, 1.9, d_path)

    slit, _ = polyline_distance(x, y, CANYON)
    s = np.clip((4.5 - x) / 14.0, 0, 1)
    floor = 2.95 + 0.7 * smoothstep(0.35, 0.8, s) + 5.85 * smoothstep(0.80, 0.83, s)  # level enough for a rolling shell
    h = h + (np.minimum(floor, h) - h) * smoothstep(1.95, 1.35, slit)

    d_ledge, z_ledge = polyline_distance(x, y, LEDGE)
    h = h + (np.maximum(z_ledge, np.where(h > 6, z_ledge, h)) - h) * smoothstep(1.75, 1.0, d_ledge)
    for sx, sy, sz, sr in STACK:
        rs = np.hypot(x - sx, y - sy) + 0.25 * _edge(x, y)
        h = np.maximum(h, sz - 9 * smoothstep(sr, sr + 2.2, rs) - 4 * np.maximum(rs - sr - 2.2, 0))
    return h, np.minimum(d_path, np.where(z_path > 0, d_path, 99)), trail


def capsule(x, y, z, a, b, r):
    a, b = np.asarray(a, float), np.asarray(b, float)
    d = b - a
    t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1] + (z - a[2]) * d[2]) / d.dot(d), 0, 1)
    return np.sqrt((x - a[0] - t * d[0]) ** 2 + (y - a[1] - t * d[1]) ** 2 + (z - a[2] - t * d[2]) ** 2) - r


def sculpt():
    v = Volume((-76, -78, -9), (76, 76, 34), 0.5)
    x, y, z = v.grids()
    h, d_path, trail = height(x[:, :, 0], y[:, :, 0])
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    cliff = smoothstep(0.9, 2.2, slope)
    for axis in (0, 1):  # spread the cliff mask by about a metre
        cliff = np.maximum(cliff, np.maximum(np.roll(cliff, 1, axis), np.roll(cliff, -1, axis)))
    cliff *= smoothstep(1.7, 2.7, d_path)
    big, small = v.noise(5, 9.0), v.noise(6, 3.4)
    ledges = np.abs(((z + 0.8 * big) / 2.3) % 1 - 0.5) * 2
    carve = 0.95 * big + 0.42 * small + 0.55 * (ledges - 0.5)
    d = (z - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + carve * cliff[..., None] * 0.85
    d = np.maximum(d, z - np.maximum(h[..., None], 0) - 0.9)  # noise must not grow lumps on top of the ground

    # The cave behind the waterfall: a passage, the lantern hall and a way out to the north beach.
    cave = capsule(x, y, z, (-19.8, 13.0, 2.7), (-19.0, 20.0, 3.0), 1.65)
    hall = (np.sqrt(((x + 18.5) / 6.6) ** 2 + ((y - 27) / 6.0) ** 2 + ((z - 3.6) / 4.6) ** 2) - 1) * 4.6
    cave = smooth_min(cave, hall, 1.2)
    cave = smooth_min(cave, capsule(x, y, z, (-19, 32, 3.2), (-21.5, 47, 3.4), 1.9), 1.0)
    cave = np.maximum(cave + 0.42 * big + 0.20 * small, 1.45 - z + 0.06 * small)
    d = np.maximum(d, -cave)

    for sx, sy, sz, sr in SKY_ISLANDS:
        deep = sr * 1.25
        k = np.clip((sz - z) / deep, 0, 1)
        r = np.hypot(x - sx, y - sy)
        under = (r - sr * (1 - k ** 1.6) - 0.1) * 0.75 + (0.55 * big + 0.35 * small) * smoothstep(0.02, 0.2, k)
        d = np.minimum(d, np.maximum(np.maximum(under, z - sz - 0.04 * small), (sz - deep) - z))
    v.d = gaussian_filter(d.astype(np.float32), 0.7)  # takes away thin spikes
    return v


def paint(v, pos, normal):
    """Vertex weights for the ground material: grass, sand, dirt and baked occlusion."""
    x, y, z = pos.T
    _, d_path, trail = height(x, y)
    ao = v.occlusion(pos, normal)
    n1, n2 = _rough(x / 2.2, y / 2.2), _roll(x / 5, y / 5)
    sand = smoothstep(2.3, 1.5, z + 0.35 * n1 + 0.2 * n2)
    on_mountain = (np.hypot(x - MOUNTAIN[0], y - MOUNTAIN[1]) < 21) & (z > 4)
    path = np.where(on_mountain, np.minimum(d_path, 9), trail)
    dirt = smoothstep(1.75, 0.8, path + 0.35 * n1) * (z < 31)
    sky = z > 24.3
    dirt = np.where(sky & ~on_mountain, 0, dirt)
    cave = smoothstep(0.42, 0.25, ao) * (normal[:, 2] > 0.3) * (y > 14) * (x < -10)
    canyon = polyline_distance(x, y, CANYON)[0] < 1.6
    dirt = np.maximum(np.maximum(dirt * (1 - sand), cave * 0.55), canyon * 0.8 * (z < 10))
    sand = sand * (1 - np.maximum(cave, 0))
    ledge = polyline_distance(x, y, LEDGE)[0]
    bare = smoothstep(1.9, 1.2, ledge) * (z > 0.6) * (z < 2.4)  # wet rock behind the waterfall
    # Only broad ground carries grass, not every small ledge in a cliff.
    r = 1.3
    rise = np.hypot(height(x + r, y)[0] - height(x - r, y)[0], height(x, y + r)[0] - height(x, y - r)[0]) / (2 * r)
    broad = np.where(sky & ~on_mountain, 1, smoothstep(2.0, 0.9, rise + 0.3 * n1))
    grass = np.clip(1 - sand - dirt - cave - bare, 0, 1) * broad
    sand = sand * (1 - bare)
    return np.stack([grass, sand, dirt, ao], 1)


def ribbon(points, widths, foam, speed=1.0, across=7, sag=0.0):
    """A strip of running water along a path. V counts metres downstream."""
    p = np.asarray(points, float)
    n = len(p)
    along = unit(np.gradient(p, axis=0) * [1, 1, 1e-3] + 1e-9)
    side = np.stack([along[:, 1], -along[:, 0], 0 * along[:, 0]], 1)
    s = np.linspace(-1, 1, across)
    w = np.broadcast_to(widths, n)
    pos = p[:, None] + side[:, None] * (s[None, :, None] * w[:, None, None] / 2)
    pos[..., 2] += sag * (s ** 2)[None]
    v = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    uv = np.stack(np.broadcast_arrays((s * 0.5 + 0.5)[None], -v[:, None]), -1)
    part = Part(pos.reshape(-1, 3), grid_faces(n, across), uv.reshape(-1, 2))
    if part.normal[:, 2].mean() < 0:
        part = Part(part.pos, part.tri[:, ::-1], part.uv)
    part.with_color(r=np.repeat(np.broadcast_to(foam, n), across), g=speed, b=0.5, a=1.0)
    return part


def catmull(points, per=8):
    p = np.asarray(points, float)
    p = np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    out = []
    for i in range(1, len(p) - 2):
        for t in np.arange(per) / per:
            out.append(0.5 * (2 * p[i] + (p[i + 1] - p[i - 1]) * t + (2 * p[i - 1] - 5 * p[i] + 4 * p[i + 1] - p[i + 2]) * t ** 2
                              + (3 * p[i] - p[i - 1] - 3 * p[i + 1] + p[i + 2]) * t ** 3))
    return np.array(out + [p[-2]])


class Level:
    """Collects nodes and answers questions about the ground."""

    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()
        self.taken = []

    def ground(self, x, y, below=1e9):
        z = self.v.ground(x, y, below)
        return 0.0 if z is None else z

    def marker(self, kind, label, pos, turn=None, **extras):
        if kind in ("mango", "lantern", "ring", "chime", "hook") and self.v.sample(np.array([pos], float))[0] < 0.25:
            raise ValueError(f"{label} is inside the ground at {pos}")
        self.g.node(label, pos=pos, rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, pos, turn=0.0, scale=1.0, **extras):
        self.g.node(asset.split("/")[-1], pos=pos, rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def meshes(self, name, parts, pos=None, turn=None, **extras):
        self.g.node(name, self.g.mesh(name, parts), pos=pos, rot=turn, extras=extras or None)

    def keep_clear(self, x, y, r):
        self.taken.append((x, y, r))

    def free(self, x, y, r):
        return all(np.hypot(x - a, y - b) > r + c for a, b, c in self.taken)


def village(level, rng):
    ends = []
    for i, t in enumerate(TREES):
        x, y = t["at"]
        level.prop("Nature/GiantTree", (x, y, level.ground(x, y) - 0.1), t["turn"], t["scale"])
        level.keep_clear(x, y, 4.0)
        ends.append((x, y, t["deck"]))
    centers = np.array(ends)
    gaps = [[] for _ in TREES]
    for i in range(3):
        a = np.arctan2(*(centers[i + 1] - centers[i])[[1, 0]])
        gaps[i].append(a)
        gaps[i + 1].append(a + np.pi)
    radius = 3.5
    # The way up starts at the first tree.
    x, y, z = centers[0]
    base = level.ground(x, y)
    trunk = 1.25 * TREES[0]["scale"]
    steps, last = props.stairs(2.0, trunk, gaps[0][0] + 1.5, base - z, 0.0, rng)
    gaps[0].append(last + 0.15)
    level.meshes("village stairs", steps, centers[0])
    for i, (cx, cy, cz) in enumerate(centers):
        parts = props.deck(radius, gaps[i], 1.0, rng, roof=i in (1, 2))
        level.meshes(f"village deck {i}", parts, (cx, cy, cz))
        level.prop("Cove/Barrel", (cx + 2.4 * np.cos(gaps[i][0] + 1.0), cy + 2.4 * np.sin(gaps[i][0] + 1.0), cz))
    for i in range(3):
        d = unit((centers[i + 1] - centers[i]) * [1, 1, 0])
        a, b = centers[i] + d * (radius - 0.05), centers[i + 1] - d * (radius - 0.05)
        level.meshes(f"village bridge {i}", props.bridge(a, b, rng))
        for k in range(1, 5):
            p = a + (b - a) * k / 5 - np.array([0, 0, 0.55 * 4 * k / 5 * (1 - k / 5)])
            level.marker("mango", "mango", p + [0, 0, 0.9])
    # The crow's nest with a lantern, reached by a vine from the last deck.
    x, y, z = centers[3]
    nest = z + 5.2
    out = gaps[3][0] + 2.6
    d = np.array([np.cos(out), np.sin(out), 0])
    at = np.array([x, y, nest]) + d * 2.0
    # Without a trunk in the middle, the struts are a funnel that nobody gets out of, so they are only for the eye.
    struts = []
    level.meshes("crow's nest", props.deck(1.7, [out + np.pi, out + 1.2, out - 1.2], 0.3, rng, struts=struts), at)
    level.meshes("crow's nest struts", props.finish([(props.WOOD, struts)]), at, collide=False)
    level.marker("lantern", "lantern canopy", at + [0, 0, 0.95], id="canopy", name="Crown of the Canopy")
    hang = at + d * 1.95 + [0, 0, 0.4]
    climb(level, hang, nest + 0.4 - z - 0.8, "village")
    level.marker("checkpoint", "checkpoint village", centers[1] + [0, 0, 0.0] + 2.3 * np.array([np.cos(gaps[1][0] + 1.6), np.sin(gaps[1][0] + 1.6), 0]))
    return centers


def climb(level, top, length, name):
    """A vine that the game hangs up, because it swings."""
    level.marker("vine", f"vine {name}", top, length=round(float(length), 2))


def on_edge(center, toward, radius, z, level):
    """A point just outside a cliff edge, found by walking outwards until the ground drops."""
    d = unit(np.append(np.asarray(toward, float) - center, 0))
    for r in np.arange(radius - 4, radius + 6, 0.1):
        x, y = center + d[:2] * r
        if level.ground(x, y) < z - 3:
            return np.array([x, y, z]) + d * 0.35
    raise ValueError("no cliff edge")


def water(level):
    pond = np.array(BROOK[0])
    a = np.linspace(0, 2 * np.pi, 33)
    rings = [np.column_stack([pond[0] + np.cos(a) * r, pond[1] + np.sin(a) * r, 0 * a + 12.55]) for r in (0.01, 1.2, 2.2, 3.0)]
    pool = Part(np.concatenate(rings), grid_faces(4, 33), np.zeros((4 * 33, 2)))
    if pool.normal[:, 2].mean() < 0:
        pool = Part(pool.pos, pool.tri[:, ::-1], pool.uv)
    pool.with_color(r=0.0, g=0.2, a=1.0)
    # The pond shares the material of the brook, whose banks are at U 0 and 1.
    pool.uv = np.column_stack([0.5 + (pool.pos[:, 0] - pond[0]) * 0.1, pool.pos[:, 1]])
    # The brook runs out to where the cliff drops away.
    source, mouth = np.array(BROOK[-2][:2]), np.array(BROOK[-1][:2])
    t = next(t for t in np.linspace(0, 1.3, 260) if level.ground(*(source + (mouth - source) * t)) < 11)
    edge = source + (mouth - source) * (t + 0.02)
    path = catmull([(p[0], p[1], 12.52 - 0.06 * i) for i, p in enumerate(BROOK[:-1])] + [(edge[0], edge[1], 12.34)])
    lip = path[-1]
    level.meshes("brook", [("Nature/Stream", ribbon(path, 2.5, np.linspace(0.0, 0.25, len(path)))), ("Nature/Stream", pool)],
                 collide=False, shadow=False)
    t = np.linspace(0, 1, 26)
    out = unit(path[-1] - path[-3])
    fall = np.column_stack([lip[0] + out[0] * (3.7 * t), lip[1] + out[1] * (3.7 * t), lip[2] - (lip[2] + 0.4) * t ** 2.1])
    front = ribbon(fall, 2.5 + 1.7 * t, 0.55 + 0.45 * t)
    level.meshes("waterfall", [("Nature/Waterfall", front)], collide=False, shadow=False)
    level.marker("splash", "waterfall splash", (fall[-1][0], fall[-1][1], 0.1), radius=2.4)


def seabed(level):
    """Carries the bottom of the sea on beyond the sculpted terrain, down to where nobody can see it."""
    a = np.linspace(0, 2 * np.pi, 145)
    inland = np.concatenate([[-15, -17, -19, -22, -26], np.linspace(-32, -260, 12)])
    r = shore_distance(np.cos(a), np.sin(a))[:, None] + 1 - inland
    x, y = np.cos(a)[:, None] * r, np.sin(a)[:, None] * r
    z = np.interp(inland, [-260, -90, -30, -24, -17, -15], [-70, -48, -17, -12.2, -7.9, -7.1]) + 0 * x
    part = Part(np.stack([x, y, z], -1).reshape(-1, 3), grid_faces(len(a), len(inland)))
    if part.normal[:, 2].mean() < 0:
        part = Part(part.pos, part.tri[:, ::-1])
    level.meshes("seabed", [("Nature/Ground", part.with_color(r=0.0, g=1.0, b=0.0, a=1.0))], collide=False, shadow=False)


def between(value, low, high):
    return (value > low) & (value < high)


# The flight around the island: x, y and height of the middle of every ring. Seen from above it runs against the clock:
# the south beach, the village coast, up to the ruins, the north coast, and down to the waterfall.
RINGS = [(8, -48, 6.5), (27, -48, 8.5), (45, -37, 11.5), (58, -21, 14.5), (64, -2, 18), (65, 18, 24), (60, 37, 31),
         (45.5, 46.2, 32.3), (28, 51, 28.5), (8, 52, 24), (-13, 51, 20), (-34, 42, 15.5), (-43, 25, 11), (-35, 9, 7),
         (-20, 7.2, 5)]


def flight(level):
    """Glow flowers, the ring course, totems, wind chimes, bandits and hooks."""
    g = level.ground
    for x, y in ((-10.5, -43.0), (4.6, 5.4), (50.6, 45.2)):
        level.marker("glowflower", "glow flower", (x, y, g(x, y)))
        level.keep_clear(x, y, 2.5)
    points = np.array([(-10.5, -43.0, 5.0), *RINGS, (-9, 5, 4)], float)
    for i, p in enumerate(points[1:-1]):
        ahead = points[i + 2] - points[i]
        level.marker("ring", f"ring {i + 1}", p, turn=np.arctan2(ahead[0], -ahead[1]), group="flight", order=i + 1, radius=2.2)
    for p in ((-31, 8.5), (-26, 7.5), (-20, 7), (-14, 6), (-9, 5)):
        level.keep_clear(*p, 3.5)
    x, y = -10.5, 4.5
    level.marker("lantern", "lantern flight", (x, y, g(x, y) + 0.95), id="flight", name="Wings over Mango Cove", group="flight")
    level.prop("Cove/Arch", (45.5, 46.2, g(45.5, 46.2) - 0.15), np.arctan2(46.2 - 42, 45.5 - 57) + np.pi / 2, 1.9)
    level.keep_clear(45.5, 46.2, 3)

    # Three stone faces around the ruins. The order goes criss-cross, so that it has to be found by listening.
    cx, cy = RUINS
    for order, x, y in ((2, 40.2, 38.4), (1, 45.6, 33.4), (3, 52.4, 37.4)):
        level.marker("totem", f"totem {order}", (x, y, g(x, y)), turn=np.arctan2(cx - x, -(cy - y)), group="echo", order=order,
                     height=2.5)
        level.keep_clear(x, y, 1.8)
    level.marker("lantern", "lantern echo", (40.6, 43.0, g(40.6, 43.0) + 0.95), id="echo", name="The Echo of the Ruins", group="echo")
    level.keep_clear(40.6, 43.0, 1.5)

    # Chimes sound before they are seen: under the first tree house, in the canyon, behind the wreck, behind a rock on
    # the north beach and in the darkest corner of the cave.
    level.prop("Nature/RockLarge", (15.0, 42.6, g(15.0, 42.6) - 0.5), 1.0, 1.0)
    level.keep_clear(15.0, 43.5, 3)
    for note, (x, y, below) in enumerate(((31.6, -31.4, 5), (3.4, 28.8, 9), (-43.4, -31.2, 9), (15.2, 46.2, 9), (-23.0, 28.8, 5)), 1):
        level.marker("chime", f"chime {note}", (x, y, max(g(x, y, below), -0.6) + 1.2), note=note)
        level.keep_clear(x, y, 1.2)

    for x, y in ((-45, -12), (-46.5, -4.2), (-47, 3.8), (-46.5, 11.8), (-45, 19.6)):  # over the mouth of the lagoon
        level.marker("hook", "hook", (x, y, max(g(x, y), 0) + 6.5))


def shells(level):
    """The puzzles with crab shells: ring the bell at the end of the canyon, and build a tower of five."""
    g = level.ground
    a, b = np.array(CANYON[1], float), np.array(CANYON[2], float)
    x, y = a + (b - a) * 0.58
    top = g(x, y) + 1.75
    level.prop("Cove/BellBeam", (x, y, top + 0.11), np.arctan2(b[1] - a[1], b[0] - a[0]) + np.pi / 2)
    level.marker("bell", "bell", (x, y, top), turn=np.arctan2(b[0] - a[0], a[1] - b[1]), group="bell")

    x, y = 20.0, -43.0
    level.prop("Cove/TowerPost", (x, y, g(x, y)), 0.0)
    level.marker("tower", "shell tower", (x, y, g(x, y) + 0.12), group="tower", shells=5)
    level.keep_clear(x, y, 3.5)
    level.marker("lantern", "lantern tower", (23.4, -42.0, g(23.4, -42.0) + 0.95), id="tower", name="The Tallest Tower", group="tower")
    ring(level, (x, y), 2.7, 8)
    for x, y in ((14.5, -44.5), (16.0, -40.0), (13.5, -41.0), (26.5, -41.0), (17.5, -45.4), (22.0, -39.0),  # for the tower
                 (6.6, 27.2),  # at the canyon
                 (8.5, -49.5), (-44, -3.5)):  # to ride over the water
        level.marker("shell", "shell", (x, y, max(g(x, y), 0) + 0.02))
        level.keep_clear(x, y, 1.0)


def friends(level):
    """Gogo sleeps under a mango tree beside the first trail. Ground pounds wake him, and he teaches the Chest Drum."""
    x, y = -8.6, -35.0
    z = level.ground(x, y)
    level.prop("Nature/MangoTree", (x - 2.0, y + 1.6, level.ground(x - 2.0, y + 1.6) - 0.1), 1.1, 1.05)
    level.marker("friend", "friend Gogo", (x, y, z), turn=np.arctan2(1, 0.4), who="Gogo", teaches="CHEST_DRUM", group="gogo",
                 says="Five more minutes, Mom... Oh! That was you? Great thumping!|The grey fog sang to me, and I was gone. I even slept through lunch."
                      "|Here, take my mask. Drum on your chest, and everything asleep wakes up.|Even stones. Especially stones. They are terrible sleepyheads!")
    level.marker("heavysleeper", "heavy sleeper", (x, y, z), group="gogo", x=0.2, z=-1.35)
    level.keep_clear(x, y, 3.5)


def enemies(level):
    """Everyone who gets in the way. The crabs on the beaches are placed with the mangoes."""
    g = level.ground
    for x, y in ((8.5, 30.0), (7.0, 33.0), (10.5, 33.5)):  # guards at the way into the canyon
        level.marker("crab", "canyon guard", (x, y, g(x, y)), radius=2.0)
        level.keep_clear(x, y, 1.6)
    # A grove, and the two who think that it is theirs
    for x, y, turn, scale in ((7.0, -29.5, 0.3, 1.0), (13.5, -34.0, 2.2, 0.9), (14.0, -28.0, 4.0, 1.05)):
        level.prop("Nature/MangoTree", (x, y, g(x, y) - 0.1), turn, scale)
        level.keep_clear(x, y, 2.4)
    for x, y, radius in ((9.5, -33.5, 10.0), (16.5, -31.0, 10.0), (4, 47, 10.0)):
        level.marker("bandit", "bandit", (x, y, g(x, y)), radius=radius)
        level.keep_clear(x, y, 1.5)
    level.marker("bowler", "bowler crab", (-36.5, -11.5, g(-36.5, -11.5)), turn=np.pi * 0.75)
    for x, y in ((-34.5, -12.8), (-37.5, -9.0)):  # what it bowls
        level.marker("shell", "shell", (x, y, g(x, y) + 0.02))
    level.keep_clear(-36.5, -11.5, 6.0)
    for x, y, turn in ((28.0, -40.6, -np.pi / 2), (11.0, -42.0, np.pi / 2)):  # near the shell tower
        level.marker("magpie", "magpie crab", (x, y, g(x, y)), turn=turn)
        level.keep_clear(x, y, 1.5)
    for x, y in ((-7, -24), (-18, 27)):
        level.marker("toucan", "toucan", (x, y, g(x, y) + 5))
    for x, y in ((19.0, -23.2), (31.6, -4.5), (-19.4, -11.0), (26.8, 22.6)):  # beside the trails
        level.marker("snapvine", "snapvine", (x, y, g(x, y)))
        level.keep_clear(x, y, 2.0)


def plants(level, rng):
    """Scatters plants and rocks where they fit: palms by the beach, ferns in the shade, flowers in the meadow."""
    v = level.v
    surface = v.top()

    def scatter(count, assets, rule, spacing, scale, sink=0.05, tries=120, **extras):
        x, y = rng.uniform(-62, 62, (2, count * tries))
        z = map_coordinates(surface, [(x - v.low[0]) / v.step, (y - v.low[1]) / v.step], order=1)
        _, d_path, trail = height(x, y)
        ledge = polyline_distance(x, y, LEDGE)[0]
        info = dict(z=z, n=v.gradient(np.column_stack([x, y, z]))[:, 2], shore=shore_distance(x, y), x=x,
                    trail=np.minimum(trail, d_path), mountain=np.hypot(x - MOUNTAIN[0], y - MOUNTAIN[1]),
                    plateau=(z > 11) & (x < 0), lagoon=polyline_distance(x, y, LAGOON)[0],
                    brook=polyline_distance(x, y, BROOK)[0])
        around = [map_coordinates(surface, [(x + dx - v.low[0]) / v.step, (y + dy - v.low[1]) / v.step], order=1) - z
                  for dx, dy in ((1.2, 0), (-1.2, 0), (0, 1.2), (0, -1.2))]
        level_ground = np.abs(around).max(0) < 1.1  # not on a ledge or below an overhang
        placed = 0
        for k in np.nonzero(rule(info) & (ledge > 2.5) & level_ground)[0]:
            if placed == count:
                break
            if level.free(x[k], y[k], spacing):
                level.prop("Nature/" + assets[rng.integers(len(assets))], (x[k], y[k], z[k] - sink), rng.uniform(0, 6.28),
                           rng.uniform(*scale), **extras)
                level.keep_clear(x[k], y[k], spacing * 0.5)
                placed += 1
        return placed

    counts = dict(
        palms=scatter(46, ["PalmTall", "PalmMedium", "PalmMedium", "PalmYoung"],
                      lambda i: between(i["z"], 0.7, 3.4) & (i["n"] > 0.93) & (i["trail"] > 2.4) & between(i["shore"], 3, 24), 3.4, (0.85, 1.15), 0.15),
        mangos=scatter(9, ["MangoTree"], lambda i: between(i["z"], 2.6, 6) & (i["n"] > 0.92) & (i["trail"] > 3) & (i["shore"] > 12), 5.5, (0.85, 1.1)),
        high=scatter(7, ["PalmMedium", "PalmYoung", "MangoTree"],
                     lambda i: i["plateau"] & (i["n"] > 0.94) & (i["trail"] > 2.2) & (i["brook"] > 2.6), 3.4, (0.8, 1.0), 0.15),
        boulders=scatter(26, ["RockLarge", "RockMedium", "RockSlab", "RockSpire"],
                         lambda i: between(i["z"], -1.2, 5.5) & (i["n"] > 0.75) & (i["trail"] > 3) & ((i["shore"] < 7) | (i["mountain"] < 26)), 3.6, (0.6, 1.1), 0.25),
        stones=scatter(60, ["RockSmall", "RockMedium"], lambda i: between(i["z"], -0.8, 14) & (i["n"] > 0.8) & (i["trail"] > 1.7) & (i["brook"] > 1.4),
                       1.6, (0.35, 0.8), 0.06),
        bushes=scatter(70, ["BushRed", "BushGreen", "BushGreen"], lambda i: between(i["z"], 2.2, 14) & (i["n"] > 0.85) & (i["trail"] > 2) & (i["brook"] > 2),
                       1.7, (0.7, 1.15), 0.12),
        ferns=scatter(120, ["Fern", "Taro"], lambda i: between(i["z"], 1.9, 14) & (i["n"] > 0.8) & (i["trail"] > 1.5) & (i["brook"] > 1.2) &
                      ((i["mountain"] < 25) | (i["lagoon"] < 12) | (i["brook"] < 5) | (i["x"] > 22)), 1.1, (0.7, 1.25)),
        flowers=scatter(110, ["FlowersYellow", "FlowersWhite"], lambda i: between(i["z"], 2.3, 14) & (i["n"] > 0.9) & (i["trail"] > 1.1) & (i["brook"] > 1.5),
                        1.0, (0.8, 1.2), 0.0, shadow=False))
    print("scattered", counts)
    for x, y, z, r in SKY_ISLANDS:
        for k in range(5 if r < 5 else 14):
            a, q = rng.uniform(0, 6.28), rng.uniform(0.55, 0.88) * r
            if r > 5 and q < 6.3:
                q = 6.6 + rng.uniform(0, 0.7)
            px, py = x + np.cos(a) * q, y + np.sin(a) * q
            level.prop("Nature/" + ["Fern", "BushGreen", "FlowersWhite", "FlowersYellow"][k % 4], (px, py, level.ground(px, py) - 0.05),
                       rng.uniform(0, 6), rng.uniform(0.6, 0.9))


def line(level, a, b, count, lift=0.9):
    """A row of mangoes that follows the ground between two points."""
    for t in np.linspace(0, 1, count):
        x, y = np.asarray(a[:2]) * (1 - t) + np.asarray(b[:2]) * t
        level.marker("mango", "mango", (x, y, level.ground(x, y) + lift))


def ring(level, center, radius, count, lift=0.9, below=1e9):
    for a in np.arange(count) * 2 * np.pi / count:
        x, y = center[0] + np.cos(a) * radius, center[1] + np.sin(a) * radius
        level.marker("mango", "mango", (x, y, level.ground(x, y, below) + lift))


def gameplay(level, rng):
    g = level.ground
    level.marker("sea", "sea", (0, 0, 0), height=0.0)
    level.marker("killzone", "killzone", (0, 0, -7), height=-7.0)
    level.marker("spawn", "spawn", (-4, -43, g(-4, -43) + 0.02), turn=np.pi)  # looks north, up the trail
    level.marker("travel", "travel Lantern Harbor", (3.6, -33.0, g(3.6, -33.0) - 0.06), turn=-0.9, world="LanternHarbor")
    level.keep_clear(3.6, -33.0, 2.6)
    level.prop("Cove/Signpost", (-1.6, -37.5, g(-1.6, -37.5)), 0.2)
    level.keep_clear(-1.6, -38.5, 3.2)

    # Mangoes along the main trails, as a guide.
    line(level, (-3.6, -39), (-3, -33), 5)
    line(level, (-1.5, -29), (1.5, -24), 4)
    line(level, (16, -23), (23, -19.5), 5)
    line(level, (-17, -15), (-20.5, -9), 5)
    line(level, (32.5, 9), (30, 16.5), 4)
    for t in np.linspace(0.08, 0.95, 20):
        p = SPIRAL[int(t * 159)]
        level.marker("mango", "mango", (p[0], p[1], g(p[0], p[1]) + 0.9))
    ring(level, (-27, -34), 2.2, 8)

    # Summit
    level.prop("Cove/Arch", (MOUNTAIN[0], MOUNTAIN[1] + 1.8, g(MOUNTAIN[0], MOUNTAIN[1] + 1.8) - 0.1))
    level.marker("lantern", "lantern summit", (MOUNTAIN[0], MOUNTAIN[1] + 1.8, 31.3), id="summit", name="Light on the Summit")
    level.marker("checkpoint", "checkpoint summit", (SPIRAL[104][0], SPIRAL[104][1], g(*SPIRAL[104][:2])))

    # Rope bridge from the mountain path to the plateau
    i = int(np.argmin(np.hypot(SPIRAL[:, 0] + 2.2, SPIRAL[:, 1] - 13.8) + 9 * (SPIRAL[:, 2] > 18) + 9 * (SPIRAL[:, 2] < 8)))
    a = SPIRAL[i]
    toward = unit(np.append(PLATEAU - a[:2], 0))
    outward = a + toward * 1.8
    b = None
    for r in np.arange(3, 14, 0.1):
        q = a + toward * r
        if g(q[0], q[1]) > 12.2:
            b = np.array([q[0] + toward[0] * 0.8, q[1] + toward[1] * 0.8, 0])
            b[2] = g(b[0], b[1])
            break
    outward[2] = g(a[0], a[1])
    level.meshes("plateau bridge", props.bridge(outward + [0, 0, 0.08], b + [0, 0, 0.08], rng, 0.4))
    for k in (1, 2, 3):
        p = outward + (b - outward) * k / 4
        level.marker("mango", "mango", p + [0, 0, 0.75])

    # Vines: up the plateau beside the waterfall, and up the inner mountain wall as a shortcut
    for toward in ((-31, 12), (-2, 40)):
        top = on_edge(PLATEAU, toward, 15, 13.0, level)
        climb(level, top + [0, 0, 0.3], top[2] - g(top[0], top[1], 11.0) - 0.7, "cliff")

    # The cave behind the waterfall
    hall = (-18.5, 28.0)
    level.marker("lantern", "lantern falls", (*hall, g(*hall, 6) + 1.7), id="falls", name="Behind the Falls")
    level.prop("Nature/RockSlab", (*hall, g(*hall, 6) - 0.1), 0.5, 0.75)
    for k, (x, y, s) in enumerate(((-23.6, 25.0, 1.1), (-13.9, 28.5, 1.3), (-22.3, 31.0, 0.8), (-16.0, 22.6, 0.7), (-21.6, 40.5, 0.7))):
        level.prop("Cove/Crystals", (x, y, g(x, y, 5) - 0.1), k * 1.3, s, shadow=False)
        level.marker("light", "crystal light", (x + (-18.5 - x) * 0.2, y + (27 - y) * 0.1, g(x, y, 5) + 1.6), radius=11.0, r=2.0, g=9.0, b=14.0)
    ring(level, hall, 2.7, 6, below=6)
    for y in (17.5, 20.5, 36.5, 40.0):
        x = np.interp(y, [20, 32, 47], [-19, -19, -21.5])  # along the passage
        level.marker("mango", "mango", (x, y, g(x, y, 4.5) + 0.9))

    # Wall jump canyon
    end = (-8.7, 32.3)
    level.marker("lantern", "lantern canyon", (*end, g(*end) + 0.95), id="canyon", name="The Canyon Bell",
                 group="bell")
    line(level, (2, 29.2), (-4, 30.8), 4)
    for z in (6.2, 7.8, 9.4):
        level.marker("mango", "mango", (-5.5, 31.3, z))

    # Shipwreck
    at = (-38.0, -27.0)
    z = min(g(*at), 1.2)
    turn = 0.5
    level.prop("Cove/Wreck", (*at, z), turn)
    level.keep_clear(*at, 6)
    inside = np.array([*at, z]) + rot_z(turn) @ np.array([0.8, 0.9, 1.25])
    level.marker("lantern", "lantern wreck", inside, id="wreck", name="The Captain's Chimes", group="chimes")
    for dx, dy, kind in ((-6.5, 4.0, "Barrel"), (-7.4, 3.2, "Barrel"), (-7.9, 5.0, "Crate"), (3, 5.4, "Crate"), (4.2, 5.8, "Barrel")):
        x, y = at[0] + dx, at[1] + dy
        level.prop("Cove/" + kind, (x, y, g(x, y) - 0.05), rng.uniform(0, 6))
        level.keep_clear(x, y, 0.6)

    # Castaway rock
    x, y, z, _ = STACK[3]
    level.prop("Nature/PalmMedium", (x + 1.2, y - 0.8, g(x + 1.2, y - 0.8) - 0.15), 1.0, 0.8)
    ring(level, (x - 0.5, y + 0.4), 1.1, 6)
    level.marker("lantern", "lantern mangoes", (-7.4, -40.2, g(-7.4, -40.2) + 0.95), id="mangoes", name="A Hundred Mangoes",
                 group="mangoes")
    level.keep_clear(-7.4, -40.2, 1.5)
    for x, y, z, _ in STACK[:3]:
        level.marker("mango", "mango", (x, y, g(x, y) + 0.9))

    # Floating ruins
    x, y = RUINS
    z = SKY_ISLANDS[2][2]
    level.prop("Cove/Temple", (x, y, z - 0.12), 0.35)
    ring(level, (x, y), 2.4, 8, lift=1.4)
    level.marker("checkpoint", "checkpoint ruins", (24.5, 22.5, g(24.5, 22.5)))
    x, y, z, r = SKY_ISLANDS[1]
    level.prop("Cove/ColumnBroken", (x - 1.6, y + 1.2, z - 0.05), 0.7, 0.9)
    level.prop("Cove/Column", (x + 1.0, y + 1.9, z - 0.05), 1.7, 0.9)
    first = np.array([16.6, 12.6, SPIRAL[int(495 / 650 * 159)][2] - 0.1])
    for name, start, move, period in (("platform sky 1", first, (4.0, 5.4, 1.1), 7.0), ("platform sky 2", np.array([34.7, 33.2, 26.3]), (2.5, 2.0, 2.2), 6.0)):
        # Moves are in game axes, Y up
        level.prop("Cove/Platform", start, np.arctan2(move[1], move[0]), 0.9, kind="platform", moves=True,
                   x=round(move[0], 2), y=round(move[2], 2), z=round(-move[1], 2), period=period)

    # Crabs patrol the beaches
    for x, y, r in ((-20, -42, 2.5), (10, -44, 2), (-30, -36, 3), (40, -30, 2.5), (-31, -4, 2.5), (-8, 48, 3), (43, 16, 2.5)):
        level.marker("crab", "crab", (x, y, g(x, y)), radius=float(r))
    # Lantern posts light the way
    for x, y in ((-5.4, -31.5), (5.8, -19.6), (22.5, -21.5), (-16.5, -19.0), (-14.7, 6.2), (32.8, 12.5)):
        level.prop("Cove/LanternPost", (x, y, g(x, y)), rng.uniform(0, 6))
        level.keep_clear(x, y, 0.8)


def main():
    resources = Path(sys.argv[1])
    props.write_models(resources)
    rng = np.random.default_rng(20)
    v = sculpt()
    print(f"sculpted {v.d.shape} in {time.time() - START:.0f} s")
    pos, tri = v.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    level = Level(v)
    for (i, j), chunk in chunks(terrain, 25.0):
        chunk.uv = None
        level.meshes(f"terrain {i} {j}", [("Nature/Ground", chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    for x, y, r in ((-4, -43, 3), (-19.8, 13, 3), (-38, -27, 7), (-8, 19, 2.5)):
        level.keep_clear(x, y, r)
    for x, y in CANYON:
        level.keep_clear(x, y, 3.0)
    level.keep_clear(-5, 31.2, 2.5)
    seabed(level)
    water(level)
    village(level, rng)
    gameplay(level, rng)
    flight(level)
    shells(level)
    enemies(level)
    friends(level)
    plants(level, rng)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    level.g.write(resources / "Levels" / "MangoCove" / "MangoCove.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
