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
package com.jme3.post.technique;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Smooths edges, thin lines and highlights by combining several frames. Each frame shows
 * the scene from a slightly different point inside the pixels, and motion vectors tell
 * where a pixel was before. Goes into
 * {@link com.jme3.renderer.framegraph.RenderSlots#ANTI_ALIASING}.
 * <p>
 * Transparent objects and other movement that {@link MotionVectors} does not cover can
 * leave short trails. Objects in the translucent bucket are drawn after this technique if
 * the view port has scene processors. Their edges at solid objects can then tremble a
 * little, so use the transparent bucket for them.
 */
public class TemporalAntiAliasing extends RenderTechnique {

    private static final int JITTER_COUNT = 16;

    private int frames = 16;
    private MotionVectors motionVectors;
    private Material material;
    private final Matrix4f projection = new Matrix4f();
    private final Vector2f jitter = new Vector2f();

    /**
     * Returns how many frames are combined.
     *
     * @return the number of frames
     */
    public int getFrames() {
        return frames;
    }

    /**
     * Sets how many frames are combined when nothing changes. More make a smoother and
     * calmer picture, fewer react faster to changes that motion vectors do not cover.
     *
     * @param frames the number of frames, 2 to 64 (default 16)
     */
    public void setFrames(int frames) {
        if (frames < 2 || frames > 64) {
            throw new IllegalArgumentException("frames must be between 2 and 64: " + frames);
        }
        this.frames = frames;
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null) {
            material.setFloat("MaxLength", frames - 1f);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return MotionVectors.isSupported(renderer)
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        motionVectors = new MotionVectors();
        motionVectors.initialize(assetManager);
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/TemporalAntiAliasing.j3md");
        updateMaterial();
    }

    @Override
    protected void updateCamera(Camera camera, int width, int height, long frame) {
        findJitter(frame);
        projection.set(camera.getProjectionMatrix());
        // Adding a part of w moves everything on the screen by the same distance.
        float x = jitter.x * 2f / width;
        float y = jitter.y * 2f / height;
        projection.m00 += x * projection.m30;
        projection.m01 += x * projection.m31;
        projection.m02 += x * projection.m32;
        projection.m03 += x * projection.m33;
        projection.m10 += y * projection.m30;
        projection.m11 += y * projection.m31;
        projection.m12 += y * projection.m32;
        projection.m13 += y * projection.m33;
        camera.setProjectionMatrix(projection);
    }

    private void findJitter(long frame) {
        int index = (int) (frame % JITTER_COUNT) + 1;
        jitter.set(halton(index, 2) - 0.5f, halton(index, 3) - 0.5f);
    }

    /** Points that cover an area evenly, no matter how many of them are used. */
    private static float halton(int index, int base) {
        float result = 0f;
        float fraction = 1f;
        while (index > 0) {
            fraction /= base;
            result += fraction * (index % base);
            index /= base;
        }
        return result;
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture result = builder.createTexture("SmoothColor", TextureDesc.screen(Format.RGBA16F));
        FrameHistory color = builder.createHistory("Color", TextureDesc.screen(Format.RGBA16F));
        FrameHistory length = builder.createHistory("Length", TextureDesc.screen(Format.RG16F));
        FrameTexture velocity = motionVectors.build(builder);
        builder.addPass("Temporal anti-aliasing")
                .write(result).write(color.current()).write(length.current())
                .fullscreen(material)
                .texture("Velocity", velocity)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .texture("History", color.previous())
                .texture("HistoryLength", length.previous())
                .prepare(context -> prepare(context, color));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    private void prepare(PassContext context, FrameHistory history) {
        findJitter(context.getFrame());
        material.setVector2("Jitter", jitter);
        material.setVector2("Resolution", new Vector2f(context.getWidth(), context.getHeight()));
        material.setBoolean("HistoryValid", context.isHistoryValid(history));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        motionVectors.cleanup();
        motionVectors = null;
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(frames, "frames", 16);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        frames = ic.readInt("frames", 16);
    }
}
