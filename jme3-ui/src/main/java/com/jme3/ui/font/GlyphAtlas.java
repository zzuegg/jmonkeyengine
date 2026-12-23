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
package com.jme3.ui.font;

import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.font.msdf.DistanceField;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Packs glyph pictures into textures, and adds a texture when none has room.
 */
final class GlyphAtlas {

    /** Empty texels between pictures, so that filtering never mixes neighbors. */
    private static final int GAP = 1;

    private final String name;
    private final int pageSize;
    private final List<Page> pages = new ArrayList<>();

    GlyphAtlas(String name, int pageSize) {
        this.name = name;
        this.pageSize = pageSize;
    }

    Texture2D getTexture(int page) {
        return pages.get(page).texture;
    }

    /**
     * Stores a picture and describes where it is.
     *
     * @param index the glyph index
     * @param advance the pen advance in em
     * @param field the picture
     * @param emSize the number of texels per em
     * @return the new glyph
     */
    Glyph add(int index, float advance, DistanceField field, float emSize) {
        int width = field.getWidth();
        int height = field.getHeight();
        int number = 0;
        while (number < pages.size() && !pages.get(number).reserve(width + GAP, height + GAP)) {
            number++;
        }
        if (number == pages.size()) {
            // A picture that is larger than a page gets a larger page.
            Page page = new Page(name + " page " + number, Math.max(pageSize, Math.max(width, height) + GAP));
            page.reserve(width + GAP, height + GAP);
            pages.add(page);
        }
        Page page = pages.get(number);
        page.draw(field);

        // The quad ends at the centers of the outer texels: all it needs is inside its picture.
        float left = field.getLeft() + 0.5f;
        float bottom = field.getBottom() + 0.5f;
        float size = page.size;
        return new Glyph(index, advance, number, left / emSize, bottom / emSize,
                (left + width - 1) / emSize, (bottom + height - 1) / emSize,
                (page.x + 0.5f) / size, (page.y + 0.5f) / size,
                (page.x + width - 0.5f) / size, (page.y + height - 0.5f) / size);
    }

    /** One texture, filled along a skyline: the height that is in use in each column. */
    private static final class Page {

        private final int size;
        private final Texture2D texture;
        private final ByteBuffer pixels;
        private final int[] skyline;
        /** Where the last reserved place is. */
        private int x;
        private int y;

        Page(String name, int size) {
            this.size = size;
            pixels = BufferUtils.createByteBuffer(size * size * 4);
            skyline = new int[size];
            texture = new Texture2D(new Image(Image.Format.RGBA8, size, size, pixels, null, ColorSpace.Linear));
            texture.setName(name);
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            texture.setMagFilter(Texture.MagFilter.Bilinear);
            texture.setWrap(Texture.WrapMode.EdgeClamp);
        }

        /** Finds the lowest place, and there the leftmost one. */
        boolean reserve(int width, int height) {
            int bestX = -1;
            int bestY = size - height + 1;
            int start = 0;
            while (start + width <= size) {
                int top = 0;
                int highest = start;
                for (int column = start; column < start + width; column++) {
                    if (skyline[column] >= top) {
                        top = skyline[column];
                        highest = column;
                    }
                }
                if (top < bestY) {
                    bestX = start;
                    bestY = top;
                }
                // Any place that still includes the highest column is no better.
                start = highest + 1;
            }
            if (bestX < 0) {
                return false;
            }
            x = bestX;
            y = bestY;
            Arrays.fill(skyline, x, x + width, y + height);
            return true;
        }

        void draw(DistanceField field) {
            int stride = field.getWidth() * 4;
            for (int row = 0; row < field.getHeight(); row++) {
                pixels.position(((y + row) * size + x) * 4);
                pixels.put(field.getPixels(), row * stride, stride);
            }
            pixels.rewind();
            texture.getImage().setUpdateNeeded();
        }
    }
}
