"""Builds the small things of the platformer: python props.py [name ...]. Uses the shape toolkit of games/shared."""
import json, os, sys
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "../../shared/assets-src/monkey"))
from sdf import *

OUT = os.path.join(HERE, "../src/main/resources/Models")
SHARED = os.path.join(HERE, "../../shared/src/main/resources/Models/Creatures")
rng = np.random.default_rng(5)


def linear(h):
    c = np.array([int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)])
    return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)


def material(color, rough=.7, metal=0., glow=None, alpha=None):
    m = dict(pbrMetallicRoughness=dict(baseColorFactor=[*map(float, linear(color)), 1.0], roughnessFactor=rough, metallicFactor=metal))
    if glow:
        m["emissiveFactor"] = [float(x) for x in linear(glow[0])]
        m["extensions"] = {"KHR_materials_emissive_strength": {"emissiveStrength": glow[1]}}
    return m


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


class Model:
    """Collects parts into named nodes and writes them as glTF."""

    def __init__(self, name, folder=None):
        """Without a folder it belongs to this game; creatures are shared by all games."""
        self.out = os.path.join(SHARED, folder) if folder else os.path.join(OUT, name)
        self.name, self.bin = name, bytearray()
        self.views, self.acc, self.meshes, self.mats, self.nodes, self.names = [], [], [], [], [], {}

    def node(self, name, at=(0, 0, 0), parent=None):
        self.nodes.append(dict(name=name, translation=[float(x) for x in at]))
        self.names[name] = len(self.nodes) - 1
        if parent:
            self.nodes[self.names[parent]].setdefault("children", []).append(self.names[name])
        else:
            self.nodes[-1]["_top"] = True
        return name

    def data(self, a, kind, comp, target):
        while len(self.bin) % 4:
            self.bin.append(0)
        self.views.append(dict(buffer=0, byteOffset=len(self.bin), byteLength=a.nbytes, target=target))
        self.bin += a.tobytes()
        self.acc.append(dict(bufferView=len(self.views) - 1, componentType=comp, count=len(a), type=kind))
        if kind == "VEC3":
            self.acc[-1].update(min=a.min(0).tolist(), max=a.max(0).tolist())
        return len(self.acc) - 1

    def part(self, node, f, lo, hi, step, tris, mat, tint=None, field=None):
        """Adds a shape to a node. tint(p, n) gives a color factor per point; field is what darkens corners."""
        v, t, n = mesh(f, lo, hi, step, tris)
        self.raw(node, v, t, n, mat, tint, field or f)

    def raw(self, node, v, t, n, mat, tint=None, field=None):
        ao = np.clip(occlusion(field, v, n, .12), .3, 1) if field else np.ones(len(v))
        c = ao[:, None] * (tint(v, n) if tint else 1) * np.ones((len(v), 3))
        c = np.concatenate([np.clip(c, 0, 1), np.ones((len(v), 1))], 1)
        f4 = lambda a: np.ascontiguousarray(a, "<f4")
        key = json.dumps(mat, sort_keys=True)
        ids = [json.dumps(m, sort_keys=True) for m in self.mats]
        if key not in ids:
            self.mats.append(mat)
            ids.append(key)
        prim = dict(attributes=dict(POSITION=self.data(f4(v), "VEC3", 5126, 34962), NORMAL=self.data(f4(n), "VEC3", 5126, 34962),
                                    COLOR_0=self.data(f4(c), "VEC4", 5126, 34962)),
                    indices=self.data(np.ascontiguousarray(t.ravel(), "<u2"), "SCALAR", 5123, 34963), material=ids.index(key))
        nd = self.nodes[self.names[node]]
        if "mesh" in nd:
            self.meshes[nd["mesh"]]["primitives"].append(prim)
        else:
            self.meshes.append(dict(name=node, primitives=[prim]))
            nd["mesh"] = len(self.meshes) - 1

    def save(self):
        out = self.out
        os.makedirs(out, exist_ok=True)
        top = [i for i, n in enumerate(self.nodes) if n.pop("_top", False)]
        for i, m in enumerate(self.mats):
            m["name"] = self.name + str(i)
        doc = dict(asset=dict(version="2.0", generator="games/monkey-platformer/assets-src/props.py"), scene=0,
                   scenes=[dict(name=self.name, nodes=top)], nodes=self.nodes, meshes=self.meshes, materials=self.mats, accessors=self.acc,
                   bufferViews=self.views, buffers=[dict(uri=self.name + ".bin", byteLength=len(self.bin))])
        if any("extensions" in m for m in self.mats):
            doc["extensionsUsed"] = ["KHR_materials_emissive_strength"]
        open(os.path.join(out, self.name + ".bin"), "wb").write(self.bin)
        json.dump(doc, open(os.path.join(out, self.name + ".gltf"), "w"), separators=(",", ":"))
        print(self.name, sum(self.acc[p["indices"]]["count"] // 3 for m in self.meshes for p in m["primitives"]), "triangles")


def leaf(a, b, width, thick=.005, bend=.05):
    """A pointed leaf from a to b, curved upwards in the middle."""
    a, b = V(*a), V(*b)
    d = b - a
    L = np.linalg.norm(d)
    d = d / L
    side = np.cross((0, 1, 0), d)
    side /= np.linalg.norm(side) + 1e-9
    up = np.cross(d, side)

    def f(p):
        q = p - a
        u, s = q @ d / L, q @ side
        h = q @ up - bend * np.sin(np.pi * np.clip(u, 0, 1)) + 1.6 * np.abs(s) * bend
        w = width * np.sqrt(np.clip(np.sin(np.pi * np.clip(u, 0.0, 1) ** .8), 0, 1)) * (1 - .4 * np.clip(u, 0, 1))
        return np.maximum(np.maximum(np.abs(h) - thick, np.abs(s) - w), np.maximum(-u, u - 1) * L) * .7
    return f


def mango():
    m = Model("Mango")
    m.node("Mango")
    body = smooth(.06, ellipsoid((0, 0, 0), (.150, .195, .135)), ellipsoid((.045, -.085, 0), (.105, .115, .105)), ellipsoid((-.03, .09, 0), (.105, .10, .10)))
    red, gold, green = linear("#f0502a"), linear("#ffb81e"), linear("#a8c43a")

    def tint(p, n):
        t = smoothstep(-.12, .16, p[:, 1] + p[:, 0] * .9)[:, None]
        c = gold * (1 - t) + red * t
        g = smoothstep(.12, .20, p[:, 1] - p[:, 0] * .4)[:, None]
        return c * (1 - g) + green * g
    m.part("Mango", body, (-.25, -.3, -.25), (.25, .3, .25), .012, 900, material("#ffffff", .32), tint)
    stem = cone((-.03, .17, 0), (-.045, .245, .01), .014, .011)
    m.part("Mango", stem, (-.1, .13, -.05), (.0, .29, .06), .006, 90, material("#6b4526", .8))
    m.part("Mango", leaf((-.045, .235, 0), (.17, .285, .06), .055), (-.1, .15, -.1), (.22, .38, .16), .005, 260, material("#3f8f2c", .5))
    m.save()


def lantern():
    """A paper lantern: glowing ribs between two wooden caps, with a tassel."""
    m = Model("Lantern")
    m.node("Lantern")

    def paper(p):
        r = np.hypot(p[:, 0], p[:, 2])
        profile = .36 * np.sqrt(np.clip(1 - (p[:, 1] / .40) ** 2 * .80, 0, 1)) * (1 + .030 * np.abs(np.cos(p[:, 1] * 34)))
        return np.maximum(r - profile, np.abs(p[:, 1]) - .335) * .75
    warm, deep = linear("#ffd08a"), linear("#ff7a2e")

    def tint(p, n):
        t = smoothstep(.0, .33, np.abs(p[:, 1]))[:, None]
        return warm * (1 - t) + deep * t
    m.part("Lantern", paper, (-.45, -.42, -.45), (.45, .42, .45), .014, 3600, material("#ffffff", .75, glow=("#ff7a1e", .85)), tint, field=lambda p: np.full(len(p), 1.))
    wood = material("#7a2f1c", .45)
    for h in (-.24, -.12, 0, .12, .24):
        size = .366 * np.sqrt(1 - (h / .40) ** 2 * .80)
        m.part("Lantern", torus((0, h, 0), size, .010), (-.42, h - .03, -.42), (.42, h + .03, .42), .009, 700, wood)
    gold = material("#f0bb4a", .28, 1)
    for s in (1, -1):
        ring = lambda p, s=s: np.maximum(np.hypot(p[:, 0], p[:, 2]) - .200, np.abs(p[:, 1] - s * .355) - .030) - .012
        m.part("Lantern", ring, (-.26, s * .355 - .08, -.26), (.26, s * .355 + .08, .26), .011, 420, wood)
        m.part("Lantern", torus((0, s * .318, 0), .205, .014), (-.26, s * .318 - .05, -.26), (.26, s * .318 + .05, .26), .008, 600, gold)
    m.part("Lantern", lambda p: np.hypot(np.hypot(p[:, 0], p[:, 1] - .475) - .065, p[:, 2]) - .013, (-.1, .37, -.04), (.1, .57, .04), .006, 420, gold)
    tassel = smooth(.02, ellipsoid((0, -.425, 0), (.040, .036, .040)), cone((0, -.45, 0), (0, -.66, 0), .030, .052))
    m.part("Lantern", lambda p: tassel(p) + .006 * np.sin(np.arctan2(p[:, 0], p[:, 2]) * 12) * (p[:, 1] < -.46), (-.1, -.75, -.1), (.1, -.37, .1), .007, 900, material("#c8321e", .8))
    m.save()


def glowflower():
    """A flower that throws Jaime into the sky: six petals around a glowing bud."""
    m = Model("GlowFlower")
    m.node("GlowFlower")
    pale, deep = linear("#ffe9a8"), linear("#ff8a3c")
    for i in range(6):
        t = i * np.pi / 3
        far = (np.cos(t) * .62, .50, np.sin(t) * .62)

        def tint(p, n):
            r = smoothstep(.15, .62, np.hypot(p[:, 0], p[:, 2]))[:, None]
            return pale * (1 - r) + deep * r
        m.part("GlowFlower", leaf((np.cos(t) * .06, .30, np.sin(t) * .06), far, .20, .012, .07),
               tuple(min(0, c) - .26 for c in far), tuple(max(0, c) + .26 for c in far), .013, 700,
               material("#ffffff", .5, glow=("#ff9a30", .22)), tint)
    for i in range(4):
        t = i * np.pi / 2 + .5
        far = (np.cos(t) * .60, .10, np.sin(t) * .60)
        m.part("GlowFlower", leaf((0, .05, 0), far, .13, .010, .06), tuple(min(0, c) - .2 for c in far), tuple(max(0, c) + .2 for c in far),
               .013, 360, material("#3f8f2c", .6))
    m.part("GlowFlower", cone((0, 0, 0), (0, .32, 0), .055, .07), (-.12, -.03, -.12), (.12, .4, .12), .012, 260, material("#4f9a34", .6))
    m.part("GlowFlower", ellipsoid((0, .40, 0), (.13, .12, .13)), (-.2, .24, -.2), (.2, .56, .2), .012, 500, material("#ffd46a", .4, glow=("#ffb040", 1.2)))
    m.save()


def skyring():
    """A wreath of leaves and small lights, of radius 1. The view scales it."""
    m = Model("SkyRing")
    m.node("SkyRing")
    m.part("SkyRing", torus((0, 0, 0), 1, .035), (-1.1, -.1, -1.1), (1.1, .1, 1.1), .03, 1600, material("#ffcf5a", .4, glow=("#ffb040", .9)))
    for i in range(16):
        t = i * np.pi / 8
        a = np.array((np.cos(t), 0, np.sin(t)))
        b = a * 1.16 + np.array((-np.sin(t), .3 * (-1) ** i, np.cos(t))) * .30
        m.part("SkyRing", leaf(a, b, .075, .010, .02), np.minimum(a, b) - .12, np.maximum(a, b) + .12, .012, 160, material("#6fbf4a", .5, glow=("#3f8f2c", .3)))
    # the shapes lie flat, the game wants them to face +Z
    m.nodes[0]["rotation"] = [float(np.sin(np.pi / 4)), 0, 0, float(np.cos(np.pi / 4))]
    m.nodes[0]["name"] = "Wreath"
    m.save()


def hookring():
    """What the Tail Hook holds on to: a brass ring with two feathers."""
    m = Model("HookRing")
    m.node("HookRing")
    brass = material("#f0b83c", .25, 1, glow=("#ff9a30", .12))
    standing = lambda p: torus((0, 0, 0), .24, .042)(p[:, [0, 2, 1]])
    m.part("HookRing", standing, (-.32, -.32, -.08), (.32, .32, .08), .012, 1200, brass)
    m.part("HookRing", ellipsoid((0, .30, 0), (.07, .06, .07)), (-.1, .2, -.1), (.1, .4, .1), .01, 200, material("#c8321e", .4))
    for s in (1, -1):
        far = (s * .13, -.62, .02)
        m.part("HookRing", leaf((s * .05, -.24, 0), far, .05, .006, .02), (min(0, far[0]) - .08, -.66, -.1), (max(0, far[0]) + .08, -.2, .1), .008, 160,
               material("#d9402c" if s > 0 else "#2f9c95", .6))
    m.save()


def gadgets():
    """The heap of scrap and what Quick Fix makes from it: one node each, all working upwards."""
    m = Model("Gadgets")
    steel, brass, red = material("#9aa4ad", .35, 1), material("#e8b84a", .3, 1), material("#d9402c", .45)
    wood, blue = material("#8a5a34", .7), material("#2f7fb0", .45)
    base = smooth(.02, cylinder((0, 0, 0), (0, .10, 0), .62), cylinder((0, .08, 0), (0, .16, 0), .50))

    m.node("Pile")
    rng = np.random.default_rng(11)
    heap = []
    for i in range(9):
        t, r = rng.uniform(0, 6.28), rng.uniform(.05, .42)
        c = (np.cos(t) * r, .10 + .30 * (1 - r / .45), np.sin(t) * r)
        heap.append(box(c, tuple(rng.uniform(.05, .17, 3)), .02, rot(*rng.uniform(-60, 60, 3))))
    m.part("Pile", union(*heap[:5]), (-.75, -.05, -.75), (.75, .75, .75), .02, 900, wood)
    m.part("Pile", union(*heap[5:]), (-.75, -.05, -.75), (.75, .75, .75), .02, 700, blue)
    def gear(p):
        r, a = np.hypot(p[:, 0], p[:, 2]), np.arctan2(p[:, 0], p[:, 2])
        return np.maximum(np.maximum(r - .24 - .035 * np.clip(3 * np.sin(a * 9), -1, 1), .08 - r), np.abs(p[:, 1]) - .035) * .7
    for at, tilt in (((.30, .30, .22), (65, 0, 15)), ((-.28, .34, -.05), (10, 25, -50)), ((.02, .56, -.10), (28, 0, 12))):
        turn = rot(*tilt)
        lo, hi = np.array(at) - .3, np.array(at) + .3
        m.part("Pile", lambda p, turn=turn, at=at: gear((p - np.array(at)) @ turn), tuple(lo), tuple(hi), .012, 700, brass)

    m.node("Spring")
    m.part("Spring", base, (-.7, -.05, -.7), (.7, .25, .7), .02, 700, steel)
    coil = path([(np.cos(t) * .30, .16 + .50 * t / (8 * np.pi), np.sin(t) * .30) for t in np.linspace(0, 8 * np.pi, 81)], [.038] * 81)
    m.part("Spring", coil, (-.38, .08, -.38), (.38, .74, .38), .014, 2600, brass)
    m.part("Spring", smooth(.02, cylinder((0, .66, 0), (0, .74, 0), .56), torus((0, .70, 0), .55, .045)), (-.7, .55, -.7), (.7, .85, .7), .018, 1100, red)

    m.node("Fan")
    m.part("Fan", base, (-.7, -.05, -.7), (.7, .25, .7), .02, 700, steel)
    m.part("Fan", cylinder((0, .1, 0), (0, .34, 0), .09), (-.15, .05, -.15), (.15, .4, .15), .012, 200, steel)
    m.part("Fan", torus((0, .42, 0), .66, .05), (-.8, .3, -.8), (.8, .54, .8), .02, 1200, red)
    for i in range(4):
        t = i * np.pi / 2 + .4
        a, b = (np.cos(t) * .56, .10, np.sin(t) * .56), (np.cos(t) * .66, .42, np.sin(t) * .66)
        m.part("Fan", cone(a, b, .035, .03), tuple(np.minimum(a, b) - .06), tuple(np.maximum(a, b) + .06), .014, 100, steel)
    m.node("Blades", (0, .42, 0), "Fan")
    for i in range(5):
        t = i * np.pi * .4
        blade = lambda p, t=t: ellipsoid((.33, 0, 0), (.27, .022, .13))(p @ rot(0, np.degrees(t), 0) @ rot(26, 0, 0))
        m.part("Blades", blade, (-.62, -.12, -.62), (.62, .12, .62), .016, 260, brass)
    m.part("Blades", ellipsoid((0, .01, 0), (.12, .10, .12)), (-.15, -.12, -.15), (.15, .15, .15), .014, 260, steel)

    m.node("Magnet")
    m.part("Magnet", base, (-.7, -.05, -.7), (.7, .25, .7), .02, 700, steel)
    arc = [(-.32, 1.02, 0), (-.32, .56, 0), *[(-.32 * np.cos(t), .56 - .32 * np.sin(t), 0) for t in np.linspace(.3, np.pi - .3, 9)], (.32, .56, 0), (.32, 1.02, 0)]
    shape = path(arc, [.115] * len(arc))
    m.part("Magnet", intersect(shape, below(.86)), (-.5, .05, -.2), (.5, 1.2, .2), .018, 1300, red)
    m.part("Magnet", both(cylinder((.32, .85, 0), (.32, 1.10, 0), .118)), (-.5, .8, -.2), (.5, 1.2, .2), .016, 500, material("#eef2f5", .2, 1))
    m.save()


def travellantern():
    """A paper lantern as large as a house, with a basket for one monkey. The game inflates and lights the envelope."""
    m = Model("TravelLantern")
    m.node("Basket")
    straw = lambda p, n: (.78 + .22 * np.sign(np.sin(p[:, 1] * 52) * np.sin(np.arctan2(p[:, 0], p[:, 2]) * 26)) * (np.abs(n[:, 1]) < .6))[:, None] * linear("#c98f4e")

    def basket(p):
        r = np.hypot(p[:, 0], p[:, 2])
        wall = np.maximum(np.abs(r - .95 - .10 * p[:, 1]) - .045, np.abs(p[:, 1] - .42) - .42)
        door = np.maximum(np.abs(p[:, 0]) - .42, -p[:, 2])
        floor = np.maximum(r - .95, np.abs(p[:, 1] - .06) - .05)
        return np.minimum(np.maximum(wall, -door), floor) * .9
    m.part("Basket", basket, (-1.2, -.05, -1.2), (1.2, .95, 1.2), .035, 3600, material("#ffffff", .85), straw)
    wood, gold = material("#7a2f1c", .45), material("#f0bb4a", .28, 1)
    rim = cut(torus((0, .86, 0), 1.035, .06), lambda p: np.maximum(np.abs(p[:, 0]) - .42, -p[:, 2]))
    m.part("Basket", rim, (-1.2, .75, -1.2), (1.2, .97, 1.2), .025, 1400, wood)
    corners = [(np.sin(a) * 1.03, np.cos(a) * 1.03) for a in np.radians((38, 142, 218, 322))]
    posts = [cylinder((x, .0, z), (x, 1.0, z), .05) for x, z in corners]
    m.part("Basket", union(*posts), (-1.2, -.05, -1.2), (1.2, 1.1, 1.2), .03, 700, wood)
    m.part("Basket", union(*[sphere((x, 1.03, z), .075) for x, z in corners]), (-1.2, .9, -1.2), (1.2, 1.15, 1.2), .03, 500, gold)
    m.node("Ropes")
    ropes = [cylinder((x, 1.0, z), (x * .78, 2.75, z * .78), .018) for x, z in corners]
    m.part("Ropes", union(*ropes), (-1.2, .95, -1.2), (1.2, 2.8, 1.2), .018, 900, material("#e8d9b0", .9))
    m.node("Envelope", (0, 2.7, 0))
    paper_h, big = 1.75, 1.62

    def round_(y):
        return big * np.sqrt(np.clip(1 - ((y - paper_h) / 1.95) ** 2 * .80, 0, 1))

    def paper(p):
        r = np.hypot(p[:, 0], p[:, 2])
        return np.maximum(r - round_(p[:, 1]) * (1 + .022 * np.abs(np.cos((p[:, 1] - paper_h) * 7.6))), np.abs(p[:, 1] - paper_h) - 1.62) * .75
    light, deep = linear("#fff0d0"), linear("#e8b070")

    def tint(p, n):
        t = smoothstep(.2, 1.6, np.abs(p[:, 1] - paper_h))[:, None]
        # a ring of painted leaves around the middle
        leaf_ = (np.abs(p[:, 1] - paper_h - .10 * np.sin(np.arctan2(p[:, 0], p[:, 2]) * 12)) < .17 * np.abs(np.cos(np.arctan2(p[:, 0], p[:, 2]) * 6)))[:, None]
        return np.where(leaf_, linear("#8a3a1a"), light * (1 - t) + deep * t)
    m.part("Envelope", paper, (-1.8, -.05, -1.8), (1.8, 3.55, 1.8), .055, 9000, material("#ffffff", .75, glow=("#ff9a40", .5)), tint, field=lambda p: np.full(len(p), 1.))
    for h in (-1.24, -.83, -.41, 0, .41, .83, 1.24):
        size = round_(np.array(paper_h + h)) * 1.022
        m.part("Envelope", torus((0, paper_h + h, 0), size, .026), (-1.8, paper_h + h - .08, -1.8), (1.8, paper_h + h + .08, 1.8), .028, 1100, wood)
    for h in (.10, 3.40):
        m.part("Envelope", lambda p, h=h: np.maximum(np.hypot(p[:, 0], p[:, 2]) - .84, np.abs(p[:, 1] - h) - .09) - .03, (-1, h - .2, -1), (1, h + .2, 1), .04, 900, wood)
        m.part("Envelope", torus((0, h, 0), .87, .035), (-1, h - .1, -1), (1, h + .1, 1), .02, 1000, gold)
    m.save()


def metalcrate():
    """1.4 m of riveted steel for the magnet."""
    m = Model("MetalCrate")
    m.node("MetalCrate")
    h = .7
    inner = box((0, 0, 0), (h - .05,) * 3, .03)
    m.part("MetalCrate", inner, (-.75,) * 3, (.75,) * 3, .05, 400, material("#5f7f93", .45, .9))
    bars = [box(tuple(c), tuple(s), .025) for k in range(3) for a in (1, -1) for b in (1, -1)
            for c, s in [([0 if i == k else (h - .07) * (a if i == (k + 1) % 3 else b) for i in range(3)], [h if i == k else .07 for i in range(3)])]]
    m.part("MetalCrate", union(*bars), (-.75,) * 3, (.75,) * 3, .025, 3000, material("#e0a33a", .35, .9))
    rivets = [sphere([(h if i == k else (h - .07) * (a if i == (k + 1) % 3 else b)) * (s if i == k else 1) for i in range(3)], .035)
              for k in range(3) for s in (1, -1) for a in (1, -1) for b in (1, -1)]
    m.part("MetalCrate", union(*rivets), (-.8,) * 3, (.8,) * 3, .02, 1400, material("#dfe6ea", .3, 1))
    m.save()


def totem():
    """A sleeping stone face with a crown; the eyes are a node of their own that the game opens."""
    m = Model("Totem", "Totem")
    m.node("Totem")
    stone = lambda p, n: (.80 + .20 * np.sin(p[:, 0] * 9 + 3 * np.sin(p[:, 1] * 7)) * np.sin(p[:, 2] * 11 + 2))[:, None] * np.where(
        (n[:, 1] > .55)[:, None], linear("#8fb070"), linear("#c9c2b2"))
    body = box((0, 1.05, 0), (.58, 1.05, .46), .14)
    brow = box((0, 1.62, .46), (.52, .10, .12), .05)
    nose = smooth(.05, ellipsoid((0, 1.20, .52), (.15, .30, .14)), ellipsoid((.10, 1.02, .52), (.10, .08, .09)), ellipsoid((-.10, 1.02, .52), (.10, .08, .09)))
    ears = both(torus((.64, 1.32, 0), .17, .075))
    crown = [box((x, 2.22 + .10 * (x == 0), 0), (.13, .22 + .10 * (x == 0), .34), .05) for x in (-.40, 0, .40)]
    mouth = lambda p: np.maximum(np.maximum(np.abs(p[:, 1] - .60 - .35 * p[:, 0] ** 2) - .085, np.abs(p[:, 0]) - .38), .36 - p[:, 2])
    teeth = [box((x, .60, .42), (.055, .10, .05), .015) for x in (-.24, -.08, .08, .24)]
    sockets = both(ellipsoid((.27, 1.40, .48), (.17, .12, .10)))
    f = union(cut(smooth(.06, body, brow, nose, ears, *crown), mouth, sockets, k=.03), *teeth)
    m.part("Totem", f, (-1, -.05, -.65), (1, 2.75, .8), .035, 7000, material("#ffffff", .9), stone)
    m.node("Eyes", (0, 1.40, .43), "Totem")
    m.part("Eyes", both(ellipsoid((.27, 0, 0), (.135, .09, .06))), (-.45, -.12, -.1), (.45, .12, .1), .015, 500, material("#ffb040", .4, glow=("#ff8a20", 2.0)))
    m.save()


def windchime():
    """Five metal tubes under a round of wood, hung from its middle."""
    m = Model("WindChime")
    m.node("WindChime")
    m.part("WindChime", cylinder((0, .20, 0), (0, .25, 0), .17), (-.2, .15, -.2), (.2, .3, .2), .012, 400, material("#8a5a34", .6))
    m.part("WindChime", torus((0, .37, 0), .05, .011), (-.08, .33, -.08), (.08, .41, .08), .007, 200, material("#e8b84a", .3, 1))
    for i in range(5):
        t = i * np.pi * 2 / 5
        x, z, low = np.cos(t) * .125, np.sin(t) * .125, -.10 - .07 * i
        m.part("WindChime", cylinder((x, low, z), (x, .14, z), .021), (x - .05, low - .03, z - .05), (x + .05, .18, z + .05), .008, 260, material("#cfe6f2", .18, 1))
        m.part("WindChime", cylinder((x, .12, z), (x, .22, z), .005), (x - .03, .1, z - .03), (x + .03, .24, z + .03), .004, 60, material("#e8dcc0", .9))
    m.part("WindChime", ellipsoid((0, -.02, 0), (.045, .05, .045)), (-.07, -.1, -.07), (.07, .06, .07), .01, 200, material("#c8321e", .5))
    m.save()


def crab():
    """The coconut crab: half a coconut for a shell, big claws, eyes on stalks. Its parts are nodes that the game moves."""
    m = Model("Crab", "Crab")
    husk, skin, white = material("#6a4426", .9), material("#d9562c", .45), material("#f6f1e4", .25)
    m.node("Crab")
    m.node("Body", (0, .20, 0), "Crab")
    shell = lambda p: (np.maximum(ellipsoid((0, .10, -.03), (.36, .34, .36))(p), -.045 - p[:, 1] + .0)
                       + .010 * np.sin(p[:, 0] * 60 + 6 * np.sin(p[:, 2] * 14)) * np.sin(p[:, 1] * 17 + 2))
    three = [sphere((x, y, z), .045) for x, y, z in ((-.09, .335, .185), (.09, .335, .185), (0, .415, .10))]
    m.part("Body", cut(shell, *three, k=.02), (-.42, -.1, -.45), (.42, .5, .4), .017, 2600, husk,
           lambda p, n: (.82 + .18 * np.sin(p[:, 0] * 60 + 6 * np.sin(p[:, 2] * 14)))[:, None])
    face = smooth(.05, ellipsoid((0, -.02, .10), (.29, .11, .25)), ellipsoid((0, -.02, .28), (.19, .085, .10)))
    grin = lambda p: np.maximum(np.maximum(np.abs(p[:, 1] + .045 - 1.6 * p[:, 0] ** 2) - .009, np.abs(p[:, 0]) - .11), .25 - p[:, 2])
    m.part("Body", cut(face, grin), (-.35, -.2, -.2), (.35, .15, .45), .012, 2200, skin)
    for s, side in ((1, "L"), (-1, "R")):
        eye = "Eye" + side
        m.node(eye, (s * .095, .05, .27), "Body")
        m.part(eye, cone((0, -.02, 0), (s * .02, .135, .03), .026, .022), (-.08, -.06, -.06), (.08, .19, .09), .009, 200, skin)
        c = (s * .022, .175, .035)
        m.part(eye, sphere(c, .066), (c[0] - .08, .09, -.05), (c[0] + .08, .26, .12), .010, 420, white)
        m.part(eye, sphere((c[0] - s * .006, .178, .082), .030), (c[0] - .05, .13, .04), (c[0] + .05, .22, .13), .006, 260, material("#15100c", .12))
        m.part(eye, cut(sphere(c, .073), below(.176, (s * .42, 1, -.25))), (c[0] - .09, .09, -.06), (c[0] + .09, .27, .13), .008, 420, skin)
        claw = "Claw" + side
        m.node(claw, (s * .27, .0, .20), "Body")
        m.part(claw, smooth(.03, cone((0, 0, 0), (s * .11, .0, .10), .040, .048), ellipsoid((s * .15, .03, .24), (.085, .105, .13))),
               (min(0, s * .3) - .06, -.12, -.08), (max(0, s * .3) + .06, .18, .40), .011, 900, skin)
        m.node(claw + "Jaw", (s * .15, .0, .32), claw)
        m.part(claw, path([(s * .19, .07, .32), (s * .20, .09, .42), (s * .14, .05, .50)], [.045, .036, .010]),
               (min(0, s * .3) - .03, -.02, .22), (max(0, s * .3) + .03, .18, .54), .009, 320, skin)
        m.part(claw + "Jaw", path([(0, -.02, 0), (s * -.04, -.03, .10), (s * -.01, .01, .17)], [.040, .032, .010]),
               (-.12, -.1, -.06), (.12, .08, .22), .009, 300, skin)
        for i in range(3):
            leg = "Leg%s%d" % (side, i)
            z = .06 - i * .13
            m.node(leg, (s * .24, -.03, z), "Body")
            m.part(leg, path([(0, 0, 0), (s * .13, .07, -i * .02), (s * .20, -.165, -i * .035)], [.032, .030, .012]),
                   (min(0, s * .25) - .05, -.20, -.12), (max(0, s * .25) + .05, .12, .06), .009, 340, skin)
    m.save()


def shell():
    """Half a coconut, hollow side down. "Solid" is the plain shape that the game stands on."""
    m = Model("Shell")
    m.node("Shell")
    husk, white = material("#6a4426", .9), material("#f3ead6", .6)
    grain = lambda p: .010 * np.sin(p[:, 0] * 60 + 6 * np.sin(p[:, 2] * 14)) * np.sin(p[:, 1] * 17 + 2)
    outer = lambda p: np.maximum(ellipsoid((0, .06, 0), (.42, .37, .42))(p) + grain(p), .0 - p[:, 1])
    inner = ellipsoid((0, .0, 0), (.35, .33, .35))
    m.part("Shell", cut(outer, inner, k=.015), (-.47, -.04, -.47), (.47, .48, .47), .017, 2600, husk,
           lambda p, n: (.82 + .18 * np.sin(p[:, 0] * 60 + 6 * np.sin(p[:, 2] * 14)))[:, None])
    m.part("Shell", torus((0, .012, 0), .385, .022), (-.45, -.03, -.45), (.45, .05, .45), .012, 700, white)
    m.node("Solid", (0, 0, 0), "Shell")
    m.part("Solid", cylinder((0, 0, 0), (0, .42, 0), .40, .30), (-.5, -.05, -.5), (.5, .5, .5), .04, 90, husk)
    m.save()


def toucan():
    """The toucan bomber, with flying goggles; wings, head and the gourd it carries are nodes."""
    m = Model("Toucan", "Toucan")
    black, white, orange = material("#1b2026", .55), material("#fff3d8", .6), material("#ff9a1f", .3)
    m.node("Toucan")
    body = smooth(.08, ellipsoid((0, 0, 0), (.24, .23, .36)), ellipsoid((0, .06, .24), (.17, .18, .17)))
    m.part("Toucan", body, (-.32, -.32, -.45), (.32, .32, .5), .016, 1500, material("#ffffff", .55),
           lambda p, n: np.where((p[:, 2] > .02 + .9 * np.maximum(0, p[:, 1] + .02))[:, None], linear("#fff3d8"), linear("#1f262e")))
    for x in (-.09, 0, .09):
        far = (x * 1.9, .03, -.82)
        m.part("Toucan", leaf((x, .02, -.28), far, .075, .010, .02), (min(x, far[0]) - .1, -.08, -.86), (max(x, far[0]) + .1, .16, -.2), .012, 200,
               black if x else material("#d9402c", .55))
    m.part("Toucan", both(cone((.08, -.18, -.02), (.09, -.30, .04), .022, .018)), (-.15, -.36, -.08), (.15, -.12, .12), .01, 160, orange)
    m.node("Head", (0, .16, .30), "Toucan")
    m.part("Head", ellipsoid((0, .06, .04), (.17, .17, .18)), (-.2, -.15, -.18), (.2, .26, .25), .013, 700, material("#ffffff", .55),
           lambda p, n: np.where((p[:, 2] + .8 * (.05 - p[:, 1]) > .10)[:, None], linear("#fff3d8"), linear("#1f262e")))
    beak = path([(0, .05, .16), (0, .07, .32), (0, .04, .48), (0, -.05, .58)], [.095, .092, .070, .028])
    m.part("Head", beak, (-.13, -.12, .08), (.13, .2, .64), .013, 900, material("#ffffff", .25),
           lambda p, n: np.where((p[:, 2] > .50)[:, None], linear("#23201c"), linear("#ff9a1f") * (1 - .0) * np.where(p[:, 1] < .035, .72, 1.0)[:, None]))
    m.part("Head", both(torus((.105, .11, .145), .058, .017, (1, 1, 1))), (-.2, .0, .05), (.2, .2, .24), .010, 700, material("#e8b84a", .3, 1))
    m.part("Head", both(ellipsoid((.105, .11, .140), (.050, .05, .035))), (-.18, .04, .08), (.18, .18, .2), .010, 300, material("#7fd4ff", .1))
    strap = lambda p: np.maximum(np.abs(ellipsoid((0, .06, .04), (.182, .182, .192))(p)) - .008, np.abs(p[:, 1] - .11) - .020)
    m.part("Head", strap, (-.21, .05, -.18), (.21, .17, .26), .009, 500, material("#7a3f22", .8))
    for s, side in ((1, "L"), (-1, "R")):
        m.node("Wing" + side, (s * .20, .08, .05), "Toucan")
        for i, (dx, dz, w) in enumerate(((.78, .02, .16), (.70, -.16, .13), (.55, -.30, .11), (.36, -.36, .10))):
            far = (s * dx, -.01 * i, dz)
            m.part("Wing" + side, leaf((0, 0, -.02 * i), far, w, .014, .04), (min(0, far[0]) - .18, -.12, min(0, dz) - .2), (max(0, far[0]) + .18, .14, max(0, dz) + .2), .014, 240,
                   black if i != 3 else material("#2f7fb0", .5))
    m.node("Load", (0, -.36, .02), "Toucan")
    m.part("Load", gourdshape(), (-.25, -.3, -.25), (.25, .35, .25), .015, 700, material("#ffffff", .4), gourdtint)
    m.save()
    m = Model("Gourd", "Toucan")
    m.node("Gourd")
    m.part("Gourd", gourdshape(), (-.25, -.3, -.25), (.25, .35, .25), .014, 900, material("#ffffff", .4), gourdtint)
    m.save()


def gourdshape():
    ribs = lambda p: .012 * np.cos(np.arctan2(p[:, 0], p[:, 2]) * 8)
    f = smooth(.05, ellipsoid((0, -.06, 0), (.21, .18, .21)), ellipsoid((0, .12, 0), (.10, .10, .10)), cone((0, .2, 0), (.03, .28, 0), .025, .018))
    return lambda p: f(p) + ribs(p) * (p[:, 1] < .1)


def gourdtint(p, n):
    top = smoothstep(.16, .22, p[:, 1])[:, None]
    stripes = (.80 + .20 * np.cos(np.arctan2(p[:, 0], p[:, 2]) * 8))[:, None]
    return (linear("#ff9a2e") * (1 - top) + linear("#5f7a2a") * top) * stripes


def snapvine():
    """The snapvine, a pitcher plant that bites: a rosette of blades at its root, one piece of twisted vine along +Z that the
    game repeats as its neck, and a head whose lower jaw is a jug of glowing nectar and whose upper jaw is the lid."""
    m = Model("Snapvine", "Snapvine")
    m.node("Snapvine")
    plain = material("#ffffff", .42)
    teal, deep, violet, plum, lime = (linear(c) for c in ("#1f9c92", "#0f4a50", "#6a35a8", "#2c1440", "#b9e36a"))
    blend = lambda a, b, t: a + (b - a) * np.clip(t, 0, 1)[:, None]
    for i in range(9):
        t = i * np.pi * 2 / 9 + .2
        r = .88 if i % 2 else .66
        far = (np.cos(t) * r, .09 + .13 * (i % 2 == 0), np.sin(t) * r)
        m.part("Snapvine", leaf((np.cos(t) * .07, .05, np.sin(t) * .07), far, .105, .014, .17), tuple(min(0, c) - .26 for c in far), tuple(max(0, c) + .26 for c in far),
               .014, 260, plain, lambda p, n, r=r: blend(blend(np.tile(deep, (len(p), 1)), teal, np.hypot(p[:, 0], p[:, 2]) / r * 1.2 - .1), violet, np.hypot(p[:, 0], p[:, 2]) / r * 3 - 2.3))
    m.part("Snapvine", smooth(.03, ellipsoid((0, .04, 0), (.20, .13, .20)), *[ellipsoid((np.cos(t) * .13, .05, np.sin(t) * .13), (.07, .10, .07)) for t in np.arange(5) * 2 * np.pi / 5]),
           (-.3, -.05, -.3), (.3, .28, .3), .016, 500, plain, lambda p, n: np.tile(plum * 1.6, (len(p), 1)))

    # The neck: two vines wound around each other. The game draws a metre of it as about 0.3 metres, once around.
    m.node("Stem", (0, 0, 0), "Snapvine")
    squeeze = .30

    def strand(phase, r):
        def f(p):
            a = 2 * np.pi * p[:, 2] + phase
            return (np.hypot(p[:, 0] - .036 * np.cos(a), p[:, 1] - .036 * np.sin(a)) - r) * .55
        return f
    one, two = strand(0, .046), strand(np.pi, .036)
    thorn = lambda a, z: cone((np.cos(a) * .066, np.sin(a) * .066, z), (np.cos(a) * .135, np.sin(a) * .135, z + .10), .026, .007)
    ends = lambda p: np.maximum(-p[:, 2], p[:, 2] - 1) * squeeze
    neck = lambda p: np.maximum(union(one, two)(p), ends(p))
    m.part("Stem", neck, (-.12, -.12, -.03), (.12, .12, 1.03), .013, 900, plain, lambda p, n: np.where((one(p) < two(p))[:, None], teal * .75, violet * .85), field=union(one, two))
    m.part("Stem", union(thorn(2 * np.pi * .22, .22), thorn(2 * np.pi * .72, .72)), (-.16, -.16, .0), (.16, .16, 1.0), .010, 120, plain, lambda p, n: blend(np.tile(plum, (len(p), 1)), lime, np.hypot(p[:, 0], p[:, 1]) * 14 - 1.0))

    # behind the jaws: a knuckle, and three tendrils that curl up
    m.node("Head", (0, 1.3, .5), "Snapvine")
    m.part("Head", smooth(.03, ellipsoid((0, -.02, -.03), (.115, .125, .13)), ellipsoid((0, .01, -.13), (.07, .07, .08))), (-.2, -.2, -.25), (.2, .2, .2), .013, 420, plain, lambda p, n: blend(np.tile(teal * .7, (len(p), 1)), violet, p[:, 1] * 6 + .4))
    for side, size in ((-1, 1.0), (1, .8), (.1, 1.25)):
        a = np.linspace(0, 1, 22)
        turn_ = 3.6 * np.pi * a ** 1.1
        r = .085 * size * (1 - .82 * a)
        up = .06 + .20 * size * smoothstep(0, .35, a) + r * np.sin(turn_) - .02
        back = -.10 - .10 * size * smoothstep(0, .4, a) - r * np.cos(turn_) + .05
        curl = [(side * (.05 + .13 * min(1, 2 * q)), u, b) for q, u, b in zip(a, up, back)]
        m.part("Head", path(curl, list(np.linspace(.021, .011, 22))), (-.32, -.05, -.42), (.32, .42, .10), .0085, 420, plain, lambda p, n: blend(np.tile(teal, (len(p), 1)), lime, p[:, 1] * 4 - .5))

    def rim(a, grow=1.0):
        """The mouth from above: a drop with its point in front. a = 0 is the front."""
        x = np.sin(a) * (.190 + .030 * np.cos(a)) * grow
        z = .265 + np.cos(a) * (.265 + .045 * np.maximum(np.cos(a), 0) ** 6) * grow
        return x, z

    def mouth(p, grow=1.0):
        """Below 1 inside the outline of the mouth."""
        a = np.arctan2(p[:, 0] / .20, (p[:, 2] - .265) / .27)
        x, z = rim(a, grow)
        return np.hypot(p[:, 0], p[:, 2] - .265) / np.maximum(np.hypot(x, z - .265), 1e-6)

    # lower jaw: the jug, narrow at the mouth, with a belly and a tip that bends forward
    m.node("Lower", (0, 0, .02), "Head")

    def jug(wall):
        def f(p):
            d = np.clip(-p[:, 1] / .27, 0, 1)
            wide = (.86 + .30 * np.sin(np.pi * np.clip(d * 1.05, 0, 1)) - .86 * smoothstep(.45, 1.02, d)) * (1 - wall)
            q = p - V(0, 0, .035) * (d ** 2)[:, None]
            ribs = 1 + .022 * np.cos(np.arctan2(q[:, 0], q[:, 2] - .265) * 14)
            return np.maximum((mouth(q) - wide * ribs) * .16, np.maximum(p[:, 1], -.275 - p[:, 1]))
        return f
    solid, hollow = jug(0), jug(.13)
    cup = lambda p: np.maximum(solid(p), -np.maximum(hollow(p + V(0, .001, 0)), -(p[:, 1] + .115)))

    def skin(p, n):
        d = np.clip(-p[:, 1] / .27, 0, 1)
        veins = np.cos(np.arctan2(p[:, 0], p[:, 2] - .265) * 14 + 5 * np.sin(p[:, 1] * 16)) > .55
        c = blend(np.tile(violet, (len(p), 1)), teal, d * 1.7 - .65)
        c = np.where(veins[:, None], c * .45, c)
        return np.where((hollow(p) < .006)[:, None] & ((p[:, 1] < -.004) & (p[:, 1] > -.12))[:, None], linear("#7d2a63"), c)
    m.part("Lower", cup, (-.30, -.31, -.08), (.30, .03, .66), .0095, 2600, plain, skin)
    a = np.linspace(-np.pi, np.pi, 73)
    lip = [(x, .006 + .012 * np.cos(q), z) for q, (x, z) in zip(a, (rim(q, .93) for q in a))]
    ridge = path(lip, [.022] * len(lip))
    m.part("Lower", lambda p: ridge(p) + .0035 * np.cos(np.arctan2(p[:, 0], p[:, 2] - .265) * 40), (-.30, -.06, -.08), (.30, .07, .66), .0085, 1500, plain,
           lambda p, n: blend(np.tile(teal * 1.1, (len(p), 1)), lime, .5 + .7 * np.cos(np.arctan2(p[:, 0], p[:, 2] - .265) * 40)))
    nectar = lambda p: np.maximum((mouth(p) - .84) * .16, np.abs(p[:, 1] + .070 + .006 * np.sin(p[:, 0] * 40) * np.sin(p[:, 2] * 34)) - .012)
    m.part("Lower", nectar, (-.28, -.12, -.06), (.28, -.03, .60), .012, 500, material("#ffb02e", .2, glow=("#ff9a1e", 1.6)))

    # upper jaw: the lid, an arched leaf with a keel, pointed in front
    m.node("Upper", (0, 0, .02), "Head")

    def arch(p):
        u = np.clip((p[:, 2] + .03) / .62, 0, 1)
        top = .035 + .125 * np.sin(np.pi * u ** .8) - .02 * u
        frill = .012 * np.sin(np.arctan2(p[:, 0], p[:, 2] - .265) * 11) * smoothstep(.7, 1.05, mouth(p))
        return top * (1 - .62 * np.clip(mouth(p), 0, 1.3) ** 2) + .026 * np.exp(-(p[:, 0] / .022) ** 2) + frill
    lid = lambda p: np.maximum((mouth(p) - 1.12) * .16, (np.abs(p[:, 1] - arch(p)) - .017) * .75)

    def leafy(p, n):
        a = np.arctan2(np.abs(p[:, 0]), p[:, 2] + .10)
        veins = np.cos(p[:, 2] * 62 - np.abs(p[:, 0]) * 70) > .72
        c = blend(np.tile(teal, (len(p), 1)), violet, mouth(p) * 2.6 - 1.7)
        c = np.where((veins | (np.abs(p[:, 0]) < .014))[:, None], c * .50 + .10 * violet, c)
        return np.where((p[:, 1] < arch(p) - .008)[:, None], linear("#8a2f78") * (1 - .3 * veins[:, None]), c)
    m.part("Upper", lid, (-.31, -.06, -.10), (.31, .25, .70), .0095, 2400, plain, leafy)
    # thorns of uneven length, bent like claws; they grow from the edge of the lid and from the rim of the jug
    dark = lambda y: lambda p, n: blend(np.tile(plum, (len(p), 1)), lime, np.abs(p[:, 1] - y) * 13 - .35)

    def claws(angles, sizes, y, way, grow):
        out = []
        for q, k in zip(angles, sizes):
            for s in ((1, -1) if q else (1,)):
                x, z = rim(np.radians(q) * s, grow)
                x2, z2 = rim(np.radians(q) * s, grow + .10)
                x3, z3 = rim(np.radians(q) * s, grow - .02)
                out.append(path([(x, y, z), (x2, y + way * .050 * k, z2), (x3, y + way * .110 * k, z3)], [.019 * (.6 + .4 * k), .012, .0028]))
        return union(*out)
    m.part("Upper", claws((0, 34, 62, 100), (1.15, .75, 1.0, .6), .045, -1, 1.06), (-.33, -.12, -.05), (.33, .10, .68), .0085, 1000, material("#ffffff", .3), dark(.045))
    m.part("Lower", claws((17, 48, 80), (.55, .45, .5), .010, 1, .97), (-.33, -.03, -.05), (.33, .13, .68), .0085, 800, material("#ffffff", .3), dark(.010))
    # narrow eyes that glow like the nectar, below two leaves that frown
    eye = V(.098, .135, .335)
    tilt = rot(x=28, y=24, z=26)
    m.part("Upper", both(ellipsoid(eye, (.047, .022, .030), tilt)), (-.2, .05, .2), (.2, .24, .45), .007, 420, material("#ffc23d", .2, glow=("#ffa51e", 1.1)))
    m.part("Upper", both(ellipsoid(eye + tilt @ V(0, .001, .017), (.0085, .019, .017), tilt)), (-.2, .05, .2), (.2, .24, .45), .0045, 260, material("#160a1e", .1))
    m.part("Upper", both(leaf(tuple(eye + V(-.070, .000, .030)), tuple(eye + V(.080, .070, -.045)), .034, .010, .012)), (-.3, .05, .15), (.3, .30, .48), .007, 420, plain, lambda p, n: np.tile(violet * .8, (len(p), 1)))
    m.save()


def torch():
    """Checkpoint: a carved post with a bowl. The game lights the fire."""
    m = Model("Torch")
    m.node("Torch")
    post = lambda p: np.maximum(np.hypot(p[:, 0], p[:, 2]) - (.105 + .014 * np.cos(p[:, 1] * 26)), np.abs(p[:, 1] - .55) - .55) * .8
    ang = lambda p: np.arctan2(p[:, 0], p[:, 2])
    eyes = both(sphere((.052, .80, .115), .032))
    mouth = lambda p: np.maximum(np.maximum(np.abs(p[:, 1] - .67) - .032, np.abs(p[:, 0]) - .062), .06 - p[:, 2])
    nose = ellipsoid((0, .745, .115), (.022, .045, .03))
    m.part("Torch", smooth(.01, cut(post, eyes, mouth, k=.008), nose), (-.2, -.02, -.2), (.2, 1.12, .2), .011, 3200, material("#8a5a34", .85),
           lambda p, n: (.80 + .2 * np.sin(p[:, 1] * 70 + 3 * np.sin(ang(p) * 3)))[:, None])
    bowl = cut(ellipsoid((0, 1.22, 0), (.22, .15, .22)), ellipsoid((0, 1.29, 0), (.185, .13, .185)), below(-1.22, (0, -1, 0)), k=.01)
    m.part("Torch", bowl, (-.25, 1.02, -.25), (.25, 1.3, .25), .011, 1500, material("#4d5258", .5, .6))
    m.part("Torch", torus((0, 1.035, 0), .11, .028), (-.16, .98, -.16), (.16, 1.1, .16), .010, 500, material("#e8b84a", .3, 1))
    m.save()


def vine():
    """One metre of vine that repeats; the origin is at its top."""
    m = Model("Vine")
    m.node("Vine")
    tw = 2 * np.pi

    def strand(phase):
        return lambda p: np.hypot(p[:, 0] - .022 * np.cos(tw * 2 * p[:, 1] + phase), p[:, 2] - .022 * np.sin(tw * 2 * p[:, 1] + phase)) * .92 - .027
    rope = lambda p: np.maximum(union(strand(0), strand(tw / 3), strand(2 * tw / 3))(p), np.maximum(p[:, 1] - .0, -1 - p[:, 1]))
    m.part("Vine", rope, (-.08, -1.03, -.08), (.08, .03, .08), .009, 1100, material("#55702c", .75), field=lambda p: union(strand(0), strand(tw / 3), strand(2 * tw / 3))(p))
    for i in range(5):
        a, y = i * 2.4, -.1 - i * .19
        d = V(np.sin(a), 0, np.cos(a))
        m.part("Vine", leaf(tuple(d * .03 + (0, y, 0)), tuple(d * .20 + (0, y - .07, 0)), .050, .004, .02), (-.24, y - .13, -.24), (.24, y + .08, .24), .0055, 150, material("#4b9a35", .5))
    m.save()


ALL = dict(travellantern=travellantern, mango=mango, lantern=lantern, crab=crab, torch=torch, vine=vine, glowflower=glowflower, skyring=skyring, totem=totem, hookring=hookring, shell=shell, toucan=toucan, snapvine=snapvine, gadgets=gadgets, metalcrate=metalcrate, windchime=windchime)
for name in sys.argv[1:] or ALL:
    ALL[name]()
