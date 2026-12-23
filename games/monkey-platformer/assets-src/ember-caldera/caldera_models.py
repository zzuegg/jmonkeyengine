"""Models of Ember Caldera: the ember imp, the metronome golem and the mine cart.

Usage: python caldera_models.py <resources directory of the platformer>
Blender's axes; the front of every model looks along -Y, which is +Z in the game.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, bake_ao, box, icosphere, join, rot_axis, tube, unit  # noqa: E402
from volume import waves  # noqa: E402

BASALT, VEIN, WOOD, BRASS, EYE = "Caldera/Basalt", "Caldera/Vein", "Nature/Planks", "Cove/Brass", "Caldera/Eye"
HIP = 1.35


def flat(part):
    """Hard edges: every triangle gets its own corners."""
    pos = part.pos[part.tri].reshape(-1, 3)
    n = np.repeat(unit(np.cross(pos[1::3] - pos[0::3], pos[2::3] - pos[0::3])), 3, axis=0)
    return Part(pos, np.arange(len(pos)).reshape(-1, 3), None, n, part.color[part.tri].reshape(-1, 4))


def rock(seed, size, at=(0, 0, 0), detail=2, rough=0.14):
    """A chiselled boulder."""
    p = icosphere(detail, 1.0)
    f, g = waves(seed), waves(seed + 50)
    q = p.pos
    p.pos = q * (1 + rough * f(q[:, 0] * 1.3 + q[:, 2], q[:, 1] * 1.3)[:, None] + rough * 0.6 * g(q[:, 0] * 2.6, q[:, 1] * 2.6 - q[:, 2] * 2)[:, None])
    p.pos = p.pos * size + at
    return flat(p).with_color(b=0.3 + 0.4 * np.random.default_rng(seed).random())


def prism(radius, z0, z1, at=(0, 0), top=0.92, sides=6, turn=0.0):
    a = np.linspace(0, 2 * np.pi, sides, endpoint=False) + turn
    ring = np.column_stack([np.cos(a), np.sin(a)])
    low = np.column_stack([ring * radius, np.full(sides, z0)])
    mid = np.column_stack([ring * radius, np.full(sides, z1 - 0.05)])
    high = np.column_stack([ring * radius * top, np.full(sides, z1)])
    pos = np.vstack([low, mid, high, [[0, 0, z0], [0, 0, z1]]])
    tri = []
    for i in range(sides):
        k = (i + 1) % sides
        for r in (0, sides):
            tri += [(r + i, r + k, r + sides + k), (r + i, r + sides + k, r + sides + i)]
        tri += [(3 * sides, k, i), (3 * sides + 1, 2 * sides + i, 2 * sides + k)]
    p = Part(pos + [at[0], at[1], 0], tri)
    return flat(p)


def plates(radius, squash, gap, thick, detail=1):
    """A crust that broke into plates, for a ball with a glowing core."""
    s = icosphere(detail, 1.0)
    out = []
    rng = np.random.default_rng(5)
    for t in s.tri:
        c = s.pos[t]
        m = c.mean(0)
        inner = m + (c - m) * (1 - gap)
        r = radius * rng.uniform(0.97, 1.05)
        a, b = unit(inner) * (r - thick), unit(m + (inner - m) * 0.86) * r
        pos = np.vstack([a, b])
        tri = [(3, 4, 5)]
        for i in range(3):
            k = (i + 1) % 3
            tri += [(i, k, 3 + k), (i, 3 + k, 3 + i)]
        out.append(flat(Part(pos * squash, tri)).with_color(b=rng.random()))
    return join(out)


def horn(foot, way, length, radius, bend):
    t = np.linspace(0, 1, 7)
    path = np.asarray(foot) + np.outer(t * length, unit(way)) + np.outer(t ** 2, bend)
    return tube(path, radius * (1.02 - t), 7, cap=False)


def eye(at, size, tilt):
    """A lens that lies in the face and looks forward, cut off by an angry lid."""
    a = np.linspace(0, 2 * np.pi, 14, endpoint=False)
    ring = np.column_stack([np.cos(a) * size, np.full(14, 0.0), np.sin(a) * size * 1.2])
    lid = 0.42 * size + tilt * ring[:, 0]
    ring[:, 2] = np.minimum(ring[:, 2], lid)
    pos = np.vstack([ring, [[0, -size * 0.45, 0]]]) + at
    tri = [(14, i, (i + 1) % 14) for i in range(14)]
    p = Part(pos, tri)
    return p if p.normal[:, 1].mean() < 0 else Part(pos, np.array(tri)[:, ::-1])


def imp(resources):
    squash = np.array([1, 0.95, 1.08])
    core = icosphere(3, 0.345)
    core.pos = core.pos * squash
    shell = plates(0.395, squash, 0.17, 0.07)
    # The face stays open: no plates in front of the eyes
    middle = shell.pos[shell.tri].mean(1)
    keep = ~((middle[:, 1] < -0.24) & (np.abs(middle[:, 2] - 0.02) < 0.19) & (np.abs(middle[:, 0]) < 0.27))
    shell = Part(shell.pos, shell.tri[keep], None, shell.normal, shell.color)
    horns = [horn((s * 0.17, 0, 0.32), (s * 0.55, 0.05, 1), 0.24, 0.075, (-s * 0.05, 0.02, 0.06)) for s in (-1, 1)]
    feet = [rock(3 + s, 0.12, (s * 0.17, -0.06, -0.37), 1) for s in (-1, 1)]
    tail = horn((0, 0.30, -0.10), (0, 1, 0.35), 0.30, 0.09, (0, 0.02, 0.16))
    flame = [horn((x, y, 0.33), (x * 1.2, 0.35, 1), h, 0.07, (0, 0.10, 0)) for x, y, h in ((0, 0, 0.30), (0.07, 0.06, 0.2), (-0.07, 0.05, 0.22))]
    stone = join([shell, *map(flat, horns), *feet])
    bake_ao([stone], 0.3, 16)
    eyes = join([eye((s * 0.125, -0.335, 0.05), 0.085, s * 0.45) for s in (-1, 1)])
    g = Gltf()
    # The origin is between the feet
    up = np.array([0, 0, 0.46])
    g.node("Body", g.mesh("Body", [(BASALT, stone.moved(up)), (VEIN, join([core, tail, *flame]).moved(up)), (EYE, eyes.moved(up))]))
    g.write(resources / "Models" / "Caldera" / "Imp.gltf")


def golem(resources):
    rng = np.random.default_rng(9)
    g = Gltf()
    # The hips: a bundle of columns on heavy feet, glowing at the joint
    bundle = []
    for i in range(6):
        a = i * np.pi / 3 + 0.3
        bundle.append(prism(0.46, -0.3, rng.uniform(0.75, 1.15), (np.cos(a) * 0.72, np.sin(a) * 0.72)))
    bundle.append(prism(0.50, 0, 1.2))
    feet = [rock(20 + i, 0.52, (np.cos(a) * 1.05, np.sin(a) * 1.05, 0.12), 2) for i, a in enumerate(np.radians([20, 160, 200, 340]))]
    stone = join(bundle + feet)
    joint = icosphere(3, 0.46)
    joint.pos = joint.pos + [0, 0, HIP - 0.08]
    bake_ao([stone], 1.2, 20)
    g.node("Hips", g.mesh("Hips", [(BASALT, stone), (VEIN, joint)]))
    # The neck: discs of rock with fire between them, and the sliding weight of a metronome
    discs, fire = [], [tube([(0, 0, 0.1), (0, 0, 4.0)], 0.15, 8)]
    z = 0.35
    for i in range(9):
        h = 0.27
        discs.append(prism(0.34 - 0.012 * i, z, z + h, sides=7, turn=rng.random()))
        z += h + 0.105
    weight = [prism(0.62, 1.55, 2.05, sides=6, top=0.86), prism(0.53, 1.45, 1.55, sides=6, top=1)]
    fire.append(prism(0.63, 1.76, 1.86, sides=6, top=1))
    head = rock(31, 0.86, (0, 0, 4.6), 3, 0.10)
    brow = [box((0.62, 0.34, 0.26), bevel=0.06, segments=1).moved((s * 0.33, -0.68, 4.93), rot_axis((0, 1, 0), s * 0.32)) for s in (-1, 1)]
    jaw = [box((0.95, 0.5, 0.3), (0, -0.52, 4.10), bevel=0.08, segments=1)]
    teeth = [prism(0.085, 4.2, 4.42, (x, -0.78), top=0.4, sides=5) for x in (-0.3, -0.1, 0.12, 0.31)]
    crown = [prism(0.17, 5.1, 5.1 + h, (x, y), sides=6) for x, y, h in ((0, 0.1, 0.42), (0.32, 0.12, 0.28), (-0.31, 0.15, 0.32), (0.1, -0.2, 0.2))]
    mouth = box((0.72, 0.2, 0.2), (0, -0.72, 4.27), bevel=0)
    up = join(discs + weight + [head] + [flat(p) for p in brow + jaw] + teeth + crown)
    bake_ao([up], 0.8, 16)
    eyes = join([eye((s * 0.31, -0.86, 4.70), 0.15, s * 0.55) for s in (-1, 1)])
    g.node("Neck", g.mesh("Neck", [(BASALT, up), (VEIN, join([*fire, mouth])), (EYE, eyes)]), pos=(0, 0, HIP))
    g.write(resources / "Models" / "Caldera" / "Golem.gltf")


def cart(resources):
    rng = np.random.default_rng(3)
    wood, metal, glow = [], [], []

    def board(size, at, grain, tilt=None):
        p = box(size, bevel=0.012, segments=1, uv_scale=0.62, uv_offset=(rng.integers(4) * 0.25 + 0.02, rng.random()), grain=grain)
        wood.append(p.moved(at, tilt).with_color(b=rng.random()))
    for i in range(6):
        board((0.23, 1.8, 0.06), (-0.60 + 0.24 * i, 0, -0.03), 1)
    for s in (-1, 1):
        for k in range(3):
            lean = rot_axis((0, 1, 0), s * 0.16)
            board((0.05, 1.94 + 0.05 * k, 0.215), (s * (0.75 + 0.036 * k), 0, 0.10 + 0.22 * k), 1, lean)
            board((1.46 + 0.07 * k, 0.05, 0.215), (0, s * (0.94 + 0.030 * k), 0.10 + 0.22 * k), 0, rot_axis((1, 0, 0), -s * 0.13))
    corners = [(-0.85, -1.03), (0.85, -1.03), (0.85, 1.03), (-0.85, 1.03), (-0.85, -1.03)]
    metal.append(tube([(x, y, 0.66) for x, y in corners], 0.035, 8))
    for s in (-1, 1):
        for t in (-1, 1):
            metal.append(tube([(s * 0.72, t * 0.92, -0.05), (s * 0.85, t * 1.03, 0.66)], 0.045, 6))
            a = np.linspace(0, 2 * np.pi, 21)
            x = s * 0.62
            metal.append(tube([(x, t * 0.55 + np.cos(k) * 0.20, -0.26 + np.sin(k) * 0.20) for k in a], 0.05, 6, cap=False))
            for k in a[:-1:5]:
                metal.append(tube([(x, t * 0.55, -0.26), (x, t * 0.55 + np.cos(k) * 0.2, -0.26 + np.sin(k) * 0.2)], 0.022, 5, cap=False))
    for t in (-1, 1):
        metal.append(tube([(-0.7, t * 0.55, -0.26), (0.7, t * 0.55, -0.26)], 0.04, 8))
    # A lamp at the front
    metal.append(tube([(0, -1.0, 0.62), (0, -1.12, 0.80), (0, -1.14, 0.95)], 0.025, 6))
    glow.append(icosphere(2, 0.10).moved((0, -1.14, 0.84)))
    metal.append(prism(0.14, 0.93, 1.0, (0, -1.14), top=0.3, sides=8))
    metal.append(prism(0.12, 0.70, 0.75, (0, -1.14), top=1, sides=8))
    parts = [(WOOD, join(wood)), (BRASS, join(metal))]
    bake_ao([p for _, p in parts], 0.8, 16)
    g = Gltf()
    g.node("Cart", g.mesh("Cart", [*parts, (VEIN, join(glow))]))
    g.write(resources / "Models" / "Caldera" / "Cart.gltf")


def main():
    resources = Path(sys.argv[1])
    imp(resources)
    golem(resources)
    cart(resources)


if __name__ == "__main__":
    main()
