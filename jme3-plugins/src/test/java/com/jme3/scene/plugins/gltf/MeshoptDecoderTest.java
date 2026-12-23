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
package com.jme3.scene.plugins.gltf;

import com.jme3.asset.AssetLoadException;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Compares the meshopt decoder to data that was produced by the reference implementation.
 */
public class MeshoptDecoderTest {

    private static final String[] MODES = {"ATTRIBUTES", "TRIANGLES", "INDICES"};

    /**
     * Decodes the buffer views of the Khronos sample asset "Meshopt Cube Test", which cover all modes and
     * filters, and compares them to the uncompressed fallback of the asset.
     */
    @Test
    public void decodesKhronosSampleAsset() throws IOException {
        ByteBuffer compressed = read("MeshoptCubeTest.bin");
        ByteBuffer fallback = read("MeshoptCubeTestFallback.bin");
        JsonObject json;
        try (InputStream in = open("bufferViews.json")) {
            json = GltfUtils.parse(in);
        }

        int count = 0;
        for (JsonElement element : json.getAsJsonArray("bufferViews")) {
            JsonObject view = element.getAsJsonObject();
            JsonObject extension = view.getAsJsonObject("extensions").getAsJsonObject("KHR_meshopt_compression");
            String filter = GltfUtils.getAsString(extension, "filter");
            int stride = GltfUtils.getAsInteger(extension, "byteStride");

            ByteBuffer actual = MeshoptDecoder.decode(slice(compressed, extension),
                    GltfUtils.getAsInteger(extension, "count"), stride, GltfUtils.getAsString(extension, "mode"),
                    filter == null ? "NONE" : filter);
            ByteBuffer expected = slice(fallback, view);

            String message = "buffer view " + count;
            if (GltfUtils.getAsString(extension, "mode").equals("TRIANGLES")) {
                assertTriangles(expected, actual, stride, message);
            } else if (filter == null || filter.equals("EXPONENTIAL")) {
                Assertions.assertEquals(-1, expected.mismatch(actual), message);
            } else {
                // The specification allows a difference of one unit for the other filters.
                assertComponents(expected, actual, filter.equals("QUATERNION") ? 2 : stride / 4, message);
            }
            count++;
        }
        Assertions.assertEquals(60, count);
    }

    /**
     * Decodes data with several attribute blocks and all channel modes, which the sample asset doesn't have.
     */
    @Test
    public void decodesReferenceEncoderOutput() throws IOException {
        ByteBuffer data = read("encoded.bin");
        int count = 0;
        while (data.hasRemaining()) {
            String mode = MODES[data.getInt()];
            int elements = data.getInt();
            int stride = data.getInt();
            int encodedLength = data.getInt();
            int decodedLength = data.getInt();
            ByteBuffer encoded = GltfUtils.slice(data, data.position(), encodedLength);
            ByteBuffer expected = GltfUtils.slice(data, data.position() + encodedLength, decodedLength);
            data.position(data.position() + encodedLength + decodedLength);

            ByteBuffer actual = MeshoptDecoder.decode(encoded, elements, stride, mode, "NONE");
            Assertions.assertEquals(-1, expected.mismatch(actual), "record " + count);
            // An implausible element count must not allocate memory for it.
            Assertions.assertThrows(AssetLoadException.class,
                    () -> MeshoptDecoder.decode(encoded, 402653184, 4, mode, "NONE"));
            // Any truncated stream must be reported, never decoded or read out of bounds.
            for (int length = 0; length < encodedLength; length += 1 + encodedLength / 50) {
                ByteBuffer truncated = GltfUtils.slice(encoded, 0, length);
                Assertions.assertThrows(AssetLoadException.class,
                        () -> MeshoptDecoder.decode(truncated, elements, stride, mode, "NONE"));
            }
            count++;
        }
        Assertions.assertEquals(5, count);
    }

    /**
     * The encoder may change which vertex a triangle starts with, but not its winding.
     */
    private static void assertTriangles(ByteBuffer expected, ByteBuffer actual, int stride, String message) {
        Assertions.assertEquals(expected.limit(), actual.limit(), message);
        for (int triangle = 0; triangle < expected.limit(); triangle += 3 * stride) {
            boolean found = false;
            for (int rotation = 0; rotation < 3; rotation++) {
                boolean equal = true;
                for (int i = 0; i < 3; i++) {
                    equal &= getIndex(expected, triangle + i * stride, stride)
                            == getIndex(actual, triangle + (i + rotation) % 3 * stride, stride);
                }
                found |= equal;
            }
            Assertions.assertTrue(found, message + " differs in the triangle at " + triangle);
        }
    }

    private static int getIndex(ByteBuffer data, int offset, int stride) {
        return stride == 2 ? data.getShort(offset) & 0xffff : data.getInt(offset);
    }

    private static void assertComponents(ByteBuffer expected, ByteBuffer actual, int size, String message) {
        Assertions.assertEquals(expected.limit(), actual.limit(), message);
        for (int i = 0; i < expected.limit(); i += size) {
            int difference = size == 1 ? expected.get(i) - actual.get(i) : expected.getShort(i) - actual.getShort(i);
            Assertions.assertTrue(Math.abs(difference) <= 1, message + " differs by " + difference + " at " + i);
        }
    }

    private static ByteBuffer slice(ByteBuffer data, JsonObject region) {
        return GltfUtils.slice(data, GltfUtils.getAsInteger(region, "byteOffset", 0),
                GltfUtils.getAsInteger(region, "byteLength"));
    }

    private static InputStream open(String name) {
        return MeshoptDecoderTest.class.getResourceAsStream("/gltf/meshopt/" + name);
    }

    private static ByteBuffer read(String name) throws IOException {
        try (InputStream in = open(name)) {
            return ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
}
