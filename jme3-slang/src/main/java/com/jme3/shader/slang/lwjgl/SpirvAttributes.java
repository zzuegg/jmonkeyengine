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
package com.jme3.shader.slang.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Gives the vertex attributes in a SPIR-V module the form that the engine
 * expects.
 *
 * <p>Slang names a vertex input after the parameter and the struct member it
 * comes from, such as "input.inPosition", but the engine finds attributes by
 * the name alone. A matrix attribute has to be an array of four vectors in
 * Slang, and becomes a matrix here as in GLSL, because OpenGL ES has no arrays
 * of attributes. Both have the same locations and are read in the same way.
 *
 * <p>The position is marked as invariant, because an object is often drawn
 * again with another shader that must find the same depth, such as that of its
 * shadows.
 */
final class SpirvAttributes {

    private static final int HEADER_WORDS = 5;
    private static final int BOUND_WORD = 3;
    private static final int OP_NAME = 5;
    private static final int OP_ENTRY_POINT = 15;
    private static final int OP_TYPE_VECTOR = 23;
    private static final int OP_TYPE_MATRIX = 24;
    private static final int OP_TYPE_ARRAY = 28;
    private static final int OP_TYPE_POINTER = 32;
    private static final int OP_CONSTANT = 43;
    private static final int OP_VARIABLE = 59;
    private static final int OP_LOAD = 61;
    private static final int OP_DECORATE = 71;
    private static final int DECORATION_BUILT_IN = 11;
    private static final int DECORATION_INVARIANT = 18;
    private static final int BUILT_IN_POSITION = 0;
    private static final int EXECUTION_MODEL_VERTEX = 0;
    private static final int STORAGE_CLASS_INPUT = 1;

    private final byte[] module;
    private final ByteBuffer code;
    private final int wordCount;
    private final Set<Integer> inputs = new HashSet<>();
    /** Maps the ids of matrix attributes to the ids of their column type. */
    private final Map<Integer, Integer> matrices = new HashMap<>();
    /** Maps the ids of vector types to the ids of the matrix type of four of them. */
    private final Map<Integer, Integer> matrixTypes = new HashMap<>();
    private boolean isVertex;
    private int positionCount;

    private SpirvAttributes(byte[] module) {
        this.module = module;
        this.code = ByteBuffer.wrap(module).order(ByteOrder.nativeOrder());
        this.wordCount = module.length / 4;
        read();
    }

    static byte[] simplify(byte[] module) {
        SpirvAttributes attributes = new SpirvAttributes(module);
        return attributes.isVertex ? attributes.write() : module;
    }

    private void read() {
        Set<Integer> vectors = new HashSet<>();
        Set<Integer> fours = new HashSet<>();
        Map<Integer, Integer> arrays = new HashMap<>();
        Map<Integer, Integer> pointers = new HashMap<>();
        for (int i = HEADER_WORDS; i < wordCount; i += length(i)) {
            switch (operation(i)) {
                case OP_ENTRY_POINT:
                    isVertex |= word(i + 1) == EXECUTION_MODEL_VERTEX;
                    break;
                case OP_TYPE_VECTOR:
                    if (word(i + 3) == 4) {
                        vectors.add(word(i + 1));
                    }
                    break;
                case OP_TYPE_MATRIX:
                    if (word(i + 3) == 4) {
                        matrixTypes.put(word(i + 2), word(i + 1));
                    }
                    break;
                case OP_CONSTANT:
                    if (word(i + 3) == 4) {
                        fours.add(word(i + 2));
                    }
                    break;
                case OP_TYPE_ARRAY:
                    if (vectors.contains(word(i + 2)) && fours.contains(word(i + 3))) {
                        arrays.put(word(i + 1), word(i + 2));
                    }
                    break;
                case OP_TYPE_POINTER:
                    pointers.put(word(i + 1), word(i + 3));
                    break;
                case OP_VARIABLE:
                    if (word(i + 3) == STORAGE_CLASS_INPUT) {
                        inputs.add(word(i + 2));
                        Integer vector = arrays.get(pointers.get(word(i + 1)));
                        if (vector != null) {
                            matrices.put(word(i + 2), vector);
                        }
                    }
                    break;
                case OP_DECORATE:
                    if (isPosition(i)) {
                        positionCount++;
                    }
                    break;
                case OP_LOAD:
                    // A copy of the whole array needs the array type.
                    matrices.remove(word(i + 3));
                    break;
                default:
                    break;
            }
        }
    }

    private byte[] write() {
        Set<Integer> columns = new HashSet<>(matrices.values());
        int bound = word(BOUND_WORD);
        Map<Integer, Integer> matrixPointers = new HashMap<>();
        for (int column : columns) {
            if (!matrixTypes.containsKey(column)) {
                matrixTypes.put(column, bound++);
            }
            matrixPointers.put(column, bound++);
        }

        // Each column type adds a matrix type and a pointer type.
        int addedWords = columns.size() * 8 + positionCount * 3;
        ByteBuffer out = ByteBuffer.allocate(module.length + addedWords * 4)
                .order(ByteOrder.nativeOrder());
        out.put(module, 0, HEADER_WORDS * 4);
        out.putInt(BOUND_WORD * 4, bound);
        for (int i = HEADER_WORDS; i < wordCount; i += length(i)) {
            int length = length(i);
            int operation = operation(i);
            if (operation == OP_NAME && inputs.contains(word(i + 1))) {
                String name = readString(module, (i + 2) * 4, (i + length) * 4);
                writeName(out, word(i + 1), name.substring(name.lastIndexOf('.') + 1));
            } else if (operation == OP_TYPE_MATRIX && word(i + 3) == 4
                    && columns.contains(word(i + 2))) {
                continue; // already written, after the type of its columns
            } else if (operation == OP_VARIABLE && matrices.containsKey(word(i + 2))) {
                out.putInt(word(i));
                out.putInt(matrixPointers.get(matrices.get(word(i + 2))));
                out.put(module, (i + 2) * 4, (length - 2) * 4);
            } else {
                out.put(module, i * 4, length * 4);
            }
            if (operation == OP_DECORATE && isPosition(i)) {
                writeWords(out, 3 << 16 | OP_DECORATE, word(i + 1), DECORATION_INVARIANT);
            }
            if (operation == OP_TYPE_VECTOR && columns.contains(word(i + 1))) {
                int matrixType = matrixTypes.get(word(i + 1));
                writeWords(out, 4 << 16 | OP_TYPE_MATRIX, matrixType, word(i + 1), 4);
                writeWords(out, 4 << 16 | OP_TYPE_POINTER, matrixPointers.get(word(i + 1)),
                        STORAGE_CLASS_INPUT, matrixType);
            }
        }
        return Arrays.copyOf(out.array(), out.position());
    }

    private boolean isPosition(int index) {
        return word(index + 2) == DECORATION_BUILT_IN && word(index + 3) == BUILT_IN_POSITION;
    }

    private static void writeWords(ByteBuffer out, int... words) {
        for (int word : words) {
            out.putInt(word);
        }
    }

    private static void writeName(ByteBuffer out, int id, String name) {
        byte[] text = name.getBytes(StandardCharsets.UTF_8);
        int textWords = text.length / 4 + 1; // ends with at least one zero byte
        out.putInt((2 + textWords) << 16 | OP_NAME);
        out.putInt(id);
        out.put(Arrays.copyOf(text, textWords * 4));
    }

    private static String readString(byte[] data, int start, int limit) {
        int end = start;
        while (end < limit && data[end] != 0) {
            end++;
        }
        return new String(data, start, end - start, StandardCharsets.UTF_8);
    }

    private int word(int index) {
        return code.getInt(index * 4);
    }

    private int operation(int index) {
        return word(index) & 0xffff;
    }

    private int length(int index) {
        return Math.max(word(index) >>> 16, 1);
    }
}
