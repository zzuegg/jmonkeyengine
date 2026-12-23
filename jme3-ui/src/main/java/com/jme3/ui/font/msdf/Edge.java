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

/**
 * A straight line or a quadratic curve on the boundary of a shape.
 */
final class Edge {

    static final int RED = 1;
    static final int GREEN = 2;
    static final int BLUE = 4;
    static final int WHITE = 7;

    final double x0;
    final double y0;
    final double x1;
    final double y1;
    final double x2;
    final double y2;
    final boolean line;

    final double minX;
    final double minY;
    final double maxX;
    final double maxY;

    /** The channels that this edge shapes. */
    int color = WHITE;

    /** Half of the first derivative at the start. */
    private final double abX;
    private final double abY;
    /** Half of the second derivative. */
    private final double brX;
    private final double brY;

    private Edge(double x0, double y0, double x1, double y1, double x2, double y2, boolean line) {
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.line = line;
        abX = x1 - x0;
        abY = y1 - y0;
        brX = line ? 0 : x2 - x1 - abX;
        brY = line ? 0 : y2 - y1 - abY;

        double lowX = Math.min(x0, x2);
        double lowY = Math.min(y0, y2);
        double highX = Math.max(x0, x2);
        double highY = Math.max(y0, y2);
        double turnX = turn(abX, brX);
        if (turnX > 0) {
            lowX = Math.min(lowX, xAt(turnX));
            highX = Math.max(highX, xAt(turnX));
        }
        double turnY = getTurnY();
        if (turnY > 0) {
            lowY = Math.min(lowY, yAt(turnY));
            highY = Math.max(highY, yAt(turnY));
        }
        minX = lowX;
        minY = lowY;
        maxX = highX;
        maxY = highY;
    }

    static Edge line(double x0, double y0, double x2, double y2) {
        return new Edge(x0, y0, (x0 + x2) / 2, (y0 + y2) / 2, x2, y2, true);
    }

    static Edge quad(double x0, double y0, double x1, double y1, double x2, double y2) {
        return new Edge(x0, y0, x1, y1, x2, y2, false);
    }

    private static double turn(double ab, double br) {
        double t = br == 0 ? -1 : -ab / br;
        return t > 0 && t < 1 ? t : -1;
    }

    /** Returns where the curve turns from up to down or back, or -1. */
    double getTurnY() {
        return turn(abY, brY);
    }

    double xAt(double t) {
        return x0 + t * (2 * abX + t * brX);
    }

    double yAt(double t) {
        return y0 + t * (2 * abY + t * brY);
    }

    /** The x direction of travel; not normalized. */
    double directionX(double t) {
        double x = abX + t * brX;
        double y = abY + t * brY;
        return x == 0 && y == 0 ? x2 - x0 : x;
    }

    /** The y direction of travel; not normalized. */
    double directionY(double t) {
        double x = abX + t * brX;
        double y = abY + t * brY;
        return x == 0 && y == 0 ? y2 - y0 : y;
    }

    Edge reverse() {
        return new Edge(x2, y2, x1, y1, x0, y0, line);
    }

    /** Returns the part between two parameters. */
    Edge part(double from, double to) {
        if (from == 0 && to == 1) {
            return this;
        }
        double startX = from == 0 ? x0 : xAt(from);
        double startY = from == 0 ? y0 : yAt(from);
        double endX = to == 1 ? x2 : xAt(to);
        double endY = to == 1 ? y2 : yAt(to);
        if (line) {
            return line(startX, startY, endX, endY);
        }
        return quad(startX, startY,
                xAt(from) + (to - from) * (abX + from * brX),
                yAt(from) + (to - from) * (abY + from * brY), endX, endY);
    }

    /** Returns the squared distance from a point to the bounding box. */
    double boundsDistanceSquared(double x, double y) {
        double dx = Math.max(0, Math.max(minX - x, x - maxX));
        double dy = Math.max(0, Math.max(minY - y, y - maxY));
        return dx * dx + dy * dy;
    }

    boolean boundsOverlap(Edge other, double margin) {
        return minX <= other.maxX + margin && other.minX <= maxX + margin
                && minY <= other.maxY + margin && other.minY <= maxY + margin;
    }

    /**
     * Finds the closest point.
     *
     * @param x the x coordinate to measure from
     * @param y the y coordinate to measure from
     * @param store receives the closest place
     */
    void findClosest(double x, double y, Closest store) {
        double qaX = x0 - x;
        double qaY = y0 - y;
        double bestT = 0;
        double best = qaX * qaX + qaY * qaY;
        double endX = x2 - x;
        double endY = y2 - y;
        double endDistance = endX * endX + endY * endY;
        if (endDistance < best) {
            best = endDistance;
            bestT = 1;
        }
        if (line) {
            double length = 4 * (abX * abX + abY * abY);
            double t = length == 0 ? 0 : -2 * (qaX * abX + qaY * abY) / length;
            if (t > 0 && t < 1) {
                double cross = 2 * (abX * qaY - abY * qaX);
                best = Math.min(best, cross * cross / length);
                bestT = t;
            }
        } else {
            double[] roots = store.roots;
            int count = Polynomials.solveCubic(brX * brX + brY * brY, 3 * (abX * brX + abY * brY),
                    2 * (abX * abX + abY * abY) + qaX * brX + qaY * brY, qaX * abX + qaY * abY, roots);
            for (int i = 0; i < count; i++) {
                double t = roots[i];
                if (t > 0 && t < 1) {
                    double dx = qaX + t * (2 * abX + t * brX);
                    double dy = qaY + t * (2 * abY + t * brY);
                    double distance = dx * dx + dy * dy;
                    if (distance < best) {
                        best = distance;
                        bestT = t;
                    }
                }
            }
        }
        store.t = bestT;
        store.distance = Math.sqrt(best);
        // At an end, tells how much the point lies ahead rather than to the side.
        store.alignment = 0;
        double dirX = directionX(bestT);
        double dirY = directionY(bestT);
        double toX = x - xAt(bestT);
        double toY = y - yAt(bestT);
        store.left = dirX * toY - dirY * toX > 0;
        if ((bestT == 0 || bestT == 1) && best > 0) {
            store.alignment = Math.abs(dirX * toX + dirY * toY)
                    / (Math.sqrt(dirX * dirX + dirY * dirY) * store.distance);
        }
    }

    /** The place on an edge that is closest to some point. */
    static final class Closest {

        private final double[] roots = new double[3];
        double t;
        double distance;
        double alignment;
        /** Whether the point is on the left of the direction of travel. */
        boolean left;
    }
}
