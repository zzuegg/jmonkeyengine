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
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;

/**
 * Makes a sharp picture with all pixels of the output from a single frame with fewer pixels:
 * <pre>
 * graph.setRenderScale(0.67f);
 * graph.setTechnique(RenderSlots.ANTI_ALIASING, new SpatialUpscaling());
 * </pre>
 * Techniques in later slots work with the full resolution. Without this, the finished picture
 * is stretched, which is more blurred. {@link Smaa} and {@link Fxaa} do the same after they have
 * smoothed the edges, so this one is for scenes that don't need them, for example because
 * of {@link com.jme3.renderer.framegraph.FrameGraph#setSamples(int)}.
 * <p>
 * With the quality LOW, the filter is a cubic one. The others follow edges, so that these get
 * no steps.
 * <p>
 * Nothing is taken from earlier frames, so there are no trails, but also no details that are
 * smaller than the pixels of the scene. {@link TemporalAntiAliasing} finds those.
 */
public class SpatialUpscaling extends RenderTechnique {

    private final DisplayColors displayColors = new DisplayColors(this);
    private final Upscaler upscaler = new Upscaler(displayColors);

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        displayColors.initialize(assetManager);
        upscaler.initialize(assetManager);
    }

    @Override
    protected void declare(Requirements requirements) {
        displayColors.declare(requirements);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (!Upscaler.isNeeded(builder)) {
            return;
        }
        displayColors.begin(builder);
        builder.publish(FrameKeys.SCENE_COLOR,
                upscaler.build(builder, builder.get(FrameKeys.SCENE_COLOR), getQuality()));
    }
}
