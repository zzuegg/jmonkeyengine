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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.texture.CompressedTextureSupport;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.texture.plugins.ktx.KTX2Loader;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compresses images and compares what the engine loads with the source.
 */
public class TextureCompressorTest {

    @Test
    public void testBasisKeepsColors() throws IOException {
        for (Format format : new Format[]{Format.RGB8, Format.BGR8, Format.RGBA8, Format.ABGR8}) {
            for (ColorSpace colorSpace : ColorSpace.values()) {
                Image source = createImage(format, 61, 38, colorSpace, 0);
                TextureCompressor compressor = new TextureCompressor();
                Image loaded = load(compressor.compress(source), true);
                assertEquals(colorSpace, loaded.getColorSpace());
                assertEquals(6, loaded.getMipMapSizes().length);
                assertTrue(getPsnr(source, 0, loaded, 0) > 40);

                compressor.setEncoding(TextureCompressor.Encoding.ETC1S);
                assertTrue(getPsnr(source, 0, load(compressor.compress(source), true), 0) > 28);
            }
        }
    }

    @Test
    public void testNormalMapsKeepAllChannels() throws IOException {
        Image source = createImage(Format.RGB8, 4, 4, ColorSpace.Linear, 0);
        ImageRaster raster = ImageRaster.create(source);
        ColorRGBA normal = new ColorRGBA(0.8f, 0.5f, 0.9f, 1);
        for (int i = 0; i < 16; i++) {
            raster.setPixel(i % 4, i / 4, normal);
        }
        TextureCompressor compressor = new TextureCompressor();
        compressor.setNormalMap(true);
        for (TextureCompressor.Encoding encoding : new TextureCompressor.Encoding[]{
            TextureCompressor.Encoding.UASTC, TextureCompressor.Encoding.ETC1S}) {
            compressor.setEncoding(encoding);
            compressor.setEtc1sQuality(255);
            ColorRGBA loaded = ImageRaster.create(load(compressor.compress(source), true)).getPixel(1, 1);
            assertEquals(normal.r, loaded.r, 0.03f);
            assertEquals(normal.g, loaded.g, 0.03f);
            assertEquals(normal.b, loaded.b, 0.03f);
        }
    }

    @Test
    public void testRowOrder() throws IOException {
        Image source = createImage(Format.RGBA8, 32, 32, ColorSpace.sRGB, 0);
        TextureCompressor compressor = new TextureCompressor();
        // The data starts with the bottom row, as in images loaded with flipY.
        assertTrue(getPsnr(source, 0, load(compressor.compress(source), true), 0) > 35);
        assertTrue(getPsnr(source, 0, load(compressor.compress(source), false), 0) < 25);
        compressor.setTopRowFirst(true);
        assertTrue(getPsnr(source, 0, load(compressor.compress(source), false), 0) > 35);
        assertTrue(getPsnr(source, 0, load(compressor.compress(source), true), 0) < 25);
    }

    @Test
    public void testDesktopFormats() throws IOException {
        TextureCompressor compressor = new TextureCompressor();
        compressor.setEncoding(TextureCompressor.Encoding.BC);
        checkFormat(compressor, Format.RGB8, Format.BC7_UNORM, 16);
        checkFormat(compressor, Format.RGBA8, Format.BC7_UNORM, 16);
        checkFormat(compressor, Format.RG8, Format.RGTC2, 16);
        checkFormat(compressor, Format.R8, Format.RGTC1, 8);
    }

    private static void checkFormat(TextureCompressor compressor, Format source, Format expected, int blockSize)
            throws IOException {
        for (int zstdLevel : new int[]{0, 3}) {
            compressor.setZstdLevel(zstdLevel);
            Image image = load(compressor.compress(createImage(source, 16, 8, ColorSpace.Linear, 0)), true,
                    Caps.OpenGL20, Caps.TextureCompressionBPTC, Caps.TextureCompressionRGTC);
            assertEquals(expected, image.getFormat());
            assertArrayEquals(new int[]{8 * blockSize, 2 * blockSize, blockSize, blockSize, blockSize},
                    image.getMipMapSizes());
        }
    }

    @Test
    public void testCubeMapAndArray() throws IOException {
        ArrayList<ByteBuffer> faces = new ArrayList<>();
        List<Image> layers = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Image image = createImage(Format.RGBA8, 16, 16, ColorSpace.sRGB, i);
            faces.add(image.getData(0));
            layers.add(image);
        }
        Image cube = new Image(Format.RGBA8, 16, 16, 0, faces, null, ColorSpace.sRGB);
        TextureCompressor compressor = new TextureCompressor();
        compressor.setTopRowFirst(true);
        TextureKey key = new TextureKey("test.ktx2", false);
        Image loadedCube = load(compressor.compressCubeMap(cube), key);
        assertEquals(Texture.Type.CubeMap, key.getTextureTypeHint());
        Image loadedArray = load(compressor.compressArray(layers), key);
        assertEquals(Texture.Type.TwoDimensionalArray, key.getTextureTypeHint());
        for (int i = 0; i < 6; i++) {
            assertTrue(getPsnr(layers.get(i), 0, loadedCube, i) > 30);
            assertTrue(getPsnr(layers.get(i), 0, loadedArray, i) > 30);
        }
        assertThrows(IllegalArgumentException.class, () -> compressor.compress(cube));
        assertThrows(IllegalArgumentException.class, () -> compressor.compressCubeMap(layers.get(0)));
    }

    @Test
    public void testUnsupportedImages() {
        TextureCompressor compressor = new TextureCompressor();
        ByteBuffer data = BufferUtils.createByteBuffer(16 * 16);
        assertThrows(IllegalArgumentException.class,
                () -> compressor.compress(new Image(Format.RGB32F, 4, 4, data, ColorSpace.Linear)));
        assertThrows(IllegalArgumentException.class,
                () -> compressor.compress(new Image(Format.DXT5, 4, 4, data, ColorSpace.sRGB)));
        compressor.setNormalMap(true);
        assertThrows(IllegalArgumentException.class,
                () -> compressor.compress(createImage(Format.RGB8, 4, 4, ColorSpace.sRGB, 0)));
    }

    @Test
    public void testMipmapsKeepBrightness() {
        byte[] checkers = new byte[16 * 16 * 4];
        for (int i = 0; i < 256; i++) {
            Arrays.fill(checkers, i * 4, i * 4 + 3, (byte) ((i + i / 16) % 2 * 255));
            checkers[i * 4 + 3] = (byte) 255;
        }
        // Half of the light is 188 in sRGB.
        for (boolean srgb : new boolean[]{false, true}) {
            List<byte[]> levels = new MipmapFilter(srgb, false, true).createLevels(checkers, 16, 16);
            assertEquals(5, levels.size());
            for (int level = 1; level < 5; level++) {
                for (int i = 0; i < levels.get(level).length; i += 4) {
                    assertEquals(srgb ? 188 : 128, levels.get(level)[i] & 0xff, 1);
                    assertEquals(255, levels.get(level)[i + 3] & 0xff);
                }
            }
        }
    }

    @Test
    public void testMipmapsHaveNoHalos() {
        byte[] pixels = new byte[32 * 32 * 4];
        for (int i = 0; i < 1024; i++) {
            Arrays.fill(pixels, i * 4, i * 4 + 3, (byte) ((i % 32 + i / 32) % 13 < 6 ? 50 : 200));
            pixels[i * 4 + 3] = (byte) 255;
        }
        for (byte[] level : new MipmapFilter(true, false, false).createLevels(pixels, 32, 32)) {
            for (int i = 0; i < level.length; i += 4) {
                assertTrue((level[i] & 0xff) >= 50 && (level[i] & 0xff) <= 200);
            }
        }
    }

    @Test
    public void testMipmapsOfOddSizes() {
        byte[] pixels = new byte[7 * 5 * 4];
        Arrays.fill(pixels, (byte) 100);
        List<byte[]> levels = new MipmapFilter(true, false, false).createLevels(pixels, 7, 5);
        assertEquals(3, levels.size());
        assertEquals(3 * 2 * 4, levels.get(1).length);
        assertEquals(4, levels.get(2).length);
        for (byte[] level : levels) {
            for (byte value : level) {
                assertEquals(100, value, 1);
            }
        }
    }

    @Test
    public void testTransparentColorsDoNotBleed() {
        byte[] pixels = new byte[8 * 8 * 4];
        for (int i = 0; i < 64; i++) {
            boolean opaque = i / 8 % 2 == 0;
            pixels[i * 4 + 1] = (byte) (opaque ? 200 : 0);
            pixels[i * 4] = (byte) (opaque ? 0 : 255);
            pixels[i * 4 + 3] = (byte) (opaque ? 255 : 0);
        }
        byte[] level = new MipmapFilter(true, false, true).createLevels(pixels, 8, 8).get(1);
        for (int i = 0; i < level.length; i += 4) {
            assertEquals(200, level[i + 1] & 0xff, 1);
            assertEquals(128, level[i + 3] & 0xff, 1);
            assertTrue((level[i] & 0xff) < 20);
        }
    }

    @Test
    public void testNormalsKeepTheirLength() {
        byte[] pixels = new byte[16 * 16 * 4];
        for (int i = 0; i < 256; i++) {
            double x = Math.sin(i) * 0.8;
            pixels[i * 4] = (byte) Math.round((x * 0.5 + 0.5) * 255);
            pixels[i * 4 + 1] = (byte) 128;
            pixels[i * 4 + 2] = (byte) Math.round((Math.sqrt(1 - x * x) * 0.5 + 0.5) * 255);
        }
        for (byte[] level : new MipmapFilter(false, true, false).createLevels(pixels, 16, 16)) {
            for (int i = 0; i < level.length; i += 4) {
                double length = 0;
                for (int c = 0; c < 3; c++) {
                    double value = (level[i + c] & 0xff) / 255.0 * 2 - 1;
                    length += value * value;
                }
                assertEquals(1, Math.sqrt(length), 0.02);
            }
        }
    }

    @Test
    public void testCommandLine(@TempDir Path folder) throws IOException {
        BufferedImage image = new BufferedImage(8, 4,
                BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 8; x++) {
            image.setRGB(x, 0, 0xff0000); // red top row
        }
        ImageIO.write(image, "png", folder.resolve("red.top.png").toFile());
        CompressTextures.main(new String[]{"--no-mipmaps", folder.toString()});
        Image loaded = load(Files.readAllBytes(folder.resolve("red.top.ktx2")), true);
        assertEquals(ColorSpace.sRGB, loaded.getColorSpace());
        assertTrue(ImageRaster.create(loaded).getPixel(3, 3).r > 0.9f);
        assertTrue(ImageRaster.create(loaded).getPixel(3, 0).r < 0.1f);
    }

    /** Creates smooth colors that are different in each corner and for each seed. */
    private static Image createImage(Format format, int width, int height, ColorSpace colorSpace, int seed) {
        ByteBuffer data = BufferUtils.createByteBuffer(width * height * format.getBitsPerPixel() / 8);
        Image image = new Image(format, width, height, data, null, colorSpace);
        ImageRaster raster = ImageRaster.create(image);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float u = (float) x / width;
                float v = (float) y / height;
                float w = (float) Math.sin(u * 3 + v * 2 + seed) * 0.5f + 0.5f;
                raster.setPixel(x, y, new ColorRGBA(u, v, w, 1 - v * 0.5f));
            }
        }
        return image;
    }

    private static double getPsnr(Image a, int sliceA, Image b, int sliceB) {
        assertEquals(a.getWidth(), b.getWidth());
        assertEquals(a.getHeight(), b.getHeight());
        ImageRaster rasterA = ImageRaster.create(a, sliceA);
        ImageRaster rasterB = ImageRaster.create(b, sliceB);
        double sum = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                float[] colorA = rasterA.getPixel(x, y).getColorArray();
                float[] colorB = rasterB.getPixel(x, y).getColorArray();
                for (int c = 0; c < 4; c++) {
                    sum += (colorA[c] - colorB[c]) * (colorA[c] - colorB[c]);
                }
            }
        }
        return -10 * Math.log10(Math.max(1e-10, sum / (a.getWidth() * a.getHeight() * 4)));
    }

    private static Image load(byte[] file, boolean flip, Caps... caps) throws IOException {
        return load(file, new TextureKey("test.ktx2", flip), caps);
    }

    private static Image load(byte[] file, TextureKey key, Caps... caps) throws IOException {
        AssetManager assetManager = new DesktopAssetManager();
        EnumSet<Caps> set = EnumSet.noneOf(Caps.class);
        set.addAll(Arrays.asList(caps));
        CompressedTextureSupport.register(assetManager, set);
        return (Image) new KTX2Loader().load(new AssetInfo(assetManager, key) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(file);
            }
        });
    }
}
