"""Paints the streaks of light on the mirrors: python glass.py <resources>. Their light is added, so black is clear."""
import sys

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
