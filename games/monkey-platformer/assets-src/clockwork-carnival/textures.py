"""Paints the textures of the carnival: python textures.py <resources>.

Glass: streaks of light on the mirrors. Their light is added, so black is clear.
Boards: the planks of games/shared after years of sea air, gray and with a faint grain.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

SIZE = 256
# place across the pane, width, strength
STREAKS = ((0.46, 0.045, 0.42), (0.60, 0.018, 0.26), (1.08, 0.07, 0.24))

x, y = np.meshgrid((np.arange(SIZE) + 0.5) / SIZE, (np.arange(SIZE) + 0.5) / SIZE)
across = x + 0.45 * y
light = 0.045 + sum(s * np.exp(-((across - c) / w) ** 2) for c, w, s in STREAKS)
# the silver is a little brighter along the edge of the pane
edge = np.minimum.reduce([x, 1 - x, y, 1 - y])
light += 0.16 * np.exp(-edge / 0.02)
grey = np.round(np.clip(light, 0, 1) * 255).astype(np.uint8)
Image.fromarray(np.dstack([grey] * 3)).save(sys.argv[1] + "/Textures/Carnival/Glass.png")

SHARED = Path(__file__).resolve().parents[3] / "shared/src/main/resources/Textures/Nature/Planks_Color.png"
image = np.asarray(Image.open(SHARED)).astype(float)
wood = image[..., :3]
grey = wood @ [0.3, 0.55, 0.15]
middle = np.median(grey)
calm = middle + (grey - middle) * np.where(grey < middle * 0.45, 0.9, 0.38)     # the gaps between the boards stay dark
calm *= 142 / np.median(calm)
image[..., :3] = calm[..., None] * [1.04, 0.98, 0.92]
Image.fromarray(np.clip(np.round(image), 0, 255).astype(np.uint8)).save(sys.argv[1] + "/Textures/Carnival/Boards.png")
