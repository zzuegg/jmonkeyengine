"""Paints the game's textures with numpy. Every texture is made here from scratch and tiles.

Usage: python textures.py <resources directory> <Lilita One font file>
Needs: pip install numpy scipy pillow bpy==5.3.1 (bpy only for the sky's colours)
"""
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage

SIZE = 1024
rng = np.random.default_rng(7)


def spectrum(low, high, slope=1.0, stretch=(1, 1), size=SIZE, seed=None):
    """Tiling noise with features between size/high and size/low pixels, from 0 to 1."""
    source = np.random.default_rng(seed) if seed is not None else rng
    fy = np.fft.fftfreq(size)[:, None] * size * stretch[1]
    fx = np.fft.rfftfreq(size)[None, :] * size * stretch[0]
    f = np.sqrt(fx * fx + fy * fy)
    gain = np.where((f >= low) & (f <= high), 1 / np.maximum(f, 1e-6) ** slope, 0)
    phase = source.uniform(0, 2 * np.pi, gain.shape)
    noise = np.fft.irfft2(gain * np.exp(1j * phase), (size, size))
    noise = noise / noise.std()
    return np.clip(noise * 0.18 + 0.5, 0, 1)


def cells(count, seed, size=SIZE):
    """Distances to the nearest and second nearest of some points, and the nearest one's number."""
    source = np.random.default_rng(seed)
    points = source.uniform(0, size, (count, 2))
    tiled = np.concatenate([points + (dy * size, dx * size) for dy in (-1, 0, 1) for dx in (-1, 0, 1)])
    from scipy.spatial import cKDTree
    grid = np.stack(np.meshgrid(np.arange(size), np.arange(size), indexing="ij"), -1).reshape(-1, 2)
    d, i = cKDTree(tiled).query(grid, k=2, workers=-1)
    scale = size / math.sqrt(count)
    return (d[:, 0].reshape(size, size) / scale, d[:, 1].reshape(size, size) / scale,
            (i[:, 0] % count).reshape(size, size))


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    a, b = np.asarray(a, float), np.asarray(b, float)
    if t.ndim == 2:
        t = t[..., None]
    return a + (b - a) * t


def slopes(height, strength):
    dx = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) * strength
    dy = (np.roll(height, -1, 0) - np.roll(height, 1, 0)) * strength
    length = np.sqrt(dx * dx + dy * dy + 1)
    # Rows run downwards in the image and upwards in the texture.
    return -dx / length, dy / length, 1 / length


def save(path, pixels, **options):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray((np.clip(pixels, 0, 1) * 255 + .5).astype(np.uint8)).save(path, **options)
    print(path, os.path.getsize(path) // 1024, "KB")


def ground(out, name, colour, height, roughness, strength):
    """A colour image and a detail image: normal x and y, roughness, height."""
    occlusion = np.clip(1 - (ndimage.gaussian_filter(height, 6, mode="wrap") - height) * 1.6, .55, 1)
    save(f"{out}/Textures/Ground/{name}.jpg", colour * occlusion[..., None], quality=92)
    nx, ny, _ = slopes(height, strength)
    save(f"{out}/Textures/Ground/{name}Detail.png",
         np.dstack([nx * .5 + .5, ny * .5 + .5, roughness, height]))


def surface(out, name, colour, height, strength, quality=92):
    save(f"{out}/Textures/Props/{name}.jpg", colour, quality=quality)
    nx, ny, nz = slopes(height, strength)
    save(f"{out}/Textures/Props/{name}Normal.jpg", np.dstack([nx * .5 + .5, ny * .5 + .5, nz * .5 + .5]),
         quality=94)


def grounds(out):
    # Asphalt: small stones in dark binder, worn patches.
    near, second, which = cells(26000, 1)
    stone = smooth(.62, .30, near)
    tone = np.random.default_rng(2).uniform(.55, 1.15, 26000)[which]
    patches = spectrum(2, 10, 1.2)
    fine = spectrum(80, 500, .3)
    colour = mix((.49, .485, .48), (.57, .56, .54), stone * tone * (.45 + .4 * patches))
    colour *= (.86 + .28 * patches)[..., None]
    height = np.clip(stone * .55 * tone + fine * .25 + patches * .1, 0, 1)
    # Strong grain flickers at speed, so the road is nearly flat.
    height = .55 + .3 * height
    ground(out, "Asphalt", colour, height, .92 - .12 * patches * stone, 1.0)

    # Sand: ripples bent by noise, and grains.
    bend = spectrum(2, 7, 1.5)
    rows = np.arange(SIZE)[:, None] / SIZE
    ripple = .5 + .5 * np.sin(2 * np.pi * (rows * 16 + (bend - .5) * 6))
    ripple = ripple ** 1.5 * smooth(.30, .65, spectrum(2, 6, 1.0))
    grain = spectrum(150, 512, 0)
    lumps = spectrum(6, 40, 1.2)
    colour = mix((.74, .60, .40), (.93, .82, .60), np.clip(.25 + .35 * ripple + .5 * (lumps - .3), 0, 1))
    colour *= (.90 + .2 * grain)[..., None]
    height = np.clip(.45 * ripple + .4 * lumps + .15 * grain, 0, 1)
    ground(out, "Sand", colour, height, .93 - .08 * grain, 3.2)

    # Grass: thousands of short strokes, from dark to light.
    image = Image.new("RGB", (SIZE, SIZE), (24, 40, 12))
    depth = Image.new("L", (SIZE, SIZE), 0)
    draw, draw_depth = ImageDraw.Draw(image), ImageDraw.Draw(depth)
    source = np.random.default_rng(3)
    clumps = spectrum(3, 14, 1.1, seed=4)
    dry = spectrum(2, 8, 1.1, seed=5)
    count = 52000
    for i in range(count):
        t = i / count
        x, y = source.uniform(0, SIZE, 2)
        a = source.normal(-math.pi / 2, .75)
        length = source.uniform(14, 34)
        k = clumps[int(y), int(x)]
        light = (.35 + .75 * t) * (.65 + .7 * k) * source.uniform(.8, 1.2)
        d = np.clip((dry[int(y), int(x)] - .45) * 2.2, 0, 1) * source.uniform(.4, 1)
        c = (np.array([92, 150, 40]) * (1 - d) + np.array([172, 172, 70]) * d) * light
        c = tuple(int(v) for v in np.clip(c, 0, 255))
        ex, ey = x + math.cos(a) * length, y + math.sin(a) * length
        z = int(255 * min(1, t * .75 + .25 * k))
        for ox in (-SIZE, 0, SIZE):
            for oy in (-SIZE, 0, SIZE):
                if -40 < x + ox < SIZE + 40 and -40 < y + oy < SIZE + 40:
                    line = (x + ox, y + oy, ex + ox, ey + oy)
                    draw.line(line, fill=c, width=3)
                    draw_depth.line(line, fill=z, width=3)
    height = ndimage.gaussian_filter(np.asarray(depth) / 255, .8, mode="wrap")
    ground(out, "Grass", np.asarray(image) / 255, height, np.full((SIZE, SIZE), .82), 1.6)

    # Rock: broken slabs with cracks and layers.
    near, second, which = cells(70, 6)
    edge = second - near
    tilt = np.random.default_rng(8).uniform(.45, 1, 70)[which]
    rough = spectrum(4, 300, 1.15)
    layers = spectrum(2, 60, 1.0, stretch=(6, 1))
    height = np.clip(tilt * .35 + rough * .45 + layers * .25 - .35 * smooth(.10, 0, edge), 0, 1)
    colour = mix((.33, .305, .27), (.68, .63, .55), np.clip(height * 1.1 + (rough - .5) * .5, 0, 1))
    moss = smooth(.55, .75, spectrum(3, 30, 1.0)) * smooth(.35, .6, height)
    colour = mix(colour, (.20, .26, .09), moss * .55)
    ground(out, "Rock", colour, height, .88 - .1 * rough, 5.0)


def frost(out):
    """The Frostcap Run: fresh and pressed snow, rock with snow in its cracks, and the ice of the lake."""
    soft = spectrum(2, 22, 1.4, seed=61)
    grain = spectrum(120, 500, .2, seed=62)
    drift = spectrum(3, 30, 1.2, stretch=(1, 2.6), seed=63)
    height = np.clip(.55 * drift + .3 * soft + .15 * grain, 0, 1)
    colour = mix((.74, .80, .90), (.92, .94, .97), np.clip(height * 1.5 - .25, 0, 1)) * (.96 + .08 * grain)[..., None]
    ground(out, "Snow", colour, height, .80 - .15 * grain, 2.0)

    # Lumps of a ball that was rolled from wet snow.
    lumps = np.clip(.6 * spectrum(5, 40, 1.0, seed=76) + .4 * spectrum(30, 200, .6, seed=77), 0, 1)
    colour = mix((.66, .73, .84), (.93, .95, .98), np.clip(lumps * 1.6 - .3, 0, 1))
    surface(out, "SnowLumps", colour, lumps, 6.0)

    # Pressed snow with the prints of tyres. The way along the road goes up in this picture.
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    rough = spectrum(5, 120, 1.0, seed=65)
    long = spectrum(4, 90, 1.0, stretch=(1, 9), seed=64)
    bend = (spectrum(2, 9, 1.4, seed=78) - .5) * .05
    prints = np.zeros((SIZE, SIZE))
    for lane, shift in enumerate((0, .37, .71)):
        # Each tyre leaves a band of arrows.
        across = ((x + bend + shift + .08 * np.sin(2 * np.pi * (y + shift))) % 1 - .5) / .085
        arrows = .5 + .5 * np.sin(2 * np.pi * (y * 26 + np.abs(across) * .9))
        prints = np.maximum(prints, smooth(1, .85, np.abs(across)) * smooth(.35, .65, arrows) * smooth(.36, .5, rough + .12 * (lane == 1)))
    height = np.clip(.30 + .30 * rough + .35 * long + .10 * grain - .28 * prints, 0, 1)
    colour = mix((.50, .60, .73), (.78, .85, .93), np.clip(height * 1.7 - .25, 0, 1))
    ground(out, "PackedSnow", colour, height, .50 + .2 * rough, 1.6)

    near, second, which = cells(60, 66)
    edge = second - near
    tilt = np.random.default_rng(67).uniform(.4, 1, 60)[which]
    rough = spectrum(4, 300, 1.15, seed=68)
    layers = spectrum(2, 60, 1.0, stretch=(1, 6), seed=69)
    height = np.clip(tilt * .3 + rough * .5 + layers * .3 - .3 * smooth(.10, 0, edge), 0, 1)
    colour = mix((.17, .19, .24), (.42, .44, .50), np.clip(height * 1.2 + (rough - .5) * .4, 0, 1))
    ledges = smooth(.50, .60, layers * .6 + spectrum(3, 40, 1.1, seed=70) * .4)
    colour = mix(colour, (.86, .90, .96), ledges)
    ground(out, "FrostRock", colour, np.clip(height + .2 * ledges, 0, 1), .85 - .1 * rough, 4.0)

    # Ice: long cracks, short ones between them, and clouds of air. The alpha channel is where snow lies.
    lines = np.zeros((SIZE, SIZE))
    for count, seed, width, strength in ((14, 71, .012, 1), (60, 72, .014, .6), (300, 73, .02, .25)):
        near, second, _ = cells(count, seed)
        bend = spectrum(3, 40, 1.0, seed=seed + 10)
        lines = np.maximum(lines, strength * smooth(width * (1 + 3 * np.clip(bend - .4, 0, 1)), 0, second - near))
    halo = ndimage.gaussian_filter(lines, 7, mode="wrap")
    air = smooth(.45, .8, spectrum(3, 40, 1.1, seed=74))
    white = np.clip(lines + 1.3 * halo + .35 * air, 0, 1)
    snow = spectrum(2, 60, 1.25, stretch=(1, 2), seed=75)
    save(f"{out}/Textures/Water/LakeIce.png", np.dstack([white, white, white, snow]))


def caldera(out):
    """The Ember Caldera: a road of old lava, cinders, ash, cracked basalt, and the noise that lava is made of."""
    # The road: slabs of smooth old lava, worn by wheels, with cinders in the joints.
    near, second, which = cells(120, 111)
    edge = second - near
    joint = smooth(.02, .10, edge + .06 * (spectrum(20, 120, .8, seed=112) - .5))
    tone = np.random.default_rng(113).uniform(0, 1, 120)[which]
    rough = spectrum(6, 300, .9, seed=114)
    flow = spectrum(3, 60, 1.1, stretch=(1, 5), seed=115)
    height = np.clip(.38 + .30 * joint + .10 * tone + .18 * rough, 0, 1)
    colour = mix((.40, .36, .345), (.56, .51, .47), np.clip(.2 + .45 * tone + .7 * (flow - .4) + .3 * (rough - .5), 0, 1))
    colour = mix(colour, (.23, .185, .17), (1 - joint) * .8)
    ground(out, "LavaRoad", colour, height, .82 - .14 * tone * joint, 1.5)

    # Cinders: small red and black stones.
    near, second, which = cells(9000, 116)
    stone = smooth(.95, .25, near / np.maximum(second, 1e-5))
    tone = np.random.default_rng(117).uniform(0, 1, 9000)[which]
    patches = spectrum(2, 12, 1.2, seed=118)
    colour = mix((.20, .115, .095), (.44, .245, .185), np.clip(.15 + .7 * tone * stone + .5 * (patches - .4), 0, 1))
    ground(out, "Cinder", colour, np.clip(.25 + .6 * stone * (.6 + .4 * tone), 0, 1), .93 - .1 * tone, 2.4)

    # Ash that the wind has blown into drifts, with stones and a little sulphur.
    drift = spectrum(3, 26, 1.2, stretch=(1, 2.8), seed=119)
    grain = spectrum(120, 500, .2, seed=120)
    near, second, which = cells(420, 121)
    size = np.random.default_rng(122).uniform(.1, .8, 420)[which]
    stones = smooth(.42 * size, .26 * size, near) * smooth(.35, .6, spectrum(2, 14, 1.1, seed=123))
    colour = mix((.215, .19, .18), (.36, .325, .305), np.clip(drift * 1.4 - .2 + .3 * (grain - .5), 0, 1))
    sulphur = smooth(.62, .82, spectrum(3, 40, 1.15, seed=124))
    colour = mix(colour, (.56, .47, .17), .55 * sulphur)
    colour = mix(colour, (.15, .13, .125), stones)
    ground(out, "Ash", colour, np.clip(.45 * drift + .2 * grain + .5 * stones, 0, 1), .95 - .1 * stones, 2.6)

    # Basalt: tall columns side by side, cracked across. The cracks are lowest, and glow near the lava.
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    bend = (spectrum(2, 10, 1.3, seed=125) - .5) * .05
    column = (x + bend) * 12
    number = np.floor(column).astype(int) % 12
    across = np.abs(column % 1 - .5) * 2
    source = np.random.default_rng(126)
    tone, shift = source.uniform(0, 1, 12)[number], source.uniform(0, 1, 12)[number]
    rough = spectrum(5, 300, 1.05, seed=127)
    breaks = (y + shift + .012 * np.sin(across * 2) + .02 * (rough - .5)) * 5
    step = np.floor(breaks).astype(int) % 5
    piece = source.uniform(0, 1, (12, 5))[number, step]
    crack = np.maximum(smooth(.80, .97, across), smooth(.06, .015, np.abs(breaks % 1 - .5) * 2 * .5))
    height = np.clip(.34 + .24 * (1 - across ** 3) + .22 * piece + .25 * (rough - .3), 0, 1) * (1 - .85 * crack)
    colour = mix((.115, .10, .105), (.30, .265, .255), np.clip(.55 * height + .4 * tone + .35 * (rough - .4), 0, 1))
    colour = mix(colour, (.40, .20, .13), .45 * smooth(.6, .8, spectrum(3, 30, 1.1, seed=128)))
    ground(out, "Basalt", colour, height, .86 - .14 * rough, 4.0)

    # Lava: r is 0 in the cracks between plates, g flows, b glows slowly, a is a fine grain.
    near, second, _ = cells(46, 129)
    warp = spectrum(3, 40, 1.1, seed=130)
    plates = smooth(0, .42, second - near + .16 * (warp - .5))
    save(f"{out}/Textures/Water/LavaNoise.png", np.dstack([
        plates * (.72 + .28 * warp), spectrum(3, 60, 1.25, stretch=(1, 1.8), seed=131),
        spectrum(2, 16, 1.4, seed=132), spectrum(30, 300, .7, seed=133)]))


def monastery(out):
    """The Cloud Monastery: flagstones, raked gravel, moss with petals, pale rock, tiles of a roof."""
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    # The road: long worn flagstones in shifted rows, with moss in the joints.
    bend = (spectrum(3, 9, 1.4, seed=141) - .5) * .010
    rows = (y + bend) * 7
    row = np.floor(rows).astype(int) % 7
    columns = (x + np.roll(bend, 300, 0)) * 3 + np.array([0, .45, .15, .62, .28, .8, .5])[row]
    stone = row * 3 + np.floor(columns).astype(int) % 3
    fy, fx = rows % 1, columns % 1
    edge = np.minimum(np.minimum(fy, 1 - fy) / 7, np.minimum(fx, 1 - fx) / 3)
    joint = smooth(.003, .013, edge + .004 * (spectrum(30, 200, .6, seed=142) - .5))
    source = np.random.default_rng(143)
    tone, warm = source.uniform(0, 1, 21)[stone], source.uniform(0, 1, 21)[stone]
    rough = spectrum(6, 300, .9, seed=144)
    worn = spectrum(2, 14, 1.2, seed=145)
    colour = mix((.52, .49, .47), (.68, .63, .58), np.clip(.15 + .6 * tone + .5 * (worn - .4) + .3 * (rough - .5), 0, 1))
    colour = mix(colour, colour * (1.06, .97, .88), warm)
    moss = smooth(.50, .68, spectrum(3, 40, 1.1, seed=146))
    colour = mix(colour, mix((.27, .25, .22), (.24, .31, .13), moss), 1 - joint)
    ground(out, "Flagstones", colour, np.clip(.36 + .34 * joint + .08 * tone + .2 * (rough - .5), 0, 1), .84 - .12 * worn * joint, 1.3)

    # Gravel that monks have raked into lines around nothing in particular.
    near, second, which = cells(16000, 147)
    pebble = smooth(.95, .2, near / np.maximum(second, 1e-5))
    tone = np.random.default_rng(148).uniform(0, 1, 16000)[which]
    way = (spectrum(1, 4, 1.8, seed=149) - .5) * .30
    line = .5 + .5 * np.sin(2 * np.pi * (y + way) * 14)
    colour = mix((.60, .565, .53), (.83, .79, .73), np.clip(.1 + .45 * tone * pebble + .45 * line, 0, 1))
    ground(out, "RakedGravel", colour, np.clip(.15 + .5 * line + .3 * pebble * (.5 + .5 * tone), 0, 1), .95 - .08 * tone, 3.0)

    # Moss: soft cushions, a little grass, and petals that lie on it.
    near, _, which = cells(240, 150)
    cushion = np.clip(1 - near * near * 1.1, 0, 1)
    soft = spectrum(4, 40, 1.2, seed=151)
    fine = spectrum(90, 500, .2, seed=152)
    height = np.clip(.45 * cushion + .3 * soft + .25 * fine, 0, 1)
    colour = mix((.10, .165, .055), (.40, .49, .165), np.clip(height * 1.5 - .3, 0, 1))
    colour = mix(colour, (.47, .45, .20), .5 * smooth(.58, .78, spectrum(2, 10, 1.2, seed=153)))
    near, _, which = cells(1500, 154)
    source = np.random.default_rng(155)
    size = source.uniform(-.1, .30, 1500)[which]
    petals = smooth(size, size - .06, near) * smooth(.44, .60, spectrum(2, 12, 1.2, seed=156))
    colour = mix(colour, mix((.80, .42, .50), (.95, .76, .78), source.uniform(0, 1, 1500)[which]), petals * .9)
    ground(out, "PetalMoss", colour, np.clip(height + .12 * petals, 0, 1), .92 - .15 * petals, 2.6)

    # Pale rock in layers, with dark streaks where water runs, and moss on the ledges.
    layers = spectrum(2, 70, 1.05, stretch=(1, 7), seed=157)
    rough = spectrum(4, 300, 1.1, seed=158)
    near, second, which = cells(46, 159)
    crack = smooth(.07, 0, second - near + .10 * (rough - .5))
    streak = smooth(.52, .75, spectrum(2, 50, 1.0, stretch=(6, 1), seed=160))
    height = np.clip(.55 * layers + .42 * rough - .30 * crack, 0, 1)
    colour = mix((.50, .475, .47), (.84, .78, .72), np.clip(height * 1.6 - .20, 0, 1))
    colour = mix(colour, (.42, .40, .41), .45 * streak)
    colour = mix(colour, (.25, .31, .13), .65 * smooth(.60, .74, layers * .6 + spectrum(3, 30, 1.1, seed=161) * .4))
    ground(out, "Karst", colour, height, .90 - .1 * rough, 2.8)

    # The upper side of a cloud, with soft billows and lavender between them.
    near, second, which = cells(60, 164)
    billow = np.clip(1 - near ** 2 * 1.5, 0, 1) * .6 + .4 * np.clip(1 - cells(260, 165)[0] ** 2 * 1.5, 0, 1)
    billow = ndimage.gaussian_filter(billow, 9, mode="wrap") + .25 * (spectrum(2, 30, 1.4, seed=166) - .5)
    colour = mix((.50, .51, .68), (.93, .89, .90), smooth(.12, .80, billow))
    surface(out, "CloudTop", colour, np.clip(billow, 0, 1), 10.0)

    # A roof: rows of round tiles, glazed. The way down goes down in the picture.
    across = (x * 8) % 1
    tile = np.sqrt(np.clip(1 - ((across - .5) / .36) ** 2, 0, 1))
    way = (y * 6) % 1
    step = smooth(0, .05, way) * (.72 + .28 * way)
    height = np.clip(.12 + .75 * tile * step + .12 * step, 0, 1)
    tone = np.random.default_rng(162).uniform(.72, 1.12, 48)[np.floor(x * 8).astype(int) % 8 * 6 + np.floor(y * 6).astype(int) % 6]
    colour = mix((.018, .07, .085), (.07, .27, .28), np.clip(height * tone, 0, 1))
    colour = mix(colour, (.20, .25, .16), .45 * smooth(.6, .8, spectrum(4, 80, 1.0, seed=163)))
    surface(out, "RoofTiles", colour, height, 7.0)


def temple(out):
    """The Drum Temple: paving, the stone of the moving floor and the skin of the giant drums."""
    # Paving: stones in shifted rows, each a little different, with moss in the joints.
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    bend = (spectrum(3, 9, 1.4, seed=41) - .5) * .008
    rows = (y + bend) * 6
    row = np.floor(rows).astype(int) % 6
    columns = (x + np.roll(bend, 200, 0)) * 4 + (row % 2) * .5
    stone = row * 4 + np.floor(columns).astype(int) % 4
    fy, fx = rows % 1, columns % 1
    edge = np.minimum(np.minimum(fy, 1 - fy) / 6, np.minimum(fx, 1 - fx) / 4)
    joint = smooth(.004, .014, edge)
    source = np.random.default_rng(42)
    tone = source.uniform(0, 1, 24)[stone]
    warm = source.uniform(0, 1, 24)[stone]
    rough = spectrum(5, 260, 1.0, seed=43)
    worn = spectrum(2, 9, 1.2, seed=44)
    colour = mix((.50, .42, .34), (.74, .63, .50), np.clip(.15 + .55 * tone + .5 * (rough - .4), 0, 1))
    colour = mix(colour, (.60, .40, .30), .35 * warm)
    colour = mix(colour, (.27, .27, .15), (1 - joint) * (.45 + .4 * smooth(.35, .6, worn)))
    height = np.clip(.45 + joint * (.22 + .08 * tone) + .12 * rough, 0, 1)
    ground(out, "Paving", colour, height, .86 - .10 * worn * joint, 2.2)

    # One floor stone with a carved spiral drum sign. The second picture says where it glows.
    x, y = x * 2 - 1, y * 2 - 1
    r, a = np.hypot(x, y), np.arctan2(y, x)
    side = np.maximum(np.abs(x), np.abs(y))

    def line(distance, width):
        return smooth(width, width * .55, np.abs(distance))
    carved = line(side - .86, .035) + line(r - .66, .035) + line(r - .16, .06)
    spiral = (r - .24) / .36 - ((a / (2 * np.pi)) * 3 % 1)
    carved += line(spiral, .16) * smooth(.24, .27, r) * smooth(.61, .58, r)
    corner = np.hypot(np.abs(x) - .70, np.abs(y) - .70)
    carved = np.clip(carved + line(corner - .06, .03), 0, 1)
    wear = spectrum(4, 200, 1.0, seed=45)
    block = smooth(1.0, .955, side)
    colour = mix((.40, .33, .28), (.62, .53, .43), np.clip(.2 + .8 * wear, 0, 1)) * (.45 + .55 * block)[..., None]
    surface(out, "FloorStone", colour * (1 - .55 * carved)[..., None],
            ndimage.gaussian_filter(np.clip(.75 * block + .15 * wear - .5 * carved, 0, 1), 1.2), 3.5)
    halo = ndimage.gaussian_filter(carved, 14)
    save(f"{out}/Textures/Props/FloorStoneGlow.jpg", np.dstack([carved * .9 + halo * .35] * 3), quality=90)

    # Hide with a painted sun.
    veins = spectrum(3, 120, 1.2, seed=46)
    colour = mix((.80, .66, .46), (.95, .86, .68), np.clip(veins * 1.1, 0, 1))
    rays = smooth(.42, .58, .5 + .5 * np.cos(a * 16)) * smooth(.44, .47, r) * smooth(.80 - .05, .72, r)
    paint = np.clip(rays + line(r - .38, .05) + line(r - .88, .035) + smooth(.17, .15, r), 0, 1)
    scratched = paint * (1 - .5 * smooth(.6, .75, spectrum(8, 200, .7, seed=47)))
    colour = mix(colour, (.62, .10, .05), scratched)
    colour *= (1 - .35 * smooth(.85, 1.0, r))[..., None]
    surface(out, "DrumSkin", colour, .5 + .3 * veins, 1.0)
    ring = smooth(.98, .70, r) * (.35 + .65 * paint)
    save(f"{out}/Textures/Props/DrumSkinGlow.jpg", np.dstack([ring] * 3), quality=90)


def treetops(out):
    """The Canopy Switchyard: planks that lie across the road, and moss that grows over them."""
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    count = 16
    row = np.floor(y * count).astype(int) % count
    fy = y * count % 1
    source = np.random.default_rng(61)
    tone, warm = source.uniform(0, 1, count)[row], source.uniform(0, 1, count)[row]
    # Planks end at different places, with two nails on each side.
    ends = source.uniform(0, 1, count)[row]
    gap = np.abs((x - ends + .5) % 1 - .5)
    joint = smooth(.02, .075, np.minimum(fy, 1 - fy)) * smooth(.0008, .0035, gap)
    grain = spectrum(20, 500, .5, stretch=(1, 14), seed=62)
    broad = spectrum(3, 60, 1.0, stretch=(1, 7), seed=63)
    shifted = grain[(np.arange(SIZE)[:, None]), (np.arange(SIZE)[None, :] + row * 137) % SIZE]
    nails = sum(np.exp(-(((gap - .018) * 8) ** 2 + ((fy - at) * .5) ** 2) / .0022 ** 2 / 600) for at in (.28, .72))
    nails = np.clip(nails, 0, 1)
    worn = spectrum(2, 8, 1.2, seed=64)
    colour = mix((.36, .25, .15), (.70, .53, .34), np.clip(.10 + .5 * tone + .55 * (shifted - .3) + .3 * (broad - .5), 0, 1))
    colour = mix(colour, (.56, .50, .42), .45 * warm * worn)
    colour = mix(colour, (.13, .10, .06), 1 - joint)
    colour = mix(colour, (.10, .09, .09), nails * .9)
    height = np.clip(joint * (.55 + .18 * tone) + .16 * shifted + .1 * broad, 0, 1)
    surface(out, "Planks", colour, ndimage.gaussian_filter(height, .9, mode="wrap"), 2.2)

    # Moss with some of the wood showing through.
    cushions, second, which = cells(900, 65)
    lumps = np.clip(1 - cushions * 1.5, 0, 1) ** .6
    fine = spectrum(60, 512, .2, seed=66)
    cover = smooth(.40, .56, spectrum(3, 24, 1.1, seed=67) + .12 * lumps)
    shade = np.random.default_rng(68).uniform(.6, 1.1, 900)[which]
    green = mix((.10, .19, .05), (.42, .55, .15), np.clip(.15 + .45 * lumps * shade + .55 * (fine - .2), 0, 1))
    colour = mix(colour * .7, green, cover * .92)
    height = np.clip(height * .5 * (1 - cover) + cover * (.35 + .4 * lumps + .2 * fine), 0, 1)
    surface(out, "MossPlanks", colour, ndimage.gaussian_filter(height, .8, mode="wrap"), 2.6)


def carnival(out):
    """Boards, cobbles, the floors of carousels and gears, striped cloth, a clock face and the evening sky."""
    rows = np.arange(SIZE)[:, None] / SIZE * np.ones((1, SIZE))
    columns = rows.T
    # Boards across the road with worn paint in two dusty colours.
    count = 10
    board = np.floor(rows * count).astype(int)
    within = rows * count - board
    gap = smooth(0, .035, within) * smooth(1, .965, within)
    source = np.random.default_rng(41)
    tone = source.uniform(.82, 1.12, count)[board]
    grain = spectrum(3, 260, .85, stretch=(1, 9), seed=42)
    wood = mix((.48, .34, .25), (.80, .62, .46), np.clip(grain * 1.1 - .05, 0, 1))
    diamond = np.abs((columns * 2) % 1 - .5) + np.abs((rows * 2) % 1 - .5) < .5
    paint = np.where(diamond[..., None], (.66, .40, .50), (.44, .46, .62))
    worn = smooth(.42, .66, .55 * spectrum(3, 60, 1.0, seed=43) + .45 * grain)
    colour = mix(paint * (.85 + .3 * grain)[..., None], wood, worn * .8) * tone[..., None]
    height = np.clip(.62 * gap + .2 * grain + .1 * (1 - worn), 0, 1)
    ground(out, "Boards", colour * (.35 + .65 * gap)[..., None], height, .62 + .25 * worn, 2.2)
    # Rounded cobbles.
    near, second, which = cells(420, 44)
    edge = second - near
    dome = np.sqrt(np.clip(edge * 1.5, 0, 1))
    tone = np.random.default_rng(45).uniform(0, 1, 420)[which]
    colour = mix(mix((.36, .34, .40), (.62, .55, .55), tone), (.15, .14, .15), 1 - smooth(.04, .2, edge))
    fine = spectrum(20, 400, .7, seed=46)
    ground(out, "Cobble", colour * (.8 + .4 * fine)[..., None], np.clip(.8 * dome + .2 * fine, 0, 1),
           .75 - .15 * dome, 5)

    # The round floors are drawn once over the whole disc.
    size = 2048
    y, x = np.mgrid[0:size, 0:size]
    x = (x + .5) / size * 2 - 1
    y = 1 - (y + .5) / size * 2
    r = np.sqrt(x * x + y * y)
    a = np.arctan2(y, x) / (2 * np.pi) % 1
    grain = spectrum(3, 500, .85, stretch=(1, 8), size=size, seed=47)
    blot = spectrum(3, 60, 1.0, size=size, seed=48)
    sector = (a * 20).astype(int) % 2
    colour = np.where(sector[..., None] == 1, (.80, .70, .54), (.52, .07, .09))
    band = (r > .93) | ((r > .33) & (r < .37))
    colour = np.where(band[..., None], (.10, .20, .36), colour)
    for ring in (.93, .37, .33, .985):
        colour = mix(colour, (.86, .60, .20), smooth(.007, .004, np.abs(r - ring)))
    # A star in each sector.
    turn = (a * 20) % 1 - .5
    sx, sy = turn * 2 * np.pi / 20 * r, r - .83
    angle = np.arctan2(sx, sy)
    star = np.hypot(sx, sy) < .036 * (.72 + .28 * np.cos(5 * angle))
    colour = np.where(star[..., None], np.where(sector[..., None] == 1, (.52, .07, .09), (.86, .66, .28)), colour)
    # Boards that follow the circle.
    ring_gap = smooth(0, .05, (r * 26) % 1) * smooth(1, .95, (r * 26) % 1)
    worn = smooth(.55, .72, .6 * blot + .4 * grain)
    colour = mix(colour * (.8 + .4 * grain)[..., None], (.36, .25, .18), worn * .7) * (.55 + .45 * ring_gap)[..., None]
    surface(out, "CarouselFloor", colour, np.clip(.7 * ring_gap + .3 * grain, 0, 1), 3)

    # A brass plate with turned grooves, spokes and rivets.
    brushed = spectrum(8, 500, .5, size=size, seed=49)
    spoke = np.abs(((a * 6) % 1) - .5) * 2 * np.pi / 6 * r
    window = smooth(.10, .112, spoke) * smooth(.34, .35, r) * smooth(.72, .71, r)
    groove = smooth(.004, .008, np.abs(r - .80)) * smooth(.004, .008, np.abs(r - .28))
    height = np.clip(.8 - .5 * window - .25 * (1 - groove) + .05 * brushed, 0, 1)
    rivets = np.zeros_like(r)
    for n, ring in ((36, .76), (12, .22), (36, .88)):
        turn = ((a * n) % 1 - .5) * 2 * np.pi / n
        d = np.hypot(turn * ring, r - ring)
        rivets = np.maximum(rivets, np.sqrt(np.clip(1 - (d / .011) ** 2, 0, 1)))
    height = np.clip(height + .2 * rivets, 0, 1)
    teal = (.09, .24, .27)
    colour = mix(mix((.62, .40, .15), (.88, .62, .27), .3 + .5 * brushed), teal, window)
    colour = mix(colour, (.20, .30, .24), smooth(.60, .78, blot) * .55)
    colour *= (.5 + .5 * groove)[..., None]
    surface(out, "GearPlate", colour, ndimage.gaussian_filter(height, 1.5), 6)

    # Stripes from the top of tents and roofs downwards, u goes around.
    seam = np.abs((columns * 2) % 1 - .5) * 2
    fold = spectrum(2, 40, 1.4, stretch=(1, 5), seed=50)
    weave = spectrum(200, 512, 0, seed=51)
    red = smooth(.49, .51, (columns * 1) % 1)
    for name, dark in (("StripesRed", (.66, .06, .07)), ("StripesBlue", (.05, .22, .42))):
        colour = mix(dark, (.92, .84, .68), red) * (.75 + .35 * fold + .1 * weave)[..., None]
        colour *= (.8 + .2 * smooth(1, .94, seam))[..., None]
        surface(out, name, colour, .7 * fold + .1 * weave, 3)

    # A clock face with twelve bananas instead of numbers.
    image = Image.new("RGB", (SIZE, SIZE), (238, 214, 160))
    draw = ImageDraw.Draw(image)
    c = SIZE / 2
    for radius, fill in ((511, (120, 74, 22)), (478, (240, 218, 168)), (470, (60, 34, 26)), (460, (244, 224, 176))):
        draw.ellipse((c - radius, c - radius, c + radius, c + radius), fill=fill)
    for i in range(60):
        b = 2 * math.pi * i / 60
        inner = 420 if i % 5 else 400
        draw.line((c + inner * math.cos(b), c + inner * math.sin(b), c + 448 * math.cos(b), c + 448 * math.sin(b)),
                  fill=(60, 34, 26), width=6 if i % 5 else 14)
    for i in range(12):
        b = 2 * math.pi * i / 12
        cx, cy = c + 325 * math.cos(b), c + 325 * math.sin(b)
        points = []
        for t in np.linspace(-1, 1, 20):
            points.append((62 * t, 22 - 30 * (1 - t * t) - 6))
        for t in np.linspace(1, -1, 20):
            points.append((62 * t, 22 - 62 * (1 - t * t) - 6))
        ca, sa = math.cos(b + math.pi / 2), math.sin(b + math.pi / 2)
        draw.polygon([(cx + px * ca - py * sa, cy + px * sa + py * ca) for px, py in points],
                     fill=(214, 138, 20), outline=(60, 34, 26), width=6)
    draw.ellipse((c - 120, c - 120, c + 120, c + 120), fill=(190, 60, 34), outline=(60, 34, 26), width=8)
    save(f"{out}/Textures/Props/ClockFace.jpg", np.asarray(image) / 255, quality=92)

    # The blue hour: a warm rim, deep blue above and the first stars.
    w, h = 1024, 512
    up = np.cos((np.arange(h)[:, None] + .5) / h * np.pi) * np.ones((1, w))
    around = (np.arange(w)[None, :] + .5) / w * 2 * np.pi - np.pi
    west = .5 + .5 * np.cos(around - 2.4)
    low = np.exp(-np.maximum(up, 0) * 7)
    middle = np.exp(-((up - .16) / .20) ** 2)
    pixels = mix(np.ones((h, w, 3)) * (.10, .13, .40), (.95, .38, .32), low * (.25 + .75 * west))
    pixels += (middle * (.35 + .4 * west))[..., None] * np.array((.36, .13, .42))
    stars = np.random.default_rng(52)
    for _ in range(900):
        v, u = stars.uniform(0, .42), stars.uniform(0, 1)
        if stars.uniform() < math.sin(v * math.pi):
            pixels[int(v * h), int(u * w)] += stars.uniform(.3, 1) ** 3 * 1.6 * np.array((.85, .9, 1))
    pixels[h // 2 + 1:] = pixels[h // 2]
    pixels *= 1.35
    write_hdr(f"{out}/Textures/Sky/Carnival.hdr", pixels)


def bigtop(out):
    """Blue boards with stars, sawdust, trodden straw and cloth for the crowd's side of the circus."""
    rows = np.arange(SIZE)[:, None] / SIZE * np.ones((1, SIZE))
    columns = rows.T
    count = 8
    board = np.floor(columns * count).astype(int)
    within = columns * count - board
    # Each board is made of pieces that end at another place.
    shift = np.random.default_rng(61).uniform(0, 1, count)[board]
    piece = np.floor(rows * 2 + shift).astype(int) % 2
    along = (rows * 2 + shift) % 1
    gap = smooth(0, .04, within) * smooth(1, .96, within) * smooth(0, .008, along) * smooth(1, .992, along)
    tone = np.random.default_rng(62).uniform(.80, 1.14, (count, 2))[board, piece]
    grain = spectrum(3, 260, .85, stretch=(9, 1), seed=63)
    blot = spectrum(3, 40, 1.1, seed=64)
    paint = np.ones((SIZE, SIZE, 1)) * (.12, .23, .50)
    # Two rows of cream stars, with a thin ring around every second one.
    for cx, cy, size in ((.25, .25, .105), (.75, .75, .105), (.75, .25, .045), (.25, .75, .045)):
        dx = (columns - cx + .5) % 1 - .5
        dy = (rows - cy + .5) % 1 - .5
        r = np.hypot(dx, dy)
        # From 0 at each point to 36 degrees between two of them, where the star is 0.42 as far from its middle.
        turn = (np.arctan2(dy, dx) + math.pi / 2) / (2 * math.pi) * 5
        a = np.abs(turn - np.round(turn)) * 2 * math.pi / 5
        fifth = math.pi / 5
        star = smooth(.004, -.004, r - size * .42 * math.sin(fifth) / (np.sin(a) + .42 * np.sin(fifth - a)))
        paint = mix(paint, (.88, .70, .40), star)
        if size > .1:
            paint = mix(paint, (.66, .12, .10), smooth(.012, .008, np.abs(r - .165)))
    worn = smooth(.50, .72, .6 * blot + .4 * grain)
    wood = mix((.34, .22, .14), (.64, .46, .30), grain)
    colour = mix(paint * (.80 + .4 * grain)[..., None], wood, worn * .75) * tone[..., None]
    height = np.clip(.62 * gap + .2 * grain + .1 * (1 - worn), 0, 1)
    ground(out, "StarBoards", colour * (.35 + .65 * gap)[..., None], height, .50 + .32 * worn, 2.2)

    # Sawdust: small chips on soft heaps.
    near, second, which = cells(5200, 65)
    chip = np.random.default_rng(66).uniform(0, 1, 5200)[which]
    edge = smooth(.0, .012, second - near)
    soft = spectrum(2, 18, 1.4, seed=67)
    fine = spectrum(60, 500, .4, seed=68)
    colour = mix((.58, .40, .24), (.92, .74, .52), np.clip(.55 * chip + .45 * fine, 0, 1))
    colour = mix(colour, (.50, .33, .20), smooth(.52, .75, soft) * .45)
    ground(out, "Sawdust", colour * (.72 + .28 * edge)[..., None],
           np.clip(.35 * soft + .4 * chip * edge + .2 * fine, 0, 1), .88 + .06 * fine, 3)

    # Straw: thin blades in all directions over the same dust.
    size = SIZE
    image = Image.new("RGB", (size, size), (134, 84, 42))
    high = Image.new("L", (size, size), 40)
    draw, bump = ImageDraw.Draw(image), ImageDraw.Draw(high)
    source = np.random.default_rng(69)
    for i in range(5200):
        x, y, a, long = source.uniform(0, size), source.uniform(0, size), source.uniform(0, math.pi), source.uniform(25, 95)
        t = i / 5200
        shade = source.uniform(.55, 1.05) * (.55 + .45 * t)
        fill = tuple(int(c * shade) for c in (238, 188, 92))
        for ox in (-size, 0, size):
            for oy in (-size, 0, size):
                if -100 < x + ox < size + 100 and -100 < y + oy < size + 100:
                    line = (x + ox, y + oy, x + ox + long * math.cos(a), y + oy + long * math.sin(a))
                    draw.line(line, fill=fill, width=4)
                    bump.line(line, fill=int(70 + 180 * t), width=4)
    height = ndimage.gaussian_filter(np.asarray(high) / 255, 1, mode="wrap")
    ground(out, "Straw", np.asarray(image) / 255, height, .8 - .1 * height, 3)


def props(out):
    rows = np.arange(SIZE)[:, None] / SIZE * np.ones((1, SIZE))
    columns = rows.T
    # Palm bark: rings with fibres.
    wave = (rows * 14 + (spectrum(2, 6, 1.3) - .5) * .55) % 1
    ring = smooth(0, .75, wave) * smooth(1, .9, wave)
    fibre = spectrum(10, 300, .7, stretch=(1, 7))
    height = np.clip(.6 * ring + .4 * fibre, 0, 1)
    surface(out, "Bark", mix((.17, .12, .08), (.56, .46, .34), np.clip(height * .9 + .1 * fibre, 0, 1)),
            height, 5)
    # Planks.
    plank = np.floor(columns * 6)
    within = columns * 6 - plank
    gap = smooth(.0, .035, within) * smooth(1, .965, within)
    shift = np.random.default_rng(9).uniform(0, 1, 6)[plank.astype(int)]
    grain = spectrum(3, 260, .85, stretch=(9, 1))
    tone = np.clip(.25 + grain * .75 + (shift - .5) * .35, 0, 1)
    surface(out, "Wood", mix((.20, .11, .05), (.66, .43, .22), tone) * (.25 + .75 * gap)[..., None],
            np.clip(gap * .6 + grain * .4, 0, 1), 3.5)
    # Bamboo with joints.
    joint = np.abs(((rows * 2) % 1) - .5)
    groove = smooth(.0, .012, joint)
    swell = np.exp(-((joint - .02) / .012) ** 2)
    streak = spectrum(6, 200, .8, stretch=(1, 14))
    colour = mix((.50, .40, .13), (.84, .72, .36), np.clip(streak * .9 + .1, 0, 1))
    colour = mix(colour, (.33, .42, .12), smooth(.55, .8, spectrum(2, 5, 1.0)) * .5)
    surface(out, "Bamboo", colour * (.35 + .65 * groove)[..., None],
            np.clip(.45 * groove + .4 * swell + .12 * streak, 0, 1), 4)
    # Kerb stripes along the road, a bit worn.
    stripe = smooth(.49, .51, (rows * 2) % 1) * smooth(1, .98, (rows * 2) % 1)
    worn = smooth(.62, .8, spectrum(4, 120, .8))
    colour = mix(mix((.93, .69, .08), (.10, .36, .13), stripe), (.42, .40, .36), worn * .7)
    surface(out, "Kerb", colour, 1 - worn * .5, 2.5)
    # Ripples for the water.
    waves = sum(spectrum(lo, hi, s, seed=20 + i) * w for i, (lo, hi, s, w) in
                enumerate([(3, 12, 1.6, .5), (10, 60, 1.6, .5)]))
    nx, ny, nz = slopes(ndimage.gaussian_filter(waves, 1.5, mode="wrap"), 14)
    save(f"{out}/Textures/Water/Ripples.png", np.dstack([nx * .5 + .5, ny * .5 + .5, nz * .5 + .5]))
    # Clouds: large shapes, detail and foam bubbles.
    near, _, _ = cells(900, 30)
    save(f"{out}/Textures/Sky/CloudNoise.png",
         np.dstack([spectrum(2, 40, 1.75, seed=31), spectrum(12, 300, 1.2, seed=32),
                    np.clip(1 - near, 0, 1)]))


def banner(out, font_file):
    w, h = 2048, 192
    image = Image.new("RGB", (w, h), (214, 62, 20))
    draw = ImageDraw.Draw(image)
    for i in range(-4, 40):
        draw.polygon([(i * 110, 0), (i * 110 + 55, 0), (i * 110 - 5, h), (i * 110 - 60, h)],
                     fill=(196, 48, 14))
    for x in range(0, w, 48):
        for k in range(2):
            for y in (0, h - 24):
                draw.rectangle((x + ((k + (y > 0)) % 2) * 24, y + k * 12,
                                x + ((k + (y > 0)) % 2) * 24 + 23, y + k * 12 + 11), fill=(20, 20, 22))
                draw.rectangle((x + ((k + 1 + (y > 0)) % 2) * 24, y + k * 12,
                                x + ((k + 1 + (y > 0)) % 2) * 24 + 23, y + k * 12 + 11),
                               fill=(240, 236, 226))
    font = ImageFont.truetype(font_file, 132)
    for text, x in (("CANOPY KART", w // 2),):
        draw.text((x, h // 2 + 2), text, font=font, anchor="mm", fill=(255, 226, 92),
                  stroke_width=9, stroke_fill=(74, 24, 8))
    # Bananas on both sides.
    for x, flip in ((330, 1), (w - 330, -1)):
        points = []
        for t in np.linspace(0, 1, 30):
            a = math.pi * (.12 + .76 * t)
            points.append((x + flip * math.cos(a) * 92, 42 + math.sin(a) * 88))
        for t in np.linspace(1, 0, 30):
            a = math.pi * (.12 + .76 * t)
            points.append((x + flip * math.cos(a) * 80, 30 + math.sin(a) * 58))
        draw.polygon(points, fill=(255, 212, 48), outline=(74, 24, 8), width=5)
    path = f"{out}/Textures/Props/Banner.jpg"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path, quality=93)


def write_hdr(path, pixels):
    """Writes a Radiance file without compression."""
    brightest = np.maximum(pixels.max(-1), 1e-9)
    mantissa, exponent = np.frexp(brightest)
    scaled = pixels * (mantissa * 256 / brightest)[..., None]
    data = np.dstack([np.clip(scaled, 0, 255), exponent + 128]).astype(np.uint8)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y %d +X %d\n" % pixels.shape[:2])
        f.write(data.tobytes())
    print(path, os.path.getsize(path) // 1024, "KB")


def sky(out, name, sun_direction, air=1.0, haze=1.0, tint=(1, 1, 1)):
    """Renders a clear sky with Blender, turned so that its sun matches the engine's light."""
    import bpy
    x, y, z = -np.array(sun_direction, float) / np.linalg.norm(sun_direction)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 4
    scene.render.resolution_x, scene.render.resolution_y = 512, 256
    world = bpy.data.worlds.new("Sky")
    scene.world = world
    world.use_nodes = True
    node = world.node_tree.nodes.new("ShaderNodeTexSky")
    node.sun_disc = False
    node.sun_elevation = math.asin(y)
    node.sun_rotation = 0
    node.air_density = air
    node.aerosol_density = haze
    world.node_tree.links.new(node.outputs[0], world.node_tree.nodes["Background"].inputs[0])
    camera = bpy.data.cameras.new("Camera")
    camera.type = "PANO"
    camera.panorama_type = "EQUIRECTANGULAR"
    holder = bpy.data.objects.new("Camera", camera)
    holder.rotation_euler = (math.pi / 2, 0, 0)
    scene.collection.objects.link(holder)
    scene.camera = holder
    scene.render.image_settings.file_format = "OPEN_EXR"
    scene.view_settings.view_transform = "Raw"
    scene.render.filepath = "/tmp/sky.exr"
    bpy.ops.render.render(write_still=True)
    loaded = bpy.data.images.load("/tmp/sky.exr")
    pixels = np.array(loaded.pixels[:], dtype=np.float32).reshape(256, 512, -1)[::-1, :, :3].copy()
    # The brightest column is the sun's. The engine looks up u = (atan2(z, x) + pi) / 2 pi.
    column = ndimage.gaussian_filter1d(pixels[:120].sum((0, 2)), 9, mode="wrap").argmax()
    wanted = int((math.atan2(z, x) + math.pi) / (2 * math.pi) * 512)
    pixels = np.roll(pixels, wanted - column, 1)
    pixels = ndimage.gaussian_filter(pixels, (1.5, 3, 0), mode=("nearest", "wrap", "nearest"))
    pixels[129:] = pixels[127]
    # Scale so that the upper sky has a brightness of about 0.75.
    pixels *= .75 / pixels[:110].mean() * np.array(tint)
    write_hdr(f"{out}/Textures/Sky/{name}.hdr", pixels)
    print(name, "horizon", pixels[126].mean(0), "zenith", pixels[2].mean(0))


def particles(out):
    """Soft pictures for smoke, sparks, flames and stars. White, so that the game can colour them."""
    n = 256
    y, x = np.mgrid[-1:1:n * 1j, -1:1:n * 1j]
    r = np.hypot(x, y)
    noise = spectrum(3, 24, 1.3, size=n, seed=40)

    def write(name, alpha, light=None):
        light = np.ones((n, n)) if light is None else light
        save(f"{out}/Textures/Effects/{name}.png", np.dstack([light, light, light, alpha]))

    write("Smoke", smooth(1, .15, r + (noise - .5) * .9) * .8, .78 + .22 * smooth(.6, -.6, y + noise * .5))
    write("Spark", np.clip(np.exp(-(r / .16) ** 2) + .55 * np.exp(-(r / .4) ** 2) - .003, 0, 1))
    write("Flame", smooth(1, .1, r * 1.05 + (noise - .5) * .7))
    a = np.arctan2(y, x) + math.pi / 2
    point = np.abs(((a / (2 * math.pi) * 5) % 1) - .5) * 2
    write("Star", smooth(.02, -.02, r - (.42 + .48 * point ** 1.4)))


def interface(out):
    """Pictures for the race display, drawn large and scaled down for smooth edges."""
    def write(name, size, draw_it):
        big = Image.new("RGBA", (size[0] * 4, size[1] * 4), (38, 20, 10, 0))
        draw_it(ImageDraw.Draw(big), size[0] * 4, size[1] * 4)
        os.makedirs(f"{out}/Interface/Race", exist_ok=True)
        big.resize(size, Image.LANCZOS).save(f"{out}/Interface/Race/{name}.png")

    def slot(d, w, h):
        d.rounded_rectangle((8, 8, w - 8, h - 8), 150, fill=(38, 20, 10, 235))
        d.rounded_rectangle((32, 32, w - 32, h - 32), 128, fill=(255, 200, 60, 255))
        d.rounded_rectangle((68, 68, w - 68, h - 68), 96, fill=(28, 74, 60, 205))
    write("Slot", (160, 160), slot)
    write("Panel", (512, 512), lambda d, w, h: (
        d.rounded_rectangle((8, 8, w - 8, h - 8), 170, fill=(255, 200, 60, 255)),
        d.rounded_rectangle((40, 40, w - 40, h - 40), 140, fill=(24, 56, 48, 236))))
    write("Dot", (64, 64), lambda d, w, h: (
        d.ellipse((8, 8, w - 8, h - 8), fill=(38, 20, 10, 255)),
        d.ellipse((44, 44, w - 44, h - 44), fill=(255, 255, 255, 255))))
    def paper_lantern(body, ribs, metal):
        def draw(d, w, h):
            dark = (38, 20, 10, 255)
            m = w / 2
            d.line((m, 10, m, 70), fill=dark, width=40)
            d.ellipse((24, 84, w - 24, h - 60), fill=dark)
            d.ellipse((52, 112, w - 52, h - 88), fill=body)
            for k in (.33, .66):
                x = (m - 52) * k
                d.ellipse((m - x, 112, m + x, h - 88), outline=ribs, width=10)
            for y in (60, h - 116):
                d.rounded_rectangle((m - 92, y, m + 92, y + 76), 24, fill=dark)
                d.rounded_rectangle((m - 70, y + 20, m + 70, y + 56), 14, fill=metal)
            for x in (-34, 0, 34):
                d.line((m + x, h - 44, m + x, h - 8), fill=dark, width=14)
        return draw
    write("LanternEmpty", (112, 144), paper_lantern((40, 62, 60, 215), (64, 90, 84, 255), (150, 118, 48, 255)))
    write("LanternFull", (112, 144), paper_lantern((255, 158, 36, 255), (255, 214, 110, 255), (255, 214, 84, 255)))
    write("Bar", (512, 64), lambda d, w, h: d.rounded_rectangle((0, 0, w, h), 128, fill=(255, 255, 255, 255)))


def font(out, font_file, name, size, stroke, fill, outline, characters):
    """An AngelCode font of outlined letters."""
    face = ImageFont.truetype(font_file, size)
    ascent, descent = face.getmetrics()
    line = ascent + descent + 2 * stroke
    sheet = Image.new("RGBA", (1024, 1024))
    draw = ImageDraw.Draw(sheet)
    x = y = 2
    rows = []
    for c in characters:
        advance = face.getlength(c)
        w = int(math.ceil(advance)) + 2 * stroke + 2
        if x + w > 1022:
            x, y = 2, y + line + 3
        if c != " ":
            draw.text((x + stroke, y + stroke), c, font=face, fill=fill, stroke_width=stroke,
                      stroke_fill=outline)
        rows.append(f"char id={ord(c)} x={x} y={y} width={w} height={line} xoffset={-stroke} yoffset=0 "
                    f"xadvance={round(advance)} page=0 chnl=0")
        x += w + 3
    bottom = y + line + 2
    height = 2 ** math.ceil(math.log2(bottom))
    # Clear pixels take the colour of the outline, so that filtering leaves no fringe.
    pixels = np.asarray(sheet)[:height].copy()
    pixels[pixels[..., 3] == 0, :3] = outline[:3]
    os.makedirs(f"{out}/Interface/Fonts", exist_ok=True)
    Image.fromarray(pixels).save(f"{out}/Interface/Fonts/{name}.png")
    with open(f"{out}/Interface/Fonts/{name}.fnt", "w") as f:
        f.write(f'info face="{name}" size={size} bold=0 italic=0 charset="" unicode=1 stretchH=100 '
                f'smooth=1 aa=1 padding=0,0,0,0 spacing=1,1\n'
                f"common lineHeight={line} base={ascent + stroke} scaleW=1024 scaleH={height} pages=1 "
                f"packed=0\npage id=0 file=\"{name}.png\"\nchars count={len(rows)}\n")
        f.write("\n".join(rows) + "\n")


if __name__ == "__main__":
    out, font_file = sys.argv[1:3]
    only = sys.argv[3:]
    if not only or "ground" in only:
        grounds(out)
    if not only or "temple" in only:
        temple(out)
    if not only or "frost" in only:
        frost(out)
    if not only or "caldera" in only:
        caldera(out)
    if not only or "monastery" in only:
        monastery(out)
    if not only or "treetops" in only:
        treetops(out)
    if not only or "carnival" in only:
        carnival(out)
    if not only or "bigtop" in only:
        bigtop(out)
    if not only or "props" in only:
        props(out)
    if not only or "particles" in only:
        particles(out)
    if not only or "interface" in only:
        interface(out)
    if not only or "font" in only:
        banner(out, font_file)
        text = "".join(chr(c) for c in range(32, 127)) + "×°–’“”•ÄÖÜäöüßéèàçñ"
        font(out, font_file, "Lilita48", 48, 4, (255, 255, 255, 255), (38, 20, 10, 255), text)
        font(out, font_file, "Lilita120", 120, 8, (255, 255, 255, 255), (38, 20, 10, 255),
             "0123456789stndrhGO!: ")
    if not only or "sky" in only:
        sky(out, "Lagoon", (-.5, -.75, -.4))
    if not only or "sky" in only or "dusk" in only:
        sky(out, "Dusk", (.75, -.15, .45), haze=2.5, tint=(1.25, .70, .62))
    if not only or "sky" in only or "mist" in only:
        sky(out, "Mist", (-.42, -.40, .55), haze=3.5, tint=(.80, 1.02, .86))
    if not only or "sky" in only or "frostsky" in only:
        sky(out, "Frost", (.62, -.36, .55), air=1.3, haze=1.6, tint=(1.16, .94, .98))
    if not only or "sky" in only or "embersky" in only:
        sky(out, "Ember", (-.62, -.42, .45), haze=4.0, tint=(1.34, .47, .25))
    if not only or "sky" in only or "monasterysky" in only:
        sky(out, "Monastery", (.55, -.46, .60), air=1.2, haze=2.6, tint=(1.12, .92, .98))
