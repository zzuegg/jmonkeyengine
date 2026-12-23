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

import com.jme3.ui.font.outline.GlyphOutline;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws glyph outlines as multi-channel signed distance fields.
 *
 * <p>Generators have no state besides their settings, so threads can share
 * them.
 */
public final class DistanceFieldGenerator {

    /** The largest distance of any point from the origin, in texels. */
    private static final double MAX_REACH = 4096;

    private final double emSize;
    private final double range;

    /**
     * Creates a generator.
     *
     * @param emSize the number of texels per em
     * @param range the number of texels over which a channel goes from 0 to 1
     */
    public DistanceFieldGenerator(double emSize, double range) {
        this.emSize = emSize;
        this.range = range;
    }

    /**
     * Finds the size of a glyph's picture, without drawing it yet. The centers of
     * the outer texels are at least half the distance range away from the shape,
     * so that the ramp is never cut off.
     *
     * @param outline the shape in font units
     * @param unitsPerEm the number of font units per em
     * @return the empty picture, or null if there is no outline, or if it is so
     *     large that the font must be damaged
     */
    public DistanceField measure(GlyphOutline outline, double unitsPerEm) {
        List<Edge> source = new ArrayList<>(outline.getNumEdges());
        int[] contourEnds = scale(outline, emSize / unitsPerEm, source);
        for (Edge edge : source) {
            double reach = Math.max(Math.max(-edge.minX, -edge.minY), Math.max(edge.maxX, edge.maxY));
            if (reach > MAX_REACH) {
                return null;
            }
        }
        return source.isEmpty() ? null : new DistanceField(source, contourEnds, range);
    }

    /**
     * Draws a glyph.
     *
     * @param outline the shape in font units
     * @param unitsPerEm the number of font units per em
     * @return the picture, or null if the outline encloses nothing
     */
    public DistanceField generate(GlyphOutline outline, double unitsPerEm) {
        DistanceField field = measure(outline, unitsPerEm);
        return field != null && field.draw() ? field : null;
    }

    private static int[] scale(GlyphOutline outline, double scale, List<Edge> store) {
        int[] ends = new int[outline.getNumContours()];
        double[] points = new double[6];
        int next = 0;
        for (int contour = 0; contour < ends.length; contour++) {
            for (; next < outline.getContourEnd(contour); next++) {
                outline.getEdge(next, points);
                boolean line = points[2] == (points[0] + points[4]) / 2
                        && points[3] == (points[1] + points[5]) / 2;
                for (int i = 0; i < points.length; i++) {
                    points[i] *= scale;
                }
                store.add(line ? Edge.line(points[0], points[1], points[4], points[5])
                        : Edge.quad(points[0], points[1], points[2], points[3], points[4], points[5]));
            }
            ends[contour] = store.size();
        }
        return ends;
    }
}
