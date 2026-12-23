"""The skeleton of the monkey: joint positions and the skin weights derived from them.

Space: glTF, in metres. +X is the monkey's left, +Y is up, +Z is forward, origin between the feet.
Every joint has an identity rest rotation, so animation angles are about the model axes.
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
TAIL_END = np.array((0, .640, -.180))


def _build():
    joints = []
    for name, parent, pos in _LEFT:
        joints.append((name, parent, np.array(pos, float)))
        if name.endswith("_L"):
            p = parent[:-2] + "_R" if parent.endswith("_L") else parent
            joints.append((name[:-2] + "_R", p, np.array(pos, float) * (-1, 1, 1)))
    return joints


JOINTS = _build()
NAMES = [j[0] for j in JOINTS]
INDEX = {n: i for i, n in enumerate(NAMES)}
PARENT = {j[0]: j[1] for j in JOINTS}
POS = {j[0]: j[2] for j in JOINTS}


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def chain_weights(p, bones, end, width=.03):
    """Weights along a chain of joints: each joint blends over `width` around its own plane."""
    w = np.zeros((len(p), len(NAMES)))
    pts = [POS[b] for b in bones] + [np.asarray(end, float)]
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
