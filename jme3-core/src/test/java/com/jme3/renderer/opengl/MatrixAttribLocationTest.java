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

import com.jme3.renderer.Caps;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.Shader;
import com.jme3.util.BufferUtils;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Verifies that each slot of a matrix attribute reads its own row, also if shaders have
 * the attribute at different locations.
 */
public class MatrixAttribLocationTest {
    private static final int LOCATION = 4;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 7, 8})
    public void rowsFollowTheLocationOfTheShader(int secondLocation) {
        RecordingGl gl = new RecordingGl();
        GLRenderer renderer = gl.renderer();
        Mesh mesh = triangle();
        VertexBuffer matrices = buffer(VertexBuffer.Type.InstanceData, 16);

        for (int location : new int[] {LOCATION, secondLocation, LOCATION}) {
            renderer.setShader(shader(location, -1));
            renderer.renderMesh(mesh, 0, 4, new VertexBuffer[] {matrices});
            checkRows(gl, matrices, location);
        }
    }

    @Test
    public void rowsReturnAfterAnotherAttributeUsedTheirSlot() {
        RecordingGl gl = new RecordingGl();
        GLRenderer renderer = gl.renderer();
        Mesh mesh = triangle();
        VertexBuffer matrices = buffer(VertexBuffer.Type.InstanceData, 16);
        renderer.setShader(shader(LOCATION, -1));
        renderer.renderMesh(mesh, 0, 4, new VertexBuffer[] {matrices});

        // All in one draw, so that no slot is cleared in between.
        renderer.setShader(shader(LOCATION, LOCATION + 2));
        renderer.setVertexAttrib(buffer(VertexBuffer.Type.Color, 4));
        renderer.setShader(shader(LOCATION, -1));
        renderer.setVertexAttrib(matrices);
        checkRows(gl, matrices, LOCATION);
    }

    private static void checkRows(RecordingGl gl, VertexBuffer matrices, int location) {
        for (int i = 0; i < 4; i++) {
            assertEquals(matrices.getId(), gl.buffers[location + i], "Buffer of row " + i);
            assertEquals(16L * i, gl.offsets[location + i], "Offset of row " + i);
        }
    }

    private static VertexBuffer buffer(VertexBuffer.Type type, int components) {
        VertexBuffer buffer = new VertexBuffer(type);
        buffer.setupData(VertexBuffer.Usage.Static, components, VertexBuffer.Format.Float,
                BufferUtils.createFloatBuffer(components * 4));
        buffer.setInstanceSpan(1);
        return buffer;
    }

    private static Mesh triangle() {
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0});
        return mesh;
    }

    private static Shader shader(int matrixLocation, int colorLocation) {
        Shader shader = new Shader();
        shader.setId(1 + matrixLocation * 16 + colorLocation + 1);
        shader.clearUpdateNeeded();
        shader.getAttribute(VertexBuffer.Type.Position).setLocation(0);
        shader.getAttribute(VertexBuffer.Type.InstanceData).setLocation(matrixLocation);
        shader.getAttribute(VertexBuffer.Type.Color).setLocation(colorLocation);
        return shader;
    }

    private static final class RecordingGl implements InvocationHandler {
        private final int[] buffers = new int[16];
        private final long[] offsets = new long[16];
        private int nextBufferId = 10;
        private int boundBuffer;

        private <T> T proxy(Class<T> api) {
            return api.cast(Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[] {api}, this));
        }

        private GLRenderer renderer() {
            GLRenderer renderer = new GLRenderer(proxy(GL.class), proxy(GLExt.class), proxy(GLFbo.class));
            renderer.getCaps().add(Caps.MeshInstancing);
            return renderer;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {
            switch (method.getName()) {
                case "glGenBuffers":
                    ((IntBuffer) arguments[0]).put(0, nextBufferId++);
                    break;
                case "glBindBuffer":
                    boundBuffer = (Integer) arguments[1];
                    break;
                case "glVertexAttribPointer":
                    int slot = (Integer) arguments[0];
                    buffers[slot] = boundBuffer;
                    offsets[slot] = ((Number) arguments[5]).longValue();
                    break;
                default:
                    break;
            }
            if (method.getReturnType() == boolean.class) {
                return false;
            }
            if (method.getReturnType() == int.class) {
                return 0;
            }
            return null;
        }
    }
}
