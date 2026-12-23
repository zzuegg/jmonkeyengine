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
 * The compressed alpha maps of one terrain tile, as stored in a .j3o file. Nothing is lost.
 */
public class TerrainWeightTile implements Savable {

    private int length;
    private byte[] data;

    /**
     * For serialization only. Do not use.
     */
    public TerrainWeightTile() {
    }

    /**
     * Compresses a tile.
     *
     * @param weights the strength of the layers, as described in
     *     {@link TerrainWeightSource#loadWeights(int, int, int, byte[])} (unaffected)
     */
    public TerrainWeightTile(byte[] weights) {
        this.length = weights.length;
        // Differences to the previous pixel compress better, since most of them are 0.
        byte[] deltas = new byte[length];
        for (int i = 0; i < length; i++) {
            deltas[i] = (byte) (weights[i] - (i < 4 ? 0 : weights[i - 4]));
        }

        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(deltas);
            deflater.finish();
            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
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
     * Restores the strength of the layers.
     *
     * @param weights storage for the result (modified). Its length must be that of the original.
     * @throws IOException if the data is damaged, or belongs to tiles of another size
     */
    public void getWeights(byte[] weights) throws IOException {
        if (weights.length != length) {
            throw new IOException("Expected " + weights.length + " terrain weights, but found "
                    + length + ".");
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            int position = 0;
            while (position < length) {
                int count = inflater.inflate(weights, position, length - position);
                if (count == 0) {
                    throw new IOException("The terrain tile ends too early.");
                }
                position += count;
            }
        } catch (DataFormatException exception) {
            throw new IOException("The terrain tile is damaged.", exception);
        } finally {
            inflater.end();
        }
        for (int i = 4; i < length; i++) {
            weights[i] += weights[i - 4];
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(length, "length", 0);
        capsule.write(data, "data", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        length = capsule.readInt("length", 0);
        data = capsule.readByteArray("data", null);
    }
}
