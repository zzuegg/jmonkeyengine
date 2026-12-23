"""Models of Frostcap Springs: pines, rocks, ice crystals, the tray, the giant's horn, the porcupine and the snow monkey.

Usage: python frost_models.py <resources directory of the platformer>
Blender's axes; the front of every model looks along -Y, which is +Z in the game.
Vertex colors: R ambient occlusion, G snow on top (or the second color), B random tint.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, bake_ao, box, icosphere, join, rot_axis, rot_z, smooth_normals, tube, unit, write_model  # noqa: E402
from nature_models import rock as nature_rock  # noqa: E402
from volume import waves  # noqa: E402

ROCK, ICE, WOOD, BRASS = "Frost/Rock", "Frost/Ice", "Nature/Planks", "Cove/Brass"
NEEDLES, BARK, SNOW, PAINT = "Frost/Needles", "Frost/Bark", "Frost/Powder", "Frost/Paint"
HIDE, SKIN, QUILL, COAL, SHINE = "Frost/Hide", "Frost/Snout", "Frost/Quill", "Frost/Coal", "Frost/Shine"


def ball(size, at=(0, 0, 0), detail=3, squash=(1, 1, 1)):
    p = icosphere(detail, 1.0)
    q = p.pos * size * np.array(squash)
    n = unit(p.pos / np.array(squash))
    return Part(q + at, p.tri, None, n)


def pine(seed, height, tiers, radius):
    """Skirts of drooping branches. Every branch carries snow that is thicker at its root."""
    rng = np.random.default_rng(seed)
    green, white = [], []
    z = height * 0.17
    for i in range(tiers):
        t = i / (tiers - 1)
        r = radius * (1 - 0.80 * t) * rng.uniform(0.93, 1.07)
        rise = height * 0.86 / tiers * (1.75 - 0.35 * t)
        count = int(round(11 - 5 * t))
        turn = rng.uniform(0, 6)
        rows = 6
        per = count * 6
        a = np.arange(per + 1) / per * 2 * np.pi
        s = np.linspace(0, 1, rows)[:, None]                   # 0 at the trunk, 1 at the tips
        lobe = 0.5 + 0.5 * np.cos(a * count)[None]             # 1 in the middle of a branch
        size = 1 + 0.10 * np.sin(a * 2 + turn)[None]
        out = r * size * (0.10 + 0.90 * s) * (1 - 0.34 * (1 - lobe) * s ** 1.2)
        up = z + rise * (1 - s) ** 1.25 - 0.10 * r * s ** 3 * lobe - 0.16 * r * (1 - lobe) * s + 0.05 * r * np.sin(a * 3 + turn)[None] * s
        x, y = out * np.cos(a + turn)[None], out * np.sin(a + turn)[None]

        def skirt(lift, inner, keep):
            p = np.stack([x * keep, y * keep, up + lift], -1).reshape(-1, 3)
            k = np.arange((rows - 1) * per).reshape(rows - 1, per) + np.arange(rows - 1)[:, None]
            k = k.ravel()
            w = per + 1
            tri = np.concatenate([np.stack([k, k + w, k + w + 1], 1), np.stack([k, k + w + 1, k + 1], 1)])
            return Part(p, tri if inner else tri[:, ::-1])
        top = skirt(0, True, 1.0)
        if top.normal[:, 2].mean() < 0:
            top = Part(top.pos, top.tri[:, ::-1])
        seam = top.normal.reshape(rows, per + 1, 3)
        seam[:, 0] = seam[:, -1] = unit(seam[:, 0] + seam[:, -1])
        shade = np.broadcast_to(0.55 + 0.45 * s, (rows, per + 1)).ravel()
        cover = np.clip(1.25 - 0.95 * s ** 1.6 + 0.5 * (lobe - 0.6), 0, 1).ravel()
        top.with_color(r=shade, g=cover, b=rng.random())
        under = Part(top.pos - [0, 0, 0.05], top.tri[:, ::-1], None, -top.normal, top.color.copy()).with_color(r=0.35 * shade, g=0.0)
        green += [top, under]
        # a pad of snow on some branches
        for b in range(count):
            if rng.random() < 0.55:
                angle = 2 * np.pi * b / count + turn
                where = rng.uniform(0.5, 0.72)
                j = (0.10 + 0.90 * where) * r
                h = z + rise * (1 - where) ** 1.25
                pad = ball(0.24 * r, (0, 0, 0), 2, (1.25, 0.62, 0.34))
                white.append(pad.moved(np.array([np.cos(angle) * j, np.sin(angle) * j, h + 0.02 * r]),
                                       rot_z(angle) @ rot_axis((0, 1, 0), 0.62)).with_color(r=0.95, b=rng.random()))
        z += height * 0.86 / tiers
    white.append(ball(0.16 * radius, (0, 0, height * 1.05), 2, (1, 1, 1.5)))
    trunk = tube([(0, 0, -0.4), (0, 0, height * 0.5), (0, 0, height * 0.9)], [0.10 * radius + 0.05, 0.07 * radius, 0.03], 9).with_color(r=0.6)
    return [("Pine", True, [(BARK, trunk)]), ("Branches", False, [(NEEDLES, join(green)), (SNOW, join(white))])]


def crystals(seed, size, count):
    rng = np.random.default_rng(seed)
    parts = []
    for i in range(count):
        lean = rng.normal(0, 0.34, 2) if i else np.zeros(2)
        way = unit([lean[0], lean[1], 1])
        length = size * (1 if i == 0 else rng.uniform(0.35, 0.75))
        r = length * rng.uniform(0.13, 0.19)
        foot = np.array([lean[0], lean[1], 0]) * size * 0.55 - way * 0.25 * size
        z = way
        x = unit(np.cross(z, [0.31, 0.77, 0.55]))
        y = np.cross(z, x)
        a = np.radians(60 * np.arange(6)) + rng.random()
        ring = np.cos(a)[:, None] * x + np.sin(a)[:, None] * y
        low, high, tip = foot + ring * r * 0.8, foot + ring * r + z * length, foot + z * length * 1.28 + ring[0] * r * 0.35
        pos, tri = [], []
        for k in range(6):
            n = (k + 1) % 6
            for quad in ([low[k], low[n], high[n], high[k]], [high[k], high[n], tip]):
                b = len(pos)
                pos += quad
                tri += [(b, b + j, b + j + 1) for j in range(1, len(quad) - 1)]
        parts.append(Part(np.array(pos), np.array(tri)).with_color(b=rng.random()))
    part = join(parts)
    bake_ao([part], size * 0.5, 20, ground=0.0)
    return [("Crystals", True, [(ICE, part.with_color(g=0))])]


def rock(seed, size, flat):
    (name, solid, parts), = nature_rock(seed, size, flat)
    return [(name, solid, [(ROCK, p) for _, p in parts])]


def tray(resources):
    """A round tin tray with a rolled edge and two handles, and a painted face in its middle."""
    a = np.linspace(0, 2 * np.pi, 41)
    profile = [(0.0, 0.03), (0.50, 0.03), (0.60, 0.05), (0.68, 0.13), (0.72, 0.17), (0.755, 0.165), (0.75, 0.14), (0.69, 0.09), (0.61, 0.02), (0.50, 0.0), (0.0, 0.0)]
    pos = np.array([[np.cos(t) * r, np.sin(t) * r * 1.12, z] for r, z in profile for t in a])
    n = len(a)
    k = (np.arange(len(profile) - 1)[:, None] * n + np.arange(n - 1)[None]).ravel()
    tri = np.concatenate([np.stack([k, k + n, k + n + 1], 1), np.stack([k, k + n + 1, k + 1], 1)])
    tri = tri[np.linalg.norm(np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]]), axis=1) > 1e-9]
    dish = Part(pos, tri)
    if dish.normal[n + 3, 2] < 0:
        dish = Part(pos, tri[:, ::-1])
    handles = [tube([(s * 0.70, -0.2, 0.15), (s * 0.82, -0.15, 0.22), (s * 0.85, 0, 0.24), (s * 0.82, 0.15, 0.22), (s * 0.70, 0.2, 0.15)], 0.028, 8) for s in (-1, 1)]
    g = Gltf()
    g.node("Tray", g.mesh("Tray", [(PAINT, dish), (BRASS, join(handles))]))
    g.write(resources / "Models" / "Frost" / "Tray.gltf")


def horn(resources):
    """A long wooden horn that curves up at its end. The mouthpiece is at the origin, the bell 7 m away along -Y."""
    t = np.linspace(0, 1, 40)
    y = -7.0 * t
    z = 1.05 + 0.25 * t + 1.7 * np.clip((t - 0.66) / 0.34, 0, 1) ** 2.2
    r = 0.10 + 0.16 * t + 0.75 * np.clip((t - 0.80) / 0.20, 0, 1) ** 2.4
    path = np.column_stack([0 * t, y, z])
    outer = tube(path, r, 20, uv_scale=(2, 0.6), cap=False)
    inner = tube(path[24:], r[24:] - 0.05, 20, uv_scale=(2, 0.6), cap=False)
    inner = Part(inner.pos, inner.tri[:, ::-1], inner.uv, -inner.normal, inner.color).with_color(r=0.45)
    bands = [tube(path[i:i + 2], r[i] + 0.025, 20, cap=True) for i in (2, 9, 16, 23, 30)]
    a = np.linspace(0, 2 * np.pi, 25)
    end, way = path[-1], unit(path[-1] - path[-2])
    side, up = np.array([1.0, 0, 0]), np.cross(np.array([1.0, 0, 0]), way)
    bands.append(tube([end + (np.cos(k) * side + np.sin(k) * up) * (r[-1] - 0.02) for k in a], 0.05, 8, cap=False))
    funnel = tube([(0, 0.55, 1.05), (0, 0.25, 1.05), (0, 0, 1.05)], [0.62, 0.30, 0.13], 20, cap=False)
    back = Part(funnel.pos, funnel.tri[:, ::-1], funnel.uv, -funnel.normal, funnel.color.copy()).with_color(r=0.5)
    legs = []
    for at in (1.4, 4.4):
        h = np.interp(at / 7, t, z)
        for s in (-1, 1):
            legs.append(tube([(s * 0.75, -at, -0.3), (-s * 0.18, -at, h + 0.12)], 0.075, 8, uv_scale=(1, 0.6)))
    parts = [(WOOD, join([outer, inner, *legs])), (BRASS, join([*bands, funnel, back]))]
    bake_ao([p for _, p in parts], 0.6, 14)
    g = Gltf()
    g.node("Horn", g.mesh("Horn", parts))
    g.write(resources / "Models" / "Frost" / "Horn.gltf")


def quill(foot, way, length, r, rng):
    p = tube([foot, foot + way * length * 0.55, foot + way * length], [r, r * 0.85, r * 0.12], 6, cap=False)
    s = ((p.pos - foot) @ way) / length
    return p.with_color(g=np.clip(s * 1.3, 0, 1), b=rng.random())


def porcupine(resources):
    """Round and curious, with ember-tipped quills. Body, head and four paws are nodes, for the hop of its trot."""
    rng = np.random.default_rng(12)
    f = waves(70)
    g = Gltf()
    body = ball(0.42, (0, 0.05, 0.44), 4, (0.92, 1.12, 0.90))
    q = body.pos
    body.pos = q + body.normal * (0.018 * f(q[:, 0] * 9, q[:, 1] * 9 + q[:, 2] * 7))[:, None]
    belly = ball(0.30, (0, -0.10, 0.30), 3, (0.85, 1.0, 0.72))
    quills = []
    i = 0
    while i < 170:
        d = unit(rng.normal(size=3) + [0, 0.35, 0.55])
        if d[1] < -0.45 or d[2] < -0.05:
            continue
        foot = np.array([0, 0.05, 0.44]) + d * 0.42 * np.array([0.90, 1.08, 0.87])
        way = unit(d + [0, 0.75, 0.10] + rng.normal(0, 0.10, 3))
        quills.append(quill(foot, way, rng.uniform(0.30, 0.44) * (0.75 + 0.35 * max(d[2], 0)), 0.021, rng))
        i += 1
    hide = join([body, belly])
    bake_ao([hide], 0.5, 16, ground=0.0)
    g.node("Body", g.mesh("Body", [(HIDE, hide), (QUILL, join(quills))]))
    # the head is at its own place, so that it can look around
    head = ball(0.235, (0, 0, 0), 4, (1.0, 1.0, 0.92))
    snout = join([ball(0.135, (0, -0.215, -0.045), 3, (1.0, 1.25, 0.85)), ball(0.075, (0.13, -0.09, -0.085), 2), ball(0.075, (-0.13, -0.09, -0.085), 2)])
    nose = ball(0.052, (0, -0.385, -0.01), 2, (1.2, 0.9, 0.9))
    white = join([ball(0.064, (s * 0.095, -0.185, 0.075), 3) for s in (-1, 1)])
    pupil = join([ball(0.040, (s * 0.092, -0.224, 0.078), 2) for s in (-1, 1)])
    glint = join([ball(0.012, (s * 0.092 + 0.014, -0.262, 0.096), 1) for s in (-1, 1)])
    ears = join([ball(0.075, (s * 0.19, 0.02, 0.15), 2, (0.9, 0.45, 1)) for s in (-1, 1)])
    tuft = []
    for k in range(26):
        d = unit(np.array([rng.normal(0, 0.5), 0.55, rng.uniform(0.4, 1.3)]))
        tuft.append(quill(d * 0.21, unit(d + [0, 0.7, 0]), rng.uniform(0.14, 0.24), 0.016, rng))
    fur = join([head, ears])
    bake_ao([fur, snout], 0.3, 14)
    g.node("Head", g.mesh("Head", [(HIDE, fur), (SKIN, snout), (COAL, join([nose, pupil])), (SHINE, join([white, glint])), (QUILL, join(tuft))]),
           pos=(0, -0.44, 0.47))
    for name, x, y in (("PawFL", 0.19, -0.24), ("PawFR", -0.19, -0.24), ("PawBL", 0.21, 0.30), ("PawBR", -0.21, 0.30)):
        paw = join([ball(0.085, (0, -0.035, 0.06), 2, (0.9, 1.35, 0.75)), tube([(0, 0, 0.05), (0, 0, 0.26)], 0.07, 8)])
        g.node(name, g.mesh(name, [(SKIN, paw)]), pos=(x, y, 0))
    g.write(resources / "Models" / "Frost" / "Porcupine.gltf")


def snow_monkey(resources):
    """The head and an arm. The body is the snowball itself. The head is one unit in radius, and scaled by the game."""
    f, h = waves(81), waves(82)
    g = Gltf()

    def lumpy(p, much):
        q = p.pos
        p.pos = q + p.normal * (much * f(q[:, 0] * 2.1 + q[:, 2], q[:, 1] * 2.1) + 0.5 * much * h(q[:, 0] * 5, q[:, 1] * 5 + q[:, 2] * 4))[:, None]
        p.normal = smooth_normals(p.pos, p.tri)
        return p
    skull = lumpy(ball(1.0, (0, 0, 0), 5, (1.0, 0.95, 0.95)), 0.035)
    ears = [lumpy(ball(0.40, (s * 1.0, 0.10, 0.12), 4, (0.65, 0.45, 1)), 0.02) for s in (-1, 1)]
    muzzle = lumpy(ball(0.55, (0, -0.72, -0.28), 4, (1.12, 0.72, 0.72)), 0.02)
    brow = lumpy(ball(0.40, (0, -0.72, 0.42), 4, (1.65, 0.55, 0.42)), 0.02)
    snow = join([skull, *ears, muzzle, brow])
    bake_ao([snow], 0.7, 20)
    coal = [ball(0.135, (s * 0.33, -0.88, 0.16), 2, (1, 0.7, 1.1)) for s in (-1, 1)]
    coal += [ball(0.05, (s * 0.09, -1.12, -0.10), 1) for s in (-1, 1)]
    for k in np.linspace(-1, 1, 9):                            # a wide smile of little stones
        x = 0.42 * k
        coal.append(ball(0.050, (x, -1.085 + 0.24 * k * k, -0.44 + 0.13 * k * k), 1))
    leaves = []
    rng = np.random.default_rng(5)
    for k in range(5):                                         # a tuft of pine on his head
        way = unit([rng.normal(0, 0.45), rng.normal(0.1, 0.35), 1])
        leaves.append(quill(np.array([0, 0, 0.88]), way, rng.uniform(0.45, 0.75), 0.07, rng).with_color(g=0.0))
    g.node("Head", g.mesh("Head", [(SNOW, snow), (COAL, join(coal)), (NEEDLES, join(leaves))]))
    arm = []
    for k, (z, r) in enumerate(((0.02, 0.17), (0.22, 0.15), (0.42, 0.14), (0.62, 0.135), (0.82, 0.14))):
        arm.append(ball(r, (0.02 * np.sin(k * 2), 0, z), 3))
    arm.append(ball(0.20, (0, 0, 1.03), 3, (1, 0.8, 1.1)))
    arm += [ball(0.075, (x, 0, 1.24 - abs(x) * 0.35), 2, (0.8, 0.8, 1.5)) for x in (-0.13, 0, 0.13)] + [ball(0.075, (0.19, -0.05, 1.02), 2, (1.3, 0.8, 0.9))]
    arm = lumpy(join(arm), 0.012)
    bake_ao([arm], 0.3, 14)
    g.node("Arm", g.mesh("Arm", [(SNOW, arm)]))
    g.write(resources / "Models" / "Frost" / "SnowMonkey.gltf")


def main():
    resources = Path(sys.argv[1])
    out = resources / "Models" / "Frost"
    write_model(out / "PineTall", pine(1, 9.5, 8, 2.5))
    write_model(out / "PineMedium", pine(2, 6.4, 6, 1.95))
    write_model(out / "PineSmall", pine(3, 3.4, 5, 1.25))
    write_model(out / "RockLarge", rock(41, 2.6, 0.95))
    write_model(out / "RockMedium", rock(42, 1.4, 0.8))
    write_model(out / "RockSmall", rock(43, 0.7, 0.75))
    write_model(out / "Crystals", crystals(6, 1.7, 7))
    write_model(out / "CrystalsLarge", crystals(9, 3.4, 9))
    tray(resources)
    horn(resources)
    porcupine(resources)
    snow_monkey(resources)


if __name__ == "__main__":
    main()
