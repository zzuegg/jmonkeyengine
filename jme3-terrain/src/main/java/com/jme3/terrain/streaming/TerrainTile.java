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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The compressed heights of one terrain tile, as stored in a .j3o file. Heights are rounded
 * to a grid that is the same for all tiles, so that neighbors still match along their edges.
 */
public class TerrainTile implements Savable {

    private int stride;
    private float precision;
    private byte[] data;

    /**
     * For serialization only. Do not use.
     */
    public TerrainTile() {
    }

    /**
     * Compresses a tile.
     *
     * @param heights the heights including the border, as described in
     *     {@link TerrainTileSource#loadTile(int, int, int, float[])} (unaffected)
     * @param tileSize the number of cells along the edge of the tile
     * @param precision the step between two heights, in local units (&gt;0)
     */
    public TerrainTile(float[] heights, int tileSize, float precision) {
        this.stride = tileSize + 3;
        this.precision = precision;

        ByteArrayOutputStream bytes = new ByteArrayOutputStream(heights.length * 2);
        int[] previousRow = new int[stride + 1];
        int[] row = new int[stride + 1];
        for (int z = 0; z < stride; z++) {
            for (int x = 0; x < stride; x++) {
                double steps = Math.rint((double) heights[z * stride + x] / precision);
                if (!(Math.abs(steps) <= Integer.MAX_VALUE)) {
                    throw new IllegalArgumentException("A height can't be stored with a precision of "
                            + precision + ": " + heights[z * stride + x]);
                }
                int value = (int) steps;
                row[x + 1] = value;
                int delta = value - (row[x] + previousRow[x + 1] - previousRow[x]);
                int bits = (delta << 1) ^ (delta >> 31);
                while ((bits & ~0x7F) != 0) {
                    bytes.write((bits & 0x7F) | 0x80);
                    bits >>>= 7;
                }
                bytes.write(bits);
            }
            int[] swap = previousRow;
            previousRow = row;
            row = swap;
        }

        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(bytes.toByteArray());
            deflater.finish();
            ByteArrayOutputStream compressed = new ByteArrayOutputStream(bytes.size());
            byte[] chunk = new byte[8192];
            while (!deflater.finished()) {
                compressed.write(chunk, 0, deflater.deflate(chunk));
            }
            data = compressed.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /**
     * Returns the number of cells along the edge of the tile.
     *
     * @return the size, without the border
     */
    public int getTileSize() {
        return stride - 3;
    }

    /**
     * Restores the heights.
     *
     * @param heights storage for the (tileSize + 3)<sup>2</sup> heights (modified)
     * @throws IOException if the data is damaged
     */
    public void getHeights(float[] heights) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            byte[] chunk = new byte[8192];
            int position = 0;
            int limit = 0;
            int[] previousRow = new int[stride + 1];
            int[] row = new int[stride + 1];
            for (int z = 0; z < stride; z++) {
                for (int x = 0; x < stride; x++) {
                    int bits = 0;
                    int shift = 0;
                    int next;
                    do {
                        if (position == limit) {
                            limit = inflater.inflate(chunk);
                            position = 0;
                            if (limit == 0) {
                                throw new IOException("The terrain tile ends too early.");
                            }
                        }
                        next = chunk[position++];
                        bits |= (next & 0x7F) << shift;
                        shift += 7;
                    } while (next < 0);
                    int delta = (bits >>> 1) ^ -(bits & 1);
                    int value = row[x] + previousRow[x + 1] - previousRow[x] + delta;
                    row[x + 1] = value;
                    heights[z * stride + x] = (float) (value * (double) precision);
                }
                int[] swap = previousRow;
                previousRow = row;
                row = swap;
            }
        } catch (DataFormatException exception) {
            throw new IOException("The terrain tile is damaged.", exception);
        } finally {
            inflater.end();
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(stride, "stride", 0);
        capsule.write(precision, "precision", 0f);
        capsule.write(data, "data", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        stride = capsule.readInt("stride", 0);
        precision = capsule.readFloat("precision", 0f);
        data = capsule.readByteArray("data", null);
    }
}
