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
package com.jme3.ktx;

import com.jme3.math.ColorRGBA;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;
import org.lwjgl.util.ktx.KTX;
import org.lwjgl.util.ktx.ktxBasisParams;
import org.lwjgl.util.ktx.ktxTexture;
import org.lwjgl.util.ktx.ktxTexture2;
import org.lwjgl.util.ktx.ktxTextureCreateInfo;

/**
 * Compresses images to KTX2 files, which the engine loads like any other texture.
 *
 * <p>It uses the native Khronos library, so it runs on desktop computers only. Use it
 * when assets are imported or built. The files it creates load on all platforms,
 * except that {@link Encoding#BC} needs a desktop GPU.
 *
 * <p>Colors are read as sRGB or linear depending on {@link Image#getColorSpace()}. Set
 * it to linear for data such as normal, roughness or height maps.
 *
 * <p>An instance can compress any number of images, one at a time.
 */
public final class TextureCompressor {

    /**
     * How the pixels are stored.
     */
    public enum Encoding {
        /**
         * Basis Universal ETC1S: very small files with visible losses. Converted to a
         * format of the GPU while loading.
         */
        ETC1S,
        /**
         * Basis Universal UASTC: high quality on all platforms. Converted to a format
         * of the GPU while loading.
         */
        UASTC,
        /**
         * BC7, or BC4 and BC5 for images with one and two channels. Loads fastest, but
         * only works on desktop GPUs, and the rows can't be flipped while loading.
         */
        BC
    }

    private Encoding encoding = Encoding.UASTC;
    private int effort = KTX.KTX_PACK_UASTC_LEVEL_DEFAULT;
    private int etc1sQuality = 128;
    private float rateDistortion = 0;
    private int zstdLevel = 18;
    private boolean mipmaps = true;
    private boolean normalMap = false;
    private boolean tiling = false;
    private boolean topRowFirst = false;

    /**
     * @param encoding how to store the pixels (not null, default=UASTC)
     */
    public void setEncoding(Encoding encoding) {
        if (encoding == null) {
            throw new IllegalArgumentException("encoding can't be null");
        }
        this.encoding = encoding;
    }

    /**
     * Sets how hard UASTC and BC try to find the best result.
     *
     * @param effort from 0 (fastest) to 4 (very slow, default=2)
     */
    public void setEffort(int effort) {
        checkRange("effort", effort, 0, KTX.KTX_PACK_UASTC_MAX_LEVEL);
        this.effort = effort;
    }

    /**
     * Sets the quality of ETC1S. Other encodings ignore it.
     *
     * @param quality from 1 (smallest file) to 255 (best quality, default=128)
     */
    public void setEtc1sQuality(int quality) {
        checkRange("quality", quality, 1, 255);
        this.etc1sQuality = quality;
    }

    /**
     * Gives up some quality of UASTC and BC for smaller files. The size in GPU memory
     * stays the same.
     *
     * @param strength 0 for best quality (default), about 1 for a good balance, up to 10
     */
    public void setRateDistortion(float strength) {
        if (!(strength >= 0 && strength <= 10)) {
            throw new IllegalArgumentException("strength must be between 0 and 10");
        }
        this.rateDistortion = strength;
    }

    /**
     * Sets the Zstandard level for UASTC and BC files. ETC1S has its own compression.
     *
     * @param level from 1 (fastest) to 22 (smallest), or 0 for none (default=18)
     */
    public void setZstdLevel(int level) {
        checkRange("level", level, 0, 22);
        this.zstdLevel = level;
    }

    /**
     * @param mipmaps true to create all mipmaps (default), false to store the image only.
     * Mipmaps that the image already has are not used.
     */
    public void setMipmaps(boolean mipmaps) {
        this.mipmaps = mipmaps;
    }

    /**
     * @param normalMap true if the images are normal maps, so that the normals in the
     * mipmaps keep their length (default=false). Their color space must be linear.
     */
    public void setNormalMap(boolean normalMap) {
        this.normalMap = normalMap;
    }

    /**
     * @param tiling true if the images repeat, so that mipmaps have no seams
     * (default=false)
     */
    public void setTiling(boolean tiling) {
        this.tiling = tiling;
    }

    /**
     * Sets which row the image data starts with. Images that were loaded with
     * {@link com.jme3.asset.TextureKey#isFlipY()}, the default of the engine, start with
     * the bottom row. Images for glTF files and cube maps start with the top row.
     *
     * @param topRowFirst true for top row, false for bottom row (default)
     */
    public void setTopRowFirst(boolean topRowFirst) {
        this.topRowFirst = topRowFirst;
    }

    private static void checkRange(String name, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
        }
    }

    /**
     * Compresses a 2D texture.
     *
     * @param image an uncompressed image with one slice and at most 8 bits per channel
     * @return the content of the KTX2 file
     * @throws IOException if the native library fails
     */
    public byte[] compress(Image image) throws IOException {
        if (image.getData().size() != 1) {
            throw new IllegalArgumentException("Use compressCubeMap or compressArray for several images");
        }
        return compress(Collections.singletonList(image), 1, false);
    }

    /**
     * Compresses a cube map.
     *
     * @param image an image with 6 slices in the order +X, -X, +Y, -Y, +Z, -Z
     * @return the content of the KTX2 file
     * @throws IOException if the native library fails
     */
    public byte[] compressCubeMap(Image image) throws IOException {
        if (image.getData().size() != 6 || image.getWidth() != image.getHeight()) {
            throw new IllegalArgumentException("A cube map needs 6 square slices");
        }
        return compress(Collections.singletonList(image), 6, false);
    }

    /**
     * Compresses images of the same size and format to a texture array.
     *
     * @param layers the layers (not empty)
     * @return the content of the KTX2 file
     * @throws IOException if the native library fails
     */
    public byte[] compressArray(List<Image> layers) throws IOException {
        if (layers.isEmpty()) {
            throw new IllegalArgumentException("A texture array needs at least one layer");
        }
        Image first = layers.get(0);
        for (Image layer : layers) {
            if (layer.getWidth() != first.getWidth() || layer.getHeight() != first.getHeight()
                    || layer.getFormat() != first.getFormat() || layer.getColorSpace() != first.getColorSpace()
                    || layer.getData().size() != 1) {
                throw new IllegalArgumentException("All layers need the same size, format and color space");
            }
        }
        return compress(layers, 1, true);
    }

    private byte[] compress(List<Image> images, int faces, boolean array) throws IOException {
        Image first = images.get(0);
        Image.Format format = first.getFormat();
        if (format.isCompressed() || format.isDepthFormat() || format.isFloatingPont()
                || !ImageRaster.isSupported(format)) {
            throw new IllegalArgumentException("Can't compress images with format " + format);
        }
        boolean srgb = first.getColorSpace() == ColorSpace.sRGB;
        if (srgb && normalMap) {
            throw new IllegalArgumentException("Normal maps must have a linear color space");
        }
        int channels = getChannels(format);
        int width = first.getWidth();
        int height = first.getHeight();
        int levels = mipmaps ? 32 - Integer.numberOfLeadingZeros(Math.max(width, height)) : 1;

        ktxTexture2 texture = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ktxTextureCreateInfo info = ktxTextureCreateInfo.calloc(stack)
                    .vkFormat(getVulkanFormat(channels, srgb))
                    .baseWidth(width).baseHeight(height).baseDepth(1)
                    .numDimensions(2).numLevels(levels).numLayers(images.size()).numFaces(faces)
                    .isArray(array).generateMipmaps(false);
            PointerBuffer pointer = stack.mallocPointer(1);
            check(KTX.ktxTexture2_Create(info, KTX.KTX_TEXTURE_CREATE_ALLOC_STORAGE, pointer), "create texture");
            texture = ktxTexture2.create(pointer.get(0));

            MipmapFilter filter = new MipmapFilter(srgb, normalMap, tiling);
            for (int layer = 0; layer < images.size(); layer++) {
                for (int face = 0; face < faces; face++) {
                    byte[] pixels = readPixels(images.get(layer), face);
                    List<byte[]> data = mipmaps ? filter.createLevels(pixels, width, height)
                            : Collections.singletonList(pixels);
                    for (int level = 0; level < levels; level++) {
                        setImage(texture, level, layer, face, data.get(level), channels);
                    }
                }
            }
            setOrientation(texture, stack);
            encode(texture, channels, stack);
            return write(texture, stack);
        } finally {
            if (texture != null) {
                KTX.ktxTexture2_Destroy(texture);
            }
        }
    }

    /** The number of channels to store. Gray images are stored as RGB, because R8 is red. */
    private static int getChannels(Image.Format format) {
        switch (format) {
            case R8:
                return 1;
            case RG8:
                return 2;
            case RGB8:
            case BGR8:
            case RGB565:
            case Luminance8:
                return 3;
            default:
                return 4;
        }
    }

    private static int getVulkanFormat(int channels, boolean srgb) {
        switch (channels) {
            case 1:
                return srgb ? 15 : 9; // R8
            case 2:
                return srgb ? 22 : 16; // R8G8
            case 3:
                return srgb ? 29 : 23; // R8G8B8
            default:
                return srgb ? 43 : 37; // R8G8B8A8
        }
    }

    private static byte[] readPixels(Image image, int slice) {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] pixels = new byte[Math.multiplyExact(Math.multiplyExact(width, height), 4)];
        ImageRaster raster = ImageRaster.create(image, slice);
        ColorRGBA color = new ColorRGBA();
        int out = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                raster.getPixel(x, y, color);
                pixels[out++] = (byte) Math.round(color.r * 255);
                pixels[out++] = (byte) Math.round(color.g * 255);
                pixels[out++] = (byte) Math.round(color.b * 255);
                pixels[out++] = (byte) Math.round(color.a * 255);
            }
        }
        return pixels;
    }

    private static void setImage(ktxTexture2 texture, int level, int layer, int face, byte[] rgba, int channels)
            throws IOException {
        int count = rgba.length / 4;
        ByteBuffer buffer = MemoryUtil.memAlloc(count * channels);
        try {
            for (int i = 0; i < count; i++) {
                buffer.put(rgba, i * 4, channels);
            }
            buffer.flip();
            check(KTX.ktxTexture_SetImageFromMemory(ktxTexture.create(texture.address()), level, layer, face,
                    buffer), "copy pixels");
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    private void setOrientation(ktxTexture2 texture, MemoryStack stack) throws IOException {
        long metadata = texture.address() + ktxTexture2.KVDATAHEAD;
        KTX.ktxHashList_DeleteKVPair(metadata, "KTXorientation");
        check(KTX.ktxHashList_AddKVPair(metadata, "KTXorientation", stack.ASCII(topRowFirst ? "rd" : "ru")),
                "set orientation");
    }

    private void encode(ktxTexture2 texture, int channels, MemoryStack stack) throws IOException {
        ktxBasisParams params = ktxBasisParams.calloc(stack)
                .structSize(ktxBasisParams.SIZEOF)
                .threadCount(Runtime.getRuntime().availableProcessors());
        if (encoding == Encoding.ETC1S) {
            params.codec(KTX.KTX_BASIS_CODEC_ETC1S)
                    .etc1sCompressionLevel(KTX.KTX_ETC1S_DEFAULT_COMPRESSION_LEVEL)
                    .qualityLevel(etc1sQuality)
                    // Don't use params.normalMap(), it moves X to RGB and Y to alpha.
                    .noEndpointRDO(normalMap).noSelectorRDO(normalMap);
        } else {
            params.codec(KTX.KTX_BASIS_CODEC_UASTC_LDR_4x4)
                    .uastcFlags(effort | (encoding == Encoding.BC ? KTX.KTX_PACK_UASTC_FAVOR_BC7_ERROR : 0))
                    .uastcRDO(rateDistortion > 0)
                    .uastcRDOQualityScalar(rateDistortion);
        }
        check(KTX.ktxTexture2_CompressBasisEx(texture, params), "compress");
        if (encoding == Encoding.BC) {
            int target = channels == 1 ? KTX.KTX_TTF_BC4_R
                    : channels == 2 ? KTX.KTX_TTF_BC5_RG : KTX.KTX_TTF_BC7_RGBA;
            check(KTX.ktxTexture2_TranscodeBasis(texture, target, 0), "convert to BC");
        }
        if (encoding != Encoding.ETC1S && zstdLevel > 0) {
            check(KTX.ktxTexture2_DeflateZstd(texture, zstdLevel), "compress with Zstandard");
        }
    }

    private static byte[] write(ktxTexture2 texture, MemoryStack stack) throws IOException {
        PointerBuffer data = stack.callocPointer(1);
        PointerBuffer size = stack.callocPointer(1);
        check(KTX.ktxTexture2_WriteToMemory(texture, data, size), "write file");
        try {
            byte[] file = new byte[Math.toIntExact(size.get(0))];
            MemoryUtil.memByteBuffer(data.get(0), file.length).get(file);
            return file;
        } finally {
            LibCStdlib.nfree(data.get(0));
        }
    }

    private static void check(int result, String action) throws IOException {
        if (result != KTX.KTX_SUCCESS) {
            throw new IOException("Failed to " + action + ": " + KTX.ktxErrorString(result));
        }
    }
}
