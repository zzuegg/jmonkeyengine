"""What the creatures have in common: a free skeleton, parts made from distance fields, and clips made from flat poses.

It stands on the tools of the monkeys in ../monkey. Space: glTF, in metres. +X is the creature's left, +Y is up, +Z is
forward. Joints have an identity rest rotation. Only the left side is listed; joints and parts whose name ends in _L are
mirrored.

A pose is a dict of floats, "<joint>_<what>": p, y, r turn the joint in degrees (pitch forward, yaw left, roll), X, Y, Z
move it, k scales it (0 is no change), h takes away height alone, and q squashes it: .3 is 30% lower and wider in turn. The right side
does the mirror image, so the same numbers on both sides are symmetrical.

A creature may be modelled in any unit; `size` is how many metres a unit has.
"""
import json
import os
import sys
from types import SimpleNamespace
import numpy as np
from scipy.spatial.transform import Rotation

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "../monkey"))
import textures                                                                      # noqa: E402
from anim import conj, euler, frame, mul, turn                                              # noqa: E402
from build import MATERIALS, Export, box_uv, f4                                      # noqa: E402
from sdf import *                                                                    # noqa: E402
from shapes import Monkey, rgb                                                       # noqa: E402

OUT = os.path.join(HERE, "../../src/main/resources/Models/Creatures")
MONKEY = "../../Monkey/"


class Creature(Export):
    """One model file. Add joints first, then parts, then clips."""

    def __init__(self, name, title, joints, radius, size=1.0, called=None):
        """called: joint -> the name that games see, where it differs."""
        super().__init__(SimpleNamespace(size=size), MONKEY)
        self.size = size
        self.name, self.title, self.radius = name, title, radius
        self.names, self.parent, self.pos = [], {}, {}
        for n, parent, at in joints:
            for s in ((n, n[:-2] + "_R") if n.endswith("_L") else (n,)):
                right = s != n
                self.names.append(s)
                self.parent[s] = parent[:-2] + "_R" if right and parent.endswith("_L") else parent
                self.pos[s] = V(*at) * (-1 if right else 1, 1, 1)
        self.at = {n: i for i, n in enumerate(self.names)}
        for n in self.names:
            a = self.parent[n]
            self.nodes.append(dict(name=(called or {}).get(n, n), translation=[float(c) for c in (self.pos[n] - (self.pos[a] if a else 0)) * size]))
            if a:
                self.nodes[self.at[a]].setdefault("children", []).append(self.at[n])
        self.parts, self.clips, self.springs, self.solid = [], {}, [], []
        self.limbs = []                                  # (first joint, second joint, end, the way the middle bends)
        self.groups = {}                                 # name of a node -> names of the parts or groups in it
        self.extra = {}                                  # material name -> what to add to its glTF description
        self.files = {}
        self.facts = {}                                  # more for creatures.json

    # --- parts ------------------------------------------------------------------------------------

    def on(self, joint):
        def f(p):
            w = np.zeros((len(p), len(self.names)))
            w[:, self.at[joint]] = 1
            return w
        return f

    def blend(self, *steps):
        """steps: joint, field, joint, field, joint ... Goes over to the next joint where the field rises from 0 to 1."""
        def f(p):
            w = self.on(steps[0])(p)
            for field, joint in zip(steps[1::2], steps[2::2]):
                t = np.clip(field(p), 0, 1)[:, None]
                w = w * (1 - t) + self.on(joint)(p) * t
            return w
        return f

    def along(self, joints, width):
        """Weights along a chain: each joint takes over around its own place, across the line to the next."""
        pts = [self.pos[j] for j in joints]
        steps = [joints[0]]
        for i in range(1, len(joints)):
            d = pts[min(i + 1, len(pts) - 1)] - pts[i - 1]
            d = d / np.linalg.norm(d)
            steps += [lambda p, a=pts[i], d=d: ramp(-width, width, (p - a) @ d), joints[i]]
        return self.blend(*steps)

    def add(self, name, material, shape, weights, color, step=.004, triangles=1200, shade=.3, solid=True, uv=None, box=((-1.2, -.1, -1.2), (1.2, 1.6, 1.2)), reach=.07, around=None, alpha=None):
        """around: what shades the part, when that is not everything solid. color: a hex string or a function of points and normals. uv: a function of points, or None for the material's own."""
        if solid and callable(shape):
            self.solid.append(both(shape) if name.endswith("_L") else shape)
        self.parts.append(SimpleNamespace(name=name, material=material, shape=shape, weights=self.on(weights) if isinstance(weights, str) else weights,
                                          color=color, step=step, triangles=triangles, shade=shade, uv=uv, box=box, reach=reach, around=around, alpha=alpha))

    def eye(self, at, r, texture, joint="eye", lids="lid", lid_color=None, material="Skin", part="Eye"):
        """Eyeballs that look along +Z and lids that turn around them."""
        texture = np.asarray(texture)
        file = "%s_eye.png" % self.name
        self.files[file] = texture
        fake = SimpleNamespace(eye=at, eye_r=r, J={"eye_L": V(*at)}, rig=SimpleNamespace(head=1))
        v, t, n, uv = Monkey.eyeball(fake)
        self.parts.append(SimpleNamespace(name=part + "_L", material="Eye", shape=(v, t, n), weights=self.on(joint + "_L"), color="#ffffff", shade=1, uv=uv, same=True))
        if lids:
            for s, k in ((1, "Up"), (-1, "Low")):
                self.add("%sLid%s_L" % (part, k), material, Monkey.lid(fake, s), self.on(lids + ("" if s > 0 else "Low") + "_L"), lid_color, shade=.8)

    def mirrored(self, w):
        swap = {"_L": "_R", "_R": "_L"}
        return w[:, [self.at[n[:-2] + swap[n[-2:]]] if n[-2:] in swap else self.at[n] for n in self.names]]

    def write_part(self, p, solid):
        v, t, n = mesh(p.shape, *tight_box(p.shape, *p.box), p.step, p.triangles) if callable(p.shape) else p.shape
        if p.uv is None:
            src, t, uv = box_uv(v, t, n, MATERIALS[p.material][3])
        else:
            src, uv = np.arange(len(v)), p.uv(v) if callable(p.uv) else p.uv
        ao = np.clip(occlusion(solid, v, n, p.reach), p.shade, 1)[src] if p.shade < 1 else np.ones(len(src))
        color = (np.tile(rgb(p.color), (len(v), 1)) if isinstance(p.color, str) else p.color(v, n))[src]
        w = p.weights(v)[src]
        v, n = v[src], n[src]
        alpha = p.alpha(v) if getattr(p, "alpha", None) else None
        self.emit(p.name, p.material, v, t, n, uv, w, np.clip(color, 0, 1), ao, alpha=alpha)
        if p.name.endswith("_L"):
            m = V(-1, 1, 1)
            if getattr(p, "same", False):                # eyes look the same way instead of mirroring their texture
                o = self.pos[self.names[int(w[0].argmax())]] * (2, 0, 0)
                self.emit(p.name[:-2] + "_R", p.material, v - o, t, n, uv, self.mirrored(w), color, ao)
            else:
                self.emit(p.name[:-2] + "_R", p.material, v * m, t[:, [0, 2, 1]], n * m, uv, self.mirrored(w), color, ao, alpha=alpha)

    # --- movement ---------------------------------------------------------------------------------

    def clip(self, name, clip, loop=False):
        self.clips[name] = clip, loop

    def spring(self, joints, stiff=140, damp=7, gain=.9, spread=1.0):
        """These joints, from root to tip, swing behind whatever carries them."""
        self.springs.append((joints, stiff, damp, gain, spread))

    def solve(self, pose):
        """Local (rotation, position, scale) of every joint."""
        r, x, s = [], [], []
        for n in self.names:
            right = n.endswith("_R")
            g = lambda c: pose.get(n + "_" + c, 0.0)
            q = euler(g("p"), g("y"), g("r"))
            o = V(g("X"), g("Y"), g("Z"))
            if right:
                q, o = q * (1, -1, -1, 1), o * (-1, 1, 1)
            a = self.parent[n]
            r.append(q)
            x.append(self.pos[n] - (self.pos[a] if a else 0) + o)
            f = g("q")
            s.append(V(1 / np.sqrt(1 - f), (1 - f) * (1 - g("h")), 1 / np.sqrt(1 - f)) * (1 + g("k")))
        r, x, s = np.array(r), np.array(x), np.array(s)
        if self.limbs:
            self.bend(pose, r, x, s)
        return r, x, s

    def limb(self, first, second, end, pole, tip=None):
        """Two joints that bring a third place to where the pose says: "<end>_X", _Y and _Z are measured from its place at
        rest, on the ground when "<end>_w" is 1 and on the body when it is 0. A joint at the end keeps its own turn there."""
        for m in ("_L", "_R"):
            k = V(-1 if m == "_R" else 1, 1, 1)
            at = self.pos[end + m] if tip is None else V(*tip) * k
            self.limbs.append((first + m, second + m, end + m, V(*pole) * k, at))

    def bend(self, pose, r, x, s):
        root = r[0].copy(), x[0].copy(), s[0].copy()
        r[0], x[0], s[0] = (0, 0, 0, 1.0), 0, 1          # the whole creature may shrink or turn; its limbs do not notice
        for a, b, end, pole, rest in self.limbs:
            R, X = self.world(r, x, s)
            carrier = self.parent[a]
            m = V(-1 if end.endswith("_R") else 1, 1, 1)
            g = lambda c: pose.get(end + "_" + c, 0.0)
            place = rest + V(g("X"), g("Y"), g("Z")) * m
            free = X[carrier] + turn(R[carrier], place - self.pos[carrier])
            w = g("w")
            target = place * w + free * (1 - w)
            u, v = self.pos[b] - self.pos[a], rest - self.pos[b]
            lu, lv = np.linalg.norm(u), np.linalg.norm(v)
            d = target - X[a]
            n = np.clip(np.linalg.norm(d), abs(lu - lv) + .01, (lu + lv) * .998)
            d = d / np.linalg.norm(d)
            out = turn(R[carrier], pole)
            out = out - d * (out @ d)
            out = out / np.linalg.norm(out)
            c = np.clip((lu * lu + n * n - lv * lv) / (2 * lu * n), -1, 1)
            up = d * c + out * np.sqrt(1 - c * c)
            low = d * n - up * lu
            side = np.cross(u, v)                        # both bones turn about the axis in which the limb is bent at rest
            face = np.cross(up, low)
            ru = quaternion(frame(up, face) @ frame(u, side).T)
            rv = quaternion(frame(low, face) @ frame(v, side).T)
            r[self.at[a]], r[self.at[b]] = mul(conj(R[carrier]), ru), mul(conj(ru), rv)
            if end in self.at:
                i = self.at[end]
                x[i] = rest - self.pos[b]                # it is where the limb ends, even when the limb is too short
                hold = mul(R[carrier], r[i]) * (1 - w) + r[i] * w * np.sign(mul(R[carrier], r[i]) @ r[i] + 1e-9)
                r[i] = mul(conj(rv), hold / np.linalg.norm(hold))
        r[0], x[0], s[0] = root

    def world(self, r, x, s):
        """World positions and rotations, with the scale of the parents."""
        R, X, M = {}, {}, {}
        for i, n in enumerate(self.names):
            a = self.parent[n]
            R[n] = mul(R[a], r[i]) if a else r[i]
            X[n] = X[a] + M[a] @ x[i] if a else x[i]
            m = np.stack([turn(r[i], e) for e in np.eye(3)], 1) * s[i]
            M[n] = M[a] @ m if a else m
        return R, X

    def track(self, clip, loops, fps=30):
        length, at = clip
        n = max(2, int(round(length * fps)) + 1)
        times = np.linspace(0, length, n)
        r, x, s = (np.array(k) for k in zip(*[self.solve(at(t)) for t in times]))
        for joints, stiff, damp, gain, spread in self.springs:
            self.swing(joints, stiff, damp, gain, spread, times, r, x, s, loops)
        for i in range(1, n):
            r[i] *= np.where((r[i] * r[i - 1]).sum(1, keepdims=True) < 0, -1, 1)
        return times, r, x, s

    def swing(self, joints, stiff, damp, gain, spread, times, r, x, s, loops):
        """A damped spring behind the place where the chain is fixed; loops run until they repeat."""
        base = [self.world(r[i], x[i], s[i]) for i in range(len(times))]
        root, tip = joints[0], joints[-1]
        middle = np.array([X[tip] * .5 + X[root] * .5 for _, X in base])
        dt = times[1] - times[0]
        n = len(times)
        laps = 4 if loops else 1
        path_ = np.concatenate([middle[:-1]] * laps + [middle[-1:]]) if loops else np.concatenate([middle[:1]] * 3 + [middle])
        a = np.zeros_like(path_)
        a[1:-1] = (path_[2:] - 2 * path_[1:-1] + path_[:-2]) / dt ** 2
        if loops:
            a[0] = a[-1] = a[n - 1]
        state, speed, out = np.zeros((len(joints), 3)), np.zeros((len(joints), 3)), []
        for k in range(len(path_)):
            for _ in range(8):
                before = np.zeros(3)
                for j in range(len(joints)):
                    goal = -np.clip(a[k], -60, 60) * gain if j == 0 else before
                    speed[j] += (stiff * (goal / stiff - state[j]) - damp * speed[j]) * dt / 8 if j == 0 else (stiff * (before - state[j]) - damp * speed[j]) * dt / 8
                    state[j] += speed[j] * dt / 8
                    before = state[j]
            out.append(state.copy())
        out = np.array(out[-n:])
        for i in range(n):
            R = base[i][0]
            for j, name in enumerate(joints):
                k = self.at[name]
                up = turn(R[root], self.pos[tip] - self.pos[root])
                push = out[i][j] * spread * 60 / max(np.linalg.norm(up), .05) / 10
                axis = turn(conj(R[self.parent[name]]), np.cross(up / np.linalg.norm(up), push))
                angle = np.linalg.norm(axis)
                if angle > 1e-6:
                    deg = np.radians(45 * np.tanh(angle / 45))
                    r[i, k] = mul(np.array([*(axis / angle * np.sin(deg / 2)), np.cos(deg / 2)]), r[i, k])

    def animation(self, name):
        g = self.g
        times, r, x, s = self.tracks[name]
        clock, ends = (g.add(f4(t), "SCALAR", None, True) for t in (times, times[[0, -1]]))
        samplers, channels = [], []
        for j, joint in enumerate(self.names):
            rest = self.pos[joint] - (self.pos[self.parent[joint]] if self.parent[joint] else 0)
            moves, scales = (any(np.abs(c[k][:, j] - v).max() > 1e-5 for c in self.tracks.values()) for k, v in ((2, rest), (3, 1)))
            for values, kind, path_, needed in ((r, "VEC4", "rotation", True), (x, "VEC3", "translation", moves), (s, "VEC3", "scale", scales)):
                if needed:                               # every clip has the same tracks, so that blending leaves nothing behind
                    d = values[:, j]
                    still = np.abs(d - d[0]).max() < 1e-5
                    samplers.append(dict(input=ends if still else clock, output=g.add(f4((d[[0, -1]] if still else d) * (self.size if kind == "VEC3" and path_ == "translation" else 1)), kind), interpolation="LINEAR"))
                    channels.append(dict(sampler=len(samplers) - 1, target=dict(node=j, path=path_)))
        return dict(name=name, samplers=samplers, channels=channels)

    # --- all together -----------------------------------------------------------------------------

    def write(self, folder, out=OUT):
        folder = os.path.join(out, folder)
        os.makedirs(folder, exist_ok=True)
        g, solid = self.g, union(*self.solid)
        for p in self.parts:
            self.write_part(p, getattr(p, "around", None) or solid)
        for m in self.materials:
            for k, v in self.extra.get(m["name"], {}).items():
                m[k] = v if k == "alphaMode" or not isinstance(v, str) else self.texture(v)
            color = self.extra.get(m["name"], {}).get("color")
            if color:
                m["pbrMetallicRoughness"]["baseColorTexture"] = m.pop("color")
        for i in self.images:                            # the eyes are the only texture of the creature itself
            if i["uri"] == "eye_color.png":
                i["uri"] = "%s_eye.png" % self.name
        inverse = np.tile(np.eye(4), (len(self.names), 1, 1))
        inverse[:, 3, :3] = [-self.pos[n] * self.size for n in self.names]
        skin = dict(name=self.name, skeleton=0, joints=list(range(len(self.names))), inverseBindMatrices=g.add(f4(inverse.reshape(-1, 16)), "MAT4"))
        self.tracks = {k: self.track(*c) for k, c in self.clips.items()}
        animations = [self.animation(k) for k in self.clips]
        nodes = self.nodes
        for group, inside in self.groups.items():
            find = lambda n: next(i for i in range(len(nodes) - 1, -1, -1) if nodes[i]["name"] == n)
            nodes.append(dict(name=group, children=[find(n) for n in inside]))
        inner = {c for n in nodes[len(self.names):] for c in n.get("children", [])}
        nodes.append(dict(name=self.name, children=[0] + [i for i in range(len(self.names), len(nodes)) if i not in inner]))
        doc = dict(asset=dict(version="2.0", generator="games/shared/assets-src/creatures", copyright="jMonkeyEngine showcase games, BSD-3-Clause"),
                   scene=0, scenes=[dict(name=self.name, nodes=[len(nodes) - 1])], nodes=nodes, meshes=self.meshes, skins=[skin], materials=self.materials,
                   images=self.images, textures=self.textures, samplers=[dict(magFilter=9729, minFilter=9987, wrapS=10497, wrapT=10497)], animations=animations,
                   accessors=g.accessors, bufferViews=g.views, buffers=[dict(uri=self.name + ".bin", byteLength=len(g.bin))])
        with open(os.path.join(folder, self.name + ".bin"), "wb") as f:
            f.write(g.bin)
        with open(os.path.join(folder, self.name + ".gltf"), "w") as f:
            json.dump(doc, f, separators=(",", ":"))
        for file, image in self.files.items():
            textures.save(os.path.join(folder, file), image)
        print("%-10s %6d triangles %8d bytes  height %.2f" % (self.name, self.triangles, len(g.bin), self.high[1]), flush=True)
        return dict(name=self.name, title=self.title, model="Models/Creatures/%s/%s.gltf" % (os.path.basename(folder), self.name), height=round(float(self.high[1]), 3), radius=self.radius,
                    kartScale=1, vineDistance=0, color="#ffffff", clipSpeed=1, **self.facts)


def quaternion(m):
    return Rotation.from_matrix(m).as_quat()


def ramp(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def sides(**kw):
    """A pose in which "_S_" in a key stands for both sides."""
    out = {}
    for k, v in kw.items():
        if "_S_" in k:
            out[k.replace("_S_", "_L_")] = out[k.replace("_S_", "_R_")] = v
    out.update({k: v for k, v in kw.items() if "_S_" not in k})
    return out
