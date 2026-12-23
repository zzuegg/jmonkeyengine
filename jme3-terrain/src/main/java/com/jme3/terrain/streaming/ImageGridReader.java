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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.asset.TextureKey;
import com.jme3.export.binary.ByteUtils;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.image.ImageRaster;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the pixels of an {@link ImageGrid} as if it were one image. Keeps only the images that
 * were used last. Several threads can share it.
 */
final class ImageGridReader {

    /** An image that is loaded by whoever needs it first. */
    private final class GridImage {
        private final int column;
        private final int row;
        private boolean loaded;
        private Object pixels;

        GridImage(int column, int row) {
            this.column = column;
            this.row = row;
        }

        synchronized Object get() throws IOException {
            if (!loaded) {
                pixels = load(column, row);
                loaded = true;
            }
            return pixels;
        }
    }

    private final AssetManager assetManager;
    private final ImageGrid grid;
    /** 1 for heights with 16 bits, or 4 for colors with 8 bits. */
    private final int numChannels;
    private final Map<Integer, GridImage> images;
    /** The pixels along the edge of an image file. */
    private int imageSize;
    private int maxImages = 1;
    /** The same without the pixels that belong to the next image, too. */
    private int step;
    /** The row of images that was last loaded as a whole. */
    private volatile int lastRow = -1;

    /**
     * @throws AssetNotFoundException if there is none of the images
     */
    ImageGridReader(AssetManager assetManager, ImageGrid grid, int numChannels) {
        this.assetManager = assetManager;
        this.grid = grid;
        this.numChannels = numChannels;
        this.images = new LinkedHashMap<Integer, GridImage>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, GridImage> eldest) {
                return size() > maxImages;
            }
        };
        findSize();
        setTileSize(step);
    }

    /**
     * Makes room for all images that two rows of tiles need.
     *
     * @param tileSize the pixels along the edge of a tile
     */
    void setTileSize(int tileSize) {
        // Threads can still read one row of tiles while others are in the next one.
        int numRows = (2 * tileSize + 2) / step + 2;
        synchronized (images) {
            maxImages = Math.min(numRows, grid.getNumRows()) * grid.getNumColumns();
        }
    }

    private void findSize() {
        for (int row = 0; row < grid.getNumRows(); row++) {
            for (int column = 0; column < grid.getNumColumns(); column++) {
                try {
                    if (getImage(column, row) != null) {
                        return;
                    }
                } catch (IOException exception) {
                    throw new IllegalArgumentException(exception.getMessage(), exception);
                }
            }
        }
        throw new AssetNotFoundException("There is no image such as " + grid.getAssetName(0, 0));
    }

    /**
     * Returns the number of pixels from one image to the next.
     *
     * @return a power of two
     */
    int getStep() {
        return step;
    }

    int getNumColumns() {
        return grid.getNumColumns();
    }

    int getNumRows() {
        return grid.getNumRows();
    }

    /**
     * Returns whether neighboring images have the pixels at their edge in common.
     */
    boolean isEdgeShared() {
        return imageSize > step;
    }

    /**
     * Returns the pixels, row by row from the top, as char[] with 1 channel or byte[] with 4. Null if
     * there is no such image.
     */
    private Object getImage(int column, int row) throws IOException {
        GridImage image;
        synchronized (images) {
            image = images.computeIfAbsent(row * grid.getNumColumns() + column, key -> new GridImage(column, row));
        }
        return image.get();
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * Loads all images of a row at once, with several threads.
     */
    private void loadImages(int row) throws IOException {
        AssetTileSource.forEach(0, grid.getNumColumns(), column -> getImage(column, row));
    }

    /**
     * Reads a part of a row of pixels. Pixels beyond the last image are the same as the last ones.
     *
     * @param y the row, counted from the top
     * @param startX the first pixel
     * @param count the number of pixels
     * @param missing the channels where there is no image
     * @param store storage for count * numChannels values
     */
    void readRow(int y, int startX, int count, int[] missing, int[] store) throws IOException {
        int row = clamp(y / step, 0, grid.getNumRows() - 1);
        int localY = clamp(y - row * step, 0, imageSize - 1);
        // Only the first use of the coarser levels reads whole rows, and it does so one after the other.
        if (row != lastRow && count > grid.getNumColumns() * step) {
            loadImages(row);
            lastRow = row;
        }
        int x = startX;
        int index = 0;
        while (x < startX + count) {
            int column = clamp(x / step, 0, grid.getNumColumns() - 1);
            Object pixels = getImage(column, row);
            int end = column == grid.getNumColumns() - 1 ? startX + count
                    : Math.min(startX + count, (column + 1) * step);
            for (; x < end; x++) {
                int pixel = (localY * imageSize + clamp(x - column * step, 0, imageSize - 1)) * numChannels;
                for (int channel = 0; channel < numChannels; channel++) {
                    store[index++] = pixels == null ? missing[channel] : pixels instanceof char[]
                            ? ((char[]) pixels)[pixel + channel] : ((byte[]) pixels)[pixel + channel] & 0xFF;
                }
            }
        }
    }

    private Object load(int column, int row) throws IOException {
        String name = grid.getAssetName(column, row);
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        try {
            if (extension.equals("raw") || extension.equals("r16")) {
                return loadRaw(name);
            }
            return loadImage(name);
        } catch (AssetNotFoundException exception) {
            return null;
        }
    }

    private Object loadImage(String name) throws IOException {
        TextureKey key = new TextureKey(name, true);
        // Colors have 8 bits here, and grayscale ones would be only red.
        key.setNormalized16Bit(numChannels == 1);
        Image image = assetManager.loadTexture(key).getImage();
        checkSize(name, image.getWidth(), image.getHeight());
        int numPixels = Math.multiplyExact(imageSize, imageSize);
        char[] heights = numChannels == 1 ? new char[numPixels] : null;
        byte[] colors = numChannels == 1 ? null : new byte[Math.multiplyExact(4, numPixels)];
        // Where red, green, blue and alpha are in the bytes of a pixel, or -1 for 255
        int[] places = getPlaces(image.getFormat());
        if (places == null) {
            readPixels(image, heights, colors);
            return heights != null ? heights : colors;
        }

        // Much faster than an ImageRaster, above all with several threads
        int bytesPerPixel = image.getFormat().getBitsPerPixel() / 8;
        ByteBuffer data = image.getData(0).duplicate();
        byte[] row = new byte[imageSize * bytesPerPixel];
        boolean wide = image.getFormat() == Image.Format.R16;
        // The order of the bytes in memory
        int highByte = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? 1 : 0;
        int index = 0;
        for (int y = imageSize - 1; y >= 0; y--) {
            data.position(y * row.length);
            data.get(row);
            for (int i = 0; i < row.length; i += bytesPerPixel) {
                if (colors != null) {
                    for (int place : places) {
                        colors[index++] = place < 0 ? (byte) 255 : row[i + place];
                    }
                } else if (wide) {
                    heights[index++] = (char) ((row[i + highByte] & 0xFF) << 8 | row[i + 1 - highByte] & 0xFF);
                } else {
                    heights[index++] = (char) (257 * (row[i + places[0]] & 0xFF));
                }
            }
        }
        return heights != null ? heights : colors;
    }

    private int[] getPlaces(Image.Format format) {
        switch (format) {
            case R16:
                return numChannels == 1 ? new int[]{0} : null;
            case Luminance8:
                return new int[]{0, 0, 0, -1};
            case RGB8:
                return new int[]{0, 1, 2, -1};
            case RGBA8:
                return new int[]{0, 1, 2, 3};
            default:
                return null;
        }
    }

    private void readPixels(Image image, char[] heights, byte[] colors) {
        ImageRaster raster = ImageRaster.create(image, 0, 0, false);
        ColorRGBA color = new ColorRGBA();
        // As in shaders. A raster returns 0 for some formats.
        boolean opaque = image.getFormat() == Image.Format.Luminance16F || image.getFormat() == Image.Format.RGB16F;
        int index = 0;
        for (int y = imageSize - 1; y >= 0; y--) {
            for (int x = 0; x < imageSize; x++) {
                raster.getPixel(x, y, color);
                if (heights != null) {
                    heights[index++] = (char) toInt(color.r, 65535f);
                } else {
                    colors[index++] = (byte) toInt(color.r, 255f);
                    colors[index++] = (byte) toInt(color.g, 255f);
                    colors[index++] = (byte) toInt(color.b, 255f);
                    colors[index++] = opaque ? (byte) 255 : (byte) toInt(color.a, 255f);
                }
            }
        }
    }

    private static int toInt(float value, float max) {
        return Math.round(max * FastMath.saturate(value));
    }

    /**
     * Loads a file that holds nothing but 16-bit heights in little-endian order.
     */
    private char[] loadRaw(String name) throws IOException {
        if (numChannels != 1) {
            throw new IOException("Only height maps can have this format: " + name);
        }
        AssetInfo info = assetManager.locateAsset(new AssetKey<>(name));
        if (info == null) {
            return null;
        }
        byte[] bytes;
        try (InputStream in = info.openStream()) {
            bytes = ByteUtils.getByteContent(in);
        }
        int size = (int) Math.round(Math.sqrt(bytes.length / 2));
        if (2L * size * size != bytes.length) {
            throw new IOException("Not a square of heights with 16 bits: " + name);
        }
        checkSize(name, size, size);
        char[] result = new char[size * size];
        for (int i = 0; i < result.length; i++) {
            result[i] = (char) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] & 0xFF) << 8);
        }
        return result;
    }

    private synchronized void checkSize(String name, int width, int height) throws IOException {
        if (imageSize == 0) {
            int newStep = FastMath.isPowerOfTwo(width) ? width : width - 1;
            if (width != height || newStep < 1 || !FastMath.isPowerOfTwo(newStep)) {
                throw new IOException("Images must be square, and their size must be a power of two or one more: "
                        + name + " has " + width + " x " + height + " pixels.");
            }
            step = newStep;
            imageSize = width;
        }
        if (width != imageSize || height != imageSize) {
            throw new IOException("All images must have the same size: " + name + " has " + width + " x " + height
                    + " pixels, but others have " + imageSize + " x " + imageSize + ".");
        }
    }
}
