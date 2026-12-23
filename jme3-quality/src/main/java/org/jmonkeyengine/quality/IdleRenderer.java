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
package org.jmonkeyengine.quality;

import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.Statistics;
import com.jme3.renderer.opengl.GLFence;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureImage;
import com.jme3.util.NativeObject;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.EnumSet;

/**
 * A renderer that draws nothing, to measure the engine without a driver. The engine skips rendering
 * altogether for {@link com.jme3.system.NullRenderer}. With this one it does everything up to the
 * calls a real renderer would get: culling, sorting, choosing shaders and setting parameters.
 */
final class IdleRenderer implements Renderer {

    private final EnumSet<Caps> caps = EnumSet.allOf(Caps.class);
    private final EnumMap<Limits, Integer> limits = new EnumMap<>(Limits.class);
    private final Statistics statistics = new Statistics();
    private FrameBuffer current;

    IdleRenderer() {
        // A desktop driver: the mobile variants would select other shaders.
        // There is no Slang compiler here, and older versions don't know Slang.
        caps.removeIf(cap -> cap.name().startsWith("OpenGLES")
                || cap.name().equals("Slang")
                || cap == Caps.GLSL300 || cap == Caps.GLSL310 || cap == Caps.GLSL320);
        for (Limits limit : Limits.values()) {
            limits.put(limit, 16384);
        }
    }

    @Override
    public void initialize() {
    }

    @Override
    public EnumSet<Caps> getCaps() {
        return caps;
    }

    @Override
    public EnumMap<Limits, Integer> getLimits() {
        return limits;
    }

    @Override
    public Statistics getStatistics() {
        return statistics;
    }

    @Override
    public void invalidateState() {
    }

    @Override
    public void clearBuffers(boolean color, boolean depth, boolean stencil) {
    }

    @Override
    public void setBackgroundColor(ColorRGBA color) {
    }

    @Override
    public void applyRenderState(RenderState state) {
    }

    @Override
    public void setDepthRange(float start, float end) {
    }

    @Override
    public void postFrame() {
    }

    @Override
    public void setViewPort(int x, int y, int width, int height) {
    }

    @Override
    public void setClipRect(int x, int y, int width, int height) {
    }

    @Override
    public void clearClipRect() {
    }

    @Override
    public void setShader(Shader shader) {
    }

    @Override
    public void deleteShader(Shader shader) {
    }

    @Override
    public void deleteShaderSource(ShaderSource source) {
    }

    @Override
    @Deprecated
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyDepth) {
    }

    @Override
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyColor, boolean copyDepth) {
    }

    @Override
    public void setFrameBuffer(FrameBuffer fb) {
        current = fb;
    }

    @Override
    public void setMainFrameBufferOverride(FrameBuffer fb) {
    }

    @Override
    public void readFrameBuffer(FrameBuffer fb, ByteBuffer byteBuf) {
    }

    @Override
    public void readFrameBufferWithFormat(FrameBuffer fb, ByteBuffer byteBuf, Image.Format format) {
    }

    @Override
    public void deleteFrameBuffer(FrameBuffer fb) {
    }

    @Override
    public void setTexture(int unit, Texture tex) {
    }

    @Override
    public void setTextureImage(int unit, TextureImage tex) {
    }

    @Override
    public void modifyTexture(Texture tex, Image pixels, int x, int y) {
    }

    @Override
    public void deleteImage(Image image) {
    }

    @Override
    public void updateBufferData(VertexBuffer vb) {
    }

    @Override
    public void updateShaderStorageBufferObjectData(BufferObject bo) {
    }

    @Override
    public void updateUniformBufferObjectData(BufferObject bo) {
    }

    @Override
    public void deleteBuffer(VertexBuffer vb) {
    }

    @Override
    public void deleteBuffer(BufferObject bo) {
    }

    @Override
    public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData) {
    }

    @Override
    public void resetGLObjects() {
    }

    @Override
    public void cleanup() {
    }

    @Override
    public void setDefaultAnisotropicFilter(int level) {
    }

    @Override
    public void setAlphaToCoverage(boolean value) {
    }

    @Override
    public void setMainFrameBufferSrgb(boolean srgb) {
    }

    @Override
    public void setLinearizeSrgbImages(boolean linearize) {
    }

    @Override
    public int[] generateProfilingTasks(int numTasks) {
        return new int[numTasks];
    }

    @Override
    public void startProfiling(int taskId) {
    }

    @Override
    public void stopProfiling() {
    }

    @Override
    public long getProfilingTime(int taskId) {
        return 0;
    }

    @Override
    public boolean isTaskResultAvailable(int taskId) {
        return true;
    }

    @Override
    public boolean getAlphaToCoverage() {
        return false;
    }

    @Override
    public int getDefaultAnisotropicFilter() {
        return 1;
    }

    @Override
    public float getMaxLineWidth() {
        return 1;
    }

    @Override
    public boolean isLinearizeSrgbImages() {
        return true;
    }

    @Override
    public boolean isMainFrameBufferSrgb() {
        return true;
    }

    @Override
    public FrameBuffer getCurrentFrameBuffer() {
        return current;
    }

    @Override
    public void setShaderStorageBufferObject(int bindingPoint, BufferObject bufferObject) {
    }

    @Override
    public void setUniformBufferObject(int bindingPoint, BufferObject bufferObject) {
    }

    @Override
    public void deleteFence(GLFence fence) {
    }

    @Override
    public void registerNativeObject(NativeObject nativeObject) {
    }
}
