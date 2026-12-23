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
package com.jme3.ui;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.texture.Texture;
import com.jme3.ui.font.Glyph;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Shadow;
import com.jme3.ui.text.TextLayout;

/**
 * Draws shapes into an element. Widgets get one when they paint themselves.
 *
 * <p>Coordinates are in panel units, start at the top left corner of the
 * element and go down with y. Later shapes cover earlier ones. All colors are
 * in sRGB. Every shape has smooth edges, in 2D and in 3D, and shapes are
 * recorded into one mesh with those of the other elements, so drawing many of
 * them is cheap.
 */
public final class Painter {

    private static final float[] SQUARE = {0, 0, 0, 0};

    private final DrawList list = new DrawList();
    private float dash;
    private float dashGap;
    private float dashOffset;
    private boolean buttCaps;

    DrawList getList() {
        return list;
    }

    /**
     * Forgets everything that was drawn.
     */
    public void clear() {
        list.clear();
        solidLines();
    }

    /**
     * Returns the number of shapes that were recorded.
     *
     * @return the number of quads
     */
    public int getQuadCount() {
        return list.size();
    }

    private void fill(int o, Paint paint, float halfWidth, float halfHeight) {
        list.color(0, paint.getStart());
        list.color(1, paint.getEnd());
        float[] d = list.data();
        if (paint.getKind() == Paint.Kind.LINEAR) {
            // Like CSS: the corners in the direction of the gradient get the pure colors.
            float a = paint.getAngle() * FastMath.DEG_TO_RAD;
            float x = FastMath.sin(a);
            float y = -FastMath.cos(a);
            float length = 2 * (Math.abs(x) * halfWidth + Math.abs(y) * halfHeight);
            length = Math.max(length, 1e-6f);
            list.set4(o + DrawList.GRADIENT, x / length, y / length, 0.5f, 1);
        } else if (paint.getKind() == Paint.Kind.RADIAL) {
            d[o + DrawList.GRADIENT + 3] = 2;
        }
    }

    private void radii(int o, float[] radii, float halfWidth, float halfHeight) {
        // Corners that would overlap are made smaller together.
        float scale = 1;
        for (int i = 0; i < 4; i++) {
            float sum = radii[i] + radii[(i + 1) % 4];
            float side = 2 * (i % 2 == 0 ? halfWidth : halfHeight);
            if (sum > side && sum > 0) {
                scale = Math.min(scale, side / sum);
            }
        }
        list.set4(o + DrawList.RADII, radii[0] * scale, radii[1] * scale, radii[2] * scale, radii[3] * scale);
    }

    /**
     * Draws a filled rectangle.
     *
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     * @param paint what fills it
     */
    public void rect(float x, float y, float width, float height, Paint paint) {
        box(x, y, width, height, SQUARE, paint, null, null);
    }

    /**
     * Draws a filled rectangle with equal round corners.
     *
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     * @param radius the radius of the corners
     * @param paint what fills it
     */
    public void roundRect(float x, float y, float width, float height, float radius, Paint paint) {
        box(x, y, width, height, new float[]{radius, radius, radius, radius}, paint, null, null);
    }

    /**
     * Draws a box with round corners and a border.
     *
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     * @param radii the corner radii: top left, top right, bottom right, bottom
     *     left
     * @param paint what fills it (not null)
     * @param border the border widths: top, right, bottom, left, or null for no
     *     border
     * @param borderColor the color of the border, or null for no border
     */
    public void box(float x, float y, float width, float height, float[] radii, Paint paint, float[] border,
            ColorRGBA borderColor) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int o = list.add(DrawList.KIND_BOX, null);
        list.corners(o, x, y, x + width, y + height);
        fill(o, paint, width * 0.5f, height * 0.5f);
        radii(o, radii, width * 0.5f, height * 0.5f);
        if (border != null && borderColor != null) {
            list.set4(o + DrawList.EXTRA, border[0], border[1], border[2], border[3]);
            list.color(2, borderColor);
        }
    }

    /**
     * Draws the shadow of a box. A shadow that is not inset is left out under
     * the box, so it does not show through a transparent one.
     *
     * @param x the left edge of the box
     * @param y the top edge of the box
     * @param width the width of the box
     * @param height the height of the box
     * @param radii the corner radii of the box
     * @param shadow the shadow
     */
    public void boxShadow(float x, float y, float width, float height, float[] radii, Shadow shadow) {
        if (width <= 0 || height <= 0 || shadow.getColor().a <= 0) {
            return;
        }
        float hw = width * 0.5f;
        float hh = height * 0.5f;
        float sigma = shadow.getBlur() * 0.5f;
        float spread = shadow.getSpread();
        int o;
        if (shadow.isInset()) {
            o = list.add(DrawList.KIND_INNER_SHADOW, null);
            list.corners(o, x, y, x + width, y + height);
            list.set4(o + DrawList.UV, shadow.getX(), shadow.getY(), hw - spread, hh - spread);
            list.set4(o + DrawList.EXTRA, 0, 0, spread, 0);
        } else {
            if (hw + spread <= 0 || hh + spread <= 0) {
                return;
            }
            float reach = spread + sigma * 3;
            o = list.add(DrawList.KIND_SHADOW, null);
            float cx = x + hw + shadow.getX();
            float cy = y + hh + shadow.getY();
            list.corners(o, cx - hw - reach, cy - hh - reach, cx + hw + reach, cy + hh + reach);
            list.set4(o + DrawList.UV, -shadow.getX(), -shadow.getY(), hw, hh);
            list.set4(o + DrawList.EXTRA, hw + spread, hh + spread, spread, 0);
        }
        list.data()[o + DrawList.SOFT] = sigma;
        radii(o, radii, hw, hh);
        list.color(0, shadow.getColor());
    }

    /**
     * Draws a part of a picture.
     *
     * @param texture the picture
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     * @param u0 the texture coordinate at the left edge
     * @param v0 the texture coordinate at the top edge
     * @param u1 the texture coordinate at the right edge
     * @param v1 the texture coordinate at the bottom edge
     * @param radii the corner radii, or null for square corners
     * @param tint the color that the picture is multiplied by
     */
    public void image(Texture texture, float x, float y, float width, float height, float u0, float v0, float u1,
            float v1, float[] radii, ColorRGBA tint) {
        image(DrawList.KIND_IMAGE, texture, x, y, width, height, u0, v0, u1, v1, radii, tint);
    }

    /**
     * Draws a whole picture.
     *
     * @param texture the picture
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     */
    public void image(Texture texture, float x, float y, float width, float height) {
        image(texture, x, y, width, height, 0, 1, 1, 0, null, ColorRGBA.White);
    }

    private void image(int kind, Texture texture, float x, float y, float width, float height, float u0,
            float v0, float u1, float v1, float[] radii, ColorRGBA tint) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int o = list.add(kind, texture);
        list.corners(o, x, y, x + width, y + height);
        list.set4(o + DrawList.UV, u0, v0, u1, v1);
        if (radii != null) {
            radii(o, radii, width * 0.5f, height * 0.5f);
        }
        list.color(0, tint);
    }

    /**
     * Draws a picture whose edges keep their size while the middle stretches.
     *
     * @param texture the picture
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     * @param slice the width of the kept edges, in texels
     * @param tint the color that the picture is multiplied by
     */
    public void slicedImage(Texture texture, float x, float y, float width, float height, float slice,
            ColorRGBA tint) {
        float su = slice / texture.getImage().getWidth();
        float sv = slice / texture.getImage().getHeight();
        float edge = Math.min(slice, Math.min(width, height) * 0.5f);
        float[] xs = {x, x + edge, x + width - edge, x + width};
        float[] ys = {y, y + edge, y + height - edge, y + height};
        float[] us = {0, su, 1 - su, 1};
        float[] vs = {1, 1 - sv, sv, 0};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                // The pieces touch each other, so they must not have soft edges.
                image(DrawList.KIND_PLAIN_IMAGE, texture, xs[col], ys[row], xs[col + 1] - xs[col],
                        ys[row + 1] - ys[row], us[col], vs[row], us[col + 1], vs[row + 1], null, tint);
            }
        }
    }

    /**
     * Draws one glyph.
     *
     * @param font the font
     * @param glyph a glyph of the font
     * @param x the place of the pen
     * @param baseline the place of the baseline
     * @param size the font size
     * @param color the color
     * @param outlineWidth the width of the line around the glyph, or 0
     * @param outlineColor the color of that line, or null
     */
    public void glyph(UiFont font, Glyph glyph, float x, float baseline, float size, ColorRGBA color,
            float outlineWidth, ColorRGBA outlineColor) {
        if (!glyph.isVisible()) {
            return;
        }
        int o = addGlyph(font, glyph, x, baseline, size);
        list.color(0, color);
        if (outlineWidth > 0 && outlineColor != null) {
            // The distance field ends at half of its range.
            float limit = list.data()[o + DrawList.SOFT] * 0.48f;
            list.data()[o + DrawList.EXTRA] = Math.min(outlineWidth, limit);
            list.color(2, outlineColor);
        }
    }

    /**
     * Draws text without outline and shadows.
     *
     * @param text the text
     * @param x the left edge
     * @param y the top edge of the first line
     * @param color the color
     */
    public void text(TextLayout text, float x, float y, ColorRGBA color) {
        for (int i = 0; i < text.getGlyphCount(); i++) {
            glyph(text.getFont(), text.getGlyph(i), x + text.getGlyphX(i), y + text.getGlyphBaseline(i),
                    text.getSize(), color, 0, null);
        }
    }

    /**
     * Draws the shadow or glow of one glyph.
     *
     * @param font the font
     * @param glyph a glyph of the font
     * @param x the place of the pen, without the offset of the shadow
     * @param baseline the place of the baseline, without the offset
     * @param size the font size
     * @param shadow the shadow
     */
    public void glyphShadow(UiFont font, Glyph glyph, float x, float baseline, float size, Shadow shadow) {
        if (!glyph.isVisible() || shadow.getColor().a <= 0) {
            return;
        }
        int o = addGlyph(font, glyph, x + shadow.getX(), baseline + shadow.getY(), size);
        float limit = list.data()[o + DrawList.SOFT] * 0.48f;
        float blur = Math.max(0.01f, Math.min(shadow.getBlur(), limit * 2));
        float grow = Math.min(shadow.getSpread(), limit - blur * 0.5f);
        list.set4(o + DrawList.EXTRA, 0, blur, grow, 0);
        list.color(0, shadow.getColor());
    }

    private int addGlyph(UiFont font, Glyph g, float x, float baseline, float size) {
        int o = list.add(DrawList.KIND_GLYPH, font.getPage(g.getPage()));
        list.corners(o, x + g.getLeft() * size, baseline - g.getTop() * size, x + g.getRight() * size,
                baseline - g.getBottom() * size);
        list.set4(o + DrawList.UV, g.getU0(), g.getV1(), g.getU1(), g.getV0());
        list.data()[o + DrawList.SOFT] = font.getDistanceRange() / font.getAtlasEmSize() * size;
        return o;
    }

    /**
     * Makes the lines that follow dashed.
     *
     * @param length the length of a dash
     * @param gap the length of the space between dashes
     * @param offset how far into the pattern lines start; changing it over time
     *     makes the dashes move
     */
    public void dashedLines(float length, float gap, float offset) {
        dash = length;
        dashGap = gap;
        dashOffset = offset;
    }

    /**
     * Makes the lines that follow solid again.
     */
    public void solidLines() {
        dash = 0;
        dashGap = 0;
        dashOffset = 0;
    }

    /**
     * Sets how the lines that follow end.
     *
     * @param round true for round ends, which is the default, false for ends
     *     that are cut off at the last point
     */
    public void roundCaps(boolean round) {
        buttCaps = !round;
    }

    /**
     * Draws a straight line.
     *
     * @param x0 the start
     * @param y0 the start
     * @param x1 the end
     * @param y1 the end
     * @param width the width of the line
     * @param color the color
     */
    public void line(float x0, float y0, float x1, float y1, float width, ColorRGBA color) {
        segment(x0, y0, x1, y1, width, Paint.color(color), 0, 0, 0, 0, dashOffset);
    }

    /**
     * Draws a line through several points, with round joints.
     *
     * @param points the points: x and y each
     * @param count the number of points
     * @param closed true to connect the last point to the first
     * @param width the width of the line
     * @param color the color
     */
    public void polyline(float[] points, int count, boolean closed, float width, ColorRGBA color) {
        Paint paint = Paint.color(color);
        int segments = closed ? count : count - 1;
        float travelled = dashOffset;
        // Transparent segments must not overlap, or their joints would be darker.
        boolean split = color.a < 1;
        for (int i = 0; i < segments; i++) {
            float x0 = points[i * 2];
            float y0 = points[i * 2 + 1];
            int j = (i + 1) % count;
            float x1 = points[j * 2];
            float y1 = points[j * 2 + 1];
            float sx = 0;
            float sy = 0;
            float ex = 0;
            float ey = 0;
            if (split && (closed || i > 0)) {
                int p = (i + count - 1) % count;
                sx = bisect(points[p * 2], points[p * 2 + 1], x0, y0, x1, y1, true);
                sy = bisect(points[p * 2], points[p * 2 + 1], x0, y0, x1, y1, false);
            }
            if (split && (closed || i < segments - 1)) {
                int n = (j + 1) % count;
                ex = bisect(x0, y0, x1, y1, points[n * 2], points[n * 2 + 1], true);
                ey = bisect(x0, y0, x1, y1, points[n * 2], points[n * 2 + 1], false);
            }
            segment(x0, y0, x1, y1, width, paint, sx, sy, ex, ey, travelled);
            travelled += FastMath.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0));
        }
    }

    /** One component of the direction in which a line passes through its middle point. */
    private static float bisect(float x0, float y0, float x1, float y1, float x2, float y2, boolean wantX) {
        float ax = x1 - x0;
        float ay = y1 - y0;
        float bx = x2 - x1;
        float by = y2 - y1;
        float al = Math.max(FastMath.sqrt(ax * ax + ay * ay), 1e-9f);
        float bl = Math.max(FastMath.sqrt(bx * bx + by * by), 1e-9f);
        float sum = wantX ? ax / al + bx / bl : ay / al + by / bl;
        float other = wantX ? ay / al + by / bl : ax / al + bx / bl;
        if (sum * sum + other * other < 1) {
            // In a sharp turn the parts lie over each other and can't be split.
            return 0;
        }
        return sum;
    }

    private void segment(float x0, float y0, float x1, float y1, float width, Paint paint, float sx, float sy,
            float ex, float ey, float dashStart) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float length = FastMath.sqrt(dx * dx + dy * dy);
        if (width <= 0 || length < 1e-6f && buttCaps) {
            return;
        }
        if (length < 1e-6f) {
            dx = 1;
            dy = 0;
        } else {
            dx /= length;
            dy /= length;
        }
        float thick = width * 0.5f;
        float reach = length * 0.5f + thick;
        float cx = (x0 + x1) * 0.5f;
        float cy = (y0 + y1) * 0.5f;
        int o = list.add(DrawList.KIND_LINE, null);
        float[] d = list.data();
        float ax = dx * reach;
        float ay = dy * reach;
        float bx = -dy * thick;
        float by = dx * thick;
        list.set4(o, cx - ax - bx, cy - ay - by, cx + ax - bx, cy + ay - by);
        list.set4(o + 4, cx + ax + bx, cy + ay + by, cx - ax + bx, cy - ay + by);
        d[o + DrawList.HALF] = reach;
        d[o + DrawList.HALF + 1] = thick;
        list.set4(o + DrawList.RADII, sx * dx + sy * dy, -sx * dy + sy * dx, ex * dx + ey * dy,
                -ex * dy + ey * dx);
        list.set4(o + DrawList.EXTRA, length * 0.5f, thick, buttCaps ? 1 : 0, 0);
        list.set4(o + DrawList.UV, dash, dashGap, dashStart, 0);
        list.color(0, paint.getStart());
    }

    /**
     * Draws a smooth curve.
     *
     * @param x0 the start
     * @param y0 the start
     * @param x1 the first control point
     * @param y1 the first control point
     * @param x2 the second control point
     * @param y2 the second control point
     * @param x3 the end
     * @param y3 the end
     * @param width the width of the line
     * @param color the color
     */
    public void curve(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, float width,
            ColorRGBA color) {
        // The number of pieces that keeps the error below a quarter of a unit.
        float ax = Math.max(Math.abs(x0 - 2 * x1 + x2), Math.abs(x1 - 2 * x2 + x3));
        float ay = Math.max(Math.abs(y0 - 2 * y1 + y2), Math.abs(y1 - 2 * y2 + y3));
        int pieces = (int) Math.ceil(Math.sqrt(3 * Math.sqrt(ax * ax + ay * ay)));
        pieces = Math.max(1, Math.min(pieces, 96));
        float[] points = new float[(pieces + 1) * 2];
        for (int i = 0; i <= pieces; i++) {
            float t = i / (float) pieces;
            float s = 1 - t;
            float a = s * s * s;
            float b = 3 * s * s * t;
            float c = 3 * s * t * t;
            float e = t * t * t;
            points[i * 2] = a * x0 + b * x1 + c * x2 + e * x3;
            points[i * 2 + 1] = a * y0 + b * y1 + c * y2 + e * y3;
        }
        polyline(points, pieces + 1, false, width, color);
    }

    /**
     * Draws a disk.
     *
     * @param x the center
     * @param y the center
     * @param radius the radius
     * @param paint what fills it
     */
    public void circle(float x, float y, float radius, Paint paint) {
        roundRect(x - radius, y - radius, radius * 2, radius * 2, radius, paint);
    }

    /**
     * Draws a ring, a part of one, or a slice of a pie.
     *
     * @param x the center
     * @param y the center
     * @param inner the inner radius, which is 0 for a slice
     * @param outer the outer radius
     * @param start the angle where it starts, in degrees clockwise from the top
     * @param sweep how far it goes clockwise, in degrees
     * @param roundEnds true to give a part of a ring round ends
     * @param paint what fills it
     */
    public void ring(float x, float y, float inner, float outer, float start, float sweep, boolean roundEnds,
            Paint paint) {
        if (outer <= 0 || sweep <= 0) {
            return;
        }
        int o = list.add(DrawList.KIND_RING, null);
        list.corners(o, x - outer, y - outer, x + outer, y + outer);
        fill(o, paint, outer, outer);
        float half = Math.min(sweep, 360) * 0.5f * FastMath.DEG_TO_RAD;
        list.set4(o + DrawList.RADII, outer, inner, start * FastMath.DEG_TO_RAD + half, half);
        list.data()[o + DrawList.EXTRA] = roundEnds ? 1 : 0;
    }

    /**
     * Draws a triangle.
     *
     * @param x0 the first corner
     * @param y0 the first corner
     * @param x1 the second corner
     * @param y1 the second corner
     * @param x2 the third corner
     * @param y2 the third corner
     * @param rounding the radius of the corners, which grows the triangle
     * @param paint what fills it
     */
    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, float rounding,
            Paint paint) {
        float left = Math.min(x0, Math.min(x1, x2)) - rounding;
        float right = Math.max(x0, Math.max(x1, x2)) + rounding;
        float top = Math.min(y0, Math.min(y1, y2)) - rounding;
        float bottom = Math.max(y0, Math.max(y1, y2)) + rounding;
        if (right <= left || bottom <= top) {
            return;
        }
        float cx = (left + right) * 0.5f;
        float cy = (top + bottom) * 0.5f;
        int o = list.add(DrawList.KIND_TRIANGLE, null);
        list.corners(o, left, top, right, bottom);
        fill(o, paint, (right - left) * 0.5f, (bottom - top) * 0.5f);
        list.set4(o + DrawList.RADII, x0 - cx, y0 - cy, x1 - cx, y1 - cy);
        list.set4(o + DrawList.EXTRA, x2 - cx, y2 - cy, 0, 0);
        list.data()[o + DrawList.SOFT] = rounding;
    }

    /**
     * Fills the area between a line and a level, as charts do. Its edges are
     * hard; draw a line over the top edge to hide that.
     *
     * @param points the points of the line from left to right: x and y each
     * @param count the number of points
     * @param level the y of the other edge
     * @param paint what fills it; a gradient goes from the highest point to the
     *     level
     */
    public void area(float[] points, int count, float level, Paint paint) {
        float top = level;
        for (int i = 0; i < count; i++) {
            top = Math.min(top, points[i * 2 + 1]);
        }
        float height = Math.max(level - top, 1e-6f);
        for (int i = 0; i + 1 < count; i++) {
            float x0 = points[i * 2];
            float y0 = points[i * 2 + 1];
            float x1 = points[i * 2 + 2];
            float y1 = points[i * 2 + 3];
            if (x1 <= x0) {
                continue;
            }
            int o = list.add(DrawList.KIND_PLAIN, null);
            list.set4(o, x0, y0, x1, y1);
            list.set4(o + 4, x1, level, x0, level);
            list.color(0, paint.getStart());
            list.color(1, paint.getEnd());
            if (paint.getKind() != Paint.Kind.SOLID) {
                // Plain shapes measure gradients in the coordinates of the element.
                list.set4(o + DrawList.GRADIENT, 0, 1 / height, -top / height, 1);
            }
        }
    }

    /**
     * Fills the space between two lines whose points have the same x.
     *
     * @param upper the points of the first line from left to right: x and y
     *     each
     * @param lower the points of the second line
     * @param count the number of points of each line
     * @param paint what fills it; only the first color of a gradient is used
     */
    public void band(float[] upper, float[] lower, int count, Paint paint) {
        for (int i = 0; i + 1 < count; i++) {
            if (upper[i * 2 + 2] <= upper[i * 2]) {
                continue;
            }
            int o = list.add(DrawList.KIND_PLAIN, null);
            list.set4(o, upper[i * 2], upper[i * 2 + 1], upper[i * 2 + 2], upper[i * 2 + 3]);
            list.set4(o + 4, lower[i * 2 + 2], lower[i * 2 + 3], lower[i * 2], lower[i * 2 + 1]);
            list.color(0, paint.getStart());
        }
    }

    /**
     * Fills a shape with four corners. Its edges are hard; draw a line over
     * them to hide that.
     *
     * @param corners the corners in order: x and y each
     * @param paint what fills it; only the first color of a gradient is used
     */
    public void quad(float[] corners, Paint paint) {
        int o = list.add(DrawList.KIND_PLAIN, null);
        list.set4(o, corners[0], corners[1], corners[2], corners[3]);
        list.set4(o + 4, corners[4], corners[5], corners[6], corners[7]);
        list.color(0, paint.getStart());
    }
}
