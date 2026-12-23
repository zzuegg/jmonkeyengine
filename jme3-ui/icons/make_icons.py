#!/usr/bin/env python3
"""Draws the icon font and its class of constants.

Run this from any folder after changing an icon, and commit the results:

    pip install fonttools skia-pathops
    python3 jme3-ui/icons/make_icons.py

Icons are drawn on a grid of 24 by 24 units with y pointing down, as in SVG.
"""
import math
from pathlib import Path

import pathops
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.svgLib.path import parse_path

MODULE = Path(__file__).resolve().parent.parent
FONT = MODULE / "src/main/resources/Interface/Fonts/Icons/Icons.ttf"
JAVA = MODULE / "src/main/java/com/jme3/ui/font/Icons.java"
LICENSE = MODULE / "src/main/java/com/jme3/ui/font/Glyph.java"

GRID = 24
SCALE = 100
EM = GRID * SCALE
# Centers the icons on the capital letters of Inter.
BELOW_BASELINE = round(EM * 0.136)
FIRST_CHARACTER = 0xE000
LINE = 2


def circle(x, y, r):
    return f"M{x - r} {y} A{r} {r} 0 1 1 {x + r} {y} A{r} {r} 0 1 1 {x - r} {y} Z"


def gear(teeth, outer, inner):
    points = []
    for tooth in range(teeth):
        middle = 2 * math.pi * tooth / teeth
        for radius, turn in ((inner, -0.30), (outer, -0.17), (outer, 0.17), (inner, 0.30)):
            angle = middle + turn * 2 * math.pi / teeth
            points.append(f"{12 + radius * math.sin(angle):.3f} {12 - radius * math.cos(angle):.3f}")
    return "M" + " L".join(points) + " Z"


EYE = "M2 12 C4.5 7.6 8 5.5 12 5.5 C16 5.5 19.5 7.6 22 12 C19.5 16.4 16 18.5 12 18.5 C8 18.5 4.5 16.4 2 12 Z"

# Name, what to say about it, lines, filled areas, and lines to cut free from the rest.
# Never change the order: the position gives the character.
ICONS = [
    ("CHEVRON_UP", "An arrowhead that points up", "M6 15 L12 9 L18 15", "", ""),
    ("CHEVRON_DOWN", "An arrowhead that points down", "M6 9 L12 15 L18 9", "", ""),
    ("CHEVRON_LEFT", "An arrowhead that points left", "M15 6 L9 12 L15 18", "", ""),
    ("CHEVRON_RIGHT", "An arrowhead that points right", "M9 6 L15 12 L9 18", "", ""),
    ("CHECK", "A check mark", "M5 12.5 L10 17.5 L19 7", "", ""),
    ("MINUS", "A horizontal line", "M5 12 H19", "", ""),
    ("CLOSE", "A diagonal cross", "M6 6 L18 18 M18 6 L6 18", "", ""),
    ("PLUS", "A plus sign", "M5 12 H19 M12 5 V19", "", ""),
    ("SEARCH", "A magnifying glass", circle(10.5, 10.5, 6.5) + "M15.3 15.3 L20.5 20.5", "", ""),
    ("FOLDER", "A folder", "M4 5 H9 L11.5 8 H20 A1 1 0 0 1 21 9 V18 A1 1 0 0 1 20 19 H4"
        " A1 1 0 0 1 3 18 V6 A1 1 0 0 1 4 5 Z", "", ""),
    ("FILE", "A sheet of paper", "M6 3 H14 L19 8 V20 A1 1 0 0 1 18 21 H6 A1 1 0 0 1 5 20 V4"
        " A1 1 0 0 1 6 3 Z M14 3 V8 H19", "", ""),
    ("EYE", "An open eye, for visible things", EYE + circle(12, 12, 3), "", ""),
    ("EYE_OFF", "A struck-out eye, for hidden things", EYE + circle(12, 12, 3), "", "M4 4 L20 20"),
    ("LOCK", "A closed padlock", "M6 11 H18 A1 1 0 0 1 19 12 V20 A1 1 0 0 1 18 21 H6 A1 1 0 0 1 5 20 V12"
        " A1 1 0 0 1 6 11 Z M8 11 V7.5 A4 4 0 0 1 16 7.5 V11", "", ""),
    ("PLAY", "A triangle that points right", "M7.5 5 L18.5 12 L7.5 19 Z", "M7.5 5 L18.5 12 L7.5 19 Z", ""),
    ("PAUSE", "Two vertical bars", "M7 6 H9 V18 H7 Z M15 6 H17 V18 H15 Z", "M7 6 H9 V18 H7 Z M15 6 H17 V18 H15 Z", ""),
    ("STOP", "A square", "M7 7 H17 V17 H7 Z", "M7 7 H17 V17 H7 Z", ""),
    ("GEAR", "A cogwheel, for settings", gear(8, 9.6, 7.1) + circle(12, 12, 3), "", ""),
    ("MENU", "Three horizontal lines", "M4 6 H20 M4 12 H20 M4 18 H20", "", ""),
    ("MORE", "Three dots", "", circle(5, 12, 1.6) + circle(12, 12, 1.6) + circle(19, 12, 1.6), ""),
    ("MOVE", "Four arrows from the center", "M12 3 V21 M3 12 H21 M9 6 L12 3 L15 6 M9 18 L12 21 L15 18"
        " M6 9 L3 12 L6 15 M18 9 L21 12 L18 15", "", ""),
    ("ROTATE", "A circular arrow", "M19.5 13 A7.7 7.7 0 1 1 17 6.6 L20 9.3 M20 4 V9.3 H14.7", "", ""),
    ("SCALE", "A diagonal double arrow", "M5 19 L19 5 M12.5 5 H19 V11.5 M5 12.5 V19 H11.5", "", ""),
    ("UNDO", "An arrow that bends back to the left", "M9 5 L4 10 L9 15 M4 10 H14.5 A5 5 0 0 1 14.5 20 H11", "", ""),
    ("REDO", "An arrow that bends back to the right", "M15 5 L20 10 L15 15 M20 10 H9.5 A5 5 0 0 0 9.5 20 H13", "", ""),
    ("TRASH", "A waste bin", "M4 6.5 H20 M9 6.5 V4 A1 1 0 0 1 10 3 H14 A1 1 0 0 1 15 4 V6.5"
        " M6 6.5 L6.8 20 A1 1 0 0 0 7.8 21 H16.2 A1 1 0 0 0 17.2 20 L18 6.5 M10 11 V16.5 M14 11 V16.5", "", ""),
    ("WARNING", "An exclamation mark in a triangle", "M12 4 L21.5 20 H2.5 Z M12 10 V14", circle(12, 17.1, 1.15), ""),
    ("INFO", "The letter i in a circle", circle(12, 12, 9) + "M12 11.5 V16.5", circle(12, 7.9, 1.25), ""),
    ("PIN", "A drawing pin", "M8.5 3.5 H15.5 M9.5 3.5 V10 L6.5 14.5 H17.5 L14.5 10 V3.5 M12 14.5 V21", "", ""),
    ("CUBE", "A box seen from a corner", "M12 3 L20 7.5 V16.5 L12 21 L4 16.5 V7.5 Z M4 7.5 L12 12 L20 7.5 M12 12 V21",
        "", ""),
    ("LIGHT", "A light bulb", "M9.5 17.5 C9.5 14.5 6 13.5 6 9 A6 6 0 0 1 18 9 C18 13.5 14.5 14.5 14.5 17.5 Z"
        " M10.5 21 H13.5", "", ""),
    ("CAMERA", "A film camera", "M4 7 H14 A1 1 0 0 1 15 8 V16 A1 1 0 0 1 14 17 H4 A1 1 0 0 1 3 16 V8"
        " A1 1 0 0 1 4 7 Z M15 11 L21 8 V16 L15 13", "", ""),
    ("SAVE", "A floppy disk", "M5 4 H16 L20 8 V19 A1 1 0 0 1 19 20 H5 A1 1 0 0 1 4 19 V5 A1 1 0 0 1 5 4 Z"
        " M8 4 V8.5 H14.5 V4 M7.5 20 V13.5 H16.5 V20", "", ""),
]


def to_path(svg):
    path = pathops.Path()
    # At the size of the font, so that the tolerances of pathops are small enough.
    parse_path(svg, TransformPen(path.getPen(glyphSet=None), (SCALE, 0, 0, -SCALE, 0, EM - BELOW_BASELINE)))
    return path


def stroke(svg, width):
    path = to_path(svg)
    path.stroke(width * SCALE, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
    path.convertConicsToQuads(0.1)
    return path


def draw(lines, areas, free):
    parts = [stroke(lines, LINE)] if lines else []
    if areas:
        parts.append(to_path(areas))
    icon = pathops.Path()
    for part in parts:
        icon = pathops.op(icon, part, pathops.PathOp.UNION)
    if free:
        cut = pathops.op(icon, stroke(free, 3 * LINE), pathops.PathOp.DIFFERENCE)
        icon = pathops.op(cut, stroke(free, LINE), pathops.PathOp.UNION)
    return icon


def make_font():
    names = [".notdef", "space"] + [name.lower() for name, *_ in ICONS]
    glyphs = {}
    for name in names[:2]:
        glyphs[name] = TTGlyphPen(None).glyph()
    for name, _, lines, areas, free in ICONS:
        pen = TTGlyphPen(None)
        draw(lines, areas, free).draw(Cu2QuPen(pen, 0.5))
        glyphs[name.lower()] = pen.glyph()

    builder = FontBuilder(EM, isTTF=True)
    builder.setupGlyphOrder(names)
    characters = {FIRST_CHARACTER + i: names[i + 2] for i in range(len(ICONS))}
    characters[0x20] = "space"
    builder.setupCharacterMap(characters)
    builder.setupGlyf(glyphs)
    builder.setupHorizontalMetrics({name: (EM, glyphs[name].xMin if glyphs[name].numberOfContours else 0)
                                    for name in names})
    ascent = EM - BELOW_BASELINE
    builder.setupHorizontalHeader(ascent=ascent, descent=-BELOW_BASELINE)
    builder.setupNameTable({"familyName": "jMonkeyEngine Icons", "styleName": "Regular"})
    builder.setupOS2(sTypoAscender=ascent, sTypoDescender=-BELOW_BASELINE, sTypoLineGap=0,
                     usWinAscent=ascent, usWinDescent=BELOW_BASELINE, fsSelection=1 << 7 | 1 << 6, version=4)
    builder.setupPost()
    builder.setupHead(unitsPerEm=EM, created=0, modified=0)
    builder.font.recalcTimestamp = False
    FONT.parent.mkdir(parents=True, exist_ok=True)
    builder.save(FONT)


def make_java():
    source = LICENSE.read_text().split("package ")[0]
    source += """package com.jme3.ui.font;

import java.util.HashMap;
import java.util.Map;

/**
 * The characters of the icon font. Its icons are as large as the font size, and
 * are centered on capital letters when they stand in a line of text.
 *
 * <p>This file is written by jme3-ui/icons/make_icons.py.
 */
public final class Icons {

    /** The asset path of the icon font. */
    public static final String FONT = "Interface/Fonts/Icons/Icons.ttf";

"""
    for i, (name, about, *_) in enumerate(ICONS):
        source += f"    /** {about}. */\n    public static final char {name} = 0x{FIRST_CHARACTER + i:x};\n"
    source += """
    private static final Map<String, Character> BY_NAME = new HashMap<>();

    static {
"""
    for name, *_ in ICONS:
        source += f"        BY_NAME.put(\"{name.lower().replace('_', '-')}\", {name});\n"
    source += """    }

    private Icons() {
    }

    /**
     * Finds an icon by its name, which is that of its constant in the way style
     * sheets write it: "chevron-down" for {@link #CHEVRON_DOWN}.
     *
     * @param name the name
     * @return the character, or null if there is no such icon
     */
    public static Character find(String name) {
        return BY_NAME.get(name);
    }
}
"""
    JAVA.write_text(source)


make_font()
make_java()
