"""Builds the Sunken Temple: a temple at the bottom of a cenote, with halls in the rock around it and a river below.

Usage: python sunken_temple.py <resources directory of the platformer>
Everything here is written in the axes of the game (X east, Y up, north is +Z, metres). Only the volume and the mesh
library use Blender's; place() turns one into the other. The courtyard of the temple is at the origin.

Gameplay nodes carry glTF extras, see the classes in org.jmonkeyengine.games.jaime.worlds.temple.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import TANGENT_MATERIALS, Gltf, Part, grid_faces, icosphere, join, smooth_normals, unit  # noqa: E402
from volume import Volume, polyline_distance, smooth_min, smoothstep, waves  # noqa: E402

START = time.time()
GROUND, STONE, CARVED, TILE, FLOOR = "Temple/Ground", "Temple/Stone", "Temple/Carved", "Temple/Tile", "Temple/Floor"
TUNNEL, GOLD, FALL = "Temple/Tunnel", "Temple/GoldLeaf", "Nature/Waterfall"
TANGENT_MATERIALS.add(TUNNEL)

TERRACE, GALLERY, TIER, TOP = 0.4, 13.0, 19.5, 26.0            # the heights to walk on
RIM = 32.0                                                     # where the jungle grows
RAVINE = [(66, 6), (62, 11), (52, 15.5), (41, 18.5), (31, 20.5), (22, 24.5), (12, 24.5)]
RING, TUBE, RIVER_Y, RIVER_DEPTH = 40.0, 4.5, -14.0, 1.6
RIVER_START, RIVER_SWEEP, RIVER_TURNS = np.radians(-144), np.radians(332), 2.0
LANDING, LOW_LANDING = -16.6, -18.35                           # the floors of the cave where the river begins and ends
WELL = (-15.0, -28.5, 3.1)
ISLET = (4.5, 38.0, -4.0)

_edge, _roll, _peak, _fine = waves(21), waves(22), waves(23), waves(24)


def place(x, y, z):
    """From the axes of the game to Blender's."""
    return np.array([x, -z, y], float)


def room(x, y, z, x0, x1, y0, y1, z0, z1):
    """Distance to a box."""
    return np.maximum(np.maximum(np.maximum(x0 - x, x - x1), np.maximum(z0 - z, z - z1)), np.maximum(y0 - y, y - y1))


def flat_room(x, z, x0, x1, z0, z1):
    dx, dz = np.maximum(x0 - x, x - x1), np.maximum(z0 - z, z - z1)
    return np.hypot(np.maximum(dx, 0), np.maximum(dz, 0)) + np.minimum(np.maximum(dx, dz), 0)


def height(x, z):
    """The ground without halls."""
    out = flat_room(x, z, -27, 27, -31, 27) + 0.9 * _edge(x / 6, z / 6) + 0.5 * _edge(x / 2.5, z / 2.5)
    floor = np.where(z > -14, GALLERY - 0.12, TERRACE - 0.12)
    wall = np.interp(out, [0, 1.6, 4.0, 5.0, 8.5, 9.5, 13], [0, 10, 15, 22, 27, 31, 32])
    h = np.where(out > 0, np.maximum(floor, wall), floor)
    h = h + smoothstep(9, 14, out) * (1.2 * _roll(x / 9, z / 9) + 5 * np.maximum(_peak(x / 24, z / 24), -0.1))
    # The way of the archers in the east, in three steps under the open sky
    yard = flat_room(x, z, 27, 70.5, -9.5, 5.5)
    steps = np.interp(x, [44.9, 45.1, 62.9, 63.1], [GALLERY, TIER, TIER, TOP]) - 0.12
    h = np.where(yard < 3, np.minimum(h, steps + np.maximum(yard, 0) * 9 + 1.5 * (yard > 0) * _edge(x / 4, z / 4)), h)
    # The ravine
    d, _ = polyline_distance(x, z, RAVINE)
    d = d + 0.5 * _edge(x / 3, z / 3)
    cut = GALLERY - 0.12 + 7 * np.maximum(d - 4.2, 0)
    h = np.where((yard > 0.3) & (z > 0), np.minimum(h, cut), h)
    # Solid corners between the galleries and the ravine
    for side in (-1, 1):
        corner = flat_room(side * x, z, 21, 40, 14.4, 20.0)
        h = np.where((corner < 0) & (d > 4.2), np.maximum(h, 17 - 2.2 * corner + 1.5 * _edge(x / 3, z / 3)), h)
        corner = flat_room(side * x, z, 21, 40, -22, -14.4)
        h = np.where((corner < 0) & (z > -16.5), np.maximum(h, 17 - 2.2 * corner), h)
    return h


def around(x, z):
    """Share of the way along the river."""
    a = np.arctan2(x, z) - RIVER_START
    return np.mod(a + 0.25, 2 * np.pi) - 0.25, RIVER_SWEEP


def sculpt():
    v = Volume((-72, -52, -21.5), (80, 54, 41), 0.6)
    x, minus_z, y = v.grids()
    z = -minus_z
    h = height(*np.broadcast_arrays(x[:, :, 0], z[:, :, 0]))
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    cliff = smoothstep(1.0, 2.4, slope)
    for axis in (0, 1):
        cliff = np.maximum(cliff, np.maximum(np.roll(cliff, 1, axis), np.roll(cliff, -1, axis)))
    big, small = v.noise(5, 10.0), v.noise(6, 3.6)
    layers = np.abs(((y + 0.7 * big) / 2.3) % 1 - 0.5)         # limestone lies in beds
    carve = 0.8 * big + 0.35 * small + 1.1 * (layers - 0.25)
    d = (y - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + carve * cliff[..., None] * 0.75
    walk = np.where(flat_room(x[:, :, 0], z[:, :, 0], -27, 27, -31, 27) < 0.5, 1, 0)[..., None]
    d = np.where(walk == 1, np.minimum(np.maximum(d, y - h[..., None] - 0.02), d + 9), d)

    def cut(distance):
        nonlocal d
        d = np.maximum(d, -distance)

    cut(room(x, y, z, -14.4, 14.4, -2.5, 60, -14.4, 14.4))     # the courtyard
    cut(room(x, y, z, 21, 68.5, -6.1, 9.5, -29.5, -14.5))      # the nave
    cut(room(x, y, z, -58.5, -21, -1.9, 8.9, -29.5, -14.5))    # the hall of the key
    cut(room(x, y, z, -61, -27, 10.5, 21.5, -10.5, 8.5))       # the hall of the fish
    cut(room(x, y, z, 29.6, 38.4, 10.8, 40, -9.6, 5.6))        # the ponds of the archers
    cut(room(x, y, z, 47.6, 56.4, 17.3, 46, -9.6, 5.6))
    # The cave where the river begins and ends
    rough = 0.9 * big + 0.5 * small
    slope_floor = np.interp(x, [-17, -13], [LANDING, LOW_LANDING])
    cave = np.maximum(room(x, y, z, -26.5, -3.5, -30, -8.5, -46, -25) + 0.8 + rough * smoothstep(-15.5, -13, y), slope_floor - y)
    cut(cave)
    cut(np.maximum(np.hypot(x - WELL[0], z - WELL[1]) - WELL[2] - 0.3, np.maximum(-12 - y, y - 6)))
    a, sweep = around(x, z)
    reach = np.hypot(np.hypot(x, z) - RING, y - RIVER_Y)
    along = np.maximum(-a - 0.004, a - sweep) * RING
    cut(np.maximum(reach - TUBE - 0.35, along))
    v.d = gaussian_filter(d.astype(np.float32), 0.45)
    return v


def paint(v, pos, normal):
    """Vertex weights for the ground: grass, pale gravel, dirt and baked occlusion."""
    x, z, y = pos[:, 0], -pos[:, 1], pos[:, 2]
    ao = v.occlusion(pos, normal, rays=16, reach=14.0)
    n1, n2 = _fine(x / 2.4, z / 2.4), _roll(x / 6, z / 6)
    flat = smoothstep(0.62, 0.85, normal[:, 2])
    outside = smoothstep(0.2, 0.5, ao) * (y > 0)
    grass = np.clip(outside * (0.40 + 0.6 * n2 + (y > 24)), 0, 1)
    dirt = np.clip(smoothstep(0.1, 0.7, n1 + 0.3 * n2), 0, 1) * (1 - 0.7 * (y > 24))
    grass = grass * (1 - 0.8 * dirt)
    sand = np.clip(1 - grass - dirt, 0, 1) * 0.8
    return np.stack([grass * flat, sand * flat, dirt * flat, ao], 1)


def blocks(x0, x1, y0, y1, z0, z1, cell=1.2, bevel=0.0):
    """A box between two corners, with faces cut into cells, so that baked light has places to live."""
    low, high = np.array([x0, y0, z0], float), np.array([x1, y1, z1], float)
    pos, tri, normal = [], [], []
    count = 0
    for axis in range(3):
        u, v = [i for i in range(3) if i != axis]
        nu, nv = (max(1, int(np.ceil((high[i] - low[i]) / cell))) for i in (u, v))
        a, b = np.meshgrid(np.linspace(low[u], high[u], nu + 1), np.linspace(low[v], high[v], nv + 1), indexing="ij")
        for far in (0, 1):
            p = np.empty((a.size, 3))
            p[:, u], p[:, v], p[:, axis] = a.ravel(), b.ravel(), high[axis] if far else low[axis]
            n = np.zeros(3)
            n[axis] = 1 if far else -1
            i, j = np.meshgrid(np.arange(nu), np.arange(nv), indexing="ij")
            k = (i * (nv + 1) + j).ravel()
            t = np.concatenate([np.stack([k, k + nv + 1, k + nv + 2], 1), np.stack([k, k + nv + 2, k + 1], 1)])
            face = np.cross(p[t[0, 1]] - p[t[0, 0]], p[t[0, 2]] - p[t[0, 0]])
            if face @ n < 0:
                t = t[:, ::-1]
            pos.append(np.column_stack([p[:, 0], -p[:, 2], p[:, 1]]))
            normal.append(np.tile([n[0], -n[2], n[1]], (len(p), 1)))
            tri.append(t + count)
            count += len(p)
    # (x, y, z) to (x, -z, y) is a rotation, so the triangles keep their sides
    return Part(np.concatenate(pos), np.concatenate(tri), None, np.concatenate(normal))


def pillar(x, z, y0, y1, radius, sides=8, turn=np.pi / 8, foot=0.35):
    """An eight-sided column with a foot and a capital."""
    rings = [(y0, radius + foot), (y0 + 0.5, radius + foot), (y0 + 0.62, radius), (y1 - 0.9, radius * 0.94), (y1 - 0.7, radius + foot * 0.6),
             (y1 - 0.35, radius + foot), (y1, radius + foot)]
    if y1 - y0 > 3:
        rings[3:3] = [(h, radius) for h in np.arange(y0 + 1.6, y1 - 1.5, 1.2)]
    a = turn + np.arange(sides + 1) * 2 * np.pi / sides
    pos, tri, count = [], [], 0
    for (h0, r0), (h1, r1) in zip(rings[:-1], rings[1:]):
        for i in range(sides):
            q = [(x + r * np.sin(b), h, z + r * np.cos(b)) for h, r, b in ((h0, r0, a[i]), (h0, r0, a[i + 1]), (h1, r1, a[i + 1]), (h1, r1, a[i]))]
            pos += [place(*p) for p in q]
            tri += [(count, count + 1, count + 2), (count, count + 2, count + 3)]
            count += 4
    for h, r, up in ((y0, rings[0][1], False), (y1, rings[-1][1], True)):
        c = count
        pos += [place(x, h, z)] + [place(x + r * np.sin(b), h, z + r * np.cos(b)) for b in a[:-1]]
        tri += [(c, c + 1 + i, c + 1 + (i + 1) % sides)[::1 if up else -1] for i in range(sides)]
        count += sides + 1
    pos, tri = np.array(pos), np.array(tri)
    # outward faces
    face = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])
    middle = pos[tri].mean(1) - place(x, (y0 + y1) / 2, z)
    side = np.abs(unit(face)[:, 2]) < 0.99
    wrong = side & ((face[:, :2] * middle[:, :2]).sum(1) < 0) | ~side & (face[:, 2] * middle[:, 2] < 0)
    tri[wrong] = tri[wrong][:, ::-1]
    return Part(pos, tri)


class Level:
    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()
        self.parts = {}                                        # what never moves, by area and material
        self.solids = []

    def marker(self, kind, x, y, z, /, turn=None, name=None, **extras):
        self.g.node(name or kind, pos=place(x, y, z), rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, x, y, z, turn=0.0, scale=1.0, **extras):
        self.g.node(asset.split("/")[-1], pos=place(x, y, z), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def add(self, area, material, part):
        self.parts.setdefault((area, material), []).append(part)
        return part

    def box(self, area, material, x0, x1, y0, y1, z0, z1, cell=1.2):
        self.solids.append((x0, x1, y0, y1, z0, z1))
        return self.add(area, material, blocks(x0, x1, y0, y1, z0, z1, cell))

    def pillar(self, area, material, x, z, y0, y1, radius, **more):
        self.solids.append((x - radius * 0.9, x + radius * 0.9, y0, y1, z - radius * 0.9, z + radius * 0.9))
        return self.add(area, material, pillar(x, z, y0, y1, radius, **more))

    def moving(self, name, parts, at, **extras):
        """A node that can move. Its parts are in the place where they belong."""
        self.g.node(name, self.g.mesh(name, [(m, p.moved(-place(*at))) for m, p in parts]), pos=place(*at), extras=extras)

    def hall(self, area, material, x0, x1, y0, y1, z0, z1, doors=(), thick=0.6, floor=None, top=True):
        """Four walls and a ceiling around a hall. A door is (side, from, to, bottom, top) with the side as "west"."""
        t = thick
        sides = {"west": (x0 - t, x0, z0 - t, z1 + t), "east": (x1, x1 + t, z0 - t, z1 + t),
                 "south": (x0, x1, z0 - t, z0), "north": (x0, x1, z1, z1 + t)}
        for side, (a0, a1, b0, b1) in sides.items():
            along_z = side in ("west", "east")
            u0, u1 = (b0, b1) if along_z else (a0, a1)
            holes = sorted(d[1:] for d in doors if d[0] == side)

            def piece(p0, p1, q0, q1):
                if p1 - p0 > 0.01 and q1 - q0 > 0.01:
                    if along_z:
                        self.box(area, material, a0, a1, q0, q1, p0, p1)
                    else:
                        self.box(area, material, p0, p1, q0, q1, b0, b1)
            at = u0
            for d0, d1, low, high in holes:
                piece(at, d0, y0, y1)
                piece(d0, d1, y0, low)
                piece(d0, d1, high, y1)
                at = d1
            piece(at, u1, y0, y1)
        if top:
            self.box(area, material, x0 - t, x1 + t, y1, y1 + t, z0 - t, z1 + t)
        if floor:
            self.box(area, floor, x0, x1, y0 - t, y0, z0, z1)

    def stairs(self, area, material, x, z, y0, y1, way, width, run=0.34, rise=0.2):
        """Steps that begin at a place and climb in a direction: "+x", "-x", "+z" or "-z"."""
        count = int(round((y1 - y0) / rise))
        sign = 1 if way[0] == "+" else -1
        for i in range(count):
            a, b = sorted((i * run * sign, count * run * sign))
            top = y0 + (y1 - y0) * (i + 1) / count
            low = max(y0, top - (y1 - y0) / count)
            if way[1] == "x":
                self.box(area, material, x + a, x + b, low, top, z - width / 2, z + width / 2)
            else:
                self.box(area, material, x - width / 2, x + width / 2, low, top, z + a, z + b)

    def pool(self, name, x0, x1, y0, y1, z0, z1, depth, side="down", **extras):
        self.marker("pool", (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2, name=f"pool {name}", x=x1 - x0, y=y1 - y0, z=z1 - z0, depth=depth,
                    side=side, pool=name, **extras)

    def gong(self, pool, to, x, y, z, turn=0.0, **extras):
        self.marker("gong", x, y, z, turn=turn, pool=pool, to=to, **extras)

    def lantern(self, id, title, x, y, z, **extras):
        self.g.node(f"lantern {id}", pos=place(x, y + 1.3, z), extras={"kind": "lantern", "id": id, "name": title, **extras})

    def light(self, x, y, z, radius, r, g, b):
        self.marker("light", x, y, z, radius=float(radius), r=float(r), g=float(g), b=float(b))

    def mangoes(self, points, lift=0.9):
        for x, y, z in points:
            self.marker("mango", x, y + lift, z)

    def line(self, a, b, count, lift=0.9):
        self.mangoes([np.array(a, float) + (np.array(b, float) - a) * t for t in np.linspace(0, 1, count)], lift)

    def circle(self, x, y, z, radius, count, lift=0.9, turn=0.0):
        self.mangoes([(x + radius * np.sin(a), y, z + radius * np.cos(a)) for a in turn + np.arange(count) * 2 * np.pi / count], lift)


def terrace(level):
    level.marker("spawn", 0, TERRACE + 0.05, -28, turn=0.0)
    level.marker("travel", -5.5, TERRACE, -26, turn=1.57, world="LanternHarbor")
    level.marker("checkpoint", 5, TERRACE, -17.5)
    x, z, r = WELL
    level.box("terrace", FLOOR, x + r, 21, -0.4, TERRACE, -31.5, -14)
    level.box("terrace", FLOOR, -21, x - r, -0.4, TERRACE, -31.5, -14)
    level.box("terrace", FLOOR, x - r, x + r, -0.4, TERRACE, z + r, -14)
    for a in np.arange(12) * np.pi / 6:                        # the curb, open towards the path
        if abs(np.sin(a / 2 - np.pi / 8)) > 0.3:
            level.pillar("terrace", CARVED, x + (r + 0.25) * np.sin(a), z + (r + 0.25) * np.cos(a), -1.0, TERRACE + 0.9, 0.5, foot=0.08)
    level.line((-3, TERRACE, -24), (3, TERRACE, -24), 4)
    level.line((12, TERRACE, -22), (19, TERRACE, -22), 4)
    level.line((-9, TERRACE, -21), (-18, TERRACE, -21), 4)
    level.marker("killzone", 0, -24, 0, height=-24.0)
    level.lantern("mangoes", "A Hundred Wet Mangoes", 0, TERRACE, -19, group="mangoes")
    level.lantern("chimes", "Song of the Drops", -4, TERRACE, -19, group="chimes")


def facade(level, side, s):
    """A wall in one plane, because water has to lie against it: carved strips and a frieze between plain stone."""
    cuts = [-s - 0.7, -13.5, -10.5, -4.5, -1.5, 1.5, 4.5, 10.5, 13.5, s + 0.7 if side == "north" else s]
    for a, b in zip(cuts[:-1], cuts[1:]):
        strip = b - a == 3 and abs(a + b) > 4
        for low, high, material in ((-2.6, 0.0, STONE), (0.0, 6.0, CARVED if strip else STONE), (6.0, 9.0, CARVED),
                                    (9.0, 12.0, CARVED if strip else STONE), (12.0, GALLERY - 0.02, TILE)):
            if side == "north":
                level.box("court", material, a, b, low, high, s, s + 0.7)
            else:
                x = (s, s + 0.7) if side == "east" else (-s - 0.7, -s)
                level.box("court", material, *x, low, high, a, b)


def colonnade(level):
    """What is left of the roofs over the galleries."""
    y = GALLERY
    for side in (-1, 1):
        x = side * 26.4
        for z in (-12.5, -7.2 if side < 0 else -10.5, 3.6 if side < 0 else 6.6, 12.5):
            level.pillar("galleries", CARVED, x, z, y, y + 5, 0.55)
        if side < 0:
            level.box("galleries", CARVED, x - 0.7, x + 0.7, y + 5, y + 5.9, -13.6, -6.2)
            level.box("galleries", CARVED, x - 0.7, x + 0.7, y + 5, y + 5.9, 2.6, 13.6)
        else:
            level.box("galleries", CARVED, x - 0.7, x + 0.7, y + 5, y + 5.9, 5.6, 13.6)
    for x in (-13, 13):
        level.pillar("galleries", CARVED, x, 26.2, y, y + 5, 0.6)
    # A frame of tiles on the floor along the edge
    for x0, x1, z0, z1 in ((-14, 14, 14, 14.8), (14, 14.8, -14, 14), (-14.8, -14, -14, 14)):
        level.box("galleries", TILE, x0, x1, y - 0.1, y + 0.02, z0, z1)
    # Gates in front of the halls
    for x, z, y0, along in ((21.6, -22, TERRACE, 1), (-21.6, -22, TERRACE, 1), (-27.6, -1, GALLERY, 1)):
        for e in (-3.3, 3.3):
            level.box("gates", CARVED, x - 0.8, x + 0.8, y0, y0 + 6, z + e - 0.75, z + e + 0.75)
        level.box("gates", CARVED, x - 1, x + 1, y0 + 6, y0 + 7.5, z - 4.5, z + 4.5)
        level.box("gates", STONE, x - 0.8, x + 0.8, y0 + 7.5, y0 + 8.3, z - 2.6, z + 2.6)
    # Crowns on the towers
    for x0, x1, top, z0, z1 in ((14, 21, 16.0, -21, -14), (-21, -14, TOP + 2, 14, 21)):
        for x in (x0, x1 - 1):
            level.box("towers", CARVED, x, x + 1, top, top + 1.2, z0, z0 + 1)
            level.box("towers", CARVED, x, x + 1, top, top + 1.2, z1 - 1, z1)


def guardian(level):
    """The stone monkey that looks down on the courtyard, with water running from its paws."""
    v = Volume((-11, -6, -0.6), (11, 7.5, 20), 0.27)
    x, y, z = v.grids()
    out = y                                                    # from the cliff towards the courtyard
    ax = np.abs(x)

    def ball(cx, cy, cz, rx, ry, rz):
        k = np.sqrt(((ax - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / rz) ** 2)
        return (k - 1) * min(rx, ry, rz)
    d = ball(0, -1.0, 9.0, 6.0, 4.6, 6.4)                      # head
    d = smooth_min(d, ball(0, 2.6, 6.0, 3.6, 2.6, 2.7), 0.9)   # muzzle
    d = np.minimum(d, smooth_min(ball(6.6, -1.6, 9.6, 2.3, 1.2, 2.7), d + 0.2, 0.3))
    d = np.maximum(d, -ball(6.8, -0.4, 9.6, 1.3, 0.9, 1.7))
    d = smooth_min(d, ball(1.7, 2.6, 11.3, 2.0, 1.0, 0.75), 0.5)  # brows
    d = np.maximum(d, -ball(1.75, 3.6, 9.4, 1.15, 0.8, 1.0))   # eyes
    d = np.maximum(d, -ball(0.6, 5.1, 7.0, 0.3, 0.6, 0.35))    # nose
    smile = np.maximum(np.abs(np.hypot(x, z - 8.4) - 3.7) - 0.16, z - 5.7)
    d = np.maximum(d, -np.maximum(smile, 3.0 - out))
    # The headdress: a band and tall feathers of stone
    band = np.maximum(np.maximum(ax - 6.2, np.abs(z - 13.6) - 0.9), out - 2.6 + 0.04 * ax ** 2)
    d = np.minimum(d, band)
    for k in range(4):
        tall = 4.8 - 0.9 * k
        feather = np.maximum(np.maximum(np.abs(ax - 1.62 * k) - 0.62, np.maximum(z - 14 - tall, 14 - z)), np.abs(out - 0.9 + 0.12 * k) - 0.75)
        d = np.minimum(d, feather)
    # Shoulders and paws on the gallery
    d = smooth_min(d, ball(6.2, -1.2, 2.6, 3.4, 3.2, 3.2), 0.8)
    d = smooth_min(d, ball(6.4, 3.4, 1.2, 1.9, 3.2, 1.5), 0.6)
    for k in range(3):
        d = np.maximum(d, -(np.hypot(ax - 5.45 - 0.95 * k, z - 2.3) - 0.10 + 5 * (out < 4.6)))
    v.d = np.broadcast_to(d + 0.05 * v.noise(4, 2.5), v.shape).astype(np.float32)
    v.d = gaussian_filter(v.d, 0.5)
    pos, tri = v.mesh()
    normal = unit(0.5 * smooth_normals(pos, tri) + 0.5 * v.gradient(pos))
    ao = v.occlusion(pos, normal, rays=20, reach=6.0)
    moss = smoothstep(0.55, 0.85, normal[:, 2]) * smoothstep(0.0, 0.6, _fine(pos[:, 0] / 1.6, pos[:, 1] / 1.6)) * 0.9
    part = Part(pos + place(0, GALLERY - 0.1, 28.2), tri, None, normal, np.column_stack([np.clip(ao * 1.1, 0.1, 1), moss, 0 * ao + 0.5, 0 * ao + 1]))
    eyes = []
    for side in (-1, 1):
        e = icosphere(3, 1.0)
        e.normal = unit(e.pos)
        e.pos = e.pos * [0.82, 0.35, 0.72] + place(side * 1.75, GALLERY + 9.3, 28.2 - 3.0)
        eyes.append(e)
    level.g.node("guardian", level.g.mesh("guardian", [("Temple/Statue", part), (GOLD, join(eyes))]))


def fall(level, x, z, top, bottom, width, up=False):
    """A ribbon of water from a cliff. One of them runs upwards."""
    t = np.linspace(0, 1, 26)
    y = top - (top - bottom) * t ** 1.5
    out = z - 1.9 * t ** 0.5
    s = np.linspace(-1, 1, 7)
    pos = np.array([place(x + e * width / 2 * (0.8 + 0.3 * k), b, c - 0.35 * (1 - e * e)) for k, b, c in zip(t, y, out) for e in s])
    along = np.concatenate([[0], np.cumsum(np.hypot(np.diff(y), np.diff(out)))])
    uv = np.array([(e * 0.5 + 0.5, (-a if up else a)) for a in along for e in s])
    tri = grid_faces(26, 7)
    part = Part(pos, tri, uv)
    if part.normal[:, 1].mean() > 0:
        part = Part(pos, tri[:, ::-1], uv)
    white = np.repeat(0.5 + 0.5 * (t[::-1] if up else t), 7)
    part.color = np.column_stack([white, 0 * white + 1, 0 * white + 0.5, 0 * white + 1])
    level.g.node("fall", level.g.mesh("fall", [(FALL, part)]), extras={"collide": False, "shadow": False})
    level.marker("spray", x, bottom, z - 1.9, width=float(width), up=1 if up else 0)


def plants(level, rng):
    """The jungle on the rim, vines on the cliffs, and what grows in the cracks of the temple."""
    v = level.v
    placed = []

    def free(x, z, gap):
        if any((x - a) ** 2 + (z - b) ** 2 < gap * max(gap, c) for a, b, c in placed):
            return False
        placed.append((x, z, gap))
        return True
    kinds = [("GiantTree", 9, 14, 1.0), ("PalmTall", 4, 26, 1.0), ("PalmMedium", 3.5, 26, 1.0), ("MangoTree", 6, 12, 1.0),
             ("BushGreen", 2.2, 60, 1.2), ("BushRed", 2.2, 26, 1.2), ("Fern", 1.5, 70, 1.4), ("Taro", 1.6, 44, 1.3), ("RockLarge", 5, 8, 1.0)]
    for kind, gap, count, scale in kinds:
        tries = 0
        while count and tries < 4000:
            tries += 1
            x, z = rng.uniform(-68, 76), rng.uniform(-49, 49)
            y = v.ground(x, -z)
            if y is None or y < RIM - 2.5 or v.gradient(place(x, y, z)[None])[0][2] < 0.8:
                continue
            if kind in ("GiantTree", "MangoTree") and (flat_room(x, z, -27, 27, -31, 27) < 11 or flat_room(x, z, 27, 72, -10, 24) < 5):
                continue
            if free(x, z, gap):
                level.prop(f"Nature/{kind}", x, y - 0.12, z, rng.uniform(0, 6.28), scale * rng.uniform(0.8, 1.2))
                count -= 1
    # Vines hang from the edge of the cenote and of the canyon
    hung = 0
    for tries in range(6000):
        if hung >= 90:
            break
        x, z = rng.uniform(-42, 72), rng.uniform(-46, 46)
        y = v.ground(x, -z)
        if y is None or y < 22:
            continue
        a = rng.uniform(0, 2 * np.pi)
        ox, oz = x + 0.9 * np.sin(a), z + 0.9 * np.cos(a)
        low = v.ground(ox, -oz)
        if low is None or y - low < 7 or v.sample(place(ox, y - 3, oz)[None])[0] < 0.1:
            continue
        if any((ox - p) ** 2 + (oz - q) ** 2 < 1.6 for p, q in getattr(level, "vines", [])):
            continue
        level.vines = getattr(level, "vines", []) + [(ox, oz)]
        level.prop(f"Temple/HangingVine{rng.integers(1, 4)}", (x + ox) / 2, y + 0.1, (z + oz) / 2, rng.uniform(0, 6.28), rng.uniform(0.8, 1.35))
        hung += 1
    small = [(-19.8, TERRACE, -30), (19.8, TERRACE, -30), (12, TERRACE, -30.4), (-7, TERRACE, -30.6), (19.8, TERRACE, -26.5), (-20, TERRACE, -26.6),
             (12.4, TERRACE, -15), (-12.6, TERRACE, -15), (-12.6, GALLERY, 27), (11, GALLERY, 27.2), (24.8, GALLERY, 12.8), (-24.8, GALLERY, 9),
             (15.6, GALLERY, -12.8), (-15.6, GALLERY, 12.8), (26.6, GALLERY, -11.6), (-26.4, GALLERY, 11),
             (44, GALLERY, 4), (39, GALLERY, -8), (57, TIER, 4), (62, TIER, -8), (69, TOP, 4), (27, GALLERY, 22), (48, GALLERY, 13)]
    for i, (x, y, z) in enumerate(small):
        for k in range(3):
            kind = ("Fern", "Taro", "BushGreen", "FlowersWhite", "Fern", "BushRed", "FlowersYellow")[(i * 3 + k) % 7]
            level.prop(f"Nature/{kind}", x + rng.uniform(-0.8, 0.8), y - 0.05, z + rng.uniform(-0.8, 0.8), rng.uniform(0, 6.28), rng.uniform(0.6, 1.0))
    for x, y, z in ((3.0, 38, -6.8), (7.4, 38, -5.4)):
        level.prop("Nature/PalmYoung", x, y - 0.1, z, 1.0, 0.7)
        level.prop("Nature/FlowersYellow", x + 1.2, y - 0.05, z + 0.4, 2.0, 1.0)


def courtyard(level):
    s = 14.0
    # The three facades, which are the beds of the standing water
    for side in ("north", "east", "west"):
        facade(level, side, s)
    level.box("court", STONE, -s, s, -2.6, -0.4, -s - 0.7, -s)
    level.box("court", TILE, -s, s, -2.6, -2.0, -s, s)
    # Stairs into the basin and the island of the gong
    level.stairs("court", FLOOR, 8, -9.6, -2.0, TERRACE, "-z", 5, run=0.37)
    level.stairs("court", FLOOR, -8, -9.6, -2.0, TERRACE, "-z", 5, run=0.37)
    for i in range(12):                                        # round steps up to the gong
        r, top = 5.6 - 0.28 * i, -1.8 + 0.2 * i
        level.add("court", FLOOR, pillar(0, 0, top - 0.2, top, r, sides=16, turn=np.pi / 16, foot=0.0))
    level.solids.append((-3, 3, -2, TERRACE, -3, 3))
    level.gong("court", "north,east,west,down", 0, TERRACE + 1.05, 0)
    level.pool("court", -s, s, -2, GALLERY, -s, s, 2.0, sky=1.0, tint="0.07 0.50 0.50")
    level.circle(0, -2, 0, 9, 10)
    level.marker("chime", 11.8, -0.8, 11.8, note=1)
    # The galleries on top, and the towers between them
    level.box("galleries", FLOOR, -s, s, GALLERY - 0.4, GALLERY, s, 28)
    level.box("galleries", FLOOR, s, 28, GALLERY - 0.4, GALLERY, -s, s)
    level.box("galleries", FLOOR, -28, -s, GALLERY - 0.4, GALLERY, -s, s)
    for x in (-1, 1):
        a, b = sorted((x * 14.0, x * 21.0))
        level.box("towers", STONE, a, b, GALLERY - 0.5, TOP if x > 0 else TOP + 2, 14, 21)
        level.box("towers", STONE, a, b, -0.5, 16.0, -21, -14)
    level.box("towers", FLOOR, 21, 23, TOP - 0.6, TOP, 14, 21)
    level.lantern("wall", "Water Stands Up", 0, GALLERY, 24)
    level.marker("checkpoint", 5, GALLERY, 17)
    level.marker("checkpoint", 18, GALLERY, -5)
    level.marker("checkpoint", -18, GALLERY, -7)
    level.line((-9, GALLERY, 16), (-9, GALLERY, 25), 4)
    level.line((9, GALLERY, 16), (9, GALLERY, 25), 4)
    level.line((17, GALLERY, 11), (24, GALLERY, 11), 3)
    level.line((-17, GALLERY, 11), (-24, GALLERY, 11), 3)
    level.marker("chime", -17.5, 16.0 + 1.2, -17.5, note=2)
    level.marker("friend", -9.5, GALLERY, 21, turn=np.pi, who="Lulu", teaches="NOSE_BALLOON",
                 says="Oh! You swam up a wall. I only ever float in my bath!|See those drops up there? They forgot how to fall. I made friends with them."
                      "|Take a deep breath with my mask, hold it, and up you go. From drop to drop, all the way to the sky!")


def nave(level):
    """Under the Upper Sea: the water of the trench has to hang from the ceiling to be a way across."""
    z0, z1 = -29.0, -15.0
    level.hall("nave", STONE, 22, 68, -5.6, 9, z0, z1, doors=[("west", -24.5, -19.5, 0.4, 5.6)])
    level.box("nave", TILE, 30, 58, -6.2, -5.6, z0, z1)
    level.box("nave", FLOOR, 20.5, 30, -5.6, TERRACE, z0, z1)
    level.box("nave", FLOOR, 58, 68, -5.6, TERRACE, z0, z1)
    level.stairs("nave", FLOOR, 28.2, -15.4, TERRACE, 5.2, "-z", 3.4)
    level.box("nave", FLOOR, 26.5, 29.9, TERRACE, 5.2, z0, -23.56)
    level.box("nave", STONE, 30, 33, -5.6, -3.4, -24, -15)     # steps out of the trench
    level.box("nave", STONE, 30, 32, -5.6, -1.4, -24, -19)
    level.pool("nave", 28, 60, -5.6, 9, z0, z1, 2.4, tint="0.02 0.20 0.52")
    level.gong("nave", "up,down", 27.8, 6.25, -28, turn=0.0)
    for i, (x, z) in enumerate(((37, -25.5), (37, -18.5), (44, -22), (51, -25.5), (51, -18.5))):
        level.pillar("nave", CARVED, x, z, -5.6, 9, 0.9)
    level.marker("jelly", 41, 8.0, -19)
    level.marker("jelly", 47.5, 8.0, -25)
    level.marker("jelly", 53.5, 8.0, -21)
    for x, z in ((34, -26), (36.8, -22), (40.5, -24.5), (44, -19), (47.5, -20.5), (51, -22), (55, -22)):
        level.marker("mango", x, 7.2, z)
    level.lantern("ceiling", "Under the Upper Sea", 65, TERRACE, -25)
    level.marker("checkpoint", 24.5, TERRACE, -27)
    level.circle(63, TERRACE, -19, 1.6, 5)
    level.marker("chime", 56, -4.4, -28, note=3)
    level.light(35, 1, -22, 17, 10, 42, 46)
    level.light(52, 1, -22, 17, 8, 34, 52)
    level.light(64, 5, -22, 14, 46, 30, 12)
    level.light(25, 5, -18, 9, 44, 30, 15)


def key_hall(level):
    """The key floats in a closed cell. On the ceiling a current takes it over the wall, on the far wall one takes it back."""
    z0, z1 = -29.0, -15.0
    level.hall("keys", STONE, -58, -22, -1.4, 8.4, z0, z1, doors=[("east", -24.5, -19.5, 0.4, 5.6)])
    level.box("keys", TILE, -44, -30, -2.0, -1.4, z0, z1)
    level.box("keys", FLOOR, -30, -20.5, -1.6, TERRACE, z0, z1)
    level.box("keys", FLOOR, -58, -44, -1.6, TERRACE, z0, z1)
    level.box("keys", CARVED, -44, -30, -1.6, 4.4, -23, -22)
    level.box("keys", CARVED, -30, -29.4, TERRACE, 4.4, z0, -22)
    level.box("keys", CARVED, -44.6, -44, TERRACE, 4.4, z0, -22)
    level.pool("keys", -44, -30, -1.4, 8.4, z0, z1, 1.7, flow_up="0 0 1.6", flow_west="0 0 -1.2",
               tint="0.24 0.10 0.50")
    level.gong("keys", "up,west,down", -27.4, TERRACE + 1.05, -17.5, turn=np.pi / 2)
    level.marker("key", -37, 0, -26, group="gate")
    level.box("keys", STONE, -49.5, -48.5, TERRACE, 8.4, z0, -24)
    level.box("keys", STONE, -49.5, -48.5, TERRACE, 8.4, -20, z1)
    level.box("keys", STONE, -49.6, -48.4, 5.4, 8.4, -24, -20)
    level.moving("gate", [(CARVED, blocks(-49.2, -48.8, TERRACE, 5.4, -24, -20))], (-49, TERRACE, -22), kind="gate", collide=False,
                 group="gate", y=4.7)
    level.lantern("key", "Key on the Current", -54, TERRACE, -22)
    level.marker("checkpoint", -24.5, TERRACE, -27)
    level.marker("chime", -37, 4.4 + 1.3, -22.5, note=4)
    level.line((-46.5, TERRACE, -27), (-46.5, TERRACE, -17), 5)
    level.circle(-54, TERRACE, -22, 2.6, 6)
    for z in (-26, -22.5, -19):
        for x in (-34, -40):
            level.marker("mango", x, 7.5, z)
    level.light(-37, 3, -19, 14, 50, 26, 60)
    level.light(-37, 6, -26, 12, 40, 18, 66)
    level.light(-25, 5, -22, 9, 44, 30, 15)
    level.light(-54, 5, -22, 13, 52, 34, 12)


def fish_hall(level):
    """Dinner on the Ceiling: a curious school of fish follows Jaime to a bed of weed that grows on the ceiling."""
    z0, z1 = -10.0, 8.0
    level.hall("fish", STONE, -54, -28, 11, 21, z0, z1, doors=[("east", -4, 2, 13, 18), ("west", -3, 1, 13, 17)])
    level.box("fish", TILE, -50, -33, 10.4, 11, z0, z1)
    level.box("fish", FLOOR, -33, -27.4, 10.8, GALLERY, z0, z1)
    level.box("fish", FLOOR, -54.6, -50, 10.8, GALLERY, z0, z1)
    level.box("fish", CARVED, -38.4, -37.4, 18.6, 21, z0, 3.4)
    level.box("fish", CARVED, -43.6, -42.6, 18.6, 21, -5.4, z1)
    level.pool("fish", -50, -33, 11, 21, z0, z1, 1.8, tint="0.04 0.32 0.17")
    level.gong("fish", "up", -30.6, GALLERY + 1.05, -7.5, turn=np.pi / 2, delay=3.5, back=34.0)
    level.marker("school", -36, 12, -4)
    level.marker("feeder", -47, 21, 5, side="up", group="fish")
    level.moving("gate", [(CARVED, blocks(-54.4, -54.0, 13, 17, -3, 1))], (-54.2, 13, -1), kind="gate", collide=False, group="fish", y=3.8)
    level.hall("fish", STONE, -60, -54.6, 13, 17.6, -5, 3, doors=[("east", -3, 1, 13, 17)], floor=FLOOR)
    level.lantern("school", "Dinner on the Ceiling", -57.5, GALLERY, -1)
    level.marker("jelly", -40.5, 20, -8)
    level.marker("checkpoint", -30, GALLERY, 5.5)
    for x, z in ((-35.5, 5.5), (-40.4, 5.5), (-40.4, -1), (-45, -7.5), (-47, 0)):
        level.marker("mango", x, 19.7, z)
    level.line((-52, GALLERY, -8), (-52, GALLERY, 6), 5)
    level.light(-36, 15.5, -1, 14, 10, 56, 30)
    level.light(-47, 15.5, -1, 14, 30, 58, 12)
    level.light(-57, 16, -1, 9, 34, 22, 8)
    level.light(-30, 16.5, 5, 10, 24, 18, 8)


def archers(level):
    """Two archerfish that spit whoever stands still up to the next step, and hooks along the ravine behind them."""
    z0, z1 = -9.0, 5.0
    for x0, y in ((30.0, GALLERY), (48.0, TIER)):
        level.box("archers", TILE, x0, x0 + 8, y - 2.4, y - 1.8, z0, z1)
        for z in (z0 - 0.5, z1):
            level.box("archers", STONE, x0 - 0.5, x0 + 8.5, y - 2.4, y + 0.35, z, z + 0.5)
        level.pool(f"archers {int(y)}", x0, x0 + 8, y - 1.8, y + 5, z0, z1, 1.7, sky=1.0, tint="0.07 0.50 0.50")
        level.marker("archerfish", x0 + 4, y - 0.6, -2, radius=11.0, height=7.0)
        level.line((x0 + 2, y - 1, -6), (x0 + 6, y - 1, -6), 3)
        level.circle(x0 + 11.5, y, -2, 2.4, 6)
    # When the first pond stands up, its archerfish lies on dry tiles
    level.gong("archers 13", "north", 28.6, GALLERY + 1.05, -7.6, turn=np.pi / 2, delay=1.0, back=9.0)
    level.box("archers", FLOOR, 28, 30, GALLERY - 2.4, GALLERY, z0, z1)
    level.box("archers", FLOOR, 38, 45, GALLERY - 2.4, GALLERY, z0, z1)
    level.box("archers", FLOOR, 45, 48, GALLERY - 0.5, TIER, z0, z1)
    level.box("archers", FLOOR, 56, 63, TIER - 2.4, TIER, z0, z1)
    level.box("archers", FLOOR, 63, 70, TIER - 0.5, TOP, z0, z1)
    level.marker("checkpoint", 46.5, TIER, 2.5)
    level.marker("checkpoint", 68.5, TOP, -5)
    level.marker("chime", 68, TOP + 1.2, -7.5, note=5)
    for x, y, z in ((60.5, 7, 11), (51, 7.5, 15), (41, 8, 17.5), (31.5, 9.5, 18.3)):
        level.marker("hook", x, TOP + y, z)
    level.lantern("hook", "Swing around the Sky", 16.5, TOP, 17.5)
    level.line((58, GALLERY, 13), (33, GALLERY, 20), 7)


def drops(level):
    """A chain of water drops that hang in the sky, for the Nose Balloon."""
    way = [(-5, 19.5, 11), (0, 26, 7.5), (-5, 32.5, 4), (0, 39, 0.5)]
    for x, y, z in way:
        level.marker("drop", x, y, z, radius=2.0)
        level.marker("mango", x, y, z)
        level.circle(x, y, z, 2.9, 4, lift=0.0)
    level.lantern("drops", "Friends of the Drops", *ISLET)
    level.circle(*ISLET, 2.6, 5)


def islet(rng):
    """A piece of the rim that floats above the courtyard."""
    v = Volume((-5.4, -5.4, -7.2), (5.4, 5.4, 2.4), 0.4)
    x, y, z = v.grids()
    r = np.hypot(x, y)
    n = v.noise(9, 4.0)
    v.d = np.maximum(z - 0.02 * n, r - np.interp(z, [-7, -4, -1, 0, 1], [0.0, 1.4, 3.6, 4.1, 4.1]) + 0.55 * n * smoothstep(0, -0.8, z))
    v.d = gaussian_filter(v.d.astype(np.float32), 0.4)
    return v


def river(level):
    """The turtle ride: a river in a round tunnel, whose water winds over the walls and the ceiling."""
    level.marker("river", 0, RIVER_Y, 0, ring=RING, tube=TUBE, depth=RIVER_DEPTH, start=float(RIVER_START), sweep=float(RIVER_SWEEP),
                 turns=RIVER_TURNS, speed=11.0, need=20, group="river")
    for i in range(30):
        s = 0.05 + 0.915 * i / 29
        level.marker("pearl", 0, RIVER_Y, 0, share=s, side=0.62 * np.sin(i * 0.9))
    x, z, _ = WELL
    level.marker("spout", x - 1.8, LANDING - 0.3, z, height=TERRACE + 0.9 - LANDING + 0.3, radius=1.15)
    level.lantern("river", "All the Way Round", -18, LANDING, -41, group="river")
    level.marker("checkpoint", -12.5 - 5, LANDING, -30.5)
    level.light(-15, -11, -37, 14, 14, 54, 52)
    level.light(-22, -13, -33, 9, 12, 40, 58)
    tunnel(level)


def tunnel(level):
    """Tiles around the river, in sections, so that each has its own light."""
    n, m = 240, 40
    s = np.linspace(-0.002, 1.0, n + 1)
    a = RIVER_START + RIVER_SWEEP * s
    b = np.linspace(0, 2 * np.pi, m + 1)
    A, B = np.meshgrid(a, b, indexing="ij")
    r = TUBE + 0.02
    R = RING + np.sin(B) * r
    pos = np.stack([np.sin(A) * R, -np.cos(A) * R, RIVER_Y - np.cos(B) * r], -1)
    normal = np.stack([-np.sin(B) * np.sin(A), np.sin(B) * np.cos(A), np.cos(B)], -1)
    along = s * RIVER_SWEEP * RING
    uv = np.stack([np.repeat(along[:, None], m + 1, 1) / 6, np.repeat((b * r)[None], n + 1, 0) / (2 * np.pi * r) * 5], -1)
    sections = 12
    for k in range(sections):
        i0, i1 = k * n // sections, (k + 1) * n // sections
        rows = i1 - i0 + 1
        i, j = np.meshgrid(np.arange(rows - 1), np.arange(m), indexing="ij")
        q = (i * (m + 1) + j).ravel()
        t = np.concatenate([np.stack([q, q + m + 1, q + m + 2], 1), np.stack([q, q + m + 2, q + 1], 1)])
        p, nn = pos[i0:i1 + 1].reshape(-1, 3), normal[i0:i1 + 1].reshape(-1, 3)
        face = np.cross(p[t[0, 1]] - p[t[0, 0]], p[t[0, 2]] - p[t[0, 0]])
        if face @ nn[t[0, 0]] < 0:
            t = t[:, ::-1]
        part = Part(p, t, uv[i0:i1 + 1].reshape(-1, 2), nn)
        level.g.node(f"tunnel {k}", level.g.mesh(f"tunnel {k}", [(TUNNEL, part)]), extras={"shadow": False})
        a_mid = RIVER_START + RIVER_SWEEP * (k + 0.5) / sections
        warm = k % 3
        color = ((12, 44, 50), (46, 20, 50), (52, 34, 12))[warm]
        level.light(np.sin(a_mid) * RING, RIVER_Y, np.cos(a_mid) * RING, 12.0, *color)


def pieces(part, size):
    """Splits a mesh into columns and those into three storeys, so that only few of the lamps reach each piece."""
    middle = part.pos[part.tri].mean(1)
    key = np.column_stack([np.floor(middle[:, :2] / size), np.digitize(middle[:, 2], (-7.0, 10.5))]).astype(int)
    for k in np.unique(key, axis=0):
        used, inverse = np.unique(part.tri[(key == k).all(1)], return_inverse=True)
        yield " ".join(map(str, k)), Part(part.pos[used], inverse.reshape(-1, 3), None, part.normal[used], part.color[used])


def main():
    resources = Path(sys.argv[1])
    rng = np.random.default_rng(31)
    v = sculpt()
    print(f"sculpted {v.d.shape} in {time.time() - START:.0f} s")
    level = Level(v)
    for area in (terrace, courtyard, colonnade, nave, key_hall, fish_hall, archers, drops, river, guardian):
        area(level)
    fall(level, -19.0, 27.6, 31, GALLERY, 3.2)
    fall(level, 11.0, 28.2, 30, GALLERY, 2.6, up=True)
    plants(level, rng)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    # The masonry throws baked shade on the rock and on itself
    rock = v.d.copy()
    x, minus_z, y = v.axes
    for x0, x1, y0, y1, z0, z1 in level.solids:
        i, j, k = (slice(max(0, np.searchsorted(axis, a - 1.2)), np.searchsorted(axis, b + 1.2)) for axis, a, b in
                   ((x, x0, x1), (minus_z, -z1, -z0), (y, y0, y1)))
        d = room(x[i][:, None, None], y[k][None, None, :], -minus_z[j][None, :, None], x0, x1, y0, y1, z0, z1)
        v.d[i, j, k] = np.minimum(v.d[i, j, k], d)
    for (area, material), parts in level.parts.items():
        part = join(parts)
        key, first, back = np.unique(np.round(np.hstack([part.pos, part.normal]), 2), axis=0, return_index=True, return_inverse=True)
        ao = v.occlusion(part.pos[first], part.normal[first], rays=16, reach=16.0)[back.ravel()]
        if area in ("nave", "keys", "fish"):
            ao = ao * 0.4                                      # no sky in here, only lamps
        up = part.normal[:, 2]
        moss = smoothstep(0.5, 0.9, up) * smoothstep(0.05, 0.75, _fine(part.pos[:, 0] / 2, part.pos[:, 1] / 2)) * (part.pos[:, 2] > 0) \
            * smoothstep(0.45, 0.75, ao)
        part.color = np.column_stack([np.clip(ao * 1.15, 0.15, 1), moss, np.full(len(ao), 0.5), np.ones(len(ao))])
        for name, piece in pieces(part, 20.0):
            name = f"{area} {material} {name}"
            level.g.node(name, level.g.mesh(name, [(material, piece)]))
    small = islet(rng)
    pos, tri = small.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * small.gradient(pos))
    pos = pos + place(*ISLET)
    flat = smoothstep(0.6, 0.85, normal[:, 2])
    color = np.column_stack([flat, 0 * flat, 0 * flat, np.interp(pos[:, 2], [ISLET[1] - 7, ISLET[1] - 1], [0.55, 1])])
    level.g.node("islet", level.g.mesh("islet", [(GROUND, Part(pos, tri, None, normal, color))]))
    both, v.d = v.d, rock
    pos, tri = v.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    v.d = both
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    for name, chunk in pieces(terrain, 20.0):
        level.g.node(f"terrain {name}", level.g.mesh(f"terrain {name}", [(GROUND, chunk)]))
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    level.g.write(resources / "Levels" / "SunkenTemple" / "SunkenTemple.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
