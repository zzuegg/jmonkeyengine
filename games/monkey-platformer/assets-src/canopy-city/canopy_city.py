"""Builds the level Canopy City: a town of round huts and rope bridges in one giant tree, above a sea of fog.

Usage: python canopy_city.py <resources directory of the platformer>
Places are given in the coordinates of the game: X, Y up, Z. Meshes are made in those of Blender: X, -Z, Y.
"""
import sys
import time
from pathlib import Path

import numpy as np

import canopy_models as m
import artlib
from artlib import Gltf, Part, bake_ao, basis, box, grid_faces, join, rot_z, smooth_normals, tube, unit
from cove_props import beam, bridge, finish, lathe, rope, sagging, stairs, thatch_cone
from canopy_models import BARK, BOOKS, BRASS, COMB, FINE, HONEY, LEAF, MOSS, PAPER, ROPE, RUG, THATCH, WOOD

START = time.time()
artlib.TANGENT_MATERIALS |= {"Canopy/Rug", "Canopy/FineWood", "Canopy/GiantBark"}
GIANT = "Canopy/GiantBark"                                         # bark on which moss grows where green is high


def up(x, y, z):
    return np.array([x, -z, y], float)


def block(size, at, bevel=0.02, grain=None, uv=0.62):
    """A box by its size and the middle of its underside, both in the coordinates of the game."""
    sx, sy, sz = size
    return box((sx, sz, sy), up(at[0], at[1] + sy / 2, at[2]), bevel, 1, uv, (0.02, 0.0), grain)


def heading(dx, dz):
    """The angle in Blender's ground plane that points along a direction in the game."""
    return np.arctan2(-dz, dx)


def apart(a, b):
    return np.abs((np.asarray(a) - b + np.pi) % (2 * np.pi) - np.pi)


class Level:
    def __init__(self):
        self.g = Gltf()
        self.rng = np.random.default_rng(30)
        self.mangoes = 0
        self.still = {}

    def meshes(self, name, parts, at=(0, 0, 0), turn=None, **extras):
        """Something that never moves. What is close together and made of the same material becomes one object, see write."""
        for material, part in parts:
            part = part.moved(up(*at), None if turn is None else rot_z(turn))
            x, z, y = part.pos.mean(0) * [1, -1, 1]
            place = min(REGIONS, key=lambda k: np.linalg.norm(np.array(REGIONS[k]) - (x, y, z)))
            if np.hypot(x, z) > 60:
                place = f"{name} {len(self.still)}"                # each on its own, or every lamp of the city would reach it
            self.still.setdefault((place, material, tuple(sorted(extras.items()))), []).append(part)

    def write(self, path):
        for (place, material, extras), parts in self.still.items():
            self.g.node(place, self.g.mesh(place, [(material, join(parts))]), extras=dict(extras) or None)
        self.g.write(path)

    def marker(self, kind, at, turn=None, parts=None, **extras):
        mesh = self.g.mesh(kind, parts) if parts else None
        if parts:
            extras["collide"] = False
        self.mangoes += kind == "mango"
        return self.g.node(f"{kind} {extras.get('id', '')}".strip(), mesh, pos=up(*at), rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, at, turn=None, scale=1.0, **extras):
        turn = self.rng.uniform(0, 2 * np.pi) if turn is None else turn
        self.g.node(asset.split("/")[-1], pos=up(*at), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def mango_line(self, a, b, count, sag=0.0):
        a, b = np.asarray(a, float), np.asarray(b, float)
        for t in np.linspace(0, 1, count):
            p = a + (b - a) * t
            self.marker("mango", (p[0], p[1] - 4 * sag * t * (1 - t), p[2]))

    def mango_ring(self, at, radius, count, start=0.0):
        for a in start + np.arange(count) * 2 * np.pi / count:
            self.marker("mango", (at[0] + np.sin(a) * radius, at[1], at[2] + np.cos(a) * radius))

    def ring(self, x, y, z, radius=0.9):
        self.marker("mushrooms", (x, y, z), radius=radius)
        self.meshes("mushroom ring", m.mushroom_ring(self.rng, radius), (x, y, z), collide=False)

    def forest(self, at, radius, count, keep=lambda x, z: True):
        """Grass, which is a forest for small Jaime. He walks through it."""
        for _ in range(count):
            a, r = self.rng.uniform(0, 2 * np.pi), radius * np.sqrt(self.rng.random())
            x, z = np.sin(a) * r, np.cos(a) * r
            if keep(x, z):
                self.prop("Nature/GrassTuft", (at[0] + x, at[1] - 0.01, at[2] + z), None, self.rng.uniform(0.5, 1.0), collide=False, shadow=False)

    def dew(self, x, y, z, radius=0.2, height=1.3):
        self.meshes("dew leaf", m.dew_leaf(self.rng, radius * 2.6), (x, y, z), collide=False)
        self.marker("dew", (x, y, z), parts=m.drop(radius), radius=radius, height=height)

    def litter(self, at, radius, count, keep=lambda x, z: True, inner=0.0):
        """Scatters the small things that make a landscape out of a floor. keep says where, in local coordinates."""
        kinds = ["MossPatch"] * 4 + ["Clover"] * 3 + ["FallenLeaf"] * 4 + ["Pebbles"] * 2 + ["Acorn"]
        placed = 0
        for _ in range(count * 8):
            a, r = self.rng.uniform(0, 2 * np.pi), radius * np.sqrt(self.rng.uniform((inner / radius) ** 2, 1))
            x, z = np.sin(a) * r, np.cos(a) * r
            if placed == count:
                break
            if keep(x, z):
                kind = kinds[self.rng.integers(len(kinds))]
                self.prop("Canopy/" + kind, (at[0] + x, at[1] + 0.012, at[2] + z), None, self.rng.uniform(0.7, 1.2), shadow=kind != "MossPatch")
                placed += 1


def deck(rng, radius, allowed=None, gaps=(), rails=True, piece=3.3, turn=0.0, thick=0.10):
    """A round floor of planks with its top at zero. allowed says for arrays of x, y (Blender) where there is floor;
    gaps are the directions without a railing."""
    wood, ropes = [], []
    width = 0.36

    def runs(across, reach, step=0.06):
        t = np.arange(-reach, reach + step / 2, step)
        ok = np.hypot(across, t) < radius
        if allowed is not None:
            ok &= allowed(np.full(len(t), across), t)
        edge = np.flatnonzero(np.diff(np.concatenate([[0], ok.astype(int), [0]])))
        return [(t[a], t[b - 1]) for a, b in edge.reshape(-1, 2) if b - a > 2]

    n = int(round(2 * radius / width))
    for i in range(n):
        x = -radius + (i + 0.5) * 2 * radius / n
        for a, b in runs(x, radius):
            start, cut = a, a + piece * (0.35 + 0.65 * ((i * 0.382) % 1))
            while start < b - 0.01:
                end = b if b - cut < 0.7 else cut
                part = box((2 * radius / n, end - start, thick), bevel=0.012, segments=1, uv_scale=0.62,
                           uv_offset=(rng.integers(4) * 0.25 + 0.02, rng.random()), grain=1).with_color(b=rng.random())
                wood.append(part.moved((x, (start + end) / 2, -thick / 2 + rng.uniform(-0.004, 0.004))))
                start, cut = end, end + piece
    for y in np.arange(-radius + 0.8, radius, 1.7):  # what the planks lie on
        t = np.arange(-radius, radius, 0.1)
        ok = np.hypot(t, y) < radius - 0.15
        if allowed is not None:
            ok &= allowed(t, np.full(len(t), y))
        for a, b in np.flatnonzero(np.diff(np.concatenate([[0], ok.astype(int), [0]]))).reshape(-1, 2):
            if b - a > 4:
                wood.append(beam((t[a], y, -thick - 0.11), (t[b - 1], y, -thick - 0.11), 0.16, 0.22, rng, 0.02))
    ring = np.linspace(0, 2 * np.pi, 49)
    wood.append(tube(np.column_stack([np.cos(ring) * (radius - 0.05), np.sin(ring) * (radius - 0.05), 0 * ring - thick - 0.06]), 0.13, 8, (1, 0.6), cap=False))
    if rails:
        count = int(2 * np.pi * radius / 1.7)
        r = radius - 0.12
        stands = [all(apart(k * 2 * np.pi / count, g[0]) > g[1] for g in gaps) for k in range(count)]
        for k in range(count):
            if not stands[k]:
                continue
            a = k * 2 * np.pi / count
            d = np.array([np.cos(a) * r, np.sin(a) * r, 0])
            wood.append(tube([d - [0, 0, 0.25], d + [0, 0, 0.5], d + [0, 0, 1.02]], [0.075, 0.062, 0.055], 9, (1, 0.6)))
            wood.append(m.ball(0.085, d + [0, 0, 1.05], detail=2))
            if stands[(k + 1) % count]:
                b = a + 2 * np.pi / count
                e = np.array([np.cos(b) * r, np.sin(b) * r, 0])
                for z, s in ((0.92, 0.12), (0.50, 0.14)):
                    ropes.append(rope(sagging(d + [0, 0, z], e + [0, 0, z], s, 7), 0.026))
    parts = [(WOOD, join([p.moved((0, 0, 0), rot_z(turn)) for p in wood]))]
    if ropes:
        parts.append((ROPE, join([p.moved((0, 0, 0), rot_z(turn)) for p in ropes])))
    bake_ao([parts[0][1]], 0.8, 16, floor=0.35)
    return parts


def leaf_shape(width, height):
    """A banner that hangs down from its origin and looks along -Y, with a point at its end."""
    p = np.array([[-width / 2, 0, 0], [width / 2, 0, 0], [width / 2, 0, -height * 0.8], [0, 0, -height], [-width / 2, 0, -height * 0.8]])
    return Part(p, [[0, 4, 1], [1, 4, 2], [2, 4, 3]], np.stack([p[:, 0], p[:, 2]], 1) * 1.6)


# ------------------------------------------------------------------------------------------------------ the giant tree

HEIGHTS = np.array([-34, -20, -8, 0, 12, 24, 30])
RADII = np.array([10.5, 7.2, 5.7, 5.3, 4.9, 4.4, 4.6])


def trunk_radius(y):
    return np.interp(y, HEIGHTS, RADII)


def trunk(v):
    """The bark of the giant tree. Two holes lead inside: the nest of the ants and the chimney."""
    sides, rows = 132, 190
    a = np.linspace(0, 2 * np.pi, sides + 1)
    y = np.linspace(HEIGHTS[0], HEIGHTS[-1], rows)
    aa, yy = np.meshgrid(a, y)
    flare = np.exp(-(yy + 34) / 16)
    ridge = (0.035 + 0.16 * flare) * np.cos(7 * aa + 0.012 * yy * 7 + 0.5 * np.sin(2 * aa)) + 0.022 * np.sin(17 * aa + 0.4 * np.sin(yy * 0.35)) \
        + 0.012 * np.sin(yy * 0.9 + 3 * np.sin(aa))
    r = trunk_radius(yy) * (1 + ridge)
    pos = np.stack([np.cos(aa) * r, np.sin(aa) * r, yy], -1).reshape(-1, 3)
    tri = grid_faces(rows, sides + 1)
    uv = np.stack([aa / (2 * np.pi) * 10, yy * 0.28], -1).reshape(-1, 2)
    whole = Part(pos, tri, uv)
    streaks = np.sin(3 * aa + 1.3 * np.sin(yy * 0.21)) + 0.8 * np.sin(5 * aa - yy * 0.13) + 0.7 * np.sin(yy * 0.55 + 2 * np.sin(2 * aa)) + 0.4 * np.sin(19 * aa + yy * 1.7)
    whole.with_color(r=np.clip(0.80 + 3.0 * ridge, 0.35, 1).ravel(), g=np.clip(0.12 + 0.20 * streaks, 0, 1).ravel())
    nrm = whole.normal.reshape(rows, sides + 1, 3)
    nrm[:, 0] = nrm[:, -1] = unit(nrm[:, 0] + nrm[:, -1])
    c = pos[tri].mean(1)
    nest = (np.abs(c[:, 0]) < 1.15) & (c[:, 1] > 0) & (c[:, 2] > -0.6) & (c[:, 2] < 1.25)
    door = (np.abs(c[:, 0]) < 1.0) & (c[:, 1] < 0) & (c[:, 2] > 11.7) & (c[:, 2] < 14.7)
    tri = tri[~nest & ~door]
    c = pos[tri].mean(1)
    for name, low, high in (("trunk root", -99, -3), ("trunk plaza", -3, 8), ("trunk market", 8, 20), ("trunk crown", 20, 99)):
        used, t = np.unique(tri[(c[:, 2] >= low) & (c[:, 2] < high)], return_inverse=True)
        part = Part(pos[used], t.reshape(-1, 3), uv[used], whole.normal[used], whole.color[used])
        v.meshes(name, [(GIANT, part)])


def boughs(v):
    """Branches of the giant tree and the leaves that they carry."""
    rng = v.rng
    wood = []
    for k in range(9):
        a = k * 2 * np.pi / 9 + 0.35
        out = rng.uniform(15, 22)
        d = np.array([np.cos(a), np.sin(a), 0])
        side = np.array([-d[1], d[0], 0]) * rng.uniform(-4, 4)
        t = np.linspace(0, 1, 16)[:, None]
        path = (1 - t) ** 2 * (d * 1.5 + [0, 0, 26.0]) + 2 * t * (1 - t) * (d * out * 0.55 + side * 0.2 + [0, 0, 30]) + t ** 2 * (d * out + side + [0, 0, 36 + rng.uniform(-2, 3)])
        wood.append(tube(path, np.linspace(1.9, 0.35, 16), 14, (4, 0.42), cap=False))
        for f, s in ((0.55, 5.0), (0.8, 5.5), (1.0, 6.5)):
            p = path[int(f * 15)] + [*rng.normal(0, 1.5, 2), 1.5]
            v.prop("Canopy/LeafCloud" + "AB"[k % 2], (p[0], p[2], -p[1]), None, s / 5.0 * rng.uniform(0.85, 1.1), collide=False)
    top = tube([(0, 0, 28), (0.3, 0, 34), (0.8, 0.5, 42)], [4.4, 2.6, 0.7], 24, (12, 0.42), cap=False)
    v.meshes("boughs", [(BARK, join(wood + [top]))], collide=False)
    for x, y, z, s in ((0, 42, 0, 1.5), (5, 40, 4, 1.3), (-6, 41, 2, 1.3), (2, 41, -7, 1.3), (-3, 39, 7, 1.2)):
        v.prop("Canopy/LeafCloudA", (x, y, z), None, s, collide=False)


def far_trees(v):
    """More giants all around, which fade away in the haze."""
    rng = v.rng
    for k in range(20):
        a = k * 2 * np.pi / 20 + rng.uniform(-0.12, 0.12)
        dist = (72, 105, 88, 140)[k % 4] * rng.uniform(0.9, 1.1)
        x, y = np.cos(a) * dist, np.sin(a) * dist
        r = rng.uniform(2.6, 4.6)
        height = rng.uniform(28, 46)
        trunk = tube([(x, y, -36), (x, y, -12), (x + rng.normal(0, 1), y, height * 0.5), (x + rng.normal(0, 2), y + rng.normal(0, 2), height)],
                     [r * 1.7, r * 1.1, r * 0.85, r * 0.6], 14, (9, 0.42), cap=False)
        v.meshes("far trunk", [(BARK, trunk)], collide=False, shadow=False)
        v.prop("Canopy/LeafCloudA", (x, height + 1.5, -y), None, 2.0, collide=False, shadow=False)
        for _ in range(5):
            b, q = rng.uniform(0, 6.28), rng.uniform(2, 11)
            v.prop("Canopy/LeafCloud" + "AB"[rng.integers(2)], (x + np.cos(b) * q, height + rng.uniform(-6, 5), -y - np.sin(b) * q), None, rng.uniform(1.5, 2.4), collide=False, shadow=False)


def small_tree(v, x, z, y0, out, r=1.35):
    """The trunk that carries a deck beside the giant tree. out is the direction away from the town."""
    rng = v.rng
    lean = np.array([out[0], 0, out[1]]) * 3.0
    top = y0 + 15
    p = [up(x, -34, z), up(x, y0 - 6, z), up(x, y0, z), up(x + lean[0] * 0.3, y0 + 7, z + lean[2] * 0.3), up(x + lean[0], top, z + lean[2])]
    wood = [tube(p, [r * 1.9, r * 1.15, r, r * 0.85, r * 0.6], 26, (4, 0.42), cap=False)]
    for k in range(5):
        a = k * 1.2566 + rng.uniform(-0.3, 0.3)
        reach = rng.uniform(3.0, 5.0)
        e = p[-1] + [np.cos(a) * reach, np.sin(a) * reach, rng.uniform(0.5, 3)]
        wood.append(tube([p[-1] - [0, 0, 2], (p[-1] + e) / 2 - [0, 0, 0.3], e], [r * 0.45, r * 0.3, r * 0.12], 9, (2, 0.42), cap=False))
        v.prop("Canopy/LeafCloud" + "AB"[k % 2], (e[0], e[2], -e[1]), None, rng.uniform(0.6, 0.85), collide=False)
    v.meshes("small trunk", [(BARK, join(wood))])


# ------------------------------------------------------------------------------------------------------------- places

START_DECK, LIBRARY, BEES, DEW, OWL, ARENA = (0, 0, -31), (28, 3, -16), (31, 6, 14), (4, 4, 33), (-30, 2, 14), (-27, 1, -17)
SIZES = {START_DECK: 7.5, LIBRARY: 8.5, BEES: 8.5, DEW: 8.5, OWL: 9.5, ARENA: 7.8}
PLAZA, MARKET = 15.0, 10.5
REGIONS = dict(root=(0, -9, 0), plaza=(0, 0, 0), nest=(0, 1, -5), market=(0, 12, 0), crown=(0, 24, 0), start=START_DECK, library=LIBRARY, bees=BEES, dew=DEW, owl=OWL,
               arena=ARENA)


def platform(v, name, at, gaps, allowed=None, tree=True, moss=None):
    """A deck with the tree that carries it at its outer edge."""
    x, y, z = at
    r = SIZES[at]
    out = np.array([x, z]) / np.hypot(x, z)
    tx, tz = out * (r - 0.3)
    hole = lambda px, py: np.hypot(px - tx, -py - tz) > 1.25  # noqa: E731
    both = hole if allowed is None else lambda px, py: hole(px, py) & allowed(px, -py)
    v.meshes(name, deck(v.rng, r, both, [*gaps, (heading(*out), 0.22)]), at)
    small_tree(v, x + tx, z + tz, y, out)
    struts = [beam(up(tx, -5.0, tz), up(tx - out[0] * f + side * out[1] * w, -0.3, tz - out[1] * f - side * out[0] * w), 0.26, 0.26, v.rng, 0.04)
              for f, w in ((r * 1.0, 3.0), (r * 0.5, 4.0)) for side in (-1, 1)]
    v.meshes(name + " struts", [(WOOD, join(struts))], at)


def way(v, a, ra, b, rb, mangoes=5, sag=0.5):
    """A rope bridge between two decks. Returns the directions in which it leaves them, with the width of the gap."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    d = unit((b - a) * [1, 0, 1])
    p, q = a + d * (ra - 0.12), b - d * (rb - 0.12)
    v.meshes("bridge", bridge(up(*p) + [0, 0, 0.045], up(*q) + [0, 0, 0.045], v.rng, sag))
    v.mango_line(p + (q - p) * 0.15 + [0, 0.9, 0], p + (q - p) * 0.85 + [0, 0.9, 0], mangoes, sag * 0.8)
    if np.linalg.norm(q - p) > 4:
        for t in (0.3, 0.7):  # lamps on posts beside the bridge
            c = p + (q - p) * t
            side = np.array([-d[2], 0, d[0]]) * 0.95
            v.prop("Canopy/Lamp" + ("Warm", "Pink")[int(t > 0.5)], (c[0] + side[0], c[1] + 1.75 - sag * 0.84, c[2] + side[2]), collide=False, shadow=False)
            v.meshes("lamp post", [(WOOD, join([tube([up(*(side * 0.95 + [0, -0.7, 0])), up(*(side * 1.25 + [0, 1.0, 0])), up(*(side + [0, 1.85, 0]))], [0.05, 0.045, 0.03], 7, (1, 0.6))]))],
                     c - [0, sag * 0.84, 0], collide=False)
    h = heading(d[0], d[2])
    return (h, 1.05 / ra), (h + np.pi, 1.05 / rb)


def town(v):
    """All decks and the ways between them."""
    gaps = {k: [] for k in ("plaza", "market", *SIZES)}
    center, high = (0, 0, 0), (0, 12, 0)

    def join_ways(a, ka, ra, b, kb, rb, **more):
        g, h = way(v, a, ra, b, rb, **more)
        gaps[ka].append(g)
        gaps[kb].append(h)
    join_ways(START_DECK, START_DECK, SIZES[START_DECK], center, "plaza", PLAZA, sag=0.35)
    for at in (LIBRARY, DEW, OWL, ARENA):
        join_ways(center, "plaza", PLAZA, at, at, SIZES[at])
    join_ways(LIBRARY, LIBRARY, SIZES[LIBRARY], BEES, BEES, SIZES[BEES], mangoes=6)
    join_ways(high, "market", MARKET, BEES, BEES, SIZES[BEES], mangoes=6, sag=0.8)

    v.meshes("plaza", deck(v.rng, PLAZA, lambda x, y: (np.hypot(x, y) > 4.7) | (np.abs(x) < 1.6) & (y > 0), gaps["plaza"]))
    struts = [beam(np.array([np.cos(a), np.sin(a), 0]) * 5.4 + [0, 0, -8], np.array([np.cos(a), np.sin(a), 0]) * 13 + [0, 0, -0.3], 0.5, 0.5, v.rng, 0.06)
              for a in np.arange(12) * np.pi / 6 + 0.2]
    v.meshes("plaza struts", [(WOOD, join(struts))])
    first = np.pi / 2 + 0.36
    steps, last = stairs(6.9, 4.9, first, 0.0, 12.0, v.rng, 0.2)
    v.meshes("stairs", steps)
    n = 60
    for k in range(4, n - 2, 4):
        a = first + k * 0.62 / 6.9
        v.marker("mango", (np.cos(a) * 6.6, 12 * (k + 1) / n + 0.9, -np.sin(a) * 6.6))

    def opening(x, y):  # room above the last steps
        a = np.arctan2(y, x)
        r = np.hypot(x, y)
        behind = (last + 0.05 - a) % (2 * np.pi)
        return (r > 4.3) & ~((behind < 1.35) & (r < 7.9))
    v.meshes("market", deck(v.rng, MARKET, opening, gaps["market"]), high)
    rail = []
    for k in range(6):  # a rail around the opening
        a = last - 1.35 + k * 0.25
        d = np.array([np.cos(a), np.sin(a), 0]) * 8.05
        rail.append(tube([d, d + [0, 0, 1.0]], 0.055, 8, (1, 0.6)))
        if k:
            rail.append(tube([before + [0, 0, 0.95], d + [0, 0, 0.95]], 0.035, 6))
        before = d
    v.meshes("market rail", [(WOOD, join(rail))], high)
    struts = [beam(np.array([np.cos(a), np.sin(a), 0]) * 4.6 + [0, 0, 8.2], np.array([np.cos(a), np.sin(a), 0]) * 9.4 + [0, 0, 11.7], 0.32, 0.32, v.rng, 0.05)
              for a in np.arange(10) * np.pi / 5 + 0.1]
    v.meshes("market struts", [(WOOD, join(struts))], collide=False)
    return gaps


def start(v, gaps):
    x, y, z = START_DECK
    platform(v, "start deck", START_DECK, gaps[START_DECK])
    v.marker("spawn", (x, y + 0.05, z - 2.5))
    v.marker("travel", (4.5, 0, -34), -1.57, world="LanternHarbor")
    v.marker("killzone", (0, -13, 0), height=-13.0)
    v.marker("friend", (x + 3.0, y, z + 1.6), np.pi + 0.7, who="Pip", teaches="ACORN_COPTER",
             says="Psst! Down here! I am Pip, the biggest monkey in Canopy City. Well... the bravest.|Our acorns are so fresh that they make you tiny! "
                  "But only inside a ring of mushrooms.|Tiny legs, big world: what was a floor is now a country. Beware of the owl, she likes snacks.|"
                  "Here, take my acorn cap. Hold jump to hover. Use it again to grow, anywhere you fit!")
    v.ring(x - 3.2, y, z + 1.0, 1.0)
    v.mango_ring((x, y + 0.9, z), 2.6, 6)
    v.meshes("rug", [(RUG, box((2.4, 3.4, 0.03), (0, 0, 0.012), 0.01, 1, 0.55))], (x + 3.2, y, z + 1.8), 0.7, collide=False)
    v.prop("Canopy/HoneyBarrel", (x + 5.1, y, z + 0.4))
    v.prop("Canopy/Stool", (x + 4.4, y, z + 3.4))
    # a landscape for the first minute at small size, with mangoes for his size
    v.litter((x - 3.2, y, z + 0.8), 3.4, 22, lambda a, b: np.hypot(a, b - 0.2) > 1.3 and np.hypot(a - 3.2, b) < 6.4 and a < 2.5)
    v.forest((x - 4.7, y, z + 2.6), 1.4, 26)
    v.meshes("forest floor", [(MOSS, lathe([(1.7, 0.0), (1.5, 0.014), (0.0, 0.02)], 30))], (x - 4.7, y, z + 2.6), collide=False)
    for a, b in ((-4.9, 0.0), (-4.9, 2.6), (-2.0, 3.6), (-3.4, 4.2)):
        v.marker("mango", (x + a, y + 0.35, z + b))
    v.prop("Nature/Fern", (x - 5.6, y - 0.05, z - 1.8), scale=0.9, collide=False)
    v.prop("Nature/Taro", (x + 5.2, y - 0.05, z - 3.0), scale=0.9, collide=False)


def library(v, gaps):
    """The room of a reader. Big Jaime pushes the books, small Jaime climbs them, and goes in where the mouse lives."""
    platform(v, "library deck", LIBRARY, gaps[LIBRARY])
    x, y, z = LIBRARY[0], LIBRARY[1], LIBRARY[2] + 1.0
    v.meshes("library hut", m.hut(v.rng, 5.0, 3.5, 2.3, np.pi / 2), (x, y, z))
    w = z + 0.9                                                     # the wall with the books
    lower, upper, room = [], [], []
    lower += [block((9.2, 1.22, 0.5), (0, 0, -0.25)), block((9.3, 0.08, 0.58), (0, 1.22, -0.27), 0.02, 0)]
    for k in range(8):  # doors
        lower.append(block((1.06, 0.98, 0.04), (-3.99 + k * 1.14, 0.12, -0.515), 0.02, 2))
    # the wall itself, with a hole for a mouse
    upper += [block((4.5, 0.44, 0.16), (-2.45, 1.30, 0.02)), block((4.5, 0.44, 0.16), (2.45, 1.30, 0.02)), block((9.4, 1.72, 0.16), (0, 1.74, 0.02))]
    parts = finish([(WOOD, lower + upper)], 0.0, 0.8, 16)
    shelves = [block((9.2, 0.06, 0.32), (0, 2.02 + 0.68 * k, -0.20), 0.012, 0) for k in range(3)]
    shelves += [block((0.07, 2.1, 0.32), (s, 1.30, -0.20), 0.012, 2) for s in (-4.55, -2.7, -0.62, 0.62, 2.7, 4.55)]
    parts.append((WOOD, join(shelves)))
    books = []
    for row, bottom in enumerate((1.30, 2.08, 2.76)):
        for a, b in ((-4.5, -2.74), (-2.66, -0.66), (0.66, 2.66), (2.74, 4.5)) if row == 0 else ((-4.5, -2.74), (-2.66, -0.66), (-0.58, 0.58), (0.66, 2.66), (2.74, 4.5)):
            books += [(c, p.moved(up(a, bottom, -0.10) + [0, 0.02, 0])) for c, p in m.standing_books(v.rng, b - a, 0.62 if row else 0.66, 0.2)]
    v.meshes("bookcase", parts + m.gather(books), (x, y, w))
    arch = np.linspace(0, np.pi, 12)
    v.meshes("mouse door", [(BRASS, tube([up(np.cos(a) * 0.21, 1.50 + np.sin(a) * 0.21, -0.07) for a in arch], 0.022, 7)),
                            (BRASS, join([tube([up(s * 0.21, 1.30, -0.07), up(s * 0.21, 1.50, -0.07)], 0.022, 7) for s in (-1, 1)]))], (x, y, w), collide=False)
    # behind it: the attic of the mouse
    room += [block((4.0, 0.2, 2.9), (0, 1.10, 1.5), 0.0, 0, 1.6), block((4.0, 0.12, 2.9), (0, 2.20, 1.5), 0.0, 0, 1.6),
             block((0.12, 1.2, 2.9), (-1.95, 1.1, 1.5), 0.0, 2, 1.6), block((0.12, 1.2, 2.9), (1.95, 1.1, 1.5), 0.0, 2, 1.6), block((4.0, 1.2, 0.12), (0, 1.1, 2.9), 0.0, 2, 1.6)]
    v.meshes("mouse attic", finish([(WOOD, room)], None, 0.6, 16), (x, y, w))
    f = y + 1.30
    v.meshes("mouse rug", [(RUG, box((1.5, 1.0, 0.012), (0, 0, 0.004), 0.004, 1, 1.4))], (x + 0.5, f, w + 1.3), 0.3, collide=False)
    v.prop("Canopy/MatchboxBed", (x - 1.5, f, w + 2.2), 0.0)
    v.prop("Canopy/Thimble", (x - 0.7, f, w + 2.35), 0.0, 1.2)
    v.prop("Canopy/Candle", (x + 1.55, f, w + 0.6), 0.0, 0.9)
    v.prop("Canopy/Candle", (x - 1.6, f, w + 0.7), 0.0, 0.7)
    v.prop("Canopy/Acorn", (x + 1.4, f, w + 2.4), 2.0, 0.9)
    v.marker("light", (x + 0.1, f + 0.75, w + 1.4), radius=4.5, r=3.2, g=1.7, b=0.7)
    v.marker("lantern", (x + 1.0, f + 0.42, w + 1.9), id="shelf", name="Behind the Bookshelf")
    v.mango_line((x + 0.0, f + 0.2, w + 0.6), (x + 0.5, f + 0.2, w + 1.5), 3)
    # the books that he pushes, up against the doors
    stack = [(c, p) for c, p in m.book(v.rng, (1.5, 1.3, 0.36), BOOKS[0])]
    stack += [(c, p.moved((0, -0.27, 0.36))) for c, p in m.book(v.rng, (1.5, 0.75, 0.36), BOOKS[3])]
    v.marker("book", (x - 2.6, y, w - 1.22), parts=m.gather(stack), x=2.6, z=0.0)
    v.meshes("library rug", [(RUG, box((4.4, 3.0, 0.02), (0, 0, 0.008), 0.006, 1, 0.5))], (x + 0.4, y, w - 3.6), collide=False)
    v.ring(x + 3.2, y, w - 3.2, 0.85)
    v.prop("Canopy/Teapot", (x + 2.3, y, w - 1.25), 0.4, 1.25)          # the landmark
    v.prop("Canopy/Cup", (x + 1.35, y, w - 1.75), 1.0)
    v.prop("Canopy/Cup", (x + 3.5, y, w - 1.0), 2.0)
    v.prop("Canopy/Ink", (x - 3.6, y + 1.30, w - 0.40), 0.0)
    v.prop("Canopy/Candle", (x + 1.9, y + 1.30, w - 0.42), 0.0)
    v.prop("Canopy/Table", (x - 3.0, y, z - 7.0), 0.0)
    v.prop("Canopy/Stool", (x - 4.2, y, z - 6.6))
    for k, (a, b) in enumerate(((-0.4, -1.8), (0.4, -2.4), (1.2, -3.0), (-1.4, -3.4))):  # crumbs and pages on the floor
        v.meshes("page", [(PAPER, box((0.32, 0.44, 0.006), (0, 0, 0.004), 0, 0))], (x + a, y + 0.02, w + b), k * 1.3, collide=False)
    v.litter((x, y, z - 5.0), 3.2, 12, lambda a, b: b < 1.0)
    v.mango_line((x - 4.0, y + 1.75, w - 0.38), (x - 1.0, y + 1.75, w - 0.38), 3)
    v.marker("checkpoint", (x - 1.5, y, z - 5.8), np.pi)
    v.prop("Canopy/LampWarm", (x, y + 4.3, z - 1.2), collide=False, shadow=False)
    v.marker("light", (x, y + 3.1, z - 1.6), radius=8.0, r=7.0, g=3.9, b=1.6)


def nest(v):
    """Through the root of the giant tree: only the ants cross the honey."""
    rng = v.rng
    walls = [block((0.3, 1.0, 6.7), (-1.15, 0, -3.35), 0), block((0.3, 1.0, 6.6), (1.15, 0, -3.4), 0),          # the way in
             block((0.3, 1.0, 4.0), (-1.15, 0, 0), 0), block((5.4, 1.0, 0.3), (1.55, 0, 2.15), 0), block((3.2, 1.0, 0.3), (2.6, 0, -0.15), 0),
             block((0.3, 1.0, 2.4), (4.25, 0, 1.0), 0)]
    roof = [block((2.6, 0.12, 9.0), (0, 0.9, -2.2), 0), block((3.2, 0.12, 2.6), (2.8, 0.9, 1.0), 0)]
    floor = [block((2.4, 0.05, 9.4), (0, -0.045, -2.7), 0), block((3.4, 0.05, 2.4), (2.7, -0.045, 1.0), 0)]
    v.meshes("nest", [(COMB, join(walls + roof))])
    v.meshes("nest floor", [(FINE, join(floor))])
    bars = [block((1.0, 0.09, 0.09), (-0.5, 0.42, -3.2), 0.02), block((1.0, 0.09, 0.09), (0.5, 0.42, -1.7), 0.02)]
    v.meshes("nest bars", [(BARK, join(bars))])
    v.marker("honey", (0, 0.02, -2.2), x=1.0, z=4.2)
    v.marker("honey", (1.9, 0.02, 1.0), x=0.9, z=1.0)
    pool = [box((2.0, 8.4, 0.012), up(0, 0.004, -2.2), 0, 0), box((1.8, 2.0, 0.012), up(1.9, 0.004, 1.0), 0, 0)]
    drips = [tube([up(sx, 0.9, sz), up(sx, 0.45, sz), up(sx, 0.02, sz)], [0.07, 0.035, 0.09], 8) for sx, sz in ((-0.92, -4.6), (0.94, -2.6), (-0.93, -0.6), (1.6, 0.12), (2.3, 1.9))]
    v.meshes("honey pool", [(HONEY, join(pool + drips))], collide=False)
    # the root around the way in
    t = np.linspace(0, np.pi, 26)
    rows = []
    for depth, wide, high in ((-4.6, 2.5, 2.6), (-5.6, 2.2, 2.1), (-6.6, 1.85, 1.62), (-7.3, 1.66, 1.42), (-7.55, 1.40, 1.18), (-7.42, 1.02, 0.92), (-6.5, 1.0, 0.90)):
        k = 1 + 0.05 * np.sin(5 * t + depth) + 0.03 * np.sin(11 * t + depth * 3)
        k = k if depth > -7.4 or depth < -7.5 else 1 + 0 * t
        inner = depth in (-7.42, -6.5)
        p = 2.6 if inner else 3.2                                  # the inside is nearly square
        ct, st = np.cos(t), np.sin(t)
        f = (np.abs(ct) ** p + np.abs(st) ** p) ** (-1 / p)
        rows.append(np.stack([ct * f * wide * k, 0 * t - depth, st * f * high * k - 0.02], 1))
    pos = np.array(rows).reshape(-1, 3)
    uv = np.stack(np.broadcast_arrays((t / np.pi * 3)[None], (np.arange(len(rows)) * 0.42)[:, None]), -1).reshape(-1, 2)
    root = Part(pos, grid_faces(len(rows), len(t)), uv)
    c = pos[root.tri].mean(1)
    outward = c - np.array([0, 1, 0]) * c - [0, 0, 0.3]
    face = np.cross(pos[root.tri[:, 1]] - pos[root.tri[:, 0]], pos[root.tri[:, 2]] - pos[root.tri[:, 0]])
    if (face * outward).sum() < 0:
        root = Part(pos, root.tri[:, ::-1], uv)
    root.normal = smooth_normals(root.pos, root.tri)
    root.with_color(g=np.clip(0.35 + 0.5 * np.sin(root.pos[:, 0] * 2.3 + root.pos[:, 1]) * root.normal[:, 2], 0, 1))
    v.meshes("root", [(GIANT, root)])
    v.marker("light", (0, 0.7, -4.0), radius=4.5, r=3.0, g=1.5, b=0.35)
    v.marker("light", (2.6, 0.7, 1.0), radius=4.0, r=3.0, g=1.5, b=0.35)
    path = [(-0.42, -9.4), (-0.42, 1.42), (3.55, 1.42), (3.55, 0.58), (0.42, 0.58), (0.42, -9.4)]
    v.marker("ants", (path[0][0], 0, path[0][1]), parts=m.ant(rng), path=", ".join(f"{p:.2f} 0 {q:.2f}" for p, q in path), count=20, speed=1.0)
    v.marker("lantern", (3.72, 0.45, 1.0), id="ants", name="The Honey Road")
    for q in (-5.6, -4.4, -2.45, -0.6):
        v.marker("mango", (-0.42, 0.66, q))
    v.ring(2.9, 0, -9.4)
    v.prop("Canopy/HoneyBarrel", (2.6, 0, -7.0))
    v.prop("Canopy/HoneyBarrel", (-2.7, 0, -7.2))
    for a, b in ((-3.6, -9.8), (4.6, -9.0)):
        v.meshes("forest floor", [(MOSS, lathe([(1.25, 0.0), (1.1, 0.014), (0.0, 0.02)], 30))], (a, 0, b), collide=False)
        v.forest((a, 0, b), 1.1, 16)
    v.litter((0, 0, -8.6), 4.2, 20, lambda a, b: b > -3.4 and abs(a) > 1.0 and np.hypot(a - 2.9, b + 0.8) > 1.3 and np.hypot(a, b - 8.6) > 6.4)


def arena(v, gaps):
    """The hollow of the soldier ant: a ring of logs under a roof of branches."""
    platform(v, "arena deck", ARENA, gaps[ARENA])
    rng = v.rng
    x, y, z = ARENA
    r, height = 3.6, 2.7
    logs, roof = [], []
    n = 68
    for k in range(n):
        a = k * 2 * np.pi / n                                      # 0 looks along +X
        px, pz = np.cos(a) * r, np.sin(a) * r
        gate = pz > 0 and abs(px) < 0.40                          # as high as a tiny monkey, but easy to walk through
        niche = pz < 0 and abs(px) < 0.52
        top = height if niche or pz > 0 and abs(px) < 0.1 else height + rng.uniform(0, 0.25)
        for low, high in ((0.42, top),) if gate else ((0.0, 2.0), (2.62, height)) if niche else ((0.0, top),):
            logs.append(tube([up(px, low - (0.02 if low == 0 else 0), pz), up(px * 1.004, high, pz)], 0.185, 9, (1, 0.7)))
    for k in range(16):
        q = -r + 0.25 + k * 0.45
        half = np.sqrt(max(r * r - q * q, 0.3)) + 0.25
        roof.append(tube([up(-half, height + 0.05 + rng.uniform(-0.03, 0.03), q), up(0, height + 0.16, q + rng.uniform(-0.05, 0.05)), up(half, height + 0.05, q)], [0.10, 0.12, 0.10], 8, (1, 0.7)))
    v.meshes("arena", finish([(BARK, logs + roof)], 0.0, 1.0, 14), ARENA)
    hollow = [block((1.3, 0.14, 2.2), (0, 1.87, -r - 0.6), 0.02), block((1.3, 0.14, 2.2), (0, 2.62, -r - 0.6), 0.02), block((0.14, 0.7, 2.2), (-0.58, 1.95, -r - 0.6), 0.02),
              block((0.14, 0.7, 2.2), (0.58, 1.95, -r - 0.6), 0.02), block((1.3, 0.8, 0.14), (0, 1.9, -r - 1.65), 0.02)]
    hollow += [block((0.16, 1.9, 0.16), (s * 0.5, 0, -r - 1.5), 0.02, 2) for s in (-1, 1)]
    v.meshes("trophy room", finish([(WOOD, hollow)], None, 0.6, 14), ARENA)
    # a steep roof, on which nobody can stand
    v.meshes("trophy roof", [(THATCH, thatch_cone(1.25, 0.05, 2.55, 1.9, rng, 28))], (x, y, z - r - 0.75))
    v.marker("lantern", (x, y + 2.38, z - r - 1.0), id="armour", name="The Knight on its Back")
    for a, b in ((-1.7, 0.6), (1.6, 1.0), (0.3, -1.5)):
        v.dew(x + a, y, z + b)
    v.marker("soldier", (x, y, z - 0.4), parts=m.soldier(rng), radius=1.7, bounce=2.0)
    v.ring(x, y, z + 5.6, 0.85)
    v.ring(x - 2.5, y, z - 1.6, 0.6)                               # whoever grows in there can get out again
    v.litter(ARENA, 3.2, 26, lambda a, b: min(np.hypot(a - p, b - q) for p, q in ((-1.7, 0.6), (1.6, 1.0), (0.3, -1.5), (-2.5, -1.6))) > 0.8)
    v.litter((x, y, z + 5.4), 2.2, 8, lambda a, b: np.hypot(a, b) > 1.2 and b > -1.4)
    v.marker("light", (x, y + 2.0, z), radius=5.5, r=2.4, g=1.7, b=0.9)
    v.mango_ring((x, y + 0.35, z), 2.7, 6, 0.5)
    v.prop("Canopy/HoneyBarrel", (x + 5.0, y, z + 3.4))
    for s in (-1, 1):  # lamps and banners beside the gate
        v.prop("Canopy/LampPink", (x + s * 1.1, y + 2.5, z + 4.0), collide=False, shadow=False)
        cloth = leaf_shape(0.62, 1.5)
        v.meshes("banner", [(RUG, cloth)], (x + s * 2.1, y + 2.35, z + np.sqrt(r * r - 4.4) + 0.24), s * 0.62, collide=False)
    for a, b, k in ((-2.0, -0.6, 1.3), (1.2, 1.6, 1.1), (0.4, -1.9, 1.5), (2.2, -0.8, 1.0)):  # moss on the roof
        v.prop("Canopy/MossPatch", (x + a, y + 2.92, z + b), None, k, collide=False, shadow=False)
    for a, b, kind in ((5.6, -2.5, "BushGreen"), (-5.8, 1.6, "Taro"), (-4.8, 4.6, "Fern")):
        v.prop("Nature/" + kind, (x + a, y - 0.04, z + b), None, 0.85, collide=False)


def owl(v, gaps):
    """Her beak opens the lid, and a monkey that grows in time gives her a surprise."""
    x, y, z = OWL
    platform(v, "owl deck", OWL, gaps[OWL], lambda px, pz: (np.abs(px) > 0.8) | (np.abs(pz) > 0.8))
    rng = v.rng
    pit = [block((0.2, 1.9, 2.0), (s * 0.9, -1.9, 0)) for s in (-1, 1)] + [block((2.0, 1.9, 0.2), (0, -1.9, s * 0.9)) for s in (-1, 1)]
    v.meshes("pit", finish([(BARK, pit + [block((2.0, 0.2, 2.0), (0, -1.9, 0))])], None, 1.0, 14), OWL)
    # the camera looks through the nearest wall, and sees the dark earth behind it instead of the fog
    behind = box((3.4, 3.4, 2.6), up(0, -1.5, 0), 0)
    v.meshes("pit earth", [(BARK, Part(behind.pos, behind.tri[:, ::-1], behind.uv, -behind.normal, behind.color * [0.35, 1, 1, 1]))], OWL, collide=False, shadow=False)
    v.meshes("pit moss", [(MOSS, block((1.6, 0.04, 1.6), (0, -1.70, 0), 0))], OWL)
    lid = [block((0.36, 0.07, 1.56), (-0.6 + 0.4 * k, -0.075, 0), 0.02) for k in range(4)]
    v.marker("lid", (x, y + 0.0, z), parts=[(BARK, join(lid)), (BRASS, lathe([(0.30, -0.004), (0.32, 0.002), (0.24, 0.002), (0.22, -0.004)], 28))], radius=0.9)
    v.marker("lantern", (x, y - 1.05, z), id="lid", name="Under the Owl's Beak")
    # the dead tree where she sits
    px, pz = 0.0, -7.2
    wood = [tube([up(px, -0.4, pz), up(px + 0.1, 2.5, pz + 0.1), up(px - 0.1, 5.2, pz), up(px + 0.3, 7.6, pz - 0.4)], [0.55, 0.36, 0.30, 0.10], 16, (3, 0.42)),
            tube([up(px - 0.1, 4.9, pz), up(px - 1.0, 5.7, pz + 0.2), up(px - 1.8, 6.0, pz + 0.1)], [0.22, 0.15, 0.05], 9, (1, 0.42)),
            tube([up(px, 5.6, pz), up(px + 0.7, 5.88, pz + 0.5), up(px + 1.6, 5.95, pz + 0.8), up(px + 2.6, 6.5, pz + 0.9)], [0.2, 0.14, 0.12, 0.04], 9, (1, 0.42)),
            tube([up(px, 3.2, pz), up(px + 0.8, 4.0, pz - 0.4), up(px + 1.2, 4.9, pz - 0.6)], [0.16, 0.10, 0.03], 8, (1, 0.42))]
    v.meshes("dead tree", [(BARK, join(wood))], OWL)
    body, head, wings = m.owl(rng)
    node = v.marker("owl", (x + 1.5, y + 6.0, z + pz + 0.75), 0.0, parts=body, radius=9.0, floor=y - 0.5, group="owl")
    v.g.node("head", v.g.mesh("owl head", head), pos=(0, 0, 1.02), parent=node)
    for k, s in enumerate((-1, 1)):
        v.g.node(f"wing{k}", v.g.mesh("owl wing", wings[k]), pos=(s * 0.33, 0.02, 0.92), parent=node)
    for a, b in ((-3.0, 1.0), (3.2, -1.0), (0.5, 3.6), (-2.2, -3.2), (3.9, 2.9)):  # leaves that hide him
        v.prop("Canopy/Parasol", (x + a, y, z + b), None, 1.1)
    v.ring(x + 4.8, y, z - 1, 0.7)
    v.ring(x - 4.6, y, z + 1, 0.7)
    v.litter(OWL, 7.6, 46, lambda a, b: max(abs(a), abs(b)) > 1.5 and min(np.hypot(a - p, b - q) for p, q in ((4.8, -1), (-4.6, 1), (0, -7.2))) > 1.1)
    v.mango_ring((x, y + 0.35, z), 3.4, 7, 0.3)
    for a, b, k in ((5.6, 4.6, 1.5), (-6.0, -3.6, 1.7), (-4.4, 5.6, 1.4)):
        v.meshes("forest floor", [(MOSS, lathe([(k * 1.15, 0.0), (k, 0.014), (0.0, 0.02)], 30))], (x + a, y, z + b), collide=False)
        v.forest((x + a, y, z + b), k, int(12 * k * k))
    for a, b, kind in ((7.6, 3.0, "BushRed"), (-7.4, 3.2, "BushGreen"), (3.4, -7.4, "Taro"), (-3.6, -7.6, "Fern")):
        v.prop("Nature/" + kind, (x + a, y - 0.04, z + b), None, 0.95, collide=False)
    v.marker("chime", (x - 0.4, y + 7.0, z + pz + 0.3), note=4)
    v.marker("checkpoint", (x + 7.0, y, z - 3.6), np.pi / 2)


def bees(v, gaps):
    """The garden that the bees paint. Their colors are yellow and blue, and both together are green."""
    platform(v, "garden deck", BEES, gaps[BEES])
    rng = v.rng
    x, y, z = BEES
    bed = lathe([(6.6, 0.0), (6.45, 0.035), (0.0, 0.04)], 56)
    v.meshes("garden moss", [(MOSS, bed)], BEES)
    g = y + 0.04
    v.marker("bees", (x + 0.2, g + 1.5, z + 5.2), group="garden")
    hive = [lathe([(0.10, 0.0), (0.34, 0.05), (0.45, 0.25), (0.47, 0.5), (0.38, 0.78), (0.2, 0.95), (0.0, 1.0)], 28).moved(up(0, 1.5, 0))]
    hive = [Part(h.pos * [1 + 0, 1, 1], h.tri, h.uv, h.normal) for h in hive]
    v.meshes("hive", [(THATCH, join(hive)), (WOOD, join([tube([up(-1.2, 0, 0), up(-1.1, 1.6, 0), up(-0.5, 2.75, 0), up(0.1, 2.85, 0)], [0.12, 0.10, 0.08, 0.05], 10, (1, 0.6)),
                                                         tube([up(0, 2.85, 0), up(0, 2.45, 0)], 0.03, 6)])),
                      ("Canopy/Pupil", lathe([(0.09, 0), (0, 0.004)], 14).moved(up(0, 1.8, -0.47), basis((0, 1, 0.1))))], (x + 0.2, g, z + 5.2))
    v.meshes("yellow flower", m.tulip(rng, 0.62, 0.36, "Canopy/PetalYellow"), (x - 4.6, g, z + 0.6), collide=False)
    v.marker("paint", (x - 4.6, g + 0.7, z + 0.6), color="yellow")
    # the blue one stands on a stump, so he needs a drop of dew to lead the bees there
    stump = tube([up(0, -0.05, 0), up(0, 0.4, 0), up(0, 0.95, 0)], [0.85, 0.68, 0.66], 26, (3, 0.42))
    v.meshes("stump", [(BARK, stump), (MOSS, lathe([(0.64, 0.951), (0.0, 0.965)], 26))], (x + 4.4, g, z - 1.4))
    v.meshes("blue flower", m.tulip(rng, 0.5, 0.36, "Canopy/PetalBlue"), (x + 4.55, g + 0.96, z - 1.5), collide=False)
    v.marker("paint", (x + 4.55, g + 1.5, z - 1.5), color="blue")
    v.dew(x + 3.2, g, z - 0.7, 0.2, 1.35)
    colors = dict(yellow=(1, "Canopy/PaintYellow"), blue=(2, "Canopy/PaintBlue"), green=(3, "Canopy/PaintGreen"))
    for a, b, c in ((-2.6, 3.4, "yellow"), (-1.0, -2.6, "green"), (1.4, 2.6, "blue"), (3.6, 3.0, "green"), (0.4, 0.2, "yellow")):
        bands, material = colors[c]
        v.meshes("flower pot", m.flower_pot(rng, bands, material), (x + a, g, z + b))
        v.marker("blossom", (x + a, g + 0.42, z + b), parts=m.tulip(rng, 0.62, 0.32), wants=c, group="garden")
    v.marker("lantern", (x + 0.3, g + 0.72, z - 4.6), id="garden", name="The Bees' Painting", group="garden")
    v.ring(x - 3.4, g, z - 4.0, 0.85)
    v.litter((x, g, z), 6.0, 34, lambda a, b: min(np.hypot(a - p, b - q) for p, q in ((-3.4, -4.0), (4.4, -1.4), (3.2, -0.7), (-2.6, 3.4), (-1.0, -2.6), (1.4, 2.6), (3.6, 3.0), (0.4, 0.2), (-4.6, 0.6), (0.3, -4.6))) > 0.95)
    for k in range(26):
        a, r = rng.uniform(0, 6.28), rng.uniform(4.9, 6.2)
        q = np.array([np.sin(a), np.cos(a)]) * r
        if np.hypot(q[0] + 3.4, q[1] + 4.0) > 1.4 and np.hypot(q[0] - 0.3, q[1] + 4.6) > 1.2 and np.hypot(q[0] - 4.4, q[1] + 1.4) > 1.4:
            v.prop("Nature/GrassTuft", (x + q[0], g - 0.02, z + q[1]), None, rng.uniform(0.7, 1.1), collide=False, shadow=False)
    v.mango_ring((x, g + 0.9, z), 5.6, 8, 0.4)
    v.marker("checkpoint", (x - 6.9, y, z - 1.0), -np.pi / 2)


def dew_garden(v, gaps):
    """A drop of dew has to get to a thirsty flower, and it spills when he hurries."""
    platform(v, "dew deck", DEW, gaps[DEW])
    rng = v.rng
    x, y, z = DEW
    ring_at, spring, flower = (0.0, -5.6), (-5.0, -1.0), (4.6, 1.8)
    v.ring(x + ring_at[0], y, z + ring_at[1], 0.85)
    # the spring: a cupped leaf on a stump, where drops gather
    stump = tube([up(0, -0.05, 0), up(0, 0.5, 0), up(0, 1.0, 0)], [1.05, 0.82, 0.80], 28, (4, 0.42))
    v.meshes("spring", [(BARK, stump), (MOSS, lathe([(0.78, 1.001), (0.0, 1.012)], 28))], (x + spring[0], y, z + spring[1]))
    v.meshes("spring leaf", m.dew_leaf(rng, 0.52), (x + spring[0] - 0.25, y + 1.01, z + spring[1] + 0.25), collide=False)
    v.marker("drop", (x + spring[0] - 0.25, y + 1.03, z + spring[1] + 0.25), parts=m.drop(0.11))
    v.dew(x + spring[0] + 0.6, y, z + spring[1] - 1.45, 0.2, 1.4)
    # a twig leads down, over a log, along a branch, and up to the pot
    def twig(points, r=0.10):
        p = np.array([up(*q) for q in points])
        t = np.linspace(0, len(p) - 1, 6 * (len(p) - 1) + 1)
        i = np.minimum(t.astype(int), len(p) - 2)
        f = (t - i)[:, None]
        a, b, c, d = p[np.maximum(i - 1, 0)], p[i], p[i + 1], p[np.minimum(i + 2, len(p) - 1)]
        path = 0.5 * (2 * b + (c - a) * f + (2 * a - 5 * b + 4 * c - d) * f ** 2 + (3 * b - 3 * c + d - a) * f ** 3)
        part = tube(path, r, 14, (1, 0.9))
        high = part.pos[:, 2]
        return part, path, high
    s, e = spring, flower
    points = [(s[0] + 0.55, 0.92, s[1] + 0.3), (s[0] + 1.6, 0.78, s[1] + 0.9), (s[0] + 2.9, 0.62, s[1] + 1.9), (-0.9, 0.62, 2.7), (0.6, 0.74, 3.3), (2.2, 0.72, 3.4), (3.4, 0.66, 2.7), (e[0] - 0.42, 0.50, e[1] + 0.2)]
    part, path, _ = twig(points, 0.13)
    part.pos[:, 2] -= 0.0
    v.meshes("twig", [(BARK, part)], DEW)
    posts = [tube([up(p[0], -0.05, p[2]), up(p[0], p[1] - 0.06, p[2])], [0.09, 0.07], 8, (1, 0.6)) for p in points[1:-1]]
    v.meshes("twig posts", [(BARK, join(posts))], DEW, collide=False)
    v.meshes("thirsty pot", m.flower_pot(rng, 2, "Canopy/PaintBlue"), (x + e[0], y, z + e[1]))
    v.marker("thirsty", (x + e[0], y + 0.42, z + e[1]), parts=m.tulip(rng, 1.1, 0.46, "Canopy/Bloom"), group="thirsty")
    v.marker("lantern", (x + e[0] - 1.2, y + 0.55, z + e[1] - 1.0), id="flower", name="A Drop for the Thirsty", group="thirsty")
    # ants that cross his way on the ground, for whoever takes the short cut
    path = [(-1.6, -3.6), (-1.6, 5.6), (-0.8, 5.6), (-0.8, -3.6)]
    v.marker("ants", (x + path[0][0], y, z + path[0][1]), parts=m.ant(rng), path=", ".join(f"{x + p:.2f} {y} {z + q:.2f}" for p, q in path), count=11, speed=0.9)
    v.prop("Canopy/WateringCan", (x + 2.6, y, z - 2.6), 2.4, 1.5)          # the landmark
    v.litter(DEW, 6.6, 38, lambda a, b: not -2.2 < a < -0.3 and min(np.hypot(a - p, b - q) for p, q in (ring_at, spring, (-4.4, -2.45), flower, (2.6, -2.6), (3.4, 0.8))) > 1.15)
    v.mango_ring((x + 2.6, y + 0.9, z - 2.6), 1.9, 5)
    for q in points[2:7]:
        v.marker("mango", (x + q[0], y + q[1] + 0.32, z + q[2]))
    for a, b, k in ((-5.6, 2.9, 1.3), (5.6, -1.2, 1.1)):
        v.meshes("forest floor", [(MOSS, lathe([(k * 1.15, 0.0), (k, 0.014), (0.0, 0.02)], 30))], (x + a, y, z + b), collide=False)
        v.forest((x + a, y, z + b), k, int(12 * k * k))
    for a, b in ((5.4, -3.4), (-3.4, 5.4), (2.6, 6.2)):
        v.prop("Nature/Taro", (x + a, y - 0.03, z + b), None, 0.9, collide=False)


def market(v):
    """The upper town, and the chimney that needs a friend from a later world."""
    rng = v.rng
    y = 12.0
    v.mango_ring((0, y + 0.9, 0), 9.2, 12, 0.2)
    v.marker("checkpoint", (3.4, y, 7.6), 0.4)
    # the chimney: a hollow with a waist, too high for any jump
    r = 2.7
    rows = [(r, h) for h in np.linspace(0, 5.4, 19)] + [(r - 0.15, 6.0), (1.35, 6.25), (1.35, 6.6), (r - 0.15, 6.9), (r, 7.4), (r, 13.2), (1.2, 14.4), (0.0, 14.6)]
    wall = lathe(rows, 48, 0.42)
    wall = Part(wall.pos, wall.tri[:, ::-1], wall.uv, -wall.normal, wall.color)
    c = wall.pos[wall.tri].mean(1)
    door = (np.abs(c[:, 0]) < 0.80) & (c[:, 1] < 0) & (c[:, 2] < 2.4)
    wall.tri = wall.tri[~door]
    floor = [block((5.4, 0.1, 5.4), (0, -0.1, 0), 0)]
    v.meshes("chimney", [(BARK, wall), (WOOD, join(floor))], (0, y, 0))
    way_in = [block((0.25, 2.5, 2.9), (s * 0.90, 0, 3.55), 0.02, 2) for s in (-1, 1)] + [block((2.05, 0.25, 2.9), (0, 2.45, 3.55), 0.02), block((1.7, 0.08, 2.9), (0, -0.085, 3.55), 0.01)]
    v.meshes("chimney door", finish([(WOOD, way_in)], None, 0.8, 12), (0, y, 0))
    t = np.linspace(0, np.pi, 14)
    frame = tube([up(np.cos(a) * 1.15, 1.9 + np.sin(a) * 0.95, 5.05) for a in t], 0.26, 9, (1, 0.6))
    v.meshes("door frame", [(BARK, join([frame] + [tube([up(s * 1.15, 0, 5.05), up(s * 1.15, 1.95, 5.05)], 0.27, 9, (1, 0.6)) for s in (-1, 1)]))], (0, y, 0))
    v.meshes("nest ledge", finish([(WOOD, [block((2.6, 0.16, 1.3), (0, 8.74, -1.75), 0.03)]), (THATCH, [lathe([(0.62, 9.56), (0.80, 9.72), (0.86, 9.86), (0.74, 9.90), (0.55, 9.72), (0, 9.66)], 26).moved((0, 1.75, -0.66))])]), (0, y, 0))
    v.marker("lantern", (0, y + 9.7, -1.75), id="chimney", name="Up the Chimney")
    v.marker("hook", (0, y + 9.0, 0), radius=9.0)
    v.marker("hook", (0, y + 13.7, 0), radius=9.0)
    v.marker("light", (0, y + 3.0, 0.5), radius=6.0, r=5.0, g=2.6, b=1.0)
    v.marker("light", (0, y + 10.5, 0), radius=6.0, r=3.0, g=2.2, b=1.2)
    # stalls and huts
    for a, s in ((0.95, 2.1), (-1.35, 2.0)):
        d = np.array([np.sin(a), 0, np.cos(a)]) * 7.9
        v.meshes("small hut", m.hut(rng, s, 2.4, 2.2, heading(-d[0], -d[2]), (0.0,)), (d[0], y, d[2]))
        v.prop("Canopy/Lamp" + ("Teal", "Pink")[int(a > 0)], (d[0] * 0.62, y + 3.0, d[2] * 0.62), collide=False, shadow=False)
    hx, hz = np.sin(0.95) * 7.9, np.cos(0.95) * 7.9
    v.prop("Canopy/Table", (hx, y, hz), 0.0, 0.8)
    v.prop("Canopy/Teapot", (hx, y + 0.64, hz), 1.0, 0.7)
    # a doll's house with a chime, for a small visitor
    q = np.array([np.sin(-1.35), 0, np.cos(-1.35)]) * 8.2
    house = [block((1.4, 0.06, 1.2), (0, 0, 0), 0.01), block((1.4, 0.9, 0.05), (0, 0.06, -0.58), 0.01), block((0.05, 0.9, 1.2), (-0.68, 0.06, 0), 0.01), block((0.05, 0.9, 1.2), (0.68, 0.06, 0), 0.01),
             block((0.5, 0.9, 0.05), (-0.45, 0.06, 0.58), 0.01), block((0.5, 0.9, 0.05), (0.45, 0.06, 0.58), 0.01), block((0.4, 0.45, 0.05), (0, 0.51, 0.58), 0.01), block((1.5, 0.06, 1.3), (0, 0.96, 0), 0.01)]
    v.meshes("doll's house", finish([(FINE, house)], 0.0, 0.4, 14), (q[0], y, q[2]), np.pi / 2 + 0.22)
    v.marker("chime", (q[0], y + 0.55, q[2]), note=2)
    v.ring(-4.4, y, 5.6, 0.8)
    v.litter((-5.4, y, 4.0), 3.0, 12, lambda a, b: np.hypot(a - 1.0, b - 1.6) > 1.1 and np.hypot(a - 5.4, b + 4.0) > 5.6 and np.hypot(a - 5.4, b + 4.0) < 10 and np.hypot(a + 5.4 - q[0], b + 4 - q[2]) > 0.9)


def crown(v):
    """The highest place: a nest in the fork of the giant tree, with a glow flower for flying."""
    y = 24.0
    a0 = 2.2
    v.meshes("crown deck", deck(v.rng, 7.2, lambda x, z: np.hypot(x, z) > 3.9, [(a0, 0.24), (a0 + np.pi, 0.5)]), (0, y, 0))
    struts = [beam(np.array([np.cos(a), np.sin(a), 0]) * 4.2 + [0, 0, 20.6], np.array([np.cos(a), np.sin(a), 0]) * 6.4 + [0, 0, 23.7], 0.28, 0.28, v.rng, 0.05) for a in np.arange(8) * np.pi / 4]
    v.meshes("crown struts", [(WOOD, join(struts))], collide=False)
    d = np.array([np.cos(a0), 0, -np.sin(a0)])
    p = d * 7.45
    v.marker("vine", (p[0], y + 1.4, p[2]), length=12.3)
    arm = [tube([up(*(d * 6.9 + [0, 0.0, 0])), up(*(d * 7.0 + [0, 2.1, 0])), up(*(d * 7.45 + [0, 2.4, 0])), up(*(d * 7.45 + [0, 1.4, 0]))], [0.08, 0.07, 0.05, 0.03], 8, (1, 0.6))]
    v.meshes("vine arm", [(WOOD, join(arm))], (0, y, 0), collide=False)
    v.mango_line(p + [0, 13.5, 0] + d * 0.6, p + [0, 22.5, 0] + d * 0.6, 5)
    v.mango_ring((0, y + 0.9, 0), 5.6, 10)
    e = -d
    v.marker("glowflower", tuple(e * 5.8 + [0, y, 0]))
    v.marker("lantern", tuple(np.array([e[2], 0, -e[0]]) * 5.7 + [0, y + 0.95, 0]), id="mangoes", name="A Hundred Giant Mangoes", group="mangoes")
    v.marker("lantern", tuple(np.array([-e[2], 0, e[0]]) * 5.7 + [0, y + 0.95, 0]), id="chimes", name="The Song of the Wind", group="chimes")
    q = d * 5.6 + np.array([d[2], 0, -d[0]]) * 2.0
    v.marker("chime", (q[0], y + 2.2, q[2]), note=5)
    v.marker("checkpoint", tuple(d * 5.4 + [0, y, 0]), float(np.arctan2(e[0], e[2])))
    v.prop("Nature/Fern", (q[0] * 0.95, y - 0.05, q[2] * 0.95 + 0.6), collide=False)


def plaza(v):
    rng = v.rng
    v.mango_ring((0, 0.9, 0), 10.5, 14, 0.25)
    v.marker("checkpoint", (-3.6, 0, -11.6), np.pi)
    huts = ((2.15, 2.9), (-2.35, 2.7), (0.72, 2.8), (-0.85, 2.9))      # directions in the game, between the bridges
    for a, s in huts:
        d = np.array([np.sin(a), 0, np.cos(a)]) * 11.4
        v.meshes("hut", m.hut(rng, s, 2.8, 1.7, heading(-d[0], -d[2]), (0.7, -0.7)), tuple(d))
        v.prop("Canopy/Table", tuple(d * 1.04), None, 0.8)
        v.prop("Canopy/Cup", (d[0] * 1.04 + 0.3, 0.64, d[2] * 1.04))
        v.prop("Canopy/Stool", tuple(d * 0.95 + [0.9, 0, 0.3]))
    # strings of lamps
    n = 10
    for k in range(n):
        a, b = k * 2 * np.pi / n + 0.1, (k + 1) * 2 * np.pi / n + 0.1
        p, q = np.array([np.cos(a) * 14.6, np.sin(a) * 14.6, 4.2]), np.array([np.cos(b) * 14.6, np.sin(b) * 14.6, 4.2])
        line = sagging(p, q, 0.8, 13)
        v.meshes("string", [(ROPE, rope(line, 0.02, 5)), (WOOD, tube([[p[0], p[1], -0.2], [p[0], p[1], 2], [p[0], p[1], 4.3]], [0.13, 0.10, 0.07], 9, (1, 0.6)))])
        for i in (2, 4, 6, 8, 10):
            c = line[i]
            v.prop("Canopy/Lamp" + ("Warm", "Pink", "Warm", "Teal")[(k + i // 2) % 4], (c[0], c[2], -c[1]), None, 0.8, collide=False, shadow=False)
    # one chime hangs below the floor, where only a twig leads
    v.marker("chime", (13.6, -1.6, 9.8), note=1)
    ledge = [beam(up(11.2, -0.25, 11.6), up(13.9, -2.7, 9.6), 0.5, 0.12, rng, 0.03), block((1.6, 0.12, 1.6), (13.6, -2.8, 9.8))]
    v.meshes("low ledge", [(WOOD, join(ledge))])
    v.marker("chime", (-1.0, 0.9, 13.6), note=3)
    for k in range(14):
        a = k * 2 * np.pi / 14 + 0.2
        if min(apart(a, b) for b, _ in huts) > 0.33:
            v.prop("Nature/" + ("Fern", "BushRed", "Taro", "FlowersYellow")[k % 4], (np.sin(a) * 13.4, -0.04, np.cos(a) * 13.4), None, 0.75, collide=False)
    v.litter((0, 0, 0), 13.6, 46, lambda a, b: np.hypot(a, b) > 7.6 and min(np.hypot(a - np.sin(h) * 11.4, b - np.cos(h) * 11.4) for h, _ in huts) > 3.2 and not (abs(a) < 4.5 and b < -4))


def main():
    resources = Path(sys.argv[1])
    m.write_models(resources)
    v = Level()
    trunk(v)
    boughs(v)
    far_trees(v)
    gaps = town(v)
    print(f"town {time.time() - START:.0f} s")
    start(v, gaps)
    plaza(v)
    nest(v)
    library(v, gaps)
    arena(v, gaps)
    owl(v, gaps)
    bees(v, gaps)
    dew_garden(v, gaps)
    market(v)
    crown(v)
    kinds = {}
    for n in v.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    v.write(resources / "Levels" / "CanopyCity" / "CanopyCity.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
