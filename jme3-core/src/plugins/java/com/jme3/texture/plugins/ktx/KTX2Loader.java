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
package com.jme3.texture.plugins.ktx;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import com.jme3.asset.TextureKey;
import com.jme3.math.FastMath;
import com.jme3.renderer.Caps;
import com.jme3.texture.CompressedTextureSupport;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.ImageLevels;
import com.jme3.texture.ImageLevelsKey;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.MipMapGenerator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Loads KTX 2.0 textures: 2D and 3D textures, texture arrays and cube maps, with
 * their mipmaps.
 *
 * <p>Uncompressed, BC, ETC2, EAC and ASTC data is passed on to the GPU, which must
 * support the format. Basis Universal data (ETC1S and UASTC) is converted to the best
 * format that the GPU supports. See {@link CompressedTextureSupport}.
 *
 * <p>Compressed data can't always be flipped. To avoid wrong orientation, load
 * textures with {@link TextureKey#setFlipY(boolean) flipY} set to false, or create
 * files with the origin in the lower left corner
 * ({@code toktx --lower_left_maps_to_s0t0}).
 *
 * <p>With {@link TextureKey#setStreamed(boolean)}, only the small mipmap levels are read
 * at first.
 */
public class KTX2Loader implements AssetLoader {

    private static final Logger logger = Logger.getLogger(KTX2Loader.class.getName());

    private static final byte[] IDENTIFIER = {
        (byte) 0xAB, 'K', 'T', 'X', ' ', '2', '0', (byte) 0xBB, '\r', '\n', 0x1A, '\n'};
    /** Bytes after the file that allow the decoders to read ahead. */
    private static final int PADDING = Math.max(ZstdDecoder.PADDING, Etc1sDecoder.PADDING);
    private static final int HEADER_SIZE = 80;
    private static final int LEVEL_ENTRY_SIZE = 24;
    private static final int MAX_SIZE = 32768;
    private static final int MAX_LEVELS = 16;

    private static final int NO_SUPERCOMPRESSION = 0;
    private static final int BASIS_LZ = 1;
    private static final int ZSTANDARD = 2;
    private static final int ZLIB = 3;

    private static final int MODEL_ETC1S = 163;
    private static final int MODEL_UASTC = 166;
    private static final int TRANSFER_SRGB = 2;

    @Override
    public Object load(AssetInfo info) throws IOException {
        ImageLevelsKey levelsKey = null;
        TextureKey key;
        if (info.getKey() instanceof ImageLevelsKey) {
            levelsKey = (ImageLevelsKey) info.getKey();
            key = levelsKey.getTextureKey();
        } else if (info.getKey() instanceof TextureKey) {
            key = (TextureKey) info.getKey();
        } else {
            throw new IllegalArgumentException("Texture assets must be loaded using a TextureKey");
        }
        Set<Caps> caps = CompressedTextureSupport.getCaps(info.getManager());
        try (InputStream in = info.openStream()) {
            byte[] data = new byte[1 << 16];
            int length = read(in, data, 0, HEADER_SIZE + MAX_LEVELS * LEVEL_ENTRY_SIZE);
            ByteBuffer header = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN);
            int firstLevel = 0;
            if (levelsKey != null) {
                firstLevel = levelsKey.getFirstLevel();
            } else if (key.isStreamed()) {
                firstLevel = chooseFirstLevel(header, caps);
            }
            // The small levels come first, so the rest of the file isn't needed for them.
            long end = firstLevel == 0 ? Long.MAX_VALUE : findEnd(header, firstLevel);
            while (length < end) {
                if (length == data.length - PADDING) {
                    data = Arrays.copyOf(data, Math.multiplyExact(data.length, 2));
                }
                int limit = (int) Math.min(end, data.length - PADDING);
                length = read(in, data, length, limit);
                if (length < limit) {
                    break;
                }
            }

            File file = new File(data, length, key, caps, firstLevel);
            Image image = file.load();
            if (levelsKey != null) {
                if (key.isFlipY() && key.getTextureTypeHint() == Texture.Type.CubeMap) {
                    // Like TextureProcessor
                    Collections.swap(image.getData(), 2, 3);
                }
                return new ImageLevels(image);
            }
            if (firstLevel > 0) {
                image.setMinLod(firstLevel);
                image.setLevelSource(info.getManager(), key);
            }
            return image;
        } catch (IndexOutOfBoundsException | ArithmeticException ex) {
            throw new IOException("Damaged KTX2 file: " + key.getName(), ex);
        }
    }

    /**
     * Reads until the array is filled up to a limit, or the file ends.
     *
     * @return the new number of bytes in the array
     */
    private static int read(InputStream in, byte[] data, int length, int limit) throws IOException {
        int count;
        while (length < limit && (count = in.read(data, length, limit - length)) > 0) {
            length += count;
        }
        return length;
    }

    /**
     * Chooses the largest level to load at first, for a texture that is streamed.
     */
    private static int chooseFirstLevel(ByteBuffer header, Set<Caps> caps) {
        if (caps == null || !caps.contains(Caps.TextureLevelStreaming)
                || !caps.contains(Caps.NonPowerOfTwoTextures) || header.limit() < HEADER_SIZE) {
            return 0;
        }
        int width = header.getInt(20);
        int height = header.getInt(24);
        int depth = header.getInt(28);
        int levels = header.getInt(40);
        if (depth != 0 || levels < 2 || levels > MAX_LEVELS) {
            return 0;
        }
        return ImageLevels.getStartLevel(width, height, levels);
    }

    /**
     * Finds the end of the part of the file that contains the small levels.
     */
    private static long findEnd(ByteBuffer header, int firstLevel) throws IOException {
        int levels = header.getInt(40);
        if (firstLevel >= levels || levels > MAX_LEVELS) {
            throw new IOException("The KTX2 file has no mipmap level " + firstLevel);
        }
        long end = HEADER_SIZE + (long) levels * LEVEL_ENTRY_SIZE;
        end = Math.max(end, (header.getInt(48) & 0xFFFFFFFFL) + (header.getInt(52) & 0xFFFFFFFFL));
        end = Math.max(end, (header.getInt(56) & 0xFFFFFFFFL) + (header.getInt(60) & 0xFFFFFFFFL));
        end = Math.max(end, Math.addExact(header.getLong(64), header.getLong(72)));
        for (int level = firstLevel; level < levels; level++) {
            int entry = HEADER_SIZE + level * LEVEL_ENTRY_SIZE;
            end = Math.max(end, Math.addExact(header.getLong(entry), header.getLong(entry + 8)));
        }
        return end;
    }

    /**
     * One file while it is loaded.
     */
    private static final class File {

        private final byte[] data;
        private final int length;
        private final ByteBuffer in;
        private final TextureKey key;
        private final Set<Caps> caps;
        /** The largest level to load. */
        private final int firstLevel;

        private int vkFormat;
        private int width;
        private int height;
        private int depth;
        private int layers;
        private int faces;
        private int levels;
        private int supercompression;
        private int globalOffset;
        private int globalLength;
        private int colorModel;
        /** What the first two channels mean. */
        private int channel0;
        private int channel1 = -1;
        private String swizzle;
        private ColorSpace colorSpace;
        private boolean flip;

        File(byte[] data, int length, TextureKey key, Set<Caps> caps, int firstLevel) {
            this.data = data;
            this.length = length;
            this.in = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN);
            this.key = key;
            this.caps = caps;
            this.firstLevel = firstLevel;
        }

        private void check(boolean valid, String problem) throws IOException {
            if (!valid) {
                throw new IOException("Cannot load KTX2 file " + key.getName() + ": " + problem);
            }
        }

        Image load() throws IOException {
            readHeader();
            boolean basis = colorModel == MODEL_ETC1S || colorModel == MODEL_UASTC;
            check(basis || vkFormat != 0, "undefined format");
            check(supercompression == BASIS_LZ ? colorModel == MODEL_ETC1S
                    : supercompression == NO_SUPERCOMPRESSION || supercompression == ZSTANDARD
                    || supercompression == ZLIB, "unsupported supercompression scheme " + supercompression);
            check(supercompression == BASIS_LZ || colorModel != MODEL_ETC1S, "ETC1S without BasisLZ");

            if (faces == 6) {
                key.setTextureTypeHint(Texture.Type.CubeMap);
            } else if (depth > 0) {
                key.setTextureTypeHint(Texture.Type.ThreeDimensional);
            } else if (layers > 0) {
                key.setTextureTypeHint(Texture.Type.TwoDimensionalArray);
            }
            return basis ? loadBasis() : loadPlain();
        }

        private void readHeader() throws IOException {
            check(length >= HEADER_SIZE, "the file is too short");
            for (int i = 0; i < IDENTIFIER.length; i++) {
                check(data[i] == IDENTIFIER[i], "not a KTX2 file");
            }
            vkFormat = in.getInt(12);
            width = in.getInt(20);
            height = in.getInt(24);
            depth = in.getInt(28);
            layers = in.getInt(32);
            faces = in.getInt(36);
            levels = in.getInt(40);
            supercompression = in.getInt(44);
            check(width > 0 && width <= MAX_SIZE && height >= 0 && height <= MAX_SIZE && depth >= 0
                    && depth <= MAX_SIZE, "invalid size");
            check(faces == 1 || faces == 6, "invalid number of faces");
            check(layers >= 0 && levels >= 0, "invalid number of images");
            check(faces == 1 || layers == 0, "arrays of cube maps are not supported");
            check(depth == 0 || layers == 0 && faces == 1, "arrays of 3D textures are not supported");
            // 1D textures become 2D textures with a single row.
            height = Math.max(1, height);
            if (levels == 0) {
                // The file asks for mipmaps to be generated.
                key.setGenerateMips(true);
                levels = 1;
            }
            int largest = Math.max(Math.max(width, height), depth);
            check(levels <= 32 - Integer.numberOfLeadingZeros(largest), "too many mipmap levels");
            check(firstLevel < levels, "there is no mipmap level " + firstLevel);

            globalOffset = checkRange(in.getLong(64), in.getLong(72));
            globalLength = (int) in.getLong(72);
            readFormatDescriptor();
            readMetadata();
        }

        private int checkRange(long offset, long size) throws IOException {
            check(offset >= 0 && size >= 0 && offset <= length && size <= length - offset, "the file is truncated");
            return (int) offset;
        }

        private void readFormatDescriptor() throws IOException {
            int offset = checkRange(in.getInt(48) & 0xFFFFFFFFL, in.getInt(52) & 0xFFFFFFFFL);
            int size = in.getInt(52);
            check(size >= 28, "the format description is missing");
            colorModel = data[offset + 12] & 0xFF;
            boolean srgb = (data[offset + 14] & 0xFF) == TRANSFER_SRGB;
            if (size >= 44) {
                channel0 = data[offset + 31] & 15;
            }
            if (size >= 60) {
                channel1 = data[offset + 47] & 15;
            }
            srgb |= VulkanFormats.isSrgb(vkFormat);
            colorSpace = srgb ? ColorSpace.sRGB : ColorSpace.Linear;
        }

        private void readMetadata() throws IOException {
            Map<String, String> metadata = new HashMap<>();
            int offset = checkRange(in.getInt(56) & 0xFFFFFFFFL, in.getInt(60) & 0xFFFFFFFFL);
            int end = offset + in.getInt(60);
            while (offset <= end - 4) {
                int size = in.getInt(offset);
                offset += 4;
                check(size >= 0 && size <= end - offset, "damaged metadata");
                int split = offset;
                while (split < offset + size && data[split] != 0) {
                    split++;
                }
                if (split < offset + size) {
                    String name = new String(data, offset, split - offset, StandardCharsets.UTF_8);
                    String value = new String(data, split + 1, offset + size - split - 1, StandardCharsets.UTF_8);
                    metadata.put(name, value.replace("\0", ""));
                }
                offset += (size + 3) & ~3;
            }
            check(!metadata.containsKey("KTXanimData"), "animations are not supported");
            // The first row is at the top, unless the file says otherwise.
            boolean topFirst = !metadata.getOrDefault("KTXorientation", "rd").startsWith("u", 1);
            // With flipY, the bottom row comes first.
            flip = topFirst == key.isFlipY() && height > 1;
            swizzle = metadata.getOrDefault("KTXswizzle", "rgba");
            if (!swizzle.equals("rgba") && !isGray() && !isGrayAlpha() && !swizzle.equals("rgb1")
                    && !swizzle.equals("rg01") && !swizzle.equals("r001")) {
                logger.log(Level.WARNING, "Ignoring channel order {0} of {1}", new Object[]{swizzle, key});
            }
        }

        private boolean isGray() {
            return swizzle.equals("rrr1");
        }

        private boolean isGrayAlpha() {
            return swizzle.equals("rrrg");
        }

        private int getLevelSize(int size, int level) {
            return Math.max(1, size >> level);
        }

        /**
         * Returns the content of a level after undoing Zstandard or ZLIB compression.
         *
         * @param expectedSize the size in bytes that the images need
         * @param offset receives the start of the level
         * @return an array that contains the level, followed by padding
         */
        private byte[] readLevel(int level, int expectedSize, int[] offset) throws IOException {
            int entry = HEADER_SIZE + level * LEVEL_ENTRY_SIZE;
            long start = in.getLong(entry);
            long size = in.getLong(entry + 8);
            offset[0] = checkRange(start, size);
            if (supercompression == NO_SUPERCOMPRESSION) {
                check(size >= expectedSize, "mipmap level " + level + " is too short");
                return data;
            }
            byte[] result;
            if (supercompression == ZSTANDARD) {
                result = ZstdDecoder.decompress(data, offset[0], (int) size, expectedSize);
            } else {
                result = new byte[expectedSize];
                Inflater inflater = new Inflater();
                try {
                    inflater.setInput(data, offset[0], (int) size);
                    int count = 0;
                    while (count < expectedSize && !inflater.finished()) {
                        int read = inflater.inflate(result, count, expectedSize - count);
                        check(read > 0 || inflater.finished(), "damaged ZLIB data");
                        count += read;
                    }
                    check(count == expectedSize, "mipmap level " + level + " is too short");
                } catch (DataFormatException ex) {
                    throw new IOException("Damaged ZLIB data in " + key.getName(), ex);
                } finally {
                    inflater.end();
                }
            }
            offset[0] = 0;
            return result;
        }

        /**
         * Creates one buffer for each layer or face, for the first level to load and the
         * smaller ones.
         *
         * @param sizes the size of each level
         */
        private List<ByteBuffer> createBuffers(int[] sizes) {
            int total = 0;
            for (int level = firstLevel; level < sizes.length; level++) {
                total = Math.addExact(total, sizes[level]);
            }
            List<ByteBuffer> result = new ArrayList<>();
            for (int i = 0; i < Math.max(1, layers) * faces; i++) {
                result.add(BufferUtils.createByteBuffer(total).order(ByteOrder.LITTLE_ENDIAN));
            }
            return result;
        }

        private Image createImage(Format format, List<ByteBuffer> buffers, int[] sizes) {
            for (ByteBuffer buffer : buffers) {
                buffer.flip();
                buffer.order(ByteOrder.nativeOrder());
            }
            ArrayList<ByteBuffer> list = new ArrayList<>(buffers);
            Image image = new Image(format, width, height, depth, list, sizes.length > 1 ? sizes : null, colorSpace);
            image.setLevels(firstLevel, list);
            return image;
        }

        private Image loadPlain() throws IOException {
            Format source = VulkanFormats.getFormat(vkFormat);
            check(source != null, "unsupported Vulkan format " + vkFormat);
            Format format = source;
            boolean addChannels = false;
            if (vkFormat == VulkanFormats.R8_UNORM || vkFormat == VulkanFormats.R8_SRGB) {
                if (isGray()) {
                    format = Format.Luminance8;
                } else if (colorSpace == ColorSpace.sRGB) {
                    // GPUs have no sRGB format with a single channel.
                    format = Format.RGB8;
                    addChannels = true;
                }
            } else if (vkFormat == VulkanFormats.RG8_UNORM || vkFormat == VulkanFormats.RG8_SRGB) {
                if (isGrayAlpha()) {
                    format = Format.Luminance8Alpha8;
                } else if (colorSpace == ColorSpace.sRGB) {
                    format = Format.RGB8;
                    addChannels = true;
                }
            }
            if (caps != null && format.isCompressed() && !isSupported(format)) {
                logger.log(Level.WARNING, "The GPU does not support the format {0} of {1}. Consider Basis Universal "
                        + "textures, which work on all GPUs.", new Object[]{format, key});
            }
            if (flip && !BlockFlipper.canFlip(format, height, levels)) {
                logger.log(Level.WARNING, "Cannot flip {0} with format {1}. The texture will be upside down. Load it "
                        + "with flipY set to false, or create it with the origin in the lower left corner.",
                        new Object[]{key, format});
                flip = false;
            }

            int[] sizes = new int[levels];
            for (int level = 0; level < levels; level++) {
                sizes[level] = Math.multiplyExact(getLevelSize(Math.max(1, depth), level),
                        format.getDataSize(getLevelSize(width, level), getLevelSize(height, level)));
            }
            checkLayers();
            List<ByteBuffer> buffers = null;
            int[] offset = new int[1];
            for (int level = firstLevel; level < levels; level++) {
                int levelWidth = getLevelSize(width, level);
                int levelHeight = getLevelSize(height, level);
                int slices = getLevelSize(Math.max(1, depth), level);
                int size = source.getDataSize(levelWidth, levelHeight);
                int count = Math.max(1, layers) * faces;
                byte[] bytes = readLevel(level, Math.multiplyExact(Math.multiplyExact(size, slices), count), offset);
                if (buffers == null) {
                    // Allocate memory after checking that the file contains the images.
                    buffers = createBuffers(sizes);
                }
                int position = offset[0];
                for (ByteBuffer out : buffers) {
                    for (int slice = 0; slice < slices; slice++) {
                        if (addChannels) {
                            addChannels(bytes, position, levelWidth, levelHeight, source.getBlockSize(), out);
                        } else {
                            copy(bytes, position, format, levelWidth, levelHeight, out);
                        }
                        position += size;
                    }
                }
            }
            return createImage(format, buffers, sizes);
        }

        /**
         * Rejects files that claim to have more layers than bytes.
         */
        private void checkLayers() throws IOException {
            check(layers <= length, "invalid number of layers");
        }

        private void addChannels(byte[] bytes, int offset, int width, int height, int channels, ByteBuffer out) {
            for (int y = 0; y < height; y++) {
                int row = offset + (flip ? height - 1 - y : y) * width * channels;
                for (int x = 0; x < width; x++) {
                    out.put(bytes[row + x * channels]);
                    out.put(channels > 1 ? bytes[row + x * channels + 1] : 0);
                    out.put((byte) 0);
                }
            }
        }

        private void copy(byte[] bytes, int offset, Format format, int width, int height, ByteBuffer out) {
            int rows = (height + format.getBlockHeight() - 1) / format.getBlockHeight();
            int rowSize = format.getDataSize(width, 1);
            if (!flip) {
                out.put(bytes, offset, rows * rowSize);
                return;
            }
            for (int y = rows - 1; y >= 0; y--) {
                int row = offset + y * rowSize;
                if (format.isCompressed()) {
                    BlockFlipper.flipRow(bytes, row, rowSize, format, Math.min(4, height), out);
                } else {
                    out.put(bytes, row, rowSize);
                }
            }
        }

        private Image loadBasis() throws IOException {
            check(depth == 0, "3D textures with Basis Universal compression are not supported");
            int channels;
            if (colorModel == MODEL_ETC1S) {
                // The second slice has the ids 4 (green) and 15 (alpha).
                channels = channel0 == 3 ? channel1 == 4 ? 2 : 1 : channel1 == 15 ? 4 : 3;
            } else {
                channels = channel0 == 0 ? 3 : channel0 == 4 ? 1 : channel0 == 5 || channel0 == 6 ? 2 : 4;
            }
            BasisTranscoder.Channels use = BasisTranscoder.Channels.COLOR;
            if (channels == 1 && !isGray()) {
                use = BasisTranscoder.Channels.RED;
            } else if (channels == 2 && !isGrayAlpha() && (colorModel == MODEL_ETC1S || channel0 == 5)) {
                use = BasisTranscoder.Channels.RED_GREEN_IN_ALPHA;
            }
            Format target = chooseTarget(channels);
            checkLayers();
            boolean generate = levels == 1 && key.isGenerateMips() && target.isCompressed();
            int targetLevels = generate ? 32 - Integer.numberOfLeadingZeros(Math.max(width, height)) : levels;
            int[] sizes = new int[targetLevels];
            for (int level = 0; level < targetLevels; level++) {
                sizes[level] = target.getDataSize(getLevelSize(width, level), getLevelSize(height, level));
            }

            int count = Math.max(1, layers) * faces;
            BasisTranscoder transcoder = null;
            List<ByteBuffer> buffers = null;
            int[] offset = new int[1];
            int descriptions = globalOffset + 20 + 20 * count * firstLevel;
            for (int level = firstLevel; level < levels; level++) {
                int levelWidth = getLevelSize(width, level);
                int levelHeight = getLevelSize(height, level);
                byte[] bytes = data;
                int size = 0;
                int levelLength = 0;
                if (colorModel == MODEL_ETC1S) {
                    int entry = HEADER_SIZE + level * LEVEL_ENTRY_SIZE;
                    offset[0] = checkRange(in.getLong(entry), in.getLong(entry + 8));
                    levelLength = (int) in.getLong(entry + 8);
                    if (transcoder == null) {
                        transcoder = new BasisTranscoder(data, readPalettes(count), target, use);
                    }
                } else {
                    size = Math.multiplyExact((levelWidth + 3) / 4 * 16, (levelHeight + 3) / 4);
                    bytes = readLevel(level, Math.multiplyExact(size, count), offset);
                    if (transcoder == null || supercompression != NO_SUPERCOMPRESSION) {
                        transcoder = new BasisTranscoder(bytes, null, target, use);
                    }
                }
                if (buffers == null) {
                    buffers = createBuffers(sizes);
                }
                int position = offset[0];
                for (ByteBuffer out : buffers) {
                    if (colorModel == MODEL_ETC1S) {
                        check((in.getInt(descriptions) & 2) == 0, "videos are not supported");
                        int start = in.getInt(descriptions + 4);
                        int sliceLength = in.getInt(descriptions + 8);
                        int alphaStart = in.getInt(descriptions + 12);
                        int alphaLength = in.getInt(descriptions + 16);
                        check(isInside(start, sliceLength, levelLength) && sliceLength > 0
                                && isInside(alphaStart, alphaLength, levelLength), "damaged image description");
                        transcoder.setEtc1sImage(position + start, sliceLength, position + alphaStart, alphaLength,
                                levelWidth, levelHeight);
                        descriptions += 20;
                    } else {
                        transcoder.setUastcImage(position, levelWidth, levelHeight);
                        position += size;
                    }
                    transcoder.transcode(flip, out);
                    if (generate) {
                        generateMipmaps(transcoder, sizes, out);
                    }
                }
            }
            return createImage(target, buffers, sizes);
        }

        private static boolean isInside(int start, int size, int length) {
            return start >= 0 && size >= 0 && start <= length && size <= length - start;
        }

        private Etc1sDecoder readPalettes(int imageCount) throws IOException {
            int endpointCount = in.getShort(globalOffset) & 0xFFFF;
            int selectorCount = in.getShort(globalOffset + 2) & 0xFFFF;
            int endpointLength = in.getInt(globalOffset + 4);
            int selectorLength = in.getInt(globalOffset + 8);
            int tableLength = in.getInt(globalOffset + 12);
            long start = 20 + 20L * imageCount * levels;
            check(endpointLength >= 0 && selectorLength >= 0 && tableLength >= 0
                    && start + endpointLength + selectorLength + tableLength <= globalLength, "damaged palettes");
            return new Etc1sDecoder(data, endpointCount, selectorCount, globalOffset + (int) start, endpointLength,
                    selectorLength, tableLength);
        }

        /**
         * Appends smaller versions of the current image, because GPUs can't generate
         * them for compressed textures.
         */
        private void generateMipmaps(BasisTranscoder transcoder, int[] sizes, ByteBuffer out) throws IOException {
            int[] pixels = transcoder.decode(flip);
            ByteBuffer base = BufferUtils.createByteBuffer(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            base.asIntBuffer().put(pixels);
            Image image = new Image(Format.RGBA8, width, height, base, null, colorSpace);
            MipMapGenerator.generateMipMaps(image);
            ByteBuffer chain = image.getData(0).duplicate().order(ByteOrder.LITTLE_ENDIAN);
            int position = pixels.length * 4;
            for (int level = 1; level < sizes.length; level++) {
                int levelWidth = getLevelSize(width, level);
                int levelHeight = getLevelSize(height, level);
                int[] levelPixels = new int[levelWidth * levelHeight];
                chain.clear();
                chain.position(position);
                chain.asIntBuffer().get(levelPixels);
                transcoder.encode(levelPixels, levelWidth, levelHeight, out);
                position += levelPixels.length * 4;
            }
        }

        /**
         * Chooses the format for Basis Universal data.
         *
         * @param channels the number of channels in the file
         */
        private Format chooseTarget(int channels) {
            boolean etc1s = colorModel == MODEL_ETC1S;
            boolean powerOfTwo = FastMath.isPowerOfTwo(width) && FastMath.isPowerOfTwo(height);
            if (caps == null || !powerOfTwo && !caps.contains(Caps.NonPowerOfTwoTextures)) {
                // The renderer can only scale uncompressed textures.
                return Format.RGBA8;
            }
            if (channels == 1 && !isGray() || channels == 2 && !isGrayAlpha()) {
                if (colorSpace == ColorSpace.sRGB) {
                    // All sRGB formats have three or four channels.
                    return Format.RGBA8;
                }
                Format[] candidates = channels == 1 ? new Format[]{Format.RGTC1, Format.EAC_R11, Format.R8}
                        : new Format[]{Format.RGTC2, Format.EAC_RG11, Format.RG8};
                for (Format candidate : candidates) {
                    if (isSupported(candidate)) {
                        return candidate;
                    }
                }
                return Format.RGBA8;
            }

            boolean alpha = channels == 4 || channels == 2;
            Format s3tc = alpha ? Format.DXT5 : Format.DXT1;
            Format etc = alpha ? Format.ETC2 : Format.ETC1;
            Format[] candidates;
            if (caps.contains(Caps.OpenGLES20)) {
                candidates = new Format[]{Format.ASTC_4x4, Format.BC7_UNORM, etc, s3tc};
            } else {
                // Desktop drivers often emulate the mobile formats without compression.
                candidates = new Format[]{Format.BC7_UNORM, Format.ASTC_4x4, s3tc, etc};
            }
            for (Format candidate : candidates) {
                // ETC1S blocks are ETC1 blocks, so ASTC would only need more memory.
                if (isSupported(candidate) && !(etc1s && candidate == Format.ASTC_4x4)) {
                    return candidate;
                }
            }
            return Format.RGBA8;
        }

        private boolean isSupported(Format format) {
            switch (format) {
                case R8:
                case RG8:
                    return caps.contains(Caps.OpenGL30) || caps.contains(Caps.OpenGLES30);
                case DXT1:
                case DXT1A:
                case DXT3:
                case DXT5:
                    return caps.contains(Caps.TextureCompressionS3TC);
                case RGTC1:
                case RGTC2:
                case SIGNED_RGTC1:
                case SIGNED_RGTC2:
                    return caps.contains(Caps.TextureCompressionRGTC);
                case BC6H_SF16:
                case BC6H_UF16:
                case BC7_UNORM:
                    return caps.contains(Caps.TextureCompressionBPTC);
                case ETC1:
                    return caps.contains(Caps.TextureCompressionETC1) || caps.contains(Caps.TextureCompressionETC2);
                case ETC2:
                case ETC2_ALPHA1:
                case EAC_R11:
                case EAC_RG11:
                case SIGNED_EAC_R11:
                case SIGNED_EAC_RG11:
                    return caps.contains(Caps.TextureCompressionETC2);
                default:
                    return caps.contains(Caps.TextureCompressionASTC);
            }
        }
    }
}
