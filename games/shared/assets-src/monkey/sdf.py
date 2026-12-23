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


def mesh(f, lo, hi, step, triangles):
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
    near = np.argwhere(np.abs(vol) < step * k * 3)
    vol[tuple(near.T)] = evaluate(f, lo + near * step)
    v, t, _, _ = measure.marching_cubes(vol, 0, spacing=(step,) * 3)
    v = v + lo
    if len(t) > triangles:
        v, t = fast_simplification.simplify(v.astype(np.float32), t, target_count=triangles, agg=4)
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
