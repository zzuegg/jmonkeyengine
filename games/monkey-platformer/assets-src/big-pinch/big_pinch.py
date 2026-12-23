"""Builds the beach of Big Pinch: a round arena between reefs, and the sandcastle that he is so proud of.

Usage: python big_pinch.py <resources directory of the platformer>
Coordinates are Blender's (X east, Y north, Z up, metres), like in mango_cove.py. The arena is around the origin, and Jaime
lands in the south. The reef is low, because the camera has to look over it from outside.

Markers of its own: bigpinch (radius of the arena) and rock (radius), see org.jmonkeyengine.games.jaime.worlds.pinch.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter, map_coordinates

HERE = Path(__file__).resolve()
sys.path[:0] = [str(HERE.parents[3] / "shared" / "assets-src" / "nature"), str(HERE.parents[1] / "mango-cove")]
import cove_props as props  # noqa: E402
from artlib import Part, box, grid_faces, join, rot_z, smooth_normals, unit  # noqa: E402
from mango_cove import Level, line, ring  # noqa: E402
from volume import Volume, chunks, polyline_distance, smoothstep, waves  # noqa: E402

START = time.time()
ARENA = 16.0                                                   # what BigPinch keeps to
FLOOR = 1.6
ROCKS = [(np.sin(a) * 10.5, np.cos(a) * 10.5) for a in np.radians([0, 72, 144, 216, 288])]
ROCK_RADIUS = 1.1
CASTLE = np.array([0.0, 29.0])
PIER = [(-1.5, -37.0), (-1.5, -50.0)]
SPAWN = (-1.5, -45.0)
PIP = (-3.4, -23.0)

_shore, _roll, _rough, _reef = waves(21), waves(22), waves(23), waves(24)


def shore_distance(x, y):
    """Metres inland from the waterline, negative in the sea. The island is a little longer from south to north."""
    r = np.hypot(x, y) + 1e-6
    ux, uy = x / r, y / r
    return 37 + 5.0 * uy * uy + 2.6 * _shore(ux * 2.1, uy * 2.1) - r


def gap(x, y):
    """1 in the way through the reef, in the south."""
    return smoothstep(3.6, 2.0, np.abs(x + 0.6 * np.sin(y * 0.3))) * (y < 0)


def height(x, y):
    d, r = shore_distance(x, y), np.hypot(x, y)
    h = np.interp(d, [-24, -17, -10, -4, 0, 5, 10], [-12, -7.6, -4.2, -1.3, 0.0, 0.9, 1.6])
    dunes = smoothstep(19.5, 24, r) * smoothstep(3, 9, d)
    h = h + dunes * (0.55 + 0.6 * _roll(x / 7, y / 7)) * (1 - gap(x, y)) + 0.04 * _rough(x / 1.6, y / 1.6) * dunes
    # The reef: broken teeth of rock around a floor that is as good as level
    teeth = 0.95 + 0.45 * _reef(x / 1.7, y / 1.7) + 0.25 * _reef(y / 0.8, x / 0.8)
    wall = smoothstep(16.3, 17.0, r) * smoothstep(19.4, 18.2, r) * (1 - gap(x, y))
    h = h + (FLOOR + teeth - h) * wall
    floor = FLOOR + 0.035 * _roll(x / 2.5, y / 2.5)
    h = h + (floor - h) * smoothstep(16.6, 15.8, r)
    # A mound for the castle
    mound = np.hypot((x - CASTLE[0]) / 1.35, y - CASTLE[1])
    return np.maximum(h, FLOOR + 1.0 - 2.2 * smoothstep(5.2, 9.0, mound))


def sculpt():
    v = Volume((-60, -64, -9), (60, 60, 9), 0.4)
    x, y, z = v.grids()
    h = height(x[:, :, 0], y[:, :, 0])
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    big, small = v.noise(31, 5.0), v.noise(32, 2.0)
    r = np.hypot(x, y)
    reef = smoothstep(15.9, 16.6, r) * smoothstep(20, 19, r)
    d = (z - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + (0.30 * big + 0.20 * small) * reef * (z > FLOOR + 0.1)
    for i, (px, py) in enumerate(ROCKS):  # leaning a little, thick at the foot, with ledges
        top = 3.5 + 0.7 * (i % 3)
        k = np.clip((z - FLOOR) / top, 0, 1)
        q = np.hypot(x - px - 0.15 * k * np.sin(i * 2), y - py - 0.15 * k * np.cos(i * 2))
        wide = ROCK_RADIUS + 0.30 * (1 - k) ** 3 + 0.14 * np.sin(k * 9 + i) - 0.35 * smoothstep(0.75, 1.0, k)
        pillar = np.maximum(q - wide + 0.16 * big + 0.13 * small, z - FLOOR - top + 0.25 * small)
        d = np.minimum(d, pillar)
    v.d = gaussian_filter(d.astype(np.float32), 0.6)
    return v


def paint(v, pos, normal):
    """Vertex weights for the ground material: grass, sand, dirt and baked occlusion."""
    x, y, z = pos.T
    ao = v.occlusion(pos, normal)
    r, d = np.hypot(x, y), shore_distance(x, y)
    n1 = _rough(x / 2.2, y / 2.2)
    rock = smoothstep(0.80, 0.62, normal[:, 2] + 0.06 * n1) * (z > 0.2)
    rock = np.maximum(rock, (np.abs(r - 17.7) < 1.6) * smoothstep(FLOOR + 0.35, FLOOR + 0.75, z + 0.1 * n1))
    grass = smoothstep(0.15, 0.6, _roll(x / 7, y / 7) + 0.3 * n1) * smoothstep(20, 23, r) * smoothstep(5, 9, d)
    grass = grass * smoothstep(8.5, 11.5, np.hypot((x - CASTLE[0]) / 1.35, y - CASTLE[1])) * (1 - rock)
    # Where he has trampled the sand
    dirt = 0.30 * smoothstep(14, 9, r) * smoothstep(-0.2, 0.5, _roll(x / 3, y / 3)) * (1 - rock)
    sand = np.clip(1 - rock - grass - dirt, 0, 1)
    return np.stack([grass, sand, dirt, ao], 1)


def seabed(level):
    """Carries the bottom of the sea on beyond the sculpted terrain."""
    a = np.linspace(0, 2 * np.pi, 129)
    inland = np.concatenate([[-12, -14, -17, -20, -26], np.linspace(-32, -260, 12)])
    r = shore_distance(np.cos(a), np.sin(a))[:, None] + 1 - inland
    x, y = np.cos(a)[:, None] * r, np.sin(a)[:, None] * r
    z = np.interp(inland, [-260, -90, -30, -24, -17, -12], [-70, -48, -17, -12.4, -8.2, -5.6]) + 0 * x
    part = Part(np.stack([x, y, z], -1).reshape(-1, 3), grid_faces(len(a), len(inland)))
    if part.normal[:, 2].mean() < 0:
        part = Part(part.pos, part.tri[:, ::-1])
    level.meshes("seabed", [("Nature/Ground", part.with_color(r=0.0, g=1.0, b=0.0, a=1.0))], collide=False, shadow=False)


# ---------------------------------------------------------------------------------------------------- the sandcastle

def crumble(part, rng, amount=0.05):
    """Packed sand is never quite straight. Points at the same place move together."""
    wave = waves(int(rng.integers(1000)))
    p = part.pos
    push = np.stack([wave(p[:, 1] / 0.7 + p[:, 2], p[:, 2] / 0.6), wave(p[:, 0] / 0.7 - p[:, 2], p[:, 2] / 0.6 + 9),
                     0.5 * wave(p[:, 0] / 0.8, p[:, 1] / 0.8)], 1)
    return Part(p + push * amount, part.tri, part.uv)


def tower(rng, at, radius, tall, cone=False):
    """What comes out of a bucket: wider at the foot, a rim on top, and teeth or a pointed roof."""
    r = radius
    profile = [(r * 1.22, -0.6), (r * 1.18, 0.0), (r * 1.04, 0.35)]
    profile += [(r * (1.04 - 0.14 * t), 0.35 + (tall - 0.9) * t) for t in np.linspace(0.12, 1, 7)]
    profile += [(r * 1.10, tall - 0.42), (r * 1.13, tall - 0.30), (r * 1.13, tall - 0.04), (r * 1.08, tall)]
    if cone:
        profile += [(r * 1.02, tall + 0.05)] + [(r * 1.02 * (1 - t) + 0.02, tall + 0.05 + 2.1 * r * t) for t in np.linspace(0.12, 0.97, 7)]
    profile += [(0.0, profile[-1][1] + (0.03 if cone else 0.0))]
    parts = [crumble(props.lathe(profile, 28), rng)]
    if not cone:
        n = max(6, round(r * 5.2))
        for k in range(n):
            a = 2 * np.pi * k / n
            tooth = box((0.30, 2 * np.pi * r / n * 0.56, 0.46), (r * 0.97, 0, tall + 0.18), 0.09, 3)
            parts.append(crumble(tooth.moved((0, 0, 0), rot_z(a)), rng, 0.03))
    return [p.moved((*at, 0)) for p in parts]


def wall(rng, a, b, tall):
    a, b = np.array([*a, 0.0]), np.array([*b, 0.0])
    length = np.linalg.norm(b - a)
    turn = rot_z(np.arctan2(*(b - a)[[1, 0]]))
    parts = [box((length, 0.95, tall + 0.6), (length / 2, 0, tall / 2 - 0.3), 0.12, 3)]
    n = max(2, round(length / 0.95))
    for k in range(n):
        parts.append(box((0.52, 0.99, 0.44), ((k + 0.5) * length / n, 0, tall + 0.16), 0.09, 3))
    return [crumble(p, rng, 0.04).moved(a, turn) for p in parts]


def castle(level, rng):
    base = level.ground(*CASTLE) - 0.05
    corners = [(-6.2, -3.6), (6.2, -3.6), (6.6, 4.0), (-6.6, 4.0)]
    sand = []
    for i, c in enumerate(corners):
        sand += tower(rng, c, 1.35 if i < 2 else 1.55, 3.6 if i < 2 else 4.6, cone=i > 1)
    for a, b, tall in ((corners[1], corners[2], 2.1), (corners[2], corners[3], 2.6), (corners[3], corners[0], 2.1),
                       (corners[0], (-1.9, -4.0), 2.1), ((1.9, -4.0), corners[1], 2.1)):
        sand += wall(rng, a, b, tall)
    for x in (-1.9, 1.9):  # the gate
        sand += tower(rng, (x, -4.0), 0.85, 3.2)
    sand.append(crumble(box((3.0, 1.0, 0.8), (0, -4.0, 2.75), 0.14, 3), rng))
    sand += tower(rng, (0, 1.2), 2.5, 4.4)                      # the keep, one bucket on the other
    sand += [p.moved((0, 0, 4.4)) for p in tower(rng, (0, 1.2), 1.65, 2.6)]
    sand += [p.moved((0, 0, 7.0)) for p in tower(rng, (0, 1.2), 0.95, 1.5, cone=True)]
    parts = []
    for p in sand:
        # Wet and dark at the foot, and with a shadow under every rim
        dark = 0.62 + 0.38 * smoothstep(0.0, 1.6, p.pos[:, 2])
        p = Part(p.pos, p.tri, None, p.normal)
        parts.append(("Nature/Ground", p.with_color(r=0.0, g=1.0, b=0.0, a=dark)))
    everything = [("Nature/Ground", join([p for _, p in parts]))]
    # A flagpole with a leaf-colored cloth on the highest roof
    pole = props.beam((0, 1.2, 10.0), (0.06, 1.2, 12.9), 0.09, 0.09, rng)
    cloth = flag()
    everything += [("Nature/Planks", pole), ("Cove/Bandana", cloth)]
    level.meshes("sandcastle", everything, (*CASTLE, base))
    # Shells that he won, as trophies on the walls
    for x, y, z, s in ((-6.2, -3.6, 3.62, 1.5), (6.2, -3.6, 3.62, 1.5), (0, -4.0, 3.15, 1.1)):
        level.prop("Shell/Shell", (CASTLE[0] + x, CASTLE[1] + y, base + z), np.pi, s, moves=True)  # "moves": its material can't be instanced
    level.keep_clear(*CASTLE, 9.5)
    return base


def flag():
    u, w = np.meshgrid(np.linspace(0, 1, 15), np.linspace(0, 1, 6))
    x = 0.08 + 1.9 * u
    y = 1.2 + 0.16 * np.sin(u * 7.5) * u
    z = 12.8 - w * (1 - 0.75 * u) - 0.25 * u
    front = Part(np.stack([x, y, z], -1).reshape(-1, 3), grid_faces(6, 15), np.stack([u, w], -1).reshape(-1, 2))
    back = Part(front.pos + front.normal * -0.02, front.tri[:, ::-1], front.uv, -front.normal)
    return join([front, back])


def pier(level, rng):
    a, b = np.array([*PIER[0], 1.35]), np.array([*PIER[1], 1.35])
    wood = []
    n = int((a[1] - b[1]) / 0.42)
    for k in range(n):
        y = a[1] - (k + 0.5) * (a[1] - b[1]) / n
        w = 1.45 + rng.uniform(-0.08, 0.08)
        wood.append(props.beam((a[0] - w, y, 1.31), (a[0] + w, y, 1.31 + rng.uniform(-0.02, 0.02)), 0.09, 0.38, rng))
    for x in (-1.15, 1.15):
        wood.append(props.beam((a[0] + x, a[1] + 0.6, 1.16), (a[0] + x, b[1], 1.16), 0.2, 0.2, rng))
        for y in np.linspace(a[1] - 0.4, b[1] + 0.3, 5):
            tall = 2.25 if y < b[1] + 1 else 1.3
            wood.append(props.beam((a[0] + x * 1.2, y, -5), (a[0] + x * 1.2 + rng.uniform(-0.1, 0.1), y, tall), 0.26, 0.26, rng, 0.05))
    level.meshes("pier", props.finish([(props.WOOD, wood)]))


def gameplay(level, rng):
    g = level.ground
    level.marker("sea", "sea", (0, 0, 0), height=0.0)
    level.marker("killzone", "killzone", (0, 0, -7), height=-7.0)
    level.marker("spawn", "spawn", (*SPAWN, 1.45), turn=np.pi)  # looks north
    level.marker("travel", "travel", (-4.4, -34.5, g(-4.4, -34.5)), turn=np.pi / 2, world="MangoCove")
    level.marker("checkpoint", "checkpoint", (2.6, -21.5, g(2.6, -21.5)), turn=np.pi)
    level.marker("bigpinch", "bigpinch", (0, 3.0, g(0, 3.0)), radius=ARENA)
    for x, y in ROCKS:
        level.marker("rock", "rock", (x, y, FLOOR), radius=ROCK_RADIUS)
        level.keep_clear(x, y, 2)
    level.marker("lantern", "lantern pinch", (0, -10.0, g(0, -10.0) + 1.0), id="pinch", name="Too Big for His Shell", group="bigpinch")
    level.marker("friend", "friend Pip", (*PIP, g(*PIP)), turn=np.pi / 2, who="Pip", teaches="ACORN_COPTER",
                 says="Psst! Down here! That is Big Pinch. He says the whole beach is his.|I only wanted one grain of sand. For my collection."
                      "|He watches everyone who is big. But he never looks down! Small is good, take my mask!")
    level.keep_clear(*PIP, 3)
    level.keep_clear(-4.4, -34.5, 3.2)
    level.keep_clear(2.6, -21.5, 2.5)
    line(level, (-1.5, -34), (-0.6, -25), 6)
    # Something for those who look behind the castle, and around the beach
    ring(level, (CASTLE[0], CASTLE[1] + 8.4), 1.4, 6)
    for a in np.radians([-62, 62, 180 - 48, 180 + 48]):
        x, y = np.sin(a) * 25, np.cos(a) * 25
        ring(level, (x, y), 1.1, 5)
        level.keep_clear(x, y, 2.0)
    for x, y, r in ((-22, -16, 2.5), (23, -13, 2.5), (-26, 6, 2.5)):
        level.marker("crab", "crab", (x, y, g(x, y)), radius=r)
        level.keep_clear(x, y, 2)
    at, turn = (30.5, 9.0), 2.0
    level.prop("Cove/Wreck", (*at, min(g(*at), 0.9)), turn)
    level.keep_clear(*at, 6)
    for x, y, kind in ((1.6, -36.5, "Barrel"), (2.5, -35.6, "Crate"), (24.5, 5.0, "Barrel"), (25.6, 3.6, "Crate")):
        level.prop("Cove/" + kind, (x, y, g(x, y) - 0.05), rng.uniform(0, 6))
        level.keep_clear(x, y, 1)
    for x, y in ((-3.6, -19.6), (3.9, -18.9), (-3.2, 21.9), (3.2, 21.9)):  # light at both ways out
        level.prop("Cove/LanternPost", (x, y, g(x, y)), rng.uniform(0, 6))
        level.keep_clear(x, y, 1)


def plants(level, rng):
    surface = level.v.top()

    def scatter(count, assets, rule, spacing, scale, sink=0.05, **extras):
        x, y = rng.uniform(-44, 44, (2, count * 160))
        z = map_coordinates(surface, [(x - level.v.low[0]) / level.v.step, (y - level.v.low[1]) / level.v.step], order=1)
        info = dict(z=z, r=np.hypot(x, y), shore=shore_distance(x, y), up=level.v.gradient(np.column_stack([x, y, z]))[:, 2],
                    way=np.where(y < 0, np.abs(x + 1), 99), green=_roll(x / 7, y / 7))
        placed = 0
        for k in np.nonzero(rule(info))[0]:
            if placed == count:
                break
            if level.free(x[k], y[k], spacing):
                level.prop("Nature/" + assets[rng.integers(len(assets))], (x[k], y[k], z[k] - sink), rng.uniform(0, 6.28), rng.uniform(*scale), **extras)
                level.keep_clear(x[k], y[k], spacing * 0.5)
                placed += 1
        return placed

    # Trunks stay well outside the reef, so that nothing gets between Jaime and the camera
    print("scattered", dict(
        palms=scatter(26, ["PalmTall", "PalmMedium", "PalmMedium", "PalmYoung"],
                      lambda i: (i["r"] > 25) & (i["shore"] > 3) & (i["up"] > 0.92) & (i["way"] > 6), 3.4, (0.85, 1.2), 0.15),
        boulders=scatter(16, ["RockLarge", "RockMedium", "RockSlab"],
                         lambda i: (i["r"] > 22) & (i["z"] > -1.5) & (i["shore"] < 6) & (i["way"] > 5), 3.4, (0.5, 1.0), 0.25),
        stones=scatter(44, ["RockSmall", "RockMedium"], lambda i: (i["r"] > 20) & (i["z"] > -1) & (i["up"] > 0.8) & (i["way"] > 2.5), 1.5, (0.3, 0.7), 0.06),
        bushes=scatter(26, ["BushGreen", "BushRed", "Taro", "Fern"], lambda i: (i["r"] > 22) & (i["shore"] > 7) & (i["green"] > 0.2) & (i["way"] > 3),
                       1.6, (0.7, 1.1), 0.1),
        flowers=scatter(24, ["FlowersYellow", "FlowersWhite"], lambda i: (i["r"] > 21) & (i["shore"] > 7) & (i["green"] > 0.1) & (i["way"] > 2.5),
                        1.1, (0.8, 1.2), 0.0, shadow=False)))


def main():
    resources = Path(sys.argv[1])
    rng = np.random.default_rng(12)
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
    castle(level, rng)
    pier(level, rng)
    gameplay(level, rng)
    plants(level, rng)
    out = resources / "Levels" / "BigPinch"
    out.mkdir(parents=True, exist_ok=True)
    level.g.write(out / "BigPinch.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
