"""Builds the monkey: python build.py [output directory]. Needs numpy, scipy, scikit-image, fast-simplification and pillow."""
import json, os, struct, sys
import numpy as np
from PIL import Image
from rig import JOINTS, NAMES, INDEX, POS, PARENT
from sdf import mesh, evaluate, occlusion, union, mirror
import shapes
from shapes import PARTS, EYE_C, EYE_R
from clips import CLIPS
from anim import track
import textures

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                                          "../../src/main/resources/Models/Monkey")

# name: base color (linear is computed from this sRGB), roughness, metallic, texture set, texture repeat per metre
MATERIALS = {
    "Fur": ("#7a4a2c", .78, 0, "fur", 7), "Skin": ("#d9a06c", .52, 0, "skin", 6), "Shorts": ("#2f6f8f", .85, 0, "cloth", 9),
    "Scarf": ("#f2a51d", .80, 0, "cloth", 9), "Leather": ("#5b3a1e", .55, 0, "skin", 9), "Metal": ("#e8b84a", .28, 1, None, 1),
    "Mouth": ("#5a1518", .45, 0, None, 1), "Tongue": ("#c8545a", .35, 0, None, 1), "Teeth": ("#f4efe2", .25, 0, None, 1),
    "Eye": ("#ffffff", .08, 0, "eye", 1),
}


def linear(hexcol):
    c = np.array([int(hexcol[i:i + 2], 16) / 255 for i in (1, 3, 5)])
    return [float(x) for x in np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)] + [1.0]


def box_uv(v, t, n, repeat):
    """Projects each triangle along its main axis, duplicating the vertices where the axis changes."""
    axis = np.abs(n[t].sum(1)).argmax(1)
    key, inv = np.unique(np.stack([t.ravel(), np.repeat(axis, 3)], 1), axis=0, return_inverse=True)
    src, ax = key[:, 0], key[:, 1]
    p = v[src]
    uv = np.choose(ax[:, None], [p[:, [2, 1]], p[:, [0, 2]], p[:, [0, 1]]]) * repeat
    return src, inv.reshape(-1, 3), uv


def eyeball():
    r, s = 24, 32
    th, ph = np.meshgrid(np.linspace(0, np.pi, r + 1), np.linspace(0, 2 * np.pi, s + 1), indexing="ij")
    n = np.stack([np.sin(th) * np.cos(ph), np.sin(th) * np.sin(ph), np.cos(th)], -1).reshape(-1, 3)
    d = th.ravel() / np.pi
    uv = np.stack([.5 + d * np.cos(ph.ravel()), .5 - d * np.sin(ph.ravel())], 1)
    t = []
    for i in range(r):
        for j in range(s):
            a = i * (s + 1) + j
            b = a + s + 1
            if i:
                t.append((a, b, a + 1))
            if i < r - 1:
                t.append((a + 1, b, b + 1))
    return EYE_C + n * EYE_R, np.array(t), n, uv


class Gltf:
    def __init__(self):
        self.bin = bytearray()
        self.views, self.accessors = [], []

    def add(self, a, kind, target=None, minmax=False):
        a = np.ascontiguousarray(a)
        comp = {"f4": 5126, "u2": 5123, "u4": 5125, "u1": 5121}[a.dtype.str[1:]]
        while len(self.bin) % 4:
            self.bin.append(0)
        view = dict(buffer=0, byteOffset=len(self.bin), byteLength=a.nbytes)
        if target:
            view["target"] = target
        self.views.append(view)
        self.bin += a.tobytes()
        acc = dict(bufferView=len(self.views) - 1, componentType=comp, count=len(a), type=kind)
        if minmax:
            acc["min"] = np.atleast_1d(a.min(0)).tolist()
            acc["max"] = np.atleast_1d(a.max(0)).tolist()
        self.accessors.append(acc)
        return len(self.accessors) - 1


def main():
    os.makedirs(OUT, exist_ok=True)
    textures.write(OUT)
    g = Gltf()
    f4 = lambda a: np.asarray(a, "<f4")
    images, tex, mats, mat_index = [], [], [], {}

    def texture(name):
        images.append({"uri": name})
        tex.append({"source": len(images) - 1, "sampler": 0})
        return {"index": len(tex) - 1}

    cache = {}
    for name, (color, rough, metal, kind, _) in MATERIALS.items():
        m = dict(name=name, pbrMetallicRoughness=dict(baseColorFactor=linear(color), roughnessFactor=rough, metallicFactor=metal))
        if kind:
            if kind not in cache:
                cache[kind] = (texture(kind + "_color.png"), texture(kind + "_normal.png") if kind != "eye" else None)
            m["pbrMetallicRoughness"]["baseColorTexture"] = cache[kind][0]
            if cache[kind][1]:
                m["normalTexture"] = cache[kind][1]
        mat_index[name] = len(mats)
        mats.append(m)

    solid = union(shapes.fur_body, shapes.fur_head, shapes.face, shapes.shorts, shapes.scarf_ring, mirror(shapes.hand), shapes.hand,
                  mirror(shapes.feet), shapes.feet, mirror(shapes.ear), shapes.ear)
    meshes, nodes = [], []
    n_joints = len(JOINTS)
    for i, (name, parent, pos) in enumerate(JOINTS):
        nodes.append(dict(name=name, translation=[float(x) for x in pos - (POS[parent] if parent else 0)]))
    for name, parent, _ in JOINTS:
        if parent:
            nodes[INDEX[parent]].setdefault("children", []).append(INDEX[name])

    total = 0

    def emit(name, material, v, t, n, uv, w):
        nonlocal total
        ao = np.clip(occlusion(solid, v, n), .25, 1) if material != "Eye" else np.ones(len(v))
        order = np.argsort(-w, 1)[:, :4]
        ww = np.take_along_axis(w, order, 1)
        ww /= ww.sum(1, keepdims=True)
        order = np.where(ww > 0, order, 0)
        col = np.stack([ao, ao, ao, np.ones(len(ao))], 1)
        prim = dict(attributes=dict(POSITION=g.add(f4(v), "VEC3", 34962, True), NORMAL=g.add(f4(n), "VEC3", 34962),
                                    TEXCOORD_0=g.add(f4(uv), "VEC2", 34962), COLOR_0=g.add(f4(col), "VEC4", 34962),
                                    JOINTS_0=g.add(order.astype("u1"), "VEC4", 34962), WEIGHTS_0=g.add(f4(ww), "VEC4", 34962)),
                    indices=g.add(t.astype("<u2").ravel(), "SCALAR", 34963), material=mat_index[material])
        assert len(v) < 65536
        meshes.append(dict(name=name, primitives=[prim]))
        nodes.append(dict(name=name, mesh=len(meshes) - 1, skin=0))
        total += len(t)

    def flipped(w):
        perm = [INDEX[n[:-2] + ("_R" if n.endswith("_L") else "_L")] if n[-2:] in ("_L", "_R") else INDEX[n] for n in NAMES]
        return w[:, perm]

    for name, material, f, lo, hi, step, tris, weights, pair in PARTS:
        v, t, n = mesh(f, lo, hi, step, tris)
        w = weights(v)
        src, t2, uv = box_uv(v, t, n, MATERIALS[material][4])
        emit(name + ("_L" if pair else ""), material, v[src], t2, n[src], uv, w[src])
        if pair:
            m = np.array((-1, 1, 1))
            emit(name + "_R", material, v[src] * m, t2[:, [0, 2, 1]], n[src] * m, uv, flipped(w)[src])
    v, t, n, uv = eyeball()
    for s, m in (("L", 1), ("R", -1)):
        w = np.zeros((len(v), n_joints))
        w[:, INDEX["eye_" + s]] = 1
        emit("Eye_" + s, "Eye", v + np.array((2 * EYE_C[0], 0, 0)) * (0 if m > 0 else -1), t, n, uv, w)

    inverse = np.tile(np.eye(4), (n_joints, 1, 1))
    inverse[:, 3, :3] = [-POS[n] for n in NAMES]          # column-major
    skin = dict(name="Monkey", skeleton=0, joints=list(range(n_joints)), inverseBindMatrices=g.add(f4(inverse.reshape(-1, 16)), "MAT4"))

    animations = []
    for name, clip in CLIPS.items():
        times, rot, hip = track(clip)
        ti = g.add(f4(times), "SCALAR", None, True)
        samplers = [dict(input=ti, output=g.add(f4(hip), "VEC3"), interpolation="LINEAR")]
        channels = [dict(sampler=0, target=dict(node=INDEX["hips"], path="translation"))]
        for j in range(n_joints):
            samplers.append(dict(input=ti, output=g.add(f4(rot[:, j]), "VEC4"), interpolation="LINEAR"))
            channels.append(dict(sampler=j + 1, target=dict(node=j, path="rotation")))
        animations.append(dict(name=name, samplers=samplers, channels=channels))

    nodes.append(dict(name="Monkey", children=[0] + list(range(n_joints, len(nodes)))))
    doc = dict(asset=dict(version="2.0", generator="games/shared/assets-src/monkey/build.py", copyright="jMonkeyEngine showcase games, BSD-3-Clause"),
               scene=0, scenes=[dict(name="Monkey", nodes=[len(nodes) - 1])], nodes=nodes, meshes=meshes, skins=[skin], materials=mats,
               images=images, textures=tex, samplers=[dict(magFilter=9729, minFilter=9987, wrapS=10497, wrapT=10497)], animations=animations,
               accessors=g.accessors, bufferViews=g.views, buffers=[dict(uri="Monkey.bin", byteLength=len(g.bin))])
    with open(os.path.join(OUT, "Monkey.bin"), "wb") as f:
        f.write(g.bin)
    with open(os.path.join(OUT, "Monkey.gltf"), "w") as f:
        json.dump(doc, f, separators=(",", ":"))
    print("triangles", total, "clips", len(animations), "bytes", len(g.bin))


main()
