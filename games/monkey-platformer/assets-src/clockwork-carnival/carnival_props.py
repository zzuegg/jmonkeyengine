"""The building kit of the Clockwork Carnival: turned brass, striped cloth, gears, bulbs and the models made from them.

Everything here uses the coordinates of the art library: X, Y, Z up, metres. Functions return lists of (material, Part).
"""
import sys
from pathlib import Path

import numpy as np
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import (Part, bake_ao, basis, box, icosphere, join, rot_axis, rot_z, tube, unit, write_model)  # noqa: E402

ENAMEL, BRASS, STEEL, BULB = "Carnival/Enamel", "Carnival/Brass", "Carnival/Steel", "Carnival/Bulb"
RED, TEAL, STRIPES, NIGHT = "Carnival/Red", "Carnival/Teal", "Carnival/Stripes", "Carnival/Night"
HALO = "Carnival/Halo"
WOOD, BOARDS, ROPE = "Nature/Planks", "Carnival/Boards", "Nature/Rope"


def turned(profile, sides=32, start=0.0, turn=2 * np.pi):
    """A lathe. Every piece of the profile (radius, height) is smooth around and has crisp edges."""
    p = np.asarray(profile, float)
    a = start + np.linspace(0, turn, sides + 1)
    c, s = np.cos(a), np.sin(a)
    along = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    pos, nor, uv, tri = [], [], [], []
    for i in range(len(p) - 1):
        (r0, z0), (r1, z1) = p[i], p[i + 1]
        slope = unit([z1 - z0, r0 - r1])
        base = len(pos) * (sides + 1)
        for r, z, v in ((r0, z0, along[i]), (r1, z1, along[i + 1])):
            pos.append(np.column_stack([c * r, s * r, np.full(sides + 1, z)]))
            nor.append(np.column_stack([c * slope[0], s * slope[0], np.full(sides + 1, slope[1])]))
            uv.append(np.column_stack([a * max(p[:, 0]), np.full(sides + 1, v)]))
        k = np.arange(sides) + base
        tri += [np.column_stack([k, k + 1, k + sides + 2]), np.column_stack([k, k + sides + 2, k + sides + 1])]
    part = Part(np.concatenate(pos), np.concatenate(tri), np.concatenate(uv), np.concatenate(nor))
    area = np.linalg.norm(np.cross(part.pos[part.tri[:, 1]] - part.pos[part.tri[:, 0]], part.pos[part.tri[:, 2]] - part.pos[part.tri[:, 0]]), axis=1)
    part.tri = part.tri[area > 1e-9]
    return part


def ball(radius, at=(0, 0, 0), detail=2):
    p = icosphere(detail, radius)
    p.normal = unit(p.pos)
    p.pos = p.pos + at
    return p


def bar(a, b, width, height=None, bevel=0.02):
    a, b = np.asarray(a, float), np.asarray(b, float)
    return box((width, height or width, np.linalg.norm(b - a)), bevel=bevel, segments=1).moved((a + b) / 2, basis(b - a))


def halos(groups):
    """The same groups, with a glow around every light bulb: see Halo.j3md."""
    out = list(groups)
    for m, p in groups:
        if m != BULB:
            continue
        edges = np.concatenate([p.tri[:, [0, 1]], p.tri[:, [1, 2]]])
        # vertices at one place belong together, even where the texture has a seam
        _, place = np.unique(p.pos.round(4), axis=0, return_inverse=True)
        edges = place.ravel()[edges]
        n = place.max() + 1
        count, which = connected_components(coo_matrix((np.ones(len(edges)), edges.T), (n, n)), directed=False)
        which = which[place.ravel()]
        for k in range(count):
            q = p.pos[which == k]
            middle = (q.min(0) + q.max(0)) / 2
            size = 0.5 * np.ptp(q, axis=0).max() * 4.5
            corners = np.array([(-1, -1), (1, -1), (1, 1), (-1, 1)])
            tiny = np.column_stack([corners, 0 * corners[:, 0]]) * 0.002          # not flat, for the sake of collisions
            out.append((HALO, Part(middle + tiny, [(0, 1, 2), (0, 2, 3)], corners * size, np.outer(corners[:, 1], [0.0, 0, 1]))))
    return out


def cloth(points, stripes, thickness=0.0):
    """Quads between two curves; every stripe is one quad wide and gets its color from the green channel."""
    top, bottom = (np.asarray(p, float) for p in points)
    pos, tri, green = [], [], []
    for i in range(len(top) - 1):
        n = len(pos)
        pos += [bottom[i], bottom[i + 1], top[i + 1], top[i]]
        tri += [(n, n + 1, n + 2), (n, n + 2, n + 3)]
        green += [stripes(i)] * 4
    p = Part(pos, tri)
    p.normal = np.repeat(unit(np.cross(p.pos[p.tri[::2, 1]] - p.pos[p.tri[::2, 0]], p.pos[p.tri[::2, 2]] - p.pos[p.tri[::2, 0]])), 4, 0)
    p.with_color(g=np.array(green, float))
    return p


def both_sides(part, gap=0.03):
    back = Part(part.pos - part.normal * gap, part.tri[:, ::-1], part.uv, -part.normal, part.color.copy())
    return join([part, back])


def tent_roof(radius, height, z, segments=16, peak=0.12, sag=0.35, per=2):
    """A round big top: striped cloth that hangs between its ribs, a scalloped edge, a brass ball and a flag."""
    n = segments * per
    a = np.linspace(0, 2 * np.pi, n + 1)
    rows = np.linspace(0, 1, 9)
    parts = []

    def curve(f):
        r = radius + (peak - radius) * f
        h = z + height * (f ** 1.45)
        dip = sag * 0.35 * np.sin(np.pi * f) * np.abs(np.sin(a * segments / 2))
        return np.column_stack([np.cos(a) * r, np.sin(a) * r, np.full(n + 1, h) - dip])
    for f0, f1 in zip(rows[:-1], rows[1:]):
        parts.append(cloth((curve(f1), curve(f0)), lambda i: (i // per) % 2))
    rim = curve(0) * [1.012, 1.012, 1]
    low = rim.copy()
    low[:, 2] -= 0.28 + 0.30 * np.abs(np.sin(a * segments / 2 + np.pi / 2 * 0))
    parts.append(cloth((rim, low), lambda i: ((i // per) + 1) % 2))
    top = z + height
    brass = [turned([(0.0, top - 0.1), (peak * 1.5, top - 0.1), (peak * 1.2, top + 0.12), (0.05, top + 0.16), (0.04, top + 1.7), (0, top + 1.7)], 16),
             ball(0.13, (0, 0, top + 1.75))]
    wave = np.linspace(0, 1, 9)
    line = np.column_stack([0.05 + wave * 1.3, 0.12 * np.sin(wave * 7), 0 * wave])
    flag = cloth((line + np.array([0, 0, top + 1.6]), line + np.column_stack([0 * wave, 0 * wave, top + 1.05 + 0.27 * wave])), lambda i: 1)
    return [(STRIPES, both_sides(join(parts), 0.0)), (BRASS, join(brass)), (STRIPES, both_sides(flag, 0.01))]


def striped_wall(a, b, height, z=0.0, stripe=0.55, depth=0.4, valance=True):
    """A flat wall of striped boards between two points, solid from both sides."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    d = unit(b - a)
    side = np.array([-d[1], d[0], 0])
    length = np.linalg.norm(b - a)
    n = max(1, int(round(length / stripe)))
    t = np.linspace(0, length, n + 1)
    line = a + d * t[:, None]
    up = np.array([0, 0, z + height])
    parts = []
    for s in (1, -1):
        p, q = line + side * s * depth / 2 + up, line + side * s * depth / 2 + [0, 0, z]
        parts.append(cloth((p[::-s], q[::-s]), lambda i, s=s: (i if s < 0 else n - 1 - i) % 2))
    trims = [bar(a - d * 0.06 + [0, 0, z + h], b + d * 0.06 + [0, 0, z + h], depth + 0.14, 0.22, 0.03) for h in (0.11, height)]
    trims += [bar(p + [0, 0, z], p + [0, 0, z + height], depth + 0.18, None, 0.04) for p in (a, b)]
    return [(STRIPES, join(parts)), (NIGHT, join(trims))]


def gear(radius, width, teeth, hole=0.25, spokes=5, material=BRASS):
    """A gear that lies flat, with its top at zero."""
    n = teeth * 4
    a = np.arange(n + 1) * 2 * np.pi / n
    r = np.where(np.arange(n + 1) % 4 < 2, radius, radius * (1 - 0.24 / max(radius, 0.8)))
    ring = np.column_stack([np.cos(a), np.sin(a)])
    parts = []
    inner = radius * 0.72
    for z, s in ((0, 1), (-width, -1)):
        pos = np.vstack([np.column_stack([ring * r[:, None], np.full(n + 1, z)]), np.column_stack([ring * inner, np.full(n + 1, z)])])
        k = np.arange(n)
        tri = np.concatenate([np.column_stack([k, k + 1, k + n + 2]), np.column_stack([k, k + n + 2, k + n + 1])])
        parts.append(Part(pos, tri if s > 0 else tri[:, ::-1], None, np.tile([0, 0, s], (len(pos), 1))))
    top = np.column_stack([ring * r[:, None], np.zeros(n + 1)])
    parts.append(cloth((top, top - [0, 0, width]), lambda i: 0))
    parts.append(turned([(inner, 0), (inner, -width)], 32))
    parts[-1].tri = parts[-1].tri[:, ::-1]
    parts[-1].normal *= -1
    parts.append(turned([(0, -width * 0.9), (radius * 0.30, -width * 0.9), (radius * 0.30, -0.02), (0, -0.02)], 24))
    for i in range(spokes):
        d = np.array([np.cos(i * 2 * np.pi / spokes), np.sin(i * 2 * np.pi / spokes), 0])
        parts.append(bar(d * radius * 0.2 - [0, 0, width / 2], d * inner * 1.04 - [0, 0, width / 2], radius * 0.16, width * 0.7))
    return [(material, join(parts))]


def solid_gear(radius, width, teeth, material=BRASS):
    """A gear without holes, to stand on. Its top is at zero."""
    parts = gear(radius, width, teeth, material=material)
    return parts + [(TEAL, turned([(0, -width * 0.8), (radius * 0.74, -width * 0.8), (radius * 0.74, -0.03), (0, -0.03)], 32))]


def lamp():
    """A street lamp with three globes."""
    brass = [turned([(0.0, 0.0), (0.24, 0.0), (0.24, 0.12), (0.15, 0.2), (0.09, 0.42), (0.065, 0.5), (0.05, 2.7), (0.09, 2.76), (0.09, 2.84), (0.03, 2.9),
                     (0.03, 3.25)], 16)]
    bulbs = [ball(0.17, (0, 0, 3.4))]
    for s in (-1, 1):
        t = np.linspace(0, 1, 9)
        arm = np.column_stack([s * 0.52 * t, 0 * t, 2.62 + 0.36 * np.sin(t * np.pi * 0.75) - 0.12 * t])
        brass.append(tube(arm, 0.025, 8))
        end = arm[-1]
        brass.append(turned([(0.0, 0), (0.09, 0), (0.05, 0.09), (0, 0.09)], 12).moved(end))
        bulbs.append(ball(0.14, end + [0, 0, 0.2]))
    return [(BRASS, join(brass)), (BULB, join(bulbs))]


def booth(rng, stripes=8):
    """A stall with a striped awning, a counter and prizes."""
    w, d = 2.6, 1.6
    wood = [box((w, 0.12, 1.0), (0, -d / 2, 0.5), 0.02), box((w + 0.2, 0.5, 0.09), (0, -d / 2, 1.03), 0.02), box((w, 0.10, 2.5), (0, d / 2, 1.25), 0.02),
            box((0.10, d, 1.0), (-w / 2, 0, 0.5), 0.02), box((0.10, d, 1.0), (w / 2, 0, 0.5), 0.02)]
    posts = [bar((x, y, 0), (x, y, 2.5), 0.12) for x in (-w / 2, w / 2) for y in (-d / 2, d / 2)]
    x = np.linspace(-w / 2 - 0.2, w / 2 + 0.2, stripes + 1)
    rows = [(d / 2 + 0.1, 2.95), (0.2, 2.9), (-d / 2 - 0.25, 2.55), (-d / 2 - 0.62, 2.22), (-d / 2 - 0.64, 1.98)]
    awning = []
    for (y0, z0), (y1, z1) in zip(rows[:-1], rows[1:]):
        awning.append(cloth((np.column_stack([x, 0 * x + y0, 0 * x + z0]), np.column_stack([x, 0 * x + y1, 0 * x + z1])), lambda i: i % 2))
    prizes, bulbs = [], []
    for k in range(5):
        prizes.append(ball(rng.uniform(0.13, 0.2), (-1.0 + k * 0.5, d / 2 - 0.3, 1.85), 2))
    shelf = box((w - 0.2, 0.4, 0.06), (0, d / 2 - 0.25, 1.66), 0.01)
    for k in range(7):
        bulbs.append(ball(0.05, (-1.35 + k * 0.45, -d / 2 - 0.66, 1.93), 1))
    groups = [(WOOD, join(wood + [shelf])), (NIGHT, join(posts)), (STRIPES, both_sides(join(awning))), (RED, join(prizes[::2])), (TEAL, join(prizes[1::2]))]
    bake_ao([p for _, p in groups], 1.2, 20, 0.0, floor=0.3)
    return groups + [(BULB, join(bulbs))]


def cart(rng):
    """A popcorn cart with big spoked wheels."""
    brass, red = [], [box((1.5, 0.9, 0.7), (0, 0, 0.95), 0.05), box((1.6, 1.0, 0.14), (0, 0, 2.35), 0.04)]
    for x in (-0.7, 0.7):
        for y in (-0.4, 0.4):
            brass.append(bar((x, y, 1.25), (x, y, 2.3), 0.05))
    for y in (-0.52, 0.52):
        ring = np.linspace(0, 2 * np.pi, 33)
        brass.append(tube(np.column_stack([np.cos(ring) * 0.5 + 0.3, 0 * ring + y, np.sin(ring) * 0.5 + 0.5]), 0.035, 8, cap=False))
        for k in range(8):
            d = np.array([np.cos(k * np.pi / 4), 0, np.sin(k * np.pi / 4)])
            brass.append(tube([np.array([0.3, y, 0.5]), np.array([0.3, y, 0.5]) + d * 0.5], 0.018, 6))
    brass += [bar((-0.75, y, 1.0), (-1.45, y, 1.15), 0.05) for y in (-0.35, 0.35)] + [bar((-1.45, -0.4, 1.15), (-1.45, 0.4, 1.15), 0.05), bar((-0.6, 0, 0), (-0.6, 0, 0.7), 0.07)]
    corn = [ball(rng.uniform(0.07, 0.11), (rng.uniform(-0.62, 0.62), rng.uniform(-0.33, 0.33), 1.33 + 0.28 * rng.random()), 1) for _ in range(90)]
    groups = [(RED, join(red)), (BRASS, join(brass)), (ENAMEL, join(corn))]
    bake_ao([p for _, p in groups], 0.8, 16, 0.0, floor=0.3)
    return groups + [(BULB, ball(0.12, (0, 0, 2.52)))]


def balloons(rng):
    """A bunch of balloons tied to a weight."""
    colors = {RED: [], TEAL: [], ENAMEL: []}
    lines = []
    for k in range(9):
        a, r = k * 2.4, 0.16 + 0.12 * np.sqrt(k)
        at = np.array([np.cos(a) * r, np.sin(a) * r, 2.5 + 0.28 * (k % 3) - 0.15 * r])
        b = ball(0.26, (0, 0, 0), 2)
        b.pos *= [1, 1, 1.2]
        list(colors.values())[k % 3].append(b.moved(at))
        lines.append(tube([[0, 0, 0.2], at - [0, 0, 0.3]], 0.008, 4, cap=False))
    return [(m, join(p)) for m, p in colors.items()] + [(ROPE, join(lines)), (BRASS, turned([(0, 0), (0.16, 0), (0.12, 0.2), (0, 0.24)], 16))]


def key():
    """The wind-up key that clockwork monkeys wear on the back; its shaft lies along the Y axis."""
    t = np.linspace(0, 2 * np.pi, 21)
    parts = [tube([(0, -0.06, 0), (0, 0.17, 0)], 0.024, 12)]
    for s in (-1, 1):
        parts.append(tube(np.column_stack([np.cos(t) * 0.105 + s * 0.115, 0 * t + 0.17, np.sin(t) * 0.085]), 0.022, 10, cap=False))
    return [(BRASS, join(parts))]


def second_hand(length):
    """The red hand of the great clock, lying along +Y, with the lamp that pushes the seconds along."""
    parts = [bar((0, -6, 0), (0, length * 0.8, 0), 0.34, 0.05, 0.01)]
    parts.append(Part([(-0.34, length * 0.8, 0.025), (0.34, length * 0.8, 0.025), (0, length, 0.025)], [(0, 1, 2)]))
    ring = np.linspace(0, 2 * np.pi, 41)
    parts.append(tube(np.column_stack([np.cos(ring) * 0.9, np.sin(ring) * 0.9 - 6.6, 0 * ring]), 0.09, 8, cap=False))
    return [(RED, join(parts))]


def inspector():
    """The ticket inspector: a brass barrel on one wheel, with a cap, a big round eye and a punch for a hand."""
    brass = [turned([(0, 0.42), (0.26, 0.42), (0.40, 0.62), (0.43, 1.0), (0.38, 1.3), (0.2, 1.42), (0, 1.42)], 28),
             tube([(-0.12, 0, 0.27), (0.12, 0, 0.27)], 0.06, 12)]
    night = [turned([(0.19, 1.40), (0.31, 1.44), (0.34, 1.68), (0.30, 1.86), (0, 1.88)], 28)]
    ring = np.linspace(0, 2 * np.pi, 25)
    wheel = tube(np.column_stack([0 * ring, np.cos(ring) * 0.22, np.sin(ring) * 0.22 + 0.27]), 0.065, 12, cap=False)
    red = [turned([(0.44, 0.92), (0.455, 0.94), (0.455, 1.04), (0.43, 1.06)], 28), box((0.44, 0.24, 0.04), (0, -0.38, 1.70), 0.015),
           turned([(0.345, 1.70), (0.35, 1.72), (0.345, 1.78), (0.33, 1.79)], 28)]
    eye = turned([(0, 0), (0.15, 0), (0.15, 0.05), (0, 0.06)], 24).moved((0, -0.32, 1.56), rot_axis((1, 0, 0), np.pi / 2))
    pupil = ball(0.055, (0, -0.385, 1.56))
    buttons = [ball(0.035, (0, -0.435 + 0.02 * abs(k - 1), 0.72 + k * 0.12), 1) for k in range(2)]
    for s in (-1, 1):
        brass.append(tube([(s * 0.38, 0, 1.18), (s * 0.58, -0.08, 0.98), (s * 0.52, -0.36, 0.92)], 0.045, 10))
        brass.append(box((0.10, 0.22, 0.05), (s * 0.52, -0.46, 0.96), 0.015))
        brass.append(box((0.10, 0.22, 0.05), (s * 0.52, -0.46, 0.87), 0.015))
    return [(BRASS, join(brass + buttons)), (NIGHT, join(night + [wheel])), (RED, join(red)), (ENAMEL, eye), (NIGHT, pupil)]


def write_models(resources):
    out = Path(resources) / "Models" / "Carnival"
    rng = np.random.default_rng(5)
    write_model(out / "Lamp", [("Lamp", True, halos(lamp()))], far=False)
    write_model(out / "Booth", [("Booth", True, halos(booth(rng)))], far=False)
    write_model(out / "Cart", [("Cart", True, halos(cart(rng)))], far=False)
    write_model(out / "Balloons", [("Balloons", False, balloons(rng))], far=False)
    write_model(out / "Key", [("Key", False, key())], far=False)


__all__ = ["rot_z"]
