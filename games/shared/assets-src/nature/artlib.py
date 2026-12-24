"""Mesh building and glTF writing shared by the art scripts of the sample games.

Meshes are plain numpy arrays in Blender coordinates (X right, Y forward, Z up,
metres) and are written as glTF (Y up). Blender's bpy module is used where its
modelling tools help; it can be installed with "pip install bpy".

Vertex colors carry shading data, not paint:
  solid models   R ambient occlusion, G moss or grass on top, B random tint, A unused
  foliage        R bend with the wind, G flutter, B random phase and tint, A ambient occlusion
"""
import json
from dataclasses import dataclass, field
from pathlib import Path

import bpy  # must come first, it provides the other Blender modules
import bmesh
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
from scipy.spatial import cKDTree


@dataclass
class Part:
    """Triangles with one material."""
    pos: np.ndarray
    tri: np.ndarray
    uv: np.ndarray = None
    normal: np.ndarray = None
    color: np.ndarray = None

    def __post_init__(self):
        self.pos = np.asarray(self.pos, float).reshape(-1, 3)
        self.tri = np.asarray(self.tri, int).reshape(-1, 3)
        n = len(self.pos)
        if self.uv is None:
            self.uv = np.zeros((n, 2))
        if self.color is None:
            self.color = np.tile([1.0, 0.0, 0.5, 1.0], (n, 1))
        if self.normal is None:
            self.normal = smooth_normals(self.pos, self.tri)

    def moved(self, offset=(0, 0, 0), rot=None, scale=1.0):
        rot = np.eye(3) if rot is None else rot
        return Part((self.pos * scale) @ rot.T + offset, self.tri, self.uv.copy(), self.normal @ rot.T,
                    self.color.copy())

    def with_color(self, r=None, g=None, b=None, a=None):
        for i, v in enumerate((r, g, b, a)):
            if v is not None:
                self.color[:, i] = v
        return self


def join(parts):
    base = np.cumsum([0] + [len(p.pos) for p in parts])
    return Part(np.concatenate([p.pos for p in parts]),
                np.concatenate([p.tri + b for p, b in zip(parts, base)]),
                np.concatenate([p.uv for p in parts]),
                np.concatenate([p.normal for p in parts]),
                np.concatenate([p.color for p in parts]))


def smooth_normals(pos, tri):
    a, b, c = pos[tri[:, 0]], pos[tri[:, 1]], pos[tri[:, 2]]
    face = np.cross(b - a, c - a)
    n = np.zeros_like(pos)
    for i in range(3):
        np.add.at(n, tri[:, i], face)
    return n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-12)


def unit(v):
    v = np.asarray(v, float)
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-12)


def rot_z(angle):
    c, s = np.cos(angle), np.sin(angle)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1.0]])


def rot_axis(axis, angle):
    x, y, z = unit(axis)
    c, s = np.cos(angle), np.sin(angle)
    k = np.array([[0, -z, y], [z, 0, -x], [-y, x, 0]])
    return np.eye(3) + s * k + (1 - c) * (k @ k)


def basis(direction, up=(0, 0, 1)):
    """Rotation whose third column is the direction."""
    z = unit(direction)
    x = np.cross(up, z)
    if np.linalg.norm(x) < 1e-4:
        x = np.array([1.0, 0, 0])
    x = unit(x)
    return np.stack([x, np.cross(z, x), z], 1)


def grid_faces(rows, cols):
    i = np.arange((rows - 1) * (cols - 1)).reshape(rows - 1, cols - 1)
    a = (i + np.arange(rows - 1)[:, None]).ravel()
    return np.concatenate([np.stack([a, a + 1, a + cols + 1], 1), np.stack([a, a + cols + 1, a + cols], 1)])


def tube(path, radius, sides=12, uv_scale=(1, 1.0), cap=True, wobble=None):
    """A tube along a path, with U around and V along (in metres times uv_scale)."""
    path = np.asarray(path, float)
    n = len(path)
    radius = np.broadcast_to(radius, n)
    tangent = unit(np.gradient(path, axis=0))
    ref = np.array([1.0, 0, 0]) if abs(tangent[0][0]) < 0.9 else np.array([0, 1.0, 0])
    frames = []
    x = unit(ref - tangent[0] * ref.dot(tangent[0]))
    for t in tangent:
        x = unit(x - t * x.dot(t))
        frames.append((x, np.cross(t, x)))
    a = np.linspace(0, 2 * np.pi, sides + 1)
    along = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(path, axis=0), axis=1))])
    pos, nor, uv = [], [], []
    for i in range(n):
        ring = np.cos(a)[:, None] * frames[i][0] + np.sin(a)[:, None] * frames[i][1]
        r = radius[i] * (1 if wobble is None else wobble(a, along[i])[:, None])
        pos.append(path[i] + ring * r)
        nor.append(ring)
        uv.append(np.stack([a / (2 * np.pi) * uv_scale[0], np.full(sides + 1, along[i] * uv_scale[1])], 1))
    tri = grid_faces(n, sides + 1)
    part = Part(np.concatenate(pos), tri, np.concatenate(uv))
    if wobble is None:
        part.normal = np.concatenate(nor)
    else:  # weld the seam
        nrm = part.normal.reshape(n, sides + 1, 3)
        nrm[:, 0] = nrm[:, -1] = unit(nrm[:, 0] + nrm[:, -1])
    if not cap:
        return part
    ends = [part]
    for i, s in ((0, -1), (n - 1, 1)):
        ring = pos[i][:-1]
        p = np.vstack([ring, path[i]])
        k = np.arange(sides)
        t = np.stack([k, (k + 1) % sides, np.full(sides, sides)], 1)
        t = t if s > 0 else t[:, ::-1]
        q = np.stack([np.cos(a[:-1]), np.sin(a[:-1])], 1) * radius[i] * uv_scale[1] * 0.5 + 0.5
        ends.append(Part(p, t, np.vstack([q, [0.5, 0.5]]), np.tile(tangent[i] * s, (sides + 1, 1))))
    return join(ends)


def box(size, center=(0, 0, 0), bevel=0.02, segments=2, uv_scale=1.0, uv_offset=(0, 0), grain=None):
    """A bevelled box with box-projected UVs. grain is the axis (0..2) that V follows."""
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1)
    bmesh.ops.scale(bm, vec=Vector(size), verts=bm.verts)
    if bevel:
        bmesh.ops.bevel(bm, geom=list(bm.edges), offset=min(bevel, min(size) * 0.45), segments=segments, profile=0.6,
                        affect="EDGES")
    part = from_bmesh(bm, uv_scale, uv_offset, grain)
    part.pos += center
    return part


def from_bmesh(bm, uv_scale=1.0, uv_offset=(0, 0), grain=None):
    """Turns a bmesh into a part with area-weighted normals and box-projected UVs, split where the projection changes."""
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bm.verts.ensure_lookup_table()
    bm.normal_update()
    pos = np.array([v.co for v in bm.verts])
    tri = np.array([[v.index for v in f.verts] for f in bm.faces])
    bm.free()
    normal = smooth_normals(pos, tri)
    face = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])
    axis = np.abs(face).argmax(1)
    key = (tri * 3 + axis[:, None]).ravel()
    uniq, inv = np.unique(key, return_inverse=True)
    vert, ax = uniq // 3, uniq % 3
    p = pos[vert]
    uv = np.empty((len(uniq), 2))
    for k in range(3):
        u, v = [i for i in range(3) if i != k]
        if grain == u or (grain is None and k == 2 and u == 1):
            u, v = v, u
        m = ax == k
        uv[m] = p[m][:, [u, v]]
    return Part(p, inv.reshape(-1, 3), uv * uv_scale + uv_offset, normal[vert])


def icosphere(subdivisions=3, radius=1.0):
    bm = bmesh.new()
    bmesh.ops.create_icosphere(bm, subdivisions=subdivisions, radius=radius)
    pos = np.array([v.co for v in bm.verts])
    bm.verts.index_update()
    tri = np.array([[v.index for v in f.verts] for f in bm.faces])
    bm.free()
    return Part(pos, tri)


def decimate(part, ratio):
    """Reduces a part with Blender's collapse decimation. Drops UVs and colors."""
    mesh = bpy.data.meshes.new("tmp")
    mesh.from_pydata(part.pos.tolist(), [], part.tri.tolist())
    obj = bpy.data.objects.new("tmp", mesh)
    bpy.context.scene.collection.objects.link(obj)
    mod = obj.modifiers.new("d", "DECIMATE")
    mod.ratio = ratio
    mod.use_collapse_triangulate = True
    out = obj.evaluated_get(bpy.context.evaluated_depsgraph_get()).to_mesh()
    pos = np.array([v.co for v in out.vertices])
    tri = np.array([p.vertices[:] for p in out.polygons])
    bpy.data.objects.remove(obj)
    bpy.data.meshes.remove(mesh)
    return Part(pos, tri)


def distant(part, keep=0.45, ratio=0.3, small=16):
    """A light version of a part for the distance.

    Pieces of a few triangles, such as leaves, become two triangles each, and only some of them stay and grow to cover
    the same area. Bigger pieces are collapsed and take the colors of the nearest original vertex.
    """
    n = len(part.pos)
    edge = np.concatenate([part.tri[:, :2], part.tri[:, 1:]])
    _, label = connected_components(coo_matrix((np.ones(len(edge)), edge.T), (n, n)), directed=False)
    size = np.bincount(label[part.tri[:, 0]], minlength=label.max() + 1)
    out = []
    order = np.argsort(label, kind="stable")
    groups = np.split(order, np.flatnonzero(np.diff(label[order])) + 1)
    grow = 1 / np.sqrt(keep)
    for i, v in enumerate(g for g in groups if 0 < size[label[g[0]]] <= small):
        if int(i * keep) == int((i + 1) * keep):
            continue
        p = part.pos[v]
        middle = p.mean(0)
        _, _, axes = np.linalg.svd(p - middle, full_matrices=False)
        along, across = (p - middle) @ axes[0], (p - middle) @ axes[1]
        c = v[[along.argmin(), across.argmin(), along.argmax(), across.argmax()]]
        q = Part(middle + (part.pos[c] - middle) * grow, [(0, 1, 2), (0, 2, 3)], part.uv[c], part.normal[c], part.color[c])
        face = np.cross(q.pos[1] - q.pos[0], q.pos[2] - q.pos[0])
        out.append(q if face @ q.normal.sum(0) > 0 else Part(q.pos, q.tri[:, ::-1], q.uv, q.normal, q.color))
    big = size[label[part.tri[:, 0]]] > small
    if big.any():
        tree = cKDTree(part.pos)
        q = decimate(Part(part.pos, part.tri[big]), ratio)
        q = Part(q.pos, q.tri[np.linalg.norm(np.cross(q.pos[q.tri[:, 1]] - q.pos[q.tri[:, 0]],
                                                      q.pos[q.tri[:, 2]] - q.pos[q.tri[:, 0]]), axis=1) > 1e-9])
        used, tri = np.unique(q.tri, return_inverse=True)
        q = Part(q.pos[used], tri.reshape(-1, 3))
        near = tree.query(q.pos)[1]
        out.append(Part(q.pos, q.tri, part.uv[near], part.normal[near], part.color[near]))
    return join(out)


def write_model(path, nodes, far=True):
    """Writes a model and, unless far is false, a light version for the distance with _Far at the end of its name.

    Each node is a name, whether it is solid, and its parts with their materials. The first one says with "far" that
    there is a light version, so that the game need not look for a file that may be missing.
    """
    for end, change in ("", lambda p: p), ("_Far", distant):
        if end and not far:
            continue
        g = Gltf()
        for i, (name, solid, parts) in enumerate(nodes):
            extras = {} if solid else {"collide": False}
            if far and not end and i == 0:
                extras["far"] = True
            g.node(name, g.mesh(name, [(m, change(p)) for m, p in parts]), extras=extras or None)
        g.write(Path(path).with_name(Path(path).name + end + ".gltf"))


def bake_ao(parts, distance=1.5, rays=40, ground=None, channel=0, floor=0.2, extra=()):
    """Writes ray-cast ambient occlusion into a vertex color channel."""
    every = join(list(parts) + list(extra))
    tree = BVHTree.FromPolygons(every.pos.tolist(), every.tri.tolist())
    i = np.arange(rays) + 0.5
    phi, z = i * np.pi * (3 - np.sqrt(5)), 1 - i / rays * 0.98
    r = np.sqrt(1 - z * z)
    dirs = np.stack([r * np.cos(phi), r * np.sin(phi), z], 1)
    weight = z / z.sum()
    for part in parts:
        _, first, inv = np.unique(np.round(np.hstack([part.pos, part.normal]), 3), axis=0, return_index=True,
                                  return_inverse=True)
        out = np.empty(len(first))
        for k, v in enumerate(first):
            world = dirs @ basis(part.normal[v]).T
            start = part.pos[v] + part.normal[v] * 0.01
            hit = 0.0
            for d, w in zip(world, weight):
                loc, _, _, dist = tree.ray_cast(Vector(start), Vector(d), distance)
                if loc is not None:
                    hit += w * (1 - dist / distance)
                elif ground is not None and d[2] < 0 and (start[2] - ground) / -d[2] < distance:
                    hit += w * (1 - max(0.0, (start[2] - ground) / -d[2]) / distance)
            out[k] = 1 - hit
        part.color[:, channel] = np.clip(out[inv.ravel()], floor, 1)


# ---------------------------------------------------------------------------------------------------------- glTF

def y_up(v):
    v = np.asarray(v, float)
    return np.stack([v[..., 0], v[..., 2], -v[..., 1]], -1)


def tangents(part):
    """Per-vertex tangents that follow U, with the sign of the bitangent in w."""
    p, uv, t = part.pos, part.uv, part.tri
    e1, e2 = p[t[:, 1]] - p[t[:, 0]], p[t[:, 2]] - p[t[:, 0]]
    d1, d2 = uv[t[:, 1]] - uv[t[:, 0]], uv[t[:, 2]] - uv[t[:, 0]]
    det = d1[:, 0] * d2[:, 1] - d1[:, 1] * d2[:, 0]
    det = np.where(np.abs(det) < 1e-12, 1e-12, det)[:, None]
    ft = unit((e1 * d2[:, 1:] - e2 * d1[:, 1:]) / det)
    fb = unit((e2 * d1[:, :1] - e1 * d2[:, :1]) / det)
    tan, bit = np.zeros_like(p), np.zeros_like(p)
    for i in range(3):
        np.add.at(tan, t[:, i], ft)
        np.add.at(bit, t[:, i], fb)
    n = part.normal
    tan = tan - n * (tan * n).sum(1, keepdims=True)
    bad = np.linalg.norm(tan, axis=1) < 1e-6
    tan[bad] = np.cross(n[bad], np.array([0.31, 0.77, 0.55]))
    tan = unit(tan)
    sign = np.where((np.cross(n, tan) * bit).sum(1) < 0, -1.0, 1.0)
    return tan, sign


# Materials that read a normal map through texture coordinates and so need tangents.
TANGENT_MATERIALS = {"Nature/Bark", "Nature/PalmBark", "Nature/Planks", "Nature/Thatch"}


@dataclass
class Gltf:
    """Writes meshes, nodes and extras. Materials are only names: Materials/<name>.j3m in the asset folders."""
    nodes: list = field(default_factory=list)
    meshes: list = field(default_factory=list)
    materials: list = field(default_factory=list)
    accessors: list = field(default_factory=list)
    views: list = field(default_factory=list)
    data: bytearray = field(default_factory=bytearray)
    roots: list = field(default_factory=list)

    def material(self, name):
        if name not in self.materials:
            self.materials.append(name)
        return self.materials.index(name)

    def accessor(self, array, kind, ctype, target, normalized=False, bounds=False):
        while len(self.data) % 4:
            self.data.append(0)
        raw = array.tobytes()
        self.views.append({"buffer": 0, "byteOffset": len(self.data), "byteLength": len(raw), "target": target})
        self.data += raw
        acc = {"bufferView": len(self.views) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if normalized:
            acc["normalized"] = True
        if bounds:
            acc["min"], acc["max"] = array.min(0).tolist(), array.max(0).tolist()
        self.accessors.append(acc)
        return len(self.accessors) - 1

    def mesh(self, name, parts):
        """parts is a list of (material name, Part)."""
        prims = []
        for material, part in parts:
            attributes = {
                "POSITION": self.accessor(np.round(y_up(part.pos), 4).astype("<f4"), "VEC3", 5126, 34962, bounds=True),
                "NORMAL": self.accessor(np.round(unit(y_up(part.normal)), 3).astype("<f4"), "VEC3", 5126, 34962),
                "COLOR_0": self.accessor((np.clip(part.color, 0, 1) * 255 + 0.5).astype("u1"), "VEC4", 5121, 34962,
                                         normalized=True)}
            if part.uv is not None and len(part.uv) and np.ptp(part.uv) > 0:
                uv = part.uv * [1, -1] + [0, 1]  # glTF counts V downwards
                attributes["TEXCOORD_0"] = self.accessor(uv.astype("<f4"), "VEC2", 5126, 34962)
                if material in TANGENT_MATERIALS:
                    t, s = tangents(part)
                    t = np.concatenate([y_up(t), s[:, None]], 1).astype("<f4")
                    attributes["TANGENT"] = self.accessor(t, "VEC4", 5126, 34962)
            wide = len(part.pos) > 65535
            index = self.accessor(part.tri.ravel().astype("<u4" if wide else "<u2"), "SCALAR", 5125 if wide else 5123,
                                  34963)
            prims.append({"attributes": attributes, "indices": index, "material": self.material(material)})
        self.meshes.append({"name": name, "primitives": prims})
        return len(self.meshes) - 1

    def node(self, name, mesh=None, pos=None, rot=None, scale=None, extras=None, parent=None):
        n = {"name": name}
        if mesh is not None:
            n["mesh"] = mesh
        if pos is not None:
            n["translation"] = np.round(y_up(pos), 4).tolist()
        if rot is not None:  # a heading around the up axis, in radians
            n["rotation"] = [0, round(float(np.sin(rot / 2)), 6), 0, round(float(np.cos(rot / 2)), 6)]
        if scale is not None:
            n["scale"] = [round(float(scale), 4)] * 3 if np.isscalar(scale) else np.asarray(scale)[[0, 2, 1]].tolist()
        if extras:
            n["extras"] = extras
        self.nodes.append(n)
        i = len(self.nodes) - 1
        if parent is None:
            self.roots.append(i)
        else:
            self.nodes[parent].setdefault("children", []).append(i)
        return i

    def write(self, path):
        path.parent.mkdir(parents=True, exist_ok=True)
        binary = path.with_suffix(".bin")
        doc = {"asset": {"version": "2.0", "generator": "jME sample games art scripts"}, "scene": 0,
               "scenes": [{"name": path.stem, "nodes": self.roots}], "nodes": self.nodes}
        if self.meshes:
            binary.write_bytes(self.data)
            doc.update(meshes=self.meshes, materials=[{"name": m} for m in self.materials], accessors=self.accessors,
                       bufferViews=self.views, buffers=[{"uri": binary.name, "byteLength": len(self.data)}])
        path.write_text(json.dumps(doc, separators=(",", ":")) + "\n")
        tris = sum(self.accessors[p["indices"]]["count"] // 3 for m in self.meshes for p in m["primitives"])
        print(f"{path.name}: {len(self.nodes)} nodes, {tris} triangles, {len(self.data) // 1024} KB")
