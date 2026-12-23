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
package android.opengl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Reads buffers with the rules of Android's bindings: the data starts at the
 * position, and there must be enough of it.
 */
final class AndroidBuffers {

    private AndroidBuffers() {
    }

    static long address(Buffer buffer) {
        if (buffer == null) {
            return MemoryUtil.NULL;
        }
        if (!buffer.isDirect()) {
            throw new IllegalArgumentException("Must use a native order direct Buffer");
        }
        return MemoryUtil.memAddress0(buffer) + (long) buffer.position() * elementSize(buffer);
    }

    static long bytes(Buffer buffer, int size) {
        if (buffer != null && (long) buffer.remaining() * elementSize(buffer) < size) {
            throw new IllegalArgumentException("remaining() < size < needed");
        }
        return address(buffer);
    }

    static long elements(Buffer buffer, int count) {
        if (buffer.remaining() < count) {
            throw new IllegalArgumentException("remaining() < count < needed");
        }
        return address(buffer);
    }

    private static int elementSize(Buffer buffer) {
        return buffer instanceof ByteBuffer ? 1 : buffer instanceof ShortBuffer ? 2 : 4;
    }
}
