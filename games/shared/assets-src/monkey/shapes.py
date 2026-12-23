"""The base character: body parts as distance fields, with material, color, fur and skin weights for each.

Monkey is Jaime. Every other member of the cast is a subclass in cast.py that changes proportions, colors, hair, face
and clothes. Head parts are written in Jaime's head space and moved to the character's head by at_head(); hands and
feet likewise. Colors are sRGB, 0..1.
"""
from dataclasses import dataclass
from typing import Callable, Optional
import numpy as np
from sdf import *
from rig import JAIME, INDEX, NAMES, Rig, rigid, flipped, smoothstep


def rgb(h):
    return np.array([int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)])


def mix(a, b, t):
    return a + (b - a) * np.asarray(t)[..., None]


@dataclass
class Part:
    name: str
    material: str
    shape: object                       # a distance field, or finished (vertices, triangles, normals)
    weights: Callable
    paint: Callable                     # (points, normals) -> colors
    step: float = .0035
    triangles: int = 1000
    pair: bool = False                  # also emit the mirror image
    shade: float = .25                  # the darkest that occlusion may get
    fur: Optional[Callable] = None      # points -> length of the fur in metres
    box: tuple = ((-.8, -.05, -.8), (.8, 2.0, .8))
    uv: Optional[Callable] = None       # points -> texture coordinates, instead of the material's own


def spline(pts, n=5):
    """Catmull-Rom points through pts."""
    p = np.array([2 * V(*pts[0]) - V(*pts[1])] + [V(*q) for q in pts] + [2 * V(*pts[-1]) - V(*pts[-2])])
    out = []
    for i in range(1, len(p) - 2):
        for t in np.linspace(0, 1, n, endpoint=False):
            a, b, c, d = p[i - 1:i + 3]
            out.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    return np.array(out + [p[-2]])


def lock(base, tip, width, bend=(0, 0, 0)):
    """A tapered, curved lock of hair."""
    a, b = V(*base), V(*tip)
    m = (a + b) / 2 + V(*bend)
    return path([tuple(a), tuple(m), tuple(b)], [width, width * .72, width * .08])


HEAD = V(0, .765, 0)                    # Jaime's head joint, the origin of head space
SKULL = V(0, .965, -.012)


class Monkey:
    name = "Jaime"
    title = "Jaime"
    size = 1.0                          # overall scale, applied last
    kart_scale = 1.0                    # scale at which the character fits a kart built for Jaime

    # colors
    fur, fur_tip = "#7a4a2c", "#9a6440"
    fur_belly = None                    # chest and belly, when lighter
    skin_color, lid_color = "#d9a06c", "#cd9462"
    hand_color = None
    foot_color = None
    iris = ("#b3571a", "#5c1f09")       # around the pupil, at the rim
    iris_size, pupil_size = 1.0, 1.0
    eye_texture = "eye"
    cloth_color, accent_color, belt_color, metal_color = "#2f6f8f", "#f2a51d", "#5b3a1e", "#e8b84a"

    # fur
    fur_length, head_fur_length = .016, .013

    # skeleton, see Rig
    proportions = dict()

    # radii as factors on Jaime's: (x, y, z) of chest, belly and pelvis; along the arm and leg
    chest, belly, pelvis, neck_r = (1, 1, 1), (1, 1, 1), (1, 1, 1), 1
    arm_r = (1, 1, 1, 1)                # shoulder, elbow, forearm, wrist
    leg_r = (1, 1, 1, 1)                # thigh, knee, calf, ankle
    tail_r = (.034, .025, .021, .030, .012)
    has_tail, tail_end_tuft = True, True
    cuff_locks = True
    coat_sleeves = False                # no locks at the elbows, which would come through
    hair_lift, hair_length = .75, 1.0   # how far locks stand off the head, and a factor on their length

    # head, in Jaime's head space
    eye, eye_r = (.066, .965, .118), .050
    skull = (.172, .165, .158)
    jowl = (.075, .062, .085)
    muzzle, muzzle_at = (1, 1, 1), (0, 0, 0)
    mouth_y, mouth_curve, mouth_w, mouth_z = .858, 3.4, .078, .095
    ear_scale, ear_turn = (1, 1, 1), (0, -28, -10)
    brow_y = 0.0
    brow_width = 1.0

    def __init__(self):
        self.rig = Rig(eye=self.eye, ear=self.ear_at(), **self.proportions)
        self.J = self.rig.pos
        self.rng = np.random.default_rng(7)
        self.rng.random(36)             # keeps Jaime's hair as it was when the cuffs drew from the same numbers
        self.build_body()
        self.build_head()
        self.build_hands()
        self.dress()

    def ear_at(self):
        return .165, .945, -.01

    # --- places -----------------------------------------------------------------------------------

    def at_head(self, f):
        return placed(f, HEAD, self.J["head"], self.rig.head)

    def to_head(self, p):
        """Points in head space."""
        return (p - self.J["head"]) / self.rig.head + HEAD

    def head_point(self, q):
        return self.J["head"] + (V(*q) - HEAD) * self.rig.head

    def head_mesh(self, m):
        v, t, n = m
        return self.J["head"] + (v - HEAD) * self.rig.head, t, n

    def at_hand(self, f):
        return placed(f, JAIME["hand_L"], self.J["hand_L"], self.rig.hand)

    def at_foot(self, f):
        return placed(f, JAIME["foot_L"], self.J["foot_L"], self.rig.foot)

    # --- body -------------------------------------------------------------------------------------

    def trunk_ball(self, c, r, k):
        r = V(*r) * V(*k)
        return ellipsoid(self.rig.trunk(c), r * (1, self.rig.torso, 1))

    def build_body(self):
        J, T = self.J, self.rig.trunk
        neck = .050 * self.neck_r
        self.torso = smooth(.05,
                            self.trunk_ball((0, .635, -.008), (.098, .090, .074), self.chest),
                            self.trunk_ball((0, .530, .008), (.092, .105, .080), self.belly),
                            self.trunk_ball((0, .430, -.005), (.100, .068, .080), self.pelvis),
                            cone(T((0, .69, -.005)), J["head"] + (0, .035 * self.rig.head, 0), neck, neck))
        s, e, f, w = self.arm_r
        mid = J["foreArm_L"] + (J["hand_L"] - J["foreArm_L"]) * .36
        self.arm_L = smooth(.02 * max(1, s),
                            cone(T((.060, .672, -.013)), J["upperArm_L"], .040 * s, .044 * s),
                            cone(J["upperArm_L"], J["foreArm_L"], .043 * s, .031 * e),
                            cone(J["foreArm_L"], mid, .031 * e, .037 * f),
                            cone(mid, J["hand_L"], .037 * f, .029 * w))
        t, k, c, a = self.leg_r
        j, h, n = J["thigh_L"], J["shin_L"], J["foot_L"]
        lower = h + (n - h) * .41 + (0, 0, -.010)
        self.leg_L = smooth(.025,
                            cone(j, j + (h - j) * .6, .064 * t, .052 * t),
                            cone(j + (h - j) * .6, h, .052 * t, .038 * k),
                            cone(h, lower, .038 * k, .041 * c),
                            cone(lower, n, .041 * c, .031 * a))
        self.arm_R, self.leg_R = mirror(self.arm_L), mirror(self.leg_L)
        self.hips_shape = smooth(.03, self.torso, self.leg_L, self.leg_R)

        self.tail_curve = spline(self.rig.tail_points, 5)
        self.tail = path([tuple(q) for q in self.tail_curve],
                         np.interp(np.linspace(0, 1, len(self.tail_curve)), np.linspace(0, 1, len(self.tail_r)) if len(self.tail_r) != 5 else [0, .15, .75, .92, 1],
                                   self.tail_r)) if self.has_tail else sphere(J["tail1"] + (0, 0, .03), .01)
        extra = []
        tuft = self.tail
        if self.cuff_locks:
            rng = np.random.default_rng(11)
            axis = J["hand_L"] - J["foreArm_L"]
            extra.append(both(self.cuff(rng, J["hand_L"] - axis * .13, axis, .036 * w, 11, .052, .0165)))
            extra.append(both(self.cuff(rng, J["foot_L"] + (0, .018, 0), (0, -1, 0), .034 * a, 11, .040, .0165)))
        elbow = J["foreArm_L"]
        r = .031 * e
        extra.append(both(union(sphere(elbow, .2 * r)) if self.coat_sleeves else union(lock(elbow + (0, 0, -.2 * r), elbow + (.4 * r, -.3 * r, -r - .034), .017 * e),
                                lock(elbow + (.006, -.014, -.2 * r), elbow + (.5 * r, -r - .012, -r - .026), .014 * e))))
        if self.has_tail and self.tail_end_tuft:
            tip = self.rig.tail_end
            back = (tip - self.tail_curve[-4]) / np.linalg.norm(tip - self.tail_curve[-4])
            side = np.cross(back, (1.0, 0, 0))
            tuft = union(*[lock(self.tail_curve[-4], tip + back * l + V(1, 0, 0) * x + side * y, .020 * self.rig.head)
                                 for l, x, y in [(.05, 0, 0), (.030, .026, .006), (.030, -.026, .006), (.028, 0, .026), (.03, .004, -.022)]])
            extra.append(tuft)
        self.whole_tail = union(self.tail, tuft)
        extra += self.body_tufts()
        self.fur_body = smooth(.018, self.torso, self.arm_L, self.arm_R, self.leg_L, self.leg_R, self.tail, *extra)

    def cuff(self, rng, center, axis, radius, count, length, width):
        """A soft ring of locks around a limb, where fur meets skin."""
        axis = V(*axis) / np.linalg.norm(axis)
        side = np.cross(axis, (0, 0, 1.0))
        side /= np.linalg.norm(side)
        up = np.cross(side, axis)
        out = []
        for i in range(count):
            a = 2 * np.pi * (i + .25 * rng.random()) / count
            r = np.cos(a) * side + np.sin(a) * up
            base = center + r * radius * .72 - axis * length * .55
            tip = center + r * radius * 1.08 + axis * length * (.46 + .22 * rng.random())
            out.append(lock(base, tip, width, r * .006))
        return smooth(.006, *out)

    chest_tufts = True

    def body_tufts(self):
        if not self.chest_tufts:
            return []
        T = self.rig.trunk
        front = .098 * max(self.chest[2], self.belly[2])
        return [union(*[lock(T((x, .66, .05)), T((x * 1.7, y, front)), .021, (0, 0, .012))
                        for x, y in [(-.028, .615), (.028, .612), (0, .592)]])]

    # --- head -------------------------------------------------------------------------------------

    def hair_rings(self):
        """Rows of locks from the crown down: tilt from the top in degrees, count, length, width."""
        return [(4, 1, .080, .034), (24, 7, .080, .033), (44, 11, .070, .031), (64, 14, .058, .029), (84, 16, .046, .027),
                (104, 16, .042, .025), (124, 14, .040, .024), (142, 10, .036, .023)]

    def hair_sweep(self, d, tilt):
        """The direction in which a lock at direction d bends."""
        return V(.25 * d[0], .75 - .9 * (tilt > 90), -.55 + .5 * max(d[2], 0))

    def hair_free(self, d):
        """Where no hair grows: the face and the ears."""
        return (d[2] > .30 and d[1] < .60) or (abs(d[0]) > .72 and -.55 < d[1] < .25 and abs(d[2]) < .42)

    def hair(self):
        out, rng = [], self.rng
        for ring_no, (tilt, count, length, width) in enumerate(self.hair_rings()):
            for i in range(count):
                az = 2 * np.pi * (i + .5 * (ring_no % 2) + .3 * (rng.random() - .5)) / count
                th = np.radians(tilt + 6 * (rng.random() - .5))
                d = V(np.sin(th) * np.sin(az), np.cos(th), np.sin(th) * np.cos(az))
                if self.hair_free(d):
                    continue
                surf = SKULL + d * V(*self.skull)
                along = self.hair_sweep(d, tilt)
                if self.hair_lift < .75:
                    along = along - d * (along @ d)        # combed hair lies on the head
                    along /= max(np.linalg.norm(along), .2)
                sweep = d * self.hair_lift + along * .75
                sweep /= np.linalg.norm(sweep)
                tip = surf + sweep * length * self.hair_length * (.85 + .4 * rng.random()) * (1 + .55 * max(d[2], 0))
                out.append(lock(surf - d * .028, tip, width, d * .012))
        return out + self.extra_locks()

    def extra_locks(self):
        """The forelock and the cheeks."""
        return [lock((.0, 1.085, .110), (.050, 1.155, .172), .032, (-.012, .02, .012)),
                lock((-.030, 1.090, .100), (.010, 1.180, .135), .030, (-.014, .012, .01)),
                lock((.034, 1.080, .100), (.088, 1.125, .150), .026, (0, .014, .01)),
                *self.cheek_locks()]

    def cheek_locks(self, out=0.0, drop=0.0, width=.024):
        return [both(lock((.140, y, .035), (.196 + out - i * .012, y - .034 - drop + i * .006, .052 - i * .018), width, (.008, .004, .004)))
                for i, y in enumerate((.905, .875, .845))]

    def skull_shape(self):
        return smooth(.05, ellipsoid(SKULL, self.skull), both(ellipsoid((.085, .875, .015), self.jowl)))

    def face_zone_shape(self):
        """The part of the head that is bare skin."""
        x, y, _ = self.eye
        return union(both(ellipsoid((x - .004, y + .007, .16), (.080, .082, .12))), ellipsoid((0, .885, .16), (.118, .085, .13)))

    def muzzle_shape(self):
        k, o = V(*self.muzzle), V(*self.muzzle_at)
        c = V(0, .878, .108) + o
        return smooth(.035, ellipsoid(c, V(.104, .062, .082) * k), ellipsoid(c + V(0, -.033, -.008) * k, V(.066, .040, .066) * k))

    def nose_shape(self):
        """(added to the face, cut out of it)"""
        return ellipsoid((0, .921, .172), (.030, .017, .024)), both(ellipsoid((.012, .915, .192), (.0055, .004, .010)))

    def brow_ridge(self):
        x, y, _ = self.eye
        return both(ellipsoid((x - .004, y + .055 + self.brow_y, .128), (.058, .018, .030), rot(z=-6)))

    def face_details(self, face):
        return face

    def mouth_height(self, x):
        return self.mouth_y + self.mouth_curve * x * x

    def mouth_slit(self, p):
        y = p[:, 1] - self.mouth_height(p[:, 0])
        half = .0030 * smoothstep(self.mouth_w, self.mouth_w * .80, np.abs(p[:, 0])) + .0002
        d = np.maximum(np.maximum(np.abs(y) - half, np.abs(p[:, 0]) - self.mouth_w), self.mouth_z - p[:, 2])
        return d * .8

    def build_head(self):
        E, R = V(*self.eye), self.eye_r
        skull = self.skull_shape()
        zone = self.face_zone_shape()
        self.zone = zone
        muzzle = self.muzzle_shape()
        nose, nostrils = self.nose_shape()
        sockets = both(sphere(E, R + .002))
        solid = smooth(.022, intersect(inflate(skull, .010), zone), muzzle, self.brow_ridge())
        face = self.face_details(smooth(.010, solid, nose))
        face = cut(cut(face, sockets, nostrils, k=.006), self.mouth_slit, k=.005)
        self.face = self.at_head(face)
        hair = self.hair()
        self.fur_head = self.at_head(cut(smooth(.012, skull, *([union(*hair)] if hair else [])), inflate(zone, -.012), k=.010))
        self.ear = self.at_head(self.ear_shape())
        self.lid_up, self.lid_low = self.head_mesh(self.lid(1)), self.head_mesh(self.lid(-1))
        self.brow = self.at_head(placed(self.brow_shape(), (0, 0, 0), (0, self.eye[1] - JAIME["eye_L"][1] + self.brow_y, 0)))
        r = V(*self.muzzle)
        m = V(0, self.mouth_y - .858, 0) + V(0, 0, self.muzzle_at[2])
        depth = V(1, 1, r[2])
        self.mouth_in = self.at_head(intersect(ellipsoid(V(0, .872, .098) + m, V(.080 * self.mouth_w / .078, .046, .070) * depth), inflate(muzzle, -.007)))
        wide = .056 * self.mouth_w / .078
        self.teeth = self.at_head(rounded(.0025, inflate(muzzle, -.0040), lambda p: -.0125 - muzzle(p), lambda p: np.abs(p[:, 1] - self.mouth_y - .011) - .0165,
                                          lambda p: np.abs(p[:, 0]) - wide, lambda p: self.mouth_z - p[:, 2]))
        self.tongue = self.at_head(ellipsoid(V(0, .846, .115) + m + (0, 0, .03 * (r[2] - 1)), (.034 * self.mouth_w / .078, .010, .044)))

    def ear_shape(self):
        r = rot(*self.ear_turn)
        k = V(*self.ear_scale)
        c = V(*self.ear_at()) + V(.041, .010, .006) * (k[0], 1, 1)
        outer = ellipsoid(c, V(.066, .083, .024) * k, r)
        bowl = ellipsoid(c + V(.006, 0, .026), V(.048, .064, .026) * k, r)
        ridge = ellipsoid(c + V(-.006 * k[0], -.005, .006), V(.020, .040, .016) * k, r)
        return smooth(.008, cut(outer, bowl, k=.012), ridge)

    def lid(self, s, around=44, up=9):
        """Half a shell around the eye, open downwards (s = 1) or upwards, with a rolled edge. Exact geometry, in head space."""
        E, R = V(*self.eye), self.eye_r
        outer, inner = R * (1.10 if s > 0 else 1.065), R * 1.024
        mid, half = (outer + inner) / 2, (outer - inner) / 2
        rings = []
        for a in np.linspace(np.pi / 2 - .001, 0, up):                       # from the pole down to the edge
            rings.append((outer * np.cos(a), outer * np.sin(a)))
        for a in np.linspace(0, np.pi, 6)[1:-1]:                             # the edge: a half circle, slightly swollen
            rings.append((mid + half * np.cos(a), -half * 1.5 * np.sin(a)))
        for a in np.linspace(0, .5, 3):
            rings.append((inner * np.cos(a), inner * np.sin(a)))
        ph = np.linspace(0, 2 * np.pi, around, endpoint=False)
        grid = np.array([np.stack([r * np.sin(ph), np.full(around, h * s), r * np.cos(ph)], 1) for r, h in rings]) + E
        v, t, n = grid_mesh(grid, wrap_v=True)
        k = around * 2
        if ((v[:k] - E) * n[:k]).sum() < 0:
            t, n = t[:, [0, 2, 1]], -n
        return v, t, n

    def brow_shape(self):
        w = self.brow_width
        return union(*[lock((.034 + i * .020, 1.036 + .008 * np.sin(i * .9), .158 - i * .010),
                            (.060 + i * .022, 1.046 + .008 * np.sin(i * .9 + .6), .164 - i * .016), .0125 * w, (0, .004, .002)) for i in range(4)])

    # --- hands and feet, in Jaime's space around the wrist and the ankle ------------------------------

    def build_hands(self):
        J = JAIME
        d = J["fingers1_L"] - J["hand_L"]
        d = d / np.linalg.norm(d)
        # a wrist that runs up into the sleeve of fur
        palm = smooth(.014, ellipsoid(J["hand_L"] + d * .036, (.030, .044, .036), rot(z=42)),
                      cone(J["hand_L"] - d * .040, J["hand_L"] + d * .02, .023, .026))
        fingers = []
        for z, l, r in [(-.028, .92, .0140), (.002, 1.05, .0150), (.031, .96, .0140)]:
            a = J["fingers1_L"] + (0, 0, z * .85) - d * .012
            b = J["fingers2_L"] + (0, 0, z)
            fingers.append(path([tuple(a), tuple(b), tuple(b + d * .036 * l + V(-.006, -.004, 0))], [r, r * .95, r * .86]))
        thumb = path([(.375, .356, .018), J["thumb1_L"], J["thumb2_L"], (.402, .299, .068)], [.018, .0165, .0150, .0125])
        self._palm, self._fingers, self._thumb = self.at_hand(palm), self.at_hand(union(*fingers)), self.at_hand(thumb)
        self.hand = self.at_hand(smooth(.009, palm, thumb, union(*fingers)))
        self.hand_dir = d
        foot = smooth(.022, cone(J["foot_L"] + (0, .030, 0), (.089, .040, .010), .027, .030),
                      ellipsoid((.089, .024, -.020), (.029, .026, .034)), ellipsoid((.094, .024, .058), (.041, .023, .052)))
        toes = union(*[cone((.062 + i * .021, .020, .088 - .004 * abs(i - 1)), (.060 + i * .0235, .0165, .122 - .007 * max(i - 1, 0)), .0165, .0140)
                       for i in range(1, 4)])
        big_toe = cone((.062, .020, .058), (.036, .0175, .092), .0180, .0155)
        self.feet = self.at_foot(cut(smooth(.009, foot, toes, big_toe), below(.001)))

    # --- clothes ----------------------------------------------------------------------------------

    def band(self, field, gap, thick, low, high, r=.0045):
        """A piece of cloth at distance gap around a shape, between two heights, with rounded hems."""
        return rounded(min(r, thick), lambda p: np.abs(field(p) - gap) - thick, lambda p: low - p[:, 1], lambda p: p[:, 1] - high)

    def sleeve(self, length):
        """Cuts a garment off across the arms, at a distance from the shoulder joint."""
        a = self.J["upperArm_L"]
        d = (self.J["foreArm_L"] - a) / np.linalg.norm(self.J["foreArm_L"] - a)
        return lambda p: np.minimum((np.stack([np.abs(p[:, 0]), p[:, 1], p[:, 2]], 1) - a) @ d - length, np.abs(p[:, 0]) - a[0] * .95)

    def shorts(self, low=.262, waist=.470, flare=.010):
        T = lambda y: self.rig.trunk((0, y, 0))[1]
        J = self.J
        # heights below the hips follow the legs
        y0 = J["shin_L"][1] + (low - .232) * self.rig.leg
        y1 = T(waist)
        leg_mid = J["thigh_L"][1]

        def f(p):
            open_ = smoothstep(leg_mid, y0 + .01, p[:, 1])
            folds = .0016 * np.sin(p[:, 1] * 210 + 5 * np.sin(p[:, 0] * 40)) * open_
            d = self.hips_shape(p) - .013 - flare * open_ + folds
            return np.maximum(np.maximum(d, p[:, 1] - y1), y0 - p[:, 1])
        body = cut(f, inflate(self.hips_shape, .004), k=.004)
        hem = both(rounded(.0045, lambda p: np.abs(self.leg_L(p) - .0135 - flare * .8) - .0045, lambda p: np.abs(p[:, 1] - y0 - .006) - .011))
        shape = union(body, hem)
        if self.has_tail:
            shape = cut(shape, sphere(self.J["tail1"] + (0, 0, -.003), self.tail_r[0] * 1.05))
        self.covered.append((lambda p: np.maximum(np.maximum(self.hips_shape(p) - .012, p[:, 1] - y1), y0 - p[:, 1]), y1 - .022, y0 + .036))
        return shape

    def belt(self, y=.468, half=.014, gap=.0155):
        c = self.rig.trunk((0, y, 0))[1]
        return rounded(.004, lambda p: np.abs(self.torso(p) - gap) - .0050, lambda p: np.abs(p[:, 1] - c + .010 * p[:, 2] / .08) - half)

    def front(self, y, gap=0.0):
        """The point on the front of the body at a height of Jaime's trunk."""
        q = self.rig.trunk((0, y, 0))
        z = np.linspace(.4, 0, 400)
        d = self.torso(np.stack([np.zeros(400), np.full(400, q[1]), z], 1)) - gap
        return V(0, q[1], z[np.argmax(d < 0)])

    def scarf(self, big=.064, small=.024):
        T = self.rig.trunk
        k = self.neck_r
        ring_ = smooth(.012, torus(T((0, .716, -.004)), big * k, small, (1.05, .92, 1.0)),
                       torus(T((0, .738, -.002)), (big - .009) * k, small - .004, (1.05, .85, 1.0)))
        folds = lambda p: ring_(p) + .0022 * np.sin(np.arctan2(p[:, 0], p[:, 2]) * 11 + p[:, 1] * 130)
        knot = ellipsoid(T((0, .705, 0)) + (0, 0, -.09 * k), (.026, .022, .020))
        return union(folds, knot)

    def scarf_tail(self, wide=(.016, .038)):
        """The loose end of the scarf, as a clean strip of cloth."""
        J = self.J
        c = spline([J["scarf1_L"] + (-.022, .010, .012), J["scarf1_L"], J["scarf2_L"], J["scarf3_L"], self.rig.scarf_end], 6)
        u = np.linspace(0, 1, len(c))
        return ribbon(c, V(0, .35, -1), wide[0] + (wide[1] - wide[0]) * u, .0045, 12,
                      lambda a, x: .0055 * np.sin(x * 3.6 + a * 5) * min(1, a * 3))

    def dress(self):
        """Fills self.clothes. self.covered lists fields of body that clothes hide, with the heights between which it is removed."""
        self.covered = []
        self.clothes = [
            Part("Shorts", "Cloth", self.shorts(), self.body_weights, self.flat(self.cloth_color), .0035, 5000),
            Part("Belt", "Leather", self.belt(), self.body_weights, self.flat(self.belt_color), .0030, 1200),
            Part("Buckle", "Metal", self.buckle(), self.on("hips"), self.flat(self.metal_color), .0022, 500),
            Part("Scarf", "Cloth", self.scarf(), self.on("chest"), self.flat(self.accent_color), .0035, 2400),
            Part("ScarfTail", "Cloth", self.scarf_tail(), self.scarf_weights, self.flat(self.accent_color), pair=True)]
        self.covering = [self.clothes[0].shape, self.clothes[1].shape, self.clothes[3].shape]

    def buckle(self):
        c = self.front(.467, .018)
        return cut(ellipsoid(c, (.028, .023, .010)), ellipsoid(c + (0, 0, .010), (.017, .013, .012)))

    # --- weights ----------------------------------------------------------------------------------

    def body_weights(self, p):
        rig, J = self.rig, self.J
        d = np.stack([evaluate(g, p) for g in (self.torso, self.arm_L, self.arm_R, self.leg_L, self.leg_R, self.whole_tail)], 1)
        inner = J["upperArm_L"][0] * .64
        d[:, 1] += .03 * (p[:, 0] < inner)
        d[:, 2] += .03 * (p[:, 0] > -inner)
        if not self.has_tail:
            d[:, 5] = 9
        g = np.exp(-(d - d.min(1, keepdims=True)) / .010)
        g /= g.sum(1, keepdims=True)
        w = g[:, [0]] * rig.chain(p, ["hips", "spine", "chest", "neck", "head"], J["head"] + (0, .34, 0), .035 * min(1, rig.torso))
        for i, s, m in ((1, "L", 1), (2, "R", -1)):
            end = (J["hand_L"] + self.hand_dir * .09) * (m, 1, 1)
            w += g[:, [i]] * rig.chain(p, [b + "_" + s for b in ("shoulder", "upperArm", "foreArm", "hand")], end)
        for i, s, m in ((3, "L", 1), (4, "R", -1)):
            w += g[:, [i]] * rig.chain(p, [b + "_" + s for b in ("thigh", "shin", "foot")], (J["foot_L"] - (0, .068, 0)) * (m, 1, 1))
        return w + g[:, [5]] * self.tail_weights(p)

    def tail_weights(self, p):
        """By nearest point on the curve, since the tail curls back over itself."""
        u = self.along_tail(p) * 7
        w = np.zeros((len(p), len(NAMES)))
        for k in range(7):
            w[:, INDEX["tail%d" % (k + 1)]] = np.clip(1 - np.abs(u - k - .5), 0, 1)
        w[:, INDEX["hips"]] = np.clip(.5 - u, 0, 1)
        w[:, INDEX["tail7"]] = np.where(u > 6.5, 1, w[:, INDEX["tail7"]])
        return w

    def along_tail(self, p):
        """0 at the root of the tail, 1 at its tip."""
        seg = self.rig.tail_points
        a, b = seg[:-1], seg[1:]
        t = np.clip(np.einsum("nij,ij->ni", p[:, None] - a, b - a) / ((b - a) ** 2).sum(1), 0, 1)
        i = np.linalg.norm(p[:, None] - a - t[..., None] * (b - a), axis=2).argmin(1)
        return (i + t[np.arange(len(p)), i]) / 7

    def face_weights(self, p):
        """The jaw takes everything below the mouth line, fading out towards the cheeks."""
        q = self.to_head(p)
        x, y, z = np.abs(q[:, 0]), q[:, 1] - self.mouth_height(q[:, 0]), q[:, 2]
        m = self.mouth_w
        lower = smoothstep(.0010, -.0010, y)
        front = smoothstep(self.mouth_z - .040, self.mouth_z, z) * smoothstep(m * 1.12, m * .90, x)
        behind = smoothstep(.0, .030, -y) * smoothstep(.0, .07, z) * smoothstep(m * 1.67, m * 1.03, x)
        j = np.maximum(lower * front, behind)
        w = np.zeros((len(p), len(NAMES)))
        w[:, INDEX["jaw"]] = j
        w[:, INDEX["head"]] = 1 - j
        return w

    def scarf_weights(self, p):
        J = self.J
        c = self.rig.chain(p, ["scarf1_L", "scarf2_L", "scarf3_L"], self.rig.scarf_end, .02)
        z = J["scarf1_L"][2]
        s = smoothstep(z + .008, z - .020, p[:, 2])[:, None]
        return c * s + rigid(p, "chest") * (1 - s)

    def hand_weights(self, p):
        """Fingers bend together; the thumb has its own two joints."""
        J, k = self.J, self.rig.hand
        w = self.rig.chain(p, ["foreArm_L", "hand_L", "fingers1_L", "fingers2_L"], J["fingers2_L"] + self.hand_dir * .05 * k, .009 * k)
        tip = J["hand_L"] + (V(.402, .299, .068) - JAIME["hand_L"]) * k
        t = self.rig.chain(p, ["hand_L", "thumb1_L", "thumb2_L"], tip, .008 * k)
        b = np.clip(.5 + (np.minimum(self._palm(p), self._fingers(p)) - self._thumb(p)) / (.010 * k), 0, 1)[:, None]
        return w * (1 - b) + t * b

    def foot_weights(self, p):
        J = self.J
        return self.rig.chain(p, ["shin_L", "foot_L", "toes_L"], J["toes_L"] + (0, 0, .068 * self.rig.foot), .016 * self.rig.foot)

    @staticmethod
    def on(bone):
        return lambda p: rigid(p, bone)

    # --- colors -----------------------------------------------------------------------------------

    @staticmethod
    def flat(color):
        return lambda p, n: np.tile(rgb(color), (len(p), 1))

    def paint_body(self, p, n):
        c = np.tile(rgb(self.fur), (len(p), 1))
        if self.fur_belly:
            c = mix(c, rgb(self.fur_belly), self.belly_mask(p, n))
        return c

    def belly_mask(self, p, n):
        """1 on the front of the trunk."""
        near = smoothstep(.030, .010, evaluate(self.torso, p))
        arms = smoothstep(.0, .03, np.minimum(evaluate(self.arm_L, p), evaluate(self.arm_R, p)))
        return near * arms * smoothstep(.15, .65, n[:, 2]) * smoothstep(self.J["head"][1], self.J["neck"][1] - .01, p[:, 1])

    def paint_head(self, p, n):
        return np.tile(rgb(self.fur), (len(p), 1))

    def paint_face(self, p, n):
        """Skin, with warmer cheeks, darker lips and a little blush on the nose."""
        q = self.to_head(p)
        c = np.tile(rgb(self.skin_color), (len(p), 1))
        lips = np.exp(-((q[:, 1] - self.mouth_height(q[:, 0])) / .0075) ** 2) * (q[:, 2] > self.mouth_z - .02) * smoothstep(self.mouth_w * 1.15, self.mouth_w * .85, np.abs(q[:, 0]))
        c = mix(c, c * (.80, .58, .52), lips * .7)
        nose = smoothstep(.012, .0, self.nose_shape()[0](q))
        return mix(c, c * (.93, .74, .68), nose * .6)

    def paint_lid(self, s):
        def paint(p, n):
            q = self.to_head(p)
            edge = smoothstep(.0035, -.0005, (q[:, 1] - self.eye[1]) * s)
            color = rgb(self.lid_color) if s > 0 else mix(rgb(self.lid_color), rgb(self.skin_color), .75)
            return mix(np.tile(color, (len(p), 1)), rgb(self.lid_color) * .28, edge)
        return paint

    # --- fur --------------------------------------------------------------------------------------

    def body_fur(self, p):
        """Full length in the open, short next to skin, none under clothes."""
        bare = np.minimum(evaluate(both(self.hand), p), evaluate(both(self.feet), p))
        l = self.fur_length * (.35 + .65 * smoothstep(.0, .03, bare)) * self.body_fur_scale(p)
        return self.shorten(p, l)

    def body_fur_scale(self, p):
        return 1.0

    def head_fur_scale(self, p):
        return 1.0

    def head_fur(self, p):
        face = evaluate(self.at_head(self.zone), p)
        return self.shorten(p, self.head_fur_length * (.45 + .55 * smoothstep(-.012, .03, face)) * self.head_fur_scale(p))

    def shorten(self, p, l):
        if not self.covering:
            return l
        d = np.min([evaluate(f, p) for f in self.covering], 0)
        return np.minimum(l, np.clip(d - .002, 0, 1) * .8)

    def comb(self, p, w):
        """The direction in which fur lies: along the limbs, down the trunk, away from the face."""
        J = self.J
        d = np.zeros((len(NAMES), 3))
        d[:] = (0, -1, -.15)
        for s, m in (("L", 1), ("R", -1)):
            for a, b in (("shoulder", "upperArm"), ("upperArm", "foreArm"), ("foreArm", "hand"), ("hand", "fingers1"), ("thigh", "shin"), ("shin", "foot")):
                d[INDEX[a + "_" + s]] = J[b + "_" + s] - J[a + "_" + s]
        for i in range(1, 8):
            d[INDEX["tail%d" % i]] = (J["tail%d" % (i + 1)] if i < 7 else self.rig.tail_end) - J["tail%d" % i]
        d /= np.linalg.norm(d, axis=1, keepdims=True)
        out = w @ d
        k = w[:, INDEX["head"]][:, None]
        q = self.to_head(p) - SKULL
        away = q / (np.linalg.norm(q, axis=1, keepdims=True) + 1e-9)
        out = out * (1 - k) + k * (away * .6 + V(0, .25, -.7))
        return out / (np.linalg.norm(out, axis=1, keepdims=True) + 1e-9)

    # --- all together -----------------------------------------------------------------------------

    def parts(self):
        body = self.fur_body
        for field, high, low in self.covered:
            body = cut(body, lambda p, f=field, a=high, b=low: np.maximum(np.maximum(f(p), p[:, 1] - a), b - p[:, 1]))
        hands = self.flat(self.hand_color or self.skin_color)
        return [
            Part("Body", "Fur", body, self.body_weights, self.paint_body, .0045, self.body_triangles, fur=self.body_fur),
            Part("HeadFur", "Fur", self.fur_head, self.on("head"), self.paint_head, .0042, self.head_triangles, fur=self.head_fur),
            Part("Face", "Skin", self.face, self.face_weights, self.paint_face, .0022, self.face_triangles),
            Part("Ear", "Skin", self.ear, self.on("ear_L"), self.paint_ear, .0035, 1200, True),
            Part("Hand", "Skin", self.hand, self.hand_weights, hands, .0028, 2200, True),
            Part("Foot", "Skin", self.feet, self.foot_weights, self.flat(self.foot_color) if self.foot_color else hands, .0032, 1800, True),
            Part("LidUp", "Skin", self.lid_up, self.on("lid_L"), self.paint_lid(1), pair=True, shade=.80),
            Part("LidLow", "Skin", self.lid_low, self.on("lidLow_L"), self.paint_lid(-1), pair=True, shade=.80),
            Part("Brow", "Fur", self.brow, self.on("brow_L"), self.paint_brow, .0025, 700, True, fur=lambda p: np.full(len(p), .007)),
            Part("Mouth", "Mouth", self.mouth_in, self.on("head"), self.flat("#5a1518"), .0035, 600),
            Part("Tongue", "Tongue", self.tongue, self.on("jaw"), self.flat("#c8545a"), .0035, 300),
            Part("Teeth", "Teeth", self.teeth, self.on("head"), self.flat("#f4efe2"), .0022, 700),
            *self.clothes]

    body_triangles, head_triangles, face_triangles = 12000, 9000, 8500

    def paint_ear(self, p, n):
        return self.paint_face(p, n)

    def paint_brow(self, p, n):
        return np.tile(rgb(self.fur) * .82, (len(p), 1))

    def solid(self):
        """Everything that shades its surroundings."""
        return union(self.fur_body, self.fur_head, self.face, both(self.hand), both(self.feet), both(self.ear), *self.covering)

    def eyeball(self, r=24, s=32):
        th, ph = np.meshgrid(np.linspace(0, np.pi, r + 1), np.linspace(0, 2 * np.pi, s + 1), indexing="ij")
        n = np.stack([np.sin(th) * np.cos(ph), np.sin(th) * np.sin(ph), np.cos(th)], -1)
        d = th / np.pi
        uv = np.stack([.5 + d * np.cos(ph), .5 - d * np.sin(ph)], -1).reshape(-1, 2)
        i = np.arange((r + 1) * (s + 1)).reshape(r + 1, s + 1)
        a, b, c, e = i[:-1, :-1].ravel(), i[1:, :-1].ravel(), i[:-1, 1:].ravel(), i[1:, 1:].ravel()
        t = np.concatenate([np.stack([a, b, c], 1)[s:], np.stack([c, b, e], 1)[:-s]])
        n = n.reshape(-1, 3)
        return self.J["eye_L"] + n * self.eye_r * self.rig.head, t, n, uv

    # --- animation --------------------------------------------------------------------------------

    eye_white = (.95, .94, .91)

    def posture(self):
        """Offsets added to every pose of the shared clips."""
        return {}

    def clips(self):
        """Clips of the character's own; they replace the shared ones of the same name."""
        return {}

    def finish(self, name, times, rotations):
        """Last changes to a sampled clip: may turn joints further, and returns joint -> offsets [time, xyz] for joints that come loose."""
        return {}

    def swell(self, name, times):
        """Joint -> size at every time, for joints that grow; the same joints in every clip."""
        return {}

    def own_posture(self):
        """Names of clips to which posture() is not added."""
        return set(self.clips())

    def radius(self):
        """Half the width of the trunk, for a collision capsule."""
        return self.rig.trunk((.12, .6, 0))[0] * max(1, self.arm_r[0]) * self.size
