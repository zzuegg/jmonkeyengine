"""Builds the grey test level of Canopy City, which proves the two sizes: one plain place per idea.

Usage: python grey_test.py <resources directory of the platformer>
Coordinates are those of the game here: X, Y up, Z. Jaime starts at the origin and looks along +Z.
"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from artlib import Gltf, box, join, tube  # noqa: E402

GREY, DARK, RED, BLUE, GOLD = ("Carnival/" + n for n in ("Grey", "GreyDark", "GreyRed", "GreyBlue", "GreyGold"))


def z_up(x, y, z):
    return np.array([x, -z, y], float)


def block(size, at, bevel=0.02):
    """A box by its size and the middle of its underside."""
    sx, sy, sz = size
    return box((sx, sz, sy), z_up(at[0], at[1] + sy / 2, at[2]), bevel=bevel)


def ball(radius, at, tall=1.0):
    a = np.linspace(0, np.pi, 9)
    return tube([z_up(at[0], at[1] - np.cos(t) * radius * tall, at[2]) for t in a], np.maximum(np.sin(a) * radius, 0.004), 16)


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

    def ring(self, x, y, z, radius=0.9):
        self.marker("mushrooms", (x, y, z), radius=radius)
        a = np.linspace(0, 2 * np.pi, 12, endpoint=False)
        parts = [ball(0.1, (x + np.sin(t) * radius, y + 0.12, z + np.cos(t) * radius), 0.6) for t in a]
        self.g.node("ring", self.g.mesh("ring", [(RED, join(parts))]), extras={"collide": False})

    def dew(self, x, y, z, radius=0.2, height=1.3):
        self.marker("dew", (x, y, z), parts=[(BLUE, ball(radius, (0, radius * 0.75, 0), 0.8))], radius=radius, height=height)

    def soldier(self, x, y, z, radius, **extras):
        body = [(RED, join([ball(0.10, (0, 0.14, -0.16), 0.85), ball(0.07, (0, 0.14, 0)), ball(0.09, (0, 0.15, 0.14), 0.85)])),
                (DARK, join([block((0.02, 0.14, 0.02), (s * 0.12, 0, k)) for s in (-1, 1) for k in (-0.09, 0.0, 0.09)]
                            + [block((0.03, 0.03, 0.10), (s * 0.05, 0.12, 0.25)) for s in (-1, 1)]))]
        self.marker("soldier", (x, y, z), parts=body, radius=radius, **extras)


def build():
    v = Level()
    v.marker("spawn", (0, 0.1, 0))
    v.marker("killzone", (0, -15, 0), height=-15.0)
    v.marker("checkpoint", (3, 0, 2), 0)
    # the pit under the lid of the owl leaves a hole in the floor
    ox, oz, h = -14, -14, 0.8
    v.solid("floor", DARK, block((70, 1, 35 + oz - h), (0, -1, (oz - h - 35) / 2)), block((70, 1, 35 - oz - h), (0, -1, (oz + h + 35) / 2)),
            block((35 + ox - h, 1, 2 * h), ((ox - h - 35) / 2, -1, oz)), block((35 - ox - h, 1, 2 * h), ((ox + h + 35) / 2, -1, oz)),
            block((3, 0.4, 3), (ox, -1.9, oz)))
    v.solid("pit", GREY, block((0.3, 0.8, 1.9), (ox - 0.95, -1.75, oz)), block((0.3, 0.8, 1.9), (ox + 0.95, -1.75, oz)),
            block((1.9, 0.8, 0.3), (ox, -1.75, oz - 0.95)), block((1.9, 0.8, 0.3), (ox, -1.75, oz + 0.95)))

    # 1. The bookshelf: big Jaime pushes the books, small Jaime climbs them and goes in where a mouse lives.
    x, z = 12, 12
    v.solid("wall", GREY, block((9, 1.3, 0.3), (x, 0, z)), block((4.3, 0.4, 0.3), (x - 2.35, 1.3, z)), block((4.3, 0.4, 0.3), (x + 2.35, 1.3, z)),
            block((9, 2.3, 0.3), (x, 1.7, z)), block((0.3, 4, 3), (x - 4.35, 0, z + 1.5)), block((0.3, 4, 3), (x + 4.35, 0, z + 1.5)),
            block((9, 4, 0.3), (x, 0, z + 3)), block((9.4, 0.3, 3.4), (x, 4, z + 1.5)), block((8.4, 0.2, 2.7), (x, 1.1, z + 1.5)))
    v.solid("shelf", BLUE, block((0.6, 0.08, 0.6), (x, 1.22, z - 0.45)))
    books = [(RED, block((1.5, 0.36, 1.3), (0, 0, 0))), (GOLD, block((1.5, 0.36, 0.75), (0, 0.36, 0.27)))]
    v.marker("book", (x - 3.2, 0, z - 0.82), parts=books, x=3.2, z=0.0)
    v.ring(x + 3, 0, z - 3)
    v.marker("lantern", (x + 3, 1.3 + 0.45, z + 1.6), id="shelf", name="Behind the Bookshelf")

    # 2. Armour: a corridor too low to grow in, a soldier, a drop of dew to come down on it from above.
    x, z = 12, -8
    v.solid("den", GREY, block((0.3, 2.6, 6), (x - 2.15, 0, z)), block((0.3, 2.6, 6), (x + 2.15, 0, z)),
            block((4.6, 2.6, 0.3), (x, 0, z - 3)), block((1.95, 2.6, 0.3), (x - 1.175, 0, z + 3)), block((1.95, 2.6, 0.3), (x + 1.175, 0, z + 3)),
            block((0.4, 2.2, 0.3), (x, 0.4, z + 3)))
    for k in range(5):  # beams that keep the owl and big Jaime out
        v.solid("beam", DARK, block((4.6, 0.2, 0.2), (x, 2.6, z - 2.4 + k * 1.2)))
    v.solid("ledge", BLUE, block((4, 2.0, 1.0), (x, 0, z - 2.4)))
    v.dew(x - 1.2, 0, z + 0.4)
    v.dew(x + 1.2, 0, z + 0.4)
    v.soldier(x, 0, z, 1.2)
    v.ring(x, 0, z + 5)
    v.marker("lantern", (x, 2.35, z - 2.4), id="armour", name="The Knight on its Back")

    # 3. The honey road: only ants cross it. A bar in the way asks for a jump from one ant to the next.
    x, z = -12, 6
    length = 11
    v.solid("honey tunnel", GREY, block((0.3, 0.9, length), (x - 1.15, 0, z + length / 2)), block((0.3, 0.9, length), (x + 1.15, 0, z + length / 2)),
            block((2.6, 0.12, length), (x, 0.9, z + length / 2)), block((0.3, 2, 3), (x - 1.15, 0, z + length + 1.5)),
            block((0.3, 2, 3), (x + 1.15, 0, z + length + 1.5)), block((2.6, 2, 0.3), (x, 0, z + length + 3)),
            block((2.6, 0.2, 3.1), (x, 2.0, z + length + 1.5)), block((2.6, 1.1, 0.3), (x, 0.9, z + length)))
    v.solid("bars", RED, block((1.0, 0.1, 0.1), (x - 0.5, 0.36, z + 4.5)), block((1.0, 0.1, 0.1), (x + 0.5, 0.36, z + 7.5)))
    v.marker("honey", (x, 0.02, z + 5.5), x=1.0, z=4.6)
    v.g.node("honey", v.g.mesh("honey", [(GOLD, block((2.0, 0.02, 9.2), (x, 0, z + 5.5), 0))]), extras={"collide": False})
    ant = [(DARK, join([block((0.28, 0.05, 0.46), (0, 0.12, 0)), ball(0.07, (0, 0.14, 0.27)), ball(0.09, (0, 0.10, -0.24))]
                       + [block((0.02, 0.12, 0.02), (s * 0.14, 0, k)) for s in (-1, 1) for k in (-0.12, 0.0, 0.12)]))]
    a, b = z - 0.6, z + length + 2.2
    way = [(x - 0.4, 0, a), (x - 0.4, 0, b), (x + 0.4, 0, b), (x + 0.4, 0, a)]
    v.marker("ants", way[0], parts=ant, path=", ".join(f"{p:.2f} {q:.2f} {r:.2f}" for p, q, r in way), count=20, speed=1.0)
    v.ring(x + 2.6, 0, z - 2)
    v.marker("lantern", (x, 0.45, z + length + 1.6), id="ants", name="The Honey Road")

    # 4. The owl: its beak opens the lid, and a monkey that grows in time gives it a surprise.
    x, z = ox, oz
    v.marker("lid", (x, 0.02, z), parts=[(BLUE, block((1.6, 0.1, 1.6), (0, -0.11, 0)))], radius=0.9)
    v.solid("perch", GREY, block((0.4, 6, 0.4), (x, 0, z - 7)), block((1.6, 0.2, 0.3), (x, 6, z - 7)))
    v.marker("owl", (x, 6.2, z - 7), 0, parts=[(GOLD, join([ball(0.55, (0, 0.65, 0), 1.25), block((2.6, 0.08, 0.6), (0, 0.8, -0.1)),
                                                           block((0.16, 0.22, 0.3), (0, 0.75, 0.6))]))], radius=10.0, floor=-0.5, group="owl")
    for lx, lz in ((-3, 1), (3.2, -1), (0.5, 3.6)):
        v.solid("leaf", GREY, block((1.3, 0.06, 1.3), (x + lx, 0.7, z + lz)), block((0.06, 0.7, 0.06), (x + lx, 0, z + lz)))
    v.ring(x + 4.8, 0, z - 1, 0.7)
    v.ring(x - 4.6, 0, z + 1, 0.7)
    v.marker("lantern", (x, -0.95, z), id="lid", name="Under the Owl's Beak")
    v.marker("lantern", (x + 4, 0.95, z + 4), id="owl", name="Not a Snack", group="owl")
    return v.g


if __name__ == "__main__":
    build().write(Path(sys.argv[1]) / "Levels" / "CanopyTest" / "CanopyTest.gltf")
