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

import java.util.ArrayList;
import java.util.List;

/**
 * Gives the edges on the two sides of each corner different pairs of color
 * channels. The median of the channels then keeps the corner sharp, where a
 * single distance would round it.
 */
final class EdgeColoring {

    private static final int CYAN = Edge.GREEN | Edge.BLUE;
    private static final int MAGENTA = Edge.RED | Edge.BLUE;
    private static final int YELLOW = Edge.RED | Edge.GREEN;

    /** The sine of the smallest bend that counts as a corner, about 8 degrees. */
    private static final double CORNER_SINE = 0.14;

    /** The length in texels below which the edges between two corners only count for alpha. */
    private static final double TINY = 1;

    private EdgeColoring() {
    }

    static void apply(List<List<Edge>> contours) {
        for (int i = 0; i < contours.size(); i++) {
            contours.set(i, colorContour(contours.get(i)));
        }
    }

    private static List<Edge> colorContour(List<Edge> contour) {
        int size = contour.size();
        List<Integer> corners = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            boolean gap = i == 0 && !ShapeResolver.isClosed(contour);
            if (gap || isCorner(contour.get((i + size - 1) % size), contour.get(i))) {
                corners.add(i);
            }
        }
        if (corners.isEmpty()) {
            return contour; // smooth all around: every channel holds the same distance
        }
        if (corners.size() == 1) {
            return colorTeardrop(contour, corners.get(0));
        }
        boolean[] tiny = findTinyRuns(contour, corners);
        int runs = 0;
        for (boolean ignored : tiny) {
            runs += ignored ? 0 : 1;
        }
        if (runs < 2) {
            return contour; // too small to show corners
        }
        // Neighbors always share one channel, and the last run must differ from the first too.
        int run = 0;
        for (int corner = 0; corner < tiny.length; corner++) {
            int color = 0;
            if (!tiny[corner]) {
                color = run == runs - 1 && runs % 2 == 1 ? YELLOW : run % 2 == 0 ? CYAN : MAGENTA;
                run++;
            }
            for (int i = corners.get(corner); i < runEnd(contour, corners, corner); i++) {
                contour.get(i % size).color = color;
            }
        }
        return contour;
    }

    private static int runEnd(List<Edge> contour, List<Integer> corners, int corner) {
        return corner + 1 < corners.size() ? corners.get(corner + 1) : corners.get(0) + contour.size();
    }

    /**
     * Finds the runs that are too short to see, such as the cut-off tip of an
     * accent. If one got a color of its own, the long edges on both sides of it
     * could share a color, and the corner that they seem to form would be lost.
     */
    private static boolean[] findTinyRuns(List<Edge> contour, List<Integer> corners) {
        boolean[] tiny = new boolean[corners.size()];
        for (int corner = 0; corner < tiny.length; corner++) {
            double length = 0;
            for (int i = corners.get(corner); i < runEnd(contour, corners, corner); i++) {
                Edge edge = contour.get(i % contour.size());
                length += Math.hypot(edge.x2 - edge.x0, edge.y2 - edge.y0);
            }
            tiny[corner] = length < TINY;
        }
        return tiny;
    }

    /** A contour with one corner changes its color twice more along its smooth part. */
    private static List<Edge> colorTeardrop(List<Edge> contour, int corner) {
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i < contour.size(); i++) {
            Edge edge = contour.get((corner + i) % contour.size());
            if (contour.size() >= 3) {
                edges.add(edge);
            } else {
                edges.add(edge.part(0, 1.0 / 3));
                edges.add(edge.part(1.0 / 3, 2.0 / 3));
                edges.add(edge.part(2.0 / 3, 1));
            }
        }
        int last = edges.size() - 1;
        for (int i = 0; i <= last; i++) {
            int third = (int) (3 + 2.875 * i / last - 1.4375 + 0.5) - 3;
            edges.get(i).color = third < 0 ? CYAN : third == 0 ? Edge.WHITE : MAGENTA;
        }
        return edges;
    }

    private static boolean isCorner(Edge before, Edge after) {
        double ax = before.directionX(1);
        double ay = before.directionY(1);
        double bx = after.directionX(0);
        double by = after.directionY(0);
        double length = Math.hypot(ax, ay) * Math.hypot(bx, by);
        return ax * bx + ay * by <= 0 || Math.abs(ax * by - ay * bx) > CORNER_SINE * length;
    }
}
