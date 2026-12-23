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
package com.jme3.shader;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.shader.UniformBlockLayout.BaseType;
import com.jme3.shader.UniformBlockLayout.Member;
import com.jme3.shader.bufferobject.BufferObject;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects the uniforms of a shader in one buffer, laid out as a uniform block.
 */
public class UniformBlock {

    private final UniformBlockLayout layout;
    /** Stages that declare the same uniform on their own have a member each. */
    private final Map<String, List<Member>> members = new HashMap<>();
    private final BufferObject bufferObject = new BufferObject();
    private final ByteBuffer data;
    private int bindingPoint = -1;
    private int streamGeneration;
    private int streamOffset;

    /**
     * Instantiates a block filled with zeros.
     *
     * @param layout the layout (not null)
     */
    public UniformBlock(UniformBlockLayout layout) {
        this.layout = layout;
        for (Member member : layout.getMembers()) {
            members.computeIfAbsent(member.getName(), name -> new ArrayList<>(1)).add(member);
        }
        bufferObject.setName(layout.getName());
        bufferObject.setAccessHint(BufferObject.AccessHint.Stream);
        bufferObject.initializeEmpty(layout.getSize());
        data = bufferObject.getData();
        bufferObject.setUpdateNeeded();
    }

    /**
     * Returns the layout.
     *
     * @return the pre-existing instance (not null)
     */
    public UniformBlockLayout getLayout() {
        return layout;
    }

    /**
     * Returns the buffer that holds the values.
     *
     * @return the pre-existing instance (not null)
     */
    public BufferObject getBufferObject() {
        return bufferObject;
    }

    /**
     * Returns the binding point that the block of the linked program reads.
     *
     * @return the binding point, or -1 if it is not set yet
     */
    public int getBindingPoint() {
        return bindingPoint;
    }

    /**
     * Remembers the binding point of the block. Only the renderer calls this.
     *
     * @param bindingPoint the binding point, or -1 after the program changed
     */
    public void setBindingPoint(int bindingPoint) {
        this.bindingPoint = bindingPoint;
    }

    /**
     * Remembers where the renderer has written this block, if it writes many
     * blocks to one buffer. Only the renderer calls this.
     *
     * @param generation a number that changes when the buffer loses its content
     *     (not 0)
     * @param offset the position in the buffer (in bytes)
     */
    public void setStreamPosition(int generation, int offset) {
        this.streamGeneration = generation;
        this.streamOffset = offset;
    }

    /**
     * Returns the generation of the buffer that this block was written to.
     *
     * @return the generation, or 0 if it was not written yet
     */
    public int getStreamGeneration() {
        return streamGeneration;
    }

    /**
     * Returns where this block was written.
     *
     * @return the position in the buffer (in bytes)
     */
    public int getStreamOffset() {
        return streamOffset;
    }

    /**
     * Copies the value of a uniform to its place in this block. Values that
     * are larger than the declared variable are cut off, as in OpenGL.
     *
     * @param uniform the uniform to copy (not null)
     * @return true if this block has a member of that name, otherwise false
     */
    public boolean put(Uniform uniform) {
        List<Member> targets = members.get(uniform.getName());
        if (targets == null) {
            return false;
        }
        if (uniform.getVarType() != null) { // otherwise the value is not set yet
            for (int i = 0; i < targets.size(); i++) {
                put(uniform, targets.get(i));
            }
            bufferObject.setUpdateNeeded();
        }
        return true;
    }

    private void put(Uniform uniform, Member member) {
        VarType type = uniform.getVarType();
        int offset = member.getOffset();
        Object value = uniform.getValue();
        switch (type) {
            case Float:
                putNumber(member, offset, (Float) value);
                break;
            case Int:
                putNumber(member, offset, (Integer) value);
                break;
            case Boolean:
                putNumber(member, offset, ((Boolean) value) ? 1 : 0);
                break;
            case Vector2:
                Vector2f v2 = (Vector2f) value;
                putVector(member, offset, 2, v2.x, v2.y, 0f, 0f);
                break;
            case Vector3:
                Vector3f v3 = (Vector3f) value;
                putVector(member, offset, 3, v3.x, v3.y, v3.z, 0f);
                break;
            case Vector4:
                if (value instanceof ColorRGBA) {
                    ColorRGBA c = (ColorRGBA) value;
                    putVector(member, offset, 4, c.r, c.g, c.b, c.a);
                } else if (value instanceof Vector4f) {
                    Vector4f v4 = (Vector4f) value;
                    putVector(member, offset, 4, v4.x, v4.y, v4.z, v4.w);
                } else {
                    Quaternion q = (Quaternion) value;
                    putVector(member, offset, 4, q.getX(), q.getY(), q.getZ(), q.getW());
                }
                break;
            case IntArray:
                putInts(member, (IntBuffer) value);
                break;
            case FloatArray:
                putFloats(member, uniform.getMultiData(), 1, 1);
                break;
            case Vector2Array:
                putFloats(member, uniform.getMultiData(), 2, 1);
                break;
            case Vector3Array:
                putFloats(member, uniform.getMultiData(), 3, 1);
                break;
            case Vector4Array:
                putFloats(member, uniform.getMultiData(), 4, 1);
                break;
            case Matrix3:
            case Matrix3Array:
                putFloats(member, uniform.getMultiData(), 3, 3);
                break;
            case Matrix4:
            case Matrix4Array:
                putFloats(member, uniform.getMultiData(), 4, 4);
                break;
            default:
                throw new UnsupportedOperationException(
                        "Unsupported uniform type: " + type + " for " + uniform.getName());
        }
    }

    private void putNumber(Member member, int offset, float value) {
        if (member.getBaseType() == BaseType.Int) {
            data.putInt(offset, (int) value);
        } else {
            data.putFloat(offset, value);
        }
    }

    private void putNumber(Member member, int offset, int value) {
        if (member.getBaseType() == BaseType.Int) {
            data.putInt(offset, value);
        } else {
            data.putFloat(offset, value);
        }
    }

    private void putVector(Member member, int offset, int count, float x, float y, float z,
            float w) {
        int n = Math.min(count, member.getRows());
        putNumber(member, offset, x);
        if (n > 1) {
            putNumber(member, offset + 4, y);
        }
        if (n > 2) {
            putNumber(member, offset + 8, z);
        }
        if (n > 3) {
            putNumber(member, offset + 12, w);
        }
    }

    private void putInts(Member member, IntBuffer values) {
        int count = Math.min(values.limit(), member.getArrayLength());
        for (int i = 0; i < count; i++) {
            putNumber(member, member.getOffset() + i * member.getArrayStride(), values.get(i));
        }
    }

    private void putFloats(Member member, FloatBuffer values, int rows, int columns) {
        int elementSize = rows * columns;
        int count = Math.min(values.limit() / elementSize, member.getArrayLength());
        int usedRows = Math.min(rows, member.getRows());
        int usedColumns = Math.min(columns, member.getColumns());
        for (int element = 0; element < count; element++) {
            int target = member.getOffset() + element * member.getArrayStride();
            int source = element * elementSize;
            for (int column = 0; column < usedColumns; column++) {
                for (int row = 0; row < usedRows; row++) {
                    putNumber(member, target + column * member.getMatrixStride() + row * 4,
                            values.get(source + column * rows + row));
                }
            }
        }
    }
}
