"""Builds Ember Caldera: the outer slope, the crater with its cone, the basalt organ hall and the crystal cave.

Usage: python ember_caldera.py <resources directory of the platformer>
Everything here is written in the axes of the game (X east, Y up, south is +Z, metres). Only the volume and the mesh
library use Blender's; place() turns one into the other. The heart of the volcano is at the origin.

Gameplay nodes carry glTF extras, see the classes in org.jmonkeyengine.games.jaime.worlds.caldera.
"""
import sys
import time
from pathlib import Path

import numpy as np
from scipy.ndimage import gaussian_filter

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, Part, box, grid_faces, join, smooth_normals, tube, unit  # noqa: E402
from volume import Volume, chunks, polyline_distance, smoothstep, waves  # noqa: E402

START = time.time()
GROUND, BASALT, ORGAN, CRYSTAL, VEIN = "Caldera/Ground", "Caldera/Basalt", "Caldera/Organ", "Caldera/Crystal", "Caldera/Vein"
WOOD, BRASS = "Nature/Planks", "Cove/Brass"
LAKE = 1.0                                                     # the height of all lava that is not a tide

ISLANDS = [(0, 35.5, 1.5, 4.5), (0, 50, 1.5, 3.6), (29, 1, 1.6, 3.0), (37.5, -3, 1.6, 2.4), (17, -25, 1.6, 2.8), (26, -33, 1.7, 3.0),
           (-27, -2, 1.6, 2.8), (-37, 1, 1.6, 2.4), (-22, 25, 1.6, 2.6), (-32.5, 22, 2.4, 5.2), (22, 25, 1.6, 2.4), (-11, -32, 1.6, 2.6)]
NEEDLE = (-29.5, 11.0, 12.5, 2.4)
BALCONY = (-32.3, -32.3, 13.6, 5.4)
TUNNEL = [(-15, -60, 9.6), (-25, -56, 10.6), (-31, -46, 12.5), (-32.3, -34, 13.6)]
ALCOVE = (-59.5, 41.0, 4.6)
SPIRAL_TURN = np.radians(360)
TRACK_RADIUS, TRACK_START, TRACK_TURN, TRACK_BEATS = 39.0, np.radians(225), np.radians(285), 32
#        a bar of four beats per group; 1 is a beat on which the cart has to jump
SONG = "0001" "0101" "0010" "1010" "0110" "1001" "1010" "1100"

_edge, _roll, _peak, _fine = waves(11), waves(12), waves(13), waves(14)


def place(x, y, z):
    """From the axes of the game to Blender's."""
    return np.array([x, -z, y], float)


def cone_path():
    """Once around the cone: from the south foot up to the door of the shaft."""
    t = np.linspace(0, 1, 120)
    a, r = t * SPIRAL_TURN, 21.2 - 5.8 * t
    return np.column_stack([np.sin(a) * r, np.cos(a) * r, 2 + 10 * smoothstep(0.02, 0.97, t)])


PATH = cone_path()


def track(s):
    """The rails at a share s of the ride: x, y, z."""
    a = TRACK_START - TRACK_TURN * s
    return np.stack([TRACK_RADIUS * np.sin(a), 13.1 - 10.4 * s ** 2.4, TRACK_RADIUS * np.cos(a)], -1)


def valley_width(z):
    return 13 + 7 * smoothstep(62, 95, z)


def height(x, z):
    """The ground without caves."""
    r = np.hypot(x, z)
    wild = r + 1.5 * _edge(x / 7, z / 7)
    h = np.interp(wild, [0, 41.5, 43, 45.5, 49, 55, 62, 84, 88, 92, 98], [-2, -2, -1, 9, 18, 27, 31, 31, 22, -3, -8])
    h = h + smoothstep(50, 60, r) * smoothstep(90, 82, r) * (1.4 * _roll(x / 8, z / 8) + 7 * np.maximum(_peak(x / 26, z / 26), -0.3))

    across = np.abs(x) + 1.0 * _edge(x / 5, z / 5) * smoothstep(34, 44, z)
    beyond = np.maximum(across - valley_width(z), 0)
    floor = np.interp(z, [36, 59.6, 60.4, 71.6, 72.4, 81.6, 82.4, 97, 103, 112], [-2, -2, 2, 2, -2, -2, 2, 1.6, -2.5, -7])
    h = np.where(z > 36, np.minimum(h, floor + 2.3 * beyond), h)
    h = np.where(z > 60, np.maximum(h, floor - 2.5 * beyond), h)

    h = np.maximum(h, np.interp(r + 0.35 * _edge(x / 3, z / 3) * smoothstep(10, 12, r), [0, 9.8, 10.6, 13, 19.5, 22.6, 23.8, 30],
                                [30.3, 30.3, 28, 15, 2.4, 2, -3, -40]))
    d_path, y_path = polyline_distance(x, z, PATH)
    h = h + (y_path - h) * smoothstep(2.4, 1.6, d_path)
    for ix, iz, top, radius in [*ISLANDS, NEEDLE]:
        d = np.hypot(x - ix, z - iz) + 0.35 * _edge(x / 2, z / 2)
        slope = 6 if top < 5 else 9
        h = np.maximum(h, top - slope * smoothstep(radius, radius + 1.4, d) - 7 * np.maximum(d - radius - 1.4, 0))
    bx, bz, top, radius = BALCONY
    h = h + (top - h) * smoothstep(radius + 0.9, radius - 0.2, np.hypot(x - bx, z - bz))
    return h


def room(x, y, z, x0, x1, y0, y1, z0, z1):
    """Distance to a box."""
    return np.maximum(np.maximum(np.maximum(x0 - x, x - x1), np.maximum(z0 - z, z - z1)), np.maximum(y0 - y, y - y1))


def sculpt():
    v = Volume((-94, -106, -6.5), (94, 94, 41), 0.6)
    x, minus_z, y = v.grids()
    z = -minus_z
    h = height(*np.broadcast_arrays(x[:, :, 0], z[:, :, 0]))
    gx, gy = np.gradient(h, v.step)
    slope = np.hypot(gx, gy)
    cliff = smoothstep(0.9, 2.2, slope)
    for axis in (0, 1):
        cliff = np.maximum(cliff, np.maximum(np.roll(cliff, 1, axis), np.roll(cliff, -1, axis)))
    cliff *= smoothstep(1.5, 2.6, polyline_distance(x[:, :, 0], z[:, :, 0], PATH)[0])
    big, small = v.noise(5, 10.0), v.noise(6, 3.6)
    # Upright joints instead of flat layers, because this rock is basalt.
    joints = np.abs(((x * 0.8 + z * 0.6 + 0.8 * big) / 2.1) % 1 - 0.5) + np.abs(((x * 0.6 - z * 0.8 + 0.8 * big) / 2.4) % 1 - 0.5)
    carve = 0.9 * big + 0.4 * small + 0.8 * (joints - 0.5)
    d = (y - h[..., None]) / np.sqrt(1 + slope[..., None] ** 2) + carve * cliff[..., None] * 0.85
    d = np.maximum(d, y - np.maximum(h[..., None], LAKE) - 0.9)

    rough = 0.9 * big + 0.45 * small + 0.5 * (joints - 0.5)

    def cut(distance, floor):
        nonlocal d
        d = np.maximum(d, -(distance + rough * smoothstep(floor + 0.6, floor + 2.6, y)))

    # The organ hall in the east
    cut(room(x, y, z, 40, 80, 2, 25, -11.5, 11.5), 2)
    d = np.maximum(d, -(np.hypot(x - 63, z - 2) - 3.4 + 0.5 * small) * np.where(y > 15, 1, 0) - 99 * (y <= 15))
    # The crystal cave in the north, with its pit of lava and the way in from the lake
    cut(room(x, y, z, 18, 38, 2, 20, -71, -49), 2)
    cut(room(x, y, z, -20, 17.7, -1.5, 25, -70, -50), -1.5)
    cut(room(x, y, z, 21, 34, 2, 9.5, -52, -36), 2)
    d = np.maximum(d, -(np.hypot(x - 28, z + 62) - 2.6 + 0.5 * small) * np.where(y > 14, 1, 0) - 99 * (y <= 14))
    # The tunnel from the end of the melody to the balcony of the mine cart
    way, floor = polyline_distance(x[:, :, 0], z[:, :, 0], TUNNEL)
    way, floor = way[..., None], floor[..., None]
    d = np.maximum(d, -np.maximum(np.maximum(way - 2.0, floor - y), y - floor - 3.6) - 0.15 * small)
    # The hall of the golem in the west, and behind it the passage along the wall of fire
    cut(room(x, y, z, -78, -38, 2, 18, -11.5, 11.5), 2)
    d = np.maximum(d, -(np.hypot(x + 60, z) - 5 + 0.6 * small) * np.where(y > 12, 1, 0) - 99 * (y <= 12))
    d = np.maximum(d, -room(x, y, z, -62.0, -56.4, 2, 7.2, 9, 13))
    d = np.maximum(d, -room(x, y, z, -62.0, -56.4, -1.5, 7.2, 12.2, 37))
    cut(room(x, y, z, ALCOVE[0] - 4, ALCOVE[0] + 4, 2, 8.5, 36, 46), 2)
    # The shaft in the cone, a bit wider than its lining, and its door
    d = np.maximum(d, -room(x, y, z, -5.5, 5.5, 11.4, 50, -5.5, 5.5))
    d = np.maximum(d, -room(x, y, z, -2.2, 2.2, 12.0, 16.4, 0, 17))
    v.d = gaussian_filter(d.astype(np.float32), 0.55)
    return v


def paint(v, pos, normal):
    """Vertex weights for the ground: ash, sulphur, cinder and baked occlusion."""
    x, z, y = pos[:, 0], -pos[:, 1], pos[:, 2]
    r = np.hypot(x, z)
    ao = v.occlusion(pos, normal, rays=16, reach=14.0)
    n1, n2 = _fine(x / 2.4, z / 2.4), _roll(x / 6, z / 6)
    flat = smoothstep(0.72, 0.9, normal[:, 2])
    golem = (x < -36) & (np.abs(z) < 15) & (y < 19)
    organ = (x > 42) & (np.abs(z) < 14) & (y < 26)
    crystal = (z < -46) & (x > -24) & (x < 40) & (y < 26)
    slope = z > 58
    on_path = smoothstep(2.2, 1.1, polyline_distance(x, z, PATH)[0] + 0.4 * n1) * (y > 1.8)
    ash = np.where(slope, 1.0, np.where(y > 16, 0.85, 0.35 + 0.4 * n2))
    ash = np.where(organ | crystal, 0.12 + 0.2 * n2, ash)
    sulphur = np.where(golem, 0.75 + 0.5 * n2, smoothstep(0.35, 0.8, n2 + 0.3 * n1) * (~slope) * (~organ) * (~crystal) * 0.6)
    cinder = np.maximum(on_path, smoothstep(0.1, 0.6, _edge(x / 9, z / 9) + 0.3 * n1) * (slope | (r < 26)) * 0.9)
    trail = smoothstep(2.6, 1.2, np.abs(x - 2.0 * _roll(z / 14, 0 * z)) + 0.5 * n1) * slope * (y < 4)
    cinder = np.maximum(cinder, trail)
    near_lava = smoothstep(2.0, 1.2, y)  # scorched
    sulphur, cinder = np.clip(sulphur, 0, 1), np.clip(np.maximum(cinder, near_lava), 0, 1)
    ash = np.clip(ash, 0, 1) * (1 - np.maximum(sulphur, cinder))
    sulphur = sulphur * (1 - cinder)
    keep = flat
    return np.stack([ash * keep, sulphur * keep, cinder * keep, ao], 1)


def hexagons(inside, top, bottom, radius, rng, gap=0.03):
    """A field of six-sided columns with flat tops. inside(x, z) picks the columns, top(x, z) is their height."""
    w = np.sqrt(3) * radius
    cells = {}
    span = 80
    for j in range(int(-span / (1.5 * radius)), int(span / (1.5 * radius)) + 1):
        for i in range(int(-span / w), int(span / w) + 1):
            x, z = (i + 0.5 * (j % 2)) * w, j * 1.5 * radius
            if inside(x, z):
                cells[i, j] = (x, z, float(top(x, z)))
    angles = np.radians(60 * np.arange(6) + 30)
    out = np.column_stack([np.cos(angles), np.sin(angles)])
    pos, tri, normal, color = [], [], [], []

    def face(points, n, shade, tint):
        k = sum(len(p) for p in pos)
        pos.append(np.array(points))
        fan = [(k, k + i, k + i + 1) for i in range(1, len(points) - 1)]
        a = np.cross(np.subtract(points[1], points[0]), np.subtract(points[2], points[0]))
        tri.extend(fan if a @ n > 0 else [t[::-1] for t in fan])
        normal.append(np.tile(n, (len(points), 1)))
        color.append(np.column_stack([shade, np.full(len(points), float(n[2] > 0.5)), np.full(len(points), tint), np.ones(len(points))]))

    def lies(p, y):
        return [p[0], -p[1], y]

    for (i, j), (x, z, y) in cells.items():
        tint = rng.random()
        middle = np.array([x, z])
        edge, rim = middle + out * (radius - gap), middle + out * (radius - gap - 0.06)
        face([lies(p, y) for p in rim], np.array([0, 0, 1.0]), np.full(6, 0.95), tint)
        # neighbours in the order of the sides, which lie between two corners
        odd = j % 2
        around = [(i + odd, j + 1), (i - 1 + odd, j + 1), (i - 1, j), (i - 1 + odd, j - 1), (i + odd, j - 1), (i + 1, j)]
        for s in range(6):
            a, b = edge[s], edge[(s + 1) % 6]
            ra, rb = rim[s], rim[(s + 1) % 6]
            side = unit(np.append((a + b) / 2 - middle, 0) * [1, -1, 1])
            face([lies(ra, y), lies(rb, y), lies(b, y - 0.06), lies(a, y - 0.06)], unit(side + [0, 0, 1.0]), np.full(4, 0.9), tint)
            other = cells.get(around[s])
            low = y - 0.12 if other and other[2] >= y else max(bottom, other[2] - 0.12) if other else bottom
            shade = 0.45 if other else 0.8
            face([lies(a, y - 0.06), lies(b, y - 0.06), lies(b, low), lies(a, low)], side, np.array([0.85, 0.85, shade, shade]), tint)
    return Part(np.concatenate(pos), np.array(tri), None, np.concatenate(normal), np.concatenate(color))


def within(x0, x1, z0, z1, margin=0.0):
    return lambda x, z: x0 - margin < x < x1 + margin and z0 - margin < z < z1 + margin


def disc(cx, cz, r):
    return lambda x, z: np.hypot(x - cx, z - cz) < r


def slab(x0, x1, y0, y1, z0, z1, bevel=0.08):
    """A box between two corners."""
    return box((x1 - x0, z1 - z0, y1 - y0), place((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), bevel)


class Level:
    def __init__(self, volume):
        self.v = volume
        self.g = Gltf()

    def ground(self, x, z, below=1e9):
        y = self.v.ground(x, -z, below)
        if y is None:
            raise ValueError(f"no ground at {x}, {z}")
        return y

    def marker(self, kind, x, y, z, /, turn=None, name=None, **extras):
        if kind in ("mango", "lantern", "chime") and self.v.sample(place(x, y, z)[None])[0] < 0.25:
            raise ValueError(f"{kind} is inside the ground at {x}, {y}, {z}")
        if name:
            extras["name"] = name
        self.g.node(name or kind, pos=place(x, y, z), rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, x, y, z, turn=0.0, scale=1.0, **extras):
        self.g.node(asset.split("/")[-1], pos=place(x, y, z), rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def meshes(self, name, parts, at=None, **extras):
        """Parts are in the place where they belong; with "at" they become a node there that can move."""
        parts = [(m, p) for m, p in parts if len(p.tri)]
        if at is not None:
            parts = [(m, p.moved(-place(*at))) for m, p in parts]
        self.g.node(name, self.g.mesh(name, parts), pos=None if at is None else place(*at), extras=extras or None)

    def piston(self, x0, x1, z0, z1, top, thick, way, pattern, rng, radius=0.62, stone_material=BASALT):
        """Columns that move. (x0, x1, z0, z1) is where they stand at rest, top the height at rest."""
        at = ((x0 + x1) / 2, top, (z0 + z1) / 2)
        stone = hexagons(within(x0, x1, z0, z1), lambda x, z: top, top - thick, radius, rng) if thick > 1 else \
            slab(x0, x1, top - thick, top, z0, z1)
        glow = [slab(x0 - 0.02, x1 + 0.02, top - 0.17, top - 0.09, z0 - 0.02, z1 + 0.02, 0)]
        self.meshes("piston", [(stone_material, stone), (VEIN, join(glow))], at, kind="piston", collide=False,
                    x=way[0], y=way[1], z=way[2], pattern=pattern)

    def mangoes(self, points, lift=0.9, below=1e9):
        for x, z in points:
            self.marker("mango", x, self.ground(x, z, below) + lift, z)

    def line(self, a, b, count, lift=0.9, below=1e9):
        self.mangoes([(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for t in np.linspace(0, 1, count)], lift, below)


def lava(level, _):
    level.marker("lava", 0, LAKE, 7, x=46.0, z=54.0, pattern="0001", name="lake")
    level.marker("lava", 0, LAKE, 77, x=21.0, z=5.4, pattern="0001", name="river")
    level.marker("lava", -1, LAKE, -60, x=20.0, z=11.0, pattern="0", name="pit")
    level.marker("lava", -59.2, 0.7, 25.1, x=3.2, z=12.6, pattern="0", name="moat")
    level.marker("sea", 0, 0, 0, height=0.0)
    level.marker("killzone", 0, -9, 0, height=-9.0)


def outer_slope(level, rng):
    g = level.ground
    level.marker("spawn", 0, g(0, 92) + 0.02, 92, turn=np.pi)
    level.marker("travel", 5, 1.8, 89.5, turn=-1.57, world="LanternHarbor")
    # They appear beside the place where he arrived, once he has found what they ask for
    level.marker("lantern", -5, g(-5, 93) + 1.0, 93, id="mangoes", name="A Hundred Embers of Gold", group="mangoes")
    level.marker("lantern", 5, g(5, 93) + 1.0, 93, id="chimes", name="Chimes of the Chimney", group="chimes")
    level.marker("checkpoint", 4.5, g(4.5, 62.5), 62.5)
    level.line((0, 88), (0, 84), 3)
    level.line((8, 90), (12, 84), 4)
    level.line((-9, 90), (-13, 85), 4)
    level.line((2, 70), (6, 64), 4)
    # The dance floor: the imps have to turn to stone on all three plates
    for i, (x, z) in enumerate(((-6.0, 62.9), (-4.6, 69.0), (-11.0, 67.2))):
        y = g(x, z)
        plate = hexagons(lambda a, b: np.hypot(a, b) < 1.75, lambda a, b: y + 0.12, y - 0.5, 0.75, rng)
        level.meshes("plate", [(BASALT, plate.moved(place(x, 0, z)))], (x, y + 0.12, z), kind="plate", group="dance", order=i + 1)
    for x, z in ((-8.5, 65.5), (-5.0, 66.0), (-9.5, 69.5)):
        level.marker("imp", x, g(x, z), z, radius=6.0, again=1)
    x, z = 9.8, 66.0
    y = g(x, z)
    bars = [tube([place(x + np.sin(a) * 1.25, y - 0.4, z + np.cos(a) * 1.25), place(x + np.sin(a) * 1.25, y + 2.5, z + np.cos(a) * 1.25)],
                 0.09, 6) for a in np.arange(12) * np.pi / 6]
    top = tube([place(x, y + 2.45, z), place(x, y + 2.7, z)], 1.45, 12)
    level.meshes("gate", [(BASALT, join([*bars, top]))], (x, y, z), kind="gate", collide=False, group="dance", y=-3.2)
    level.marker("chime", x, y + 1.2, z, note=1)
    # Across the pool in the breach
    level.mangoes([(0, 50), (0, 52), (0, 48)])


def crater(level, rng):
    g = level.ground
    for x, z, _, _ in ISLANDS[2:11]:
        level.marker("mango", x, g(x, z) + 0.9, z)
    level.mangoes([(0, 33), (0, 38), (2.2, 35.5), (-2.2, 35.5)])
    level.marker("checkpoint", 3.4, g(3.4, 21), 21)
    for t in np.linspace(0.08, 0.92, 14):
        x, z, _ = PATH[int(t * 119)]
        level.marker("mango", x, g(x, z) + 0.9, z)
    level.mangoes([(8.3 * np.sin(a), 8.3 * np.cos(a)) for a in np.arange(12) * np.pi / 6 + 0.26])  # around the rim of the shaft
    x, z, _, _ = ISLANDS[11]
    level.marker("chime", x, g(x, z) + 1.1, z, note=5)
    level.mangoes([(2.6 * np.sin(a), 50 + 2.6 * np.cos(a)) for a in np.arange(4) * np.pi / 2 + 0.8])
    # Above the way around the cone, on a ledge
    x, z, y = PATH[52]
    away = np.array([x, z]) / np.hypot(x, z)
    lx, lz = away * 16.8
    ledge = hexagons(disc(lx, lz, 1.4), lambda a, b: y + 2.0, y - 2, 0.62, rng)
    level.meshes("ledge", [(BASALT, ledge)])
    level.marker("chime", lx, y + 3.2, lz, note=2)

    # The shaft
    walls = [slab(-5.7, -5, 11, 30.25, -5.7, 5.7), slab(5, 5.7, 11, 30.25, -5.7, 5.7), slab(-5, 5, 11, 30.25, -5.7, -5),
             slab(-5, -2, 11, 30.25, 5, 5.7), slab(2, 5, 11, 30.25, 5, 5.7), slab(-2, 2, 16.6, 30.25, 5, 5.7)]
    floor = hexagons(within(-5.4, 5.4, -5.4, 6.5), lambda x, z: 12.0, 11.0, 0.8, rng)
    level.meshes("shaft", [(BASALT, join([*walls, floor]))])
    level.marker("lava", 0, 11.6, 0, x=5.0, z=5.0, pattern="0", rise=16.5, speed=1.6, head=1.6, name="tide")
    for i in range(10):
        x, z = ((1, 0), (0, -1), (-1, 0), (0, 1))[i % 4]       # right, back, left, front
        hx, hz = 1.8 + 0.2 * abs(x), 1.8 + 0.2 * abs(z)
        level.piston(x * 7.1 - hx, x * 7.1 + hx, z * 7.1 - hz, z * 7.1 + hz, 13.8 + 1.8 * i, 0.6, (-4.4 * x, 0.0, -4.4 * z),
                     "1100" if i % 2 == 0 else "0011", rng)
    level.marker("lantern", 0, 31.6, -7.4, id="shaft", name="Outrun the Mountain")
    level.marker("checkpoint", -3.4, g(-3.4, 15.2), 15.2)

    # From the top of the cone, over the hot air of the crater
    level.marker("glowflower", 6.6, g(6.6, -4), -4)
    for i in range(6):
        a = np.pi - 0.75 - i * 0.62
        x, z, y = 29 * np.sin(a), 29 * np.cos(a), (25, 26.5, 23.5, 25, 22, 19)[i]
        level.marker("ring", x, y, z, turn=a - np.pi / 2, radius=2.6, group="rings", order=i + 1)
        if i in (0, 2, 4):
            level.marker("vent", x, LAKE, z, radius=4.5, y=27.0, pattern="1110")
    x, z, y, _ = NEEDLE
    level.marker("lantern", x, g(x, z) + 1.0, z, id="rings", name="Wings over Embers", group="rings")


def organ_hall(level, rng):
    """The base is 2 high, the ledges 6.8 and 10.4: one beat's push for a calm heart, one for a racing one."""
    low = hexagons(within(56, 62.2, -9.2, 0), lambda x, z: 6.8, 1.0, 0.8, rng)
    high = hexagons(lambda x, z: (61.6 < x < 80 or 55.9 < x < 80 and z > 0) and abs(z) < 11, lambda x, z: 10.4, 1.0, 0.8, rng)
    level.meshes("ledges", [(ORGAN, low), (ORGAN, high)])

    def pipes(x, z):
        if np.hypot(x - 76.4, z - 0.6) < 2.4:                  # room for a perch
            return 14.5 + 0.8 * np.sin(x * 5 + z * 3)
        return 15 + 7 * np.cos(z * 0.42) ** 2 + 1.2 * np.sin(x * 5 + z * 3) + (x - 78) * 0.8
    level.meshes("pipes", [(ORGAN, hexagons(within(76.4, 81, -12.5, 12.5), pipes, 9.5, 0.62, rng))])
    for side in (-1, 1):
        rows = hexagons(lambda x, z: 46 < x < 76 and 10.3 < z * side < 13, lambda x, z: 12.5 + 2.2 * np.sin(x * 1.1) + 1.5 * np.sin(x * 2.9)
                        + 2 * (abs(z) - 11), 1.0, 0.62, rng)
        level.meshes("pipes", [(ORGAN, rows)])
    level.piston(52.6, 55.4, -6.2, -3.2, 2.15, 5, (0.0, 2.0, 0.0), "01", rng, stone_material=ORGAN)
    level.piston(52.6, 55.4, 3.2, 6.2, 2.15, 5, (0.0, 2.0, 0.0), "01", rng, stone_material=ORGAN)
    # A song of steps to the top of the pipes, for a chime
    for i in range(3):
        x, z = 66.6 + 3.5 * i, 8.2 - 2.4 * i
        level.piston(x - 1.35, x + 1.35, z - 1.35, z + 1.35, 10.55 + 1.7 * i, 6, (0.0, 1.6, 0.0), ("0110", "0011", "1001")[i], rng, stone_material=ORGAN)
    level.marker("chime", 77.6, 19.2, 0.6, note=3)
    level.meshes("perch", [(ORGAN, hexagons(disc(77.4, 0.6, 1.2), lambda x, z: 17.9, 9.5, 0.62, rng))])
    level.marker("lantern", 66, 11.6, -5, id="organ", name="Off the Beat")
    level.marker("checkpoint", 47, level.ground(47, 6), 6)
    for x, z in ((57.5, -7.5), (60, -7.5), (60, -5), (57.5, -5)):
        level.marker("mango", x, 7.7, z)
    level.line((45, -3), (51, -3), 4, below=8)
    for i in range(6):
        level.marker("mango", 64 + 2 * i, 11.3, 0.6)
    for x, z in ((70, 5), (70, -7), (73, -1)):
        level.marker("imp", x, 10.4, z, radius=3.5)
    for x, y, z in ((52, 9, 0), (64, 16, 4), (72, 15, -5)):
        level.marker("light", x, y, z, radius=26.0, r=22.0, g=42.0, b=62.0)


def crystal_cave(level, rng):
    """The melody: four keys, four geysers on rising towers, and the way up to the mine."""
    for i in range(4):
        z = -60 + (6, 2, -2, -6)[i]
        y = 2.2
        key = hexagons(lambda a, b: np.hypot(a, b) < 1.25, lambda a, b: y, 1.4, 0.72, rng)
        level.meshes("key", [(BASALT, key.moved(place(23, 0, z)))])
        level.marker("stop", 23, y, z, turn=-np.pi / 2, group="melody", order=i + 1)
        x, top = 14 - 5.6 * i, 2 + 2.2 * i
        tower = hexagons(disc(x, -60, 1.45), lambda a, b: top, -1.8, 0.6, rng)
        level.meshes("tower", [(BASALT, tower)])
        level.marker("geyser", x, top, -60, group="melody", order=i + 1, beat=(3, 2, 2, 4)[i])
    level.meshes("balcony", [(BASALT, hexagons(lambda x, z: -21 < x < -9.2 and -70 < z < -50.5, lambda x, z: 9.6, -1.8, 0.8, rng))])
    level.marker("lantern", -14, 10.8, -65, id="melody", name="Song of the Geysers", group="melody")
    level.marker("checkpoint", 30, level.ground(30, -53, 8), -53)
    level.marker("checkpoint", -13, 9.6, -55)
    for x, y, z, r, g, b in ((30, 9, -62, 48, 18, 80), (14, 11, -66, 8, 56, 64), (4, 13, -54, 64, 14, 62), (-9, 15, -66, 8, 56, 64)):
        level.marker("light", x, y, z, radius=24.0, r=float(r), g=float(g), b=float(b))
    for i in range(5):
        level.marker("mango", 33, level.ground(33, -66 + 2.4 * i, 8) + 0.9, -66 + 2.4 * i)
    for i in range(4):
        level.marker("mango", 14 - 5.6 * i, 5.6 + 2.2 * i, -60)
    for x, z, _ in TUNNEL[1:3]:
        level.marker("mango", x, level.ground(x, z, 15) + 0.9, z)
    crystals(level, rng)


def crystals(level, rng):
    """Clusters on the floor, the walls and the ceiling of the cave."""
    v = level.v
    found = 0
    parts = {}
    collars = []
    while found < 52:
        x, z, y = rng.uniform(-19, 37), rng.uniform(-70.5, -49.5), rng.uniform(2.5, 22)
        p = place(x, y, z)[None]
        if v.sample(p)[0] < 0.4:
            continue
        way = unit(rng.normal(size=3) + [0, 0, 0.4])
        for _ in range(60):
            p = p + way * 0.35
            if v.sample(p)[0] < 0:
                break
        else:
            continue
        n = v.gradient(p)[0]
        px, py, pz = p[0][0], p[0][2], -p[0][1]
        clear = np.hypot(px - 23, 0) > 3.5 and not (abs(pz + 60) < 4.5 and py < 14) and not (pz > -53 and 20 < px < 35)
        if not clear or py < 1.6 or py < 3 and px > 18 and abs(pz + 60) < 8.5:
            continue
        size = rng.uniform(1.2, 3.0)
        cluster = []
        for _ in range(rng.integers(3, 7)):
            aside = rng.normal(0, 0.11, 3) * size
            foot = p[0] + aside - n * (aside @ n)
            for _ in range(40):                                # each one is rooted in the rock, however the wall bends
                if v.sample(foot[None])[0] < -0.3:
                    break
                foot = foot - n * 0.1
            else:
                continue
            cluster.append(crystal(foot, unit(n + rng.normal(0, 0.42, 3)), size * rng.uniform(0.6, 1.1), rng))
        if not cluster:
            continue
        parts.setdefault(int((px + 20) // 15), []).extend(cluster)
        # A collar of broken rock, without which they seem to hover
        side = unit(np.cross(n, [0.31, 0.77, 0.55]))
        for a in np.arange(7) / 7 * 2 * np.pi + rng.uniform(0, 0.5, 7):
            out = np.cos(a) * side + np.sin(a) * np.cross(n, side)
            length = size * rng.uniform(0.48, 0.74)
            stone = crystal(p[0] + out * size * rng.uniform(0.20, 0.30) - n * length * 0.55, unit(n + out * rng.uniform(0.3, 0.9)), length, rng, 0.30)
            stone.color = np.tile([rng.uniform(0.6, 0.95), 0, 1, 1], (len(stone.pos), 1))
            collars.append(stone)
        found += 1
    for k, some in parts.items():
        level.meshes(f"crystals {k}", [(CRYSTAL, join(some))], shadow=False)
    level.meshes("collars", [(BASALT, join(collars))])


def crystal(foot, way, length, rng, thick=None):
    """A six-sided crystal with a slanted tip. The green color is 1 at the tip, which glows."""
    r = length * (thick or rng.uniform(0.12, 0.19))
    z = unit(way)
    x = unit(np.cross(z, [0.31, 0.77, 0.55]))
    y = np.cross(z, x)
    a = np.radians(60 * np.arange(6))
    ring = np.cos(a)[:, None] * x + np.sin(a)[:, None] * y
    low, high, tip = foot + ring * r * 0.85, foot + ring * r + z * length * 0.78, foot + z * length + ring[0] * r * 0.3
    pos, tri, col = [], [], []
    for i in range(6):
        k = (i + 1) % 6
        for quad, g in (([low[i], low[k], high[k], high[i]], [0, 0, 0.6, 0.6]), ([high[i], high[k], tip], [0.6, 0.6, 1])):
            b = len(pos)
            pos += quad
            col += [[0.5 + 0.5 * v, v, rng.random() * 0.3 + 0.35, 1] for v in g]
            tri += [(b, b + j, b + j + 1) for j in range(1, len(quad) - 1)]
    pos, tri = np.array(pos), np.array(tri)
    return Part(pos, tri, None, None, np.array(col, float))


def golem_hall(level, rng):
    y = level.ground(-61, 0, 10)
    level.marker("golem", -61, y, 0, group="golem", radius=5.2)
    for i, a in enumerate(np.radians([270, 70, 180])):
        x, z = -61 + 5.6 * np.sin(a), 5.6 * np.cos(a)
        rock = hexagons(lambda p, q: np.hypot(p, q) < 1.15, lambda p, q: y + 4.6 + 0.6 * np.sin(p * 9 + q * 5), y - 0.4, 0.55, rng)
        level.meshes("seal", [(BASALT, rock.moved(place(x, 0, z)))], (x, y, z), kind="seal", collide=False, group="golem", order=i + 1)
    level.marker("lantern", -74.5, level.ground(-74.5, 0, 10) + 1.1, 0, id="golem", name="Swing of the Metronome", group="golem")
    level.marker("checkpoint", -44, level.ground(-44, -6, 10), -6)
    level.mangoes([(-61 + 8.5 * np.sin(a), 8.5 * np.cos(a)) for a in np.arange(8) * np.pi / 4 + 0.4 if True], below=8)
    level.meshes("pillar", [(BASALT, hexagons(disc(-71, -7.5, 1.3), lambda a, b: y + 2.7, y - 1, 0.62, rng))])
    level.marker("chime", -71, y + 3.9, -7.5, note=4)
    level.line((-52, 0), (-46, 0), 3, below=8)
    level.line((-68, 6), (-74, 3), 3, below=8)
    # The wall of fire
    wall = [slab(-63.2, -61.2, -1, 7.4, 10.5, 37.5), slab(-57.0, -56, -1, 7.4, 13.5, 37.5), slab(-63, -56, 6.6, 7.6, 12.5, 37.5)]
    level.meshes("fire wall", [(BASALT, join(wall))])
    level.marker("curtain", -58.2, 6.6, 27, x=0.7, z=8.5, y=6.0)
    level.marker("draft", -59, 3.5, 25, x=2.4, y=4.5, z=11.0)
    x, z, _ = ALCOVE
    level.marker("lantern", x, level.ground(x, z, 8) + 1.1, z, id="fire", name="Stripes through the Fire")
    for i in range(5):
        level.marker("mango", -60.7, 4.4, 17 + 4 * i)
    level.marker("light", -61, 11, 0, radius=28.0, r=62.0, g=46.0, b=10.0)
    level.marker("light", -59.5, 5, 40, radius=14.0, r=40.0, g=16.0, b=4.0)


def mine(level, rng):
    """Rails around the crater, 6 m to a beat, with gaps where the cart has to jump."""
    n = TRACK_BEATS * 12
    s = np.arange(n + 1) / n
    p = track(s)
    way = unit(np.gradient(p, axis=0))
    side = unit(np.stack([way[:, 2], 0 * s, -way[:, 0]], 1))
    gap = np.array([SONG[min(i // 12, TRACK_BEATS - 1)] == "1" and 3 <= i % 12 <= 9 for i in range(n + 1)])
    wood, iron, glow = [], [], []

    def b(q):
        return place(*q)
    runs, run = [], []
    for i in range(n + 1):
        if gap[i]:
            if len(run) > 1:
                runs.append(run)
            run = []
        else:
            run.append(i)
    runs.append(run)
    for run in runs:
        for e in (-0.62, 0.62):
            iron.append(tube([b(p[i] + side[i] * e - [0, 0.04, 0]) for i in run], 0.055, 6))
        for i in run[::1]:
            wood.append(plank(b(p[i] - side[i] * 0.95 - [0, 0.16, 0]), b(p[i] + side[i] * 0.95 - [0, 0.16, 0]), 0.24, 0.12, rng))
        for i in run[3::9]:
            foot = min(level.v.ground(p[i][0] + side[i][0] * e, -(p[i][2] + side[i][2] * e), p[i][1] - 0.5) or -2 for e in (-0.8, 0.8))
            for e in (-0.8, 0.8):
                wood.append(plank(b(p[i] + side[i] * e - [0, 0.2, 0]), b([*(p[i] + side[i] * e * 1.5)[:1], foot - 0.5, (p[i] + side[i] * e * 1.5)[2]]), 0.2, 0.2, rng))
    for beat in range(TRACK_BEATS):
        if SONG[beat] == "1":  # a glowing sleeper where the jump belongs
            i = beat * 12
            glow.append(plank(b(p[i] - side[i] * 0.95 - [0, 0.08, 0]), b(p[i] + side[i] * 0.95 - [0, 0.08, 0]), 0.5, 0.12, rng))
    for k in range(4):
        part = slice(k * len(wood) // 4, (k + 1) * len(wood) // 4)
        level.meshes(f"trestle {k}", [(WOOD, join(wood[part]))], collide=False)
    level.meshes("rails", [(BRASS, join(iron)), (VEIN, join(glow))], collide=False)
    x, y, z = track(0.0)
    level.marker("cart", x, y, z, song=SONG, need=11, radius=TRACK_RADIUS, start=float(TRACK_START), sweep=float(TRACK_TURN), top=13.1, drop=10.4,
                 bend=2.4, group="cart")
    ex, ez, top, _ = ISLANDS[9]
    level.marker("lantern", ex - 1.5, level.ground(ex - 1.5, ez + 1) + 1.0, ez + 1, id="cart", name="Every Jump a Note", group="cart")
    level.marker("checkpoint", -34.5, level.ground(-34.5, -34.5, 16), -34.5)


def plank(a, b, width, thick, rng):
    from artlib import basis
    length = np.linalg.norm(b - a)
    part = box((width, thick, length), bevel=0, uv_scale=0.62, uv_offset=(rng.integers(4) * 0.25 + 0.02, rng.random()), grain=2)
    return part.moved((a + b) / 2, basis(b - a)).with_color(b=rng.random())


def main():
    resources = Path(sys.argv[1])
    rng = np.random.default_rng(24)
    v = sculpt()
    print(f"sculpted {v.d.shape} in {time.time() - START:.0f} s")
    level = Level(v)
    for area in (lava, outer_slope, crater, organ_hall, crystal_cave, golem_hall, mine):
        area(level, rng)
    kinds = {}
    for n in level.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    pos, tri = v.mesh()
    normal = unit(0.6 * smooth_normals(pos, tri) + 0.4 * v.gradient(pos))
    terrain = Part(pos, tri, None, normal, paint(v, pos, normal))
    for (i, j), chunk in chunks(terrain, 25.0):
        chunk.uv = None
        level.meshes(f"terrain {i} {j}", [(GROUND, chunk)])
    print(f"terrain has {len(tri)} triangles, {time.time() - START:.0f} s")
    level.g.write(resources / "Levels" / "EmberCaldera" / "EmberCaldera.gltf")
    print(f"done in {time.time() - START:.0f} s")


if __name__ == "__main__":
    main()
