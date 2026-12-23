"""The special abilities: one for each member of the cast, in the platformer and seated in a kart.

Jaime borrows his friends' abilities, so he has all clips of the platformer. The others have only their own.
"""
import numpy as np
from anim import keys, ease
from clips import both, blink, loop, run, stand, squash, launch, skid
from clips import seated as _seated

sin, cos, pi = np.sin, np.cos, np.pi


def near(pose, *places):
    """The pose with hands that are free, but already know the place they come from or go to."""
    return dict(pose, **{k: v for p in places for k, v in p.items()}) | {k: 0 for p in places for k in p if len(k) == 2}


def at(s, x, y, z, elbow=-.6, head=0, weight=1):
    """The wrist of one side at a place on the body."""
    m = "p" + s
    return {m: weight, m + "x": x if s == "L" else -x, m + "y": y, m + "z": z, m + "e": elbow, m + "h": head}


# --- Jaime: flight on leaf wings that fireflies hold together ----------------------------------------
_soar = both(air=1, hp=44, sp=6, np=-40, aSs=-6, aSo=74, aSe=14, aSt=-20, fS=.05, shS=6, lSz=-.05, lSy=.01, lSp=58, brow=.85, jaw=9, low=.5,
             tp=-20, tc=-5, scarf=-70, ear=-10)


def wings_flap(u, t):
    b, c = sin(2 * pi * u), cos(2 * pi * u)
    return dict(_soar, hy=.028 * b, hp=40 - 5 * c, sp=6 + 5 * c, **both(aSo=72 + 20 * c, aSs=-6 + 8 * b, lSy=.012 + .018 * c), lLz=-.05 + .015 * b,
                lRz=-.05 - .015 * b, tph=u, twp=9, scarf=-66 + 10 * b)


def wings_glide(u, t):
    b = sin(2 * pi * u)
    return dict(_soar, hy=.010 * b, hp=50 + 2 * b, np=-44 - 2 * b, hr=3 * b, **both(aSo=84 + 4 * sin(4 * pi * u)), tph=u, twa=8, twp=5,
                scarf=-78 + 6 * sin(6 * pi * u), lid=blink(t, .9))


wings_start = keys((0, dict(launch, **both(aSs=40, aSo=20))), (.13, both(air=1, hp=-8, sp=-14, np=-6, aSs=-10, aSo=20, aSe=70, fS=.8, lSy=.10, lSz=.06, lSp=20, brow=.6, jaw=4, tp=6, scarf=-10)),
                   (.35, wings_flap(0, 0)))
wings_end = keys((0, wings_glide(0, 0)), (.25, both(air=1, hp=8, sp=2, np=6, aSo=70, aSs=10, aSe=30, fS=.1, lLy=.075, lLz=.085, lRy=.045, lRz=-.10, lSp=30, brow=.7, jaw=8, tp=-20, scarf=-80)))

# --- Gogo: three beats on the chest, the last with everything he has ----------------------------------
_drum = dict(stand, **both(hy=-.05, sp=-7, np=-9, lSx=.045, lSw=12, fS=1, brow=.6, ba=8, jaw=8))
_hit = lambda s: at(s, .070, .640, .165, .25)
_off = lambda s: at(s, .215, .700, .215, .35)
drum = keys((0, dict(stand, **at("L", .16, .5, .15, weight=0), **at("R", .16, .5, .15, weight=0))), (.15, dict(_drum, **_off("L"), **_off("R"), sr=-4)),
            (.25, dict(_drum, **_off("L"), **_hit("R"), sr=5, sw=8)), (.35, dict(_drum, **_off("R"), **_off("L"))),
            (.45, dict(_drum, **_hit("L"), **_off("R"), sr=-5, sw=-8)),
            (.53, dict(_drum, **at("L", .27, .80, .10, .5), **at("R", .27, .80, .10, .5), hy=.0, sp=-20, np=-18, jaw=22, shL=12, shR=12)),
            (.60, dict(_drum, **_hit("L"), **_hit("R"), hy=-.105, sp=12, np=-20, jaw=28, lid=.6, ba=16, lLx=.06, lRx=.06)),
            (.68, dict(_drum, **_hit("L"), **_hit("R"), hy=-.090, sp=8, np=-18, jaw=24, lid=.5, ba=14, lLx=.06, lRx=.06)),
            (.80, dict(stand, **at("L", .16, .5, .15, weight=0), **at("R", .16, .5, .15, weight=0))))

# --- the bandit: grabs, and runs with the sack over the shoulder --------------------------------------
_sack = at("R", .070, .735, .125, -.5)
_grab = ((0, near(dict(squash, **both(aSs=-30)), _sack)), (.12, both(hy=-.10, hz=.05, hp=26, sp=26, np=-40, lLz=.13, lRz=-.13, lRp=30, aSs=96, aSo=26, aSe=6, fS=0, jaw=14, brow=.5, ba=14, scarf=-40)),
                   (.20, both(hy=-.12, hz=.06, hp=28, sp=30, np=-40, lLz=.13, lRz=-.13, lRp=34, aSs=84, aSo=2, aSe=22, fS=.9, jaw=4, brow=.3, ba=16, scarf=-20)))


def snatch_run(u, t):
    p = run(u, t, .9)
    p.update(_sack, fR=1, sw=p["sw"] * .4, nw=22 * sin(2 * pi * u) * .5 + 10, jaw=10, ba=12, low=.6, hy=p["hy"] - .025)
    return p


snatch_grab = keys(*_grab, (.40, snatch_run(0, 0)))
_oops = both(sp=-14, np=-12, aSs=40, aSo=92, aSe=62, aSt=-60, fS=0, jaw=26, brow=1, ba=-18, shS=14)
caught = keys((0, snatch_run(0, 0)), (.15, near(dict(_oops, air=1, hy=.09, lLy=.08, lRy=.08, lLp=30, lRp=30), _sack)), (.30, dict(_oops, hy=-.05, lLx=.03, lRx=.03)),
              (.45, dict(_oops, hy=-.045, sr=4, nw=26, lLx=.03, lRx=.03)), (.62, dict(_oops, hy=-.045, sr=-4, nw=-26, lLx=.03, lRx=.03)), (.80, dict(stand, brow=1, ba=-14)))

# --- Pip: hangs under the spinning wings of a maple seed ----------------------------------------------
_hang = both(air=1, hp=-4, sp=-2, np=-8, aSo=62, aSs=14, aSe=26, aSt=-20, fS=.1, shS=12, lSx=.02, brow=.8, jaw=10, low=.4, tp=-14, tc=2, scarf=-20)


def copter(u, t):
    a, b = sin(2 * pi * u), cos(2 * pi * u)
    return dict(_hang, hy=.008 * a, hx=.006 * b, hr=2.5 * b, hp=-4 + 2.5 * a, lLy=.045 + .012 * a, lRy=.045 - .012 * a, lLz=.025 + .02 * b, lRz=.025 - .02 * b, lLp=36, lRp=36,
                **both(aSo=62 + 5 * a), tph=u, twa=9, twp=7, ear=6 * b)


_cap = at("L", .15, 1.06, .09, .5, 1), at("R", .15, 1.06, .09, .5, 1)
copter_start = keys((0, near(dict(launch, **both(aSs=60, aSo=40, aSe=60)), *_cap)), (.11, dict(launch, **_cap[0], **_cap[1], np=8, lid=.4)), (.25, near(copter(0, 0), *_cap)))
copter_end = keys((0, copter(0, 0)), (.20, both(air=1, hp=6, sp=4, np=10, aSo=80, aSs=10, aSe=28, fS=.05, lLy=.075, lLz=.085, lRy=.045, lRz=-.10, lSp=30, brow=.9, jaw=10, tp=-20, tc=-6)))

# --- Lulu: floats behind a nose like a balloon --------------------------------------------------------
_float = both(air=1, hp=-24, sp=-10, np=6, aSs=26, aSo=58, aSe=30, aSt=-10, fS=.1, brow=.9, jaw=0, lSx=.015, lSy=.05, lSz=.06, lSp=20, tp=10, tc=3, scarf=-6)


def balloon(u, t):
    a, b = sin(2 * pi * u), cos(2 * pi * u)
    return dict(_float, hy=.022 * a, hr=6 * b, hp=-24 + 5 * a, nr=-4 * b, lLz=.06 + .035 * b, lRz=.06 - .035 * b, lLy=.05 + .02 * a, lRy=.05 - .02 * a,
                **both(aSo=58 + 14 * a, aSs=26 + 6 * b), lid=.25 + .75 * blink(t, .7), tph=u, twa=10, twp=6, ear=4 * a)


_cheeks = at("L", .10, .86, .20, -.2, 1), at("R", .10, .86, .20, -.2, 1)
balloon_start = keys((0, near(launch, *_cheeks)), (.13, near(both(air=1, sp=-16, np=-22, aSs=20, aSo=50, aSe=50, fS=.6, brow=1, jaw=14, lSy=.04, shS=14), *_cheeks)),
                     (.26, dict(both(air=1, sp=10, np=8, aSs=60, aSo=40, aSe=80, fS=.6, lid=1, brow=.2, lSy=.08, lSz=.05), **_cheeks[0], **_cheeks[1])), (.40, near(balloon(0, 0), *_cheeks)))
_jet = both(air=1, hp=30, sp=-10, np=-34, aSs=-20, aSo=30, aSe=6, fS=.05, lSz=-.09, lSy=.02, lSp=62, lid=.0, brow=1, tp=-24, tc=-6, scarf=-90, ear=-16)
jet = keys((0, balloon(0, 0)), (.08, dict(_jet, hr=0)), (.20, dict(_jet, hr=150, lid=.5)), (.34, dict(_jet, hr=330, lid=.5)), (.50, dict(_jet, hr=360)))


# --- Dash: a flat sprint, also along walls ------------------------------------------------------------
def rush(u, t):
    p = run(u, t, 1.9)
    b = cos(4 * pi * (u - .18))
    # the arms trail like wings and the tail is a rudder
    p.update(both(aSs=-62 + 5 * b, aSo=34, aSe=8, aSt=0, fS=.05, brow=.25, ba=14, low=.5), sw=p["sw"] * .3, nw=0, hy=p["hy"] - .035, tp=0, tc=0, ts=1, tsp=10 + 5 * b, twa=7, scarf=-78 + 6 * b, ear=-22, jaw=5)
    return p


def wall_run(s):
    """The wall is on side s; the body leans away from it and one hand runs along it."""
    m, o = (1, "R") if s == "L" else (-1, "L")

    def f(u, t):
        p = rush(u, t)
        p.update({"hr": 26 * m, "sr": -8 * m, "nr": -14 * m, "a%ss" % s: 30, "a%so" % s: 78, "a%se" % s: 20, "f" + s: 0, "a%so" % o: 62, "a%ss" % o: -30, "hx": -.03 * m})
        return p
    return f


rush_start = keys((0, dict(stand)), (.07, dict(squash, hp=30, sp=24, np=-40, lLz=.10, lRz=-.10, **both(aSs=-50))), (.15, rush(0, 0)))
rush_end = keys((0, rush(0, 0)), (.10, skid[1](.10)), (.25, dict(stand)))

# --- Nana Orang: three hits with the hammer -----------------------------------------------------------
_kneel = both(hy=-.150, hz=-.03, hp=20, sp=24, np=-10, lLz=.10, lRz=-.07, lRp=42, lRt=-34, lLx=.03, lRx=.03, lSk=16, aLs=58, aLo=8, aLe=30, fL=.6, fR=1, brow=.3, ba=8, ep=10)
_up, _down = dict(aRs=120, aRo=30, aRe=80, sw=-10), dict(aRs=52, aRo=6, aRe=22, sw=6)
fix = keys((0, dict(stand, fR=1)), (.18, dict(_kneel, **_up)), (.28, dict(_kneel, **_down, lid=.7)), (.40, dict(_kneel, **_up, nr=8)), (.49, dict(_kneel, **_down, lid=.7, nr=8)),
           (.61, dict(_kneel, **_up, nr=-8, jaw=8)), (.70, dict(_kneel, **_down, lid=1, nr=-8)), (.80, dict(_kneel, **_down)),
           (.95, dict(stand, sp=-8, np=-10, aRs=150, aRo=30, aRe=30, fR=1, aLs=-26, aLo=46, aLe=90, aLt=34, jaw=18, low=.6, brow=.9)), (1.10, dict(stand, fR=1)))

# --- Kiki: throws a rope hook, swings or pulls --------------------------------------------------------
_swing = both(air=1, grip=1, fS=1, shS=20, gLy=.52, gRy=.26, brow=.85, jaw=12, low=.5)


def hook_swing(u, t):
    a = sin(2 * pi * u)
    return dict(_swing, hp=-14 + 10 * a, sp=-12 + 4 * a, np=2 - 8 * a, hz=-.045, lLz=.05 - .11 * a, lRz=-.01 - .09 * a, lLy=.07, lRy=.03, lLp=34, lRp=44, lLx=-.02, lRx=-.02, tp=-10 - 16 * a, tc=-3 - 3 * a,
                tph=u, twp=6, scarf=-34 + 26 * a, ear=-6 * a)


hook_throw = keys((0, dict(stand, fR=1)), (.09, dict(stand, sp=-16, sw=-30, aRs=150, aRo=50, aRe=80, fR=1, aLs=70, aLo=20, aLe=10, fL=0, lLz=.09, lRz=-.05, brow=.3, ba=8)),
                  (.17, dict(stand, sp=16, sw=26, hp=8, np=-20, aRs=118, aRo=4, aRe=2, fR=0, aLs=-30, aLo=30, lLz=.12, lRz=-.10, lRp=28, jaw=14, brow=.6)),
                  (.25, dict(stand, sp=4, np=-14, aRs=128, aRo=4, aRe=8, fR=1, aLs=110, aLo=4, aLe=24, fL=1, lLz=.10, lRz=-.07)))
_brace = dict(stand, **both(hy=-.10, hz=-.07, fS=1, brow=.2, ba=16), lLz=.14, lLp=-12, lRz=-.04)
hook_pull = keys((0, dict(stand, sp=4, np=-14, aRs=128, aRo=4, aRe=8, fR=1, aLs=110, aLo=4, aLe=24, fL=1, lLz=.10, lRz=-.07)), (.12, dict(_brace, sp=20, hp=10, np=-26, aLs=88, aRs=96, aLo=4, aRo=4, aLe=6, aRe=6)),
                 (.26, dict(_brace, sp=-22, hp=-16, np=12, aLs=20, aRs=14, aLo=14, aRo=14, aLe=96, aRe=100, jaw=16, lid=.8, sw=-10)), (.40, dict(stand, fR=1, fL=1)))

# --- the Baron: into the hat, and out of it -----------------------------------------------------------
_brim = at("R", .205, 1.085, .015, .4, 1)
_lift = dict(stand, sp=-10, np=-14, aRs=158, aRo=34, aRe=18, fR=.8, aLs=24, aLo=92, aLe=20, aLt=-60, fL=.05, jaw=14, brow=.8, ba=8, low=.5, pR=0)
_under = both(hy=-.300, hz=-.03, hp=30, sp=44, np=20, lSx=.04, lSk=26, lSw=16, aSs=150, aSo=26, aSe=70, fS=.8, lid=1, brow=.2)
hat_vanish = keys((0, dict(stand, **dict(_brim, pR=0))), (.14, dict(stand, **_brim, fR=.8, sr=-3)), (.30, dict(_lift, **{k: v for k, v in _brim.items() if k != "pR"})),
                  (.42, dict(_lift, hy=.02)), (.60, _under))
hat_appear = keys((0, _under), (.16, dict(_lift, hy=.10, air=1, lLp=40, lRp=40, lLy=.04, lRy=.04, lid=.2)), (.28, near(dict(_lift, hy=-.06), _brim)), (.46, dict(stand, **_brim, fR=.8)), (.60, dict(stand, **dict(_brim, pR=0))))

PLATFORMER = {
    "Jaime": {"LanternWings_Start": wings_start, "LanternWings_Flap": loop(.5, wings_flap), "LanternWings_Glide": loop(2.0, wings_glide), "LanternWings_End": wings_end},
    "Gogo": {"ChestDrum": drum},
    "Pip": {"AcornCopter_Start": copter_start, "AcornCopter_Loop": loop(.4, copter), "AcornCopter_End": copter_end},
    "NanaOrang": {"QuickFix": fix},
    "BaronMandrill": {"HatTrick_Vanish": hat_vanish, "HatTrick_Appear": hat_appear},
    "Kiki": {"TailHook_Throw": hook_throw, "TailHook_Swing": loop(1.2, hook_swing), "TailHook_Pull": hook_pull},
    "Lulu": {"NoseBalloon_Start": balloon_start, "NoseBalloon_Loop": loop(1.6, balloon), "NoseBalloon_Jet": jet},
    "Dash": {"StripeRush_Start": rush_start, "StripeRush_Loop": loop(.4, rush), "StripeRush_WallRunL": loop(.4, wall_run("L")), "StripeRush_WallRunR": loop(.4, wall_run("R")),
             "StripeRush_End": rush_end},
    "Bandit": {"Snatch_Grab": snatch_grab, "Snatch_RunWithSack": loop(.5, snatch_run), "Snatch_Caught": caught},
}


# --- seated in a kart: the feet stay on the pedals ----------------------------------------------------
def seated(**kw):
    return _seated(wheel=1, **kw)


def between(rest, held, up=.25):
    """Start and end of a loop that begins with the pose `held`."""
    return keys((0, rest), (up, held)), keys((0, held), (up, rest))


def _free(s, **kw):
    return {"free" + a: 1 for a in s} | kw


def kart_wings(u, t):
    a = sin(2 * pi * u * 4)
    return seated(sp=-4, np=-8 + a, **_free("LR"), **both(aSs=20, aSo=92 + 5 * a, aSe=12, aSt=-40, fS=.05, shS=8), jaw=16, low=.6, brow=.95, scarf=-70 + 8 * sin(2 * pi * u * 9), ear=-10, tph=u * 2, twa=6)


def kart_copter(u, t):
    a, b = sin(2 * pi * u * 5), cos(2 * pi * u * 5)
    return seated(sp=0, np=-10 + a, hr=1.5 * b, sr=4 + a, **_free("R"), aRs=158 + 2 * a, aRo=40 + 2 * b, aRe=6, fR=1, shR=16, jaw=12, low=.5, brow=.95, tph=u * 2, twa=8, scarf=-50 + 6 * a)


def kart_hook(u, t):
    a = sin(2 * pi * u * 3)
    return seated(sp=-16 + a, np=12, **_free("R"), aRs=84 + a, aRo=4, aRe=16 + 3 * a, fR=1, sw=8, jaw=10, brow=.3, ba=12, lid=.2, tph=u, twa=5, scarf=-60 + 8 * a)


def kart_balloon(u, t):
    a = sin(2 * pi * u * 2)
    return seated(sp=-2 + 2 * a, np=-6 + 2 * a, nr=4 * sin(2 * pi * u), lid=.45 + .55 * blink(t, 1.2, 2.9), low=.7, brow=.7, tph=u * 2, twa=7, scarf=-24)


def kart_rush(u, t):
    a = sin(2 * pi * u * 8)
    return seated(hp=16, sp=40 + a, np=-46, lid=.15, brow=.1, ba=16, low=.5, tp=0, tc=0, ts=1, tsp=-10 + 3 * a, twa=5, tph=u * 4, scarf=-88 + 6 * a, ear=-24, shL=8, shR=8)


_k0 = seated()
_ks, _ke = between(_k0, kart_wings(0, 0))
_cs, _ce = between(_k0, kart_copter(0, 0))
_bs, _be = between(_k0, kart_balloon(0, 0))
_rs, _re = between(_k0, kart_rush(0, 0))
_hs = keys((0, _k0), (.10, seated(sp=-4, sw=-20, **_free("R"), aRs=150, aRo=44, aRe=84, fR=1)), (.17, seated(sp=16, sw=18, np=-10, **_free("R"), aRs=96, aRo=2, aRe=2, fR=0, jaw=14)), (.25, kart_hook(0, 0)))
_he = keys((0, kart_hook(0, 0)), (.25, _k0))
_rest = dict(at("L", .16, .55, .20, weight=0), **at("R", .16, .55, .20, weight=0))
_beat = dict(seated(sp=-8, np=-10, **_free("LR"), **both(fS=1), jaw=14, brow=.6, ba=8))
kart_drum = keys((0, dict(_k0, **_rest)), (.22, dict(_beat, **_off("L"), **_off("R"))), (.34, dict(_beat, **_hit("R"), **_off("L"), sr=5)), (.46, dict(_beat, **_off("R"), **_off("L"))),
                 (.58, dict(_beat, **_hit("L"), **_hit("R"), sp=2, jaw=26, lid=.6)), (.68, dict(_beat, **_hit("L"), **_hit("R"), sp=0, jaw=22, lid=.5)), (.90, dict(_k0, **_rest)))
kart_fix = keys((0, _k0), (.22, seated(sw=-46, nw=-44, sp=-4, **_free("R"), aRs=120, aRo=60, aRe=50, fR=1, brow=.3)), (.38, seated(sw=-54, nw=-52, sp=-14, sr=-10, **_free("R"), aRs=-52, aRo=52, aRe=10, fR=1, jaw=12, lid=.7)),
                (.52, seated(sw=-52, nw=-50, sp=-10, sr=-8, **_free("R"), aRs=-40, aRo=56, aRe=20, fR=.2, jaw=16, brow=.8)), (.80, _k0))
_kbrim = dict(_brim)
_kb0 = dict(_brim, pR=0)
kart_hat = keys((0, dict(_k0, **_kb0)), (.18, dict(seated(**_free("R"), fR=.8), **_kbrim)), (.36, dict(seated(sp=26, np=18, **_free("R"), aRs=60, aRo=50, aRe=40, fR=.8, lid=.8, low=.4), **_kb0)),
                (.48, dict(seated(sp=28, np=18, **_free("R"), aRs=60, aRo=54, aRe=40, fR=.8, lid=.9, low=.4), **_kb0)), (.64, dict(seated(**_free("R"), fR=.8), **_kbrim)), (.80, dict(_k0, **_kb0)))
_kl0 = at("L", .05, .70, -.12, .2, weight=0)
kart_snatch = keys((0, dict(_k0, **_kl0)), (.18, dict(seated(sr=-12, sw=18, nw=30, **_free("L"), aLs=40, aLo=96, aLe=4, fL=0, jaw=12, brow=.4, ba=12), **_kl0)),
                   (.30, dict(seated(sr=-12, sw=20, nw=34, **_free("L"), aLs=44, aLo=92, aLe=10, fL=1, jaw=6, brow=.4, ba=12), **_kl0)),
                   (.52, dict(seated(sw=12, nw=20, np=6, **_free("L"), aLs=60, aLo=60, aLe=120, fL=1, low=.7), **dict(_kl0, pL=1))),
                   (.62, dict(seated(sw=12, nw=20, np=6, **_free("L"), aLs=60, aLo=60, aLe=120, fL=.2, low=.7, jaw=10), **dict(_kl0, pL=1, pLy=.68))), (.80, dict(_k0, **_kl0)))

KART = {
    "Jaime": {"LanternWings_Start": _ks, "LanternWings_Loop": loop(3.5, kart_wings), "LanternWings_End": _ke},
    "Gogo": {"ChestDrum": kart_drum},
    "Pip": {"AcornCopter_Start": _cs, "AcornCopter_Loop": loop(4.0, kart_copter), "AcornCopter_End": _ce},
    "NanaOrang": {"QuickFix": kart_fix},
    "BaronMandrill": {"HatTrick": kart_hat},
    "Kiki": {"TailHook_Start": _hs, "TailHook_Loop": loop(1.5, kart_hook), "TailHook_End": _he},
    "Lulu": {"NoseBalloon_Start": _bs, "NoseBalloon_Loop": loop(4.0, kart_balloon), "NoseBalloon_End": _be},
    "Dash": {"StripeRush_Start": _rs, "StripeRush_Loop": loop(3.0, kart_rush), "StripeRush_End": _re},
    "Bandit": {"Snatch": kart_snatch},
}


def clips(name):
    """The ability clips of one character."""
    owners = PLATFORMER if name == "Jaime" else [name]
    out = {"Ability_" + k: c for o in owners for k, c in PLATFORMER[o].items()}
    out.update({"Kart_Ability_" + k: c for k, c in KART[name].items()})
    return out
