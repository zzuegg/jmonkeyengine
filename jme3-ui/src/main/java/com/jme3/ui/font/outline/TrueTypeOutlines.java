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
package com.jme3.ui.font.outline;

import java.util.Arrays;

/**
 * Reads glyph shapes from the glyf and loca tables.
 */
final class TrueTypeOutlines {

    private static final int MAX_DEPTH = 8;
    /** Stops files that nest composites to grow without bound. */
    private static final int MAX_POINTS = 1 << 16;

    private static final int ON_CURVE = 0x01;
    private static final int X_SHORT = 0x02;
    private static final int Y_SHORT = 0x04;
    private static final int REPEAT = 0x08;
    private static final int X_SAME = 0x10;
    private static final int Y_SAME = 0x20;

    private static final int ARGS_ARE_WORDS = 0x0001;
    private static final int ARGS_ARE_XY = 0x0002;
    private static final int HAS_SCALE = 0x0008;
    private static final int MORE_COMPONENTS = 0x0020;
    private static final int HAS_XY_SCALE = 0x0040;
    private static final int HAS_MATRIX = 0x0080;
    private static final int SCALED_OFFSET = 0x0800;

    private final FontData data;
    private final int glyf;
    private final int loca;
    private final boolean longOffsets;
    private final int numGlyphs;

    TrueTypeOutlines(FontData data, int glyf, int loca, boolean longOffsets, int numGlyphs) {
        this.data = data;
        this.glyf = glyf;
        this.loca = loca;
        this.longOffsets = longOffsets;
        this.numGlyphs = numGlyphs;
    }

    /**
     * Reads a glyph.
     *
     * @param glyph the glyph index
     * @param leftSideBearing where the metrics want the left edge
     * @return the outline in font units
     */
    GlyphOutline read(int glyph, int leftSideBearing) {
        GlyphOutline outline = new GlyphOutline();
        int at = locate(glyph);
        if (at < 0) {
            return outline;
        }
        Points points = new Points();
        read(glyph, points, 0);
        points.emit(outline, leftSideBearing - data.s16(at + 2));
        return outline;
    }

    /** Returns where the glyph starts, or -1 if it is empty. */
    private int locate(int glyph) {
        if (glyph < 0 || glyph >= numGlyphs) {
            return -1;
        }
        int start;
        int end;
        if (longOffsets) {
            start = data.offset32(loca + glyph * 4);
            end = data.offset32(loca + glyph * 4 + 4);
        } else {
            start = data.u16(loca + glyph * 2) * 2;
            end = data.u16(loca + glyph * 2 + 2) * 2;
        }
        return end <= start ? -1 : glyf + start;
    }

    private void read(int glyph, Points points, int depth) {
        int at = locate(glyph);
        if (at < 0 || depth > MAX_DEPTH || points.count > MAX_POINTS) {
            return;
        }
        int numContours = data.s16(at);
        if (numContours >= 0) {
            readSimple(at + 10, numContours, points);
        } else {
            readComposite(at + 10, points, depth);
        }
    }

    private void readSimple(int start, int numContours, Points points) {
        if (numContours == 0) {
            return;
        }
        int at = start;
        int first = points.count;
        for (int i = 0; i < numContours; i++) {
            points.addContourEnd(first + data.u16(at) + 1);
            at += 2;
        }
        int count = data.u16(at - 2) + 1;
        at += 2 + data.u16(at);
        points.reserve(count);

        byte[] flags = new byte[count];
        for (int i = 0; i < count; i++) {
            byte flag = (byte) data.u8(at++);
            flags[i] = flag;
            if ((flag & REPEAT) != 0) {
                int repeats = data.u8(at++);
                while (repeats-- > 0 && i + 1 < count) {
                    flags[++i] = flag;
                }
            }
        }
        at = readCoordinates(at, flags, X_SHORT, X_SAME, points.x, first);
        readCoordinates(at, flags, Y_SHORT, Y_SAME, points.y, first);
        for (int i = 0; i < count; i++) {
            points.onCurve[first + i] = (flags[i] & ON_CURVE) != 0;
        }
        points.count += count;
    }

    private int readCoordinates(int start, byte[] flags, int shortBit, int sameBit, double[] store, int first) {
        int at = start;
        int value = 0;
        for (int i = 0; i < flags.length; i++) {
            boolean same = (flags[i] & sameBit) != 0;
            if ((flags[i] & shortBit) != 0) {
                int delta = data.u8(at++);
                value += same ? delta : -delta;
            } else if (!same) {
                value += data.s16(at);
                at += 2;
            }
            store[first + i] = value;
        }
        return at;
    }

    private void readComposite(int start, Points points, int depth) {
        int at = start;
        int base = points.count;
        int flags;
        do {
            flags = data.u16(at);
            final int component = data.u16(at + 2);
            at += 4;
            int arg1;
            int arg2;
            boolean offsets = (flags & ARGS_ARE_XY) != 0;
            if ((flags & ARGS_ARE_WORDS) != 0) {
                arg1 = offsets ? data.s16(at) : data.u16(at);
                arg2 = offsets ? data.s16(at + 2) : data.u16(at + 2);
                at += 4;
            } else {
                arg1 = offsets ? data.s8(at) : data.u8(at);
                arg2 = offsets ? data.s8(at + 1) : data.u8(at + 1);
                at += 2;
            }
            double xx = 1;
            double xy = 0;
            double yx = 0;
            double yy = 1;
            if ((flags & HAS_SCALE) != 0) {
                xx = fixed(at);
                yy = xx;
                at += 2;
            } else if ((flags & HAS_XY_SCALE) != 0) {
                xx = fixed(at);
                yy = fixed(at + 2);
                at += 4;
            } else if ((flags & HAS_MATRIX) != 0) {
                xx = fixed(at);
                xy = fixed(at + 2);
                yx = fixed(at + 4);
                yy = fixed(at + 6);
                at += 8;
            }

            int first = points.count;
            read(component, points, depth + 1);
            points.transform(first, xx, xy, yx, yy);
            double dx;
            double dy;
            if (offsets) {
                dx = arg1;
                dy = arg2;
                if ((flags & SCALED_OFFSET) != 0) {
                    dx *= Math.hypot(xx, xy);
                    dy *= Math.hypot(yx, yy);
                }
            } else if (base + arg1 < first && first + arg2 < points.count) {
                // The two arguments are points that must coincide.
                dx = points.x[base + arg1] - points.x[first + arg2];
                dy = points.y[base + arg1] - points.y[first + arg2];
            } else {
                dx = 0;
                dy = 0;
            }
            points.translate(first, dx, dy);
        } while ((flags & MORE_COMPONENTS) != 0 && points.count <= MAX_POINTS);
    }

    private double fixed(int at) {
        return data.s16(at) / 16384.0;
    }

    /** The points of a glyph under construction. */
    private static final class Points {

        private double[] x = new double[64];
        private double[] y = new double[64];
        private boolean[] onCurve = new boolean[64];
        private int count;
        private int[] contourEnds = new int[8];
        private int numContours;

        void reserve(int more) {
            if (count + more > x.length) {
                int size = Math.max(count + more, x.length * 2);
                x = Arrays.copyOf(x, size);
                y = Arrays.copyOf(y, size);
                onCurve = Arrays.copyOf(onCurve, size);
            }
        }

        void addContourEnd(int end) {
            if (numContours == contourEnds.length) {
                contourEnds = Arrays.copyOf(contourEnds, numContours * 2);
            }
            contourEnds[numContours++] = end;
        }

        void transform(int first, double xx, double xy, double yx, double yy) {
            for (int i = first; i < count; i++) {
                double oldX = x[i];
                x[i] = xx * oldX + yx * y[i];
                y[i] = xy * oldX + yy * y[i];
            }
        }

        void translate(int first, double dx, double dy) {
            for (int i = first; i < count; i++) {
                x[i] += dx;
                y[i] += dy;
            }
        }

        void emit(GlyphOutline outline, double dx) {
            translate(0, dx, 0);
            int first = 0;
            for (int contour = 0; contour < numContours; contour++) {
                int end = Math.min(contourEnds[contour], count);
                if (end - first >= 2) {
                    emitContour(outline, first, end - first);
                }
                first = Math.max(first, end);
            }
        }

        private void emitContour(GlyphOutline outline, int first, int size) {
            int last = first + size - 1;
            // Start on the curve; between two control points there is one halfway.
            int begin = 0;
            if (onCurve[first]) {
                outline.moveTo(x[first], y[first]);
                begin = 1;
            } else if (onCurve[last]) {
                outline.moveTo(x[last], y[last]);
            } else {
                outline.moveTo((x[first] + x[last]) / 2, (y[first] + y[last]) / 2);
            }
            boolean pending = false;
            double cx = 0;
            double cy = 0;
            for (int i = begin; i <= size; i++) {
                int at = first + i % size;
                if (onCurve[at]) {
                    if (pending) {
                        outline.quadTo(cx, cy, x[at], y[at]);
                    } else {
                        outline.lineTo(x[at], y[at]);
                    }
                    pending = false;
                } else {
                    if (pending) {
                        outline.quadTo(cx, cy, (cx + x[at]) / 2, (cy + y[at]) / 2);
                    }
                    if (i == size) {
                        break;
                    }
                    pending = true;
                    cx = x[at];
                    cy = y[at];
                }
            }
            outline.close();
        }
    }
}
