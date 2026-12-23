"""Builds the creatures, plants and furniture of Canopy City.

Functions take and return Blender coordinates (Z up). Whatever looks somewhere looks along -Y, which is +Z in the game.
The material Canopy/Critter moves limbs: alpha is 1 where nothing moves and 0 at the tip of a leg or wing.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "mango-cove"))
from artlib import (Part, bake_ao, basis, box, icosphere, join, rot_axis, rot_z, tube, unit, write_model)  # noqa: E402
from cove_props import beam, finish, lathe, rope, sagging, thatch_cone  # noqa: E402
from nature_models import canopy, leaf  # noqa: E402

WOOD, FINE, ROPE, BARK, THATCH, BRASS = "Nature/Planks", "Canopy/FineWood", "Nature/Rope", "Nature/Bark", "Nature/Thatch", "Cove/Brass"
MOSS, COMB, HONEY, RUG, LEAF = "Canopy/Moss", "Canopy/Comb", "Canopy/Honey", "Canopy/Rug", "Nature/TaroLeaf"
ANT, SOLDIER, BEE, WING, EYE = "Canopy/Ant", "Canopy/Soldier", "Canopy/Bee", "Canopy/Wing", "Canopy/Eye"
FEATHER, BEAK, CAP, STEM, GLOW = "Canopy/Feather", "Canopy/Beak", "Canopy/MushroomCap", "Canopy/MushroomStem", "Canopy/Glow"
LAMP, LAMP_PINK, LAMP_TEAL, WINDOW, DEW = "Canopy/Lamp", "Canopy/LampPink", "Canopy/LampTeal", "Canopy/Window", "Canopy/Dew"
WATER = "Canopy/BookBlue"
PETAL, PAPER, POT = "Canopy/Petal", "Canopy/Paper", "Canopy/Pot"
BOOKS = ["Canopy/BookRed", "Canopy/BookBlue", "Canopy/BookGreen", "Canopy/BookOchre"]


def ball(radius, at=(0, 0, 0), stretch=(1, 1, 1), detail=3, rot=None):
    """An ellipsoid with good normals."""
    p = icosphere(detail, 1.0)
    s = np.asarray(stretch, float) * radius
    p.normal = unit(p.pos / s)
    p.pos = p.pos * s
    return p.moved(at, rot)


def limb(points, radius, sides=6, swing=1.0, phase=0.0, second=0.0):
    """A leg from the hip to the foot; alpha says how much each point swings."""
    p = tube(points, radius, sides)
    along = np.linalg.norm(p.pos - points[0], axis=1)
    return p.with_color(g=second, b=phase, a=1 - swing * np.clip(along / along.max(), 0, 1))


def legs(hips, spread, height, radius, swing=0.8):
    """Six bent legs in the gait of an insect: always three on the ground."""
    parts = []
    for k, y in enumerate(hips):
        for s in (-1, 1):
            hip = np.array([s * spread * 0.22, y * 0.45, height * 0.62])
            knee = np.array([s * spread * 0.68, y * 0.9, height * 1.12])
            foot = np.array([s * spread, y * 1.35, 0.0])
            parts.append(limb([hip, hip * 0.45 + knee * 0.55 + [0, 0, height * 0.12], knee, knee * 0.5 + foot * 0.5 + [s * spread * 0.04, 0, 0], foot],
                              [radius * 1.2, radius * 1.25, radius, radius * 0.75, radius * 0.4], 6, swing, 0.5 * ((k + (s > 0)) % 2)))
    return parts


def ant(rng):
    """A worker, 0.7 m long, with a leaf saddle that small Jaime stands on. Its back is flat enough to ride on."""
    body = [ball(0.125, (0, 0.27, 0.165), (0.95, 1.35, 0.85)), ball(0.085, (0, 0.03, 0.135), (1.0, 1.5, 0.75)),
            ball(0.108, (0, -0.21, 0.165), (1.15, 1.0, 0.85)), ball(0.045, (0, 0.13, 0.135))]
    body[0].with_color(g=0.5 + 0.5 * np.sin(body[0].pos[:, 1] * 55))
    for s in (-1, 1):
        body.append(limb([(s * 0.045, -0.28, 0.22), (s * 0.10, -0.33, 0.33), (s * 0.13, -0.45, 0.31)], [0.011, 0.010, 0.012], 5, 0.25, 0.5 * (s > 0)))
        body.append(limb([(s * 0.05, -0.29, 0.125), (s * 0.075, -0.36, 0.115), (s * 0.02, -0.40, 0.11)], [0.020, 0.016, 0.005], 6, 0.0))
    body += legs((-0.13, 0.02, 0.17), 0.24, 0.15, 0.013)
    eyes = [ball(0.034, (s * 0.088, -0.26, 0.20), (0.7, 1, 1), 2) for s in (-1, 1)]
    saddle = leaf(0.52, 0.34, 0.0, 0.0, 5, lambda t: np.sin(np.pi * np.clip(t * 0.9 + 0.08, 0, 1)) ** 0.6, across=5)
    saddle.pos -= [0, 0.26, 0]
    saddle.pos[:, 2] = -0.55 * saddle.pos[:, 0] ** 2
    saddle = join([saddle.moved((0, 0.03, 0.252)), Part(saddle.pos.copy(), saddle.tri[:, ::-1], saddle.uv, -saddle.normal).moved((0, 0.03, 0.245))])
    saddle.with_color(r=0.0, g=0.0, b=rng.random(), a=1.0)
    bake_ao(body, 0.2, 24, 0.0, floor=0.45)
    # what he stands on is a plain box, so that a jump from ant to ant is fair
    return [(ANT, join(body)), (EYE, join(eyes)), (LEAF, saddle)]


def ant_back():
    return box((0.28, 0.48, 0.06), (0, 0.02, 0.215), 0.0, 0)


def soldier(rng):
    """A soldier ant in the armour of a beetle: plates, a nut shell as helmet and a crest."""
    shell = []
    for k, (y, r) in enumerate(((0.10, 0.125), (0.17, 0.122), (0.24, 0.105), (0.30, 0.08))):
        plate = ball(r, (0, y, 0.165), (1.05, 0.62, 0.98))
        plate.with_color(g=np.clip((plate.pos[:, 1] - y) / r * 1.8, 0, 1))
        shell.append(plate)
    shell += [ball(0.095, (0, -0.03, 0.155), (1.1, 1.1, 0.9)).with_color(g=0.25)]
    for s in (-1, 1):  # shoulder plates
        plate = ball(0.062, (s * 0.085, -0.04, 0.215), (1.0, 1.35, 0.5), 3, rot_axis((0, 1, 0), s * 0.55))
        shell.append(plate.with_color(g=0.9))
    dark = [ball(0.10, (0, -0.19, 0.155), (1.12, 0.95, 0.85)).with_color(g=0.0)]
    for s in (-1, 1):  # jaws
        dark.append(tube([(s * 0.05, -0.25, 0.12), (s * 0.105, -0.32, 0.11), (s * 0.08, -0.40, 0.105), (s * 0.02, -0.425, 0.105)],
                         [0.026, 0.025, 0.018, 0.004], 8))
        dark.append(limb([(s * 0.05, -0.25, 0.20), (s * 0.13, -0.29, 0.30), (s * 0.19, -0.38, 0.27)], [0.010, 0.009, 0.011], 5, 0.25, 0.5 * (s > 0)))
    dark += legs((-0.12, 0.01, 0.14), 0.25, 0.15, 0.017)
    helmet = lathe([(0.118, 0.0), (0.122, 0.02), (0.112, 0.055), (0.085, 0.09), (0.045, 0.115), (0.018, 0.13), (0.010, 0.17), (0.0, 0.175)], 24)
    helmet = helmet.moved((0, -0.185, 0.185), rot_axis((1, 0, 0), -0.12))
    crest = [leaf(0.13, 0.05, 0.9, 0.2, 4).moved((0, -0.185 + 0.05 * k, 0.345 - 0.012 * k), rot_axis((1, 0, 0), 0.9)).with_color(r=0.1, g=0.4, b=0.2 * k, a=1)
             for k in range(4)]
    belly = [ball(0.10, (0, 0.18, 0.13), (0.9, 1.5, 0.8)).with_color(g=1.0)]
    eyes = [ball(0.026, (s * 0.082, -0.252, 0.165), (0.8, 1, 0.75), 2) for s in (-1, 1)]
    bake_ao(shell + dark + [helmet], 0.2, 24, 0.0, floor=0.4)
    return [(SOLDIER, join(shell)), (ANT, join(dark + belly)), (BRASS, helmet), ("Nature/PetalRed", join(crest)), (EYE, join(eyes))]


def bee(rng):
    """A plump bee, 0.2 m long."""
    body = ball(0.062, (0, 0.01, 0), (1.0, 1.35, 0.95))
    body.with_color(g=(np.sin(body.pos[:, 1] * 95 + 0.5) > 0) * 1.0)
    head = ball(0.040, (0, -0.092, 0.004), (1.05, 0.8, 1.0), 2).with_color(g=1.0)
    feelers = [tube([(s * 0.015, -0.11, 0.03), (s * 0.03, -0.14, 0.06)], 0.004, 4).with_color(g=1.0) for s in (-1, 1)]
    wings = []
    for s in (-1, 1):
        for size, y, at in ((0.13, 0.0, 0.0), (0.09, 0.03, 0.01)):
            w = leaf(size, size * 0.55, 0.0, 0.0, 3, lambda t: np.array([0.25, 0.8, 1.0, 0.45]))
            w = w.moved((s * 0.018, y, 0.052 - at), rot_z(-s * (1.25 + 12 * at)) @ rot_axis((1, 0, 0), 0.35))
            wings.append(w.with_color(b=0.0, a=1 - np.clip(np.abs(w.pos[:, 0]) / 0.13, 0, 1)))
    back = [Part(w.pos.copy(), w.tri[:, ::-1], w.uv, -w.normal, w.color.copy()) for w in wings]
    eyes = [ball(0.015, (s * 0.026, -0.115, 0.012), detail=2) for s in (-1, 1)]
    return [(BEE, join([body, head] + feelers)), (WING, join(wings + back)), (EYE, join(eyes))]


def feather(length, width, bend=0.15):
    f = leaf(length, width, bend, 0.18, 4, lambda t: np.array([0.45, 0.9, 1.0, 0.85, 0.0]))
    return f


def owl(rng):
    """The night watch of the city, 1.6 m tall. Returns body, head, and one wing for each side, at their joints."""
    def coat(center, radii, count, size, rule, cream):
        """Covers an ellipsoid with feathers that point down and back, like tiles."""
        out = []
        k = np.arange(count) + 0.5
        z = 1 - 2 * k / count
        a = k * 2.39996
        d = np.stack([np.sqrt(1 - z * z) * np.cos(a), np.sqrt(1 - z * z) * np.sin(a), z], 1)
        for e in d[::-1]:
            if not rule(e):
                continue
            p = np.asarray(center) + e * radii
            n = unit(e / radii)
            down = unit(np.array([0, 0.25, -1.0]) - n * np.dot(n, [0, 0.25, -1.0]))
            x = unit(np.cross(down, n))
            m = np.stack([x, down, np.cross(x, down)], 1)
            f = feather(size * rng.uniform(0.85, 1.15), size * 0.62, 0.25).moved(p + n * 0.012, m @ rot_axis((1, 0, 0), -0.10))
            f.normal = unit(f.normal * 0.35 + n)
            tip = f.uv[:, 1]
            f.with_color(r=0.55 + 0.45 * tip, g=np.clip(cream(e) + 0.35 * (tip > 0.7), 0, 1), b=rng.random(), a=1)
            out.append(f)
        return out
    brown = np.array([0.40, 0.36, 0.58])
    belly = lambda e: 0.9 * np.clip(-e[1] * 1.8 - 0.35, 0, 1)  # noqa: E731
    body = [ball(1, (0, 0, 0.62), brown * 0.97)] + coat((0, 0, 0.62), brown, 330, 0.20, lambda e: e[2] < 0.93, belly)
    body[0].with_color(r=0.5)
    for k in range(5):  # tail
        f = feather(0.62, 0.17, -0.1).moved(((k - 2) * 0.07, 0.26, 0.34), rot_z((2 - k) * 0.10) @ rot_axis((1, 0, 0), -0.75))
        body.append(f.with_color(r=0.8, g=0.3 * (f.uv[:, 1] % 0.34 > 0.2), b=rng.random(), a=1))
    feet = []
    for s in (-1, 1):
        for t in (-0.5, 0, 0.5):
            d = np.array([np.sin(t), -np.cos(t), 0])
            q = np.array([s * 0.15, -0.10, 0.06])
            feet.append(tube([q, q + d * 0.10 + [0, 0, 0.02], q + d * 0.19 - [0, 0, 0.06]], [0.040, 0.030, 0.006], 7))
    c = np.array([0, -0.05, 0.02])  # the head turns around its neck, at (0, 0, 1.08)
    round_head = np.array([0.35, 0.31, 0.29])
    face = lambda e: 1.0 if e[1] < -0.55 and abs(e[0]) < 0.85 else 0.1  # noqa: E731
    head = [ball(1, c + [0, 0, 0.22], round_head * 0.97)] + coat(c + [0, 0, 0.22], round_head, 230, 0.13, lambda e: e[1] > -0.72 or abs(e[2]) > 0.6, face)
    for s in (-1, 1):  # the discs around its eyes, and its ears
        for k in range(26):
            a = k * 2 * np.pi / 26
            f = feather(0.155, 0.065, 0.1).moved((0, 0, 0), basis((0, -1, 0)) @ rot_z(a))
            f = f.moved(c + [s * 0.135, -0.275, 0.245], rot_z(s * 0.32))
            head.append(f.with_color(r=0.85, g=1.0 - 0.75 * (f.uv[:, 1] > 0.8), b=rng.random(), a=1))
        for k in range(4):
            f = feather(0.30 - 0.04 * k, 0.09, -0.4).moved(c + [s * (0.17 + 0.03 * k), -0.10 + 0.05 * k, 0.42], rot_z(-s * 0.35) @ rot_axis((1, 0, 0), 1.0))
            head.append(f.with_color(r=0.9, g=0.0, b=rng.random(), a=1))
    eyes, pupils = [], []
    for s in (-1, 1):
        at = c + [s * 0.145, -0.29, 0.25]
        eyes.append(ball(0.082, at, (1, 0.5, 1), 3, rot_z(s * 0.32)))
        pupils.append(ball(0.042, at + rot_z(s * 0.32) @ [0, -0.034, 0], (1, 0.35, 1), 3, rot_z(s * 0.32)))
    beak = [tube([c + [0, -0.27, 0.20], c + [0, -0.37, 0.17], c + [0, -0.40, 0.08], c + [0, -0.37, 0.02]], [0.055, 0.050, 0.030, 0.004], 12)]
    wings = []
    for s in (-1, 1):
        w = []
        bone = np.array([[0, 0, 0], [s * 0.42, 0.02, 0.06], [s * 0.80, 0.10, 0.02], [s * 1.10, 0.22, -0.02]])
        w.append(tube(bone, [0.075, 0.07, 0.05, 0.02], 8, uv_scale=(1, 1)).with_color(g=0.1, r=0.8))
        for row, (n, length, wide, lift) in enumerate(((13, 0.72, 0.17, -0.012), (12, 0.44, 0.15, 0.012), (11, 0.24, 0.13, 0.036))):
            for k in range(n):
                t = (k + 0.3) / n
                p = np.array([np.interp(t, [0, .35, .7, 1], bone[:, i]) for i in range(3)])
                turn = -s * (0.05 + 1.25 * t ** 2.2)
                f = feather(length * (0.85 + 0.35 * np.sin(np.pi * t)), wide, 0.12).moved(p + [0, 0, lift + 0.001 * k], rot_z(turn))
                stripes = (f.uv[:, 1] * 4 % 1 > 0.55) * 0.55
                f.with_color(r=0.8 + 0.2 * t, g=stripes if row == 0 else 0.15 * row, b=rng.random(), a=1)
                w.append(f)
        under = join(w[1:14])
        under = Part(under.pos - [0, 0, 0.004], under.tri[:, ::-1], under.uv, -under.normal, under.color.copy()).with_color(g=0.7)
        wings.append([(FEATHER, join(w + [under]))])
    bake_ao(feet + beak, 0.2, 12)
    return ([(FEATHER, join(body)), (BEAK, join(feet))],
            [(FEATHER, join(head)), (EYE, join(eyes)), (BEAK, join(beak)), ("Canopy/Pupil", join(pupils))], wings)


def mushroom(rng, height=0.24, cap=0.13):
    lean = np.array([rng.normal(0, 0.12), rng.normal(0, 0.12)]) * height
    stem = tube([(0, 0, -0.03), (lean[0] * 0.3, lean[1] * 0.3, height * 0.4), (lean[0], lean[1], height)], [cap * 0.36, cap * 0.24, cap * 0.22], 10)
    top = lathe([(cap * 0.2, 0.0), (cap * 0.72, -cap * 0.10), (cap, -cap * 0.22), (cap * 1.03, -cap * 0.14), (cap * 0.94, cap * 0.18), (cap * 0.66, cap * 0.48),
                 (cap * 0.3, cap * 0.64), (0, cap * 0.68)], 22).moved((*lean, height))
    dots = []
    for k in range(9):
        a, r = k * 2.39996 + rng.random(), cap * (0.12 + 0.75 * np.sqrt(k / 9))
        z = np.interp(r / cap, [0, 0.3, 0.66, 0.94], [0.68, 0.64, 0.48, 0.18]) * cap
        p = np.array([np.cos(a) * r, np.sin(a) * r, z])
        d = cap * rng.uniform(0.09, 0.15)
        dots.append(lathe([(d, -d * 0.1), (d * 0.94, d * 0.12), (d * 0.55, d * 0.32), (0, d * 0.4)], 14).moved(p + [*lean, height], basis(p + [0, 0, cap * 0.3])))
    return [(STEM, stem), (CAP, top), (GLOW, join(dots))]


def gather(groups):
    """Puts parts of the same material together."""
    by = {}
    for m, p in groups:
        by.setdefault(m, []).append(p)
    return [(m, join(p)) for m, p in by.items()]


def mushroom_ring(rng, radius=0.9):
    parts = []
    n = int(radius * 15)
    for k in range(n):
        a = k * 2 * np.pi / n + rng.normal(0, 0.06)
        r = radius * rng.uniform(1.0, 1.1)
        big = rng.uniform(0.6, 1.15) * (0.55 if k % 3 == 1 else 1)
        parts += [(m, p.moved((np.cos(a) * r, np.sin(a) * r, 0))) for m, p in mushroom(rng, 0.24 * big, 0.12 * big)]
    disc = lathe([(radius * 1.2, 0.0), (radius * 1.1, 0.012), (0.0, 0.015)], 40)
    return gather(parts + [(MOSS, disc)])


def paper_lamp(rng, material=LAMP, size=0.26):
    """A round paper lamp with ribs; it hangs from its origin."""
    t = np.linspace(-1, 1, 15)
    profile = [(size * np.sqrt(max(1 - (v * 0.93) ** 2, 0)) * (1 + 0.035 * (i % 2)), size * v * 0.95) for i, v in enumerate(t)]
    body = lathe(profile, 20).moved((0, 0, -size * 1.45))
    wood = [lathe([(size * 0.36, -0.02), (size * 0.40, 0.0), (size * 0.36, 0.035), (0, 0.035)], 14).moved((0, 0, z)) for z in (-size * 0.52, -size * 2.42)]
    return [(material, body), (FINE, join(wood)), (ROPE, tube([(0, 0, 0.0), (0, 0, -size * 0.55)], 0.012, 5))]


def book(rng, size, cover):
    """A lying book by width, depth and thickness, with its middle on the ground."""
    w, d, t = size
    boards = [box((w, d, 0.045), (0, 0, z), 0.012, 2) for z in (0.0225, t - 0.0225)]
    spine = box((w, 0.05, t), (0, d / 2 - 0.025, t / 2), 0.02, 2)
    pages = box((w - 0.07, d - 0.07, t - 0.088), (0, -0.01, t / 2), 0.0, 0)
    bands = [box((0.05, 0.02, t + 0.004), (x * w, d / 2 - 0.002, t / 2), 0.004, 1) for x in (-0.36, 0.36)]
    return [(cover, join(boards + [spine])), (PAPER, pages), (BRASS, join(bands))]


def standing_books(rng, length, height, depth):
    """A row of books that fills a shelf. Starts at x = 0, their backs look along -Y."""
    parts = []
    x = 0.0
    while x < length - 0.05:
        w = min(rng.uniform(0.07, 0.19), length - x)
        h, d = height * rng.uniform(0.66, 0.95), depth * rng.uniform(0.75, 0.95)
        cover = BOOKS[rng.integers(4)]
        p = box((w * 0.95, d, h), (x + w / 2, -depth / 2 + d / 2 + rng.uniform(0, 0.04), h / 2), 0.02, 2).with_color(b=rng.random())
        parts.append((cover, p))
        for z in (0.16, 0.82):
            parts.append((BRASS, box((w * 0.97, 0.012, 0.022), (x + w / 2, p.pos[:, 1].min() + 0.0, h * z), 0.0, 0)))
        x += w
    return parts


def hut(rng, radius=5.0, height=3.5, opening=2.3, face=-np.pi / 2, windows=(0.55, -0.55)):
    """A round tree house without a front. face is where it is open, opening how wide in radians."""
    wood, lights, straw = [], [], []
    n = int(2 * np.pi * radius / 0.42)
    for k in range(n):
        a = k * 2 * np.pi / n
        off = (a - face + np.pi) % (2 * np.pi) - np.pi
        if abs(off) < opening / 2:
            continue
        d = np.array([np.cos(a), np.sin(a), 0])
        back = (a - face - np.pi + np.pi) % (2 * np.pi) - np.pi
        window = any(abs(back - w) < 0.24 for w in windows)
        for z0, z1 in ((0, 1.25), (2.45, height)) if window else ((0, height),):
            p = box((0.16, 0.40, z1 - z0), (0, 0, (z0 + z1) / 2), 0.02, 1, 0.62, (rng.integers(4) * 0.25 + 0.02, rng.random()), 2)
            wood.append(p.moved(d * (radius + rng.uniform(-0.02, 0.02)), rot_z(a)).with_color(b=rng.random()))
        if window:
            lights.append(box((0.03, 0.43, 1.2), (0, 0, 1.85), 0, 0).moved(d * radius, rot_z(a)))
            wood.append(box((0.09, 0.05, 1.2), (0, 0, 1.85), 0.01, 1, 0.62, (0, 0), 2).moved(d * radius, rot_z(a)))
            for z in (1.25, 1.85, 2.45):
                wood.append(box((0.20, 0.46, 0.08), (0, 0, z), 0.015, 1, 0.62, (0, 0), 1).moved(d * radius, rot_z(a)))
    for s in (-1, 1):  # posts beside the opening
        a = face + s * (opening / 2 + 0.02)
        d = np.array([np.cos(a), np.sin(a), 0]) * radius
        wood.append(tube([d, d + [0, 0, height + 0.1]], [0.17, 0.14], 10, (2, 0.6)))
    ring = np.linspace(0, 2 * np.pi, 41)
    wood.append(tube(np.column_stack([np.cos(ring) * radius, np.sin(ring) * radius, 0 * ring + height]), 0.12, 8, (1, 0.6), cap=False))
    for k in range(10):
        a = k * np.pi / 5 + 0.1
        d = np.array([np.cos(a), np.sin(a), 0])
        wood.append(beam(d * (radius + 0.55) + [0, 0, height - 0.18], [0, 0, height + 2.6], 0.14, 0.14, rng, 0.02))
    for layer in range(4):
        straw.append(thatch_cone(radius * (1.20 - 0.24 * layer), 0.25, height - 0.30 + 0.72 * layer, 3.3 - 0.5 * layer, rng))
    straw.append(lathe([(0.32, 0), (0.42, 0.12), (0.30, 0.4), (0.12, 0.55), (0, 0.6)], 14).moved((0, 0, height + 2.8)))
    lining = Part(straw[0].pos - [0, 0, 0.05], straw[0].tri[:, ::-1], straw[0].uv, -straw[0].normal)  # the roof from inside
    return finish([(WOOD, wood), (THATCH, straw + [lining]), (WINDOW, lights)], 0.0, 1.6, 20)


def flower_pot(rng, bands, color):
    """The pot of a flower. The bands on it say which color belongs there, and how many: 1 yellow, 2 blue, 3 green."""
    pot = lathe([(0.0, 0.0), (0.24, 0.0), (0.27, 0.02), (0.35, 0.36), (0.39, 0.37), (0.40, 0.45), (0.35, 0.46), (0.33, 0.40), (0.0, 0.40)], 28)
    parts = [(POT, pot), (MOSS, lathe([(0.34, 0.405), (0.0, 0.43)], 24))]
    for k in range(bands):
        z = 0.08 + 0.09 * k
        r = 0.27 + 0.08 * (z - 0.02) / 0.34
        parts.append((color, lathe([(r - 0.01, z), (r + 0.014, z + 0.008), (r + 0.025, z + 0.045), (r + 0.004, z + 0.053)], 28)))
    return parts


def tulip(rng, height=0.85, size=0.34, petal=PETAL):
    """A big open flower. The petals have a material of their own, so that the game can paint them."""
    bend = rng.normal(0, 0.05, 2)
    stem = tube([(0, 0, 0), (bend[0], bend[1], height * 0.5), (0, 0, height)], [0.034, 0.028, 0.024], 8, cap=False)
    stem.uv = np.full((len(stem.pos), 2), 0.5)
    stem.with_color(r=0.0, g=0.0, b=0.5, a=0.9)
    greens = [stem]
    for k in range(3):
        l = leaf(height * 0.62, 0.17, 0.9, 0.3, 6).moved((0, 0, 0.02), rot_z(k * 2.1 + rng.random()) @ rot_axis((1, 0, 0), 1.15))
        greens.append(l.with_color(r=0.15 * l.uv[:, 1], g=0.2, b=rng.random(), a=0.7 + 0.3 * l.uv[:, 1]))
    petals = []
    for ring, (n, tilt, s) in enumerate(((6, 0.62, 1.0), (6, 0.95, 0.85))):
        for k in range(n):
            p = leaf(size * s, size * 0.72 * s, -0.75, 0.30, 6, lambda t: np.interp(t, [0, 0.3, 0.7, 0.9, 1], [0.35, 0.85, 1.0, 0.62, 0.0]), across=5)
            p = p.moved((0, 0, height), rot_z(k * 2 * np.pi / n + ring * 0.52) @ rot_axis((1, 0, 0), tilt))
            petals.append(p.with_color(r=0.05, g=0.15 * p.uv[:, 1], b=0.35 + 0.3 * rng.random(), a=0.55 + 0.45 * p.uv[:, 1]))
    heart = [ball(size * 0.20, (0, 0, height + 0.02), (1, 1, 0.7), 2)]
    for k in range(8):
        a = k * np.pi / 4
        d = np.array([np.cos(a), np.sin(a), 0])
        heart.append(tube([d * 0.03 + [0, 0, height], d * size * 0.28 + [0, 0, height + size * 0.42]], [0.008, 0.014], 5))
    return [(LEAF, join(greens)), (petal, join(petals)), ("Canopy/Pollen", join(heart))]


def parasol(rng, height=0.75, size=1.5):
    """A round leaf on a stem that hides small Jaime from above."""
    top = (0.12, 0.05, height)
    stem = tube([(0, 0, -0.05), (0.02, 0.0, height * 0.5), top], [0.045, 0.036, 0.03], 8, cap=False)
    stem.uv = np.full((len(stem.pos), 2), 0.5)
    stem.with_color(r=0.0, g=0, b=0.5, a=0.7)
    blade = leaf(size, size * 0.95, 0.35, 0.10, 9, lambda t: np.interp(t, [0, 0.1, 0.35, 0.65, 0.9, 1], [0.45, 0.8, 1.0, 0.9, 0.42, 0.0]), across=7)
    blade.pos -= [0, size * 0.42, 0]
    blade = blade.moved(np.array(top), rot_z(rng.uniform(0, 6.28)))
    blade.with_color(r=0.03, g=0.05, b=rng.random(), a=0.8 + 0.2 * blade.uv[:, 1])
    return [(LEAF, join([stem, blade]))]


def dew_leaf(rng, size=0.62):
    """The cupped leaf that a drop of dew lies on."""
    out = []
    for k in range(5):
        l = leaf(size, size * 0.8, -0.35, 0.10, 6).moved((0, 0, 0.012 + 0.002 * k), rot_z(k * 2 * np.pi / 5 + 0.2))
        out.append(l.with_color(r=0.0, g=0.0, b=rng.random(), a=0.65 + 0.35 * l.uv[:, 1]))
    return [(LEAF, join(out))]


def drop(radius=0.2):
    p = lathe([(0, 0), (0.72, 0.03), (0.96, 0.30), (1.0, 0.62), (0.86, 1.02), (0.55, 1.36), (0.2, 1.52), (0, 1.55)], 28)
    p.pos *= radius
    return [(DEW, p)]


def leaf_cloud(seed, radius):
    """A cloud of big leaves for the crown, around its origin."""
    rng = np.random.default_rng(seed)
    blobs = [((0, 0, 0), (radius, radius, radius * 0.55))]
    for k in range(5):
        a = k * 1.2566 + rng.uniform(-0.3, 0.3)
        r = radius * rng.uniform(0.45, 0.62)
        blobs.append(((np.cos(a) * radius * 0.75, np.sin(a) * radius * 0.75, rng.uniform(-0.25, 0.3) * radius), (r, r, r * 0.6)))
    return [("Leaves", False, [("Nature/BroadLeaf", canopy(rng, blobs, 1.35, 1.5))])]


def furniture(rng):
    """Small things that make a room; each stands at its origin."""
    def cup():
        c = lathe([(0.0, 0.0), (0.09, 0.0), (0.10, 0.02), (0.15, 0.10), (0.17, 0.24), (0.155, 0.24), (0.135, 0.11), (0.08, 0.03), (0.0, 0.03)], 26)
        t = np.linspace(-1.35, 1.35, 11)
        handle = tube(np.column_stack([0.145 + 0.085 * np.cos(t), 0 * t, 0.135 + 0.085 * np.sin(t)]), 0.017, 8)
        tea = lathe([(0.16, 0.20), (0.0, 0.20)], 20)
        return [("Canopy/Porcelain", join([c, handle])), (HONEY, tea)]

    def table():
        top = lathe([(0.0, 0.70), (0.86, 0.70), (0.90, 0.73), (0.90, 0.77), (0.86, 0.80), (0.0, 0.80)], 36)
        top.uv = top.pos[:, :2] * 0.6
        leg = lathe([(0.34, 0.0), (0.30, 0.06), (0.10, 0.14), (0.09, 0.45), (0.14, 0.60), (0.24, 0.70)], 20)
        return [(WOOD, join([top, leg]))]

    def stool():
        top = lathe([(0.0, 0.40), (0.24, 0.40), (0.27, 0.43), (0.26, 0.48), (0.0, 0.49)], 24)
        top.uv = top.pos[:, :2] * 0.8
        legs_ = [beam((np.cos(a) * 0.24, np.sin(a) * 0.24, 0), (np.cos(a) * 0.13, np.sin(a) * 0.13, 0.42), 0.055, 0.055, rng, 0.01) for a in (0.5, 2.6, 4.7)]
        return [(WOOD, join([top] + legs_))]

    def ink():
        return [("Canopy/BookBlue", lathe([(0, 0), (0.09, 0), (0.10, 0.02), (0.10, 0.10), (0.05, 0.14), (0.05, 0.18), (0.06, 0.20), (0, 0.20)], 20))]

    def candle():
        wax = lathe([(0, 0), (0.055, 0), (0.055, 0.20), (0.048, 0.215), (0, 0.20)], 16)
        flame = lathe([(0, 0.21), (0.018, 0.235), (0.013, 0.27), (0, 0.31)], 10)
        return [(PAPER, wax), (LAMP, flame), (BRASS, lathe([(0, 0.0), (0.12, 0.0), (0.13, 0.02), (0.06, 0.012), (0, 0.012)], 18))]

    def bed():  # the attic of a mouse: a match box, a thimble and a button
        return [("Canopy/BookOchre", join([box((0.42, 0.72, 0.03), (0, 0, 0.02), 0.004, 1)] + [box(s, c, 0.004, 1) for s, c in (
                    ((0.42, 0.02, 0.14), (0, 0.35, 0.08)), ((0.42, 0.02, 0.14), (0, -0.35, 0.08)), ((0.02, 0.72, 0.14), (0.20, 0, 0.08)), ((0.02, 0.72, 0.14), (-0.20, 0, 0.08)))])),
                (PAPER, ball(0.12, (0, 0.24, 0.13), (1.3, 0.8, 0.5))), (RUG, box((0.37, 0.48, 0.07), (0, -0.09, 0.11), 0.03, 3, 3.0))]

    def thimble():
        return [(BRASS, lathe([(0.10, 0.0), (0.105, 0.012), (0.095, 0.02), (0.08, 0.17), (0.05, 0.20), (0, 0.205)], 20))]

    def barrel():
        body = lathe([(0.0, 0.0), (0.26, 0.0), (0.30, 0.12), (0.335, 0.40), (0.30, 0.68), (0.26, 0.80), (0.24, 0.80), (0.24, 0.74), (0.0, 0.74)], 24, 1.2)
        hoops = [lathe([(r, z), (r + 0.015, z + 0.01), (r + 0.015, z + 0.05), (r, z + 0.06)], 24) for r, z in ((0.292, 0.10), (0.298, 0.62))]
        return [(WOOD, body), (BRASS, join(hoops)), (HONEY, lathe([(0.24, 0.745), (0.0, 0.75)], 20))]

    def teapot():
        """The landmark of the library: a mountain for small Jaime."""
        body = lathe([(0.0, 0.0), (0.20, 0.0), (0.22, 0.03), (0.34, 0.14), (0.40, 0.30), (0.36, 0.46), (0.24, 0.57), (0.21, 0.58), (0.21, 0.56), (0.0, 0.56)], 40)
        lid = lathe([(0.225, 0.575), (0.23, 0.60), (0.15, 0.67), (0.05, 0.70), (0.035, 0.73), (0.07, 0.77), (0.05, 0.82), (0.0, 0.83)], 32)
        spout = tube([(0.30, 0, 0.16), (0.46, 0, 0.22), (0.54, 0, 0.38), (0.64, 0, 0.52), (0.70, 0, 0.55)], [0.10, 0.085, 0.06, 0.045, 0.045], 14)
        t = np.linspace(-1.45, 1.45, 13)
        handle = tube(np.column_stack([-0.36 - 0.20 * np.cos(t), 0 * t, 0.32 + 0.17 * np.sin(t)]), 0.032, 10)
        bands = [lathe([(r, z), (r + 0.006, z + 0.006), (r2 + 0.006, z + 0.040), (r2, z + 0.046)], 40) for r, r2, z in ((0.392, 0.403, 0.255), (0.385, 0.365, 0.405))]
        return [("Canopy/Porcelain", join([body, lid, spout, handle])), ("Canopy/PaintBlue", join(bands))]

    def watering_can():
        body = lathe([(0.0, 0.0), (0.34, 0.0), (0.36, 0.03), (0.32, 0.62), (0.33, 0.66), (0.30, 0.66), (0.29, 0.60), (0.0, 0.55)], 32)
        spout = tube([(0.28, 0, 0.12), (0.55, 0, 0.34), (0.82, 0, 0.72)], [0.07, 0.05, 0.04], 12)
        rose = lathe([(0.03, 0.0), (0.12, 0.10), (0.12, 0.13), (0.0, 0.15)], 20).moved((0.80, 0, 0.69), basis((0.6, 0, 0.8)))
        t = np.linspace(-0.2, np.pi + 0.2, 15)
        handle = tube(np.column_stack([-0.05 + 0.34 * np.cos(t) - 0.1, 0 * t, 0.55 + 0.40 * np.sin(t)]), 0.028, 9)
        return [(BRASS, join([body, spout, rose, handle])), (WATER, lathe([(0.30, 0.57), (0, 0.57)], 24))]

    return dict(Teapot=teapot(), WateringCan=watering_can(), Cup=cup(), Table=table(), Stool=stool(), Ink=ink(), Candle=candle(), MatchboxBed=bed(), Thimble=thimble(), HoneyBarrel=barrel())


def litter(rng):
    """What lies on the ground: hardly there for big Jaime, a landscape for small Jaime."""
    def moss_patch():
        parts, sprouts, beads = [], [], []
        for k in range(16):
            a, r = k * 2.39996, 0.52 * np.sqrt((k + 0.4) / 16)
            s = rng.uniform(0.07, 0.16) * (1.25 - r)
            at = np.array([np.cos(a) * r, np.sin(a) * r, 0])
            parts.append(ball(s, at + [0, 0, -0.25 * s], (1.2, 1.15, 0.8), 1 + (s > 0.12), rot_z(a)).with_color(b=rng.random()))
            for _ in range(5):
                q = at + [rng.normal(0, 0.5) * s, rng.normal(0, 0.5) * s, 0.42 * s]
                h = rng.uniform(0.07, 0.17)
                lean = rng.normal(0, 0.25, 2) * h
                sprouts.append(tube([q, q + [lean[0] * 0.4, lean[1] * 0.4, h * 0.6], q + [*lean, h]], [0.004, 0.003, 0.0025], 4, cap=False).with_color(r=0.3, g=0.2, b=rng.random(), a=0.9))
                sprouts.append(ball(0.011, q + [*lean, h], (1, 1, 1.6), 1).with_color(r=0.3, g=0.2, b=rng.random(), a=1))
            if k % 3 == 0:
                beads.append(ball(0.022, at + [0, 0, s * 0.62], detail=1))
        ground = lathe([(0.62, 0.0), (0.5, 0.012), (0.0, 0.02)], 18)
        return [(MOSS, join(parts + [ground])), ("Nature/BushLeaf", join(sprouts)), (DEW, join(beads))]

    def clover():
        parts = []
        for k in range(15):
            a, r = k * 2.39996, 0.40 * np.sqrt((k + 0.3) / 15)
            root = np.array([np.cos(a) * r, np.sin(a) * r, 0])
            h = rng.uniform(0.16, 0.36)
            top = root + [rng.normal(0, 0.03), rng.normal(0, 0.03), h]
            stem = tube([root, (root + top) / 2 + [0.01, 0, 0], top], 0.006, 5, cap=False)
            stem.uv = np.full((len(stem.pos), 2), 0.5)
            parts.append(stem.with_color(r=np.repeat([0, 0.1, 0.25], 6), g=0, b=0.5, a=0.7))
            for j in range(3):
                l = leaf(0.11, 0.115, 0.35, 0.25, 4, lambda t: np.interp(t, [0, 0.4, 0.8, 1], [0.2, 0.85, 1.0, 0.6]))
                parts.append(l.moved(top, rot_z(j * 2.094 + a) @ rot_axis((1, 0, 0), 0.25)).with_color(r=0.25, g=0.2 * l.uv[:, 1], b=rng.random(), a=0.7 + 0.3 * l.uv[:, 1]))
        return [("Nature/BushLeaf", join(parts))]

    def fallen_leaf():
        l = leaf(0.55, 0.30, 0.9, 0.35, 8, across=5)
        l.pos -= [0, 0.27, -0.06]
        l.pos[:, 2] += 0.05 * np.sin(l.pos[:, 0] * 14) - l.pos[:, 2].min() + 0.0
        return [("Canopy/DryLeaf", l.with_color(r=0.0, g=0.0, b=rng.random(), a=0.75 + 0.25 * l.uv[:, 1]))]

    def acorn():
        nut = lathe([(0, 0), (0.05, 0.02), (0.105, 0.09), (0.115, 0.17), (0.105, 0.21), (0, 0.23)], 22).with_color(g=0.0)
        cap = lathe([(0.10, 0.195), (0.135, 0.20), (0.135, 0.23), (0.10, 0.29), (0.03, 0.32), (0.018, 0.38), (0, 0.385)], 22)
        turn = rot_axis((1, 0, 0), 1.35)
        return [("Canopy/Nut", nut.moved((0, 0.12, 0.115), turn)), ("Nature/Bark", cap.moved((0, 0.12, 0.115), turn))]

    def pebbles():
        parts = []
        for k in range(11):
            a, r = rng.uniform(0, 6.28), 0.45 * np.sqrt(rng.random())
            s = rng.uniform(0.025, 0.075)
            parts.append(ball(s, (np.cos(a) * r, np.sin(a) * r, s * 0.3), rng.uniform(0.7, 1.2, 3) * [1, 1, 0.7], 2, rot_z(a)).with_color(b=rng.random()))
        return [("Canopy/Pebble", join(parts))]

    return dict(MossPatch=moss_patch(), Clover=clover(), FallenLeaf=fallen_leaf(), Acorn=acorn(), Pebbles=pebbles())


def write_models(resources):
    out = Path(resources) / "Models" / "Canopy"
    rng = np.random.default_rng(8)
    write_model(out / "LeafCloudA", leaf_cloud(1, 5.2))
    write_model(out / "LeafCloudB", leaf_cloud(2, 4.2))
    for name, parts in furniture(rng).items():
        write_model(out / name, [(name, True, parts)], far=False)
    for name, parts in litter(rng).items():
        write_model(out / name, [(name, name == "Acorn", parts)])
    write_model(out / "Bee", [("Bee", False, bee(rng))], far=False)
    write_model(out / "Parasol", [("Parasol", True, parasol(rng))], far=False)
    write_model(out / "LampWarm", [("Lamp", False, paper_lamp(rng))], far=False)
    write_model(out / "LampPink", [("Lamp", False, paper_lamp(rng, LAMP_PINK, 0.22))], far=False)
    write_model(out / "LampTeal", [("Lamp", False, paper_lamp(rng, LAMP_TEAL, 0.2))], far=False)


if __name__ == "__main__":
    write_models(sys.argv[1])
