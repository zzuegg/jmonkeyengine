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
 * The picture of a glyph as a multi-channel signed distance field. Rows run
 * from the bottom to the top. Red, green and blue hold the median-coded shape,
 * and alpha holds the plain signed distance.
 *
 * <p>Size and position are known at once. The texels are empty until
 * {@link #draw()} is called, which takes longer and may happen on any thread.
 */
public final class DistanceField {

    private final int width;
    private final int height;
    private final int left;
    private final int bottom;
    private final byte[] pixels;
    private final double range;
    private List<Edge> source;
    private int[] contourEnds;

    DistanceField(List<Edge> source, int[] contourEnds, double range) {
        this.source = source;
        this.contourEnds = contourEnds;
        this.range = range;
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (Edge edge : source) {
            minX = Math.min(minX, edge.minX);
            minY = Math.min(minY, edge.minY);
            maxX = Math.max(maxX, edge.maxX);
            maxY = Math.max(maxY, edge.maxY);
        }
        double padding = range / 2 + 0.5;
        left = (int) Math.floor(minX - padding);
        bottom = (int) Math.floor(minY - padding);
        width = (int) Math.ceil(maxX + padding) - left;
        height = (int) Math.ceil(maxY + padding) - bottom;
        pixels = new byte[width * height * 4];
    }

    /**
     * Fills in the texels, if that has not been done yet.
     *
     * @return false if the outline encloses nothing, so that the picture stays empty
     */
    public boolean draw() {
        if (source == null) {
            return true;
        }
        FillTest fill = new FillTest(source);
        List<List<Edge>> contours = new ShapeResolver(source, contourEnds).resolve(fill);
        source = null;
        contourEnds = null;
        if (contours.isEmpty()) {
            return false;
        }
        EdgeColoring.apply(contours);
        List<Edge> boundary = new ArrayList<>();
        contours.forEach(boundary::addAll);
        new FieldBuilder(boundary, fill, range, left, bottom, width, height).build(pixels);
        return true;
    }

    /**
     * Returns the width.
     *
     * @return the number of texels in a row
     */
    public int getWidth() {
        return width;
    }

    /**
     * Returns the height.
     *
     * @return the number of rows
     */
    public int getHeight() {
        return height;
    }

    /**
     * Returns where the picture starts relative to the pen.
     *
     * @return the x coordinate of the left border of the first column, in texels
     */
    public int getLeft() {
        return left;
    }

    /**
     * Returns where the picture starts relative to the baseline.
     *
     * @return the y coordinate of the lower border of the first row, in texels
     */
    public int getBottom() {
        return bottom;
    }

    /**
     * Returns the texels. The array is not a copy.
     *
     * @return four bytes for each texel: red, green, blue and alpha
     */
    public byte[] getPixels() {
        return pixels;
    }
}
