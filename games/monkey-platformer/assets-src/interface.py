"""Draws the pictures of the user interface: python interface.py"""
import os
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/Interface")
os.makedirs(OUT, exist_ok=True)
S, N = 1024, 256                                   # drawn large and reduced, for smooth edges
INK = (54, 28, 14, 255)


def canvas():
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)


def save(im, name):
    im.resize((N, N), Image.LANCZOS).save(os.path.join(OUT, name + ".png"))


def oval(d, x, y, rx, ry, fill, edge=0):
    if edge:
        d.ellipse((x - rx - edge, y - ry - edge, x + rx + edge, y + ry + edge), INK)
    d.ellipse((x - rx, y - ry, x + rx, y + ry), fill)


def mango():
    im, d = canvas()
    for grow, fill in ((26, INK), (0, (255, 176, 36, 255))):
        d.ellipse((210 - grow, 250 - grow, 790 + grow, 900 + grow), fill)
        d.ellipse((360 - grow, 420 - grow, 880 + grow, 930 + grow), fill)
    blush = Image.new("RGBA", (S, S), (240, 72, 36, 0))
    m = Image.new("L", (S, S), 0)
    ImageDraw.Draw(m).ellipse((150, 170, 620, 640), 235)
    m = m.filter(ImageFilter.GaussianBlur(80))
    shape = Image.new("L", (S, S), 0)
    e = ImageDraw.Draw(shape)
    e.ellipse((210, 250, 790, 900), 255)
    e.ellipse((360, 420, 880, 930), 255)
    im.paste((240, 72, 36, 255), (0, 0), Image.composite(m, Image.new("L", (S, S), 0), shape))
    d.ellipse((310, 380, 420, 540), (255, 236, 200, 200))
    d.line((490, 270, 530, 130), INK, 44)
    d.polygon([(510, 190), (640, 70), (880, 90), (760, 220), (600, 240)], INK)
    d.polygon([(550, 185), (655, 98), (825, 112), (740, 192), (610, 212)], (104, 184, 62, 255))
    save(im, "mango")


def lantern():
    im, d = canvas()
    glow = Image.new("RGBA", (S, S), (255, 170, 60, 0))
    m = Image.new("L", (S, S), 0)
    ImageDraw.Draw(m).ellipse((130, 150, 894, 890), 150)
    glow.putalpha(m.filter(ImageFilter.GaussianBlur(50)))
    im.alpha_composite(glow)
    oval(d, 512, 510, 290, 270, (255, 122, 46, 255), 26)
    oval(d, 512, 510, 190, 262, (255, 168, 66, 255))
    oval(d, 512, 510, 92, 256, (255, 220, 130, 255))
    for y in (232, 788):
        d.rounded_rectangle((330, y - 48, 694, y + 48), 40, INK)
        d.rounded_rectangle((354, y - 26, 670, y + 26), 26, (152, 60, 36, 255))
    d.arc((446, 60, 578, 206), 150, 390, INK, 34)
    d.polygon([(470, 836), (554, 836), (590, 985), (434, 985)], INK)
    d.polygon([(486, 846), (538, 846), (562, 962), (462, 962)], (206, 52, 34, 255))
    save(im, "lantern")


def health():
    """Jaime's face inside a festival mask frame of four petals; a petal is lost with every hit."""
    fur, skin = (122, 74, 44, 255), (222, 166, 114, 255)
    for parts in range(1, 5):
        im, d = canvas()
        colors = {4: (92, 190, 80, 255), 3: (240, 190, 50, 255), 2: (240, 132, 40, 255), 1: (222, 60, 44, 255)}
        for i in range(4):
            a = -90 + i * 90
            on = i < parts
            for grow, fill in ((22, INK), (0, colors[parts] if on else (92, 78, 70, 255))):
                d.pieslice((40 - grow, 40 - grow, 984 + grow, 984 + grow), a + 5 - grow * .1, a + 85 + grow * .1, fill)
        oval(d, 512, 512, 330, 330, (246, 226, 180, 255), 22)
        for s in (-1, 1):
            oval(d, 512 + s * 252, 520, 88, 104, skin, 18)
            oval(d, 512 + s * 252, 526, 48, 62, (184, 120, 78, 255))
        oval(d, 512, 480, 230, 214, fur, 18)
        for i, x in enumerate((-90, -30, 34, 96)):
            d.polygon([(512 + x - 46, 310), (512 + x + 18, 170 + 24 * abs(i - 1.5)), (512 + x + 46, 310)], fur)
        for s in (-1, 1):
            oval(d, 512 + s * 84, 478, 104, 100, skin)
        oval(d, 512, 610, 158, 102, skin)
        for s in (-1, 1):
            if parts == 1:
                d.arc((512 + s * 84 - 52, 450, 512 + s * 84 + 52, 530), 10, 170, INK, 20)
            else:
                oval(d, 512 + s * 84, 480, 56, 62, (255, 252, 244, 255), 8)
                oval(d, 512 + s * 74, 486, 30, 36, (74, 32, 14, 255))
                oval(d, 512 + s * 74 - 10, 474, 10, 12, (255, 255, 255, 255))
        oval(d, 512, 566, 30, 18, (150, 92, 60, 255))
        if parts > 2:
            d.chord((430, 560, 594, 690), 14, 166, (110, 26, 26, 255), INK, 10)
        else:
            d.arc((446, 640, 578, 720), 200, 340, INK, 16)
        save(im, "health%d" % parts)


mango()
lantern()
health()
