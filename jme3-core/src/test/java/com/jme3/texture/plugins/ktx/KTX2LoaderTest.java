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
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.renderer.Caps;
import com.jme3.texture.CompressedTextureSupport;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.TextureCubeMap;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.MipMapGenerator;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link KTX2Loader} and its decoders.
 *
 * <p>The files were created with version 4.3.2 of the Khronos command {@code ktx}. The
 * file uastc-modes.ktx2 contains random blocks of all modes. The checksums belong to
 * images that were compared with the output of {@code ktx transcode}: RGBA8, ETC1 and
 * the BC7, ASTC and ETC2 versions of UASTC files have exactly the same pixels.
 */
public class KTX2LoaderTest {

    private static final Caps[] NONE = {};
    private static final Caps[] BC7 = {Caps.NonPowerOfTwoTextures, Caps.TextureCompressionBPTC,
        Caps.TextureCompressionS3TC, Caps.TextureCompressionRGTC, Caps.TextureCompressionETC2,
        Caps.TextureCompressionASTC};
    private static final Caps[] BC1 = {Caps.NonPowerOfTwoTextures, Caps.TextureCompressionS3TC,
        Caps.TextureCompressionRGTC};
    private static final Caps[] MOBILE = {Caps.NonPowerOfTwoTextures, Caps.OpenGLES20, Caps.OpenGLES30,
        Caps.TextureCompressionETC2, Caps.TextureCompressionASTC};
    private static final Caps[] ETC = {Caps.NonPowerOfTwoTextures, Caps.OpenGLES20, Caps.OpenGLES30,
        Caps.TextureCompressionETC2};

    private static byte[] readResource(String name) throws IOException {
        try (InputStream in = KTX2LoaderTest.class.getResourceAsStream(name)) {
            return in.readAllBytes();
        }
    }

    private static Image load(byte[] file, TextureKey key, Caps... caps) throws IOException {
        AssetManager manager = new DesktopAssetManager();
        if (caps.length > 0) {
            CompressedTextureSupport.register(manager, Arrays.asList(caps));
        }
        return (Image) new KTX2Loader().load(new AssetInfo(manager, key) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(file);
            }
        });
    }

    private static Image load(byte[] file, boolean flip, Caps... caps) throws IOException {
        return load(file, new TextureKey("test.ktx2", flip), caps);
    }

    private static byte[] getBytes(Image image, int slice) {
        ByteBuffer buffer = image.getData(slice).duplicate();
        buffer.clear();
        byte[] result = new byte[buffer.remaining()];
        buffer.get(result);
        return result;
    }

    private static void check(String file, Format format, long checksum, long flippedChecksum, Caps... caps)
            throws IOException {
        byte[] data = readResource(file);
        for (boolean flip : new boolean[]{false, true}) {
            Image image = load(data, flip, caps);
            assertEquals(format, image.getFormat(), file);
            CRC32 crc = new CRC32();
            for (int i = 0; i < image.getData().size(); i++) {
                crc.update(getBytes(image, i));
            }
            assertEquals(Long.toHexString(flip ? flippedChecksum : checksum), Long.toHexString(crc.getValue()),
                    file + " as " + format + (flip ? ", flipped" : ""));
        }
    }

    @Test
    public void testExactFormats() throws IOException {
        check("uastc.ktx2", Format.RGBA8, 0x2D40430DL, 0xC379C121L, NONE);
        check("uastc.ktx2", Format.BC7_UNORM, 0xA472862AL, 0xC235A6DDL, BC7);
        check("uastc.ktx2", Format.ASTC_4x4, 0xAA567B3AL, 0x67A47B14L, MOBILE);
        check("uastc.ktx2", Format.ETC2, 0xE2766011L, 0xE253899AL, ETC);
        check("uastc-modes.ktx2", Format.RGBA8, 0xBBEC49F6L, 0x70195592L, NONE);
        check("uastc-modes.ktx2", Format.BC7_UNORM, 0xE9A8576FL, 0x1C7FD4C2L, BC7);
        check("uastc-modes.ktx2", Format.ASTC_4x4, 0x28E2E00FL, 0xB9DDCE8BL, MOBILE);
        check("uastc-modes.ktx2", Format.ETC2, 0x4B1B8763L, 0x1C481068L, ETC);
        check("uastc-array.ktx2", Format.RGBA8, 0x8DD7DC33L, 0x336226C0L, NONE);
        check("uastc-array.ktx2", Format.BC7_UNORM, 0x868CBA00L, 0x6E35A61BL, BC7);
        check("uastc-array.ktx2", Format.ASTC_4x4, 0xF8FDCA01L, 0xB082853FL, MOBILE);
        check("uastc-array.ktx2", Format.ETC2, 0x7282EFBDL, 0x44657036L, ETC);
        check("uastc-odd-size.ktx2", Format.RGBA8, 0xB4F0892BL, 0xA4C24A65L, NONE);
        check("uastc-odd-size.ktx2", Format.BC7_UNORM, 0xC5D4FAA8L, 0xC992A3E6L, BC7);
        check("uastc-odd-size.ktx2", Format.ASTC_4x4, 0xF70CD48FL, 0xB1DF9BB2L, MOBILE);
        check("uastc-odd-size.ktx2", Format.ETC1, 0x7F5FC79BL, 0x497B5C48L, ETC);
        check("etc1s.ktx2", Format.RGBA8, 0xF888F902L, 0x4A8E20C5L, NONE);
        check("etc1s.ktx2", Format.BC7_UNORM, 0xDF32185BL, 0x112ADB4EL, BC7);
        check("etc1s.ktx2", Format.ETC2, 0x83A18AF1L, 0x695F8806L, ETC);
        check("etc1s-cube.ktx2", Format.RGBA8, 0x9466973CL, 0x29EC4B87L, NONE);
        check("etc1s-cube.ktx2", Format.BC7_UNORM, 0x715D06FAL, 0x2E4CB55DL, BC7);
        check("etc1s-cube.ktx2", Format.ETC2, 0xEB081A88L, 0x50738EE0L, ETC);
        check("etc1s-rg.ktx2", Format.RGBA8, 0x64C0F19FL, 0xE98D7BCFL, NONE);
    }

    /**
     * Compares the formats that lose quality with the original pixels.
     */
    @Test
    public void testLossyFormats() throws IOException {
        for (boolean flip : new boolean[]{false, true}) {
            checkQuality("uastc.ktx2", flip, Format.DXT5, 31, BC1);
            checkQuality("etc1s.ktx2", flip, Format.DXT5, 44, BC1);
            checkQuality("etc1s-rg.ktx2", flip, Format.RGTC2, 48, BC1);
            checkQuality("etc1s-rg.ktx2", flip, Format.EAC_RG11, 48, ETC);
        }
    }

    private static void checkQuality(String file, boolean flip, Format format, double minimum, Caps... caps)
            throws IOException {
        byte[] data = readResource(file);
        Image expected = load(data, flip, NONE);
        Image image = load(data, flip, caps);
        assertEquals(format, image.getFormat());
        byte[] pixels = getBytes(expected, 0);
        ByteBuffer blocks = ByteBuffer.wrap(getBytes(image, 0)).order(ByteOrder.LITTLE_ENDIAN);
        int width = image.getWidth();
        int channels = format == Format.DXT5 ? 4 : 2;
        long error = 0;
        for (int block = 0; block < width * image.getHeight() / 16; block++) {
            long first = blocks.getLong(block * 16);
            long second = blocks.getLong(block * 16 + 8);
            for (int i = 0; i < 16; i++) {
                int x = block * 4 % width + (i & 3);
                int y = block * 4 / width * 4 + (i >> 2);
                int[] color;
                if (format == Format.DXT5) {
                    color = decodeBc1(second, i);
                    color[3] = decodeBc4(first, i);
                } else if (format == Format.RGTC2) {
                    color = new int[]{decodeBc4(first, i), decodeBc4(second, i)};
                } else {
                    color = new int[]{decodeEac(first, i), decodeEac(second, i)};
                }
                for (int c = 0; c < channels; c++) {
                    int delta = color[c] - (pixels[(y * width + x) * 4 + c] & 0xFF);
                    error += delta * delta;
                }
            }
        }
        double mean = error / (double) (width * image.getHeight() * channels);
        double quality = 10 * Math.log10(255 * 255 / mean);
        assertTrue(quality > minimum, file + " as " + format + " has only " + quality + " dB");
    }

    private static int[] decodeBc1(long block, int pixel) {
        int[] end = {(int) block & 0xFFFF, (int) (block >> 16) & 0xFFFF};
        int code = (int) (block >>> (32 + 2 * pixel)) & 3;
        int weight = new int[]{0, 3, 1, 2}[code];
        int[] result = new int[4];
        int[] shifts = {11, 5, 0};
        for (int c = 0; c < 3; c++) {
            int max = c == 1 ? 63 : 31;
            int a = (end[0] >> shifts[c] & max) * 255 / max;
            int b = (end[1] >> shifts[c] & max) * 255 / max;
            result[c] = (a * (3 - weight) + b * weight) / 3;
        }
        return result;
    }

    private static int decodeBc4(long block, int pixel) {
        int a = (int) block & 0xFF;
        int b = (int) (block >> 8) & 0xFF;
        int code = (int) (block >>> (16 + 3 * pixel)) & 7;
        assertTrue(a >= b);
        int weight = code == 0 ? 0 : code == 1 ? 7 : code - 1;
        return (a * (7 - weight) + b * weight) / 7;
    }

    private static int decodeEac(long block, int pixel) {
        long value = Long.reverseBytes(block);
        int base = (int) (value >>> 56);
        int multiplier = (int) (value >>> 52) & 15;
        int table = (int) (value >>> 48) & 15;
        int position = (pixel & 3) * 4 + (pixel >> 2);
        int code = (int) (value >>> (45 - 3 * position)) & 7;
        return Math.max(0, Math.min(255, base + multiplier * BlockEncoder.EAC_MODIFIERS[table][code]));
    }

    @Test
    public void testFlippedPixels() throws IOException {
        for (String file : new String[]{"uastc-odd-size.ktx2", "etc1s.ktx2"}) {
            Image image = load(readResource(file), false, NONE);
            byte[] original = getBytes(image, 0);
            byte[] flipped = getBytes(load(readResource(file), true, NONE), 0);
            int width = image.getWidth();
            int height = image.getHeight();
            for (int y = 0; y < height; y++) {
                assertArrayEquals(Arrays.copyOfRange(original, y * width * 4, (y + 1) * width * 4),
                        Arrays.copyOfRange(flipped, (height - 1 - y) * width * 4, (height - y) * width * 4));
            }
        }
    }

    @Test
    public void testChooseFormat() throws IOException {
        byte[] color = readResource("etc1s.ktx2");
        assertEquals(Format.ETC2, load(color, false, MOBILE).getFormat());
        assertEquals(Format.BC7_UNORM, load(color, false, BC7).getFormat());
        assertEquals(Format.RGBA8, load(color, false, Caps.TextureCompressionETC1).getFormat());
        byte[] oddSize = readResource("uastc-odd-size.ktx2");
        assertEquals(Format.ASTC_4x4, load(oddSize, false, MOBILE).getFormat());
        assertEquals(Format.ETC1, load(oddSize, false, ETC).getFormat());
        assertEquals(Format.RGBA8, load(oddSize, false, Caps.TextureCompressionBPTC).getFormat());
        assertEquals(Format.RG8, load(readResource("etc1s-rg.ktx2"), false, Caps.NonPowerOfTwoTextures,
                Caps.OpenGL30).getFormat());
        assertEquals(ColorSpace.sRGB, load(color, false, BC7).getColorSpace());
        assertEquals(ColorSpace.Linear, load(readResource("etc1s-rg.ktx2"), false, BC7).getColorSpace());
    }

    @Test
    public void testAssetManager() {
        AssetManager manager = new DesktopAssetManager(true);
        CompressedTextureSupport.register(manager, Arrays.asList(BC7));
        String folder = "com/jme3/texture/plugins/ktx/";
        manager.registerLocator("/", ClasspathLocator.class);
        Texture array = manager.loadTexture(folder + "uastc-array.ktx2");
        assertInstanceOf(TextureArray.class, array);
        assertEquals(3, array.getImage().getData().size());
        assertEquals(Format.BC7_UNORM, array.getImage().getFormat());
        assertEquals(Texture.MinFilter.Trilinear, array.getMinFilter());
        Texture cube = manager.loadTexture(folder + "etc1s-cube.ktx2");
        assertInstanceOf(TextureCubeMap.class, cube);
        assertEquals(6, cube.getImage().getData().size());
        assertInstanceOf(Texture2D.class, manager.loadTexture(folder + "etc1s.ktx2"));
    }

    @Test
    public void testGenerateMipmaps() throws IOException {
        TextureKey key = new TextureKey("test.ktx2", false);
        key.setGenerateMips(true);
        byte[] file = readResource("etc1s-rg.ktx2");
        assertNull(load(file, false, BC7).getMipMapSizes());
        Image image = load(file, key, BC7);
        assertArrayEquals(new int[]{4096, 1024, 256, 64, 16, 16, 16}, image.getMipMapSizes());

        Image expected = load(file, false, NONE);
        MipMapGenerator.generateMipMaps(expected);
        byte[] pixels = getBytes(expected, 0);
        ByteBuffer blocks = ByteBuffer.wrap(getBytes(image, 0)).order(ByteOrder.LITTLE_ENDIAN);
        // Compare the first block of the second level.
        for (int i = 0; i < 16; i++) {
            int pixel = (64 * 64 + (i >> 2) * 32 + (i & 3)) * 4;
            assertEquals(pixels[pixel] & 0xFF, decodeBc4(blocks.getLong(4096), i), 12);
            assertEquals(pixels[pixel + 1] & 0xFF, decodeBc4(blocks.getLong(4104), i), 12);
        }
    }

    @Test
    public void testZstandard() throws IOException {
        byte[] expected = createSampleData();
        for (String file : new String[]{"level1.zst", "level19.zst"}) {
            byte[] compressed = readResource(file);
            byte[] padded = Arrays.copyOf(compressed, compressed.length + ZstdDecoder.PADDING);
            byte[] result = ZstdDecoder.decompress(padded, 0, compressed.length, expected.length);
            assertArrayEquals(expected, Arrays.copyOf(result, expected.length));
            assertThrows(IOException.class,
                    () -> ZstdDecoder.decompress(padded, 0, compressed.length, expected.length + 1));
        }
    }

    /**
     * Creates the content of the Zstandard files: numbers, random bytes and runs.
     */
    private static byte[] createSampleData() {
        Random random = new Random(1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (out.size() < 150000) {
            for (int i = 0; i < 300; i++) {
                String word = Integer.toString((int) Math.abs(random.nextGaussian() * 200), 36) + ' ';
                out.write(word.getBytes(StandardCharsets.US_ASCII), 0, word.length());
            }
            for (int i = random.nextInt(300); i >= 0; i--) {
                out.write((int) Math.abs(random.nextGaussian() * 20));
            }
            for (int i = random.nextInt(20000); i >= 0; i--) {
                out.write(7);
            }
        }
        return out.toByteArray();
    }

    /**
     * Creates a file without supercompression whose content counts up.
     */
    private static byte[] createFile(int vkFormat, int width, int height, int depth, int layers, int faces,
            int levels, int totalSize, String metadata) {
        byte[] keyValue = metadata.getBytes(StandardCharsets.UTF_8);
        int descriptor = 80 + levels * 24;
        int metadataOffset = descriptor + 44;
        int start = metadataOffset + 4 + (keyValue.length + 3) / 4 * 4;
        ByteBuffer out = ByteBuffer.allocate(start + totalSize).order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[]{(byte) 0xAB, 'K', 'T', 'X', ' ', '2', '0', (byte) 0xBB, '\r', '\n', 0x1A, '\n'});
        out.putInt(vkFormat).putInt(1).putInt(width).putInt(height).putInt(depth).putInt(layers).putInt(faces)
                .putInt(levels).putInt(0).putInt(descriptor).putInt(44).putInt(metadataOffset)
                .putInt(keyValue.length == 0 ? 0 : 4 + keyValue.length);
        Format format = VulkanFormats.getFormat(vkFormat);
        int end = start + totalSize;
        for (int level = 0; level < levels; level++) {
            // The smallest level comes first.
            int size = format.getDataSize(Math.max(1, width >> level), Math.max(1, height >> level))
                    * Math.max(1, depth >> level) * Math.max(1, layers) * faces;
            end -= size;
            out.putLong(80 + level * 24, end);
            out.putLong(88 + level * 24, size);
            out.putLong(96 + level * 24, size);
        }
        out.putInt(descriptor, 44);
        out.put(descriptor + 12, (byte) 1);
        out.put(descriptor + 14, (byte) 1);
        out.putInt(metadataOffset, keyValue.length);
        for (int i = 0; i < keyValue.length; i++) {
            out.put(metadataOffset + 4 + i, keyValue[i]);
        }
        for (int i = 0; i < totalSize; i++) {
            out.put(start + i, (byte) i);
        }
        return out.array();
    }

    @Test
    public void testUncompressed() throws IOException {
        // 4x2 RGB array with two layers and two levels: 24 + 6 bytes per layer
        byte[] file = createFile(23, 4, 2, 0, 2, 1, 2, 60, "");
        TextureKey key = new TextureKey("test.ktx2", false);
        Image image = load(file, key);
        assertEquals(Texture.Type.TwoDimensionalArray, key.getTextureTypeHint());
        assertEquals(Format.RGB8, image.getFormat());
        assertEquals(ColorSpace.Linear, image.getColorSpace());
        assertArrayEquals(new int[]{24, 6}, image.getMipMapSizes());
        byte[] layer = getBytes(image, 1);
        assertEquals(36, layer[0]);
        assertEquals(6, layer[24]);
        layer = getBytes(load(file, true), 1);
        assertEquals(48, layer[0]);
        assertEquals(36, layer[12]);

        // The file already has the origin at the bottom.
        file = createFile(23, 4, 2, 0, 0, 1, 1, 24, "KTXorientation\0ru\0");
        assertEquals(0, getBytes(load(file, true), 0)[0]);
        assertEquals(12, getBytes(load(file, false), 0)[0]);

        // 3D texture: all slices of a level are together.
        file = createFile(9, 4, 4, 4, 0, 1, 3, 73, "");
        key = new TextureKey("test.ktx2", false);
        image = load(file, key);
        assertEquals(Texture.Type.ThreeDimensional, key.getTextureTypeHint());
        assertEquals(4, image.getDepth());
        assertArrayEquals(new int[]{64, 8, 1}, image.getMipMapSizes());
        assertEquals(9, getBytes(image, 0)[0]);
        assertEquals(9 + 16, getBytes(image, 0)[16]);
        assertEquals(9 + 12, getBytes(load(file, true), 0)[0]);

        // Gray
        file = createFile(9, 4, 4, 0, 0, 1, 1, 16, "KTXswizzle\0rrr1\0");
        assertEquals(Format.Luminance8, load(file, false).getFormat());
        // GPUs have no sRGB format with one channel.
        file = createFile(15, 4, 4, 0, 0, 1, 1, 16, "");
        image = load(file, false);
        assertEquals(Format.RGB8, image.getFormat());
        assertEquals(ColorSpace.sRGB, image.getColorSpace());
        assertArrayEquals(new byte[]{0, 0, 0, 1, 0, 0}, Arrays.copyOf(getBytes(image, 0), 6));

        // Zero levels ask for generated mipmaps.
        file = createFile(37, 4, 4, 0, 0, 1, 1, 64, "");
        file[40] = 0;
        key = new TextureKey("test.ktx2", false);
        assertNull(load(file, key).getMipMapSizes());
        assertTrue(key.isGenerateMips());
    }

    @Test
    public void testCompressed() throws IOException {
        // 8x8 BC1 with all mipmaps
        byte[] file = createFile(131, 8, 8, 0, 0, 1, 4, 56, "");
        Image image = load(file, false, BC1);
        assertEquals(Format.DXT1, image.getFormat());
        assertArrayEquals(new int[]{32, 8, 8, 8}, image.getMipMapSizes());
        assertEquals(24, getBytes(image, 0)[0]);
        byte[] flipped = getBytes(load(file, true, BC1), 0);
        // The third block has the bytes 40 to 47, with the colors first.
        assertArrayEquals(new byte[]{40, 41, 42, 43, 47, 46, 45, 44}, Arrays.copyOf(flipped, 8));
        // Two rows of pixels, then a single one
        assertArrayEquals(new byte[]{8, 9, 10, 11, 13, 12, 14, 15}, Arrays.copyOfRange(flipped, 40, 48));
        assertArrayEquals(new byte[]{0, 1, 2, 3, 4, 5, 6, 7}, Arrays.copyOfRange(flipped, 48, 56));

        // ASTC can't be flipped.
        file = createFile(166, 10, 7, 0, 0, 6, 1, 6 * 64, "");
        TextureKey key = new TextureKey("test.ktx2", true);
        image = load(file, key, MOBILE);
        assertEquals(Texture.Type.CubeMap, key.getTextureTypeHint());
        assertEquals(Format.ASTC_6x6, image.getFormat());
        assertEquals(ColorSpace.sRGB, image.getColorSpace());
        assertEquals(6, image.getData().size());
        assertEquals(64, getBytes(image, 1)[0]);
    }

    /**
     * Damaged files must fail with an exception that the asset manager expects.
     */
    @Test
    public void testDamagedFiles() throws IOException {
        Random random = new Random(1);
        String[] files = {"uastc.ktx2", "uastc-odd-size.ktx2", "etc1s.ktx2", "etc1s-cube.ktx2", "etc1s-rg.ktx2"};
        int failed = 0;
        for (String name : files) {
            byte[] original = readResource(name);
            for (int i = 0; i < 400; i++) {
                byte[] file = original.clone();
                if (i % 4 == 0) {
                    file = Arrays.copyOf(file, random.nextInt(file.length));
                } else {
                    // Don't change the size, because large images are valid.
                    int position = i % 4 == 1 ? 28 + random.nextInt(300) : 28 + random.nextInt(file.length - 28);
                    file[position] = (byte) random.nextInt();
                }
                try {
                    load(file, random.nextBoolean(), i % 2 == 0 ? BC7 : NONE);
                } catch (IOException ex) {
                    failed++;
                }
            }
        }
        assertTrue(failed > 1000, "only " + failed + " files failed");
    }
}
