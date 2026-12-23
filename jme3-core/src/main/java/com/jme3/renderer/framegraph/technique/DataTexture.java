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
package com.jme3.renderer.framegraph.technique;

import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * A texture that shaders read as an array of numbers.
 */
final class DataTexture {

    /** How many updates a texture stays larger than needed. */
    private static final int SHRINK_DELAY = 600;

    final int channels;
    final int width;
    final Format format;
    final Texture2D texture;
    float[] data;
    private int oversized;

    DataTexture(Format format, int channels, int width) {
        this.format = format;
        this.channels = channels;
        this.width = width;
        data = new float[width * channels];
        texture = new Texture2D(createImage(1));
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
    }

    private Image createImage(int height) {
        return new Image(format, width, height,
                BufferUtils.createByteBuffer(width * height * channels * 4), null, ColorSpace.Linear);
    }

    void reserve(int values) {
        if (values > data.length) {
            int rows = (values + width * channels - 1) / (width * channels);
            // Doubling keeps the number of new textures low when lights are added one by one.
            data = Arrays.copyOf(data, FastMath.nearestPowerOfTwo(rows) * width * channels);
        }
    }

    void upload(int values) {
        Image image = texture.getImage();
        oversized = data.length > width * channels && values < data.length / 8 ? oversized + 1 : 0;
        if (oversized > SHRINK_DELAY) {
            data = Arrays.copyOf(data, data.length / 4);
            oversized = 0;
        }
        int height = data.length / (width * channels);
        if (image.getHeight() != height) {
            image.dispose();
            image = createImage(height);
            texture.setImage(image);
        }
        ByteBuffer bytes = image.getData(0);
        bytes.clear();
        bytes.asFloatBuffer().put(data, 0, values);
        image.setUpdateNeeded();
    }

    void dispose() {
        texture.getImage().dispose();
    }
}
