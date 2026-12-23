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
package com.jme3.ui.style;

import com.jme3.math.ColorRGBA;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the kinds of values that style sheets contain. Custom properties can
 * use these methods as their parsers.
 */
public final class Values {

    private Values() {
    }

    /**
     * Splits a list at a separator, but not inside of parentheses or quotes.
     *
     * @param text the text to split
     * @param separator the separator, where a space stands for any white space
     * @return the trimmed parts that are not empty
     */
    public static List<String> split(String text, char separator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : separator;
            if (i < text.length()) {
                if (quote != 0) {
                    quote = c == quote ? 0 : quote;
                    continue;
                } else if (c == '"' || c == '\'') {
                    quote = c;
                    continue;
                } else if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                }
                boolean hit = separator == ' ' ? Character.isWhitespace(c) : c == separator;
                if (!hit || depth > 0) {
                    continue;
                }
            }
            String part = text.substring(start, i).trim();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            start = i + 1;
        }
        return parts;
    }

    /**
     * Reads a number.
     *
     * @param text the text
     * @return the number
     */
    public static Float number(String text) {
        try {
            String s = text.trim();
            return s.endsWith("%") ? Float.parseFloat(s.substring(0, s.length() - 1)) * 0.01f
                    : Float.parseFloat(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a number: \"" + text + "\"", e);
        }
    }

    /**
     * Reads a time, such as "0.2s" or "150ms".
     *
     * @param text the text
     * @return the time in seconds
     */
    public static float time(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("ms")) {
            return number(s.substring(0, s.length() - 2)) * 0.001f;
        }
        if (s.endsWith("s")) {
            return number(s.substring(0, s.length() - 1));
        }
        throw new IllegalArgumentException("Not a time: \"" + text + "\"");
    }

    /**
     * Reads an angle, such as "45deg" or "0.5turn".
     *
     * @param text the text
     * @return the angle in degrees
     */
    public static Float angle(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("deg")) {
            return number(s.substring(0, s.length() - 3));
        }
        if (s.endsWith("turn")) {
            return number(s.substring(0, s.length() - 4)) * 360;
        }
        if (s.endsWith("rad")) {
            return (float) Math.toDegrees(number(s.substring(0, s.length() - 3)));
        }
        return number(s);
    }

    /**
     * Reads a color: "#rgb", "#rgba", "#rrggbb", "#rrggbbaa", "rgb(...)",
     * "rgba(...)", "hsl(...)", "hsla(...)", "transparent", "white" or "black".
     *
     * @param text the text
     * @return a new color, in sRGB
     */
    public static ColorRGBA color(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("#")) {
            return hexColor(s.substring(1), text);
        }
        int open = s.indexOf('(');
        if (open > 0 && s.endsWith(")")) {
            List<String> args = split(s.substring(open + 1, s.length() - 1).replace('/', ' ').replace(',', ' '),
                    ' ');
            String function = s.substring(0, open);
            if (args.size() == 3 || args.size() == 4) {
                float a = args.size() == 4 ? number(args.get(3)) : 1;
                if (function.startsWith("rgb")) {
                    return new ColorRGBA(channel(args.get(0)), channel(args.get(1)), channel(args.get(2)), a);
                }
                if (function.startsWith("hsl")) {
                    return hsl(angle(args.get(0)), number(args.get(1)), number(args.get(2)), a);
                }
            }
        }
        switch (s) {
            case "transparent":
            case "none":
                return new ColorRGBA(0, 0, 0, 0);
            case "white":
                return new ColorRGBA(1, 1, 1, 1);
            case "black":
                return new ColorRGBA(0, 0, 0, 1);
            default:
                throw new IllegalArgumentException("Not a color: \"" + text + "\"");
        }
    }

    private static float channel(String text) {
        return text.endsWith("%") ? number(text) : number(text) / 255f;
    }

    private static ColorRGBA hexColor(String hex, String whole) {
        String s = hex;
        if (s.length() == 3 || s.length() == 4) {
            StringBuilder wide = new StringBuilder();
            for (char c : s.toCharArray()) {
                wide.append(c).append(c);
            }
            s = wide.toString();
        }
        if (s.length() == 6) {
            s += "ff";
        }
        try {
            if (s.length() == 8) {
                long v = Long.parseLong(s, 16);
                return new ColorRGBA((v >> 24 & 255) / 255f, (v >> 16 & 255) / 255f, (v >> 8 & 255) / 255f,
                        (v & 255) / 255f);
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a color: \"" + whole + "\"", e);
        }
        throw new IllegalArgumentException("Not a color: \"" + whole + "\"");
    }

    /**
     * Converts a hue, saturation and lightness to a color.
     *
     * @param hue the hue in degrees
     * @param saturation from 0 to 1
     * @param lightness from 0 to 1
     * @param alpha from 0 to 1
     * @return a new color, in sRGB
     */
    public static ColorRGBA hsl(float hue, float saturation, float lightness, float alpha) {
        float a = saturation * Math.min(lightness, 1 - lightness);
        float[] c = new float[3];
        int[] offsets = {0, 8, 4};
        for (int i = 0; i < 3; i++) {
            float k = (offsets[i] + hue / 30f) % 12;
            k = k < 0 ? k + 12 : k;
            c[i] = lightness - a * Math.max(-1, Math.min(Math.min(k - 3, 9 - k), 1));
        }
        return new ColorRGBA(c[0], c[1], c[2], alpha);
    }

    /**
     * Reads a paint: a color, "linear-gradient(angle, color, color)" or
     * "radial-gradient(color, color)".
     *
     * @param text the text
     * @return the paint
     */
    public static Paint paint(String text) {
        String s = text.trim();
        boolean linear = s.startsWith("linear-gradient(");
        if ((linear || s.startsWith("radial-gradient(")) && s.endsWith(")")) {
            List<String> args = split(s.substring(s.indexOf('(') + 1, s.length() - 1), ',');
            float direction = 180;
            if (linear && args.size() == 3) {
                direction = direction(args.remove(0));
            }
            if (args.size() != 2) {
                throw new IllegalArgumentException("A gradient needs two colors: \"" + text + "\"");
            }
            ColorRGBA start = color(args.get(0));
            ColorRGBA end = color(args.get(1));
            return linear ? Paint.linear(direction, start, end) : Paint.radial(start, end);
        }
        return Paint.color(color(s));
    }

    private static float direction(String text) {
        switch (text) {
            case "to top":
                return 0;
            case "to right":
                return 90;
            case "to bottom":
                return 180;
            case "to left":
                return 270;
            default:
                return angle(text);
        }
    }

    /**
     * Reads a list of shadows, such as "0 4px 12px 2px #0008, inset 0 1px 0 #fff3".
     *
     * @param text the text
     * @return the shadows, which are empty for "none"
     */
    public static List<Shadow> shadows(String text) {
        List<Shadow> result = new ArrayList<>();
        if (text.trim().equals("none")) {
            return result;
        }
        for (String one : split(text, ',')) {
            List<String> parts = split(one, ' ');
            boolean inset = parts.remove("inset");
            float[] sizes = new float[4];
            int count = 0;
            ColorRGBA color = new ColorRGBA(0, 0, 0, 1);
            for (String part : parts) {
                char c = part.charAt(0);
                if (count < 4 && (Character.isDigit(c) || c == '-' || c == '.')) {
                    sizes[count++] = pixels(part);
                } else {
                    color = color(part);
                }
            }
            if (count < 2) {
                throw new IllegalArgumentException("A shadow needs two offsets: \"" + one + "\"");
            }
            result.add(new Shadow(sizes[0], sizes[1], sizes[2], sizes[3], color, inset));
        }
        return result;
    }

    /** Reads a length that can't depend on anything else. */
    static float pixels(String text) {
        Length length = Length.parse(text);
        if (length.getUnit() != Length.Unit.PX) {
            throw new IllegalArgumentException("Only px is possible here instead of \"" + text + "\"");
        }
        return length.getValue();
    }

    /**
     * Reads a list of transitions, such as "background 0.15s ease-out, scale 100ms".
     *
     * @param text the text
     * @return the transitions, which are empty for "none"
     */
    public static List<Transition> transitions(String text) {
        List<Transition> result = new ArrayList<>();
        if (text.trim().equals("none")) {
            return result;
        }
        for (String one : split(text, ',')) {
            String property = "all";
            float duration = -1;
            float delay = 0;
            Easing easing = Easing.EASE;
            for (String part : split(one, ' ')) {
                Easing named = Easing.byName(part);
                if (named != null) {
                    easing = named;
                } else if (Character.isDigit(part.charAt(0)) || part.charAt(0) == '.') {
                    if (duration < 0) {
                        duration = time(part);
                    } else {
                        delay = time(part);
                    }
                } else {
                    property = part;
                }
            }
            result.add(new Transition(property, Math.max(0, duration), delay, easing));
        }
        return result;
    }

    /**
     * Reads the name of an enum constant, written in lower case with dashes.
     *
     * @param <E> the type of the enum
     * @param type the enum
     * @param text the text
     * @return the constant
     */
    public static <E extends Enum<E>> E constant(Class<E> type, String text) {
        try {
            return Enum.valueOf(type, text.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Not one of the values of " + type.getSimpleName() + ": \""
                    + text + "\"", e);
        }
    }

    /**
     * Reads a string, with or without quotes.
     *
     * @param text the text
     * @return the string without quotes
     */
    public static String string(String text) {
        String s = text.trim();
        if (s.startsWith("url(") && s.endsWith(")")) {
            s = s.substring(4, s.length() - 1).trim();
        }
        if (s.length() >= 2 && (s.charAt(0) == '"' || s.charAt(0) == '\'')
                && s.charAt(s.length() - 1) == s.charAt(0)) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }
}
