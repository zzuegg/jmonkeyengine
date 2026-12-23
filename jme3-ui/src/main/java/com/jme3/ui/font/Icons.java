/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.ui.font;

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

    /** An arrowhead that points up. */
    public static final char CHEVRON_UP = 0xe000;
    /** An arrowhead that points down. */
    public static final char CHEVRON_DOWN = 0xe001;
    /** An arrowhead that points left. */
    public static final char CHEVRON_LEFT = 0xe002;
    /** An arrowhead that points right. */
    public static final char CHEVRON_RIGHT = 0xe003;
    /** A check mark. */
    public static final char CHECK = 0xe004;
    /** A horizontal line. */
    public static final char MINUS = 0xe005;
    /** A diagonal cross. */
    public static final char CLOSE = 0xe006;
    /** A plus sign. */
    public static final char PLUS = 0xe007;
    /** A magnifying glass. */
    public static final char SEARCH = 0xe008;
    /** A folder. */
    public static final char FOLDER = 0xe009;
    /** A sheet of paper. */
    public static final char FILE = 0xe00a;
    /** An open eye, for visible things. */
    public static final char EYE = 0xe00b;
    /** A struck-out eye, for hidden things. */
    public static final char EYE_OFF = 0xe00c;
    /** A closed padlock. */
    public static final char LOCK = 0xe00d;
    /** A triangle that points right. */
    public static final char PLAY = 0xe00e;
    /** Two vertical bars. */
    public static final char PAUSE = 0xe00f;
    /** A square. */
    public static final char STOP = 0xe010;
    /** A cogwheel, for settings. */
    public static final char GEAR = 0xe011;
    /** Three horizontal lines. */
    public static final char MENU = 0xe012;
    /** Three dots. */
    public static final char MORE = 0xe013;
    /** Four arrows from the center. */
    public static final char MOVE = 0xe014;
    /** A circular arrow. */
    public static final char ROTATE = 0xe015;
    /** A diagonal double arrow. */
    public static final char SCALE = 0xe016;
    /** An arrow that bends back to the left. */
    public static final char UNDO = 0xe017;
    /** An arrow that bends back to the right. */
    public static final char REDO = 0xe018;
    /** A waste bin. */
    public static final char TRASH = 0xe019;
    /** An exclamation mark in a triangle. */
    public static final char WARNING = 0xe01a;
    /** The letter i in a circle. */
    public static final char INFO = 0xe01b;
    /** A drawing pin. */
    public static final char PIN = 0xe01c;
    /** A box seen from a corner. */
    public static final char CUBE = 0xe01d;
    /** A light bulb. */
    public static final char LIGHT = 0xe01e;
    /** A film camera. */
    public static final char CAMERA = 0xe01f;
    /** A floppy disk. */
    public static final char SAVE = 0xe020;
    /** A picture of mountains. */
    public static final char IMAGE = 0xe021;
    /** A ball with a highlight. */
    public static final char MATERIAL = 0xe022;
    /** A loudspeaker. */
    public static final char SOUND = 0xe023;
    /** The letter A. */
    public static final char LETTER = 0xe024;
    /** Two arrows in a circle. */
    public static final char REFRESH = 0xe025;
    /** A triangle that points left at a bar. */
    public static final char SKIP_START = 0xe026;
    /** A triangle that points right at a bar. */
    public static final char SKIP_END = 0xe027;
    /** Two arrows around a box, for loops. */
    public static final char REPEAT = 0xe028;
    /** A diamond. */
    public static final char KEYFRAME = 0xe029;
    /** A curve between two points. */
    public static final char CURVE = 0xe02a;
    /** A cross in a circle. */
    public static final char ERROR = 0xe02b;
    /** A check mark in a circle. */
    public static final char SUCCESS = 0xe02c;
    /** A question mark in a circle. */
    public static final char HELP = 0xe02d;
    /** Two sheets of paper. */
    public static final char COPY = 0xe02e;
    /** A clipboard. */
    public static final char PASTE = 0xe02f;
    /** Two links of a chain. */
    public static final char LINK = 0xe030;
    /** A horseshoe magnet, for snapping. */
    public static final char MAGNET = 0xe031;
    /** A globe. */
    public static final char GLOBE = 0xe032;
    /** Four squares. */
    public static final char GRID = 0xe033;
    /** Lines with dots in front. */
    public static final char LIST = 0xe034;
    /** The corners of a frame. */
    public static final char MAXIMIZE = 0xe035;
    /** An arrow that points up. */
    public static final char ARROW_UP = 0xe036;
    /** An arrow that points down. */
    public static final char ARROW_DOWN = 0xe037;
    /** An arrow that points left. */
    public static final char ARROW_LEFT = 0xe038;
    /** An arrow that points right. */
    public static final char ARROW_RIGHT = 0xe039;
    /** A star. */
    public static final char STAR = 0xe03a;
    /** A keyboard. */
    public static final char KEYBOARD = 0xe03b;
    /** A gamepad. */
    public static final char GAMEPAD = 0xe03c;
    /** A sheet of a calendar. */
    public static final char CALENDAR = 0xe03d;
    /** The face of a clock. */
    public static final char CLOCK = 0xe03e;

    private static final Map<String, Character> BY_NAME = new HashMap<>();

    static {
        BY_NAME.put("chevron-up", CHEVRON_UP);
        BY_NAME.put("chevron-down", CHEVRON_DOWN);
        BY_NAME.put("chevron-left", CHEVRON_LEFT);
        BY_NAME.put("chevron-right", CHEVRON_RIGHT);
        BY_NAME.put("check", CHECK);
        BY_NAME.put("minus", MINUS);
        BY_NAME.put("close", CLOSE);
        BY_NAME.put("plus", PLUS);
        BY_NAME.put("search", SEARCH);
        BY_NAME.put("folder", FOLDER);
        BY_NAME.put("file", FILE);
        BY_NAME.put("eye", EYE);
        BY_NAME.put("eye-off", EYE_OFF);
        BY_NAME.put("lock", LOCK);
        BY_NAME.put("play", PLAY);
        BY_NAME.put("pause", PAUSE);
        BY_NAME.put("stop", STOP);
        BY_NAME.put("gear", GEAR);
        BY_NAME.put("menu", MENU);
        BY_NAME.put("more", MORE);
        BY_NAME.put("move", MOVE);
        BY_NAME.put("rotate", ROTATE);
        BY_NAME.put("scale", SCALE);
        BY_NAME.put("undo", UNDO);
        BY_NAME.put("redo", REDO);
        BY_NAME.put("trash", TRASH);
        BY_NAME.put("warning", WARNING);
        BY_NAME.put("info", INFO);
        BY_NAME.put("pin", PIN);
        BY_NAME.put("cube", CUBE);
        BY_NAME.put("light", LIGHT);
        BY_NAME.put("camera", CAMERA);
        BY_NAME.put("save", SAVE);
        BY_NAME.put("image", IMAGE);
        BY_NAME.put("material", MATERIAL);
        BY_NAME.put("sound", SOUND);
        BY_NAME.put("letter", LETTER);
        BY_NAME.put("refresh", REFRESH);
        BY_NAME.put("skip-start", SKIP_START);
        BY_NAME.put("skip-end", SKIP_END);
        BY_NAME.put("repeat", REPEAT);
        BY_NAME.put("keyframe", KEYFRAME);
        BY_NAME.put("curve", CURVE);
        BY_NAME.put("error", ERROR);
        BY_NAME.put("success", SUCCESS);
        BY_NAME.put("help", HELP);
        BY_NAME.put("copy", COPY);
        BY_NAME.put("paste", PASTE);
        BY_NAME.put("link", LINK);
        BY_NAME.put("magnet", MAGNET);
        BY_NAME.put("globe", GLOBE);
        BY_NAME.put("grid", GRID);
        BY_NAME.put("list", LIST);
        BY_NAME.put("maximize", MAXIMIZE);
        BY_NAME.put("arrow-up", ARROW_UP);
        BY_NAME.put("arrow-down", ARROW_DOWN);
        BY_NAME.put("arrow-left", ARROW_LEFT);
        BY_NAME.put("arrow-right", ARROW_RIGHT);
        BY_NAME.put("star", STAR);
        BY_NAME.put("keyboard", KEYBOARD);
        BY_NAME.put("gamepad", GAMEPAD);
        BY_NAME.put("calendar", CALENDAR);
        BY_NAME.put("clock", CLOCK);
    }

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
