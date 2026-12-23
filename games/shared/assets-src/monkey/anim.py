"""Turns flat pose parameters into joint transforms: forward kinematics plus leg placement.

A pose is a dict of floats; anything missing is 0 (or its DEFAULT). Angles are degrees.
  hx hy hz / hp hw hr     hips offset / pitch (forward), yaw (left), roll
  sp sw sr, np nw nr      the same for the spine (shared by spine and chest) and the neck+head
  For S in L, R:
  aSs aSo aSt aSe         arm: swing forward, out from the body, twist, elbow bend
  hSx hSz, fS, shS        wrist bend forward / sideways, finger curl 0..1, shoulder lift
  lSx lSy lSz lSp lSw lSk leg: ankle offset from rest, foot pitch (toes down), foot yaw, knee turned out
  air                     0: feet are placed in the world, 1: feet move with the hips
  tp tw tc                tail lift, sideways bend, curl
  jaw lid low brow ba ear face: mouth open deg, upper/lower lid closed 0..1, brow height 0..1, brow angle, ear deg
"""
import numpy as np
from rig import JOINTS, NAMES, INDEX, PARENT, POS

DEFAULT = dict(aLo=13, aRo=13, aLe=22, aRe=22, fL=.35, fR=.35, lLw=8, lRw=8, lLk=8, lRk=8, brow=.3)


def quat(axis, deg):
    a = np.radians(deg) / 2
    return np.array([*(np.asarray(axis, float) * np.sin(a)), np.cos(a)])


def mul(*qs):
    r = qs[0]
    for b in qs[1:]:
        x, y, z, w = r
        X, Y, Z, W = b
        r = np.array([w * X + x * W + y * Z - z * Y, w * Y - x * Z + y * W + z * X,
                      w * Z + x * Y - y * X + z * W, w * W - x * X - y * Y - z * Z])
    return r


def conj(q):
    return q * (-1, -1, -1, 1)


def turn(q, v):
    u = q[:3]
    return v + 2 * np.cross(u, np.cross(u, v) + q[3] * v)


def euler(p, y, r):
    return mul(quat((0, 1, 0), y), quat((1, 0, 0), p), quat((0, 0, 1), r))


def from_matrix(m):
    w = np.sqrt(max(0, 1 + m[0, 0] + m[1, 1] + m[2, 2])) / 2
    x = np.copysign(np.sqrt(max(0, 1 + m[0, 0] - m[1, 1] - m[2, 2])) / 2, m[2, 1] - m[1, 2])
    y = np.copysign(np.sqrt(max(0, 1 - m[0, 0] + m[1, 1] - m[2, 2])) / 2, m[0, 2] - m[2, 0])
    z = np.copysign(np.sqrt(max(0, 1 - m[0, 0] - m[1, 1] + m[2, 2])) / 2, m[1, 0] - m[0, 1])
    q = np.array([x, y, z, w])
    return q / np.linalg.norm(q)


def frame(down, forward):
    y = -down / np.linalg.norm(down)
    x = np.cross(y, forward)
    x /= np.linalg.norm(x)
    return np.stack([x, y, np.cross(x, y)], 1)


_arm = POS["foreArm_L"] - POS["upperArm_L"]
_arm = _arm / np.linalg.norm(_arm)
_REST_OUT = np.degrees(np.arctan2(_arm[0], -_arm[1]))
_FLEX = np.cross(_arm, (0, 0, 1.0))
_FLEX = _FLEX / np.linalg.norm(_FLEX)


def solve(pose):
    """Returns (rotations [joint, xyzw], hips translation, root translation)."""
    g = lambda k: pose.get(k, DEFAULT.get(k, 0.0))
    q = {n: np.array([0, 0, 0, 1.0]) for n in NAMES}
    q["hips"] = euler(g("hp"), g("hw"), g("hr"))
    half = euler(g("sp") / 2, g("sw") / 2, g("sr") / 2)
    q["spine"] = q["chest"] = half
    q["neck"] = euler(g("np") * .4, g("nw") * .4, g("nr") * .4)
    q["head"] = euler(g("np") * .6, g("nw") * .6, g("nr") * .6)
    hips = POS["hips"] + (g("hx"), g("hy"), g("hz"))

    for s, m in (("L", 1), ("R", -1)):
        flip = lambda r: r if m > 0 else r * (1, -1, -1, 1)
        q["shoulder_" + s] = flip(quat((0, 0, 1), g("sh" + s)))
        q["upperArm_" + s] = flip(mul(quat((1, 0, 0), -g("a%ss" % s)), quat((0, 0, 1), g("a%so" % s) - _REST_OUT),
                                      quat(_arm, g("a%st" % s))))
        q["foreArm_" + s] = flip(quat(_FLEX, g("a%se" % s)))
        side = np.cross(_FLEX, _arm)
        q["hand_" + s] = flip(mul(quat(_FLEX, g("h%sx" % s)), quat(side, g("h%sz" % s))))
        curl = g("f" + s)
        inward = -side                      # fingers close towards the palm, which faces the body
        q["fingers1_" + s] = flip(quat(inward, 75 * curl))
        q["fingers2_" + s] = flip(quat(inward, 85 * curl))
        q["thumb1_" + s] = flip(mul(quat(inward, 25 * curl), quat(_arm, -30 * curl)))
        q["thumb2_" + s] = flip(quat(inward, 45 * curl))

        # legs: put the ankle on its target, knee pointing forward
        hipj = hips + turn(q["hips"], POS["thigh_" + s] - POS["hips"])
        off = np.array([g("l%sx" % s) * m, g("l%sy" % s), g("l%sz" % s)])
        rest = POS["foot_" + s]
        ground = rest + off
        air = hips + turn(q["hips"], rest + off - POS["hips"])
        k = g("air")
        target = ground * (1 - k) + air * k
        body = q["hips"] if k > .5 else quat((0, 1, 0), g("hw") * .5)
        d = target - hipj
        a = np.linalg.norm(POS["shin_" + s] - POS["thigh_" + s])
        b = np.linalg.norm(rest - POS["shin_" + s])
        n = np.clip(np.linalg.norm(d), .07, (a + b) * .9985)
        d = d / np.linalg.norm(d)
        knee = turn(mul(body, quat((0, 1, 0), g("l%sk" % s) * m)), np.array([0, 0, 1.0]))
        if abs(d @ knee) > .98:
            knee = turn(body, np.array([0, 1.0, .2]))
        pole = knee - d * (knee @ d)
        pole /= np.linalg.norm(pole)
        ca = np.clip((a * a + n * n - b * b) / (2 * a * n), -1, 1)
        t = d * ca + pole * np.sqrt(1 - ca * ca)
        kneep = t * a
        sh = d * n - kneep
        fr = np.array([0, 0, 1.0])
        Rt = from_matrix(frame(t, pole + t * .0) @ frame(POS["shin_" + s] - POS["thigh_" + s], fr).T)
        Rs = from_matrix(frame(sh, pole) @ frame(rest - POS["shin_" + s], fr).T)
        q["thigh_" + s] = mul(conj(q["hips"]), Rt)
        q["shin_" + s] = mul(conj(Rt), Rs)
        foot = mul(body, quat((0, 1, 0), g("l%sw" % s) * m), quat((1, 0, 0), g("l%sp" % s)))
        q["foot_" + s] = mul(conj(Rs), foot)
        q["toes_" + s] = quat((1, 0, 0), g("l%st" % s))

        q["lid_" + s] = quat((1, 0, 0), -52 + 62 * g("lid"))
        q["lidLow_" + s] = quat((1, 0, 0), 40 - 38 * g("low"))
        q["brow_" + s] = flip(mul(quat((1, 0, 0), 4 - 14 * g("brow")), quat((0, 0, 1), -g("ba"))))
        q["ear_" + s] = flip(quat((0, 1, 0), g("ear")))
        sway = g("sc" + s) or g("scarf")
        for i, w in ((1, .5), (2, .8), (3, 1.0)):
            q["scarf%d_%s" % (i, s)] = quat((1, 0, 0), sway * w)
        q["eye_" + s] = euler(g("ep"), g("ew"), 0)
    q["jaw"] = quat((1, 0, 0), g("jaw"))
    for i in range(1, 8):
        phase = g("tph") * 2 * np.pi - i * .55
        q["tail%d" % i] = euler((g("tp") if i < 3 else 0) - g("tc") + g("twp") * np.sin(phase),
                                g("tw") + g("twa") * np.sin(phase), 0)
    return np.stack([q[n] / np.linalg.norm(q[n]) for n in NAMES]), hips


def ease(t):
    return t * t * (3 - 2 * t)


def keys(*frames, base=None):
    """A clip from (time, pose) keys: smooth in and out of every key, `base` applies to all."""
    frames = [(t, {**(base or {}), **p}) for t, p in frames]
    names = {k for _, p in frames for k in p}

    def at(t):
        for (t0, a), (t1, b) in zip(frames, frames[1:]):
            if t <= t1:
                u = ease(np.clip((t - t0) / (t1 - t0), 0, 1))
                return {k: (1 - u) * a.get(k, DEFAULT.get(k, 0)) + u * b.get(k, DEFAULT.get(k, 0)) for k in names}
        return frames[-1][1]
    return frames[-1][0], at


def track(clip, fps=30):
    length, at = clip
    n = max(2, int(round(length * fps)) + 1)
    times = np.linspace(0, length, n)
    rot, hip = zip(*[solve(at(t)) for t in times])
    rot, hip = np.array(rot), np.array(hip)
    for i in range(1, n):                              # shortest path between neighbouring samples
        s = np.sign((rot[i] * rot[i - 1]).sum(1, keepdims=True))
        rot[i] *= np.where(s == 0, 1, s)
    return times, rot, hip
