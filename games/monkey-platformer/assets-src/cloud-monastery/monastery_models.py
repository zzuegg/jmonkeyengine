"""Models of the Cloud Monastery: everything that the wind moves, the plants and the buildings.

Usage: python monastery_models.py <resources directory of the platformer> [name ...]
Blender's axes; the front of every model looks along -Y, which is +Z in the game.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
import artlib  # noqa: E402
from artlib import Part, bake_ao, basis, box, grid_faces, icosphere, join, rot_axis, rot_z, smooth_normals, tube, unit, write_model  # noqa: E402
from nature_models import canopy, leaf  # noqa: E402
from volume import Volume, smooth_min  # noqa: E402

M = "Monastery/"
TILES, LACQUER, PLASTER, BRONZE, PAPER, INK = (M + n for n in ("Tiles", "Lacquer", "Plaster", "Bronze", "Paper", "Ink"))
WOOL, HORN, CLOTH, BLUSH, SHOJI, SHINE = (M + n for n in ("Wool", "Horn", "Cloth", "Blush", "Shoji", "Shine"))
STONE, WOOD, STRAW = M + "Stone", "Nature/Planks", "Nature/Thatch"
artlib.TANGENT_MATERIALS.add(TILES)


def tinted(part, seed=0, **colors):
    return part.with_color(b=0.25 + 0.5 * np.random.default_rng(seed).random(), **colors)


def ball(radii, at=(0, 0, 0), detail=3, turn=None):
    s = icosphere(detail)
    radii = np.broadcast_to(np.asarray(radii, float), 3)
    p = Part(s.pos * radii, s.tri, None, unit(s.pos / radii))
    return p.moved(at, turn)


def lathe(profile, sides=28, at=(0, 0, 0), uv=1.0):
    """A turned shape from (radius, height) pairs, from the bottom to the top."""
    profile = np.asarray(profile, float)
    a = np.linspace(0, 2 * np.pi, sides + 1)
    pos = np.stack([np.cos(a)[None] * profile[:, :1], np.sin(a)[None] * profile[:, :1], np.repeat(profile[:, 1:], sides + 1, 1)], -1)
    along = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(profile, axis=0).T))])
    st = np.stack(np.broadcast_arrays(a[None] / 2 / np.pi * uv * 4, along[:, None] * uv), -1)
    tri = grid_faces(len(profile), sides + 1)
    p = Part(pos.reshape(-1, 3), tri, st.reshape(-1, 2))
    # smooth around, with crisp edges where the profile turns sharply
    q = pos.reshape(-1, 3)
    size = np.linalg.norm(np.cross(q[tri[:, 1]] - q[tri[:, 0]], q[tri[:, 2]] - q[tri[:, 0]]), axis=1)
    p.tri = tri[size > 1e-9]
    n = smooth_normals(p.pos, p.tri).reshape(pos.shape)
    n[:, 0] = n[:, -1] = unit(n[:, 0] + n[:, -1])
    p.normal = n.reshape(-1, 3)
    return p.moved(at)


def sheet(points, thick, uv=1.0):
    """A thin double sided sheet over a grid of points (rows, columns, 3)."""
    points = np.asarray(points, float)
    r, c = points.shape[:2]
    tri = grid_faces(r, c)
    p = points.reshape(-1, 3)
    n = smooth_normals(p, tri)
    st = np.stack(np.meshgrid(np.linspace(0, 1, c), np.linspace(0, 1, r)), -1).reshape(-1, 2) * uv
    front = Part(p + n * thick / 2, tri, st, n)
    back = Part(p - n * thick / 2, tri[:, ::-1], st, -n)
    rim = []
    idx = np.arange(r * c).reshape(r, c)
    loop = np.concatenate([idx[0], idx[1:, -1], idx[-1, -2::-1], idx[-2:0:-1, 0]])
    for i, j in zip(loop, np.roll(loop, -1)):
        a, b, d, e = p[i] + n[i] * thick / 2, p[j] + n[j] * thick / 2, p[j] - n[j] * thick / 2, p[i] - n[i] * thick / 2
        side = unit(np.cross(e - a, b - a))
        rim.append(Part([a, b, d, e], [(0, 3, 2), (0, 2, 1)], None, np.tile(side, (4, 1))))
    return join([front, back, *rim])


# -------------------------------------------------------------------------------------------------------- buildings

def roof(half, ridge, rise, lift=0.5, overhang=0.0, rows=9, cols=25, sweep=1.7, thick=0.16):
    """A hipped roof with curved slopes and corners that turn up. half and ridge are half sizes (x, y) of the eaves and
    of the top. Returns tiles, the painted underside, and the ridges with their gold ends."""
    hx, hy = half[0] + overhang, half[1] + overhang
    s = np.linspace(-1, 1, cols)
    t = np.linspace(0, 1, rows)
    tiles, under, beams, gold = [], [], [], []

    def height(s_, t_):
        return rise * (0.35 * t_ + 0.65 * t_ ** sweep) + lift * np.abs(s_) ** 4 * (1 - t_) ** 2

    def at(side, s_, t_):
        ax, ay = hx + (ridge[0] - hx) * t_, hy + (ridge[1] - hy) * t_
        x, y = [(s_ * ax, -ay), (ax, s_ * ay), (-s_ * ax, ay), (-ax, -s_ * ay)][side]
        return np.stack(np.broadcast_arrays(x, y, height(s_, t_)), -1)

    for side in range(4):
        p = at(side, s[None], t[:, None])
        tri = grid_faces(rows, cols)
        q = p.reshape(-1, 3)
        across = p[:, :, 1 if side % 2 else 0] * (1 if side in (0, 1) else -1)
        along = np.concatenate([np.zeros((1, cols)), np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=2), 0)])
        uv = np.stack([across * 0.42, along * 0.42], -1).reshape(-1, 2)
        good = np.linalg.norm(np.cross(q[tri[:, 1]] - q[tri[:, 0]], q[tri[:, 2]] - q[tri[:, 0]]), axis=1) > 1e-9
        tri = tri[good]
        n = smooth_normals(q, tri)
        n[np.linalg.norm(n, axis=1) < .5] = [0, 0, 1]
        tiles.append(Part(q, tri, uv, n).with_color(a=1))
        shade = np.repeat(0.35 + 0.4 * (1 - t), cols)
        low = Part(q - [0, 0, thick], tri[:, ::-1], None, -n)
        low.color[:, 0] = shade
        under.append(low)
        edge = p[0]
        k = np.arange(cols - 1)
        face = [(0, -1, 0), (1, 0, 0), (0, 1, 0), (-1, 0, 0)][side]
        band = Part(np.vstack([edge, edge - [0, 0, thick]]), np.concatenate([np.stack([k, k + cols, k + cols + 1], 1), np.stack([k, k + cols + 1, k + 1], 1)]),
                    None, np.tile(np.array(face, float), (2 * cols, 1)))
        gold.append(band)
        # the hip between this side and the next
        hip = np.array([at(side, 1.0, v) for v in np.linspace(0, 1, 9)]) + [0, 0, 0.05]
        beams.append(tube(hip, np.linspace(0.15, 0.10, 9), 8, (1, 1)))
        tip = hip[0] + unit(hip[0] - hip[1]) * 0.05
        gold.append(tube([tip, tip + unit((hip[0] - hip[1]) * [1, 1, 0]) * 0.22 + [0, 0, 0.12], tip + unit((hip[0] - hip[1]) * [1, 1, 0]) * 0.30 + [0, 0, 0.36]],
                         [0.13, 0.09, 0.02], 8))
    if max(ridge) > 0.3:
        d = np.array([ridge[0], 0, 0] if ridge[0] > ridge[1] else [0, ridge[1], 0], float)
        top = np.array([0, 0, rise + 0.12])
        u = np.linspace(-1.02, 1.02, 11)[:, None]
        beams.append(tube(top + d * u + np.array([0, 0, 0.28]) * np.abs(u) ** 4, 0.2, 8, (1, 1)))
        for e in (-1, 1):
            foot = top + d * 1.02 * e + [0, 0, 0.3]
            gold.append(tube([foot, foot + unit(d) * e * 0.15 + [0, 0, 0.35], foot - unit(d) * e * 0.12 + [0, 0, 0.75]], [0.2, 0.15, 0.03], 8))
    return join(tiles), join(under), join(beams).with_color(r=0.8), join(gold).with_color(g=1.0)


def moved(parts, offset):
    return [(m, p.moved(offset)) for m, p in parts]


def roof_parts(z, *args, **kw):
    tiles, under, beams, gold = roof(*args, **kw)
    return moved([(TILES, tiles), (LACQUER, under), (LACQUER, beams), (LACQUER, gold)], (0, 0, z))


def merge(parts):
    """One part per material."""
    by = {}
    for m, p in parts:
        by.setdefault(m, []).append(p)
    return [(m, join(ps)) for m, ps in by.items()]


def pagoda(storeys=5, size=4.2, storey=4.6):
    parts = [(STONE, tinted(box((size * 2 + 3, size * 2 + 3, 1.4), (0, 0, 0.1), 0.12))),
             (STONE, tinted(box((size * 2 + 1.8, size * 2 + 1.8, 0.7), (0, 0, 1.0), 0.1), 3))]
    z = 1.35
    for i in range(storeys):
        s, h = size * (1 - 0.13 * i), storey * (1 - 0.06 * i)
        w = s * 0.78
        parts.append((PLASTER, box((2 * w, 2 * w, h), (0, 0, z + h / 2), 0.02)))
        for k in range(4):
            r = rot_z(k * np.pi / 2)
            for x in (-w, -w * 0.36, w * 0.36):
                parts.append((LACQUER, tube([[x, -w, z], [x, -w, z + h]], 0.17 - 0.012 * i, 10, cap=False).moved((0, 0, 0), r)))
            window = box((w * 0.6, 0.06, h * 0.42), (0, -w - 0.02, z + h * 0.5), 0)
            parts.append((SHOJI, window.moved((0, 0, 0), r)))
            for x in np.linspace(-w * 0.3, w * 0.3, 5):
                parts.append((LACQUER, box((0.09, 0.1, h * 0.46), (x, -w - 0.05, z + h * 0.5), 0).moved((0, 0, 0), r)))
            for e in (0.27, 0.5, 0.73):
                parts.append((LACQUER, box((w * 0.68, 0.12, 0.1), (0, -w - 0.05, z + h * e), 0).moved((0, 0, 0), r)))
            parts.append((LACQUER, box((2 * w + 0.5, 0.26, 0.3), (0, -w, z + h - 0.35), 0.03).moved((0, 0, 0), r)))
            if i:                                                      # a rail around the storey
                parts.append((LACQUER, tube([[-s * 0.95, -s * 0.95, z + 0.75], [s * 0.95, -s * 0.95, z + 0.75]], 0.06, 6).moved((0, 0, 0), r)))
                for x in np.linspace(-s * 0.95, s * 0.95, 6)[:-1]:
                    parts.append((LACQUER, box((0.09, 0.09, 0.8), (x, -s * 0.95, z + 0.4), 0).moved((0, 0, 0), r)))
        if i:
            parts.append((WOOD, box((2 * s, 2 * s, 0.16), (0, 0, z), 0, uv_scale=0.6)))
        last = i == storeys - 1
        up = 2.6 if last else 1.5
        nxt = 0.0 if last else size * (1 - 0.13 * (i + 1)) * 0.78 + 0.05
        parts += roof_parts(z + h - 0.25, (s, s), (nxt, nxt), up, 0.55, 1.15, 7, 17)
        z += h + (0.55 if not last else 0)
    top = z + 2.2
    parts.append((BRONZE, lathe([(0.5, -0.2), (0.42, 0.2), (0.16, 0.35)] + [(r, 0.4 + 0.36 * k + d) for k in range(6) for r, d in ((0.10, 0), (0.46 - 0.05 * k, 0.12), (0.10, 0.24))]
                                 + [(0.08, 2.7), (0.26, 2.95), (0.2, 3.2), (0.0, 3.6)], 16, (0, 0, top))))
    parts = merge(parts)
    bake_ao([p for m, p in parts if m in (PLASTER, STONE, WOOD)], 2.5, 20, extra=[p for m, p in parts if m not in (PLASTER, STONE, WOOD)])
    return [("Pagoda", True, parts)]


def stone_lantern():
    s = [lathe([(0.42, -0.3), (0.42, 0.14), (0.30, 0.22), (0.17, 0.30), (0.15, 0.95), (0.22, 1.05), (0.40, 1.14), (0.40, 1.24), (0, 1.24)], 6)]
    s += [box((0.10, 0.10, 0.42), (np.cos(a) * 0.27, np.sin(a) * 0.27, 1.44), 0.02) for a in np.arange(4) * np.pi / 2 + np.pi / 4]
    s.append(lathe([(0.0, 1.62), (0.62, 1.62), (0.60, 1.70), (0.34, 1.86), (0.12, 2.0), (0.10, 2.06), (0.15, 2.14), (0.0, 2.3)], 6))
    stone = join(s)
    bake_ao([stone], 0.8, 24, ground=0)
    return [("Lantern", True, [(STONE, stone), (SHOJI, ball(0.19, (0, 0, 1.44), 2))])]


def wind_gate():
    """Two posts with a swung beam and a big pinwheel's ring: the entrance to every bridge."""
    parts = []
    for x in (-2.0, 2.0):
        parts += [(LACQUER, tube([[x * 1.06, 0, -0.5], [x, 0, 4.1]], [0.24, 0.19], 14)), (STONE, lathe([(0.42, -0.4), (0.42, 0.3), (0.30, 0.45), (0, 0.45)], 14, (x * 1.05, 0, 0)))]
        parts.append((LACQUER, lathe([(0.245, 0.46), (0.245, 0.66)], 14, (x * 1.045, 0, 0)).with_color(g=1.0)))
    u = np.linspace(-1, 1, 15)
    parts.append((LACQUER, tube(np.stack([u * 3.0, 0 * u, 4.2 + 0.42 * np.abs(u) ** 3], 1), 0.2, 10)))
    parts.append((LACQUER, tube(np.stack([u * 2.4, 0 * u, 3.35 + 0 * u], 1), 0.13, 10)))
    roof_line = np.stack([u * 3.25, 0 * u, 4.46 + 0.50 * np.abs(u) ** 3], 1)
    parts.append((TILES, sheet(np.stack([roof_line + [0, y, z] for y, z in ((-0.42, -0.16), (0, 0.05), (0.42, -0.16))]), 0.08, (3.0, 0.4))))
    parts.append((BRONZE, lathe([(0.0, -0.3), (0.27, -0.28), (0.24, 0.0), (0.12, 0.14), (0, 0.16)], 16, (0, 0, 2.95))))
    return [("Gate", True, merge(parts))]


def flag_pole():
    """A tall banner that shows how the real wind blows."""
    pole = tube([[0, 0, -0.4], [0, 0, 6.4]], [0.09, 0.06], 8)
    cap = ball((0.13, 0.13, 0.16), (0, 0, 6.5), 2)
    r, c = 19, 5
    t, s = np.linspace(0, 1, r), np.linspace(0, 1, c)
    pos = np.stack(np.broadcast_arrays(0.08 + 0.95 * s[None], 0.05 * np.sin(6 * t)[:, None] * s[None], 6.1 - 4.4 * t[:, None] - 0.12 * s[None]), -1).reshape(-1, 3)
    uv = np.stack(np.broadcast_arrays(0.5 + 0 * s[None], (np.floor(t * 5.999)[:, None] % 2 == 0) * 1.0), -1).reshape(-1, 2)
    cloth = Part(pos, grid_faces(r, c), uv)
    cloth.color = np.stack(np.broadcast_arrays(0.55 * s[None] * (0.4 + 0.6 * t[:, None]), 0.6 * s[None], 0.5, 1.0), -1).reshape(-1, 4).astype(float)
    return [("Pole", True, [(LACQUER, pole), (BRONZE, cap)]), ("Banner", False, [(M + "Flag", cloth)])]


# ----------------------------------------------------------------------------------------------------------- plants

def needles(rng, c, r, count):
    """A cushion of needle tufts, flat below, as gardeners cut it."""
    out = []
    blade = leaf(1, 0.10, 0.1, 0.0, 1, lambda s: np.array([1.0, 0.15]), 2)
    for _ in range(count):
        a, k = rng.uniform(0, 2 * np.pi), np.sqrt(rng.random())
        d = np.array([np.cos(a) * k, np.sin(a) * k, np.sqrt(max(0.0, 1 - k * k)) * rng.uniform(0.75, 1.05)])
        at = c + d * r
        way = unit(d * [1.0, 1.0, 1.3] + rng.normal(0, 0.25, 3) + [0, 0, 0.55])
        for j in range(5):
            w = unit(way + rng.normal(0, 0.55, 3))
            b = basis(w)
            m = np.stack([b[:, 0], b[:, 2], np.cross(b[:, 0], b[:, 2])], 1)
            q = blade.moved(at, m, rng.uniform(0.28, 0.42))
            q.normal = np.tile(unit(d / np.asarray(r) + [0, 0, 0.6]), (len(q.pos), 1))
            q.with_color(r=0.3, g=0.5, b=rng.random(), a=np.clip(0.45 + 0.6 * d[2], 0.3, 1))
            out.append(q)
    return out


def pine(seed, height, lean, pads):
    """A pine that grew in the wind, with its green in flat cushions."""
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, 16)
    side = lean * (t ** 1.4) + 0.35 * np.sin(t * 6.5 + seed) * t
    path = np.stack([side, 0.25 * np.sin(t * 5 + 2 * seed) * t * height * 0.2, t * height - 0.6 * (1 - t)], 1)
    radius = 0.30 * (1 - 0.8 * t) + 0.22 * np.exp(-t * 9)
    wood = [tube(path, radius * height / 6, 12, (2, 0.5), cap=False, wobble=lambda a, v: 1 + 0.08 * np.cos(3 * a + v))]
    green = []
    for i in range(pads):
        k = (i + 1) / pads
        j = int(5 + 10 * k)
        a = i * 2.4 + rng.uniform(-0.3, 0.3)
        reach = 0 if i == pads - 1 else (1.9 - 1.0 * k) * height / 6
        c = path[j] + [np.cos(a) * reach, np.sin(a) * reach, 0.25 + 0.2 * k]
        r = np.array([1.25, 1.25, 0.48]) * (1.15 - 0.45 * k) * height / 6
        if reach:
            u = np.linspace(0, 1, 6)[:, None]
            wood.append(tube(path[j] + (c - path[j]) * u - np.array([0, 0, 0.3]) * np.sin(u * np.pi), np.linspace(0.09, 0.035, 6) * height / 6, 7, (1, 0.5), cap=False))
        core = ball(r * [0.86, 0.86, 0.72], c + [0, 0, 0.02], 2)
        core.pos[:, 2] = np.maximum(core.pos[:, 2], c[2] - 0.05)
        core.normal = smooth_normals(core.pos, core.tri)
        core.uv = np.tile([0.5, 0.35], (len(core.pos), 1))
        core.with_color(r=0.3, g=0.0, b=0.4, a=0.62)
        green += [core, *needles(rng, c, r, int(190 * r[0] * r[0]) + 16)]
    trunk = join(wood)
    bake_ao([trunk], 1.5, 20, ground=0)
    return [("Trunk", True, [("Nature/Bark", trunk)]), ("Crown", False, [(M + "PineLeaf", join(green))])]


def blossom_tree(seed, height, material, leaf_length=0.24, per_area=30):
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, 12)
    fork = height * 0.5
    path = np.stack([0.5 * np.sin(t * 2.6 + seed) * t, 0.4 * np.sin(t * 3.4) * t, t * fork - 0.5 * (1 - t)], 1)
    wood = [tube(path, 0.24 * (1 - 0.45 * t) + 0.2 * np.exp(-t * 8), 12, (2, 0.5), cap=False)]
    blobs = []
    for i in range(7):
        a = i * 2.4 + rng.uniform(-0.3, 0.3)
        reach = 0 if i == 0 else height * rng.uniform(0.24, 0.36)
        r = height * rng.uniform(0.17, 0.23)
        c = path[-1] + [np.cos(a) * reach, np.sin(a) * reach, height * (0.36 if i == 0 else rng.uniform(0.08, 0.28))]
        blobs.append((c, (r * 1.15, r * 1.15, r * 0.7)))
        u = np.linspace(0, 1, 7)[:, None]
        mid = (path[-1] + c) / 2 + [0, 0, -0.1 * height * (i > 0)]
        wood.append(tube((1 - u) ** 2 * path[-1 - i % 3] + 2 * u * (1 - u) * mid + u ** 2 * c, np.linspace(0.12, 0.03, 7), 8, (1, 0.5), cap=False))
    trunk = join(wood)
    bake_ao([trunk], 1.5, 20, ground=0)
    return [("Trunk", True, [("Nature/Bark", trunk)]), ("Crown", False, [(material, canopy(rng, blobs, leaf_length, per_area, 0.3))])]


def bamboo_cane(rng, foot, height, radius, lean=0.05):
    """One cane with its rings, and its leaves."""
    a = rng.uniform(0, 2 * np.pi)
    t = np.linspace(0, 1, 10)
    path = np.stack([np.cos(a) * lean * height * t ** 2.2, np.sin(a) * lean * height * t ** 2.2, t * height], 1) + foot
    cane = tube(path, radius * (1 - 0.45 * t), 7, cap=False).with_color(b=rng.random(), g=0.25 * rng.random())
    ring = []
    for z in np.arange(0.25 + 0.4 * rng.random(), height * 0.9, 0.55):
        k = z / height
        p = np.array([np.interp(k, t, path[:, i]) for i in range(3)])
        ring.append(tube([p, p + [0, 0, 0.05]], radius * (1 - 0.45 * k) * 1.18, 7, cap=False).with_color(g=1.0, b=0.5))
    leaves = []
    blade = leaf(1, 0.16, 0.5, 0.2, 2, lambda s: np.array([0.3, 1.0, 0.0]))
    for _ in range(int(9 * height / 5)):
        k = rng.uniform(0.55, 1.0)
        p = np.array([np.interp(k, t, path[:, i]) for i in range(3)])
        b = rng.uniform(0, 2 * np.pi)
        out = np.array([np.cos(b), np.sin(b), 0.25])
        at = p + out * rng.uniform(0.15, 0.7)
        for j in range(3):
            y = unit(out + rng.normal(0, 0.5, 3) - [0, 0, 0.45])
            x = unit(np.cross(y, [0, 0, 1]))
            q = blade.moved(at, np.stack([x, y, np.cross(x, y)], 1), rng.uniform(0.35, 0.6))
            q.normal = np.where(q.normal[:, 2:] < 0, -q.normal, q.normal)
            q.with_color(r=0.4 + 0.5 * k, g=blade.uv[:, 1], b=rng.random(), a=0.55 + 0.45 * k)
            leaves.append(q)
    return [cane, *ring], leaves


def bamboo(seed, count, height):
    rng = np.random.default_rng(seed)
    canes, leaves = [], []
    for _ in range(count):
        a, r = rng.uniform(0, 2 * np.pi), 0.9 * np.sqrt(rng.random())
        c, green = bamboo_cane(rng, np.array([np.cos(a) * r, np.sin(a) * r, -0.3]), height * rng.uniform(0.75, 1.1), rng.uniform(0.05, 0.085), 0.10)
        canes += c
        leaves += green
    return [("Canes", True, [(M + "Bamboo", join(canes))]), ("Leaves", False, [(M + "BambooLeaf", join(leaves))])]


# ----------------------------------------------------------------------------------------------------------- clouds

def puff(blobs, seed, step=0.085, bumps=0.10, k=0.28):
    """A cloud from balls (x, y, z, radius) that melt into each other."""
    b = np.asarray(blobs, float)
    lo, hi = (b[:, :3] - b[:, 3:]).min(0) - 0.4, (b[:, :3] + b[:, 3:]).max(0) + 0.4
    v = Volume(lo, hi, step)
    x, y, z = v.grids()
    d = None
    for cx, cy, cz, r in b:
        s = np.sqrt((x - cx) ** 2 + (y - cy) ** 2 + (z - cz) ** 2) - r
        d = s if d is None else smooth_min(d, s, k)
    d = d - bumps * v.noise(seed, 1.5)
    v.d = d.astype(np.float32)
    pos, tri = v.mesh()
    p = Part(pos, tri, None, unit(0.5 * smooth_normals(pos, tri) + 0.5 * v.gradient(pos)))
    p.color[:, 0] = v.occlusion(pos, p.normal, 14, 1.4)
    return p


def cloudlet():
    return [("Cloud", False, [(M + "Cloud", puff([(0, 0, 0, .95), (.95, .1, -.12, .62), (-.95, -.1, -.16, .66), (.35, -.25, .45, .62), (-.45, .2, .38, .55), (1.5, 0, -.3, .36), (-1.5, .1, -.32, .36)], 31))])]


def face(z=0.12, size=1.0, brow=False):
    parts = []
    for e in (-1, 1):
        parts.append((INK, ball((.095 * size, .06, .15 * size), (.27 * e, -.93, z), 2)))
        parts.append((PAPER, ball(.032 * size, (.27 * e + .03, -.985, z + .065 * size), 1)))
        if not brow:
            parts.append((BLUSH, ball((.12, .03, .07), (.50 * e, -.84, z - .17), 2, rot_z(.45 * e))))
    u = np.linspace(-1, 1, 9)
    parts.append((INK, tube(np.stack([.10 * u, -.965 + .02 * u * u, z - .17 + .05 * u * u], 1), .017, 6)))
    return parts


def cloud_child():
    body = puff([(0, 0, 0, .92), (.72, .12, -.22, .5), (-.72, .12, -.22, .5), (0, .35, .42, .55), (.34, -.05, .55, .34), (-.30, .05, .58, .36), (0.08, -.05, .92, .20)], 7, bumps=.05)
    return [("Child", False, [(M + "CloudPink", body), *merge(face())])]


def storm():
    body = puff([(0, 0, 0, 1.25), (1.25, .15, -.1, .9), (-1.25, .15, -.15, .95), (.55, .1, .75, .8), (-.6, .2, .7, .85), (2.0, .2, -.35, .5), (-2.0, .2, -.4, .5), (0, .7, .1, .9)], 17, 0.11, .13, .35)
    parts = [(M + "StormCloud", body)]
    lid = rot_axis((0, 1, 0), 0)
    for e in (-1, 1):
        parts.append((SHINE, ball((.20, .08, .15), (.46 * e, -1.20, .16), 2, lid)))
        parts.append((INK, ball((.06, .05, .10), (.42 * e, -1.27, .15), 2)))
        parts.append((M + "StormCloud", ball((.40, .22, .14), (.50 * e, -1.20, .36), 2, rot_axis((0, 1, 0), -.42 * e))))
    u = np.linspace(-1, 1, 11)
    parts.append((INK, tube(np.stack([.34 * u, -1.24 + .06 * u * u, -.32 - .10 * u * u + .035 * np.cos(u * 14)], 1), .035, 6)))
    # a bolt stays inside until it strikes
    return [("Storm", False, merge(parts))]


# ------------------------------------------------------------------------------------------------- what the wind moves

def bell():
    """Hangs from its own small kite of a yoke; the origin is where it swings."""
    skirt = lathe([(.74, -1.72), (.79, -1.70), (.77, -1.58), (.66, -1.38), (.62, -1.02), (.58, -.66), (.44, -.42), (.20, -.32), (0, -.30)], 32)
    inside = lathe([(0, -.42), (.40, -.52), (.52, -.72), (.56, -1.05), (.60, -1.38), (.70, -1.62), (.74, -1.72)], 32).with_color(r=.45, g=.4)
    bands = join([lathe([(r - .02, z - .05), (r + .035, z), (r - .02, z + .05)], 32) for r, z in ((.655, -1.33), (.60, -.78))]).with_color(g=1.0)
    knobs = join([ball(.055, (np.cos(a) * .625, np.sin(a) * .625, -1.05 + s), 1) for a in np.arange(12) * np.pi / 6 for s in (-.12, .10)])
    loop = tube([[np.cos(a) * .15, 0, -.18 + np.sin(a) * .15] for a in np.linspace(0, 2 * np.pi, 15)], .045, 8, cap=False)
    beam = tube(np.stack([np.linspace(-.8, .8, 9), 0 * np.arange(9.), .1 + .18 * np.linspace(-1, 1, 9) ** 2], 1), .085, 10)
    clapper = join([tube([[0, 0, -.5], [0, 0, -1.72]], .03, 6), ball(.13, (0, 0, -1.68), 2)])
    r, c = 9, 3
    t, s = np.meshgrid(np.linspace(0, 1, r), np.linspace(-1, 1, c), indexing="ij")
    strip = sheet(np.stack([s * .22, .05 * np.sin(t * 6), -1.86 - .95 * t], -1), .02).with_color(g=0)
    seal = ball((.13, .035, .13), (0, -.03, -2.32), 2).with_color(g=1.0)
    return [("Bell", False, [(BRONZE, join([skirt, inside, bands, knobs, loop, clapper])), (LACQUER, beam), (PAPER, join([strip, seal]))])]


def boat():
    """A folded paper boat. What he stands on is level, 0.15 above the origin, and as wide as in the test level."""
    def quad(*p):
        p = np.array(p, float)
        return Part(np.array([p[0], p[1], p[2], p[0], p[2], p[3]]), [(0, 1, 2), (3, 4, 5)])
    parts, red = [], []
    for e in (-1, 1):
        side = np.array([[[1.18 * e * w, y, z] for y, w in zip(np.linspace(-3.0, 3.0, 13), np.interp(np.abs(np.linspace(-3, 3, 13)), [0, 2.0, 3.0], [1, .93, .02]))] for z in (-.42, .0, .66)])
        side[0, :, 0] *= .55
        side[0, :, 1] *= .72
        side[2, :, 2] += .62 * (np.abs(np.linspace(-1, 1, 13)) ** 3)
        side = side if e > 0 else side[:, ::-1]
        parts.append(sheet(side, .05))
        rim = side[2]
        red.append(tube(rim, .045, 6))
    deck = box((2.2, 4.4, .2), (0, 0, .05), 0)
    parts.append(deck)
    parts.append(quad([-.62, -2.1, -.42], [.62, -2.1, -.42], [.62, 2.1, -.42], [-.62, 2.1, -.42]).with_color(r=.5))
    folds = [tube([[-1.05, y, .165], [1.05, y, .165]], .012, 4) for y in (-1.1, 0, 1.1)]
    mast = tube([[0, 2.25, .1], [0, 2.3, 1.5], [0, 2.05, 1.72], [0, 1.8, 1.68]], .04, 8)
    lamp = lathe([(0, -.28), (.12, -.27), (.2, -.12), (.21, .0), (.2, .12), (.12, .27), (0, .28)], 14, (0, 1.8, 1.36))
    bake_ao(parts, 1.0, 20)
    return [("Boat", False, [(PAPER, join([*parts, *folds])), (LACQUER, join([*red, mast])), (SHOJI, lamp)])]


def kite():
    """A paper swallow with painted eyes, and the masked rider that lies on it. It flies along -Y."""
    half = [np.array([[(x * w), y0 + (y1 - y0) * v, .10 * x * x + .04 * np.sin(v * 3)] for x in np.linspace(0, 1, 7)]) for v, w, y0, y1 in ((0, .16, -1.0, 1), (.25, 1.05, -.85, 1), (.5, 1.75, -.55, .75), (.75, 1.1, -.25, .7), (1, .22, -.1, .95))]
    for row, yy in zip(half, (-1.0, -.55, -.05, .30, .95)):
        x = row[:, 0]
        row[:, 1] = yy + .30 * (x / 1.75) ** 2
    wing = np.array(half)
    parts, red = [], []
    for e in (-1, 1):
        w = wing * [e, 1, 1]
        w = w if e < 0 else w[:, ::-1]
        cream = sheet(w, .03)
        tip = np.abs(cream.pos[:, 0]) > .95
        cream.color[:, 1] = tip * 1.0
        parts.append(cream)
        parts.append(ball((.20, .13, .02), (.42 * e, -.52, .055), 2).with_color(g=1.0))
        red.append(ball((.09, .07, .03), (.42 * e, -.55, .07), 2))
        tail = np.array([[[e * (.25 + .30 * v) + s * .10 * (1 - .4 * v), .8 + 1.9 * v, .06 * np.sin(v * 9)] for s in (-1, 0, 1)] for v in np.linspace(0, 1, 11)])
        parts.append(sheet(tail[::-1], .015).with_color(g=1.0))
    rib = join([tube(np.stack([np.linspace(-1.6, 1.6, 13), -.08 + .30 * np.linspace(-.91, .91, 13) ** 2, .07 + .10 * np.linspace(-1, 1, 13) ** 2], 1), .022, 6), tube([[0, -1.05, .03], [0, 1.0, .03]], .025, 6)])
    robe = join([ball((.21, .34, .19), (0, .16, .25), 3), *[tube([[.15 * e, .02, .26], [.34 * e, -.24, .17]], [.085, .055], 8) for e in (-1, 1)], *[tube([[.10 * e, .40, .2], [.16 * e, .74, .13]], [.09, .05], 8) for e in (-1, 1)]])
    sash = lathe([(.20, -.04), (.225, 0), (.20, .04)], 16).moved((0, .22, .25), rot_axis((1, 0, 0), np.pi / 2)).with_color(g=1.0)
    head = ball((.19, .19, .18), (0, -.24, .42), 3).with_color(g=1.0)
    mask = ball((.155, .07, .12), (0, -.385, .42), 2)
    eyes = [ball((.026, .02, .038), (.062 * e, -.452, .435), 1) for e in (-1, 1)]
    hat = lathe([(.36, .0), (.34, .02), (.16, .14), (.0, .24), ], 18, uv=1.2)
    hat = join([hat, Part(hat.pos - [0, 0, .015], hat.tri[:, ::-1], hat.uv, -hat.normal, hat.color)]).moved((0, -.22, .53), rot_axis((1, 0, 0), .22))
    return [("Kite", False, merge([(PAPER, join([*parts, mask])), (LACQUER, join([rib])), (INK, join([*red, *eyes])), (CLOTH, join([robe, sash])), (WOOL, head), (STRAW, hat)]))]


def goat():
    """A goat with a fleece like a thundercloud. Legs and head are nodes of their own."""
    fleece = puff([(0, .30, .86, .40), (0, -.05, .90, .42), (0, -.38, .92, .34), (.20, .15, .72, .30), (-.20, .15, .72, .30), (.16, -.30, .74, .27), (-.16, -.30, .74, .27), (0, .62, .95, .18), (0, .05, 1.14, .26)], 5, .055, .05, .14)
    neck = puff([(0, 0, 0, .25), (0, -.18, .18, .20), (0, -.10, -.16, .20)], 6, .055, .03, .12)
    skull = ball((.135, .21, .145), (0, -.36, .23), 3, rot_axis((1, 0, 0), .45)).with_color(g=1.0)
    nose = ball((.095, .10, .085), (0, -.50, .135), 2).with_color(g=1.0)
    tuft = puff([(0, -.27, .39, .11), (.07, -.24, .37, .08), (-.07, -.24, .37, .08)], 8, .035, .02, .05)
    beard = tube([[0, -.47, .08], [0, -.45, -.03], [0, -.40, -.13]], [.05, .04, .005], 7)
    horns, ears, eyes = [], [], []
    for e in (-1, 1):
        u = np.linspace(0, 1, 22)
        a = .5 + 5.0 * u
        curl = .25 * (1 - .45 * u)
        horns.append(tube(np.stack([e * (.09 + .24 * u ** 1.2), -.26 + .10 + np.sin(a) * curl * .9 - .10, .36 + .10 - np.cos(a) * curl + .10], 1), .075 * (1.03 - .9 * u), 9,
                          wobble=lambda q, v: 1 + .10 * np.sin(v * 48) + 0 * q).with_color(g=0.15))
        ears.append(ball((.13, .045, .055), (.22 * e, -.25, .23), 2, rot_axis((0, 1, 0), .35 * e)).with_color(g=1.0))
        eyes.append(ball((.028, .03, .036), (.105 * e, -.445, .28), 1))
    bell_ = lathe([(.07, -.09), (.075, -.07), (.055, .0), (.02, .05), (0, .05)], 12, (0, -.27, -.13))
    head_at = np.array([0, -.62, 1.08])
    legs = []
    for i, (x, y) in enumerate(((.19, -.38), (-.19, -.38), (.19, .38), (-.19, .38))):
        leg = tube([[0, 0, .12], [0, -.015, -.22], [0, .01, -.50]], [.095, .062, .05], 9).with_color(g=1.0)
        hoof = lathe([(.0, -.665), (.075, -.665), (.06, -.55), (.0, -.50)], 9)
        legs.append((f"Leg{i}", (x, y, .66), [(WOOL, leg), (HORN, hoof.with_color(g=1.0))]))
    return ["Goat", (0, 0, 0), [(WOOL, fleece)]], ["Head", head_at, merge([(WOOL, join([neck, tuft, skull, nose, beard, *ears])), (HORN, join(horns)), (SHINE, join(eyes)), (BRONZE, bell_)])], *legs


def pinwheel():
    parts = []
    for i in range(4):
        r = rot_axis((0, 1, 0), i * np.pi / 2)
        p = np.array([[0, 0, 0], [.52, -.02, 0], [.52, -.03, .34], [.30, -.14, .30], [.04, -.09, .03]])
        front = Part(p, [(0, 1, 2), (0, 2, 3), (0, 3, 4)])
        for q in (front, Part(p + [0, .004, 0], front.tri[:, ::-1])):
            parts.append((PAPER, q.moved((0, 0, 0), r).with_color(g=float(i % 2))))
    parts.append((BRONZE, ball(.06, (0, -.10, 0), 2)))
    return [("Pinwheel", False, merge(parts))]


def write_jointed(path, nodes):
    g = artlib.Gltf()
    root = None
    for name, at, parts in nodes:
        i = g.node(name, g.mesh(name, parts), pos=None if root is None else at, parent=root)
        root = i if root is None else root
    g.write(path)


MODELS = {
    "Pagoda": pagoda, "StoneLantern": stone_lantern, "WindGate": wind_gate, "Banner": flag_pole,
    "PineTall": lambda: pine(3, 6.4, 1.3, 8), "PineLow": lambda: pine(5, 3.6, 1.6, 5),
    "BlossomTree": lambda: blossom_tree(11, 6.0, M + "Blossom"), "MapleTree": lambda: blossom_tree(12, 5.2, M + "Maple", 0.28, 24),
    "BambooTall": lambda: bamboo(21, 13, 8.0), "BambooYoung": lambda: bamboo(22, 7, 4.2)}
MOVING = {"Cloudlet": cloudlet, "CloudChild": cloud_child, "Storm": storm, "Bell": bell, "Boat": boat, "Kite": kite, "Pinwheel": pinwheel}


def main():
    out = Path(sys.argv[1]) / "Models" / "Monastery"
    for name in sys.argv[2:] or [*MODELS, *MOVING, "Goat"]:
        if name == "Goat":
            write_jointed(out / "Goat.gltf", goat())
        else:
            write_model(out / name, (MODELS.get(name) or MOVING[name])(), far=name in MODELS and name not in ("StoneLantern", "WindGate", "Banner"))


if __name__ == "__main__":
    main()
