"""Builds what the cast holds and wears for the special abilities: python props.py [--out directory] [name ...].

Output: Models/Monkey/Props/<Name>.gltf, and props.json, which says where each prop goes on each character. Sizes are
Jaime's. Props that move by themselves have animations named like the end of the ability's clip.
"""
import argparse
import json
import multiprocessing
import os
import numpy as np
import abilities
import textures
from anim import adjusted, conj, mul, quat, solve, turn, world
from build import HERE, MATERIALS, Export, box_uv, f4, linear
from cast import CAST
from rig import JAIME, NAMES
from sdf import *
from shapes import HEAD, mix, rgb, smoothstep, spline

sin, cos, pi = np.sin, np.cos, np.pi
STILL = np.array((0, 0, 0, 1.0))

# materials that only props have; the last value is the light they give off
MATERIALS.update({"Glow": (.6, 0, None, 1), "Lantern": (.7, 0, None, 1), "Leaf": (.75, 0, None, 1), "Rubber": (.30, 0, None, 1), "Lacquer": (.34, 0, None, 1), "Rope": (.85, 0, "cloth", 12)})
LIGHT = {"Glow": (1.0, .62, .16), "Lantern": (.85, .30, .06)}


class Prop(Export):
    """Rigid parts on a few nodes, each with its own movement."""

    def __init__(self):
        self.size_of = 1

        class Plain:
            size = 1
        super().__init__(Plain, "../")
        self.clips = {}
        self.fields = []
        self.parts_ = []

    def node(self, name, parent=None, at=(0, 0, 0)):
        self.nodes.append(dict(name=name, translation=[float(c) for c in at]))
        if parent:
            self.at(parent).setdefault("children", []).append(len(self.nodes) - 1)
        return name

    def at(self, name):
        return next(n for n in self.nodes if n["name"] == name)

    def add(self, name, material, shape, color, node=None, step=.003, triangles=1200, box=((-.7, -.7, -.7), (.7, .7, .7)), shade=.35, ao=True, uv=None):
        """color is a hex string or a function of points and normals. A shape is a field or a finished mesh."""
        if callable(shape):
            v, t, n = mesh(shape, *tight_box(shape, *box), step, triangles)
            if ao:
                self.fields.append((shape, node))
        else:
            v, t, n = shape
        self.parts_.append((name, material, v, t, n, color, node, shade, ao, uv))

    def clip(self, name, length, **moves):
        """moves: node -> function of time that returns (turn, scale), or (turn, scale, position)."""
        self.clips[name] = length, moves

    def write(self, out, name):
        for part, material, v, t, n, color, node, shade, ao, own in self.parts_:
            near = [f for f, k in self.fields if k == node]
            open_ = np.clip(occlusion(union(*near), v, n, .05), shade, 1) if near and ao else np.ones(len(v))
            c = color(v, n) if callable(color) else np.tile(rgb(color), (len(v), 1))
            src, t, uv = box_uv(v, t, n, MATERIALS[material][3]) if own is None else (np.arange(len(v)), t, own)
            rgba = np.concatenate([linear(np.clip(c, 0, 1)) * open_[:, None], np.ones((len(v), 1))], 1)[src]
            g = self.g
            a = dict(POSITION=g.add(f4(v[src]), "VEC3", 34962, True), NORMAL=g.add(f4(n[src]), "VEC3", 34962), TEXCOORD_0=g.add(f4(uv), "VEC2", 34962),
                     COLOR_0=g.add(f4(rgba), "VEC4", 34962))
            self.meshes.append(dict(name=part, primitives=[dict(attributes=a, indices=g.add(t.astype("<u2").ravel(), "SCALAR", 34963), material=self.material(material))]))
            assert len(src) < 65536
            self.nodes.append(dict(name=part, mesh=len(self.meshes) - 1))
            if node:
                self.at(node).setdefault("children", []).append(len(self.nodes) - 1)
            self.triangles += len(t)
        for m in self.materials:
            if m["name"] in LIGHT:
                m["emissiveFactor"] = LIGHT[m["name"]]
            if m["name"] == "Leaf":            # the veins are in textures, which stay calm in the distance
                m["pbrMetallicRoughness"]["baseColorTexture"] = self.texture("../leaf_color.png")
                m.update(emissiveTexture=self.texture("../leaf_light.png"), emissiveFactor=[1, 1, 1])
        children = {c for n in self.nodes for c in n.get("children", [])}
        self.nodes.append(dict(name=name, children=[i for i in range(len(self.nodes)) if i not in children]))
        doc = dict(asset=dict(version="2.0", generator="games/shared/assets-src/monkey/props.py", copyright="jMonkeyEngine showcase games, BSD-3-Clause"),
                   scene=0, scenes=[dict(name=name, nodes=[len(self.nodes) - 1])], nodes=self.nodes, meshes=self.meshes, materials=self.materials,
                   samplers=[dict(magFilter=9729, minFilter=9987, wrapS=10497, wrapT=10497)])
        if self.textures:
            doc.update(images=self.images, textures=self.textures)
        if self.clips:
            doc["animations"] = [self.animation(k, *c) for k, c in self.clips.items()]
        doc.update(accessors=self.g.accessors, bufferViews=self.g.views, buffers=[dict(uri=name + ".bin", byteLength=len(self.g.bin))])
        with open(os.path.join(out, name + ".bin"), "wb") as f:
            f.write(self.g.bin)
        with open(os.path.join(out, name + ".gltf"), "w") as f:
            json.dump(doc, f, separators=(",", ":"))
        print("%-14s %6d triangles %8d bytes" % (name, self.triangles, len(self.g.bin)), flush=True)

    def animation(self, name, length, moves):
        g = self.g
        times = np.linspace(0, length, max(2, int(round(length * 30)) + 1))
        clock = g.add(f4(times), "SCALAR", None, True)
        samplers, channels = [], []
        for node, f in moves.items():
            i = next(k for k, n in enumerate(self.nodes) if n["name"] == node)
            keys = [f(t) for t in times]
            q = np.array([k[0] for k in keys])
            for j in range(1, len(q)):
                q[j] *= 1 if q[j] @ q[j - 1] >= 0 else -1
            s = np.array([np.broadcast_to(k[1], 3) for k in keys], float)
            for kind, values, path in (("VEC4", q, "rotation"), ("VEC3", s, "scale")):
                samplers.append(dict(input=clock, output=g.add(f4(values), kind), interpolation="LINEAR"))
                channels.append(dict(sampler=len(samplers) - 1, target=dict(node=i, path=path)))
            if len(keys[0]) > 2:
                samplers.append(dict(input=clock, output=g.add(f4([k[2] for k in keys]), "VEC3"), interpolation="LINEAR"))
                channels.append(dict(sampler=len(samplers) - 1, target=dict(node=i, path="translation")))
        return dict(name=name, samplers=samplers, channels=channels)


def ease(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def pop(t):
    """0 to 1 with a little too much on the way."""
    t = np.clip(t, 0, 1)
    return 1 + 2.7 * (t - 1) ** 3 + 1.7 * (t - 1) ** 2


# --- the leaf wings: three leaves on each side, sewn with light ---------------------------------------
def leaf_wings():
    p = Prop()
    leaves = (("Upper", (.50, .33, -.07), .098, (0, .05, -.05)), ("Middle", (.49, .05, -.09), .082, (0, .03, -.05)), ("Lower", (.33, -.20, -.07), .070, (0, -.01, -.045)))
    for s, m in (("L", 1), ("R", -1)):
        p.node("Wing" + s, None, (m * .035, .045, -.115))
        for name, tip, width, bend in leaves:
            node = p.node(name + s, "Wing" + s)
            k = V(m, 1, 1)
            mid = V(*tip) / 2 + V(*bend)
            c = spline([(0, 0, 0), tuple(mid * k), tuple(V(*tip) * k)], 14)
            u = np.linspace(0, 1, len(c))
            w = .010 + width * np.sin(pi * np.clip(u, .0, 1) ** .72) ** .8
            w[-1] = .004
            normal = V(0, .12, -1)
            lobes = 1 + .05 * np.abs(sin(u * 9 * pi))
            blade = ribbon(c, normal, w * lobes, .0022, 12, lambda a, x: -.20 * width * np.abs(x) ** 1.5 + .0025 * sin(a * 34 - np.abs(x) * 5) * np.abs(x))

            xs = np.concatenate([np.linspace(-1, 1, 12), np.ones(3), np.linspace(1, -1, 12), -np.ones(3)])
            along = np.concatenate([[0], u, [1]])
            uv = np.stack([np.tile(xs * .5 + .5, len(along)), np.repeat(along, len(xs))], 1)
            p.add(name + "Leaf" + s, "Leaf", blade, "#ffffff", node, ao=False, uv=uv)
            # a firefly sits at the tip
            p.add(name + "Light" + s, "Glow", sphere(c[-1], .012), "#ffe9a8", node, .003, 200, ao=False)

    beat = {"Upper": (0, 1.0), "Middle": (.10, .9), "Lower": (.20, .75)}

    def wing(m, angle, scale=lambda t: 1.0, lift=0.0):
        return lambda t: (mul(quat((0, 1, 0), m * angle(t)), quat((0, 0, 1), m * lift)), max(scale(t), .02))

    def leaf(m, angle, spread=lambda t: 0.0):
        return lambda t: (mul(quat((0, 1, 0), m * angle(t)), quat((0, 0, 1), m * spread(t))), 1.0)
    fan = {"Upper": 1, "Middle": 0, "Lower": -1}

    def moves(root, bend, scale=lambda t: 1.0, spread=lambda t: 0.0):
        out = {}
        for s, m in (("L", 1), ("R", -1)):
            out["Wing" + s] = wing(m, root, scale)
            for name in beat:
                lag, size = beat[name]
                out[name + s] = leaf(m, lambda t, lag=lag, size=size: bend(t, lag) * size, lambda t, k=fan[name]: k * spread(t))
        return out
    flap = lambda t: 8 + 38 * cos(2 * pi * t / .5)
    p.clip("Flap", .5, **moves(flap, lambda t, lag: 13 * cos(2 * pi * (t / .5 - lag - .18))))
    glide = lambda t: 13 + 2.5 * sin(2 * pi * t / 2)
    p.clip("Glide", 2.0, **moves(glide, lambda t, lag: 2.5 * sin(2 * pi * (t / 2 * 3 - lag)), spread=lambda t: 3 + 2 * sin(2 * pi * t)))
    p.clip("Start", .35, **moves(lambda t: 80 - (80 - flap(0)) * ease(t / .33), lambda t, lag: (1 - ease(t / .35)) * 25 + ease(t / .35) * 13 * cos(2 * pi * (-lag - .18)), lambda t: pop(t / .30), lambda t: -28 * (1 - ease(t / .33))))
    p.clip("End", .25, **moves(lambda t: glide(0) + (80 - glide(0)) * ease(t / .22), lambda t, lag: 20 * ease(t / .25), lambda t: 1 - .97 * ease((t - .05) / .20), lambda t: 3 - 31 * ease(t / .2)))
    p.clip("Loop", 3.5, **moves(lambda t: 16 + 5 * sin(2 * pi * t / .5), lambda t, lag: 6 * sin(2 * pi * (t / .5 - lag)), spread=lambda t: 2 + 2 * sin(2 * pi * t / 1.75)))
    return p


# --- the acorn copter --------------------------------------------------------------------------------
def rotor(p, parent, base):
    """Two winged maple seeds on a hub. The blades sit on the node Rotor, which the game spins about Y."""
    p.node("Rotor", parent, base)
    for i, a in enumerate((0, 180)):
        m = rot(y=a)
        c = spline([tuple(m @ V(*q)) for q in ((.015, .0, 0), (.10, .012, .012), (.21, .022, .010), (.31, .018, -.014))], 9)
        u = np.linspace(0, 1, len(c))
        w = .012 + .044 * np.sin(pi * np.clip(u * .93, 0, 1) ** 1.25) ** .7
        blade = ribbon(c, m @ V(0, 1, .28), w, .0020, 9, lambda q, x: .0020 * sin(x * 11 + q * 9))
        p.add("Blade%d" % i, "Cloth", blade, lambda v, n: mix(np.tile(rgb("#e9c98a"), (len(v), 1)), rgb("#b9763a"), smoothstep(.05, .30, np.hypot(v[:, 0], v[:, 2])) * (.55 + .45 * sin(v[:, 0] * 170 + v[:, 2] * 90) ** 2)), "Rotor", ao=False)
    seeds = union(*[ellipsoid(rot(y=a) @ V(.040, .002, 0), (.032, .017, .021)) for a in (0, 180)], cylinder((0, -.016, 0), (0, .022, 0), .013, .009, .003))
    p.add("Seeds", "Wood", seeds, "#8a5a2c", "Rotor", .0028, 900)


def acorn_rotor():
    p = Prop()
    p.add("Stick", "Wood", path([(0, -.055, 0), (.003, .10, .002), (-.002, .26, 0)], [.0095, .0085, .0070]), "#6d4524", None, .0026, 500)
    rotor(p, None, (0, .275, 0))
    return p


def acorn_cap():
    """Pip's cap in Jaime's size, with the rotor on its stem."""
    p = Prop()
    pip = CAST["Pip"]()
    cap = next(c for c in pip.clothes if c.name == "Cap")
    f = placed(cap.shape, pip.J["head"], (0, 0, 0), 1 / pip.rig.head)
    p.add("Cap", "Wood", f, lambda v, n: cap.paint(pip.J["head"] + v * pip.rig.head, n), None, .0036, 4500)
    rotor(p, None, (.022, .478, -.050))
    return p


# --- the nose balloon --------------------------------------------------------------------------------
def nose_balloon():
    p = Prop()
    p.node("Balloon")
    skin = rgb("#d9886a")
    r = .235
    c = V(0, .015, .045 + r)
    shape = smooth(.035, ellipsoid(c, (r, r * .97, r)), ellipsoid(c + (0, -.06, .10), (r * .80, r * .70, r * .66)), cone((0, 0, -.035), (0, .003, .06), .034, .055))
    holes = both(ellipsoid(c + (.062, -.150, .172), (.026, .030, .020), rot(x=35)))

    def paint(v, n):
        tone = np.tile(skin, (len(v), 1))
        tone = mix(tone, rgb("#f0a888"), smoothstep(-.1, .9, n[:, 1]) * .55)
        tone = mix(tone, rgb("#c25f4c"), smoothstep(.1, .33, v[:, 2]) * .35)
        return mix(tone, rgb("#6b2b24"), smoothstep(.008, -.002, evaluate(holes, v)))
    p.add("Nose", "Rubber", cut(shape, holes, k=.012), paint, "Balloon", .0060, 4000, ao=False)
    squeeze = lambda a: V(1 + .5 * a, 1 - a, 1 + .5 * a)
    p.clip("Start", .40, Balloon=lambda t: (STILL, .04 + .16 * ease(t / .15) + .80 * pop((t - .15) / .25)))
    p.clip("Loop", 1.6, Balloon=lambda t: (quat((1, 0, 0), 5 * sin(2 * pi * t / 1.6)), squeeze(.035 * sin(4 * pi * t / 1.6))))
    p.clip("Jet", .50, Balloon=lambda t: (mul(quat((0, 0, 1), 16 * sin(t * 75) * (1 - t / .5)), quat((1, 0, 0), 12 * sin(t * 93) * (1 - t / .5))), (1 - .97 * ease(t / .46)) * squeeze(.12 * sin(t * 80) * (1 - t / .5))))
    p.clip("End", .25, Balloon=lambda t: (STILL, 1 - .97 * ease(t / .25)))
    return p


# --- things in the hand: the handle goes through the origin, as the hand has it when the tool does its work ------
def hammer():
    p = Prop()
    p.add("Handle", "Wood", smooth(.008, cone((0, -.012, -.055), (0, .012, .165), .0125, .0100), ellipsoid((0, -.012, -.058), (.016, .016, .013))), "#a8713c", None, .0028, 700)
    y, z = .015, .172
    head = smooth(.006, cylinder((0, y - .062, z), (0, y - .030, z), .031, .029, .006), box((0, y, z), (.021, .036, .021), .006), cone((0, y + .030, z), (0, y + .068, z - .012), .019, .008))
    p.add("Head", "Metal", head, "#9aa4b5", None, .0026, 1300)
    p.add("Bands", "Cloth", union(ring((0, y - .034, z), (0, 1, 0), .030, .0045), ring((0, .000, .055), (0, .1, 1), .0125, .0035), ring((0, -.004, .035), (0, .1, 1), .0125, .0035)), "#2f9c95", None, .0022, 900)
    return p


def wrench():
    p = Prop()
    z = .165
    jaw = cut(rounded(.004, lambda q: np.linalg.norm(q[:, 1:] - (0, z), axis=1) - .044, lambda q: np.abs(q[:, 0]) - .0105), box((0, .020, z + .024), (.03, .017, .036), .003, rot(x=-30)), k=.003)
    end = cut(rounded(.004, lambda q: np.linalg.norm(q[:, 1:] - (0, -.085), axis=1) - .028, lambda q: np.abs(q[:, 0]) - .009), cylinder((-.03, 0, -.085), (.03, 0, -.085), .014, None, .001), k=.002)
    p.add("Wrench", "Metal", smooth(.010, jaw, end, box((0, 0, .040), (.0065, .0125, .115), .005)), "#c3c9d4", None, .0025, 2200)
    p.add("Wrap", "Cloth", box((0, 0, .000), (.0090, .0150, .040), .006), "#2f9c95", None, .0025, 500)
    return p


def hook():
    """Three prongs; the rope is tied to the ring at the origin, and the hook flies towards +Z."""
    p = Prop()
    prongs = [path([tuple(rot(z=a) @ V(*q)) for q in ((0, .000, .115), (0, .030, .128), (0, .060, .108), (0, .070, .070), (0, .062, .045))], [.011, .0105, .010, .0085, .0025]) for a in (0, 120, 240)]
    p.add("Hook", "Metal", smooth(.006, cylinder((0, 0, .018), (0, 0, .120), .010, .013, .003), *prongs, ring((0, 0, 0), (1, 0, 0), .017, .0055)), "#d8a53f", None, .0026, 2600)
    p.add("Knot", "Rope", union(ring((0, 0, .030), (0, 0, 1), .012, .006), ring((0, 0, .041), (0, .1, 1), .012, .006)), "#c9a873", None, .0024, 700)
    return p


def rope():
    """One metre along +Z. Stretching Z leaves the thickness alone."""
    p = Prop()
    a = np.linspace(0, 2 * pi, 13)
    z = np.linspace(0, 1, 41)
    r = .0095 + .0017 * cos(3 * (a[None] - z[:, None] * 2 * pi * 5))
    grid = np.stack([r * cos(a)[None], r * sin(a)[None], np.repeat(z[:, None], 13, 1)], -1)
    v, t, n = grid_mesh(grid[:, :-1], wrap_v=True)
    if ((v * (1, 1, 0)) * n).sum() < 0:
        t, n = t[:, [0, 2, 1]], -n
    p.add("Rope", "Rope", (v, t, n), lambda q, m: mix(np.tile(rgb("#a98452"), (len(q), 1)), rgb("#dcc08c"), smoothstep(.0080, .0110, np.hypot(q[:, 0], q[:, 1]))), None, ao=False)
    return p


def top_hat():
    """The Baron's hat with an open inside, in head space like the masks."""
    p = Prop()
    baron = CAST["BaronMandrill"]()
    get = lambda n: placed(next(c for c in baron.clothes if c.name == n).shape, baron.J["head"], (0, 0, 0), 1 / baron.rig.head)
    base, tip = V(.010, 1.085, -.020) - HEAD, V(.060, 1.345, -.040) - HEAD
    d = (tip - base) / np.linalg.norm(tip - base)
    inside = cylinder(base - d * .05, tip - d * .022, .098, .122, .004)
    p.add("OpenHat", "Cloth", cut(get("Hat"), inside, k=.003), lambda v, n: mix(np.tile(rgb("#5a2c6c"), (len(v), 1)), rgb("#c2324a"), smoothstep(.004, -.001, evaluate(inside, v) - .001)), None, .0038, 6500)
    p.add("OpenHatBand", "Cloth", get("HatBand"), baron.red, None, .0034, 1400)
    return p


def cane():
    """The Baron's walking stick: black lacquer, a golden mandrill for a knob. The palm is at the origin, the tip on the ground."""
    p = Prop()
    p.add("Stick", "Lacquer", lambda q: cone((0, .02, 0), (0, -.375, 0), .0125, .0085)(q) - .0006 * sin(q[:, 1] * 160), "#241a2b", None, .0030, 700)
    p.add("Tip", "Metal", smooth(.002, cylinder((0, -.393, 0), (0, -.360, 0), .0115, .0105, .003), ring((0, .022, 0), (0, 1, 0), .0125, .0055)), "#e8c25a", None, .0026, 500)
    head = smooth(.006, ellipsoid((0, .052, 0), (.026, .028, .027)), ellipsoid((0, .044, .030), (.015, .012, .022)), both(ellipsoid((.012, .062, .020), (.012, .005, .010))), both(ellipsoid((.027, .054, -.004), (.006, .012, .008))))
    p.add("Knob", "Metal", cut(head, both(sphere((.0095, .053, .0285), .0045)), k=.002), "#e8b84a", None, .0022, 1600)
    return p


def sack():
    """Slung over the right shoulder, in chest space; the neck of the sack is at the hand."""
    p = Prop()
    neck, c = V(-.075, .150, .075), V(-.050, -.030, -.255)
    body = smooth(.05, ellipsoid(c, (.130, .150, .115), rot(x=-14)), ellipsoid(c + (.02, -.045, -.01), (.120, .105, .115)), cone(c + (-.008, .12, .045), neck + (0, .030, -.115), .055, .024))
    tail = path([tuple(neck + (0, .030, -.115)), tuple(neck + (0, .042, -.055)), tuple(neck + (0, .010, .010)), tuple(neck + (.004, -.030, .028))], [.022, .018, .019, .030])

    def folds(q):
        r = q - c
        a = np.arctan2(r[:, 0], r[:, 2])
        return smooth(.02, body, tail)(q) + .0035 * sin(a * 13) * smoothstep(-.02, .12, r[:, 1])
    p.add("Bag", "Cloth", folds, lambda v, n: mix(np.tile(rgb("#b08d57"), (len(v), 1)), rgb("#8b6b3e"), smoothstep(.2, -.9, n[:, 1]) * .7), None, .0042, 4500)
    patch = lambda q: rounded(.002, lambda x: np.abs(folds(x)) - .0045, lambda x: np.abs((x - c - (.045, -.02, 0)) @ V(.8, .6, 0)) - .036, lambda x: np.abs((x - c - (.045, -.02, 0)) @ V(-.6, .8, 0)) - .032, lambda x: x[:, 2] - c[2])(q)
    p.add("Patch", "Cloth", patch, "#5a3f8c", None, .0034, 700)
    tie = lambda q: np.hypot(folds(q) - .004, (q - neck - (0, .036, -.090)) @ V(0, .2, .98)) - .0065
    p.add("BagTie", "Leather", intersect(tie, sphere(neck + (0, .036, -.090), .06)), "#6b4a2a", None, .0028, 600)
    return p


# --- gadgets that stand in the world ------------------------------------------------------------------
def spring():
    p = Prop()
    p.add("Foot", "Wood", cylinder((0, 0, 0), (0, .035, 0), .165, .150, .010), "#8a5a34", None, .004, 900)
    p.node("Coil", None, (0, .035, 0))
    a = np.linspace(0, 2 * pi * 4, 81)
    coil = path([(.090 * cos(q), .012 + .150 * q / a[-1], .090 * sin(q)) for q in a], [.0105] * 81)
    p.add("Wire", "Metal", coil, "#d8a53f", "Coil", .0036, 5000)
    p.node("Plate", None, (0, .205, 0))
    p.add("Pad", "Cloth", smooth(.01, cylinder((0, 0, 0), (0, .028, 0), .150, .160, .012), ellipsoid((0, .028, 0), (.13, .014, .13))), "#d9493a", "Plate", .004, 1500)
    p.add("Ring", "Cloth", ring((0, .038, 0), (0, 1, 0), .085, .016, .5), "#ffe08a", "Plate", .0030, 1200)
    p.clip("Bounce", .45, Coil=lambda t: (STILL, (1, 1 - .62 * _boing(t), 1)), Plate=lambda t: (STILL, 1, (0, .035 + .170 * (1 - .62 * _boing(t)), 0)))
    return p


def _boing(t):
    return ease(t / .07) if t < .07 else np.exp(-9 * (t - .07)) * cos((t - .07) * 34) * ease((.45 - t) / .1)


def fan():
    p = Prop()
    c = V(0, .275, 0)
    p.add("Frame", "Wood", smooth(.012, cylinder((0, 0, 0), (0, .03, 0), .130, .115, .008), cone((0, .02, -.035), (0, .255, -.045), .022, .017)), "#8a5a34", None, .004, 1300)
    guard = union(*[ring(c + (0, 0, z), (0, 0, 1), .195, .0085) for z in (-.022, .040)], *[cone(c + (.195 * cos(a), .195 * sin(a), -.022), c + (.195 * cos(a), .195 * sin(a), .040), .007, .007) for a in np.arange(8) * pi / 4],
                  *[cone(c + (.195 * cos(a), .195 * sin(a), -.022), c + (0, 0, -.045), .0055, .0055) for a in np.arange(4) * pi / 2 + pi / 4], ellipsoid(c + (0, 0, -.045), (.040, .040, .032)))
    p.add("Guard", "Metal", guard, "#2f9c95", None, .0040, 5000)
    p.node("Blades", None, tuple(c))
    blades = []
    for i in range(4):
        m = rot(z=90 * i)
        k = spline([tuple(m @ V(*q)) for q in ((.012, 0, .012), (.08, .014, .014), (.170, .010, .012))], 6)
        u = np.linspace(0, 1, len(k))
        blades.append(ribbon(k, m @ V(0, .55, 1), .018 + .036 * np.sin(pi * np.clip(u * .85, 0, 1)) ** .8, .0030, 7))
    p.add("Leaves", "Cloth", join(*blades), "#8fbf46", "Blades", ao=False)
    p.add("Hub", "Metal", ellipsoid((0, 0, .012), (.026, .026, .022)), "#d8a53f", "Blades", .0028, 500)
    return p


def magnet():
    p = Prop()
    pts = [(.075, .315, 0), (.075, .215, 0), *[(.075 * cos(a), .215 - .080 * sin(a), 0) for a in np.linspace(.2, pi - .2, 9)], (-.075, .215, 0), (-.075, .315, 0)]
    bow = path(pts, [.030] * len(pts))
    p.add("Horseshoe", "Lacquer", intersect(bow, below(.264)), "#d9493a", None, .0034, 2600)
    p.add("Poles", "Metal", union(*[cylinder((x, .262, 0), (x, .322, 0), .0305, None, .003) for x in (.075, -.075)]), "#e9edf2", None, .0030, 900)
    p.add("Stand", "Wood", smooth(.010, cylinder((0, 0, 0), (0, .032, 0), .130, .115, .008), cone((0, .02, 0), (0, .110, 0), .028, .034)), "#8a5a34", None, .004, 1200)
    p.add("Sparks", "Glow", union(*[path([(x, .335, z), (x + .012, .352, z + .006), (x - .008, .366, z - .004), (x + .006, .388, z)], [.005, .0045, .004, .0015]) for x, z in ((.075, .01), (-.075, -.01), (.0, .0))]), "#ffe9a8", None, .0024, 700, ao=False)
    return p


def kart_lantern():
    """Hangs from the hook at the origin. The paper is its own material, Lantern, so that a game can dim it."""
    p = Prop()
    p.node("Swing")
    c = V(0, -.110, 0)
    p.add("Hook", "Metal", path([(.0, .012, .0), (.012, .004, 0), (.010, -.014, 0), (0, -.024, 0), (0, -.045, 0)], [.0035, .0042, .0042, .0040, .0040]), "#d8a53f", "Swing", .0018, 500)
    ribs = lambda q: ellipsoid(c, (.066, .062, .066))(q) + .0028 * np.abs(sin((q[:, 1] - c[1]) * pi / .0165)) - .001
    p.add("Paper", "Lantern", intersect(ribs, lambda q: np.abs(q[:, 1] - c[1]) - .053), lambda v, n: mix(np.tile(rgb("#ffb347"), (len(v), 1)), rgb("#ff7a2e"), smoothstep(.02, .055, np.abs(v[:, 1] - c[1]))), "Swing", .0024, 3500, ao=False)
    rims = union(cylinder(c + (0, .049, 0), c + (0, .062, 0), .036, .030, .003), cylinder(c - (0, .060, 0), c - (0, .049, 0), .028, .034, .003))
    p.add("Rims", "Wood", rims, "#7a2f22", "Swing", .0022, 900)
    tassel = lambda q: cone(c - (0, .060, 0), c - (0, .125, 0), .007, .014)(q) + .0018 * sin(np.arctan2(q[:, 0], q[:, 2]) * 9)
    p.add("Tassel", "Cloth", union(tassel, sphere(c - (0, .066, 0), .0105)), "#d9493a", "Swing", .0022, 800)
    p.clip("Swing", 1.4, Swing=lambda t: (mul(quat((1, 0, 0), 11 * sin(2 * pi * t / 1.4)), quat((0, 0, 1), 5 * sin(2 * pi * t / 1.4 + 1))), 1.0))
    return p


# --- festival masks: carved faces of the friends that fit over Jaime's -------------------------------
def mask(name):
    def build():
        p = Prop()
        him, jaime = CAST[name](), CAST["Jaime"]()
        his = lambda f: placed(f, him.J["head"], (0, 0, 0), 1 / him.rig.head)
        own = lambda f: placed(f, jaime.J["head"], (0, 0, 0))
        nose = him.nose_shape()[0]
        face = smooth(.010, his(him.face), placed(nose, HEAD, (0, 0, 0)))
        hair = his(him.fur_head)
        wearer = smooth(.02, own(jaime.face), own(jaime.fur_body))
        front = union(face, inflate(hair, .002))
        full = smooth(.012, front, inflate(own(jaime.face), .012))
        ex, ey, ez = V(*jaime.eye) - HEAD
        openings = both(ellipsoid((ex, ey, ez + .06), (.041, .040, .14)))
        edge = lambda q: .026 - .22 * np.maximum(np.abs(q[:, 0]) - .12, 0) - q[:, 2]
        shape = cut(intersect(full, edge, lambda q: -.005 - q[:, 1]), inflate(wearer, .003), openings, k=.004)
        painted = lambda v: him.J["head"] + v * him.rig.head

        def paint(v, n):
            q = painted(v)
            skin = him.paint_face(q, n)
            fur = him.paint_head(q, n)
            # bold strokes like a brush instead of single hairs
            tone = mix(skin, fur, smoothstep(-.003, .003, evaluate(face, v) - evaluate(hair, v)))
            grey = tone.mean(1, keepdims=True)
            tone = np.clip(grey + (tone - grey) * 1.30, 0, 1) * 1.04
            return tone
        p.add("Mask", "Lacquer", shape, paint, None, .0027, 14000, ((-.33, -.1, -.1), (.33, .5, .36)), .45)
        rims = lambda q: np.hypot(openings(q), full(q)) - .0058
        p.add("Rims", "Lacquer", intersect(rims, lambda q: -q[:, 2] + .05), "#d8a53f", None, .0024, 2600, ((-.2, .05, .0), (.2, .35, .3)), ao=False)
        knots = both(ellipsoid((.172, .155, .045), (.016, .016, .012)))
        tails = [ribbon(spline([(m * .175, .152, .045), (m * .200, .085, .020), (m * .188, .010, .025), (m * .204, -.060, .005)], 6), V(m, 0, .2), np.linspace(.010, .016, 19), .0016, 6) for m in (1, -1)]
        p.add("Knots", "Cloth", knots, "#d9493a", None, .0030, 500)
        p.add("Ribbons", "Cloth", join(*tails), "#d9493a", None, ao=False)
        return p
    return build


MASKS = [n for n in CAST if n != "Jaime"]
PROPS = {"LeafWings": leaf_wings, "AcornRotor": acorn_rotor, "AcornCap": acorn_cap, "NoseBalloon": nose_balloon, "Hammer": hammer, "Wrench": wrench, "Hook": hook, "Rope": rope,
         "TopHat": top_hat, "Cane": cane, "Sack": sack, "Spring": spring, "Fan": fan, "Magnet": magnet, "KartLantern": kart_lantern, **{"Mask" + n: mask(n) for n in MASKS}}


# --- where props go -----------------------------------------------------------------------------------
def place(joint, position, rotation=STILL, scale=1.0):
    return dict(joint=joint, position=[round(float(c), 4) for c in position], rotation=[round(float(c), 5) for c in rotation], scale=round(float(scale), 4))


def posed(m, clip, t):
    own = m.clips()
    pose = own[clip][1](t) if clip in own else adjusted(abilities.clips(m.name)[clip][1](t), {} if clip.startswith("Kart_") else m.posture())
    q, hips = solve(pose, m.rig, m.kart_scale * m.size)
    return world(dict(zip(NAMES, q)), hips, m.rig)


def palm(rig, s):
    m = 1 if s == "L" else -1
    middle = (rig.pos["fingers1_" + s] - rig.pos["hand_" + s]) * .95
    return middle + V(-m * .015, -.012, .004) * rig.hand


def held(m, s, clip, t, tilt=STILL):
    """In the palm, and upright at a moment of a clip."""
    r, _ = posed(m, clip, t)
    return place("hand_" + s, palm(m.rig, s) * m.size, mul(conj(r["hand_" + s]), tilt), m.size * (.5 + .5 * m.rig.hand))


def on_head(m, offset=(0, 0, 0), rotation=STILL, scale=1.0):
    k = m.size * m.rig.head
    return place("head", V(*offset) * k, rotation, k * scale)


def like(m, there, s, clip, t):
    """The place in the hand from which a prop is in the same spot as on `there` at a moment of a clip."""
    r, x = posed(m, clip, t)
    j, h = there["joint"], "hand_" + s
    p = x[j] * m.size + turn(r[j], V(*there["position"]))
    return place(h, turn(conj(r[h]), p - x[h] * m.size), mul(conj(r[h]), r[j], V(*there["rotation"])), there["scale"])


def places():
    """prop -> character -> name of the place -> transform on a joint."""
    c = {n: k() for n, k in CAST.items()}
    J = c["Jaime"]
    out = {n: {} for n in PROPS}
    out["LeafWings"]["Jaime"] = dict(worn=place("chest", (0, 0, 0)))
    out["AcornCap"]["Jaime"] = dict(worn=on_head(J, (0, .015, -.012), scale=1.10))
    pip = c["Pip"]
    out["AcornRotor"]["Pip"] = dict(worn=on_head(pip, (.018, .432, -.042), scale=1 / pip.rig.head), kart=held(pip, "R", "Kart_Ability_AcornCopter_Loop", 0))
    nose = V(0, .895, .215) - HEAD
    out["NoseBalloon"]["Lulu"] = dict(worn=on_head(c["Lulu"], nose))
    out["NoseBalloon"]["Jaime"] = dict(worn=on_head(J, nose))
    for n in ("Jaime", "NanaOrang"):
        out["Hammer"][n] = dict(held=held(c[n], "R", "Ability_QuickFix", .28))
    out["Wrench"]["NanaOrang"] = dict(held=held(c["NanaOrang"], "R", "Kart_Ability_QuickFix", .38))
    for n in ("Jaime", "Kiki"):
        out["Hook"][n] = dict(held=held(c[n], "R", "Ability_TailHook_Throw", .17))
    out["Hook"]["Kiki"]["kart"] = held(c["Kiki"], "R", "Kart_Ability_TailHook_Loop", 0)
    for n in ("Jaime", "BaronMandrill"):
        worn = on_head(c[n], (0, 0, 0) if n != "Jaime" else (0, -.010, 0))
        out["TopHat"][n] = dict(worn=worn, held=like(c[n], worn, "R", "Ability_HatTrick_Vanish", .14))
    b = c["BaronMandrill"]
    out["TopHat"]["BaronMandrill"]["kart"] = like(b, on_head(b), "R", "Kart_Ability_HatTrick", .18)
    out["Cane"]["BaronMandrill"] = dict(held=held(b, "L", "Cane_Idle", 0))
    for n in ("Jaime", "Bandit"):
        m = c[n]
        out["Sack"][n] = dict(worn=place("chest", (m.rig.trunk((0, .595, 0)) - m.rig.pos["chest"]) * m.size, scale=m.size))
    for n in MASKS:
        out["Mask" + n]["Jaime"] = dict(worn=on_head(J, (0, -.026, .012), scale=1.13), up=on_head(J, (0, .175, .165), quat((1, 0, 0), -46)))
    return out


# parts of a character that the prop takes the place of
HIDES = {"TopHat": ["Hat", "HatBand"], "Sack": ["Sack", "SackTie"]}


def build(job):
    name, out = job
    PROPS[name]().write(out, name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("names", nargs="*")
    parser.add_argument("--out", default=os.path.join(HERE, "../../src/main/resources/Models/Monkey"))
    parser.add_argument("--places", action="store_true", help="only write props.json")
    a = parser.parse_args()
    folder = os.path.join(a.out, "Props")
    os.makedirs(folder, exist_ok=True)
    if not a.places:
        color, light = textures.leaf()
        textures.save(os.path.join(a.out, "leaf_color.png"), color)
        textures.save(os.path.join(a.out, "leaf_light.png"), light)
        names = a.names or list(PROPS)
        with multiprocessing.Pool(min(len(names), os.cpu_count())) as pool:
            pool.map(build, [(n, folder) for n in names], 1)
    with open(os.path.join(a.out, "props.json"), "w") as f:
        json.dump({"props": [dict(name=n, model="Models/Monkey/Props/%s.gltf" % n, hides=HIDES.get(n, []), places=p) for n, p in places().items()]}, f, indent=1)
        f.write("\n")


if __name__ == "__main__":
    main()
