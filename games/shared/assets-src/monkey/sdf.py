"""Small signed distance field toolkit: shapes are functions from (N,3) points to (N,) distances."""
import numpy as np
from skimage import measure
import fast_simplification


def V(*a):
    return np.array(a, float)


def sphere(c, r):
    return lambda p: np.linalg.norm(p - V(*c), axis=1) - r


def ellipsoid(c, r, rot=None):
    c, r = V(*c), V(*r)

    def f(p):
        q = p - c
        if rot is not None:
            q = q @ rot          # inverse rotation of row vectors
        k0 = np.linalg.norm(q / r, axis=1)
        k1 = np.linalg.norm(q / (r * r), axis=1) + 1e-9
        return k0 * (k0 - 1) / k1
    return f


def cone(a, b, ra, rb):
    """Capsule whose radius goes from ra to rb."""
    a, b = V(*a), V(*b)
    ab = b - a

    def f(p):
        t = np.clip((p - a) @ ab / (ab @ ab), 0, 1)
        return np.linalg.norm(p - a - t[:, None] * ab, axis=1) - (ra + (rb - ra) * t)
    return f


def path(points, radii):
    return union(*[cone(points[i], points[i + 1], radii[i], radii[i + 1]) for i in range(len(points) - 1)])


def torus(c, big, small, axis_scale=(1, 1, 1)):
    c = V(*c)

    def f(p):
        q = (p - c) / V(*axis_scale)
        return np.hypot(np.hypot(q[:, 0], q[:, 2]) - big, q[:, 1]) - small
    return f


def union(*fs):
    return lambda p: np.min([f(p) for f in fs], axis=0)


def smooth(k, *fs):
    """Smooth union with blend radius k."""
    def f(p):
        d = fs[0](p)
        for g in fs[1:]:
            e = g(p)
            h = np.clip(.5 + .5 * (e - d) / k, 0, 1)
            d = e + (d - e) * h - k * h * (1 - h)
        return d
    return f


def intersect(*fs):
    return lambda p: np.max([f(p) for f in fs], axis=0)


def cut(f, *gs, k=.0):
    def h(p):
        d = f(p)
        for g in gs:
            e = -g(p)
            if k:
                t = np.clip(.5 - .5 * (e - d) / k, 0, 1)
                d = e + (d - e) * t + k * t * (1 - t)
            else:
                d = np.maximum(d, e)
        return d
    return h


def inflate(f, r):
    return lambda p: f(p) - r


def below(y, n=(0, 1, 0), at=(0, 0, 0)):
    n = V(*n) / np.linalg.norm(V(*n))
    return lambda p: (p - V(*at)) @ n - y


def mirror(f):
    return lambda p: f(p * V(-1, 1, 1))


def both(f):
    """The shape and its mirror image."""
    return lambda p: np.minimum(f(p), f(p * V(-1, 1, 1)))


def rot(x=0, y=0, z=0):
    x, y, z = np.radians([x, y, z])
    cx, sx, cy, sy, cz, sz = np.cos(x), np.sin(x), np.cos(y), np.sin(y), np.cos(z), np.sin(z)
    rx = V((1, 0, 0), (0, cx, -sx), (0, sx, cx))
    ry = V((cy, 0, sy), (0, 1, 0), (-sy, 0, cy))
    rz = V((cz, -sz, 0), (sz, cz, 0), (0, 0, 1))
    return rz @ ry @ rx


def evaluate(f, p, chunk=400000):
    return np.concatenate([f(p[i:i + chunk]) for i in range(0, len(p), chunk)])


def normals(f, p, e=.0008):
    n = np.stack([evaluate(f, p + d) - evaluate(f, p - d) for d in np.eye(3) * e], 1)
    return n / (np.linalg.norm(n, axis=1, keepdims=True) + 1e-12)


def mesh(f, lo, hi, step, triangles, agg=3):
    """Extracts the zero surface in a box, simplifies it, and snaps it back to the exact surface."""
    lo, hi = V(*lo), V(*hi)
    # a coarse pass finds the cells near the surface, so the fine grid is only evaluated there
    n = np.ceil((hi - lo) / step).astype(int) + 1
    ax = [lo[i] + np.arange(n[i]) * step for i in range(3)]
    k = 6
    cx = [a[::k] for a in ax]
    grid = np.stack(np.meshgrid(*cx, indexing="ij"), -1).reshape(-1, 3)
    d = evaluate(f, grid).reshape([len(c) for c in cx])
    vol = np.repeat(np.repeat(np.repeat(d, k, 0), k, 1), k, 2)[:n[0], :n[1], :n[2]].copy()
    near = np.argwhere(np.abs(vol) < step * k * 2.2)
    vol[tuple(near.T)] = evaluate(f, lo + near * step)
    v, t, _, _ = measure.marching_cubes(vol, 0, spacing=(step,) * 3)
    v = v + lo
    if len(t) > triangles:
        v, t = fast_simplification.simplify(v.astype(np.float32), t, target_count=triangles, agg=agg)
    v = v.astype(float)
    for _ in range(3):
        g = normals(f, v)
        v -= g * np.clip(evaluate(f, v), -step, step)[:, None] * .8
    t = t[:, [0, 1, 2]]
    a, b, c = v[t[:, 0]], v[t[:, 1]], v[t[:, 2]]
    face = np.cross(b - a, c - a)
    keep = np.linalg.norm(face, axis=1) > 1e-10
    nrm = normals(f, v)
    if (np.einsum("ij,ij->i", face, nrm[t].mean(1)) < 0).mean() > .5:
        t = t[:, [0, 2, 1]]
    return v, t[keep], nrm


def occlusion(field, p, n, reach=.07):
    """Ambient occlusion from the distance field along the normal; 1 is open."""
    o = np.zeros(len(p))
    weight = 0
    for i, h in enumerate(np.linspace(reach / 6, reach, 6)):
        w = .75 ** i
        o += w * np.clip((h - evaluate(field, p + n * h)) / h, 0, 1)
        weight += w
    return 1 - o / weight


def placed(f, origin, to, scale=1.0, turn=None):
    """The shape moved so that `origin` lands on `to`, scaled about that point and turned by a matrix."""
    origin, to = V(*origin), V(*to)

    def g(p):
        q = (p - to) / scale
        if turn is not None:
            q = q @ turn
        return f(q + origin) * scale
    return g


def rounded(r, *fs):
    """Intersection whose edges are rounded with radius r."""
    def f(p):
        d = np.stack([g(p) + r for g in fs])
        return np.minimum(d.max(0), 0) + np.linalg.norm(np.maximum(d, 0), axis=0) - r
    return f


def box(c, half, r=.0, turn=None):
    c, half = V(*c), V(*half)

    def f(p):
        q = p - c
        if turn is not None:
            q = q @ turn
        q = np.abs(q) - half + r
        return np.linalg.norm(np.maximum(q, 0), axis=1) + np.minimum(q.max(1), 0) - r
    return f


def cylinder(a, b, ra, rb=None, r=.002):
    """A flat-ended cylinder or cone with rounded rims."""
    a, b = V(*a), V(*b)
    rb = ra if rb is None else rb
    axis = b - a
    length = np.linalg.norm(axis)
    axis = axis / length

    def f(p):
        h = (p - a) @ axis
        rad = np.linalg.norm(p - a - h[:, None] * axis, axis=1)
        side = (rad - (ra + (rb - ra) * np.clip(h / length, 0, 1))) * np.cos(np.arctan2(abs(rb - ra), length)) + r
        end = np.maximum(-h, h - length) + r
        return np.minimum(np.maximum(side, end), 0) + np.hypot(np.maximum(side, 0), np.maximum(end, 0)) - r
    return f


def ring(c, axis, big, small, flat=1.0):
    """A torus around any axis; flat < 1 squashes the tube along the axis."""
    c, axis = V(*c), V(*axis) / np.linalg.norm(V(*axis))

    def f(p):
        h = (p - c) @ axis
        rad = np.linalg.norm(p - c - h[:, None] * axis, axis=1)
        return np.hypot(rad - big, h / flat) * min(flat, 1) - small * min(flat, 1)
    return f


def tight_box(f, lo, hi, step=.02):
    """Shrinks a box to the part that holds the surface."""
    lo, hi = V(*lo), V(*hi)
    ax = [np.arange(lo[i], hi[i] + step, step) for i in range(3)]
    grid = np.stack(np.meshgrid(*ax, indexing="ij"), -1).reshape(-1, 3)
    hit = grid[evaluate(f, grid) < step * 1.8]
    assert len(hit), "the shape is empty"
    return np.maximum(hit.min(0) - step, lo), np.minimum(hit.max(0) + step, hi)


def grid_mesh(v, wrap_u=False, wrap_v=False):
    """Triangles and smooth normals for a grid of points [rows, columns, 3]; both windings are fixed by the caller."""
    rows, cols = v.shape[:2]
    i = np.arange(rows * cols).reshape(rows, cols)
    a = np.concatenate([i, i[:1]]) if wrap_u else i
    a = np.concatenate([a, a[:, :1]], 1) if wrap_v else a
    p, q, r, s = a[:-1, :-1].ravel(), a[1:, :-1].ravel(), a[:-1, 1:].ravel(), a[1:, 1:].ravel()
    t = np.concatenate([np.stack([p, q, r], 1), np.stack([r, q, s], 1)])
    v = v.reshape(-1, 3)
    face = np.cross(v[t[:, 1]] - v[t[:, 0]], v[t[:, 2]] - v[t[:, 0]])
    keep = np.linalg.norm(face, axis=1) > 1e-12
    n = np.zeros_like(v)
    for k in range(3):
        np.add.at(n, t[:, k], face)
    # points in the same place (poles, closed rims) share a normal
    _, inv = np.unique(np.round(v, 6), axis=0, return_inverse=True)
    inv = inv.ravel()
    m = np.zeros((inv.max() + 1, 3))
    np.add.at(m, inv, n)
    n = m[inv]
    return v, t[keep], n / (np.linalg.norm(n, axis=1, keepdims=True) + 1e-12)


def ribbon(curve, normal, width, thick, cols=12, wave=None):
    """A strip of cloth along a curve: exact geometry, so its edges are clean at any distance.

    normal points out of the cloth; width is a half width per curve point or a number; wave(u, x) displaces the
    cloth along the normal, with u along the strip and x across it, -1..1. Returns vertices, triangles, normals.
    """
    c = np.asarray(curve, float)
    n = len(c)
    u = np.linspace(0, 1, n)
    w = np.broadcast_to(width, n).astype(float)
    nor = np.broadcast_to(np.asarray(normal, float), c.shape)
    tan = np.gradient(c, axis=0)
    tan /= np.linalg.norm(tan, axis=1, keepdims=True)
    side = np.cross(tan, nor)
    side /= np.linalg.norm(side, axis=1, keepdims=True)
    nor = np.cross(side, tan)
    # cross section: a flat loop with round ends, walked once around
    flat = np.linspace(-1, 1, cols)
    cap = np.linspace(np.pi / 2, -np.pi / 2, 5)[1:-1]
    xs = np.concatenate([flat, np.ones(3), flat[::-1], -np.ones(3)])
    ex = np.concatenate([np.zeros(cols), np.cos(cap), np.zeros(cols), -np.cos(cap)])
    ez = np.concatenate([np.ones(cols), np.sin(cap), -np.ones(cols), -np.sin(cap)])
    rowsv = []
    for i in range(n):
        lift = np.zeros(len(xs)) if wave is None else wave(u[i], xs)
        rowsv.append(c[i] + np.outer(xs * w[i] + ex * thick, side[i]) + np.outer(ez * thick + lift, nor[i]))
    half = len(xs)

    def rim(k):
        """Pulls both faces together at the ends of the strip."""
        mid = c[k] + np.outer(xs * w[k], side[k]) + np.outer(np.zeros(half) if wave is None else wave(u[k], xs), nor[k])
        return mid + tan[k] * thick * (1 if k else -1)
    grid = np.stack([rim(0), *rowsv, rim(-1)])
    v, t, nn = grid_mesh(grid, wrap_v=True)
    # outward is away from the middle of the cloth
    middle = np.repeat(np.concatenate([c[:1], c, c[-1:]]), half, 0)
    if ((v - middle) * nn).sum() < 0:
        t, nn = t[:, [0, 2, 1]], -nn
    return v, t, nn


def join(*meshes):
    v, t, n, k = [], [], [], 0
    for a, b, c in meshes:
        v.append(a), t.append(b + k), n.append(c)
        k += len(a)
    return np.concatenate(v), np.concatenate(t), np.concatenate(n)
