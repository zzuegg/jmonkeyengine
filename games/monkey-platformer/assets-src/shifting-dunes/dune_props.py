"""Builds the models of Shifting Dunes. Everything whose shadow can be walked on is dark basalt or indigo cloth with gold.

Usage: python dune_props.py <resources directory of the platformer>
Functions return lists of (material, Part) in Blender coordinates, Z up. Models look towards -Y, which is +Z in the game.
Casters also have "proxy" meshes: the convex parts that the game computes the solid shadows from, and that are solid.
"""
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve()
sys.path[:0] = [str(HERE.parents[1] / "mango-cove"), str(HERE.parents[3] / "shared" / "assets-src" / "nature"),
                str(HERE.parents[3] / "shared" / "assets-src" / "monkey")]
from artlib import Gltf, Part, basis, box, grid_faces, join, rot_axis, rot_z, tube, unit  # noqa: E402
from cove_props import beam, column, finish, lathe, rope, rough_stone, sagging  # noqa: E402
import sdf  # noqa: E402

BASALT, GOLD, LAPIS, PALE, RED = "Dunes/Basalt", "Dunes/Gold", "Dunes/Lapis", "Dunes/PaleStone", "Dunes/RedStone"
INDIGO, CLOTH, WOOD, ROPE = "Dunes/IndigoCloth", "Dunes/WarmCloth", "Nature/Planks", "Nature/Rope"
GLASS, SAND, MIRROR, SHELL, FUR = "Dunes/Glass", "Dunes/GoldenSand", "Dunes/Mirror", "Dunes/ScarabShell", "Dunes/NightFur"
SUN_EYE, NIGHT_EYE, CAT_EYE, FLAME = "Dunes/SunEye", "Dunes/NightEye", "Dunes/CatEye", "Dunes/LampGlass"


def sculpt(shape, low, high, step, triangles, reach=0.3):
    """Turns a distance function into a part with occlusion."""
    pos, tri, normal = sdf.mesh(shape, low, high, step, triangles)
    part = Part(pos, tri, None, normal)
    part.with_color(r=np.clip(sdf.occlusion(shape, pos, normal, reach), 0.25, 1))
    return part


def hull_box(size, center):
    """A plain box without bevels, for a proxy."""
    return box(size, center, bevel=0)


def frustum(low, high, z0, z1, sides=4, turn=np.pi / 4):
    """A pyramid without its top; low and high are half widths."""
    a = np.arange(sides) * 2 * np.pi / sides + turn
    k = 1 / np.cos(np.pi / sides)
    ring = np.stack([np.cos(a), np.sin(a), 0 * a], 1) * k
    pos = np.concatenate([ring * low + [0, 0, z0], ring * max(high, 0.01) + [0, 0, z1]])
    tri = []
    for i in range(sides):
        j = (i + 1) % sides
        tri += [(i, j, sides + j), (i, sides + j, sides + i)]
        if 1 < i:
            tri += [(0, i, i - 1), (sides, sides + i - 1, sides + i)]
    pos, tri = pos[np.array(tri).ravel()], np.arange(len(tri) * 3).reshape(-1, 3)
    return Part(pos, tri)


def disc_proxy(radius, thick, z, sides=16):
    return frustum(radius * np.cos(np.pi / sides), radius * np.cos(np.pi / sides), z, z + thick, sides, 0)


# --------------------------------------------------------------------------------------------------------- casters

def sun_disc(radius, thick, rays=16):
    """A flat gold sun with a raised rim and rays, lying in the XZ plane."""
    s = sdf
    parts = [s.cylinder((0, -thick / 2, 0), (0, thick / 2, 0), radius * 0.62, r=0.02), s.ring((0, 0, 0), (0, 1, 0), radius * 0.72, 0.05, 1)]
    for k in range(rays):
        a = k * 2 * np.pi / rays
        d = np.array([np.cos(a), 0, np.sin(a)])
        parts.append(s.cone(d * radius * 0.6, d * radius * (0.98 if k % 2 else 0.86), 0.05, 0.016))
    return s.union(*parts)


def obelisk(height, half, rng, steps=1):
    """A tapered needle with carved bands and a gold tip. Returns parts and proxies."""
    stone, gold = [], []
    z = 0.0
    proxies = []
    for i in range(steps):
        w = half * (1.75 - 0.35 * i / max(steps - 1, 1))
        h = 0.34 * half + 0.25
        stone.append(rough_stone(box((2 * w, 2 * w, h), (0, 0, z + h / 2), 0.06, 3), rng, 0.012))
        proxies.append(hull_box((2 * w, 2 * w, h), (0, 0, z + h / 2)))
        z += h
    tip = height - half * 1.5
    top = half * 0.62
    n = max(4, int((tip - z) / 1.6))
    levels = np.linspace(z, tip, n + 1)
    at = lambda h: half + (top - half) * (h - z) / (tip - z)  # noqa: E731
    for k in range(n):
        a, b = levels[k], levels[k + 1]
        shaft = frustum(at(a), at(b), a, b - 0.10)
        stone.append(shaft)
        gold.append(frustum(at(b) - 0.035, at(b) - 0.035, b - 0.10, b))
        if k % 2 == 0:  # a sign on every face
            m = (a + b) / 2 - 0.05
            for q in range(4):
                sign = sculpt(sign_shape(k // 2 + q), (-0.5, -0.1, -0.5), (0.5, 0.1, 0.5), 0.02, 900)
                size = min(1.25 * at(m), (b - a) * 0.42)
                lean = np.arctan2(half - top, tip - z)
                gold.append(sign.moved((0, 0, 0), rot_axis((1, 0, 0), -lean), size).moved((0, -at(m) - 0.0, m)).moved((0, 0, 0), rot_z(q * np.pi / 2)))
    stone.append(frustum(top * 1.16, top * 1.16, tip - 0.02, tip + 0.12))
    gold.append(frustum(top, 0.0, tip + 0.12, height))
    proxies += [frustum(half, top, z, tip), frustum(top, 0.0, tip, height)]
    return finish([(BASALT, stone), (GOLD, gold)], 0.0, 1.0, 16), proxies


def sign_shape(k):
    """Four picture signs of our own: sun, monkey face, mango, wave."""
    s = sdf
    t = 0.05
    if k % 4 == 0:
        return sun_disc(0.42, 0.06, 12)
    if k % 4 == 1:
        face = s.union(s.ring((0, 0, 0.0), (0, 1, 0), 0.25, 0.045), s.ring((-0.33, 0, 0.05), (0, 1, 0), 0.09, 0.035),
                       s.ring((0.33, 0, 0.05), (0, 1, 0), 0.09, 0.035), s.sphere((-0.09, 0, 0.06), t), s.sphere((0.09, 0, 0.06), t),
                       s.path([(-0.1, 0, -0.09), (0, 0, -0.13), (0.1, 0, -0.09)], [0.03] * 3))
        return face
    if k % 4 == 2:
        a = np.linspace(0, 2 * np.pi, 15)
        loop = [(0.23 * np.cos(v) + 0.05 * np.sin(v), 0, 0.31 * np.sin(v)) for v in a]
        return s.union(s.path(loop, [0.042] * 15), s.path([(0.02, 0, 0.31), (0.12, 0, 0.42), (0.27, 0, 0.42)], [0.04, 0.05, 0.015]))
    x = np.linspace(-0.4, 0.4, 13)
    return s.union(*[s.path([(v, 0, z + 0.07 * np.sin(v * 15.7)) for v in x], [0.036] * 13) for z in (-0.2, 0.0, 0.2)])


def guardian(rng, height=5.0):
    """A seated monkey king who carries the sun above his head."""
    s = sdf
    k = height / 5.0
    leg = s.smooth(0.12, s.cone((0.45, -0.95, 0.95), (0.50, 0.25, 1.0), 0.33, 0.42), s.cone((0.45, -1.0, 0.95), (0.43, -0.98, 0.15), 0.30, 0.24),
                   s.box((0.43, -1.18, 0.14), (0.24, 0.42, 0.14), 0.1))
    arm = s.smooth(0.08, s.cone((0.72, 0.05, 2.62), (0.98, -0.28, 3.25), 0.25, 0.20), s.cone((0.98, -0.28, 3.25), (0.62, -0.18, 4.05), 0.19, 0.15),
                   s.ellipsoid((0.52, -0.16, 4.12), (0.20, 0.22, 0.14)))
    torso = s.smooth(0.25, s.ellipsoid((0, 0.12, 1.55), (0.72, 0.62, 0.85)), s.ellipsoid((0, 0.05, 2.35), (0.78, 0.52, 0.55)))
    head = s.smooth(0.10, s.ellipsoid((0, -0.02, 3.35), (0.50, 0.50, 0.52)), s.ellipsoid((0, -0.40, 3.18), (0.30, 0.30, 0.24)),
                    s.cone((-0.27, -0.40, 3.50), (0.27, -0.40, 3.50), 0.10, 0.10), s.cone((0, 0.05, 2.7), (0, 0, 3.1), 0.30, 0.28))
    ear = s.cut(s.ellipsoid((0.58, 0.0, 3.42), (0.24, 0.10, 0.26)), s.ellipsoid((0.61, -0.09, 3.42), (0.14, 0.06, 0.16)), k=0.03)
    face = s.cut(head, s.both(s.ellipsoid((0.17, -0.50, 3.38), (0.10, 0.08, 0.055))), s.path([(-0.2, -0.68, 3.08), (0, -0.72, 3.04), (0.2, -0.68, 3.08)], [0.03] * 3), k=0.02)
    seat = s.box((0, 0.42, 0.55), (0.95, 0.80, 0.55), 0.06)
    back = s.box((0, 1.02, 1.55), (0.80, 0.20, 1.55), 0.08)
    body = s.union(s.smooth(0.10, torso, s.both(leg), s.both(arm)), face, s.both(ear), seat, back)
    stone = sculpt(lambda p: body(p), (-1.6, -1.9, -0.05), (1.6, 1.4, 4.4), 0.05, 22000, 0.35)
    disc = sculpt(s.placed(sun_disc(0.95, 0.12), (0, 0, 0), (0, -0.14, 4.95 - 0.42)), (-1.1, -0.4, 3.4), (1.1, 0.2, 5.6), 0.03, 7000, 0.1)
    collar = [tube([(np.cos(a) * r, 0.05 + np.sin(a) * r * 0.82, 2.78 - 0.30 * (r - 0.40) - 0.10 * np.cos(a) ** 2) for a in np.linspace(0, 2 * np.pi, 33)], 0.045, 6, cap=False)
              for r in (0.46, 0.58, 0.70)]
    band = [box((1.96, 1.70, 0.09), (0, 0.42, h), 0.02) for h in (0.16, 0.96)]
    plinth = rough_stone(box((2.4, 3.1, 0.35), (0, -0.2, -0.12), 0.06, 3), rng, 0.012)
    parts = [(BASALT, [stone, plinth]), (GOLD, [disc, *collar, *band])]
    parts = [(m, [p.moved((0, 0, 0.3), None, k) for p in ps]) for m, ps in parts]
    parts = [(m, join(ps)) for m, ps in parts]
    proxies = [hull_box((2.3, 2.9, 1.5), (0, -0.15, 0.75)), frustum(0.95, 0.72, 1.5, 3.1).moved((0, 0.15, 0)), hull_box((1.35, 1.0, 1.35), (0, -0.05, 3.55)),
               disc_proxy(0.92, 0.2, -0.1, 14).moved((0, -0.14, 4.85), rot_axis((1, 0, 0), np.pi / 2))]
    return parts, [p.moved((0, 0, 0), None, k) for p in proxies]


def capstone(rng, size=(3.6, 1.4, 0.4)):
    """A slab that hangs in the air. Its underside glows, so that nobody wonders what holds it."""
    x, y, z = size
    stone = [rough_stone(box((x, y, z), (0, 0, 0), 0.05, 3), rng, 0.01), rough_stone(box((x * 0.72, y * 0.6, 0.35), (0, 0, z / 2 + 0.15), 0.1, 3), rng, 0.01)]
    glow = [box((x * 0.8, y * 0.62, 0.05), (0, 0, -z / 2 - 0.01), 0.02)]
    gold = [box((x + 0.05, y + 0.05, 0.08), (0, 0, 0.02), 0.02)]
    return finish([(BASALT, stone), (GOLD, gold)]) + [("Dunes/Hover", join(glow))], [hull_box(size, (0, 0, 0))]


def cloth_sheet(x, y, sag, material_stripes, rng, rows=15):
    """A square of cloth held at its corners, with both faces. G is 1 on the stripes."""
    u = np.linspace(-1, 1, rows)
    gx, gy = np.meshgrid(u, u, indexing="ij")
    f = rng.uniform(0, 6, 2)
    drop = -sag * (1 - gx ** 2) * (1 - gy ** 2) - 0.10 * sag * np.sin(gx * 7 + f[0]) * np.cos(gy * 5 + f[1]) * (1 - gx ** 4) * (1 - gy ** 4)
    pull = 1 - 0.07 * (1 - gx ** 2) - 0.0 * gy
    pos = np.stack([gx * x * (1 - 0.06 * (1 - gy ** 2)), gy * y * (1 - 0.06 * (1 - gx ** 2)), drop], -1) * [1, 1, 1]
    del pull
    top = Part(pos.reshape(-1, 3), grid_faces(rows, rows))
    if top.normal[:, 2].mean() < 0:
        top = Part(top.pos, top.tri[:, ::-1])
    stripe = (np.abs(((gy + 1) * material_stripes) % 1 - 0.5) < 0.17).astype(float)
    edge = np.maximum(np.abs(gx), np.abs(gy)) > 0.96
    top.with_color(g=np.maximum(stripe, edge).ravel(), b=0.5)
    under = Part(top.pos - [0, 0, 0.03], top.tri[:, ::-1], None, -top.normal, top.color.copy())
    return join([top, under])


def awning(rng, width, depth, height, sag=0.22):
    """A roof of indigo cloth on four thin poles. The origin is on the ground."""
    cloth = cloth_sheet(width / 2, depth / 2, sag, 2, rng, 21).moved((0, 0, height))
    wood, ropes, gold = [], [], []
    for sx in (-1, 1):
        for sy in (-1, 1):
            foot, head = np.array([sx * width / 2 * 1.06, sy * depth / 2 * 1.06, -3.0]), np.array([sx * width / 2, sy * depth / 2, height + 0.1])
            wood.append(beam(foot, head, 0.13, 0.13, rng, 0.03))
            gold.append(sculpt(sdf.sphere((0, 0, 0), 0.12), (-0.2,) * 3, (0.2,) * 3, 0.02, 300).moved(head + [0, 0, 0.1]))
    proxy = hull_box((width * 0.985, depth * 0.985, 0.06), (0, 0, height - sag * 0.4))
    return [(INDIGO, cloth), *finish([(WOOD, wood), (ROPE, ropes), (GOLD, gold)])], [proxy]


def kite(rng, radius=1.9):
    """A round festival kite: indigo cloth on a gold hoop, with a painted sun, streamers and a rope to swing from."""
    rows, cols = 9, 33
    r = np.linspace(0.02, radius, rows)
    a = np.linspace(0, 2 * np.pi, cols)
    dome = 0.32 * (1 - (r / radius) ** 2)
    pos = np.stack([np.outer(r, np.cos(a)), np.outer(r, np.sin(a)), np.repeat(dome[:, None], cols, 1)], -1)
    top = Part(pos.reshape(-1, 3), grid_faces(rows, cols))
    if top.normal[:, 2].mean() < 0:
        top = Part(top.pos, top.tri[:, ::-1])
    rr, aa = np.repeat(r[:, None], cols, 1), np.repeat(a[None], rows, 0)
    gold = ((rr < radius * 0.30) | ((rr < radius * 0.62) & (np.cos(aa * 8) > 0.35)) | (rr > radius * 0.93)).astype(float)
    top.with_color(g=gold.ravel())
    under = Part(top.pos - [0, 0, 0.02], top.tri[:, ::-1], None, -top.normal, top.color.copy())
    hoop = tube(np.stack([np.cos(a) * radius, np.sin(a) * radius, 0 * a], 1), 0.05, 6, cap=False)
    spars = [beam((np.cos(k) * radius, np.sin(k) * radius, 0), (-np.cos(k) * radius, -np.sin(k) * radius, 0.02), 0.06, 0.06, rng) for k in (0.4, 0.4 + np.pi / 2)]
    lines = [rope([(np.cos(k) * radius, np.sin(k) * radius, 0), (0, 0, -1.7)], 0.018, 5) for k in np.arange(4) * np.pi / 2 + 0.4]
    streamers = []
    for k in np.arange(6) * np.pi / 3:
        t = np.linspace(0, 1, 12)
        curve = np.stack([np.cos(k) * radius * (1 + 0.35 * t), np.sin(k) * radius * (1 + 0.35 * t), -1.4 * t + 0.08 * np.sin(t * 14 + k)], 1)
        v, tri, n = sdf.ribbon(curve, unit([np.cos(k), np.sin(k), 0.4]), 0.09 * (1 - 0.5 * t), 0.008, 4)
        streamers.append(Part(v, tri, None, n).with_color(g=0.0))
    return [(INDIGO, join([top, under])), (GOLD, join([hoop])), (WOOD, join(spars)), (ROPE, join(lines)), (CLOTH, join(streamers))], [disc_proxy(radius, 0.05, -0.02)]


def dancer(rng, height, pose):
    """A flat figure of a shadow play, cut from dark metal: a dancing monkey on a stand."""
    s = sdf
    k = height / 2.4
    sway = 0.10 * pose
    limbs = [s.cone((0.10, 0, 1.05), (0.26 + sway, 0, 0.62), 0.10, 0.08), s.cone((0.26 + sway, 0, 0.62), (0.14, 0, 0.16), 0.08, 0.07),
             s.cone((-0.10, 0, 1.05), (-0.20, 0, 0.60), 0.10, 0.08), s.cone((-0.20, 0, 0.60), (-0.10, 0, 0.16), 0.08, 0.07),
             s.cone((0.2, 0, 1.62), (0.42, 0, 1.42 + sway), 0.08, 0.06), s.cone((0.42, 0, 1.42 + sway), (0.36, 0, 1.95), 0.06, 0.06),
             s.cone((-0.2, 0, 1.62), (-0.42, 0, 1.50 - sway), 0.08, 0.06), s.cone((-0.42, 0, 1.50 - sway), (-0.30, 0, 1.98), 0.06, 0.06)]
    body = s.union(s.smooth(0.05, s.ellipsoid((0, 0, 1.32), (0.25, 0.2, 0.42)), s.ellipsoid((0, 0, 1.98), (0.21, 0.2, 0.22)), *limbs),
                   s.both(s.ellipsoid((0.22, 0, 2.02), (0.10, 0.2, 0.11))), s.box((0, 0, 2.27), (0.34, 0.2, 0.05), 0.02), s.box((0, 0, 0.08), (0.42, 0.2, 0.08), 0.02))
    flat = s.intersect(body, lambda p: np.abs(p[:, 1]) - 0.045)
    holes = s.cut(flat, s.both(s.cone((0.07, -1, 2.02), (0.07, 1, 2.02), 0.028, 0.028)), s.cone((0, -1, 1.35), (0, 1, 1.35), 0.07, 0.07))
    figure = sculpt(holes, (-0.6, -0.08, 0), (0.6, 0.08, 2.4), 0.02, 3000, 0.05).moved((0, 0, 0), None, k)
    foot = box((0.95 * k, 0.5, 0.14), (0, 0, 0.07), 0.03)
    return [(BASALT, foot), (GOLD, figure)], [hull_box((0.88 * k, 0.1, height), (0, 0, height / 2))]


# ---------------------------------------------------------------------------------------------------------- scenery

def cloth_stall(rng, width=3.4):
    """A small market stall with a warm striped roof, jars and rugs."""
    wood, cloth = [], []
    for sx in (-1, 1):
        for sy, h in ((-1, 2.1), (1, 2.6)):
            wood.append(beam((sx * width / 2, sy, 0), (sx * width / 2, sy, h), 0.12, 0.12, rng, 0.03))
    wood.append(box((width + 0.2, 0.9, 0.10), (0, -0.75, 0.92), 0.02, grain=0))
    wood += [box((0.1, 0.7, 0.9), (sx * width * 0.42, -0.75, 0.45), 0.02) for sx in (-1, 1)]
    roof = cloth_sheet(width / 2 + 0.25, 1.35, 0.16, 3, rng)
    cloth.append(roof.moved((0, 0, 2.42), rot_axis((1, 0, 0), 0.24)))
    jars = [jar(rng, rng.uniform(0.28, 0.46)).moved((x, -0.7 + rng.uniform(-0.1, 0.1), 0.97)) for x in np.linspace(-width * 0.38, width * 0.38, 5)]
    rug = cloth_sheet(0.75, 0.5, 0.0, 2, rng, 9)
    cloth += [rug.moved((0, -1.24, 0.55), rot_axis((1, 0, 0), np.pi / 2 - 0.05), 0.9)]
    return finish([(WOOD, wood), (CLOTH, cloth), (LAPIS, jars[::2]), ("Dunes/Clay", jars[1::2])], 0.0)


def jar(rng, height=0.8):
    h = height
    w = h * rng.uniform(0.30, 0.40)
    return lathe([(0.02, 0), (w * 0.55, 0), (w * 0.95, h * 0.30), (w, h * 0.52), (w * 0.72, h * 0.78), (w * 0.42, h * 0.87), (w * 0.50, h),
                  (w * 0.40, h), (w * 0.33, h * 0.88), (0.02, h * 0.6)], 20)


def jars(rng):
    out = [jar(rng, h).moved((x, y, -0.03), rot_axis((rng.normal(), rng.normal(), 0), 0.06)) for x, y, h in ((0, 0, 1.15), (0.75, 0.25, 0.8), (0.3, -0.62, 0.62), (-0.55, -0.35, 0.5))]
    return finish([("Dunes/Clay", out[::2]), (LAPIS, out[1::2])], 0.0)


def pillar(rng, height, broken=False):
    """A palace pillar with a gold ring and a palm capital."""
    parts = [column(height, rng, 0.62, broken)]
    gold = []
    if not broken:
        a = np.linspace(0, 2 * np.pi, 33)
        for z in (0.62, height - 0.62):
            gold.append(tube(np.stack([np.cos(a) * 0.62, np.sin(a) * 0.62, 0 * a + z], 1), 0.06, 6, cap=False))
    return sanded(finish([(PALE, parts), (GOLD, gold)], 0.0, 1.5))


def sanded(parts, amount=0.9):
    """Lets sand lie on top of stone."""
    for m, p in parts:
        if m in (PALE, RED):
            p.with_color(g=amount * np.clip((p.normal[:, 2] - 0.6) * 2.4, 0, 1))
    return parts


def facade(rng, width=20.0, height=9.0, door=(6.2, 4.4)):
    """The front of the drowned palace, cut into the cliff: pillars, a frieze of signs and a wide door."""
    stone, gold, lapis = [], [], []
    w, h = door
    side = (width - w) / 2
    for s in (-1, 1):
        stone.append(box((side, 1.6, height), (s * (w + side) / 2, 0.8, height / 2), 0.05, 2))
        for x in np.linspace(w / 2 + 0.95, width / 2 - 0.9, 3):
            shaft = column(height - 1.5, rng, 0.55)
            stone.append(shaft.moved((s * x, -0.35, 0)))
            a = np.linspace(0, 2 * np.pi, 25)
            gold.append(tube(np.stack([s * x + np.cos(a) * 0.56, -0.35 + np.sin(a) * 0.56, 0 * a + height - 2.2], 1), 0.05, 6, cap=False))
    stone.append(box((w + 0.1, 1.6, height - h), (0, 0.8, (height + h) / 2), 0.05, 2))
    stone.append(rough_stone(box((width + 0.8, 2.6, 0.7), (0, 0.2, height - 1.15), 0.06, 3), rng, 0.015))
    stone.append(rough_stone(box((width + 0.2, 2.2, 0.8), (0, 0.4, height - 0.3), 0.08, 3), rng, 0.015))
    lapis.append(box((width - 0.6, 0.06, 1.0), (0, -0.0, height - 2.0), 0.02))
    for i, x in enumerate(np.linspace(-width / 2 + 1.6, width / 2 - 1.6, 11)):
        if abs(x) < w / 2 + 0.4:
            gold.append(sculpt(sign_shape(i), (-0.5, -0.1, -0.5), (0.5, 0.1, 0.5), 0.02, 900).moved((x, -0.05, height - 2.0), None, 0.95))
    gold.append(sculpt(sun_disc(1.3, 0.2, 24), (-1.5, -0.3, -1.5), (1.5, 0.3, 1.5), 0.04, 5000).moved((0, -1.2, height - 0.4)))
    frame = 0.35
    for s in (-1, 1):
        lapis.append(box((frame, 0.3, h), (s * (w / 2 + frame / 2), -0.1, h / 2), 0.03))
    lapis.append(box((w + 2 * frame, 0.3, frame), (0, -0.1, h + frame / 2), 0.03))
    return sanded(finish([(PALE, stone), (GOLD, gold), (LAPIS, lapis)], 0.0, 2.0, 24))


def pale_wall(rng, width, height, depth=2.0):
    """A smooth wall that shadows become solid on: pale plaster in a gold frame."""
    wall = box((width, depth, height), (0, depth / 2, height / 2), 0.03)
    gold = [box((width + 0.3, 0.16, 0.16), (0, 0.0, height - 0.08), 0.03), *[box((0.16, 0.16, height), (s * (width / 2 + 0.05), 0, height / 2), 0.03) for s in (-1, 1)]]
    return finish([("Dunes/Plaster", [wall]), (GOLD, gold)], 0.0)


def door_slab(rng, width, height, thick=0.8):
    """A door that sinks into the ground: a sleeping face in gold on dark stone."""
    s = sdf
    stone = rough_stone(box((width, thick, height), (0, 0, height / 2), 0.05, 3), rng, 0.01)
    lids = [s.path([(x + 0.42 * np.cos(a), 0, 0.30 * np.sin(a)) for a in np.linspace(np.pi, 2 * np.pi, 9)], [0.05] * 9) for x in (-0.85, 0.85)]
    lashes = [s.cone((x + 0.42 * np.cos(a), 0, 0.30 * np.sin(a)), (x + 0.62 * np.cos(a), 0, 0.50 * np.sin(a)), 0.04, 0.02) for x in (-0.85, 0.85) for a in np.linspace(1.2, 1.8, 4) * np.pi]
    mouth = s.path([(-0.4, 0, -0.95), (0, 0, -1.08), (0.4, 0, -0.95)], [0.05] * 3)
    sign = s.union(*lids, *lashes, mouth)
    gold = [sculpt(sign, (-1.7, -0.1, -1.3), (1.7, 0.1, 0.4), 0.03, 4000, 0.1).moved((0, y, height * 0.6), rot_z(t), min(1, width / 4)) for y, t in ((-thick / 2, 0), (thick / 2, np.pi))]
    gold += [box((width * 0.92, thick + 0.06, 0.12), (0, 0, z), 0.02) for z in (0.35, height - 0.35)]
    return finish([(BASALT, [stone]), (GOLD, gold)])


def cushion(rng):
    s = sdf
    body = sculpt(s.smooth(0.06, s.ellipsoid((0, 0, 0.17), (0.78, 0.78, 0.20)), s.ring((0, 0, 0.17), (0, 0, 1), 0.72, 0.09)), (-1, -1, -0.1), (1, 1, 0.5), 0.03, 2500, 0.15)
    tassels = [sculpt(s.cone((0, 0, 0.12), (0, 0, 0), 0.07, 0.10), (-0.2, -0.2, -0.15), (0.2, 0.2, 0.25), 0.02, 200).moved((np.cos(a) * 0.86, np.sin(a) * 0.86, 0.1)) for a in np.arange(4) * np.pi / 2 + 0.78]
    return [("Dunes/CrimsonCloth", body), (GOLD, join(tassels))]


def cage(rng, radius=1.0, height=2.2):
    """A round cage that hangs from a hook. The door is a node of its own."""
    a = np.arange(16) * np.pi / 8
    bars, door = [], []
    for k, v in enumerate(a):
        d = np.array([np.cos(v), np.sin(v), 0])
        z = np.linspace(0.05, height, 9)
        r = radius * np.where(z < height * 0.6, 1, np.sqrt(np.clip(1 - ((z / height - 0.6) / 0.42) ** 2, 0.01, 1)))
        curve = d * r[:, None] + np.stack([0 * z, 0 * z, z], 1)
        (door if k in (11, 12, 13) else bars).append(tube(curve, 0.035, 6))
    c = np.linspace(0, 2 * np.pi, 33)
    for z, r in ((0.06, 1.0), (height * 0.55, 1.0)):
        bars.append(tube(np.stack([np.cos(c) * r * radius, np.sin(c) * r * radius, 0 * c + z], 1), 0.05, 6, cap=False))
    floor = frustum(radius * 0.98, radius * 0.98, -0.05, 0.05, 24, 0)
    return finish([(GOLD, bars), (WOOD, [floor])]), finish([(GOLD, door)])


def market_lamp(rng):
    """A pierced brass lamp on a chain, which is the only sun of the night canyon."""
    s = sdf
    shell = s.cut(s.smooth(0.05, s.ellipsoid((0, 0, 0), (0.42, 0.42, 0.52)), s.cone((0, 0, 0.45), (0, 0, 0.72), 0.12, 0.06), s.cone((0, 0, -0.45), (0, 0, -0.66), 0.10, 0.03)),
                  s.ellipsoid((0, 0, 0), (0.36, 0.36, 0.46)), *[s.cone((0, 0, z * np.cos(0)), (np.cos(a + z * 3) * 0.7, np.sin(a + z * 3) * 0.7, z), 0.075, 0.075) for a in np.arange(8) * np.pi / 4 for z in (-0.18, 0.02, 0.22)])
    brass = sculpt(shell, (-0.6, -0.6, -0.8), (0.6, 0.6, 0.85), 0.025, 7000, 0.06)
    light = sculpt(s.ellipsoid((0, 0, 0), (0.33, 0.33, 0.43)), (-0.5,) * 3, (0.5,) * 3, 0.04, 600)
    ring = tube([(np.cos(a) * 0.1, 0, 0.80 + np.sin(a) * 0.1) for a in np.linspace(0, 2 * np.pi, 13)], 0.025, 6, cap=False)
    return [(GOLD, join([brass, ring])), (FLAME, light)]


def glider(rng):
    """A sand glider: a slim hull on two runners, with an indigo sail as a node of its own."""
    s = sdf
    hull = s.cut(s.ellipsoid((0, 0.0, 0.42), (0.55, 1.75, 0.30)), s.box((0, 0.2, 0.86), (0.36, 0.95, 0.30), 0.12), k=0.05)
    wood = sculpt(hull, (-0.8, -2, 0), (0.8, 2, 1), 0.035, 5000, 0.15)
    runners = [beam_curve([(x, -1.75, 0.42), (x, -1.45, 0.14), (x, -0.9, 0.05), (x, 1.5, 0.05), (x, 1.8, 0.10)], 0.07) for x in (-0.78, 0.78)]
    struts = [beam((np.sign(x) * 0.3, y, 0.36), (x, y, 0.08), 0.08, 0.08) for x in (-0.78, 0.78) for y in (-0.8, 1.0)]
    head = sculpt(s.smooth(0.03, s.ellipsoid((0, -1.80, 0.62), (0.16, 0.18, 0.17)), s.ellipsoid((0, -1.97, 0.57), (0.09, 0.09, 0.07)), s.both(s.ellipsoid((0.17, -1.78, 0.66), (0.08, 0.04, 0.08)))),
                  (-0.4, -2.2, 0.3), (0.4, -1.5, 0.9), 0.02, 1500, 0.05)
    mast = [beam((0, -0.55, 0.4), (0, -0.55, 3.5), 0.09, 0.09, None, 0.03), beam((0, -0.55, 0.95), (0, 1.55, 1.05), 0.07, 0.07, None, 0.02)]
    n = 13
    u, v = np.meshgrid(np.linspace(0, 1, n), np.linspace(0, 1, n), indexing="ij")
    pos = np.stack([0.34 * np.sin(np.pi * u * 0.9) * np.sin(np.pi * (0.15 + 0.7 * v)) * (1 - v * 0.5), -0.5 + 2.0 * u * (1 - v) ** 0.85, 1.08 + 2.35 * v], -1)
    front = Part(pos.reshape(-1, 3), grid_faces(n, n)).with_color(g=(np.abs((v * 4) % 1 - 0.5) < 0.16).astype(float).ravel())
    back = Part(front.pos - front.normal * 0.02, front.tri[:, ::-1], None, -front.normal, front.color.copy())
    return finish([("Dunes/RedWood", [wood, *struts]), (GOLD, [*runners, head])]), finish([("Dunes/RedWood", mast)]) + [(INDIGO, join([front, back]))]


def beam_curve(points, radius):
    return tube(points, radius, 8)


def gate_post(rng):
    """One of a pair of posts that the glider race goes through, with a pennant."""
    wood = [beam((0, 0, -4), (0, 0, 4.2), 0.20, 0.20, rng, 0.04)]
    t = np.linspace(0, 1, 12)
    curve = np.stack([0.1 + 1.7 * t, 0.12 * np.sin(t * 6), 3.7 - 0.35 * t], 1)
    v, tri, n = sdf.ribbon(curve, (0, 1, 0), 0.36 * (1 - 0.9 * t), 0.012, 5)
    ball = sculpt(sdf.sphere((0, 0, 4.35), 0.2), (-0.4, -0.4, 4), (0.4, 0.4, 4.8), 0.03, 400)
    return finish([(WOOD, wood), (GOLD, [ball])]) + [("Dunes/CrimsonCloth", Part(v, tri, None, n))]


# --------------------------------------------------------------------------------------------- things that move by code

def dial(rng):
    """A sundial with handles: a gold plate with an ape's tail as its hand."""
    s = sdf
    plate = [lathe([(0.02, 0), (1.12, 0), (1.18, 0.06), (1.18, 0.16), (1.08, 0.22), (0.98, 0.20), (0.02, 0.20)], 40)]
    marks = [box((0.05, 0.22, 0.03), (0, -0.84, 0.21), 0.01).moved((0, 0, 0), rot_z(k * np.pi / 6)) for k in range(12)]
    tail = s.path([(0, 0.62, 0.20), (0, 0.50, 0.55), (0, 0.20, 0.82), (0, -0.12, 0.96), (0, -0.34, 0.90), (0, -0.36, 0.72), (0, -0.20, 0.68)], [0.11, 0.10, 0.09, 0.08, 0.07, 0.06, 0.05])
    hand = sculpt(tail, (-0.3, -0.7, 0.1), (0.3, 0.9, 1.2), 0.025, 2500, 0.1)
    grips = [sculpt(s.smooth(0.03, s.cone((0, 1.1, 0.12), (0, 1.42, 0.30), 0.06, 0.05), s.sphere((0, 1.46, 0.36), 0.10)), (-0.3, 0.9, 0), (0.3, 1.7, 0.6), 0.02, 700).moved((0, 0, 0), rot_z(k * np.pi / 2)) for k in range(4)]
    base = [rough_stone(lathe([(0.02, -0.4), (1.35, -0.4), (1.38, -0.05), (1.30, 0.02), (0.02, 0.02)], 40), rng, 0.01)]
    return finish([(BASALT, base)]), finish([(GOLD, plate + grips), (LAPIS, marks), (BASALT, [hand])])


def hourglass(rng):
    s = sdf
    ends = [lathe([(0.02, 0), (0.52, 0), (0.56, 0.05), (0.56, 0.11), (0.48, 0.16), (0.02, 0.16)], 32).moved((0, 0, z)) for z in (-0.80, 0.64)]
    bars = [tube([(np.cos(a) * 0.45, np.sin(a) * 0.45, z) for z in (-0.68, -0.3, 0, 0.3, 0.68)], [0.05, 0.035, 0.06, 0.035, 0.05], 8) for a in np.arange(3) * 2.094]
    bulbs = s.smooth(0.08, s.ellipsoid((0, 0, 0.34), (0.33, 0.33, 0.32)), s.ellipsoid((0, 0, -0.34), (0.33, 0.33, 0.32)))
    glass = sculpt(bulbs, (-0.5, -0.5, -0.8), (0.5, 0.5, 0.8), 0.03, 2500)
    sand = sculpt(s.intersect(s.inflate(bulbs, -0.04), lambda p: np.minimum(p[:, 2] + 0.30, np.abs(p[:, 2] - 0.18) - 0.14)), (-0.5, -0.5, -0.8), (0.5, 0.5, 0.8), 0.025, 1800)
    return finish([(BASALT, ends), (GOLD, bars)]) + [(SAND, sand), (GLASS, glass)]


def eye(rng):
    """A stone eye in a socket. The lid is a node that turns around X."""
    s = sdf
    socket = s.cut(s.smooth(0.08, s.box((0, 0, 0.12), (0.72, 0.62, 0.22), 0.08), s.ellipsoid((0, 0, 0.42), (0.66, 0.60, 0.30))), s.sphere((0, 0, 0.52), 0.55), k=0.03)
    stone = sculpt(socket, (-0.9, -0.8, -0.15), (0.9, 0.8, 0.9), 0.03, 4000, 0.2)
    ball = sculpt(s.sphere((0, 0, 0.52), 0.47), (-0.6, -0.6, -0.1), (0.6, 0.6, 1.1), 0.03, 2500)
    look = unit(np.array([0, -0.62, 0.78]))
    d = ((ball.pos - [0, 0, 0.52]) / 0.47) @ look
    ball.with_color(g=np.where(d > 0.80, 1.0, 0.0))
    pupil = sculpt(s.ellipsoid((0, 0, 0), (0.07, 0.20, 0.03)), (-0.3, -0.3, -0.1), (0.3, 0.3, 0.1), 0.02, 500).moved(np.array([0, 0, 0.52]) + look * 0.465, basis(look))
    shell = s.cut(s.sphere((0, 0, 0), 0.535), s.sphere((0, 0, 0), 0.485), lambda p: p[:, 2] + 0.02)
    lid = sculpt(shell, (-0.6, -0.6, -0.1), (0.6, 0.6, 0.6), 0.025, 2600, 0.1)
    lash = tube([(np.cos(a) * 0.53, np.sin(a) * 0.53, 0.0) for a in np.linspace(np.pi, 2 * np.pi, 17)], 0.035, 6)
    return [(BASALT, stone)], ball, pupil, [(BASALT, lid), (GOLD, lash)]


def cat():
    """The shade cat in pieces: body, head, one leg, one tail joint."""
    s = sdf
    body = s.smooth(0.12, s.ellipsoid((0, -0.26, 0.56), (0.24, 0.32, 0.25)), s.ellipsoid((0, 0.24, 0.54), (0.22, 0.34, 0.24)), s.cone((0, -0.42, 0.62), (0, -0.55, 0.76), 0.16, 0.14))
    tufts = [s.cone((0, y, 0.76), (0, y + 0.16, 0.90), 0.05, 0.004) for y in (-0.34, -0.14, 0.06, 0.26)]
    trunk = sculpt(s.smooth(0.04, body, *tufts), (-0.5, -0.8, 0.1), (0.5, 0.8, 1.1), 0.025, 4000, 0.15)
    skull = s.smooth(0.05, s.ellipsoid((0, 0, 0), (0.27, 0.23, 0.22)), s.ellipsoid((0, -0.19, -0.06), (0.12, 0.10, 0.08)), s.both(s.cone((0.15, 0.02, 0.12), (0.22, 0.04, 0.38), 0.10, 0.012)),
                     s.both(s.cone((0.18, 0.02, -0.08), (0.36, 0.06, -0.14), 0.08, 0.005)))
    head = sculpt(skull, (-0.5, -0.4, -0.3), (0.5, 0.3, 0.45), 0.018, 4500, 0.08)
    eyes = join([sculpt(s.ellipsoid((x * 0.115, -0.205, 0.04), (0.062, 0.035, 0.052)), (-0.2, -0.3, -0.05), (0.2, -0.1, 0.12), 0.008, 500) for x in (-1, 1)])
    leg = sculpt(s.smooth(0.04, s.cone((0, 0, 0), (0, 0.02, -0.22), 0.10, 0.06), s.cone((0, 0.02, -0.22), (0, 0, -0.42), 0.055, 0.045), s.ellipsoid((0, -0.04, -0.43), (0.06, 0.09, 0.04))),
                 (-0.2, -0.2, -0.5), (0.2, 0.2, 0.2), 0.015, 1200, 0.08)
    joint = sculpt(s.cone((0, 0, 0), (0, 0.19, 0), 0.062, 0.058), (-0.1, -0.1, -0.1), (0.1, 0.3, 0.1), 0.012, 500, 0.05)
    tip = sculpt(s.smooth(0.03, s.cone((0, 0, 0), (0, 0.16, 0.0), 0.06, 0.10), s.cone((0, 0.16, 0), (0, 0.36, 0.04), 0.10, 0.004)), (-0.2, -0.1, -0.2), (0.2, 0.4, 0.2), 0.012, 800, 0.05)
    return trunk, head, eyes, leg, joint, tip


def scarab():
    s = sdf
    shell = s.cut(s.ellipsoid((0, 0.10, 0.42), (0.66, 0.82, 0.44)), lambda p: p[:, 2] - 0.26, s.path([(0, -0.55, 0.80), (0, 0.1, 0.875), (0, 0.9, 0.55)], [0.02] * 3),
                  *[s.path([(x * 0.9, -0.5, 0.75), (x * 1.1, 0.2, 0.80), (x * 0.8, 0.85, 0.50)], [0.012] * 3) for x in (-0.3, 0.3)], k=0.02)
    back = sculpt(shell, (-0.8, -0.9, 0.1), (0.8, 1.1, 1.0), 0.03, 6000, 0.1)
    head = sculpt(s.smooth(0.05, s.ellipsoid((0, -0.72, 0.36), (0.42, 0.26, 0.22)), s.ellipsoid((0, -0.98, 0.33), (0.26, 0.16, 0.14)), s.both(s.path([(0.12, -1.05, 0.38), (0.20, -1.30, 0.52), (0.10, -1.42, 0.66)], [0.06, 0.04, 0.012]))),
                  (-0.7, -1.6, 0), (0.7, -0.3, 0.9), 0.025, 3000, 0.1)
    under = sculpt(s.ellipsoid((0, 0.05, 0.30), (0.56, 0.78, 0.16)), (-0.8, -1, 0), (0.8, 1, 0.6), 0.04, 900)
    eyes = join([sculpt(s.sphere((x * 0.30, -0.88, 0.44), 0.075), (-0.5, -1.1, 0.2), (0.5, -0.7, 0.7), 0.015, 400) for x in (-1, 1)])
    leg = sculpt(s.path([(0, 0, 0), (0.30, 0, 0.16), (0.52, 0, -0.10), (0.62, 0, -0.30)], [0.07, 0.06, 0.045, 0.025]), (-0.2, -0.2, -0.4), (0.8, 0.2, 0.4), 0.02, 700, 0.08)
    frame = [sculpt(s.ring((0, 0, 0), (0, 0, 1), 0.58, 0.07), (-0.8, -0.8, -0.2), (0.8, 0.8, 0.2), 0.03, 2000), sculpt(s.cone((0, 0, -0.05), (0, 0.0, -0.40), 0.05, 0.09), (-0.2, -0.2, -0.6), (0.2, 0.2, 0.1), 0.02, 300)]
    glass = lathe([(0.02, -0.03), (0.56, -0.03), (0.56, 0.02), (0.02, 0.045)], 40)
    return [(SHELL, join([back, head])), ("Dunes/Horn", under), (SUN_EYE, eyes)], [("Dunes/Horn", leg)], [(GOLD, join(frame)), (MIRROR, glass)]


# ---------------------------------------------------------------------------------------------------------- writing

def extras_of(solid):
    return None if solid else {"collide": False}


def write(out, name, parts, solid=True, proxies=()):
    g = Gltf()
    g.node(name, g.mesh(name, parts), extras=extras_of(solid and not proxies))
    for i, p in enumerate(proxies):
        g.node(f"proxy {i}", g.mesh(f"proxy {i}", [("proxy", p)]), extras={"proxy": True})
    g.write(out / (name + ".gltf"))


def write_models(resources):
    out = Path(resources) / "Models" / "Dunes"
    rng = np.random.default_rng
    for name, made in {"Gnomon": obelisk(24.0, 1.55, rng(1), 2), "Obelisk": obelisk(12.0, 1.0, rng(2)), "Guardian": guardian(rng(3)),
                       "Capstone": capstone(rng(4)), "Kite": kite(rng(5)), "DancerA": dancer(rng(6), 1.4, 1), "DancerB": dancer(rng(7), 2.0, -1),
                       "DancerC": dancer(rng(8), 2.7, 1), "DancerD": dancer(rng(9), 3.3, -1), "Figure": dancer(rng(10), 2.4, 0)}.items():
        write(out, name, made[0], True, made[1])
    for i, height in enumerate(AWNINGS):
        parts, proxies = awning(rng(20 + i), 3.7, 3.7, height)
        write(out, f"Awning{i + 1}", parts, True, proxies)
    for name, solid, parts in (("Stall", True, cloth_stall(rng(30))), ("Jars", True, jars(rng(31))), ("Pillar", True, pillar(rng(32), 6.0)),
                               ("PillarBroken", True, pillar(rng(33), 4.6, True)), ("Facade", True, facade(rng(34))), ("PaleWall", True, pale_wall(rng(35), 24, 8.5)),
                               ("TheatreWall", True, pale_wall(rng(36), 14, 7.6, 1.0)), ("EyeDoor", True, door_slab(rng(37), 6.2, 4.4)), ("CatDoor", True, door_slab(rng(38), 4.2, 4.0)),
                               ("Cushion", False, cushion(rng(39))), ("Lamp", False, market_lamp(rng(40))), ("GatePost", True, gate_post(rng(41)))):
        write(out, name, parts, solid)

    g = Gltf()  # the cage and its door
    bars, door = cage(rng(50))
    top = g.node("Cage", g.mesh("bars", bars))
    g.node("Door", g.mesh("door", door), parent=top)
    g.write(out / "Cage.gltf")
    g = Gltf()
    base, plate = dial(rng(51))
    g.node("Base", g.mesh("base", base))
    g.node("Plate", g.mesh("plate", plate))
    g.write(out / "Dial.gltf")
    g = Gltf()
    g.node("Turning", g.mesh("hourglass", hourglass(rng(52))), pos=(0, 0, 0.92))
    g.write(out / "Hourglass.gltf")
    for name, material in (("NightEye", NIGHT_EYE), ("SunEye", SUN_EYE)):
        stone, ball, pupil, lid = eye(rng(53))
        g = Gltf()
        g.node("Socket", g.mesh("socket", stone))
        g.node("Ball", g.mesh("ball", [(material, ball), ("Dunes/Pupil", pupil)]))
        g.node("Lid", g.mesh("lid", lid), pos=(0, 0, 0.52))
        g.write(out / (name + ".gltf"))
    g = Gltf()
    hull, sail = glider(rng(54))
    g.node("Hull", g.mesh("hull", hull))
    g.node("Sail", g.mesh("sail", sail))
    g.write(out / "Glider.gltf")

    trunk, head, eyes, leg, joint, tip = cat()
    g = Gltf()
    top = g.node("Cat", g.mesh("trunk", [(FUR, trunk)]))
    g.node("Head", g.mesh("head", [(FUR, head), (CAT_EYE, eyes)]), pos=(0, -0.60, 0.86), parent=top)
    limb = g.mesh("leg", [(FUR, leg)])
    for i, (x, y) in enumerate(((0.14, -0.34), (-0.14, -0.34), (0.14, 0.38), (-0.14, 0.38))):
        g.node(f"Leg{i}", limb, pos=(x, y, 0.46), parent=top)
    link, end = g.mesh("tail", [(FUR, joint)]), g.mesh("tail tip", [(FUR, tip)])
    parent = top
    for i in range(5):
        parent = g.node(f"Tail{i}", end if i == 4 else link, pos=(0, 0.54, 0.60) if i == 0 else (0, 0.18, 0), parent=parent)
    g.write(out / "ShadeCat.gltf")

    body, limb, mirror = scarab()
    g = Gltf()
    top = g.node("Scarab", g.mesh("body", body))
    leg = g.mesh("leg", limb)
    for i in range(6):
        side = 1 if i % 2 == 0 else -1
        g.node(f"Leg{i}", leg, pos=(side * 0.42, -0.45 + 0.42 * (i // 2), 0.30), rot=0 if side > 0 else np.pi, parent=top)
    g.node("Mirror", g.mesh("mirror", mirror), pos=(0, 0.12, 1.12), parent=top)
    g.write(out / "MirrorScarab.gltf")


AWNINGS = (6.0, 15.0, 8.0, 17.0, 7.0)

if __name__ == "__main__":
    write_models(sys.argv[1])
