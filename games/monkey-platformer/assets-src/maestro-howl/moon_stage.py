"""Builds the Moonlit Bowl, the concert stage of Maestro Howl: a drum as wide as a house, in a bowl of stone steps by the sea.

Usage: python moon_stage.py <resources directory of the platformer>
Coordinates are Blender's (X east, Y north, Z up, metres), like in mango_cove.py. The stage is around the origin. Jaime lands
in the south, and the maestro stands in the north, in front of the moon. South of the stage the steps are low, because the
camera has to look over them.

Markers of its own: maestro (his desk), stage (radius) and seat (for the audience), see
org.jmonkeyengine.games.jaime.worlds.maestro.
"""
import sys
import time
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

HERE = Path(__file__).resolve()
sys.path[:0] = [str(HERE.parents[3] / "shared" / "assets-src" / "nature"), str(HERE.parents[1] / "mango-cove")]
import cove_props as props  # noqa: E402
from artlib import TANGENT_MATERIALS, Part, box, grid_faces, rot_z, smooth_normals, unit  # noqa: E402
from mango_cove import Level, line, ring  # noqa: E402
from volume import Volume, chunks, smoothstep, waves  # noqa: E402

START = time.time()
SKIN, LACQUER, BRASS, BAMBOO, SHADE = "Maestro/Skin", "Maestro/Lacquer", "Carnival/Brass", "Maestro/Bamboo", "Maestro/Lampshade"
TANGENT_MATERIALS.add(SKIN)
RADIUS = 10.0                                                  # of the drum that is the stage
GROUND = 1.6                                                   # of the floor of the bowl
FLOOR = GROUND + 1.0                                           # of the stage, one jump above
STEPS = [(13.6, 0.75), (16.2, 1.6), (18.8, 2.45), (21.4, 3.3)]  # where each step of the bowl starts, and its height
DESK = np.array([0.0, 13.2])
DESK_TOP = 2.3                                                 # above the stage
SPAWN = (0.0, -41.0)
GOGO = (-3.6, -15.0)

_shore, _roll, _rough = waves(41), waves(42), waves(43)


def shore_distance(x, y):
    """Metres inland from the waterline, negative in the sea. The way in is a tongue of land in the south."""
    r = np.hypot(x, y) + 1e-6
    ux, uy = x / r, y / r
    south = smoothstep(0.93, 0.995, -uy)
    return 32 + 13 * south + 2.2 * _shore(ux * 2.3, uy * 2.3) * (1 - south) - r


def gap(x, y):
    """1 in the way in, in the south, and behind the maestro in the north, where the bowl is open to the sea."""
    a = np.abs(np.degrees(np.arctan2(x, -y)))                  # 0 in the south
    return np.maximum(smoothstep(4.4, 2.6, np.abs(x)) * (y < 0), smoothstep(150, 156, a))


def height(x, y):
    d, r = shore_distance(x, y), np.hypot(x, y)
    h = np.interp(d, [-24, -17, -10, -4, 0, 4, 9], [-12, -7.6, -4.4, -1.4, 0.0, 0.9, GROUND])
    h = h + 0.10 * _roll(x / 5, y / 5) * smoothstep(12.5, 24, r) * smoothstep(3, 8, d)
    low = 0.55 + 0.45 * smoothstep(-0.75, 0.1, y / (r + 1e-6))  # the camera looks over the steps in the south
    bowl = sum((top - before) * smoothstep(at - 0.10, at + 0.10, r)
               for (at, top), (_, before) in zip(STEPS, [(0, 0)] + STEPS[:-1])) * low * smoothstep(26.4, 24.6, r)
    return h + bowl * (1 - gap(x, y))


def sculpt():
    v = Volume((-54, -60, -9), (54, 50, 9), 0.4)
    x, y, z = v.grids()
    h = height(x[:, :, 0], y[:, :, 0])
    gx, gy = np.gradient(h, v.step)
    slope = np.minimum(np.hypot(gx, gy), 2.5)
    big = v.noise(51, 4.0)
    r = np.hypot(x, y)
    outside = smoothstep(24.2, 26, r) * smoothstep(33, 30, r)
    v.d = gaussian_filter(((z - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + 0.35 * big * outside * (z > 1.0)).astype(np.float32), 0.45)
    return v


def paint(v, pos, normal):
    """Vertex weights for the ground material: grass, sand, dirt and baked occlusion."""
    x, y, z = pos.T
    ao = v.occlusion(pos, normal)
    r, d = np.hypot(x, y), shore_distance(x, y)
    n1 = _rough(x / 2.2, y / 2.2)
    g = gap(x, y)
    seats = smoothstep(13.2, 13.8, r) * smoothstep(24.4, 23.8, r) * (1 - g)
    rock = np.maximum(smoothstep(0.80, 0.60, normal[:, 2] + 0.06 * n1) * (z > 0.2), 0.85 * seats)
    sand = smoothstep(5.5, 3.0, d + n1)
    path = smoothstep(2.4, 1.2, np.abs(x) + 0.5 * n1) * (y < -9) + smoothstep(13.6, 12.6, r) * 0.8
    dirt = np.clip(path, 0, 1) * (1 - rock) * (1 - sand)
    grass = np.clip(1 - rock - sand * (1 - rock) - dirt, 0, 1)
    return np.stack([grass, sand * (1 - rock), dirt, ao], 1)


def seabed(level):
    """Carries the bottom of the sea on beyond the sculpted terrain."""
    a = np.linspace(0, 2 * np.pi, 129)
    inland = np.concatenate([[-12, -14, -17, -20, -26], np.linspace(-32, -260, 12)])
    r = shore_distance(np.cos(a), np.sin(a))[:, None] + 1 - inland
    x, y = np.cos(a)[:, None] * r, np.sin(a)[:, None] * r
    z = np.interp(inland, [-260, -90, -30, -24, -17, -12], [-70, -48, -17, -12.4, -8.2, -5.8]) + 0 * x
    part = Part(np.stack([x, y, z], -1).reshape(-1, 3), grid_faces(len(a), len(inland)))
    if part.normal[:, 2].mean() < 0:
        part = Part(part.pos, part.tri[:, ::-1])
    level.meshes("seabed", [("Nature/Ground", part.with_color(r=0.0, g=1.0, b=0.0, a=1.0))], collide=False, shadow=False)


# --------------------------------------------------------------------------------------------------------- instruments

def skin(radius, z, picture=True):
    """A drumhead whose picture lies flat on it."""
    rings = np.linspace(0, 1, 9)
    a = np.linspace(0, 2 * np.pi, 73)
    x, y = np.outer(rings, np.cos(a)) * radius, np.outer(rings, np.sin(a)) * radius
    uv = np.stack([x / radius * 0.5 + 0.5, y / radius * 0.5 + 0.5], -1)
    if not picture:
        uv = uv * 0.2 + 0.4
    part = Part(np.stack([x, y, 0 * x + z], -1).reshape(-1, 3), grid_faces(9, 73), uv.reshape(-1, 2))
    flat = np.linalg.norm(np.cross(part.pos[part.tri[:, 1]] - part.pos[part.tri[:, 0]], part.pos[part.tri[:, 2]] - part.pos[part.tri[:, 0]]), axis=1) > 1e-9
    part = Part(part.pos, part.tri[flat], part.uv)
    return part if part.normal[:, 2].mean() > 0 else Part(part.pos, part.tri[:, ::-1], part.uv)


def drum(radius, tall, picture=True, cords=24):
    """A barrel with two hoops of brass, laced with rope. Stands on 0."""
    belly = lambda t: radius * (1.0 + 0.035 * np.sin(np.pi * t))
    body = props.lathe([(belly(t), -0.6 + (tall + 0.52) * t) for t in np.linspace(0, 1, 9)], 72, 0.4)
    hoop = lambda z, h: props.lathe([(radius * 1.0, z - h), (radius + 0.10, z - h), (radius + 0.14, z - h * 0.6), (radius + 0.14, z + h * 0.6),
                                     (radius + 0.10, z + h), (radius - 0.02, z + h)], 72, 0.5)
    parts = [(LACQUER, [body]), (BRASS, [hoop(tall - 0.10, 0.09), hoop(0.10, 0.08)]), (SKIN, [skin(radius, tall, picture)])]
    laces = []
    out = radius * 1.035 + 0.05
    for k in range(cords):
        a, b = 2 * np.pi * k / cords, 2 * np.pi * (k + 0.5) / cords
        for s, e in ((a, b), (b, a + 2 * np.pi / cords)):
            up = s == a
            low, high = 0.16, tall - 0.17
            p = [(np.cos(s + (e - s) * t) * out, np.sin(s + (e - s) * t) * out, (low + (high - low) * t) if up else (high + (low - high) * t)) for t in np.linspace(0, 1, 4)]
            laces.append(props.rope(p, 0.035, 5))
    parts.append(("Nature/Rope", laces))
    return parts


def stage(level):
    parts = drum(RADIUS, FLOOR - GROUND, cords=40)
    level.meshes("stage", props.finish(parts, 0.0, 0.8), (0, 0, GROUND))
    # steps up, for those who do not like to jump
    planks = [box((3.4, 0.56, z + 0.5), (0, -RADIUS - 0.45 - 0.5 * (3 - i), z / 2 - 0.25), 0.04, 2) for i, z in enumerate((0.2, 0.4, 0.6, 0.8))]
    level.meshes("steps", props.finish([(props.WOOD, planks)], 0.0, 0.8), (0, 0, GROUND))


def desk(level):
    """Three drums on top of each other, each smaller, and before the last a music stand."""
    x, y = DESK
    z = GROUND
    for i, (radius, tall) in enumerate(((2.5, 1.3), (2.1, 1.05), (1.7, FLOOR + DESK_TOP - GROUND - 2.35))):
        level.meshes(f"desk {i}", props.finish(drum(radius, tall, False, 14 - 2 * i), 0.0, 0.8), (x, y, z))
        z += tall


def pipes(level, rng):
    """A bamboo organ that fans out behind him, open in the middle for the moon."""
    bamboo, brass, wood = [], [], []
    for side in (-1, 1):
        for k in range(11):
            a = side * np.radians(24 + 4.6 * k)
            r = 19.2 + 0.25 * (k % 2)
            at = np.array([np.sin(a) * r, np.cos(a) * r, 0])
            tall = 4.2 + 4.6 * np.sin(np.pi * (k + 1.5) / 13) + rng.uniform(-0.15, 0.15)
            wide = 0.40 - 0.012 * k
            profile = [(wide, -1.2)]
            knots = np.linspace(0.3, tall - 0.5, max(3, round(tall / 1.15)))
            for q in knots:                                    # the thick rings of bamboo
                profile += [(wide * 0.98, q - 0.07), (wide * 1.13, q - 0.02), (wide * 1.13, q + 0.02), (wide * 0.98, q + 0.07)]
            profile += [(wide, tall), (wide * 0.82, tall), (wide * 0.80, tall - 0.6), (0.0, tall - 0.62)]
            bamboo.append(props.lathe(profile, 16, 0.5).moved(at).with_color(b=rng.random()))
            # the mouth of the pipe
            brass.append(box((0.42, 0.10, 0.16), (0, -wide * 0.98, 0.95), 0.03, 2).moved(at, rot_z(-a)))
        for z in (0.55, 2.7):
            arc = [(np.sin(side * np.radians(t)) * 18.75, np.cos(side * np.radians(t)) * 18.75, z) for t in np.linspace(22, 72, 14)]
            for p, q in zip(arc[:-1], arc[1:]):
                wood.append(props.beam(p, q, 0.22, 0.16, rng))
    level.meshes("organ", props.finish([(BAMBOO, bamboo), (BRASS, brass), (props.WOOD, wood)], 0.0, 1.5), (0, 0, GROUND))


def arch(level, rng):
    """Carries the eight lanterns, which the game hangs up: 4.4 m around a point above his desk."""
    middle = np.array([DESK[0], DESK[1] + 1.6, FLOOR + DESK_TOP + 0.4])
    bow = [middle + [np.cos(t) * -4.95, 0, np.sin(t) * 4.95] for t in np.linspace(0, np.pi, 25)]
    feet = [[(s * -4.95 + middle[0], middle[1], z) for z in (GROUND - 0.8, middle[2])] for s in (-1, 1)]
    wood = [props.beam(p, q, 0.30, 0.26, rng) for p, q in list(zip(bow[:-1], bow[1:])) + feet]
    brass = []
    for i in range(8):
        a = np.pi * (i + 0.5) / 8
        d = np.array([-np.cos(a), 0, np.sin(a)])
        brass.append(props.rope([middle + d * 4.90, middle + d * 4.70], 0.05))
        brass.append(props.lathe([(0.0, 0.0), (0.16, -0.02), (0.20, -0.09), (0.12, -0.12), (0.0, -0.12)], 14).moved(middle + d * 4.4 + [0, 0, 0.42]))
    # a crescent on top
    t = np.linspace(-2.2, 2.2, 23)
    top = middle + [0, 0, 5.75]
    brass += [props.beam(top + [np.sin(a) * 0.62, 0, -np.cos(a) * 0.62], top + [np.sin(b) * 0.62, 0, -np.cos(b) * 0.62], 0.05 + 0.17 * np.cos(a / 2.2 * np.pi / 2), 0.10)
              for a, b in zip(t[:-1], t[1:])]
    level.meshes("arch", props.finish([(props.WOOD, wood), (BRASS, brass)], GROUND, 1.0))


def garlands(level, rng):
    """Paper lanterns on ropes over the audience. Nobody can stand on them."""
    ropes, shades, posts = [], [], []
    spots = [(np.sin(a) * 24.0, np.cos(a) * 24.0) for a in np.radians([42, 66, 90, 114, 138])]
    for side in (-1, 1):
        tops = []
        for x, y in spots:
            z = level.ground(side * x, y)
            posts.append(props.beam((side * x, y, z - 0.5), (side * x, y, z + 4.4), 0.17, 0.17, rng, 0.04))
            tops.append(np.array([side * x, y, z + 4.3]))
            level.keep_clear(side * x, y, 1.2)
        for a, b in zip(tops[:-1], tops[1:]):
            curve = props.sagging(a, b, 1.0, 13)
            ropes.append(props.rope(curve, 0.03))
            for p in curve[2:-1:2]:
                shades.append(props.lathe([(0.0, -0.50), (0.10, -0.50), (0.20, -0.42), (0.27, -0.28), (0.20, -0.13), (0.10, -0.06), (0.0, -0.05)], 12).moved(p))
    level.meshes("garland posts", props.finish([(props.WOOD, posts)]))
    level.meshes("garlands", props.finish([("Nature/Rope", ropes), (SHADE, shades)]), collide=False, shadow=False)


# ------------------------------------------------------------------------------------------------------------- the rest

def seats(level, rng):
    """Places for the audience, on the steps and to both sides of the arch."""
    count = 0
    for (at, _), n in zip(STEPS[:3], (42, 50, 58)):
        for k in range(n):
            a = 2 * np.pi * (k + 0.5 + rng.uniform(-0.22, 0.22)) / n
            r = at + 1.35 + rng.uniform(-0.15, 0.15)
            x, y = np.sin(a) * r, -np.cos(a) * r                # 0 is the south
            if gap(x, y) > 0 or np.abs(np.degrees(np.arctan2(x, -y))) > 146 or abs(x) < 5:
                continue
            level.marker("seat", f"seat {count}", (x, y, level.ground(x, y)), turn=np.arctan2(-x, y) )
            count += 1
    print(count, "seats")


def gameplay(level, rng):
    g = level.ground
    level.marker("sea", "sea", (0, 0, 0), height=0.0)
    level.marker("killzone", "killzone", (0, 0, -7), height=-7.0)
    level.marker("spawn", "spawn", (*SPAWN, g(*SPAWN) + 0.1), turn=np.pi)  # looks north
    level.marker("travel", "travel", (-4.0, -35.0, g(-4.0, -35.0)), turn=np.pi / 2, world="LanternHarbor")
    level.marker("checkpoint", "checkpoint", (2.9, -14.8, g(2.9, -14.8)), turn=np.pi)
    level.marker("stage", "stage", (0, 0, FLOOR), radius=RADIUS)
    level.marker("maestro", "maestro", (*DESK, FLOOR + DESK_TOP))
    level.g.node("lantern maestro", pos=(0, -5.0, FLOOR + 1.0), extras=dict(kind="lantern", id="maestro", name="The Last Word in Music", group="maestro"))
    level.marker("friend", "friend Gogo", (*GOGO, g(*GOGO)), turn=np.pi / 2, who="Gogo", teaches="CHEST_DRUM",
                 says="Shh. The maestro is playing. He says no one can answer him.|I tried! But I fell asleep. Twice."
                      "|Watch where his notes fall, and dance them back. And when it is blue: drum! Take my mask!")
    for x, y, r in ((*GOGO, 3), (-4.0, -35.0, 3.2), (2.9, -14.8, 2.5), (*SPAWN, 3)):
        level.keep_clear(x, y, r)
    line(level, (0, -37), (0, -17), 9)
    ring(level, (DESK[0], DESK[1] + 8.5), 1.4, 6)               # for those who look behind the stage
    for a in np.radians([-100, 100]):
        x, y = np.sin(a) * 27.3, np.cos(a) * 27.3
        ring(level, (x, y), 1.0, 5)
        level.keep_clear(x, y, 2)
    for x, y in ((-3.4, -24.5), (3.4, -24.5), (-2.6, -31), (2.6, -31)):
        level.prop("Cove/LanternPost", (x, y, g(x, y)), rng.uniform(0, 6))
        level.keep_clear(x, y, 1)


def plants(level, rng):
    surface = level.v.top()

    def scatter(count, assets, rule, spacing, scale, sink=0.05, **extras):
        x, y = rng.uniform(-44, 44, (2, count * 160))
        z = map_coordinates(surface, [(x - level.v.low[0]) / level.v.step, (y - level.v.low[1]) / level.v.step], order=1)
        info = dict(z=z, r=np.hypot(x, y), shore=shore_distance(x, y), up=level.v.gradient(np.column_stack([x, y, z]))[:, 2],
                    way=np.where(y < 0, np.abs(x), 99), north=np.where(y > 0, np.abs(x), 99), green=_roll(x / 7, y / 7))
        placed = 0
        for k in np.nonzero(rule(info))[0]:
            if placed == count:
                break
            if level.free(x[k], y[k], spacing):
                level.prop("Nature/" + assets[rng.integers(len(assets))], (x[k], y[k], z[k] - sink), rng.uniform(0, 6.28), rng.uniform(*scale), **extras)
                level.keep_clear(x[k], y[k], spacing * 0.5)
                placed += 1
        return placed

    out = lambda i: (i["r"] > 26.2) & (i["shore"] > 1.8)
    print("scattered", dict(
        palms=scatter(24, ["PalmTall", "PalmMedium", "PalmMedium", "PalmYoung"], lambda i: out(i) & (i["way"] > 6) & (i["north"] > 9), 3.2, (0.85, 1.2), 0.15),
        boulders=scatter(14, ["RockLarge", "RockMedium", "RockSlab"], lambda i: (i["r"] > 27) & (i["z"] > -1.5) & (i["shore"] < 4) & (i["way"] > 5), 3.2, (0.5, 0.9), 0.25),
        stones=scatter(36, ["RockSmall", "RockMedium"], lambda i: (i["r"] > 26) & (i["z"] > -1) & (i["way"] > 2.8), 1.5, (0.3, 0.7), 0.06),
        bushes=scatter(34, ["BushGreen", "BushRed", "Taro", "Fern"], lambda i: out(i) & (i["way"] > 3.2) & (i["north"] > 6), 1.6, (0.7, 1.1), 0.1),
        flowers=scatter(26, ["FlowersYellow", "FlowersWhite"], lambda i: out(i) & (i["way"] > 2.6), 1.1, (0.8, 1.2), 0.0, shadow=False)))


def textures(resources):
    """The drumhead: worn leather with a gold rim and the phases of the moon. And the moon itself."""
    n = 1024
    a = (np.arange(n) + 0.5) / n * 2 - 1
    x, y = np.meshgrid(a, -a)
    r, w = np.hypot(x, y), np.arctan2(x, y)
    rng = np.random.default_rng(5)
    cloud = sum(gaussian_filter(rng.standard_normal((n, n)), s, mode="wrap") * s * k for s, k in ((2, 0.5), (8, 0.7), (34, 1.0)))
    cloud /= cloud.std()
    leather = np.array([0.56, 0.27, 0.30])[None, None] * (1 + 0.085 * cloud - 0.20 * smoothstep(0.75, 1.0, r) + 0.16 * smoothstep(0.55, 0.0, r))[..., None]
    gold = np.array([0.98, 0.78, 0.40])
    line_ = lambda at, wide: smoothstep(wide + 0.002, wide - 0.002, np.abs(r - at))
    picture = np.maximum.reduce([line_(0.945, 0.008), line_(0.70, 0.005), line_(0.30, 0.004), line_(0.32, 0.002)])
    for k in range(16):                                         # thin rays between the inner rings
        d = np.abs(np.sin(w - k * np.pi / 8)) * r * (np.cos(w - k * np.pi / 8) > 0)
        picture = np.maximum(picture, smoothstep(0.004, 0.001, np.where(np.cos(w - k * np.pi / 8) > 0, d, 1)) * (r > 0.36) * (r < 0.40 + 0.06 * (k % 2)))
    for k in range(8):
        c = 2 * np.pi * k / 8
        px, py = x - np.sin(c) * 0.82, y - np.cos(c) * 0.82
        px, py = px * np.cos(c) - py * np.sin(c), px * np.sin(c) + py * np.cos(c)
        q = np.hypot(px, py) / 0.075
        light = np.cos(2 * np.pi * k / 8)                       # 1 is full, -1 is new
        edge = np.sqrt(np.clip(1 - (py / 0.075) ** 2, 0, 1)) * -light
        side = px / 0.075 * (1 if k <= 4 else -1)
        full = smoothstep(1.03, 0.97, q)
        lit = full * smoothstep(-0.03, 0.03, side - edge) if k % 4 or k == 4 else full
        picture = np.maximum(picture, np.maximum(lit, smoothstep(0.10, 0.04, np.abs(q - 1.0))) if k != 4 else smoothstep(0.10, 0.04, np.abs(q - 1.0)))
    worn = np.clip(0.80 + 0.13 * cloud, 0.35, 1)[..., None]
    color = leather * (1 - picture[..., None] * worn) + gold * picture[..., None] * worn
    height_ = np.clip(0.5 + 0.1 * cloud, 0, 1)
    out = resources / "Textures" / "Maestro"
    out.mkdir(parents=True, exist_ok=True)
    pack = lambda *c: Image.fromarray(np.round(np.clip(np.dstack(c), 0, 1) * 255).astype(np.uint8))
    pack(color, height_).save(out / "Skin_Color.png")
    fine = gaussian_filter(cloud, 1.2) * 0.45
    gy, gx = np.gradient(fine)
    rough = 0.62 + 0.05 * cloud - 0.22 * picture
    pack(0.5 - gx * 0.5, 0.5 + gy * 0.5, rough, np.ones_like(r)).resize((512, 512), Image.LANCZOS).save(out / "Skin_Surface.png")
    # the moon: seas, craters with rays, darker towards the edge
    n = 512
    a = (np.arange(n) + 0.5) / n * 2 - 1
    x, y = np.meshgrid(a * 1.25, -a * 1.25)
    r = np.hypot(x, y)
    seas = sum(gaussian_filter(rng.standard_normal((n, n)), s, mode="wrap") * s * k for s, k in ((5, 0.35), (16, 0.7), (44, 1.0)))
    seas = smoothstep(0.0, 1.3, seas / seas.std())
    shade = 1 - 0.30 * seas
    for _ in range(46):
        cx, cy = rng.uniform(-0.85, 0.85, 2)
        s = rng.uniform(0.02, 0.075) * (1 + (rng.random() < 0.12))
        q = np.hypot(x - cx, y - cy) / s
        shade += 0.10 * np.exp(-((q - 1) / 0.22) ** 2) - 0.09 * smoothstep(1.0, 0.7, q)
    shade *= 0.72 + 0.28 * np.sqrt(np.clip(1 - r ** 2, 0, 1))
    disc = smoothstep(1.008, 0.992, r)
    halo = 0.30 * np.exp(-np.clip(r - 1, 0, 1) / 0.055) * smoothstep(1.25, 1.05, r)
    alpha = np.maximum(disc, halo * (1 - disc))
    tint = np.array([1.0, 0.86, 0.60])[None, None] * np.where(disc > 0.5, shade, 1.0)[..., None]
    pack(tint, alpha).save(out / "Moon.png")


def main():
    resources = Path(sys.argv[1])
    textures(resources)
    rng = np.random.default_rng(17)
    v = sculpt()
    pos, tri = v.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    level = Level(v)
    for (i, j), chunk in chunks(terrain, 24.0):
        chunk.uv = None
        level.meshes(f"terrain {i} {j}", [("Nature/Ground", chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    seabed(level)
    stage(level)
    desk(level)
    pipes(level, rng)
    arch(level, rng)
    garlands(level, rng)
    gameplay(level, rng)
    seats(level, rng)
    plants(level, rng)
    out = resources / "Levels" / "MoonStage"
    out.mkdir(parents=True, exist_ok=True)
    level.g.write(out / "MoonStage.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
