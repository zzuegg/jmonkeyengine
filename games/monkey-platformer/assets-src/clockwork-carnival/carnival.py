"""Builds the Clockwork Carnival: a fairground on a giant pocket watch that floats in the sea.

Usage: python carnival.py <resources directory of the platformer>

Coordinates here are those of the game: X, Y up, Z. Noon of the watch is at -Z and 3 o'clock at +X. Every attraction is
a station with its own coordinates: +Z points out of the watch, or where the station says. The extras of each marker are
listed in the classes that read them, in the package org.jmonkeyengine.games.jaime.worlds.clockwork.

Everything that moves has a period that divides 12 seconds, the length of a double's memory.
"""
import copy
import sys
from pathlib import Path

import numpy as np

import carnival_props as kit
from carnival_props import BOARDS, BRASS, BULB, ENAMEL, NIGHT, RED, STEEL, STRIPES, TEAL, WOOD, ROPE, ball, bar, both_sides, turned
from artlib import TANGENT_MATERIALS, Gltf, Part, bake_ao, box, grid_faces, join, rot_axis, rot_z, tube

RIM = 46.0
GLASS = "Carnival/Glass"
SEA = -7.0


def z_up(p):
    p = np.asarray(p, float)
    return np.stack([p[..., 0], -p[..., 2], p[..., 1]], -1)


def subset(p, keep):
    """The part of a mesh that these triangles need."""
    used, tri = np.unique(p.tri[keep], return_inverse=True)
    q = copy.copy(p)
    q.tri = tri.reshape(-1, 3)
    for key, value in vars(p).items():
        if isinstance(value, np.ndarray) and key != "tri" and len(value) == len(p.pos):
            setattr(q, key, value[used])
    return q


def heading(yaw):
    """Rotation of the art library for a yaw of the game, where 0 looks along +Z."""
    return rot_z(yaw)


def clock(hour, radius):
    a = hour * np.pi / 6
    return np.array([np.sin(a) * radius, 0, -np.cos(a) * radius])


def block(size, at, bevel=0.04):
    """A box by its size (x, height, z) and the middle of its underside."""
    return box((size[0], size[2], size[1]), z_up((at[0], at[1] + size[1] / 2, at[2])), bevel=bevel)


TANGENT_MATERIALS.add(BOARDS)


class Level:
    def __init__(self):
        self.g = Gltf()
        self.rng = np.random.default_rng(12)

    def solid(self, name, groups, collide=True, ao=None, shadow=True):
        """Joins the parts by material and writes them as one node."""
        by = {}
        for m, p in kit.halos(groups):
            by.setdefault(m, []).append(p)
        out = [(m, join(p)) for m, p in by.items()]
        if ao:
            bake_ao([p for m, p in out if m not in (BULB, kit.HALO)], ao, 16, None, floor=0.3)
        extras = {}
        if not collide:
            extras["collide"] = False
        if not shadow:
            extras["shadow"] = False
        self.g.node(name, self.g.mesh(name, out), extras=extras or None)

    def sectors(self, name, groups, count=8, **options):
        """Like solid, but cut like a cake, so that each piece can be culled and has few lights near it."""
        pieces = [[] for _ in range(count)]
        for m, p in groups:
            middle = p.pos[p.tri].mean(1)
            sector = (np.arctan2(middle[:, 1], middle[:, 0]) % (2 * np.pi) * count / (2 * np.pi)).astype(int) % count
            for k in np.unique(sector):
                pieces[k].append((m, subset(p, sector == k)))
        for k, piece in enumerate(pieces):
            if piece:
                self.solid(f"{name} {k}", piece, **options)

    def marker(self, kind, at, yaw=None, parts=None, **extras):
        mesh = None
        if parts:
            by = {}
            for m, p in kit.halos(parts):
                by.setdefault(m, []).append(p)
            mesh = self.g.mesh(kind, [(m, join(p)) for m, p in by.items()])
            extras["collide"] = False
        return self.g.node(kind, mesh, pos=z_up(at), rot=yaw, extras={"kind": kind, **extras})

    def prop(self, asset, at, yaw=0.0, scale=1.0):
        self.g.node(asset.split("/")[-1], pos=z_up(at), rot=yaw, scale=scale, extras={"asset": f"Models/{asset}.gltf"})


class Station:
    """A place on the watch with coordinates of its own."""

    def __init__(self, level, name, at, yaw):
        self.v, self.name, self.at, self.yaw = level, name, np.asarray(at, float), yaw
        self.rot = heading(yaw)
        self.parts = []
        level.marker("station", at, yaw, id=name)

    def world(self, p):
        c, s = np.cos(self.yaw), np.sin(self.yaw)
        x, y, z = p
        return self.at + [c * x + s * z, y, -s * x + c * z]

    def put(self, groups, at=(0, 0, 0), turn=0.0):
        """Adds fixed parts, given around their own origin."""
        for m, p in groups:
            self.parts.append((m, p.moved(z_up(at), rot_z(turn)).moved(z_up(self.at), self.rot)))

    def finish(self, ao=1.4):
        self.v.solid(self.name, self.parts, ao=ao)
        self.parts = []

    def marker(self, kind, at, yaw=None, parts=None, **extras):
        self.v.marker(kind, self.world(at), self.yaw + (yaw or 0.0), parts, **extras)

    def lantern(self, name, title, at, **extras):
        self.marker("lantern", at, id=name, name=title, **extras)

    def prop(self, asset, at, yaw=0.0, scale=1.0):
        self.v.prop(asset, self.world(at), self.yaw + yaw, scale)

    def mangoes(self, a, b, count, lift=0.9):
        for t in np.linspace(0, 1, count):
            p = np.asarray(a, float) * (1 - t) + np.asarray(b, float) * t
            self.marker("mango", p + [0, lift, 0])

    def ring(self, at, radius, count, lift=0.9):
        for a in np.arange(count) * 2 * np.pi / count:
            self.marker("mango", (at[0] + np.sin(a) * radius, at[1] + lift, at[2] + np.cos(a) * radius))

    def light(self, at, radius, r, g, b):
        self.marker("light", at, radius=float(radius), r=r * 2.0, g=g * 2.0, b=b * 2.0)


def string_of_bulbs(a, b, sag, bulbs, lines, step=0.8):
    """A cable with light bulbs between two points of the art library."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    n = max(4, int(np.linalg.norm(b - a) / step))
    t = np.linspace(0, 1, n + 1)
    p = a + (b - a) * t[:, None]
    p[:, 2] -= sag * 4 * t * (1 - t)
    lines.append(tube(p, 0.018, 5, cap=False))
    for q in p[1:-1]:
        bulbs.append(ball(0.10, q - [0, 0, 0.12], 1))


NUMERALS = {12: "XII", 1: "I", 2: "II", 3: "III", 4: "IIII", 5: "V", 6: "VI", 7: "VII", 8: "VIII", 9: "IX", 10: "X", 11: "XI"}


def numeral(text, height=4.2):
    """Roman digits out of flat bars, lying on the ground with their feet towards -Y."""
    parts, x = [], 0.0
    thin, thick = 0.16, 0.46

    def stroke(x0, y0, x1, y1, w):
        parts.append(bar((x0, y0, 0.006), (x1, y1, 0.006), w, 0.028, 0.004))
    for c in text:
        if c == "I":
            stroke(x + 0.4, 0, x + 0.4, height, thick)
            x += 0.95
        elif c == "V":
            stroke(x + 0.25, height, x + 1.0, 0, thick)
            stroke(x + 1.75, height, x + 1.0, 0, thin)
            x += 2.1
        else:
            stroke(x + 0.2, height, x + 1.8, 0, thick)
            stroke(x + 1.8, height, x + 0.2, 0, thin)
            x += 2.1
    for y in (0, height):
        stroke(0, y, x, y, thin)
    p = join(parts)
    p.pos[:, 0] -= x / 2
    return p


def watch(v):
    """The ground: enamel face, plank promenade, brass case, and what hangs below."""
    rng = v.rng
    # the face, with a little variation so that it does not look like plastic
    radii = np.linspace(0, 27, 28)
    a = np.linspace(0, 2 * np.pi, 97)
    pos = np.stack([np.cos(a)[None] * radii[:, None], np.sin(a)[None] * radii[:, None], np.zeros((28, 97))], -1).reshape(-1, 3)
    face = Part(pos, grid_faces(28, 97))
    if face.normal[:, 2].mean() < 0:
        face = Part(pos, face.tri[:, ::-1])
    face.normal[:] = [0, 0, 1]
    face.with_color(b=0.5 + 0.22 * np.sin(pos[:, 0] * 0.31 + 1) * np.cos(pos[:, 1] * 0.27) + 0.1 * np.sin(pos[:, 0] * 1.1) * np.sin(pos[:, 1] * 0.9))
    v.sectors("face", [(ENAMEL, face)], 12)
    groups = []
    for hour, text in NUMERALS.items():
        turn = -hour * np.pi / 6
        groups.append((NIGHT, numeral(text).moved(rot_z(turn) @ np.array([0, 18.6, 0]), rot_z(turn))))
    for k in range(60):
        turn = k * np.pi / 30
        size = (0.42, 1.3) if k % 5 == 0 else (0.14, 0.8)
        groups.append((NIGHT, box((size[0], size[1], 0.028), (0, 25.6, 0.006), 0.004, 1).moved((0, 0, 0), rot_z(turn))))
    for r in (24.6, 26.6, 17.6):
        groups.append((NIGHT, turned([(r + 0.06, 0.0), (r + 0.06, 0.018), (r - 0.06, 0.018), (r - 0.06, 0)], 96)))
    v.sectors("dial", groups, 12, collide=False)
    # the promenade: rings of radial planks. The gaps are in the texture, where mipmaps keep them calm from afar
    planks = []
    for r0, r1 in ((27.5, 33.6), (33.6, 39.8), (39.8, 45.2)):
        n = int(2 * np.pi * (r0 + r1) / 2 / 0.46)
        for k in range(n):
            b0, b1 = k * 2 * np.pi / n, (k + 1) * 2 * np.pi / n
            z = rng.uniform(-0.004, 0.004)
            q = [(np.cos(b) * r, np.sin(b) * r, z) for r, b in ((r0 + 0.01, b0), (r1, b0), (r1, b1), (r0 + 0.01, b1))]
            u0 = rng.integers(4) * 0.25
            v0 = rng.random()
            uv = [(u0, v0), (u0, v0 + (r1 - r0) * 0.3), (u0 + 0.25, v0 + (r1 - r0) * 0.3), (u0 + 0.25, v0)]
            planks.append(Part(q, [(0, 1, 2), (0, 2, 3)], uv).with_color(b=rng.random()))
    v.sectors("promenade", [(BOARDS, join(planks))], 16)
    base = turned([(26.9, -0.06), (45.3, -0.06)], 96)
    base.tri, base.normal = base.tri[:, ::-1], -base.normal
    v.sectors("under the planks", [(NIGHT, base)], 16)
    # two brass rings frame the promenade, and the case goes down to the sea
    case = [turned([(27.5, 0.0), (27.5, 0.05), (27.4, 0.08), (27.1, 0.08), (27.0, 0.05), (27.0, 0)], 128),
            turned([(48.3, -4.4), (48.3, -4), (49.0, -3.2), (49.0, -2.4), (48.4, -1.9), (48.0, -0.6), (47.6, 0.1), (47.0, 0.42), (46.2, 0.5),
                    (45.5, 0.38), (45.1, 0.0), (45.1, -0.2)], 160)]
    studs = [ball(0.28, (np.cos(b) * 48.9, np.sin(b) * 48.9, -2.8), 1) for b in np.arange(72) * 2 * np.pi / 72]
    hull = turned([(48.0, -9.5), (48.28, -4.6), (48.36, -4.5), (48.36, -4.35), (48.2, -4.3)], 160)
    v.sectors("case", [(NIGHT, hull)] + [(BRASS, p) for p in case] + [(RED, join(studs))], 16)
    # the crown at noon and the bow through it, like every pocket watch has
    crown = [turned([(2.6, 0), (2.6, 1.0), (3.6, 1.4), (3.6, 5.2), (2.8, 5.8), (0, 6.0)], 48)]
    ribs = [bar((np.cos(b) * 3.62, np.sin(b) * 3.62, 1.5), (np.cos(b) * 3.62, np.sin(b) * 3.62, 5.1), 0.22) for b in np.arange(24) * 2 * np.pi / 24]
    out = np.array([0, 48.2, -2.6])
    tilt = rot_axis((1, 0, 0), -np.pi / 2)
    t = np.linspace(0.12 * np.pi, 1.88 * np.pi, 60)
    bow = tube(np.column_stack([-np.sin(t) * 8.5, 59.5 - np.cos(t) * 8.5, 0 * t - 2.6]), 0.75, 20)
    v.solid("crown", [(BRASS, join(crown + ribs).moved(out, tilt)), (BRASS, bow)])


def railing(v, gaps):
    """Posts, ropes and light bulbs around the edge, except where something leads out."""
    posts, ropes, bulbs, wires = [], [], [], []
    n = 72
    r = 45.0
    for k in range(n):
        hours = [(k + d) * 12 / n for d in (0, 1)]

        def closed(h):
            return all(abs((h - g + 6) % 12 - 6) > w for g, w in gaps)
        p, q = (z_up(clock(h, r)) for h in hours)
        if closed(hours[0]):
            posts.append(turned([(0.10, 0), (0.10, 0.1), (0.055, 0.2), (0.05, 1.05), (0.10, 1.1), (0.10, 1.16), (0, 1.22)], 10).moved(p))
        if closed(hours[0]) and closed(hours[1]):
            for z in (0.55, 1.05):
                ropes.append(tube([p + [0, 0, z], (p + q) / 2 + [0, 0, z - 0.12], q + [0, 0, z]], 0.035, 6, cap=False))
    v.sectors("railing", [(BRASS, join(posts)), (ROPE, join(ropes))])
    tall = []
    for k in range(24):
        h = k * 0.5 + 0.25
        p = z_up(clock(h, 44.2))
        tall.append(p + [0, 0, 5.0])
        wires.append(turned([(0.10, 0), (0.07, 0.4), (0.05, 5.0), (0.0, 5.1)], 8).moved(p))
    for p, q in zip(tall, tall[1:] + tall[:1]):
        string_of_bulbs(p, q, 1.0, bulbs, ropes, 1.1)
    v.sectors("lights", [(BRASS, join(wires)), (BULB, join(bulbs)), (ROPE, join(ropes[-24:]))], collide=False)


def room(size, height, door, front=RED):
    """Four striped walls with a doorway towards -Z of the station, for parts of the art library (+Y)."""
    w, side = size / 2, (size - door) / 2
    groups = []
    for a, b in (((-w, -w, 0), (-w, w, 0)), ((w, w, 0), (w, -w, 0)), ((-w, -w, 0), (w, -w, 0)),
                 ((w, w, 0), (w - side, w, 0)), ((-w + side, w, 0), (-w, w, 0))):
        groups += kit.striped_wall(a, b, height)
    groups += [(front, box((door + 0.5, 0.5, height - 2.6), (0, w, 2.6 + (height - 2.6) / 2), 0.03))]
    groups += [(NIGHT, box((size + 0.5, size + 0.5, 0.2), (0, 0, height + 0.05), 0.03))]
    return groups


def theatre(v):
    """1. Hold a door for yourself."""
    s = Station(v, "theatre", clock(7.3, 26), np.arctan2(*clock(7.3, 1)[[0, 2]]))
    s.put(room(7, 4.6, 1.8), (0, 0, 9))
    s.put(kit.tent_roof(5.7, 3.8, 4.7, 14), (0, 0, 9))
    # the front: a gable with a mask of bulbs
    arch = [ball(0.10, (np.cos(t) * 1.35, 3.86, 2.4 + np.sin(t) * 1.35), 2) for t in np.linspace(0, np.pi, 15)]
    s.put([(BULB, join(arch))], (0, 0, 9))
    door = [(RED, block((1.8, 2.6, 0.24), (0, 0, 0))), (BRASS, block((0.12, 2.3, 0.32), (0, 0.15, 0))), (BRASS, block((1.5, 0.10, 0.30), (0, 1.3, 0)))]
    s.marker("door", (0, 0, 5.5), parts=door, signal="hold", rise=2.45, seconds=0.35)
    s.marker("plate", (9, 0.12, -1), parts=plate(RED), signal="hold", radius=1.0)
    trail(s, (9, -1), (0.6, 4.6), RED)
    s.lantern("hold", "Hold the Door", (0, 1.0, 9.6))
    s.mangoes((7.4, 0, 0), (2.2, 0, 3.6), 4)
    s.light((0, 3.4, 3.8), 7, 8.0, 4.0, 1.5)
    s.light((0, 3.7, 9), 7, 7.0, 4.2, 2.0)
    s.prop("Carnival/Booth", (-7.4, 0, 7.6), 0.25 + np.pi)
    s.prop("Carnival/Balloons", (4.6, 0, 4.7))
    s.finish()


def plate(color):
    """A floor plate for one monkey, its top at zero."""
    pad = turned([(1.0, -0.24), (1.0, -0.03), (0.96, 0), (0, 0)], 36)
    rim = turned([(1.18, -0.24), (1.18, -0.10), (1.03, -0.08), (1.03, -0.24)], 36)
    star = [box((0.10, 0.62, 0.02), (0, 0.42, 0.0), 0.004, 1).moved((0, 0, 0), rot_z(k * np.pi / 3)) for k in range(6)]
    return [(color, pad), (BRASS, rim), (ENAMEL, join(star))]


def trail(s, a, b, color, count=9):
    """Studs in the floor that lead from a switch to what it works."""
    studs = []
    for t in np.linspace(0.12, 1, count):
        p = (a[0] + (b[0] - a[0]) * t, 0, a[1] + (b[1] - a[1]) * t)
        studs.append(turned([(0.17, 0), (0.17, 0.02), (0.10, 0.045), (0, 0.05)], 14).moved(z_up(p)))
    s.put([(color, join(studs))])


def high_wire(v):
    """2. Throw yourself onto the tower, then get past the acrobat on the beam."""
    s = Station(v, "wire", clock(8.75, 28), np.arctan2(*clock(8.75, 1)[[0, 2]]))
    s.put([(NIGHT, block((1.6, 0.42, 0.5), (0, 0, -3))), (BRASS, bar(z_up((-0.95, 0.45, -3)), z_up((0.95, 0.45, -3)), 0.16))])
    plank = [(WOOD, box((1.8, 5.6, 0.14), (0, 0, -0.07), 0.02, uv_scale=0.62, grain=1)), (RED, box((1.5, 1.2, 0.05), (0, 2.0, 0.0), 0.01)),
             (TEAL, box((1.5, 1.2, 0.05), (0, -2.0, 0.0), 0.01)), (BRASS, box((1.9, 0.12, 0.2), (0, 2.76, -0.07), 0.02)),
             (BRASS, box((1.9, 0.12, 0.2), (0, -2.76, -0.07), 0.02))]
    s.marker("seesaw", (0, 0.62, -3), parts=plank, up=24.0, out=11.0)

    def tower(at, size, height):
        w = size / 2 - 0.25
        groups = [(WOOD, block((size, 0.3, size), (0, height - 0.3, 0), 0.03)), (NIGHT, block((size + 0.16, 0.16, size + 0.16), (0, height - 0.45, 0)))]
        for x in (-w, w):
            for z in (-w, w):
                groups.append((RED, block((0.32, height - 0.4, 0.32), (x, 0, z))))
        for a, b in (((-w, -w), (w, -w)), ((w, -w), (w, w)), ((w, w), (-w, w)), ((-w, w), (-w, -w))):
            for k in range(2):
                y0, y1 = 0.3 + k * height * 0.45, 0.3 + (k + 1) * height * 0.45
                groups.append((ENAMEL, bar(z_up((a[0], y0, a[1])), z_up((b[0], y1, b[1])), 0.12)))
                groups.append((ENAMEL, bar(z_up((b[0], y0, b[1])), z_up((a[0], y1, a[1])), 0.12)))
        s.put(groups, at)
    tower((0, 0, 6), 6, 7)
    tower((18.4, 0, 6), 6, 7)
    s.put([(WOOD, box((12.4, 1.2, 0.3), z_up((9.2, 6.85, 6)), 0.03, uv_scale=0.62, grain=0)), (RED, box((12.4, 0.06, 0.34), z_up((9.2, 6.85, 5.38)), 0.01)),
           (RED, box((12.4, 0.06, 0.34), z_up((9.2, 6.85, 6.62)), 0.01))])
    # a back wall and sides keep the acrobat on its stage
    for a, b in (((15.6, 8.8), (21.2, 8.8)), ((15.6, 3.2), (21.2, 3.2)), ((21.2, 3.2), (21.2, 8.8)), ((15.6, 3.2), (15.6, 4.9)), ((15.6, 7.1), (15.6, 8.8))):
        s.put(kit.striped_wall(z_up((a[0], 0, a[1])), z_up((b[0], 0, b[1])), 3.6, 7.0, depth=0.24))
    s.put(kit.tent_roof(4.6, 2.6, 10.7, 12), (18.4, 0, 6))
    s.marker("acrobat", (17.2, 7, 6), -np.pi / 2, signal="acrobat", radius=14.6)
    s.marker("door", (19.4, 7, 6), parts=cage(1.0, 2.3), signal="acrobat", rise=-2.4, seconds=0.8)
    s.lantern("wire", "The High Wire", (19.4, 8.2, 6))
    s.ring((0, 7, 6), 1.5, 6)
    s.light((18, 9.6, 6), 9, 9, 4.2, 1.6)
    s.mangoes((3.4, 7, 6), (7.4, 7, 6), 3)
    s.finish()


def cage(radius, height):
    bars = [bar((np.cos(a) * radius, np.sin(a) * radius, 0), (np.cos(a) * radius, np.sin(a) * radius, height * 0.8), 0.07) for a in np.arange(12) * np.pi / 6]
    dome = []
    for k in range(6):
        t = np.linspace(0, np.pi, 13)
        dome.append(tube((np.column_stack([np.cos(t) * radius, 0 * t, height * 0.8 + np.sin(t) * height * 0.2])) @ rot_z(k * np.pi / 6).T, 0.035, 6))
    ring = [turned([(radius - 0.08, z), (radius + 0.08, z), (radius + 0.08, z + 0.12), (radius - 0.08, z + 0.12)], 24) for z in (0, height * 0.8 - 0.06)]
    return [(BRASS, join(bars + dome + ring))]


def shoulders(v):
    """3. Stand on your own shoulders to reach the top of the giant drum."""
    s = Station(v, "shoulders", clock(10.9, 34), np.arctan2(*clock(10.9, 1)[[0, 2]]))
    s.put([(RED, turned([(0.95, 0), (0.95, 0.3), (0.5, 0.6), (0.42, 4.8), (0.8, 5.4)], 28)), (BRASS, turned([(1.0, 0), (1.0, 0.16), (0.96, 0.2)], 28))])
    drum = kit.turned([(0.7, 5.4), (2.2, 5.45), (2.25, 5.5), (2.25, 5.94), (2.2, 6.0), (0, 6.0)], 40)
    zig = []
    for k in range(20):
        a0, a1, a2 = (np.array([np.cos(b), np.sin(b), 0]) * 2.28 for b in (k * np.pi / 10, (k + 0.5) * np.pi / 10, (k + 1) * np.pi / 10))
        zig += [bar(a0 + [0, 0, 5.52], a1 + [0, 0, 5.92], 0.05), bar(a1 + [0, 0, 5.92], a2 + [0, 0, 5.52], 0.05)]
    s.put([(ENAMEL, drum), (BRASS, join(zig))])
    # painted feet show where the first one stands
    s.put([(TEAL, turned([(0.6, 0), (0.6, 0.03), (0, 0.03)], 24)), (ENAMEL, join([box((0.16, 0.34, 0.02), (x, 0.0, 0.03), 0.005) for x in (-0.14, 0.14)]))], (0, 0, -5))
    s.lantern("shoulders", "A Tower of Jaimes", (0, 7.0, 0))
    s.ring((0, 0, 0), 3.4, 8)
    s.light((0, 8.2, -1.4), 8, 7, 4, 2)
    s.finish()


def carillon(v):
    """4. Ring three bells at the same time."""
    s = Station(v, "carillon", clock(0.35, 33.5), np.arctan2(*clock(0.35, 1)[[0, 2]]))
    for k, a in enumerate((np.pi, np.pi + 2.1, np.pi + 4.2)):
        d = np.array([np.sin(a), 0, np.cos(a)])
        pad = [(BRASS, turned([(1.0, -0.2), (1.0, -0.03), (0.96, 0), (0, 0)], 36)), (ENAMEL, turned([(0.7, 0.0), (0.7, 0.012), (0, 0.012)], 30)),
               ((RED, TEAL, NIGHT)[k], turned([(0.4, 0.012), (0.4, 0.024), (0, 0.024)], 24))]
        s.marker("striker", d * 5.5 + [0, 0.2, 0], a, parts=pad, signal="chord", pitch=[1.0, 1.25, 1.5][k])
        size = [1.0, 0.8, 0.66][k]
        post = d * 7.4
        bell = turned([(0.62, 0), (0.60, 0.06), (0.44, 0.3), (0.36, 0.7), (0.26, 0.92), (0, 1.0)], 28)
        bell.pos *= size
        h = 6.2
        s.put([((RED, TEAL, NIGHT)[k], box((0.5, 0.24, h), (0, 0, h / 2), 0.04)), (BRASS, box((0.10, 0.30, h - 0.6), (0, 0, h / 2), 0.02)),
               (BRASS, bell.moved((0, 0, h + 0.35))), (BRASS, bar((-0.6, 0, h + 0.05), (0.6, 0, h + 0.05), 0.14)),
               (BULB, join([ball(0.07, (x, y, z), 1) for z in np.arange(1, h, 0.6) for x in (-0.3, 0.3) for y in (0,)]))], post, a)
    s.marker("door", (0, 0, 0), parts=cage(1.3, 2.6), signal="chord", rise=-2.75, seconds=1.2)
    s.lantern("chord", "The Big Chord", (0, 1.2, 0))
    s.light((0, 3.6, 0), 9, 8, 4.5, 2)
    s.finish()


def mirrors(v):
    """5. Hall of mirrors: one reflection lives in the past."""
    s = Station(v, "mirrors", clock(2.0, 31), np.arctan2(*clock(2.0, 1)[[0, 2]]))
    count, r = 5, 6.0
    step = np.pi / count
    half = r * np.tan(step / 2)
    groups, glass = [], []
    floor = turned([(r + 6.3, 0), (r + 6.3, 0.03), (0, 0.03)], 5 * 8, 0, np.pi)     # +Y here is -Z of the station
    floor.pos[:, 1] *= -1
    floor.tri = floor.tri[:, ::-1]
    floor.normal[:, 1] *= -1
    groups.append((TEAL, floor))
    for k in range(count + 1):
        a = (k - count / 2) * step
        d = np.array([np.sin(a), 0, np.cos(a)])
        c = r / np.cos(step / 2)
        groups.append((NIGHT, wall(d * c, d * (r + 6.2), 4.2, 0.12)))
        groups.append((BRASS, turned([(0.26, 0), (0.26, 0.3), (0.17, 0.4), (0.15, 3.7), (0.26, 3.8), (0.26, 4.2), (0, 4.4)], 20).moved(z_up(d * c))))
    for k in range(count):
        a = (k - (count - 1) / 2) * step
        d, t = np.array([np.sin(a), 0, np.cos(a)]), np.array([np.cos(a), 0, -np.sin(a)])
        far = (r + 6.2) * np.cos(step / 2)
        groups.append((ENAMEL, wall(d * far - t * (far * np.tan(step / 2)), d * far + t * (far * np.tan(step / 2)), 4.2, 0.12)))
        groups.append((RED, wall(d * r - t * half, d * r + t * half, 0.9, 0.24, 3.3)))
        groups.append((BULB, join([ball(0.07, z_up(d * (r - 0.16) + t * x + [0, 3.75, 0]), 1) for x in np.linspace(-half * 0.8, half * 0.8, 7)])))
        pane = Part(z_up([d * r + t * x + [0, y, 0] for y in (0.05, 3.3) for x in (-half, half)]), [(0, 1, 3), (0, 3, 2)], [(0, 0), (1, 0), (0, 1), (1, 1)])
        if (pane.normal.mean(0) @ z_up(d)) > 0:
            pane = Part(pane.pos, pane.tri[:, ::-1], pane.uv)
        glass.append((GLASS, pane))
        s.marker("mirror", d * r, a, group="mirrors", width=round(half * 2 - 0.4, 3), height=3.3)
    v.solid("glass", [(m, p.moved(z_up(s.at), s.rot)) for m, p in glass])
    s.put(groups)
    s.put(kit.tent_roof(r + 7.4, 5.4, 4.5, 20, per=2), (0, 0, 0.0))
    for k in (-1, 1):
        for x in (4.0, 8.0, 12.2):
            s.put([(RED, block((0.24, 4.4, 0.24), (k * x, 0, -5.2 if x < 9 else -2.4)))])
    s.marker("door", (0, 0.03, -1.0), parts=cage(1.0, 2.3), signal="mirrors", rise=-2.45, seconds=1.0)
    s.lantern("mirrors", "The Late Reflection", (0, 1.2, -1.0))
    s.light((0, 3.6, 1.4), 9, 8, 5.6, 3.8)
    for a in (-0.27 * np.pi, 0.27 * np.pi):
        s.light((np.sin(a) * 8.2, 3.2, np.cos(a) * 8.2), 5.8, 8, 6.4, 5.0)
    s.finish()


def wall(a, b, height, depth, base=0.0):
    a, b = z_up(a), z_up(b)
    d = b - a
    p = box((np.linalg.norm(d), depth, height), bevel=0.02, segments=1)
    return p.moved((a + b) / 2 + [0, 0, base + height / 2], rot_z(np.arctan2(d[1], d[0])))


def tickets(v):
    """6. Trick the ticket inspector. Nana Orang waits behind him."""
    s = Station(v, "tickets", clock(4.75, 26), np.arctan2(*clock(4.75, 1)[[0, 2]]))
    # his door looks at the middle of the watch
    s.put(room(6.4, 4.8, 1.7, TEAL), (0, 0, 9.2))
    s.put(kit.tent_roof(5.2, 3.8, 4.9, 14), (0, 0, 9.2))
    s.marker("guard", (0, 0, 4.9), np.pi, parts=kit.inspector(), leash=15.0, sight=11.0)
    for k in (-1, 1):
        x = 1.7
        s.put([(BRASS, turned([(0.2, 0), (0.2, 0.06), (0.04, 0.12), (0.035, 0.95), (0.08, 1.0), (0, 1.06)], 14))], (k * x, 0, 3.4))
        s.put([(BRASS, turned([(0.2, 0), (0.2, 0.06), (0.04, 0.12), (0.035, 0.95), (0.08, 1.0), (0, 1.06)], 14))], (k * x, 0, 1.0))
        s.put([(RED, tube(z_up([(k * x, 0.95, 3.4), (k * x, 0.65, 2.2), (k * x, 0.95, 1.0)]), 0.04, 8))])
    s.put([(RED, block((1.6, 0.03, 6.2), (0, 0, 2.6), 0.01))])
    s.lantern("tickets", "Tickets, Please", (0, 1.0, 9.4))
    s.marker("nana", (1.9, 0, 10.8), -2.6, parts=cage(0.85, 2.2), who="NanaOrang", teaches="QUICK_FIX",
             says="Out at last! Locked in by a tin man, me, who screwed him together!|He only knows who walks twice the same way. You knew that, clever boy."
                  "|Here, my mask. Whatever lies in pieces, you can put together again.|And wind your key now and then. Yesterday's Jaime likes to help.")
    s.light((0, 3.6, 9), 8, 8, 4.5, 2)
    s.prop("Carnival/Booth", (-7.6, 0, 9.0), -0.2 + np.pi)
    s.prop("Carnival/Booth", (7.4, 0, 8.4), 0.3 + np.pi)
    s.mangoes((-5, 0, -3), (5, 0, -3), 6)
    s.finish()


def wheel(v):
    """The big wheel turns once in 12 seconds and carries whoever stands on a gondola."""
    s = Station(v, "wheel", clock(3.45, 38.5), np.arctan2(*clock(3.45, 1)[[0, 2]]))
    r, axle, n = 7.2, 8.9, 6
    ring = np.linspace(0, 2 * np.pi, 65)
    frame, bulbs = [], []
    for z in (-1.15, 1.15):
        for q in (r, r * 0.55):
            frame.append((RED if q == r else ENAMEL, tube(np.column_stack([np.cos(ring) * q, 0 * ring + z, np.sin(ring) * q]), 0.11 if q == r else 0.09, 8, cap=False)))
        for k in range(12):
            d = np.array([np.cos(k * np.pi / 6), 0, np.sin(k * np.pi / 6)])
            frame.append((ENAMEL, tube([[0, z, 0], d * r + [0, z, 0]], 0.085, 6)))
        for k in range(24):
            b = (k + 0.5) * np.pi / 12
            bulbs.append(ball(0.13, (np.cos(b) * (r + 0.02), z * 1.12, np.sin(b) * (r + 0.02)), 1))
    frame += [(BRASS, tube([(0, -1.5, 0), (0, 1.5, 0)], 0.5, 20)), (BULB, join(bulbs))]
    s.marker("spinner", (0, axle, 0), parts=frame, period=12.0)
    for z in (-1.7, 1.7):
        for x in (-3.6, 3.6):
            s.put([(NIGHT, bar(z_up((x, 0, z * 1.1)), z_up((0, axle, z)), 0.34))])
    cup = [(TEAL, turned([(0.7, -0.62), (1.0, -0.5), (1.12, -0.05), (1.05, 0), (0, 0)], 28)), (BRASS, turned([(1.14, -0.12), (1.18, -0.06), (1.14, 0.0), (1.05, 0.01)], 28)),
           (BRASS, turned([(0.06, 0), (0.06, 0.5), (0, 0.55)], 12))]
    for k in range(n):
        s.marker("gondola", (0, axle, 0), parts=cup, radius=r, phase=k / n, period=12.0, drop=0.55)
    s.marker("chime", (0, axle + r + 1.6, 0), note=3)
    s.prop("Carnival/Cart", (7.5, 0, -4.0), -0.4)
    s.finish()


def tower(v):
    """The clock tower in the middle: gears to climb, a balcony, and a moon that only the Tail Hook reaches."""
    s = Station(v, "tower", (0, 0, 0), 0.0)
    walls = [(NIGHT, turned([(4.0, 0), (4.0, 0.8), (3.7, 1.0)], 8, np.pi / 8)), (ENAMEL, turned([(3.4, 1.0), (3.1, 14.0)], 8, np.pi / 8)),
             (BRASS, turned([(3.7, 1.0), (3.4, 1.05)], 8, np.pi / 8))]
    for k in range(8):
        a = np.pi / 8 + k * np.pi / 4
        d = np.array([np.cos(a), np.sin(a), 0])
        walls.append((RED, bar(d * 3.42 + [0, 0, 1.0], d * 3.12 + [0, 0, 14.0], 0.36)))
    walls += [(WOOD, turned([(3.2, 13.75), (5.4, 13.8)], 32)), (WOOD, turned([(5.4, 14.0), (0, 14.0)], 32)), (BRASS, turned([(5.4, 13.8), (5.5, 13.84), (5.5, 14.0), (5.4, 14.04)], 32))]
    # the clock room with four dials, and a roof
    walls += [(TEAL, turned([(2.6, 14.0), (2.6, 18.2)], 4, np.pi / 4)), (BRASS, turned([(2.6, 18.2), (3.0, 18.3), (3.0, 18.6), (2.8, 18.6)], 4, np.pi / 4)),
              (RED, turned([(2.9, 18.6), (1.4, 21.0), (0.35, 23.6), (0, 23.6)], 4, np.pi / 4)), (BRASS, turned([(0.3, 23.5), (0.1, 23.8), (0.05, 25.4), (0, 25.4)], 12))]
    for k in range(4):
        turn = rot_z(k * np.pi / 2) @ rot_axis((1, 0, 0), np.pi / 2)
        dial = [(ENAMEL, turned([(1.45, 0), (1.45, 0.06), (0, 0.06)], 36)), (BRASS, turned([(1.6, 0), (1.6, 0.12), (1.42, 0.12), (1.42, 0.05)], 36)),
                (NIGHT, join([box((0.07, 0.22, 0.02), (0, 1.24, 0.065), 0.003, 1).moved((0, 0, 0), rot_z(h * np.pi / 6)) for h in range(12)])),
                (NIGHT, bar((0, -0.15, 0.08), (0.45, 0.62, 0.08), 0.12, 0.02, 0.003)), (NIGHT, bar((0, -0.2, 0.09), (-0.42, 1.05, 0.09), 0.08, 0.02, 0.003))]
        for m, p in dial:
            walls.append((m, p.moved(rot_z(k * np.pi / 2) @ np.array([0, -1.86, 16.2]), turn)))
    s.put(walls)
    # gears around the tower as steps; the pistons between them move
    steps = [(0.2, 1.7), (1.0, 3.3), (1.8, 4.9), (2.6, 6.5), (4.2, 8.6), (5.0, 10.3), (5.8, 12.0)]
    for k, (a, y) in enumerate(steps):
        d = np.array([np.sin(a), 0, np.cos(a)])
        s.put(kit.solid_gear(1.45, 0.34, 14, BRASS), d * 4.9 + [0, y, 0], a)
        s.put([(NIGHT, bar(z_up(d * 3.0 + [0, y - 0.25, 0]), z_up(d * 4.9 + [0, y - 0.25, 0]), 0.3))])
        s.marker("mango", d * 4.9 + [0, y + 0.9, 0])
    lift = np.array([np.sin(3.4), 0, np.cos(3.4)]) * 5.6
    disc = [(TEAL, turned([(0, -0.3), (1.3, -0.3), (1.3, -0.04), (1.26, 0), (0, 0)], 28)), (BRASS, turned([(1.34, -0.22), (1.38, -0.16), (1.34, -0.08)], 28))]
    s.marker("platform", lift + [0, 6.2, 0], parts=disc, x=0.0, y=2.6, z=0.0, period=6.0)
    s.ring((0, 14, 0), 4.5, 10)
    s.marker("chime", (0, 15.4, -4.5), note=5)
    s.marker("checkpoint", (3.4, 14, 3.4), 0.8)
    # hooks lead to the paper moon
    for k in range(3):
        s.marker("hook", (0, 18.4, 10.5 + k * 8.0))
        s.put([(NIGHT, tube(z_up([(0, 18.9, 10.5 + k * 8.0), (0, 21.6, 10.5 + k * 8.0)]), 0.03, 6))])
        s.put([(m, p) for m, p in balloon(RED if k % 2 else TEAL, 1.5)], (0, 23.4, 10.5 + k * 8.0))
    moon(s, (0, 14.2, 32.8))
    s.lantern("moon", "Paper Moon", (0, 15.3, 32.8), needs="TAIL_HOOK")
    s.light((0, 9.0, 6.5), 12, 7, 4, 2)
    s.finish(0.9)


def balloon(material, size):
    b = ball(size, (0, 0, 0), 3)
    b.pos[:, 2] *= 1.15
    return [(material, b), (BRASS, turned([(0, -size * 1.24), (0.2, -size * 1.24), (0.16, -size * 1.1)], 12))]


def moon(s, at):
    """A crescent that hangs from two balloons, wide enough to stand on."""
    t = np.linspace(-0.40 * np.pi, 0.40 * np.pi, 25)
    outer = np.column_stack([np.sin(t) * 3.0, -np.cos(t) * 3.0])
    inner = np.column_stack([np.sin(t) * 2.78, -np.cos(t * 1.02) * 1.35 - 0.62])
    pos, tri = [], []
    for z, flip in ((0.7, False), (-0.7, True)):
        n = len(pos)
        pos += [(x, -z, y) for x, y in outer] + [(x, -z, y) for x, y in inner]
        for i in range(24):
            f = [(n + i, n + i + 1, n + 26 + i), (n + i, n + 26 + i, n + 25 + i)]
            tri += [q[::-1] for q in f] if flip else f
    sides = Part(pos, tri)
    sides.normal = np.repeat([[0, -1, 0], [0, 1, 0]], 50, 0)
    strips = []
    for line, s1 in ((outer, 1), (inner, -1)):
        a = np.array([(x, -0.7, y) for x, y in line])[::s1]
        b = np.array([(x, 0.7, y) for x, y in line])[::s1]
        strips.append(kit.cloth((b, a), lambda i: 0))
    s.put([("Carnival/Moon", sides), ("Carnival/Moon", join(strips)), (WOOD, block((2.6, 0.16, 1.7), (0, 0.0, 0), 0.03))], np.asarray(at) - [0, 0.16, 0])
    for x in (-2.4, 2.4):
        s.put([(NIGHT, tube(z_up([(x, -0.4, 0), (x * 1.1, 4.2, 0)]), 0.03, 6))], at)
        s.put(balloon(ENAMEL if x > 0 else RED, 1.7), np.asarray(at) + [x * 1.1, 6.2, 0])


def fairground(v):
    """What stands between the attractions, and the way in."""
    sea = v.marker("sea", (0, SEA, 0), height=SEA)
    assert sea >= 0
    v.marker("killzone", (0, -60, 0), height=-60.0)
    # the chain of the watch is the pier: Jaime arrives over its links
    s = Station(v, "pier", clock(6, 46), 0.0)
    links = []
    for k in range(4):
        z = 5.0 + k * 5.2
        t = np.linspace(0, 2 * np.pi, 41)
        flat = k % 2 == 0
        x, y = np.cos(t) * 1.5, np.sin(t) * 3.2
        links.append(tube(np.column_stack([x, y - z, 0 * t - 0.35]) if flat else np.column_stack([0 * t, y - z, x * 0.75 - 0.35]), 0.34, 12, cap=False))
    s.put([(BRASS, join(links))])
    planks = []
    for k in range(52):
        z = 1.4 + k * 0.46
        planks.append(box((3.4, 0.43, 0.12), z_up((0, 0.0, z)), 0.015, 1, 0.62, (v.rng.integers(4) * 0.25, v.rng.random()), 0).with_color(b=v.rng.random()))
    s.put([(BOARDS, join(planks))])
    s.put([(BOARDS, turned([(3.6, -0.3), (3.7, 0), (0, 0.06)], 24))], (0, 0, 25.4))
    v.marker("spawn", clock(6, 71) + [0, 0.15, 0], np.pi)
    for k in range(5):
        for x in (-1.75, 1.75):
            s.put([(NIGHT, block((0.22, 9.5, 0.22), (x, -8.3, 3.4 + k * 5.4)))])
    s.mangoes((0, 0, 20), (0, 0, 6), 6)
    # the gate
    for x in (-3.6, 3.6):
        s.put([(NIGHT, block((1.3, 0.7, 1.3), (x, 0, -3.5))), (STRIPES, spiral_pole(0.42, 6.2)), (BRASS, turned([(0.7, 6.9), (0.7, 7.1), (0, 7.3)], 20)),
               (BULB, ball(0.42, (0, 0, 7.6), 2))][0:1])
        s.put([(STRIPES, spiral_pole(0.42, 6.2)), (BRASS, turned([(0.7, 6.9), (0.7, 7.1), (0, 7.3)], 20)), (BULB, ball(0.42, (0, 0, 7.6), 2))], (x, 0, -3.5))
    t = np.linspace(0, np.pi, 25)
    arch = np.column_stack([np.cos(t) * 3.6, 0 * t + 3.5, 5.6 + np.sin(t) * 2.4])
    s.put([(RED, tube(arch, 0.26, 12)), (BULB, join([ball(0.12, p + [0, -0.3, 0], 1) for p in arch[1:-1]]))])
    face = [(ENAMEL, turned([(1.3, 0), (1.3, 0.2), (0, 0.2)], 36)), (BRASS, turned([(1.5, 0), (1.5, 0.28), (1.28, 0.28), (1.28, 0.1)], 36)),
            (NIGHT, bar((0, -0.2, 0.22), (0, 0.95, 0.22), 0.12, 0.03, 0.005)), (NIGHT, bar((-0.1, 0, 0.23), (0.7, 0.2, 0.23), 0.14, 0.03, 0.005))]
    s.put([(m, p.moved((0, 3.3, 8.0), rot_axis((1, 0, 0), np.pi / 2))) for m, p in face])
    s.light((0, 5.0, -1.0), 10, 9, 5, 2)
    s.finish(0.8)
    v.marker("checkpoint", clock(6.25, 38), np.pi + 0.3)
    v.marker("travel", clock(5.7, 38), 0.0, world="LanternHarbor")
    # the first acrobat stands where nothing depends on it
    v.marker("acrobat", clock(5.6, 14), 0.0, radius=8.0, signal="none")
    # the hand sweeps the face once in 12 seconds
    v.marker("clockhand", (0, 0.07, 0), parts=kit.second_hand(24.0))
    lamps = [(h, 29.0) for h in (0.0, 1.0, 3.0, 4.0, 5.5, 6.5, 8.1, 9.9, 11.6)]
    for h, r in lamps:
        v.prop("Carnival/Lamp", clock(h, r), h)
        v.marker("light", clock(h, r) + [0, 3.3, 0], radius=10.0, r=15.0, g=7.5, b=2.6)
    for h, r, name in ((5.6, 40, "Booth"), (6.5, 40, "Booth"), (8.05, 38, "Booth"), (11.55, 40, "Booth"), (1.0, 41, "Booth"), (5.35, 33.5, "Cart"), (6.4, 31.5, "Balloons"),
                       (5.7, 31, "Balloons"), (11.65, 33, "Balloons"), (1.1, 34, "Balloons"), (4.1, 41, "Balloons")):
        v.prop("Carnival/" + name, clock(h, r), np.arctan2(*clock(h, 1)[[0, 2]]) + np.pi)
    # mangoes on the hour marks, and chimes off the beaten track
    for h in range(12):
        v.marker("mango", clock(h + 0.5, 21.5) + [0, 0.9, 0])
        for d in (0.12, 0.37, 0.62, 0.87):
            v.marker("mango", clock(h + d, 43.4) + [0, 0.9, 0])
    v.marker("chime", clock(12, 68.0) + [0, -0.9, 0], note=1)
    for r in np.linspace(49.2, 52.6, 4):
        v.marker("mango", clock(12, r) + [0, 1.6, 0])
    v.marker("chime", clock(6.5, 40) + [0, 4.6, 0], note=2)
    v.marker("chime", clock(9.75, 41.0) + [0, 8.2, 0], note=4)
    v.marker("scrap", clock(9.75, 41.0) + [0, 0.02, 0], 0.0)
    v.marker("lantern", clock(6, 66.5) + [1.1, 1.0, 0], id="mangoes", name="A Hundred Prizes", group="mangoes")
    v.marker("lantern", clock(6, 24) + [0, 1.0, 0], id="chimes", name="Five Notes from the Fair", group="chimes")
    # steps lead out of the sea
    for h in (1.4, 4.2, 7.9, 10.2):
        steps = []
        for k in range(9):
            hour = h + k * 0.068
            at, turn = z_up(clock(hour, 49.4) + [0, SEA - 0.06 + k * 0.86, 0]), -hour * np.pi / 6
            steps.append((WOOD, box((1.7, 2.6, 0.14), (0, 0, -0.07), 0.02, 1, 0.62, (v.rng.integers(4) * 0.25, 0), 0).moved(at, rot_z(turn))))
            steps.append((BRASS, box((1.76, 0.10, 0.20), (0, 1.32, -0.08), 0.02).moved(at, rot_z(turn))))
        v.solid("steps", steps)


def spiral_pole(radius, height, turns=3):
    rows, sides = 60, 24
    pos, tri, green = [], [], []
    for i in range(rows):
        for k in range(sides):
            n = len(pos)
            a0, a1 = k * 2 * np.pi / sides, (k + 1) * 2 * np.pi / sides
            z0, z1 = 0.7 + i * height / rows, 0.7 + (i + 1) * height / rows
            lean = i * turns * 2 * np.pi / rows
            step = turns * 2 * np.pi / rows
            pos += [(np.cos(a0 + lean) * radius, np.sin(a0 + lean) * radius, z0), (np.cos(a1 + lean) * radius, np.sin(a1 + lean) * radius, z0),
                    (np.cos(a1 + lean + step) * radius, np.sin(a1 + lean + step) * radius, z1), (np.cos(a0 + lean + step) * radius, np.sin(a0 + lean + step) * radius, z1)]
            tri += [(n, n + 1, n + 2), (n, n + 2, n + 3)]
            green += [(k // 6) % 2] * 4
    p = Part(pos, tri)
    p.normal = p.pos * [1, 1, 0] / radius
    return p.with_color(g=np.array(green, float))


def main():
    resources = Path(sys.argv[1])
    kit.write_models(resources)
    v = Level()
    watch(v)
    railing(v, [(6, 0.3), (12, 0.28)])
    fairground(v)
    theatre(v)
    high_wire(v)
    shoulders(v)
    carillon(v)
    mirrors(v)
    wheel(v)
    tickets(v)
    tower(v)
    mangoes = sum(n.get("extras", {}).get("kind") == "mango" for n in v.g.nodes)
    print("mangoes", mangoes)
    v.g.write(resources / "Levels" / "ClockworkCarnival" / "ClockworkCarnival.gltf")


if __name__ == "__main__":
    main()
