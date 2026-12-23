"""Builds the grey test level of the Clockwork Carnival, which proves the wind-up double: one plain puzzle per use of it.

Usage: python grey_test.py <resources directory of the platformer>
Coordinates are those of the game here: X, Y up, Z. Jaime starts at the origin and looks along +Z.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, box, join, rot_axis, tube  # noqa: E402

GREY, DARK, RED, BLUE, GOLD = ("Carnival/" + n for n in ("Grey", "GreyDark", "GreyRed", "GreyBlue", "GreyGold"))


def z_up(x, y, z):
    return np.array([x, -z, y], float)


def block(size, at):
    """A box by its size and the middle of its underside."""
    sx, sy, sz = size
    return box((sx, sz, sy), z_up(at[0], at[1] + sy / 2, at[2]), bevel=0.04)


def round_pad(radius, height, y=0.0):
    return tube([z_up(0, y, 0), z_up(0, y + height, 0)], radius, 28)


class Level:
    def __init__(self):
        self.g = Gltf()

    def solid(self, name, material, *parts):
        self.g.node(name, self.g.mesh(name, [(material, join(parts))]))

    def marker(self, kind, at, turn=None, parts=None, **extras):
        mesh = self.g.mesh(kind, parts) if parts else None
        if parts:
            extras["collide"] = False
        self.g.node(kind, mesh, pos=z_up(*at), rot=turn, extras={"kind": kind, **extras})

    def lantern(self, name, title, at):
        self.marker("lantern", at, id=name, name=title)

    def room(self, name, at, size, height, door):
        """Four walls and a roof, with a doorway towards -Z."""
        x, y, z = at
        w = size / 2
        side = (size - door) / 2
        self.solid(name, GREY, block((0.4, height, size), (x - w, y, z)), block((0.4, height, size), (x + w, y, z)),
                   block((size, height, 0.4), (x, y, z + w)), block((side, height, 0.4), (x - w + side / 2, y, z - w)),
                   block((side, height, 0.4), (x + w - side / 2, y, z - w)), block((door, height - 2.6, 0.4), (x, y + 2.6, z - w)),
                   block((size + 0.6, 0.3, size + 0.6), (x, y + height, z)))


def key():
    """The wind-up key that a double wears on its back: a shaft along the axis and two wings."""
    g = Gltf()
    ring = [z_up(np.cos(a) * 0.11 + s * 0.12, np.sin(a) * 0.085, -0.17) for s in (-1, 1) for a in np.linspace(0, 2 * np.pi, 17)]
    parts = [tube([z_up(0, 0, 0.05), z_up(0, 0, -0.17)], 0.022, 10), tube(ring[:17], 0.022, 8), tube(ring[17:], 0.022, 8)]
    g.node("Key", g.mesh("Key", [(GOLD, join(parts))]))
    return g


def build():
    v = Level()
    v.marker("spawn", (0, 0.1, 0))
    v.marker("killzone", (0, -15, 0), height=-15.0)
    v.solid("floor", DARK, block((70, 1, 70), (0, -1, 0)))

    # 1. Hold a door for yourself: the plate is too far from the door to be quick enough.
    v.room("door room", (-14, 0, 14), 5, 5, 1.8)
    v.marker("door", (-14, 0, 11.5), parts=[(RED, block((1.8, 2.6, 0.24), (0, 0, 0)))], signal="hold", rise=2.45, seconds=0.35)
    v.marker("plate", (-5, 0.12, 5), parts=[(RED, round_pad(1.0, 0.24, -0.24))], signal="hold", radius=1.0)
    v.lantern("hold", "Hold the Door", (-14, 1.0, 14.5))

    # 2. Throw yourself across a gap.
    v.solid("fulcrum", GREY, block((1.6, 0.45, 0.5), (14, 0, 6)))
    v.marker("seesaw", (14, 0.62, 6), parts=[(BLUE, block((1.8, 0.16, 5.6), (0, -0.16, 0)))], up=24.0, out=11.0)
    v.solid("tower", GREY, block((5, 7, 5), (14, 0, 16)))
    v.lantern("throw", "Throw Yourself", (14, 8.0, 16))

    # 3. Stand on your own shoulders: 6 m are too high for the backflip, whose cap keeps wall jumps out.
    v.solid("mushroom", GREY, block((1.2, 5.4, 1.2), (0, 0, 21)), block((4, 0.6, 4), (0, 5.4, 21)))
    v.lantern("tower", "Tower of Jaimes", (0, 7.0, 21))

    # 4. Trick the ticket collector.
    v.room("ticket room", (-14, 0, -14.5), 5, 5, 1.6)
    v.marker("guard", (-14, 0, -17.9), np.pi, parts=[(RED, tube([z_up(0, 0, 0), z_up(0, 1.7, 0)], [0.55, 0.38], 20)),
                                                      (GOLD, block((0.5, 0.16, 0.3), (0, 1.3, 0.35)))], leash=15.0, sight=11.0)
    v.lantern("guard", "Tickets, Please", (-14, 1.0, -14))

    # 5. Three bells at once.
    for k, a in enumerate((0, 2.1, 4.2)):
        at = (15 + 5.5 * np.sin(a), 0.2, -16 + 5.5 * np.cos(a))
        v.marker("striker", at, parts=[(GOLD, round_pad(1.0, 0.2, -0.2))], signal="chord", pitch=[1.0, 1.25, 1.5][k])
    v.marker("door", (15, 0, -16), parts=[(BLUE, tube([z_up(0, 0, 0), z_up(0, 2.4, 0)], 1.3, 24))], signal="chord", rise=-2.45, seconds=1.2)
    v.lantern("chord", "The Big Chord", (15, 1.2, -16))

    # 6. The acrobat comes out on the beam to meet Jaime, and copies whoever jumps.
    v.solid("beam", GREY, block((1.2, 0.5, 13.4), (-20, -0.5, 41.6)))
    v.solid("stage", GREY, block((8, 1, 8), (-20, -1, 52)), block((0.4, 4, 8), (-24, 0, 52)), block((0.4, 4, 8), (-16, 0, 52)),
            block((8.4, 4, 0.4), (-20, 0, 56)), block((3.2, 4, 0.4), (-22.4, 0, 48)), block((3.2, 4, 0.4), (-17.6, 0, 48)))
    v.marker("acrobat", (-20, 0, 50.5), np.pi, signal="acrobat", radius=13.5)
    v.marker("door", (-20, 0, 53), parts=[(BLUE, tube([z_up(0, 0, 0), z_up(0, 2.4, 0)], 1.2, 24))], signal="acrobat", rise=-2.45, seconds=0.8)
    v.lantern("acrobat", "Follow My Leader", (-20, 1.2, 53))

    v.marker("checkpoint", (3, 0, 3), 0)
    return v.g


if __name__ == "__main__":
    out = Path(sys.argv[1])
    key().write(out / "Models" / "Carnival" / "Key.gltf")
    build().write(out / "Levels" / "ClockworkTest" / "ClockworkTest.gltf")
