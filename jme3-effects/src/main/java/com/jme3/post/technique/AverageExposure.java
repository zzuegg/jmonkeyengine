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
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;

/**
 * Adapts the brightness of the picture to the average brightness of the scene. Faster than
 * {@link AutoExposure} and also for older hardware, but large dark or bright areas such as the
 * night sky change the picture more. For {@link RenderSlots#EXPOSURE}, together with
 * {@link ToneMapping}, whose own exposure is added to this one.
 */
public class AverageExposure extends AdaptiveExposure {

    private static final int WIDTH = 32;
    private static final int HEIGHT = 18;
    /** The number of samples in each direction, as in Metering.frag. */
    private static final int SAMPLES = 6;

    private Material metering;
    private Material adaptation;

    @Override
    public boolean isSupported(Renderer renderer) {
        return (renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30))
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        metering = new Material(assetManager, "Common/MatDefs/FrameGraph/Metering.j3md");
        metering.setVector2("Step", new Vector2f(1f / (WIDTH * SAMPLES), 1f / (HEIGHT * SAMPLES)));
        adaptation = new Material(assetManager, "Common/MatDefs/FrameGraph/AverageExposure.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture brightness = builder.createTexture("Metering",
                TextureDesc.fixed(Format.RGBA16F, WIDTH, HEIGHT).withLinearFilter(false));
        builder.addPass("Metering").write(brightness).fullscreen(metering)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        FrameHistory exposure = builder.createHistory("Exposure",
                TextureDesc.fixed(Format.RGBA16F, 1, 1).withLinearFilter(false));
        builder.addPass("Average exposure").write(exposure.current()).fullscreen(adaptation)
                .texture("Metering", brightness)
                .texture("Previous", exposure.previous())
                .prepare(context -> setAdaptation(adaptation, context, exposure));
        builder.publish(FrameKeys.EXPOSURE, exposure.current());
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        metering = null;
        adaptation = null;
    }
}
