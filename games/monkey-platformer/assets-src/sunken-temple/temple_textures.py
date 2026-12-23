"""Generates the surfaces of the Sunken Temple, and the waves of its water.

Usage: python temple_textures.py <resources directory of the platformer>
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "shared" / "assets-src" / "nature"))
from textures import SURFACES, build, normalize  # noqa: E402


def field(rng, size, low, high, slope):
    """Tileable waves of many directions, with wave lengths between size / high and size / low."""
    f = np.fft.fftfreq(size, 1 / size)
    r = np.hypot(f[:, None], f[None])
    amp = np.where((r >= low) & (r <= high), np.maximum(r, 1) ** slope, 0)
    h = np.fft.ifft2(np.fft.fft2(rng.standard_normal((size, size))) * amp).real
    return h / h.std()


def waves(out):
    """rg slope, b light gathered by the waves, a foam."""
    size = 512
    rng = np.random.default_rng(8)
    h = field(rng, size, 2, 40, -1.7)
    dy, dx = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) / 2, (np.roll(h, -1, 1) - np.roll(h, 1, 1)) / 2
    top = np.percentile(np.hypot(dx, dy), 99.7) * 2
    # Lets parallel rays through the surface, bends them, and counts where they arrive
    c = field(rng, size, 2, 9, -1.4)
    fine = 4
    grid = np.arange(size * fine) / fine
    gy, gx = np.meshgrid(grid, grid, indexing="ij")
    cy, cx = (np.roll(c, -1, 0) - np.roll(c, 1, 0)) / 2, (np.roll(c, -1, 1) - np.roll(c, 1, 1)) / 2
    bend = 170
    px = gx + bend * map_coordinates(cx, [gy, gx], order=1, mode="wrap")
    py = gy + bend * map_coordinates(cy, [gy, gx], order=1, mode="wrap")
    light, _, _ = np.histogram2d((py % size).ravel(), (px % size).ravel(), bins=size, range=((0, size), (0, size)))
    light = gaussian_filter(light / fine ** 2, 0.8, mode="wrap")
    light = np.clip(light / 5.0, 0, 1) ** 0.8
    foam = np.abs(field(rng, size, 5, 60, -1.0))
    foam = np.clip(1 - gaussian_filter(foam, 0.7, mode="wrap") * 0.75, 0, 1)
    image = np.stack([0.5 + dx / top, 0.5 + dy / top, light, foam], -1)
    Image.fromarray((np.clip(image, 0, 1) * 255 + 0.5).astype(np.uint8)).save(out / "Waves.png")


def main():
    out = Path(sys.argv[1]) / "Textures" / "Temple"
    out.mkdir(parents=True, exist_ok=True)
    waves(out)


if __name__ == "__main__":
    main()
