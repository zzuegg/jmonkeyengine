"""Builds the pieces of Lantern Harbor: houses, decks on piles, stands, the lighthouse, boats, instruments, creatures.

Usage: python harbor_props.py <resources directory of the platformer>
Functions return lists of (material, Part). Doors and fronts look south (-Y), which is +Z in the game: the direction
that a marker without a turn faces.
"""
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve()
sys.path[:0] = [str(HERE.parents[1] / "mango-cove"), str(HERE.parents[3] / "shared" / "assets-src" / "nature")]
from artlib import (Part, bake_ao, box, grid_faces, icosphere, join, rot_axis, rot_z, smooth_normals, tube,  # noqa: E402
                    unit, write_model)
import artlib  # noqa: E402
from cove_props import BRASS, GLASS, ROPE, SAIL, STONE, WOOD, beam, finish, lathe, rope, rough_stone, sagging  # noqa: E402

DARK, WINDOW, PLASTER, STRIPE = "Harbor/DarkWood", "Harbor/Window", "Harbor/Plaster", "Harbor/Stripe"
MIRROR, LENS, MIST, NET = "Harbor/Mirror", "Harbor/Lens", "Harbor/Mist", "Harbor/Net"
TOY = "ToyBox/"
FUR, WING, EYE = "Harbor/MothFur", "Harbor/MothWing", "Harbor/MothEye"
ROOFS = {"Teal": "Harbor/RoofTeal", "Coral": "Harbor/RoofCoral", "Ochre": "Harbor/RoofOchre", "Indigo": "Harbor/RoofIndigo"}
artlib.TANGENT_MATERIALS.update([DARK, *ROOFS.values()])
X, Y, Z = np.eye(3)


def tail(base, direction, size, radius=0.09):
    """A curled monkey tail, the sign of the harbor: it ends every ridge and holds every lantern stand."""
    d = unit(direction)
    t = np.linspace(0, 1, 34)
    angle = t ** 1.15 * 2 * np.pi * 1.35
    curl = 0.42 * size * (1 - 0.72 * t)
    center = np.array([0.35 * size, 0.62 * size])
    along = center[0] + np.sin(angle) * curl
    up = center[1] - np.cos(angle) * curl
    start = np.linspace(0, 1, 7)[:-1, None]
    first = np.array([along[0], up[0]])
    lead = np.array([0, -0.1 * size]) * (1 - start) + first * start
    line = np.vstack([lead, np.column_stack([along, up])])
    path = np.asarray(base) + line[:, :1] * d + line[:, 1:] * Z
    r = radius * np.interp(np.linspace(0, 1, len(path)), [0, 0.7, 1], [1, 0.75, 0.35])
    return tube(path, r, 9)


def swoop(t):
    """The curve of a roof from the ridge (0) to the eaves (1): steep at the top, almost flat below."""
    return 1 - np.clip(1 - np.asarray(t, float), 0, None) ** 1.7


def roof(length, half, low, high, rng, material):
    """A saddle roof along Y, of single shingles in curved rows. Returns shingles, beams and tails."""
    rows = max(6, int(half * 3.4))
    shingles, wood = [], []

    def surface(s, y, t):
        lift = 0.42 * (2 * y / length) ** 4 * (0.4 + 0.6 * t) + 0.30 * (2 * y / length) ** 2 * (1 - t)
        return np.array([s * half * t, y, high - (high - low) * swoop(t) + lift])
    for s in (-1, 1):
        # A closed board under the shingles, which is what a player stands on
        t, y = np.linspace(0, 1, 9), np.linspace(-length / 2, length / 2, 11)
        top = np.array([[surface(s, b, a) for b in y] for a in t])
        for dz, flip in ((-0.08, s > 0), (-0.16, s < 0)):
            face = Part((top + [0, 0, dz]).reshape(-1, 3), grid_faces(9, 11)[:, ::-1 if flip else 1],
                        (top[..., [1, 0]] * 0.62).reshape(-1, 2))
            wood.append(face)
        for i in range(rows):
            t0, t1 = i / rows, min(1.03, (i + 1.35) / rows)
            n = int(length / 0.42)
            for k in range(n):
                y0 = -length / 2 + (k + (i % 2) * 0.5) * length / n
                y1 = min(y0 + length / n * 0.96, length / 2)
                if y1 - y0 < 0.1:
                    continue
                wide = rng.uniform(-0.03, 0.03) / rows * 3
                quad = [surface(s, y0, t0) + [0, 0, 0.0], surface(s, y1, t0), surface(s, y1, t1 + wide), surface(s, y0, t1 + wide)]
                out = unit(np.cross(quad[1] - quad[0], quad[3] - quad[0])) * -s
                lift = [0.005, 0.005, 0.06, 0.06]
                q = np.array([p + out * h for p, h in zip(quad, lift)])
                lower = q[[3, 2]] - out * 0.055
                pos = np.vstack([q, q[[3, 2]], lower])
                tri = np.array([(0, 3, 2), (0, 2, 1), (4, 6, 7), (4, 7, 5)])
                u, v = rng.integers(8) / 8, rng.random()
                uv = np.array([(0, 0), (0.22, 0), (0.22, 0.3), (0, 0.3), (0, 0.3), (0.22, 0.3), (0, 0.34), (0.22, 0.34)]) + [u, v]
                shingle = Part(pos, tri if s > 0 else tri[:, ::-1], uv)
                shingles.append(shingle.with_color(b=rng.random()))
    ridge = [surface(1, y, 0) + [0, 0, 0.06] for y in np.linspace(-length / 2 - 0.1, length / 2 + 0.1, 11)]
    wood.append(tube(ridge, 0.10, 8, (1, 0.6)))
    for end in (-1, 1):
        for s in (-1, 1):
            edge = [surface(s, end * length / 2, t) + [0, 0, -0.06] for t in np.linspace(0, 1.0, 9)]
            wood.append(tube(edge, 0.075, 7, (1, 0.6)))
        wood.append(tail(surface(1, end * length / 2, 0) + [0, 0, 0.05], end * Y, 0.85))
    return [(material, shingles), (DARK, wood)]


def window(at, turn, radius, rng, shutters=None):
    """A round window with a paper pane. Returns the pane, the frame and the shutters."""
    a = np.linspace(0, 2 * np.pi, 25)
    ring = np.column_stack([np.cos(a) * radius, 0 * a, np.sin(a) * radius])
    pane = Part(np.vstack([[0, -0.02, 0], ring[:-1] + [0, -0.02, 0]]),
                np.array([(0, k + 1, (k + 1) % 24 + 1) for k in range(24)]), np.vstack([[0.5, 0.5], ring[:-1][:, [0, 2]] / radius / 2 + 0.5]))
    pane.normal[:] = [0, -1, 0]
    frame = [tube(ring + [0, -0.04, 0], 0.07, 7, (1, 0.6), cap=False),
             beam((-radius, -0.05, 0), (radius, -0.05, 0), 0.05, 0.05, rng, 0), beam((0, -0.05, -radius), (0, -0.05, radius), 0.05, 0.05, rng, 0)]
    paint = []
    if shutters:
        for s in (-1, 1):
            for k in range(3):
                x = s * (radius + 0.16 + k * 0.17)
                h = radius * (1.0 - 0.12 * k)
                paint.append(beam((x, -0.05, -h), (x, -0.05, h), 0.16, 0.05, rng, 0.012))
    r = rot_z(turn)
    return pane.moved(at, r), [p.moved(at, r) for p in frame], [p.moved(at, r) for p in paint]


def walls(width, depth, height, rng):
    """Upright boards between posts."""
    boards, frame = [], []
    for turn, w, d in ((0, width, depth), (np.pi / 2, depth, width), (np.pi, width, depth), (-np.pi / 2, depth, width)):
        n = int(w / 0.36)
        r = rot_z(turn)
        for k in range(n):
            x = -w / 2 + (k + 0.5) * w / n
            out = -d / 2 + rng.uniform(-0.012, 0.012)
            boards.append(beam((0, 0, 0), (0, 0, height), w / n * 0.97, 0.10, rng, 0.012).moved(r @ [x, out, 0], r))
        frame.append(beam(r @ [-w / 2, -d / 2 - 0.04, height - 0.1], r @ [w / 2, -d / 2 - 0.04, height - 0.1], 0.16, 0.2, rng, 0.02))
        frame.append(beam(r @ [-w / 2, -d / 2 - 0.04, 0.1], r @ [w / 2, -d / 2 - 0.04, 0.1], 0.16, 0.2, rng, 0.02))
        frame.append(beam(r @ [-w / 2, -d / 2, 0], r @ [-w / 2, -d / 2, height + 0.05], 0.22, 0.22, rng, 0.03))
    # what shows between the boards
    frame.append(box((width - 0.08, depth - 0.08, height), (0, 0, height / 2), 0))
    return boards, frame


def gable(width, depth, height, high, rng):
    """Boards that fill the triangle below the roof on both ends. Their tops follow the curve of the roof."""
    boards = []
    n = int(width / 0.36)
    for end in (-1, 1):
        for k in range(2 * n):  # the second row covers the gaps of the first
            back, k = divmod(k, n)
            x = -width / 2 + (np.array([0, 0.25, 0.5, 0.75, 1]) + k) * width / n
            top = high - (high - height + 0.02) * swoop(np.minimum(1, np.abs(x) / (width / 2 + 0.75))) - 0.06
            y = end * (depth / 2 + (0.02 if back else 0.05 + rng.uniform(-0.012, 0.012)))
            pos = np.vstack([np.column_stack([x, 0 * x + y, 0 * x + height - 0.05]), np.column_stack([x, 0 * x + y, np.maximum(top, height - 0.04)])])
            uv = np.column_stack([(pos[:, 0] - x[0]) * 0.62 + rng.integers(4) / 4 + 0.02, pos[:, 2] * 0.62 + rng.random()])
            tri = grid_faces(2, 5)
            boards.append(Part(pos, tri if end < 0 else tri[:, ::-1], uv).with_color(b=rng.random()))
    return boards


def house(width, depth, height, color, rng, storeys=1, porch=True):
    """A house on the ground, front to the south, with its windows as a group of their own."""
    boards, frame, panes, paint, brass, straw = [], [], [], [], [], []
    total = height * storeys
    for s in range(storeys):
        inset = 0.0 if s == 0 else 0.35
        b, f = walls(width - 2 * inset, depth - 2 * inset, height, rng)
        boards += [p.moved((0, 0, s * height)) for p in b]
        frame += [p.moved((0, 0, s * height)) for p in f]
        w, d = width / 2 - inset + 0.05, depth / 2 - inset + 0.05
        z = s * height + height * 0.56
        spots = [((0, d, z), np.pi), ((w, 0, z), np.pi / 2), ((-w, 0, z), -np.pi / 2)]
        spots += [((width * 0.27, -d, z), 0)] if s == 0 else [((0, -d, z), 0)]
        for at, turn in spots:
            pane, wood, shutter = window(at, turn, 0.42 if s == 0 else 0.5, rng, True)
            panes.append(pane)
            frame += wood
            paint += shutter
    if storeys > 1:  # a skirt of planks where the upper floor steps back
        for turn, w, d in ((0, width, depth), (np.pi / 2, depth, width), (np.pi, width, depth), (-np.pi / 2, depth, width)):
            r = rot_z(turn)
            frame.append(beam(r @ [-w / 2 - 0.1, -d / 2 + 0.12, height + 0.05], r @ [w / 2 + 0.1, -d / 2 + 0.12, height + 0.05], 0.55, 0.12, rng, 0.02))
    # The door: an arch of planks with a brass knob
    x = -width * 0.22
    for k in range(4):
        h = 1.75 + (0.12 if k in (1, 2) else 0)
        paint.append(beam((x - 0.33 + k * 0.22, -depth / 2 - 0.06, 0.05), (x - 0.33 + k * 0.22, -depth / 2 - 0.06, h), 0.21, 0.08, rng, 0.012))
    a = np.linspace(0, np.pi, 33)
    arch = np.vstack([[x + 0.52, 0], np.column_stack([x + 0.52 * np.cos(a), 1.6 + 0.42 * np.sin(a)]), [x - 0.52, 0]])
    frame.append(tube(np.column_stack([arch[:, 0], 0 * arch[:, 0] - depth / 2 - 0.08, arch[:, 1]]), 0.07, 7, (1, 0.6)))
    brass.append(icosphere(1, 0.055).moved((x + 0.24, -depth / 2 - 0.13, 0.95)))
    half = width / 2 + 0.75
    high = total + width * 0.42
    top = roof(depth + 1.3, half, total - 0.02, high, rng, ROOFS[color])
    boards += gable(width - (0.7 if storeys > 1 else 0), depth - (0.7 if storeys > 1 else 0), total, high, rng)
    pane, wood, _ = window((0, -depth / 2 - 0.06 + (0.35 if storeys > 1 else 0), total + width * 0.11), 0, 0.26, rng)
    panes.append(pane)
    frame += wood
    if porch:  # a small roof over the door, on two crooked posts
        for s in (-1, 1):
            frame.append(beam((x + s * 0.8, -depth / 2 - 1.15, 0), (x + s * 0.72, -depth / 2 - 1.05, 2.15), 0.13, 0.13, rng, 0.02))
        for k in range(7):
            u = -1.05 + k * 0.35
            straw.append(beam((x + u, -depth / 2 - 0.02, 2.62), (x + u, -depth / 2 - 1.5, 2.12 + 0.04 * (k % 2)), 0.36, 0.07, rng, 0.015))
        frame.append(beam((x - 1.1, -depth / 2 - 1.05, 2.18), (x + 1.1, -depth / 2 - 1.05, 2.18), 0.12, 0.12, rng, 0.02))
    # A chimney of clay pots
    pots = [lathe([(0.0, 0), (0.2, 0), (0.24, 0.25), (0.2, 0.5), (0.25, 0.55), (0.0, 0.56)], 12)
            .moved((half * 0.42, depth * 0.22, high - (high - total) * swoop(0.42) - 0.2 + 0.5 * k)) for k in range(3)]
    groups = [(WOOD, boards), top[0], (DARK, frame + top[1][1]), (ROOFS[color], paint + straw), (BRASS, brass), (STRIPE, pots), (WINDOW, panes)]
    merged = {}
    for m, p in groups:
        merged.setdefault(m, []).extend(p)
    return finish(list(merged.items()), 0.0, rays=14)


def split_windows(name, parts):
    """The windows are a node of their own, so that the game can light them."""
    return [(name, True, [p for p in parts if p[0] != WINDOW]), ("Windows", False, [p for p in parts if p[0] == WINDOW])]


def pile(x, y, top, rng, radius=0.17, bottom=-9.0, collar=True):
    lean = rng.uniform(-0.08, 0.08, 2)
    post = tube([[x + lean[0], y + lean[1], bottom], [x, y, top - 0.04], [x, y, top]], [radius * 1.15, radius, radius * 0.85], 9, (1, 0.6))
    out = [(DARK, [post])]
    if collar:
        out.append((ROPE, [tube([[x + np.cos(a) * radius * 1.1, y + np.sin(a) * radius * 1.1, top - 0.35 + 0.05 * k]
                                 for k in range(4) for a in np.linspace(0, 2 * np.pi, 9)[:-1]], 0.028, 5, cap=False)]))
    return out


def merged(groups):
    out = {}
    for m, p in groups:
        out.setdefault(m, []).extend(p)
    return [(m, p) for m, p in out.items()]


def deck(x0, y0, x1, y1, rng, rails=(), step=5.0, bottom=-9.0, bake=True):
    """A floor of planks on piles, its top at height 0. rails is a list of (from, to) along the edge."""
    wood, groups = [], []
    n = int(round((y1 - y0) / 0.42))
    for i in range(n):
        y = y0 + (i + 0.5) * (y1 - y0) / n
        cuts = [x0]
        while cuts[-1] < x1:
            cuts.append(min(x1, cuts[-1] + rng.uniform(3.2, 6.0)))
            if x1 - cuts[-1] < 1.4:
                cuts[-1] = x1
        for a, b in zip(cuts, cuts[1:]):
            dz = rng.uniform(-0.02, 0.0)
            over = [rng.uniform(0, 0.12) if e in (x0, x1) else -0.004 for e in (a, b)]
            wood.append(beam((a - over[0], y, dz - 0.06), (b + over[1], y, dz - 0.06), (y1 - y0) / n * 0.96, 0.12, rng, 0.014))
    dark = []
    xs = np.linspace(x0 + 0.6, x1 - 0.6, max(2, int(round((x1 - x0) / step)) + 1))
    ys = np.linspace(y0 + 0.6, y1 - 0.6, max(2, int(round((y1 - y0) / step)) + 1))
    for x in xs:
        dark.append(beam((x, y0 + 0.1, -0.27), (x, y1 - 0.1, -0.27), 0.26, 0.3, rng, 0.03))
        for y in ys:
            groups += pile(x, y, -0.13, rng, bottom=bottom, collar=y in (ys[0], ys[-1]) or x in (xs[0], xs[-1]))
    for x, y in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):  # corner posts stick out, for ropes and gulls
        groups += pile(x, y, 0.75, rng, 0.19, bottom)
    groups += [(WOOD, wood), (DARK, dark)]
    for a, b in rails:
        groups += railing(a, b, rng)
    return finish(merged(groups), rays=10) if bake else merged(groups)


def railing(a, b, rng):
    a, b = np.append(np.asarray(a, float), 0), np.append(np.asarray(b, float), 0)
    n = max(1, int(round(np.linalg.norm(b - a) / 2.0)))
    posts = [a + (b - a) * k / n for k in range(n + 1)]
    wood = [beam(p - [0, 0, 0.2], p + [0, 0, 0.95 + rng.uniform(-0.05, 0.05)], 0.13, 0.13, rng, 0.025) for p in posts]
    ropes = [rope(sagging(p + [0, 0, z], q + [0, 0, z], s, 7), 0.028) for p, q in zip(posts, posts[1:]) for z, s in ((0.85, 0.10), (0.45, 0.12))]
    return [(DARK, wood), (ROPE, ropes)]


def ramp(length, drop, width, rng):
    """A slipway that runs from the origin to the south and down into the water, so that swimmers get out."""
    d = np.array([0, -length, -drop])
    n = int(length / 0.42)
    wood = []
    for k in range(n):
        p = d * (k + 0.5) / n - [0, 0, 0.07]
        side = X * width / 2
        plank = beam(p - side, p + side, 0.40, 0.12, rng, 0.014)
        wood.append(plank.moved(p, rot_axis(X, np.arctan2(drop, length))).moved(-(rot_axis(X, np.arctan2(drop, length)) @ p)))
        if k % 2:
            wood.append(beam(p - side * 0.8 + [0, 0, 0.09], p + side * 0.8 + [0, 0, 0.09], 0.08, 0.07, rng, 0))
    dark = [beam((s * width * 0.42, 0, -0.25), d + [s * width * 0.42, 0, -0.25], 0.2, 0.2, rng, 0.03) for s in (-1, 1)]
    return finish([(WOOD, wood), (DARK, dark)], rays=10)


def plank(rng):
    """One piece of a pier: two boards on a beam, 1 m long. It sleeps in the water until light wakes it."""
    wood = [beam((-1.3, y, -0.07), (1.3, y, -0.07), 0.46, 0.14, rng, 0.02) for y in (-0.245, 0.245)]
    dark = [beam((x, -0.46, -0.24), (x, 0.46, -0.24), 0.17, 0.2, rng, 0.02) for x in (-0.95, 0.95)]
    ropes = [tube([[x, -0.3, 0.012], [x, 0.3, 0.012]], 0.03, 5) for x in (-0.95, 0.95)]
    return finish([(WOOD, wood + dark), (ROPE, ropes)])  # there are so many that every material counts


def stand(rng):
    """A stone foot and a brass bowl that three curled tails hold. The lantern sits at 1.25 m."""
    stone = [lathe([(0.0, -0.3), (0.46, -0.3), (0.46, 0.06), (0.40, 0.12), (0.34, 0.14), (0.30, 0.22), (0.20, 0.30), (0.17, 0.55),
                    (0.20, 0.66), (0.0, 0.68)], 24)]
    brass = [lathe([(0.0, 0.62), (0.10, 0.62), (0.13, 0.70), (0.25, 0.76), (0.32, 0.84), (0.335, 0.90), (0.31, 0.90), (0.24, 0.83), (0.0, 0.82)], 28),
             lathe([(0.19, 0.50), (0.215, 0.52), (0.215, 0.56), (0.19, 0.58)], 24)]
    for k in range(3):
        d = rot_z(k * 2 * np.pi / 3 + np.pi / 2) @ X
        brass.append(tail(d * 0.16 + [0, 0, 0.36], d, 0.42, 0.038))
    stone[0] = rough_stone(stone[0], rng, 0.012)
    return finish([(STONE, stone), (BRASS, brass)], 0.0)


def rack(rng):
    """A shrine with a small roof, where lanterns that came home appear."""
    out = stand(rng)
    dark = [beam((s * 0.85, 0.35, -0.2), (s * 0.75, 0.35, 2.35), 0.16, 0.16, rng, 0.03) for s in (-1, 1)]
    dark += [beam((-1.1, 0.35, 2.2), (1.1, 0.35, 2.2), 0.14, 0.16, rng, 0.02)]
    top = [(m, [p.moved((0, 0.35, 0), rot_z(np.pi / 2)) for p in ps]) for m, ps in roof(2.6, 0.95, 2.3, 3.0, rng, ROOFS["Coral"])]
    return finish(merged([(m, [p]) for m, p in out] + [(DARK, dark)] + top), 0.0)


def beacon(rng):
    """The old lantern of the harbor: as tall as a house, on a round pedestal of steps, held by a ring of tails."""
    stone = [lathe([(0.0, -0.4), (2.9, -0.4), (2.9, 0.26), (2.84, 0.32), (2.3, 0.32), (2.3, 0.60), (2.24, 0.66), (1.7, 0.66), (1.7, 0.94), (1.62, 1.0), (0.0, 1.0)], 40),
             lathe([(0.0, 0.9), (0.8, 0.9), (0.72, 1.2), (0.55, 1.5), (0.62, 1.8), (0.0, 1.85)], 28)]
    brass, glass = [], []
    from cove_props import lantern
    for m, p in lantern():
        (brass if m == BRASS else glass).append(p.moved((0, 0, 3.5), None, 3.9))
    for k in range(6):
        d = rot_z(k * np.pi / 3) @ X
        brass.append(tail(d * 0.45 + [0, 0, 1.45], d, 1.25, 0.09))
    return finish([(STONE, [rough_stone(s, rng, 0.015) for s in stone]), (BRASS, brass)], 0.0) + [(GLASS, join(glass))]


def keeper(rng):
    """The lever of the lighthouse, with a small lighthouse on top that shows what it does."""
    dark = [beam((0, 0, -0.1), (0, 0, 1.0), 0.18, 0.18, rng, 0.03), beam((0.09, 0, 0.85), (0.42, -0.1, 1.25), 0.05, 0.05, rng, 0.01)]
    brass = [icosphere(2, 0.07).moved((0.44, -0.1, 1.28)), lathe([(0.0, 0.98), (0.2, 0.98), (0.2, 1.03), (0.0, 1.03)], 20)]
    bands = [lathe([(0.12 - 0.012 * k, 1.03 + 0.11 * k), (0.108 - 0.012 * k, 1.14 + 0.11 * k)], 16) for k in range(4)]
    top = [lathe([(0.0, 1.62), (0.10, 1.62), (0.0, 1.74)], 16), lathe([(0.0, 1.47), (0.11, 1.47), (0.11, 1.49), (0.0, 1.49)], 16)]
    return finish([(DARK, dark), (BRASS, brass), (PLASTER, bands[::2]), (STRIPE, bands[1::2] + top)], 0.0), [(WINDOW, lathe([(0.055, 1.49), (0.07, 1.55), (0.055, 1.62)], 14))]


def toy_chest(rng):
    """The way to the Toy Box: a painted chest of toys. The lid is a node of its own and turns on the hinge at its back."""
    half, deep, high = 0.85, 0.5, 0.72
    dark = [beam((x, y, 0.0), (x, y, high), 0.12, 0.12, rng, 0.02) for x in (-half, half) for y in (-deep, deep)]
    dark += [beam((-half, y, z), (half, y, z), 0.09, 0.09, rng, 0.015) for y in (-deep, deep) for z in (0.06, high - 0.05)]
    dark += [beam((x, -deep, z), (x, deep, z), 0.09, 0.09, rng, 0.015) for x in (-half, half) for z in (0.06, high - 0.05)]
    red = [box((2 * half, 0.05, high - 0.05), (0, y, high / 2), 0.01, 1) for y in (-deep, deep)]
    red += [box((0.05, 2 * deep, high - 0.05), (x, 0, high / 2), 0.01, 1) for x in (-half, half)]
    red.append(box((2 * half, 2 * deep, 0.05), (0, 0, 0.05), 0.01, 1))
    # A row of painted diamonds on the front
    yellow = [box((0.2, 0.03, 0.2), (0, 0, 0), 0.008, 1).moved((x, -deep - 0.025, high / 2), rot_axis(Y, np.pi / 4)) for x in (-0.5, 0.5)]
    blue = [icosphere(3, 0.27).moved((-0.42, 0.08, 0.60))]
    white = [tube(np.column_stack([np.cos(a) * 0.272, 0 * a, np.sin(a) * 0.272]) @ rot_axis(X, 0.5).T + [-0.42, 0.08, 0.60], 0.022, 6, cap=False)
             for a in [np.linspace(0, 2 * np.pi, 29)]]
    yellow.append(box((0.32, 0.32, 0.32), (0, 0, 0), 0.03, 2).moved((0.08, 0.12, 0.58), rot_z(0.5) @ rot_axis(X, 0.35)))
    green = [box((0.28, 0.28, 0.28), (0, 0, 0), 0.03, 2).moved((0.50, -0.05, 0.60), rot_z(-0.4) @ rot_axis(Y, 0.4))]
    brass = [box((0.24, 0.05, 0.16), (0, -deep - 0.045, high - 0.10), 0.015, 1)]
    chest = finish([(DARK, dark), (TOY + "Red", red), (TOY + "Yellow", yellow), (TOY + "Blue", blue), (TOY + "White", white),
                    (TOY + "Green", green), (BRASS, brass)], 0.0)
    a = np.linspace(0, np.pi, 33)
    arch = np.column_stack([np.cos(a) * (deep + 0.03), np.sin(a) * 0.36])

    def bow(x0, x1, grow, thick):
        """A piece of the round lid between two places along the chest."""
        outer, inner = arch * (1 + grow), arch * (1 + grow - thick)
        ring = np.vstack([outer, inner[::-1]])
        n = len(ring)
        pos = np.vstack([np.column_stack([np.full(n, x), ring[:, 0], ring[:, 1] + high]) for x in (x0, x1)])
        tri = [t for k in range(n) for t in ((k, (k + 1) % n, k + n), ((k + 1) % n, (k + 1) % n + n, k + n))]
        m = len(arch)
        for k in range(m - 1):
            near, far = (k, k + 1, n - 2 - k, n - 1 - k), (k + n, k + 1 + n, 2 * n - 2 - k, 2 * n - 1 - k)
            tri += [(near[0], near[2], near[1]), (near[0], near[3], near[2]), (far[0], far[1], far[2]), (far[0], far[2], far[3])]
        pos = pos[np.array(tri).ravel()]
        uv = np.column_stack([pos[:, 0], pos[:, 1] + pos[:, 2]]) * 0.62
        flat = Part(pos, np.arange(3 * len(tri)).reshape(-1, 3), uv)  # every face with a normal of its own
        middle = np.array([(x0 + x1) / 2, 0, high])
        out = ((flat.pos[flat.tri].mean(1) - middle) * np.cross(flat.pos[flat.tri[:, 1]] - flat.pos[flat.tri[:, 0]],
                                                               flat.pos[flat.tri[:, 2]] - flat.pos[flat.tri[:, 0]])).sum(1).mean()
        return flat if out > 0 else Part(flat.pos, flat.tri[:, ::-1])
    lid = finish([(TOY + "Blue", [bow(-half, half, 0.0, 0.10)]), (DARK, [bow(x - 0.07, x + 0.07, 0.05, 0.12) for x in (-half, 0.0, half)]),
                  (BRASS, [box((0.18, 0.05, 0.16), (0, -deep - 0.06, high + 0.04), 0.015, 1)])], None)
    return [("Chest", True, chest), ("Lid", False, lid),
            ("Glow", False, [(WINDOW, box((2 * half - 0.12, 2 * deep - 0.12, 0.02), (0, 0, 0.36), 0, 1))])]


def mirror(rng):
    """A round mirror on a turntable. The dish is a node of its own and looks to the south."""
    foot = finish([(STONE, [rough_stone(lathe([(0.0, -0.3), (0.62, -0.3), (0.62, 0.1), (0.55, 0.16), (0.0, 0.18)], 24), rng, 0.01)])], 0.0)
    brass, dark = [], []
    a = np.linspace(0, 2 * np.pi, 33)
    brass.append(tube(np.column_stack([np.cos(a) * 0.86, 0.02 * a * 0, np.sin(a) * 0.86 + 1.55]), 0.055, 8, cap=False))
    half = np.linspace(-0.15 * np.pi, 1.15 * np.pi, 19) + np.pi
    dark.append(tube(np.column_stack([np.cos(half) * 1.03, 0 * half, np.sin(half) * 1.03 + 1.55]), 0.06, 8))
    dark.append(tube([[0, 0, 0.15], [0, 0, 0.56]], 0.11, 10))
    for s in (-1, 1):
        brass.append(tube([[s * 0.84, 0, 1.55], [s * 1.12, 0, 1.55]], 0.05, 8))
    brass.append(tail((0, 0.0, 2.42), -Y, 0.36, 0.035))
    r = np.linspace(0.84, 0, 9)
    front = lathe(np.column_stack([r, 0.13 * (1 - (r / 0.84) ** 2)]), 32)          # hollow side
    back = lathe(np.column_stack([r[::-1], 0.13 * (1 - (r[::-1] / 0.84) ** 2) + 0.035]), 32)
    glass, shell = [], []
    for p, bag, side in ((front, glass, -1), (back, shell, 1)):
        q = p.moved((0, 0, 0), rot_axis(X, -np.pi / 2))
        if (q.normal[:, 1].mean() > 0) != (side > 0):
            q = Part(q.pos, q.tri[:, ::-1], q.uv)
        bag.append(q.moved((0, 0, 1.55)))
    dish = finish([(BRASS, brass + shell), (DARK, dark)], 0.0) + [(MIRROR, join(glass))]
    return [("Foot", True, foot), ("Dish", False, dish)]


def lighthouse(rng):
    """Banded tower, 19 m to its gallery, whose steps wind around the outside. Origin on the rock at its middle."""
    height, r0, r1 = 19.0, 3.3, 2.1
    plaster, stripe, wood, brass, dark, panes = [], [], [], [], [], []

    def radius(z):
        return r0 + (r1 - r0) * (z / height) ** 0.8
    bands = 8
    for k in range(bands):
        z = np.linspace(k, k + 1, 7) * height / bands
        ring = lathe(np.column_stack([radius(z), z]), 40)
        (plaster if k % 2 == 0 else stripe).append(ring)
    plaster.append(lathe([(0.0, -1), (r0 + 0.5, -1), (r0 + 0.5, 0.12), (r0 + 0.4, 0.2), (r0, 0.22)], 40))
    for k, (turn, z) in enumerate(((0.3, 4.2), (2.4, 8.0), (4.5, 12.0), (0.9, 15.6))):
        d = rot_z(turn) @ -Y
        pane, frame, _ = window(d * (radius(z) + 0.02) + [0, 0, z], turn, 0.42, rng)
        panes.append(pane)
        dark += frame
    # Steps, from the south side up to the gallery
    turns, n = 3.0, int(height / 0.27)
    angle = -np.pi / 2 + 0.35
    line = []
    for i in range(n):
        z = (i + 1) * height / n
        a = angle + turns * 2 * np.pi * (i + 1) / n
        d = np.array([np.cos(a), np.sin(a), 0])
        side = np.array([-d[1], d[0], 0])
        r = radius(z)
        wood.append(box((1.75, 1.12, 0.13), bevel=0.02, segments=1, uv_scale=0.62, uv_offset=(rng.integers(4) / 4, rng.random()), grain=0)
                    .moved(d * (r + 0.75) + [0, 0, z - 0.065], np.stack([d, side, Z], 1)).with_color(b=rng.random()))
        if i % 2 == 0:
            dark.append(beam(d * (r - 0.1) + [0, 0, z - 1.0], d * (r + 1.45) + [0, 0, z - 0.16], 0.12, 0.12, rng, 0.02))
        if i % 3 == 0 and i < n - 6:
            p = d * (r + 1.55) + [0, 0, z]
            dark.append(beam(p - [0, 0, 0.2], p + [0, 0, 0.95], 0.10, 0.10, rng, 0.02))
            line.append(p + [0, 0, 0.88])
    ropes = [rope(sagging(a, b, 0.08, 5), 0.028) for a, b in zip(line, line[1:])]
    # The gallery, with a gap where the steps arrive
    end = angle + turns * 2 * np.pi
    outer = r1 + 2.1
    ring = 44
    for k in range(ring):
        a = 2 * np.pi * (k + 0.5) / ring
        ahead = (a - end + np.pi) % (2 * np.pi) - np.pi
        if -2.1 < ahead < -0.02:
            continue
        d = np.array([np.cos(a), np.sin(a), 0])
        wood.append(beam(d * (r1 - 0.2) + [0, 0, height - 0.06], d * outer + [0, 0, height - 0.06], 2 * np.pi * outer / ring * 0.94, 0.12, rng, 0.015))
        if k % 4 == 0 and not -2.9 < ahead < 0:
            dark.append(beam(d * (r1 - 0.1) + [0, 0, height - 1.5], d * (outer - 0.3) + [0, 0, height - 0.2], 0.16, 0.16, rng, 0.03))
    posts = [end + 0.1 + (2 * np.pi - 2.25) * k / 11 for k in range(12)]
    at = [np.array([np.cos(a) * (outer - 0.12), np.sin(a) * (outer - 0.12), height]) for a in posts]
    for p in at:
        dark.append(beam(p - [0, 0, 0.2], p + [0, 0, 1.0], 0.11, 0.11, rng, 0.02))
    ropes += [rope(sagging(a + [0, 0, z], b + [0, 0, z], 0.07, 5), 0.028) for a, b in zip(at, at[1:]) for z in (0.9, 0.5)]
    # The lamp room: eight posts, glass between them and a round roof with a tail on top
    stripe.append(lathe([(0.0, height - 0.1), (1.75, height - 0.1), (1.75, height + 0.55), (1.6, height + 0.62), (0.0, height + 0.62)], 40))
    for k in range(8):
        a = k * np.pi / 4 + np.pi / 8
        d = np.array([np.cos(a), np.sin(a), 0]) * 1.55
        brass.append(tube([d + [0, 0, height + 0.55], d + [0, 0, height + 3.0]], 0.06, 8))
    brass += [lathe([(1.48, height + z), (1.62, height + z), (1.62, height + z + 0.09), (1.48, height + z + 0.09)], 40) for z in (0.62, 1.8, 2.92)]
    stripe.append(lathe([(0.0, height + 2.95), (1.95, height + 2.95), (2.05, height + 3.05), (1.75, height + 3.5), (1.1, height + 4.05), (0.35, height + 4.35),
                         (0.22, height + 4.6), (0.0, height + 4.65)], 40))
    brass.append(tail((0, 0, height + 4.55), X, 1.1, 0.08))
    parts = finish([(PLASTER, plaster), (STRIPE, stripe), (WOOD, wood), (DARK, dark), (BRASS, brass), (ROPE, ropes)], rays=10)
    lens = [lathe([(0.0, height + 0.62), (0.34, height + 0.62), (0.40, height + 0.8)] +
                  [(0.62 + 0.16 * np.sin(np.pi * (z - 0.9) / 1.6) + 0.05 * (i % 2), height + z) for i, z in enumerate(np.linspace(0.9, 2.5, 17))] +
                  [(0.40, height + 2.62), (0.0, height + 2.7)], 28)]
    return [("Tower", True, parts), ("Windows", False, [(WINDOW, join(panes))]), ("Lens", False, [(LENS, join(lens))])]


def hull(length, beam_width, depth, rng, high_bow=0.7):
    """Clinker planks from bow to stern along Y, with the bow to the south."""
    n, wood, dark = 17, [], []
    s = np.linspace(-1, 1, n)

    def rib(i, u):  # u from the keel (0) to the rim (1)
        w = beam_width / 2 * (1 - abs(s[i]) ** (2.2 if s[i] < 0 else 3.5)) ** 0.75 + 0.03
        rise = high_bow * max(0, -s[i]) ** 2.5 + 0.25 * max(0, s[i]) ** 3
        return np.array([w * np.sin(u * np.pi / 2) ** 0.8, s[i] * length / 2 * (1 + 0.06 * u), -depth * (1 - u ** 1.6) + rise * (0.35 + 0.65 * u)])
    for side in (-1, 1):
        rows = 6
        for k in range(rows):
            u0, u1 = k / rows, (k + 1.15) / rows
            out0 = np.array([rib(i, u0) for i in range(n)]) * [side, 1, 1]
            out1 = np.array([rib(i, min(u1, 1.0)) for i in range(n)]) * [side, 1, 1]
            for shift, flip in ((0.03, side < 0), (-0.03, side > 0)):
                a, b = out0 + [side * shift * 0.4, 0, 0], out1 + [side * shift * 1.6, 0, 0]
                pos = np.stack([a, b])
                uv = np.stack([np.stack([np.full(n, 0.25 * k), out0[:, 1] * 0.4], 1), np.stack([np.full(n, 0.25 * k + 0.22), out0[:, 1] * 0.4], 1)])
                wood.append(Part(pos.reshape(-1, 3), grid_faces(2, n)[:, ::-1 if flip else 1], uv.reshape(-1, 2)).with_color(b=rng.random()))
        rim = np.array([rib(i, 1) for i in range(n)]) * [side, 1, 1]
        dark.append(tube(rim, 0.05, 7, (1, 0.6)))
    keel = np.array([rib(i, 0) * [0, 1, 1] for i in range(n)])
    dark.append(tube(keel, 0.07, 7, (1, 0.6)))
    dark.append(tail(keel[0] + [0, 0, 0.3], -Y, 0.7, 0.07))
    return wood, dark, rib


def rowboat(rng):
    wood, dark, _ = hull(3.6, 1.35, 0.55, rng, 0.35)
    for y in (-0.7, 0.4):
        wood.append(beam((-0.6, y, -0.12), (0.6, y, -0.12), 0.3, 0.05, rng, 0.01))
    wood.append(box((0.7, 2.4, 0.05), (0, 0, -0.42), 0.01, 1, 0.62, grain=1))
    dark.append(beam((0.3, -1.1, 0.02), (0.45, 1.3, 0.08), 0.05, 0.05, rng, 0.01))
    return finish([(WOOD, wood), (DARK, dark)])


def ship(rng):
    """The boat to Big Pinch's beach: a deck to stand on, a mast and a furled, patched sail."""
    wood, dark, rib = hull(8.0, 2.9, 1.1, rng, 0.9)
    for k in range(13):
        y = -2.9 + k * 0.48
        w = 2.9 / 2 * (1 - abs(y / 4) ** 3) * 0.93
        wood.append(beam((-w, y, -0.33), (w, y, -0.33), 0.46, 0.1, rng, 0.015))
    dark.append(tube([[0, 0.5, -0.5], [0, 0.55, 5.6]], [0.13, 0.08], 10, (1, 0.6)))
    boom = [[-1.9, 0.42, 4.0], [0, 0.40, 4.25], [1.9, 0.42, 4.0]]
    dark.append(tube(boom, 0.06, 8, (1, 0.6)))
    x = np.linspace(-1.75, 1.75, 19)
    a = np.linspace(0, 2 * np.pi, 13)
    roll = np.array([[(v, 0.40 + np.cos(b) * (0.17 + 0.03 * np.sin(v * 9)), 4.22 - 0.06 * v * v - 0.17 + np.sin(b) * (0.2 + 0.05 * abs(np.sin(v * 3.6)))) for b in a] for v in x])
    sail = Part(roll.reshape(-1, 3), grid_faces(19, 13), np.zeros((19 * 13, 2)))
    if (sail.normal * (sail.pos - [0, 0.4, 4.05]) * [0, 1, 1]).sum() < 0:
        sail = Part(sail.pos, sail.tri[:, ::-1], sail.uv)
    ropes = [rope(sagging((0, 0.55, 5.5), (s * 1.25, y, 0.0), 0.05, 6), 0.02) for s in (-1, 1) for y in (-1.6, 2.2)]
    ropes += [rope([[v, 0.22, 4.25 - 0.06 * v * v], [v, 0.18, 3.95 - 0.06 * v * v], [v, 0.6, 3.9 - 0.06 * v * v], [v, 0.62, 4.2 - 0.06 * v * v]], 0.02, 5) for v in (-1.2, -0.4, 0.4, 1.2)]
    return finish([(WOOD, wood), (DARK, dark), (SAIL, [sail]), (ROPE, ropes)])


def crane(rng):
    dark = [beam((s * 0.9, 0.8, 0), (0, 0, 3.4), 0.2, 0.2, rng, 0.03) for s in (-1, 1)]
    dark += [beam((0, -0.9, 0), (0, 0, 3.4), 0.2, 0.2, rng, 0.03), beam((0, 0.6, 2.9), (0, -3.0, 4.7), 0.18, 0.22, rng, 0.03),
             tail((0, -3.0, 4.7), -Y, 0.5, 0.05)]
    ropes = [rope([[0, -2.9, 4.55], [0, -2.9, 1.7]], 0.025), rope([[0, -2.8, 4.75], [0, 0.55, 3.1]], 0.025)]
    ropes.append(tube(np.column_stack([np.linspace(-0.4, 0.4, 41), 0.25 + 0.17 * np.cos(np.linspace(0, 16 * np.pi, 41)), 1.1 + 0.17 * np.sin(np.linspace(0, 16 * np.pi, 41))]), 0.03, 5))
    wood = [box((0.8, 0.8, 0.8), (0, -2.9, 1.3), 0.04, 1, 0.62)]
    return finish([(DARK, dark), (ROPE, ropes), (WOOD, wood)], 0.0)


def net_rack(rng):
    """Poles with a net that dries, a pattern of cords with holes."""
    dark = [beam((s * 1.5, 0, -0.1), (s * 1.42, 0, 2.2), 0.12, 0.12, rng, 0.02) for s in (-1, 1)] + [tube([[-1.7, 0, 2.1], [1.7, 0, 2.12]], 0.05, 7, (1, 0.6))]
    cords = []
    x, z = np.linspace(-1.35, 1.35, 13), np.linspace(2.08, 0.45, 9)

    def hang(a, b):
        t = (2.08 - b) / 1.63
        return np.array([a * (1 - 0.12 * t), 0.16 * np.sin(a * 3.1 + 1) * t, b - 0.12 * np.cos(a * 2.2) * t])
    for i in range(12):
        for j in range(8):
            for p, q in (((i, j), (i + 1, j + 1)), ((i + 1, j), (i, j + 1))):
                cords.append(tube([hang(x[p[0]], z[p[1]]), hang(x[q[0]], z[q[1]])], 0.012, 3, cap=False))
    floats = [icosphere(1, 0.08).moved(hang(a, 0.42)) for a in x[::2]]
    return finish([(DARK, dark), (ROPE, cords), (STRIPE, floats)], 0.0, rays=8)


def lamp_string(a, b, rng, sag=0.7):
    """Paper lamps on a rope between two points. Returns the rope with caps, and the paper."""
    line = sagging(a, b, sag, 15)
    ropes, paper, dark = [rope(line, 0.018, 5)], [], []
    a = np.linspace(0, np.pi, 13)
    # pressed flat at both ends
    ball = [(0.0, -0.50)] + [(0.05 + 0.155 * np.sin(k), -0.30 - 0.20 * np.cos(k)) for k in a] + [(0.0, -0.10)]
    for k in range(2, 14, 3):
        p = line[k]
        s = rng.uniform(0.85, 1.15)
        paper.append(lathe(ball, 24).moved(p, None, s))
        dark.append(lathe([(0.0, -0.11), (0.095, -0.11), (0.06, -0.05), (0.0, -0.02)], 10).moved(p, None, s))
    return finish([(ROPE, ropes), (DARK, dark)], rays=6), [(WINDOW, join(paper))]


def bandstand(rng):
    """A round stage with a roof on six posts, open to the south, and the podium of the conductor in front of it."""
    wood, dark, ropes = [], [], []
    r = 3.6
    for k in range(18):
        x = -r + (k + 0.5) * 2 * r / 18
        h = np.sqrt(max(r * r - x * x, 0.05))
        wood.append(beam((x, -h, 0.38), (x, h, 0.38), 0.385, 0.12, rng, 0.014))
    stripe = [lathe([(r - 0.15, -0.1), (r - 0.1, 0.33)], 36)]
    for k in range(6):
        a = np.pi / 6 + k * np.pi / 3
        d = np.array([np.cos(a), np.sin(a), 0]) * (r - 0.25)
        dark.append(beam(d, d + [0, 0, 3.4], 0.17, 0.17, rng, 0.03))
    paint = []
    sides = 6
    for k in range(sides):  # six curved roof fields of shingles
        a0, a1 = np.pi / 6 + k * np.pi / 3, np.pi / 6 + (k + 1) * np.pi / 3
        rows = 11
        for i in range(rows):
            t = np.array([i / rows, min(1, (i + 1.3) / rows)])
            rad = 0.15 + 4.25 * t
            z = 5.3 - 1.95 * swoop(t) + np.array([0.0, 0.055])
            n = max(1, int(rad[1] * 2.4))
            for j in range(n):
                f = np.array([j, j + 0.96]) / n
                corner = [[(np.cos(a0) * (1 - g) + np.cos(a1) * g) * q, (np.sin(a0) * (1 - g) + np.sin(a1) * g) * q, h] for q, h in zip(rad, z) for g in f]
                c = np.array(corner)
                c[:, 2] += 0.25 * np.repeat(t ** 3, 2) * np.abs(2 * np.tile(f, 2) - 1) ** 2
                u, v = rng.integers(8) / 8, rng.random()
                paint.append(Part(c, np.array([(0, 2, 3), (0, 3, 1)]), np.array([(0, 0), (0.22, 0), (0, 0.3), (0.22, 0.3)]) + [u, v]).with_color(b=rng.random()))
        t = np.linspace(0, 1, 9)
        rim = np.array([[np.cos(a) * (0.05 + 4.3 * t), np.sin(a) * (0.05 + 4.3 * t), 5.22 - 1.95 * swoop(t)] for a in (a0, (a0 + a1) / 2, a1)])
        rim[1, :2] *= np.cos(np.pi / 6)
        for dz, flip in ((0.0, False), (-0.08, True)):  # boards below the shingles, for whoever looks up
            faces = grid_faces(3, 9)
            board = Part((rim + np.array([0, 0, dz])[:, None]).transpose(0, 2, 1).reshape(-1, 3), faces, rim[:, :2].transpose(0, 2, 1).reshape(-1, 2) * 0.6)
            up = board.normal[:, 2].mean() > 0
            dark.append(board if up != flip else Part(board.pos, faces[:, ::-1], board.uv))
        dark.append(beam((0, 0, 5.0), (np.cos(a0) * 4.2, np.sin(a0) * 4.2, 3.36), 0.13, 0.13, rng, 0.02))
    dark.append(tail((0, 0, 5.25), X, 1.0, 0.08))
    return finish([(WOOD, wood), (STRIPE, stripe), (DARK, dark), (ROOFS["Indigo"], paint), (ROPE, ropes)], 0.0, rays=10)


def podium(rng):
    wood = [box((1.3, 1.3, 0.3), (0, 0, 0.15), 0.04, 2, 0.62), box((0.95, 0.95, 0.28), (0, 0, 0.44), 0.04, 2, 0.62)]
    dark = [beam((s * 0.62, -0.62, 0.3), (s * 0.62, 0.62, 0.3), 0.07, 0.05, rng, 0.01) for s in (-1, 1)]
    return finish([(WOOD, wood), (DARK, dark)], 0.0)


def drum(rng):
    skin = [lathe([(0.46, 0.80), (0.42, 0.835), (0.0, 0.84)], 24)]
    body = [lathe([(0.30, 0.05), (0.42, 0.25), (0.48, 0.55), (0.46, 0.80)], 24)]
    ropes = [rope([[np.cos(a) * 0.47, np.sin(a) * 0.47, 0.79], [np.cos(a + 0.2) * 0.45, np.sin(a + 0.2) * 0.45, 0.3], [np.cos(a + 0.4) * 0.47, np.sin(a + 0.4) * 0.47, 0.79]], 0.014, 5)
             for a in np.arange(12) * np.pi / 6]
    return finish([(ROOFS["Coral"], body), (SAIL, skin), (ROPE, ropes), (DARK, [lathe([(0.28, 0.0), (0.33, 0.0), (0.33, 0.07), (0.28, 0.07)], 20)])], 0.0)


def marimba(rng):
    dark = [beam((s * 0.75, 0.0, 0), (s * 0.7, 0, 0.78), 0.08, 0.3, rng, 0.02) for s in (-1, 1)] + [beam((-0.85, y, 0.74), (0.85, y, 0.74), 0.05, 0.06, rng, 0.01) for y in (-0.16, 0.16)]
    keys = [box((0.13, 0.62 - 0.035 * k, 0.045), (-0.72 + 0.16 * k, 0, 0.80), 0.012, 1, 0.62, (0.1 * k, 0), 1).with_color(b=rng.random()) for k in range(10)]
    pots = [lathe([(0.0, 0.32 + 0.022 * k), (0.05, 0.34 + 0.022 * k), (0.06, 0.5), (0.045, 0.72), (0.0, 0.72)], 10).moved((-0.72 + 0.16 * k, 0, 0)) for k in range(10)]
    return finish([(DARK, dark), (WOOD, keys), (ROOFS["Ochre"], pots)], 0.0)


def gourd_bass(rng):
    body = [lathe([(0.0, 0.10), (0.2, 0.12), (0.40, 0.35), (0.38, 0.62), (0.24, 0.80), (0.27, 0.98), (0.17, 1.14), (0.0, 1.17)], 24)]
    dark = [beam((0, 0.02, 1.05), (0, 0.10, 1.95), 0.07, 0.06, rng, 0.015), tail((0, 0.10, 1.9), Y, 0.25, 0.025), tube([[0, 0, -0.02], [0, 0, 0.14]], 0.02, 6)]
    ropes = [tube([[x, -0.42, 0.45], [x, -0.33, 0.9], [x * 0.6, 0.05, 1.9]], 0.007, 4) for x in (-0.04, 0, 0.04)]
    return finish([(ROOFS["Ochre"], body), (DARK, dark), (ROPE, ropes)], 0.0)


def horn(rng):
    """A long brass horn that loops once and opens to the south, on a wooden fork."""
    t = np.linspace(0, 1, 70)
    a = np.pi / 2 - np.clip((t - 0.15) / 0.5, 0, 1) * 2 * np.pi
    path = np.column_stack([0.10 * (t - 0.4), 0.62 - 1.25 * t, 1.0 + 0 * t]) + np.column_stack([0 * t, np.cos(a) * 0.24, np.sin(a) * 0.24 - 0.24])
    r = 0.022 + 0.045 * t + 0.21 * np.clip((t - 0.72) / 0.28, 0, 1) ** 2.4
    brass = [tube(path, r, 18, cap=False), tube(path[::-1], r[::-1] - 0.006, 18, cap=False), icosphere(1, 0.035).moved(path[0])]
    inside = brass[1]
    brass[1] = Part(inside.pos, inside.tri[:, ::-1], inside.uv)
    dark = [beam((s * 0.3, -0.05, 0), (0, -0.05, 0.86), 0.07, 0.07, rng, 0.015) for s in (-1, 1)] + [beam((0, 0.35, 0), (0, -0.02, 0.86), 0.07, 0.07, rng, 0.015)]
    return finish([(BRASS, brass), (DARK, dark)], 0.0)


def mist_shape(profile, seed, sides=36):
    """A soft lump of fog. Its flat top is where he stands."""
    p = lathe(profile, sides, 0.3)
    rng = np.random.default_rng(seed)
    k, f = rng.normal(0, 2.0, (5, 3)), rng.uniform(0, 6, 5)
    wave = sum(np.sin(p.pos @ k[i] + f[i]) for i in range(5)) / 5
    p.pos += p.normal * (0.16 * wave * np.clip(-p.pos[:, 2] * 3, 0, 1))[:, None] * [1, 1, 0.6]
    p.normal = smooth_normals(p.pos, p.tri)
    seam = p.normal.reshape(len(profile), sides + 1, 3)
    seam[:, 0] = seam[:, -1] = unit(seam[:, 0] + seam[:, -1])
    return p


def fog_stone():
    top = [(r, -0.05 * (r / 1.9) ** 3) for r in (1.9, 1.5, 0.9, 0.0)]
    body = mist_shape([(0.0, -1.15), (0.5, -1.05), (0.95, -0.95), (1.35, -0.72), (1.75, -0.5), (1.98, -0.28), (1.98, -0.12)] + top, 3)
    ball, puffs = icosphere(3, 1.0), [body]
    for k in range(11):  # it billows at the rim
        a, size = k * 2 * np.pi / 11 + 0.2 * np.sin(k * 5), 0.52 + 0.13 * np.sin(k * 7.3)
        puffs.append(Part(ball.pos * [size, size, size * 0.62], ball.tri).moved((np.cos(a) * 1.55, np.sin(a) * 1.55, -0.62 * size - 0.02 - 0.1 * (k % 3))))
    body = join(puffs)
    solid = lathe([(0.0, -0.5), (1.72, -0.5), (1.75, 0.0), (0.0, 0.0)], 20)
    return [("Mist", True, [(MIST, body)]), ("Solid", True, [(MIST, solid)])]


def mist_ray():
    """A ray made of fog, swimming to the south. He rides on its back."""
    n, m = 33, 25
    s, c = np.linspace(-1, 1, n), np.linspace(0, 1, m)  # across the wings, from nose to tail

    def side(up):
        pos = np.empty((n, m, 3))
        for i, a in enumerate(s):
            w = abs(a)
            nose, end = -1.7 + 2.3 * w ** 1.7, 1.25 - 0.60 * w ** 0.8 + 0.12 * np.sin(w * 9) * (1 - w)
            y = nose + (end - nose) * c
            thick = (0.34 * (1 - w ** 1.4) + 0.012) * np.sin(np.pi * np.clip(c, 0.0, 1) ** 0.75)
            flat = -0.10 * w ** 2 + 0.24 * w ** 3
            pos[i] = np.stack([0 * c + a * 2.35, y, flat + (np.minimum(thick * 0.45, 0.02) if up else -thick)], 1)
        part = Part(pos.reshape(-1, 3), grid_faces(n, m))
        return part if (part.normal[:, 2].mean() > 0) == up else Part(part.pos, part.tri[:, ::-1])
    t = np.linspace(0, 1, 15)
    whip = tube(np.column_stack([0.12 * np.sin(t * 5), 1.0 + 2.6 * t, -0.05 - 0.1 * np.sin(t * 4)]), 0.09 * (1 - t) + 0.012, 8)
    horns = [tube([[x, -1.55, -0.03], [x * 1.25, -1.9, -0.1], [x * 1.1, -2.12, -0.2]], [0.10, 0.075, 0.03], 8) for x in (-0.32, 0.32)]
    solid = lathe([(0.0, -0.4), (1.45, -0.4), (1.5, 0.0), (0.0, 0.0)], 20)
    eyes = [icosphere(2, 0.075).moved((x, -1.42, 0.03)) for x in (-0.42, 0.42)]
    return [("Mist", True, [(MIST, join([side(True), side(False), whip] + horns)), (WINDOW, join(eyes))]), ("Solid", True, [(MIST, solid)])]


def wickmoth():
    """A plump moth with a collar of fur. Its wings are nodes of their own and turn at the shoulder; it looks to the south."""
    ball = icosphere(3, 1.0)
    body = Part(ball.pos * [0.24, 0.42, 0.23], ball.tri).moved((0, 0.25, -0.05), rot_axis(X, 0.35))
    ring = body.pos[:, 1]
    body.with_color(g=0.5 + 0.5 * np.sin(ring * 26))
    head = Part(ball.pos * [0.21, 0.19, 0.19], ball.tri).moved((0, -0.25, 0.12)).with_color(g=0.0)
    rng = np.random.default_rng(5)
    tufts = []
    for k in range(70):  # the collar
        a, b = rng.uniform(0, 2 * np.pi), rng.uniform(-0.5, 0.5)
        d = unit(np.array([np.cos(a), -0.35 + b, np.sin(a)]))
        base = np.array([0, -0.10, 0.05]) + d * [0.15, 0.08, 0.15]
        tufts.append(tube([base, base + d * 0.13, base + d * 0.24 + [0, 0.05, -0.03]], [0.05, 0.035, 0.004], 5).with_color(g=rng.uniform(0, 0.25)))
    legs = [tube([[s * 0.1, y, -0.12], [s * 0.26, y - 0.03, -0.18], [s * 0.24, y - 0.05, -0.36]], [0.022, 0.018, 0.012], 5) for s in (-1, 1) for y in (-0.1, 0.08, 0.25)]
    feelers = []
    for s in (-1, 1):
        t = np.linspace(0, 1, 9)
        line = np.column_stack([s * (0.07 + 0.26 * t), -0.34 - 0.20 * t, 0.26 + 0.26 * t - 0.12 * t * t])
        feelers.append(tube(line, 0.013, 5))
        for p in line[2:]:
            for q in (-1, 1):
                feelers.append(tube([p, p + [q * 0.05, -0.02, 0.055]], [0.008, 0.003], 4))
    eyes = [icosphere(2, 0.085).moved((s * 0.115, -0.37, 0.15)) for s in (-1, 1)]
    out = [("Body", True, [(FUR, join([body, head] + tufts + legs + feelers)), (EYE, join(eyes))])]
    for s, name in ((1, "Left"), (-1, "Right")):
        wings = []
        for lead, reach, droop, turn in ((0.42, 0.95, 0.0, -0.30), (0.34, 0.66, -0.025, 0.62)):
            u, v = np.linspace(0, 1, 13), np.linspace(-1, 1, 11)
            pos = np.empty((13, 11, 3))
            for i, a in enumerate(u):
                w = lead * np.sin(np.pi * min(1, 0.12 + a * 0.80)) ** 0.7 * (1 + 0.35 * a)
                scallop = 0.035 * a * np.abs(np.sin(v * 7))
                pos[i] = np.stack([reach * (a + 0 * v) - scallop, v * w, 0.09 * a * (1 - a) * 4 * 0.5 + droop + 0 * v], 1)
            shade = np.repeat(u, 11)
            eye = np.exp(-((pos[..., 0].ravel() - reach * 0.62) ** 2 + (pos[..., 1].ravel()) ** 2) / 0.012)
            wing = Part(pos.reshape(-1, 3), grid_faces(13, 11)).with_color(g=np.clip(shade * 0.55 + 0.25 * np.sin(shade * 24) ** 2 - 0.8 * eye, 0, 1), b=eye)
            under = Part(wing.pos - [0, 0, 0.008], wing.tri[:, ::-1], None, None, wing.color.copy())
            for p in (wing, under):
                q = p.moved((0, 0, 0), rot_z(turn))
                wings.append(q if s > 0 else mirrored(q))
        out.append((name, True, [(WING, join(wings))]))
    return out


def mirrored(p):
    return Part(p.pos * [-1, 1, 1], p.tri[:, ::-1], p.uv, p.normal * [-1, 1, 1], p.color)


def write_models(resources):
    out = Path(resources) / "Models" / "Harbor"

    def rng(seed):
        return np.random.default_rng(seed)
    houses = {"HouseTeal": (4.6, 4.2, 2.7, "Teal", 1), "HouseCoral": (5.4, 4.4, 2.6, "Coral", 2), "HouseOchre": (4.0, 5.2, 2.5, "Ochre", 1),
              "HouseIndigo": (4.8, 4.8, 2.6, "Indigo", 2)}
    for k, (name, (w, d, h, color, storeys)) in enumerate(houses.items()):
        write_model(out / name, split_windows(name, house(w, d, h, color, rng(20 + k), storeys)), far=False)
    solid = {"Stand": stand(rng(1)), "Rack": rack(rng(2)), "Beacon": beacon(rng(3)), "Rowboat": rowboat(rng(4)), "Ship": ship(rng(5)),
             "Crane": crane(rng(6)), "NetRack": net_rack(rng(7)), "Bandstand": bandstand(rng(8)), "Podium": podium(rng(9)), "Drum": drum(rng(10)),
             "Marimba": marimba(rng(11)), "Bass": gourd_bass(rng(12)), "Horn": horn(rng(13)), "Plank": plank(rng(14))}
    for name, parts in solid.items():
        write_model(out / name, [(name, True, parts)], far=False)
    for name, nodes in {"Mirror": mirror(rng(15)), "Lighthouse": lighthouse(rng(16)), "FogStone": fog_stone(), "MistRay": mist_ray(), "Wickmoth": wickmoth(), "ToyChest": toy_chest(rng(18)),
                        "Keeper": [("Keeper", True, k) for k in keeper(rng(17))[:1]] + [("Windows", False, keeper(rng(17))[1])]}.items():
        write_model(out / name, nodes, far=False)


if __name__ == "__main__":
    write_models(sys.argv[1])
