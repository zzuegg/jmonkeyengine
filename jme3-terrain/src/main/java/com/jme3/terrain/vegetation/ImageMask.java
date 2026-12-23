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
package com.jme3.terrain.vegetation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ImageRaster;
import java.io.IOException;

/**
 * Reads the density of plants from one channel of an image, such as the splat map of a terrain
 * or a painted density map. The image is laid out like the splat map of a terrain that is
 * centered on the origin.
 */
public class ImageMask implements VegetationMask, Savable {

    private int width;
    private int height;
    private byte[] values;
    private float worldSize;
    private float centerX;
    private float centerZ;

    /**
     * For serialization only. Do not use.
     */
    protected ImageMask() {
    }

    /**
     * Copies a channel of a texture.
     *
     * @param texture the texture to read (unaffected). It must not be compressed.
     * @param channel the channel: 0 for red, 1 for green, 2 for blue or 3 for alpha
     * @param worldSize the width of the area that the image covers, in world units. For a
     *     terrain, this is its size times its scale.
     */
    public ImageMask(Texture texture, int channel, float worldSize) {
        this(texture.getImage(), channel, worldSize);
    }

    /**
     * Copies a channel of an image.
     *
     * @param image the image to read (unaffected). It must not be compressed.
     * @param channel the channel: 0 for red, 1 for green, 2 for blue or 3 for alpha
     * @param worldSize the width of the area that the image covers, in world units
     */
    public ImageMask(Image image, int channel, float worldSize) {
        if (channel < 0 || channel > 3) {
            throw new IllegalArgumentException("The channel must be between 0 and 3: " + channel);
        }
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.worldSize = worldSize;
        this.values = new byte[width * height];
        ImageRaster raster = ImageRaster.create(image, 0, 0, false);
        ColorRGBA color = new ColorRGBA();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                raster.getPixel(x, y, color);
                float value = color.getColorArray()[channel];
                values[y * width + x] = (byte) Math.round(255f * FastMath.saturate(value));
            }
        }
    }

    /**
     * Moves the area that the image covers, if the terrain isn't centered on the origin.
     *
     * @param x the X coordinate of the center in world space (default=0)
     * @param z the Z coordinate of the center in world space (default=0)
     */
    public void setCenter(float x, float z) {
        this.centerX = x;
        this.centerZ = z;
    }

    private float getValue(int x, int y) {
        int column = Math.max(0, Math.min(x, width - 1));
        int row = Math.max(0, Math.min(y, height - 1));
        return (values[row * width + column] & 0xFF) / 255f;
    }

    @Override
    public float getDensity(float x, float z) {
        float u = (x - centerX) / worldSize + 0.5f;
        // The first row of an image is at its bottom, and so at the largest Z.
        float v = 0.5f - (z - centerZ) / worldSize;
        if (!(u >= 0f && u <= 1f && v >= 0f && v <= 1f)) {
            return 0f;
        }
        float imageX = u * width - 0.5f;
        float imageY = v * height - 0.5f;
        int column = (int) Math.floor(imageX);
        int row = (int) Math.floor(imageY);
        float fractionX = imageX - column;
        float fractionY = imageY - row;
        float bottom = FastMath.interpolateLinear(fractionX,
                getValue(column, row), getValue(column + 1, row));
        float top = FastMath.interpolateLinear(fractionX,
                getValue(column, row + 1), getValue(column + 1, row + 1));
        return FastMath.interpolateLinear(fractionY, bottom, top);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(width, "width", 0);
        capsule.write(height, "height", 0);
        capsule.write(values, "values", null);
        capsule.write(worldSize, "worldSize", 0f);
        capsule.write(centerX, "centerX", 0f);
        capsule.write(centerZ, "centerZ", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        width = capsule.readInt("width", 0);
        height = capsule.readInt("height", 0);
        values = capsule.readByteArray("values", null);
        worldSize = capsule.readFloat("worldSize", 0f);
        centerX = capsule.readFloat("centerX", 0f);
        centerZ = capsule.readFloat("centerZ", 0f);
    }
}
