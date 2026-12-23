"""Builds the hub, Lantern Harbor: a town on piles in a foggy night, and everything that light does in it.

Usage: python lantern_harbor.py <resources directory of the platformer>
Coordinates are Blender's (X east, Y north, Z up, metres). North is -Z in the game. All floors of the town are at height 0.

Kinds that only the harbor has: beacon (height, reach), stand (id, radius, lantern, rack), timber, fogstone, mistray (x, y, z,
period), hushling, wickmoth, house (lights its windows), dweller (who), mirror (id of its stand, turn, reach), lamp (height,
reach, group), keeper, musician (who, place, turn), conductor (group), home (who, world, says), toychest (world).
"""
import sys
from pathlib import Path

import numpy as np

import harbor_props as props
from artlib import Gltf, Part, basis, grid_faces, rot_z, unit
from volume import Volume, chunks

SEA = -2.0
SQUARE = 13.0
# x0, y0, x1, y1 of every deck
WEST, EAST = (-50, -12, -28, 12), (28, -12, 50, 12)
NORTH_WEST, NORTH_EAST = (-40, 26, -14, 48), (14, 26, 40, 48)
FAR_WEST, FAR_EAST = (-72, -6, -60, 6), (72, 2, 80, 10)
DUNES, CLOUDS = (-64, 41, -52, 53), (52, 41, 64, 53)
JETTY, BERTH, FOG_DECK = (19, -11, 25, -5), (30, -40, 44, -27), (-52, 27, -46, 33)
LIGHTHOUSE = (0.0, 66.0)
ROCK_TOP = 0.9


class Town:
    """Collects the nodes of the level."""

    def __init__(self, rng):
        self.g = Gltf()
        self.rng = rng

    def marker(self, kind, label, pos, turn=None, **extras):
        self.g.node(label, pos=pos, rot=turn, extras={"kind": kind, **extras})

    def prop(self, asset, pos, turn=0.0, scale=1.0, **extras):
        self.g.node(asset.split("/")[-1], pos=pos, rot=turn, scale=scale, extras={"asset": f"Models/{asset}.gltf", **extras})

    def meshes(self, name, parts, pos=None, turn=None, **extras):
        self.g.node(name, self.g.mesh(name, parts), pos=pos, rot=turn, extras=extras or None)

    def deck(self, name, area, rails=(), ramps=()):
        self.meshes(name, props.deck(*area, self.rng, rails))
        for x, y, turn in ramps:
            self.meshes(name + " ramp", props.ramp(5.5, -SEA + 0.9, 2.4, self.rng), (x, y, -0.02), turn)

    def pier(self, a, b):
        """Timber that sleeps in the water between two points, one plank for each metre."""
        a, b = np.array([*a, 0.0]), np.array([*b, 0.0])
        n = int(round(np.linalg.norm(b - a)))
        d = unit(b - a)
        for k in range(n):
            self.g.node("timber", pos=a + (b - a) * (k + 0.5) / n, rot=np.arctan2(d[0], -d[1]),
                        extras={"kind": "timber", "asset": "Models/Harbor/Plank.gltf", "moves": True, "collide": False})

    def stand(self, name, x, y, radius, turn=0.0, z=0.0, asset="Stand", **extras):
        self.prop("Harbor/" + asset, (x, y, z), turn, kind="stand", id=name, radius=float(radius), **extras)

    def house(self, color, x, y, turn=0.0, z=0.0):
        self.prop("Harbor/House" + color, (x, y, z), turn, kind="house", moves=True)

    def lamps(self, a, b, sag=0.7):
        """A string of paper lamps, with a post at both ends if they start on the floor."""
        ropes, paper = props.lamp_string(np.array(a, float), np.array(b, float), self.rng, sag)
        self.meshes("lamps", ropes + paper, kind="house", collide=False, shadow=False)

    def post(self, x, y, height=3.4):
        self.meshes("post", props.finish([(props.DARK, [props.beam((0, 0, -0.2), (0, 0, height), 0.16, 0.16, self.rng, 0.03),
                                                       props.tail((0, 0, height - 0.05), props.X, 0.4, 0.045)])], 0.0), (x, y, 0))
        return x, y, height - 0.1

    def mist(self, kind, at, **extras):
        self.prop("Harbor/" + ("MistRay" if kind == "mistray" else "FogStone"), (*at, 0), kind=kind, moves=True, collide=False, **extras)

    def mangoes(self, a, b, count, lift=0.9):
        a, b = np.asarray(a, float), np.asarray(b, float)
        for k in range(count):
            p = a + (b - a) * (k / max(1, count - 1))
            self.marker("mango", "mango", (p[0], p[1], (p[2] if len(p) > 2 else 0) + lift))

    def ring(self, x, y, radius, count, z=0.0):
        for k in range(count):
            a = k * 2 * np.pi / count
            self.marker("mango", "mango", (x + np.cos(a) * radius, y + np.sin(a) * radius, z + 0.9))

    def dweller(self, who, x, y, turn=0.0):
        self.marker("dweller", f"dweller {who}", (x, y, 0), turn, who=who)


def square(t):
    quay = props.lathe([(0.0, -11), (SQUARE + 0.5, -11), (SQUARE + 0.25, -0.5), (SQUARE + 0.3, -0.42), (SQUARE + 0.3, -0.12),
                        (SQUARE + 0.18, 0.0), (0.0, 0.0)], 72)
    # A flat ring of floor needs corners in between, or the light on it changes in long wedges
    r = np.linspace(SQUARE + 0.18, 2.5, 9)
    floor = props.lathe(np.column_stack([r, 0 * r + 0.004]), 72)
    t.meshes("quay", props.finish([(props.STONE, [quay, floor])], rays=8))
    t.meshes("square ramp", props.ramp(5.5, -SEA + 0.9, 3.0, t.rng), (-5.0, -SQUARE + 0.75, -0.02))
    t.prop("Harbor/Beacon", (0, 0, 0), kind="beacon", height=4.0, reach=15.0)
    t.marker("spawn", "spawn", (0, -9.5, 0.02), np.pi)
    t.stand("rack", 4.6, -5.6, 5.0, -0.6, asset="Rack", rack=1)
    t.stand("jetty", 8.4, -5.2, 11.5, -np.pi / 2)
    t.marker("travel", "travel Mango Cove", (-8.2, -7.0, 0), 0.8, world="MangoCove")
    # The first lantern: three steps from the rack to the stand, and the way to it rises
    t.deck("jetty", JETTY, ramps=[(22, -11, 0)])
    t.pier((10.9, -8), (18.9, -8))
    t.marker("lantern", "lantern jetty", (22.5, -8, 0.95), id="jetty", name="The First Light Home")
    t.prop("Harbor/Rowboat", (17.0, -13.0, SEA + 0.35), 0.5)
    t.prop("Harbor/Keeper", (3.9, 4.4, 0), 2.4, kind="keeper", moves=True)
    t.prop("Harbor/ToyChest", (8.3, 4.4, 0), -0.53, kind="toychest", moves=True, world="ToyBox")
    ends = []
    for k in range(8):
        a = np.pi / 8 + k * np.pi / 4
        ends.append(t.post(np.cos(a) * 11.6, np.sin(a) * 11.6))
    for k in range(8):
        if k not in (5,):
            t.lamps(ends[k], ends[(k + 1) % 8], 0.8)
    for x, y, s in ((-3.6, 11.2, 0.2), (-4.7, 10.9, 1.1), (6.6, -10.6, 2.0)):
        t.prop("Cove/Barrel", (x, y, 0), s)
    t.prop("Cove/Crate", (-4.1, 9.9, 0), 0.4)
    t.ring(0, 0, 4.4, 10)
    t.prop("Cove/Signpost", (3.2, -10.6, 0), -0.3)
    # Four piers, one to each quarter
    t.pier((-12.7, 0), (-28, 0))
    t.pier((12.7, 0), (28, 0))
    t.pier((-7.2, 10.4), (-17.5, 26))
    t.pier((7.2, 10.4), (17.5, 26))
    for a, b in (((-15, 0), (-26, 0)), ((15, 0), (26, 0)), ((-8.5, 12.5), (-16.5, 24.5)), ((8.5, 12.5), (16.5, 24.5))):
        t.mangoes(a, b, 5)


def west(t):
    """Fishers' Quarter: nets, a mast to climb, the balloon to Canopy City and Pip's house."""
    x0, y0, x1, y1 = WEST
    t.deck("fishers", WEST, [((x0, y0), (x1, y0)), ((x1, y0), (x1, -2)), ((x1, 2), (x1, y1)), ((x0, -12), (x0, -2)), ((x0, 2), (x0, 12)), ((x0, y1), (-48.6, y1))],
           [(-37, y1, np.pi)])
    t.stand("west", -31.0, 3.2, 17, np.pi / 2)
    t.house("Teal", -34, 9.0 - 0.2, 0.0)
    t.marker("home", "home Pip", (-35.6, 5.2, 0), 0.4, who="Pip", world="CanopyCity",
             says="We did it, big one! My own door, exactly my size!|Well. Almost my size. I use the keyhole.")
    t.house("Ochre", -44.5, -7.6, np.pi / 2 + 0.05)
    t.house("Coral", -34.5, -8.4, np.pi)
    t.marker("travel", "travel Canopy City", (-46.2, 7.6, 0), 1.2, world="CanopyCity")
    for x, y, a in ((-40.3, 9.6, 0.1), (-40.5, -10.2, 0.0)):
        t.prop("Harbor/NetRack", (x, y, 0), a)
    t.prop("Harbor/Rowboat", (-39.5, -14.5, SEA + 0.35), 1.8)
    t.prop("Harbor/Rowboat", (-52.5, -9.5, SEA + 0.35), 0.2)
    t.mangoes((-31, -1.5), (-37, -1.5), 4)
    t.mangoes((-43, 2.2), (-49, 2.2), 4)
    # The mast: small floors around a pole, each a jump above the last
    mx, my = -40.0, 0.0
    parts = [(props.DARK, [props.tube([[0, 0, -9], [0, 0, 11.4]], [0.34, 0.2], 14, (2, 0.6)), props.tail((0, 0, 11.3), -props.X, 0.9, 0.08)])]
    for k in range(7):
        a, z = 0.4 + k * 1.75, 1.15 + k * 1.25
        wood = [props.beam((0.15, s * 0.8, -0.06), (2.7, s * 0.8, -0.06), 0.78, 0.12, t.rng, 0.02) for s in (-1, 0, 1)]
        dark = [props.beam((0.1, 0, -1.0), (1.8, 0, -0.18), 0.12, 0.12, t.rng, 0.02), props.beam((2.3, -1.1, -0.18), (2.3, 1.1, -0.18), 0.12, 0.12, t.rng, 0.02)]
        if k:  # a rail at the outer end stops whoever arrives too fast
            dark += [props.beam((2.62, s * 1.12, -0.1), (2.62, s * 1.12, 0.72), 0.13, 0.13, t.rng, 0.02) for s in (-1, 1)]
            dark.append(props.beam((2.62, -1.2, 0.55), (2.62, 1.2, 0.55), 0.10, 0.16, t.rng, 0.02))
        parts += [(props.WOOD, [p.moved((0, 0, z), rot_z(a)) for p in wood]), (props.DARK, [p.moved((0, 0, z), rot_z(a)) for p in dark])]
        if k in (1, 3, 5):
            t.marker("mango", "mango", (mx + np.cos(a) * 1.5, my + np.sin(a) * 1.5, z + 0.9))
    parts += [(m, [q.moved((0, 0, 9.7)) for q in p]) for m, p in props.merged([(props.WOOD, [props.beam((x, -1.5, -0.06), (x, 1.5, -0.06), 0.42, 0.12, t.rng, 0.02) for x in np.linspace(0.45, 2.6, 6)])])]
    t.meshes("mast", props.finish(props.merged(parts), 0.0, rays=10), (mx, my, 0))
    t.marker("lantern", "lantern mast", (mx + 1.5, my, 10.65), id="mast", name="Up the Fishers' Mast")
    for x, y in ((x0 + 0.5, y0 + 0.5), (x1 - 0.5, y1 - 0.5)):
        t.lamps((mx, my, 9.2), t.post(x, y), 1.4)
    for x, y, k in ((-47.5, -2.9, "Barrel"), (-48.3, -3.7, "Barrel"), (-31.5, -3.9, "Crate"), (-29.6, 9.8, "Barrel")):
        t.prop("Cove/" + k, (x, y, 0), x)
    t.dweller("Granny", -37.2, -4.6, 0.8)
    t.dweller("Lamplighter", -42.8, 8.0, -0.4)
    # Farther out, for the lanterns of later worlds
    t.deck("far west", FAR_WEST, [((-72, -6), (-60, -6)), ((-72, -6), (-72, 6)), ((-72, 6), (-60, 6))], [(-66, -6, 0)])
    t.pier((-50, 0), (-60, 0))
    t.stand("far west", -62, 3.0, 14, np.pi / 2)
    t.marker("travel", "travel Clockwork Carnival", (-68, 0, 0), 1.57, world="ClockworkCarnival")
    t.prop("Harbor/Crane", (-69.5, -3.8, 0), 0.6)
    t.ring(-66, 0, 3.4, 8)
    # Walk on fog: these stones are only there in the dark
    t.deck("fog deck", FOG_DECK)
    for x, y in ((-47.6, 15.0), (-50.2, 18.5), (-48.2, 22.2)):
        t.mist("fogstone", (x, y))
        t.marker("mango", "mango", (x, y, 0.95))
    t.marker("lantern", "lantern fog", (-49, 31, 0.95), id="fog", name="Leave the Light Behind")
    t.marker("hushling", "hushling", (-44.0, 19.0, 1.4))


def north_west(t):
    """Boat builders: Lulu's house, the balloon to the Sunken Temple and the first mirror."""
    x0, y0, x1, y1 = NORTH_WEST
    t.deck("boat builders", NORTH_WEST, [((x0, y0), (-21, y0)), ((x0, y0), (x0, 44.6)), ((x0, y1), (-22, y1)), ((x1, y0), (x1, 34)), ((x1, 36), (x1, 44))],
           [(x0, 32, np.pi / 2 * -1)])
    t.stand("north west", -19.5, 30.0, 20, 0.0)
    t.house("Coral", -35.5, 31.0, np.pi / 2 - 0.1)
    t.marker("home", "home Lulu", (-31.0, 32.2, 0), 1.4, who="Lulu", world="SunkenTemple",
             says="Smell that? Salt, tar and fresh bananas. Home!|My nose fits through the door if I turn it sideways.")
    t.house("Indigo", -27.0, 44.0, 0.0)
    t.house("Teal", -35.5, 42.5, 0.4)
    t.marker("travel", "travel Sunken Temple", (-17.8, 37.5, 0), -0.8, world="SunkenTemple")
    # A boat on trestles that never gets finished
    t.prop("Harbor/Ship", (-26.5, 35.5, 1.35), 1.35, 0.8)
    for s in (-1, 1):
        at = np.array([-26.5, 35.5, 0]) + rot_z(1.35) @ np.array([0, s * 1.5, 0])
        t.meshes("trestle", props.finish([(props.DARK, [props.beam((-0.9, 0, 0), (-0.3, 0, 0.8), 0.14, 0.14, t.rng), props.beam((0.9, 0, 0), (0.3, 0, 0.8), 0.14, 0.14, t.rng),
                                                        props.beam((-0.7, 0, 0.62), (0.7, 0, 0.62), 0.16, 0.16, t.rng)])], 0.0), at, 1.35)
    t.stand("mirror west", -21.0, 45.6, 5, 0.0)
    t.prop("Harbor/Mirror", (-19.0, 47.0, 0), kind="mirror", moves=True, id="mirror west", turn=0.0, reach=34.0)
    t.deck("dunes", DUNES, [((-64, 41), (-52, 41)), ((-64, 41), (-64, 53)), ((-64, 53), (-52, 53))], [(-58, 41, 0)])
    t.pier((-40, 47), (-52, 47))
    t.stand("dunes", -54, 44, 15, np.pi / 2)
    t.marker("travel", "travel Shifting Dunes", (-60, 47, 0), 1.57, world="ShiftingDunes")
    t.ring(-60, 47, 3.0, 8)
    t.dweller("Skipper", -22.6, 33.0, 0.7)
    t.dweller("Kid", -31.2, 39.0, 0.2)
    a, b, c = t.post(-22.0, 27.0), t.post(-22.5, 40.0), t.post(-39.4, 37.2)
    t.lamps(a, b, 1.0)
    t.lamps(b, c, 1.2)
    for x, y, k in ((-15.2, 33.0, "Crate"), (-15.0, 44.6, "Barrel"), (-31.0, 27.2, "Crate"), (-32.0, 27.4, "Barrel")):
        t.prop("Cove/" + k, (x, y, 0), x)
    t.mangoes((-20, 33), (-20.5, 43), 6)


def north_east(t):
    """The music quarter: the bandstand, the balloon to Ember Caldera and the second mirror."""
    x0, y0, x1, y1 = NORTH_EAST
    t.deck("music", NORTH_EAST, [((21, y0), (x1, y0)), ((x1, y0), (x1, 44.6)), ((22, y1), (x1, y1)), ((x0, y0), (x0, 34)), ((x0, 36), (x0, 44))],
           [(x1, 32, np.pi / 2)])
    t.stand("north east", 19.5, 30.0, 20, 0.0)
    cx, cy = 29.5, 37.0
    t.prop("Harbor/Bandstand", (cx, cy, 0))
    # Everyone sits around the conductor, one in each direction, and the ways in are between them
    t.prop("Harbor/Podium", (cx, cy, 0.44), np.pi)
    t.marker("conductor", "conductor", (cx, cy, 1.02), np.pi, group="band")
    for k, (who, what, dx, dy) in enumerate((("Skipper", "Drum", -2.0, 0), ("Granny", "Marimba", 0, 2.0), ("Kid", "Horn", 2.0, 0), ("Lamplighter", "Bass", 0, -2.0))):
        d = -unit(np.array([dx, dy], float))
        turn = np.arctan2(d[0], -d[1])
        t.prop("Harbor/" + what, (cx + dx, cy + dy, 0.44), turn)
        back = 0.72 if what in ("Drum", "Marimba") else 0.6
        t.marker("musician", f"musician {who}", (cx + dx - d[0] * back, cy + dy - d[1] * back, 0.44), turn, who=who, place=k)
    t.marker("lantern", "lantern band", (cx - 3.4, cy - 5.0, 0.95), id="band", name="The Villagers' Band", group="band")
    ropes, paper = props.lamp_string(np.array([-0.9, 0, 0.0]), np.array([0.9, 0, 0.0]), t.rng, 0.05)
    t.meshes("stage lamps", ropes + paper, (cx, cy, 4.7), kind="house", collide=False, shadow=False, light=9.0)
    t.house("Indigo", 36.6, 43.6, -0.1)
    t.house("Ochre", 28.0, 44.6, 0.0)
    t.house("Coral", 36.8, 30.6, -np.pi / 2)
    t.marker("travel", "travel Ember Caldera", (17.8, 37.5, 0), 0.8, world="EmberCaldera")
    t.stand("mirror east", 21.0, 45.6, 5, 0.0)
    t.prop("Harbor/Mirror", (19.0, 47.0, 0), kind="mirror", moves=True, id="mirror east", turn=0.0, reach=34.0)
    t.deck("clouds", CLOUDS, [((52, 41), (64, 41)), ((64, 41), (64, 53)), ((52, 53), (64, 53))], [(58, 41, 0)])
    t.pier((40, 47), (52, 47))
    t.stand("clouds", 54, 44, 15, -np.pi / 2)
    t.marker("travel", "travel Cloud Monastery", (60, 47, 0), -1.57, world="CloudMonastery")
    t.ring(60, 47, 3.0, 8)
    a, b, c, d = t.post(22.4, 27.0), t.post(23.0, 41.0), t.post(35.0, 40.0), t.post(35.0, 27.0)
    for p, q in ((a, b), (b, c), (c, d), (d, a)):
        t.lamps(p, q, 0.9)
    t.mangoes((20, 33), (20.5, 43), 6)


def east(t):
    """The merchants: Gogo's house, the balloon to Frostcap Springs, and south of it the moth and the boat to Big Pinch."""
    x0, y0, x1, y1 = EAST
    t.deck("merchants", EAST, [((x0, y0), (34.6, y0)), ((37.4, y0), (x1, y0)), ((x0, y0), (x0, -2)), ((x0, 2), (x0, y1)), ((x0, y1), (x1, y1)), ((x1, y0), (x1, 4.4)), ((x1, 7.6), (x1, y1))],
           [(41, y1, np.pi)])
    t.stand("east", 31.0, 3.2, 17, -np.pi / 2)
    t.house("Ochre", 35.0, 8.6, 0.0)
    t.marker("home", "home Gogo", (33.4, 4.6, 0), 0.0, who="Gogo", world="MangoCove",
             says="My bed! I missed you, bed.|If you find me asleep on the porch, that is on purpose this time.")
    t.house("Coral", 45.6, 7.4, -0.5)
    t.house("Teal", 45.6, -7.6, -np.pi / 2)
    t.marker("travel", "travel Frostcap Springs", (39.2, -1.0, 0), -1.0, world="FrostcapSprings")
    t.mangoes((31, -1.5), (37, -1.5), 4)
    t.mangoes((42, 0), (49, 0), 4)
    t.dweller("Skipper", 41.0, 4.6, -0.6)
    t.dweller("Kid", 32.5, -6.0, 0.9)
    for x, y, k in ((29.3, -9.6, "Crate"), (30.2, -10.6, "Crate"), (29.4, -10.7, "Barrel"), (41.0, 10.6, "Barrel"), (48.8, 0.0 + 3.4, "Crate")):
        t.prop("Cove/" + k, (x, y, 0), x)
    a, b, c = t.post(30.0, -4.4), t.post(41.4, -4.6), t.post(41.0, 8.4)
    t.lamps(a, b, 1.0)
    t.lamps(b, c, 1.1)
    # The moth's supper: it sits on the lantern that keeps the pier awake
    t.stand("supper", 36.0, -9.6, 18, np.pi, lantern=1)
    t.marker("wickmoth", "wickmoth", (40.0, -14.0, 3.0))
    t.pier((36, -12), (36, -27))
    t.mangoes((36, -14), (36, -25), 6)
    t.deck("berth", BERTH, [((30, -40), (30, -27)), ((30, -27), (34.6, -27)), ((37.4, -27), (44, -27)), ((44, -30), (44, -27))], [(33, -40, 0)])
    t.stand("berth", 38.0, -29.0, 14, 0.0)
    t.marker("lantern", "lantern moth", (32.4, -36.6, 0.95), id="moth", name="Moth's Supper")
    t.marker("travel", "travel Moonlit Bowl", (41.0, -31.2, 0), 0.0, world="MoonStage")
    t.prop("Harbor/Crane", (31.6, -30.0, 0), -2.2)
    t.prop("Harbor/Ship", (46.3, -35.0, SEA + 1.75), 0.0, kind="ship", moves=True, world="BigPinch")
    for x, y, k in ((42.6, -28.2, "Barrel"), (41.7, -28.0, "Barrel"), (31.2, -34.0, "Crate")):
        t.prop("Cove/" + k, (x, y, 0), x)
    # The ray swims between the quarter and a deck far out, and only in the dark
    t.mist("mistray", (53.6, 6.0), x=16.2, period=10.0)
    t.deck("ray deck", FAR_EAST)
    t.marker("lantern", "lantern ray", (77.4, 6, 0.95), id="ray", name="A Ride on the Mist")
    t.ring(77.4, 6, 1.8, 6)
    t.marker("hushling", "hushling", (61.0, 11.0, 1.6))


def lighthouse(t):
    x, y = LIGHTHOUSE
    v = Volume((-13, -13, -10), (13, 13, 4), 0.45)
    gx, gy, gz = v.grids()
    r = np.hypot(gx, gy)
    wide = 8.4 - 0.55 * np.clip(gz, -10, 2) + 0.9 * np.sin(np.arctan2(gy, gx) * 5 + 1) + 0.6 * np.sin(np.arctan2(gy, gx) * 9)
    side = (r - wide) * 0.8 + 1.5 * v.noise(4, 5.0)
    top = gz - ROCK_TOP - 0.25 * v.noise(9, 4.0) * np.clip((r - 5.4) / 2, 0, 1)
    v.d = np.broadcast_to(np.maximum(side, top), v.shape).astype(np.float32)
    pos, tri = v.mesh()
    rock = Part(pos, tri)
    parts = props.finish([("Harbor/Rock", [rock])], None, 2.5, 16)
    t.meshes("lighthouse rock", parts, (x, y, 0))
    t.prop("Harbor/Lighthouse", (x, y, ROCK_TOP), kind="lamp", moves=True, height=20.6, reach=125.0, group="beams")
    t.stand("rock", x + 5.4, y - 3.6, 8.5, 0.0, ROCK_TOP, lantern=1)
    t.prop("Harbor/Keeper", (x + 2.4, y - 5.8, ROCK_TOP), 0.3, kind="keeper", moves=True)
    t.marker("travel", "travel Airship Circus", (x - 4.9, y - 4.9, ROCK_TOP), -0.8, world="AirshipCircus")
    top = ROCK_TOP + 19
    a = -np.pi / 2 + 0.35 + 6 * np.pi + 1.6
    t.marker("lantern", "lantern beams", (x + np.cos(a) * 3.2, y + np.sin(a) * 3.2, top + 0.95), id="beams", name="Two Lights Make a Lighthouse", group="beams")
    t.marker("glowflower", "glow flower", (x + np.cos(a + 1.5) * 3.2, y + np.sin(a + 1.5) * 3.2, top))
    t.ring(x, y, 5.9, 12, ROCK_TOP)
    # Stones of fog between the northern quarters and the rock
    for sx in (-1, 1):
        for px, py in ((12.2, 50.2), (10.6, 54.0), (8.6, 57.4)):
            t.mist("fogstone", (sx * px, py))
    t.marker("hushling", "hushling", (-16.0, 55.0, 1.4))
    t.marker("hushling", "hushling", (15.0, 56.0, 1.6))
    # A flight around the town, from the gallery back to the square
    route = [(-14, 72, 19), (-34, 62, 16.5), (-50, 40, 15), (-54, 16, 13.5), (-44, -12, 12), (-20, -26, 11), (6, -26, 9.5), (24, -14, 8), (14, 6, 7)]
    for k, p in enumerate(route):
        before, after = np.array(route[max(0, k - 1)], float), np.array(route[min(len(route) - 1, k + 1)], float)
        d = after - before
        t.marker("ring", f"ring {k + 1}", p, np.arctan2(d[0], -d[1]), group="flight", order=k + 1, radius=2.6)
    t.marker("lantern", "lantern flight", (6.6, 6.6, 0.95), id="flight", name="Once Around the Harbor", group="flight")


def rest(t):
    """What belongs to no quarter: chimes, the hundred mangoes, rocks and the bottom of the sea."""
    t.marker("lantern", "lantern mangoes", (-10.2, 2.8, 0.95), id="mangoes", name="Mangoes for the Whole Town", group="mangoes")
    t.marker("lantern", "lantern chimes", (-10.2, -2.8, 0.95), id="chimes", name="The Song of the Harbor", group="chimes")
    for note, p in enumerate(((-46.6, -11.0, 1.2), (24.2, 47.0, 1.3), (42.6, -38.8, 1.3), (-38.8, 47.0, 1.3), (LIGHTHOUSE[0], LIGHTHOUSE[1] + 6.4, ROCK_TOP + 1.2)), 1):
        t.marker("chime", f"chime {note}", p, note=note)
        a = np.linspace(0, np.pi, 13)[1:]
        crook = np.column_stack([0.45 + 0.45 * np.cos(a), 0 * a, 1.05 + 0.45 * np.sin(a)])
        pole = props.tube(np.vstack([[0.98, 0, -1.4], [0.93, 0, -0.2], [0.9, 0, 1.05], crook]), np.linspace(0.07, 0.035, 15), 8)
        cord = props.tube(np.array([[0, 0, 1.06], [0, 0, 0.6], [0, 0, 0.1]]), 0.012, 5)
        t.meshes("chime hook", props.finish([(props.DARK, [pole]), (props.ROPE, [cord])], 0.0), p, collide=False)
    t.marker("sea", "sea", (0, 0, SEA), height=SEA)
    t.marker("killzone", "killzone", (0, 0, -13), height=-13.0)
    for x, y, a, s in ((-9, 74, 0.4, 1.3), (11, 71, 2.1, 1.1), (-84, 24, 1.0, 1.8), (80, 30, 2.5, 1.5), (-24, -34, 0.2, 1.2), (66, -26, 3.0, 1.7), (-60, -36, 4.0, 1.6)):
        t.prop("Nature/RockLarge", (x, y, SEA - 1.6), a, s)
    a = np.linspace(0, 2 * np.pi, 97)
    r = np.concatenate([[0.01], np.linspace(12, 120, 14), [170, 260, 420]])
    z = np.interp(r, [0, 90, 260, 420], [-10, -11, -24, -40])
    pos = np.stack([np.cos(a)[:, None] * r, np.sin(a)[:, None] * r, z + 0 * a[:, None]], -1)
    bed = Part(pos.reshape(-1, 3), grid_faces(len(a), len(r)))
    if bed.normal[:, 2].mean() < 0:
        bed = Part(bed.pos, bed.tri[:, ::-1])
    # In pieces below the town, because only so many lights may reach one object
    bed = bed.with_color(r=0.0, g=1.0, b=0.0, a=1.0)
    outside = np.linalg.norm(bed.pos[bed.tri].mean(1)[:, :2], axis=1) > 95
    for name, tri, size in (("seabed", bed.tri[~outside], 45.0), ("open sea", bed.tri[outside], 500.0)):
        for (i, j), piece in chunks(Part(bed.pos, tri, bed.uv, bed.normal, bed.color), size):
            t.meshes(f"{name} {i} {j}", [("Nature/Ground", piece)], collide=False, shadow=False)


def main():
    resources = Path(sys.argv[1])
    props.write_models(resources)
    t = Town(np.random.default_rng(31))
    for part in (square, west, north_west, north_east, east, lighthouse, rest):
        part(t)
    kinds = {}
    for n in t.g.nodes:
        k = n.get("extras", {}).get("kind")
        kinds[k] = kinds.get(k, 0) + 1
    print("markers", kinds)
    t.g.write(resources / "Levels" / "LanternHarbor" / "LanternHarbor.gltf")


if __name__ == "__main__":
    main()
