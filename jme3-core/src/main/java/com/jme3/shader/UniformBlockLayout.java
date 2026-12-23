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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Describes where the members of a uniform block are in memory.
 */
public class UniformBlockLayout {

    private final String name;
    private final int size;
    private final List<Member> members;

    /**
     * Instantiates a layout.
     *
     * @param name the name of the block in the shader (not null)
     * @param size the size of the block (in bytes, &gt;0)
     * @param members the members of the block (not null)
     */
    public UniformBlockLayout(String name, int size, List<Member> members) {
        this.name = name;
        this.size = size;
        this.members = Collections.unmodifiableList(new ArrayList<>(members));
    }

    /**
     * Returns the name of the block in the shader.
     *
     * @return the name (not null)
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the size of the block.
     *
     * @return the size (in bytes, &gt;0)
     */
    public int getSize() {
        return size;
    }

    /**
     * Returns the members of the block.
     *
     * @return an unmodifiable list (not null)
     */
    public List<Member> getMembers() {
        return members;
    }

    @Override
    public String toString() {
        return "UniformBlockLayout[" + name + ", " + size + " bytes, " + members + "]";
    }

    /**
     * The number format of a member.
     */
    public enum BaseType {
        /**
         * 32-bit floating point.
         */
        Float,
        /**
         * 32-bit integer, signed or not. Also used for booleans.
         */
        Int
    }

    /**
     * One member of a uniform block. Matrices are stored by column.
     */
    public static class Member {

        private final String name;
        private final BaseType baseType;
        private final int rows;
        private final int columns;
        private final int arrayLength;
        private final int offset;
        private final int arrayStride;
        private final int matrixStride;

        /**
         * Instantiates a member.
         *
         * @param name the name of the uniform (not null)
         * @param baseType the number format (not null)
         * @param rows the number of components in a vector or matrix column
         * @param columns the number of columns, 1 for anything but a matrix
         * @param arrayLength the number of elements, 1 if it isn't an array
         * @param offset the position in the block (in bytes)
         * @param arrayStride the distance between array elements (in bytes)
         * @param matrixStride the distance between matrix columns (in bytes)
         */
        public Member(String name, BaseType baseType, int rows, int columns, int arrayLength,
                int offset, int arrayStride, int matrixStride) {
            this.name = name;
            this.baseType = baseType;
            this.rows = rows;
            this.columns = columns;
            this.arrayLength = arrayLength;
            this.offset = offset;
            this.arrayStride = arrayStride;
            this.matrixStride = matrixStride;
        }

        /**
         * Returns the name of the uniform.
         *
         * @return the name, such as "m_Diffuse" (not null)
         */
        public String getName() {
            return name;
        }

        /**
         * Returns the number format.
         *
         * @return the format (not null)
         */
        public BaseType getBaseType() {
            return baseType;
        }

        /**
         * Returns the number of components in a vector or matrix column.
         *
         * @return the count (1 to 4)
         */
        public int getRows() {
            return rows;
        }

        /**
         * Returns the number of matrix columns.
         *
         * @return the count (1 for anything but a matrix)
         */
        public int getColumns() {
            return columns;
        }

        /**
         * Returns the number of array elements.
         *
         * @return the count (1 for anything but an array)
         */
        public int getArrayLength() {
            return arrayLength;
        }

        /**
         * Returns the position in the block.
         *
         * @return the offset (in bytes)
         */
        public int getOffset() {
            return offset;
        }

        /**
         * Returns the distance between array elements.
         *
         * @return the stride (in bytes)
         */
        public int getArrayStride() {
            return arrayStride;
        }

        /**
         * Returns the distance between matrix columns.
         *
         * @return the stride (in bytes)
         */
        public int getMatrixStride() {
            return matrixStride;
        }

        @Override
        public String toString() {
            return name + "@" + offset;
        }
    }
}
