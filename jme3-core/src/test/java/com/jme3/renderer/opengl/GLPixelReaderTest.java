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
package com.jme3.renderer.opengl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Reads of a graphics card that is several frames behind. Software renderers never are. */
public class GLPixelReaderTest extends FrameBufferTestSupport {

    private static final int SIZE = 8 * 8 * 4;

    /** The value that each buffer was filled with. */
    private final Map<Integer, Byte> buffers = new HashMap<>();
    private final Map<Integer, Integer> capacities = new HashMap<>();
    private final Set<Long> fences = new HashSet<>();
    private int nextBuffer = 1;
    private int boundBuffer;
    private byte value;
    private long nextFence = 1;
    /** Fences up to this one have been reached. */
    private long reached;
    private GLPixelReader reader;
    private final ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE);

    @BeforeEach
    void createReader() {
        InvocationHandler handler = (proxy, method, args) -> {
            switch (method.getName()) {
                case "glGenBuffers":
                    buffers.put(nextBuffer, (byte) 0);
                    capacities.put(nextBuffer, 0);
                    ((IntBuffer) args[0]).put(0, nextBuffer++);
                    return null;
                case "glDeleteBuffers":
                    assertTrue(buffers.remove(((IntBuffer) args[0]).get(0)) != null);
                    return null;
                case "glBindBuffer":
                    assertEquals(GLExt.GL_PIXEL_PACK_BUFFER_ARB, args[0]);
                    boundBuffer = (Integer) args[1];
                    return null;
                case "glBufferData":
                    capacities.put(boundBuffer, ((Number) args[1]).intValue());
                    return null;
                case "glReadPixels":
                    assertTrue(capacities.get(boundBuffer) >= (Integer) args[2] * (Integer) args[3] * 4);
                    buffers.put(boundBuffer, value);
                    return null;
                case "glGetBufferSubData":
                    ByteBuffer target = (ByteBuffer) args[2];
                    while (target.hasRemaining()) {
                        target.put(buffers.get(boundBuffer));
                    }
                    return null;
                case "glFenceSync":
                    fences.add(nextFence);
                    return nextFence++;
                case "glClientWaitSync":
                    assertTrue(fences.contains((Long) args[0]));
                    assertEquals(0L, args[2], "must not wait");
                    return (Long) args[0] <= reached ? GLExt.GL_ALREADY_SIGNALED : GLExt.GL_TIMEOUT_EXPIRED;
                case "glDeleteSync":
                    assertTrue(fences.remove((Long) args[0]));
                    return null;
                default:
                    return driver.invoke(proxy, method, args);
            }
        };
        GL2 gl = create(GL2.class, handler);
        GLExt glext = create(GLExt.class, handler);
        renderer = new GLRenderer(gl, glext, create(GLFbo.class, handler));
        renderer.initialize();
        reader = new GLPixelReader(renderer, gl, glext);
    }

    private static <T> T create(Class<T> api, InvocationHandler handler) {
        return api.cast(Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, handler));
    }

    private boolean start(FrameBuffer frameBuffer, int newValue) {
        value = (byte) newValue;
        boolean started = reader.start(frameBuffer, Format.RGBA8);
        assertEquals(0, boundBuffer, "other reads would write into the buffer");
        return started;
    }

    private void assertArrives(int expected) {
        assertTrue(reader.poll(pixels));
        assertEquals(0, boundBuffer);
        assertEquals(0, pixels.position());
        assertEquals(expected, pixels.get(0));
        assertEquals(expected, pixels.get(SIZE - 1));
    }

    @Test
    void readsArriveInOrderWhenTheyAreComplete() {
        FrameBuffer frameBuffer = framebuffer(texture());
        assertFalse(reader.poll(pixels));
        assertTrue(start(frameBuffer, 1));
        assertTrue(start(frameBuffer, 2));
        assertFalse(reader.poll(pixels));
        assertEquals(2, reader.getPendingReads());
        reached = 1;
        assertArrives(1);
        assertFalse(reader.poll(pixels));
        assertTrue(start(frameBuffer, 3));
        reached = 3;
        assertArrives(2);
        assertArrives(3);
        assertFalse(reader.poll(pixels));
        assertEquals(2, buffers.size(), "buffers are used again");
        assertTrue(fences.isEmpty());
    }

    @Test
    void refusesMoreReadsThanItHasBuffers() {
        FrameBuffer frameBuffer = framebuffer(texture());
        for (int i = 0; i < GLPixelReader.MAX_READS; i++) {
            assertTrue(start(frameBuffer, i));
        }
        assertFalse(start(frameBuffer, 100));
        reached = 1;
        assertArrives(0);
        assertTrue(start(frameBuffer, 101));
        reached = 100;
        for (int i = 1; i < GLPixelReader.MAX_READS; i++) {
            assertArrives(i);
        }
        assertArrives(101);
    }

    @Test
    void readsAreLostWithTheContext() {
        FrameBuffer frameBuffer = framebuffer(texture());
        start(frameBuffer, 1);
        start(frameBuffer, 2);
        renderer.resetGLObjects();
        buffers.clear();
        fences.clear();
        assertEquals(0, reader.getPendingReads());
        assertFalse(reader.poll(pixels));
        assertTrue(start(frameBuffer, 3));
        reached = 100;
        assertArrives(3);
    }

    @Test
    void disposeFreesEverything() {
        FrameBuffer frameBuffer = framebuffer(texture());
        start(frameBuffer, 1);
        start(frameBuffer, 2);
        reached = 1;
        assertArrives(1);
        reader.dispose();
        assertTrue(buffers.isEmpty());
        assertTrue(fences.isEmpty());
        assertEquals(0, reader.getPendingReads());
        assertTrue(start(frameBuffer, 3));
    }

    @Test
    void buffersGrowWithTheFrameBuffer() {
        FrameBuffer small = new FrameBuffer(2, 2, 1);
        small.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Format.RGBA8));
        reached = 100;
        assertTrue(start(small, 1));
        assertTrue(reader.poll(pixels));
        assertTrue(start(framebuffer(texture()), 2));
        assertArrives(2);
        assertEquals(1, buffers.size());
    }

    @Test
    void rejectsWhatItCannotRead() {
        FrameBuffer frameBuffer = framebuffer(texture());
        assertThrows(IllegalArgumentException.class, () -> reader.start(new FrameBuffer(8, 8, 1), Format.RGBA8));
        assertThrows(IllegalArgumentException.class, () -> reader.start(frameBuffer, Format.RGB8));
        start(frameBuffer, 1);
        reached = 1;
        assertThrows(IllegalArgumentException.class, () -> reader.poll(BufferUtils.createByteBuffer(SIZE - 1)));
        assertArrives(1);
    }
}
