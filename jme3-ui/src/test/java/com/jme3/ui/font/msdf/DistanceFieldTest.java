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
package com.jme3.ui.font.msdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.ui.font.ReferenceFont;
import com.jme3.ui.font.outline.GlyphOutline;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Rebuilds shapes from their distance fields, the way a shader does, and
 * compares them with an exact rasterization by Java2D.
 */
public class DistanceFieldTest {

    private static final int EM = 48;
    private static final int RANGE = 8;
    /** Places that are tested along each texel. */
    private static final int DETAIL = 8;

    private final DistanceFieldGenerator generator = new DistanceFieldGenerator(EM, RANGE);

    /** Run Gradle with -PallGlyphs to test all Latin letters instead of a choice. */
    private static final boolean ALL_GLYPHS = Boolean.getBoolean("ui.allGlyphs");
    /** Acute or cut-off tips, narrow gaps, crossing strokes, overlapping parts, stacked accents and tiny details. */
    private static final String DIFFICULT = "\u0110\u0111\u011e\u0126\u0136\u0141\u014a\u0166\u01c4\u01d3"
            + "\u01fa\u0204\u0238\u023a\u1e9e\u1ea4\u1ea8\u1ed7\u1ee8\u1ef4\u2030\u20a6\u20a9\u20b1\u20bf";

    /**
     * No spot of wrong pixels may be wider than half a texel, which is a
     * hundredth of the letter size, and only few may be wider than a quarter.
     */
    @ParameterizedTest
    @ValueSource(strings = {ReferenceFont.INTER_REGULAR, ReferenceFont.INTER_BOLD})
    void keepsTheShapeOfLetters(String resource) throws Exception {
        ReferenceFont font = new ReferenceFont(resource);
        IntPredicate latin = c -> !ALL_GLYPHS ? c < 0x7f || c >= 0xc0 && c < 0x100 || DIFFICULT.indexOf(c) >= 0
                : c < 0x250 || c >= 0x1e00 && c < 0x1f00 || c >= 0x2010 && c < 0x20c0;
        int[] glyphs = IntStream.range(0x20, 0x20c0).filter(latin).map(font.file::getGlyphIndex)
                .filter(glyph -> glyph != 0).distinct().toArray();
        assertTrue(glyphs.length > (ALL_GLYPHS ? 700 : 150), "found only " + glyphs.length + " glyphs");
        // One thread: the coverage counters of JaCoCo make several threads much slower.
        int[] spots = IntStream.of(glyphs).map(glyph -> widestSpot(font, glyph)).toArray();
        List<String> bad = new ArrayList<>();
        int imperfect = 0;
        for (int i = 0; i < glyphs.length; i++) {
            if (spots[i] > DETAIL / 2) {
                bad.add(glyphs[i] + " (" + spots[i] + ")");
            } else if (spots[i] > DETAIL / 4) {
                imperfect++;
            }
        }
        assertTrue(bad.isEmpty(), "wrong glyphs: " + bad);
        assertTrue(imperfect <= glyphs.length / 50, imperfect + " of " + glyphs.length + " are imperfect");
    }

    @Test
    void keepsTheShapeOfCompactOutlines() throws Exception {
        ReferenceFont font = new ReferenceFont(ReferenceFont.INTER_CFF);
        IntStream.range(1, font.file.getNumGlyphs()).forEach(glyph -> {
            int spot = widestSpot(font, glyph);
            assertTrue(spot <= DETAIL / 2, "glyph " + glyph + " is wrong: " + spot);
        });
    }

    private int widestSpot(ReferenceFont font, int glyph) {
        DistanceField field;
        try {
            field = generator.generate(font.file.getOutline(glyph), font.file.getUnitsPerEm());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        Shape shape = font.outline(glyph);
        if (field == null) {
            return shape.getBounds2D().isEmpty() ? 0 : Integer.MAX_VALUE;
        }
        return widestSpot(field, shape, EM / (double) font.file.getUnitsPerEm());
    }

    /** At any size, text must have the same coverage as if it was drawn from the outline. */
    @ParameterizedTest
    @ValueSource(ints = {12, 16, 24, 48, 96, 250})
    void drawsTextLikeTheOutlineAtEverySize(int size) throws Exception {
        ReferenceFont font = new ReferenceFont(ReferenceFont.INTER_REGULAR);
        double worst = 0;
        double sum = 0;
        int count = 0;
        for (char letter : "AQRSWgky&@%8\u00c5\u00e7\u0111\u1ec7".toCharArray()) {
            int glyph = font.file.getGlyphIndex(letter);
            DistanceField field = generator.generate(font.file.getOutline(glyph), font.file.getUnitsPerEm());
            double texels = EM / (double) size;
            int width = (int) (field.getWidth() / texels);
            int height = (int) (field.getHeight() / texels);
            int samples = 16;
            boolean[] exact = rasterize(font.outline(glyph), size * samples / (double) font.file.getUnitsPerEm(),
                    field.getLeft() / texels * samples, field.getBottom() / texels * samples,
                    width * samples, height * samples);
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    int filled = 0;
                    for (int y = row * samples; y < (row + 1) * samples; y++) {
                        for (int x = column * samples; x < (column + 1) * samples; x++) {
                            filled += exact[y * width * samples + x] ? 1 : 0;
                        }
                    }
                    double value = median(field, (column + 0.5) * texels, (row + 0.5) * texels);
                    double drawn = Math.max(0, Math.min(1, (value - 0.5) * RANGE / texels + 0.5));
                    double error = Math.abs(drawn - filled / (double) (samples * samples));
                    worst = Math.max(worst, error);
                    if (filled > 0 && filled < samples * samples) {
                        sum += error;
                        count++;
                    }
                }
            }
        }
        assertTrue(sum / count < 0.06, "the mean error of edge pixels is " + sum / count);
        // When a pixel is much smaller than a texel, single ones at the tips of corners may be lost.
        assertTrue(worst < 0.6 || size > 2 * EM, "the worst error is " + worst);
    }

    @Test
    void storesTheTrueDistanceInAlpha() {
        GlyphOutline square = new GlyphOutline();
        rectangle(square, 0, 0, 20, 20);
        DistanceField field = generator.generate(square, EM);
        // Diagonally away from the corner, only the plain distance is round.
        int column = 22 - field.getLeft();
        int row = 21 - field.getBottom();
        int at = (row * field.getWidth() + column) * 4;
        assertEquals(0.5 - Math.hypot(2.5, 1.5) / RANGE, value(field, at + 3), 0.003);
        assertEquals(0.5 - 2.5 / RANGE, Math.min(value(field, at), value(field, at + 1)), 0.003);
        int inside = ((2 - field.getBottom()) * field.getWidth() + 10 - field.getLeft()) * 4;
        assertEquals(0.5 + 2.5 / RANGE, value(field, inside + 3), 0.003);
    }

    @Test
    void leavesRoomForTheWholeRamp() {
        GlyphOutline shape = new GlyphOutline();
        shape.moveTo(0.3, 0.9);
        shape.quadTo(15, -9, 30.7, 7.1);
        shape.lineTo(11, 25.2);
        shape.close();
        DistanceField field = generator.generate(shape, EM);
        for (int i = 0; i < field.getWidth(); i++) {
            assertEquals(0, field.getPixels()[i * 4 + 3]);
            assertEquals(0, field.getPixels()[((field.getHeight() - 1) * field.getWidth() + i) * 4 + 3]);
        }
        for (int i = 0; i < field.getHeight(); i++) {
            assertEquals(0, field.getPixels()[i * field.getWidth() * 4 + 3]);
            assertEquals(0, field.getPixels()[((i + 1) * field.getWidth() - 1) * 4 + 3]);
        }
    }

    @Test
    void mergesOverlappingContours() {
        // A plus sign from two bars, in the same and in opposite directions.
        for (boolean opposite : new boolean[] {false, true}) {
            GlyphOutline plus = new GlyphOutline();
            rectangle(plus, 0, 12, 36, 24);
            if (opposite) {
                rectangle(plus, 24, 0, 12, 36);
            } else {
                rectangle(plus, 12, 0, 24, 36);
            }
            assertShape(plus, 1);
            DistanceField field = generator.generate(plus, EM);
            if (!opposite) {
                // The hidden sides of the bars must leave no trace in the middle.
                int middle = ((18 - field.getBottom()) * field.getWidth() + 18 - field.getLeft()) * 4;
                assertEquals(1, value(field, middle + 3), 0.003);
            }
        }
    }

    @Test
    void mergesContoursThatShareEdges() {
        GlyphOutline touching = new GlyphOutline();
        rectangle(touching, 0, 0, 10, 30);
        rectangle(touching, 10, 5, 25, 20);
        assertShape(touching, 1);

        GlyphOutline twice = new GlyphOutline();
        for (int i = 0; i < 2; i++) {
            twice.moveTo(0, 0);
            twice.quadTo(30, 0, 30, 30);
            twice.lineTo(0, 30);
            twice.close();
        }
        assertShape(twice, 1);
    }

    @Test
    void ignoresContoursInsideFilledAreas() {
        GlyphOutline nested = new GlyphOutline();
        rectangle(nested, 0, 0, 40, 40);
        rectangle(nested, 10, 10, 30, 30);
        assertShape(nested, 1);
        DistanceField field = generator.generate(nested, EM);
        int at = ((10 - field.getBottom()) * field.getWidth() + 20 - field.getLeft()) * 4;
        assertEquals(1, value(field, at + 3), 0.003);

        GlyphOutline ring = new GlyphOutline();
        rectangle(ring, 0, 0, 40, 40);
        rectangle(ring, 30, 10, 10, 30); // runs the other way: a hole
        assertShape(ring, 1);
    }

    @Test
    void drawsStarsAndLeaves() {
        // A star drawn in one stroke crosses itself, and has sharp tips.
        GlyphOutline star = new GlyphOutline();
        for (int i = 0; i < 5; i++) {
            double angle = Math.PI / 2 + i * Math.PI * 4 / 5;
            double x = 30 + 28 * Math.cos(angle);
            double y = 30 + 28 * Math.sin(angle);
            if (i == 0) {
                star.moveTo(x, y);
            } else {
                star.lineTo(x, y);
            }
        }
        star.close();
        assertShape(star, 3);

        GlyphOutline leaf = new GlyphOutline();
        leaf.moveTo(0, 0);
        leaf.cubicTo(10, 25, 30, 35, 45, 30);
        leaf.cubicTo(40, 10, 20, -5, 0, 0);
        leaf.close();
        assertShape(leaf, 2);

        GlyphOutline drop = new GlyphOutline();
        drop.moveTo(20, 45);
        drop.cubicTo(20, 30, 40, 20, 20, 5);
        drop.cubicTo(0, 20, 20, 30, 20, 45);
        drop.close();
        assertShape(drop, 3);
    }

    @Test
    void givesNothingForShapesWithoutArea() {
        assertNull(generator.generate(new GlyphOutline(), 1000));
        GlyphOutline line = new GlyphOutline();
        line.moveTo(0, 0);
        line.lineTo(500, 500);
        line.close();
        assertNull(generator.generate(line, 1000));
    }

    private static void rectangle(GlyphOutline outline, double x0, double y0, double x1, double y1) {
        outline.moveTo(x0, y0);
        outline.lineTo(x1, y0);
        outline.lineTo(x1, y1);
        outline.lineTo(x0, y1);
        outline.close();
    }

    /** Checks a shape whose units are texels. */
    private void assertShape(GlyphOutline outline, int largestSpot) {
        Path2D path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        double[] edge = new double[6];
        int next = 0;
        for (int contour = 0; contour < outline.getNumContours(); contour++) {
            outline.getEdge(next, edge);
            path.moveTo(edge[0], -edge[1]);
            for (; next < outline.getContourEnd(contour); next++) {
                outline.getEdge(next, edge);
                path.quadTo(edge[2], -edge[3], edge[4], -edge[5]);
            }
            path.closePath();
        }
        int spot = widestSpot(generator.generate(outline, EM), path, 1);
        assertTrue(spot <= largestSpot, "a wrong spot is " + spot + "/" + DETAIL + " texels wide");
    }

    /** Returns the width of the largest square of wrong pixels. */
    private static int widestSpot(DistanceField field, Shape shape, double scale) {
        int width = field.getWidth() * DETAIL;
        int height = field.getHeight() * DETAIL;
        boolean[] exact = rasterize(shape, scale * DETAIL, field.getLeft() * DETAIL, field.getBottom() * DETAIL,
                width, height);
        int widest = 0;
        int[] squares = new int[width];
        for (int row = 0; row < height; row++) {
            int diagonal = 0;
            for (int column = 0; column < width; column++) {
                int below = squares[column];
                double value = median(field, (column + 0.5) / DETAIL, (row + 0.5) / DETAIL);
                if (value > 0.5 != exact[row * width + column]) {
                    int before = column == 0 ? 0 : squares[column - 1];
                    squares[column] = 1 + Math.min(diagonal, Math.min(before, below));
                    widest = Math.max(widest, squares[column]);
                } else {
                    squares[column] = 0;
                }
                diagonal = below;
            }
        }
        return widest;
    }

    /** Draws a shape whose y axis points down into rows that run upwards. */
    private static boolean[] rasterize(Shape shape, double scale, double left, double bottom, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        Path2D path = new Path2D.Double(shape, new AffineTransform(scale, 0, 0, -scale, -left, -bottom));
        path.setWindingRule(Path2D.WIND_NON_ZERO);
        graphics.setColor(Color.WHITE);
        graphics.fill(path);
        graphics.dispose();
        byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        boolean[] filled = new boolean[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            filled[i] = pixels[i] != 0;
        }
        return filled;
    }

    private static double value(DistanceField field, int at) {
        return (field.getPixels()[at] & 0xff) / 255.0;
    }

    /** Samples the way a shader does: bilinear, then the median. */
    private static double median(DistanceField field, double x, double y) {
        double column = Math.max(0, Math.min(field.getWidth() - 1.001, x - 0.5));
        double row = Math.max(0, Math.min(field.getHeight() - 1.001, y - 0.5));
        int at = ((int) row * field.getWidth() + (int) column) * 4;
        double u = column - (int) column;
        double v = row - (int) row;
        double a = sample(field, at, u, v);
        double b = sample(field, at + 1, u, v);
        double c = sample(field, at + 2, u, v);
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }

    private static double sample(DistanceField field, int at, double u, double v) {
        int up = at + field.getWidth() * 4;
        return (value(field, at) * (1 - u) + value(field, at + 4) * u) * (1 - v)
                + (value(field, up) * (1 - u) + value(field, up + 4) * u) * v;
    }
}
