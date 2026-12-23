"""Builds the man-made pieces of Mango Cove: decks, bridges, ruins, the wreck, lanterns.

Functions return lists of (material, Part). The movable and repeated ones are also written to Models/Cove.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import (Part, bake_ao, basis, box, grid_faces, join, rot_axis,  # noqa: E402
                    rot_z, smooth_normals, tube, unit, write_model)

WOOD, ROPE, STONE, THATCH = "Nature/Planks", "Nature/Rope", "Nature/RuinStone", "Nature/Thatch"
BRASS, GLASS, RUNE, CRYSTAL, SAIL = "Cove/Brass", "Cove/LanternGlass", "Cove/Rune", "Cove/Crystal", "Cove/Sail"
BANDANA = "Cove/Bandana"


def beam(a, b, width, height=None, rng=None, bevel=0.015):
    """A plank or beam between two points, with the wood grain along it."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    length = np.linalg.norm(b - a)
    offset = (0, 0) if rng is None else (rng.integers(4) * 0.25 + 0.02, rng.random())
    part = box((width, height or width, length), bevel=bevel, segments=1, uv_scale=0.62, uv_offset=offset, grain=2)
    part = part.moved((a + b) / 2, basis(b - a))
    return part if rng is None else part.with_color(b=rng.random())


def rope(points, radius=0.03, sides=6):
    return tube(points, radius, sides, cap=False)


def sagging(a, b, sag, n=14):
    t = np.linspace(0, 1, n)[:, None]
    return np.asarray(a) * (1 - t) + np.asarray(b) * t - np.array([0, 0, 1.0]) * sag * 4 * t * (1 - t)


def deck(radius, gaps, trunk, rng, roof=False, struts=None):
    """A round plank deck around a trunk, centred at its walking surface. gaps are the angles without railing.
    The struts below it go to the list, if there is one."""
    wood, ropes = [], []
    struts = wood if struts is None else struts
    width = 0.36
    n = int(2 * radius / width)
    for i in range(n):
        x = -radius + (i + 0.5) * width * (2 * radius / (n * width))
        half = np.sqrt(max(radius ** 2 - x ** 2, 0.05)) + rng.uniform(-0.05, 0.07)
        dz = rng.uniform(-0.012, 0.012)
        wood.append(beam((x, -half, -0.05 + dz), (x, half, -0.05 + dz), width * 0.95, 0.10, rng))
    for k in range(8):
        a = k * np.pi / 4 + 0.2
        d = np.array([np.cos(a), np.sin(a), 0])
        wood.append(beam(d * trunk * 0.6 + [0, 0, -0.22], d * (radius - 0.1) + [0, 0, -0.22], 0.20, 0.20, rng, 0.03))
        struts.append(beam(d * trunk * 0.7 + [0, 0, -2.1], d * (radius * 0.78) + [0, 0, -0.3], 0.16, 0.16, rng, 0.03))
    posts = [a for a in np.arange(14) * 2 * np.pi / 14
             if all(abs((a - g + np.pi) % (2 * np.pi) - np.pi) > 0.34 for g in gaps)]
    r = radius - 0.14
    for a in posts:
        d = np.array([np.cos(a) * r, np.sin(a) * r, 0])
        wood.append(beam(d + [0, 0, -0.25], d + [0, 0, 1.0], 0.12, 0.12, rng, 0.02))
        nxt = a + 2 * np.pi / 14
        if any(abs((nxt - p + np.pi) % (2 * np.pi) - np.pi) < 0.01 for p in posts):
            e = np.array([np.cos(nxt) * r, np.sin(nxt) * r, 0])
            for z, s in ((0.92, 0.09), (0.50, 0.11)):
                ropes.append(rope(sagging(d + [0, 0, z], e + [0, 0, z], s, 7), 0.028))
    out = [(WOOD, wood), (ROPE, ropes)]
    if roof:
        straw = []
        for k in range(6):
            a = k * np.pi / 3 + 0.5
            d = np.array([np.cos(a), np.sin(a), 0]) * (radius * 0.74)
            wood.append(beam(d, d + [0, 0, 2.7], 0.17, 0.17, rng, 0.03))
        for layer in range(3):
            straw.append(thatch_cone(radius * (1.06 - 0.24 * layer), trunk * 0.75, 2.35 + 0.62 * layer, 1.55, rng))
        out.append((THATCH, straw))
    return finish(out)


def thatch_cone(outer, inner, z, height, rng, sides=40):
    """One ring of a straw roof with a ragged, thick rim."""
    a = np.linspace(0, 2 * np.pi, sides + 1)
    ragged = rng.uniform(-0.10, 0.10, sides + 1)
    ragged[-1] = ragged[0]
    rows = []
    for f, dz, rag in ((0.0, -0.02, 0.6), (0.02, -0.16, 1.0), (0.0, 0.0, 0.8), (0.35, 0.0, 0.2), (0.7, 0.03, 0), (1, 0, 0)):
        r = outer + (inner - outer) * f
        curve = f ** 1.25
        rows.append(np.stack([np.cos(a) * (r + ragged * rag), np.sin(a) * (r + ragged * rag),
                              z + height * curve + dz + ragged * rag * 0.6], 1))
    rows[0] *= [0.86, 0.86, 1]
    pos = np.array(rows)
    v = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pos[:, 0], axis=0), axis=1))])
    uv = np.stack(np.broadcast_arrays((a / (2 * np.pi) * round(outer * 5))[None], v[:, None]), -1)
    part = Part(pos.reshape(-1, 3), grid_faces(len(rows), sides + 1), uv.reshape(-1, 2))
    nrm = part.normal.reshape(len(rows), sides + 1, 3)
    nrm[:, 0] = nrm[:, -1] = unit(nrm[:, 0] + nrm[:, -1])
    return part


def finish(groups, ground=None, distance=1.2, rays=20):
    """Joins the parts of each material and bakes occlusion between all of them."""
    out = [(m, join(p)) for m, p in groups if p]
    bake_ao([p for _, p in out], distance, rays, ground, floor=0.25)
    return out


def bridge(a, b, rng, sag=0.55):
    """A rope bridge between two deck edges."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    along = unit((b - a) * [1, 1, 0])
    side = np.array([-along[1], along[0], 0])
    length = np.linalg.norm(b - a)
    n = int(length / 0.37)
    line = sagging(a, b, sag, n + 1)
    wood, ropes = [], []
    for i in range(n):
        mid = (line[i] + line[i + 1]) / 2 - [0, 0, 0.05]
        tilt = rng.normal(0, 0.015)
        d = side * 0.68 + np.array([0, 0, tilt])
        wood.append(beam(mid - d, mid + d, 0.31, 0.07, rng, 0.012))
    for s in (-1, 1):
        low = line + side * s * 0.6 - [0, 0, 0.10]
        high = line + side * s * 0.72 + [0, 0, 0.95]
        ropes += [rope(low, 0.04), rope(high, 0.035)]
        for i in range(0, n + 1, 2):
            ropes.append(rope([low[i], (low[i] + high[i]) / 2 + side * s * 0.03, high[i]], 0.016, 5))
        for end in (line[0], line[-1]):
            p = end + side * s * 0.72
            wood.append(beam(p - [0, 0, 0.35], p + [0, 0, 1.12], 0.17, 0.17, rng, 0.03))
    return finish([(WOOD, wood), (ROPE, ropes)])


def stairs(radius, trunk, start, z0, z1, rng, rise=0.34):
    """Steps that wind around a trunk from z0 up to z1. Returns the parts and the angle of the last step."""
    n = int(np.ceil((z1 - z0) / rise))
    wood = []
    a = start
    for i in range(n):
        z = z0 + (z1 - z0) * (i + 1) / (n + 0.0)
        a = start + i * 0.62 / radius
        d = np.array([np.cos(a), np.sin(a), 0])
        wood.append(beam(d * (trunk * 0.8) + [0, 0, z - 0.06], d * (radius + 0.65) + [0, 0, z - 0.06], 0.62, 0.12, rng, 0.02))
        wood.append(beam(d * (trunk * 0.85) + [0, 0, z - 0.75], d * (radius + 0.1) + [0, 0, z - 0.13], 0.10, 0.10, rng))
    return finish([(WOOD, wood)]), a


def rough_stone(part, rng, amount=0.03):
    """Wears a stone part down a little, so edges are not perfectly straight."""
    k = rng.normal(0, 1.7, (4, 3))
    f = rng.uniform(0, 6, 4)
    wave = sum(np.sin(part.pos @ k[i] + f[i]) for i in range(4)) / 4
    part.pos += part.normal * (wave * amount)[:, None]
    return part


def column(height, rng, radius=0.42, broken=False):
    sides = 32
    t = np.concatenate([[0, 0.02], np.linspace(0.06, 0.94, 9), [0.98, 1.0]])
    if broken:
        t = t[:8]
    r = radius * (1.0 - 0.13 * t + 0.02 * np.sin(np.pi * t))
    path = np.column_stack([0 * t, 0 * t, 0.42 + t * (height - 0.84)])
    shaft = tube(path, r, sides, (2, 0.5), wobble=lambda a, v: 1 - 0.045 * np.abs(np.sin(a * 8)), cap=True)
    if broken:
        top = shaft.pos[:, 2] > path[-1, 2] - 0.02
        shaft.pos[top, 2] += 0.5 * (shaft.pos[top, 0] * 0.9 + shaft.pos[top, 1] * 0.5) + rng.uniform(-0.08, 0.08, top.sum())
        shaft.normal = smooth_normals(shaft.pos, shaft.tri)
    parts = [shaft, box((radius * 2.9, radius * 2.9, 0.24), (0, 0, 0.12), 0.05, 3),
             box((radius * 2.5, radius * 2.5, 0.2), (0, 0, 0.33), 0.09, 3)]
    if not broken:
        parts += [box((radius * 2.4, radius * 2.4, 0.2), (0, 0, height - 0.34), 0.09, 3),
                  box((radius * 3.0, radius * 3.0, 0.26), (0, 0, height - 0.13), 0.04, 3)]
    return join([rough_stone(p, rng, 0.02) for p in parts])


def moss(parts, amount=0.9):
    for m, p in parts:
        if m == STONE:
            p.with_color(g=amount * np.clip((p.normal[:, 2] - 0.55) * 2.2, 0, 1))
    return parts


def temple(rng):
    """A round ruined temple of about 5 m radius with a raised floor."""
    stone = []
    for i, (r, z) in enumerate(((5.4, 0.10), (4.9, 0.36), (4.4, 0.62))):
        t = tube([[0, 0, z - 0.55], [0, 0, z - 0.04], [0, 0, z]], [r, r, r - 0.05], 48, (12, 0.5))
        stone.append(rough_stone(t, rng, 0.02))
    n = 8
    whole = [True, True, False, True, True, False, True, True]
    for k in range(n):
        a = k * 2 * np.pi / n + np.pi / n
        at = np.array([np.cos(a) * 3.7, np.sin(a) * 3.7, 0.62])
        stone.append(column(3.9 if whole[k] else 2.9, rng, 0.36, not whole[k]).moved(at, rot_z(a)))
        if whole[k] and whole[(k + 1) % n]:
            m = a + np.pi / n
            span = 2 * 3.7 * np.sin(np.pi / n) + 0.75
            lintel = box((0.8, span, 0.62), bevel=0.05, segments=2)
            mid = 3.7 * np.cos(np.pi / n)
            stone.append(rough_stone(lintel, rng).moved((np.cos(m) * mid, np.sin(m) * mid, 0.62 + 3.9 + 0.31), rot_z(m)))
    stone.append(rough_stone(box((1.5, 1.5, 0.7), (0, 0, 0.95), 0.08, 3), rng, 0.02))
    for _ in range(9):  # fallen pieces
        a, r, s = rng.uniform(0, 6.28), rng.uniform(5.0, 6.3), rng.uniform(0.35, 0.8)
        piece = rough_stone(box((s * 1.4, s, s * 0.8), bevel=0.07, segments=2), rng, 0.05)
        stone.append(piece.moved((np.cos(a) * r, np.sin(a) * r, s * 0.25), rot_z(rng.uniform(0, 6)) @ rot_axis((1, 0.3, 0), rng.uniform(-0.5, 0.5))))
    return moss(finish([(STONE, stone)], 0.0, 1.8, 28))


def arch(rng, width=3.2, height=3.6):
    stone = [rough_stone(box((0.8, 0.9, height), (s * width / 2, 0, height / 2 - 0.2), 0.06, 3), rng) for s in (-1, 1)]
    n = 9
    for k in range(n):
        a = np.pi * (k + 0.5) / n
        p = np.array([np.cos(a) * width / 2, 0, height - 0.2 + np.sin(a) * width / 2])
        block = box((0.82, 0.95, np.pi * width / 2 / n * 1.06), bevel=0.05)
        stone.append(rough_stone(block, rng, 0.02).moved(p, rot_axis((0, 1, 0), -a)))
    return moss(finish([(STONE, stone)], 0.0))


def moving_platform(rng, size=2.8):
    stone = [rough_stone(box((size, size, 0.42), (0, 0, -0.21), 0.07, 3), rng, 0.015),
             rough_stone(box((size * 0.72, size * 0.72, 0.4), (0, 0, -0.58), 0.12, 3), rng, 0.02)]
    glow = []
    for k in range(4):
        for s in (-1, 0, 1):
            glow.append(box((0.42, 0.05, 0.10), (s * size * 0.3, -size / 2, -0.21), 0.015).moved((0, 0, 0), rot_z(k * np.pi / 2)))
    ring = np.linspace(0, 2 * np.pi, 33)
    glow.append(tube(np.column_stack([np.cos(ring) * size * 0.30, np.sin(ring) * size * 0.30, 0 * ring + 0.0]), 0.035, 6, cap=False))
    return finish([(STONE, stone), (RUNE, glow)])


def lathe(profile, sides=24, uv_scale=0.62):
    """Turns a profile of radius and height around the upright axis. Goes from the bottom to the top on the outside."""
    p = np.array(profile, float)
    n = len(p)
    a = np.linspace(0, 2 * np.pi, sides + 1)
    pos = np.stack([np.outer(p[:, 0], np.cos(a)), np.outer(p[:, 0], np.sin(a)), np.repeat(p[:, 1:], sides + 1, 1)], -1)
    along = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    around = max(1, round(2 * np.pi * p[:, 0].max() * uv_scale))
    uv = np.stack(np.broadcast_arrays(a / (2 * np.pi) * around, along[:, None] * uv_scale), -1)
    pos, tri = pos.reshape(-1, 3), grid_faces(n, sides + 1)
    area = np.linalg.norm(np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]]), axis=1)
    part = Part(pos, tri[area > 1e-9], uv.reshape(-1, 2))  # without the empty ones on the axis
    part.normal = smooth_normals(part.pos, part.tri)
    return part


def bell():
    """A ship's bell on a short rope. Its origin is where the rope is tied, so that it can swing."""
    body = lathe([(0.0, -0.42), (0.10, -0.43), (0.17, -0.49), (0.21, -0.60), (0.24, -0.80), (0.29, -0.96), (0.36, -1.06),
                   (0.37, -1.10), (0.33, -1.10), (0.27, -0.98), (0.20, -0.62), (0.0, -0.50)], 32)
    brass = [body, lathe([(0.25, -0.84), (0.275, -0.85), (0.275, -0.88), (0.26, -0.89)], 32),
             lathe([(0.0, -0.98), (0.07, -1.02), (0.09, -1.10), (0.07, -1.17), (0.0, -1.20)], 16)]
    t = np.linspace(0, 2 * np.pi, 17)
    brass.append(tube(np.column_stack([np.cos(t) * 0.07, 0 * t, -0.36 + np.sin(t) * 0.07]), 0.018, 8, cap=False))
    return finish([(BRASS, brass), (ROPE, [rope([(0, 0, 0.12), (0, 0, -0.30)], 0.03),
                                           rope([(0, 0, -0.55), (0, 0, -1.0)], 0.015)])])


def bell_beam(rng, length=5.2):
    """The beam for the bell, which ends in the rock on both sides."""
    ropes = [tube(np.column_stack([0 * t + x, np.cos(t) * 0.16, np.sin(t) * 0.16]), 0.03, 6, cap=False)
             for t in [np.linspace(0, 2 * np.pi, 13)] for x in (-0.06, 0.0, 0.06)]
    return finish([(WOOD, [beam((-length / 2, 0, 0), (length / 2, 0, 0), 0.22, 0.22, rng, 0.04)]), (ROPE, ropes)])


SHELL = 0.42  # the height of one shell in a tower


def tower_post(rng):
    """A round plinth for a tower of shells, and a post beside it that shows how many there are."""
    top = lathe([(0.97, 0.12), (0.5, 0.12), (0.0, 0.12)], 40)
    top.uv = top.pos[:, :2] * 0.6
    stone = [rough_stone(lathe([(1.05, -0.5), (1.05, 0.06), (1.03, 0.10), (0.97, 0.12)], 40), rng, 0.008), top]
    post = np.array([0.0, 1.25, 0.12])
    stone.append(rough_stone(box((0.62, 0.62, 0.8), post + [0, 0, -0.28], 0.06, 3), rng, 0.015))
    profile = [(0.17, 0.0)]
    for k in range(1, 6):
        profile += [(0.16, k * SHELL - 0.09), (0.11, k * SHELL - 0.06), (0.11, k * SHELL + 0.02), (0.16, k * SHELL + 0.05)]
    profile += [(0.17, 5 * SHELL + 0.18), (0.24, 5 * SHELL + 0.24), (0.20, 5 * SHELL + 0.34), (0.0, 5 * SHELL + 0.75)]
    stone.append(rough_stone(lathe(profile, 20), rng, 0.008).moved(post))
    return moss(finish([(STONE, stone)], 0.0), 0.6)


def tower_band():
    """The light that shines in one groove of the post. Its origin is on the axis of the post."""
    return finish([(RUNE, [lathe([(0.10, -0.045), (0.145, -0.035), (0.145, 0.035), (0.10, 0.045)], 24)])])


def lantern():
    """A brass storm lantern, 0.8 m tall, origin at its middle."""
    def turned(profile, sides=24):
        p = np.array(profile, float)
        return tube(np.column_stack([0 * p[:, 0], 0 * p[:, 0], p[:, 1]]), p[:, 0], sides, cap=True)
    brass = [turned([(0.20, -0.40), (0.23, -0.38), (0.23, -0.33), (0.17, -0.29), (0.15, -0.24)]),
             turned([(0.17, 0.17), (0.21, 0.19), (0.19, 0.23), (0.10, 0.31), (0.06, 0.34), (0.07, 0.37), (0.02, 0.39)])]
    for k in range(4):
        a = k * np.pi / 2
        d = np.array([np.cos(a), np.sin(a), 0])
        brass.append(tube([d * 0.16 + [0, 0, -0.27], d * 0.215 + [0, 0, -0.12], d * 0.215 + [0, 0, 0.06], d * 0.17 + [0, 0, 0.19]], 0.014, 7))
    t = np.linspace(-0.2, np.pi + 0.2, 17)
    brass.append(tube(np.column_stack([np.cos(t) * 0.20, 0 * t, 0.26 + np.sin(t) * 0.24]), 0.013, 7))
    glass = turned([(0.12, -0.26), (0.165, -0.17), (0.18, -0.05), (0.165, 0.08), (0.12, 0.18)])
    for p in brass:
        p.normal = smooth_normals(p.pos, p.tri) * 0.5 + p.normal * 0.5
        p.normal = unit(p.normal)
    glass.with_color(g=np.abs(glass.pos[:, 2] + 0.04) * 4)
    return [(BRASS, join(brass)), (GLASS, glass)]


def lantern_post(rng):
    wood = [beam((0, 0, -0.5), (0, 0, 2.5), 0.15, 0.15, rng, 0.03), beam((-0.1, 0, 2.3), (0.72, 0, 2.3), 0.10, 0.10, rng, 0.02),
            beam((0.02, 0, 1.8), (0.42, 0, 2.27), 0.07, 0.07, rng)]
    small = [(m, p.moved((0.62, 0, 1.92), None, 0.7)) for m, p in lantern()]
    return finish([(WOOD, wood)], 0.0) + small


def crystals(rng):
    """A cluster of glowing cave crystals."""
    parts = []
    for i in range(9):
        a, tilt = rng.uniform(0, 6.28), rng.uniform(0.1, 0.75) * (i > 0)
        h, r = rng.uniform(0.5, 1.5) * (1.25 if i == 0 else 1), rng.uniform(0.09, 0.2)
        ring = np.arange(6) * np.pi / 3
        pts = [np.column_stack([np.cos(ring) * r * s, np.sin(ring) * r * s, 0 * ring + z])
               for s, z in ((0.8, -0.2), (1.0, h * 0.72), (0.0, h))]
        pos, tri = np.concatenate(pts), []
        for row in range(2):
            for k in range(6):
                q = row * 6
                tri += [(q + k, q + (k + 1) % 6, q + 6 + (k + 1) % 6), (q + k, q + 6 + (k + 1) % 6, q + 6 + k)]
        flat = pos[np.array(tri).ravel()]
        t = np.arange(len(flat)).reshape(-1, 3)
        area = np.linalg.norm(np.cross(flat[t[:, 1]] - flat[t[:, 0]], flat[t[:, 2]] - flat[t[:, 0]]), axis=1)
        p = Part(flat, t[area > 1e-9])
        p.with_color(g=np.clip(p.pos[:, 2] / h, 0, 1), b=rng.random())
        parts.append(p.moved((np.cos(a) * 0.25 * (i > 0), np.sin(a) * 0.25 * (i > 0), 0), rot_axis((np.sin(a), -np.cos(a), 0), -tilt)))
    return [(CRYSTAL, join(parts))]


def wreck(rng):
    """The front two thirds of a small sailing ship, about 11 m long, lying on its side. Origin on the ground."""
    length, stations = 11.0, 23

    def section(u):
        """Half hull outline at u (0 broken end, 1 bow): points from keel to rail."""
        w = 1.9 * (1 - max(0, (u - 0.45) / 0.55) ** 2.2)
        keel = 0.9 * max(0, (u - 0.6) / 0.4) ** 2
        t = np.linspace(0, 1, 11)
        y = w * np.sin(t * np.pi / 2 * 1.05) ** 0.75
        z = keel + (2.5 + 0.9 * u ** 2 - keel) * (1 - np.cos(t * np.pi / 2)) ** 0.85
        return np.column_stack([np.full(11, u * length), y, z])
    grid = np.array([section(u) for u in np.linspace(0, 1, stations)])
    wood = []
    for s in (-1, 1):
        side = grid * [1, s, 1]
        for row in range(10):
            start = 0
            while start < stations - 1:
                run = int(rng.integers(4, 9))
                end = min(start + run, stations - 1)
                lost = rng.random() < (0.62 if start < 5 else 0.10 + 0.12 * (row > 6))
                if not lost:
                    lo, hi = side[start:end + 1, row], side[start:end + 1, row + 1]
                    nrm = unit(np.cross(np.gradient(lo, axis=0), hi - lo) * s)
                    gap = (hi - lo) * 0.04
                    v = np.linspace(0, (end - start) * length / (stations - 1), end - start + 1) * 0.6 + rng.random()
                    u0 = rng.integers(4) * 0.25
                    n = end - start + 1
                    ring = [lo + gap + nrm * 0.05, hi - gap + nrm * 0.05, hi - gap - nrm * 0.05, lo + gap - nrm * 0.05]
                    for k in range(4):
                        p = np.concatenate([ring[k], ring[(k + 1) % 4]])
                        uv = np.column_stack([np.repeat([u0 + 0.02, u0 + 0.23], n), np.tile(v, 2)])
                        tri = grid_faces(2, n)
                        plank = Part(p, tri if s < 0 else tri[:, ::-1], uv)
                        wood.append(plank.with_color(b=rng.random()))
                start = end
        for i in range(1, stations, 3):  # ribs
            p = grid[i] * [1, s * 0.94, 1] + [0, 0, 0.05]
            wood.append(tube(p, 0.10, 6, (1, 0.6)))
    keel = grid[:, 0] - [0, 0, 0.08]
    wood.append(tube(keel, 0.16, 8, (1, 0.6)))
    bow = grid[-1]
    wood.append(tube(bow, 0.15, 8, (1, 0.6)))
    wood.append(beam((9.6, 0, 3.2), (14.2, 0, 4.6), 0.18, 0.18, rng, 0.05))
    wood.append(beam((5.6, 0, 0.3), (5.2, 0.4, 7.4), 0.30, 0.30, rng, 0.09))  # mast
    wood.append(beam((5.2, -2.0, 5.2), (5.4, 2.5, 5.7), 0.15, 0.15, rng, 0.04))
    for i in range(14):  # deck
        x = 4.4 + i * 0.42
        j = int(np.clip(x / length * (stations - 1), 0, stations - 1))
        w = grid[j, 7, 1] * 0.97
        z = grid[j, 7, 2]
        if rng.random() > 0.2:
            wood.append(beam((x, -w, z), (x, w, z), 0.07, 0.39, rng))
    u, v = np.meshgrid(np.linspace(0, 1, 13), np.linspace(0, 1, 9))
    hang = np.stack([5.25 + 0.55 * np.sin(np.pi * v) + 0.15 * np.sin(u * 9), -1.8 + 4.0 * u,
                     5.25 + 0.45 * u - v * (2.5 - 1.1 * np.abs(np.sin(u * 7.0)) * (v > 0.8))], -1)
    sail = Part(hang.reshape(-1, 3), grid_faces(9, 13), np.stack([u, v], -1).reshape(-1, 2))
    back = Part(sail.pos - sail.normal * 0.02, sail.tri[:, ::-1], sail.uv, -sail.normal)
    lines = [rope(sagging((5.25, 0.2, 7.1), (10.3, 0, 3.6), 0.35), 0.025)]
    parts = finish([(WOOD, wood), (SAIL, [sail, back]), (ROPE, lines)], None, 1.6, 20)
    lean = rot_axis((1, 0, 0), 0.30) @ rot_axis((0, 1, 0), -0.10)
    return [(m, p.moved((-5.5, 0.6, -0.55), lean)) for m, p in parts]


def on_shell(around, up, out=0.0):
    """A point on the shell of the crab and the direction away from it. Angle 0 is its face, which looks to -Y."""
    middle, radii = np.array([0.0, 0.03, 0.10]), np.array([0.36, 0.36, 0.34])
    d = np.stack(np.broadcast_arrays(np.sin(around) * np.cos(up), -np.cos(around) * np.cos(up), np.sin(up)), -1)
    normal = unit(d / radii)
    return middle + d * radii + normal * out, normal


def bowler_outfit():
    """A red bandana with a knot, and a brass star like a captain's."""
    a = np.linspace(-np.pi, np.pi, 41)
    cloth = []
    rows = [on_shell(a, up, out)[0] for up, out in ((0.26, 0.0), (0.27, 0.022), (0.42, 0.030), (0.57, 0.022), (0.58, 0.0))]
    band = Part(np.concatenate(rows), grid_faces(5, 41))
    if (band.normal * (band.pos - [0, 0.03, 0.10])).sum(1).mean() < 0:
        band = Part(band.pos, band.tri[:, ::-1])
    band.normal = smooth_normals(band.pos, band.tri)
    cloth.append(band)
    knot, _ = on_shell(np.pi, 0.42, 0.045)
    cloth.append(box((0.10, 0.08, 0.09), knot, 0.03, 3))
    for side in (-1, 1):
        t = np.linspace(0, 1, 7)
        tail = tube(knot + np.column_stack([side * (0.02 + 0.13 * t), 0.02 + 0.10 * t, -0.16 * t ** 1.5]), 0.045 * (0.6 + 0.6 * t), 10, cap=True)
        cloth.append(Part(tail.pos, tail.tri, tail.uv).with_color())
    middle, out = on_shell(0.0, 0.42, 0.035)
    k = np.arange(11) * np.pi / 5
    r = np.where(np.arange(11) % 2 == 0, 0.075, 0.034)
    flat = np.column_stack([np.sin(k) * r, np.cos(k) * r, 0 * k])
    star = [Part(np.array([[0, 0, 0.022], flat[i + 1], flat[i]]), np.array([[0, 1, 2]])) for i in range(10)]
    star = join(star).moved(middle, basis(out))
    return finish([(BANDANA, cloth), (BRASS, [star])])


def magpie_outfit(rng):
    """Everything that shines and was not nailed down: coins, a ring, a chain and pieces of crystal, stuck to the shell."""
    brass, gems = [], []
    coin = [(0.0, -0.008), (0.050, -0.008), (0.055, 0.0), (0.050, 0.008), (0.0, 0.008)]
    for _ in range(13):
        middle, out = on_shell(rng.uniform(-np.pi, np.pi), rng.uniform(0.35, 1.45), 0.008)
        brass.append(lathe(coin, 14).moved(middle, basis(unit(out + rng.normal(0, 0.25, 3))), rng.uniform(0.7, 1.15)))
    t = np.linspace(0, 2 * np.pi, 25)
    middle, out = on_shell(0.5, 1.0, 0.03)
    brass.append(tube(np.column_stack([np.cos(t) * 0.09, np.sin(t) * 0.09, 0 * t]), 0.017, 8, cap=False).moved(middle, basis(unit(out + [0.5, 0, 0]))))
    chain, _ = on_shell(np.linspace(-2.2, 2.2, 45), 0.30 + 0.07 * np.cos(np.linspace(0, 6 * np.pi, 45)), 0.014)
    brass.append(tube(chain, 0.012 + 0.006 * (np.arange(45) % 2), 7))
    for around, up, size in ((0.0, 0.95, 0.12), (-1.3, 0.8, 0.09), (2.4, 0.9, 0.11), (1.6, 0.6, 0.07)):
        middle, out = on_shell(around, up, -0.01)
        for material, part in crystals(rng):
            gems.append(part.moved(middle, basis(out), size))
    return finish([(BRASS, brass)]) + [(CRYSTAL, join(gems))]


def barrel(rng):
    t = np.linspace(0, 1, 9)
    body = tube(np.column_stack([0 * t, 0 * t, t * 0.95]), 0.33 + 0.09 * np.sin(np.pi * t), 20, (3, 0.62))
    hoops = [tube(np.column_stack([0 * h, 0 * h, h]), r, 20, cap=False) for h, r in
             ((np.array([0.14, 0.15, 0.20, 0.21]), np.array([0.36, 0.385, 0.40, 0.37])),
              (np.array([0.74, 0.75, 0.80, 0.81]), np.array([0.37, 0.40, 0.385, 0.36])))]
    return finish([(WOOD, [body]), (BRASS, hoops)], 0.0)


def crate(rng, size=0.9):
    h = size / 2
    wood = [box((size * 0.94,) * 3, (0, 0, h), 0.01, 1, 0.9)]
    for a in range(3):
        for s1 in (-1, 1):
            for s2 in (-1, 1):
                p, q = np.zeros(3), np.zeros(3)
                b, c = [i for i in range(3) if i != a]
                p[b] = q[b] = s1 * (h - 0.05)
                p[c] = q[c] = s2 * (h - 0.05)
                p[a], q[a] = -h, h
                wood.append(beam(p + [0, 0, h], q + [0, 0, h], 0.12, 0.12, rng, 0.015))
    return finish([(WOOD, wood)], 0.0)


def signpost(rng):
    wood = [beam((0, 0, -0.4), (0.03, 0, 1.75), 0.13, 0.13, rng, 0.03),
            beam((-0.55, -0.09, 1.42), (0.62, -0.09, 1.47), 0.30, 0.06, rng), beam((-0.5, -0.09, 1.02), (0.45, -0.09, 1.0), 0.28, 0.06, rng)]
    return finish([(WOOD, wood)], 0.0)


def write_models(resources):
    out = Path(resources) / "Models" / "Cove"

    def rng(seed):
        return np.random.default_rng(seed)
    models = {
        "Platform": (True, moving_platform(rng(1))), "LanternPost": (True, lantern_post(rng(2))),
        "Crystals": (True, crystals(rng(3))), "Barrel": (True, barrel(rng(4))), "Crate": (True, crate(rng(5))),
        "Signpost": (True, signpost(rng(6))), "Arch": (True, arch(rng(7))), "Column": (True, moss(finish([(STONE, [column(3.6, rng(8))])], 0.0))),
        "ColumnBroken": (True, moss(finish([(STONE, [column(3.2, rng(9), broken=True)])], 0.0))),
        "Temple": (True, temple(rng(10))), "Wreck": (True, wreck(rng(11))),
        "Bell": (False, bell()), "BellBeam": (True, bell_beam(rng(12))), "TowerPost": (True, tower_post(rng(13))),
        "TowerBand": (False, tower_band()),
        "BowlerOutfit": (False, bowler_outfit()), "MagpieOutfit": (False, magpie_outfit(rng(14)))}
    for name, (solid, parts) in models.items():
        write_model(out / name, [(name, solid, parts)], far=False)


if __name__ == "__main__":
    write_models(sys.argv[1])
