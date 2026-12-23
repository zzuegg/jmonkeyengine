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

import com.jme3.material.RenderState;
import com.jme3.renderer.RendererException;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.util.BufferUtils;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests what the Vulkan renderer keeps on disk.
 */
public class VulkanCacheTest {

    private static final long HOUR = 60L * 60 * 1000;

    @TempDir
    Path folder;

    @Test
    public void damagedFilesAreIgnored() throws IOException {
        VulkanCache cache = new VulkanCache(folder.toFile());
        assertNull(cache.readBuffer("test"));
        ByteBuffer data = BufferUtils.createByteBuffer(100);
        data.put(7, (byte) 42);
        cache.writeBuffer("test", data);
        assertEquals(data, cache.readBuffer("test"));

        Path file = singleFile("test");
        byte[] bytes = Files.readAllBytes(file);
        bytes[60]++;
        Files.write(file, bytes);
        assertNull(cache.readBuffer("test"));
        Files.write(file, new byte[5]);
        assertNull(cache.readBuffer("test"));
        assertFalse(cache.read("test", in -> { }));
    }

    @Test
    public void onlyOwnFilesAreDeletedWhenOld() throws IOException {
        VulkanCache cache = new VulkanCache(folder.toFile());
        cache.writeBuffer("old", BufferUtils.createByteBuffer(4));
        cache.writeBuffer("new", BufferUtils.createByteBuffer(4));
        File old = singleFile("old").toFile();
        File other = Files.createFile(folder.resolve("savegame.dat")).toFile();
        long longAgo = System.currentTimeMillis() - 100 * 24 * HOUR;
        assertTrue(old.setLastModified(longAgo));
        assertTrue(other.setLastModified(longAgo));

        cache = new VulkanCache(folder.toFile());
        assertFalse(old.exists());
        assertTrue(other.exists());
        assertEquals(4, cache.readBuffer("new").remaining());
    }

    @Test
    public void pipelineKeysSurviveStoring() {
        VulkanPipelines.Key key = new VulkanPipelines.Key();
        RenderState state = new RenderState();
        state.setBlendMode(RenderState.BlendMode.AlphaSumA);
        key.setBlend(state);
        key.topologyClass = 3;
        key.patchVertices = 5;
        key.wireframe = true;
        key.colorWrite = false;
        key.samples = 4;
        key.depthFormat = 126;
        key.stencilFormat = 127;
        key.colorCount = 2;
        key.colorFormats[0] = 37;
        key.colorFormats[1] = 97;
        key.inputCount = 2;
        for (int i = 0; i < 2 * VulkanPipelines.Key.INPUT_SIZE; i++) {
            key.inputs[i] = 100 + i;
        }
        VulkanPipelines.Key copy = VulkanPipelines.Key.fromInts(key.toInts(), null);
        assertTrue(key.equals(copy));
        assertArrayEquals(key.toInts(), copy.toInts());
        copy.inputs[7]++;
        assertFalse(key.equals(copy));
    }

    @Test
    public void nextRunKnowsAllPipelines() throws IOException {
        draw();
        File used = singleFile("used-").toFile();
        File shader = folder.toFile().listFiles((parent, name) -> name.startsWith("shader-"))[0];
        long before = (System.currentTimeMillis() / 1000 - 3600) * 1000;
        assertTrue(used.setLastModified(before));
        assertTrue(shader.setLastModified(before));

        draw();
        assertEquals(before, used.lastModified(), "a pipeline was not known");
        assertEquals(before, shader.lastModified(), "a shader was compiled again");
    }

    /** Runs a renderer that draws a green picture. */
    private void draw() {
        VulkanRenderer renderer = new VulkanRenderer(VulkanSurface.headless(8, 8));
        renderer.setCacheFolder(folder.toFile());
        try {
            renderer.initialize();
        } catch (RendererException | LinkageError exception) {
            Assumptions.abort("Vulkan is not available: " + exception.getMessage());
        }
        Shader shader = new Shader();
        shader.addSource(ShaderType.Vertex, "test.vert", "in vec3 inPosition;\n"
                + "void main() { gl_Position = vec4(inPosition * 2.0 - 1.0, 1.0); }", "", "GLSL150");
        shader.addSource(ShaderType.Fragment, "test.frag", "out vec4 color;\n"
                + "void main() { color = vec4(0.0, 1.0, 0.0, 1.0); }", "", "GLSL150");
        Mesh mesh = new Quad(1, 1);
        renderer.setViewPort(0, 0, 8, 8);
        renderer.setShader(shader);
        renderer.renderMesh(mesh, 0, 1, null);
        ByteBuffer pixels = BufferUtils.createByteBuffer(8 * 8 * 4);
        renderer.readFrameBuffer(null, pixels);
        assertEquals(0, pixels.get(0));
        assertEquals((byte) 255, pixels.get(1));
        renderer.postFrame();
        renderer.cleanup();
    }

    private Path singleFile(String prefix) {
        File[] files = folder.toFile().listFiles((parent, name) -> name.startsWith(prefix));
        assertEquals(1, files.length);
        return files[0].toPath();
    }
}
