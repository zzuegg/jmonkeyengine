"""Paints the textures of the Cloud Monastery. Needs numpy and Pillow. Run: python3 textures.py"""

from pathlib import Path

import numpy as np
from PIL import Image

OUT = Path(__file__).parents[2] / "src/main/resources/Textures/Monastery"


def noise(width, height, cells_x, cells_y, rng):
    """Smooth noise from 0 to 1 that repeats in both directions."""
    grid = rng.random((cells_y, cells_x))
    x = np.arange(width) * cells_x / width
    y = np.arange(height) * cells_y / height
    x0, y0 = x.astype(int), y.astype(int)
    fx, fy = x - x0, (y - y0)[:, None]
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    x1, y1 = (x0 + 1) % cells_x, (y0 + 1) % cells_y
    top = grid[y0][:, x0] * (1 - fx) + grid[y0][:, x1] * fx
    low = grid[y1][:, x0] * (1 - fx) + grid[y1][:, x1] * fx
    return top * (1 - fy) + low * fy


def brush(rng):
    """Long bristle marks along x, for the ribbon of wind."""
    w, h = 1024, 128
    picture = np.zeros((h, w))
    for cells_x, cells_y, share in ((5, 10, .40), (9, 26, .35), (22, 52, .25)):
        picture += noise(w, h, cells_x, cells_y, rng) * share
    low, high = np.percentile(picture, (4, 96))
    picture = np.clip((picture - low) / (high - low), 0, 1)
    save("Brush", picture)


def save(name, picture):
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray((picture * 255).astype(np.uint8)).save(OUT / f"{name}.png", optimize=True)


if __name__ == "__main__":
    brush(np.random.default_rng(8))
