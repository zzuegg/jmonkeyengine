"""Builds the airship of Baron Mandrill: decks that hang from a balloon as long as a street, high above the clouds at night.

Usage: python airship.py <resources directory of the platformer>

Coordinates are those of the game: X, Y up, Z, and the way leads towards -Z. The distances between hats and decks belong to
the depths of the falls: whoever falls h metres flies about 2 h metres far. What the markers mean is written in
org.jmonkeyengine.games.jaime.worlds.circus.CircusRules. Built with the kit of the Clockwork Carnival.
"""
import sys
from pathlib import Path

import numpy as np

import circus_props as props
from circus_props import BRASS, BULB, BUNTING, CANVAS, GOLD, NIGHT, RED, ROPE, STRIPES, WOOD, FELT
import carnival_props as kit  # noqa: E402
from carnival import Level, Station, block, string_of_bulbs, z_up  # noqa: E402
from artlib import TANGENT_MATERIALS, Part, grid_faces, join, rot_z, tube  # noqa: E402

DECK, CARPET, CREAM = "Circus/Deck", "Circus/Carpet", "Circus/Cream"
TANGENT_MATERIALS.add(DECK)

CLOUDS = -20.0
BAG = np.array([0.0, 47.0, -78.0])                             # middle of the balloon
BAG_SIZE = np.array([25.0, 20.0, 108.0])                       # half its width, height and length
GRAVITY = 32.0


def arc(a, radius, y=0.0):
    """A place around a deck: 0 is the way back (+Z), pi the way on."""
    return np.array([np.sin(a) * radius, y, np.cos(a) * radius])


def angle(a, b):
    return abs((a - b + np.pi) % (2 * np.pi) - np.pi)


def under_bag(x, z):
    """The height of the balloon above a place."""
    f = 1 - ((x - BAG[0]) / BAG_SIZE[0]) ** 2 - ((z - BAG[2]) / BAG_SIZE[2]) ** 2
    return BAG[1] - BAG_SIZE[1] * np.sqrt(max(f, 0.02))


def deck(v, name, at, radius, gaps=(0, np.pi), wide=0.55, lights=True, ropes=4, skirt=CANVAS):
    """A round deck with a railing, except where something leads away. Its top is at the height of the station."""
    s = Station(v, name, at, 0.0)
    r = radius
    s.put([(DECK, kit.turned([(r - 0.25, 0.0), (0, 0.0)], 48)),
           (NIGHT, kit.turned([(0, -2.2), (r * 0.35, -2.0), (r * 0.8, -1.1), (r - 0.1, -0.5)], 48)),
           (GOLD, kit.turned([(r - 0.12, -0.55), (r + 0.10, -0.45), (r + 0.14, -0.1), (r + 0.06, 0.05), (r - 0.27, 0.05), (r - 0.27, -0.02)], 48))])
    n = max(12, int(r * 2 * np.pi / 1.1) // 2 * 2)
    a = np.linspace(0, 2 * np.pi, n + 1)
    top = np.column_stack([np.cos(a) * (r + 0.02), np.sin(a) * (r + 0.02), 0 * a - 0.5])
    low = np.column_stack([np.cos(a) * (r - 0.15), np.sin(a) * (r - 0.15), 0 * a - 1.25])
    s.put([(skirt, kit.both_sides(kit.cloth((top[::-1], low[::-1]), lambda i: i % 2)))])
    # posts and ropes
    count = max(10, int(r * 2.2))
    posts, lines, bulbs = [], [], []

    def closed(b):
        return all(angle(b, g) > wide for g in gaps)
    for k in range(count):
        b, c = (2 * np.pi * (k + d + 0.5) / count for d in (0, 1))
        p, q = z_up(arc(b, r - 0.12)), z_up(arc(c, r - 0.12))
        if closed(b):
            posts.append(kit.turned([(0.10, 0), (0.10, 0.1), (0.05, 0.2), (0.045, 1.0), (0.09, 1.05), (0.09, 1.1), (0, 1.16)], 10).moved(p))
        if closed(b) and closed(c):
            for z in (0.5, 0.98):
                lines.append(tube([p + [0, 0, z], (p + q) / 2 + [0, 0, z - 0.10], q + [0, 0, z]], 0.032, 6, cap=False))
    # ropes up to the balloon, with light bulbs from one to the next
    hang = [2 * np.pi * (k + 0.5) / ropes for k in range(ropes)]
    ends, air = [], []
    for b in hang:
        p = arc(b, r + 0.05)
        up = under_bag(at[0] + p[0], at[2] + p[2]) - at[1] + 1.5
        air.append(tube(z_up([p + [0, -0.2, 0], np.array([p[0] * 0.86, up, p[2] * 0.86])]), 0.036, 6))
        ends.append(p + [-p[0] * 0.02, 4.6, -p[2] * 0.02])
    if lights:
        for p, q in zip(ends, ends[1:] + ends[:1]):
            string_of_bulbs(z_up(p), z_up(q), 1.1, bulbs, air, 1.0)
    # nobody bumps into these while he flies
    v.solid(name + " ropes", [(m, p.moved(z_up(at))) for m, p in [(ROPE, join(air))] + ([(BULB, join(bulbs))] if bulbs else [])], collide=False)
    s.put([(GOLD, join(posts)), (ROPE, join(lines))])
    return s


def bridge(s, a, b, width=1.7):
    """Planks from one place to another, both in the coordinates of the station."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    d = b - a
    length = np.linalg.norm(d)
    turn = np.arctan2(d[0], d[2])
    n = int(length / 0.42)
    planks = [block((width, 0.12, 0.38), (0, -0.12, 0), 0.015).moved((0, 0, 0), rot_z(turn)).moved(z_up(a + d * (k + 0.5) / n)) for k in range(n)]
    side = np.array([np.cos(turn), 0, -np.sin(turn)]) * width / 2
    lines = [tube(z_up([a + side * e + [0, h, 0], (a + b) / 2 + side * e + [0, h - drop, 0], b + side * e + [0, h, 0]]), 0.035, 6)
             for e in (-1, 1) for h, drop in ((-0.12, 0.0), (0.9, 0.15))]
    s.put([(WOOD, join(planks)), (ROPE, join(lines))])


def hat(v, name, to, at, pitch="0", yaw=np.pi, color=0, **extras):
    v.marker("hat", at, yaw, id=name, to=to, pitch=pitch, color=color, **extras)


def mangoes(v, a, b, count, lift=0.9):
    for t in np.linspace(0, 1, count):
        v.marker("mango", np.asarray(a, float) * (1 - t) + np.asarray(b, float) * t + [0, lift, 0])


def flight(v, at, pitch, speed, times, yaw=np.pi):
    """Mangoes along the way of somebody who flies out of a hat."""
    a = np.radians(pitch)
    way = np.array([np.sin(yaw) * np.sin(a), np.cos(a), np.cos(yaw) * np.sin(a)])
    p0 = np.asarray(at, float) + way * 1.55
    out = []
    for t in times:
        p = p0 + way * speed * t - [0, GRAVITY / 2 * t * t, 0]
        out.append((p, way * speed - [0, GRAVITY * t, 0]))
    return out


def fly_mangoes(v, *args, **kw):
    for p, _ in flight(v, *args, **kw):
        v.marker("mango", p)


def circle(v, at, radius, count):
    for b in np.arange(count) * 2 * np.pi / count:
        v.marker("mango", np.asarray(at, float) + arc(b, radius) + [0, 0.9, 0])


def light(v, at, radius=11, r=26.0, g=14.0, b=5.6):
    v.marker("light", at, radius=float(radius), r=r, g=g, b=b)


# ------------------------------------------------------------------------------------------------------------ the ship

def balloon(v):
    """The balloon: gores of cloth between seams that are pulled in, with fins at its end and a painted eye at its front."""
    gores, per, rows = 28, 4, 72
    n = gores * per
    t = np.linspace(0, np.pi, rows + 1)
    a = np.linspace(0, 2 * np.pi, n + 1)
    pull = 1 - 0.030 * (1 - np.abs(np.sin(a * gores / 2)))
    along, round_ = -np.cos(t), np.sin(t) ** 0.82
    pieces = []
    for part in range(6):                                      # so that not all of it is always drawn
        i0, i1 = part * rows // 6, (part + 1) * rows // 6
        pos, tri, green = [], [], []
        for k in range(n):
            base = len(pos)
            for i in range(i0, i1 + 1):
                for kk in (k, k + 1):
                    pos.append((np.cos(a[kk]) * round_[i] * pull[kk] * BAG_SIZE[0], along[i] * BAG_SIZE[2], np.sin(a[kk]) * round_[i] * pull[kk] * BAG_SIZE[1]))
                    green.append((k // per) % 2)
            for i in range(i1 - i0):
                q = base + i * 2
                tri += [(q, q + 1, q + 3), (q, q + 3, q + 2)]
        p = Part(pos, tri)
        area = np.linalg.norm(np.cross(p.pos[p.tri[:, 1]] - p.pos[p.tri[:, 0]], p.pos[p.tri[:, 2]] - p.pos[p.tri[:, 0]]), axis=1)
        p = Part(p.pos, p.tri[area > 1e-6])
        if (p.normal * p.pos).sum() < 0:
            p = Part(p.pos, p.tri[:, ::-1])
        # smooth along and around, crisp only where the seams are
        rough = p.pos / BAG_SIZE[[0, 2, 1]] ** 2
        normal = 0.45 * p.normal + 0.55 * rough / np.linalg.norm(rough, axis=1, keepdims=True)
        p.normal = normal / np.linalg.norm(normal, axis=1, keepdims=True)
        pieces.append(p.with_color(g=np.array(green, float)).moved(z_up(BAG)))
    for k, p in enumerate(pieces):
        v.solid(f"balloon {k}", [(CANVAS, p)], collide=False)
    hoops = []
    for z in np.linspace(-0.8, 0.8, 9):
        f = np.sqrt(1 - z * z) ** 0.82
        hoops.append(tube(np.column_stack([np.cos(a) * f * BAG_SIZE[0] * 1.004, 0 * a + z * BAG_SIZE[2], np.sin(a) * f * BAG_SIZE[1] * 1.004]), 0.16, 6, cap=False).moved(z_up(BAG)))
    v.solid("hoops", [(GOLD, join(hoops))], collide=False)
    fins = []
    for turn in (0.0, np.pi / 2, np.pi, 1.5 * np.pi):
        c, s = np.cos(turn), np.sin(turn)
        shape = np.array([(10, 70), (30, 92), (31, 112), (8, 104)], float)
        for e in (-0.35, 0.35):
            side = np.array([-s, 0, c]) * e
            p = np.array([np.array([c * x, -y, s * x]) + side for x, y in shape])       # the end of the ship is where Jaime arrives
            fins.append(Part(p, [(0, 1, 2), (0, 2, 3)] if e > 0 else [(0, 2, 1), (0, 3, 2)]).moved(z_up(BAG)))
    v.solid("fins", [(RED, join(fins))], collide=False)
    # a row of lamps along its belly
    for side in (-1, 1):
        bulbs, lines = [], []
        points = []
        for z in np.linspace(4, -160, 15):
            points.append(np.array([side * 9.0, under_bag(side * 9.0, z) - 0.5, z]))
        for p, q in zip(points, points[1:]):
            string_of_bulbs(z_up(p), z_up(q), 1.6, bulbs, lines, 2.0)
        v.solid(f"belly lamps {side}", [(BULB, join(bulbs)), (ROPE, join(lines))], collide=False, shadow=False)


def clouds(v):
    r = np.concatenate([np.linspace(0, 150, 61), 150 * (1100 / 150) ** np.linspace(0.04, 1, 34)])
    a = np.linspace(0, 2 * np.pi, 129)
    pos = np.stack([np.cos(a)[None] * r[:, None], np.sin(a)[None] * r[:, None] + 78, np.full((len(r), len(a)), CLOUDS)], -1).reshape(-1, 3)
    tri = grid_faces(len(r), len(a))
    cross = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])
    tri = tri[np.linalg.norm(cross, axis=1) > 1e-9]
    p = Part(pos, tri if cross[:, 2].mean() > 0 else tri[:, ::-1], None, np.tile([0, 0, 1.0], (len(pos), 1)))
    v.solid("cloud sea", [("Circus/CloudSea", p)], collide=False)


# ----------------------------------------------------------------------------------------------------------- the decks

def arrival(v):
    """A short fall is a short flight."""
    s = deck(v, "arrival", (0, 0, 0), 8.0, gaps=(np.pi,), wide=0.75)
    v.marker("spawn", (0, 0.1, 5.0), np.pi)
    v.marker("checkpoint", (-3.6, 0, 1.0), np.pi)
    v.marker("travel", (4.6, 0, 3.6), np.pi, world="LanternHarbor")
    v.marker("friend", (-2.4, 0, -2.4), 0.5, who="Pip", says="The hats! They all lead to other hats, and you come out as fast as you went in.|So if you want to fly far, fall deep!")
    s.prop("Carnival/Booth", (4.9, 0, -2.8), -np.pi / 2 + np.pi)
    s.prop("Carnival/Balloons", (-5.6, 0, -2.0))
    # a gate
    for x in (-3.0, 3.0):
        s.put([(STRIPES, props.ball(0.38, (0, 0, 4.7), 2)), (GOLD, kit.turned([(0.45, 0), (0.45, 0.3), (0.2, 0.42), (0.16, 4.3), (0.3, 4.36), (0, 4.4)], 16))], (x, 0, -6.4))
    t = np.linspace(0, np.pi, 21)
    curve = np.column_stack([np.cos(t) * 3.0, 0 * t + 6.4, 4.5 + np.sin(t) * 1.3])
    s.put([(RED, tube(curve, 0.17, 10)), (BULB, join([props.ball(0.09, p + [0, -0.22, 0], 1) for p in curve[1:-1]]))])
    light(v, (0, 4.2, 0))
    s.finish()
    hat(v, "a", "b", (0, -7, -12.8), color=0)
    hat(v, "b", "a", (4.6, 0.6, -12.8), "45", color=0)
    mangoes(v, (0, 0, 3), (0, 0, -6), 5)
    mangoes(v, (0, -1.6, -12.4), (0, -5.0, -12.8), 3, 0)
    fly_mangoes(v, (4.6, 0.6, -12.8), 45, 20.5, np.linspace(0.12, 0.8, 6))


def tower(v):
    """The second deck, and the tower beside it from which one dives."""
    s = deck(v, "crossing", (0, 0, -31), 8.0, gaps=(0, np.pi, -np.pi / 2), wide=0.62)
    v.marker("checkpoint", (3.4, 0, -29.0), np.pi)
    s.prop("Carnival/Lamp", (-3.8, 0, -3.8))
    v.marker("hopper", (1.5, 0, -33), radius=5.0)
    circle(v, (0, 0, -31), 5.4, 8)
    light(v, (0, 4.2, -31))
    bridge(s, (-7.7, 0, 0), (-14.6, 0, 0))
    s.finish()
    mangoes(v, (-7, 0, -31), (-14, 0, -31), 5)
    at = np.array([-20.0, 0, -31])
    s = deck(v, "tower", at, 5.8, gaps=(np.pi / 2,), wide=0.5)
    high, inner, outer = 11.0, 1.1, 2.9
    # the ramp winds around the mast, starts where the bridge ends, and is flat where it meets the board
    n = 100
    end = 5 * np.pi + 0.5
    a = np.linspace(np.pi / 2, end, n + 1)
    climb = 5 * np.pi - 0.75 - np.pi / 2
    f = np.clip((a - np.pi / 2) / climb, 0, 1)
    ramp, edges = [], []
    for low, flip in ((0.0, False), (-0.16, True)):
        pos = np.stack([np.stack([np.sin(a) * r, f * high + low, np.cos(a) * r], -1) for r in (inner, outer)])
        p = Part(z_up(pos).reshape(-1, 3), grid_faces(2, n + 1))
        if (p.normal[:, 2].mean() < 0) != flip:
            p = Part(p.pos, p.tri[:, ::-1])
        ramp.append(p)
    for h, r in ((-0.08, 0.10), (0.95, 0.045)):
        closed = a < 5 * np.pi - 0.48                          # open towards the board
        edges.append(tube(z_up(np.column_stack([np.sin(a) * outer, f * high + h, np.cos(a) * outer])[(0 if h < 0 else 6):closed.sum()]), r, 8))
    edges.append(tube(z_up([arc(end, inner, high), arc(end, inner, high + 0.95), arc(end, outer, high + 0.95), arc(end, outer, high)]), 0.045, 8))
    rails = [tube(z_up([arc(b, outer, h * high), arc(b, outer, h * high + 0.95)]), 0.03, 6) for b, h in list(zip(a[closed], f[closed]))[8::5]]
    s.put([(RED, join(ramp)), (GOLD, join(edges + rails)), (STRIPES, kit.turned([(0.55, 0), (0.55, high + 0.0)], 24).with_color(g=0.0))])
    # the board at the top, with the way down open towards -Z
    top = np.array([0, high, 0])
    s.put([(WOOD, block((2.6, 0.2, 4.3), (0, high - 0.21, -4.55))), (GOLD, block((2.7, 0.10, 0.12), (0, high - 0.12, -6.7)))])
    s.put([(GOLD, join([tube(z_up([(x, high, -3.0), (x, high + 1.0, -3.0), (x, high + 1.0, -5.4), (x, high, -5.4)]), 0.04, 8) for x in (-1.25, 1.25)]))])
    light(v, at + [0, 4.0, 3.4], 9)
    light(v, at + [0, high + 3.0, -2.0], 9)
    s.finish()
    for b in np.linspace(0.12, 0.9, 9):
        k = np.pi / 2 + b * climb
        v.marker("mango", at + arc(k, 2.0, b * high + 0.9))
    circle(v, at, 4.4, 8)
    hat(v, "dive", "up", at + [0, -1.2, -11.6], color=1)
    nest = np.array([-30.5, 8.0, -36.8])
    start = (-30.5, 0.4, -26.0)
    hat(v, "up", "dive", start, "20", color=1)
    for k, (p, d) in enumerate(flight(v, start, 20, 26.5, (0.22, 0.50, 0.80))):
        # the ring looks along the flight
        v.marker("ring", p, np.pi, order=k + 1, group="rings", radius=1.8, wings=0)
    s = deck(v, "nest", nest, 3.6, gaps=(0, np.pi / 2), wide=0.8, ropes=3, lights=False)
    light(v, nest + [0, 3.0, 0], 8)
    circle(v, nest, 2.4, 6)
    v.marker("lantern", nest + [0, 1.0, 0], id="rings", name="High Diver", group="rings")
    s.finish()


def middle(v):
    """A deep fall is a long flight, and an endless one the longest."""
    hat(v, "c", "d", (0, -13, -45.5), color=2)
    hat(v, "d", "c", (4.6, 0.6, -45.5), "45", color=2)
    fly_mangoes(v, (4.6, 0.6, -45.5), 45, 27.5, np.linspace(0.12, 1.1, 8))
    mangoes(v, (0, -3, -44.6), (0, -10.5, -45.5), 5, 0)
    s = deck(v, "middle", (0, 0, -76), 9.6, gaps=(0, np.pi), wide=0.6, ropes=6)
    v.marker("checkpoint", (-4.2, 0, -72.5), np.pi)
    v.marker("lantern", (4.6, 1.0, -75.0), id="hats", name="Hats Off")
    v.marker("hopper", (-3, 0, -79), radius=6.0)
    v.marker("hopper", (3.4, 0, -80), radius=6.0)
    s.put([(m, p) for m, p in kit.tent_roof(3.0, 2.2, 3.1, 12)], (-5.6, 0, 1.0))
    s.put([(GOLD, join([kit.bar(z_up(arc(b, 2.8)), z_up(arc(b, 2.8, 3.1)), 0.12) for b in np.arange(6) * np.pi / 3]))], (-5.6, 0, 1.0))
    s.prop("Carnival/Cart", (-5.6, 0, 1.0), 0.6)
    s.prop("Carnival/Lamp", (6.2, 0, 3.4))
    light(v, (0, 4.4, -76), 13)
    s.finish()
    for a in np.arange(10) * np.pi / 5:
        v.marker("mango", np.array([0, 0.9, -76]) + arc(a, 5.4))
    hat(v, "e", "f", (0, -2.5, -91), color=3)
    hat(v, "f", "e", (0, 9, -91), "180,90", color=3, after=5)
    mangoes(v, (0, 0.6, -91), (0, 6, -91), 5, 0)
    fly_mangoes(v, (0, 9, -91), 90, 28, np.linspace(0.08, 0.5, 5))


def workshop(v):
    """The deck where the endless fall ends, and the cannon beside it."""
    s = deck(v, "landing", (0, 0, -113), 9.0, gaps=(0, np.pi, -np.pi / 2), wide=0.62, ropes=6)
    v.marker("checkpoint", (-3.4, 0, -115), np.pi)
    v.marker("friend", (-5.4, 0, -109.0), 1.2, who="Gogo", says="The baron locked a lantern in that cage, up there.|That cannon could reach it, if somebody whipped the hats around.")
    s.put([(GOLD, kit.turned([(2.7, -0.3), (2.75, 0), (2.6, 0.03)], 32)), (RED, kit.turned([(0, -0.5), (1.6, -0.5), (2.7, -0.28)], 32)), (DECK, kit.turned([(2.62, 0.02), (0, 0.02)], 32)),
           (GOLD, kit.turned([(0.5, -3.4), (0.3, -3.1), (0.24, -0.5)], 20))], (0, 3.4, 5.0))
    v.marker("lantern", (0, 4.5, -109.0), id="faller", name="Frequent Faller")
    s.prop("Carnival/Lamp", (6.0, 0, 3.0))
    light(v, (0, 4.4, -115), 13)
    bridge(s, (-8.7, 0, 0), (-15.4, 0, 0))
    s.finish()
    mangoes(v, (-8, 0, -113), (-15, 0, -113), 5)
    circle(v, (0, 0, -109), 3.4, 8)
    at = (-23.0, 0, -113)
    s = deck(v, "cannon deck", at, 8.0, gaps=(np.pi / 2,), wide=0.4)
    light(v, np.array(at) + [0, 4.6, 0], 13)
    s.finish()
    # everything here is given in a station that looks away from the ship
    c = Station(v, "cannon", at, -np.pi / 2)
    c.put([(NIGHT, block((2.4, 0.9, 3.6), (-4, 0, -4.4))), (GOLD, block((2.5, 0.10, 3.7), (-4, 0.84, -4.4)))])
    c.marker("cannon", (-4, 2.15, -3.2), every=3.0)
    for name, to, p, pitch, yaw in (("c1", "c2", (-4, 1.85, 2.2), "90", np.pi), ("c2", "c1", (3.4, 1.0, 3.6), "0,45,90", 0.0),
                                    ("c3", "c4", (3.4, 0.4, 18.4), "0", 0.0), ("c4", "c3", (3.4, 1.0, -3.6), "90,45,0", 0.0)):
        hat(v, name, to, c.world(p), pitch, c.yaw + yaw, color=0 if name in ("c1", "c2") else 2)
    c.marker("cage", (3.4, 7.4, -3.6), group="cage")
    c.lantern("cage", "Free as a Bird", (-0.4, 1.0, 0.6), group="cage")
    c.finish()
    mangoes(v, (-20, 0, -117), (-27, 0, -112), 5)
    circle(v, (-23, 0, -113), 6.4, 8)


def ring(v):
    """The ring of the last fight, with places for those who came to see it."""
    hat(v, "g", "h", (0, -9, -127), color=1)
    hat(v, "h", "g", (4.4, 1.0, -118.6), "0,45", color=1)
    mangoes(v, (0, -2, -126.4), (0, -7, -127), 4, 0)
    middle_ = np.array([0, 0, -147.0])
    s = deck(v, "ring", middle_, 15.5, gaps=(0,), wide=0.55, ropes=8, skirt=STRIPES)
    # the curb, open where Jaime lands
    red, gold = [], []
    for k in range(36):
        b = 2 * np.pi * (k + 0.5) / 36
        if angle(b, 0) > 0.62:
            (red if k % 2 else gold).append(block((2.5, 0.5, 0.55), (0, 0, 0), 0.06).moved((0, 0, 0), rot_z(b)).moved(z_up(arc(b, 13.9))))
    s.put([(RED, join(red)), (GOLD, join(gold))])
    star = []
    for k in range(5):
        b = 2 * np.pi * k / 5 + np.pi
        tip, left, right = arc(b, 6.0), arc(b - np.pi / 5, 2.5), arc(b + np.pi / 5, 2.5)
        for q in (left, right):
            tri = np.array([z_up(np.array([0, 0.010, 0])), z_up(tip + [0, 0.010, 0]), z_up(q + [0, 0.010, 0])])
            if np.cross(tri[1] - tri[0], tri[2] - tri[0])[2] < 0:
                tri = tri[[0, 2, 1]]
            star.append(Part(tri, [(0, 1, 2)]))
    s.put([(CREAM, join(star)), (CARPET, kit.turned([(12.9, 0.004), (0, 0.004)], 64)), (CREAM, kit.turned([(13.15, 0.005), (12.9, 0.005)], 64)),
           (CREAM, kit.turned([(7.4, 0.007), (7.1, 0.007)], 64))])
    # the podium of the second trick
    podium = np.array([0, 5.0, -17.5])
    s.put([(RED, kit.turned([(0, -7.6), (0.9, -7.2), (1.0, -5), (1.7, -4.4), (1.3, -1.6), (1.5, -0.5)], 32)),
           (GOLD, kit.turned([(1.5, -0.5), (1.9, -0.42), (1.95, -0.05), (1.9, 0), (0, 0)], 32)),
           (GOLD, kit.turned([(1.0, -5.05), (1.75, -4.9), (1.75, -4.4), (1.6, -4.35)], 32))], podium)
    v.marker("podium", middle_ + podium)
    # curtains behind it
    b = np.linspace(np.pi - 0.95, np.pi + 0.95, 449)
    fold = 23.5 + 0.42 * np.sin(b * 66) + 0.25 * np.sin(b * 22)
    high = 11 + 3.5 * np.cos((b - np.pi) / 0.95 * np.pi / 2)
    top = z_up(np.column_stack([np.sin(b) * fold, high, np.cos(b) * fold]))
    low = z_up(np.column_stack([np.sin(b) * fold, 0 * b - 2.5, np.cos(b) * fold]))
    # it casts no shadow, because the light that brushes along its folds would draw the shadow map on them
    v.solid("curtain", [(STRIPES, kit.both_sides(kit.cloth((top, low), lambda i: (i // 32) % 2), 0).moved(z_up(middle_))),
                        (GOLD, join([tube(top, 0.14, 8), tube(low, 0.10, 8)]).moved(z_up(middle_)))], shadow=False)
    # steps for the audience at both sides
    seats = 0
    for side in (-1, 1):
        for row in range(4):
            r0, y = 16.4 + row * 1.5, 0.5 + row * 0.75
            c = np.linspace(-0.72, 0.72, 25) + side * np.pi / 2
            shape = [(r0, y - 1.3), (r0, y), (r0 + 1.5, y), (r0 + 1.5, y - 1.3), (r0, y - 1.3)]
            for (ra, ya), (rb, yb) in zip(shape[:-1], shape[1:]):
                pos = np.stack([np.stack([np.sin(c) * r, 0 * c + h, np.cos(c) * r], -1) for r, h in ((ra, ya), (rb, yb))])
                p = Part(z_up(pos).reshape(-1, 3), grid_faces(2, 25))
                out = np.array([yb - ya, ra - rb])             # away from the wood, in radius and height
                mid = p.pos[p.tri].mean(1)
                rad = mid[:, :2] / np.linalg.norm(mid[:, :2], axis=1, keepdims=True)
                f = np.cross(p.pos[p.tri[:, 1]] - p.pos[p.tri[:, 0]], p.pos[p.tri[:, 2]] - p.pos[p.tri[:, 0]])
                if ((f[:, :2] * rad).sum(1) * -out[0] + f[:, 2] * -out[1]).sum() < 0:
                    p = Part(p.pos, p.tri[:, ::-1])
                s.put([(WOOD if ya == yb else NIGHT, p)])
            for q in np.linspace(-0.66, 0.66, 9 + row) + (row % 2) * 0.03 + side * np.pi / 2:
                v.marker("seat", middle_ + arc(q, r0 + 0.75, y), q + np.pi)
                seats += 1
    print("seats", seats)
    s.finish(0.9)
    v.marker("checkpoint", middle_ + [3.0, 0, 13.4], np.pi)
    v.marker("baron", middle_, 0.0, radius=12.6)
    v.marker("shaft", (0, 47, -147), radius=7.0)
    v.marker("lantern", middle_ + [0, 1.0, 5.0], id="baron", name="The Last Trick", group="baron")
    for x in (-8, 8):
        light(v, middle_ + [x, 5.5, 0], 14, 34, 18, 8)
    light(v, middle_ + [0, 9.0, -14.5], 11, 30, 12, 8)


def main():
    resources = Path(sys.argv[1])
    props.write_models(resources)
    v = Level()
    v.marker("killzone", (0, CLOUDS - 4, 0), height=CLOUDS - 4.0)
    balloon(v)
    clouds(v)
    arrival(v)
    tower(v)
    middle(v)
    workshop(v)
    ring(v)
    v.marker("lantern", (2.4, 1.0, -1.5), id="mangoes", name="A Hundred Flying Mangoes", group="mangoes")
    print("mangoes", sum(n.get("extras", {}).get("kind") == "mango" for n in v.g.nodes))
    v.g.write(resources / "Levels" / "AirshipCircus" / "AirshipCircus.gltf")


if __name__ == "__main__":
    main()
