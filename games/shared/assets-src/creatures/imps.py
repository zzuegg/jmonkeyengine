"""The ember imp and the frost imp: the same small troublemaker, once with a head of fire and once with a crown of ice."""
import numpy as np
from creature import *
from anim import keys
from shapes import lock, mix, spline

sin, cos, pi = np.sin, np.cos, np.pi
MATERIALS.update({"Ember": (.80, 0, None, 5), "Flame": (.9, 0, None, 1), "Ice": (.42, 0, None, 5), "Crystal": (.10, 0, None, 3)})

JOINTS = [
    ("root", None, (0, 0, 0)),
    ("body", "root", (0, .17, 0)),
    ("top", "body", (0, .34, 0)),
    ("jaw", "top", (0, .335, .060)),
    ("eye_L", "top", (.088, .468, .148)),
    ("lid_L", "top", (.088, .468, .148)),
    ("lidLow_L", "top", (.088, .468, .148)),
    ("brow_L", "top", (.085, .555, .170)),
    ("hair1", "top", (0, .575, -.010)),
    ("hair2", "hair1", (0, .680, -.015)),
    ("hair3", "hair2", (0, .780, -.030)),
    ("arm_L", "body", (.195, .345, .010)),
    ("fore_L", "arm_L", (.275, .275, .020)),
    ("hand_L", "fore_L", (.330, .205, .040)),
    ("foot_L", "root", (.100, .055, .010)),
    ("tail1", "body", (0, .180, -.165)),
    ("tail2", "tail1", (0, .165, -.260)),
    ("tail3", "tail2", (0, .230, -.330)),
]
EYE, EYE_R = (.088, .468, .148), .070
MOUTH_Y, MOUTH_W = .322, .118

LOOKS = {
    "EmberImp": dict(title="Ember imp", skin="Ember", hair="Flame", base="#b8472a", dark="#6d2417", belly="#e8893f", horn="#3b2a2a", claw="#2e2222", mouth="#35201a",
                     iris=((1.0, .78, .16), (.86, .30, .03)), white=(1.0, .95, .80)),
    "FrostImp": dict(title="Frost imp", skin="Ice", hair="Crystal", base="#8fc6e8", dark="#4d86bd", belly="#eaf6fb", horn="#dff3fb", claw="#3f6fa3", mouth="#24406b",
                     iris=((.35, .85, .95), (.06, .30, .62)), white=(.96, .98, 1.0))}


def slit(p):
    """The gap between the lips: a wide grin."""
    y = p[:, 1] - MOUTH_Y - 3.6 * p[:, 0] ** 2
    half = .0035 * ramp(MOUTH_W, MOUTH_W * .8, np.abs(p[:, 0])) + .0002
    return np.maximum(np.maximum(np.abs(y) - half, np.abs(p[:, 0]) - MOUTH_W), .06 - p[:, 2]) * .8


def shapes():
    trunk = smooth(.09, ellipsoid((0, .395, 0), (.232, .205, .200)), ellipsoid((0, .235, .010), (.196, .150, .176)))
    cheeks = both(ellipsoid((.125, .360, .115), (.075, .055, .070)))
    brow = both(ellipsoid((.080, .548, .125), (.080, .026, .050), rot(z=16)))
    body = smooth(.030, trunk, cheeks, brow)
    socket = both(sphere(EYE, EYE_R + .002))
    skin = cut(cut(body, socket, k=.008), slit, k=.006)
    return body, skin


def face_weights(c):
    """The body bends between hips and head; the jaw takes what is below the mouth."""
    trunk = c.blend("body", lambda p: ramp(.20, .42, p[:, 1]), "top")

    def f(p):
        w = trunk(p)
        y = p[:, 1] - MOUTH_Y - 3.6 * p[:, 0] ** 2
        x = np.abs(p[:, 0])
        front = ramp(.05, .09, p[:, 2]) * ramp(MOUTH_W * 1.10, MOUTH_W * .85, x) * ramp(.0015, -.0015, y) * ramp(-.150, -.04, y)
        return w * (1 - front[:, None]) + c.on("jaw")(p) * front[:, None]
    return f


def tongue_of_fire(base, tip, width, curl, n=14):
    """A flame: round below, pulled out to a curved point. Returns a mesh with V running to the tip."""
    c = spline([tuple(base), tuple(V(*base) * .55 + V(*tip) * .45 + V(*curl)), tuple(tip)], 8)
    u = np.linspace(0, 1, len(c))
    r = width * (sin(pi * np.clip(u * .80 + .16, 0, 1)) ** 1.1) * (1 - u ** 6) + .0015
    tan = np.gradient(c, axis=0)
    tan /= np.linalg.norm(tan, axis=1, keepdims=True)
    side = np.cross(tan, (0, 0, 1.0))
    side /= np.linalg.norm(side, axis=1, keepdims=True)
    front = np.cross(side, tan)
    a = np.linspace(0, 2 * pi, n + 1)
    grid = c[:, None] + r[:, None, None] * (cos(a)[None, :, None] * side[:, None] + .80 * sin(a)[None, :, None] * front[:, None])
    v, t, nn = grid_mesh(grid)
    if ((v - np.repeat(c, n + 1, 0)) * nn).sum() < 0:
        t, nn = t[:, [0, 2, 1]], -nn
    return (v, t, nn), np.stack([np.tile(a / (2 * pi), len(c)), np.repeat(u, n + 1)], 1)


def crystal(base, tip, r, turn_=0, sides=6):
    """An icicle with flat sides."""
    a, b = V(*base), V(*tip)
    d = (b - a) / np.linalg.norm(b - a)
    side = np.cross(d, (0, 0, 1.0))
    side /= np.linalg.norm(side)
    front = np.cross(side, d)
    ang = np.radians(turn_) + np.arange(sides) * 2 * pi / sides
    ring_ = lambda c, k: [c + k * (cos(q) * side + sin(q) * front) for q in ang]
    low, high = ring_(a, r * .82), ring_(a + (b - a) * .55, r)
    v, t = [], []
    for i in range(sides):
        j = (i + 1) % sides
        for tri in ((low[i], high[i], low[j]), (low[j], high[i], high[j]), (high[i], b, high[j])):
            t.append([len(v), len(v) + 1, len(v) + 2])
            v += list(tri)
    v, t = np.array(v), np.array(t)
    n = np.repeat(np.cross(v[1::3] - v[::3], v[2::3] - v[::3]), 3, 0)
    n /= np.linalg.norm(n, axis=1, keepdims=True)
    if ((v - (a + b) / 2) * n).sum() < 0:
        t, n = t[:, [0, 2, 1]], -n
    return v, t, n


def build(name, out):
    look = LOOKS[name]
    fire = name == "EmberImp"
    c = Creature(name, look["title"], JOINTS, .27)
    body, skin = shapes()
    base, dark, belly = rgb(look["base"]), rgb(look["dark"]), rgb(look["belly"])

    def paint(p, n):
        tone = mix(np.tile(base, (len(p), 1)), dark, ramp(-.02, -.14, p[:, 2]) * .55 + ramp(.50, .62, p[:, 1]) * .25)
        k = np.linalg.norm((p - V(0, .215, .165)) / V(.135, .105, .12), axis=1)
        tone = mix(tone, belly, ramp(1.05, .75, k))
        around = np.linalg.norm((np.abs(p) * (1, 1, 1) - V(*EYE)) * (1, 1, .7), axis=1)
        tone = mix(tone, dark, ramp(EYE_R + .030, EYE_R + .006, around) * .8)
        lips = np.abs(p[:, 1] - MOUTH_Y - 3.6 * p[:, 0] ** 2)
        return mix(tone, dark, ramp(.012, .003, lips) * ramp(MOUTH_W * 1.05, MOUTH_W * .9, np.abs(p[:, 0])) * (p[:, 2] > .05))
    material = look["skin"]
    c.add("Body", material, skin, face_weights(c), paint, .0040, 7000)
    inside = inflate(body, -.010)
    c.add("Mouth", "Mouth" if not fire else "Flame", intersect(ellipsoid((0, .345, .090), (.112, .062, .096)), inside), "top", look["mouth"], .005, 500, .6, solid=False,
          uv=lambda p: np.stack([p[:, 0], .30 + 0 * p[:, 0]], 1))
    teeth = [lock((x, MOUTH_Y + 3.6 * x * x + .012, z), (x * 1.02, MOUTH_Y + 3.6 * x * x - .024, z + .006), .0125) for x, z in ((.068, .1755), (-.068, .1755))]
    low = [lock((x, MOUTH_Y + 3.6 * x * x - .012, z), (x, MOUTH_Y + 3.6 * x * x + .014, z + .004), .0095) for x, z in ((.030, .186), (-.030, .186))]
    c.add("Fangs", "Teeth", union(*teeth), "top", "#fff6e0", .0024, 400, solid=False, shade=.7)
    c.add("LowFangs", "Teeth", union(*low), "jaw", "#fff6e0", .0024, 300, solid=False, shade=.7)
    c.eye(EYE, EYE_R, textures.eye(256, *look["iris"], 1.0, .82, look["white"]), lid_color=look["dark"], material=material)

    # limbs
    arm = smooth(.020, cone((.165, .350, .008), (.275, .275, .020), .046, .034), cone((.275, .275, .020), (.330, .205, .040), .034, .040))
    c.add("Arm_L", material, arm, c.blend("body", lambda p: ramp(.170, .215, p[:, 0]), "arm_L", lambda p: ramp(-.03, .03, (p - V(.275, .275, .020)) @ V(.74, -.67, .1)), "fore_L"),
          lambda p, n: mix(np.tile(base, (len(p), 1)), dark, ramp(.26, .33, p[:, 0]) * .8), .0038, 900)
    palm = ellipsoid((.345, .180, .046), (.047, .050, .044), rot(z=35))
    fingers = [cone(a, b, .021, .017) for a, b in (((.352, .160, .072), (.352, .118, .092)), ((.368, .152, .046), (.376, .108, .052)), ((.356, .158, .018), (.358, .118, .004)))]
    thumb = cone((.318, .170, .076), (.296, .142, .100), .018, .015)
    c.add("Hand_L", material, smooth(.012, palm, *fingers, thumb), "hand_L", look["dark"], .0034, 1300)
    claws = [lock(a, b, .0125) for a, b in (((.352, .112, .094), (.350, .078, .112)), ((.377, .102, .053), (.382, .066, .062)), ((.358, .112, .002), (.360, .078, -.004)))]
    c.add("Claws_L", "Leather" if fire else "Crystal", union(*claws), "hand_L", look["claw"], .0028, 300, solid=False, shade=.7)
    leg = smooth(.03, cone((.095, .200, 0), (.100, .070, .005), .066, .050), ellipsoid((.104, .042, .040), (.066, .042, .092)))
    toes = [ellipsoid((.104 + x, .032, .118 - abs(x) * .3), (.026, .030, .030)) for x in (-.040, 0, .040)]
    c.add("Leg_L", material, cut(smooth(.010, leg, *toes), below(.002)), c.blend("body", lambda p: ramp(.175, .085, p[:, 1]), "foot_L"),
          lambda p, n: mix(np.tile(base, (len(p), 1)), dark, ramp(.12, .05, p[:, 1])), .0042, 1600)
    tail = path([tuple(q) for q in spline([(0, .190, -.13), (0, .165, -.215), (0, .175, -.295), (0, .245, -.345)], 6)], list(np.linspace(.040, .016, 19)))
    c.add("Tail", material, tail, c.along(["body", "tail1", "tail2", "tail3"], .03), look["dark"], .0040, 900)

    # brows and horns
    c.add("Brow_L", "Leather" if fire else "Crystal", path([(.034, .522, .205), (.080, .556, .190), (.140, .585, .145)], [.010, .017, .006]), "brow_L", look["horn"], .003, 400, solid=False, shade=.7)
    horn = path([tuple(q) for q in spline([(.150, .520, .010), (.225, .580, .005), (.248, .665, -.010), (.222, .735, -.010)], 6)], list(np.linspace(.042, .005, 19)))
    rings = lambda p: horn(p) + .0022 * sin(p[:, 1] * 190 + p[:, 0] * 60)
    c.add("Horn_L", "Leather" if fire else "Crystal", rings, "top", look["horn"], .0036, 1100)

    hair_weights = c.along(["top", "hair1", "hair2", "hair3"], .05)
    if fire:
        tongues = [((0, .540, .000), (.045, .990, -.110), .096, (-.060, .03, .03)), ((.075, .540, .010), (.175, .860, -.030), .064, (-.010, .06, .01)), ((-.080, .540, .005), (-.125, .900, -.080), .066, (-.050, .03, .01)),
                   ((.020, .540, .070), (-.070, .790, .080), .058, (.045, .03, .03)), ((.035, .520, -.085), (.095, .815, -.190), .068, (-.02, .05, -.02)), ((-.045, .510, -.095), (-.075, .760, -.215), .064, (.0, .05, -.01))]
        made = [tongue_of_fire(*q) for q in tongues]
        c.add("Hair", "Flame", join(*[m for m, _ in made]), hair_weights, "#35201a", shade=1, solid=False, uv=np.concatenate([u for _, u in made]))
        tip, uv = tongue_of_fire((0, .225, -.335), (.010, .420, -.385), .042, (0, .0, -.02))
        c.add("TailTip", "Flame", tip, "tail3", "#35201a", shade=1, solid=False, uv=uv)
    else:
        spikes = [((0, .540, .010), (.010, .930, -.030), .056), ((.075, .540, .010), (.150, .820, -.010), .042), ((-.075, .540, .010), (-.140, .850, -.020), .044), ((.030, .550, .070), (.060, .775, .120), .036),
                  ((-.040, .550, .065), (-.055, .740, .125), .034), ((.045, .530, -.085), (.080, .790, -.150), .042), ((-.050, .520, -.090), (-.085, .760, -.165), .042)]
        c.add("Hair", "Crystal", join(*[crystal(*s, turn_=17 * i) for i, s in enumerate(spikes)]), hair_weights,
              lambda p, n: mix(np.tile(rgb("#6fb4e6"), (len(p), 1)), rgb("#f2fbff"), ramp(.56, .86, p[:, 1])), shade=1, solid=False)
        c.add("TailTip", "Crystal", join(crystal((0, .225, -.335), (.0, .390, -.385), .034), crystal((0, .235, -.335), (.05, .330, -.370), .022, 30)), "tail3", "#d5eefa", shade=1, solid=False)

    shared = "../Textures/"
    if fire:
        c.extra["Ember"] = dict(color=shared + "ember_color.png", normalTexture=shared + "ember_normal.png", emissiveTexture=shared + "ember_light.png", emissiveFactor=[1, 1, 1])
        c.extra["Flame"] = dict(emissiveTexture=shared + "flame_light.png", emissiveFactor=[1, 1, 1])
        c.extra["Eye"] = {}
    else:
        c.extra["Ice"] = dict(color=shared + "ice_color.png", normalTexture=shared + "ice_normal.png")
    clips(c, fire)
    return c.write("Imp", out)


# --- movement ------------------------------------------------------------------------------------
def clips(c, fire):
    stand = sides(arm_S_r=-6, arm_S_p=4, fore_S_r=8, lid_S_p=-40, lidLow_S_p=30, brow_S_r=0)

    def pose(**kw):
        return dict(stand, **sides(**kw))

    def blink(t, *at):
        return max([max(0, 1 - abs(t - a) / .09) for a in at])

    def idle(t):
        u = t / 2.4
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        look = 20 * np.tanh(3 * sin(2 * pi * u + .5))
        return pose(body_q=.035 * b, body_X=.012 * a, body_r=-3 * a, top_y=look, top_r=4 * a, eye_S_y=look * .4, arm_S_p=6 + 6 * b, arm_S_r=-4 + 5 * b, fore_S_p=-22 + 8 * b, hand_S_p=-10,
                    lid_S_p=-40 + 62 * blink(t, .5, 1.9), jaw_p=3 + 2 * b, brow_S_r=4 * b, tail1_y=16 * sin(4 * pi * u), tail2_y=16 * sin(4 * pi * u - .8), tail3_y=16 * sin(4 * pi * u - 1.6),
                    hair1_r=3 * sin(6 * pi * u), hair2_r=6 * sin(6 * pi * u - .9), hair3_r=9 * sin(6 * pi * u - 1.8), hair2_q=-.05 * sin(8 * pi * u))
    c.clip("Idle", (2.4, idle), True)

    down = pose(body_q=.30, body_Y=-.030, body_p=10, top_p=-6, arm_S_p=48, arm_S_r=16, fore_S_p=-30, lid_S_p=-24, brow_S_r=-14, jaw_p=2, tail1_p=-20)
    up = pose(body_q=-.20, body_Y=.045, body_p=-8, top_p=-6, foot_S_Y=.050, foot_S_Z=-.050, foot_S_p=48, arm_S_p=-70, arm_S_r=50, fore_S_p=-10, lid_S_p=-52, brow_S_r=10, jaw_p=24, tail1_p=24, tail2_p=14)
    over = pose(body_q=-.04, body_Y=.050, body_p=4, foot_S_Y=.085, foot_S_Z=.030, foot_S_p=-14, arm_S_p=-40, arm_S_r=80, fore_S_r=-10, lid_S_p=-52, brow_S_r=10, jaw_p=26, tail1_p=-6)
    land = pose(body_q=.34, body_Y=-.036, body_p=8, arm_S_p=20, arm_S_r=52, lid_S_p=-20, lidLow_S_p=12, jaw_p=6, tail1_p=-24)
    c.clip("Hop", keys((0, stand), (.08, down), (.17, up), (.33, over), (.44, dict(up, body_q=-.10, foot_L_Y=.02, foot_R_Y=.02, foot_L_p=10, foot_R_p=10, body_Y=.02)), (.50, land), (.60, pose(body_q=-.05)), (.70, stand)))

    # curls up and sits still, with its eyes shut
    ball = pose(body_q=.16, body_Y=-.030, body_p=14, top_p=8, arm_S_p=-66, arm_S_y=-38, arm_S_r=10, fore_S_y=-60, fore_S_p=-30, lid_S_p=16, lidLow_S_p=14, brow_S_r=-16, jaw_p=-3, hair1_q=.28, hair2_q=.12, hair3_q=.12, tail1_y=40, tail2_y=40, tail3_y=30)
    c.clip("Curl", keys((0, stand), (.05, pose(body_q=-.10, lid_S_p=-52, arm_S_r=40)), (.14, ball), (.20, dict(ball, body_q=.20)), (.28, ball)))
    c.clip("Uncurl", keys((0, ball), (.08, dict(ball, body_q=.26)), (.18, pose(body_q=-.16, arm_S_r=60, lid_S_p=-52, jaw_p=20, top_p=-10)), (.32, stand)))

    # over its own feet and onto its back
    back = pose(body_p=-86, body_Y=.045, body_Z=-.10, body_q=.02, top_p=-4, foot_S_Y=.215, foot_S_Z=.040, foot_S_p=-80, arm_S_r=70, arm_S_p=-30, jaw_p=20, lid_S_p=-34, lidLow_S_p=16, brow_S_r=16, tail1_p=70, tail2_p=20)
    c.clip("Trip", keys((0, stand), (.08, pose(body_p=26, body_Y=.03, foot_L_Z=-.10, foot_L_p=30, foot_R_Z=.04, arm_S_p=-90, arm_S_r=30, lid_S_p=-52, jaw_p=28)),
                        (.20, pose(body_p=-40, body_Y=.12, foot_S_Y=.14, foot_S_Z=.09, foot_S_p=-50, arm_S_r=95, arm_S_p=-50, lid_S_p=-52, jaw_p=30, tail1_p=30)),
                        (.32, dict(back, body_q=.0, body_Y=.02)), (.42, dict(back, body_Y=.080)), (.52, back)))

    def dizzy(t):
        u = t / 1.2
        a, b = 2 * pi * u, sin(4 * pi * u)
        p = dict(back)
        p.update(body_r=7 * sin(a), top_r=16 * sin(a + .6), top_y=10 * cos(a), jaw_p=14 + 5 * b)
        for s, k in (("L", 0), ("R", pi)):
            p.update({"eye_%s_y" % s: 24 * cos(2 * a + k), "eye_%s_p" % s: 24 * sin(2 * a + k), "foot_%s_Y" % s: .215 + .030 * sin(2 * a + k), "foot_%s_p" % s: -80 + 18 * cos(2 * a + k),
                      "arm_%s_r" % s: 70 + 12 * sin(2 * a + k), "lid_%s_p" % s: -34 + 10 * (s == "L")})
        return p
    c.clip("Dizzy", (1.2, dizzy), True)
    c.clip("GetUp", keys((0, dizzy(0)), (.12, dict(back, body_p=-108, foot_L_Y=.30, foot_R_Y=.30, foot_L_Z=-.02, foot_R_Z=-.02, body_q=.12)), (.30, pose(body_p=-10, body_Y=.12, body_q=-.18, foot_S_Y=.09, foot_S_p=20, arm_S_r=80, lid_S_p=-52)), (.42, land), (.56, stand)))

    crouch = pose(body_q=.26, body_Y=-.025, body_Z=-.05, body_p=-16, top_p=8, arm_S_p=70, arm_S_r=30, fore_S_p=-60, lid_S_p=-18, brow_S_r=-22, jaw_p=4, tail1_p=-26)
    pounce = pose(body_q=-.22, body_Y=.070, body_Z=.13, body_p=34, top_p=-30, foot_S_Y=.05, foot_S_Z=-.06, foot_S_p=60, arm_S_p=-104, arm_S_r=26, fore_S_p=-8, hand_S_p=-30, lid_S_p=-46, brow_S_r=-22, jaw_p=36, tail1_p=34)
    swipe = pose(body_q=.24, body_Y=-.02, body_Z=.12, body_p=26, top_p=-18, foot_S_Z=.06, arm_S_p=-20, arm_S_y=-20, arm_S_r=4, fore_S_p=-30, hand_S_p=20, lid_S_p=-26, brow_S_r=-22, jaw_p=8, tail1_p=10)
    c.clip("Attack", keys((0, stand), (.20, crouch), (.30, dict(crouch, body_q=.32)), (.40, pounce), (.52, swipe), (.62, swipe), (.85, stand)))

    # leans against something as high as itself and pushes it along
    def push(t):
        a = 2 * pi * t / .6
        p = pose(body_p=20, body_q=.05 + .05 * sin(2 * a), body_Y=-.01, body_Z=.02, body_r=5 * sin(a), top_p=-16, arm_S_p=-84, arm_S_r=4, fore_S_p=-14, hand_S_p=-46, lid_S_p=-22, lidLow_S_p=14, brow_S_r=-16, jaw_p=4 + 3 * sin(2 * a), tail1_y=14 * sin(a), tail2_y=12 * sin(a - .8))
        for s, k in (("L", 0), ("R", pi)):
            w = a + k
            p.update({"foot_%s_Z" % s: .075 * cos(w) - .035, "foot_%s_Y" % s: .055 * max(0, -sin(w)), "foot_%s_p" % s: 22 * max(0, -sin(w - .5))})
        return p
    c.clip("Push", (.6, push), True)

    c.clip("Hurt", keys((0, pose(body_q=.24, lid_S_p=14)), (.07, pose(body_p=-24, body_q=-.12, body_Y=.05, foot_S_Y=.03, arm_S_r=90, arm_S_p=-30, lid_S_p=14, lidLow_S_p=0, jaw_p=30)), (.22, pose(body_p=-12, body_Z=-.05, arm_S_r=40, lid_S_p=0, jaw_p=16, body_q=.12)), (.42, stand)))
    # flattened, a last breath, and gone
    flat = pose(body_q=.60, body_Y=-.075, top_q=.12, arm_S_r=62, arm_S_Y=.02, foot_S_X=.05, foot_S_y=24, lid_S_p=-34, lidLow_S_p=24, jaw_p=26, hair1_q=.4, tail1_p=-10)
    pop = pose(body_q=-.30, body_Y=.10, foot_S_Y=.10, arm_S_r=100, lid_S_p=16, lidLow_S_p=-6, jaw_p=30)
    c.clip("Beaten", keys((0, pose(body_q=.2)), (.06, flat), (.26, dict(flat, body_q=.56)), (.40, pop), (.55, dict(pop, root_k=-.98, root_Y=.25))))
    c.spring(["hair1", "hair2", "hair3"], 260, 9, .8, 1.3 if fire else .10)
    c.spring(["tail1", "tail2", "tail3"], 240, 10, .5)
