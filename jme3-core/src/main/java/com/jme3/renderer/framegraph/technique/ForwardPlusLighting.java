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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;

/**
 * Clustered forward lighting, also called Forward+: renders the opaque objects with their
 * own materials like {@link ForwardLighting}, but a pixel only computes the lights that
 * reach its part of the view. This allows hundreds of point and spot lights:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting(), new ForwardLighting());
 * </pre>
 * Transparent objects use the same lights. Compared to {@link DeferredLighting}, it needs
 * less memory, works with multisampling and all features of the materials, but computes
 * the lighting of hidden surfaces too.
 * <p>
 * It looks the same as forward lighting. {@link ClusteredLights} describes the exceptions,
 * and which materials take part; all others work as before. Give point and spot lights a radius. Lights
 * without one are computed for all pixels.
 */
public class ForwardPlusLighting extends ForwardLighting {

    private ClusteredLights lights;
    private RenderManager renderManager;

    @Override
    public boolean isSupported(Renderer renderer) {
        return ClusteredLights.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
        lights = new ClusteredLights(assetManager);
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        lights.update(viewPort, renderManager);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        builder.publish(FrameKeys.CLUSTERED_LIGHTS, lights);
        super.build(builder);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        lights.cleanup();
        lights = null;
    }
}
