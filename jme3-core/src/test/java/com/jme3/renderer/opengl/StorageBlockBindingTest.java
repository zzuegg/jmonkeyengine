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
package com.jme3.renderer.opengl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jme3.renderer.Caps;
import com.jme3.renderer.RendererException;
import com.jme3.shader.Shader;
import com.jme3.shader.ShaderBufferBlock.BufferType;
import com.jme3.shader.bufferobject.BufferObject;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests that storage buffers are bound where the shader reads them.
 */
class StorageBlockBindingTest {

    private int declaredBinding = 5;
    private final List<String> calls = new ArrayList<>();

    @Test
    void openglEsUsesTheDeclaredBinding() {
        draw(true, 3);
        assertEquals(Arrays.asList("glGetProgramResourceIndex", "glGetShaderStorageBlockBinding",
                "glBindBufferBase 5"), calls);
    }

    @Test
    void openglAssignsTheBinding() {
        draw(false, 3);
        assertEquals(Arrays.asList("glBindBufferBase 2", "glGetProgramResourceIndex",
                "glShaderStorageBlockBinding 2"), calls);
    }

    @Test
    void openglEsAllowsBindingsThatTheContextDoesNotRemember() {
        declaredBinding = 20;
        draw(true, 1);
        assertEquals("glBindBufferBase 20", calls.get(calls.size() - 1));
    }

    @Test
    void openglEsReportsBlocksWithTheSameBinding() {
        assertThrows(RendererException.class, () -> draw(true, 1, "m_A", "m_B"));
    }

    private void draw(boolean es, int times) {
        draw(es, times, "m_Buffer");
    }

    private void draw(boolean es, int times, String... blockNames) {
        GL gl = (GL) Proxy.newProxyInstance(GL.class.getClassLoader(), new Class<?>[]{GL.class},
                (proxy, method, arguments) -> defaultValue(method.getReturnType()));
        GLExt glext = (GLExt) Proxy.newProxyInstance(GLExt.class.getClassLoader(), new Class<?>[]{GLExt.class},
                (proxy, method, arguments) -> {
                    switch (method.getName()) {
                        case "glBindBufferBase":
                            calls.add("glBindBufferBase " + arguments[1]);
                            return null;
                        case "glShaderStorageBlockBinding":
                            calls.add("glShaderStorageBlockBinding " + arguments[2]);
                            return null;
                        case "glGetProgramResourceIndex":
                            calls.add(method.getName());
                            return 1;
                        case "glGetShaderStorageBlockBinding":
                            calls.add(method.getName());
                            return declaredBinding;
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
        GLRenderer renderer = new GLRenderer(gl, glext, null);
        renderer.getCaps().add(Caps.ShaderStorageBufferObject);
        if (es) {
            renderer.getCaps().add(Caps.OpenGLES31);
        }
        BufferObject buffer = new BufferObject();
        buffer.setId(71);
        buffer.setBinding(2);
        buffer.clearUpdateNeeded();
        Shader shader = new Shader();
        shader.setId(9);
        for (String name : blockNames) {
            shader.getBufferBlock(name).setBufferObject(BufferType.ShaderStorageBufferObject, buffer);
        }
        for (int i = 0; i < times; i++) {
            renderer.updateShaderBufferBlocks(shader);
        }
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        return type == long.class ? (Object) 0L : null;
    }
}
