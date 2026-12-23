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
     * Finds a place for a picture.
     *
     * @param width the width of the picture in texels
     * @param height the height of the picture in texels
     * @return the reserved place, which is empty until something is drawn there
     */
    Place reserve(int width, int height) {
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
        return new Place(number, page.x, page.y, width, height, page.size);
    }

    void draw(Place place, byte[] picture) {
        Page page = pages.get(place.page);
        int stride = place.width * 4;
        for (int row = 0; row < place.height; row++) {
            page.pixels.position(((place.y + row) * page.size + place.x) * 4);
            page.pixels.put(picture, row * stride, stride);
        }
        page.pixels.rewind();
        page.texture.getImage().setUpdateNeeded();
    }

    byte[] read(Place place) {
        Page page = pages.get(place.page);
        int stride = place.width * 4;
        byte[] picture = new byte[stride * place.height];
        for (int row = 0; row < place.height; row++) {
            page.pixels.position(((place.y + row) * page.size + place.x) * 4);
            page.pixels.get(picture, row * stride, stride);
        }
        page.pixels.rewind();
        return picture;
    }

    /** Where a picture is. */
    static final class Place {

        private final int page;
        private final int x;
        private final int y;
        final int width;
        final int height;
        private final float pageSize;

        private Place(int page, int x, int y, int width, int height, int pageSize) {
            this.page = page;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.pageSize = pageSize;
        }

        /**
         * Describes the glyph that is drawn here. The quad ends at the centers of
         * the outer texels, so all it needs is inside its picture.
         */
        Glyph createGlyph(int index, float advance, int left, int bottom, float emSize) {
            return new Glyph(index, advance, page, (left + 0.5f) / emSize, (bottom + 0.5f) / emSize,
                    (left + width - 0.5f) / emSize, (bottom + height - 0.5f) / emSize,
                    (x + 0.5f) / pageSize, (y + 0.5f) / pageSize,
                    (x + width - 0.5f) / pageSize, (y + height - 0.5f) / pageSize);
        }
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
    }
}
