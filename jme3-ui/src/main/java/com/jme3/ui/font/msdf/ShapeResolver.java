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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Merges overlapping contours, so that only the real boundary of the filled
 * area is left. Font designers often build letters from overlapping strokes,
 * and distances to the hidden parts of those strokes would be wrong.
 *
 * <p>Sizes are in atlas texels.
 */
final class ShapeResolver {

    /** Points closer than this are the same. */
    private static final double SAME = 1e-4;
    /** How far to the side of an edge to look whether that side is filled. */
    private static final double SIDE = 1e-3;
    private static final int MAX_CROSSING_STEPS = 4000;

    private final List<Edge> edges;
    private final int[] contourEnds;
    private final double[][] splits;
    private final int[] numSplits;
    private final Edge.Closest closest = new Edge.Closest();
    private final double[] roots = new double[2];
    private boolean overlapping;
    private int steps;

    /**
     * Prepares to merge contours.
     *
     * @param edges the edges of all contours
     * @param contourEnds for each contour, the index after its last edge
     */
    ShapeResolver(List<Edge> edges, int[] contourEnds) {
        this.edges = edges;
        this.contourEnds = contourEnds;
        splits = new double[edges.size()][];
        numSplits = new int[edges.size()];
    }

    /**
     * Finds the boundary.
     *
     * @param fill tells which places the original contours fill
     * @return the contours of the boundary, with the filled area on the left
     */
    List<List<Edge>> resolve(FillTest fill) {
        for (int i = 0; i < edges.size(); i++) {
            for (int j = i + 1; j < edges.size(); j++) {
                if (edges.get(i).boundsOverlap(edges.get(j), SAME)) {
                    findContacts(i, j);
                }
            }
        }
        return overlapping ? link(findBoundary(fill)) : keepWholeContours(fill);
    }

    /** Without contacts, a contour is part of the boundary as a whole or not at all. */
    private List<List<Edge>> keepWholeContours(FillTest fill) {
        List<List<Edge>> contours = new ArrayList<>();
        int first = 0;
        for (int end : contourEnds) {
            Edge longest = null;
            double size = -1;
            for (Edge edge : edges.subList(first, end)) {
                double edgeSize = edge.maxX - edge.minX + edge.maxY - edge.minY;
                if (edgeSize > size) {
                    size = edgeSize;
                    longest = edge;
                }
            }
            int side = longest == null ? 0 : filledSide(longest, fill);
            if (side != 0) {
                List<Edge> contour = new ArrayList<>(edges.subList(first, end));
                if (side < 0) {
                    Collections.reverse(contour);
                    contour.replaceAll(Edge::reverse);
                }
                contours.add(contour);
            }
            first = end;
        }
        return contours;
    }

    /** Returns 1 if only the left side is filled, -1 if only the right side is, or 0. */
    private static int filledSide(Edge edge, FillTest fill) {
        double dirX = edge.directionX(0.5);
        double dirY = edge.directionY(0.5);
        double scale = SIDE / Math.hypot(dirX, dirY);
        double x = edge.xAt(0.5);
        double y = edge.yAt(0.5);
        boolean left = fill.isFilled(x - dirY * scale, y + dirX * scale);
        boolean right = fill.isFilled(x + dirY * scale, y - dirX * scale);
        return left == right ? 0 : left ? 1 : -1;
    }

    private void findContacts(int i, int j) {
        Edge a = edges.get(i);
        Edge b = edges.get(j);
        splitAt(i, a, b.x0, b.y0);
        splitAt(i, a, b.x2, b.y2);
        splitAt(j, b, a.x0, a.y0);
        splitAt(j, b, a.x2, a.y2);
        boolean sameWay = isSame(a.x0, a.y0, b.x0, b.y0) && isSame(a.x2, a.y2, b.x2, b.y2);
        boolean otherWay = isSame(a.x0, a.y0, b.x2, b.y2) && isSame(a.x2, a.y2, b.x0, b.y0);
        if ((sameWay || otherWay) && isSame(a.xAt(0.5), a.yAt(0.5), b.xAt(0.5), b.yAt(0.5))) {
            overlapping = true;
            return;
        }
        if (a.line && b.line) {
            crossLines(i, a, j, b);
        } else if (a.line) {
            crossLineAndQuad(i, a, j, b);
        } else if (b.line) {
            crossLineAndQuad(j, b, i, a);
        } else {
            steps = 0;
            crossQuads(i, a, 0, 1, j, b, 0, 1);
        }
    }

    private static boolean isSame(double ax, double ay, double bx, double by) {
        return Math.abs(ax - bx) < SAME && Math.abs(ay - by) < SAME;
    }

    /** Splits an edge where the end of another edge lies on it. */
    private void splitAt(int index, Edge edge, double x, double y) {
        if (edge.boundsDistanceSquared(x, y) > SAME * SAME
                || isSame(x, y, edge.x0, edge.y0) || isSame(x, y, edge.x2, edge.y2)) {
            return;
        }
        edge.findClosest(x, y, closest);
        if (closest.distance < SAME) {
            addSplit(index, edge, closest.t);
        }
    }

    private void addSplit(int index, Edge edge, double t) {
        if (t <= 0 || t >= 1) {
            return;
        }
        double x = edge.xAt(t);
        double y = edge.yAt(t);
        if (isSame(x, y, edge.x0, edge.y0) || isSame(x, y, edge.x2, edge.y2)) {
            return;
        }
        int count = numSplits[index];
        for (int i = 0; i < count; i++) {
            double other = splits[index][i];
            if (isSame(x, y, edge.xAt(other), edge.yAt(other))) {
                return;
            }
        }
        if (count == 0) {
            splits[index] = new double[4];
        } else if (count == splits[index].length) {
            splits[index] = Arrays.copyOf(splits[index], count * 2);
        }
        splits[index][count] = t;
        numSplits[index]++;
        overlapping = true;
    }

    private void crossLines(int i, Edge a, int j, Edge b) {
        double ax = a.x2 - a.x0;
        double ay = a.y2 - a.y0;
        double bx = b.x2 - b.x0;
        double by = b.y2 - b.y0;
        double cross = ax * by - ay * bx;
        if (Math.abs(cross) <= 1e-12 * (Math.abs(ax) + Math.abs(ay)) * (Math.abs(bx) + Math.abs(by))) {
            return;
        }
        double dx = b.x0 - a.x0;
        double dy = b.y0 - a.y0;
        double s = (dx * by - dy * bx) / cross;
        double t = (dx * ay - dy * ax) / cross;
        if (s >= 0 && s <= 1 && t >= 0 && t <= 1) {
            addSplit(i, a, s);
            addSplit(j, b, t);
        }
    }

    private void crossLineAndQuad(int lineIndex, Edge line, int quadIndex, Edge quad) {
        double dx = line.x2 - line.x0;
        double dy = line.y2 - line.y0;
        double length = dx * dx + dy * dy;
        if (length == 0) {
            return;
        }
        double c0 = dx * (quad.y0 - line.y0) - dy * (quad.x0 - line.x0);
        double c1 = dx * (quad.y1 - line.y0) - dy * (quad.x1 - line.x0);
        double c2 = dx * (quad.y2 - line.y0) - dy * (quad.x2 - line.x0);
        int count = Polynomials.solveQuadratic(c0 - 2 * c1 + c2, 2 * (c1 - c0), c0, roots);
        for (int k = 0; k < count; k++) {
            double t = roots[k];
            if (t >= 0 && t <= 1) {
                double s = ((quad.xAt(t) - line.x0) * dx + (quad.yAt(t) - line.y0) * dy) / length;
                if (s >= 0 && s <= 1) {
                    addSplit(lineIndex, line, s);
                    addSplit(quadIndex, quad, t);
                }
            }
        }
    }

    /** Halves both curves until the places where they can cross are tiny. */
    private void crossQuads(int i, Edge a, double a0, double a1, int j, Edge b, double b0, double b1) {
        if (!a.boundsOverlap(b, 0) || ++steps > MAX_CROSSING_STEPS) {
            return;
        }
        double sizeA = Math.max(a.maxX - a.minX, a.maxY - a.minY);
        double sizeB = Math.max(b.maxX - b.minX, b.maxY - b.minY);
        if (Math.max(sizeA, sizeB) < SAME / 4) {
            addSplit(i, edges.get(i), (a0 + a1) / 2);
            addSplit(j, edges.get(j), (b0 + b1) / 2);
        } else if (sizeA >= sizeB) {
            double mid = (a0 + a1) / 2;
            crossQuads(i, a.part(0, 0.5), a0, mid, j, b, b0, b1);
            crossQuads(i, a.part(0.5, 1), mid, a1, j, b, b0, b1);
        } else {
            double mid = (b0 + b1) / 2;
            crossQuads(i, a, a0, a1, j, b.part(0, 0.5), b0, mid);
            crossQuads(i, a, a0, a1, j, b.part(0.5, 1), mid, b1);
        }
    }

    /** Cuts all edges at their contacts and drops the parts that are not on the boundary. */
    private List<Edge> findBoundary(FillTest fill) {
        List<Edge> boundary = new ArrayList<>();
        for (int i = 0; i < edges.size(); i++) {
            Edge edge = edges.get(i);
            int count = numSplits[i];
            if (count > 0) {
                Arrays.sort(splits[i], 0, count);
            }
            double from = 0;
            for (int k = 0; k <= count; k++) {
                double to = k == count ? 1 : splits[i][k];
                Edge part = edge.part(from, to);
                from = to;
                int side = filledSide(part, fill);
                if (side != 0) {
                    Edge oriented = side > 0 ? part : part.reverse();
                    if (!contains(boundary, oriented)) {
                        boundary.add(oriented);
                    }
                }
            }
        }
        return boundary;
    }

    private static boolean contains(List<Edge> list, Edge edge) {
        for (Edge other : list) {
            if (isSame(edge.x0, edge.y0, other.x0, other.y0) && isSame(edge.x2, edge.y2, other.x2, other.y2)
                    && isSame(edge.xAt(0.5), edge.yAt(0.5), other.xAt(0.5), other.yAt(0.5))) {
                return true;
            }
        }
        return false;
    }

    /** Joins edges that follow each other. A gap leaves an open contour, which still has distances. */
    private static List<List<Edge>> link(List<Edge> boundary) {
        List<List<Edge>> contours = new ArrayList<>();
        boolean[] used = new boolean[boundary.size()];
        for (int start = 0; start < used.length; start++) {
            if (used[start]) {
                continue;
            }
            List<Edge> contour = new ArrayList<>();
            int next = start;
            while (next >= 0) {
                used[next] = true;
                contour.add(boundary.get(next));
                next = findNext(boundary, used, next);
            }
            // An open contour may have been entered halfway.
            int before = findPrevious(boundary, used, contour.get(0));
            while (before >= 0 && !isClosed(contour)) {
                used[before] = true;
                contour.add(0, boundary.get(before));
                before = findPrevious(boundary, used, contour.get(0));
            }
            contours.add(contour);
        }
        return contours;
    }

    static boolean isClosed(List<Edge> contour) {
        Edge first = contour.get(0);
        Edge last = contour.get(contour.size() - 1);
        return follows(first, last);
    }

    private static boolean follows(Edge next, Edge edge) {
        return Math.abs(next.x0 - edge.x2) < 4 * SAME && Math.abs(next.y0 - edge.y2) < 4 * SAME;
    }

    private static int findNext(List<Edge> boundary, boolean[] used, int from) {
        Edge edge = boundary.get(from);
        for (int i = 1; i < used.length; i++) {
            int candidate = (from + i) % used.length;
            if (!used[candidate] && follows(boundary.get(candidate), edge)) {
                return candidate;
            }
        }
        return -1;
    }

    private static int findPrevious(List<Edge> boundary, boolean[] used, Edge edge) {
        for (int i = 0; i < used.length; i++) {
            if (!used[i] && follows(edge, boundary.get(i))) {
                return i;
            }
        }
        return -1;
    }
}
