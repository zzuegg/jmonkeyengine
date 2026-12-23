"""The hushling: a wisp of fog in a nightcap that wants everybody to be quiet and go to sleep. It floats."""
import numpy as np
from creature import *
from anim import keys
from shapes import mix, spline

sin, cos, pi = np.sin, np.cos, np.pi
MATERIALS.update({"Mist": (1, 0, None, 1), "Veil": (.9, 0, None, 1), "Night": (.85, 0, "cloth", 7), "Star": (.4, 0, None, 1)})
EYE, EYE_R = (.092, .690, .150), .066
JOINTS = [
    ("root", None, (0, 0, 0)),
    ("body", "root", (0, .45, 0)),
    ("head", "body", (0, .60, 0)),
    ("mouth", "head", (0, .565, .205)),
    ("eye_L", "head", EYE), ("lid_L", "head", EYE), ("lidLow_L", "head", EYE),
    ("brow_L", "head", (.092, .785, .175)),
    ("cap1", "head", (.02, .845, -.030)),
    ("cap2", "cap1", (.085, .945, -.055)),
    ("cap3", "cap2", (.185, .955, -.065)),
    ("arm_L", "body", (.175, .50, .030)),
    ("fore_L", "arm_L", (.275, .43, .060)),
    ("hand_L", "fore_L", (.355, .40, .115)),
    ("tail1", "body", (0, .34, -.010)),
    ("tail2", "tail1", (.0, .20, -.050)),
    ("tail3", "tail2", (.020, .09, -.120)),
]


def build(out):
    c = Creature("Hushling", "Hushling", JOINTS, .30)
    pale, deep = rgb("#dfe3f2"), rgb("#8f95bd")
    tail_curve = spline([(0, .40, 0), (0, .20, -.050), (.020, .085, -.125), (.055, .050, -.215), (.080, .105, -.275)], 8)
    tail = path([tuple(q) for q in tail_curve], list(np.linspace(1, 0, len(tail_curve)) ** .8 * .150 + .014))
    head = smooth(.10, ellipsoid((0, .670, 0), (.235, .205, .205)), ellipsoid((0, .455, .005), (.180, .175, .160)))
    puffs = [sphere((.19, .60, -.05), .085), sphere((-.185, .575, -.06), .080), sphere((.10, .50, -.13), .090), sphere((-.09, .66, -.16), .095), sphere((.02, .79, -.10), .085), sphere((-.13, .42, .06), .075), sphere((.13, .40, .05), .070)]
    body = smooth(.07, head, tail, *puffs)
    chain = c.along(["tail1", "tail2", "tail3"], .05)

    def weights(p):
        t = ramp(.44, .30, p[:, 1])[:, None]
        h = ramp(.48, .62, p[:, 1])[:, None]
        return chain(p) * t + (1 - t) * (c.on("body")(p) * (1 - h) + c.on("head")(p) * h)

    def shade(p, n):
        return mix(np.tile(pale, (len(p), 1)), deep, ramp(.48, .05, p[:, 1]) * .75)

    def reach(p):
        """How far the mist reaches: little at the tail, and hardly at the face and below the cap, which lie on it."""
        face = ramp(.04, .12, p[:, 2]) * ramp(.48, .56, p[:, 1]) * ramp(.24, .17, abs(p[:, 0]))
        return .5 + .5 * (.30 + .70 * ramp(.10, .42, p[:, 1])) * (1 - .92 * np.maximum(face, ramp(.70, .77, p[:, 1])))
    c.add("Body", "Mist", body, weights, shade, .0075, 4200, .75, alpha=reach)
    arm = smooth(.03, cone((.13, .50, .02), (.275, .43, .060), .050, .040), cone((.275, .43, .060), (.350, .405, .110), .040, .038), ellipsoid((.375, .400, .130), (.052, .046, .050)),
                 cone((.395, .400, .150), (.425, .405, .200), .021, .017), cone((.360, .430, .150), (.352, .470, .175), .019, .015))
    c.add("Arm_L", "Mist", arm, c.blend("body", lambda p: ramp(.14, .22, p[:, 0]), "arm_L", lambda p: ramp(.245, .305, p[:, 0]), "fore_L", lambda p: ramp(.320, .372, p[:, 0]), "hand_L"),
          lambda p, n: mix(np.tile(pale, (len(p), 1)), deep, .18 + .62 * ramp(.30, .40, p[:, 0])), .0050, 1300, .8, alpha=lambda p: .55 + .08 * ramp(.36, .28, p[:, 0]) + .16 * ramp(.24, .15, p[:, 0]))

    # the face lies on the mist
    c.eye(EYE, EYE_R, textures.eye(256, (.86, .80, 1.0), (.42, .33, .78), 1.05, 1.15, (.97, .97, 1.0)), lid_color="#a9aed2", material="Veil")
    c.add("Mouth", "Mouth", ellipsoid((0, .565, .200), (.034, .034, .030)), "mouth", "#3d3560", .0040, 400, .8, solid=False)
    c.add("Lip", "Veil", ring((0, .565, .210), (0, .12, 1), .034, .010), "mouth", "#a9aed2", .0036, 600, .8, solid=False)
    c.add("Brow_L", "Veil", path([(.045, .782, .190), (.092, .800, .180), (.140, .782, .150)], [.008, .013, .006]), "brow_L", "#6d6fa3", .0036, 350, .8, solid=False)
    cheek = lambda p: np.maximum(ellipsoid((.150, .590, .150), (.040, .024, .030))(p), -1)
    c.add("Cheek_L", "Veil", cheek, "head", "#e7b9cf", .0045, 200, .9, solid=False)

    # nightcap
    curve = spline([(.0, .800, -.020), (.030, .880, -.035), (.090, .950, -.052), (.185, .955, -.065), (.262, .880, -.060), (.288, .800, -.050)], 6)
    cone_ = path([tuple(q) for q in curve], list(np.interp(np.linspace(0, 1, len(curve)), [0, .22, .5, 1], [.158, .118, .066, .020])))
    cap = lambda p: np.maximum(cone_(p) + .0035 * sin(p[:, 1] * 90 + p[:, 0] * 60), .800 - .10 * p[:, 0] - p[:, 1])
    along = c.along(["head", "cap1", "cap2", "cap3"], .04)

    def stars(p, n):
        tone = np.tile(rgb("#3a3f8a"), (len(p), 1))
        return mix(tone, rgb("#5560b8"), (sin((p[:, 1] - .3 * p[:, 0]) * 110) > .2) * 1.0)
    c.add("Cap", "Night", cap, along, stars, .0050, 3600, .5, solid=False)
    c.add("Rim", "Cloth", lambda p: ring((.004, .812, -.020), (-.10, 1, .02), .158, .024)(p) + .002 * sin(np.arctan2(p[:, 0], p[:, 2]) * 24), "head", "#f2efe4", .0048, 1500, .6, solid=False)
    c0 = V(.292, .770, -.050)
    star = smooth(.010, *[cone(c0, c0 + V(sin(a), cos(a), 0) * .052, .018, .008) for a in np.arange(5) * 2 * pi / 5])
    c.add("Star", "Star", star, "cap3", "#ffe08a", .0036, 700, solid=False, shade=.9)
    c.extra["Star"] = dict(emissiveFactor=[.55, .40, .12])
    c.extra["Mist"] = dict(alphaMode="BLEND")
    clips(c)
    return c.write("Hushling", out)


# --- movement ------------------------------------------------------------------------------------
def clips(c):
    stand = sides(body_Y=.10, lid_S_p=-14, lidLow_S_p=18, arm_S_r=-6, arm_S_p=6, fore_S_p=-16, mouth_k=-.35, brow_S_r=-6)

    def pose(**kw):
        return dict(stand, **sides(**kw))

    def blink(t, *at):
        return max([max(0, 1 - abs(t - a) / .16) for a in at])

    def wag(u, size, turns=1):
        """A wave that runs down the tail."""
        return {"tail%d_%s" % (i, k): size * (.6 + .3 * i) * f(2 * pi * u * turns - i * .9) for i in (1, 2, 3) for k, f in (("y", sin), ("r", cos))}

    def idle(t):
        u = t / 3.6
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        return pose(body_Y=.10 + .030 * a, body_X=.020 * sin(2 * pi * u + 1), body_r=4 * cos(2 * pi * u), head_r=-4 * sin(2 * pi * u + .4), head_y=16 * np.tanh(2 * sin(2 * pi * u - .6)), body_q=.025 * b, arm_S_r=-6 + 9 * sin(2 * pi * u - .8), arm_S_p=6 + 7 * b, fore_S_p=-16 + 8 * a,
                    hand_S_p=-6 + 9 * sin(2 * pi * u - 1.6), lid_S_p=-14 + 30 * blink(t, 1.1, 2.9), mouth_k=-.35 + .12 * b, **wag(u, 9))
    c.clip("Idle", (3.6, idle), True)

    def drift(t):
        u = t / 1.6
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        return pose(body_Y=.13 + .025 * a, body_p=24 + 3 * a, head_p=-18, body_q=-.10 + .04 * b, arm_S_p=36 + 6 * a, arm_S_r=16, fore_S_p=20, hand_S_p=16, lid_S_p=-24, mouth_k=-.25, tail1_p=20, tail2_p=16 + 6 * a, tail3_p=12 - 8 * a, **{k: v for k, v in wag(u, 9).items() if k.endswith("_y")})
    c.clip("Drift", (1.6, drift), True)

    finger = dict(arm_R_p=-40, arm_R_y=-65, arm_R_r=-2, fore_R_p=2, fore_R_y=-35, hand_R_p=1, hand_R_y=6, hand_R_r=-18, hand_R_Y=.022, hand_R_Z=.022)
    c.clip("Shush", keys((0, stand), (.28, pose(body_q=-.08, body_p=-8, lid_S_p=-46, lidLow_S_p=30, brow_S_Y=.02, arm_R_p=-30, arm_R_r=30)), (.50, pose(**finger, body_p=8, lid_S_p=-20, brow_S_r=16, mouth_k=.0)),
                         (.70, pose(**finger, body_p=13, body_q=.05, lid_S_p=-8, brow_S_r=18, mouth_k=.45, mouth_Z=.012)), (1.30, pose(**finger, body_p=15, body_q=.02, head_r=6, lid_S_p=-8, brow_S_r=18, mouth_k=.35, mouth_Z=.012)), (1.7, stand)))

    # spreads out over whatever it hides
    def spread(t):
        u = t / 3.0
        a = sin(2 * pi * u)
        return pose(body_Y=-.10 + .012 * a, body_q=.42 + .03 * a, arm_S_r=34 + 5 * a, arm_S_X=.05, arm_S_k=.25, fore_S_r=-10, hand_S_r=-24, lid_S_p=6, lidLow_S_p=12, mouth_k=-.5, brow_S_r=-10, head_r=3 * sin(2 * pi * u + 1), tail1_p=60, tail2_p=26, **{k: v for k, v in wag(u, 7).items() if k.endswith("_y")})
    c.clip("Spread", (3.0, spread), True)
    c.clip("Startled", keys((0, stand), (.10, pose(body_q=.18, lid_S_p=10)), (.24, pose(body_Y=.24, body_q=-.26, lid_S_p=-56, lidLow_S_p=40, brow_S_Y=.035, brow_S_r=-14, mouth_k=.6, arm_S_r=74, arm_S_p=-20, hand_S_r=20, cap1_p=-14, tail1_p=-14)), (.40, pose(body_Y=.20, body_q=-.16, lid_S_p=-56, lidLow_S_p=40, brow_S_Y=.035, brow_S_r=-14, mouth_k=.5, arm_S_r=62, arm_S_p=-20)), (.75, stand)))
    # shields itself from the light and backs off
    c.clip("Hurt", keys((0, pose(lid_S_p=14, lidLow_S_p=0)), (.10, pose(body_p=-22, body_Z=-.08, body_q=.10, lid_S_p=16, lidLow_S_p=0, mouth_k=.4, brow_S_r=-18, arm_S_p=29, arm_S_y=-58, arm_S_r=84, fore_S_p=-6, fore_S_y=9, hand_S_y=27)), (.36, pose(body_p=-14, body_Z=-.06, lid_S_p=14, lidLow_S_p=0, mouth_k=.1, brow_S_r=-18, arm_S_p=26, arm_S_y=-56, arm_S_r=80, fore_S_p=-6, fore_S_y=9, hand_S_y=27)), (.62, stand)))
    gone = pose(body_Y=.42, body_q=-.45, body_k=-.50, lid_S_p=14, lidLow_S_p=0, mouth_k=.3, brow_S_r=-14, arm_S_r=80, tail1_k=-.3)
    c.clip("Beaten", keys((0, pose(lid_S_p=-50)), (.12, pose(body_q=.16, lid_S_p=-56, lidLow_S_p=40, mouth_k=.7, brow_S_r=-18, arm_S_r=40)), (.40, pose(body_Y=.20, body_q=-.12, body_y=60, lid_S_p=-56, lidLow_S_p=40, mouth_k=.6, brow_S_r=-18, arm_S_r=76, arm_S_p=-24)),
                          (.80, dict(gone, body_y=220)), (1.20, dict(gone, body_Y=.70, body_k=-.97, body_y=400))))
    c.spring(["cap1", "cap2", "cap3"], 90, 6, .6, 1.0)
