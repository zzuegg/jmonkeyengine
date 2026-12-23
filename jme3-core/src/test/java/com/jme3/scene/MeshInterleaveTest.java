/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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
package com.jme3.scene;

import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link Mesh#setInterleaved()}.
 */
public class MeshInterleaveTest {

    /**
     * Half-precision data is stored in a ByteBuffer and not in a ShortBuffer.
     */
    @Test
    @SuppressWarnings("deprecation")
    public void testHalfPrecision() {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(1, 2, 3, 4, 5, 6));
        mesh.setBuffer(Type.TexCoord, 2, BufferUtils.createFloatBuffer(0, 1, 1, 0));
        mesh.getBuffer(Type.TexCoord).convertToHalf();
        mesh.updateCounts();

        mesh.setInterleaved();

        ByteBuffer data = (ByteBuffer) mesh.getBuffer(Type.InterleavedData).getData();
        int stride = 3 * Float.BYTES + 2 * Short.BYTES;
        Assertions.assertEquals(2 * stride, data.capacity());
        Assertions.assertEquals(stride, mesh.getBuffer(Type.TexCoord).getStride());
        Assertions.assertEquals(4f, data.getFloat(stride));
        Assertions.assertEquals(0x0000, data.getShort(12));
        Assertions.assertEquals(0x3c00, data.getShort(14));
        Assertions.assertEquals(0x3c00, data.getShort(stride + 12));
        Assertions.assertEquals(0x0000, data.getShort(stride + 14));
    }
}
