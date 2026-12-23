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
package com.jme3.effect.gpu;

import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;

/**
 * A block of quads that is drawn as many times as needed to have one quad for
 * each particle. The vertices hold no particle data: the shader finds the
 * particle from the number of the quad and of the instance. For internal use.
 */
public class GpuParticleMesh extends Mesh {

    /**
     * Drawing instances of single quads is slow on some hardware.
     */
    static final int QUADS_PER_INSTANCE = 64;

    private transient int instances = 1;

    /**
     * Creates the mesh.
     */
    public GpuParticleMesh() {
        float[] positions = new float[QUADS_PER_INSTANCE * 4 * 3];
        short[] indices = new short[QUADS_PER_INSTANCE * 6];
        int p = 0;
        int i = 0;
        for (int quad = 0; quad < QUADS_PER_INSTANCE; quad++) {
            for (int corner = 0; corner < 4; corner++) {
                positions[p++] = (corner & 1) * 2 - 1;
                positions[p++] = (corner >> 1) * 2 - 1;
                positions[p++] = quad;
            }
            int first = quad * 4;
            indices[i++] = (short) first;
            indices[i++] = (short) (first + 1);
            indices[i++] = (short) (first + 3);
            indices[i++] = (short) first;
            indices[i++] = (short) (first + 3);
            indices[i++] = (short) (first + 2);
        }
        setBuffer(VertexBuffer.Type.Position, 3, positions);
        setBuffer(VertexBuffer.Type.Index, 3, indices);
        setStatic();
    }

    void setParticleCount(int count) {
        instances = Math.max(1, (count + QUADS_PER_INSTANCE - 1) / QUADS_PER_INSTANCE);
    }

    @Override
    public int getInstanceCount() {
        return instances;
    }
}
