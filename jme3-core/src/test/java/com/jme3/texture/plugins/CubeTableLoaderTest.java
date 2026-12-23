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
package com.jme3.texture.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.TextureKey;
import com.jme3.math.FastMath;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests for {@link CubeTableLoader}. */
class CubeTableLoaderTest {

    private static final String CORNERS = "0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";

    private static Image load(String text) throws IOException {
        TextureKey key = new TextureKey("Look.cube");
        Image image = (Image) new CubeTableLoader().load(new AssetInfo(null, key) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
            }
        });
        assertEquals(Texture.Type.ThreeDimensional, key.getTextureTypeHint());
        return image;
    }

    private static float[] get(Image image, int r, int g, int b) {
        ByteBuffer data = image.getData(0);
        int index = ((b * image.getHeight() + g) * image.getWidth() + r) * 8;
        float[] color = new float[3];
        for (int i = 0; i < 3; i++) {
            color[i] = FastMath.convertHalfToFloat(data.getShort(index + i * 2));
        }
        return color;
    }

    @Test
    void readsColors() throws IOException {
        Image image = load("\uFEFF# A comment\r\nTITLE \"0 1 2\"\n\n  LUT_3D_SIZE 2\nDOMAIN_MIN 0.0 0 0\nDOMAIN_MAX 1 1 1\n"
                + CORNERS.replace("1 0 0", "\t0.25  -5e-1\t2 "));
        assertEquals(2, image.getWidth());
        assertEquals(2, image.getHeight());
        assertEquals(2, image.getDepth());
        assertEquals(2 * 2 * 2 * 8, image.getData(0).remaining());
        assertArrayEquals(new float[]{0.25f, -0.5f, 2f}, get(image, 1, 0, 0));
        assertArrayEquals(new float[]{0f, 1f, 0f}, get(image, 0, 1, 0));
        assertArrayEquals(new float[]{0f, 0f, 1f}, get(image, 0, 0, 1));
        assertArrayEquals(new float[]{1f, 1f, 1f}, get(image, 1, 1, 1));
    }

    @Test
    void convertsTheRange() throws IOException {
        // The table goes from -1 to 3, so 0 is a quarter and 1 is half of the way.
        for (String range : new String[]{"DOMAIN_MIN -1 -1 -1\nDOMAIN_MAX 3 3 3\n", "LUT_3D_INPUT_RANGE -1 3\n"}) {
            Image image = load("LUT_3D_SIZE 2\n" + range + CORNERS);
            assertArrayEquals(new float[]{0.25f, 0.25f, 0.25f}, get(image, 0, 0, 0));
            assertArrayEquals(new float[]{0.5f, 0.25f, 0.25f}, get(image, 1, 0, 0));
            assertArrayEquals(new float[]{0.25f, 0.5f, 0.5f}, get(image, 0, 1, 1));
        }
        // Outside of its range, a table keeps its last color.
        Image image = load("LUT_3D_SIZE 2\nDOMAIN_MAX 0.5 0.5 0.5\n" + CORNERS);
        assertArrayEquals(new float[]{1f, 0f, 1f}, get(image, 1, 0, 1));
    }

    @Test
    void explainsWhatIsWrong() {
        assertFails("one dimension", "LUT_1D_SIZE 2\n0 0 0\n1 1 1\n");
        assertFails("incomplete", "LUT_3D_SIZE 2\n0 0 0\n");
        assertFails("incomplete", "");
        assertFails("before the size", CORNERS);
        assertFails("Too many colors in line 10", "LUT_3D_SIZE 2\n" + CORNERS + "1 1 1\n");
        assertFails("Wrong size", "LUT_3D_SIZE 100000\n");
        assertFails("missing in line 2", "LUT_3D_SIZE 2\n0 0\n");
        assertFails("Not a number in line 2", "LUT_3D_SIZE 2\n0 0 -x\n");
        assertFails("range", "LUT_3D_SIZE 2\nDOMAIN_MAX 0 1 1\n" + CORNERS);
    }

    private static void assertFails(String message, String text) {
        IOException exception = assertThrows(IOException.class, () -> load(text));
        assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }
}
