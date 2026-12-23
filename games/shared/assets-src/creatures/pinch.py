"""Big Pinch, the crab boss: a hermit crab in a coconut as big as a hut. Without it he is small, pink, and in his underwear.

Modelled in units of 4 metres, so that the shell is about 1 wide.
"""
import numpy as np
from creature import *
from anim import keys
from shapes import lock, mix, spline

sin, cos, pi = np.sin, np.cos, np.pi
MATERIALS.update({"Chitin": (.36, 0, "skin", 5), "Husk": (.88, 0, "fur", 7), "Iron": (.52, 1, None, 1), "Shorts": (.85, 0, None, 1), "Barnacle": (.75, 0, "skin", 14), "Plank": (.7, 0, "fur", 8)})
LEG_Z = (.10, -.05, -.20)

JOINTS = [
    ("root", None, (0, 0, 0)),
    ("body", "root", (0, .200, 0)),
    ("flesh", "body", (0, .200, .05)),
    ("shell", "body", (0, .240, -.06)),
    ("jaw", "flesh", (0, .185, .220)),
    ("stalk_L", "flesh", (.072, .280, .290)),
    ("eye_L", "stalk_L", (.088, .410, .330)),
    ("lid_L", "stalk_L", (.088, .410, .330)),
    ("lidLow_L", "stalk_L", (.088, .410, .330)),
    ("brow_L", "stalk_L", (.088, .475, .345)),
    ("soft1", "flesh", (0, .235, -.120)),
    ("soft2", "soft1", (0, .270, -.235)),
    ("soft3", "soft2", (0, .350, -.290)),
    ("tie", "flesh", (0, .105, .300)),
    ("arm_L", "body", (.225, .190, .150)),
    ("fore_L", "arm_L", (.385, .200, .130)),
    ("claw_L", "fore_L", (.350, .190, .320)),
    ("pincer_L", "claw_L", (.330, .175, .400)),
]
for _i, _z in enumerate(LEG_Z):
    JOINTS += [("hip%d_L" % _i, "body", (.210, .170, _z)), ("knee%d_L" % _i, "hip%d_L" % _i, (.390, .260, _z * 1.35))]
FOOT = [(.500, .004, z * 1.75) for z in LEG_Z]
EYE, EYE_R = (.088, .410, .330), .056
MOUTH_Y, MOUTH_W, CURVE = .150, .150, 2.2
RED, DEEP, CREAM, PINK = "#d8472b", "#8f2420", "#f4cf9f", "#f29a94"

DOME, DOME_R, TOP, RIM = V(0, .215, -.060), V(.500, .430, .480), .585, .175


# --- the shell -----------------------------------------------------------------------------------
def outside(p):
    """The coconut from outside, with a flat crown to stand on."""
    a = np.arctan2(p[:, 0], p[:, 2] + .06)
    d = ellipsoid(DOME, DOME_R)(p) + .0045 * sin(a * 26 + 3 * sin(p[:, 1] * 21)) * ramp(TOP, TOP - .10, p[:, 1])
    e = p[:, 1] - TOP + .012 * (p[:, 0] ** 2 + (p[:, 2] + .06) ** 2) / .07
    h = np.clip(.5 - .5 * (d - e) / .035, 0, 1)
    return d + (e - d) * h + .035 * h * (1 - h)


def on_dome(azimuth, height, out=0.0):
    """A place on the outside; azimuth 0 is his face, 90 his left."""
    a = np.radians(azimuth)
    d = V(sin(a), 0, cos(a))
    t = np.linspace(0, .7, 700)
    q = V(0, height, -.06) + t[:, None] * d
    return q[np.argmax(outside(q) > 0)] + d * out


def zigzag(azimuth, heights, seed, width, swing=9):
    """A crack that runs down the shell."""
    r = np.random.default_rng(seed)
    pts, a = [], azimuth
    for i, h in enumerate(heights):
        a += swing * (1 if i % 2 else -1) * (.6 + .8 * r.random())
        pts.append(on_dome(a, h) if h < TOP - .01 else V(sin(np.radians(a)), 0, cos(np.radians(a))) * (.24 - .9 * (h - TOP + .01)) + (0, TOP - .004, -.06))
    n = len(pts)
    return path([tuple(q) for q in pts], [width * (.35 + .65 * sin(pi * (i + .6) / (n + .4))) for i in range(n)])


def hole(azimuth, height, r, seed):
    """A piece that is missing, with straight broken edges."""
    c = on_dome(azimuth, height)
    g = np.random.default_rng(seed)
    n = c - DOME
    n = n / np.linalg.norm(n)
    u = np.cross(n, (0, 1.0, 0))
    u /= np.linalg.norm(u)
    v = np.cross(u, n)
    planes = [(cos(a) * u + sin(a) * v + .25 * (g.random() - .5) * n, r * (.75 + .5 * g.random())) for a in np.arange(7) * 2 * pi / 7 + g.random()]
    return intersect(lambda p: np.abs((p - c) @ n) - .13, *[lambda p, d=d, k=k: (p - c) @ d - k for d, k in planes])


def shells(c):
    front = ellipsoid((0, .235, .470), (.300, .200, .300))
    inner = lambda p: np.maximum(ellipsoid(DOME, DOME_R - .042)(p), p[:, 1] - TOP + .045)
    low = [ellipsoid((m * .50, .13, z), (.20, .10, .11)) for m in (1, -1) for z in (.10, -.10, -.32)]         # room for the legs
    whole = cut(rounded(.010, outside, lambda p: RIM - p[:, 1]), inner, front, *low, k=.014)
    top = [(TOP, .55), (TOP - .06, .50)]
    long_ = lambda a, seed, w, down=.22: zigzag(a, list(np.linspace(TOP, down, 9)), seed, w)
    one = [long_(38, 1, .010), zigzag(-60, list(np.linspace(TOP, .36, 6)), 2, .009), zigzag(62, [.42, .38, .35, .30], 5, .006), zigzag(150, list(np.linspace(TOP, .30, 7)), 3, .009)]
    chips = [hole(33, .235, .050, 4), hole(-118, .22, .045, 6)]
    two = [long_(38, 1, .021), long_(-60, 2, .020), long_(150, 3, .019), long_(100, 7, .015), long_(-140, 8, .015), zigzag(5, list(np.linspace(TOP, .47, 4)), 9, .013), zigzag(66, [.45, .40, .35, .30, .25], 5, .013)]
    gaps = [hole(33, .25, .085, 4), hole(-118, .24, .080, 6), hole(-62, .47, .070, 11), hole(112, .43, .085, 12), hole(172, .50, .075, 13)]
    states = [whole, cut(whole, *one, *chips, k=.003), cut(whole, *two, *gaps, k=.003)]

    def paint(field):
        def f(p, n):
            grain = .5 + .5 * sin(np.arctan2(p[:, 0], p[:, 2] + .06) * 26 + 3 * sin(p[:, 1] * 21) + 1)
            tone = mix(np.tile(rgb("#7a4f2c"), (len(p), 1)), rgb("#a87443"), grain * .55)
            tone = mix(tone, rgb("#c79a62"), ramp(TOP - .03, TOP + .01, p[:, 1]) * .75)
            tone = mix(tone, rgb("#5d7a3a"), ramp(.27, .19, p[:, 1]) * .45)
            depth = -outside(p)
            meat = ramp(.007, .013, depth)
            return mix(tone, rgb("#f1e3c6"), meat * (1 - ramp(.034, .040, depth) * .75))
        return f

    band = rounded(.005, lambda p: np.abs(outside(p) - .004) - .010, lambda p: np.abs(p[:, 1] - .335) - .026, lambda p: -front(p) + .006)
    studs = [on_dome(a, .335, .013) for a in range(45, 316, 18)]
    iron = union(band, *[sphere(q, .0115) for q in studs])
    broken = cut(iron, *two, *gaps, *[inflate(q, .012) for q in gaps], k=.002)
    r = np.random.default_rng(3)
    spots = [(72, .25), (80, .235), (76, .285), (88, .27), (-82, .43), (-90, .455), (-96, .42), (-86, .40), (200, .26), (208, .29), (214, .25), (128, .49), (135, .465)]
    barnacles = []
    for a, h in spots:
        q = on_dome(a, h)
        n = q - DOME
        n /= np.linalg.norm(n)
        k = .017 + .013 * r.random()
        barnacles.append(cut(cylinder(q - n * .006, q + n * k * 1.1, k, k * .55, .003), cylinder(q + n * k * .5, q + n * k * 2, k * .34, None, .001)))
    q = on_dome(-38, .47)
    n = (q - DOME) / np.linalg.norm(q - DOME)
    u = np.cross(n, (0, 1.0, 0))
    u /= np.linalg.norm(u)
    v = np.cross(u, n)
    star = smooth(.014, *[cone(q + n * .012, q + (cos(a) * u + sin(a) * v) * .066 + n * -.006, .020, .009) for a in np.arange(5) * 2 * pi / 5 + .3])
    planks = []
    c0 = on_dome(118, .44)
    n0 = (c0 - DOME) / np.linalg.norm(c0 - DOME)
    m = np.stack([np.cross(V(0, 1, 0), n0), np.cross(n0, np.cross(V(0, 1, 0), n0)), n0], 1)
    m = m / np.linalg.norm(m, axis=0)
    for t in (18, -40):
        planks.append(box(c0 + n0 * (.018 if t > 0 else .034), (.115, .026, .009), .004, m @ rot(z=t)))
    nails = [sphere(c0 + n0 * (.029 if t > 0 else .045) + m @ rot(z=t) @ V(x, 0, 0), .0085) for t in (18, -40) for x in (-.095, .095)]

    for i, field in enumerate(states):
        part = lambda name, material, shape, color, **kw: (c.add("Shell%d%s" % (i, name), material, shape, "shell", color, solid=False, around=field, **kw), c.groups.setdefault("Shell%d" % i, []).append("Shell%d%s" % (i, name)))
        part("Husk", "Husk", field, paint(field), step=.0062, triangles=(9000, 13000, 16000)[i], reach=.05)
        part("Band", "Iron", iron if i < 2 else broken, "#77707c", step=.0052, triangles=4200, shade=.45)
        part("Barnacles", "Barnacle", union(*(barnacles if i < 2 else barnacles[4:11])), "#e9dcc4", step=.0042, triangles=3000, shade=.5)
        part("Star", "Barnacle", star, "#f08a3c", step=.0042, triangles=900, shade=.5)
        if i < 2:
            part("Planks", "Plank", union(*planks), "#b98a55", step=.0045, triangles=700, shade=.5)
            part("Nails", "Iron", union(*nails), "#77707c", step=.0035, triangles=400, shade=.6)
    c.groups["Shell"] = ["Shell0", "Shell1", "Shell2"]


# --- the crab himself -----------------------------------------------------------------------------
def build(out):
    c = Creature("BigPinch", "Big Pinch", JOINTS, 1.6, 4.0, {"claw_L": "ClawL", "claw_R": "ClawR"})
    red, deep, cream, pink = (rgb(k) for k in (RED, DEEP, CREAM, PINK))
    lip = lambda p: p[:, 1] - MOUTH_Y - CURVE * p[:, 0] ** 2

    trunk = smooth(.06, ellipsoid((0, .200, .070), (.262, .118, .235)), ellipsoid((0, .175, .235), (.205, .098, .125)), both(ellipsoid((.150, .185, .245), (.070, .058, .070))))
    grin = lambda p: np.maximum(np.maximum(np.abs(lip(p)) - .005 * ramp(MOUTH_W, MOUTH_W * .8, np.abs(p[:, 0])) - .0003, np.abs(p[:, 0]) - MOUTH_W), .16 - p[:, 2]) * .8
    warts = [ellipsoid((x, y, z), (.013, .010, .013)) for x, y, z in ((.13, .286, .19), (.165, .270, .17), (.10, .305, .16), (-.12, .292, .18), (-.17, .268, .16), (-.09, .305, .15))]
    body = cut(smooth(.010, trunk, *warts), grin, k=.007)

    def face(p):
        w = c.on("flesh")(p)
        x, y = np.abs(p[:, 0]), lip(p)
        j = (ramp(.13, .20, p[:, 2]) * ramp(MOUTH_W * 1.12, MOUTH_W * .86, x) * ramp(.002, -.002, y))[:, None]
        return w * (1 - j) + c.on("jaw")(p) * j

    def paint(p, n):
        tone = mix(np.tile(red, (len(p), 1)), deep, ramp(.27, .32, p[:, 1]) * .5 + ramp(.0, -.15, p[:, 2]) * .4)
        tone = mix(tone, cream, ramp(.004, -.012, lip(p)) * ramp(.10, .18, p[:, 2]) * ramp(.19, .15, np.abs(p[:, 0])))
        tone = mix(tone, cream, ramp(-.2, -.7, n[:, 1]))
        return mix(tone, deep, ramp(.016, .004, np.abs(lip(p))) * ramp(MOUTH_W * 1.05, MOUTH_W * .9, np.abs(p[:, 0])) * (p[:, 2] > .15))
    c.add("Body", "Chitin", body, face, paint, .0050, 6500)
    c.add("Mouth", "Mouth", intersect(ellipsoid((0, .175, .235), (.150, .062, .105)), inflate(trunk, -.010)), "flesh", "#4a1016", .006, 700, .6, solid=False)
    c.add("Tongue", "Tongue", ellipsoid((0, .140, .255), (.070, .016, .080)), "jaw", "#d8606a", .005, 400, .7, solid=False)
    at = lambda x, off: (x, MOUTH_Y + CURVE * x * x + off, .352 - 1.6 * x * x)
    c.add("Teeth", "Teeth", union(*[box(at(x, .012), (.0155, .017, .006), .005, rot(y=np.degrees(np.arctan(3.2 * x)))) for x in (-.095, -.058, .022, .058, .095)]), "flesh", "#f7efd9", .0035, 900, .7, solid=False)
    c.add("GoldTooth", "Metal", box(at(-.020, .014), (.0165, .020, .007), .005), "flesh", "#e8b23c", .0032, 250, .7, solid=False)
    c.add("LowTeeth", "Teeth", union(*[box(at(x, -.012), (.0135, .014, .005), .004) for x in (-.040, .001, .042)]), "jaw", "#f7efd9", .0033, 500, .7, solid=False)

    # eyes on stalks
    c.eye(EYE, EYE_R, textures.eye(256, (.98, .80, .22), (.80, .36, .05), .92, .80, (.98, .95, .86)), lid_color=DEEP, material="Chitin")
    c.add("Stalk_L", "Chitin", path([(.068, .262, .275), (.074, .315, .300), (.088, .372, .326)], [.034, .026, .032]), "stalk_L", lambda p, n: mix(np.tile(red, (len(p), 1)), deep, ramp(.30, .37, p[:, 1])), .0040, 700)
    c.add("Brow_L", "Chitin", path([(.040, .462, .372), (.088, .488, .372), (.140, .478, .345)], [.012, .019, .008]), "brow_L", "#3d1a1c", .0036, 450, .7, solid=False)

    # the soft end of a hermit crab, and what he hides in his shell
    curve = spline([(0, .215, -.060), (0, .235, -.150), (0, .285, -.245), (0, .365, -.290), (0, .420, -.255)], 6)
    fat = [.115, .118, .116, .108, .100, .092, .086, .080, .075, .070, .066, .062, .058, .054, .050, .046, .042, .038, .034, .030, .026, .022, .019, .016, .014]
    soft = path([tuple(q) for q in curve], fat[:len(curve)])
    along = c.along(["flesh", "soft1", "soft2", "soft3"], .045)
    rolls = lambda p: soft(p) + .0045 * np.cos((p[:, 2] - p[:, 1] * .9) * 110)
    c.add("Soft", "Skin", rolls, along, lambda p, n: mix(np.tile(pink, (len(p), 1)), rgb("#f7c4b4"), ramp(-.1, .8, n[:, 1])), .0050, 2600, .45, reach=.04)
    a_, b_ = V(0, .222, -.085), V(0, .275, -.232)
    d_ = (b_ - a_) / np.linalg.norm(b_ - a_)
    shorts = rounded(.004, lambda p: np.abs(soft(p) - .010) - .0065, lambda p: -(p - a_) @ d_, lambda p: (p - b_) @ d_)
    c.add("Shorts", "Shorts", shorts, along, "#ffffff", .0048, 2600, .5, solid=False, reach=.04, uv=lambda p: np.stack([np.arctan2(np.abs(p[:, 0]), p[:, 1] - .23) * 1.6, (p - a_) @ d_ * 13], 1))
    c.add("ShortsBand", "Cloth", rounded(.003, lambda p: np.abs(soft(p) - .012) - .0085, lambda p: np.abs((p - a_) @ d_ - .006) - .011), along, "#d8334a", .0042, 900, .6, solid=False)
    knot = ellipsoid((0, .100, .352), (.016, .018, .014))
    wing = lambda m: smooth(.008, cone((m * .008, .100, .350), (m * .070, .122, .338), .008, .016), cone((m * .008, .100, .350), (m * .070, .078, .336), .008, .016), cone((m * .070, .122, .338), (m * .070, .078, .336), .016, .016))
    c.add("BowTie", "Cloth", union(knot, wing(1), wing(-1)), "tie", "#2c7fb8", .0036, 1500, .6, solid=False)

    # claws
    elbow, wrist = c.pos["fore_L"], c.pos["claw_L"]
    upper = smooth(.02, cone(c.pos["arm_L"] - (.02, 0, 0), elbow, .048, .040))
    fore = smooth(.02, cone(elbow, wrist, .044, .040), ellipsoid(elbow, (.050, .048, .050)))
    tint = lambda p, n: mix(np.tile(red, (len(p), 1)), deep, ramp(.2, .9, n[:, 1]) * .45)
    c.add("Arm_L", "Chitin", upper, "arm_L", tint, .0045, 700)
    c.add("Fore_L", "Chitin", fore, "fore_L", tint, .0045, 900)
    w = wrist
    palm = smooth(.03, ellipsoid(w + (0, 0, .015), (.045, .045, .045)), ellipsoid(w + (.008, .010, .115), (.092, .078, .110)))
    top = path([tuple(q) for q in spline([w + (.030, .040, .175), w + (.044, .062, .255), w + (.022, .052, .335), w + (-.012, .018, .375)], 5)], list(np.linspace(.052, .012, 16)))
    knobs = [ellipsoid(w + q, (.016, .014, .016)) for q in ((.030, .084, .085), (.055, .070, .125), (.005, .088, .130), (.045, .080, .175), (.082, .030, .140))]
    bite = [ellipsoid(w + q, (.012, .012, .012)) for q in ((.044, .026, .235), (.034, .032, .275), (.018, .028, .315))]
    pale = lambda q, tone, z: mix(tone, cream, ramp(z, z + .06, q[:, 2]))
    c.add("Claw_L", "Chitin", smooth(.012, palm, top, *knobs, *bite), "claw_L", lambda p, n: pale(p, mix(tint(p, n), cream, ramp(-.1, -.7, n[:, 1]) * .8), w[2] + .285), .0052, 3200)
    h = c.pos["pincer_L"]
    low = path([tuple(q) for q in spline([h + (.012, -.010, .040), h + (.018, -.045, .110), h + (.006, -.048, .190), h + (-.012, -.022, .245)], 5)], list(np.linspace(.044, .010, 16)))
    c.add("Pincer_L", "Chitin", smooth(.010, low, *[ellipsoid(h + q, (.011, .011, .011)) for q in ((.014, -.026, .140), (.006, -.030, .185))]), "pincer_L", lambda p, n: pale(p, tint(p, n), h[2] + .170), .0048, 1500)

    # legs
    for i, z in enumerate(LEG_Z):
        a, b, e = c.pos["hip%d_L" % i], c.pos["knee%d_L" % i], V(*FOOT[i])
        c.add("Thigh%d_L" % i, "Chitin", smooth(.015, cone(a - (.03, .01, 0), b, .040, .036), ellipsoid(b, (.041, .038, .041))), "hip%d_L" % i, tint, .0046, 700)
        c.add("Shin%d_L" % i, "Chitin", smooth(.012, cone(b, b * .45 + e * .55, .036, .030), cone(b * .45 + e * .55, e + (0, .008, 0), .028, .009)), "knee%d_L" % i, lambda p, n: mix(tint(p, n), rgb("#3d1a1c"), ramp(.09, .03, p[:, 1])), .0046, 700)
        c.limb("hip%d" % i, "knee%d" % i, "foot%d" % i, (.25, 1, 0), FOOT[i])
    c.limb("arm", "fore", "claw", (1, .15, -.35))

    shells(c)
    c.extra["Shorts"] = dict(color="../Textures/hearts_color.png")
    clips(c)
    return c.write("BigPinch", out)


# --- movement ------------------------------------------------------------------------------------
def clips(c):
    feet = {"foot%d_S_w" % i: 1 for i in range(3)}
    # he is a fiddler crab: the right claw is the big one
    stand = sides(**feet, claw_R_k=.28, claw_S_p=4, claw_S_Y=-.015, lid_S_p=-34, lidLow_S_p=26, brow_S_r=8, stalk_S_r=-4, pincer_S_p=8)

    def pose(*parts, **kw):
        p = dict(stand)
        for q in parts:
            p.update(q)
        p.update(sides(**kw))
        return p

    def at_feet(f):
        """f(leg 0..2, side +1 or -1) -> offsets of a foot."""
        return {"foot%d_%s_%s" % (i, s, k): v for i in range(3) for s, m in (("L", 1), ("R", -1)) for k, v in f(i, m).items()}

    def blink(t, *at):
        return max([max(0, 1 - abs(t - a) / .10) for a in at])

    def idle(t):
        u = t / 3.2
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        snap = lambda o: 26 * max(0, sin(2 * pi * (u * 2 + o))) ** 3
        return pose(at_feet(lambda i, m: dict(Y=.022 * max(0, sin(2 * pi * (u * 4 - i * .22))) ** 2 * (m > 0) * (u > .5))), body_Y=.008 * b, body_X=.010 * a, body_r=-1.5 * a, flesh_q=.025 * b, shell_p=.8 * b, shell_r=1.0 * a, claw_L_Y=.012 * b, claw_R_Y=-.012 * b, claw_L_p=2 + 5 * a, claw_R_p=2 - 5 * a,
                    pincer_L_p=6 + snap(0), pincer_R_p=6 + snap(.4), stalk_L_r=-5 + 5 * a, stalk_R_r=-5 - 5 * a, stalk_S_p=4 * b, eye_S_y=22 * np.tanh(3 * sin(2 * pi * u + .7)), lid_S_p=-34 + 60 * blink(t, .7, 2.4), jaw_p=3 + 2 * b, tie_r=4 * a)
    c.clip("Idle", (3.2, idle), True)

    def walk(t, length=.70, step=.17, lift=.055):
        """Sideways towards his left. A foot is on the ground for half of the time."""
        u = t / length

        def foot(i, m):
            v = (u + i * .33 + (.5 if m < 0 else 0)) % 1
            x = step * (.5 - v / .5) if v < .5 else step * (-.5 + ramp(0, 1, (v - .5) / .5))
            return dict(X=x * m, Y=0 if v < .5 else lift * sin(pi * (v - .5) / .5))
        b = sin(4 * pi * u)
        return pose(at_feet(foot), body_Y=.012 * b, body_r=-5 + 2 * sin(2 * pi * u), shell_r=2.5 * sin(4 * pi * u - .8), flesh_q=.03 * b, claw_S_Y=.05 + .012 * sin(4 * pi * u - .6), claw_S_Z=-.03, claw_S_p=-14, pincer_S_p=14 + 10 * b, eye_S_y=0, eye_L_y=24, eye_R_y=-0 + 24, stalk_L_r=-10, stalk_R_r=4, tie_r=8 * sin(4 * pi * u - 1), brow_S_r=14)
    c.clip("Walk", (.70, walk), True)

    # wrist places for the claws in front of the face: crossed a little, big one outside
    guard_ = dict(claw_S_w=0, body_Y=-.030, body_p=-5, claw_L_X=-.225, claw_L_Y=.040, claw_L_Z=.090, claw_L_p=-72, claw_L_y=-14, claw_R_X=-.215, claw_R_Y=.000, claw_R_Z=.140, claw_R_p=-74, claw_R_y=-16, pincer_S_p=2, lid_S_p=-16, lidLow_S_p=10, brow_S_r=20, stalk_S_p=8, stalk_S_r=6)
    c.clip("Guard", (1.4, lambda t: pose(**dict(guard_, body_Y=-.030 + .006 * sin(2 * pi * t / 1.4), claw_L_Y=.040 + .008 * sin(2 * pi * t / 1.4 + .5), claw_R_Y=.0 + .008 * sin(2 * pi * t / 1.4 + 1.2), eye_S_y=10 * sin(2 * pi * t / 1.4)))), True)

    lifted = pose(body_p=-14, body_y=-16, body_Y=.030, body_Z=-.030, flesh_q=-.05, claw_R_X=.02, claw_R_Y=.330, claw_R_Z=-.100, claw_R_p=-88, pincer_R_p=30, claw_L_X=.05, claw_L_Y=-.03, claw_L_Z=.02, jaw_p=22, lid_S_p=-46, brow_S_r=24, stalk_S_p=-14, shell_p=-3)
    struck = pose(body_p=17, body_y=12, body_Y=-.050, body_Z=.055, flesh_q=.08, claw_R_w=1, claw_R_X=-.12, claw_R_Y=-.030, claw_R_Z=.120, claw_R_p=34, claw_R_y=8, pincer_R_p=2, claw_L_X=.07, claw_L_Y=.08, claw_L_Z=-.08, claw_L_p=-20, jaw_p=10, lid_S_p=-20, brow_S_r=24, stalk_S_p=22, shell_p=5)
    stuck_ = dict(struck, **sides(claw_R_Y=-.070, body_p=12, body_Y=-.040, lid_S_p=-46, lidLow_S_p=34, brow_S_r=-14, jaw_p=6, stalk_S_p=12, shell_p=0))
    c.clip("Slam", keys((0, stand), (.42, lifted), (.62, dict(lifted, body_p=-18, claw_R_p=-98)), (.70, dict(lifted, body_p=0, claw_R_Y=.26, claw_R_Z=.10, claw_R_p=-40)), (.80, struck), (.88, dict(struck, claw_R_Y=-.075, flesh_q=.12, shell_p=9)), (1.05, dict(struck, claw_R_Y=-.070, shell_p=-2)), (1.5, stuck_)))

    def stuck(t):
        u = t / 1.2
        pull = max(0, sin(2 * pi * u)) ** .7
        wiggle = sin(t * 34) * pull
        return dict(stuck_, **pose_only(body_p=12 - 26 * pull, body_Z=.055 - .085 * pull, body_Y=-.040 + .035 * pull, body_y=12 - 8 * pull, body_r=2.5 * wiggle, claw_R_Y=-.070 + .008 * pull, claw_R_p=34 - 5 * pull, claw_R_r=4 * wiggle, lid_S_p=-46 + 50 * pull, lidLow_S_p=34 - 24 * pull, brow_S_r=-14 + 30 * pull, jaw_p=6 + 12 * pull,
                                       claw_L_X=.03, claw_L_Y=-.02 * pull + .03, claw_L_Z=.02 - .05 * pull, stalk_S_p=12 - 22 * pull, shell_p=-3 * pull, flesh_q=-.07 * pull, eye_R_p=20, eye_L_p=20, eye_L_y=-24, eye_R_y=-10))
    pose_only = sides
    c.clip("Stuck", (1.2, stuck), True)
    fling = pose(body_p=-30, body_Z=-.10, body_Y=.05, claw_R_Y=.30, claw_R_Z=-.10, claw_R_X=.06, claw_R_p=-100, claw_L_Y=.20, claw_L_X=.06, claw_L_p=-60, jaw_p=26, lid_S_p=-50, brow_S_r=-18, stalk_S_p=-24, shell_p=-6, flesh_q=-.08)
    c.clip("Free", keys((0, stuck(0)), (.10, dict(stuck(.3))), (.22, fling), (.36, dict(fling, body_p=-24)), (.55, pose(body_p=8, body_Y=-.045, flesh_q=.10, claw_S_Y=-.06, shell_p=6, lid_S_p=-14)), (.80, stand)))

    # On the tips of his legs, with room for somebody small under his belly. He can hear him, but not see him.
    def tall(t):
        u = t / 2.4
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        look = np.tanh(3 * sin(2 * pi * u))
        return pose(body_Y=.138 + .004 * b, body_y=6 * look, body_r=-2.5 * look, body_p=2, shell_r=1.5 * sin(2 * pi * u - .7), shell_p=1.0 * b, claw_S_X=.02, claw_L_Y=.17 + .02 * a, claw_R_Y=.15 - .02 * a, claw_S_Z=-.11, claw_L_p=-58 + 8 * a, claw_R_p=-54 - 8 * a, claw_S_y=8, pincer_S_p=14 + 10 * max(0, b),
                    stalk_S_p=20 + 6 * b, stalk_L_r=-6 + 10 * look, stalk_R_r=-6 - 10 * look, eye_S_p=20, eye_L_y=30 * look, eye_R_y=30 * look, lid_S_p=-44 + 56 * blink(t, .62, 1.85), lidLow_S_p=30, brow_L_r=8 - 14 * look, brow_R_r=8 + 14 * look, jaw_p=4 + 2 * b, tie_r=5 * a)
    c.clip("Tall", (2.4, tall), True)
    high = tall(0)

    def up(q, **kw):
        return dict(high, **{k: v for k, v in q.items() if not k.startswith(("body_", "hip", "knee", "foot"))}, **sides(**kw))
    above = up(lifted, body_Y=.150, body_p=-7, body_y=-12)
    down = up(struck, body_Y=.118, body_p=9, body_y=10, body_Z=.045)
    c.clip("TallSlam", keys((0, high), (.42, above), (.62, dict(above, body_p=-10, claw_R_p=-98)), (.70, dict(above, body_p=0, claw_R_Y=.26, claw_R_Z=.10, claw_R_p=-40)), (.80, down), (.88, dict(down, claw_R_Y=-.060, flesh_q=.10, shell_p=9)), (1.04, dict(down, claw_R_Y=-.045, shell_p=-2)), (1.24, up({}, body_p=-4, body_Y=.146, claw_R_Y=.20, claw_R_p=-70, shell_p=-3)), (1.5, high)))

    def dangle(i, m):
        return dict(X=-.10, Y=-.01 - .02 * i)
    giggle = dict(lid_S_p=-10, lidLow_S_p=0, brow_S_r=-12, brow_S_Y=.02, stalk_S_p=-8, eye_S_p=0, eye_S_y=0)
    fly = lambda k: up({}, **giggle, body_Y=.150, body_p=-4, body_y=0, body_r=5 * k, flesh_q=-.08 + .05 * k, claw_S_X=.03, claw_L_Y=.25 + .03 * k, claw_R_Y=.25 - .03 * k, claw_S_p=-86, pincer_S_p=20 + 10 * k, jaw_p=24 + 5 * k, shell_p=-5, tie_r=14 * k)
    c.clip("Hop", keys((0, high), (.07, up({}, **giggle, body_Y=.095, flesh_q=.10, claw_S_Y=.06, jaw_p=12, shell_p=4)), (.18, dict(fly(1), flesh_q=-.14)), (.30, dict(fly(-1), **at_feet(dangle))), (.42, dict(fly(1), **at_feet(dangle))), (.54, dict(fly(-1), **at_feet(dangle))), (.66, dict(fly(0), body_r=0)), (.72, up({}, **giggle, body_Y=.120, flesh_q=.10, jaw_p=14, shell_p=5)), (.80, high)))

    # the whole hut turns like a top, with the claws out
    def spin(t):
        u = t / .70
        w = sin(4 * pi * u)

        def foot(i, m):
            v = 2 * pi * (u * 3 + i * .33 + (.5 if m < 0 else 0))
            return dict(X=-.02, Y=.045 * max(0, sin(v)), Z=.0)
        p = pose(at_feet(foot), root_y=360 * u, body_Y=-.02 + .008 * w, body_r=3 * sin(2 * pi * u), body_p=3 * cos(2 * pi * u), claw_S_X=.090, claw_S_Y=.035, claw_S_Z=-.150, claw_L_y=66, claw_R_y=66, claw_S_p=0, claw_S_w=0, pincer_S_p=26, jaw_p=18, lid_S_p=-20, brow_S_r=24, stalk_S_r=-26, tie_r=20 * w)
        return p
    c.clip("Spin", (.70, spin), True)

    flat = pose(at_feet(lambda i, m: dict(X=.055, Z=(1 - i) * .03)), body_Y=-.090, body_p=5, flesh_q=.10, claw_S_X=.10, claw_L_Y=-.105, claw_R_Y=-.085, claw_S_Z=.03, claw_S_p=8, claw_S_y=20, claw_S_w=1, pincer_S_p=4, jaw_p=20, lid_S_p=-26, lidLow_S_p=14, brow_S_r=-16)

    def dizzy(t):
        u = t / 1.6
        a = 2 * pi * u
        p = dict(flat)
        p.update(sides(body_r=4 * sin(a), body_p=5 + 3 * cos(a), shell_r=-3 * sin(a - .6), shell_p=2 * cos(a - .6), jaw_p=18 + 5 * sin(2 * a), pincer_S_p=8 + 8 * sin(2 * a), tie_r=8 * sin(a)))
        for s, k in (("L", 0), ("R", pi)):
            p.update({"stalk_%s_r" % s: 16 * cos(a + k) - 4, "stalk_%s_p" % s: 16 * sin(a + k), "eye_%s_y" % s: 26 * cos(2 * a + k), "eye_%s_p" % s: 26 * sin(2 * a + k), "lid_%s_p" % s: -34 + 16 * (s == "R")})
        return p
    c.clip("Dizzy", (1.6, dizzy), True)
    c.clip("Hurt", keys((0, pose(lid_S_p=14)), (.07, pose(body_p=-14, body_Y=-.05, flesh_q=.20, lid_S_p=16, lidLow_S_p=0, jaw_p=26, stalk_S_p=-26, brow_S_r=-18, claw_S_Y=.10, claw_S_X=.05, claw_S_p=-50, pincer_S_p=30, shell_p=-8)), (.20, pose(body_p=6, body_Y=.02, flesh_q=-.08, lid_S_p=10, jaw_p=18, stalk_S_p=14, claw_S_Y=.05, claw_S_p=-20, shell_p=6)), (.34, pose(body_p=-3, shell_p=-3)), (.50, stand)))

    # --- without the shell: .36 of the size
    small = -.64
    shocked = pose(root_k=small, body_Y=.02, claw_S_Y=.10, claw_S_X=.03, claw_S_p=-60, lid_S_p=-54, lidLow_S_p=40, brow_S_r=-20, brow_S_Y=.02, jaw_p=26, stalk_S_r=-10, soft1_p=-10)
    cover = pose(root_k=small, body_Y=-.02, claw_S_X=-.10, claw_S_Y=-.02, claw_S_Z=-.03, claw_S_y=-50, lid_S_p=-50, brow_S_r=-20, jaw_p=6, stalk_S_r=6, eye_S_y=0, soft1_p=20, soft2_p=20)
    big = pose(body_Y=-.05, flesh_q=.10, lid_S_p=16, jaw_p=20, claw_S_Y=-.05)
    c.clip("LoseShell", keys((0, stand), (.10, big), (.26, dict(shocked, root_k=small - .08, root_Y=.10)), (.42, dict(shocked, root_k=small + .05)), (.55, shocked), (.95, dict(shocked, eye_L_y=-26, eye_R_y=-26, body_y=10)), (1.15, dict(shocked, eye_L_y=26, eye_R_y=26, body_y=-10)), (1.40, cover), (1.9, cover)))

    def flee(t):
        """Straight ahead, on the tips of his legs, claws in the air."""
        u = t / .40

        def foot(i, m):
            v = (u + i * .5 + (.5 if m < 0 else 0)) % 1
            z = .20 * (.5 - v / .5) if v < .5 else .20 * (-.5 + ramp(0, 1, (v - .5) / .5))
            return dict(Z=z, Y=0 if v < .5 else .09 * sin(pi * (v - .5) / .5), X=-.07)
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        p = pose(at_feet(foot), root_k=small, body_Y=.060 + .018 * b, body_p=10, body_r=7 * a, flesh_q=.05 * b, claw_S_X=-.03, claw_S_Z=-.10, claw_S_p=-92, claw_L_Y=.26 + .05 * a, claw_R_Y=.26 - .05 * a, claw_L_r=20 * a, claw_R_r=-20 * a, pincer_S_p=20 + 14 * b,
                 lid_S_p=-54, lidLow_S_p=40, brow_S_r=-20, jaw_p=26 + 5 * b, stalk_L_r=-12 + 8 * a, stalk_R_r=-12 - 8 * a, stalk_S_p=-12, soft1_y=14 * a, soft2_y=14 * sin(2 * pi * u - .8), soft3_y=14 * sin(2 * pi * u - 1.6), tie_r=16 * b)
        return p
    c.clip("Flee", (.40, flee), True)
    air = lambda y: at_feet(lambda i, m: dict(X=-.10, Y=y + .10, Z=0, w=0))
    back = pose(air(.0), root_k=small, body_p=0, body_r=180, body_Y=-.075, claw_S_w=0, claw_S_X=.06, claw_S_Y=.05, claw_S_p=-10, lid_S_p=16, lidLow_S_p=0, brow_S_r=-16, jaw_p=22, stalk_S_r=-10, stalk_S_p=78, soft1_p=-14)
    c.clip("Beaten", keys((0, dict(shocked, body_y=0)), (.12, pose(air(0), root_k=small, root_Y=.05, body_Y=.10, body_r=40, claw_S_Y=.16, claw_S_p=-80, lid_S_p=-54, lidLow_S_p=40, jaw_p=30, brow_S_r=-20)),
                          (.30, pose(air(0), root_k=small, root_Y=.09, body_Y=.14, body_r=130, claw_S_Y=.10, claw_S_X=.05, claw_S_p=-50, lid_S_p=-54, lidLow_S_p=40, jaw_p=30, brow_S_r=-20)),
                          (.46, back), (.54, dict(back, body_Y=-.02)), (.64, back), *[(.80 + .13 * i, dict(back, **at_feet(lambda k, m: dict(X=-.10 + .05 * (-1) ** (i + k), Y=.10, w=0)), body_r=180 + 4 * (-1) ** i)) for i in range(5)],
                          (1.55, dict(back, **at_feet(lambda k, m: dict(X=-.19, Y=.02, w=0)))), (1.9, dict(back, **at_feet(lambda k, m: dict(X=-.20, Y=.0, w=0))))))
