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
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.raytracing.RayTracingMesh;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.Caps;
import com.jme3.renderer.TextureUnitException;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.bufferobject.BufferRegion;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture3D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.TextureCubeMap;
import com.jme3.texture.TextureImage;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.TextureTable;
import com.jme3.util.BufferUtils;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.vulkan.KHRSurface;
import org.lwjgl.vulkan.VK10;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Draws without a window. The tests are skipped on computers without Vulkan 1.3.
 * If the Khronos validation layer is installed, its errors fail the tests.
 */
public class VulkanRendererTest {

    private static final int SIZE = 64;
    private static final String VERTEX = "in vec3 inPosition;\nout vec2 texCoord;\n"
            + "void main() { texCoord = inPosition.xy * 0.5 + 0.5; gl_Position = vec4(inPosition, 1.0); }";

    private static final Logger deviceLogger = Logger.getLogger(VulkanDevice.class.getName());
    private static final List<String> errors = new ArrayList<>();
    private static final Handler errorCollector = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel() == Level.SEVERE) {
                errors.add(String.valueOf(record.getParameters()[0]));
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private static VulkanRenderer renderer;

    @BeforeAll
    public static void createRenderer() {
        VulkanRenderer created = new VulkanRenderer(VulkanSurface.headless(SIZE, SIZE));
        created.setDebugEnabled(true);
        try {
            created.initialize();
        } catch (RuntimeException | LinkageError exception) {
            Assumptions.abort("Vulkan is not available: " + exception.getMessage());
        }
        deviceLogger.addHandler(errorCollector);
        renderer = created;
    }

    @AfterAll
    public static void destroyRenderer() {
        if (renderer != null) {
            renderer.cleanup();
            deviceLogger.removeHandler(errorCollector);
            assertEquals(List.of(), errors);
        }
    }

    @AfterEach
    public void endFrame() {
        renderer.invalidateState();
        renderer.present();
        renderer.postFrame();
        List<String> found = new ArrayList<>(errors);
        errors.clear();
        assertEquals(List.of(), found);
    }

    @Test
    public void copiesKeepColorValues() {
        FrameBuffer source = frameBuffer(Format.RGBA8, 1);
        clear(source, new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
        useMainFrameBuffer();
        renderer.copyFrameBuffer(source, null, true, false);
        assertPixel(0x80, 0x80, 0x80, null);

        FrameBuffer multisampled = frameBuffer(Format.RGBA8, 4);
        clear(multisampled, new ColorRGBA(0.25f, 0.5f, 0.75f, 1f));
        renderer.copyFrameBuffer(multisampled, source, true, false);
        assertPixel(0x40, 0x80, 0xbf, source);
        useMainFrameBuffer();
        renderer.copyFrameBuffer(multisampled, null, true, false);
        assertPixel(0x40, 0x80, 0xbf, null);
    }

    @Test
    public void copiesToSrgbFrameBuffersEncodeColors() {
        FrameBuffer source = frameBuffer(Format.RGBA8, 1);
        clear(source, new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
        FrameBuffer target = new FrameBuffer(SIZE, SIZE, 1);
        target.setSrgb(true);
        target.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
        renderer.copyFrameBuffer(source, target, true, false);
        assertPixel(0xbc, 0xbc, 0xbc, target);
    }

    @Test
    public void mainFrameBufferIsReadAsTheScreenShowsIt() {
        FrameBuffer linear = frameBuffer(Format.RGBA16F, 1);
        clear(linear, new ColorRGBA(0.5f, 0.25f, 2f, 1f));
        renderer.setMainFrameBufferOverride(linear);
        renderer.setLinearizeSrgbImages(true);
        try {
            assertPixel(0xbc, 0x89, 0xff, null);
            assertPixel(0x80, 0x40, 0xff, linear);
        } finally {
            renderer.setLinearizeSrgbImages(false);
            renderer.setMainFrameBufferOverride(null);
        }
    }

    @Test
    public void slicesOf3dTexturesCanBeRenderedTo() {
        ArrayList<ByteBuffer> data = new ArrayList<>();
        data.add(null);
        Texture3D texture = new Texture3D(new Image(Format.RGBA8, 16, 16, 4, data, null, ColorSpace.Linear));
        FrameBuffer[] slices = new FrameBuffer[2];
        for (int i = 0; i < slices.length; i++) {
            slices[i] = new FrameBuffer(16, 16, 1);
            slices[i].addColorTarget(FrameBufferTarget.newTarget(texture).layer(1 + i));
            clear(slices[i], i == 0 ? ColorRGBA.Red : ColorRGBA.Green);
        }
        assertPixel(0xff, 0, 0, slices[0]);
        assertPixel(0, 0xff, 0, slices[1]);
        renderer.copyFrameBuffer(slices[0], slices[1], true, false);
        assertPixel(0xff, 0, 0, slices[1]);
    }

    @Test
    public void uniformsKeepTheirInitialValue() {
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "uniform float m_Red = 1.0;\nuniform vec2 m_Others = vec2(0.0, 0.5); // = 1\nout vec4 color;\n"
                + "void main() { color = vec4(m_Red, m_Others, 1.0); }");
        drawToMain(shader, triangle());
        assertPixel(0xff, 0, 0x80, null);
        shader.getUniform("m_Red").setValue(VarType.Float, 0f);
        drawToMain(shader, triangle());
        assertPixel(0, 0, 0x80, null);
    }

    @Test
    public void arraysOfMatricesKeepUpWithOtherUniforms() {
        // The first two are kept apart, the way motion vectors read the bones of two frames.
        Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\n#define COUNT 2\n"
                + "uniform mat4 m_Bones[COUNT];\nuniform float m_Red;\nuniform highp mat4 m_Old[ 1 ] ;\nuniform mat4 m_Third[1];\n"
                + "out vec3 value;\nvoid main() { gl_Position = vec4(inPosition, 1.0);\n"
                + "value = vec3(m_Red, m_Bones[1][3].y, m_Old[0][3].z * m_Third[0][3].x); }",
                ShaderType.Fragment, "in vec3 value;\nout vec4 color;\nvoid main() { color = vec4(value, 1.0); }");
        Matrix4f[] bones = {new Matrix4f(), new Matrix4f()};
        Matrix4f[] old = {new Matrix4f()};
        bones[1].setTranslation(0f, 0.5f, 0f);
        old[0].setTranslation(0f, 0f, 1f);
        shader.getUniform("m_Bones").setValue(VarType.Matrix4Array, bones);
        shader.getUniform("m_Old").setValue(VarType.Matrix4Array, old);
        Matrix4f third = new Matrix4f();
        third.setTranslation(1f, 0f, 0f);
        shader.getUniform("m_Third").setValue(VarType.Matrix4Array, new Matrix4f[] {third});
        shader.getUniform("m_Red").setValue(VarType.Float, 0f);
        drawToMain(shader, triangle());
        assertPixel(0, 0x80, 0xff, null);

        shader.getUniform("m_Bones").setValue(VarType.Matrix4Array, bones);
        shader.getUniform("m_Red").setValue(VarType.Float, 1f);
        drawToMain(shader, triangle());
        assertPixel(0xff, 0x80, 0xff, null);

        endFrame();
        shader.getUniform("m_Bones").setValue(VarType.Matrix4Array, bones);
        drawToMain(shader, triangle());
        assertPixel(0xff, 0x80, 0xff, null);

        bones[1].setTranslation(0f, 1f, 0f);
        shader.getUniform("m_Bones").setValue(VarType.Matrix4Array, bones);
        drawToMain(shader, triangle());
        assertPixel(0xff, 0xff, 0xff, null);
    }

    @Test
    public void integerAttributesCanBeReadAsIntegersAndFloats() {
        Mesh ints = triangle();
        ints.setBuffer(Type.BoneIndex, 4, new int[]{0, 200, 0, 1, 0, 200, 0, 1, 0, 200, 0, 1});
        Mesh bytes = triangle();
        VertexBuffer indices = new VertexBuffer(Type.BoneIndex);
        byte value = (byte) 200;
        indices.setupData(VertexBuffer.Usage.Static, 4, VertexBuffer.Format.UnsignedByte,
                BufferUtils.createByteBuffer(new byte[]{0, value, 0, 1, 0, value, 0, 1, 0, value, 0, 1}));
        bytes.setBuffer(indices);
        String fragment = "flat in vec4 value;\nout vec4 color;\nvoid main() { color = value; }";
        for (String type : new String[]{"ivec4", "uvec4", "vec4"}) {
            Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\nin " + type + " inBoneIndex;\n"
                    + "flat out vec4 value;\nvoid main() { value = vec4(inBoneIndex) / 255.0;"
                    + " gl_Position = vec4(inPosition, 1.0); }", ShaderType.Fragment, fragment);
            drawToMain(shader, ints);
            assertPixel(0, 200, 0, null);
            drawToMain(shader, bytes);
            assertPixel(0, 200, 0, null);
        }
    }

    @Test
    public void interleavedAttributesOfEveryFormatCanBeRead() {
        String fragment = "flat in vec4 value;\nout vec4 color;\nvoid main() { color = value; }";
        Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\nin vec3 inTexCoord;\n"
                + "flat out vec4 value;\nvoid main() { value = vec4(inTexCoord / 255.0, 1.0);"
                + " gl_Position = vec4(inPosition, 1.0); }", ShaderType.Fragment, fragment);
        for (VertexBuffer.Format format : VertexBuffer.Format.values()) {
            if (format == VertexBuffer.Format.Half) {
                continue; // Mesh.setInterleaved() can't store it
            }
            VertexBuffer values = new VertexBuffer(Type.TexCoord);
            Buffer data = VertexBuffer.createBuffer(format, 3, 3);
            for (int i = 0; i < 9; i++) {
                put(data, i, 20 + 40 * (i % 3));
            }
            values.setupData(VertexBuffer.Usage.Static, 3, format, data);
            Mesh mesh = new Mesh();
            mesh.setBuffer(values);
            // Comes last, so that 3 bytes per vertex put it where GPUs can't read floats.
            mesh.setBuffer(Type.Position, 3, new float[]{-1, -1, 0, 3, -1, 0, -1, 3, 0});
            mesh.updateCounts();
            mesh.setInterleaved();
            drawToMain(shader, mesh);
            assertPixel(20, 60, 100, null);
        }
    }

    private static void put(Buffer data, int index, int value) {
        if (data instanceof ByteBuffer) {
            ((ByteBuffer) data).put(index, (byte) value);
        } else if (data instanceof ShortBuffer) {
            ((ShortBuffer) data).put(index, (short) value);
        } else if (data instanceof IntBuffer) {
            ((IntBuffer) data).put(index, value);
        } else if (data instanceof DoubleBuffer) {
            ((DoubleBuffer) data).put(index, value);
        } else {
            ((FloatBuffer) data).put(index, value);
        }
    }

    @Test
    public void layersCanBeCopiedToThemselves() {
        ArrayList<Image> layers = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            layers.add(new Image(Format.RGBA8, 16, 16, BufferUtils.createByteBuffer(16 * 16 * 4), null,
                    ColorSpace.Linear));
        }
        FrameBuffer target = new FrameBuffer(16, 16, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(new TextureArray(layers)).layer(1));
        clear(target, ColorRGBA.Green);
        renderer.copyFrameBuffer(target, target, true, false);
        assertPixel(0, 0xff, 0, target);
    }

    @Test
    public void geometryShadersEmitVerticesConditionally() {
        String geometry = "layout(triangles) in;\nlayout(triangle_strip, max_vertices = 3) out;\n"
                + "uniform int m_Emit;\nvoid main() { for (int i = 0; i < 3; i++) {"
                + " gl_Position = gl_in[i].gl_Position;"
                + " if (m_Emit == 1) EmitVertex(); else gl_Position = vec4(0.0); } EndPrimitive(); }";
        Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\n"
                + "void main() { gl_Position = vec4(inPosition, 1.0); }", ShaderType.Geometry, geometry,
                ShaderType.Fragment, "out vec4 color;\nvoid main() { color = vec4(0.0, 1.0, 0.0, 1.0); }");
        shader.getUniform("m_Emit").setValue(VarType.Int, 1);
        drawToMain(shader, triangle());
        assertPixel(0, 0xff, 0, null);
    }

    @Test
    public void pointsHaveASizeOfOne() {
        Mesh points = new Mesh();
        points.setMode(Mesh.Mode.Points);
        points.setBuffer(Type.Position, 3, new float[]{3f / SIZE - 1f, 3f / SIZE - 1f, 0});
        points.updateCounts();
        drawToMain(shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "out vec4 color;\nvoid main() { color = vec4(0.0, 1.0, 0.0, 1.0); }"), points);
        assertPixel(0, 0xff, 0, null);
    }

    @Test
    public void windowsShowColorsUnchanged() {
        int srgb = KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR;
        int plain = VulkanSwapchain.rate(VK10.VK_FORMAT_B8G8R8A8_UNORM, srgb);
        int deep = VulkanSwapchain.rate(VK10.VK_FORMAT_A2B10G10R10_UNORM_PACK32, srgb);
        int converting = VulkanSwapchain.rate(VK10.VK_FORMAT_B8G8R8A8_SRGB, srgb);
        assertTrue(plain > deep && deep > converting);
    }

    @Test
    public void textureCanBeSampledAndWrittenByOneShader() throws TextureUnitException {
        Texture2D texture = new Texture2D(SIZE, SIZE, Format.RGBA8);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.getImage().setMipMapSizes(new int[]{SIZE * SIZE * 4, SIZE * SIZE});
        FrameBuffer[] levels = new FrameBuffer[2];
        for (int i = 0; i < levels.length; i++) {
            levels[i] = new FrameBuffer(SIZE >> i, SIZE >> i, 1);
            levels[i].setMipMapsGenerationHint(false);
            levels[i].addColorTarget(FrameBufferTarget.newTarget(texture).level(i));
        }
        clear(levels[0], ColorRGBA.Red);
        Shader shader = shader(ShaderType.Compute, "layout(local_size_x = 8, local_size_y = 8) in;\n"
                + "uniform sampler2D m_Source;\nlayout(rgba8) uniform writeonly image2D m_Target;\nvoid main() {"
                + " vec4 c = texelFetch(m_Source, ivec2(gl_GlobalInvocationID.xy) * 2, 0);"
                + " imageStore(m_Target, ivec2(gl_GlobalInvocationID.xy), c.grba); }");
        shader.getUniform("m_Source").setValue(VarType.Int, 0);
        shader.getUniform("m_Target").setValue(VarType.Int, 1);
        for (int i = 0; i < 2; i++) {
            renderer.setTexture(0, texture);
            renderer.setTextureImage(1, new TextureImage(texture, 1, -1, TextureImage.Access.WriteOnly));
            renderer.dispatchCompute(shader, SIZE / 16, SIZE / 16, 1);
        }
        assertPixel(0, 0xff, 0, levels[1]);
    }

    @Test
    public void shadersDecideWhatIsDrawn() {
        BufferObject groups = new BufferObject();
        groups.initializeGpuOnly(16);
        BufferObject arguments = new BufferObject();
        arguments.initializeGpuOnly(64);
        BufferObject indices = new BufferObject();
        indices.initializeGpuOnly(12);
        Shader count = shader(ShaderType.Compute, "layout(local_size_x = 1) in;\nuniform int m_Count;\n"
                + "layout(std430, binding = 0) buffer Groups { uint groups[4]; };\n"
                + "void main() { groups = uint[4](0u, uint(m_Count), 1u, 1u); }");
        Shader write = shader(ShaderType.Compute, "layout(local_size_x = 1) in;\n"
                + "layout(std430, binding = 1) buffer Arguments { uint arguments[16]; };\n"
                + "layout(std430, binding = 2) buffer Indices { uint indices[3]; };\nvoid main() {\n"
                + "for (int i = 0; i < 16; i++) { arguments[i] = 0u; }\n"
                + "arguments[4] = 3u; arguments[5] = 1u; indices = uint[3](5u, 6u, 7u); }");
        Shader clear = shader(ShaderType.Compute, "layout(local_size_x = 1) in;\n"
                + "layout(std430, binding = 1) buffer Arguments { uint arguments[16]; };\n"
                + "void main() { arguments[4] = 0u; }");
        // Without indices the vertices 0 to 2 don't cover anything.
        Shader draw = shader(ShaderType.Vertex, "void main() { int i = gl_VertexID - 5;\n"
                + "gl_Position = i < 0 ? vec4(2.0, 2.0, 0.0, 1.0)"
                + " : vec4(i == 1 ? 3.0 : -1.0, i == 2 ? 3.0 : -1.0, 0.0, 1.0); }", ShaderType.Fragment,
                "out vec4 color;\nvoid main() { color = vec4(0.0, 1.0, float(gl_PrimitiveID), 1.0); }");
        for (int i = 0; i < 6; i++) {
            renderer.setShaderStorageBufferObject(0, groups);
            renderer.setShaderStorageBufferObject(1, arguments);
            renderer.setShaderStorageBufferObject(2, indices);
            count.getUniform("m_Count").setValue(VarType.Int, i % 2);
            renderer.dispatchCompute(clear, 1, 1, 1);
            renderer.dispatchCompute(count, 1, 1, 1);
            renderer.dispatchComputeIndirect(write, groups, 4);
            clear(null, ColorRGBA.Red);
            useMainFrameBuffer();
            renderer.applyRenderState(RenderState.ADDITIONAL);
            renderer.setShader(draw);
            renderer.drawIndirect(Mesh.Mode.Triangles, null, arguments, 16);
            assertPixel(0xff, 0, 0, null);
            useMainFrameBuffer();
            renderer.drawIndirect(Mesh.Mode.Triangles, indices, arguments, 16);
            assertPixel(i % 2 == 0 ? 0xff : 0, i % 2 == 0 ? 0 : 0xff, 0, null);
            renderer.postFrame();
        }
    }

    @Test
    public void computeResultsReachDraws() {
        BufferObject buffer = new BufferObject();
        buffer.initializeEmpty(16);
        Shader compute = shader(ShaderType.Compute, "layout(local_size_x = 1) in;\n"
                + "layout(std430, binding = 0) buffer Values { vec4 value; };\n"
                + "void main() { value += vec4(0.2, 0.0, 0.0, 1.0); }");
        Shader draw = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "layout(std430, binding = 0) readonly buffer Values { vec4 value; };\nout vec4 color;\n"
                + "void main() { color = value; }");
        for (int i = 1; i <= 5; i++) {
            renderer.setShaderStorageBufferObject(0, buffer);
            renderer.dispatchCompute(compute, 1, 1, 1);
            drawToMain(draw, triangle());
            assertPixel(0x33 * i, 0, 0, null);
            renderer.setShaderStorageBufferObject(0, buffer);
            drawToMain(draw, triangle());
            renderer.postFrame();
        }
    }

    @Test
    public void verticesOfPatchesShareVaryingLocations() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.TesselationShader));
        StringBuilder[] parts = new StringBuilder[6];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = new StringBuilder();
        }
        for (int i = 0; i < 10; i++) {
            parts[0].append("out vec4 a").append(i).append(";\n");
            parts[1].append("a").append(i).append(" = vec4(0.1);\n");
            parts[2].append("in vec4 a").append(i).append("[]; out vec4 b").append(i).append("[4];\n");
            parts[3].append("b").append(i).append("[gl_InvocationID] = a").append(i).append("[gl_InvocationID];\n");
            parts[4].append("in vec4 b").append(i).append("[];\n");
            parts[5].append("sum += b").append(i).append("[0];\n");
        }
        Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\n" + parts[0] + "void main() {" + parts[1]
                + "gl_Position = vec4(inPosition, 1.0); }",
                ShaderType.TessellationControl, "layout(vertices = 4) out;\n" + parts[2] + "void main() {" + parts[3]
                + "gl_out[gl_InvocationID].gl_Position = gl_in[gl_InvocationID].gl_Position;"
                + "for (int i = 0; i < 4; i++) gl_TessLevelOuter[i] = 1.0;"
                + "gl_TessLevelInner[0] = gl_TessLevelInner[1] = 1.0; }",
                ShaderType.TessellationEvaluation, "layout(quads) in;\nout vec4 total;\n" + parts[4]
                + "void main() { vec4 sum = vec4(0.0);" + parts[5] + "total = sum;"
                + "gl_Position = vec4(gl_TessCoord.xy * 2.0 - 1.0, 0.0, 1.0); }",
                ShaderType.Fragment, "in vec4 total;\nout vec4 color;\nvoid main() { color = total; }");
        Mesh mesh = new Mesh();
        mesh.setMode(Mesh.Mode.Patch);
        mesh.setPatchVertexCount(4);
        mesh.setBuffer(Type.Position, 3, new float[12]);
        mesh.updateCounts();
        drawToMain(shader, mesh);
        assertPixel(0xff, 0xff, 0xff, null);
    }

    @Test
    public void deletingTheBoundFrameBufferSelectsTheMainOne() {
        FrameBuffer deleted = frameBuffer(Format.RGBA8, 1);
        renderer.setFrameBuffer(deleted);
        renderer.deleteFrameBuffer(deleted);
        renderer.setBackgroundColor(ColorRGBA.Green);
        renderer.clearBuffers(true, false, false);
        assertPixel(0, 0xff, 0, null);
    }

    @Test
    public void replacedImagesStayAttached() throws TextureUnitException {
        Texture2D texture = new Texture2D(SIZE, SIZE, Format.RGBA8);
        FrameBuffer target = new FrameBuffer(SIZE, SIZE, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(texture));
        clear(target, ColorRGBA.Red);
        // Using it as a storage image for the first time needs another image.
        renderer.setTextureImage(0, new TextureImage(texture));
        renderer.setBackgroundColor(ColorRGBA.Blue);
        renderer.clearBuffers(true, false, false);
        assertPixel(0, 0, 0xff, target);
    }

    /**
     * Creates the data of an image whose largest levels are missing. Red tells the level, green the
     * layer and blue the version.
     */
    private static ArrayList<ByteBuffer> coloredLevels(int[] sizes, int firstLevel, int layers, int version) {
        ArrayList<ByteBuffer> result = new ArrayList<>();
        for (int layer = 0; layer < layers; layer++) {
            int size = 0;
            for (int level = firstLevel; level < sizes.length; level++) {
                size += sizes[level];
            }
            ByteBuffer data = BufferUtils.createByteBuffer(size);
            for (int level = firstLevel; level < sizes.length; level++) {
                for (int i = 0; i < sizes[level]; i += 4) {
                    data.put((byte) (level * 40)).put((byte) (layer * 40)).put((byte) version).put((byte) -1);
                }
            }
            data.flip();
            result.add(data);
        }
        return result;
    }

    private static void drawLevel(Shader shader, Texture texture, float lod) throws TextureUnitException {
        renderer.setTexture(0, texture);
        shader.getUniform("m_Lod").setValue(VarType.Float, lod);
        drawToMain(shader, triangle());
    }

    @Test
    public void mipmapLevelsCanBeAddedAndRemoved() throws TextureUnitException {
        // Not a power of two, so the sizes of the levels are rounded.
        int[] sizes = new int[6];
        for (int i = 0; i < sizes.length; i++) {
            sizes[i] = Math.max(1, 50 >> i) * Math.max(1, 50 >> i) * 4;
        }
        for (Texture.Type type : new Texture.Type[]{Texture.Type.TwoDimensional, Texture.Type.TwoDimensionalArray,
            Texture.Type.CubeMap}) {
            boolean cube = type == Texture.Type.CubeMap;
            int layers = type == Texture.Type.TwoDimensional ? 1 : cube ? 6 : 3;
            Image image = new Image(Format.RGBA8, 50, 50, 1, coloredLevels(sizes, 0, layers, 0), sizes,
                    ColorSpace.Linear);
            image.setLevels(3, coloredLevels(sizes, 3, layers, 0));
            Texture texture = cube ? new TextureCubeMap(image)
                    : layers == 1 ? new Texture2D(image) : new TextureArray();
            texture.setImage(image);
            texture.setMinFilter(Texture.MinFilter.Trilinear);
            // The last layer, or the face at negative Z
            Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform "
                    + (cube ? "samplerCube" : layers == 1 ? "sampler2D" : "sampler2DArray") + " m_Map;\n"
                    + "uniform float m_Lod;\nin vec2 texCoord;\nout vec4 color;\n"
                    + "void main() { color = textureLod(m_Map, "
                    + (cube ? "vec3(texCoord * 0.01 - 0.005, -1.0)" : layers == 1 ? "texCoord" : "vec3(texCoord, 2.0)")
                    + ", m_Lod); }");
            shader.getUniform("m_Map").setValue(VarType.Int, 0);
            int green = (layers - 1) * 40;

            drawLevel(shader, texture, 0f);
            assertPixel(3 * 40, green, 0, null);
            // Another version shows that only new levels are uploaded. All of this is one frame.
            image.setLevels(1, coloredLevels(sizes, 1, layers, 99));
            for (int lod = 0; lod < 5; lod++) {
                drawLevel(shader, texture, lod);
                assertPixel((1 + lod) * 40, green, lod < 2 ? 99 : 0, null);
            }
            image.setLevels(2, coloredLevels(sizes, 2, layers, 50));
            drawLevel(shader, texture, 0f);
            assertPixel(2 * 40, green, 99, null);
            drawLevel(shader, texture, 3f);
            assertPixel(5 * 40, green, 0, null);

            for (int first : new int[]{0, 5, 4, 0, 3}) {
                renderer.postFrame();
                image.setLevels(first, coloredLevels(sizes, first, layers, 0));
                drawLevel(shader, texture, 0f);
                assertPixel(first * 40, green, 0, null);
            }
            // The largest level is relative to the complete image.
            image.setMinLod(3.5f);
            drawLevel(shader, texture, 0f);
            assertPixel(140, green, 0, null);
            image.setMinLod(0f);
            drawLevel(shader, texture, 0f);
            assertPixel(120, green, 0, null);
        }
    }

    @Test
    public void earlierDrawsKeepTheirMipmapLevels() throws TextureUnitException {
        int[] sizes = {16, 4};
        Image image = new Image(Format.RGBA8, 2, 2, 1, coloredLevels(sizes, 0, 1, 0), sizes, ColorSpace.Linear);
        image.setLevels(1, coloredLevels(sizes, 1, 1, 0));
        Texture2D texture = new Texture2D(image);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform sampler2D m_Map;\n"
                + "uniform float m_Lod;\nout vec4 color;\n"
                + "void main() { color = textureLod(m_Map, vec2(0.5), m_Lod); }");
        shader.getUniform("m_Map").setValue(VarType.Int, 0);
        shader.getUniform("m_Lod").setValue(VarType.Float, 0f);
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        FrameBuffer second = frameBuffer(Format.RGBA8, 1);
        for (FrameBuffer target : new FrameBuffer[]{first, second}) {
            renderer.setFrameBuffer(target);
            renderer.setViewPort(0, 0, SIZE, SIZE);
            renderer.setTexture(0, texture);
            renderer.setShader(shader);
            renderer.renderMesh(triangle(), 0, 1, null);
            image.setLevels(0, coloredLevels(sizes, 0, 1, 0));
        }
        assertPixel(40, 0, 0, first);
        assertPixel(0, 0, 0, second);
    }

    @Test
    public void grayscaleTexturesCanBeModified() {
        renderer.setLinearizeSrgbImages(true);
        Image image = new Image(Format.Luminance8, 4, 4, BufferUtils.createByteBuffer(16), ColorSpace.sRGB);
        Image change = new Image(Format.Luminance8, 2, 2, BufferUtils.createByteBuffer(4), ColorSpace.sRGB);
        renderer.modifyTexture(new Texture2D(image), change, 1, 1);
        renderer.setLinearizeSrgbImages(false);
    }

    @Test
    public void mixedMultisampledTargetsAgreeOnTheSampleCount() {
        FrameBuffer target = new FrameBuffer(SIZE, SIZE, 4);
        target.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA32F));
        target.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8UI));
        target.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
        target.setMultiTarget(true);
        renderer.setFrameBuffer(target);
        renderer.clearBuffers(true, true, false);
    }

    @Test
    public void profilingTasksDoNotRunOut() {
        for (int i = 0; i < 6; i++) {
            int[] tasks = renderer.generateProfilingTasks(100);
            renderer.startProfiling(tasks[99]);
            renderer.stopProfiling();
            renderer.postFrame();
            renderer.postFrame();
            renderer.postFrame();
            assertTrue(renderer.isTaskResultAvailable(tasks[99]));
        }
    }

    /** Clip space goes from 1 at the near plane to 0 at the far plane. */
    @Test
    public void reversedDepthKeepsTheNearestSurface() {
        FrameBuffer frameBuffer = frameBuffer(Format.RGBA8, 1);
        frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth32F));
        String fragment = "out vec4 color;\nvoid main() { color = vec4(COLOR, 1.0); }";
        Shader red = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, fragment.replace("COLOR", "1, 0, 0"));
        Shader green = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, fragment.replace("COLOR", "0, 1, 0"));
        Shader blue = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, fragment.replace("COLOR", "0, 0, 1"));
        RenderState state = new RenderState();
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        // The second time, the clear is recorded in the middle of a render pass.
        for (int i = 0; i < 2; i++) {
            renderer.setFrameBuffer(frameBuffer);
            renderer.setViewPort(0, 0, SIZE, SIZE);
            renderer.setReversedDepth(true);
            renderer.clearBuffers(true, true, false);
            drawAt(green, 0.001f, state);
            drawAt(red, 0.0001f, state);
            assertPixel(0, 255, 0, frameBuffer);
            // Beyond the near plane, and beyond the far plane
            renderer.setViewPort(0, 0, SIZE, SIZE);
            drawAt(red, 1.1f, state);
            drawAt(red, -0.1f, state);
            assertPixel(0, 255, 0, frameBuffer);
            renderer.setViewPort(0, 0, SIZE, SIZE);
            drawAt(blue, 0.9f, state);
            drawAt(red, 0.5f, state);
        }
        assertPixel(0, 0, 255, frameBuffer);

        // The same pipelines without it
        renderer.setReversedDepth(false);
        renderer.setViewPort(0, 0, SIZE, SIZE);
        renderer.clearBuffers(true, true, false);
        drawAt(green, -0.9f, state);
        drawAt(red, 0.5f, state);
        assertPixel(0, 255, 0, frameBuffer);
        frameBuffer.dispose();
    }

    private static void drawAt(Shader shader, float z, RenderState state) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, new float[]{-1, -1, z, 3, -1, z, -1, 3, z});
        mesh.updateCounts();
        renderer.applyRenderState(state);
        renderer.setShader(shader);
        renderer.renderMesh(mesh, 0, 1, null);
    }

    @Test
    public void changedMeshesDontAffectEarlierDraws() {
        Shader shader = shader(ShaderType.Vertex, "in vec3 inPosition;\nin vec4 inColor;\nout vec4 color;\n"
                + "void main() { color = inColor; gl_Position = vec4(inPosition, 1.0); }",
                ShaderType.Fragment, "in vec4 color;\nout vec4 result;\nvoid main() { result = color; }");
        Mesh mesh = triangle();
        VertexBuffer colors = new VertexBuffer(Type.Color);
        colors.setupData(VertexBuffer.Usage.Stream, 4, VertexBuffer.Format.UnsignedByte,
                BufferUtils.createByteBuffer(12));
        colors.setNormalized(true);
        mesh.setBuffer(colors);
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        // Long enough for the memory of old data to be used again
        for (int frame = 0; frame < 6; frame++) {
            setColor(colors, 10 + frame * 20);
            useMainFrameBuffer();
            drawToMain(shader, mesh);
            renderer.copyFrameBuffer(null, first, true, false);
            setColor(colors, 20 + frame * 20);
            drawToMain(shader, mesh);
            assertPixel(10 + frame * 20, 0, 0, first);
            assertPixel(20 + frame * 20, 0, 0, null);
            renderer.postFrame();
        }
    }

    private static void setColor(VertexBuffer colors, int red) {
        ByteBuffer data = (ByteBuffer) colors.getData();
        for (int i = 0; i < 3; i++) {
            data.putInt(i * 4, 0).put(i * 4, (byte) red).put(i * 4 + 3, (byte) 255);
        }
        colors.updateData(data);
    }

    @Test
    public void changedTexturesDontAffectEarlierDraws() throws TextureUnitException {
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform sampler2D m_Texture;\n"
                + "out vec4 color;\nvoid main() { color = textureLod(m_Texture, vec2(0.5), 1.0); }");
        shader.getUniform("m_Texture").setValue(VarType.Int, 0);
        Image image = new Image(Format.RGBA8, SIZE, SIZE, BufferUtils.createByteBuffer(SIZE * SIZE * 4),
                ColorSpace.Linear);
        Texture2D texture = new Texture2D(image);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        for (int frame = 0; frame < 6; frame++) {
            // The first change of a frame can happen before all draws, the second one can't.
            fill(image, 10 + frame * 20);
            image.setUpdateNeeded();
            renderer.setTexture(0, texture);
            drawToMain(shader, triangle());
            renderer.copyFrameBuffer(null, first, true, false);
            useMainFrameBuffer();
            fill(image, 20 + frame * 20);
            image.setUpdateNeeded();
            renderer.setTexture(0, texture);
            drawToMain(shader, triangle());
            assertPixel(10 + frame * 20, 0, 0, first);
            assertPixel(20 + frame * 20, 0, 0, null);
            renderer.postFrame();
        }
    }

    @Test
    public void modifiedTexturesDontAffectEarlierDraws() throws TextureUnitException {
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform sampler2D m_Texture;\n"
                + "out vec4 color;\nvoid main() { color = texelFetch(m_Texture, ivec2(1), 0); }");
        shader.getUniform("m_Texture").setValue(VarType.Int, 0);
        Texture2D texture = new Texture2D(SIZE, SIZE, Format.RGBA8);
        Image change = new Image(Format.RGBA8, 2, 2, BufferUtils.createByteBuffer(16), ColorSpace.Linear);
        FrameBuffer target = new FrameBuffer(SIZE, SIZE, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(texture));
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        for (int frame = 0; frame < 6; frame++) {
            if (frame % 2 == 0) {
                // The change comes after clearing, although clearing waits for the first draw.
                clear(target, ColorRGBA.Green);
            }
            fill(change, 10 + frame * 20);
            renderer.modifyTexture(texture, change, 1, 1);
            renderer.setTexture(0, texture);
            drawToMain(shader, triangle());
            renderer.copyFrameBuffer(null, first, true, false);
            useMainFrameBuffer();
            fill(change, 20 + frame * 20);
            renderer.modifyTexture(texture, change, 1, 1);
            drawToMain(shader, triangle());
            assertPixel(10 + frame * 20, 0, 0, first);
            assertPixel(20 + frame * 20, 0, 0, null);
            renderer.postFrame();
        }
    }

    @Test
    public void changedTexturesOfTablesDontAffectEarlierDraws() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.BindlessTexture));
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "#extension GL_EXT_nonuniform_qualifier : require\nuniform sampler2D m_Textures[];\n"
                + "uniform int m_Number;\nout vec4 color;\n"
                + "void main() { color = texelFetch(m_Textures[m_Number], ivec2(1), 0); }");
        Image image = new Image(Format.RGBA8, 4, 4, BufferUtils.createByteBuffer(64), ColorSpace.Linear);
        TextureTable table = new TextureTable();
        table.add(new Texture2D(image));
        shader.getUniform("m_Textures").setValue(VarType.TextureTable, table);
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        for (int frame = 0; frame < 6; frame++) {
            fill(image, 10 + frame * 20);
            image.setUpdateNeeded();
            drawToMain(shader, triangle());
            renderer.copyFrameBuffer(null, first, true, false);
            fill(image, 20 + frame * 20);
            image.setUpdateNeeded();
            drawToMain(shader, triangle());
            assertPixel(10 + frame * 20, 0, 0, first);
            assertPixel(20 + frame * 20, 0, 0, null);
            renderer.postFrame();
        }
        table.dispose();
    }

    private static void fill(Image image, int red) {
        ByteBuffer data = image.getData(0);
        for (int i = 0; i < data.capacity(); i += 4) {
            data.put(i, (byte) red).put(i + 1, (byte) 0).put(i + 2, (byte) 0).put(i + 3, (byte) 255);
        }
    }

    @Test
    public void changedPartsOfBuffersDontAffectEarlierDraws() {
        Shader shader = bufferShader();
        BufferObject buffer = new BufferObject();
        buffer.initializeEmpty(16);
        BufferRegion red = new BufferRegion(0, 3);
        BufferRegion others = new BufferRegion(4, 15);
        buffer.setRegions(Arrays.asList(red, others));
        FrameBuffer first = frameBuffer(Format.RGBA8, 1);
        for (int frame = 0; frame < 6; frame++) {
            setRed(buffer, red, 10 + frame * 20);
            renderer.setShaderStorageBufferObject(0, buffer);
            drawToMain(shader, triangle());
            renderer.copyFrameBuffer(null, first, true, false);
            useMainFrameBuffer();
            setRed(buffer, red, 20 + frame * 20);
            renderer.setShaderStorageBufferObject(0, buffer);
            drawToMain(shader, triangle());
            assertPixel(10 + frame * 20, 0, 0, first);
            assertPixel(20 + frame * 20, 0, 0, null);
            renderer.postFrame();
        }
    }

    private static void setRed(BufferObject buffer, BufferRegion region, int red) {
        buffer.getData().putFloat(0, red / 255f);
        region.markDirty();
        buffer.setUpdateNeeded(false);
    }

    /** Drivers use the handles of destroyed objects again, which must not bring old bindings back. */
    @Test
    public void shadersReadBuffersAndTexturesThatReplaceDeletedOnes() throws TextureUnitException {
        Shader buffers = bufferShader();
        Shader textures = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform sampler2D m_Texture;\n"
                + "out vec4 color;\nvoid main() { color = texelFetch(m_Texture, ivec2(0), 0); }");
        textures.getUniform("m_Texture").setValue(VarType.Int, 0);
        BufferObject kept = new BufferObject();
        for (int frame = 0; frame < 40; frame++) {
            int red = 10 + frame * 5;
            BufferObject buffer = new BufferObject();
            // Other sizes need other memory. The same size gets the memory of old data.
            for (BufferObject object : Arrays.asList(buffer, kept)) {
                object.setData((ByteBuffer) BufferUtils.createByteBuffer(16 << frame / 10 % 2)
                        .putFloat(red / 255f).putFloat(0f).putFloat(0f).putFloat(1f).rewind());
                object.setUpdateNeeded();
                renderer.setShaderStorageBufferObject(0, object);
                clear(null, ColorRGBA.Blue);
                drawToMain(buffers, triangle());
                assertPixel(red, 0, 0, null);
            }
            buffer.dispose();
            renderer.deleteBuffer(buffer);

            Image image = new Image(Format.RGBA8, 4, 4, BufferUtils.createByteBuffer(64), ColorSpace.Linear);
            fill(image, red);
            renderer.setTexture(0, new Texture2D(image));
            clear(null, ColorRGBA.Blue);
            drawToMain(textures, triangle());
            assertPixel(red, 0, 0, null);
            renderer.deleteImage(image);
            renderer.postFrame();
        }
    }

    private static Shader bufferShader() {
        return shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "layout(std430, binding = 0) readonly buffer Values { vec4 value; };\nout vec4 color;\n"
                + "void main() { color = value; }");
    }

    @Test
    public void raysHitWhatIsInTheScene() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.RayQuery));
        Shader shader = rayShader();
        RayTracingScene scene = new RayTracingScene();
        assertHit(shader, scene, false);
        shader = rayShader(); // without any scene
        assertHit(shader, null, false);

        RayTracingScene.Instance instance = scene.add(new RayTracingMesh(quad(Mesh.Mode.Triangles)));
        assertHit(shader, scene, true);
        instance.setTransform(new Matrix4f(1, 0, 0, 5, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1));
        assertHit(shader, scene, false);
        instance.setTransform(new Matrix4f());
        assertHit(shader, scene, true);
        instance.setMask(2);
        assertHit(shader, scene, false);
        instance.setMask(1);
        assertHit(shader, scene, true);
        instance.setTransform(new Matrix4f(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1));
        assertHit(shader, scene, false);
        assertTrue(scene.remove(instance));

        for (Mesh.Mode mode : new Mesh.Mode[]{Mesh.Mode.TriangleStrip, Mesh.Mode.TriangleFan}) {
            instance = scene.add(new RayTracingMesh(quad(mode)));
            assertHit(shader, scene, true);
            scene.clear();
        }
        // Enough to need more memory for the scene.
        RayTracingMesh shared = new RayTracingMesh(quad(Mesh.Mode.Triangles));
        for (int i = 0; i < 200; i++) {
            scene.add(shared).setTransform(new Matrix4f(1, 0, 0, i * 5, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1));
        }
        assertHit(shader, scene, true);
        scene.dispose();
        renderer.postFrame();
    }

    @Test
    public void raysHitMovedVertices() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.RayQuery));
        Shader shader = rayShader();
        Mesh mesh = quad(Mesh.Mode.Triangles);
        mesh.setDynamic();
        RayTracingScene scene = new RayTracingScene();
        RayTracingMesh rayMesh = new RayTracingMesh(mesh);
        assertTrue(rayMesh.isDeforming());
        scene.add(rayMesh);
        VertexBuffer position = mesh.getBuffer(Type.Position);
        for (int frame = 0; frame < 140; frame++) {
            boolean hit = frame % 3 != 0;
            position.updateData(BufferUtils.createFloatBuffer(quadPositions(hit ? 0f : 4f)));
            if (frame < 60 || frame > 126) {
                assertHit(shader, scene, hit);
            } else {
                renderer.updateRayTracingScene(scene);
            }
            renderer.postFrame();
        }

        // While the scene isn't updated, the memory it was built from gets other data.
        for (int pause = 1; pause < 9; pause++) {
            boolean hit = pause % 2 == 0;
            for (int frame = 0; frame < pause; frame++) {
                position.updateData(BufferUtils.createFloatBuffer(quadPositions(hit ? 0f : 4f)));
                renderer.updateBufferData(position);
                renderer.postFrame();
            }
            assertHit(shader, scene, hit);
            renderer.postFrame();
        }

        // Positions that a compute shader writes
        BufferObject positions = new BufferObject();
        positions.initializeEmpty(4 * RayTracingMesh.POSITION_STRIDE);
        rayMesh.setPositions(positions);
        Shader compute = shader(ShaderType.Compute, "layout(local_size_x = 4) in;\nuniform float m_Offset;\n"
                + "layout(std430, binding = 0) buffer Positions { vec4 positions[]; };\nvoid main() {"
                + " uint i = gl_GlobalInvocationID.x; positions[i] = vec4((i & 1u) * 2.0 - 1.0 + m_Offset,"
                + " (i >> 1) * 2.0 - 1.0, 0.0, 1.0); }");
        for (int frame = 0; frame < 4; frame++) {
            boolean hit = frame % 2 == 0;
            compute.getUniform("m_Offset").setValue(VarType.Float, hit ? 0f : 4f);
            renderer.setShaderStorageBufferObject(0, positions);
            renderer.dispatchCompute(compute, 1, 1, 1);
            rayMesh.setUpdateNeeded();
            assertHit(shader, scene, hit);
            renderer.postFrame();
        }
    }

    @Test
    public void allScenesNoticeAChangedMesh() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.RayQuery));
        Shader shader = rayShader();
        Mesh mesh = quad(Mesh.Mode.Triangles);
        RayTracingMesh rayMesh = new RayTracingMesh(mesh);
        RayTracingScene[] scenes = {new RayTracingScene(), new RayTracingScene()};
        for (RayTracingScene scene : scenes) {
            scene.add(rayMesh);
            assertHit(shader, scene, true);
        }
        for (float offset : new float[]{4f, 0f, 4f}) {
            mesh.setBuffer(Type.Position, 3, quadPositions(offset));
            for (RayTracingScene scene : scenes) {
                assertHit(shader, scene, offset == 0f);
            }
        }
        mesh.setBuffer(Type.Position, 3, quadPositions(0f));
        mesh.setBuffer(Type.Index, 3, new short[0]);
        assertHit(shader, scenes[0], false);
        mesh.setBuffer(Type.Index, 3, new short[]{0, 1, 2, 2, 1, 3});
        assertHit(shader, scenes[0], true);
        assertHit(shader, scenes[1], true);
    }

    @Test
    public void scenesCanBeDeletedAndCreatedAgain() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.RayQuery));
        Shader shader = rayShader();
        for (int i = 0; i < 24; i++) {
            boolean hit = i % 2 == 0;
            RayTracingScene scene = new RayTracingScene();
            RayTracingMesh mesh = new RayTracingMesh(quad(Mesh.Mode.Triangles));
            scene.add(mesh).setTransform(new Matrix4f(1, 0, 0, hit ? 0 : 5, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1));
            assertHit(shader, scene, hit);
            renderer.deleteRayTracingScene(scene);
            renderer.deleteRayTracingMesh(mesh);
            if (i % 3 == 0) {
                assertHit(shader, scene, hit); // creates both again
                renderer.deleteRayTracingScene(scene);
                renderer.deleteRayTracingMesh(mesh);
            }
            if (i >= 8) {
                renderer.postFrame(); // the first ones all share a frame
            }
        }
    }

    @Test
    public void raysRunTheShadersOfWhatTheyHit() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.RayTracingPipeline));
        String extension = "#extension GL_EXT_ray_tracing : require\n";
        String payload = extension + "layout(location = 0) rayPayloadInEXT float value;\n";
        Shader shader = new Shader();
        shader.addSource(ShaderType.RayGeneration, "rays", extension
                + "layout(location = 0) rayPayloadEXT float value;\nuniform accelerationStructureEXT m_Scene;\n"
                + "uniform int m_Miss;\nlayout(std430, binding = 0) buffer Results { float results[]; };\n"
                + "void main() { value = 0.0;"
                + " traceRayEXT(m_Scene, gl_RayFlagsNoneEXT, 255, 0, 0, m_Miss,"
                + " vec3(gl_LaunchIDEXT.x * 5.0 + 0.1, 0.2, 3.0), 0.0, vec3(0.0, 0.0, -1.0), 10.0, 0);"
                + " results[gl_LaunchIDEXT.y * gl_LaunchSizeEXT.x + gl_LaunchIDEXT.x] = value; }",
                "", "GLSL460");
        String offset = "uniform float m_Offset;\n";
        shader.addSource(ShaderType.Miss, "far", payload + offset + "void main() { value = m_Offset + 10.0; }",
                "", "GLSL460");
        shader.addSource(ShaderType.Miss, "farther", payload + "void main() { value += 20.0; }", "", "GLSL460");
        shader.addSource(ShaderType.ClosestHit, "first", payload + offset
                + "void main() { value += m_Offset + 1.0 + gl_InstanceCustomIndexEXT; }", "", "GLSL460");
        shader.addSource(ShaderType.ClosestHit, "second", payload + "void main() { value += 2.0; }", "", "GLSL460");
        // Only the second group has holes, everywhere.
        Shader.ShaderSource holes = new Shader.ShaderSource(ShaderType.AnyHit);
        holes.setSource(payload + "void main() { value += 100.0; ignoreIntersectionEXT; }");
        holes.setLanguage("GLSL460");
        holes.setDefines("");
        shader.addSource(holes, 1);

        RayTracingScene scene = new RayTracingScene();
        RayTracingMesh mesh = new RayTracingMesh(quad(Mesh.Mode.Triangles));
        RayTracingScene.Instance[] instances = new RayTracingScene.Instance[3];
        for (int i = 0; i < 3; i++) {
            instances[i] = scene.add(mesh);
            instances[i].setTransform(new Matrix4f(1, 0, 0, i * 5, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1));
        }
        instances[0].setCustomId(3);
        instances[1].setHitGroup(1);
        instances[2].setHitGroup(1);
        instances[2].setOpaque(false);

        BufferObject results = new BufferObject();
        results.initializeEmpty(8 * 4);
        shader.getUniform("m_Scene").setValue(VarType.AccelerationStructure, scene);
        shader.getUniform("m_Offset").setValue(VarType.Float, 0.5f);
        shader.getUniform("m_Miss").setValue(VarType.Int, 0);
        assertTraced(shader, results, 4.5f, 2f, 10.5f, 10.5f);
        shader.getUniform("m_Miss").setValue(VarType.Int, 1);
        assertTraced(shader, results, 4.5f, 2f, 120f, 20f);
        instances[0].setHitGroup(1);
        assertTraced(shader, results, 2f, 2f, 120f, 20f);
        renderer.postFrame();
        shader.dispose();
        scene.dispose();
        renderer.postFrame();
    }

    /** Traces four rays twice, and compares all results with the expected ones, using another shader. */
    private static void assertTraced(Shader rays, BufferObject results, float... expected) {
        renderer.setShaderStorageBufferObject(0, results);
        renderer.traceRays(rays, 4, 2, 1);
        Shader check = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment, "uniform vec4 m_Expected;\n"
                + "layout(std430, binding = 0) readonly buffer Results { vec4 results[2]; };\nout vec4 color;\n"
                + "void main() { color = vec4(lessThan(abs(results[0] - m_Expected) + abs(results[1] - m_Expected),"
                + " vec4(0.01))); color.r *= color.a; color.a = 1.0; }");
        check.getUniform("m_Expected").setValue(VarType.Vector4,
                new Vector4f(expected[0], expected[1], expected[2], expected[3]));
        drawToMain(check, triangle());
        assertPixel(0xff, 0xff, 0xff, null);
    }

    @Test
    public void texturesAreReadByNumber() {
        Assumptions.assumeTrue(renderer.getCaps().contains(Caps.BindlessTexture));
        Shader shader = shader(ShaderType.Vertex, VERTEX, ShaderType.Fragment,
                "#extension GL_EXT_nonuniform_qualifier : require\n"
                + "uniform sampler2D m_Textures[];\nuniform int m_Number;\nuniform sampler2D m_Other;\n"
                + "out vec4 color;\nvoid main() {"
                + " color = textureLod(m_Textures[nonuniformEXT(m_Number)], vec2(0.5), 0.0)"
                + " + textureLod(m_Other, vec2(0.5), 0.0); }");
        assertTexture(shader, 0, 0); // without any table

        TextureTable table = new TextureTable();
        assertTexture(shader, table, 0, 0);
        Texture2D first = gray(10);
        assertEquals(0, table.add(first));
        assertEquals(1, table.add(gray(20)));
        assertEquals(0, table.add(first));
        assertTexture(shader, table, 0, 10);
        assertTexture(shader, table, 1, 20);
        // Added while the set is in use, and so many that there has to be a larger one
        for (int i = 2; i < 200; i++) {
            assertEquals(i, table.add(gray(i)));
            if (i < 5) {
                assertTexture(shader, table, i, i);
            }
        }
        assertTexture(shader, table, 199, 199);
        assertTexture(shader, table, 1, 20);

        // Another texture at the same place, while earlier commands still use the old one
        assertTrue(table.remove(first));
        assertEquals(0, table.add(gray(77)));
        assertTexture(shader, table, 0, 77);
        // New contents, which need another image
        Texture2D changing = gray(5);
        int number = table.add(changing);
        assertTexture(shader, table, number, 5);
        changing.setImage(gray(6).getImage());
        assertTexture(shader, table, number, 6);
        renderer.deleteImage(changing.getImage());
        assertTexture(shader, table, number, 6);

        // Drawn by the GPU just before
        Texture2D target = new Texture2D(8, 8, Format.RGBA8);
        FrameBuffer frameBuffer = new FrameBuffer(8, 8, 1);
        frameBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(target));
        int drawn = table.add(target);
        clear(frameBuffer, new ColorRGBA(100 / 255f, 100 / 255f, 100 / 255f, 1f));
        assertTexture(shader, table, drawn, 100);

        renderer.deleteTextureTable(table);
        assertTexture(shader, table, 1, 20);
        renderer.postFrame();
        assertTexture(shader, table, 2, 2);
        table.dispose();
        renderer.postFrame();
    }

    private static Texture2D gray(int value) {
        ByteBuffer data = BufferUtils.createByteBuffer(4);
        data.put((byte) value).put((byte) value).put((byte) value).put((byte) 255).flip();
        return new Texture2D(new Image(Format.RGBA8, 1, 1, data, ColorSpace.Linear));
    }

    private static void assertTexture(Shader shader, TextureTable table, int number, int gray) {
        shader.getUniform("m_Textures").setValue(VarType.TextureTable, table);
        assertTexture(shader, number, gray);
    }

    private static void assertTexture(Shader shader, int number, int gray) {
        shader.getUniform("m_Number").setValue(VarType.Int, number);
        drawToMain(shader, triangle());
        assertPixel(gray, gray, gray, null);
    }

    /** Makes the screen red if a ray along the Z axis hits something, or else green. */
    private static Shader rayShader() {
        Shader shader = new Shader();
        shader.addSource(ShaderType.Vertex, "rays", VERTEX, "", "GLSL450");
        shader.addSource(ShaderType.Fragment, "rays", "#extension GL_EXT_ray_query : require\n"
                + "uniform accelerationStructureEXT m_Scene;\nout vec4 color;\nvoid main() {"
                + " rayQueryEXT query; rayQueryInitializeEXT(query, m_Scene, gl_RayFlagsNoneEXT, 1u,"
                + " vec3(0.1, 0.2, 3.0), 0.0, vec3(0.0, 0.0, -1.0), 10.0);"
                + " while (rayQueryProceedEXT(query)) { }"
                + " bool hit = rayQueryGetIntersectionTypeEXT(query, true) != 0u;"
                + " bool front = hit && rayQueryGetIntersectionFrontFaceEXT(query, true);"
                + " color = hit ? vec4(1.0, 0.0, front, 1.0) : vec4(0.0, 1.0, 0.0, 1.0); }", "", "GLSL450");
        return shader;
    }

    private static void assertHit(Shader shader, RayTracingScene scene, boolean hit) {
        if (scene != null) {
            shader.getUniform("m_Scene").setValue(VarType.AccelerationStructure, scene);
        }
        drawToMain(shader, triangle());
        assertPixel(hit ? 0xff : 0, hit ? 0 : 0xff, hit ? 0xff : 0, null);
    }

    private static float[] quadPositions(float offset) {
        return new float[]{offset - 1, -1, 0, offset + 1, -1, 0, offset - 1, 1, 0, offset + 1, 1, 0};
    }

    /** A square whose front faces positive Z. */
    private static Mesh quad(Mesh.Mode mode) {
        Mesh mesh = new Mesh();
        mesh.setMode(mode);
        mesh.setBuffer(Type.Position, 3, quadPositions(0f));
        mesh.setBuffer(Type.Index, 3, mode == Mesh.Mode.TriangleFan ? new short[]{0, 1, 3, 2}
                : mode == Mesh.Mode.TriangleStrip ? new short[]{0, 1, 2, 3} : new short[]{0, 1, 2, 2, 1, 3});
        mesh.updateCounts();
        return mesh;
    }

    private static Shader shader(Object... stages) {
        Shader shader = new Shader();
        for (int i = 0; i < stages.length; i += 2) {
            shader.addSource((ShaderType) stages[i], "test " + stages[i], (String) stages[i + 1], "", "GLSL450");
        }
        return shader;
    }

    private static Mesh triangle() {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, new float[]{-1, -1, 0, 3, -1, 0, -1, 3, 0});
        mesh.updateCounts();
        return mesh;
    }

    private static FrameBuffer frameBuffer(Format format, int samples) {
        FrameBuffer result = new FrameBuffer(SIZE, SIZE, samples);
        result.addColorTarget(FrameBufferTarget.newTarget(format));
        return result;
    }

    private static void clear(FrameBuffer frameBuffer, ColorRGBA color) {
        renderer.setFrameBuffer(frameBuffer);
        renderer.setBackgroundColor(color);
        renderer.clearBuffers(true, false, false);
    }

    private static void useMainFrameBuffer() {
        renderer.setFrameBuffer(null);
        renderer.setViewPort(0, 0, SIZE, SIZE);
    }

    private static void drawToMain(Shader shader, Mesh mesh) {
        useMainFrameBuffer();
        RenderState state = new RenderState();
        state.setDepthTest(false);
        state.setDepthWrite(false);
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        renderer.applyRenderState(state);
        renderer.setShader(shader);
        renderer.renderMesh(mesh, 0, 1, null);
    }

    private static void assertPixel(int red, int green, int blue, FrameBuffer frameBuffer) {
        renderer.setFrameBuffer(frameBuffer);
        renderer.setViewPort(1, 1, 1, 1);
        ByteBuffer pixel = BufferUtils.createByteBuffer(4);
        renderer.readFrameBuffer(frameBuffer, pixel);
        int[] expected = {red, green, blue};
        for (int i = 0; i < 3; i++) {
            assertEquals(expected[i], pixel.get(i) & 0xff, 1.5, "color channel " + i);
        }
    }
}
