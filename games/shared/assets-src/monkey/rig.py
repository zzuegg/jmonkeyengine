"""The skeleton shared by all monkeys: joint positions from a few proportions, and the skin weights derived from them.

Space: glTF, in metres. +X is the monkey's left, +Y is up, +Z is forward, origin between the feet.
Every joint has an identity rest rotation, so animation angles are about the model axes, and the
same clip parameters work for every member of the cast. JAIME below is the reference; a Rig moves
its joints apart or together.
"""
import numpy as np

# name -> (parent, position). Only the left side is listed; "_L" joints are mirrored to "_R".
_LEFT = [
    ("root", None, (0, 0, 0)),
    ("hips", "root", (0, .425, -.01)),
    ("spine", "hips", (0, .505, -.012)),
    ("chest", "spine", (0, .595, -.012)),
    ("neck", "chest", (0, .705, -.005)),
    ("head", "neck", (0, .765, .0)),
    ("jaw", "head", (0, .880, .055)),
    ("eye_L", "head", (.066, .965, .118)),
    ("lid_L", "head", (.066, .965, .118)),
    ("lidLow_L", "head", (.066, .965, .118)),
    ("brow_L", "head", (.068, 1.035, .150)),
    ("ear_L", "head", (.165, .945, -.01)),
    ("shoulder_L", "chest", (.035, .680, -.012)),
    ("upperArm_L", "shoulder_L", (.110, .668, -.015)),
    ("foreArm_L", "upperArm_L", (.239, .522, -.022)),
    ("hand_L", "foreArm_L", (.371, .372, -.005)),
    ("fingers1_L", "hand_L", (.417, .318, .002)),
    ("fingers2_L", "fingers1_L", (.443, .286, .006)),
    ("thumb1_L", "hand_L", (.379, .350, .030)),
    ("thumb2_L", "thumb1_L", (.391, .324, .056)),
    ("thigh_L", "hips", (.072, .400, -.008)),
    ("shin_L", "thigh_L", (.084, .232, .006)),
    ("foot_L", "shin_L", (.088, .068, -.014)),
    ("toes_L", "foot_L", (.092, .026, .072)),
    ("scarf1_L", "chest", (.030, .690, -.105)),
    ("scarf2_L", "scarf1_L", (.052, .610, -.150)),
    ("scarf3_L", "scarf2_L", (.066, .530, -.180)),
    ("tail1", "hips", (0, .425, -.085)),
    ("tail2", "tail1", (0, .400, -.175)),
    ("tail3", "tail2", (0, .420, -.270)),
    ("tail4", "tail3", (0, .495, -.335)),
    ("tail5", "tail4", (0, .590, -.345)),
    ("tail6", "tail5", (0, .670, -.300)),
    ("tail7", "tail6", (0, .690, -.225)),
]
TAIL = [(0, .425, -.085), (0, .400, -.175), (0, .420, -.270), (0, .495, -.335), (0, .590, -.345), (0, .670, -.300), (0, .690, -.225),
        (0, .640, -.180)]
SCARF_END = (.074, .455, -.195)

JAIME = {n: np.array(p, float) for n, _, p in _LEFT}
NAMES, PARENT = [], {}
for _n, _p, _ in _LEFT:
    NAMES.append(_n)
    PARENT[_n] = _p
    if _n.endswith("_L"):
        NAMES.append(_n[:-2] + "_R")
        PARENT[_n[:-2] + "_R"] = _p[:-2] + "_R" if _p.endswith("_L") else _p
INDEX = {n: i for i, n in enumerate(NAMES)}


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


class Rig:
    """Joint positions of one character. All arguments are factors on Jaime's proportions, unless noted."""

    def __init__(self, leg=1, torso=1, shoulders=1, hips=1, depth=1, arm=1, fore=1, hand=1, foot=1, head=1, neck=1,
                 head_forward=0.0, eye=(.066, .965, .118), ear=(.165, .945, -.01), brow=(.068, 1.035, .150), jaw=(0, .880, .055),
                 tail=1, tail_curve=None, scarf=1, seat=1, seat_forward=0.0, vine=.17):
        J = JAIME
        self.leg, self.torso, self.arm, self.hand, self.foot, self.head = leg, torso, arm, hand, foot, head
        self.shoulders, self.hips, self.depth, self.scarf = shoulders, hips, depth, scarf
        self.seat = seat                # thickness of the seat of the pants
        self.seat_forward = seat_forward  # short arms sit closer to the wheel, in metres
        self.vine = vine                # how far in front a vine hangs, in metres
        p = {"root": J["root"].copy()}
        ankle = J["foot_L"][1] * foot
        up = lambda n: ankle + (J[n][1] - J["foot_L"][1]) * leg
        for n in ("thigh_L", "shin_L", "foot_L"):
            p[n] = np.array((J[n][0] * hips, up(n), J[n][2]))
        p["toes_L"] = p["foot_L"] + (J["toes_L"] - J["foot_L"]) * foot
        self.hip_y = p["thigh_L"][1] + J["hips"][1] - J["thigh_L"][1]
        for n in ("hips", "spine", "chest", "neck"):
            p[n] = self.trunk(J[n])
        p["head"] = p["neck"] + (J["head"] - J["neck"]) * (1, neck, 1) + (0, 0, head_forward)
        custom = dict(eye_L=eye, lid_L=eye, lidLow_L=eye, ear_L=ear, brow_L=brow, jaw=jaw)
        for n, q in custom.items():
            p[n] = p["head"] + (np.array(q, float) - J["head"]) * head
        p["shoulder_L"] = self.trunk(J["shoulder_L"])
        p["upperArm_L"] = self.trunk(J["upperArm_L"])
        p["foreArm_L"] = p["upperArm_L"] + (J["foreArm_L"] - J["upperArm_L"]) * arm
        p["hand_L"] = p["foreArm_L"] + (J["hand_L"] - J["foreArm_L"]) * arm * fore
        for n in ("fingers1_L", "fingers2_L", "thumb1_L", "thumb2_L"):
            p[n] = p["hand_L"] + (J[n] - J["hand_L"]) * hand
        base = self.trunk(J["scarf1_L"])
        for n in ("scarf1_L", "scarf2_L", "scarf3_L"):
            p[n] = base + (J[n] - J["scarf1_L"]) * scarf
        self.scarf_end = base + (np.array(SCARF_END) - J["scarf1_L"]) * scarf
        curve = np.array(tail_curve if tail_curve is not None else TAIL, float)
        root = self.trunk(J["tail1"])
        curve = root + (curve - curve[0]) * tail
        for i in range(7):
            p["tail%d" % (i + 1)] = curve[i]
        self.tail_end = curve[7]
        self.tail_points = curve
        for n in list(p):
            if n.endswith("_L"):
                p[n[:-2] + "_R"] = p[n] * (-1, 1, 1)
        self.pos = {n: p[n] for n in NAMES}

    def trunk(self, q):
        """Moves a point of Jaime's trunk to this character's."""
        q = np.asarray(q, float)
        k = smoothstep(.45, .62, q[1])
        wide = self.hips * (1 - k) + self.shoulders * k
        return np.array((q[0] * wide, self.hip_y + (q[1] - JAIME["hips"][1]) * self.torso, q[2] * self.depth))

    # --- skin weights -----------------------------------------------------------------------------

    def chain(self, p, bones, end, width=.03):
        """Weights along a chain of joints: each joint blends over `width` around its own plane."""
        w = np.zeros((len(p), len(NAMES)))
        pts = [self.pos[b] for b in bones] + [np.asarray(end, float)]
        carry = np.ones(len(p))
        for i, b in enumerate(bones):
            if i + 1 < len(bones):
                a = pts[i + 1] - pts[i]
                c = pts[i + 2] - pts[i + 1]
                n = a / np.linalg.norm(a) + c / np.linalg.norm(c)
                n /= np.linalg.norm(n)
                s = smoothstep(-width, width, (p - pts[i + 1]) @ n)
            else:
                s = 0
            w[:, INDEX[b]] += carry * (1 - s)
            carry = carry * s
        return w


def rigid(p, bone):
    w = np.zeros((len(p), len(NAMES)))
    w[:, INDEX[bone]] = 1
    return w


def flipped(w):
    """The same weights for the mirror image."""
    swap = {"_L": "_R", "_R": "_L"}
    return w[:, [INDEX[n[:-2] + swap[n[-2:]]] if n[-2:] in swap else INDEX[n] for n in NAMES]]
