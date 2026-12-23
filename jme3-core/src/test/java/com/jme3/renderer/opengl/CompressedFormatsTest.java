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
package com.jme3.renderer.opengl;

import com.jme3.renderer.Caps;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies block sizes, OpenGL mappings and array uploads of compressed formats. */
public class CompressedFormatsTest {

    @Test
    public void testDataSizeUsesWholeBlocks() {
        assertEquals(8, Format.DXT1.getDataSize(1, 1));
        assertEquals(16, Format.DXT5.getDataSize(4, 4));
        assertEquals(4 * 16, Format.BC7_UNORM.getDataSize(5, 5));
        assertEquals(8, Format.EAC_R11.getDataSize(4, 4));
        assertEquals(16, Format.EAC_RG11.getDataSize(4, 4));
        assertEquals(16, Format.ASTC_12x12.getDataSize(12, 12));
        assertEquals(6 * 16, Format.ASTC_10x5.getDataSize(21, 10));
        assertEquals(5 * 3 * 4, Format.RGBA8.getDataSize(5, 3));
        assertEquals(5 * 3 * 8, Format.RGBA16.getDataSize(5, 3));
        for (Format format : Format.values()) {
            if (format.isCompressed()) {
                // The block and pixel sizes have to describe the same format.
                int pixels = format.getBlockWidth() * format.getBlockHeight();
                assertEquals(format.getBitsPerPixel(), (format.getBlockSize() * 8 + pixels - 1) / pixels,
                        format.name());
            } else {
                assertEquals(1, format.getBlockWidth(), format.name());
                assertEquals(1, format.getBlockHeight(), format.name());
            }
        }
    }

    @Test
    public void testAstcFollowsCapability() {
        EnumSet<Caps> caps = EnumSet.of(Caps.OpenGL20, Caps.OpenGL30, Caps.CoreProfile, Caps.Srgb);
        assertNull(GLImageFormats.getFormatsForCaps(caps)[0][Format.ASTC_4x4.ordinal()]);

        caps.add(Caps.TextureCompressionASTC);
        GLImageFormat[][] formats = GLImageFormats.getFormatsForCaps(caps);
        int first = Format.ASTC_4x4.ordinal();
        for (int i = first; i <= Format.ASTC_12x12.ordinal(); i++) {
            // The formats are in the same order as the OpenGL constants.
            assertEquals(0x93B0 + i - first, formats[0][i].internalFormat);
            assertEquals(0x93D0 + i - first, formats[1][i].internalFormat);
            assertTrue(formats[0][i].compressed);
            assertTrue(formats[1][i].compressed);
        }
    }

    @Test
    public void testBc7UsesSrgbVariant() {
        GLImageFormat[][] formats = GLImageFormats.getFormatsForCaps(EnumSet.of(Caps.OpenGL20,
                Caps.OpenGL30, Caps.CoreProfile, Caps.Srgb, Caps.TextureCompressionBPTC));
        assertEquals(GLExt.GL_COMPRESSED_RGBA_BPTC_UNORM, formats[0][Format.BC7_UNORM.ordinal()].internalFormat);
        assertEquals(GLExt.GL_COMPRESSED_SRGB_ALPHA_BPTC_UNORM,
                formats[1][Format.BC7_UNORM.ordinal()].internalFormat);
    }

    @Test
    public void testNormalizedRedFormats() {
        EnumSet<Caps> gles = EnumSet.of(Caps.OpenGLES20, Caps.OpenGLES30, Caps.CoreProfile);
        GLImageFormat[][] formats = GLImageFormats.getFormatsForCaps(gles);
        assertNotNull(formats[0][Format.R8.ordinal()]);
        assertNotNull(formats[0][Format.RG8.ordinal()]);
        assertFalse(formats[0][Format.R8.ordinal()].swizzleRequired);
        assertNull(formats[0][Format.RGBA16.ordinal()]);

        formats = GLImageFormats.getFormatsForCaps(EnumSet.of(Caps.OpenGL20, Caps.OpenGL30, Caps.CoreProfile));
        assertEquals(GL3.GL_RGBA16, formats[0][Format.RGBA16.ordinal()].internalFormat);
    }

    @Test
    public void testCompressedArrayStorageIsCreatedWithContent() {
        List<Object[]> calls = new ArrayList<>();
        List<byte[]> uploads = new ArrayList<>();
        GL2 gl = (GL2) Proxy.newProxyInstance(GL2.class.getClassLoader(), new Class<?>[]{GL2.class},
                (proxy, method, args) -> {
                    assertEquals("glCompressedTexImage3D", method.getName());
                    calls.add(args);
                    ByteBuffer data = ((ByteBuffer) args[7]).duplicate();
                    byte[] bytes = new byte[data.remaining()];
                    data.get(bytes);
                    uploads.add(bytes);
                    return null;
                });
        TextureUtil util = new TextureUtil(gl, gl, null);
        util.initialize(EnumSet.of(Caps.OpenGLES20, Caps.OpenGLES30, Caps.CoreProfile,
                Caps.TextureCompressionETC2));

        // Two slices of 8x4 with a second level of 4x2
        ArrayList<ByteBuffer> slices = new ArrayList<>();
        for (int slice = 0; slice < 2; slice++) {
            ByteBuffer data = BufferUtils.createByteBuffer(24);
            for (int i = 0; i < 24; i++) {
                data.put((byte) (slice * 100 + i));
            }
            slices.add(data);
        }
        Image image = new Image(Format.ETC1, 8, 4, 1, slices, new int[]{16, 8}, ColorSpace.Linear);
        assertTrue(TextureUtil.isArrayUploadedWithStorage(image));
        util.uploadTexture(image, GLExt.GL_TEXTURE_2D_ARRAY_EXT, -1, false);

        assertEquals(2, calls.size());
        assertArrayEquals(new Object[]{GLExt.GL_TEXTURE_2D_ARRAY_EXT, 1, GLExt.GL_COMPRESSED_RGB8_ETC2, 4, 2, 2, 0},
                Arrays.copyOf(calls.get(1), 7));
        assertEquals(32, uploads.get(0).length);
        assertEquals(15, uploads.get(0)[15]);
        assertEquals(100, uploads.get(0)[16]);
        assertArrayEquals(new byte[]{16, 17, 18, 19, 20, 21, 22, 23, 116, 117, 118, 119, 120, 121, 122, 123},
                uploads.get(1));
    }
}
