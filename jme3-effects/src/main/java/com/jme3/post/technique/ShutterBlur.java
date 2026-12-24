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
import com.jme3.math.Vector2f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Base class of the effects for {@link RenderSlots#MOTION_BLUR}, which blur what moves, like a
 * camera whose shutter is open for a moment. The streaks have the same length at all frame
 * rates.
 * <p>
 * Covers the movement of the camera and all movement that {@link MotionVectors} knows.
 * Transparent objects are blurred like what is behind them.
 *
 * @see MotionBlur
 * @see FastMotionBlur
 */
public abstract class ShutterBlur extends RenderTechnique {

    private float exposureTime = 0.01f;
    private float maxLength = 0.05f;

    private MotionVectors motionVectors;
    private int resets;
    private final Map<ViewPort, Integer> seenResets = new WeakHashMap<>();

    /** Only for the engine, until it is clear what other techniques need. */
    ShutterBlur() {
    }

    public float getExposureTime() {
        return exposureTime;
    }

    /**
     * Sets how long the shutter is open. This is only for the look of movement, and does not
     * change the brightness.
     *
     * @param time in seconds. Films usually have 1/48. (&ge;0, default 0.01)
     */
    public void setExposureTime(float time) {
        if (!(time >= 0f && time < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("time must not be negative: " + time);
        }
        exposureTime = time;
    }

    public float getMaxLength() {
        return maxLength;
    }

    /**
     * Limits the length of the streaks.
     *
     * @param length relative to the height of the picture (0.004 to 0.2, default 0.05)
     */
    public void setMaxLength(float length) {
        if (!(length >= 0.004f && length <= 0.2f)) {
            throw new IllegalArgumentException("length must be between 0.004 and 0.2: " + length);
        }
        maxLength = length;
        invalidate();
    }

    /**
     * Leaves out the blur in the next frame, for example after the camera has jumped to
     * another place.
     */
    public void reset() {
        resets++;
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
    }

    @Override
    protected final void build(FrameGraphBuilder builder) {
        build(builder, motionVectors.build(builder));
    }

    /**
     * Adds the passes that blur the picture, and publishes the result.
     *
     * @param builder creates passes and textures (not null)
     * @param velocity the motion vectors (not null)
     */
    protected abstract void build(FrameGraphBuilder builder, FrameTexture velocity);

    /**
     * Sets the parameters Scale and MaxRadius of a material: how to turn motion vectors into
     * half the length of a streak in pixels, and the largest such half. Call it once a frame,
     * because it also takes note of {@link #reset()}.
     *
     * @param context the pass that uses the material (not null)
     * @param material the material (not null)
     */
    protected final void prepareStreaks(PassContext context, Material material) {
        Integer seen = seenResets.put(context.getViewPort(), resets);
        boolean jumped = seen != null && seen != resets;
        // Motion vectors are for the time of a frame.
        float scale = jumped || context.getTpf() <= 0f ? 0f : exposureTime / context.getTpf() / 2f;
        material.setVector2("Scale", new Vector2f(scale * context.getWidth(), scale * context.getHeight()));
        material.setFloat("MaxRadius", maxLength / 2f * context.getHeight());
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        motionVectors.cleanup();
        motionVectors = null;
        seenResets.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(exposureTime, "exposureTime", 0.01f);
        oc.write(maxLength, "maxLength", 0.05f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        exposureTime = ic.readFloat("exposureTime", 0.01f);
        maxLength = ic.readFloat("maxLength", 0.05f);
    }
}
