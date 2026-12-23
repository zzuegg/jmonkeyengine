/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.terrain.streaming;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import java.io.IOException;
import java.util.Locale;

/**
 * Names the images that together form one large picture, as tools for terrain export them. Seen
 * from above, with -Z at the top, column 0 is on the left and row 0 at the top.
 *
 * <p>All images are square and have the same size, which is a power of two, or one more. In the
 * latter case, neighboring images share the pixels at their edge.
 */
public class ImageGrid implements Savable {

    private String namePattern;
    private int numColumns;
    private int numRows;
    private int firstNumber;
    private boolean numberedFromBottom;

    /**
     * For serialization only. Do not use.
     */
    protected ImageGrid() {
    }

    /**
     * Describes images whose names contain their place.
     *
     * @param namePattern the asset path of the images with two placeholders of
     *     {@link java.util.Formatter}, first for the column and then for the row. For example,
     *     "HeightMaps/island_x%d_y%d.png", or "HeightMaps/island_%2$02d_%1$02d.png" for names with
     *     two digits that start with the row.
     * @param numColumns the number of images from left to right (&ge;1)
     * @param numRows the number of images from top to bottom (&ge;1)
     */
    public ImageGrid(String namePattern, int numColumns, int numRows) {
        if (numColumns < 1 || numRows < 1) {
            throw new IllegalArgumentException("There must be at least one column and one row.");
        }
        this.namePattern = namePattern;
        this.numColumns = numColumns;
        this.numRows = numRows;
        String first = getAssetName(0, 0);
        if (numColumns > 1 && first.equals(getAssetName(1, 0)) || numRows > 1 && first.equals(getAssetName(0, 1))) {
            throw new IllegalArgumentException("The names must contain the column and the row: " + namePattern);
        }
    }

    /**
     * Sets the number that names the first column and row.
     *
     * @param firstNumber the number (default=0)
     */
    public void setFirstNumber(int firstNumber) {
        this.firstNumber = firstNumber;
    }

    /**
     * Sets whether the names count rows from the bottom to the top.
     *
     * @param fromBottom true if the lowest number is at the bottom (default=false)
     */
    public void setNumberedFromBottom(boolean fromBottom) {
        this.numberedFromBottom = fromBottom;
    }

    /**
     * Returns the number of images from left to right.
     *
     * @return the number of columns (&ge;1)
     */
    public int getNumColumns() {
        return numColumns;
    }

    /**
     * Returns the number of images from top to bottom.
     *
     * @return the number of rows (&ge;1)
     */
    public int getNumRows() {
        return numRows;
    }

    /**
     * Returns the asset path of an image.
     *
     * @param column the column, counted from 0 on the left
     * @param row the row, counted from 0 at the top
     * @return the path (not null)
     */
    public final String getAssetName(int column, int row) {
        int rowNumber = numberedFromBottom ? numRows - 1 - row : row;
        return String.format(Locale.ROOT, namePattern, column + firstNumber, rowNumber + firstNumber);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(namePattern, "namePattern", null);
        capsule.write(numColumns, "numColumns", 1);
        capsule.write(numRows, "numRows", 1);
        capsule.write(firstNumber, "firstNumber", 0);
        capsule.write(numberedFromBottom, "numberedFromBottom", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        namePattern = capsule.readString("namePattern", null);
        numColumns = capsule.readInt("numColumns", 1);
        numRows = capsule.readInt("numRows", 1);
        firstNumber = capsule.readInt("firstNumber", 0);
        numberedFromBottom = capsule.readBoolean("numberedFromBottom", false);
    }
}
