"""Sculpted terrain: a signed distance volume turned into a mesh, so caves, overhangs and floating islands are possible."""
import numpy as np
from scipy.ndimage import map_coordinates

from artlib import Part, unit


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def waves(seed, count=7):
    """Smooth pseudo random function of x and y in about -1..1, with features about one unit wide."""
    rng = np.random.default_rng(seed)
    a, f, p = rng.uniform(0, 2 * np.pi, count), rng.uniform(0.6, 1.7, count) * 2, rng.uniform(0, 2 * np.pi, count)

    def value(x, y):
        return sum(np.sin((np.cos(a[i]) * x + np.sin(a[i]) * y) * f[i] + p[i]) for i in range(count)) / count * 1.8
    return value


def polyline_distance(x, y, points):
    """Distance to a polyline in the plane, and the interpolated third coordinate at the nearest point."""
    pts = np.asarray(points, float)
    best, val = np.full(np.shape(x), 1e9), np.zeros(np.shape(x))
    for a, b in zip(pts[:-1], pts[1:]):
        d = b[:2] - a[:2]
        t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1]) / d.dot(d), 0, 1)
        r = np.hypot(x - a[0] - t * d[0], y - a[1] - t * d[1])
        m = r < best
        best = np.where(m, r, best)
        if pts.shape[1] > 2:
            val = np.where(m, a[2] + (b[2] - a[2]) * t, val)
    return best, val


def smooth_min(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b + (a - b) * h - k * h * (1 - h)


class Volume:
    """A regular grid of distances, negative inside the ground."""

    def __init__(self, low, high, step):
        self.low, self.step = np.asarray(low, float), step
        self.shape = tuple(np.round((np.asarray(high) - low) / step).astype(int) + 1)
        self.axes = [(self.low[i] + step * np.arange(self.shape[i])).astype(np.float32) for i in range(3)]
        self.d = None
        self._top = None

    def grids(self):
        """Open grids of the three coordinates that broadcast against each other."""
        x, y, z = self.axes
        return x[:, None, None], y[None, :, None], z[None, None, :]

    def noise(self, seed, size):
        """Fractal 3D noise in about -1..1, repeating after 64 cells of the given size."""
        rng = np.random.default_rng(seed)
        f = np.fft.fftfreq(64, 1 / 64)
        r = np.sqrt(f[:, None, None] ** 2 + f[None, :, None] ** 2 + f[None, None, :] ** 2)
        amp = np.where(r > 0, np.maximum(r, 1) ** -2.2, 0) * smoothstep(5, 9, r)
        n = np.fft.ifftn(np.fft.fftn(rng.standard_normal((64,) * 3)) * amp).real
        n = np.pad((n / n.std() / 2.2).astype(np.float32), ((0, 1),) * 3, mode="wrap")
        out = n
        for axis in range(3):  # separable linear interpolation is much faster than map_coordinates here
            c = (self.axes[axis] / size * 8) % 64
            i = c.astype(int)
            t = (c - i).astype(np.float32).reshape([-1 if k == axis else 1 for k in range(3)])
            out = np.take(out, i, axis) * (1 - t) + np.take(out, i + 1, axis) * t
        return out

    def sample(self, points):
        c = ((np.asarray(points) - self.low) / self.step).T
        return map_coordinates(self.d, c, order=1, mode="nearest")

    def gradient(self, points):
        e = self.step
        g = [self.sample(points + e * np.eye(3)[i]) - self.sample(points - e * np.eye(3)[i]) for i in range(3)]
        return unit(np.stack(g, 1))

    def ground(self, x, y, below=1e9):
        """Height of the first surface under a point, or None."""
        x, y = float(x), float(y)
        z = self.axes[2]
        column = self.sample(np.column_stack([np.full(len(z), x), np.full(len(z), y), z]))
        for k in range(len(z) - 1, 0, -1):
            if z[k] < below and column[k] > 0 >= column[k - 1]:
                t = column[k] / (column[k] - column[k - 1])
                return float(z[k] - t * self.step)
        return None

    def top(self):
        """Height map of the uppermost surface, one value per column of the grid."""
        if self._top is None:
            air = self.d > 0
            solid = air[:, :, 1:] & ~air[:, :, :-1]
            k = solid.shape[2] - 1 - np.argmax(solid[:, :, ::-1], axis=2)
            i, j = np.indices(k.shape)
            above, under = self.d[i, j, k + 1], self.d[i, j, k]
            crossing = np.divide(under, under - above, out=np.zeros_like(under), where=under < above)
            self._top = np.where(solid.any(2), self.low[2] + self.step * (k + crossing), self.low[2])
        return self._top

    def mesh(self):
        """Extracts the surface with the surface nets method."""
        d = self.d
        inside = d < 0
        cells = np.zeros([n - 1 for n in d.shape], np.int8)
        for i in range(8):
            ox, oy, oz = i & 1, i >> 1 & 1, i >> 2
            cells += inside[ox:d.shape[0] - 1 + ox, oy:d.shape[1] - 1 + oy, oz:d.shape[2] - 1 + oz]
        cx, cy, cz = np.nonzero((cells > 0) & (cells < 8))
        total, count = np.zeros((len(cx), 3)), np.zeros(len(cx))
        corners = [np.array([i & 1, i >> 1 & 1, i >> 2]) for i in range(8)]
        value = [d[cx + c[0], cy + c[1], cz + c[2]].astype(float) for c in corners]
        for a in range(8):
            for axis in range(3):
                b = a | 1 << axis
                if b == a:
                    continue
                cross = (value[a] < 0) != (value[b] < 0)
                t = np.where(cross, value[a] / np.where(cross, value[a] - value[b], 1), 0)
                total += (corners[a] + t[:, None] * (corners[b] - corners[a])) * cross[:, None]
                count += cross
        pos = (np.stack([cx, cy, cz], 1) + total / count[:, None]) * self.step + self.low
        index = np.full(cells.shape, -1, np.int32)
        index[cx, cy, cz] = np.arange(len(cx))
        tris = []
        for axis in range(3):
            u, v = (axis + 1) % 3, (axis + 2) % 3
            lo, hi = [slice(None)] * 3, [slice(None)] * 3
            lo[axis], hi[axis] = slice(0, -1), slice(1, None)
            for s in (lo, hi):
                s[u], s[v] = slice(1, -1), slice(1, -1)
            a, b = inside[tuple(lo)], inside[tuple(hi)]
            e = np.stack(np.nonzero(a != b), 1)
            flip = a[tuple(e.T)]
            e[:, u] += 1
            e[:, v] += 1
            du, dv = np.eye(3, dtype=int)[u], np.eye(3, dtype=int)[v]
            q = [index[tuple((e - o).T)] for o in (du + dv, dv, 0 * du, du)]
            q0, q1, q2, q3 = q
            for t in ((q0, q1, q2), (q0, q2, q3)):
                t = np.stack(t, 1)
                tris.append(np.where(flip[:, None], t, t[:, ::-1]))
        return pos, np.concatenate(tris)

    def occlusion(self, pos, normal, rays=22, reach=16.0):
        """How open the surroundings of each point are, marched through the volume: 0 deep in a cave, 1 on open ground."""
        i = np.arange(rays) + 0.5
        z = 1 - i / rays * 0.94
        phi = i * np.pi * (3 - np.sqrt(5))
        r = np.sqrt(1 - z * z)
        local = np.stack([r * np.cos(phi), r * np.sin(phi), z], 1)
        x = unit(np.cross(normal, np.where(np.abs(normal[:, 2:]) < 0.9, [[0, 0, 1.0]], [[1.0, 0, 0]])))
        y = np.cross(normal, x)
        total = np.zeros(len(pos))
        for d, w in zip(local, z / z.sum()):
            direction = x * d[0] + y * d[1] + normal * d[2]
            open_ = np.ones(len(pos))
            s = 0.6
            while s < reach:
                dist = self.sample(pos + normal * 0.25 + direction * s)
                open_ = np.minimum(open_, np.clip(0.5 + dist / (0.22 * s), 0, 1))
                s *= 1.6
            total += w * open_
        return total


def chunks(part, size):
    """Splits a mesh into squares, so that parts out of view can be skipped."""
    center = part.pos[part.tri].mean(1)
    key = np.floor(center[:, :2] / size).astype(int)
    for k in np.unique(key, axis=0):
        tri = part.tri[(key == k).all(1)]
        used, inv = np.unique(tri, return_inverse=True)
        yield (int(k[0]), int(k[1])), Part(part.pos[used], inv.reshape(-1, 3), np.zeros((len(used), 2)), part.normal[used],
                                           part.color[used])
