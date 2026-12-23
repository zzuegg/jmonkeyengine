"""The people of the harbor, the fair and the city: four simple shapes for crowds.

Each is one mesh with one material, so that a villager is one draw call, and a CrowdNode draws all of a shape with one.
Colors come from a small picture with a column for each kind of surface; another picture dresses the same villager
differently. The vertex colors only hold the shading of folds and corners.
"""
import numpy as np
from creature import *
from anim import keys
from shapes import lock, spline

sin, cos, pi = np.sin, np.cos, np.pi
MATERIALS["Villager"] = (.80, 0, None, 1)

# --- colors ---------------------------------------------------------------------------------------
BROWN, GINGER, GREY, FACE, DARK, LIGHT, SUN, SEA, WINE, PATTERN = range(10)
COLUMNS, HEIGHT = 16, 256                                # a column is 64 pixels wide, so that far mipmaps keep them apart
DRESSES = {
    #           brown      ginger     grey       face       dark       light      sun        sea        wine       two colors of the pattern
    "harbor": ("#6b4430", "#b8743c", "#8d867e", "#f0c9a0", "#2b2430", "#fbf3e2", "#f0b32c", "#2c5078", "#b0453b", ("#f4ead6", "#2f5d86")),
    "fair":   ("#7a4a2c", "#cf8440", "#a39a8e", "#f7d9b4", "#33222c", "#fff6e6", "#e8557a", "#23897f", "#7a3f98", ("#fff1d6", "#e0574a")),
    "city":   ("#4e3d3a", "#9a6a4a", "#79777b", "#dcb596", "#211d28", "#efe9e0", "#b98a3e", "#3d4562", "#5f6f4c", ("#c3c7c9", "#6d3a48")),
}


def picture(dress):
    *plain, (a, b) = DRESSES[dress]
    y = (np.arange(HEIGHT) + .5) / HEIGHT                # half a metre, and then again
    out = np.zeros((HEIGHT, COLUMNS * 64, 3))
    for i, color in enumerate(plain):
        out[:, i * 64:(i + 1) * 64] = rgb(color)
    band = np.clip(.5 + 6 * sin(2 * pi * y * 5), 0, 1)[:, None]
    out[:, PATTERN * 64:] = (rgb(a) * (1 - band) + rgb(b) * band)[:, None]
    return np.clip(out, 0, 1)


def write_pictures(folder):
    os.makedirs(folder, exist_ok=True)
    for d in DRESSES:
        textures.save(os.path.join(folder, "villagers_%s.png" % d), picture(d))


# --- shapes ---------------------------------------------------------------------------------------
LOOKS = {
    "VillagerSkipper": dict(title="Skipper", fur=GREY, coat=SUN, trim=SEA, shoes=DARK, hem=(.190, .235), waist=(.420, .262), chest=(.640, .170), neck=.705, head=(.865, .165, .160, .155), arm=(.135, .125), sleeve=(.062, .066), leg=(.105, .052), stride=.12),
    "VillagerLamplighter": dict(title="Lamplighter", fur=BROWN, coat=SEA, trim=SUN, shoes=DARK, hem=(.330, .185), waist=(.640, .122), chest=(.950, .128), neck=1.020, head=(1.170, .135, .155, .140), arm=(.215, .200), sleeve=(.046, .050), leg=(.075, .042), stride=.19),
    "VillagerGranny": dict(title="Granny", fur=GREY, coat=WINE, trim=SUN, shoes=DARK, hem=(.040, .285), waist=(.350, .190), chest=(.520, .165), neck=.580, head=(.725, .155, .150, .150), arm=(.120, .105), sleeve=(.054, .060), leg=(.095, .045), stride=.07),
    "VillagerKid": dict(title="Kid", fur=GINGER, coat=PATTERN, trim=SEA, shoes=SUN, hem=(.155, .125), waist=(.255, .142), chest=(.375, .100), neck=.415, head=(.560, .162, .155, .150), arm=(.085, .075), sleeve=(.040, .042), leg=(.062, .038), stride=.09)}


class Villager(Creature):
    """A creature that comes out as one mesh."""

    def __init__(self, name, title, joints, radius):
        super().__init__(name, title, joints, radius)
        self.pieces = []
        self.extra["Villager"] = dict(color="../Textures/villagers_harbor.png")

    def paint(self, name, column, shape, weights, triangles, step=.006, **kw):
        kw.setdefault("shade", .45)
        self.add(name, "Villager", shape, weights, "#ffffff", step, triangles, uv=lambda p: np.stack([np.full(len(p), (column + .5) / COLUMNS), p[:, 1] * 2], 1), box=((-.8, -.1, -.8), (.8, 1.8, .8)), **kw)

    def emit(self, name, material, v, t, n, uv, w, color, ao, fur=None, alpha=None):
        if name == self.name:
            return super().emit(name, material, v, t, n, uv, w, color, ao)
        self.pieces.append((v, t, n, uv, w, color, ao))

    def write_part(self, p, solid):
        super().write_part(p, solid)
        if p is self.parts[-1]:
            starts = np.cumsum([0] + [len(k[0]) for k in self.pieces])
            v, _, n, uv, w, color, ao = (np.concatenate(k) for k in zip(*self.pieces))
            self.emit(self.name, "Villager", v, np.concatenate([k[1] + s for k, s in zip(self.pieces, starts)]), n, uv, w, color, ao)


def front(shape, x, y):
    """How far forward a shape reaches at a place."""
    z = np.linspace(-.1, .5, 1201)
    inside = shape(np.stack([np.full(1201, x), np.full(1201, y), z], 1)) < 0
    return float(z[inside].max())


def build(name, out):
    k = LOOKS[name]
    (hem, r0), (waist, r1), (chest, r2), neck = k["hem"], k["waist"], k["chest"], k["neck"]
    hy, hx, hh, hz = k["head"]
    a1, a2 = k["arm"]
    s1, s2 = k["sleeve"]
    lx, lr = k["leg"]
    down = V(.44, -.90, .0) / np.hypot(.44, .90)
    shoulder = V(r2 * .82, chest, 0)
    elbow = shoulder + down * a1
    wrist = elbow + V(.25, -.95, .18) * a2
    eye = V(hx * .40, hy + .012, hz * .93)
    lips = hy - hh * .47
    mouth = V(0, lips, hz * 1.13)
    back = -(r0 * .55 + r1 * .45)
    seat = hem + (waist - hem) * .45
    c = Villager(name, k["title"], [
        ("root", None, (0, 0, 0)), ("body", "root", (0, seat, 0)), ("chest", "body", (0, waist, 0)), ("head", "chest", (0, neck, 0)),
        ("mouth", "head", mouth), ("eye_L", "head", eye), ("brow_L", "head", eye + V(.004, .050, 0)),
        ("arm_L", "chest", shoulder), ("fore_L", "arm_L", elbow), ("hand_L", "fore_L", wrist), ("foot_L", "root", (lx, .055, 0)),
        ("tail1", "body", (0, seat, back * .8)), ("tail2", "tail1", (0, seat + .02, back - .12)), ("tail3", "tail2", (0, seat + .13, back - .19))], round(r1, 2))

    trunk = c.blend("body", lambda p: ramp(seat, chest - .02, p[:, 1]), "chest")
    coat = smooth(.05, cone((0, hem - .02, 0), (0, waist, .010), r0, r1), cone((0, waist, .010), (0, chest - r2 * .25, 0), r1, r2), both(ellipsoid(shoulder - V(.02, .015, 0), (.055, .05, .055))))
    coat = cut(coat, below(hem), k=.010)
    c.paint("Coat", k["coat"], coat, trunk, 620, .009)
    if name != "VillagerGranny":
        c.paint("Hem", k["trim"], ring((0, hem + .010, 0), (0, 1, 0), r0 * .985, .014), "body", 200, .006)
    leg_top = hem + .07
    c.paint("Leg_L", DARK if name != "VillagerKid" else k["fur"], cone((lx, leg_top, 0), (lx, .07, 0), lr * 1.15, lr), c.blend("foot_L", lambda p: ramp(.06, max(leg_top - .02, .10), p[:, 1]), "body"), 90, .007)
    boot = lr / .045
    shoe = cut(smooth(.02, ellipsoid((lx + .004, .034, .035 * boot), (.047 * boot, .046, .080 * boot)), cone((lx, .05, 0), (lx, .100, 0), lr * 1.12, lr * 1.18)), below(0))
    c.paint("Shoe_L", k["shoes"], shoe, "foot_L", 160, .006)

    # arms: a sleeve, a cuff and a mitten of a hand
    arm = c.blend("chest", lambda p: ramp(-.030, .035, (p - shoulder) @ down), "arm_L", lambda p: ramp(-.035, .035, (p - elbow) @ down), "fore_L")
    along = (wrist - elbow) / np.linalg.norm(wrist - elbow)
    c.paint("Sleeve_L", k["coat"], path([tuple(shoulder), tuple(elbow), tuple(wrist - along * .015)], [s1, (s1 + s2) / 2, s2]), arm, 260, .006)
    c.paint("Cuff_L", k["trim"], ring(tuple(wrist - along * .010), tuple(along), s2 * .92, .012), "fore_L", 110, .005)
    hs = .75 + .25 * s1 / .05
    palm = wrist + along * .034 * hs
    c.paint("Hand_L", FACE, smooth(.010, ellipsoid(palm, (.026 * hs, .042 * hs, .036 * hs)), ellipsoid(palm + V(-.006, .006, .036) * hs, (.013 * hs, .024 * hs, .014 * hs))), "hand_L", 150, .005)

    # the head: fur, a pale heart of a face, round ears and a short muzzle
    m = V(0, hy, 0)
    skull = ellipsoid(m, (hx, hh, hz))
    tufts = both(union(*[lock((hx * .84, hy - hh * a, .02), (hx * 1.22, hy - hh * (a + .34), .0), .036) for a in (.12, .40, .66)]))
    c.paint("Head", k["fur"], skull if name == "VillagerGranny" else smooth(.016, skull, tufts), "head", 620, .006)
    if name != "VillagerGranny":                         # hers are under the hood
        ear = V(hx * 1.06, hy + .02, -.01)
        c.paint("Ear_L", k["fur"], ellipsoid(ear, (.036, .046, .020), rot(y=-24)), "head", 110, .005)
        c.paint("EarIn_L", FACE, ellipsoid(ear + V(-.003, -.002, .013), (.024, .033, .012), rot(y=-24)), "head", 70, .005, shade=.7)
    face = intersect(inflate(skull, .007), union(both(ellipsoid((hx * .38, hy + .022, hz), (hx * .40, hh * .44, .12))), ellipsoid((0, hy - hh * .42, hz), (hx * .56, hh * .46, .12))))
    muzzle = ellipsoid((0, hy - hh * .40, hz * .88), (hx * .46, hh * .34, hz * .32))
    c.paint("Face", FACE, smooth(.012, face, muzzle), "head", 420, .005, shade=.6)
    c.paint("Nose", DARK, ellipsoid((0, hy - hh * .20, hz * 1.17), (.021, .013, .012)), "head", 50, .004, shade=1)
    smile = lambda x: lips + 1.6 * x ** 2 / hx - .004
    head = smooth(.012, face, muzzle)
    c.paint("Smile", DARK, path([(x, smile(x), front(head, x, smile(x))) for x in np.linspace(-.30, .30, 9) * hx], [.0045] * 9), "head", 90, .003, shade=1, solid=False)
    # the open mouth hangs below the smile; the joint folds it up to nothing
    c.paint("Mouth", DARK, intersect(ellipsoid((0, lips, front(head, 0, lips - .015) - .006), (hx * .27, .050, .016)), lambda p: p[:, 1] - smile(p[:, 0])), "mouth", 90, .004, shade=1, solid=False)
    c.paint("Eye_L", DARK, ellipsoid(eye, (.0225, .030, .016)), "eye_L", 110, .004, shade=1, solid=False)
    c.paint("Glint_L", LIGHT, sphere(eye + V(0, .011, .0125), .0070), "eye_L", 30, .003, shade=1, solid=False)
    c.paint("Brow_L", k["fur"] if name != "VillagerSkipper" else LIGHT, ellipsoid(eye + V(.004, .050, .000), (.026, .0085, .010), rot(z=-8)), "brow_L", 50, .004, shade=.8, solid=False)
    tail = [(0, seat, back * .6), (0, seat - .01, back - .06), (0, seat + .04, back - .15), (0, seat + .13, back - .19), (0, seat + .21, back - .16)]
    c.paint("Tail", k["fur"], path([tuple(q) for q in spline(tail, 3)], np.linspace(.024, .019, 13)), c.blend("body", lambda p: ramp(back * .7, back - .04, p[:, 2]), "tail1", lambda p: ramp(back - .06, back - .17, p[:, 2]) * ramp(seat, seat + .05, p[:, 1]), "tail2", lambda p: ramp(seat + .08, seat + .16, p[:, 1]), "tail3"), 170, .006)

    top = hy + hh
    if name == "VillagerSkipper":
        beard = union(*[lock((x, hy - hh * .62, hz * .80), (x * 1.25, hy - hh * 1.35 + abs(x) * .9, hz * 1.05), .034) for x in np.linspace(-hx * .62, hx * .62, 7)])
        c.paint("Beard", LIGHT, smooth(.012, beard), "head", 300, .005, shade=.6)
        dome = cut(ellipsoid((0, hy + hh * .42, -.012), (hx * 1.09, hh * .92, hz * 1.12)), below(hy + hh * .44), k=.004)
        brim = intersect(ellipsoid((0, hy + hh * .50, -.055), (hx * 1.50, .034, hz * 1.75), rot(x=-14)), lambda p: skull(p) * -1 + .002)
        c.paint("Hat", SUN, smooth(.014, dome, brim), "head", 420, .006)
        c.paint("Buttons", DARK, union(*[sphere((0, y, front(coat, 0, y) + .003), .015) for y in (waist + .11, waist, waist - .11)]), trunk, 110, .004, shade=.8, solid=False)
    elif name == "VillagerLamplighter":
        c.paint("Scarf", PATTERN, smooth(.012, ring((0, neck - .004, .004), (0, 1, .12), .072, .030), cone((.050, neck - .02, .085), (.075, neck - .235, .135), .024, .030)), "chest", 300, .006)
        crown = cone((0, top - .045, -.008), (0, top + .110, -.022), hx * .86, hx * .80)
        crown = cut(crown, lambda p: top + .125 - p[:, 1], k=.012)
        c.paint("Hat", DARK, smooth(.010, crown, ring((0, top - .055, -.006), (0, 1, .06), hx * 1.04, .013), cylinder((0, top - .064, -.006), (0, top - .050, -.006), hx * 1.05, None, .005)), "head", 380, .006)
        c.paint("Band", SUN, ring((0, top - .026, -.008), (0, 1, 0), hx * .90, .012), "head", 120, .005)
        c.paint("Buttons", SUN, union(*[both(sphere((.036, y, front(coat, .036, y) + .003), .013)) for y in (waist + .16, waist + .06, waist - .04)]), trunk, 150, .004, shade=.8, solid=False)
    elif name == "VillagerGranny":
        shawl = intersect(inflate(coat, .016), lambda p: waist + .055 + .32 * np.abs(p[:, 0]) - p[:, 1])
        c.paint("Shawl", PATTERN, shawl, c.on("chest"), 640, .004)
        hood = cut(ellipsoid((0, hy + .008, -.022), (hx * 1.13, hh * 1.14, hz * 1.12)), ellipsoid((0, hy - .015, hz * .98), (hx * .98, hh * .98, hz * .78)), k=.008)
        c.paint("Hood", SEA, hood, "head", 520, .006)
        c.paint("Apron", LIGHT, intersect(inflate(coat, .007), box((0, (hem + waist) / 2 + .015, .20), (.115, (waist - hem) / 2 - .02, .20), .03)), trunk, 260, .007)
    else:
        cap = cut(ellipsoid((0, hy + hh * .40, -.008), (hx * 1.10, hh * .90, hz * 1.12)), below(hy + hh * .40), k=.004)
        c.paint("Hat", WINE, cap, "head", 260, .006)
        c.paint("Fold", LIGHT, ring((0, hy + hh * .44, -.008), (0, 1, 0), hx * 1.08, .020), "head", 220, .006)
        c.paint("Pompom", LIGHT, sphere((0, hy + hh * 1.38, -.010), .044), "head", 110, .006)
    clips(c, name, k)
    c.facts = dict(walkSpeed=round(2 * k["stride"] / (.56 * c.clips["Walk"][0][0]), 3))
    return c.write("Villagers", out)


# --- movement ------------------------------------------------------------------------------------
def clips(c, name, k):
    """The beats of Wave and Cheer last half a second, like those of the music at 120 beats per minute."""
    hem, stride = k["hem"][0], k["stride"]
    old, small, tall = (name == n for n in ("VillagerGranny", "VillagerKid", "VillagerLamplighter"))
    slow = 1.35 if old else .75 if small else 1.0
    calm = dict(mouth_h=.97)
    hang = 10 if name == "VillagerSkipper" else 6

    def pose(**kw):
        return dict(calm, **sides(**{**dict(arm_S_r=-hang * .3, arm_S_p=2, fore_S_p=-14, chest_p=8 if old else 0, head_p=-6 if old else 0), **kw}))

    blink = lambda t, *at: max(max(0, 1 - abs(t - a) / .10) for a in at)

    def idle(t):
        u = t / 4
        a, b = sin(2 * pi * u), sin(4 * pi * u)
        look = 24 * np.tanh(2.5 * sin(2 * pi * u + .7))
        p = pose(body_X=.012 * a, body_r=-2 * a, chest_r=3 * a, chest_q=.018 * b, head_y=look, head_r=3 * sin(2 * pi * u + 1.6), eye_S_h=.92 * blink(t, .7, 2.9), arm_S_p=2 + 3 * b, brow_S_Y=.006 * b)
        if old:                                          # hands folded in front of the apron
            p.update(sides(arm_S_p=-26 + 2 * b, arm_S_r=-6, fore_S_p=-44, fore_S_y=-56))
        elif name == "VillagerSkipper":                    # thumbs in the belt
            p.update(sides(arm_S_p=14 + 2 * b, arm_S_r=34, fore_S_r=-82, fore_S_p=-34))
        elif small:                                      # cannot stand still
            p.update(body_Y=.008 * abs(sin(8 * pi * u)), chest_y=12 * b, arm_L_r=10 + 10 * b, arm_R_r=10 - 10 * b)
        return p
    c.clip("Idle", (4.0, idle), True)

    length = .8 * slow if small else slow

    def walk(t):
        u = t / length
        a = 2 * pi * u
        p = pose(body_Y=.012 * cos(2 * a + .6) - .004, body_r=(9 if name == "VillagerSkipper" or old else 3) * sin(a), body_y=-6 * sin(a + pi / 2), body_p=3, chest_y=12 * sin(a + pi / 2), chest_r=-4 * sin(a), head_y=-6 * sin(a + pi / 2), eye_S_h=.92 * blink(t, length * .4),
                 chest_p=9 if old else 2, tail1_y=12 * sin(a), tail2_y=10 * sin(a - .7))
        for s, h in (("L", 0.0), ("R", .5)):
            f = (u + h) % 1
            # on the ground for 56% of the step, moving back evenly, so that the game can match its speed
            if f < .56:
                z, y, q = stride * (1 - 2 * f / .56), 0, -14 * max(0, 1 - f / .10) + 24 * max(0, (f - .44) / .12)
            else:
                g = (f - .56) / .44
                z, y, q = stride * (-cos(pi * g)), (.055 if not old else .025) * sin(pi * g), 24 * (1 - g) ** 2 * (1 if g < .9 else 1) - 14 * g ** 2
            p.update({"foot_%s_Z" % s: z, "foot_%s_Y" % s: y + .035 * abs(sin(np.radians(q))) * (k["leg"][1] / .045), "foot_%s_p" % s: q, "arm_%s_p" % s: (30 if not old else 14) * cos(2 * pi * f) - 2, "fore_%s_p" % s: -26 - 10 * cos(2 * pi * f + pi)})
        return p
    c.clip("Walk", (length, walk), True)

    def wave(t):
        a = 2 * pi * t                                   # one sweep of the hand a second, on the beat
        n = sin(2 * a)
        return pose(body_r=3 * sin(a), body_X=.008 * sin(a), chest_r=-7 - 2 * sin(a), chest_p=0, head_r=8 + 4 * sin(a), head_y=-8, head_p=-6, body_Y=.004 * n, mouth_h=.45, brow_S_Y=.010, eye_S_h=.92 * blink(t, 1.3),
                    arm_R_r=(122 if tall else 98) + 8 * sin(a), arm_R_p=-12, fore_R_p=-8, fore_R_r=24 * n, hand_R_r=16 * sin(2 * a - .7), arm_L_r=10)
    c.clip("Wave", (2.0, wave), True)

    def cheer(t):
        f = t / .5 % 1
        up = max(0, sin(2 * pi * (f - .22))) if f > .22 and f < .72 else 0
        dip = np.exp(-((f - .10) / .10) ** 2) + np.exp(-((f - .84) / .08) ** 2) + np.exp(-((f - 1.10) / .10) ** 2)
        a = 2 * pi * t
        h = (.10 if not old else .025) * (1.3 if small else 1)
        p = pose(root_Y=h * up, body_q=.12 * dip - .06 * up, body_Y=-.010 * dip, chest_p=-6 * up, head_p=-12 * up - 4, head_r=6 * sin(a), chest_r=5 * sin(a), mouth_h=.35 - .35 * up, brow_S_Y=.014, eye_S_h=.30 * up,
                 foot_S_p=26 * up, foot_S_X=.012, arm_S_p=-10)
        lift = 136 if tall else 88 if small else 106
        p.update(sides(arm_S_r=lift + 12 * up - 26 * dip, fore_S_r=14 - 20 * dip, fore_S_p=-10, hand_S_r=14 * up))
        if tall:                                         # one arm punches the air, the other holds the hat's place at the side
            p.update(arm_L_r=30 + 14 * up, fore_L_p=-60, fore_L_r=0)
        return p
    c.clip("Cheer", (1.0, cheer), True)

    # nods off where he stands: sits on the ground with the legs out, the chin on the chest
    sit = max(0, hem - .012)

    def sleep(t):
        a = 2 * pi * t / 4
        b = -cos(a)
        return pose(body_Y=-sit, body_p=-5, body_q=.05 + .015 * b, chest_q=-.030 * b, chest_p=16 - 4 * b, head_p=24 - 6 * b, head_r=9, eye_S_h=.93, brow_S_Y=-.006, mouth_h=.72 - .10 * b, foot_S_Z=(k["hem"][1] + .075 if not old else .25), foot_S_p=-62 if not old else -50,
                    foot_S_X=.03, foot_S_Y=.028, foot_S_y=12, arm_S_p=-16 + 2 * b, arm_S_r=4, fore_S_p=-34, fore_S_y=-30, tail1_p=-16 if not old else 0, tail1_y=30, tail2_y=40, tail3_y=30)
    c.clip("Sleep", (4.0, sleep), True)
    c.spring(["tail1", "tail2", "tail3"], 160, 9, .4)
