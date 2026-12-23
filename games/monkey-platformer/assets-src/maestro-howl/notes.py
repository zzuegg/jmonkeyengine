"""Draws the notes of the duel: python notes.py. White on nothing, the game gives them their color. Needs numpy and pillow."""
from pathlib import Path

import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/Effects/Duel"
SIZE = 256
FINE = 4


def grid():
    n = SIZE * FINE
    a = (np.arange(n) + .5) / n * 2 - 1
    return np.meshgrid(a, -a)


def save(name, solid, glow=0):
    """The shape, softened at its edges, with some light around it."""
    alpha = np.maximum(solid.astype(float), glow)
    alpha = alpha.reshape(SIZE, FINE, SIZE, FINE).mean((1, 3))
    out = np.full((SIZE, SIZE, 4), 255, np.uint8)
    out[..., 3] = np.round(alpha * 255)
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray(out).save(OUT / f"{name}.png")


def triangle(x, y, top, bottom, half):
    """Points up if the top is above the bottom, else down."""
    t = (top - y) / (top - bottom)
    return (t > 0) & (t < 1) & (np.abs(x) < half * t)


def main():
    x, y = grid()
    r = np.hypot(x, y)
    rim = (r < .92) & (r > .82)
    inside = np.where(r < .82, .20, 0)
    save("ring", (r < .96) & (r > .88), np.exp(-((r - .92) / .05) ** 2) * .5)
    up = triangle(x, y, .62, .02, .50) | (np.abs(x) < .17) & (y <= .05) & (y > -.52)
    save("jump", rim | up, inside)
    down = triangle(x, y, -.42, .16, .50) | (np.abs(x) < .17) & (y >= .12) & (y < .62) | (np.abs(x) < .55) & (np.abs(y + .56) < .065)
    save("pound", rim | down, inside)
    # a drum with three beats above it
    skin = (x / .50) ** 2 + ((y + .02) / .16) ** 2
    body = (np.abs(x) < .50) & (y < -.02) & (y > -.42) | ((x / .50) ** 2 + ((y + .42) / .16) ** 2 < 1)
    drum = (skin < 1) & (skin > .55) | body & (skin > 1.35)
    beats = np.zeros_like(rim)
    for at in (-.34, 0, .34):
        beats |= np.hypot(x - at, y - .42 + abs(at) * .25) < .095
    save("drum", rim | drum | beats, inside)


if __name__ == "__main__":
    main()
