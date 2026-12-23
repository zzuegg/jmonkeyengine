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

import java.util.Arrays;
import java.util.List;

/**
 * Tells how often the contours of a shape wind around a point. The shape is
 * filled where that number is not zero.
 */
final class FillTest {

    private final Edge[] edges;
    /** The range of each edge that this span covers, on which y only rises or only falls. */
    private final double[] from;
    private final double[] to;
    private final double[] low;
    private final double[] high;
    private final int[] direction;
    private final int count;
    private final double[] roots = new double[2];

    private double[] crossings = new double[16];
    private int[] crossingDirections = new int[16];
    private int numCrossings;

    FillTest(List<Edge> shape) {
        int size = shape.size() * 2;
        edges = new Edge[size];
        from = new double[size];
        to = new double[size];
        low = new double[size];
        high = new double[size];
        direction = new int[size];
        int spans = 0;
        for (Edge edge : shape) {
            double turn = edge.getTurnY();
            if (turn > 0) {
                spans = addSpan(spans, edge, 0, turn);
                spans = addSpan(spans, edge, turn, 1);
            } else {
                spans = addSpan(spans, edge, 0, 1);
            }
        }
        count = spans;
    }

    private int addSpan(int at, Edge edge, double start, double end) {
        double startY = start == 0 ? edge.y0 : edge.yAt(start);
        double endY = end == 1 ? edge.y2 : edge.yAt(end);
        if (startY == endY) {
            return at;
        }
        edges[at] = edge;
        from[at] = start;
        to[at] = end;
        low[at] = Math.min(startY, endY);
        high[at] = Math.max(startY, endY);
        direction[at] = endY > startY ? 1 : -1;
        return at + 1;
    }

    private double crossing(int span, double y) {
        Edge edge = edges[span];
        if (edge.line) {
            return edge.x0 + (y - edge.y0) / (edge.y2 - edge.y0) * (edge.x2 - edge.x0);
        }
        int found = Polynomials.solveQuadratic(edge.y2 - 2 * edge.y1 + edge.y0,
                2 * (edge.y1 - edge.y0), edge.y0 - y, roots);
        double t = from[span];
        double bestError = Double.POSITIVE_INFINITY;
        for (int i = 0; i < found; i++) {
            double clamped = Math.max(from[span], Math.min(to[span], roots[i]));
            double error = Math.abs(clamped - roots[i]);
            if (error < bestError) {
                bestError = error;
                t = clamped;
            }
        }
        return edge.xAt(t);
    }

    /** Returns how often the contours run counterclockwise around a point. */
    int getWinding(double x, double y) {
        int winding = 0;
        for (int i = 0; i < count; i++) {
            if (y >= low[i] && y < high[i]) {
                Edge edge = edges[i];
                if (edge.minX > x || edge.maxX > x && crossing(i, y) > x) {
                    winding += direction[i];
                }
            }
        }
        return winding;
    }

    boolean isFilled(double x, double y) {
        return getWinding(x, y) != 0;
    }

    /** Tests a row of points that are one unit apart. */
    void fillRow(double startX, double y, boolean[] store) {
        numCrossings = 0;
        for (int i = 0; i < count; i++) {
            if (y >= low[i] && y < high[i]) {
                insertCrossing(crossing(i, y), direction[i]);
            }
        }
        // A point has the crossings to its left behind it; closed contours sum to zero.
        int winding = 0;
        int next = 0;
        for (int i = 0; i < store.length; i++) {
            while (next < numCrossings && crossings[next] <= startX + i) {
                winding += crossingDirections[next++];
            }
            store[i] = winding != 0;
        }
    }

    private void insertCrossing(double x, int way) {
        if (numCrossings == crossings.length) {
            crossings = Arrays.copyOf(crossings, numCrossings * 2);
            crossingDirections = Arrays.copyOf(crossingDirections, numCrossings * 2);
        }
        int at = numCrossings++;
        while (at > 0 && crossings[at - 1] > x) {
            crossings[at] = crossings[at - 1];
            crossingDirections[at] = crossingDirections[at - 1];
            at--;
        }
        crossings[at] = x;
        crossingDirections[at] = way;
    }
}
