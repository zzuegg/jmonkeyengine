"""Turns flat pose parameters into joint transforms: forward kinematics plus leg placement.

Distances in a pose are in Jaime's proportions; each character's Rig scales them, so one clip fits the whole cast.

A pose is a dict of floats; anything missing is 0 (or its DEFAULT). Angles are degrees.
  hx hy hz / hp hw hr     hips offset / pitch (forward), yaw (left), roll
  sp sw sr, np nw nr      the same for the spine (shared by spine and chest) and the neck+head
  For S in L, R:
  aSs aSo aSt aSe         arm: swing forward, out from the body, twist, elbow bend
  hSx hSz, fS, shS        wrist bend forward / sideways, finger curl 0..1, shoulder lift
  lSx lSy lSz lSp lSw lSk leg: ankle offset from rest, foot pitch (toes down), foot yaw, knee turned out
  air                     0: feet are placed in the world, 1: feet move with the hips
  tp tw tc                tail lift, sideways bend, curl
  ts tsp                  1: the tail is stretched out straight behind, and its pitch in degrees
  drive                   1: seated in a kart, hands and seat are where Jaime's would be
  wheel                   1: the hands stay on the wheel and the feet on the pedals even when the body leans
  freeS                   1: this hand has left the wheel
  pS, pSx pSy pSz         1: the wrist is at this place on Jaime's trunk at rest, scaled to the character's build
  pSh, pSe                1: the place is on the head instead; elbow up (positive) or down
  grip                    1: the hands hold a vine at Rig.vine in front, at these places:
  gSx gSy gSz             outwards from the vine in metres, height above the shoulders in arm lengths, forward in metres
  jaw lid low brow ba ear face: mouth open deg, upper/lower lid closed 0..1, brow height 0..1, brow angle, ear deg
"""
import numpy as np
from rig import NAMES, INDEX, PARENT, JAIME, Rig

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


# the arm has the same direction at rest in every rig
_arm = JAIME["foreArm_L"] - JAIME["upperArm_L"]
_arm = _arm / np.linalg.norm(_arm)
_REST_OUT = np.degrees(np.arctan2(_arm[0], -_arm[1]))
_FLEX = np.cross(_arm, (0, 0, 1.0))
_FLEX = _FLEX / np.linalg.norm(_FLEX)
_REFERENCE = Rig()


def world(q, hips, rig):
    """World rotation and position of every joint."""
    r, x = {}, {}
    for n in NAMES:
        a = PARENT[n]
        if a is None:
            r[n], x[n] = q[n], rig.pos[n]
            continue
        x[n] = hips if n == "hips" else x[a] + turn(r[a], rig.pos[n] - rig.pos[a])
        r[n] = mul(r[a], q[n])
    return r, x


def nlerp(a, b, t):
    c = a * (1 - t) + b * t * (1 if a @ b >= 0 else -1)
    return c / np.linalg.norm(c)


def reach(rig, r, x, s, target, pole):
    """World rotations of the upper arm and forearm that bring the wrist to a point, with the elbow towards `pole`."""
    u, f, h = "upperArm_" + s, "foreArm_" + s, "hand_" + s
    a, b = rig.pos[f] - rig.pos[u], rig.pos[h] - rig.pos[f]
    la, lb = np.linalg.norm(a), np.linalg.norm(b)
    d = target - x[u]
    n = np.clip(np.linalg.norm(d), abs(la - lb) + .02, (la + lb) * .995)
    d = d / np.linalg.norm(d)
    pole = pole - d * (pole @ d)
    pole = pole / np.linalg.norm(pole)
    ca = np.clip((la * la + n * n - lb * lb) / (2 * la * n), -1, 1)
    up = d * ca + pole * np.sqrt(1 - ca * ca)
    lo = d * n - up * la
    fr = np.array([0, 0, 1.0])
    return from_matrix(frame(up, -pole) @ frame(a, fr).T), from_matrix(frame(lo, -pole) @ frame(b, fr).T)


def drive(pose, q, hips, rig, scale):
    """Puts the hands where Jaime holds the wheel, whatever the length of the arms."""
    if pose.get("wheel"):                                  # however he sits, the hands stay where they are at rest
        from clips import _seat
        pose = dict(_seat, freeL=pose.get("freeL", 0), freeR=pose.get("freeR", 0))
    jq, jh = _solve(pose, _REFERENCE)
    jr, jx = world(jq, jh, _REFERENCE)
    r, x = world(q, hips, rig)
    for s in "LR":
        u, f, h = "upperArm_" + s, "foreArm_" + s, "hand_" + s
        elbow = (jx[f] - jx[u]) / np.linalg.norm(jx[f] - jx[u]) + (0, -.25, 0)
        ru, rf = reach(rig, r, x, s, jx[h] / scale, elbow)
        # a raised hand is a gesture and not on the wheel: there the character's own arm decides
        up = max(np.clip((jx[h][1] - jx[u][1] - .06) / .12, 0, 1), pose.get("free" + s, 0))
        for n, new in ((u, mul(conj(r["shoulder_" + s]), ru)), (f, mul(conj(ru), rf)), (h, mul(conj(rf), jr[h]))):
            q[n] = nlerp(new, q[n], up)


def grip(pose, q, hips, rig):
    """Puts the hands on a vine that hangs in front of the character."""
    r, x = world(q, hips, rig)
    length = np.linalg.norm(rig.pos["foreArm_L"] - rig.pos["upperArm_L"]) + np.linalg.norm(rig.pos["hand_L"] - rig.pos["foreArm_L"])
    middle = (x["upperArm_L"] + x["upperArm_R"]) / 2
    for s, m in (("L", 1), ("R", -1)):
        u, f = "upperArm_" + s, "foreArm_" + s
        # the hand closes around the vine a little beyond the wrist
        target = np.array((m * (.022 * rig.hand + pose.get("g%sx" % s, 0)), middle[1] + pose["g%sy" % s] * length,
                           rig.vine - .045 * rig.hand + pose.get("g%sz" % s, 0)))
        ru, rf = reach(rig, r, x, s, target, np.array((m * .9, -.55, -.25)))
        q[u], q[f] = mul(conj(r["shoulder_" + s]), ru), mul(conj(ru), rf)


def touch(pose, q, hips, rig):
    """Brings hands to places on the body, such as the chest or the brim of a hat, on every build."""
    r, x = world(q, hips, rig)
    for s, m in (("L", 1), ("R", -1)):
        weight = pose.get("p%s" % s, 0)
        if weight <= 0:
            continue
        u, f = "upperArm_" + s, "foreArm_" + s
        p = np.array([pose.get("p%s%s" % (s, c), 0) for c in "xyz"])
        h = pose.get("p%sh" % s, 0)                        # between a place at the trunk and one at the head
        trunk = x["chest"] + turn(r["chest"], rig.trunk(p) - rig.pos["chest"])
        head = x["head"] + turn(r["head"], (p - JAIME["head"]) * rig.head)
        pole = turn(r["chest"], np.array((m * .9, pose.get("p%se" % s, -.6), -.3)))
        ru, rf = reach(rig, r, x, s, trunk * (1 - h) + head * h, pole)
        q[u] = nlerp(q[u], mul(conj(r["shoulder_" + s]), ru), weight)
        q[f] = nlerp(q[f], mul(conj(ru), rf), weight)


def solve(pose, rig, kart_scale=1.0):
    """Returns (rotations [joint, xyzw], hips translation)."""
    q, hips = _solve(pose, rig, kart_scale)
    if pose.get("drive") and rig is not _REFERENCE:
        drive(pose, q, hips, rig, kart_scale)
    if pose.get("grip"):
        grip(pose, q, hips, rig)
    touch(pose, q, hips, rig)
    return np.stack([q[n] / np.linalg.norm(q[n]) for n in NAMES]), hips


def straighten(q, rig, weight, pitch, sway):
    """Stretches the tail out behind the body, whatever its shape at rest."""
    pts = [rig.pos["tail%d" % i] for i in range(1, 8)] + [np.asarray(rig.tail_end)]
    aim = turn(euler(pitch, sway, 0), np.array((0, 0, -1.0)))
    before = np.array((0, 0, 0, 1.0))
    for i in range(7):
        d = (pts[i + 1] - pts[i]) / np.linalg.norm(pts[i + 1] - pts[i])
        now = np.array([*np.cross(d, aim), 1 + d @ aim])
        now /= np.linalg.norm(now)
        n = "tail%d" % (i + 1)
        q[n] = nlerp(q[n], mul(conj(before), now), weight)
        before = now


def _solve(pose, rig, kart_scale=1.0):
    POS = rig.pos
    g = lambda k: pose.get(k, DEFAULT.get(k, 0.0))
    q = {n: np.array([0, 0, 0, 1.0]) for n in NAMES}
    q["hips"] = euler(g("hp"), g("hw"), g("hr"))
    half = euler(g("sp") / 2, g("sw") / 2, g("sr") / 2)
    q["spine"] = q["chest"] = half
    q["neck"] = euler(g("np") * .4, g("nw") * .4, g("nr") * .4)
    q["head"] = euler(g("np") * .6, g("nw") * .6, g("nr") * .6)
    move = np.array((g("hx"), g("hy"), g("hz"))) * rig.leg
    hips = POS["hips"] + move
    if pose.get("drive"):               # the seat of the kart is a fixed height
        hips[1] = (JAIME["hips"][1] + g("hy") - .068) / kart_scale + .068 * rig.seat
        hips[2] = (JAIME["hips"][2] + g("hz") + rig.seat_forward) / kart_scale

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
        off = np.array([g("l%sx" % s) * m, g("l%sy" % s), g("l%sz" % s)]) * rig.leg
        rest = POS["foot_" + s]
        ground = rest + off
        air = hips + turn(q["hips"], rest + off - POS["hips"])
        k = g("air")
        target = ground * (1 - k) + air * k
        if pose.get("drive"):           # the pedals are where Jaime's feet are
            jh = JAIME["hips"] + move / rig.leg
            jf = JAIME["foot_L"] * (m, 1, 1) + off / rig.leg
            seat = euler(-10, 0, 0) if g("wheel") else q["hips"]
            target = (jh + turn(seat, jf - JAIME["hips"]) - (0, JAIME["foot_L"][1], 0)) / kart_scale + (0, rest[1], 0)
        body = q["hips"] if k > .5 else quat((0, 1, 0), g("hw") * .5)
        d = target - hipj
        a = np.linalg.norm(POS["shin_" + s] - POS["thigh_" + s])
        b = np.linalg.norm(rest - POS["shin_" + s])
        n = np.clip(np.linalg.norm(d), .07 * rig.leg, (a + b) * .9985)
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
        if pose.get("drive") and g("wheel"):
            body = euler(-10, 0, 0)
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
    if g("ts"):
        straighten(q, rig, g("ts"), g("tsp"), g("twa") * np.sin(g("tph") * 2 * np.pi))
    return q, hips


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


def adjusted(pose, change):
    """Adds a character's posture to a pose. A tuple scales first: (factor, offset)."""
    if not change:
        return pose
    out = dict(pose)
    for k, v in change.items():
        if k == "raised":                                  # room for a big head or hat between raised arms
            for a in "LR":
                out["a%so" % a] = out.get("a%so" % a, 13) + v * float(np.clip((pose.get("a%ss" % a, 0) - 90) / 40, 0, 1))
            continue
        if k in ("aLo", "aRo") and pose.get("a" + k[1] + "s", 0) > 120:
            continue                                       # otherwise raised arms stay as they are
        f, o = v if isinstance(v, tuple) else (1, v)
        out[k] = out.get(k, DEFAULT.get(k, 0)) * f + o
    return out


def track(clip, rig, posture=None, kart_scale=1.0, size=1.0, fps=30):
    """Samples a clip: times, rotations [time, joint, xyzw], hips translations."""
    length, at = clip
    n = max(2, int(round(length * fps)) + 1)
    times = np.linspace(0, length, n)
    rot, hip = zip(*[solve(adjusted(at(t), posture), rig, kart_scale) for t in times])
    rot, hip = np.array(rot), np.array(hip) * size
    for i in range(1, n):                              # shortest path between neighbouring samples
        s = np.sign((rot[i] * rot[i - 1]).sum(1, keepdims=True))
        rot[i] *= np.where(s == 0, 1, s)
    return times, rot, hip
