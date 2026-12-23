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

import java.util.List;

/**
 * Measures the distance of every texel to a shape, and removes the places where
 * interpolating the channels would draw something that is not in the shape.
 */
final class FieldBuilder {

    /** The number of places to check between two texels. */
    private static final int CHECKS = 4;
    /** How far off, in texels, the drawn boundary may be before a texel is corrected. */
    private static final double MAX_ERROR = 0.15;
    private static final int MAX_PASSES = 4;

    private final Edge[] edges;
    private final FillTest fill;
    private final double range;
    private final int left;
    private final int bottom;
    private final int width;
    private final int height;
    /** Four values for each texel, 0.5 at the boundary. */
    private final float[] field;
    private final Edge.Closest closest = new Edge.Closest();
    private final float[] saved = new float[16];
    /** Signed distances inside the cells that needed a closer look. */
    private float[][] exactCells;

    FieldBuilder(List<Edge> edges, FillTest fill, double range, int left, int bottom, int width, int height) {
        this.edges = edges.toArray(new Edge[0]);
        this.fill = fill;
        this.range = range;
        this.left = left;
        this.bottom = bottom;
        this.width = width;
        this.height = height;
        field = new float[width * height * 4];
    }

    byte[] build() {
        measure();
        correct();
        byte[] pixels = new byte[field.length];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (byte) (field[i] * 255 + 0.5f);
        }
        return pixels;
    }

    private float encode(double distance) {
        return (float) Math.max(0, Math.min(1, distance / range + 0.5));
    }

    private void measure() {
        boolean[] filled = new boolean[width];
        double[] best = new double[3];
        double[] alignment = new double[3];
        double[] signed = new double[3];
        int nearest = 0;
        for (int row = 0; row < height; row++) {
            double y = bottom + row + 0.5;
            fill.fillRow(left + 0.5, y, filled);
            for (int column = 0; column < width; column++) {
                double x = left + column + 0.5;
                for (int channel = 0; channel < 3; channel++) {
                    best[channel] = Double.POSITIVE_INFINITY;
                    alignment[channel] = 0;
                }
                // Starting from the edge that was nearest to the last texel rules out most others.
                double smallest = Double.POSITIVE_INFINITY;
                int start = nearest;
                for (int i = 0; i < edges.length; i++) {
                    int index = i + start < edges.length ? i + start : i + start - edges.length;
                    Edge edge = edges[index];
                    double needed = smallest;
                    for (int channel = 0; channel < 3; channel++) {
                        if ((edge.color >> channel & 1) != 0) {
                            needed = Math.max(needed, best[channel]);
                        }
                    }
                    double limit = needed + 1e-6;
                    if (edge.boundsDistanceSquared(x, y) > limit * limit) {
                        continue;
                    }
                    edge.findClosest(x, y, closest);
                    if (closest.distance < smallest) {
                        smallest = closest.distance;
                        nearest = index;
                    }
                    double extended = Double.NaN;
                    for (int channel = 0; channel < 3; channel++) {
                        if ((edge.color >> channel & 1) != 0 && isCloser(best[channel], alignment[channel])) {
                            if (Double.isNaN(extended)) {
                                extended = extendedDistance(edge, x, y);
                            }
                            best[channel] = closest.distance;
                            alignment[channel] = closest.alignment;
                            signed[channel] = extended;
                        }
                    }
                }
                boolean inside = filled[column];
                int at = (row * width + column) * 4;
                field[at + 3] = encode(inside ? smallest : -smallest);
                if (median(signed[0], signed[1], signed[2]) > 0 != inside) {
                    flatten(at);
                } else {
                    for (int channel = 0; channel < 3; channel++) {
                        field[at + channel] = encode(signed[channel]);
                    }
                }
            }
        }
    }

    /** At a corner two edges are equally close. The one whose side faces the point decides. */
    private boolean isCloser(double best, double alignment) {
        double difference = closest.distance - best;
        return difference < -1e-9 || difference <= 1e-9 && closest.alignment < alignment;
    }

    /** Returns the signed distance to the edge, continued straight beyond its ends. */
    private double extendedDistance(Edge edge, double x, double y) {
        double distance = closest.distance;
        if (closest.t == 0 || closest.t == 1) {
            double dirX = edge.directionX(closest.t);
            double dirY = edge.directionY(closest.t);
            double toX = x - (closest.t == 0 ? edge.x0 : edge.x2);
            double toY = y - (closest.t == 0 ? edge.y0 : edge.y2);
            double ahead = dirX * toX + dirY * toY;
            if (closest.t == 0 ? ahead < 0 : ahead > 0) {
                distance = Math.abs(dirX * toY - dirY * toX) / Math.hypot(dirX, dirY);
            }
        }
        return closest.left ? distance : -distance;
    }

    /** Falls back to the plain distance, which is never wrong but rounds corners. */
    private void flatten(int at) {
        field[at] = field[at + 3];
        field[at + 1] = field[at + 3];
        field[at + 2] = field[at + 3];
    }

    private void correct() {
        // Changing a texel changes the cells around it, so look again until all is well.
        boolean changed = true;
        for (int pass = 0; changed && pass < MAX_PASSES; pass++) {
            changed = false;
            for (int row = 0; row < height - 1; row++) {
                for (int column = 0; column < width - 1; column++) {
                    int at = (row * width + column) * 4;
                    if (canBeWrong(at) && isWrong(at, column, row)) {
                        changed |= repair(at, column, row);
                    }
                }
            }
        }
    }

    /**
     * Tries to make the channels of one or all corners of a cell equal, and keeps
     * what draws the surroundings best. Equal channels can not go wrong between
     * texels, but they round corners, so this must change as little as possible.
     */
    private boolean repair(int at, int column, int row) {
        double before = errorAround(column, row);
        double least = before;
        int choice = 0;
        for (int option = 1; option <= 30; option++) {
            int corners = option > 15 ? option - 15 : option;
            if (Integer.bitCount(corners) == 3) {
                continue;
            }
            equalize(at, corners, option > 15);
            double error = errorAround(column, row);
            restore(at);
            if (error < least * 0.95) {
                least = error;
                choice = option;
            }
        }
        if (choice == 0) {
            return false;
        }
        equalize(at, choice > 15 ? choice - 15 : choice, choice > 15);
        return true;
    }

    /** Makes the channels of some corners equal, to their median or to the plain distance. */
    private void equalize(int at, int corners, boolean plain) {
        for (int corner = 0; corner < 4; corner++) {
            int texel = cornerOf(at, corner);
            System.arraycopy(field, texel, saved, corner * 4, 4);
            if ((corners >> corner & 1) != 0) {
                float value = plain ? field[texel + 3]
                        : (float) median(field[texel], field[texel + 1], field[texel + 2]);
                field[texel] = value;
                field[texel + 1] = value;
                field[texel + 2] = value;
            }
        }
    }

    private void restore(int at) {
        for (int corner = 0; corner < 4; corner++) {
            System.arraycopy(saved, corner * 4, field, cornerOf(at, corner), 4);
        }
    }

    private int cornerOf(int at, int corner) {
        return at + (corner & 1) * 4 + (corner >> 1) * width * 4;
    }

    /** Sums up how wrong a cell and its eight neighbors are. */
    private double errorAround(int column, int row) {
        double sum = 0;
        for (int y = Math.max(0, row - 1); y <= Math.min(height - 2, row + 1); y++) {
            for (int x = Math.max(0, column - 1); x <= Math.min(width - 2, column + 1); x++) {
                int at = (y * width + x) * 4;
                float[] exact = exactDistances(x, y);
                int next = 0;
                for (int i = 0; i <= CHECKS; i++) {
                    for (int j = 0; j <= CHECKS; j++) {
                        float distance = exact[next++];
                        if (isDrawn(at, j / (float) CHECKS, i / (float) CHECKS) != distance > 0) {
                            sum += distance * distance;
                        }
                    }
                }
            }
        }
        return sum;
    }

    private float[] exactDistances(int column, int row) {
        int cell = row * width + column;
        if (exactCells == null) {
            exactCells = new float[width * height][];
        }
        if (exactCells[cell] == null) {
            float[] exact = new float[(CHECKS + 1) * (CHECKS + 1)];
            int next = 0;
            for (int i = 0; i <= CHECKS; i++) {
                for (int j = 0; j <= CHECKS; j++) {
                    double x = left + column + 0.5 + j / (double) CHECKS;
                    double y = bottom + row + 0.5 + i / (double) CHECKS;
                    exact[next++] = (float) (fill.isFilled(x, y) ? distance(x, y) : -distance(x, y));
                }
            }
            exactCells[cell] = exact;
        }
        return exactCells[cell];
    }

    private boolean isDrawn(int at, float u, float v) {
        return median(sample(at, u, v), sample(at + 1, u, v), sample(at + 2, u, v)) > 0.5;
    }

    /** Tells whether the channels of a cell differ, and any of them crosses the boundary. */
    private boolean canBeWrong(int at) {
        int up = at + width * 4;
        boolean crosses = false;
        boolean flat = true;
        for (int channel = 0; channel < 3; channel++) {
            int i = at + channel;
            int j = up + channel;
            boolean first = field[i] > 0.5f;
            crosses |= first != field[i + 4] > 0.5f || first != field[j] > 0.5f || first != field[j + 4] > 0.5f;
        }
        for (int corner = 0; corner < 4 && flat; corner++) {
            int i = (corner < 2 ? at : up) + (corner & 1) * 4;
            flat = field[i] == field[i + 3] && field[i + 1] == field[i + 3] && field[i + 2] == field[i + 3];
        }
        return crosses && !flat;
    }

    private boolean isWrong(int at, int column, int row) {
        for (int i = 0; i <= CHECKS; i++) {
            float v = i / (float) CHECKS;
            for (int j = 0; j <= CHECKS; j++) {
                float u = j / (float) CHECKS;
                boolean drawn = isDrawn(at, u, v);
                boolean plain = sample(at + 3, u, v) > 0.5f;
                if (drawn != plain) {
                    // Near sharp corners the channels are right and the plain distance is wrong.
                    double x = left + column + 0.5 + u;
                    double y = bottom + row + 0.5 + v;
                    if (fill.isFilled(x, y) == plain && distance(x, y) > MAX_ERROR) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private float sample(int at, float u, float v) {
        int up = at + width * 4;
        float low = field[at] + u * (field[at + 4] - field[at]);
        float high = field[up] + u * (field[up + 4] - field[up]);
        return low + v * (high - low);
    }

    private double distance(double x, double y) {
        double smallest = Double.POSITIVE_INFINITY;
        for (Edge edge : edges) {
            if (edge.boundsDistanceSquared(x, y) < smallest * smallest) {
                edge.findClosest(x, y, closest);
                smallest = Math.min(smallest, closest.distance);
            }
        }
        return smallest;
    }

    private static double median(double a, double b, double c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }
}
