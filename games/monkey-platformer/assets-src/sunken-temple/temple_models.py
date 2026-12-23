"""Builds what moves in the Sunken Temple: gong, key, pearl, jelly, archerfish, silver fish, turtle and weed.

Usage: python temple_models.py <resources directory of the platformer>
The models look along -Y, which is +Z in the game. The green vertex color is the second color of a material.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, bake_ao, basis, box, icosphere, join, tube, unit, write_model  # noqa: E402
from nature_models import leaf  # noqa: E402

GOLD, STONE, PEARL, JELLY = "Temple/Gold", "Temple/Carved", "Temple/Pearl", "Temple/Jelly"
FISH, SILVER, SHELL, SKIN, EYE, WEED, GLOW = ("Temple/Archerfish", "Temple/Silver", "Temple/Shell", "Temple/Skin", "Temple/Eye",
                                              "Temple/Weed", "Temple/Glow")


def lathe(profile, sides=32, green=None):
    """A solid of revolution around Z from (radius, height) pairs, from the bottom to the top on the outside."""
    p = np.asarray(profile, float)
    a = np.linspace(0, 2 * np.pi, sides + 1)
    pos = np.stack([np.outer(p[:, 0], np.cos(a)), np.outer(p[:, 0], np.sin(a)), np.repeat(p[:, 1:], sides + 1, 1)], -1).reshape(-1, 3)
    tri = []
    n = sides + 1
    for i in range(len(p) - 1):
        for j in range(sides):
            q = i * n + j
            tri += [(q, q + 1, q + n + 1), (q, q + n + 1, q + n)]
    part = Part(pos, tri)
    nrm = part.normal.reshape(len(p), n, 3)
    nrm[:, 0] = nrm[:, -1] = unit(nrm[:, 0] + nrm[:, -1])
    if green is not None:
        part.color[:, 1] = np.repeat(np.asarray(green, float), n)
    return part


def turned(part, axis):
    """From Z up to another axis: "y" lets a disc face forward."""
    m = {"y": np.array([[1, 0, 0], [0, 0, -1], [0, 1, 0.0]]), "x": np.array([[0, 0, 1], [0, 1, 0], [-1, 0, 0.0]])}[axis]
    return part.moved(rot=m)


def ball(at, size, detail=3, green=0.0):
    p = icosphere(detail, 1.0)
    p.normal = unit(p.pos / np.asarray(size))
    p.pos = p.pos * size + at
    return p.with_color(g=green)


def eyes(x, y, z, size):
    return join([ball((s * x, y, z), (size * 0.6, size, size), 2) for s in (-1, 1)])


def gong(out):
    disc = [(0.0, -0.05), (0.22, -0.07), (0.27, -0.05), (0.62, -0.05), (0.70, -0.09), (0.80, -0.06), (0.82, 0.0), (0.80, 0.05), (0.70, 0.03),
            (0.62, 0.07), (0.32, 0.07), (0.26, 0.15), (0.0, 0.19)]
    plate = turned(lathe(disc, 48), "y")
    studs = join([ball((np.sin(a) * 0.48, -0.075, np.cos(a) * 0.48), (0.05, 0.03, 0.05), 1) for a in np.arange(12) * np.pi / 6])
    frame = [box((0.16, 0.2, 2.15), (s * 1.02, 0, 0.02), 0.03) for s in (-1, 1)] + [box((2.5, 0.26, 0.2), (0, 0, 1.12), 0.04)] \
        + [box((0.5, 0.5, 0.14), (s * 1.02, 0, -0.98), 0.03) for s in (-1, 1)]
    ropes = [tube([(s * 0.42, 0, 0.66), (s * 0.5, 0, 1.05)], 0.028, 6) for s in (-1, 1)]
    g = Gltf()
    g.node("Frame", g.mesh("Frame", [(STONE, join(frame))]))
    g.node("Disc", g.mesh("Disc", [(GOLD, join([plate, studs, *ropes]))]))
    g.write(out / "Gong.gltf")


def key(out):
    a = np.linspace(0, 2 * np.pi, 33)
    ring = tube(np.column_stack([np.cos(a) * 0.2, 0 * a, 0.22 + np.sin(a) * 0.2]), 0.055, 10, cap=False)
    inner = [tube([(np.cos(b) * 0.05, 0, 0.22 + np.sin(b) * 0.05), (np.cos(b) * 0.18, 0, 0.22 + np.sin(b) * 0.18)], 0.028, 6) for b in np.arange(3) * 2.094 + 0.52]
    bar = tube([(0, 0, 0.04), (0, 0, -0.46)], 0.05, 10)
    teeth = [box((0.16, 0.06, 0.07), (0.1, 0, z), 0.012) for z in (-0.42, -0.30)]
    g = Gltf()
    g.node("Key", g.mesh("Key", [(GOLD, join([ring, *inner, bar, *teeth]))]))
    g.write(out / "Key.gltf")


def pearl(out):
    g = Gltf()
    g.node("Pearl", g.mesh("Pearl", [(PEARL, ball((0, 0, 0), (0.3, 0.3, 0.3), 3))]))
    g.write(out / "Pearl.gltf")


def jelly(out):
    """The bell is one node and every arm another, so that they can trail behind."""
    r = np.array([0.0, 0.18, 0.36, 0.5, 0.58, 0.6, 0.56])
    z = np.array([0.46, 0.44, 0.35, 0.2, 0.04, -0.08, -0.14])
    outer = np.column_stack([r, z])[::-1]
    inner = np.column_stack([r * 0.88, z - 0.09])
    bell = lathe(np.vstack([inner[:-1], [[0.53, -0.16]], outer]), 32)
    a = np.arctan2(bell.pos[:, 1], bell.pos[:, 0])
    low = np.clip((0.2 - bell.pos[:, 2]) / 0.35, 0, 1)
    bell.pos[:, 2] += 0.035 * np.cos(a * 8) * low
    bell.color[:, 1] = np.clip(low * (0.55 + 0.45 * np.cos(a * 8)) + (bell.pos[:, 2] > 0.41), 0, 1)
    heart = ball((0, 0, 0.12), (0.2, 0.2, 0.13), 2, 1.0)
    g = Gltf()
    g.node("Bell", g.mesh("Bell", [(JELLY, bell), (GLOW, heart)]))
    for i in range(8):
        b = i * np.pi / 4
        t = np.linspace(0, 1, 9)
        length = 0.62 if i % 2 else 0.9
        arm = tube(np.column_stack([np.sin(t * 7 + i) * 0.05 * t, np.cos(t * 6 + i) * 0.05 * t, -t * length]), 0.05 * (1.05 - t), 6, cap=False)
        arm.color[:, 1] = np.repeat(t, 7)
        g.node(f"Arm{i}", g.mesh(f"Arm{i}", [(JELLY, arm)]), pos=(np.cos(b) * 0.36, np.sin(b) * 0.36, -0.02))
    g.write(out / "Jelly.gltf")


def fish_body(length, tall, wide, stripes, sides=20, rings=22):
    """A body along Y, nose at -Y. stripes(t, angle) is the green color."""
    t = np.linspace(0, 1, rings)
    shape = np.sin(np.pi * t ** 0.72) ** 0.8 * (1 - 0.35 * t) + 0.05
    a = np.linspace(0, 2 * np.pi, sides + 1)
    T, A = np.meshgrid(t, a, indexing="ij")
    S = np.repeat(shape[:, None], sides + 1, 1)
    pos = np.stack([np.sin(A) * S * wide, (T - 0.45) * length, np.cos(A) * S * tall * (1 + 0.15 * (np.cos(A) > 0))], -1).reshape(-1, 3)
    n = sides + 1
    q = (np.arange(rings - 1)[:, None] * n + np.arange(sides)).ravel()
    tri = np.concatenate([np.stack([q, q + 1, q + n + 1], 1), np.stack([q, q + n + 1, q + n], 1)])
    p = Part(pos, tri)
    if (p.normal * (pos - [0, 0, 0])).sum() < 0:
        p = Part(pos, tri[:, ::-1])
    nrm = p.normal.reshape(rings, n, 3)
    nrm[:, 0] = nrm[:, -1] = unit(nrm[:, 0] + nrm[:, -1])
    p.color[:, 1] = stripes(T, A).ravel()
    return p


def fin(points, thick=0.012, green=1.0):
    """A thin blade from an outline in the YZ plane."""
    p = np.asarray(points, float)
    k = len(p)
    pos = np.vstack([np.column_stack([np.full(k, s * thick), p]) for s in (1, -1)])
    fan = [(0, i, i + 1) for i in range(1, k - 1)]
    tri = fan + [(k + a, k + c, k + b) for a, b, c in fan]
    out = Part(np.vstack([pos[np.array(tri)].reshape(-1, 3)]), np.arange(len(tri) * 3).reshape(-1, 3))
    face = out.normal[:, 0]
    want = np.sign(out.pos[:, 0])
    if (face * want).sum() < 0:
        out = Part(out.pos, out.tri[:, ::-1])
    return out.with_color(g=green)


def archerfish(out):
    def stripes(t, a):
        band = np.clip(np.sin(t * 24 + 0.6) * 3, 0, 1) * (np.cos(a) > -0.25) * (t > 0.16) * (t < 0.86)
        return np.maximum(band, (t < 0.05) * 1.0)
    body = fish_body(1.5, 0.42, 0.24, stripes)
    nose = tube([(0, -0.62, 0.03), (0, -0.82, 0.09)], [0.11, 0.065], 10).with_color(g=1.0)
    back = fin([(0.0, 0.36), (0.12, 0.72), (0.3, 0.66), (0.5, 0.2)])
    belly = fin([(0.12, -0.36), (0.3, -0.66), (0.46, -0.52), (0.52, -0.14)])
    tail = fin([(0.0, 0.05), (0.38, 0.34), (0.3, 0.0), (0.38, -0.34), (0.0, -0.05)])
    sides = [fin([(0.0, 0.05), (0.26, 0.16), (0.3, -0.06), (0.0, -0.06)]).moved((s * 0.2, -0.18, -0.02),
             np.array([[0.8, s * 0.6, 0], [-s * 0.6, 0.8, 0], [0, 0, 1.0]])) for s in (-1, 1)]
    bake_ao([body], 0.5, 12, extra=[back, belly])
    # rings around the eyes and brows make it look as if it takes aim
    g = Gltf()
    g.node("Body", g.mesh("Body", [(FISH, join([body, nose, back, belly, *sides])), (EYE, eyes(0.165, -0.44, 0.13, 0.085)),
                                   (SKIN, join([tube([(s * 0.13, -0.58, 0.2), (s * 0.21, -0.36, 0.27)], 0.03, 6) for s in (-1, 1)]))]))
    g.node("Tail", g.mesh("Tail", [(FISH, tail)]), pos=(0, 0.76, 0.0))
    g.write(out / "Archerfish.gltf")


def silver(out):
    body = fish_body(0.42, 0.095, 0.05, lambda t, a: (np.cos(a) > 0.35) * 1.0, 10, 12)
    tail = fin([(0.18, 0.01), (0.31, 0.09), (0.27, 0.0), (0.31, -0.09), (0.18, -0.01)], 0.004)
    back = fin([(-0.03, 0.09), (0.05, 0.15), (0.12, 0.05)], 0.004)
    g = Gltf()
    g.node("Fish", g.mesh("Fish", [(SILVER, join([body, tail, back])), (EYE, eyes(0.036, -0.13, 0.02, 0.018))]))
    g.write(out / "SilverFish.gltf")


def turtle(out):
    """Big enough to stand on. The back is flat on top."""
    shell = ball((0, 0.05, 0), (1.05, 1.3, 0.5), 5)
    x, y = shell.pos[:, 0], shell.pos[:, 1]
    # plates like those of a real one: six-sided cells on the back
    centers = [(0, y0) for y0 in (-0.85, -0.3, 0.27, 0.82)] + [(s * 0.62, y0) for s in (-1, 1) for y0 in (-0.6, -0.02, 0.55)]
    d = np.sort(np.stack([np.hypot(x - a, y - b) for a, b in centers]), 0)
    seam = np.clip((d[1] - d[0]) / 0.09, 0, 1) * (shell.pos[:, 2] > -0.05)
    top = shell.pos[:, 2] > 0
    shell.pos += shell.normal * ((seam - 1) * 0.05 * top)[:, None]
    shell = Part(shell.pos, shell.tri, None, None, shell.color)
    shell.color[:, 1] = np.clip(1.15 - d[0] / 0.33, 0, 1) * top
    shell.color[:, 0] = 0.55 + 0.45 * seam
    rim = lathe([(1.0, -0.12), (1.14, -0.06), (1.16, 0.0), (1.05, 0.08)], 40)
    rim.pos = rim.pos * [1.0, 1.24, 1] + [0, 0.05, 0]
    head = ball((0, -1.72, 0.10), (0.30, 0.40, 0.27), 3)
    neck = tube([(0, -1.0, -0.02), (0, -1.45, 0.06)], [0.27, 0.22], 14)
    mouth = tube([(np.sin(b) * 0.26, -1.74 - np.cos(b) * 0.34, 0.03 + 0.03 * abs(np.sin(b))) for b in np.linspace(-1, 1, 9)], 0.018, 5)
    tail = tube([(0, 1.25, -0.05), (0, 1.75, -0.02)], [0.14, 0.02], 8)
    spots = [ball((s * 0.2, -1.62 + 0.14 * i, 0.31 - 0.03 * i), (0.05, 0.06, 0.03), 1, 1.0) for s in (-1, 1) for i in range(2)]
    bake_ao([shell, rim], 0.5, 12, extra=[neck])
    g = Gltf()
    g.node("Body", g.mesh("Body", [(SHELL, join([shell, rim])), (SKIN, join([head, neck, tail, mouth, *spots])), (EYE, eyes(0.235, -1.86, 0.17, 0.065))]))
    for i in range(4):
        s = 1 if i % 2 == 0 else -1
        front = i < 2
        t = np.linspace(0, 1, 10)
        length = 1.25 if front else 0.7
        width = (0.34 if front else 0.26) * np.sin(np.pi * np.clip(t * 0.9 + 0.12, 0, 1)) ** 0.7
        mid = np.column_stack([s * t * length, t ** 1.6 * (0.55 if front else 0.45), -0.05 * t])
        ring = np.linspace(0, 2 * np.pi, 11)
        pos = np.concatenate([m + np.column_stack([0 * ring, np.cos(ring) * w, np.sin(ring) * w * 0.22]) for m, w in zip(mid, width)])
        q = (np.arange(9)[:, None] * 11 + np.arange(10)).ravel()
        tri = np.concatenate([np.stack([q, q + 1, q + 12], 1), np.stack([q, q + 12, q + 11], 1)])
        p = Part(pos, tri if s < 0 else tri[:, ::-1])
        up = p.normal[np.arange(len(pos)) % 11 == 2][:, 2].mean()
        p = p if up > 0 else Part(pos, p.tri[:, ::-1])
        p.color[:, 1] = np.clip(np.sin(pos[:, 0] * 14) * np.sin(pos[:, 1] * 17) * 3 - 0.8, 0, 1)
        at = (s * 0.72, -0.72, -0.1) if front else (s * 0.62, 0.95, -0.1)
        g.node(f"Flipper{i}", g.mesh(f"Flipper{i}", [(SKIN, p)]), pos=at)
    g.write(out / "Turtle.gltf")


def weed(out):
    rng = np.random.default_rng(5)
    leaves, bulbs, flowers = [], [], []
    for i in range(34):
        a, r = rng.uniform(0, 2 * np.pi), 1.1 * np.sqrt(rng.random())
        foot = np.array([np.cos(a) * r, np.sin(a) * r, 0])
        h = rng.uniform(0.5, 1.15)
        t = np.linspace(0, 1, 7)
        lean = rng.normal(0, 0.25, 2)
        path = foot + np.column_stack([lean[0] * t ** 2 + 0.05 * np.sin(t * 8 + i), lean[1] * t ** 2 + 0.05 * np.cos(t * 8 + i), t * h])
        leaf = tube(path, 0.05 * np.sin(np.pi * (0.15 + 0.8 * t)) + 0.012, 6, cap=False)
        leaf.color[:, 1] = np.repeat(t, 7)
        leaves.append(leaf)
        if i % 3 == 0:
            bulbs.append(ball(path[-1], (0.09, 0.09, 0.11), 1))
            for k in range(6):
                b = k * np.pi / 3
                flowers.append(ball(path[-1] + [np.cos(b) * 0.16, np.sin(b) * 0.16, 0.08], (0.12, 0.12, 0.05), 1, 1.0))
    g = Gltf()
    g.node("Weed", g.mesh("Weed", [(WEED, join(leaves)), (GLOW, join(bulbs))]))
    g.write(out / "Weed.gltf")
    g = Gltf()
    g.node("Open", g.mesh("Open", [(GLOW, join(flowers))]))
    g.write(out / "WeedOpen.gltf")


def hanging_vines(out):
    """Strands with leaves that hang down from an edge, in three lengths."""
    for n, (length, strands) in enumerate(((3.5, 3), (6.0, 4), (9.0, 3)), 1):
        rng = np.random.default_rng(60 + n)
        stems, leaves = [], []
        for k in range(strands):
            tall = length * rng.uniform(0.55, 1.0)
            t = np.linspace(0, 1, 12)
            foot = rng.uniform(-0.6, 0.6, 2)
            path = np.column_stack([foot[0] + 0.10 * np.sin(t * 7 + k), foot[1] + 0.10 * np.cos(t * 5 + k * 2), -t * tall])
            stem = tube(path, 0.035 * (1.1 - t), 5, cap=False)
            stem.uv = np.full((len(stem.pos), 2), 0.5)
            stem.color = np.column_stack([np.repeat(t, 6) * 0.4, np.zeros(72), np.full(72, 0.4), np.full(72, 0.6)])
            stems.append(stem)
            for h in np.arange(0.15, tall, 0.17):
                a = rng.uniform(0, 2 * np.pi)
                p = [np.interp(h / tall, t, path[:, i]) for i in range(3)]
                blade = leaf(rng.uniform(0.24, 0.40), 0.20, 0.7, 0.2, 3)
                way = basis([0.35 * np.cos(a), 0.35 * np.sin(a), 1.0], (np.cos(a), np.sin(a), -0.8))
                blade = blade.moved(p, way)
                bright = rng.random()
                blade.color = np.column_stack([np.full(len(blade.pos), 0.4 * h / tall), 0.4 * blade.uv[:, 1], np.full(len(blade.pos), bright),
                                               np.full(len(blade.pos), 0.65 + 0.35 * bright)])
                leaves.append(blade)
        write_model(out / f"HangingVine{n}", [("Vine", False, [("Nature/TaroLeaf", join(stems + leaves))])])


def main():
    out = Path(sys.argv[1]) / "Models" / "Temple"
    out.mkdir(parents=True, exist_ok=True)
    for build in (gong, key, pearl, jelly, archerfish, silver, turtle, weed, hanging_vines):
        build(out)


if __name__ == "__main__":
    main()
