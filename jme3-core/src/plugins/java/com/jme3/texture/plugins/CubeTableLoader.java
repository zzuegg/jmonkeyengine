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
package com.jme3.texture.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import com.jme3.asset.TextureKey;
import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.StringTokenizer;

/**
 * Loads color lookup tables from <code>.cube</code> files, which most programs for photos
 * and videos can write. The result is a {@link com.jme3.texture.Texture3D} with red along
 * the width, green along the height and blue along the depth.
 * <p>
 * Reads three-dimensional tables. A table for colors outside 0 to 1 is converted to that range.
 */
public class CubeTableLoader implements AssetLoader {

    private static final int MAX_SIZE = 256;

    @Override
    public Object load(AssetInfo info) throws IOException {
        if (!(info.getKey() instanceof TextureKey)) {
            throw new IllegalArgumentException("Texture assets must be loaded using a TextureKey");
        }
        TextureKey key = (TextureKey) info.getKey();
        key.setTextureTypeHint(Texture.Type.ThreeDimensional);
        key.setGenerateMips(false);
        try (InputStream in = info.openStream()) {
            return load(in);
        }
    }

    private static Image load(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        int size = 0;
        int count = 0;
        float[] table = null;
        float[] min = {0f, 0f, 0f};
        float[] max = {1f, 1f, 1f};
        int number = 0;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            number++;
            if (number == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            StringTokenizer tokens = new StringTokenizer(line);
            if (!tokens.hasMoreTokens() || line.trim().startsWith("#")) {
                continue;
            }
            String first = tokens.nextToken();
            try {
                switch (first) {
                    case "LUT_3D_SIZE":
                        size = Integer.parseInt(next(tokens, number));
                        if (size < 2 || size > MAX_SIZE || table != null) {
                            throw invalid("Wrong size", number);
                        }
                        table = new float[size * size * size * 3];
                        break;
                    case "LUT_1D_SIZE":
                        throw invalid("Only three-dimensional tables are supported, but this has one dimension",
                                number);
                    case "LUT_3D_INPUT_RANGE":
                        Arrays.fill(min, parse(next(tokens, number), number));
                        Arrays.fill(max, parse(next(tokens, number), number));
                        break;
                    case "DOMAIN_MIN":
                        for (int i = 0; i < 3; i++) {
                            min[i] = parse(next(tokens, number), number);
                        }
                        break;
                    case "DOMAIN_MAX":
                        for (int i = 0; i < 3; i++) {
                            max[i] = parse(next(tokens, number), number);
                        }
                        break;
                    default:
                        if (Character.isLetter(first.charAt(0))) {
                            break; // TITLE, and what other programs add
                        }
                        if (table == null || count + 3 > table.length) {
                            throw invalid(table == null ? "Colors before the size" : "Too many colors", number);
                        }
                        table[count++] = parse(first, number);
                        table[count++] = parse(next(tokens, number), number);
                        table[count++] = parse(next(tokens, number), number);
                        break;
                }
            } catch (NumberFormatException exception) {
                throw new IOException("Not a number in line " + number, exception);
            }
        }
        if (table == null || count < table.length) {
            throw new IOException("The color table is incomplete: " + count / 3 + " colors for the size " + size);
        }
        for (int i = 0; i < 3; i++) {
            if (!(max[i] > min[i])) {
                throw new IOException("The range of the color table is empty");
            }
        }
        return createImage(table, size, min, max);
    }

    private static Image createImage(float[] table, int size, float[] min, float[] max) {
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * size * 8);
        float[] color = new float[3];
        for (int b = 0; b < size; b++) {
            float z = getPosition(b, size, min[2], max[2]);
            for (int g = 0; g < size; g++) {
                float y = getPosition(g, size, min[1], max[1]);
                for (int r = 0; r < size; r++) {
                    sample(table, size, getPosition(r, size, min[0], max[0]), y, z, color);
                    for (float value : color) {
                        // The largest value of a 16 bit float.
                        data.putShort(FastMath.convertFloatToHalf(FastMath.clamp(value, -65504f, 65504f)));
                    }
                    data.putShort(FastMath.convertFloatToHalf(1f));
                }
            }
        }
        data.flip();
        return new Image(Image.Format.RGBA16F, size, size, size, new ArrayList<>(List.of(data)), null,
                ColorSpace.Linear);
    }

    /** Returns where in the table of the file a color of the new table is. */
    private static float getPosition(int index, int size, float min, float max) {
        if (min == 0f && max == 1f) {
            return index;
        }
        float value = index / (size - 1f);
        return FastMath.clamp((value - min) / (max - min), 0f, 1f) * (size - 1);
    }

    private static void sample(float[] table, int size, float x, float y, float z, float[] store) {
        int x0 = Math.min((int) x, size - 2);
        int y0 = Math.min((int) y, size - 2);
        int z0 = Math.min((int) z, size - 2);
        Arrays.fill(store, 0f);
        for (int corner = 0; corner < 8; corner++) {
            int dx = corner & 1;
            int dy = corner >> 1 & 1;
            int dz = corner >> 2;
            float weight = (dx == 1 ? x - x0 : 1f - x + x0) * (dy == 1 ? y - y0 : 1f - y + y0)
                    * (dz == 1 ? z - z0 : 1f - z + z0);
            int index = (((z0 + dz) * size + y0 + dy) * size + x0 + dx) * 3;
            for (int i = 0; i < 3; i++) {
                store[i] += weight * table[index + i];
            }
        }
    }

    private static String next(StringTokenizer tokens, int line) throws IOException {
        if (!tokens.hasMoreTokens()) {
            throw invalid("A number is missing", line);
        }
        return tokens.nextToken();
    }

    private static float parse(String text, int line) throws IOException {
        float value = Float.parseFloat(text);
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            throw invalid("Not a finite number", line);
        }
        return value;
    }

    private static IOException invalid(String message, int line) {
        return new IOException(message + " in line " + line);
    }
}
