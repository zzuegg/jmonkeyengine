"""Draws the cards of Meddler and of the Big Top, without their names, which the game writes itself.

Usage: python cards.py <resources directory> [card name ...]
Needs: pip install pillow
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

W, H, S = 264, 352, 3
DARK = (43, 22, 8, 255)
CREAM = (255, 244, 214, 255)


def card(top, bottom):
    """An empty card with a dark edge, and a light strip for the name."""
    size = (W * S, H * S)
    fill = Image.new("RGBA", size)
    draw = ImageDraw.Draw(fill)
    for y in range(size[1]):
        t = y / size[1]
        draw.line([(0, y), (size[0], y)], fill=tuple(int(a + (b - a) * t) for a, b in zip(top, bottom)) + (255,))
    # Rays from the middle.
    rays = Image.new("RGBA", size)
    pen = ImageDraw.Draw(rays)
    middle = (size[0] / 2, size[1] * .42)
    for i in range(12):
        a = i * math.tau / 12
        pen.polygon([middle] + [(middle[0] + 2000 * math.cos(a + d), middle[1] + 2000 * math.sin(a + d))
                                for d in (-.13, .13)], fill=(255, 255, 255, 26))
    fill.alpha_composite(rays)
    draw = ImageDraw.Draw(fill)
    draw.rectangle([0, 268 * S, W * S, H * S], fill=(92, 48, 18, 255))
    draw.line([(0, 268 * S), (W * S, 268 * S)], fill=DARK, width=6 * S)
    mask = Image.new("L", size)
    ImageDraw.Draw(mask).rounded_rectangle([5 * S, 5 * S, (W - 5) * S, (H - 5) * S], 30 * S, fill=255)
    out = Image.new("RGBA", size)
    ImageDraw.Draw(out).rounded_rectangle([0, 0, W * S - 1, H * S - 1], 34 * S, fill=DARK)
    inner = Image.new("L", size)
    ImageDraw.Draw(inner).rounded_rectangle([9 * S, 9 * S, (W - 9) * S, (H - 9) * S], 26 * S, fill=255)
    out.paste(fill, (0, 0), inner)
    return out


def outlined(art, width=5):
    """Gives a drawing a dark edge."""
    alpha = art.getchannel("A").filter(ImageFilter.MaxFilter(width * S * 2 + 1))
    edge = Image.new("RGBA", art.size, DARK)
    edge.putalpha(alpha.filter(ImageFilter.GaussianBlur(S / 2)))
    edge.alpha_composite(art)
    return edge


def layer():
    art = Image.new("RGBA", (W * S, H * S))
    return art, ImageDraw.Draw(art)


def at(*points):
    return [(x * S, y * S) for x, y in points]


def ball(draw, x, y, r, color):
    draw.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=color)


def drop(draw, x, y, r, color):
    draw.polygon(at((x, y - 2.3 * r), (x - r * .92, y - r * .3), (x + r * .92, y - r * .3)), fill=color)
    ball(draw, x, y, r, color)


def picture(resources, name, size, turn=0):
    image = Image.open(f"{resources}/Interface/Items/{name}.png").convert("RGBA")
    image = image.crop(image.getbbox())
    share = size * S / max(image.size)
    image = image.resize((int(image.width * share), int(image.height * share)), Image.LANCZOS)
    return image.rotate(turn, expand=True, resample=Image.BICUBIC)


def put(art, image, x, y):
    art.alpha_composite(image, (int(x * S - image.width / 2), int(y * S - image.height / 2)))


def rain(resources):
    art, draw = layer()
    for x, y, r in ((82, 110, 34), (128, 88, 46), (180, 108, 38), (130, 118, 34)):
        ball(draw, x, y, r, (240, 246, 255, 255))
    draw.rounded_rectangle([50 * S, 106 * S, 216 * S, 146 * S], 20 * S, fill=(240, 246, 255, 255))
    for x, y in ((78, 196), (132, 212), (186, 196), (104, 244), (160, 246)):
        drop(draw, x, y, 12, (90, 200, 255, 255))
    return card((70, 120, 190), (35, 60, 120)), art


def moon(resources):
    art, draw = layer()
    ball(draw, 132, 122, 74, (255, 236, 170, 255))
    for x, y, r in ((106, 98, 14), (156, 86, 9), (160, 140, 17), (112, 156, 10)):
        ball(draw, x, y, r, (226, 196, 120, 255))
    # An arc of a jump, with a kart's wheel at its end.
    draw.arc([40 * S, 170 * S, 224 * S, 330 * S], 195, 330, fill=(120, 240, 220, 255), width=12 * S)
    draw.polygon(at((226, 226), (198, 206), (232, 190)), fill=(120, 240, 220, 255))
    return card((60, 50, 130), (20, 20, 60)), art


def peels(resources):
    art, draw = layer()
    for x, y, size, turn in ((86, 80, 96, 25), (182, 124, 100, -30), (92, 198, 104, 160)):
        put(art, picture(resources, "BANANA_PEEL", size, turn), x, y)
    return card((60, 170, 110), (20, 90, 70)), art


def bumpers(resources):
    art, draw = layer()
    for x, color, light in ((78, (240, 80, 70, 255), (255, 170, 150, 255)), (186, (60, 190, 230, 255), (180, 240, 255, 255))):
        ball(draw, x, 146, 52, color)
        ball(draw, x, 146, 30, light)
        ball(draw, x, 146, 17, color)
    points = []
    for i in range(16):
        r = 46 if i % 2 == 0 else 20
        points.append((132 + r * math.cos(i * math.tau / 16), 146 + r * math.sin(i * math.tau / 16)))
    draw.polygon(at(*points), fill=(255, 220, 70, 255))
    return card((250, 160, 60), (190, 80, 30)), art


def hot_road(resources):
    art, draw = layer()
    draw.polygon(at((104, 60), (160, 60), (222, 250), (42, 250)), fill=(74, 74, 86, 255))
    for y, w, h in ((82, 5, 22), (128, 7, 30), (190, 10, 42)):
        draw.rectangle([(132 - w) * S, y * S, (132 + w) * S, (y + h) * S], fill=CREAM)
    put(art, picture(resources, "CHILI", 150, 12), 132, 146)
    return card((255, 120, 50), (150, 30, 20)), art


def lanterns(resources):
    art, draw = layer()
    glow = Image.new("RGBA", art.size)
    ball(ImageDraw.Draw(glow), 132, 140, 96, (255, 220, 120, 150))
    art.alpha_composite(glow.filter(ImageFilter.GaussianBlur(22 * S)))
    lamp = Image.open(f"{resources}/Interface/Race/LanternFull.png").convert("RGBA")
    lamp = lamp.crop(lamp.getbbox())
    height = 190 * S
    lamp = lamp.resize((int(lamp.width * height / lamp.height), height), Image.LANCZOS)
    put(art, lamp, 132, 140)
    return card((150, 70, 150), (70, 25, 80)), art


def topsy(resources):
    art, draw = layer()
    gold = (255, 205, 60, 255)
    # A crown on its head.
    draw.polygon(at((60, 90), (204, 90), (222, 200), (174, 150), (132, 214), (90, 150), (42, 200)), fill=gold)
    draw.rectangle([60 * S, 74 * S, 204 * S, 104 * S], fill=(230, 160, 40, 255))
    for x, y in ((42, 204), (132, 218), (222, 204)):
        ball(draw, x, y, 13, (240, 80, 70, 255))
    return card((40, 170, 170), (15, 80, 100)), art


def no_brakes(resources):
    art, draw = layer()
    # A pedal on its arm.
    draw.line(at((196, 60), (170, 118), (146, 132)), fill=(200, 202, 212, 255), width=16 * S, joint="curve")
    draw.polygon(at((92, 88), (166, 116), (138, 206), (64, 178)), fill=(120, 122, 132, 255))
    for i in range(4):
        x, y = 94 - 6.6 * i, 106 + 21 * i
        draw.line(at((x + 6, y), (x + 58, y + 20)), fill=(66, 68, 78, 255), width=9 * S)
    draw.ellipse([28 * S, 38 * S, 236 * S, 246 * S], outline=(236, 60, 40, 255), width=22 * S)
    draw.line(at((66, 72), (198, 212)), fill=(236, 60, 40, 255), width=22 * S)
    return card((250, 180, 60), (200, 70, 30)), art


def mirror(resources):
    art, draw = layer()
    for side, colour in ((-1, (255, 205, 60, 255)), (1, (120, 215, 255, 255))):
        def x(v):
            return 132 + side * v
        draw.polygon(at((x(16), 118), (x(62), 118), (x(62), 82), (x(116), 142), (x(62), 202), (x(62), 166), (x(16), 166)), fill=colour)
    for y in range(44, 250, 26):
        draw.rounded_rectangle([127 * S, y * S, 137 * S, (y + 15) * S], 5 * S, fill=CREAM)
    return card((150, 80, 190), (60, 30, 110)), art


def feather(resources):
    art, draw = layer()
    def spine(t):
        return 74 + 118 * t + 16 * math.sin(math.pi * t), 236 - 186 * t
    edges = {}
    for side in (-1, 1):
        points = []
        for i in range(41):
            t = .16 + .84 * i / 40
            x, y = spine(t)
            wide = 42 * math.sin(math.pi * min(1, (t - .16) / .84) ** .8) ** .7
            if i % 9 == 8:
                wide *= .62
            points.append((x + side * wide * .86, y + side * wide * .5 + .25 * wide))
        edges[side] = points
    draw.polygon(at(*(edges[-1] + edges[1][::-1])), fill=(250, 246, 236, 255))
    draw.polygon(at(*([spine(.16 + .84 * i / 40) for i in range(41)] + edges[1][::-1])), fill=(190, 214, 240, 255))
    draw.line(at(*[spine(i / 40) for i in range(39)]), fill=(214, 160, 60, 255), width=5 * S)
    for x, y in ((52, 92), (212, 190), (196, 232), (44, 140)):
        draw.ellipse([(x - 6) * S, (y - 6) * S, (x + 6) * S, (y + 6) * S], fill=(255, 225, 120, 255))
    return card((70, 170, 230), (30, 80, 170)), art


CARDS = {"RAIN": rain, "MOON": moon, "PEELS": peels, "BUMPERS": bumpers, "HOT_ROAD": hot_road, "LANTERNS": lanterns,
         "TOPSY": topsy, "NO_BRAKES": no_brakes, "MIRROR": mirror, "FEATHER": feather}

if __name__ == "__main__":
    folder = f"{sys.argv[1]}/Interface/Cards"
    os.makedirs(folder, exist_ok=True)
    for name, make in CARDS.items():
        if sys.argv[2:] and name not in sys.argv[2:]:
            continue
        base, art = make(sys.argv[1])
        base.alpha_composite(art if name == "LANTERNS" else outlined(art))
        base.resize((W, H), Image.LANCZOS).save(f"{folder}/{name}.png", optimize=True)
