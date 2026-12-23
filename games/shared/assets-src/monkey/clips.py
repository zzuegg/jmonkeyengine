"""Every animation of the monkey, written as functions of time or as key poses. See anim.py for the parameters."""
import numpy as np
from anim import keys, ease

sin, cos, pi = np.sin, np.cos, np.pi


def both(**kw):
    """aS_=..., expands S to L and R."""
    out = {}
    for k, v in kw.items():
        if "S" in k:
            out[k.replace("S", "L")] = v
            out[k.replace("S", "R")] = v
        else:
            out[k] = v
    return out


def blink(t, *at):
    return max([max(0, 1 - abs(t - a) / .09) for a in at] + [0])


def loop(length, f):
    return length, lambda t: f((t / length) % 1.0, t)


def idle(u, t):
    b = sin(2 * pi * u * 2)
    sway = sin(2 * pi * u)
    return both(hy=-.028 + .006 * b, hx=.010 * sway, hr=-1.5 * sway, sp=4 - 2.0 * b, sr=2.0 * sway, np=-3 + 1.2 * b,
                nw=9 * sin(2 * pi * u + .6), nr=2.5 * sway, aSo=20 + 2.5 * b, aSs=4 + 2 * b, aSe=34 + 3 * b, aSt=20, fS=.42,
                shS=1.5 * b, lSx=.022, lid=max(.16, blink(t, .9, 2.8, 3.02)), low=.25, brow=.35 + .1 * b, jaw=0,
                tph=u, twa=9, twp=4, tc=2, scarf=2 * b, ear=3 * sin(2 * pi * u * 3) * (u > .6), ew=6 * sin(2 * pi * u + .9))


def stride(u, front, back, stance, lift, kick, strike=-12, off=42):
    """One foot over a step cycle: (z, y, pitch, toe)."""
    if u < stance:
        s = u / stance
        p = strike * (1 - ease(min(s / .25, 1))) + off * ease(max(0, (s - .55) / .45))
        roll = max(0, p)
        return front + (back - front) * s, .085 * sin(np.radians(roll)), p, -roll * .8
    s = (u - stance) / (1 - stance)
    e = ease(s)
    z = back + (front - back) * e
    y = lift * sin(pi * min(1, s ** .72)) + kick * sin(pi * s) * (1 - s) + .085 * sin(np.radians(off)) * (1 - s) ** 3
    p = off + 28 * sin(pi * min(1, s * 1.7)) if s < .3 else (off + 28) * (1 - ease((s - .3) / .7)) + strike * ease((s - .3) / .7)
    return z, y, p, -off * .8 * (1 - min(1, s * 4))


def walk(u, t):
    p = {}
    for s, o in (("L", 0), ("R", .5)):
        z, y, a, toe = stride((u + o) % 1, .125, -.135, .60, .045, .02)
        p.update({"l%sz" % s: z, "l%sy" % s: y, "l%sp" % s: a, "l%st" % s: toe, "l%sx" % s: -.012})
    w = cos(2 * pi * u)                                  # +1 when the left foot is forward
    p.update(hy=-.026 - .013 * cos(4 * pi * u), hx=.014 * sin(2 * pi * u), hw=-7 * w, hr=-4 * sin(2 * pi * u), hp=3,
             sp=4, sw=13 * w, sr=4 * sin(2 * pi * u), nw=-6 * w, nr=-1.5 * sin(2 * pi * u), np=-3 + 2 * cos(4 * pi * u),
             aLs=-30 * w + 4, aRs=30 * w + 4, aLe=30 - 12 * w, aRe=30 + 12 * w, aLo=15, aRo=15, aLt=12, aRt=12,
             tph=u, twa=11, twp=5, tc=1, brow=.45, jaw=2, scarf=-8 + 4 * cos(4 * pi * u), low=.15)
    return p


def run(u, t, lean=1.0):
    p = {}
    for s, o in (("L", 0), ("R", .5)):
        z, y, a, toe = stride((u + o) % 1, .205, -.245, .36, .075, .17, -8, 48)
        p.update({"l%sz" % s: z, "l%sy" % s: y, "l%sp" % s: a, "l%st" % s: toe, "l%sx" % s: -.030, "l%sk" % s: 4})
    w = cos(2 * pi * (u - .02))
    bounce = cos(4 * pi * (u - .18))
    p.update(hy=-.040 - .034 * bounce, hz=.0, hp=13 * lean, hw=-13 * w, hr=-4 * sin(2 * pi * u),
             sp=13 * lean + 3 * bounce, sw=25 * w, sr=3 * sin(2 * pi * u), np=-19 * lean - 3 * bounce, nw=-11 * w,
             aLs=-58 * w - 4, aRs=58 * w - 4, aLe=82 - 18 * w, aRe=82 + 18 * w, aLo=17, aRo=17, aLt=26, aRt=26, fL=.75, fR=.75,
             tp=-8, tph=u, twa=9, twp=7 , tc=-7, brow=.55, ba=6, jaw=7, scarf=-42 + 9 * sin(4 * pi * u), ear=-14, low=.2)
    return p


def fall(u, t):
    a = sin(2 * pi * u)
    return both(air=1, hy=.0, hp=6, sp=6, np=12, aSo=88 + 14 * a, aSs=22 * cos(2 * pi * u), aSe=28, fS=.05, shS=8,
                lLy=.075, lLz=.085 + .03 * a, lLp=25, lRy=.045, lRz=-.10 - .03 * a, lRp=40, brow=.95, jaw=12, low=0,
                tp=-20, tc=-6, twp=6, tph=u, scarf=-95 + 8 * sin(4 * pi * u), ear=10)


def crouch(u, t):
    b = sin(2 * pi * u)
    return both(hy=-.165 + .005 * b, hz=-.035, hp=26, sp=26, np=-44, lSx=.045, lSk=28, lSw=18, aSs=48, aSo=22, aSe=22, fS=.45,
                tp=-12, tc=4, twa=8, tph=u, brow=.2, ba=5, lid=blink(t, .8), low=.2)


def wall_slide(u, t):
    b = sin(2 * pi * u * 2)
    # facing away from the wall, which is at the back
    return both(air=1, hp=-6, sp=-8, np=6, nw=14, aLs=-18, aLo=74, aLe=40, aLt=-60, aRs=150, aRo=26, aRe=22, fS=.1,
                lLy=.13, lLz=-.02, lLp=-20 + 2 * b, lRy=.045, lRz=-.04, lRp=-10, brow=.7, jaw=5, scarf=-40 + 8 * b, tp=-25, tc=-4,
                twa=5, tph=u)


def climb(u, t):
    """On a vine in front of the chest: arms and legs alternate. He leans back so that the vine clears his face."""
    w = sin(2 * pi * u)
    p = dict(air=1, grip=1, hy=.012 * cos(4 * pi * u), hz=-.045, hp=-10, hr=4 * w, sp=-12, sr=-7 * w, sw=8 * w, np=2, nw=-6 * w,
             shL=16 + 12 * w, shR=16 - 12 * w, fL=.9, fR=.9,
             lLy=.13 - .055 * w, lRy=.13 + .055 * w, lLz=.150, lRz=.150, lLx=-.065, lRx=-.065, lLk=46, lRk=46, lLp=20, lRp=20,
             lLw=-18, lRw=-18, tp=8, tc=9, twa=7, tph=u, brow=.5, jaw=3, scarf=-6 * w)
    for s, o in (("L", .25), ("R", .75)):
        v = (u + o) % 1
        if v < .62:                                    # holds on while the body rises
            y, out = .56 - .76 * ease(v / .62) ** .9, 0
        else:                                          # reaches up again, around the face
            k = (v - .62) / .38
            y, out = -.20 + .76 * ease(k), sin(pi * k)
        p.update({"g%sy" % s: y, "g%sx" % s: .10 * out, "f" + s: .9 - .7 * out})
    return p


def climb_idle(u, t):
    p = climb(.12, 0)
    b = sin(2 * pi * u)
    p.update(hy=.004 * b, nw=28 * b, np=-2, tph=u, twa=12, lid=blink(t, .7), gLx=0, gRx=0, fL=.9, fR=.9, gLy=.34, gRy=-.10)
    return p


def swing(u, t):
    """Hanging from a vine that swings; the game rotates the whole body."""
    b = sin(2 * pi * u)
    return both(air=1, hp=-8, sp=-6, np=-4, aSs=160, aSo=38, aSe=10, aSt=20, fS=.95, shS=26, lLz=.10 + .03 * b, lLy=.075, lLp=35,
                lRz=.02 - .03 * b, lRy=.02, lRp=45, lSx=-.03, tp=4, tc=7, twa=10, tph=u, brow=.8, jaw=10, scarf=-30 + 8 * b)


def swim(u, t):
    k = sin(2 * pi * u)
    a = .5 - .5 * cos(2 * pi * u)
    return both(air=1, hy=-.02 + .015 * k, hp=66, sp=6, np=-48, aSs=172 - 150 * a, aSo=8 + 75 * sin(pi * a), aSe=18 + 40 * a * (1 - a) * 4,
                fS=.12, lLz=.05 + .10 * sin(4 * pi * u), lRz=.05 - .10 * sin(4 * pi * u), lSy=.03, lSp=55, tp=-26, tc=-7, twp=10, twa=8,
                tph=u, brow=.6, jaw=6 * (1 - a), scarf=-34 + 8 * k)


def carry(p):
    p = dict(p)
    p.update(both(aSs=158, aSo=40, aSe=14, aSt=24, fS=.2, shS=24))
    return p


def carry_loop(u, t):
    """Something flat on both hands, above the hair. Meant for the arms and the chest only, over any other clip."""
    b = sin(2 * pi * u)
    return both(hy=-.010, sp=-3, np=-2, aSs=171 + 1.2 * b, aSo=48, aSe=3, aSt=10, fS=.02, shS=40, hSz=-8, lSx=.022, brow=.5, low=.2, jaw=3, tc=2, tph=u, twa=6)


def ride(u, t):
    """Sideways on a sliding shell, like on a board: the left foot leads and the arms keep the balance."""
    a, b = sin(2 * pi * u), sin(4 * pi * u + .7)
    return both(hy=-.105 + .014 * b, hx=.012 * a, hw=-68, hp=8, hr=4 * a, sp=14 - 3 * b, sw=20 + 6 * a, sr=-7 * a, np=-10, nw=38 - 4 * a, nr=3 * a, lSk=14, brow=.75, jaw=12, low=.5,
                fS=.05, tp=-8, tph=u, twa=14, twp=6, scarf=-44 + 9 * b, ear=-8) | dict(
        lLx=-.075, lRx=-.075, lLz=.145, lRz=-.145, lLw=-20, lRw=52, aLs=22 + 12 * a, aRs=-10 - 10 * a, aLo=84 - 16 * a, aRo=80 + 16 * a, aLe=22, aRe=34, aLt=-20, aRt=-20)


# --- key poses --------------------------------------------------------------------------------------
stand = both(hy=-.028, sp=4, np=-3, aSo=20, aSs=4, aSe=34, aSt=20, fS=.42, lSx=.022, low=.12, brow=.35, tc=2)
launch = both(air=1, hp=4, sp=-6, np=-12, lLy=.13, lLz=.12, lLp=20, lRy=-.02, lRz=-.09, lRp=62, brow=.8, jaw=14, tp=-10, tc=-5, scarf=30,
              fS=.9)
tuck = both(air=1, sp=46, np=26, aSs=62, aSo=6, aSe=92, aSt=30, fS=.8, lSy=.225, lSz=.17, lSp=25, lSx=-.01, tp=30, tc=16, lid=.5, brow=.1)
squash = both(hy=-.115, hz=-.02, hp=18, sp=20, np=-24, lSx=.035, lSk=22, aSs=-34, aSo=34, aSe=24, fS=.3, brow=.2, lid=.35, tp=-10, scarf=14)
arms_wide = both(aSs=10, aSo=96, aSe=14, fS=.05, shS=8)

jump1 = keys((0, dict(launch, aLs=-40, aRs=60, aLe=50, aRe=50)), (.12, dict(launch, aLs=-55, aRs=172, aLe=40, aRe=16, aRo=8)),
             (.45, dict(launch, aLs=-30, aRs=150, aLe=40, aRe=24, aRo=14, lRz=-.06, lLy=.10)))
jump2 = keys((0, dict(launch, aLs=60, aRs=60, aLe=70, aRe=70)), (.12, dict(launch, aLs=174, aRs=174, aLo=22, aRo=22, aLe=12, aRe=12, hp=-6)),
             (.50, dict(launch, aLs=120, aRs=120, aLo=62, aRo=62, aLe=20, aRe=20, lLz=.06, lLy=.09, lRz=.03, lRy=.07)))
flip = keys((0, dict(launch, aLs=150, aRs=150, hp=0)), (.14, dict(launch, aLs=174, aRs=174, hp=-10)), (.30, dict(tuck, hp=70)),
            (.72, dict(tuck, hp=640)), (.92, dict(launch, **arms_wide, hp=726, np=4)), (1.1, dict(launch, **arms_wide, hp=724, np=6)))
backflip = keys((0, dict(launch, aLs=60, aRs=60, hp=10)), (.13, dict(launch, aLs=178, aRs=178, hp=-24, sp=-24, np=-30)),
                (.34, dict(tuck, hp=-130)), (.62, dict(tuck, hp=-300)), (.84, dict(launch, **arms_wide, hp=-354)), (1.0, dict(launch, **arms_wide, hp=-356)))
long_jump = keys((0, dict(launch, hp=30, aLs=-40, aRs=-40)),
                 (.16, both(air=1, hp=58, sp=-4, np=-46, aSs=160, aSo=22, aSe=10, fS=.1, lSz=-.03, lSy=-.01, lSp=65, brow=.8, jaw=12, tp=-24, tc=-6, scarf=-50)),
                 (.7, both(air=1, hp=66, sp=2, np=-50, aSs=170, aSo=30, aSe=12, fS=.1, lSz=.02, lSy=.03, lSp=60, brow=.8, jaw=9, tp=-24, tc=-6, scarf=-60)))
dive = keys((0, dict(launch, hp=40)), (.14, both(air=1, hp=84, sp=-10, np=-58, aSs=176, aSo=10, aSe=6, fS=.05, lSp=70, lSy=.0, jaw=16, brow=.9, tp=-20, scarf=-60)),
            (.5, both(air=1, hp=92, sp=-12, np=-60, aSs=176, aSo=14, aSe=6, fS=.05, lSp=70, lSy=.02, jaw=12, brow=.9, tp=-20, scarf=-65)))
land = keys((0, dict(squash, hy=-.09)), (.07, squash), (.30, stand))
hard_land = keys((0, squash), (.07, dict(squash, hy=-.18, hp=34, sp=34, aLs=50, aRs=50, aLo=30, aRo=30, lid=1, jaw=10)),
                 (.30, dict(squash, hy=-.17, hp=32, sp=32, aLs=50, aRs=50, aLo=30, aRo=30, lid=.8)), (.62, stand))
skid = keys((0, both(hy=-.06, sp=-6)), (.10, both(hy=-.085, hz=-.06, hp=-18, sp=-10, np=18, lLz=.18, lLp=-22, lRz=.08, lRp=-14, lSx=.03,
            aLs=60, aLo=60, aRs=-40, aRo=60, aSe=30, fS=.05, jaw=14, brow=1, scarf=50, tp=-10, tc=-4)),
            (.40, both(hy=-.09, hz=-.05, hp=-16, sp=-10, np=18, lLz=.18, lLp=-20, lRz=.08, lRp=-12, lSx=.03,
            aLs=50, aLo=66, aRs=-34, aRo=66, aSe=30, fS=.05, jaw=12, brow=1, scarf=40, tp=-10, tc=-4)))
pound_start = keys((0, dict(launch)), (.12, dict(tuck, hp=60)), (.32, dict(tuck, hp=352)),
                   (.40, both(air=1, hp=356, sp=-6, np=20, aSs=70, aSo=30, aSe=70, fS=1, lSz=.20, lSy=.20, lSp=-10, brow=0, ba=16, jaw=4)))
pound_pose = both(air=1, hp=-4, sp=-6, np=20, aSs=70, aSo=30, aSe=70, fS=1, lSz=.20, lSy=.20, lSp=-10, brow=0, ba=16, jaw=6, tp=-40, tc=-6)
pound_fall = loop(.4, lambda u, t: dict(pound_pose, scarf=-120 + 10 * sin(2 * pi * u), tph=u, twp=8))
pound_land = keys((0, dict(pound_pose, air=0, hy=-.325, lLz=.24, lRz=.24, lLy=-.02, lRy=-.02, lLp=-50, lRp=-50)),
                  (.08, dict(pound_pose, air=0, hy=-.335, lLz=.24, lRz=.24, lLy=.01, lRy=.01, lLp=-55, lRp=-55, sp=26, lid=1, aLo=50, aRo=50)),
                  (.26, dict(pound_pose, air=0, hy=-.33, lLz=.22, lRz=.22, lLy=0, lRy=0, lLp=-45, lRp=-45, sp=12, lid=.5)), (.55, stand))
# the tail whip: one full turn with everything stretched out
_spin = dict(arms_wide, hy=-.06, sp=8, lLx=.05, lRx=.05, tp=-26, tc=-8, brow=.1, ba=14, jaw=16, scarf=-60)
spin = keys((0, dict(squash, hw=-40, sw=-30)), (.09, dict(_spin, hw=0)), (.36, dict(_spin, hw=350)), (.52, dict(stand, hw=360)))
punch = lambda a, b: keys((0, dict(stand, **{"a%ss" % a: -50, "a%se" % a: 110, "f" + a: 1, "f" + b: 1})),
                          (.09, dict(stand, hy=-.05, sp=10, **{"sw": 34 * (1 if a == "R" else -1), "a%ss" % a: 92, "a%se" % a: 2, "a%so" % a: 0,
                                     "f" + a: 1, "a%ss" % b: -20, "a%se" % b: 100, "f" + b: 1, "l%sz" % b: .11, "jaw": 12, "ba": 12, "brow": .1})),
                          (.17, dict(stand, hy=-.05, sp=10, **{"sw": 30 * (1 if a == "R" else -1), "a%ss" % a: 90, "a%se" % a: 6, "a%so" % a: 0,
                                     "f" + a: 1, "a%ss" % b: -20, "a%se" % b: 100, "f" + b: 1, "l%sz" % b: .11, "jaw": 10, "ba": 12, "brow": .1})), (.36, stand))
throw = keys((0, carry(stand)), (.14, dict(carry(stand), sp=-18, aLs=170, aRs=170, aLo=40, aRo=40, aLe=12, aRe=12, hy=-.05)), (.24, dict(stand, sp=30, aLs=62, aRs=62, aLe=8, aRe=8, lLz=.10, jaw=14)),
             (.52, stand))
hurt = keys((0, both(air=1, hp=-14, sp=-18, np=24, lid=1, jaw=18)), (.10, both(air=1, hp=-26, sp=-26, np=26, aSs=62, aSo=62, aSe=20, fS=0, lSz=.12, lSy=.05, lSp=-20, lid=1, jaw=24, brow=1, ba=-16)),
            (.42, both(air=1, hp=-14, sp=-12, np=16, aSs=46, aSo=62, aSe=30, fS=.1, lSz=.08, lSy=.03, lid=.7, jaw=14, brow=1, ba=-16)))
defeat = keys((0, stand), (.35, dict(stand, hp=-16, sp=-14, np=-20, aLs=70, aRs=70, aLo=50, aRo=50, jaw=24, lid=.6, brow=1, ba=-18)),
              (.85, both(hy=-.31, hz=-.10, hp=6, sp=30, np=26, lSz=.20, lSp=-35, lSx=.04, aSs=20, aSo=30, aSe=20, lid=.8, brow=1, ba=-20, jaw=4, ear=20)),
              (1.8, both(hy=-.315, hz=-.10, hp=8, sp=38, np=36, lSz=.20, lSp=-35, lSx=.04, aSs=16, aSo=26, aSe=16, lid=1, brow=1, ba=-20, jaw=0, ear=28)))
_cheer = dict(stand, aLs=166, aRs=166, aLo=36, aRo=36, aLe=14, aRe=14, shL=16, shR=16, fL=1, fR=1, jaw=22, brow=1, lid=.55, low=.7, np=-14, sp=-8)
victory = keys((0, stand), (.16, squash), (.34, dict(_cheer, hy=.16, air=1, lLy=.09, lRy=.09, lLp=35, lRp=35, hw=180)), (.52, dict(squash, hw=360, lid=.5, low=.6)),
               (.72, dict(_cheer, hw=360)), (1.0, dict(_cheer, hw=360, sr=8, nr=8)), (1.3, dict(_cheer, hw=360, sr=-8, nr=-8)), (1.6, dict(_cheer, hw=360, sr=8, nr=8)),
               (2.0, dict(_cheer, hw=360, aLs=30, aLo=40, aLe=70, aLt=40)))
wave = keys((0, stand), (.3, dict(stand, aRs=62, aRo=74, aRe=62, aRt=-28, fR=.02, jaw=12, low=.6, brow=.9, nr=-8)),
            *[(.3 + .17 * i, dict(stand, aRs=62, aRo=74 + 9 * (-1) ** i, aRe=62 + 22 * (-1) ** i, aRt=-28, fR=.02, jaw=12, low=.6, brow=.9, nr=-8)) for i in range(1, 6)], (1.5, stand))
scratch = keys((0, stand), (.4, dict(stand, aRs=128, aRo=52, aRe=128, aRt=40, fR=.6, nr=12, np=6, ew=14, ep=-12, brow=.8)),
               *[(.4 + .13 * i, dict(stand, aRs=128 + 5 * (-1) ** i, aRo=52, aRe=128 - 9 * (-1) ** i, aRt=40, fR=.6, nr=12, np=6, ew=14, ep=-12, brow=.8, lid=.25)) for i in range(1, 9)],
               (1.9, stand))

# --- seated in a kart -------------------------------------------------------------------------------
_seat = both(drive=1, air=1, hy=-.24, hp=-10, sp=8, np=2, lSz=.265, lSy=.115, lSp=-28, lSx=.0, lSk=14, aSs=58, aSo=4, aSe=34, aSt=22, fS=.85, tp=-34, tc=-6, brow=.4, low=.15)


def seated(**kw):
    p = dict(_seat)
    for k, v in kw.items():
        p[k] = v
    return p


def kart_idle(u, t):
    b = sin(4 * pi * u)
    return seated(hy=-.24 + .003 * b, sp=8 - b, np=2 + b, lid=blink(t, .8, 1.7), scarf=-30 + 8 * sin(6 * pi * u), tph=u, twa=6)


kart_left = keys((0, seated()), (.16, seated(aLs=42, aLe=58, aRs=82, aRe=22, sr=9, sw=12, nw=16, nr=10, hr=4)))
kart_right = keys((0, seated()), (.16, seated(aRs=42, aRe=58, aLs=82, aLe=22, sr=-9, sw=-12, nw=-16, nr=-10, hr=-4)))
kart_back = keys((0, seated()), (.22, seated(sw=44, nw=62, aLs=20, aLo=40, sr=4)), (.8, seated(sw=44, nw=64, aLs=20, aLo=40, sr=4)))
kart_cheer = keys((0, seated()), (.18, seated(aRs=168, aRo=20, aRe=16, fR=1, jaw=22, low=.7, brow=1, np=-12)),
                  (.36, seated(aRs=150, aRo=20, aRe=70, fR=1, jaw=16, low=.7, brow=1, np=-6)), (.54, seated(aRs=168, aRo=20, aRe=16, fR=1, jaw=22, low=.7, brow=1, np=-12)),
                  (.72, seated(aRs=150, aRo=20, aRe=70, fR=1, jaw=16, low=.7, brow=1)), (.95, seated()))
kart_hit = keys((0, seated()), (.10, seated(sp=-20, np=-24, aLs=110, aRs=110, aLo=60, aRo=60, fL=0, fR=0, lid=1, jaw=26, brow=1)),
                (.40, seated(sp=4, sr=16, np=10, nr=16, aLs=80, aRs=100, aLo=50, aRo=66, fL=0, fR=0, lid=.5, jaw=18, brow=1)),
                (.70, seated(sp=4, sr=-16, np=10, nr=-16, aLs=100, aRs=80, aLo=66, aRo=50, fL=0, fR=0, lid=.5, jaw=14, brow=1)), (1.0, seated()))
kart_throw = keys((0, seated()), (.14, seated(aRs=150, aRo=40, aRe=100, fR=.8, sp=-6, sw=-22)), (.26, seated(aRs=80, aRo=8, aRe=4, fR=0, sp=20, sw=18, jaw=12)), (.55, seated()))

CLIPS = {
    "Idle": loop(4.0, idle), "IdleScratch": scratch, "Wave": wave,
    "Walk": loop(.86, walk), "Run": loop(.54, run), "Skid": skid,
    "Jump": jump1, "DoubleJump": jump2, "TripleJump": flip, "Backflip": backflip, "LongJump": long_jump, "Dive": dive,
    "Fall": loop(.6, fall), "Land": land, "HardLand": hard_land, "Crouch": loop(2.0, crouch),
    "PoundStart": pound_start, "PoundFall": pound_fall, "PoundLand": pound_land,
    "Spin": spin, "PunchR": punch("R", "L"), "PunchL": punch("L", "R"), "Throw": throw,
    "WallSlide": loop(.6, wall_slide), "Climb": loop(.8, climb), "ClimbIdle": loop(3.0, climb_idle), "Swing": loop(1.2, swing),
    "Swim": loop(1.1, swim), "Carry": loop(1.6, carry_loop), "Ride": loop(1.6, ride), "Hurt": hurt, "Defeat": defeat, "Victory": victory,
    "Kart_Idle": loop(2.0, kart_idle), "Kart_SteerL": kart_left, "Kart_SteerR": kart_right, "Kart_LookBack": kart_back,
    "Kart_Cheer": kart_cheer, "Kart_Hit": kart_hit, "Kart_Throw": kart_throw,
}
