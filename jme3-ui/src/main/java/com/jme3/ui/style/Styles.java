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
import com.jme3.ui.style.StyleProperty.Effect;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The built-in style properties. Their names and meanings follow CSS where CSS
 * has them, so existing knowledge carries over.
 */
public final class Styles {

    /** Whether an element takes part in the layout. */
    public enum Display {
        /** Shown, with children placed by a flexible row or column. */
        FLEX,
        /** Shown, with children placed in a grid. */
        GRID,
        /** Shown, with children on top of each other. */
        STACK,
        /** Not shown, and taking no space. */
        NONE
    }

    /** The main axis of a flexible container. */
    public enum Direction {
        /** Left to right. */
        ROW,
        /** Top to bottom. */
        COLUMN,
        /** Right to left. */
        ROW_REVERSE,
        /** Bottom to top. */
        COLUMN_REVERSE;

        /**
         * Tells whether the axis is horizontal.
         *
         * @return true for rows
         */
        public boolean isRow() {
            return this == ROW || this == ROW_REVERSE;
        }

        /**
         * Tells whether children are placed in reverse order.
         *
         * @return true if reversed
         */
        public boolean isReverse() {
            return this == ROW_REVERSE || this == COLUMN_REVERSE;
        }
    }

    /** How children share the free space on the main axis. */
    public enum Justify {
        /** At the start. */
        START,
        /** In the middle. */
        CENTER,
        /** At the end. */
        END,
        /** Spread out, with no space at the ends. */
        SPACE_BETWEEN,
        /** Spread out, with half a space at the ends. */
        SPACE_AROUND,
        /** Spread out, with a full space at the ends. */
        SPACE_EVENLY
    }

    /** How children are placed across the main axis. */
    public enum Align {
        /** Use the value of the container. */
        AUTO,
        /** At the start. */
        START,
        /** In the middle. */
        CENTER,
        /** At the end. */
        END,
        /** Filling the line. */
        STRETCH
    }

    /** How an element finds its place. */
    public enum Position {
        /** Placed by the layout, then moved by its insets. */
        RELATIVE,
        /** Taken out of the layout and placed by its insets. */
        ABSOLUTE
    }

    /** What happens to content outside of the box. */
    public enum Overflow {
        /** It is drawn. */
        VISIBLE,
        /** It is cut off at the inner edge of the border. */
        HIDDEN
    }

    /** Whether lines are broken. */
    public enum WhiteSpace {
        /** Lines break where they do not fit. */
        NORMAL,
        /** Lines break only at line feeds. */
        NOWRAP
    }

    /** Where lines of text start. */
    public enum TextAlign {
        /** Where lines start: at the left edge, or at the right for text that runs from right to left. */
        START,
        /** Where lines end, opposite to {@link #START}. */
        END,
        /** At the left edge. */
        LEFT,
        /** In the middle. */
        CENTER,
        /** At the right edge. */
        RIGHT
    }

    /** What the end of text that does not fit looks like. */
    public enum TextOverflow {
        /** It is left as it is. */
        CLIP,
        /** It ends with an ellipsis. */
        ELLIPSIS
    }

    /** A line along the text. */
    public enum TextDecoration {
        /** There is no line. */
        NONE,
        /** The line is below the letters. */
        UNDERLINE,
        /** The line strikes the letters out. */
        LINE_THROUGH
    }

    /** How an element reacts to the pointer. */
    public enum PointerEvents {
        /** It reacts where it draws something or has listeners. */
        AUTO,
        /** It never reacts, but its children can. */
        NONE,
        /** It reacts in its whole box. */
        ALL
    }

    /** How an image fills its box. */
    public enum ImageFit {
        /** Stretched to the box. */
        FILL,
        /** As large as fits in the box. */
        CONTAIN,
        /** As small as covers the box. */
        COVER
    }

    /** Whether and how children are laid out. */
    public static final StyleProperty<Display> DISPLAY = constant("display", Display.FLEX, Effect.LAYOUT);
    /** The main axis for children. */
    public static final StyleProperty<Direction> FLEX_DIRECTION
            = constant("flex-direction", Direction.COLUMN, Effect.LAYOUT);
    /** Whether children continue on a new line when they do not fit. */
    public static final StyleProperty<Boolean> FLEX_WRAP = StyleProperty.create("flex-wrap", false, false,
            Effect.LAYOUT, s -> s.equals("wrap") || s.equals("true"), null);
    /** The place of children on the main axis. */
    public static final StyleProperty<Justify> JUSTIFY_CONTENT
            = constant("justify-content", Justify.START, Effect.LAYOUT);
    /** The place of children across the main axis. */
    public static final StyleProperty<Align> ALIGN_ITEMS
            = constant("align-items", Align.STRETCH, Effect.LAYOUT);
    /** The place of this element across the main axis of its parent. */
    public static final StyleProperty<Align> ALIGN_SELF
            = constant("align-self", Align.AUTO, Effect.LAYOUT);
    /** The share of free space that this element takes. */
    public static final StyleProperty<Float> FLEX_GROW = number("flex-grow", 0, false, Effect.LAYOUT);
    /** The share of missing space that this element gives up. */
    public static final StyleProperty<Float> FLEX_SHRINK = number("flex-shrink", 1, false, Effect.LAYOUT);
    /** The size on the main axis before space is shared. */
    public static final StyleProperty<Length> FLEX_BASIS = length("flex-basis", Length.AUTO, Effect.LAYOUT);
    /** The space between rows. */
    public static final StyleProperty<Length> ROW_GAP = length("row-gap", Length.ZERO, Effect.LAYOUT);
    /** The space between columns. */
    public static final StyleProperty<Length> COLUMN_GAP = length("column-gap", Length.ZERO, Effect.LAYOUT);
    /** The columns of a grid. */
    public static final StyleProperty<List<TrackSize>> GRID_COLUMNS = StyleProperty.create("grid-columns",
            Collections.emptyList(), false, Effect.LAYOUT, TrackSize::parseList, null);
    /** The rows of a grid. More rows of automatic height are added when needed. */
    public static final StyleProperty<List<TrackSize>> GRID_ROWS = StyleProperty.create("grid-rows",
            Collections.emptyList(), false, Effect.LAYOUT, TrackSize::parseList, null);
    /** The number of grid columns that this element covers. */
    public static final StyleProperty<Float> COLUMN_SPAN = number("column-span", 1, false, Effect.LAYOUT);

    /** Whether the layout places this element. */
    public static final StyleProperty<Position> POSITION
            = constant("position", Position.RELATIVE, Effect.LAYOUT);
    /** The distance from the left edge. */
    public static final StyleProperty<Length> LEFT = length("left", Length.AUTO, Effect.LAYOUT);
    /** The distance from the top edge. */
    public static final StyleProperty<Length> TOP = length("top", Length.AUTO, Effect.LAYOUT);
    /** The distance from the right edge. */
    public static final StyleProperty<Length> RIGHT = length("right", Length.AUTO, Effect.LAYOUT);
    /** The distance from the bottom edge. */
    public static final StyleProperty<Length> BOTTOM = length("bottom", Length.AUTO, Effect.LAYOUT);
    /** Elements with larger values are drawn over their siblings. */
    public static final StyleProperty<Float> Z_INDEX = number("z-index", 0, false, Effect.PAINT);

    /** The width of the box, with padding and border. */
    public static final StyleProperty<Length> WIDTH = length("width", Length.AUTO, Effect.LAYOUT);
    /** The height of the box, with padding and border. */
    public static final StyleProperty<Length> HEIGHT = length("height", Length.AUTO, Effect.LAYOUT);
    /** The smallest width. */
    public static final StyleProperty<Length> MIN_WIDTH = length("min-width", Length.AUTO, Effect.LAYOUT);
    /** The smallest height. */
    public static final StyleProperty<Length> MIN_HEIGHT = length("min-height", Length.AUTO, Effect.LAYOUT);
    /** The largest width. */
    public static final StyleProperty<Length> MAX_WIDTH = length("max-width", Length.AUTO, Effect.LAYOUT);
    /** The largest height. */
    public static final StyleProperty<Length> MAX_HEIGHT = length("max-height", Length.AUTO, Effect.LAYOUT);
    /** The width divided by the height, or 0 to leave them independent. */
    public static final StyleProperty<Float> ASPECT_RATIO = number("aspect-ratio", 0, false, Effect.LAYOUT);

    /** The space outside of the box. */
    public static final StyleProperty<Length> MARGIN_TOP = length("margin-top", Length.ZERO, Effect.LAYOUT);
    /** The space outside of the box. */
    public static final StyleProperty<Length> MARGIN_RIGHT = length("margin-right", Length.ZERO, Effect.LAYOUT);
    /** The space outside of the box. */
    public static final StyleProperty<Length> MARGIN_BOTTOM
            = length("margin-bottom", Length.ZERO, Effect.LAYOUT);
    /** The space outside of the box. */
    public static final StyleProperty<Length> MARGIN_LEFT = length("margin-left", Length.ZERO, Effect.LAYOUT);
    /** The space between the border and the content. */
    public static final StyleProperty<Length> PADDING_TOP = length("padding-top", Length.ZERO, Effect.LAYOUT);
    /** The space between the border and the content. */
    public static final StyleProperty<Length> PADDING_RIGHT
            = length("padding-right", Length.ZERO, Effect.LAYOUT);
    /** The space between the border and the content. */
    public static final StyleProperty<Length> PADDING_BOTTOM
            = length("padding-bottom", Length.ZERO, Effect.LAYOUT);
    /** The space between the border and the content. */
    public static final StyleProperty<Length> PADDING_LEFT = length("padding-left", Length.ZERO, Effect.LAYOUT);
    /** The width of the border. */
    public static final StyleProperty<Length> BORDER_TOP_WIDTH
            = length("border-top-width", Length.ZERO, Effect.LAYOUT);
    /** The width of the border. */
    public static final StyleProperty<Length> BORDER_RIGHT_WIDTH
            = length("border-right-width", Length.ZERO, Effect.LAYOUT);
    /** The width of the border. */
    public static final StyleProperty<Length> BORDER_BOTTOM_WIDTH
            = length("border-bottom-width", Length.ZERO, Effect.LAYOUT);
    /** The width of the border. */
    public static final StyleProperty<Length> BORDER_LEFT_WIDTH
            = length("border-left-width", Length.ZERO, Effect.LAYOUT);

    /** The radius of the corner. Percent refers to the smaller side. */
    public static final StyleProperty<Length> BORDER_TOP_LEFT_RADIUS
            = length("border-top-left-radius", Length.ZERO, Effect.PAINT);
    /** The radius of the corner. Percent refers to the smaller side. */
    public static final StyleProperty<Length> BORDER_TOP_RIGHT_RADIUS
            = length("border-top-right-radius", Length.ZERO, Effect.PAINT);
    /** The radius of the corner. Percent refers to the smaller side. */
    public static final StyleProperty<Length> BORDER_BOTTOM_RIGHT_RADIUS
            = length("border-bottom-right-radius", Length.ZERO, Effect.PAINT);
    /** The radius of the corner. Percent refers to the smaller side. */
    public static final StyleProperty<Length> BORDER_BOTTOM_LEFT_RADIUS
            = length("border-bottom-left-radius", Length.ZERO, Effect.PAINT);
    /** The color of the border. */
    public static final StyleProperty<ColorRGBA> BORDER_COLOR
            = color("border-color", new ColorRGBA(0, 0, 0, 0), false);
    /** What fills the box. */
    public static final StyleProperty<Paint> BACKGROUND = StyleProperty.create("background", Paint.NONE, false,
            Effect.PAINT, Values::paint, Paint::mix);
    /** The asset name of a picture in the box, or an empty string. */
    public static final StyleProperty<String> BACKGROUND_IMAGE = string("background-image", "", false,
            Effect.PAINT);
    /** The color that the picture is multiplied by. */
    public static final StyleProperty<ColorRGBA> IMAGE_TINT
            = color("image-tint", new ColorRGBA(1, 1, 1, 1), false);
    /** How the picture fills the box. */
    public static final StyleProperty<ImageFit> IMAGE_FIT
            = constant("image-fit", ImageFit.FILL, Effect.PAINT);
    /** The width in texels of the edges that a stretched picture keeps, or 0. */
    public static final StyleProperty<Float> IMAGE_SLICE = number("image-slice", 0, false, Effect.PAINT);
    /** The shadows and glows of the box. */
    public static final StyleProperty<List<Shadow>> BOX_SHADOW = StyleProperty.create("box-shadow",
            Collections.emptyList(), false, Effect.PAINT, Values::shadows, Styles::mixShadows);
    /** How solid the element and everything in it is. */
    public static final StyleProperty<Float> OPACITY = number("opacity", 1, false, Effect.PAINT);
    /** Whether content outside of the box is drawn. */
    public static final StyleProperty<Overflow> OVERFLOW
            = constant("overflow", Overflow.VISIBLE, Effect.PAINT);
    /** How the element reacts to the pointer. */
    public static final StyleProperty<PointerEvents> POINTER_EVENTS
            = constant("pointer-events", PointerEvents.AUTO, Effect.NONE);

    /** The color of text and of icons. */
    public static final StyleProperty<ColorRGBA> COLOR = color("color", new ColorRGBA(1, 1, 1, 1), true);
    /** The asset name of the font. */
    public static final StyleProperty<String> FONT = string("font",
            "Interface/Fonts/Inter/Inter-Regular.ttf", true, Effect.LAYOUT);
    /** The size of the font. */
    public static final StyleProperty<Length> FONT_SIZE = StyleProperty.create("font-size", Length.px(14),
            true, Effect.LAYOUT, Length::parse, Styles::mixLengths);
    /** The distance between lines, as a multiple of the font's own. */
    public static final StyleProperty<Float> LINE_HEIGHT = number("line-height", 1, true, Effect.LAYOUT);
    /** The additional space between letters, in em. */
    public static final StyleProperty<Float> LETTER_SPACING = StyleProperty.create("letter-spacing", 0f, true,
            Effect.LAYOUT, s -> Values.number(s.endsWith("em") ? s.substring(0, s.length() - 2) : s),
            Styles::mixNumbers);
    /** Where lines of text are placed. */
    public static final StyleProperty<TextAlign> TEXT_ALIGN = StyleProperty.create("text-align", TextAlign.START,
            true, Effect.LAYOUT, s -> Values.constant(TextAlign.class, s), null);
    /** Whether long lines are broken. */
    public static final StyleProperty<WhiteSpace> WHITE_SPACE = StyleProperty.create("white-space",
            WhiteSpace.NORMAL, true, Effect.LAYOUT, s -> Values.constant(WhiteSpace.class, s), null);
    /** How text ends when it does not fit. */
    public static final StyleProperty<TextOverflow> TEXT_OVERFLOW
            = constant("text-overflow", TextOverflow.CLIP, Effect.LAYOUT);
    /** A line below or through the text. */
    public static final StyleProperty<TextDecoration> TEXT_DECORATION = StyleProperty.create("text-decoration",
            TextDecoration.NONE, true, Effect.PAINT, s -> Values.constant(TextDecoration.class, s), null);
    /** The width of the line around letters. */
    public static final StyleProperty<Float> TEXT_OUTLINE_WIDTH = StyleProperty.create("text-outline-width", 0f,
            true, Effect.PAINT, Values::pixels, Styles::mixNumbers);
    /** The color of the line around letters. */
    public static final StyleProperty<ColorRGBA> TEXT_OUTLINE_COLOR
            = color("text-outline-color", new ColorRGBA(0, 0, 0, 1), true);
    /** The shadows and glows of text. */
    public static final StyleProperty<List<Shadow>> TEXT_SHADOW = StyleProperty.create("text-shadow",
            Collections.emptyList(), true, Effect.PAINT, Values::shadows, Styles::mixShadows);
    /** The color behind selected text. */
    public static final StyleProperty<ColorRGBA> SELECTION_COLOR
            = color("selection-color", new ColorRGBA(0.2f, 0.45f, 0.9f, 0.6f), true);
    /** The colors that charts give to their series, in this order. */
    public static final StyleProperty<List<ColorRGBA>> SERIES_COLORS = StyleProperty.create("series-colors",
            Collections.singletonList(ColorRGBA.White), true, Effect.PAINT, Styles::colors, null);
    /** The colors of code, in the order of {@link com.jme3.ui.widget.Syntax.Kind} after PLAIN. */
    public static final StyleProperty<List<ColorRGBA>> SYNTAX_COLORS = StyleProperty.create("syntax-colors",
            Collections.emptyList(), true, Effect.PAINT, Styles::colors, null);
    /** The color of thin lines that help to read something, such as the grid of a chart. */
    public static final StyleProperty<ColorRGBA> GRID_COLOR
            = color("grid-color", new ColorRGBA(1, 1, 1, 0.1f), true);

    /** Moves the element without changing the layout: x to the right, y down, z to the viewer. */
    public static final StyleProperty<Float> TRANSLATE_X = number("translate-x", 0, false, Effect.TRANSFORM);
    /** Moves the element down. */
    public static final StyleProperty<Float> TRANSLATE_Y = number("translate-y", 0, false, Effect.TRANSFORM);
    /** Moves the element towards the viewer. */
    public static final StyleProperty<Float> TRANSLATE_Z = number("translate-z", 0, false, Effect.TRANSFORM);
    /** Scales the element around its center. */
    public static final StyleProperty<Float> SCALE = number("scale", 1, false, Effect.TRANSFORM);
    /** Tilts the element around its horizontal axis, in degrees. */
    public static final StyleProperty<Float> ROTATE_X = angle("rotate-x");
    /** Turns the element around its vertical axis, in degrees. */
    public static final StyleProperty<Float> ROTATE_Y = angle("rotate-y");
    /** Rotates the element clockwise in its plane, in degrees. */
    public static final StyleProperty<Float> ROTATE = angle("rotate");


    /** The shape of the mouse cursor over the element. */
    public static final StyleProperty<String> CURSOR = string("cursor", "default", true, Effect.NONE);
    /** Which properties move to new values over time. */
    public static final StyleProperty<List<Transition>> TRANSITION = StyleProperty.create("transition",
            Collections.emptyList(), false, Effect.NONE, Values::transitions, null);

    private Styles() {
    }

    static void init() {
        // Calling this makes sure that the static fields exist.
    }

    /**
     * Creates a length property.
     *
     * @param name the name in style sheets
     * @param initial the initial value
     * @param effect what a change makes necessary
     * @return the property
     */
    public static StyleProperty<Length> length(String name, Length initial, Effect effect) {
        return StyleProperty.create(name, initial, false, effect, Length::parse, Styles::mixLengths);
    }

    /**
     * Creates a number property.
     *
     * @param name the name in style sheets
     * @param initial the initial value
     * @param inherited true if elements take the value of their parent
     * @param effect what a change makes necessary
     * @return the property
     */
    public static StyleProperty<Float> number(String name, float initial, boolean inherited, Effect effect) {
        return StyleProperty.create(name, initial, inherited, effect,
                s -> s.endsWith("px") ? Length.parse(s).getValue() : Values.number(s), Styles::mixNumbers);
    }

    /**
     * Creates a color property.
     *
     * @param name the name in style sheets
     * @param initial the initial value
     * @param inherited true if elements take the value of their parent
     * @return the property
     */
    public static StyleProperty<ColorRGBA> color(String name, ColorRGBA initial, boolean inherited) {
        return StyleProperty.create(name, initial, inherited, Effect.PAINT, Values::color, Paint::mix);
    }

    private static List<ColorRGBA> colors(String text) {
        List<ColorRGBA> result = new ArrayList<>();
        for (String part : Values.split(text, ',')) {
            ColorRGBA color = Values.color(part);
            if (color == null) {
                return null;
            }
            result.add(color);
        }
        return result.isEmpty() ? null : Collections.unmodifiableList(result);
    }

    private static StyleProperty<Float> angle(String name) {
        return StyleProperty.create(name, 0f, false, Effect.TRANSFORM, Values::angle, Styles::mixNumbers);
    }

    private static StyleProperty<String> string(String name, String initial, boolean inherited, Effect effect) {
        return StyleProperty.create(name, initial, inherited, effect,
                s -> s.equals("none") ? "" : Values.string(s), null);
    }

    private static <E extends Enum<E>> StyleProperty<E> constant(String name, E initial, Effect effect) {
        return StyleProperty.create(name, initial, false, effect,
                s -> Values.constant(initial.getDeclaringClass(), s), null);
    }

    private static Float mixNumbers(Float a, Float b, float t) {
        return a + (b - a) * t;
    }

    private static Length mixLengths(Length a, Length b, float t) {
        Length from = a.equals(Length.ZERO) ? new Length(0, b.getUnit()) : a;
        Length to = b.equals(Length.ZERO) ? new Length(0, a.getUnit()) : b;
        if (from.getUnit() != to.getUnit() || from.isAuto()) {
            return null;
        }
        return new Length(mixNumbers(from.getValue(), to.getValue(), t), to.getUnit());
    }

    private static List<Shadow> mixShadows(List<Shadow> a, List<Shadow> b, float t) {
        List<Shadow> result = new ArrayList<>();
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            Shadow from = i < a.size() ? a.get(i) : b.get(i).transparent();
            Shadow to = i < b.size() ? b.get(i) : a.get(i).transparent();
            if (from.isInset() != to.isInset()) {
                return null;
            }
            result.add(Shadow.mix(from, to, t));
        }
        return result;
    }

    /**
     * Turns one declaration of a style sheet into the properties it stands for,
     * so that "padding: 4px 8px" sets four of them.
     *
     * @param name the name of a property or of a short form
     * @param value the text of the value
     * @return the text of the value for each property
     * @throws IllegalArgumentException if there is no such property
     */
    static Map<StyleProperty<?>, String> expand(String name, String value) {
        Map<StyleProperty<?>, String> out = new LinkedHashMap<>();
        StyleProperty<?> direct = StyleProperty.byName(name);
        if (direct != null) {
            out.put(direct, value);
            return out;
        }
        List<String> parts = Values.split(value, ' ');
        switch (name) {
            case "margin":
                sides(out, parts, MARGIN_TOP, MARGIN_RIGHT, MARGIN_BOTTOM, MARGIN_LEFT);
                break;
            case "padding":
                sides(out, parts, PADDING_TOP, PADDING_RIGHT, PADDING_BOTTOM, PADDING_LEFT);
                break;
            case "inset":
                sides(out, parts, TOP, RIGHT, BOTTOM, LEFT);
                break;
            case "border-width":
                sides(out, parts, BORDER_TOP_WIDTH, BORDER_RIGHT_WIDTH, BORDER_BOTTOM_WIDTH, BORDER_LEFT_WIDTH);
                break;
            case "border-radius":
                sides(out, parts, BORDER_TOP_LEFT_RADIUS, BORDER_TOP_RIGHT_RADIUS, BORDER_BOTTOM_RIGHT_RADIUS,
                        BORDER_BOTTOM_LEFT_RADIUS);
                break;
            case "border":
                border(out, parts, BORDER_TOP_WIDTH, BORDER_RIGHT_WIDTH, BORDER_BOTTOM_WIDTH, BORDER_LEFT_WIDTH);
                break;
            case "border-top":
                border(out, parts, BORDER_TOP_WIDTH);
                break;
            case "border-right":
                border(out, parts, BORDER_RIGHT_WIDTH);
                break;
            case "border-bottom":
                border(out, parts, BORDER_BOTTOM_WIDTH);
                break;
            case "border-left":
                border(out, parts, BORDER_LEFT_WIDTH);
                break;
            case "gap":
                out.put(ROW_GAP, part(parts, 0));
                out.put(COLUMN_GAP, parts.size() > 1 ? parts.get(1) : part(parts, 0));
                break;
            case "flex":
                if ("none".equals(value.trim())) {
                    // Keeps its size, whatever the space is.
                    out.put(FLEX_GROW, "0");
                    out.put(FLEX_SHRINK, "0");
                    out.put(FLEX_BASIS, "auto");
                    break;
                }
                out.put(FLEX_GROW, part(parts, 0));
                out.put(FLEX_SHRINK, parts.size() > 1 ? parts.get(1) : "1");
                out.put(FLEX_BASIS, parts.size() > 2 ? parts.get(2) : "0");
                break;
            case "size":
                out.put(WIDTH, part(parts, 0));
                out.put(HEIGHT, parts.size() > 1 ? parts.get(1) : part(parts, 0));
                break;
            case "translate":
                out.put(TRANSLATE_X, part(parts, 0));
                out.put(TRANSLATE_Y, parts.size() > 1 ? parts.get(1) : "0");
                out.put(TRANSLATE_Z, parts.size() > 2 ? parts.get(2) : "0");
                break;
            case "text-outline":
                border(out, parts, TEXT_OUTLINE_WIDTH);
                String color = out.remove(BORDER_COLOR);
                if (color != null) {
                    out.put(TEXT_OUTLINE_COLOR, color);
                }
                break;
            default:
                throw new IllegalArgumentException("Unknown style property \"" + name + "\"");
        }
        return out;
    }

    private static String part(List<String> parts, int index) {
        if (index >= parts.size()) {
            throw new IllegalArgumentException("The value is missing");
        }
        return parts.get(index);
    }

    private static void sides(Map<StyleProperty<?>, String> out, List<String> parts, StyleProperty<?>... four) {
        String first = part(parts, 0);
        String second = parts.size() > 1 ? parts.get(1) : first;
        out.put(four[0], first);
        out.put(four[1], second);
        out.put(four[2], parts.size() > 2 ? parts.get(2) : first);
        out.put(four[3], parts.size() > 3 ? parts.get(3) : second);
    }

    private static void border(Map<StyleProperty<?>, String> out, List<String> parts, StyleProperty<?>... widths) {
        String width = "none".equals(part(parts, 0)) ? "0" : parts.get(0);
        for (StyleProperty<?> property : widths) {
            out.put(property, width);
        }
        // "solid" is accepted out of habit; it is the only line style.
        String color = parts.size() > 1 ? parts.get(parts.size() - 1) : null;
        if (color != null && !color.equals("solid")) {
            out.put(BORDER_COLOR, color);
        }
    }
}
