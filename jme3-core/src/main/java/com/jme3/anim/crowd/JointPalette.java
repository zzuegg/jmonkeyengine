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
package com.jme3.anim.crowd;

import com.jme3.math.Matrix4f;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * The skinning matrices of many armatures in one block of memory, which
 * shaders read either as a shader storage buffer or as a texture.
 *
 * <p>Each joint takes 12 floats: the three upper rows of its skinning matrix.
 * The last row is left out because it is always (0, 0, 0, 1).
 *
 * <p>{@link #write} may be called from several threads at once, as long as they
 * write to different joints. The other methods belong to the render thread.
 */
public final class JointPalette {

    /**
     * The number of floats that one joint takes.
     */
    public static final int FLOATS_PER_JOINT = 12;

    /**
     * Texels per row of the texture. Each texel is one matrix row. Must be a
     * multiple of 3 and equal to the constant in Skinning.glsllib.
     */
    static final int TEXTURE_WIDTH = 1536;

    private static final int BYTES_PER_JOINT = FLOATS_PER_JOINT * Float.BYTES;
    private static final int JOINTS_PER_TEXTURE_ROW = TEXTURE_WIDTH / 3;

    private final BufferObject bufferObject = new BufferObject();
    private final Map<Integer, Deque<Integer>> freeBlocks = new HashMap<>();
    private Texture2D texture;
    private FloatBuffer floats;
    private int capacity;
    private int size;
    private boolean updateNeeded;

    /**
     * Creates an empty palette.
     */
    public JointPalette() {
        bufferObject.setName("JointPalette");
        bufferObject.setAccessHint(BufferObject.AccessHint.Stream);
        grow(JOINTS_PER_TEXTURE_ROW);
    }

    /**
     * Reserves consecutive joints. Their content is undefined until written.
     *
     * @param numJoints the number of joints (&gt;0)
     * @return the index of the first joint
     */
    public int allocate(int numJoints) {
        if (numJoints < 1) {
            throw new IllegalArgumentException("numJoints must be 1 or higher");
        }
        Deque<Integer> free = freeBlocks.get(numJoints);
        if (free != null && !free.isEmpty()) {
            return free.pop();
        }
        int first = size;
        size += numJoints;
        if (size > capacity) {
            grow(size);
        }
        return first;
    }

    /**
     * Gives back joints that were reserved with {@link #allocate(int)}.
     *
     * @param firstJoint the index that allocate() returned
     * @param numJoints the number of joints that was passed to allocate()
     */
    public void free(int firstJoint, int numJoints) {
        freeBlocks.computeIfAbsent(numJoints, n -> new ArrayDeque<>()).push(firstJoint);
    }

    private void grow(int minCapacity) {
        int joints = Math.max(minCapacity, capacity * 2);
        int rows = (joints + JOINTS_PER_TEXTURE_ROW - 1) / JOINTS_PER_TEXTURE_ROW;
        capacity = rows * JOINTS_PER_TEXTURE_ROW;

        float[] old = null;
        if (floats != null) {
            old = new float[floats.capacity()];
            floats.clear();
            floats.get(old);
        }
        bufferObject.initializeEmpty(capacity * BYTES_PER_JOINT);
        floats = bufferObject.getData().asFloatBuffer();
        if (old != null) {
            floats.put(old);
            floats.clear();
        }
        if (texture != null) {
            updateImage();
        }
        updateNeeded = true;
    }

    /**
     * Writes skinning matrices. Call {@link #setUpdateNeeded()} once after a
     * series of writes.
     *
     * @param firstJoint the index of the first joint to write
     * @param matrices the matrices of that joint and the ones after it
     */
    public void write(int firstJoint, Matrix4f[] matrices) {
        FloatBuffer out = floats;
        int i = firstJoint * FLOATS_PER_JOINT;
        for (Matrix4f m : matrices) {
            out.put(i, m.m00);
            out.put(i + 1, m.m01);
            out.put(i + 2, m.m02);
            out.put(i + 3, m.m03);
            out.put(i + 4, m.m10);
            out.put(i + 5, m.m11);
            out.put(i + 6, m.m12);
            out.put(i + 7, m.m13);
            out.put(i + 8, m.m20);
            out.put(i + 9, m.m21);
            out.put(i + 10, m.m22);
            out.put(i + 11, m.m23);
            i += FLOATS_PER_JOINT;
        }
    }

    /**
     * Reads one skinning matrix back.
     *
     * @param joint the index of the joint
     * @param store storage for the result, or null to create a new matrix
     * @return the matrix, in store if that is not null
     */
    public Matrix4f read(int joint, Matrix4f store) {
        if (store == null) {
            store = new Matrix4f();
        }
        float[] row = new float[16];
        for (int i = 0; i < FLOATS_PER_JOINT; i++) {
            row[i] = floats.get(joint * FLOATS_PER_JOINT + i);
        }
        row[15] = 1f;
        store.set(row, true);
        return store;
    }

    /**
     * Marks the content as changed, so that it is uploaded before the next draw.
     */
    public void setUpdateNeeded() {
        updateNeeded = true;
    }

    /**
     * Passes pending changes on to the buffer object and the texture. The
     * renderer uploads only the one that the shaders use.
     */
    void flush() {
        if (!updateNeeded) {
            return;
        }
        updateNeeded = false;
        if (texture != null) {
            texture.getImage().setUpdateNeeded();
        }
        // Upload the part in use only.
        ByteBuffer data = bufferObject.getData();
        data.limit(Math.max(1, size) * BYTES_PER_JOINT);
        bufferObject.setUpdateNeeded();
    }

    /**
     * Access the shader storage buffer.
     *
     * @return the pre-existing buffer
     */
    public BufferObject getBufferObject() {
        return bufferObject;
    }

    /**
     * Access the palette as a floating-point texture, for renderers without
     * shader storage buffers. It shares the memory of the buffer object.
     *
     * @return the texture, always the same one
     */
    public Texture2D getTexture() {
        if (texture == null) {
            Image image = new Image();
            image.setFormat(Image.Format.RGBA32F);
            image.setColorSpace(ColorSpace.Linear);
            texture = new Texture2D(image);
            texture.setName("JointPalette");
            texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
            texture.setMagFilter(Texture.MagFilter.Nearest);
            updateImage();
        }
        return texture;
    }

    private void updateImage() {
        Image image = texture.getImage();
        image.setWidth(TEXTURE_WIDTH);
        image.setHeight(capacity / JOINTS_PER_TEXTURE_ROW);
        // Has its own limit, because the texture is always uploaded as a whole.
        ByteBuffer data = bufferObject.getData().duplicate().order(ByteOrder.nativeOrder());
        data.clear();
        image.setData(data);
    }

    /**
     * @return the number of joints that fit before the palette has to grow
     */
    public int getCapacity() {
        return capacity;
    }

    /**
     * Frees the memory on the CPU and the GPU. The palette can't be used
     * afterwards.
     */
    void dispose() {
        if (texture != null) {
            texture.getImage().dispose();
        }
        bufferObject.dispose();
    }
}
