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
package com.jme3.texture;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Mipmap levels that were loaded for an image which was incomplete before: one level and
 * all smaller ones.
 *
 * @see ImageLevelsKey
 */
public final class ImageLevels {

    /**
     * The size in pixels of the levels that are always in memory.
     */
    private static final int START_SIZE = 128;

    private final Image image;

    /**
     * Used by asset loaders.
     *
     * @param image an image with the levels (not null, alias created)
     */
    public ImageLevels(Image image) {
        this.image = image;
    }

    /**
     * Returns the largest level of a streamed texture that is loaded at first and stays in
     * memory.
     *
     * @param width the width of the complete image in pixels
     * @param height the height of the complete image in pixels
     * @param numLevels the number of levels in the file
     * @return the index of the level, 0 if the image is small
     */
    public static int getStartLevel(int width, int height, int numLevels) {
        int level = 0;
        while (level < numLevels - 1 && Math.max(width, height) >> level > START_SIZE) {
            level++;
        }
        return level;
    }

    /**
     * Returns the largest level.
     *
     * @return the index of the level, 0 is the largest one of the complete image
     */
    public int getFirstLevel() {
        return image.getFirstLevel();
    }

    ArrayList<ByteBuffer> getData() {
        return image.data;
    }

    /**
     * Tells whether these levels belong to an image. They don't if the file has changed.
     */
    boolean fits(Image other) {
        return image.getFormat() == other.getFormat() && image.getWidth() == other.getWidth()
                && image.getHeight() == other.getHeight() && image.getData().size() == other.getData().size()
                && Arrays.equals(image.getMipMapSizes(), other.getMipMapSizes());
    }

    /**
     * Returns the data from a level on, without copying it.
     */
    static ArrayList<ByteBuffer> slice(Image image, int level) {
        int offset = 0;
        for (int i = image.getFirstLevel(); i < level; i++) {
            offset += image.getMipMapSizes()[i];
        }
        ArrayList<ByteBuffer> result = new ArrayList<>();
        for (ByteBuffer buffer : image.getData()) {
            ByteBuffer view = buffer.duplicate();
            view.clear();
            view.position(offset);
            result.add(view.slice().order(buffer.order()));
        }
        return result;
    }

    ArrayList<ByteBuffer> slice(int level) {
        return level == image.getFirstLevel() ? image.data : slice(image, level);
    }
}
