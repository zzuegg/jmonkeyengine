"""Builds the cast: python build.py [--out directory] [--textures] [name ...]. Needs the packages in requirements.txt.

Without names, builds everybody, one process per character. Output: Models/Monkey/Monkey.gltf for Jaime,
Models/Monkey/<Name>/<Name>.gltf for the others, the shared textures, and cast.json with what games need to know.
"""
import argparse
import json
import multiprocessing
import os
import numpy as np
import abilities
import textures
from rig import INDEX, NAMES, PARENT, flipped
from sdf import mesh, occlusion, tight_box
from shapes import rgb
from cast import CAST
from clips import CLIPS
from anim import track

HERE = os.path.dirname(os.path.abspath(__file__))

# roughness, metallic, texture set, texture repeat per metre of the unscaled model. Colors are in the vertices.
MATERIALS = {
    "Fur": (.78, 0, "fur", 7), "Skin": (.52, 0, "skin", 6), "Cloth": (.85, 0, "cloth", 9), "Stripes": (.85, 0, "stripes", 9),
    "Dots": (.80, 0, "dots", 16), "Leather": (.55, 0, "skin", 9), "Metal": (.28, 1, None, 1), "Glass": (.08, 0, None, 1),
    "Wood": (.60, 0, "fur", 5), "Mouth": (1, 0, None, 1), "Tongue": (.35, 0, None, 1), "Teeth": (.25, 0, None, 1), "Eye": (.08, 0, "eye", 1),
}


def linear(c):
    return np.where(c <= .04045, c / 12.92, ((np.maximum(c, 0) + .055) / 1.055) ** 2.4)


def box_uv(v, t, n, repeat, level=False):
    """Projects each triangle along its main axis, duplicating the vertices where the axis changes. With level, V is
    always the height, which keeps stripes in one piece over the shoulders."""
    axis = (np.abs(n[t].sum(1)) * (1, 0 if level else 1, 1)).argmax(1)
    key, inv = np.unique(np.stack([t.ravel(), np.repeat(axis, 3)], 1), axis=0, return_inverse=True)
    src, ax = key[:, 0], key[:, 1]
    p = v[src]
    uv = np.choose(ax[:, None], [p[:, [2, 1]], p[:, [0, 2]], p[:, [0, 1]]]) * repeat
    return src, inv.reshape(-1, 3), uv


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


def f4(a):
    return np.asarray(a, "<f4")


class Export:
    """One character as glTF."""

    def __init__(self, m, shared):
        self.m, self.shared = m, shared
        self.g = Gltf()
        self.images, self.textures, self.materials, self.meshes, self.nodes = [], [], [], [], []
        self.index, self.sets = {}, {}
        self.triangles = 0
        self.low, self.high = np.full(3, 9.0), np.full(3, -9.0)

    def texture(self, uri):
        self.images.append({"uri": uri})
        self.textures.append({"source": len(self.images) - 1, "sampler": 0})
        return {"index": len(self.textures) - 1}

    def material(self, name):
        if name in self.index:
            return self.index[name]
        rough, metal, kind, _ = MATERIALS[name]
        d = dict(name=name, pbrMetallicRoughness=dict(baseColorFactor=[1, 1, 1, 1], roughnessFactor=rough, metallicFactor=metal))
        if kind:
            if kind not in self.sets:
                self.sets[kind] = (self.texture("eye_color.png"), None) if kind == "eye" else \
                    (self.texture(self.shared + kind + "_color.png"), self.texture(self.shared + kind + "_normal.png"))
            color, normal = self.sets[kind]
            d["pbrMetallicRoughness"]["baseColorTexture"] = color
            if normal:
                d["normalTexture"] = normal
        self.index[name] = len(self.materials)
        self.materials.append(d)
        return self.index[name]

    def emit(self, name, material, v, t, n, uv, w, color, ao, fur=None, alpha=None):
        g, size = self.g, self.m.size
        order = np.argsort(-w, 1)[:, :4]
        ww = np.take_along_axis(w, order, 1)
        ww /= ww.sum(1, keepdims=True)
        order = np.where(ww > 0, order, 0)
        rgba = np.concatenate([linear(color) * ao[:, None], np.ones((len(v), 1)) if alpha is None else alpha[:, None]], 1)
        a = dict(POSITION=g.add(f4(v * size), "VEC3", 34962, True), NORMAL=g.add(f4(n), "VEC3", 34962), TEXCOORD_0=g.add(f4(uv), "VEC2", 34962),
                 COLOR_0=g.add(f4(rgba), "VEC4", 34962), JOINTS_0=g.add(order.astype("u1"), "VEC4", 34962), WEIGHTS_0=g.add(f4(ww), "VEC4", 34962))
        if fur is not None:
            length, comb = fur                       # read by MatDefs/Fur.j3md: the way the fur lies, and its length
            a["TEXCOORD_1"] = g.add(f4(comb[:, :2]), "VEC2", 34962)
            a["TEXCOORD_2"] = g.add(f4(np.stack([comb[:, 2], length * size], 1)), "VEC2", 34962)
        assert len(v) < 65536
        self.meshes.append(dict(name=name, primitives=[dict(attributes=a, indices=g.add(t.astype("<u2").ravel(), "SCALAR", 34963), material=self.material(material))]))
        self.nodes.append(dict(name=name, mesh=len(self.meshes) - 1, skin=0))
        self.triangles += len(t)
        self.low, self.high = np.minimum(self.low, v.min(0) * size), np.maximum(self.high, v.max(0) * size)

    def part(self, part, solid):
        if callable(part.shape):
            lo, hi = tight_box(part.shape, *part.box)
            v, t, n = mesh(part.shape, lo, hi, part.step, part.triangles)
        else:
            v, t, n = part.shape
        w = part.weights(v)
        if part.uv:
            src, uv = np.arange(len(v)), part.uv(v)
        else:
            src, t, uv = box_uv(v, t, n, MATERIALS[part.material][3], part.material == "Stripes")
        ao = np.clip(occlusion(solid, v, n), part.shade, 1)[src]
        color = np.clip(part.paint(v, n), 0, 1)[src]
        fur = (np.maximum(part.fur(v), 0)[src], self.m.comb(v, w)[src]) if part.fur else None
        v, n, w = v[src], n[src], w[src]
        self.emit(part.name + ("_L" if part.pair else ""), part.material, v, t, n, uv, w, color, ao, fur)
        if part.pair:
            m = np.array((-1, 1, 1))
            self.emit(part.name + "_R", part.material, v * m, t[:, [0, 2, 1]], n * m, uv, flipped(w), color, ao, (fur[0], fur[1] * m) if fur else None)

    def skeleton(self):
        pos = self.m.J
        for name in NAMES:
            a = PARENT[name]
            self.nodes.append(dict(name=name, translation=[float(x) for x in (pos[name] - (pos[a] if a else 0)) * self.m.size]))
            if a:
                self.nodes[INDEX[a]].setdefault("children", []).append(INDEX[name])

    def animations(self):
        g, m, out = self.g, self.m, []
        for name, clip in self.clips().items():
            posture = None if name in m.own_posture() or name.startswith("Kart_") else m.posture()
            times, rot, hip = track(clip, m.rig, posture, m.kart_scale * m.size, m.size)
            moved = m.finish(name, times, rot)
            full = g.add(f4(times), "SCALAR", None, True)
            ends = g.add(f4(times[[0, -1]]), "SCALAR", None, True)
            samplers = [dict(input=full, output=g.add(f4(hip), "VEC3"), interpolation="LINEAR")]
            channels = [dict(sampler=0, target=dict(node=INDEX["hips"], path="translation"))]
            for j in range(1, len(NAMES)):
                still = np.abs(rot[:, j] - rot[0, j]).max() < 1e-5   # two keys are enough for a joint that does not move
                samplers.append(dict(input=ends if still else full, output=g.add(f4(rot[[0, -1], j] if still else rot[:, j]), "VEC4"), interpolation="LINEAR"))
                channels.append(dict(sampler=len(samplers) - 1, target=dict(node=j, path="rotation")))
            for joint, move in moved.items():
                samplers.append(dict(input=full, output=g.add(f4((m.J[joint] - m.J[PARENT[joint]] + move) * m.size), "VEC3"), interpolation="LINEAR"))
                channels.append(dict(sampler=len(samplers) - 1, target=dict(node=INDEX[joint], path="translation")))
            for joint, scale in m.swell(name, times).items():
                samplers.append(dict(input=full, output=g.add(f4(np.repeat(scale[:, None], 3, 1)), "VEC3"), interpolation="LINEAR"))
                channels.append(dict(sampler=len(samplers) - 1, target=dict(node=INDEX[joint], path="scale")))
            out.append(dict(name=name, samplers=samplers, channels=channels))
        return out

    def clips(self):
        return {**CLIPS, **self.m.clips(), **abilities.clips(self.m.name)}

    def run(self, out, file):
        m, g = self.m, self.g
        self.skeleton()
        solid = m.solid()
        for p in m.parts():
            self.part(p, solid)
        v, t, n, uv = m.eyeball()
        for s, k in (("L", 1), ("R", -1)):
            w = np.zeros((len(v), len(NAMES)))
            w[:, INDEX["eye_" + s]] = 1
            self.emit("Eye_" + s, "Eye", v if k > 0 else v - np.array((2 * m.J["eye_L"][0], 0, 0)), t, n, uv, w, np.ones((len(v), 3)), np.ones(len(v)))
        inverse = np.tile(np.eye(4), (len(NAMES), 1, 1))
        inverse[:, 3, :3] = [-m.J[k] * m.size for k in NAMES]        # column-major
        skin = dict(name="Monkey", skeleton=0, joints=list(range(len(NAMES))), inverseBindMatrices=g.add(f4(inverse.reshape(-1, 16)), "MAT4"))
        animations = self.animations()
        nodes = self.nodes
        nodes.append(dict(name=m.name, children=[0] + list(range(len(NAMES), len(nodes)))))
        doc = dict(asset=dict(version="2.0", generator="games/shared/assets-src/monkey/build.py", copyright="jMonkeyEngine showcase games, BSD-3-Clause"),
                   scene=0, scenes=[dict(name=m.name, nodes=[len(nodes) - 1])], nodes=nodes, meshes=self.meshes, skins=[skin], materials=self.materials,
                   images=self.images, textures=self.textures, samplers=[dict(magFilter=9729, minFilter=9987, wrapS=10497, wrapT=10497)], animations=animations,
                   accessors=g.accessors, bufferViews=g.views, buffers=[dict(uri=file + ".bin", byteLength=len(g.bin))])
        with open(os.path.join(out, file + ".bin"), "wb") as f:
            f.write(g.bin)
        with open(os.path.join(out, file + ".gltf"), "w") as f:
            json.dump(doc, f, separators=(",", ":"))
        textures.rng = np.random.default_rng(3)
        textures.save(os.path.join(out, "eye_color.png"), textures.eye(256, rgb(m.iris[0]), rgb(m.iris[1]), m.iris_size, m.pupil_size, m.eye_white))
        return [a["name"] for a in animations]


def build(job):
    name, out = job
    m = CAST[name]()
    jaime = name == "Jaime"
    folder = out if jaime else os.path.join(out, name)
    os.makedirs(folder, exist_ok=True)
    e = Export(m, "" if jaime else "../")
    e.run(folder, "Monkey" if jaime else name)
    print("%-9s %6d triangles %8d bytes  height %.2f" % (name, e.triangles, len(e.g.bin), e.high[1]), flush=True)
    return dict(name=name, title=m.title, model="Models/Monkey/" + ("Monkey.gltf" if jaime else "%s/%s.gltf" % (name, name)), height=round(float(e.high[1]), 3),
                radius=round(float(m.radius()), 3), kartScale=m.kart_scale, vineDistance=round(m.rig.vine * m.size, 3), color=m.accent_color, clipSpeed=round(1 / (m.rig.leg * m.size) ** .5, 3))


def animate(job):
    """Replaces only the animations of a finished character, which are the last things in its files."""
    name, out = job
    m = CAST[name]()
    path = os.path.join(out, "Monkey" if name == "Jaime" else os.path.join(name, name))
    with open(path + ".gltf") as f:
        doc = json.load(f)
    with open(path + ".bin", "rb") as f:
        data = f.read()
    first = min(s["input"] for a in doc["animations"] for s in a["samplers"])
    view = doc["accessors"][first]["bufferView"]
    e = Export(m, "")
    e.g.accessors, e.g.views = doc["accessors"][:first], doc["bufferViews"][:view]
    e.g.bin = type(e.g.bin)(data[:doc["bufferViews"][view]["byteOffset"]])
    doc.update(animations=e.animations(), accessors=e.g.accessors, bufferViews=e.g.views)
    doc["buffers"][0]["byteLength"] = len(e.g.bin)
    with open(path + ".bin", "wb") as f:
        f.write(e.g.bin)
    with open(path + ".gltf", "w") as f:
        json.dump(doc, f, separators=(",", ":"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("names", nargs="*")
    parser.add_argument("--out", default=os.path.join(HERE, "../../src/main/resources/Models/Monkey"))
    parser.add_argument("--textures", action="store_true", help="also write the shared textures")
    parser.add_argument("--clips", action="store_true", help="only replace the animations of characters that were built before")
    a = parser.parse_args()
    os.makedirs(a.out, exist_ok=True)
    if a.textures or not (a.names or a.clips):
        textures.write_shared(a.out)
    names = a.names or list(CAST)
    with multiprocessing.Pool(min(len(names), os.cpu_count())) as pool:
        if a.clips:
            pool.map(animate, [(n, a.out) for n in names], 1)
            return
        infos = pool.map(build, [(n, a.out) for n in names], 1)
    file = os.path.join(a.out, "cast.json")
    known = {}
    if os.path.exists(file):
        with open(file) as f:
            known = {i["name"]: i for i in json.load(f)["cast"]}
    known.update({i["name"]: i for i in infos})
    with open(file, "w") as f:
        json.dump({"cast": [known[n] for n in CAST if n in known]}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
