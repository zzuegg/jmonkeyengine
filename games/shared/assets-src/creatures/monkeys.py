"""Creatures with the skeleton of the monkeys: they have the shared clips of the cast, and more of their own."""
import os
import numpy as np
from creature import MATERIALS, MONKEY, OUT
from build import Export, f4                                                          # noqa: F401
from anim import conj, ease, keys, mul, quat, solve
from cast import Baron, each, wave_between
from clips import CLIPS, blink, loop, squash, stand, tuck
from rig import INDEX
from sdf import *
from shapes import Monkey, Part, lock, mix, rgb, smoothstep, spline

sin, cos, pi = np.sin, np.cos, np.pi
MATERIALS.update({"Lacquer": (.30, 0, None, 1), "Candy": (.30, 0, None, 1), "Harlequin": (.30, 0, None, 1), "Leaf": (.55, 0, None, 1), "Cork": (.9, 0, "skin", 14)})
PAINTED = {"Candy": "candy_color.png", "Harlequin": "harlequin_color.png"}
UNUSED = ("Kart_", "Climb", "Swim", "IdleScratch", "Ride", "Carry", "Throw")


class CreatureExport(Export):
    def material(self, name):
        new = name not in self.index
        i = super().material(name)
        if new and name in PAINTED:
            self.materials[i]["pbrMetallicRoughness"]["baseColorTexture"] = self.texture("../Textures/" + PAINTED[name])
        return i

    def clips(self):
        return {k: v for k, v in {**CLIPS, **self.m.clips()}.items() if not k.startswith(UNUSED)}


def write(m, out=OUT):
    folder = os.path.join(out, m.name)
    os.makedirs(folder, exist_ok=True)
    e = CreatureExport(m, MONKEY)
    e.run(folder, m.name)
    print("%-10s %6d triangles %8d bytes  height %.2f" % (m.name, e.triangles, len(e.g.bin), e.high[1]), flush=True)
    return dict(name=m.name, title=m.title, model="Models/Creatures/%s/%s.gltf" % (m.name, m.name), height=round(float(e.high[1]), 3), radius=round(float(m.radius()), 3),
                kartScale=1, vineDistance=round(m.rig.vine * m.size, 3), color=m.accent_color, clipSpeed=round(1 / (m.rig.leg * m.size) ** .5, 3))


class Acrobat(Monkey):
    """A vain tin acrobat: painted shells on brass joints, a spring for a waist, and the key that drives it all."""
    name, title, size = "WindUpAcrobat", "Wind-up acrobat", 1.08
    red, cream, gold, copper, dark = "#c3202f", "#f6e7c4", "#e2ac45", "#a5552b", "#2a2030"
    skin_color, lid_color, accent_color = "#f0bd84", "#c3202f", "#c3202f"
    iris, iris_size, pupil_size = ("#3fa79a", "#14504f"), .9, 1.0
    proportions = dict(leg=1.06, torso=1.06, shoulders=1.14, hips=.90, arm=1.06, hand=1.10, foot=1.10, head=1.0, neck=1.15, vine=.2)
    has_tail, cuff_locks, chest_tufts = False, False, False
    mouth_w, mouth_curve = .070, 5.0
    ear_scale = (.80, .80, 1.1)

    def hair_rings(self):
        return []

    def extra_locks(self):
        return []

    def face_details(self, face):
        return face

    def dress(self):
        self.covered, self.covering = [], []
        J, T = self.J, self.rig.trunk
        waist, ribs = T((0, .468, 0))[1], T((0, .572, 0))[1]
        self.waist, self.ribs = waist, ribs
        chest = smooth(.03, ellipsoid(T((0, .640, -.006)), (.132, .098, .092)), ellipsoid(T((0, .600, -.002)), (.112, .080, .084)))
        chest = rounded(.006, chest, lambda p: ribs - p[:, 1])
        hips = smooth(.02, ellipsoid(T((0, .428, -.005)), (.098, .060, .084)), both(sphere(J["thigh_L"] + (0, -.004, 0), .056)))
        hips = rounded(.006, hips, lambda p: p[:, 1] - waist)
        a = np.linspace(0, 2 * pi * 4.25, 90)
        coil = path([(.056 * cos(q), waist - .012 + (ribs - waist + .024) * q / a[-1], .056 * sin(q) - .004) for q in a], [.0082] * len(a))
        rivets = [(r * sin(q), y, d * cos(q) - .004) for r, d, y in ((.1165, .0875, ribs + .016),) for q in np.arange(12) * pi / 6 + pi / 12]

        u, f, w = J["upperArm_L"], J["foreArm_L"], J["hand_L"]
        d, e = (f - u) / np.linalg.norm(f - u), (w - f) / np.linalg.norm(w - f)
        upper = cylinder(u + d * .010, f - d * .018, .034, .027, .008)
        lower = smooth(.008, cylinder(f + e * .016, w - e * .030, .026, .031, .006), cylinder(w - e * .040, w - e * .012, .034, .043, .005))
        t, k, n = J["thigh_L"], J["shin_L"], J["foot_L"]
        g, h = (k - t) / np.linalg.norm(k - t), (n - k) / np.linalg.norm(n - k)
        thigh = smooth(.01, cylinder(t + g * .020, k - g * .020, .047, .033, .010), sphere(t + g * .03, .046))
        shin = cylinder(k + h * .016, n - h * .010, .031, .038, .007)
        boot = cut(self.at_foot(smooth(.020, cylinder((.088, .030, -.014), (.088, .112, -.014), .036, .042, .006), ellipsoid((.089, .030, -.015), (.040, .034, .048)), ellipsoid((.094, .030, .068), (.046, .032, .062)))), below(.001))
        sole = lambda p: rounded(.003, inflate(boot, .0045), lambda q: q[:, 1] - .014, lambda q: .0005 - q[:, 1])(p)
        gold = [sphere(u, .040), sphere(f, .029), ring(w - e * .013, e, .040, .0055), ]
        leg_gold = [sphere(k, .034)]

        key = J["tail1"] + (0, .012, -.012)
        bow = lambda s: ring(key + (s * .040, 0, -.088), (0, 0, 1), .030, .0095, .75)
        self.key = smooth(.006, cylinder(key + (0, 0, .03), key + (0, 0, -.070), .0125, .0125, .003), cylinder(key + (0, 0, -.038), key + (0, 0, -.050), .022, .022, .003), box(key + (0, 0, -.085), (.022, .014, .009), .005), bow(1), bow(-1))
        body = [chest, hips, both(union(upper, lower, thigh, shin, boot, *gold, *leg_gold)), coil]
        self.fur_body = union(*body)

        # on the head: a small round cap with a pompon, a waxed moustache, screws for ears
        c, tilt = V(.030, 1.118, -.020), rot(x=-8, z=-14)
        up = tilt @ V(0, 1, 0)
        cap = smooth(.006, cylinder(c - up * .035, c + up * .050, .078, .066, .008), ellipsoid(c + up * .048, (.064, .012, .064), tilt))
        band = ring(c - up * .020, up, .0775, .0085, 1.0)
        pompon = sphere(c + up * .074, .024)
        curl = path([tuple(q) for q in spline([(.006, .902, .196), (.045, .893, .190), (.092, .905, .152), (.124, .938, .128), (.112, .962, .136), (.094, .948, .146)], 6)], list(np.interp(np.linspace(0, 1, 31), [0, .25, .7, 1], [.012, .0165, .0085, .0045])))
        self.covering = [self.at_head(cap)]

        L = lambda name, shape, joint, paint, tri, step=.0032, **kw: Part(name, "Lacquer", shape, self.on(joint) if isinstance(joint, str) else joint, paint, step, tri, **kw)
        self.clothes = [
            Part("Chest", "Harlequin", chest, self.on("chest"), self.flat("#ffffff"), .0032, 2600, uv=self.around),
            Part("Collar", "Metal", lambda p: np.hypot(chest(p), p[:, 1] - J["neck"][1] + .012) - .0070, self.on("chest"), self.flat(self.gold), .0030, 1000),
            L("Hips", hips, "hips", self.paint_hips, 1800),
            Part("Waist", "Metal", coil, lambda p: self.rig.chain(p, ["hips", "spine", "chest"], J["neck"], .05), self.flat("#c9ced8"), .0032, 4200),
            Part("Rivets", "Metal", union(*[sphere(q, .0062) for q in rivets]), self.on("chest"), self.flat(self.gold), .0022, 700),
            Part("Neck", "Metal", union(*[ring(T((0, .708, -.003)) + (0, .0135 * i, 0), (0, 1, 0), .042 + .001 * i, .0088) for i in range(10)]), lambda p: self.rig.chain(p, ["chest", "neck", "head"], J["head"] + (0, .2, 0), .03), self.flat("#c9ced8"), .0032, 1600),
            Part("UpperArm", "Candy", upper, self.on("upperArm_L"), self.flat("#ffffff"), .0034, 500, True, uv=self.bands(u, d, .062)),
            Part("ForeArm", "Candy", lower, self.on("foreArm_L"), self.flat("#ffffff"), .0034, 900, True, uv=self.bands(f, e, .062)),
            Part("Shoulder", "Metal", gold[0], self.on("upperArm_L"), self.flat(self.gold), .0030, 500, True), Part("Elbow", "Metal", gold[1], self.on("foreArm_L"), self.flat(self.gold), .0030, 400, True),
            Part("Cuff", "Metal", gold[2], self.on("foreArm_L"), self.flat(self.gold), .0026, 600, True),
            L("Thigh", thigh, "thigh_L", self.flat(self.cream), 900, pair=True), Part("Shin", "Candy", shin, self.on("shin_L"), self.flat("#ffffff"), .0034, 600, True, uv=self.bands(k, h, .050)),
            Part("Knee", "Metal", leg_gold[0], self.on("shin_L"), self.flat(self.gold), .0030, 450, True),
            L("Boot", boot, lambda p: self.rig.chain(p, ["foot_L", "toes_L"], J["toes_L"] + (0, 0, .07), .016), self.flat(self.dark), 1500, pair=True),
            Part("Sole", "Metal", sole, lambda p: self.rig.chain(p, ["foot_L", "toes_L"], J["toes_L"] + (0, 0, .07), .016), self.flat(self.gold), .0030, 800, True),
            Part("Key", "Metal", self.key, self.on("tail1"), self.flat(self.gold), .0026, 2200),
            Part("Seam", "Metal", intersect(lambda p: np.hypot(self.fur_head(p), self.to_head(p)[:, 2] + .035) - .0050, inflate(self.fur_head, .004)), self.on("head"), self.flat(self.gold), .0028, 1300),
            L("Cap", self.at_head(cap), "head", self.flat(self.red), 1500), Part("CapBand", "Metal", self.at_head(band), self.on("head"), self.flat(self.gold), .0028, 900),
            Part("Pompon", "Cloth", self.at_head(lambda p: pompon(p) + .0016 * sin(p[:, 0] * 420) * sin(p[:, 1] * 420) * sin(p[:, 2] * 420)), self.on("head"), self.flat(self.cream), .0024, 1300),
            L("Moustache", self.at_head(curl), "head", self.flat(self.dark), 900, .0024, pair=True)]

    def around(self, p):
        """The harlequin pattern, the same on both sides."""
        return np.stack([np.abs(np.arctan2(p[:, 0], p[:, 2] + .004)) / pi * 6, (p[:, 1] - self.ribs) / .115], 1)

    @staticmethod
    def bands(start, along, width):
        return lambda p: np.stack([p[:, 0], (p - start) @ along / width], 1)

    def paint_hips(self, p, n):
        c = np.tile(rgb(self.red), (len(p), 1))
        return mix(c, rgb(self.gold), smoothstep(self.waist - .020, self.waist - .017, p[:, 1]))

    def paint_head(self, p, n):
        q = self.to_head(p)
        # painted hair, darker towards the neck
        return mix(np.tile(rgb(self.copper), (len(p), 1)), rgb(self.copper) * .62, smoothstep(.98, .82, q[:, 1]) * .8)

    def paint_face(self, p, n):
        c = super().paint_face(p, n)
        q = self.to_head(p)
        cheek = np.hypot(np.abs(q[:, 0]) - .098, q[:, 1] - .888) + 9 * (q[:, 2] < .05)
        return mix(c, rgb("#e0483f"), smoothstep(.031, .015, cheek))

    def body_fur_scale(self, p):
        return 0.0

    def parts(self):
        keep = {"Face", "Ear", "Hand", "LidUp", "LidLow", "Brow", "Mouth", "Tongue", "Teeth", "HeadFur"}
        out = []
        for part in super().parts():
            if part.name in {c.name for c in self.clothes}:
                out.append(part)
            elif part.name in keep:
                part.fur = None
                if part.material in ("Fur", "Skin"):
                    part.material = "Lacquer"
                if part.name == "HeadFur":
                    part.name, part.triangles = "Head", 3000
                if part.name == "Hand":
                    part.paint = self.flat("#f7f3ea")
                if part.name == "Brow":
                    part.paint = self.flat(self.dark)
                out.append(part)
        return out

    def solid(self):
        return union(self.fur_body, self.fur_head, self.face, both(self.hand), both(self.ear), *self.covering)

    def posture(self):
        return each(aSo=5, hp=-3)

    # --- movement ---------------------------------------------------------------------------------

    TURNS = {"Idle": 2, "Walk": 1, "Run": 1, "Fall": 1, "WindDown": 3, "WindUp": 8, "Beaten": 10, "Tumble": 1, "Bow": 2}

    def finish(self, name, times, rot):
        """Turns the key, half a turn at a time so that loops close, and lets the body come apart."""
        u = times / times[-1]
        turns = self.TURNS.get(name, max(1, round(times[-1] / 1.0)))
        if name == "WindDown":
            u = 1 - (1 - np.minimum(u / .86, 1)) ** 1.6
        if name == "WindUp":
            u = np.minimum(u / .7, 1) ** 1.3
        for i in range(len(times)):
            rot[i, INDEX["tail1"]] = quat((0, 0, 1), -180 * turns * u[i])
        moved = {j: np.zeros((len(times), 3)) for j in ("spine", "chest", "head", "upperArm_L", "upperArm_R")}
        if name in ("WindUp", "Beaten", "Hurt"):
            t = times
            stretch = {"WindUp": .03 * np.exp(-6 * np.maximum(t - .75, 0)) * sin(np.maximum(t - .75, 0) * 38), "Hurt": .05 * np.exp(-7 * t) * sin(t * 34)}.get(name)
            if name == "Beaten":
                pop = np.maximum(t - .30, 0)
                stretch = .16 * (1 - np.exp(-22 * pop)) * (np.exp(-3.2 * pop) * (1 + .5 * cos(pop * 30)) / 1.5)
                neck = np.maximum(t - .36, 0)
                moved["head"][:, 1] = .13 * (1 - np.exp(-24 * neck)) * (.35 + .65 * np.exp(-3 * neck) * (1 + .5 * cos(neck * 36)) / 1.5)
                drop = np.maximum(t - .70, 0)
                for s, m in (("L", 1), ("R", -1)):
                    late = np.maximum(drop - (.10 if s == "R" else 0), 0)
                    moved["upperArm_" + s][:, 1] = -np.minimum(4.5 * late ** 2, .22)
                    moved["upperArm_" + s][:, 0] = m * np.minimum(.5 * late, .10)
            moved["spine"][:, 1] = moved["chest"][:, 1] = stretch
        return moved

    def clips(self):
        tick = lambda u, n: (np.floor(u * n) + np.clip((u * n % 1) / .22, 0, 1) + .22 * sin(np.clip((u * n % 1 - .22) / .30, 0, 1) * 2 * pi) * (1 - np.clip((u * n % 1 - .22) / .30, 0, 1))) / n

        def idle(u, t):
            """Moves in ticks, like a clock: looks left and right, and twirls a hand."""
            k = 2 * pi * tick(u, 8)
            b = sin(2 * k)
            return dict(stand, **each(hy=-.020 + .007 * abs(sin(k * 2)), sp=-4, np=-2, nr=5 * cos(k), nw=26 * sin(k), sr=3 * cos(k), hr=-2 * cos(k), aSo=30, aSe=58, aSs=2, aSt=32, fS=.35, lid=blink(t, .55, 1.85), low=.3, brow=.6 + .2 * b, jaw=2)
                        ) | dict(aRs=26 + 9 * b, aRe=88 + 16 * sin(k), aLs=-12, aLo=44, aLe=104, fL=.8)
        proud = dict(stand, **each(hy=-.010, sp=-12, np=-10, aSs=20, aSo=92, aSe=128, aSt=-88, fS=1, lSx=.05, lSw=20, brow=.9, lid=.45, low=.4, jaw=6, shS=10))
        ta_da = dict(stand, **each(hy=-.040, sp=-14, np=-16, aSs=150, aSo=52, aSe=6, fS=.02, shS=16, brow=1, lid=.25, low=.6, jaw=22), lLz=.13, lLp=-14, hp=-6)
        bow = dict(stand, **each(hy=-.075, hp=30, sp=46, np=10, lid=.9, low=.5, brow=.6), lLz=.16, lLp=-18, aRs=64, aRo=4, aRe=96, aRt=50, aLs=-46, aLo=62, aLe=10, fL=.1)

        def tumble(u, t):
            """One somersault after another."""
            return dict(tuck, **each(aSs=70, aSe=96, lid=.2, jaw=12, brow=.9), hp=360 * u)

        def down(t):
            """Everything slows, ticks and sinks."""
            u = t / 2.6
            k = 1 - (1 - min(1, u / .86)) ** 1.35
            n = tick(min(k, .999), 6)
            shake = sin(t * 40) * .8 * (u < .8) * (u > .3)
            w = n * n * (3 - 2 * n)
            a = dict(stand, **each(sp=-4, np=-2, aSo=30, aSe=58, aSs=8, brow=.6, lid=.1))
            b = dict(stand, **each(hy=-.075, hp=6, sp=48, np=34, aSs=54, aSo=6, aSe=6, aSt=0, fS=.25, lid=.78, low=.2, brow=.0, ba=-14, jaw=12, lSk=16, shS=-8))
            p = {j: a.get(j, 0) * (1 - w) + b.get(j, 0) * w for j in {*a, *b}}
            p["nr"] = 9 * w + shake
            p["sr"] = 5 * w - shake
            return p
        slumped = down(2.6)
        jerk = lambda i: dict(slumped, sp=48 - 9 * i, np=34 - 8 * i, sr=6 * (-1) ** i, lid=.7 - .12 * i, aLs=54 - 6 * i, aRs=54 - 6 * i)
        up = keys((0, slumped), *[(.12 + .11 * i, jerk(i)) for i in range(5)], (.74, dict(squash, sp=24)), (.86, dict(proud, hy=.012, sp=-18)), (1.0, dict(proud, sp=-9)), (1.35, proud), (1.7, stand))
        stiff = dict(stand, **each(hy=.004, sp=-10, np=-16, aSs=20, aSo=80, aSe=2, fS=0, lid=-.1, low=0, brow=1.3, jaw=24, shS=14))
        beaten = keys((0, dict(stand, **each(lid=1, jaw=18, sp=-14))), (.08, stiff), (.16, dict(stiff, sr=7, nr=-9)), (.22, dict(stiff, sr=-7, nr=9)), (.29, dict(stiff, sp=-2)), (.40, dict(stiff, sp=-24, np=-20, nw=60, aLs=120, aRs=100)),
                      (.62, dict(stiff, sp=12, np=20, nw=-40, nr=20, aLs=60, aRs=80, lid=.3)), (.86, dict(stiff, sp=20, np=24, nw=30, nr=-18, hy=-.06, aSo=30, lid=.5, lLk=20)),
                      (1.20, dict(slumped, hy=-.200, hz=-.02, hp=20, sp=66, np=40, nr=26, lLz=.10, lRz=-.10, lLk=30, lRk=30, lid=.9)), (1.32, dict(slumped, hy=-.190, hz=-.02, hp=20, sp=60, np=36, nr=26, lLz=.10, lRz=-.10, lLk=30, lRk=30, lid=1)),
                      (1.6, dict(slumped, hy=-.200, hz=-.02, hp=20, sp=64, np=40, nr=26, lLz=.10, lRz=-.10, lLk=30, lRk=30, lid=1)))
        return {"Idle": loop(2.4, idle), "Pose": keys((0, stand), (.16, squash), (.34, dict(proud, hy=.0)), (.46, dict(proud, sp=-8)), (.9, proud), (1.0, dict(proud, sr=10, nw=30)), (1.4, dict(proud, sr=10, nw=30)), (1.5, dict(proud, sr=-10, nw=-30)), (1.9, dict(proud, sr=-10, nw=-30)), (2.2, stand)),
                "Bow": keys((0, stand), (.18, ta_da), (.55, ta_da), (.85, bow), (1.25, bow), (1.6, stand)), "Tumble": loop(.55, tumble),
                "WindDown": (2.6, down), "WindUp": up, "Beaten": beaten, "Victory": keys((0, stand), (.16, squash), (.36, ta_da), (1.6, ta_da), (2.0, stand))}


def acrobat(out):
    return write(Acrobat(), out)


class Howler(Monkey):
    """The tenor of the treetops: stout and hoarse, a pouch at the throat, a laurel wreath, and corks in his own ears."""
    name, title, size = "Howler", "Howler", 1.06
    fur, fur_tip, fur_belly = "#8a3a1c", "#c8682c", "#c9793a"
    skin_color, lid_color, hand_color, foot_color, accent_color = "#5b4340", "#6d4d48", "#4a3634", "#4a3634", "#c8682c"
    pouch_color = "#c4685e"
    iris, iris_size, pupil_size = ("#e0a32c", "#7a4310"), .92, .85
    eye, eye_r = (.060, .972, .128), .043
    fur_length, head_fur_length = .021, .018
    proportions = dict(leg=.80, torso=.98, shoulders=1.36, hips=1.12, depth=1.12, arm=1.16, hand=1.18, foot=1.12, head=1.10, neck=.85, head_forward=.030)
    chest, belly, pelvis = (1.10, 1.02, 1.10), (1.18, 1.05, 1.18), (1.05, 1, 1.05)
    arm_r, leg_r = (1.25, 1.18, 1.22, 1.15), (1.10, 1.08, 1.08, 1.05)
    tail_r = (.040, .034, .030, .032, .020)
    skull, jowl = (.160, .150, .158), (.090, .078, .090)
    muzzle, muzzle_at, mouth_w, mouth_y, mouth_curve, mouth_z = (1.02, 1.18, 1.10), (0, -.004, .006), .080, .848, -3.0, .100
    ear_scale = (.74, .78, .9)
    brow_y, brow_width = -.004, 1.55
    hair_lift = .45

    def __init__(self):
        super().__init__()
        self.build_pouch()

    def hair_rings(self):
        return [(20, 7, .040, .026), (45, 11, .044, .028), (70, 13, .044, .028)]

    def hair_sweep(self, d, tilt):
        return V(.5 * d[0], .15, -.9)

    def extra_locks(self):
        """A beard like a ruff, all around the jaw."""
        out = []
        for ring_, (n, length, drop) in enumerate(((8, .080, .0), (7, .092, -.020))):
            for i in range(n):
                a = np.radians(80 + 78 * i / (n - 1))    # 90 is to the side, 180 below the chin
                b = V(.142 * sin(a), .885 + .085 * cos(a) + drop, .040 - .030 * ring_)
                out.append(both(lock(b, b + V(sin(a), cos(a), .16 - .3 * ring_) * length, .027, (0, 0, .012))))
        return out

    def brow_ridge(self):
        x, y, _ = self.eye
        return both(ellipsoid((x - .004, y + .050 + self.brow_y, .138), (.062, .022, .036), rot(z=8)))

    def dress(self):
        self.covered, self.covering = [], []
        S, K = V(0, .955, .0), V(*self.skull)
        leaves = []
        for row in (0, 1):
            for i in range(9):
                a = np.radians(24 + 17.0 * i + 8 * row)
                th = np.radians(56 + 5 * row - 8 * cos(a))
                d = V(sin(th) * sin(a), cos(th), sin(th) * cos(a))
                r = rot(y=float(np.degrees(a))) @ rot(x=-38 + 22 * row) @ rot(z=62 - 34 * row)
                leaves.append((S + d * (K + .030), r))
        leaf = lambda c, r: ellipsoid(c + r @ V(0, .010, 0), (.0155, .037, .0055), r)
        wreath = both(smooth(.004, *[leaf(c, r) for c, r in leaves]))
        berries = both(union(*[sphere(c + r @ V(.012, -.014, .010), .0095) for c, r in leaves[1:8:2]]))
        turn_ = rot(*self.ear_turn)
        ear = V(*self.ear_at()) + V(.041 * self.ear_scale[0] + .002, .008, .010)
        n = turn_ @ V(0, 0, 1)
        cork = cylinder(ear - n * .004, ear + n * .046, .019, .025, .005)
        self.covering = [self.at_head(wreath)]

        def green(p, n):
            q = self.to_head(p)
            return mix(np.tile(rgb("#4d7f2c"), (len(p), 1)), rgb("#9cbf48"), .5 + .5 * sin(q[:, 1] * 70 + q[:, 2] * 40))

        def corky(p, n):
            q = p * 260
            return mix(np.tile(rgb("#d0a06a"), (len(p), 1)), rgb("#8a5f38"), smoothstep(.45, .9, sin(q[:, 0] + 2 * sin(q[:, 1])) * sin(q[:, 1] * 1.3 + q[:, 2])))
        self.clothes = [Part("Wreath", "Leaf", self.at_head(wreath), self.on("head"), green, .0030, 4200),
                        Part("Berries", "Lacquer", self.at_head(berries), self.on("head"), self.flat("#c3262b"), .0028, 700),
                        Part("Cork", "Cork", self.at_head(cork), self.on("ear_L"), corky, .0028, 500, True)]

    def build_pouch(self):
        """The bare skin of the throat. It hangs on a joint that other monkeys use for a scarf, and grows with it."""
        at = self.J["head"] * (0, 1, 0) + V(0, -.012, self.rig.trunk((0, .70, .062))[2] + .012)
        self.rig.pos["scarf1_L"] = self.J["scarf1_L"] = self.root_ = at
        self.pouch = smooth(.02, ellipsoid(at + (0, -.022, .044), (.066, .054, .052)), ellipsoid(at + (0, .012, .010), (.058, .040, .040)))
        inside = lambda p: smoothstep(-.006, .030, p[:, 2] - at[2])[:, None]
        weights = lambda p: self.on("scarf1_L")(p) * inside(p) + self.on("neck")(p) * (1 - inside(p))

        def paint(p, n):
            q = p - at
            veins = smoothstep(.82, 1, sin(q[:, 0] * 85 + 3 * sin(q[:, 1] * 60)))
            return mix(mix(np.tile(rgb(self.pouch_color), (len(p), 1)), rgb("#b04a44"), veins * .45), rgb(self.skin_color), smoothstep(.010, -.012, q[:, 2]))
        self.clothes.append(Part("Pouch", "Skin", self.pouch, weights, paint, .0032, 2200, shade=.82))
        self.covering.append(self.pouch)

    def posture(self):
        return each(aSo=9, sp=5, np=-4)

    # --- movement ---------------------------------------------------------------------------------

    FULL = 2.9

    def swell(self, name, times):
        t, end = times, times[-1]
        u = t / end
        full = self.FULL
        size = {"Idle": .80 + .12 * sin(4 * pi * u), "Inhale": .74 + (full - .74) * smoothstep(.16, .86, t),
                "Howl": full - .10 + .09 * cos(8 * pi * u), "Stunned": .72 + .05 * sin(4 * pi * u),
                "Hurt": .74 + .8 * np.exp(-9 * t) * sin(np.minimum(t * 14, pi)),
                "Beaten": .74 + 2.7 * smoothstep(0, .42, t) * smoothstep(1.28, .55, t)}.get(name)
        return {"scarf1_L": np.full(len(t), .74) if size is None else size}

    def finish(self, name, times, rot):
        rot[:, INDEX["scarf1_L"]] = quat((1, 0, 0), {"Howl": 28, "Inhale": 8}.get(name, 0))   # below the open mouth
        return {}

    def clips(self):
        def idle(u, t):
            """Conducts an orchestra that only he hears."""
            a, b = sin(2 * pi * u), sin(4 * pi * u)
            p = dict(stand, **each(hy=-.035 + .006 * b, hx=.016 * a, hr=-2.5 * a, sp=-2 - 2 * b, sr=3 * a, np=-6 + 3 * b, nw=12 * a, nr=4 * a, aSo=30, aSe=44, fS=.55, lSx=.040, lSw=20, lid=max(.38, blink(t, 1.0, 2.3)), low=.2, brow=.15, ba=6, jaw=3 + 3 * max(0, b), tph=u, twa=10, twp=5, tc=3))
            p.update(aRs=48 + 16 * b, aRo=26 + 12 * a, aRe=86 - 14 * b, fR=.75, aLs=-20, aLo=36, aLe=84, fL=.8)
            return p
        breath = dict(stand, **each(hy=-.030, hp=-7, hz=-.02, sp=-20, np=-22, aSs=-34, aSo=56, aSe=70, fS=.9, shS=14, lSx=.05, lSw=22, lid=.55, low=.6, brow=.9, ba=-8, jaw=12, ear=10, tp=-14, tc=-3))
        gather = dict(stand, **each(hy=-.075, hp=12, sp=18, np=6, aSs=16, aSo=24, aSe=40, fS=.4, lSx=.05, lSw=22, lid=.3, low=.2, brow=.3, ba=8, jaw=4))
        full = dict(breath, **each(sp=-24, np=-26, shS=20, lid=.75, jaw=2))
        inhale = keys((0, stand), (.16, gather), (.50, breath), (.80, full), (.92, dict(full, sp=-27, hy=-.024)), (1.0, full))

        def howl(u, t):
            """Leans into it; everything shakes."""
            s, c = sin(2 * pi * u * 4), cos(2 * pi * u * 4)
            return dict(stand, **each(hy=-.085 + .004 * s, hz=.02, hp=10, sp=8 + 1.5 * c, sr=1.0 * s, np=-34 + 2 * s, nr=2.0 * c, nw=1.5 * s, aSs=-46 + 3 * s, aSo=48 + 3 * c, aSe=26, fS=.05, shS=10, lSx=.075, lSw=26, lSk=22, lid=.92, low=.9, brow=1.1, ba=-12, jaw=40 + 3 * c, ear=-18 + 4 * s, tp=-34 + 3 * s, tc=-9, twa=4, tph=u))

        def stunned(u, t):
            """Sits on his bottom and sees stars."""
            a = 2 * pi * u
            return dict(stand, **each(hy=-.235, hz=-.05, hp=-6, sp=16 + 4 * cos(a), sr=7 * sin(a), np=8 + 10 * cos(a - .5), nr=15 * sin(a - .5), aSs=24, aSo=20, aSe=30, fS=.3, shS=-2, lSz=.20, lSy=.012, lSp=-34, lSk=20, lSx=.05, lSw=24, low=.35, brow=.9, ba=-14, jaw=14 + 3 * sin(2 * a), ear=14,
                                      ep=16 * sin(2 * a), ew=22 * cos(2 * a), tph=u, twa=5, tp=16, tc=-6))
        hit = dict(stand, **each(hy=-.050, hz=-.03, hp=-10, sp=-18, np=-20, aSs=40, aSo=66, aSe=50, fS=.05, lid=1.0, low=1, brow=.0, ba=14, jaw=24, ear=16))
        puffed = dict(tuck, **each(hy=.20, hp=-20, sp=-14, np=-26, aSs=10, aSo=96, aSe=6, fS=0, lid=-.1, low=0, brow=1.4, ba=-12, jaw=4, lSk=30))
        zoom = lambda y, turn_, roll, x: dict(puffed, hy=y, hx=x, hw=turn_, hr=roll, jaw=30)
        flat = dict(stand, **each(air=1, hy=-.335, hz=.02, hp=84, sp=4, np=-20, nr=16, aSs=168, aSo=34, aSe=16, fS=.2, lSp=62, lSx=.05, lid=1, low=1, brow=.1, ba=-10, jaw=12, tp=20, tc=-6))
        beaten = keys((0, dict(stand, **each(lid=0, jaw=10))), (.10, hit), (.42, puffed), (.55, dict(puffed, hy=.24)), (.72, zoom(.42, 160, 24, .10)), (.90, zoom(.34, 340, -26, -.10)), (1.08, zoom(.24, 560, 18, .06)), (1.26, dict(flat, hy=-.02, hw=720)), (1.40, dict(flat, hy=-.345, hw=720)), (1.50, dict(flat, hy=-.315, hw=720)), (1.60, dict(flat, hw=720)), (2.0, dict(flat, hw=720)))
        return {"Idle": loop(3.0, idle), "Inhale": inhale, "Howl": loop(.6, howl), "Stunned": loop(1.6, stunned),
                "Hurt": keys((0, dict(stand, **each(lid=.8))), (.09, hit), (.30, dict(hit, sp=-6, hz=0, np=-4)), (.5, stand)), "Beaten": beaten}


class Maestro(Howler):
    """The conductor of the treetops: huge, white-maned and never satisfied. He conducts at 120 beats a minute, two beats a second."""
    name, title, size = "MaestroHowl", "Maestro Howl", 2.14
    fur, fur_tip, fur_belly = "#5e2c1c", "#8f4a2a", None
    skin_color, lid_color, hand_color, foot_color, accent_color = "#574442", "#6b4d4b", "#453634", "#453634", "#8e2338"
    pouch_color, mane = "#c9655c", "#e6e0d6"
    cloth_color, red, gold = "#23202e", "#8e2338", "#f1ebdd"
    iris, iris_size, pupil_size = ("#8fb8c9", "#2f5468"), .88, .70
    proportions = dict(leg=.86, torso=1.04, shoulders=1.34, hips=1.10, depth=1.10, arm=1.18, hand=1.16, foot=1.16, head=1.02, neck=.85, head_forward=.036)
    fur_length, head_fur_length = .014, .016
    chest_tufts, cuff_locks, coat_sleeves = False, False, True
    hair_length, coat_length, brow_width = 1.0, .74, 1.8
    trim_weights, coat_tail_weights = Baron.trim_weights, Baron.coat_tail_weights
    body_triangles, face_triangles = 14000, 9000

    def hair_rings(self):
        return [(12, 5, .110, .038), (36, 9, .120, .036), (60, 13, .115, .034), (84, 13, .105, .032), (106, 13, .085, .030)]

    def hair_sweep(self, d, tilt):
        """Blown back, as if by his own music."""
        return V(1.5 * d[0], .30 + .5 * d[1], -1.0)

    def paint_head(self, p, n):
        q = self.to_head(p)
        beard = smoothstep(.935, .860, q[:, 1]) * smoothstep(-.04, .03, q[:, 2])
        return mix(np.tile(rgb(self.mane), (len(p), 1)), rgb("#a9988c"), beard * .8)

    def paint_brow(self, p, n):
        return np.tile(rgb("#f2ede4"), (len(p), 1))

    def dress(self):
        Baron.dress(self)
        J = self.J
        self.clothes = [c for c in self.clothes if c.name not in ("Hat", "HatBand", "Monocle", "Cravat", "Trousers")]
        self.clothes.insert(0, Part("Trousers", "Cloth", self.covering[0], self.body_weights, self.flat("#2d2936"), .0042, 4500))
        next(c for c in self.clothes if c.name == "Cuffs").paint = self.flat(self.red)
        low, high = self.rig.trunk((0, .462, 0))[1], self.rig.trunk((0, .700, 0))[1]
        shown = lambda p: .046 + .060 * smoothstep(low, high, p[:, 1]) ** .8       # the rest is below the coat, and as dark
        next(c for c in self.clothes if c.name == "Waistcoat").paint = lambda p, n: mix(np.tile(rgb(self.gold), (len(p), 1)), rgb(self.cloth_color), 1.0 * ((np.abs(p[:, 0]) > shown(p)) | (p[:, 2] < 0)))
        next(c for c in self.clothes if c.name == "Buttons").paint = self.flat("#e2b04c")
        self.covering = [f for i, f in enumerate(self.covering) if i != 2]
        c = self.front(.640, .020)
        tie = union(ellipsoid(c, (.013, .015, .012)), both(smooth(.004, cone(c + (.010, 0, 0), c + (.046, 0, -.004), .010, .024))))
        flat = lambda p: tie(V(.62, .62, 1.2) * (p - c) + c) * .8
        flower = J["chest"] * (0, 1, 0) + V(.074, .045, 0)
        z = np.linspace(.4, 0, 400)
        d = self.torso(np.stack([np.full(400, flower[0]), np.full(400, flower[1]), z], 1)) - .034
        flower[2] = z[np.argmax(d < 0)]
        petals = union(*[ellipsoid(flower + V(cos(a), sin(a), .2) * .013, (.0105, .0105, .008)) for a in np.arange(6) * pi / 3], sphere(flower + (0, 0, .006), .010))
        # half-moon glasses, low on the nose
        x, y, _ = self.eye
        at = V(x - .008, y - .062, .216)
        glasses = union(both(ring(at, (.12, .25, 1), .034, .0036)), path([(-.022, at[1] + .010, .222), (0, at[1] + .018, .226), (.022, at[1] + .010, .222)], [.0034] * 3))
        # the baton lies across the palm of the right hand
        w, f = J["hand_R"], (J["fingers1_R"] - J["hand_R"])
        f = f / np.linalg.norm(f)
        aim = f * .62 + V(.10, 0, .78)
        aim = aim / np.linalg.norm(aim)
        hold = w + f * .052 * self.rig.hand + V(.020, -.004, .006)
        self.clothes += [Part("Tie", "Cloth", flat, self.on("chest"), self.flat("#faf6ec"), .0032, 1000),
                         Part("Carnation", "Cloth", petals, self.on("chest"), self.flat("#d8293f"), .0030, 800),
                         Part("Glasses", "Metal", self.at_head(glasses), self.on("head"), self.flat("#e2b04c"), .0022, 1500),
                         Part("Baton", "Lacquer", cone(hold - aim * .02, hold + aim * .34, .0062, .0032), self.on("hand_R"), self.flat("#fbf7ee"), .0026, 500),
                         Part("BatonGrip", "Cork", cone(hold - aim * .062, hold + aim * .008, .0165, .0095), self.on("hand_R"), self.flat("#b98650"), .0028, 400)]

    def posture(self):
        return each(aSo=10, sp=2, np=-3)

    # --- movement ---------------------------------------------------------------------------------

    def swell(self, name, times):
        t = times
        full, rest = self.FULL, .74
        size = {"Idle": rest + .06 * sin(pi * t), "Phrase": 1.15 + .30 * np.abs(sin(2 * pi * t)) ** 2, "Inhale": rest + (full - rest) * smoothstep(.16, .86, t),
                "Howl": full - .10 + .09 * cos(8 * pi * t), "Stomp": rest + .7 * smoothstep(.0, .35, t) * smoothstep(.9, .5, t), "OffBeat": rest + .5 * np.exp(-((t - .55) / .12) ** 2),
                "Hurt": rest + .8 * np.exp(-9 * t) * sin(np.minimum(t * 14, pi)),
                "Beaten": rest + 2.4 * smoothstep(0, .50, t) * smoothstep(1.50, .60, t)}.get(name)
        return {"scarf1_L": np.full(len(t), rest) if size is None else size}

    def finish(self, name, times, rot):
        out = super().finish(name, times, rot)
        shut, _ = solve({"fR": .92}, self.rig)
        for j in ("fingers1_R", "fingers2_R", "thumb1_R", "thumb2_R"):   # he never lets go of the baton
            rot[:, INDEX[j]] = shut[INDEX[j]]
        return out

    # where the baton hand is on the four beats of a bar, and how high it swings on the way to the next
    BEATS = ((-.10, .520, .06), (.02, .570, .09), (-.29, .580, .10), (-.13, .640, .30))

    def beat(self, u, size=1.0, bar=4):
        """The right wrist at a time of a bar, as pose parameters."""
        k = u * bar
        i, f = int(k) % 4, k % 1
        a, b = self.BEATS[i], self.BEATS[(i + 1) % 4]
        e = ease(min(1, f / .9)) if i != 3 else ease(f)
        x, y = a[0] + (b[0] - a[0]) * e, a[1] + (b[1] - a[1]) * e + a[2] * sin(pi * f ** .85)
        mid = V(-.13, .60)
        x, y = mid + (V(x, y) - mid) * size
        return dict(pR=1, pRx=x, pRy=y + .02, pRz=.30 + .05 * cos(2 * pi * f) * size, pRe=-.35, hRx=-22 + 34 * np.exp(-((min(f, 1 - f)) / .13) ** 2) * size, fR=.92)

    def clips(self):
        base = dict(stand, **each(hy=-.030, sp=-2, np=-4, aSo=32, aSe=46, fS=.5, lSx=.045, lSw=20, lid=.42, low=.25, brow=.25, ba=4, jaw=3))
        bounce = lambda u, bar: abs(sin(pi * u * bar))                                         # 0 on every beat

        def idle(u, t):
            """One bar of four beats, almost bored: the left hand asks for more feeling."""
            a, h = sin(2 * pi * u), 1 - bounce(u, 4)
            p = dict(base, **each(hy=-.026 - .014 * h, hx=.014 * a, hr=-2 * a, sr=3 * a, sp=-3 + 3 * h, np=-4 + 4 * h, nw=10 * sin(2 * pi * u + .8), nr=4 * a, lid=max(.5, blink(t, 1.1)), tph=u, twa=9, twp=5, tc=2, scarf=4 * h))
            p.update(self.beat(u, .85))
            p.update(aLs=34 + 8 * a, aLo=40 + 6 * a, aLe=78 - 10 * a, aLt=-30, fL=.20 + .12 * a, lRp=-14 * (1 - h) * (1 - .3 * a))
            return p

        def phrase(u, t):
            """One bar with everything he has: both arms, both feet, and a grin."""
            a, b, h = sin(2 * pi * u), sin(4 * pi * u), 1 - bounce(u, 4)
            p = dict(base, **each(hy=-.030 - .050 * h, hx=.040 * b, hr=-6 * b, hp=4, sr=9 * b, sp=2 + 10 * h, sw=12 * a, np=-10 + 14 * h, nr=9 * b, nw=-8 * a, lid=.25, low=.45, brow=.9 - .6 * h, ba=8 * h, jaw=10 + 12 * h, lSx=.060, ear=6 * h, tph=2 * u, twa=16, twp=9, tp=-10, scarf=-10 + 16 * h))
            p.update(self.beat(u, 1.45))
            q = self.beat((u + .5) % 1, 1.2)
            p.update(pL=1, pLx=-q["pRx"] + .05, pLy=q["pRy"] + .02, pLz=q["pRz"], pLe=-.3, fL=.15 + .5 * h, hLx=-q["hRx"] * .6)
            for s, k in (("L", b), ("R", -b)):           # steps from foot to foot
                p["l%sy" % s] = .050 * max(0, k)
                p["l%sp" % s] = 16 * max(0, k)
            return p
        ready = self.beat(.93, 1.35)
        breath = dict(base, **each(hy=-.030, hp=-7, hz=-.02, sp=-18, np=-20, shS=14, lSx=.05, lSw=22, lid=.55, low=.6, brow=.9, ba=-8, jaw=12, ear=10, tp=-14, tc=-3), aLs=-34, aLo=62, aLe=60, fL=.1, aRs=60, aRo=66, aRe=60, aRt=-30)
        gather = dict(base, **each(hy=-.075, hp=12, sp=18, np=6, lSx=.05, lSw=22, lid=.3, low=.2, brow=.3, ba=8, jaw=4), aLs=30, aLo=20, aLe=60, aRs=36, aRo=20, aRe=70)
        full = dict(breath, **each(sp=-24, np=-26, shS=20, lid=.75, jaw=2), aRs=120, aRo=52, aRe=40)
        inhale = keys((0, base), (.16, gather), (.50, breath), (.80, full), (.92, dict(full, sp=-27, hy=-.024)), (1.0, full))

        def howl(u, t):
            """Eight shakes to two beats; the baton arm is flung forward on the beat."""
            s, c, h = sin(2 * pi * u * 8), cos(2 * pi * u * 8), .5 + .5 * cos(4 * pi * u)
            return dict(base, **each(hy=-.080 + .004 * s - .012 * h, hz=.02, hp=10, sp=6 + 1.5 * c + 4 * h, sr=1.0 * s, np=-34 + 2 * s, nr=2.0 * c, nw=1.5 * s, shS=10, lSx=.080, lSw=26, lSk=22, lid=.92, low=.9, brow=1.1, ba=-12, jaw=40 + 3 * c, ear=-18 + 4 * s, tp=-34 + 3 * s, tc=-9, twa=4, tph=u, scarf=-14 + 4 * s),
                        aLs=-46 + 3 * s, aLo=52 + 3 * c, aLe=26, fL=.05, aRs=96 - 22 * h, aRo=52, aRe=16 + 20 * (1 - h), aRt=-20, hRx=-10 + 20 * h)

        # Stomp: the foot is down at .5 s, on the beat
        knee = dict(base, **each(hy=-.010, hr=7, sr=-10, sp=-10, np=6, brow=.0, ba=16, jaw=6, lid=.3), hx=-.055, lLy=.20, lLz=.13, lLp=-14, lLk=20, aLs=-20, aLo=70, aLe=70, fL=1, aRs=150, aRo=40, aRe=30)
        down = dict(base, **each(hy=-.105, hr=-3, sr=4, sp=22, np=-14, brow=.0, ba=18, jaw=26, lid=.2, lSk=20), hx=.030, lLx=.075, lLz=.12, aLs=30, aLo=60, aLe=50, fL=1, aRs=58, aRo=26, aRe=6, scarf=24)
        stomp = keys((0, base), (.28, knee), (.40, dict(knee, lLy=.23, sp=-14)), (.50, down), (.58, dict(down, hy=-.120, sp=26)), (.72, dict(down, hy=-.085, sp=12, jaw=10)), (1.0, base))
        # Jump: off the ground at .25 s, back at .75 s
        crouch = dict(base, **each(hy=-.150, hp=20, sp=22, np=-20, lSk=26, lSx=.06, aSs=-44, aSo=40, aSe=20, brow=.1, ba=12, jaw=6))
        up = dict(base, **each(air=1, sp=-10, np=-10, aSs=140, aSo=58, aSe=22, fS=.1, lSy=.07, lSp=36, lSx=.05, brow=.9, jaw=24, tp=-20, scarf=34, shS=12))
        thump = dict(crouch, **each(hy=-.175, sp=28, aSs=20, aSo=70, aSe=20, jaw=22, brow=.0, ba=18, scarf=30))
        jump = keys((0, base), (.17, crouch), (.25, dict(up, **each(lSy=.0, lSp=44))), (.42, dict(up, **each(lSy=.13, lSz=.08, lSp=14))), (.62, dict(up, **each(lSy=.09, lSz=.05, lSp=-6, aSs=110))), (.75, dict(crouch, **each(hy=-.06, aSs=70, aSo=80))), (.82, thump), (1.0, base))
        # OffBeat: the baton goes one way and he the other; he counts on his fingers and cannot make it out
        b1, b2 = self.beat(.0, 1.3), self.beat(.62, 1.6)
        trip = dict(base, **each(hy=-.050, hr=9, sr=-16, sp=-12, np=-14, nr=-18, lid=-.1, low=0, brow=1.4, ba=-14, jaw=26, ear=18), hx=.06, lRy=.10, lRz=.10, lRp=-20, aLs=60, aLo=96, aLe=20, fL=0)
        count = dict(base, **each(sp=10, np=16, nr=10, lid=.35, brow=.9, ba=-16, jaw=5), pL=1, pLx=.05, pLy=.640, pLz=.26, fL=.45, aRs=18, aRo=46, aRe=92, pR=0)
        off = keys((0, dict(base, **b1)), (.18, dict(base, **b2, sr=10, jaw=12)), (.36, dict(trip, **b2)), (.55, dict(trip, **dict(b2, pR=0), aRs=110, aRo=90, aRe=30, hr=-6, sr=12, hx=-.04, lRy=.02, lRz=.04)), (.85, count), (1.0, dict(count, fL=.2, np=20)), (1.15, dict(count, fL=.7, nr=-10)), (1.30, dict(count, fL=.1, nr=12)), (1.60, dict(base, sp=6)), (2.0, base))

        def dizzy(u, t):
            """On his feet, but only just, and still trying to conduct."""
            a = 2 * pi * u
            p = dict(base, **each(hy=-.070 + .010 * cos(2 * a), hx=.050 * sin(a), hr=-7 * sin(a), hp=4 * cos(a), sp=10 + 8 * cos(a - .4), sr=11 * sin(a - .4), np=8 + 11 * cos(a - .9), nr=17 * sin(a - .9), lSx=.075, lSk=16, low=.35, lid=.35, brow=.9, ba=-14, jaw=16 + 4 * sin(2 * a), ear=14, ep=16 * sin(2 * a), ew=22 * cos(2 * a), tph=u, twa=8, tp=14, scarf=10 * sin(a)))
            p.update(aLs=20 + 14 * sin(a), aLo=52 + 10 * cos(a), aLe=30, fL=.3, aRs=44 + 16 * cos(a), aRo=40 + 20 * sin(a), aRe=60, hRx=20 * sin(2 * a))
            return p
        hit = dict(base, **each(hy=-.055, hz=-.04, hp=-10, sp=-18, np=-20, aSs=44, aSo=74, aSe=46, fS=.05, lid=1.0, low=1, brow=.0, ba=14, jaw=26, ear=16, scarf=-26), lLz=.10)
        # Beaten: one last breath goes out of him; he turns once on his heel, sits down hard and the mane sinks forward
        blown = dict(base, **each(hy=-.010, hp=-8, sp=-18, np=-26, aSs=20, aSo=98, aSe=10, fS=0, shS=16, lid=-.1, low=0, brow=1.4, ba=-12, jaw=6))
        whirl = lambda w, r: dict(base, **each(hy=-.050, hr=r, sr=-r, sp=-8, np=-16, aSs=30, aSo=104, aSe=14, fS=0, lid=.2, brow=1.2, ba=-12, jaw=32, lSx=.02, scarf=-40), hw=w)
        sat = dict(base, **each(hy=-.300, hz=-.06, hp=2, sp=18, np=12, aSs=48, aSo=34, aSe=56, lSz=.23, lSy=.012, lSp=-34, lSk=18, lSx=.06, lSw=24, lid=.4, brow=1.0, ba=-18, jaw=20), hw=720)
        slump = dict(sat, **each(sp=40, np=40, lid=1, jaw=6, ear=20, aSs=76, aSo=24, aSe=56), nr=10)
        beaten = keys((0, hit), (.14, hit), (.50, blown), (.62, dict(blown, shS=20)), (.86, whirl(200, 9)), (1.12, whirl(430, -9)), (1.38, whirl(640, 8)), (1.60, dict(sat, hy=-.20)), (1.68, dict(sat, hy=-.315, sp=28, lid=1)), (1.80, dict(sat, hy=-.290)), (1.92, sat), (2.6, slump), (3.0, slump))
        beaten = beaten[0], (lambda at: lambda t: dict(at(t), **({} if t > 1.60 else dict(hw=720 * float(smoothstep(.55, 1.60, t))))))(beaten[1])
        grand = dict(base, **each(hy=-.020, sp=-14, np=-16, shS=10, lid=.5, low=.5, brow=.9, jaw=14), aLs=40, aLo=88, aLe=16, aLt=-50, fL=.05, aRs=140, aRo=50, aRe=20)
        bow = dict(base, **each(hy=-.075, hz=-.07, hp=32, sp=40, np=4, lid=.95, low=.4, brow=.4), lLz=.13, lLp=-14, aRs=66, aRo=4, aRe=92, aRt=56, aLs=-50, aLo=62, aLe=10, fL=.05, scarf=-20)
        return {"Idle": loop(2.0, idle), "Phrase": loop(2.0, phrase), "Inhale": inhale, "Howl": loop(1.0, howl), "Stomp": stomp, "Jump": jump, "OffBeat": off, "Dizzy": loop(2.0, dizzy),
                "Hurt": keys((0, dict(base, lid=.8)), (.09, hit), (.30, dict(hit, sp=-6, hz=0, np=-4)), (.5, base)), "Beaten": beaten,
                "Bow": keys((0, base), (.35, grand), (.70, grand), (1.10, bow), (1.50, bow), (2.0, base))}


def howler(out):
    return write(Howler(), out)


def maestro(out):
    return write(Maestro(), out)
