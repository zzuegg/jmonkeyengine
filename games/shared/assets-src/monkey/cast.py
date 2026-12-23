"""The cast. Every member changes the proportions, colors, face, hair, clothes and two clips of the base character."""
from shapes import *
import abilities
from anim import keys
from clips import both as each, loop, blink, stand, squash, walk

sin, cos, pi = np.sin, np.cos, np.pi


def wave_between(t, a, b, soft=.1):
    """1 between a and b, with soft ends."""
    return smoothstep(a, a + soft, t) * smoothstep(b, b - soft, t)


class Gogo(Monkey):
    """Gorilla, gardener of the harbor: huge arms, tiny legs, silver back and a garland of flowers."""
    name, title, size, kart_scale = "Gogo", "Gogo", 1.22, .80
    chest_tufts = False
    fur, fur_tip, skin_color, lid_color, hand_color = "#434a5c", "#6d7588", "#6e6470", "#5d5460", "#5a525e"
    silver = "#b9c0c9"
    iris, eye_r, eye = ("#c07a2c", "#5e2c0c"), .040, (.060, .952, .124)
    cloth_color, belt_color, accent_color = "#7d8c46", "#c9a873", "#f2b632"
    fur_length, head_fur_length = .020, .014
    proportions = dict(vine=.25, leg=.60, torso=1.12, shoulders=1.75, hips=1.42, depth=1.45, arm=1.22, hand=1.50, foot=1.35, head=1.02, neck=.55,
                       head_forward=.050, seat=1.4)
    chest, belly, pelvis, neck_r = (1.85, 1.20, 1.60), (1.62, 1.10, 1.62), (1.42, 1.05, 1.30), 2.0
    arm_r, leg_r = (1.75, 1.95, 2.15, 1.75), (1.45, 1.75, 1.75, 1.60)
    has_tail = False
    skull, jowl = (.150, .150, .150), (.085, .070, .085)
    muzzle, mouth_w, mouth_y, mouth_curve = (1.16, 1.02, 1.02), .086, .854, 2.4
    ear_scale = (.55, .52, .8)
    brow_y, brow_width = -.004, 1.25

    def ear_at(self):
        return .142, .960, -.005

    def hair_rings(self):
        return []

    def extra_locks(self):
        crest = [lock((0, 1.085 - .012 * i * i, .055 - .045 * i), (0, 1.170 - .022 * i * i, .030 - .060 * i), .040, (0, .010, 0)) for i in range(4)]
        return [ellipsoid((0, 1.055, -.035), (.092, .105, .115)), *crest, *self.cheek_locks(-.020, .004, .026)]

    def brow_ridge(self):
        return union(ellipsoid((0, 1.004, .132), (.116, .024, .036)), both(ellipsoid((.060, 1.004, .134), (.058, .025, .036))))

    def nose_shape(self):
        wings = union(both(ellipsoid((.022, .917, .178), (.026, .019, .022))), ellipsoid((0, .928, .170), (.022, .022, .022)))
        return wings, both(ellipsoid((.021, .914, .200), (.010, .007, .012)))

    def paint_body(self, p, n):
        c = super().paint_body(p, n)
        trunk = smoothstep(.050, .015, evaluate(self.torso, p))
        high = smoothstep(self.J["hips"][1], self.J["spine"][1], p[:, 1]) * smoothstep(self.J["neck"][1], self.J["chest"][1], p[:, 1])
        return mix(c, rgb(self.silver), trunk * high * smoothstep(.10, -.45, n[:, 2]))

    def dress(self):
        super().dress()
        self.clothes = self.clothes[:1]
        # a rope for a belt
        y = self.rig.trunk((0, .470, 0))[1]

        def rope(p):
            a = np.arctan2(p[:, 0], p[:, 2])
            return (np.hypot(self.torso(p) - .017, p[:, 1] - y) - .0135 + .0025 * np.cos(a * 34 + (p[:, 1] - y) * 220)) * .8
        front = self.front(.470, .024)
        knot = union(sphere(front, .024), path([tuple(front), tuple(front + (.030, -.05, .012)), tuple(front + (.026, -.10, .006))], [.011, .010, .012]),
                     path([tuple(front), tuple(front + (-.026, -.04, .012)), tuple(front + (-.034, -.075, .006))], [.011, .010, .012]))
        self.clothes.append(Part("Belt", "Cloth", smooth(.006, rope, knot), self.body_weights, self.flat(self.belt_color), .0035, 3200))
        # the garland lies on the chest and shoulders
        petals, self.flowers = [], []
        center = self.rig.trunk((0, .690, -.004))
        for i in range(15):
            a = 2 * pi * i / 15
            out = V(np.sin(a), 0, np.cos(a))
            probe = center + np.outer(np.linspace(.30, .04, 300), out) + (0, -.035 * max(cos(a), 0) - .012 + .035 * abs(sin(a)), 0)
            c = probe[np.argmax(self.torso(probe) < .036)]
            up = V(0, 1, 0) * .55 + out * .85
            up /= np.linalg.norm(up)
            s = np.cross(up, V(0, 1, 0))
            s /= np.linalg.norm(s)
            q = np.cross(up, s)
            k = 1.12 if i % 2 else .95
            for j in range(5):
                b = 2 * pi * j / 5 + i
                d = s * cos(b) + q * sin(b)
                m = np.stack([d, np.cross(up, d), up], 1)
                petals.append(ellipsoid(c + d * .021 * k + up * .006, V(.019, .015, .0065) * k, m))
            petals.append(ellipsoid(c + up * .008, (.010 * k,) * 3))
            self.flowers.append(c + up * .010)
        self.clothes.append(Part("Garland", "Cloth", union(*petals), self.on("chest"), self.paint_garland, .0032, 7000))
        self.covering = [self.clothes[0].shape, rope, union(*[sphere(f - (0, .006, 0), .026) for f in self.flowers])]

    def paint_garland(self, p, n):
        d = np.linalg.norm(p[:, None] - np.array(self.flowers), axis=2)
        i = d.argmin(1)
        petals = np.array([rgb(c) for c in ("#f7f1e3", "#f06a4e", "#f7c640")])[i % 3]
        hearts = np.array([rgb(c) for c in ("#f2b632", "#ffe08a", "#b8501e")])[i % 3]
        return mix(petals, hearts, smoothstep(.014, .011, d.min(1)))

    def posture(self):
        return each(aSo=9, sp=9, np=-9, lSx=.028, aSe=6, lSw=6, raised=26, gSy=-.14)

    def clips(self):
        def idle(u, t):
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            return each(hy=-.050 + .008 * b, hx=.014 * s, hr=-2 * s, hp=8, sp=16 - 2.5 * b, sr=2.5 * s, np=-20 + 2 * b, nw=16 * sin(2 * pi * u + .8),
                        aSo=27 + 2 * b, aSs=22 + 3 * b, aSe=24, aSt=26, fS=.75, shS=2 * b, lSx=.050, lSw=16, lid=max(.24, blink(t, 1.1, 3.9)), low=.3,
                        brow=.30 + .1 * b, ew=8 * sin(2 * pi * u + 1.1))
        beat = dict(stand, **each(hy=-.03, sp=-8, np=-12, lSx=.06, lSw=14, fS=1, jaw=20, brow=.7, ba=6, aSo=34, aSt=62, low=.4))
        hit = lambda a, b: dict(beat, **{"a%ss" % a: 46, "a%se" % a: 118, "a%ss" % b: 74, "a%se" % b: 96, "sr": 4 if a == "L" else -4, "a%so" % b: 52})
        roar = dict(beat, **each(aSs=20, aSo=112, aSe=88, aSt=-70, sp=-14, np=-20, jaw=26, lid=.4, shS=14))
        beats = [(.34 + .13 * i, hit(*(("L", "R") if i % 2 else ("R", "L")))) for i in range(9)]
        return {"Idle": loop(5.0, idle), "Victory": keys((0, stand), (.22, dict(squash, hy=-.09)), *beats, (1.65, roar), (1.85, dict(roar, hy=-.045)),
                                                         (2.05, roar), (2.4, dict(roar, sr=5, hy=-.04)))}


class Pip(Monkey):
    """Pygmy marmoset: all eyes, ear tufts and tail, with an acorn cap and a poncho made from a leaf."""
    name, title, size, kart_scale = "Pip", "Pip", .60, 1.42
    chest_tufts = False
    hair_lift = 0.35
    fur, fur_tip, fur_belly, skin_color, lid_color, hand_color = "#c58a41", "#e8b970", "#f3dfb4", "#eab893", "#dba47d", "#c98f6c"
    iris, eye_r, eye, iris_size, pupil_size = ("#5aa06a", "#1d4a36"), .062, (.072, .952, .106), 1.12, 1.3
    cloth_color, accent_color = "#5f9e3e", "#5f9e3e"
    fur_length, head_fur_length = .020, .018
    proportions = dict(vine=.20, leg=.62, torso=.74, shoulders=.86, hips=.95, arm=.84, hand=.98, foot=1.0, head=1.24, neck=.55, tail=1.12, seat=1.0, seat_forward=.055)
    arm_r, leg_r = (.9, .95, 1, 1), (.95, 1, 1, 1)
    tail_r = (.034, .040, .046, .050, .022)
    skull, jowl = (.172, .158, .155), (.085, .070, .080)
    muzzle, muzzle_at, mouth_w, mouth_y, mouth_curve = (.66, .72, .74), (0, .006, .012), .050, .866, 5.0
    ear_scale = (.55, .55, .8)
    brow_y, brow_width = .014, .75

    def ear_at(self):
        return .160, .935, .000

    def hair_rings(self):
        return [r for r in super().hair_rings() if r[0] > 60]

    def hair_sweep(self, d, tilt):
        return V(.4 * d[0], -.6, -.5)

    def extra_locks(self):
        fans = [both(lock((.142, .935 + .018 * i, .020 - .006 * i), (.262 + .022 * sin(i * .9), .890 + .052 * i, .040 - .030 * i), .025, (.0, .018, .008)))
                for i in range(5)]
        return [*fans, *self.cheek_locks(.012, .010, .026)]

    def nose_shape(self):
        return ellipsoid((0, .912, .163), (.018, .011, .014)), both(ellipsoid((.008, .909, .175), (.004, .003, .006)))

    def paint_head(self, p, n):
        c = super().paint_head(p, n)
        q = self.to_head(p)
        return mix(c, rgb("#fbf3e0"), smoothstep(.155, .200, np.abs(q[:, 0])) * smoothstep(.84, .87, q[:, 1]))

    def paint_body(self, p, n):
        c = super().paint_body(p, n)
        u = self.along_tail(p)
        near = smoothstep(.02, .008, evaluate(self.tail, p))
        return mix(c, rgb("#5f3a1c"), near * smoothstep(-.1, .35, sin(u * 2 * pi * 6.5)) * smoothstep(.08, .16, u))

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        top, bottom = J["neck"][1] + .010, T((0, .485, 0))[1]

        def leaf(p):
            a = np.arctan2(p[:, 0], p[:, 2])
            r = np.hypot(p[:, 0], p[:, 2] + .006)
            t = np.clip((top - p[:, 1]) / (top - bottom), 0, 1.4)
            radius = .054 + .092 * t ** .72 + .004 * t * np.cos(a * 14)
            hem = bottom - .030 * np.abs(np.cos(a * 3.5)) ** .7 - .012 * np.cos(a)
            return rounded(.003, lambda q: np.abs(r - radius) - .0042, lambda q: hem - p[:, 1], lambda q: p[:, 1] - top - .004)(p) * .72
        cap_c = V(0, 1.058, -.012)
        tilt = rot(x=-9, z=-7)

        def cap(p):
            q = (p - cap_c) @ tilt
            k = np.hypot(q[:, 0], q[:, 2])
            a = np.arctan2(q[:, 0], q[:, 2])
            scales = .0035 * np.sin(a * 16 + q[:, 1] * 95) * np.sin(a * 16 - q[:, 1] * 95) * smoothstep(.02, .06, k)
            dome = ellipsoid((0, 0, 0), (.176, .118, .172))(q) - scales
            shell = np.maximum(dome, -ellipsoid((0, -.010, 0), (.160, .100, .156))(q))
            body = np.hypot(np.maximum(shell + .008, 0), np.maximum(-.006 - q[:, 1] + .008, 0)) - .008 + np.minimum(np.maximum(shell + .008, .002 - q[:, 1]), 0)
            stem = cone((0, .110, 0), (.022, .160, -.012), .013, .017)(q)
            h = np.clip(.5 + .5 * (stem - body) / .016, 0, 1)
            return (stem + (body - stem) * h - .016 * h * (1 - h)) * .8
        cap_f = self.at_head(cap)
        self.clothes = [Part("Poncho", "Cloth", leaf, self.poncho_weights, self.paint_leaf, .0032, 4500),
                        Part("Cap", "Wood", cap_f, self.on("head"), self.paint_cap(cap_c, tilt), .0036, 4500)]
        self.covering = [leaf, cap_f]

    def poncho_weights(self, p):
        """Hangs from the shoulders and only gives a little when the arms move."""
        w = self.rig.chain(p, ["hips", "spine", "chest", "neck"], self.J["head"], .03)
        for s, m in (("L", 1), ("R", -1)):
            k = .55 * smoothstep(.055, .125, p[:, 0] * m)
            w *= (1 - k)[:, None]
            w[:, INDEX["upperArm_" + s]] += k
        return w

    def paint_leaf(self, p, n):
        a = np.arctan2(p[:, 0], p[:, 2])
        vein = smoothstep(.10, .02, np.abs(sin(a * 3.5)))
        return mix(np.tile(rgb(self.cloth_color), (len(p), 1)), rgb("#b9d777"), vein * .8)

    def paint_cap(self, center, tilt):
        def paint(p, n):
            q = (self.to_head(p) - center) @ tilt
            return mix(np.tile(rgb("#8a5a2c"), (len(p), 1)), rgb("#5e3a1a"), smoothstep(.016, .004, q[:, 1]) + smoothstep(.112, .125, q[:, 1]))
        return paint

    def posture(self):
        return each(aSo=10, raised=20, gSy=-.12)

    def clips(self):
        def idle(u, t):
            hop = max(0, sin(2 * pi * ((u * 5) % 1))) * wave_between(u, .60, .98, .02)
            look = 34 * (wave_between(u, .08, .28, .03) - wave_between(u, .32, .52, .03))
            b = sin(2 * pi * u * 6)
            return each(hy=-.030 + .004 * b + .085 * hop, air=1 if hop > .02 else 0, sp=6 - b, np=-6 - 4 * hop, nw=look, nr=look * .25, aSo=34 + 26 * hop,
                        aSs=30 + 10 * hop, aSe=78, aSt=30, fS=.5, lSx=.012, lSp=22 * hop, lid=blink(t, .45, 1.7, 1.86), low=.1, brow=.75, ew=look * .4,
                        tph=u * 2 % 1, twa=8, twp=7, tc=1, ear=5 * b, jaw=6 * hop)
        joy = dict(stand, **each(aSs=150, aSo=52, aSe=18, fS=.05, jaw=24, brow=1, low=.6, np=-12, shS=12))
        up = dict(joy, air=1, hy=.17, **each(lSy=.05, lSz=.04, lSp=35))
        down = dict(squash, hy=-.10, **each(aSs=40, aSo=60, aSe=60, jaw=12, low=.5))
        return {"Idle": loop(3.2, idle), "Victory": keys((0, stand), (.12, down), (.28, dict(up, hw=120)), (.44, dict(down, hw=180)), (.60, dict(up, hw=300)),
                                                         (.76, dict(down, hw=360)), (.92, dict(up, hw=360, hy=.24)), (1.12, dict(down, hw=360)), (1.30, dict(joy, hw=360)),
                                                         (1.48, dict(joy, hw=360, sr=10, nr=10)), (1.66, dict(joy, hw=360, sr=-10, nr=-10)), (1.9, dict(joy, hw=360)))}


class Nana(Monkey):
    """Orangutan and inventor: long shaggy arms, round cheeks, spectacles, a bun with a spanner in it, a leather apron."""
    name, title, size, kart_scale = "NanaOrang", "Nana Orang", 1.10, .90
    chest_tufts = False
    hair_lift = 0.45
    fur, fur_tip, skin_color, lid_color, hand_color = "#b9571f", "#e08a45", "#a98270", "#94705f", "#7f6254"
    iris, eye_r, eye = ("#6f8fae", "#2c4358"), .044, (.062, .960, .122)
    accent_color, cloth_color, belt_color, metal_color = "#2f9c95", "#8a5a34", "#5b3a1e", "#d9a441"
    fur_length, head_fur_length = .034, .020
    proportions = dict(vine=.25, leg=.60, torso=1.02, shoulders=1.30, hips=1.35, depth=1.30, arm=1.36, hand=1.18, foot=1.15, head=1.06, neck=.55, head_forward=.030, seat=1.5)
    chest, belly, pelvis, neck_r = (1.35, 1.05, 1.25), (1.58, 1.18, 1.60), (1.45, 1.10, 1.35), 1.5
    arm_r, leg_r = (1.15, 1.25, 1.45, 1.2), (1.25, 1.35, 1.35, 1.25)
    has_tail = False
    skull, jowl = (.150, .152, .148), (.080, .070, .080)
    muzzle, mouth_w, mouth_y, mouth_curve = (1.12, 1.18, 1.04), .090, .846, 2.6
    ear_scale = (.40, .42, .8)
    brow_width = .9

    def ear_at(self):
        return .148, .965, -.035

    def hair_rings(self):
        return [(20, 6, .050, .036), (44, 11, .055, .033), (66, 14, .055, .030), (88, 16, .060, .028), (110, 16, .062, .026), (132, 14, .060, .024)]

    def hair_sweep(self, d, tilt):
        return V(-.5 * d[0], .9, -.5) if tilt < 80 else V(.3 * d[0], -1.0, -.4)

    def extra_locks(self):
        beard = [lock((x, .835 + .5 * x * x, .070), (x * 1.25, .745 + 1.6 * x * x, .115), .024, (0, -.004, .012)) for x in (-.075, -.038, 0, .038, .075)]
        return beard

    def face_zone_shape(self):
        return union(super().face_zone_shape(), both(ellipsoid((.120, .925, .09), (.085, .112, .11))))

    def skull_shape(self):
        return smooth(.04, super().skull_shape(), both(ellipsoid((.140, .925, .052), (.050, .098, .034), rot(y=-14))))

    def nose_shape(self):
        return ellipsoid((0, .925, .170), (.026, .015, .018)), both(ellipsoid((.011, .920, .186), (.006, .004, .009)))

    def paint_face(self, p, n):
        q = self.to_head(p)
        c = super().paint_face(p, n)
        light = np.exp(-(np.hypot(np.abs(q[:, 0]) - self.eye[0], q[:, 1] - self.eye[1]) / .075) ** 4)
        light = np.maximum(light, smoothstep(.055, .02, evaluate(self.muzzle_shape(), q)) * .8)
        return mix(c * .86, c * (1.24, 1.16, 1.08), light)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        low = J["shin_L"][1] - .005
        top = T((0, .650, 0))[1]
        waist = T((0, .485, 0))[1]

        def body(p):
            """The trunk, hanging straight down below the belly."""
            q = p.copy()
            q[:, 1] = np.maximum(q[:, 1], waist)
            return self.torso(q)

        def outline(p):
            t = np.clip((p[:, 1] - waist) / (top - waist), 0, 1)
            return np.abs(p[:, 0]) - (.165 - .090 * smoothstep(0, .75, t))
        apron = rounded(.004, lambda p: np.abs(body(p) - .022) - .0055, lambda p: low - p[:, 1], lambda p: p[:, 1] - top, outline, lambda p: .005 - p[:, 2])
        pocket = rounded(.004, lambda p: np.abs(body(p) - .034) - .0055, lambda p: waist - .075 - p[:, 1], lambda p: p[:, 1] - waist - .005, lambda p: np.abs(p[:, 0]) - .080,
                         lambda p: .02 - p[:, 2])
        y = waist + .012
        tie = rounded(.004, lambda p: np.abs(self.torso(p) - .021) - .0050, lambda p: np.abs(p[:, 1] - y) - .011)
        front = self.front(.470, .036)
        spanner = self.spanner(front + (-.030, -.03, 0), front + (-.050, .070, .012), .0085)
        driver = union(cone(tuple(front + (.036, -.03, 0)), tuple(front + (.040, .018, .004)), .005, .005),
                       cylinder(front + (.040, .012, .004), front + (.047, .070, .010), .011, .013, .004))
        # the bun, and a spanner that holds it
        locks = [ellipsoid((0, 1.150, -.050), (.064, .056, .062))]
        bun = lambda p: locks[0](p) + .0035 * sin(np.arctan2(p[:, 0], p[:, 2] + .05) * 7 + p[:, 1] * 120)
        pin = self.spanner(V(-.110, 1.128, -.060), V(.125, 1.190, -.035), .0085)
        x, ey, ez = self.eye
        rims = both(ring((x, ey - .002, ez + .052), (.16, 0, 1), .053, .0052))
        bridge = path([(-.016, ey + .004, ez + .062), (0, ey + .011, ez + .066), (.016, ey + .004, ez + .062)], [.0045] * 3)
        temples = both(path([(x + .052, ey + .004, ez + .042), (.150, ey + .012, .06), (.168, ey + .010, -.03)], [.0045, .0045, .0045]))
        scarf = self.scarf(.066, .021)
        self.clothes = [
            Part("Apron", "Leather", apron, self.apron_weights, self.paint_apron(body, outline, low, top), .0036, 5200),
            Part("Pocket", "Leather", pocket, self.apron_weights, self.flat("#6f4526"), .0034, 900),
            Part("Belt", "Leather", tie, self.body_weights, self.flat(self.belt_color), .0034, 1300),
            Part("Tools", "Metal", spanner, self.on("hips"), self.flat("#c9ced6"), .0024, 900),
            Part("Handle", "Teeth", driver, self.on("hips"), self.flat("#d8402c"), .0024, 500),
            Part("Scarf", "Dots", scarf, self.on("chest"), self.flat(self.accent_color), .0036, 2600),
            Part("Bun", "Fur", self.at_head(bun), self.on("head"), self.flat("#d07a3c"), .0040, 1500, fur=lambda p: np.full(len(p), .012)),
            Part("Pin", "Metal", self.at_head(pin), self.on("head"), self.flat("#c9ced6"), .0024, 900),
            Part("Spectacles", "Metal", self.at_head(union(rims, bridge, temples)), self.on("head"), self.flat(self.metal_color), .0022, 3000)]
        self.covering = [apron, tie, scarf]

    @staticmethod
    def spanner(a, b, r):
        a, b = V(*a), V(*b)
        d = (b - a) / np.linalg.norm(b - a)
        head = cut(ellipsoid(b, (r * 2.5, r * 2.5, r * 1.1)), sphere(b + d * r * 1.9, r * 1.35))
        return smooth(.004, cone(a, b, r * .9, r * .9), head, ring(a, (0, 0, 1), r * 1.5, r * .8))

    def apron_weights(self, p):
        w = self.body_weights(p)
        # below the waist the leather follows both thighs evenly, so that it does not split between the legs
        k = smoothstep(self.J["hips"][1] + .04, self.J["thigh_L"][1] - .05, p[:, 1])[:, None]
        side = smoothstep(-.09, .09, p[:, 0])[:, None]
        hang = rigid(p, "hips") * .55 + (rigid(p, "thigh_L") * side + rigid(p, "thigh_R") * (1 - side)) * .45
        return w * (1 - k) + hang * k

    def paint_apron(self, body, outline, low, top):
        def paint(p, n):
            edge = np.minimum(np.minimum(-outline(p), p[:, 1] - low), top - p[:, 1])
            return mix(np.tile(rgb(self.cloth_color), (len(p), 1)), rgb("#5b3a1e"), smoothstep(.012, .006, edge))
        return paint

    def posture(self):
        return each(raised=16, aSo=12, aSe=16, aSs=8, sp=8, np=-8, lSx=.022, lSw=8, gSy=-.10)

    def clips(self):
        def idle(u, t):
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            think = wave_between(u, .42, .90, .07)
            p = each(hy=-.030 + .005 * b, hx=.012 * s, hr=-2 * s, sp=11 - 1.5 * b, sr=2 * s, np=-8 + b + 6 * think, nw=14 * s * (1 - think), nr=9 * think,
                     aSo=30, aSs=24 + 2 * b, aSe=44, aSt=40, fS=.5, lSx=.034, lSw=12, lid=max(.18 + .25 * think, blink(t, 1.0, 1.2, 4.4)), low=.35, brow=.4 + .4 * think,
                     ew=16 * think, ep=-10 * think)
            p.update(aRs=24 + 38 * think, aRe=44 + 84 * think, aRo=30 - 10 * think, fR=.5 + .3 * think, sw=8 * think)
            return p
        eureka = dict(stand, **each(sp=-4, np=-14, brow=1, jaw=20, low=.5, lSx=.03), aRs=160, aRo=30, aRe=8, fR=.75, shR=16, aLs=30, aLo=44, aLe=80, aLt=60)
        dance = lambda s: dict(stand, **each(aSs=70, aSo=74, aSe=78, aSt=-40, fS=.2, jaw=16, low=.7, lid=.4, brow=.8, lSx=.04), hr=9 * s, sr=-13 * s, nr=10 * s, hx=.035 * s,
                               hw=14 * s, hy=-.05)
        return {"Idle": loop(6.0, idle), "Victory": keys((0, stand), (.18, dict(squash, hy=-.09)), (.40, dict(eureka, hy=.01)), (.62, dict(eureka, hy=-.03)), (.85, eureka),
                                                         *[(1.08 + .22 * i, dance((-1) ** i)) for i in range(6)], (2.5, eureka))}


class Baron(Monkey):
    """Baron Mandrill, the showman who stole the lanterns: tall and thin, a painted face, tailcoat and a crooked top hat."""
    name, title, size, kart_scale = "BaronMandrill", "Baron Mandrill", 1.22, .82
    chest_tufts = False
    hair_lift = 0.35
    foot_color = "#4a3a44"
    fur, fur_tip, skin_color, lid_color, hand_color = "#5d5a35", "#8d8648", "#8a5f55", "#5a3f63", "#f1ece0"
    red, blue, gold = "#d63a2b", "#5b8fe0", "#e0b04a"
    iris, eye_r, eye, iris_size, pupil_size = ("#f0c040", "#9a5410"), .036, (.052, .985, .126), .92, .75
    cloth_color, accent_color, belt_color = "#5b2a6b", "#5b2a6b", "#2b2530"
    fur_length, head_fur_length = .016, .018
    proportions = dict(leg=1.30, torso=1.12, shoulders=1.22, hips=.98, arm=1.20, hand=1.12, foot=1.22, head=1.02, neck=1.1, head_forward=.012, seat=1.0)
    chest, belly, pelvis = (1.22, 1.05, 1.10), (.92, 1.05, .90), (.96, 1, .95)
    arm_r, leg_r = (1.0, 1.05, 1.0, 1.05), (.92, .98, .92, 1.0)
    has_tail, cuff_locks = False, False
    skull, jowl = (.150, .155, .150), (.070, .060, .080)
    muzzle, muzzle_at, mouth_w, mouth_y, mouth_curve, mouth_z = (.86, .96, 1.52), (0, .000, .022), .070, .852, 5.0, .100
    ear_scale, ear_turn = (.62, .72, .8), (0, -28, -22)
    brow_y, brow_width = -.004, 1.15
    face_triangles = 13000
    coat_length = 1.0

    def ear_at(self):
        return .148, .985, -.030

    def hair_rings(self):
        return [(62, 13, .050, .030), (82, 16, .060, .028), (104, 16, .070, .027), (126, 14, .070, .025)]

    def hair_sweep(self, d, tilt):
        return V(.9 * d[0], -.35, -.7)

    def extra_locks(self):
        """The golden beard ends in a point; the sides stand out like a collar."""
        beard = [lock((x, .840, .070), (x * .45, .700 + 1.5 * abs(x), .130), .026, (0, -.010, .020)) for x in (-.060, -.030, 0, .030, .060)]
        sides = [both(lock((.125, .955 - .040 * i, .020), (.225 - .012 * i, .935 - .062 * i, .000), .026, (0, .010, .012))) for i in range(4)]
        return beard + sides

    def nose_shape(self):
        bridge = path([(0, .985, .150), (0, .945, .205), (0, .915, .238)], [.015, .020, .025])
        tip = ellipsoid((0, .912, .243), (.036, .022, .022))
        return smooth(.012, bridge, tip), both(ellipsoid((.016, .908, .262), (.008, .006, .010)))

    def brow_ridge(self):
        return both(ellipsoid((.050, 1.026, .130), (.058, .019, .034), rot(z=10)))

    def brow_shape(self):
        return union(*[lock((.022 + i * .020, 1.022 + .010 * i, .166 - i * .008), (.052 + i * .023, 1.036 + .014 * i, .172 - i * .014), .0125, (0, .005, .002)) for i in range(4)])

    def ridges(self, q):
        """Along the muzzle, on both sides of the nose: 1 inside the painted cheeks, and the height of the ribs."""
        x, y, z = np.abs(q[:, 0]), q[:, 1], q[:, 2]
        area = smoothstep(.024, .034, x) * smoothstep(.150, .168, z) * smoothstep(.870, .884, y) * smoothstep(.965, .945, y)
        return area, sin((y * .45 + x * 1.0) * 2 * pi / .0135)

    def face_details(self, face):
        cheeks = smooth(.014, face, both(ellipsoid((.046, .912, .176), (.030, .036, .062), rot(y=-8))))

        def ribbed(p):
            area, h = self.ridges(p)
            return cheeks(p) - .0022 * area * h
        return ribbed

    def paint_face(self, p, n):
        q = self.to_head(p)
        c = super().paint_face(p, n)
        area, h = self.ridges(q)
        c = mix(c, mix(np.tile(rgb("#2d4fa8"), (len(p), 1)), rgb("#8ab6f2"), .5 + .5 * h), area)
        return mix(c, rgb(self.red), smoothstep(.0055, .0005, evaluate(self.nose_shape()[0], q)))

    def paint_ear(self, p, n):
        return np.tile(rgb("#9a6a72"), (len(p), 1))

    def paint_head(self, p, n):
        q = self.to_head(p)
        gold = np.maximum(smoothstep(.850, .815, q[:, 1]) * smoothstep(.02, .06, q[:, 2]), smoothstep(.155, .195, np.abs(q[:, 0])) * .8)
        return mix(super().paint_head(p, n), rgb(self.gold), gold)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        waist, top = T((0, .462, 0))[1], T((0, .700, 0))[1]
        # trousers to the ankle
        low = J["foot_L"][1] + .050
        trousers = self.shorts(.232 + (low - J["shin_L"][1]) / self.rig.leg, .470, .004)
        vest = self.band(self.torso, .008, .0045, waist - .010, top - .015)
        sleeve_end = J["foreArm_L"] + (J["hand_L"] - J["foreArm_L"]) * .84
        axis = (J["hand_L"] - J["foreArm_L"]) / np.linalg.norm(J["hand_L"] - J["foreArm_L"])
        trunk_arms = smooth(.022, self.torso, self.arm_L, self.arm_R)
        width = lambda y: .016 + .060 * smoothstep(waist, top, y) ** .8

        def opening(p):
            """Negative inside the wedge that leaves the waistcoat visible."""
            return np.maximum(np.abs(p[:, 0]) - width(p[:, 1]), -p[:, 2])
        beyond = lambda p: (np.stack([np.abs(p[:, 0]), p[:, 1], p[:, 2]], 1) - sleeve_end) @ axis
        coat = rounded(.0045, lambda p: np.abs(trunk_arms(p) - .0165) - .0055, lambda p: waist - .020 - p[:, 1] - 9 * (np.abs(p[:, 0]) > J["upperArm_L"][0] * 1.02),
                       lambda p: p[:, 1] - top - .035, beyond, lambda p: -opening(p))
        cuffs = both(rounded(.004, lambda p: np.abs(self.arm_L(p) - .021) - .0065, lambda p: np.abs((p - sleeve_end) @ axis + .012) - .016))
        lapels = both(rounded(.004, lambda p: np.abs(trunk_arms(p) - .0235) - .0045, lambda p: np.abs(p[:, 0] - width(p[:, 1]) - .010 - .016 * smoothstep(waist, top, p[:, 1])) - .008 - .014 * smoothstep(waist, top, p[:, 1]),
                              lambda p: waist + .02 - p[:, 1], lambda p: p[:, 1] - top + .012, lambda p: -p[:, 2]))
        # a tall collar, open at the front
        neck = V(0, 0, T((0, .7, -.005))[2])

        def collar(p):
            a = np.arctan2(np.abs(p[:, 0]), p[:, 2] - neck[2])
            r = np.hypot(p[:, 0], p[:, 2] - neck[2])
            t = np.clip((p[:, 1] - top + .02) / .10, 0, 1)
            high = top + .030 + .055 * smoothstep(.5, 1.6, a)
            return rounded(.0035, lambda q: np.abs(r - .066 - .040 * t) - .0045, lambda q: top - .022 - p[:, 1], lambda q: p[:, 1] - high, lambda q: (.62 - a) * .07)(p) * .8
        y0 = waist + .010
        back = T((0, .45, -.080))[2] - .018
        k = self.coat_length
        strip = spline([(.050, y0 + .02, back + .012), (.056, y0 - .10 * k, back - .030), (.066, y0 - .26 * k, back - .050), (.074, y0 - .42 * k, back - .045)], 6)
        u = np.linspace(0, 1, len(strip))
        tail_ = ribbon(strip, V(.25, .15, -1), .052 + .010 * u - .048 * smoothstep(.72, 1, u), .0055, 14, lambda a, x: -.010 * x * x + .004 * sin(5 * a + 2 * x))
        bow_c = self.front(.690, .024) + (0, .006, .004)
        cravat = union(sphere(bow_c, .015), both(ellipsoid(bow_c + (.028, 0, 0), (.026, .019, .012), rot(z=8))), ellipsoid(bow_c + (0, -.035, .004), (.020, .034, .011)))
        buttons = union(*[ellipsoid(self.front(y, .013), (.0085, .0085, .006)) for y in (.505, .550, .595)])
        # the hat
        base, tip = V(.010, 1.085, -.020), V(.060, 1.345, -.040)
        d = (tip - base) / np.linalg.norm(tip - base)
        crown = cylinder(base, tip, .108, .134, .007)
        crown = (lambda f: lambda p: f(p) + .004 * sin((p - base) @ d * 60 + p[:, 0] * 18) * smoothstep(.04, .12, (p - base) @ d))(crown)

        def brim(p):
            q = p - base
            h = q @ d
            v = q - h[:, None] * d
            r = np.linalg.norm(v, axis=1)
            lift = .9 * q[:, 0] ** 2 * 1.6 - .35 * np.maximum(q[:, 2], 0) ** 2
            return rounded(.005, lambda _: r - .205, lambda _: np.abs(h - lift) - .0075)(p) * .85
        band = lambda p: rounded(.003, lambda q: np.abs(crown(q)) - .006, lambda q: np.abs((q - base) @ d - .036) - .021)(p)
        hat = smooth(.006, crown, brim)
        x, ey, ez = self.eye
        monocle = union(ring((x, ey, ez + .044), (.12, 0, 1), .043, .0050),
                        path([(x + .043, ey - .006, ez + .038), (.115, .930, .120), (.125, .860, .085)], [.0028] * 3))
        self.clothes = [
            Part("Trousers", "Stripes", trousers, self.body_weights, self.flat("#cfc6d8"), .0040, 5000),
            Part("Waistcoat", "Cloth", vest, self.body_weights, self.flat(self.gold), .0036, 2200),
            Part("Coat", "Cloth", coat, self.body_weights, self.flat(self.cloth_color), .0038, 7500),
            Part("Cuffs", "Cloth", union(cuffs, lapels, collar), self.trim_weights, self.flat("#c9a03e"), .0032, 6000),
            Part("CoatTail", "Cloth", tail_, self.coat_tail_weights, self.flat(self.cloth_color), pair=True),
            Part("Cravat", "Cloth", cravat, self.on("chest"), self.flat("#f3ece0"), .0028, 1200),
            Part("Buttons", "Metal", buttons, self.body_weights, self.flat("#fff0c0"), .0020, 500),
            Part("Hat", "Cloth", self.at_head(hat), self.on("head"), self.flat("#43204f"), .0042, 4200),
            Part("HatBand", "Cloth", self.at_head(band), self.on("head"), self.flat(self.red), .0034, 1400),
            Part("Monocle", "Metal", self.at_head(monocle), self.on("head"), self.flat(self.gold), .0020, 1500)]
        self.covering = [trousers, coat, self.at_head(hat), collar]

    def trim_weights(self, p):
        """The collar stays with the chest, the rest moves with the coat below it."""
        w = self.body_weights(p)
        k = smoothstep(.03, .0, self.J["neck"][1] - .02 - p[:, 1]) * (np.abs(p[:, 0]) < self.J["upperArm_L"][0] * 1.0)
        return w * (1 - k[:, None]) + rigid(p, "chest") * k[:, None]

    def coat_tail_weights(self, p):
        J = self.J
        k = (.65 * smoothstep(J["hips"][1], J["shin_L"][1], p[:, 1]))[:, None]
        return rigid(p, "hips") * (1 - k) + rigid(p, "thigh_L") * k

    def body_fur_scale(self, p):
        return .9

    def posture(self):
        return each(aSo=6, sp=-3, np=2, raised=16)

    def clips(self):
        def idle(u, t):
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            show = wave_between(u, .45, .88, .08)
            p = each(hy=-.022 + .004 * b, hx=.012, hr=-3, sp=-3 - b, sr=3, np=2 + b - 8 * show, nw=-10 + 26 * show + 5 * s, nr=5 * show, lid=max(.30, blink(t, 1.4, 4.0)), low=.35,
                     brow=.35 + .35 * show, ba=10, jaw=7 * show, lRx=.03, lRz=.05, lRw=22)
            # one hand on the hip, the other presents an audience that only he can see
            p.update(aLs=-26, aLo=46, aLe=90, aLt=34, fL=.7, aRs=8 + 46 * show, aRo=20 + 44 * show, aRe=40 - 14 * show + 8 * s * show, aRt=20 - 62 * show, fR=.45 - .35 * show, sw=-10 * show)
            return p
        wide = dict(stand, **each(sp=-12, np=-16, aSs=24, aSo=100, aSe=22, aSt=-60, fS=.05, shS=10, jaw=24, low=.6, lid=.45, brow=.8, ba=8))
        bow = dict(stand, **each(hp=34, sp=34, np=-6, lid=.8, brow=.3, ba=8, jaw=4, low=.4), hy=-.05, hz=-.06, lRz=-.12, aRs=62, aRo=2, aRe=96, aRt=60, fR=.4, aLs=-46, aLo=64, aLe=10,
                   fL=.1, lLz=.05)
        laugh = lambda s: dict(wide, sp=-16 + 4 * s, np=-22 + 5 * s, jaw=20 + 6 * s, hy=-.03 + .010 * s, **each(aSo=96 + 5 * s, shS=10 + 5 * s))
        # --- the finale: on the ground, with a cane in his left hand ----------------------------------
        cane = dict(aLs=26, aLo=26, aLe=20, aLt=10, fL=.92)
        poised = dict(stand, **each(hy=-.022, sp=-3, np=1, nw=-6, lid=.32, low=.35, brow=.35, ba=10, jaw=3), hr=-2, sr=2, lRx=.03, lRz=.05, lRw=22, aRs=6, aRo=26, aRe=40, aRt=20, fR=.45, **cane)

        def leaning(u, t):
            """One hand on the cane; the other twirls the end of his beard."""
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            twirl = wave_between(u, .30, .72, .08)
            p = dict(poised, hy=-.022 + .004 * b, sp=-3 - b, nw=-6 + 14 * s, nr=5 * twirl, lid=max(.32 + .2 * twirl, blink(t, .7, 3.4)), jaw=3 + 3 * twirl, ew=-10 * twirl)
            p.update(aRs=6 + 56 * twirl, aRo=26 - 10 * twirl, aRe=40 + 78 * twirl + 8 * sin(12 * pi * u) * twirl, aRt=20 + 30 * twirl, fR=.45 + .35 * twirl)
            return p

        def strut(u, t):
            """Long steps with a straight back; the cane comes forward with the right foot."""
            p = walk(u, t)
            w = cos(2 * pi * u)
            p.update(sp=-4, np=-2, nw=-4 * w, lid=.4, low=.35, ba=8, jaw=3, aLs=24 - 20 * w, aLo=22, aLe=24 + 8 * w, fL=.92, aRs=26 * w, aRo=24, aRe=46, fR=.4)
            return p

        def cackle(u, t):
            """Bends back and laughs at the sky, eight times."""
            k = sin(2 * pi * u * 8)
            a = sin(2 * pi * u)
            return dict(poised, **each(hy=-.035 + .012 * k, hp=-6, sp=-14 + 4 * k, np=-20 + 5 * k, nr=5 * a, nw=6 * a, sr=2 * a, jaw=24 + 7 * k, lid=.75, low=.75, brow=.9, ba=10, shS=10 + 6 * k), hr=0, aRs=50, aRo=2, aRe=96, aRt=62, fR=.35, aLs=22, aLo=64 + 4 * k, aLe=26)

        # TipHat: the hand is at the brim at .14 s, the hat leaves the hand at .5 s
        brim = {k: v for k, v in abilities._brim.items() if k != "pR"}
        tip = keys((0, dict(poised, **brim, pR=0)), (.14, dict(poised, **brim, pR=1, fR=.8, nr=5, lid=.5)), (.24, dict(poised, **brim, pR=.3, sp=-8, aRs=120, aRo=50, aRe=50, fR=.85, lid=.4)),
                   (.38, dict(poised, **brim, pR=0, hy=-.060, hw=-16, sp=2, sw=-46, nw=44, aRs=30, aRo=84, aRe=74, aRt=-10, fR=.9, lLz=.10, lRz=-.10, brow=.0, ba=18, lid=.25, jaw=8)),
                   (.50, dict(poised, **brim, pR=0, hy=-.070, hw=10, hp=6, sp=12, sw=34, nw=-34, aRs=88, aRo=40, aRe=4, aRt=-10, fR=.3, lLz=.17, lRz=-.13, lRp=30, lRy=.050, brow=.0, ba=18, lid=.2, jaw=24)),
                   (.64, dict(poised, **brim, pR=0, hy=-.070, hw=16, hp=6, sp=14, sw=44, nw=-42, aRs=70, aRo=-6, aRe=30, fR=.05, lLz=.17, lRz=-.13, lRp=34, lRy=.056, brow=.2, ba=14, jaw=18)), (1.0, dict(poised, **brim, pR=0)))

        # JumpIn: headfirst into a hat .8 m in front of him, and below the ground at .8 s. PopOut: up from a hat at his place
        leap = dict(poised, **each(air=1, brow=.8, lid=.1, jaw=14, lSp=50, lSy=.02))
        arrow = dict(leap, **each(sp=-4, np=8, aSs=172, aSo=10, aSe=6, fS=.1, lSx=-.03, lSy=-.01, lSp=66))
        jump_in = keys((0, poised), (.16, dict(poised, **each(hy=-.170, hp=26, sp=24, np=-26, aSs=-46, aSo=30, lSk=16, brow=.2))), (.28, dict(arrow, **each(lSy=.05, lSp=40), hy=.15, hz=.10, hp=18)), (.42, dict(arrow, hy=.42, hz=.30, hp=96)),
                       (.54, dict(arrow, hy=.40, hz=.44, hp=160)), (.66, dict(arrow, hy=-.10, hz=.50, hp=178)), (.80, dict(arrow, hy=-1.30, hz=.50, hp=180)))
        ta_da = dict(wide, hy=-.030, fL=.92, aLs=30, aLo=74, aLe=40)
        pop_out = keys((0, dict(leap, **each(hy=-1.45, aSs=172, aSo=10, aSe=6, sp=0))), (.20, dict(leap, **each(hy=.10, aSs=172, aSo=14, aSe=6, lSp=60))), (.34, dict(leap, **each(hy=.26, aSs=120, aSo=70, aSe=20, lSy=.12, lSz=.08, lSp=20, jaw=22), hw=180)),
                       (.50, dict(poised, **each(hy=-.120, hp=10, sp=14, np=-10, lSx=.05, lSk=20, aSs=30, aSo=70), hw=360)), (.66, dict(ta_da, hw=360)), (.90, dict(ta_da, hw=360)), (1.10, dict(poised, hw=360)))

        # Kick: the foot is farthest out at .32 s
        chamber = dict(poised, hy=-.030, hp=-6, hr=5, sp=8, sw=-14, lRy=.26, lRz=.06, lRp=30, lRx=-.03, lRw=0, aRs=-20, aRo=60, aRe=40, ba=16, brow=.0, lid=.25)
        out_ = dict(chamber, hy=-.020, hp=-24, sp=6, sw=16, np=10, lRy=.36, lRz=.52, lRp=-10, aRs=-40, aRo=70, aRe=16, aLs=30, aLo=70, jaw=20)
        kick = keys((0, poised), (.18, chamber), (.32, out_), (.40, out_), (.54, dict(chamber, lRy=.14)), (.75, poised))

        def reel(u, t):
            """Hangs on his cane while the world goes round."""
            a = 2 * pi * u
            return dict(poised, **each(hy=-.075 + .012 * cos(2 * a), hx=.050 * sin(a), hr=-8 * sin(a), hp=5 * cos(a), sp=12 + 9 * cos(a - .4), sr=12 * sin(a - .4), np=8 + 12 * cos(a - .9), nr=18 * sin(a - .9), lSx=.06, lSk=14, low=.35, lid=.35, brow=.9, ba=-14,
                                       jaw=14 + 4 * sin(2 * a), ep=16 * sin(2 * a), ew=22 * cos(2 * a)), aRs=24 + 20 * cos(a), aRo=48 + 14 * sin(a), aRe=30, fR=.2, aLs=36 - 12 * cos(a), aLo=30 + 14 * sin(a), aLe=26)
        # Beaten: staggers, sinks on his seat, and then falls on his back with the legs in the air
        struck = dict(poised, **each(hy=-.055, hz=-.05, hp=-12, sp=-20, np=-18, aSo=76, aSe=30, lid=1, low=1, jaw=28, brow=.4, ba=-10), aLs=50, aRs=60, fR=0, lLz=.12, lRz=.02)
        wobble = dict(struck, **each(hz=-.10, sp=8, np=16, lid=.3, low=.3, brow=1.2, ba=-16, jaw=16), hr=10, sr=-14, lLz=-.10, lRz=.06, lRy=.04)
        seat = each(hy=-.352, hz=-.20, hp=-4, sp=12, np=10, lSz=.12, lSy=.012, lSp=-34, lSk=10, lSx=.05, lSw=20, aSs=-30, aSo=62, aSe=44, fS=.1, lid=.2, brow=1.3, ba=-18, jaw=20)
        down = each(air=1, hy=-.400, hz=-.26, hp=-88, sp=2, np=12, aSs=20, aSo=86, aSe=10, fS=.15, lid=1, low=1, brow=.6, ba=-14, jaw=14)
        legs = lambda k: dict(down, lLy=.16 + .05 * k, lRy=.16 - .05 * k, lLz=.20, lRz=.20, lLp=10, lRp=10, lLx=.05, lRx=.05)
        beaten = keys((0, struck), (.12, struck), (.42, wobble), (.72, dict(wobble, hz=-.14, hr=-10, sr=14, lLz=-.08, lRz=-.16, lRy=0, lLy=.04)), (1.02, dict(stand, **dict(seat, aLs=-10, aRs=-10))), (1.10, dict(stand, **dict(seat, sp=22))), (1.35, dict(stand, **dict(seat, sp=2, np=-10))),
                      (1.62, dict(stand, **legs(1))), (1.76, dict(stand, **legs(-1))), (1.92, dict(stand, **legs(.6))), (2.2, dict(stand, **dict(down, lLz=.02, lRz=.02, lLp=30, lRp=30, lLx=.05, lRx=.05))), (2.5, dict(stand, **dict(down, lLz=.02, lRz=.02, lLp=30, lRp=30, lLx=.05, lRx=.05))))

        def sulk(u, t):
            """On the ground with his chin on his fist. The other hand rubs circles into the sand; without the cane."""
            a, b = sin(2 * pi * u), sin(4 * pi * u)
            sigh = wave_between(u, .55, .85, .10)
            return dict(stand, **each(hy=-.352, hz=-.10, hp=-4, sp=30 - 8 * sigh, sr=3, np=6 + 4 * sigh, nr=8, nw=10, lSz=.155, lSy=.012, lSp=-10, lSx=-.02, lSk=52, lSw=26, lid=max(.55 + .35 * sigh, blink(t, .8)), low=.25, brow=.1 + .6 * sigh, ba=16 - 26 * sigh, jaw=1 + 8 * sigh, ew=10, ep=14),
                        pR=1, pRx=.045, pRy=.842, pRz=.150, pRh=1, pRe=-1, fR=.95, aLs=64 + 7 * a, aLo=26 + 7 * cos(2 * pi * u), aLe=22, aLt=10, fL=.92)
        return {"Cane_Idle": loop(5.0, leaning), "Cane_Walk": loop(.95, strut), "Laugh": loop(2.0, cackle), "TipHat": tip, "JumpIn": jump_in, "PopOut": pop_out, "Kick": kick, "Dizzy": loop(1.8, reel), "Beaten": beaten,
                "Sulk": loop(4.0, sulk), "Idle": loop(6.0, idle), "Victory": keys((0, stand), (.35, wide), (.75, wide), (1.15, bow), (1.65, bow), (2.05, wide),
                                                         *[(2.2 + .13 * i, laugh((-1) ** i)) for i in range(7)], (3.3, wide))}


class Kiki(Monkey):
    """Capuchin, pirate and racer: cream face under a dark crown, bicorne, striped shirt and a red sash."""
    name, title, size, kart_scale = "Kiki", "Kiki", .95, 1.04
    chest_tufts = False
    hair_lift = 0.30
    fur, fur_tip, skin_color, lid_color, hand_color = "#4c3527", "#7a5a42", "#e6b592", "#d6a07c", "#a9795c"
    cream = "#f0dcb4"
    iris, eye = ("#4f9ea8", "#164a55"), (.066, .960, .116)
    cloth_color, accent_color, metal_color = "#28324a", "#d13a3a", "#f0c048"
    proportions = dict(leg=1.0, torso=.94, shoulders=.96, arm=.96, head=1.0, tail=1.0, neck=.9,
                       tail_curve=[(0, .425, -.085), (0, .400, -.185), (0, .450, -.285), (0, .560, -.340), (0, .680, -.330), (0, .745, -.255), (0, .700, -.190), (0, .640, -.225)])
    belly, pelvis = (.90, 1, .90), (.96, 1, .96)
    arm_r, leg_r = (.92, .95, .95, 1), (.95, .95, .95, 1)
    muzzle, muzzle_at, mouth_w, mouth_curve = (.88, .92, .92), (0, 0, 0), .070, 4.5
    skull = (.168, .158, .152)
    ear_scale = (.80, .78, .9)

    def ear_at(self):
        return .160, .935, -.012

    def hair_rings(self):
        return [r for r in super().hair_rings() if r[0] > 70]

    def hair_sweep(self, d, tilt):
        return V(.5 * d[0], -.5, -.6)

    def extra_locks(self):
        return self.cheek_locks(.004, .004)

    def nose_shape(self):
        return ellipsoid((0, .918, .164), (.024, .013, .018)), both(ellipsoid((.011, .914, .180), (.005, .0035, .008)))

    def paint_head(self, p, n):
        q = self.to_head(p)
        front = smoothstep(-.050, .005, q[:, 2] + .25 * (np.abs(q[:, 0]) - .15))
        return mix(super().paint_head(p, n), rgb(self.cream), front * smoothstep(1.075, 1.035, q[:, 1]))

    def paint_body(self, p, n):
        c = super().paint_body(p, n)
        arms = np.abs(p[:, 0]) < self.J["upperArm_L"][0] + (self.J["foreArm_L"][0] - self.J["upperArm_L"][0]) * .55
        high = smoothstep(self.J["chest"][1] - .03, self.J["chest"][1] + .02, p[:, 1])
        k = high * smoothstep(self.J["foreArm_L"][0] * .95, self.J["foreArm_L"][0] * .70, np.abs(p[:, 0]))
        return mix(c, rgb(self.cream), k)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        shorts = self.shorts(.205, .470, .014)
        trunk_arms = smooth(.020, self.torso, self.arm_L, self.arm_R)
        shirt = rounded(.0045, lambda p: np.abs(trunk_arms(p) - .0100) - .0050, lambda p: T((0, .462, 0))[1] - p[:, 1], lambda p: p[:, 1] - T((0, .735, 0))[1], self.sleeve(.062))
        y = T((0, .478, 0))[1]
        sash = rounded(.005, lambda p: np.abs(self.torso(p) - .0200) - .0060 + .0016 * sin(p[:, 1] * 520 + p[:, 0] * 25), lambda p: np.abs(p[:, 1] - y + .12 * p[:, 0]) - .021)
        k = V(.106, y - .012, .042)
        knot = ellipsoid(k, (.020, .020, .020))
        ends = [ribbon(spline([tuple(k), tuple(k + (.018, -.045, .012 * m)), tuple(k + (.022 + .008 * m, -.105, .020 * m)), tuple(k + (.020, -.160 + .012 * m, .030 * m))], 6), V(1, .1, .3 * m),
                       np.linspace(.011, .021, 19), .0042, 10, lambda a, x: .003 * sin(3 * x + 4 * a)) for m in (-1, 1)]
        # the hat: a boat turned over, with a gold edge
        y0 = 1.050
        half = .265

        def shape(p):
            x = np.abs(p[:, 0]) / half
            low = y0 + .055 * x ** 2.2
            high = y0 + .165 - .040 * x ** 2 + .02 * np.exp(-(p[:, 0] / .06) ** 2)
            t = np.clip((p[:, 1] - low) / (high - low), 0, 1)
            return x, low, high, t

        def hat(p):
            x, low, high, t = shape(p)
            z = np.abs(p[:, 2] + .012)
            depth = .158 * np.sqrt(np.clip(1 - x ** 2, 0, 1)) * (1 - .86 * t ** .8) + .006
            d = np.stack([(z - depth) * .62, (low - p[:, 1]), (p[:, 1] - high) * .9, (x - 1) * half]) + .006
            return np.minimum(d.max(0), 0) + np.linalg.norm(np.maximum(d, 0), axis=0) - .006

        def edge(p):
            x, low, high, t = shape(p)
            z = np.abs(p[:, 2] + .012)
            return np.maximum(np.hypot(np.maximum(z - .020 * np.sqrt(np.clip(1 - x ** 2, 0, 1)), 0), (p[:, 1] - high) * .9) - .0095, (x - 1.005) * half) * .85
        badge = union(ellipsoid((0, 1.128, .098), (.024, .030, .014), rot(z=14)), both(ellipsoid((.026, 1.158, .082), (.020, .008, .007), rot(z=30))))
        hoop = ring((.205, .862, -.004), (1, 0, .25), .020, .0042)
        self.clothes = [
            Part("Shorts", "Cloth", shorts, self.body_weights, self.flat(self.cloth_color), .0036, 4500),
            Part("Shirt", "Stripes", shirt, self.body_weights, self.flat("#fbf4e6"), .0034, 4200),
            Part("Sash", "Cloth", union(sash, knot), self.body_weights, self.flat(self.accent_color), .0032, 2600),
            Part("SashEnds", "Cloth", join(*ends), self.on("hips"), self.flat(self.accent_color)),
            Part("Hat", "Cloth", self.at_head(hat), self.on("head"), self.flat("#28324a"), .0040, 4500),
            Part("HatEdge", "Metal", self.at_head(edge), self.on("head"), self.flat(self.metal_color), .0032, 2200),
            Part("Badge", "Metal", self.at_head(badge), self.on("head"), self.flat(self.metal_color), .0025, 1200),
            Part("Earring", "Metal", self.at_head(hoop), self.on("ear_L"), self.flat(self.metal_color), .0018, 700)]
        self.covering = [shorts, shirt, sash, self.at_head(hat)]

    def posture(self):
        return dict(ba=3, raised=14)

    def clips(self):
        def idle(u, t):
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            tap = max(0, sin(2 * pi * u * 9)) * wave_between(u, .50, .95, .05)
            return each(hy=-.022 + .004 * b, hx=-.016, hr=4, sr=-5, sp=-2 - b, np=1 + b, nw=12 * sin(2 * pi * u + .5), nr=-3, aSs=-26, aSo=48 + b, aSe=92, aSt=34, fS=.75, lLx=.045, lLz=.055, lLw=20,
                        lLp=0, lLt=-24 * tap, lid=max(.18, blink(t, 1.2, 3.3)), low=.25, brow=.5, ba=5, tph=u, twa=11, twp=5, tc=2, ew=8 * sin(2 * pi * u + .8))
        salute = dict(stand, aLs=-26, aLo=48, aLe=92, aLt=34, fL=.75, aRs=112, aRo=64, aRe=104, aRt=10, fR=.05, sp=-6, np=-4, jaw=8, brow=.9, low=.5)
        point = dict(stand, aLs=-26, aLo=48, aLe=92, aLt=34, fL=.75, aRs=156, aRo=26, aRe=4, fR=.55, shR=16, sp=-10, np=-14, sr=5, jaw=22, brow=1, low=.5, lLz=.10, lRz=-.06, lRp=16)
        pump = dict(point, aRe=100, aRs=100, fR=1, hy=-.06, sp=4, jaw=10)
        return {"Idle": loop(4.6, idle), "Victory": keys((0, stand), (.28, salute), (.75, salute), (.92, dict(pump, hy=-.10)), (1.10, dict(point, hy=.10, air=1, **each(lSy=.05, lSp=30))),
                                                         (1.30, dict(pump, hy=-.08)), (1.46, point), (1.62, pump), (1.78, point), (2.3, dict(point, sr=8)))}


class Lulu(Monkey):
    """Proboscis monkey and diver: the nose, a round belly, a dotted bathing suit, mask and snorkel."""
    name, title, size, kart_scale = "Lulu", "Lulu", 1.06, .94
    chest_tufts = False
    hair_lift = 0.40
    fur, fur_tip, fur_belly, skin_color, lid_color, hand_color = "#d2c2a6", "#ece2ce", "#f1e6cf", "#e3a284", "#d28e72", "#8d8483"
    rust = "#b4552a"
    iris, eye_r, eye = ("#8a5a30", "#3a2010"), .046, (.064, .985, .112)
    cloth_color, accent_color = "#ff7d64", "#2fb5c4"
    fur_length = .014
    proportions = dict(leg=1.06, torso=1.0, shoulders=1.05, hips=1.18, depth=1.15, arm=1.04, foot=1.18, head=1.0, neck=.62, tail=1.0, seat=1.15,
                       tail_curve=[(0, .425, -.085), (0, .370, -.170), (0, .300, -.260), (0, .255, -.365), (0, .260, -.475), (0, .320, -.565), (0, .410, -.600), (0, .490, -.585)])
    chest, belly, pelvis = (1.05, 1, 1.05), (1.45, 1.12, 1.55), (1.22, 1.02, 1.10)
    tail_r = (.030, .021, .019, .024, .012)
    muzzle, muzzle_at, mouth_w, mouth_y, mouth_curve = (.94, .92, .86), (0, -.016, 0), .072, .833, 5.0
    skull = (.160, .165, .152)
    ear_scale = (.60, .60, .8)
    brow_y = .006

    def ear_at(self):
        return .152, .965, -.012

    def hair_rings(self):
        return [(8, 3, .060, .036), (26, 8, .064, .034), (46, 11, .062, .031), (66, 14, .054, .029), (86, 16, .044, .027), (106, 16, .040, .025), (126, 14, .036, .023)]

    def hair_sweep(self, d, tilt):
        return V(.3 * d[0], .15 - .6 * (tilt > 80), -1.1)

    def extra_locks(self):
        return self.cheek_locks(-.012, .004, .024)

    def nose_shape(self):
        nose = smooth(.018, path([(0, .990, .140), (0, .955, .190), (0, .905, .222), (0, .868, .222)], [.014, .026, .036, .036]), ellipsoid((0, .872, .218), (.044, .038, .032)))
        return nose, both(ellipsoid((.018, .842, .226), (.009, .012, .008)))

    def paint_head(self, p, n):
        q = self.to_head(p)
        return mix(np.tile(rgb(self.rust), (len(p), 1)), rgb("#e8b483"), smoothstep(.930, .870, q[:, 1]))

    def paint_body(self, p, n):
        c = super().paint_body(p, n)
        trunk = np.minimum(evaluate(self.torso, p), evaluate(both(cone(self.J["shoulder_L"], self.J["upperArm_L"], .04, .05)), p))
        high = smoothstep(self.J["spine"][1] - .02, self.J["chest"][1], p[:, 1])
        back = smoothstep(.010, -.030, p[:, 2] - .25 * (p[:, 1] - self.J["shoulder_L"][1]))
        return mix(c, rgb(self.rust), smoothstep(.045, .015, trunk) * high * back)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        y1 = T((0, .660, 0))[1]
        straps = lambda p: np.maximum(np.abs(np.abs(p[:, 0]) - .052) - .014, y1 - .05 - p[:, 1])
        leg_line = J["thigh_L"][1] - .050

        def suit(p):
            neckline = y1 - .040 + .030 * smoothstep(.0, .07, np.abs(p[:, 0])) - .02 * (p[:, 2] < 0)
            cover = np.minimum(p[:, 1] - neckline, straps(p))
            cover = np.maximum(cover, p[:, 1] - T((0, .735, 0))[1])
            cut_leg = leg_line + .45 * np.maximum(np.abs(p[:, 0]) - .055, 0) - p[:, 1]
            return rounded(.0045, lambda q: np.abs(self.hips_shape(q) - .0085) - .0050, lambda q: cover, lambda q: cut_leg * .9)(p)
        suit = cut(suit, sphere(J["tail1"] + (0, 0, -.002), .032))
        skirt_y = T((0, .455, 0))[1]

        def frill(p):
            a = np.arctan2(p[:, 0], p[:, 2])
            t = np.clip((skirt_y - p[:, 1]) / .05, 0, 1)
            return rounded(.0035, lambda q: np.abs(self.torso(p + V(0, 1, 0) * (t * .03)[:, None]) - .016 - .022 * t - .005 * t * sin(a * 18)) - .0042, lambda q: np.abs(p[:, 1] - skirt_y + .022) - .026)(p) * .75
        # the mask is pushed up over the forehead
        c, tilt = V(0, 1.085, .118), rot(x=-34)
        frame_ = lambda p, w, h: placed(box((0, 0, 0), (w, h, .020), .030), (0, 0, 0), c, 1, tilt)(p)
        rim = lambda p: np.maximum(frame_(p, .110, .050), -frame_(p, .094, .036) + 0)
        rim = cut(lambda p: frame_(p, .112, .054), lambda p: placed(box((0, 0, 0), (.092, .037, .060), .028), (0, 0, 0), c, 1, tilt)(p), k=.004)
        glass = lambda p: placed(box((0, 0, 0), (.096, .041, .006), .005), (0, 0, 0), c, 1, tilt)(p)
        strap = lambda p: rounded(.003, lambda q: np.abs(ellipsoid(SKULL + (0, .010, 0), V(*self.skull) + .030)(q)) - .006, lambda q: np.abs((q - V(0, 1.075, .10)) @ V(0, .96, -.28)) - .013,
                                  lambda q: q[:, 2] - .115)(p)
        snorkel = path([tuple(q) for q in spline([(-.175, 1.010, .100), (-.200, .990, .060), (-.214, 1.040, .010), (-.220, 1.180, -.010), (-.222, 1.330, -.012)], 6)], [.0125] * 25)
        tip = cylinder((-.222, 1.300, -.012), (-.223, 1.350, -.012), .0165, .0165, .003)
        self.clothes = [
            Part("Suit", "Dots", suit, self.body_weights, self.flat(self.cloth_color), .0036, 6000),
            Part("Frill", "Cloth", frill, self.body_weights, self.flat("#fbe3c8"), .0034, 4000),
            Part("Mask", "Teeth", self.at_head(union(rim, strap)), self.on("head"), self.flat(self.accent_color), .0034, 3400),
            Part("MaskGlass", "Glass", self.at_head(glass), self.on("head"), self.flat("#9fe0e8"), .0034, 500),
            Part("Snorkel", "Teeth", self.at_head(snorkel), self.on("head"), self.flat("#f6c945"), .0032, 1500),
            Part("SnorkelTip", "Teeth", self.at_head(tip), self.on("head"), self.flat("#f0705a"), .0028, 500)]
        self.covering = [suit, frill, self.at_head(union(rim, strap)), self.at_head(glass)]

    def posture(self):
        return each(aSo=7, sp=-3, np=2)

    def clips(self):
        def idle(u, t):
            b, s = sin(4 * pi * u), sin(2 * pi * u)
            pat = wave_between(u, .45, .92, .06)
            p = each(hy=-.026 + .005 * b, hx=.020 * s, hr=-4 * s, sp=-5 - 1.5 * b, sr=5 * s, np=4 + b, nr=5 * s, nw=8 * sin(2 * pi * u + .6), aSo=30 + 4 * b, aSs=6, aSe=30, aSt=16, fS=.25, lSx=.030, lSw=10,
                     lid=max(.26, blink(t, .9, 3.1, 3.3)), low=.4, brow=.55, tph=u, twa=10, twp=3)
            p.update(aRs=6 + 22 * pat, aRo=30 - 4 * pat, aRe=30 + (56 + 12 * sin(2 * pi * u * 9)) * pat, aRt=16 + 46 * pat, fR=.25)
            return p
        swim = lambda a, h: dict(stand, hw=h, hy=-.04 + .03 * cos(2 * a), aLs=90 + 74 * cos(a), aRs=90 - 74 * cos(a), aLo=34, aRo=34, aLe=26, aRe=26, fL=.05, fR=.05, sr=9 * cos(a), nr=-7 * cos(a), hr=5 * cos(a),
                                 hx=.03 * cos(a), jaw=18, brow=1, low=.6, np=-8)
        pose = dict(stand, **each(aSs=30, aSo=112, aSe=70, aSt=-70, fS=.05, jaw=20, low=.7, lid=.5, brow=1, sp=-10, np=-10), hx=-.02, sr=9, nr=9, lLz=.08, lLx=.05)
        return {"Idle": loop(4.8, idle), "Victory": keys((0, stand), *[(.22 + .16 * i, swim(i * pi / 2, 0)) for i in range(9)], (1.75, dict(squash, hw=0)),
                                                         (2.0, dict(pose, hy=.10, air=1, hw=360)), (2.2, dict(pose, hy=-.05, hw=360)), (2.7, dict(pose, hw=360)))}


class Dash(Monkey):
    """Ring-tailed lemur, the fastest on the isles: long legs, black eye patches, a striped tail as tall as the rest."""
    name, title, size, kart_scale = "Dash", "Dash", .98, .98
    chest_tufts = False
    hair_lift = 0.22
    fur, fur_tip, fur_belly, skin_color, lid_color, hand_color = "#8d8f98", "#b9bbc2", "#f1eee6", "#f1ece2", "#3a3840", "#3a3840"
    iris, eye, eye_r, pupil_size = ("#ffb21a", "#c85a08"), (.070, .968, .108), .052, .62
    cloth_color, accent_color = "#c7e04a", "#ff6a2a"
    fur_length, head_fur_length = .017, .014
    proportions = dict(leg=1.18, torso=.94, shoulders=.90, hips=.92, arm=.98, hand=.95, foot=1.22, head=.94, neck=1.1,
                       tail_curve=[(0, .425, -.085), (0, .440, -.190), (0, .540, -.270), (0, .680, -.290), (0, .820, -.270), (0, .950, -.290), (0, 1.060, -.365), (0, 1.110, -.470)])
    chest, belly, pelvis = (.94, 1, .95), (.82, 1, .86), (.92, 1, .92)
    arm_r, leg_r = (.80, .85, .85, .95), (.95, .85, .88, .90)
    tail_r = (.026, .038, .048, .050, .026)
    skull, jowl = (.160, .148, .148), (.062, .055, .080)
    muzzle, muzzle_at, mouth_w, mouth_y, mouth_curve = (.52, .62, 1.38), (0, .012, .020), .044, .874, 4.0
    ear_scale, ear_turn = (.62, .86, .8), (0, -30, -30)
    brow_width = .8
    face_triangles = 11000

    def ear_at(self):
        return .128, 1.060, -.015

    def hair_rings(self):
        return [r for r in super().hair_rings() if r[0] > 80]

    def hair_sweep(self, d, tilt):
        return V(.8 * d[0], -.35, -.8)

    def extra_locks(self):
        ears = [both(lock((.140, 1.045 + .012 * i, -.020 - .006 * i), (.205 - .014 * i, 1.120 + .028 * i, -.045), .022, (.010, 0, 0))) for i in range(3)]
        quiff = [lock((.012 * i, 1.095, .070 - .030 * abs(i)), (.022 * i, 1.165 - .014 * abs(i), -.010), .024, (0, .014, .02)) for i in (-1, 0, 1)]
        return [*self.cheek_locks(.020, -.004, .023), *ears, *quiff]

    def nose_shape(self):
        return ellipsoid((0, .912, .232), (.022, .016, .016)), both(ellipsoid((.009, .909, .247), (.0045, .0035, .006)))

    def patch(self, q):
        """The black rings around the eyes, drawn out towards the cheeks."""
        x, y = np.abs(q[:, 0]) - self.eye[0], q[:, 1] - self.eye[1]
        a = x * .80 + y * -.60
        b = x * .60 + y * .80
        return smoothstep(1.06, .94, np.hypot((a - .008) / .084, b / .068))

    def paint_face(self, p, n):
        q = self.to_head(p)
        c = super().paint_face(p, n)
        c = mix(c, rgb("#26242b"), self.patch(q))
        return mix(c, rgb("#1d1b20"), smoothstep(.006, .0, evaluate(self.nose_shape()[0], q)))

    def paint_ear(self, p, n):
        return np.tile(rgb("#5a5660"), (len(p), 1))

    def paint_head(self, p, n):
        q = self.to_head(p)
        c = super().paint_head(p, n)
        c = mix(c, rgb("#fbf8f0"), smoothstep(-.02, .03, q[:, 2]) * smoothstep(1.08, 1.03, q[:, 1]))
        return mix(c, rgb("#fbf8f0"), smoothstep(.135, .155, np.abs(q[:, 0])) * smoothstep(1.02, 1.05, q[:, 1]))

    def paint_body(self, p, n):
        c = super().paint_body(p, n)
        near = smoothstep(.022, .008, evaluate(self.tail, p)) * smoothstep(.05, .10, self.along_tail(p))
        band = smoothstep(-.25, .25, sin(self.along_tail(p) * 2 * pi * 7))
        return mix(c, mix(np.tile(rgb("#fbf8f0"), (len(p), 1)), rgb("#25232a"), band), near)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        shorts = self.shorts(.310, .470, .006)
        low, top = T((0, .455, 0))[1], T((0, .735, 0))[1]
        trunk_arms = smooth(.014, self.torso, self.arm_L, self.arm_R)
        jacket = rounded(.0045, lambda p: np.abs(trunk_arms(p) - .0130) - .0055, lambda p: low - p[:, 1], lambda p: p[:, 1] - top, self.sleeve(.034))
        zip_ = rounded(.002, lambda p: np.abs(self.torso(p) - .0185) - .0032, lambda p: np.abs(p[:, 0]) - .0055, lambda p: low + .008 - p[:, 1], lambda p: p[:, 1] - top + .030, lambda p: -p[:, 2])
        hem = rounded(.004, lambda p: np.abs(self.torso(p) - .0155) - .0070, lambda p: np.abs(p[:, 1] - low - .008) - .011)
        # goggles on the forehead
        gx, gy, gz, tilt = .058, 1.062, .118, rot(x=-32)
        d = V(0, 0, 1) @ tilt.T
        cups, lenses = [], []
        for m in (1, -1):
            c = V(gx * m, gy, gz)
            o = d + V(.22 * m, 0, 0)
            o /= np.linalg.norm(o)
            cups.append(cut(cylinder(c - o * .022, c + o * .026, .046, .044, .005), cylinder(c + o * .012, c + o * .06, .035, .035, .001)))
            lenses.append(ellipsoid(c + o * .012, (.037, .037, .010), tilt))
        strap = rounded(.003, lambda q: np.abs(ellipsoid(SKULL + (0, .004, 0), V(*self.skull) + .020)(q)) - .0055, lambda q: np.abs((q - V(gx, gy, gz)) @ V(0, .95, -.31)) - .013, lambda q: q[:, 2] - .120)
        bridge = cone((-.02, gy, gz + .012), (.02, gy, gz + .012), .009, .009)
        self.clothes = [
            Part("Shorts", "Cloth", shorts, self.body_weights, self.flat("#2b2d38"), .0034, 4000),
            Part("Jacket", "Cloth", jacket, self.body_weights, self.paint_jacket, .0034, 5200),
            Part("Hem", "Cloth", union(hem, zip_), self.body_weights, self.flat("#2b2d38"), .0030, 2200),
            Part("Scarf", "Cloth", self.scarf(.056, .019), self.on("chest"), self.flat(self.accent_color), .0034, 2200),
            Part("ScarfTail", "Cloth", self.scarf_tail((.014, .028)), self.scarf_weights, self.flat(self.accent_color), pair=True),
            Part("Goggles", "Leather", self.at_head(union(strap, bridge)), self.on("head"), self.flat("#2b2d38"), .0030, 1800),
            Part("GoggleCups", "Metal", self.at_head(union(*cups)), self.on("head"), self.flat("#d9dde2"), .0026, 2600),
            Part("Lenses", "Glass", self.at_head(union(*lenses)), self.on("head"), self.flat("#ff8a2a"), .0030, 900)]
        self.covering = [shorts, jacket, self.clothes[3].shape, self.at_head(union(strap, *cups))]

    def paint_jacket(self, p, n):
        side = smoothstep(.52, .60, np.abs(n[:, 0])) * smoothstep(self.J["upperArm_L"][0] * .9, self.J["upperArm_L"][0] * .8, np.abs(p[:, 0]))
        return mix(np.tile(rgb(self.cloth_color), (len(p), 1)), rgb("#f7f5ee"), side)

    def posture(self):
        return dict(tp=4)

    def clips(self):
        def idle(u, t):
            jog = 2 * pi * u * 8
            still = wave_between(u, .55, .97, .05)
            b = (1 - still) * .5 * (1 - cos(2 * jog))
            k = (1 - still) * sin(jog)
            p = each(hy=-.045 + .030 * b, sp=5, np=-4, nw=18 * sin(2 * pi * u) * still, aSs=8, aSo=20, aSe=74 - 30 * still, aSt=26, fS=.8 - .4 * still, lid=max(.08, blink(t, 1.9, 3.4)), low=.2, brow=.6, ba=5,
                     tp=2, tph=u * 2 % 1, twa=8, twp=6, scarf=-10 + 12 * b, jaw=3)
            p.update(lLy=.050 * max(0, k), lRy=.050 * max(0, -k), lLp=30 * max(0, k), lRp=30 * max(0, -k), aLs=8 - 34 * k, aRs=8 + 34 * k,
                     aLo=20 + 88 * still, aRo=20 + 10 * still, aLe=74 - 60 * still, sr=-10 * still * sin(pi * min(1, max(0, (u - .55) / .42))))
            return p
        sprint = lambda i: dict(stand, hp=12, sp=12, np=-18, hy=-.02, lid=.2, brow=.3, ba=12, jaw=8, scarf=-70, **{"fL": 1, "fR": 1, "aLe": 88, "aRe": 88, "aLs": 60 * (-1) ** i, "aRs": -60 * (-1) ** i,
                                "l%sy" % "LR"[i % 2]: .12, "l%sz" % "LR"[i % 2]: .06, "l%sp" % "LR"[i % 2]: 20})
        slide = dict(stand, hw=-55, hy=-.15, nw=50, lLx=.16, lRx=.10, lLp=-6, hr=-8, sr=14, np=-6, aLs=20, aLo=96, aLe=6, aRs=140, aRo=40, aRe=20, fL=.05, fR=1, jaw=20, brow=.9, ba=6, low=.5, scarf=-40)
        return {"Idle": loop(5.0, idle), "Victory": keys((0, stand), *[(.12 + .09 * i, sprint(i)) for i in range(10)], (1.15, dict(slide, hy=-.10)), (1.35, slide), (1.9, dict(slide, hy=-.14)), (2.4, slide))}


class Bandit(Monkey):
    """The bandit macaque: red face behind a mask, pale mohawk, a sack full of stolen mangoes on a crooked back."""
    name, title, size, kart_scale = "Bandit", "Bandit macaque", .88, 1.10
    hair_lift = 0.40
    fur, fur_tip, fur_belly, skin_color, lid_color, hand_color = "#a18e74", "#c9b99e", "#d9ccb4", "#e07a63", "#c9604d", "#b9614f"
    iris, eye, eye_r, iris_size, pupil_size = ("#e8d24a", "#8a6a10"), (.064, .965, .116), .048, .85, .70
    cloth_color, accent_color, belt_color = "#4b4a3a", "#5a3f8c", "#6b4a2a"
    fur_length, head_fur_length = .022, .020
    proportions = dict(vine=.20, leg=.82, torso=.92, shoulders=1.02, hips=1.0, arm=1.08, hand=1.12, foot=1.08, head=.98, neck=.6, head_forward=.040, seat=1.0)
    belly = (1.08, 1.0, 1.10)
    arm_r, leg_r = (1.0, 1.05, 1.15, 1.1), (1, 1.05, 1.05, 1.05)
    has_tail = False
    muzzle, mouth_w, mouth_y, mouth_curve = (1.02, .95, 1.10), .088, .852, 6.0
    skull = (.160, .150, .150)
    ear_scale = (.72, .80, .9)

    def ear_at(self):
        return .156, .960, -.020

    def hair_rings(self):
        return [r for r in super().hair_rings() if r[0] > 60]

    def hair_sweep(self, d, tilt):
        return V(1.1 * d[0], -.25, -.45)

    def extra_locks(self):
        crest = [lock((0, 1.095 - .010 * i * i * .6, .070 - .045 * i), (.006 * (-1) ** i, 1.215 - .020 * i * i * .8, .050 - .070 * i), .040, (0, .010, .012)) for i in range(5)]
        return [*crest, *self.cheek_locks(.030, -.004, .027)]

    def paint_head(self, p, n):
        q = self.to_head(p)
        c = super().paint_head(p, n)
        crest = smoothstep(.040, .022, np.abs(q[:, 0])) * smoothstep(1.075, 1.105, q[:, 1])
        return mix(c, rgb("#f3e8cd"), crest)

    def dress(self):
        self.covered = []
        T, J = self.rig.trunk, self.J
        shorts = self.shorts(.285, .470, .012)
        ragged = lambda p, f=shorts: np.maximum(f(p), (J["shin_L"][1] + .052 + .016 * np.abs(sin(np.arctan2(np.abs(p[:, 0]) - J["shin_L"][0], p[:, 2]) * 4)) - p[:, 1]) * .7)
        belt = self.belt(.468, .012)
        # the mask lies on the face, open at the eyes
        E = V(*self.eye)
        head = smooth(.02, inflate(self.skull_shape(), .012), self.brow_ridge(), self.muzzle_shape())
        band_ = rounded(.003, lambda p: np.abs(head(p) - .0045) - .0050, lambda p: np.abs(p[:, 1] - E[1] - .004) - .052 + .030 * smoothstep(.10, -.05, p[:, 2]))
        mask = cut(band_, both(ellipsoid(E + (.002, 0, .03), (.056, .042, .070), rot(z=8))), k=.004)
        knot = ellipsoid((0, .968, -.176), (.024, .020, .016))
        ends = [ribbon(spline([(0, .968, -.176), (.030 * m, .940, -.205), (.050 * m, .890, -.215), (.062 * m + .01, .835 + .012 * m, -.232)], 6), V(.2 * m, .3, -1), np.linspace(.010, .022, 19), .0040, 10,
                       lambda a, x: .004 * sin(3 * x + 5 * a)) for m in (-1, 1)]
        # the sack, with the shapes of mangoes in it
        s = T((0, .600, -.09)) + (.012, .012, -.115)
        lumps = [ellipsoid(s + V(x, y, z), (.046, .054, .044)) for x, y, z in ((-.062, -.030, -.050), (.060, -.045, -.045), (.010, .030, -.080), (.075, .040, .0), (-.075, .050, .0), (0, -.080, -.050))]
        sack = smooth(.040, ellipsoid(s, (.128, .132, .105)), *lumps)
        neck_ = s + (.0, .165, .040)
        sack = smooth(.030, sack, cone(tuple(s + (0, .09, .02)), tuple(neck_), .060, .026), cylinder(neck_ - (0, .012, .004), neck_ + (.004, .040, .012), .026, .050, .010))
        folds = lambda p, f=sack: f(p) + .0018 * sin(np.arctan2(p[:, 0] - s[0], p[:, 2] - s[2]) * 12) * smoothstep(s[1] + .04, s[1] + .13, p[:, 1])
        tie = ring(tuple(neck_ - (0, .008, 0)), (0, 1, .15), .029, .0075)
        strap = rounded(.004, lambda p: np.abs(smooth(.02, self.torso, self.arm_L, self.arm_R)(p) - .0185) - .0050,
                        lambda p: np.abs((p - T((0, .60, 0))) @ V(.80, .60, 0)) - .013, lambda p: np.abs(p[:, 0]) - .135, lambda p: T((0, .47, 0))[1] - p[:, 1])
        self.clothes = [
            Part("Shorts", "Cloth", ragged, self.body_weights, self.flat(self.cloth_color), .0034, 4500),
            Part("Belt", "Leather", union(belt, strap), self.body_weights, self.flat(self.belt_color), .0032, 2800),
            Part("Mask", "Cloth", self.at_head(union(mask, knot)), self.on("head"), self.flat(self.accent_color), .0030, 4200),
            Part("MaskEnds", "Cloth", self.head_mesh(join(*ends)), self.on("head"), self.flat(self.accent_color)),
            Part("Sack", "Cloth", folds, self.on("chest"), self.paint_sack(s), .0045, 4500),
            Part("SackTie", "Leather", tie, self.on("chest"), self.flat(self.belt_color), .0030, 500)]
        self.covering = [ragged, belt, strap, sack, self.at_head(mask)]

    def paint_sack(self, s):
        def paint(p, n):
            patch = np.maximum(np.abs(p[:, 0] - s[0] - .055), np.abs(p[:, 1] - s[1] + .03))
            return mix(np.tile(rgb("#c2a16b"), (len(p), 1)), rgb("#8b5a3c"), smoothstep(.040, .034, patch) * (n[:, 2] < 0))
        return paint

    def posture(self):
        return each(sp=9, np=-10, aSo=5, aSe=8)

    def clips(self):
        def idle(u, t):
            b = sin(4 * pi * u)
            look = wave_between(u, .10, .42, .04) - wave_between(u, .52, .84, .04)
            rub = sin(2 * pi * u * 11)
            p = each(hy=-.075 + .006 * b, hp=12, sp=22 - 2 * b, np=-24, nw=44 * look, nr=6 * look, ew=14 * look, aSs=50, aSo=10, aSe=82, aSt=44, fS=.35, lSx=.030, lSk=16, lSw=14, shS=8,
                     lid=max(.30, blink(t, .45, 2.1)), low=.45, brow=.1, ba=16, jaw=3 + 3 * max(0, b))
            p.update(aLs=50 + 5 * rub, aRs=50 - 5 * rub)
            return p
        laugh = lambda s: dict(stand, **each(hy=-.06 + .014 * s, sp=-8 + 5 * s, np=-18 + 6 * s, jaw=20 + 6 * s, lid=.75, low=.8, brow=.8, lSx=.03, lSk=14, shS=8 + 6 * s), aLs=38, aLo=12, aLe=96, aLt=52, fL=.3,
                               aRs=70, aRo=30, aRe=16 + 5 * s, fR=.55)
        slap = lambda s: dict(stand, **each(hy=-.11, hp=22, sp=26, np=-12 + 4 * s, jaw=22, lid=.85, low=.8, brow=.7, lSx=.03, lSk=18), aLs=38, aLo=12, aLe=96, aLt=52, aRs=26 + 20 * s, aRo=14, aRe=30 + 24 * s, fR=.1)
        return {"Idle": loop(4.2, idle), "Victory": keys((0, stand), *[(.22 + .11 * i, laugh((-1) ** i)) for i in range(8)], *[(1.2 + .14 * i, slap((-1) ** i)) for i in range(5)],
                                                         *[(1.95 + .11 * i, laugh((-1) ** i)) for i in range(5)])}


CAST = {c.name: c for c in (Monkey, Gogo, Pip, Nana, Baron, Kiki, Lulu, Dash, Bandit)}
