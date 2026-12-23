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
 * The shape of a glyph: closed contours made of straight lines and quadratic
 * curves, filled with the nonzero winding rule. Contours may overlap and may
 * run in either direction. The y axis points up.
 */
public final class GlyphOutline {

    /**
     * How far, relative to its size, a cubic curve may move when it is replaced
     * by quadratic curves.
     */
    private static final double CUBIC_TOLERANCE = 1.0 / 8192;
    private static final int MAX_CUBIC_PIECES = 16;

    /** Six values for each edge: start, control point and end. */
    private double[] edges = new double[96];
    private int numEdges;
    private int[] contourEnds = new int[4];
    private int numContours;
    private double startX;
    private double startY;
    private double penX;
    private double penY;

    /**
     * Creates an outline without contours.
     */
    public GlyphOutline() {
    }

    /**
     * Starts a contour, after closing the one before it.
     *
     * @param x the x coordinate of the first point
     * @param y the y coordinate of the first point
     */
    public void moveTo(double x, double y) {
        close();
        startX = x;
        startY = y;
        penX = x;
        penY = y;
    }

    /**
     * Adds a straight line from the current point.
     *
     * @param x the x coordinate of the end
     * @param y the y coordinate of the end
     */
    public void lineTo(double x, double y) {
        addEdge((penX + x) / 2, (penY + y) / 2, x, y);
    }

    /**
     * Adds a quadratic curve from the current point.
     *
     * @param cx the x coordinate of the control point
     * @param cy the y coordinate of the control point
     * @param x the x coordinate of the end
     * @param y the y coordinate of the end
     */
    public void quadTo(double cx, double cy, double x, double y) {
        double cross = (cx - penX) * (y - penY) - (cy - penY) * (x - penX);
        double chord = Math.abs(x - penX) + Math.abs(y - penY);
        double dot1 = (cx - penX) * (x - penX) + (cy - penY) * (y - penY);
        double dot2 = (x - cx) * (x - penX) + (y - cy) * (y - penY);
        if (Math.abs(cross) <= 1e-9 * chord * chord && dot1 >= 0 && dot2 >= 0) {
            lineTo(x, y);
        } else {
            addEdge(cx, cy, x, y);
        }
    }

    /**
     * Adds a cubic curve from the current point. It is stored as a chain of
     * quadratic curves with the same tangents.
     *
     * @param c1x the x coordinate of the first control point
     * @param c1y the y coordinate of the first control point
     * @param c2x the x coordinate of the second control point
     * @param c2y the y coordinate of the second control point
     * @param x the x coordinate of the end
     * @param y the y coordinate of the end
     */
    public void cubicTo(double c1x, double c1y, double c2x, double c2y, double x, double y) {
        double x0 = penX;
        double y0 = penY;
        // The third difference bounds the distance to the best quadratic curve.
        double dx = x - 3 * c2x + 3 * c1x - x0;
        double dy = y - 3 * c2y + 3 * c1y - y0;
        double size = Math.max(Math.max(Math.abs(x - x0), Math.abs(y - y0)),
                Math.max(Math.abs(c2x - c1x), Math.abs(c2y - c1y)));
        if (size == 0) {
            return;
        }
        double error = Math.hypot(dx, dy) * Math.sqrt(3) / 36;
        int pieces = (int) Math.ceil(Math.cbrt(error / (size * CUBIC_TOLERANCE)));
        pieces = Math.max(1, Math.min(MAX_CUBIC_PIECES, pieces));
        double[] from = new double[4];
        double[] to = new double[4];
        cubicAt(x0, y0, c1x, c1y, c2x, c2y, x, y, 0, from);
        for (int i = 1; i <= pieces; i++) {
            cubicAt(x0, y0, c1x, c1y, c2x, c2y, x, y, i / (double) pieces, to);
            double endX = i == pieces ? x : to[0];
            double endY = i == pieces ? y : to[1];
            addTangentQuad(from[2], from[3], to[2], to[3], endX, endY);
            double[] swap = from;
            from = to;
            to = swap;
        }
    }

    /**
     * Adds a quadratic curve whose control point is where the end tangents
     * meet, or a line if they do not meet between the ends.
     */
    private void addTangentQuad(double t0x, double t0y, double t1x, double t1y, double x, double y) {
        double chordX = x - penX;
        double chordY = y - penY;
        double cross = t0x * t1y - t0y * t1x;
        double limit = 1e-6 * Math.hypot(t0x, t0y) * Math.hypot(t1x, t1y);
        if (Math.abs(cross) > limit) {
            double along = (chordX * t1y - chordY * t1x) / cross;
            double back = (t0x * chordY - t0y * chordX) / cross;
            if (along > 0 && back > 0) {
                quadTo(penX + along * t0x, penY + along * t0y, x, y);
                return;
            }
        }
        lineTo(x, y);
    }

    /** Stores the point and the direction of a cubic curve. */
    private static void cubicAt(double x0, double y0, double x1, double y1, double x2, double y2,
            double x3, double y3, double t, double[] store) {
        double s = 1 - t;
        store[0] = s * s * s * x0 + 3 * s * s * t * x1 + 3 * s * t * t * x2 + t * t * t * x3;
        store[1] = s * s * s * y0 + 3 * s * s * t * y1 + 3 * s * t * t * y2 + t * t * t * y3;
        store[2] = s * s * (x1 - x0) + 2 * s * t * (x2 - x1) + t * t * (x3 - x2);
        store[3] = s * s * (y1 - y0) + 2 * s * t * (y2 - y1) + t * t * (y3 - y2);
        if (Math.abs(store[2]) + Math.abs(store[3]) < 1e-9 * (Math.abs(x3 - x0) + Math.abs(y3 - y0))) {
            // A control point lies on its end point: the direction is that of the next one.
            store[2] = t < 0.5 ? x2 - x0 : x3 - x1;
            store[3] = t < 0.5 ? y2 - y0 : y3 - y1;
        }
    }

    /**
     * Closes the current contour with a straight line if needed. Does nothing
     * if no contour is open.
     */
    public void close() {
        int first = numContours == 0 ? 0 : contourEnds[numContours - 1];
        if (numEdges == first) {
            return;
        }
        if (penX != startX || penY != startY) {
            lineTo(startX, startY);
        }
        if (numContours == contourEnds.length) {
            contourEnds = Arrays.copyOf(contourEnds, numContours * 2);
        }
        contourEnds[numContours++] = numEdges;
    }

    private void addEdge(double cx, double cy, double x, double y) {
        if (x == penX && y == penY && cx == x && cy == y) {
            return;
        }
        int at = numEdges * 6;
        if (at == edges.length) {
            edges = Arrays.copyOf(edges, at * 2);
        }
        edges[at] = penX;
        edges[at + 1] = penY;
        edges[at + 2] = cx;
        edges[at + 3] = cy;
        edges[at + 4] = x;
        edges[at + 5] = y;
        numEdges++;
        penX = x;
        penY = y;
    }

    /**
     * Tells whether there is nothing to draw.
     *
     * @return true if there are no edges
     */
    public boolean isEmpty() {
        return numEdges == 0;
    }

    /**
     * Returns the number of contours.
     *
     * @return the count of closed contours
     */
    public int getNumContours() {
        return numContours;
    }

    /**
     * Returns the index after the last edge of a contour. The contour starts
     * where the one before it ends.
     *
     * @param contour the index of the contour
     * @return the edge index
     */
    public int getContourEnd(int contour) {
        return contourEnds[contour];
    }

    /**
     * Returns the number of edges in all contours.
     *
     * @return the count
     */
    public int getNumEdges() {
        return numEdges;
    }

    /**
     * Copies an edge. A straight line has its control point halfway.
     *
     * @param edge the index of the edge
     * @param store where to put start, control point and end, as x and y each
     */
    public void getEdge(int edge, double[] store) {
        System.arraycopy(edges, edge * 6, store, 0, 6);
    }
}
