/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Removes inputs and outputs that a shader declares but never uses.
 * <p>
 * The engine's shaders declare many of them. An OpenGL driver drops them when it
 * links the stages, but Vulkan demands a vertex buffer or a matching output of
 * the previous stage for each one.
 */
final class SpirvInterface {

    private static final int HEADER_WORDS = 5;
    private static final int OP_ENTRY_POINT = 15;
    private static final int OP_FUNCTION = 54;
    private static final int OP_FUNCTION_CALL = 57;
    private static final int OP_VARIABLE = 59;
    private static final int STORAGE_INPUT = 1;
    private static final int STORAGE_OUTPUT = 3;

    private SpirvInterface() {
    }

    /**
     * Shortens the interface of the entry point.
     *
     * @param code a SPIR-V module, which is changed in place, including its limit
     * @param entryPoint the name of the entry point
     */
    static void removeUnused(ByteBuffer code, String entryPoint) {
        IntBuffer words = code.duplicate().order(code.order()).asIntBuffer();
        int end = words.limit();
        Set<Integer> variables = new HashSet<>();
        Map<Integer, List<Integer>> functions = new HashMap<>();
        List<Integer> body = null;
        int entry = -1;
        for (int i = HEADER_WORDS; i < end; i += words.get(i) >>> 16) {
            int op = words.get(i) & 0xffff;
            if (op == OP_ENTRY_POINT && entryPoint.equals(readString(words, i + 3))) {
                entry = i;
            } else if (op == OP_VARIABLE && body == null
                    && (words.get(i + 3) == STORAGE_INPUT || words.get(i + 3) == STORAGE_OUTPUT)) {
                variables.add(words.get(i + 2));
            } else if (op == OP_FUNCTION) {
                body = new ArrayList<>();
                functions.put(words.get(i + 2), body);
            }
            if (body != null) {
                body.add(i);
            }
        }
        if (entry < 0) {
            return;
        }

        // Follow the calls from the entry point. Any word equal to the id of a variable counts as a
        // use, which may keep a variable by mistake but never removes one that is needed.
        Set<Integer> used = new HashSet<>();
        Set<Integer> reached = new HashSet<>();
        Deque<Integer> pending = new ArrayDeque<>();
        pending.add(words.get(entry + 2));
        while (!pending.isEmpty()) {
            int function = pending.poll();
            if (!functions.containsKey(function) || !reached.add(function)) {
                continue;
            }
            for (int i : functions.get(function)) {
                int count = words.get(i) >>> 16;
                if ((words.get(i) & 0xffff) == OP_FUNCTION_CALL) {
                    pending.add(words.get(i + 3));
                }
                for (int k = 1; k < count; k++) {
                    if (variables.contains(words.get(i + k))) {
                        used.add(words.get(i + k));
                    }
                }
            }
        }

        int entryEnd = entry + (words.get(entry) >>> 16);
        int out = entry + 3 + entryPoint.getBytes(StandardCharsets.UTF_8).length / 4 + 1;
        for (int i = out; i < entryEnd; i++) {
            int id = words.get(i);
            if (!variables.contains(id) || used.contains(id)) {
                words.put(out++, id);
            }
        }
        words.put(entry, out - entry << 16 | OP_ENTRY_POINT);
        for (int i = entryEnd; i < end; i++) {
            words.put(out++, words.get(i));
        }
        code.limit(code.position() + out * 4);
    }

    private static String readString(IntBuffer words, int start) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = start;; i++) {
            int word = words.get(i);
            for (int shift = 0; shift < 32; shift += 8) {
                int b = word >>> shift & 0xff;
                if (b == 0) {
                    return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                }
                bytes.write(b);
            }
        }
    }
}
