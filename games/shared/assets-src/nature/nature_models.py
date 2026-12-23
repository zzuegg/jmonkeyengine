"""Builds the reusable tropical plants and rocks into Models/Nature.

Usage: python nature_models.py <resources directory>
Node extras: "collide": false marks leaves and small plants that a character walks through.
"""
import sys
from pathlib import Path

import numpy as np

from artlib import (Gltf, Part, bake_ao, basis, decimate, grid_faces, icosphere, join, rot_axis, rot_z, smooth_normals,
                    tube, unit)


def leaf(length, width, droop=0.3, fold=0.25, segments=4, profile=None, across=3):
    """A leaf blade along +Y that starts at the origin. U runs across, V from base to tip."""
    t = np.linspace(0, 1, segments + 1)
    w = np.sin(np.pi * np.clip(t * 0.9 + 0.1, 0, 1)) ** 0.8 if profile is None else profile(t)
    s = np.linspace(-1, 1, across)
    bend = droop * t
    y = np.concatenate([[0], np.cumsum(np.cos((bend[1:] + bend[:-1]) / 2))]) / segments * length
    z = -np.concatenate([[0], np.cumsum(np.sin((bend[1:] + bend[:-1]) / 2))]) / segments * length
    pos = np.stack([s[None] * w[:, None] * width / 2, np.tile(y[:, None], across),
                    z[:, None] + np.abs(s)[None] * w[:, None] * width / 2 * fold], -1)
    uv = np.stack(np.broadcast_arrays((s * 0.5 + 0.5)[None], t[:, None]), -1)
    tri = grid_faces(segments + 1, across)
    p = pos.reshape(-1, 3)
    a, b, c = p[tri[:, 0]], p[tri[:, 1]], p[tri[:, 2]]
    tri = tri[np.linalg.norm(np.cross(b - a, c - a), axis=1) > 1e-9]
    return Part(p, tri, uv.reshape(-1, 2))


def frond(rng, length, droop, leaflets, leaflet_length, rise=0.5, width=0.07):
    """A feathered palm or fern leaf along +Y."""
    t = np.linspace(0, 1, 14)
    slope = rise - droop * t ** 1.3
    step = length / 13
    y = np.concatenate([[0], np.cumsum(np.cos(slope[:-1]))]) * step
    z = np.concatenate([[0], np.cumsum(np.sin(slope[:-1]))]) * step
    spine = np.stack([np.zeros(14), y, z], 1)
    stem = tube(spine, np.linspace(0.028, 0.006, 14) * length / 3, 5, cap=False)
    stem.uv = np.stack([np.full(len(stem.pos), 0.5), stem.uv[:, 1] / length], 1)
    stem.with_color(r=stem.uv[:, 1] ** 1.5, g=0.0)
    parts = [stem]
    blade = leaf(1, width, 0.55, 0.0, 3, lambda s: np.array([0.55, 1.0, 0.75, 0.0]), across=2)
    for i in range(leaflets):
        u = 0.13 + 0.87 * (i + 0.5) / leaflets
        k = u * 13
        j = min(int(k), 12)
        at = spine[j] + (spine[j + 1] - spine[j]) * (k - j)
        along = unit(spine[j + 1] - spine[j])
        size = leaflet_length * (np.sin(np.pi * (0.12 + 0.86 * u)) ** 0.7) * rng.uniform(0.9, 1.08)
        for side in (-1, 1):
            out = unit(along * (0.45 + 0.75 * u) + np.array([side, 0, 0]) - np.array([0, 0, 0.22 + 0.15 * rng.random()]))
            nrm = unit(np.cross(out, along) * side)
            nrm = nrm if nrm[2] > 0 else -nrm
            nrm = unit(nrm + np.array([side * 0.25, 0, 0]))
            x = unit(np.cross(out, nrm))
            m = np.stack([x, out, np.cross(x, out)], 1)
            p = Part(blade.pos * [length * 0.62, size, size], blade.tri, blade.uv.copy())
            p = p.moved(at, m)
            tip = blade.uv[:, 1]
            p.with_color(r=np.clip(u + tip * 0.12, 0, 1) ** 1.5, g=tip, a=0.62 + 0.38 * tip)
            parts.append(p)
    return join(parts)


def palm(seed, height, lean, fronds=15):
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, 22)
    direction = rng.uniform(0, 2 * np.pi)
    off = lean * (t ** 1.8) * height
    path = np.stack([np.cos(direction) * off, np.sin(direction) * off, t * height - 0.4 * (1 - t)], 1)
    radius = 0.15 + 0.10 * (1 - t) + 0.20 * np.exp(-t * height / 0.45)
    ring = 0.42

    trunk = tube(path, radius, 14, (2, 0.8), wobble=lambda a, v: 1 + 0.05 * (1 - (v / ring) % 1) + 0 * a)
    crown = path[-1]
    leaves = []
    for i in range(fronds):
        layer = i / (fronds - 1)
        f = frond(rng, height * 0.12 + 2.5 + rng.uniform(-0.2, 0.3), 1.55 + 0.5 * layer + rng.uniform(-0.15, 0.15), 27, 0.95,
                  rise=1.15 - 1.25 * layer)
        f = f.moved(crown + [0, 0, 0.05], rot_z(i * 2.39996 + rng.uniform(-0.15, 0.15)))
        f.color[:, 2] = rng.random()
        f.color[:, 3] *= 1 - 0.35 * layer
        leaves.append(f)
    nuts = [icosphere(2, 0.15).moved(crown + [np.cos(a) * 0.27, np.sin(a) * 0.27, -0.16], None, 1.0)
            for a in rng.uniform(0, 2 * np.pi) + np.arange(4) * 1.7]
    bake_ao([trunk], 1.2, 24, ground=0.0, extra=nuts)
    return [("Trunk", True, [("Nature/PalmBark", trunk)]),
            ("Crown", False, [("Nature/PalmLeaf", join(leaves)), ("Nature/Coconut", join(nuts))])]


def canopy(rng, blobs, leaf_length, per_area, droop=0.5):
    """Leaves scattered over a set of ellipsoids (center, radii). Shading normals follow the blobs."""
    center = np.array([b[0] for b in blobs], float)
    radii = np.array([b[1] for b in blobs], float)
    blade = leaf(1, 0.46, droop, 0.3, 2, lambda s: np.array([0.12, 1.0, 0.0]))
    parts = []
    lo, hi = (center - radii).min(0), (center + radii).max(0)
    for c, r in zip(center, radii):
        n = int(per_area * 4 * np.pi * np.mean(r) ** 2)
        d = unit(rng.standard_normal((n, 3)))
        d = d[d[:, 2] > -0.75]
        p = c + d * r * rng.uniform(0.80, 1.04, (len(d), 1))
        inside = (np.linalg.norm((p[:, None] - center) / radii, axis=2) < 0.78).any(1)
        for q, e in zip(p[~inside], d[~inside]):
            nrm = unit(e / r * r.mean() + rng.normal(0, 0.25, 3) + [0, 0, 0.25])
            y = unit(np.cross(nrm, rng.standard_normal(3)) - [0, 0, 0.55])
            y = unit(y - nrm * y.dot(nrm) * 0.8)
            x = unit(np.cross(y, nrm))
            m = np.stack([x, y, np.cross(x, y)], 1)
            b = blade.moved(q, m, leaf_length * rng.uniform(0.7, 1.2))
            b.normal = unit(b.normal * 0.45 + unit((b.pos - c) / r) * 0.75)
            rel = (q - lo) / (hi - lo)
            depth = np.clip(0.45 + 0.35 * e[2] + 0.35 * rel[2], 0.28, 1)
            b.with_color(r=0.25 + 0.5 * rel[2], g=blade.uv[:, 1], b=rng.random(), a=depth)
            parts.append(b)
    return join(parts)


def broadleaf(seed, height, trunk_radius, spread, blobs, leaf_length=0.5, per_area=11, roots=6, fruit=0):
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, 18)
    sway = np.cumsum(rng.normal(0, 0.02, (18, 2)), 0) * height * 0.5
    sway -= sway[0]
    fork = height * 0.62
    path = np.column_stack([sway * (t ** 0.5)[:, None], t * fork - 0.8 * (1 - t)])
    radius = trunk_radius * (0.62 + 0.38 * (1 - t)) + trunk_radius * 0.85 * np.exp(-t * fork / (trunk_radius * 1.1))
    phase = rng.uniform(0, 6)

    def lobes(a, v):
        flare = np.exp(-v / (trunk_radius * 1.6))
        return 1 + (0.30 * flare + 0.04) * np.cos(roots * a + phase + 0.5 * np.sin(2 * a)) + 0.03 * np.sin(3 * a + v)

    wood = [tube(path, radius, 26, (max(2, round(trunk_radius * 3)), 0.5), wobble=lobes, cap=False)]
    clouds = []
    top = path[-1]
    for i in range(blobs):
        ring = i / blobs
        a = i * 2.39996 + rng.uniform(-0.3, 0.3)
        reach = spread * (0.45 + 0.55 * np.sqrt(ring)) if i else 0.0
        z = height * (0.98 - 0.30 * ring) - (0 if i else 0.0)
        r = spread * rng.uniform(0.34, 0.44)
        c = np.array([top[0] + np.cos(a) * reach, top[1] + np.sin(a) * reach, z])
        clouds.append((c, (r, r, r * 0.68)))
        start = path[-1 - (i % 4)]
        u = np.linspace(0, 1, 9)[:, None]
        mid = start * 0.5 + c * 0.5 + [0, 0, -0.12 * height * ring]
        curve = (1 - u) ** 2 * start + 2 * u * (1 - u) * mid + u ** 2 * (c - [0, 0, r * 0.15])
        wood.append(tube(curve, np.linspace(trunk_radius * 0.42, trunk_radius * 0.10, 9), 9, (2, 0.5), cap=False))
    trunk = join(wood)
    bake_ao([trunk], 2.0, 24, ground=0.0)
    leaves = canopy(rng, clouds, leaf_length, per_area)
    crown = [("Nature/BroadLeaf", leaves)]
    if fruit:
        hang = []
        for _ in range(fruit):
            c, r = clouds[rng.integers(1, blobs)]
            a = rng.uniform(0, 2 * np.pi)
            at = c + np.array([np.cos(a) * r[0] * 0.75, np.sin(a) * r[1] * 0.75, -r[2] * 0.72 - 0.1])
            hang.append(mango().moved(at, rot_z(a), 0.8))
        crown.append(("Nature/Mango", join(hang)))
    return [("Trunk", True, [("Nature/Bark", trunk)]), ("Crown", False, crown)]


def mango(size=0.22):
    """A mango hanging from its stem end, blush painted through the moss channel."""
    m = icosphere(3)
    p = m.pos.copy()
    z = p[:, 2]
    p *= [0.80, 0.66, 1.0]
    p[:, 0] += 0.20 * (1 - z ** 2) * np.sign(1) - 0.12 * z
    part = Part(p * size, m.tri)
    part.with_color(r=1.0, g=np.clip(0.5 + 0.8 * part.pos[:, 0] / size + 0.25 * z, 0, 1), b=0.5)
    return part


def rock(seed, size, flat=1.0, cuts=16, moss=1.0, ratio=0.4):
    rng = np.random.default_rng(seed)
    ico = icosphere(5)
    d = ico.pos
    n = unit(rng.standard_normal((cuts, 3)) * [1, 1, 0.8])
    n = np.vstack([n, [0, 0, 1], [0.1, 0, -1]])
    dist = rng.uniform(0.68, 1.0, len(n))
    k = 26.0  # sharpness of the soft minimum that rounds the edges between the cut planes
    q = (d @ n.T) / dist
    r = 1 / (np.log(np.exp(k * np.maximum(q, 0.05)).sum(1)) / k)
    r *= 1 + 0.02 * np.sin(d @ rng.normal(0, 7, 3)) + 0.012 * np.sin(d @ rng.normal(0, 17, 3))
    p = d * r[:, None]
    ledge = (p[:, 2] * 3.1 + 0.25 * np.sin(p[:, 0] * 3 + seed)) % 1
    p[:, :2] *= (1 - 0.055 * np.clip(1 - ledge * 5, 0, 1) ** 2)[:, None]
    p = p * size * np.array([1, rng.uniform(0.75, 0.95), flat])
    part = decimate(Part(p, ico.tri), ratio)
    part.normal = smooth_normals(part.pos, part.tri)
    base = -0.32 * size * flat
    part.pos[:, 2] -= base + 0.0
    part.pos[:, 2] -= 0.25 * size * flat
    bake_ao([part], size * 0.9, 32, ground=0.0)
    up = part.normal[:, 2]
    part.with_color(g=moss * np.clip((up - 0.45) * 2.2, 0, 1), b=rng.random())
    return [("Rock", True, [("Nature/Rock", part)])]


def fern(seed, size=1.0):
    rng = np.random.default_rng(seed)
    parts = []
    for i in range(11):
        f = frond(rng, size * rng.uniform(0.75, 1.1), 1.5, 15, size * 0.24, rise=1.15 - 0.055 * i, width=0.085)
        f = f.moved((0, 0, 0), rot_z(i * 2.39996 + rng.uniform(-0.2, 0.2)))
        f.color[:, 0] *= 0.6
        f.color[:, 2] = rng.random()
        parts.append(f)
    return [("Fern", False, [("Nature/Fern", join(parts))])]


def taro(seed, size=1.2):
    """Large heart-shaped leaves on arching stems."""
    rng = np.random.default_rng(seed)
    parts = []

    def heart(t):
        return np.interp(t, [0, 0.12, 0.3, 0.6, 0.85, 1], [0.55, 0.95, 1.0, 0.72, 0.28, 0.0])
    for i in range(8):
        s = size * rng.uniform(0.65, 1.1)
        u = np.linspace(0, 1, 7)
        out = 0.62 * s * (0.5 + 0.5 * i / 7)
        path = np.stack([np.zeros(7), out * u ** 1.6, s * 0.9 * (1 - 0.3 * i / 7) * np.sin(u * 1.5)], 1)
        stem = tube(path, np.linspace(0.026, 0.014, 7) * s, 6, cap=False)
        stem.uv = np.full((len(stem.pos), 2), 0.5)
        stem.with_color(r=np.repeat(u, 7) ** 1.5 * 0.5, g=0.0, a=0.6)
        blade = leaf(0.82 * s, 0.68 * s, 0.6, 0.16, 7, heart, across=5)
        ripple = 0.018 * s * np.sin(blade.uv[:, 1] * 22) * np.abs(blade.uv[:, 0] * 2 - 1)
        blade.pos[:, 2] += ripple
        blade.normal = smooth_normals(blade.pos, blade.tri)
        blade = blade.moved(path[-1] - [0, 0.12 * s, 0], rot_axis((1, 0, 0), -0.05 + rng.uniform(-0.2, 0.15)))
        blade.with_color(r=0.5 + 0.3 * blade.uv[:, 1], g=0.35 * blade.uv[:, 1], a=1 - 0.3 * i / 7)
        leafy = join([stem, blade]).moved((0, 0, 0), rot_z(i * 2.39996))
        leafy.color[:, 2] = rng.random()
        parts.append(leafy)
    return [("Taro", False, [("Nature/TaroLeaf", join(parts))])]


def flower(rng, size):
    petals = []
    for i in range(5):
        p = leaf(size, size * 0.85, -0.9, 0.12, 3, lambda s: np.array([0.18, 0.75, 1.0, 0.35]))
        p = p.moved((0, 0, 0), rot_z(i * 2 * np.pi / 5) @ rot_axis((1, 0, 0), 0.55))
        petals.append(p)
    part = join(petals)
    return part.with_color(r=0.6, g=0.3, b=rng.random(), a=1.0)


def bush(seed, size, petal):
    rng = np.random.default_rng(seed)
    blobs = [(np.array([rng.normal(0, 0.35), rng.normal(0, 0.35), 0.42 + 0.12 * i]) * size,
              np.array([0.62, 0.62, 0.52]) * size * rng.uniform(0.7, 1)) for i in range(4)]
    leaves = canopy(rng, blobs, 0.24 * size, 64 / size ** 2)
    leaves.color[:, 0] *= 0.35
    out = [("Nature/BushLeaf", leaves)]
    if petal:
        blooms = []
        for _ in range(16):
            c, r = blobs[rng.integers(4)]
            d = unit(rng.normal(0, 1, 3) + [0, 0, 1.0])
            blooms.append(flower(rng, 0.13 * size).moved(c + d * r * 1.03, basis(d)))
        out.append((petal, join(blooms)))
    return [("Bush", False, out)]


def flowers(seed, petal, count=9, spread=0.55):
    """A loose clump of small meadow flowers."""
    rng = np.random.default_rng(seed)
    heads, stems = [], []
    for _ in range(count):
        a, r = rng.uniform(0, 2 * np.pi), spread * np.sqrt(rng.random())
        h = rng.uniform(0.28, 0.5)
        root = np.array([np.cos(a) * r, np.sin(a) * r, -0.05])
        top = root + [rng.normal(0, 0.05), rng.normal(0, 0.05), h]
        stem = tube([root, (root + top) / 2 + [0.01, 0, 0], top], 0.008, 4, cap=False)
        stem.uv = np.full((len(stem.pos), 2), 0.5)
        stems.append(stem.with_color(r=np.repeat([0, 0.2, 0.5], 5), g=0.0, b=0.5, a=np.repeat([0.4, 0.8, 1], 5)))
        head = flower(rng, rng.uniform(0.07, 0.1)).moved(top, rot_axis(rng.normal(0, 1, 3), 0.35))
        heads.append(head.with_color(r=0.5))
    return [("Flowers", False, [("Nature/BushLeaf", join(stems)), (petal, join(heads))])]


def grass(seed, blades, size, spread):
    """A tuft of grass. Normals point up, so tufts blend into the ground."""
    rng = np.random.default_rng(seed)
    parts = []
    for _ in range(blades):
        a, r = rng.uniform(0, 2 * np.pi), spread * np.sqrt(rng.random())
        s = size * rng.uniform(0.55, 1.1)
        b = leaf(s, 0.036, rng.uniform(0.5, 1.5), 0.0, 3, lambda t: np.array([0.8, 1.0, 0.7, 0.0]), across=2)
        b = b.moved((0, 0, 0), rot_axis((1, 0, 0), rng.uniform(1.15, 1.5)))
        b = b.moved((np.cos(a) * r, np.sin(a) * r, -0.03), rot_z(rng.uniform(0, 2 * np.pi)))
        v = b.uv[:, 1]
        b.normal = unit(b.normal * 0.18 + [0, 0, 1.0])
        parts.append(b.with_color(r=v ** 1.6, g=v * 0.4, b=rng.random(), a=0.35 + 0.65 * v))
    return [("Grass", False, [("Nature/Grass", join(parts))])]


MODELS = {
    "PalmTall": lambda: palm(1, 8.5, 0.16),
    "PalmMedium": lambda: palm(2, 6.4, 0.24, 14),
    "PalmYoung": lambda: palm(3, 3.6, 0.10, 11),
    "MangoTree": lambda: broadleaf(11, 6.0, 0.30, 2.8, 9, 0.38, 24, 5, fruit=9),
    "GiantTree": lambda: broadleaf(12, 19.0, 1.25, 7.0, 15, 0.95, 4.6, 7),
    "RockLarge": lambda: rock(21, 2.6, 0.9, 17),
    "RockMedium": lambda: rock(22, 1.5, 0.85, 14),
    "RockSmall": lambda: rock(23, 0.7, 0.75, 12, ratio=0.16),
    "RockSlab": lambda: rock(24, 2.0, 0.38, 15),
    "RockSpire": lambda: rock(25, 1.7, 2.3, 18, 0.6),
    "Fern": lambda: fern(31),
    "Taro": lambda: taro(32),
    "BushRed": lambda: bush(33, 1.1, "Nature/PetalRed"),
    "BushGreen": lambda: bush(34, 1.3, None),
    "FlowersYellow": lambda: flowers(35, "Nature/PetalYellow"),
    "FlowersWhite": lambda: flowers(36, "Nature/PetalWhite"),
    "GrassTuft": lambda: grass(41, 26, 0.46, 0.30),
    "GrassTuftLow": lambda: grass(42, 9, 0.46, 0.30),
}


def main():
    out = Path(sys.argv[1]) / "Models" / "Nature"
    for name in sys.argv[2:] or MODELS:
        g = Gltf()
        for node, collide, parts in MODELS[name]():
            g.node(node, g.mesh(name + node, parts), extras=None if collide else {"collide": False})
        g.write(out / f"{name}.gltf")


if __name__ == "__main__":
    main()
