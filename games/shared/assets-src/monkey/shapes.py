"""The monkey's body parts as distance fields, with a material and skin weights for each."""
import numpy as np
from sdf import *
from rig import POS, INDEX, NAMES, TAIL_END, chain_weights, rigid, smoothstep

J = {k: tuple(v) for k, v in POS.items()}
rng = np.random.default_rng(7)

EYE_C, EYE_R = V(.066, .965, .118), .050

# --- body -----------------------------------------------------------------------------------------
torso = smooth(.05,
               ellipsoid((0, .635, -.008), (.098, .090, .074)),
               ellipsoid((0, .530, .008), (.092, .105, .080)),
               ellipsoid((0, .430, -.005), (.100, .068, .080)),
               cone((0, .69, -.005), (0, .80, .0), .050, .050))


def arm(s=1):
    f = smooth(.02,
               cone((.060, .672, -.013), J["upperArm_L"], .040, .044),
               cone(J["upperArm_L"], J["foreArm_L"], .043, .031),
               cone(J["foreArm_L"], (.287, .468, -.017), .031, .037),
               cone((.287, .468, -.017), J["hand_L"], .037, .032))
    return f if s > 0 else mirror(f)


def leg(s=1):
    f = smooth(.025,
               cone(J["thigh_L"], (.079, .30, .002), .064, .052),
               cone((.079, .30, .002), J["shin_L"], .052, .038),
               cone(J["shin_L"], (.086, .165, -.012), .038, .041),
               cone((.086, .165, -.012), J["foot_L"], .041, .031))
    return f if s > 0 else mirror(f)


tail_pts = [J["tail%d" % i] for i in range(1, 8)] + [tuple(TAIL_END)]


def spline(pts, n=5):
    """Catmull-Rom points through pts."""
    p = np.array([2 * V(*pts[0]) - V(*pts[1])] + [V(*q) for q in pts] + [2 * V(*pts[-1]) - V(*pts[-2])])
    out = []
    for i in range(1, len(p) - 2):
        for t in np.linspace(0, 1, n, endpoint=False):
            a, b, c, d = p[i - 1:i + 3]
            out.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    return np.array(out + [p[-2]])


tail_curve = spline(tail_pts)
tail = path([tuple(q) for q in tail_curve],
            np.interp(np.linspace(0, 1, len(tail_curve)), [0, .15, .75, .92, 1], [.034, .025, .021, .030, .012]))


def lock(base, tip, width, bend=(0, 0, 0)):
    """A tapered, curved lock of hair."""
    a, b = V(*base), V(*tip)
    m = (a + b) / 2 + V(*bend)
    return path([tuple(a), tuple(m), tuple(b)], [width, width * .72, width * .08])


def cuff(center, axis, radius, count, length, width):
    """A ring of locks around a limb, where fur meets skin."""
    axis = V(*axis) / np.linalg.norm(axis)
    side = np.cross(axis, (0, 0, 1.0))
    side /= np.linalg.norm(side)
    up = np.cross(side, axis)
    out = []
    for i in range(count):
        a = 2 * np.pi * (i + .25 * rng.random()) / count
        r = np.cos(a) * side + np.sin(a) * up
        base = V(*center) + r * radius * .72 - axis * length * .55
        tip = V(*center) + r * radius * 1.22 + axis * length * (.5 + .3 * rng.random())
        out.append(lock(base, tip, width, r * .006))
    return union(*out)


arm_axis = V(*J["hand_L"]) - V(*J["foreArm_L"])
arm_cuff = cuff(V(*J["hand_L"]) - arm_axis * .10, arm_axis, .035, 9, .055, .015)
leg_cuff = cuff((.088, .082, -.014), (0, -1, 0), .033, 9, .045, .015)
elbow_tuft = union(lock((.234, .529, -.037), (.281, .499, -.090), .017), lock((.241, .514, -.037), (.281, .469, -.082), .014))
tail_tuft = union(*[lock(tail_curve[-4] + 0, TAIL_END + V(*d), .020, V(*d) * .3)
                    for d in [(.0, -.035, .055), (.030, -.030, .030), (-.030, -.030, .030), (.0, -.055, .010), (.012, -.01, .060)]])
chest_tuft = union(*[lock((x, .66, .05), (x * 1.7, y, .098), .021, (0, 0, .012))
                     for x, y in [(-.028, .615), (.028, .612), (0, .592)]])

# --- head -----------------------------------------------------------------------------------------
skull = smooth(.05,
               ellipsoid((0, .965, -.012), (.172, .165, .158)),
               both(ellipsoid((.085, .875, .015), (.075, .062, .085))))


def hair():
    """Swept-up locks over the crown, longer at the front, like Jaime's."""
    out = []
    for ring, (tilt, count, length, width) in enumerate([(4, 1, .080, .034), (24, 7, .080, .033), (44, 11, .070, .031),
                                                         (64, 14, .058, .029), (84, 16, .046, .027), (104, 16, .042, .025),
                                                         (124, 14, .040, .024), (142, 10, .036, .023)]):
        for i in range(count):
            az = 2 * np.pi * (i + .5 * (ring % 2) + .3 * (rng.random() - .5)) / count
            th = np.radians(tilt + 6 * (rng.random() - .5))
            d = V(np.sin(th) * np.sin(az), np.cos(th), np.sin(th) * np.cos(az))
            front = max(d[2], 0)
            if d[2] > .30 and d[1] < .60:
                continue                                    # keep the face free
            if abs(d[0]) > .72 and -.55 < d[1] < .25 and abs(d[2]) < .42:
                continue                                    # and the ears
            surf = V(0, .965, -.012) + d * V(.172, .165, .158)
            sweep = V(.25 * d[0], .75 - .9 * (tilt > 90), -.55 + .5 * front)
            sweep = d * .75 + sweep * .75
            sweep /= np.linalg.norm(sweep)
            L = length * (.85 + .4 * rng.random()) * (1 + .55 * front)
            out.append(lock(surf - d * .028, surf + sweep * L, width, d * .012))
    return union(*out)


hair_f = hair()
forelock = union(lock((.0, 1.085, .110), (.050, 1.155, .172), .032, (-.012, .02, .012)),
                 lock((-.030, 1.090, .100), (.010, 1.180, .135), .030, (-.014, .012, .01)),
                 lock((.034, 1.080, .100), (.088, 1.125, .150), .026, (0, .014, .01)))
cheek_tufts = both(union(*[lock((.140, y, .035), (.196, y - .034, .052 - i * .018), .024, (.008, .004, .004))
                           for i, y in enumerate((.905, .875, .845))]))

face_zone = union(both(ellipsoid((.062, .972, .16), (.080, .082, .12))),
                  ellipsoid((0, .885, .16), (.118, .085, .13)))
muzzle = smooth(.035, ellipsoid((0, .878, .108), (.104, .062, .082)),
                ellipsoid((0, .845, .100), (.066, .040, .066)))
nose = ellipsoid((0, .921, .172), (.030, .017, .024))
nostrils = both(ellipsoid((.012, .915, .192), (.0055, .004, .010)))
brow_ridge = both(ellipsoid((.062, 1.020, .128), (.058, .018, .030), rot(z=-6)))


def mouth_height(x):
    return .858 + 3.4 * x * x


def mouth_slit(p):
    y = p[:, 1] - mouth_height(p[:, 0])
    d = np.abs(y) - .0026
    return np.maximum(np.maximum(d, np.abs(p[:, 0]) - .078), .095 - p[:, 2]) * .8


sockets = both(sphere(EYE_C, EYE_R + .002))
face_solid = smooth(.022, intersect(inflate(skull, .010), inflate(face_zone, .0)), muzzle, brow_ridge)
face = cut(smooth(.010, face_solid, nose), sockets, nostrils, k=.004)
face = cut(face, mouth_slit)

fur_head = cut(smooth(.012, skull, hair_f, forelock, cheek_tufts), inflate(face_zone, -.012), k=.01)


def ear_f():
    r = rot(y=-28, z=-10)
    outer = ellipsoid((.206, .955, -.004), (.066, .083, .024), r)
    bowl = ellipsoid((.212, .955, .022), (.048, .064, .026), r)
    ridge = ellipsoid((.200, .950, .002), (.020, .040, .016), r)
    return smooth(.008, cut(outer, bowl, k=.012), ridge)


ear = ear_f()
lid_shell = cut(sphere(EYE_C, EYE_R + .0050), sphere(EYE_C, EYE_R + .0012))
lid_up = intersect(lid_shell, below(0, (0, -1, .0), EYE_C))
lid_low = intersect(lid_shell, below(0, (0, 1, .0), EYE_C))
brow = union(*[lock((.034 + i * .020, 1.036 + .008 * np.sin(i * .9), .158 - i * .010),
                    (.060 + i * .022, 1.046 + .008 * np.sin(i * .9 + .6), .164 - i * .016), .0125, (0, .004, .002))
               for i in range(4)])

# --- hands and feet -------------------------------------------------------------------------------
hand_dir = (V(*J["fingers1_L"]) - V(*J["hand_L"]))
hand_dir /= np.linalg.norm(hand_dir)
palm = smooth(.012, ellipsoid(V(*J["hand_L"]) + hand_dir * .036, (.030, .044, .036), rot(z=42)),
              cone(V(*J["hand_L"]) - hand_dir * .02, V(*J["hand_L"]) + hand_dir * .02, .024, .027))
fingers = []
for z, l, r in [(-.028, .92, .0140), (.002, 1.05, .0150), (.031, .96, .0140)]:
    a = V(*J["fingers1_L"]) + (0, 0, z * .85) - hand_dir * .012
    b = V(*J["fingers2_L"]) + (0, 0, z)
    c = b + hand_dir * .036 * l + V(-.006, -.004, 0)
    fingers.append(path([tuple(a), tuple(b), tuple(c)], [r, r * .95, r * .86]))
thumb = path([(.375, .356, .018), J["thumb1_L"], J["thumb2_L"], (.402, .299, .068)], [.018, .0165, .0150, .0125])
hand = smooth(.009, palm, thumb, union(*fingers))

foot = smooth(.022, cone(J["foot_L"], (.089, .040, .010), .029, .030),
              ellipsoid((.089, .024, -.020), (.029, .026, .034)),
              ellipsoid((.094, .024, .058), (.041, .023, .052)))
toes = union(*[cone((.062 + i * .021, .020, .088 - .004 * abs(i - 1)), (.060 + i * .0235, .0165, .122 - .007 * max(i - 1, 0)), .0165, .0140)
               for i in range(1, 4)])
big_toe = cone((.062, .020, .058), (.036, .0175, .092), .0180, .0155)
feet = smooth(.009, foot, toes, big_toe)
feet = cut(feet, below(.001))

# --- clothes --------------------------------------------------------------------------------------
hip_cut = smooth(.03, torso, leg(1), leg(-1))


def shorts_f(p):
    folds = .0016 * np.sin(p[:, 1] * 210 + 5 * np.sin(p[:, 0] * 40)) * smoothstep(.40, .28, p[:, 1])
    d = np.maximum(hip_cut(p) - .013 - .010 * smoothstep(.40, .27, p[:, 1]) + folds, p[:, 1] - .470)
    return np.maximum(d, .262 - p[:, 1])


shorts = cut(shorts_f, inflate(hip_cut, .004), k=.004)
hem = both(lambda p: np.maximum(np.abs(leg(1)(p) - .0215) - .0045, np.abs(p[:, 1] - .268) - .011))
tail_hole = sphere((0, .425, -.088), .034)
shorts = cut(union(shorts, hem), tail_hole)
belt = lambda p: np.maximum(np.abs(torso(p) - .0155) - .0050, np.abs(p[:, 1] - .468 + .010 * p[:, 2] / .08) - .014)
buckle = cut(ellipsoid((0, .467, .102), (.028, .023, .010)), ellipsoid((0, .467, .112), (.017, .013, .012)))

scarf_ring = smooth(.012,
                    torus((0, .716, -.004), .064, .024, (1.05, .92, 1.0)),
                    torus((0, .738, -.002), .055, .020, (1.05, .85, 1.0)))
scarf_ring = lambda p, f=scarf_ring: f(p) + .0022 * np.sin(np.arctan2(p[:, 0], p[:, 2]) * 11 + p[:, 1] * 130)
knot = ellipsoid((0, .705, -.094), (.026, .022, .020))
_sp = spline([J["scarf1_L"], J["scarf2_L"], J["scarf3_L"], (.074, .455, -.195)], 6)


def scarf_tail(p):
    best = np.full(len(p), 9.)
    for i in range(len(_sp) - 1):
        a, b = _sp[i], _sp[i + 1]
        t = np.clip((p - a) @ (b - a) / ((b - a) @ (b - a)), 0, 1)
        q = p - a - t[:, None] * (b - a)
        u = (i + t) / (len(_sp) - 1)
        w = .016 + .022 * u
        q[:, 2] += .006 * np.sin(q[:, 0] * 130 + u * 5)
        best = np.minimum(best, np.hypot(np.maximum(np.abs(q[:, 0]) - w, 0), np.hypot(q[:, 1], q[:, 2])) - .0052)
    return best * .8


mouth_in = intersect(ellipsoid((0, .872, .098), (.080, .046, .070)), inflate(muzzle, -.007))
teeth = intersect(inflate(muzzle, -.0045), cut(ellipsoid((0, .879, .09), (.052, .0155, .088)), inflate(muzzle, -.013)))
tongue = ellipsoid((0, .846, .115), (.034, .010, .044))

# --- weights --------------------------------------------------------------------------------------
_groups = [torso, arm(1), arm(-1), leg(1), leg(-1), tail]


def _limb(p, side, bones, end):
    end = V(*end) * (1 if side == "L" else -1, 1, 1)
    return chain_weights(p, [b + "_" + side for b in bones], end)


def body_weights(p):
    d = np.stack([evaluate(g, p) for g in _groups], 1)
    d[:, 1] += .03 * (p[:, 0] < .07)
    d[:, 2] += .03 * (p[:, 0] > -.07)
    g = np.exp(-(d - d.min(1, keepdims=True)) / .010)
    g /= g.sum(1, keepdims=True)
    w = g[:, [0]] * chain_weights(p, ["hips", "spine", "chest", "neck", "head"], (0, 1.1, 0), .035)
    for i, s in ((1, "L"), (2, "R")):
        w += g[:, [i]] * _limb(p, s, ["shoulder", "upperArm", "foreArm", "hand"], (.426, .302, .003))
    for i, s in ((3, "L"), (4, "R")):
        w += g[:, [i]] * _limb(p, s, ["thigh", "shin", "foot"], (.09, .0, .0))
    return w + g[:, [5]] * tail_weights(p)


def tail_weights(p):
    """By nearest point on the curve, since the tail curls back over itself."""
    seg = np.array(tail_pts)
    a, b = seg[:-1], seg[1:]
    t = np.clip(np.einsum("nij,ij->ni", p[:, None] - a, b - a) / ((b - a) ** 2).sum(1), 0, 1)
    d = np.linalg.norm(p[:, None] - a - t[..., None] * (b - a), axis=2)
    i = d.argmin(1)
    u = i + t[np.arange(len(p)), i]
    w = np.zeros((len(p), len(NAMES)))
    for k in range(7):
        w[:, INDEX["tail%d" % (k + 1)]] = np.clip(1 - np.abs(u - k - .5), 0, 1)
    w[:, INDEX["hips"]] = np.clip(.5 - u, 0, 1)
    w[:, INDEX["tail7"]] = np.where(u > 6.5, 1, w[:, INDEX["tail7"]])
    return w


def face_weights(p):
    """The jaw takes everything below the mouth line, fading out towards the cheeks."""
    lower = smoothstep(.0016, -.0016, p[:, 1] - mouth_height(p[:, 0]))
    front = smoothstep(.055, .095, p[:, 2]) * smoothstep(.094, .074, np.abs(p[:, 0]))
    back = smoothstep(.0, .030, mouth_height(p[:, 0]) - p[:, 1]) * smoothstep(.0, .07, p[:, 2]) * smoothstep(.13, .08, np.abs(p[:, 0]))
    j = np.maximum(lower * front, back)
    w = np.zeros((len(p), len(NAMES)))
    w[:, INDEX["jaw"]] = j
    w[:, INDEX["head"]] = 1 - j
    return w


def scarf_weights(p):
    c = chain_weights(p, ["scarf1_L", "scarf2_L", "scarf3_L"], (.074, .455, -.195), .02)
    s = smoothstep(-.100, -.125, p[:, 2])[:, None]
    return c * s + rigid(p, "chest") * (1 - s)


def hand_weights(p):
    """Fingers bend together; the thumb has its own two joints."""
    w = chain_weights(p, ["foreArm_L", "hand_L", "fingers1_L", "fingers2_L"], V(*J["fingers2_L"]) + hand_dir * .05, .009)
    t = chain_weights(p, ["hand_L", "thumb1_L", "thumb2_L"], (.402, .299, .068), .008)
    dt, dp = thumb(p), np.minimum(palm(p), union(*fingers)(p))
    k = np.clip(.5 + (dp - dt) / .010, 0, 1)[:, None]
    return w * (1 - k) + t * k


def foot_weights(p):
    return chain_weights(p, ["shin_L", "foot_L", "toes_L"], (.09, .02, .14), .016)


def on(bone):
    return lambda p: rigid(p, bone)


def split(body, n):
    return body


# name, material, shape, box, step, triangles, weights, mirrored
fur_body = cut(smooth(.018, torso, arm(1), arm(-1), leg(1), leg(-1), tail,
                      both(arm_cuff), both(leg_cuff), both(elbow_tuft), tail_tuft, chest_tuft),
               lambda p: np.maximum(np.maximum(hip_cut(p) - .008, p[:, 1] - .448), .300 - p[:, 1]))

PARTS = [
    ("Body", "Fur", fur_body, (-.46, .03, -.40), (.46, .84, .13), .0050, 11000, body_weights, False),
    ("HeadFur", "Fur", fur_head, (-.25, .76, -.26), (.25, 1.24, .20), .0045, 9000, on("head"), False),
    ("Face", "Skin", face, (-.17, .78, -.03), (.17, 1.08, .215), .0030, 6500, face_weights, False),
    ("Ear", "Skin", ear, (.12, .85, -.08), (.30, 1.06, .08), .0040, 900, on("ear_L"), True),
    ("Hand", "Skin", hand, (.32, .23, -.07), (.50, .41, .10), .0030, 2200, hand_weights, True),
    ("Foot", "Skin", feet, (.0, -.01, -.08), (.16, .11, .15), .0035, 1800, foot_weights, True),
    ("LidUp", "Skin", lid_up, (.0, .95, .05), (.13, 1.03, .19), .0025, 500, on("lid_L"), True),
    ("LidLow", "Skin", lid_low, (.0, .90, .05), (.13, .98, .19), .0025, 500, on("lidLow_L"), True),
    ("Brow", "Fur", brow, (.0, 1.0, .08), (.16, 1.08, .19), .0025, 500, on("brow_L"), True),
    ("Mouth", "Mouth", mouth_in, (-.1, .81, .02), (.1, .93, .2), .0040, 500, on("head"), False),
    ("Tongue", "Tongue", tongue, (-.05, .82, .05), (.05, .87, .18), .0040, 250, on("jaw"), False),
    ("Teeth", "Teeth", teeth, (-.08, .85, .02), (.08, .90, .2), .0025, 500, on("head"), False),
    ("Shorts", "Shorts", shorts, (-.19, .24, -.13), (.19, .49, .13), .0040, 4500, body_weights, False),
    ("Belt", "Leather", belt, (-.15, .44, -.13), (.15, .50, .13), .0035, 900, body_weights, False),
    ("Buckle", "Metal", buckle, (-.04, .43, .08), (.04, .50, .12), .0025, 300, on("hips"), False),
    ("Scarf", "Scarf", union(scarf_ring, knot), (-.12, .66, -.14), (.12, .79, .10), .0035, 2200, on("chest"), False),
    ("ScarfTail", "Scarf", scarf_tail, (.0, .43, -.23), (.14, .72, -.06), .0035, 900, scarf_weights, True),
]
