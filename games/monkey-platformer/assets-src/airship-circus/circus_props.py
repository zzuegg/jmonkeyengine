"""The models of the airship circus: hats as big as huts, the cannon, its balls, the cage and the inside of the baron's hat.

Everything uses the coordinates of the art library: X, Y, Z up, metres. Built with the kit of the Clockwork Carnival.
"""
import sys
from pathlib import Path

import numpy as np

sys.path[:0] = [str(Path(__file__).resolve().parents[1] / "clockwork-carnival")]
from carnival_props import BRASS, BULB, ENAMEL, NIGHT, RED, ROPE, STRIPES, WOOD, ball, bar, cloth, both_sides, halos, turned  # noqa: E402
from artlib import Part, bake_ao, basis, grid_faces, join, rot_axis, tube, write_model  # noqa: E402

FELT, RIBBON, SWIRL, LINING, SATIN, GOLD = ("Circus/" + n for n in ("Felt", "Ribbon0", "Swirl0", "Lining", "Satin", "Gold"))
CANVAS, BUNTING = "Circus/Canvas", "Circus/Bunting"
WIDE, DEEP, WALL, BRIM = 1.45, 1.9, 0.16, 0.75                 # as in Hat.java


def inward(part):
    part.tri = part.tri[:, ::-1]
    part.normal = -part.normal
    return part


def brim(radius, wide, z, curl=0.20, sides=64):
    """A felt brim that curls up at both sides."""
    a = np.linspace(0, 2 * np.pi, sides + 1)
    f = np.linspace(0, 1, 9)
    parts = []
    for lift, flip in ((0.0, False), (-0.07, True)):
        r = radius + wide * f[:, None]
        up = curl * np.abs(np.cos(a))[None] ** 2 * f[:, None] ** 2.2
        pos = np.stack([np.cos(a) * r, np.sin(a) * r, z + lift + up], -1).reshape(-1, 3)
        p = Part(pos, grid_faces(len(f), len(a)))
        if (p.normal[:, 2].mean() < 0) != flip:
            p = Part(pos, p.tri[:, ::-1])
        parts.append(p)
    edge = np.column_stack([np.cos(a) * (radius + wide), np.sin(a) * (radius + wide), z - 0.035 + curl * np.cos(a) ** 2])
    return parts, tube(edge, 0.055, 8, cap=False)


def swirl(radius, z, sides=48):
    a = np.linspace(0, 2 * np.pi, sides, endpoint=False)
    pos = np.vstack([[0, 0, z], np.column_stack([np.cos(a) * radius, np.sin(a) * radius, np.full(sides, z)])])
    k = np.arange(sides)
    uv = pos[:, :2] / radius * 0.5 + 0.5
    return Part(pos, np.column_stack([0 * k, k + 1, (k + 1) % sides + 1]), uv, np.tile([0, 0, 1.0], (len(pos), 1)))


def hat():
    """Its middle is the origin, and it opens upwards. The swirl is a node of its own, because it turns."""
    out, low, high = WIDE + WALL, -DEEP / 2, DEEP / 2
    waist = [(0, low), (out - 0.16, low), (out - 0.04, low + 0.05), (out, low + 0.16), (out - 0.07, 0), (out, high - 0.1)]
    felt = [turned(waist, 56)]
    top, edge = brim(WIDE + 0.03, BRIM - 0.05, high)
    felt += top
    lining = inward(turned([(WIDE, high - 1.0), (WIDE, high)], 56))
    band = turned([(out - 0.02, high - 0.62), (out + 0.035, high - 0.60), (out + 0.035, high - 0.16), (out, high - 0.13)], 56)
    bow = [ball(0.12, (0, -out - 0.10, high - 0.38))]
    for s in (-1, 1):
        t = np.linspace(0, 2 * np.pi, 25)
        loop = np.column_stack([s * (0.27 - 0.27 * np.cos(t)), 0 * t - out - 0.09, high - 0.38 + 0.17 * np.sin(t) * (0.4 + 0.6 * np.sin(t / 2))])
        bow.append(tube(loop, 0.05, 8, cap=False))
    trim = [edge, turned([(WIDE, high - 0.02), (WIDE + 0.05, high + 0.03), (WIDE + 0.10, high - 0.02)], 56)]
    solid = [(FELT, join(felt)), (LINING, lining), (RIBBON, join([band] + bow)), (GOLD, join(trim))]
    return [("Hat", False, solid), ("Swirl", False, [(SWIRL, swirl(WIDE, high - 0.55))])]


def striped_ball(radius=0.5):
    p = ball(radius, detail=3)
    return p.with_color(g=(np.sin(np.arctan2(p.pos[:, 1], p.pos[:, 0]) * 3) > 0).astype(float))


def cannon():
    """Its muzzle is the origin, and it shoots along +Y of the game's Z, which is -Y here."""
    aim = rot_axis((1, 0, 0), np.pi / 2)
    barrel = turned([(0, -2.5), (0.30, -2.42), (0.52, -2.2), (0.60, -1.9), (0.50, -0.6), (0.52, -0.22), (0.66, -0.16), (0.68, 0), (0.48, 0.02), (0.46, -0.5), (0, -0.55)], 36)
    red = [barrel.moved((0, 0, 0), aim)]
    gold = [turned([(r, z - 0.07), (r + 0.06, z - 0.05), (r + 0.06, z + 0.05), (r, z + 0.07)], 36).moved((0, 0, 0), aim) for r, z in ((0.60, -1.85), (0.55, -1.2), (0.50, -0.55))]
    gold.append(ball(0.17, (0, 2.6, 0)))
    wood = [bar((s * 0.62, 1.0, -1.05), (s * 0.62, 2.9, -0.95), 0.2, 0.5) for s in (-1, 1)]
    for s in (-1, 1):
        t = np.linspace(0, 2 * np.pi, 33)
        wood.append(tube(np.column_stack([0 * t + s * 0.86, 1.25 + np.cos(t) * 0.62, -0.58 + np.sin(t) * 0.62]), 0.09, 10, cap=False))
        for k in range(8):
            d = np.array([0, np.cos(k * np.pi / 4), np.sin(k * np.pi / 4)])
            wood.append(tube([np.array([s * 0.86, 1.25, -0.58]), np.array([s * 0.86, 1.25, -0.58]) + d * 0.6], 0.035, 6))
    gold.append(tube([(-1.0, 1.25, -0.58), (1.0, 1.25, -0.58)], 0.10, 12))
    stars = [ball(0.05, (np.sin(a) * 0.545, 0.95, np.cos(a) * 0.545), 1) for a in np.arange(12) * np.pi / 6]
    groups = [(RED, join(red)), (GOLD, join(gold + stars)), (WOOD, join(wood))]
    bake_ao([p for _, p in groups], 1.0, 16, -1.2, floor=0.3)
    return groups


def cage(radius=0.85):
    """A birdcage under a striped balloon. The middle of the cage is the origin."""
    gold = [turned([(0, -0.9), (radius + 0.08, -0.9), (radius + 0.08, -0.76), (0, -0.74)], 28)]
    for k in range(14):
        a = k * np.pi / 7
        t = np.linspace(0, np.pi / 2, 7)
        curve = np.vstack([[np.cos(a) * radius, np.sin(a) * radius, -0.8], np.column_stack([np.cos(a) * np.cos(t) * radius, np.sin(a) * np.cos(t) * radius, 0.35 + np.sin(t) * 0.75])])
        gold.append(tube(curve, 0.028, 6))
    ring = np.linspace(0, 2 * np.pi, 33)
    for z in (-0.2, 0.35):
        gold.append(tube(np.column_stack([np.cos(ring) * radius, np.sin(ring) * radius, 0 * ring + z]), 0.03, 6, cap=False))
    gold.append(ball(0.12, (0, 0, 1.16)))
    lock = [bar((0, -radius - 0.03, -0.30), (0, -radius - 0.03, 0.02), 0.26, 0.10)]
    b = striped_ball(1.25)
    b.pos *= [1, 1, 1.15]
    ropes = [tube([(0, 0, 1.2), (0, 0, 2.6)], 0.025, 6)]
    return [(GOLD, join(gold)), (RED, join(lock)), (STRIPES, b.moved((0, 0, 3.9))), (ROPE, join(ropes)), (BULB, ball(0.16, (0, 0, -0.35)))]


def shaft(radius=7.5, period=8.0, periods=9):
    """The inside of the baron's hat, which never ends: every period looks like the one before."""
    a = np.linspace(0, 2 * np.pi, 65)
    parts = {SATIN: [], GOLD: [], RIBBON: [], BULB: []}
    low = -period * periods / 2
    rows = np.linspace(low, -low, periods * 4 + 1)
    pos = np.stack([np.cos(a)[None] * radius + 0 * rows[:, None], np.sin(a)[None] * radius + 0 * rows[:, None], rows[:, None] + 0 * a[None]], -1).reshape(-1, 3)
    uv = np.stack([a[None] / (2 * np.pi) * 6 + 0 * rows[:, None], rows[:, None] / period + 0 * a[None]], -1).reshape(-1, 2)
    normal = np.stack([-np.cos(a)[None] + 0 * rows[:, None], -np.sin(a)[None] + 0 * rows[:, None], 0 * rows[:, None] + 0 * a[None]], -1).reshape(-1, 3)
    tri = grid_faces(len(rows), len(a))
    face = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])
    if (face * -pos[tri[:, 0]] * [1, 1, 0]).sum() < 0:
        tri = tri[:, ::-1]
    parts[SATIN].append(Part(pos, tri, uv, normal))
    for k in range(periods):
        z = low + (k + 0.5) * period
        parts[RIBBON].append(inward(turned([(radius - 0.06, z - 0.8), (radius - 0.10, z), (radius - 0.06, z + 0.8)], 64)))
        for h in (-0.86, 0.86):
            parts[GOLD].append(tube(np.column_stack([np.cos(a) * (radius - 0.1), np.sin(a) * (radius - 0.1), 0 * a + z + h]), 0.09, 8, cap=False))
        for b in np.arange(16) * np.pi / 8:
            parts[BULB].append(ball(0.17, (np.cos(b) * (radius - 0.2), np.sin(b) * (radius - 0.2), z), 1))
    return [(m, join(p)) for m, p in parts.items()]


def write_models(resources):
    out = Path(resources) / "Models" / "Circus"
    write_model(out / "Hat", hat(), far=False)
    write_model(out / "Ball", [("Ball", False, [(STRIPES, striped_ball())])], far=False)
    write_model(out / "Cannon", [("Cannon", False, cannon())], far=False)
    write_model(out / "Cage", [("Cage", False, halos(cage()))], far=False)
    write_model(out / "Shaft", [("Shaft", False, halos(shaft()))], far=False)
