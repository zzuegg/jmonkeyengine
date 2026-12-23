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
import com.jme3.light.LightFilter;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.texture.Image.Format;

/**
 * Renders the surfaces of the opaque scene into a G-buffer, for
 * {@link DeferredLighting} and for effects that need normals. Goes into
 * {@link com.jme3.renderer.framegraph.RenderSlots#GEOMETRY}.
 *
 * @see GBufferObjects
 */
public class GBufferGeometry extends RenderTechnique {

    private static final ColorRGBA EMPTY = new ColorRGBA(0f, 0f, 0f, 0f);

    private final GBufferObjects objects = new GBufferObjects();
    private RenderManager renderManager;

    @Override
    public boolean isSupported(Renderer renderer) {
        return isGBufferSupported(renderer);
    }

    static boolean isGBufferSupported(Renderer renderer) {
        return (renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30))
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRG)
                && renderer.getCaps().contains(Caps.PackedFloatColorBuffer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        objects.update(viewPort, renderManager);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        addPass(builder, objects);
    }

    static void addPass(FrameGraphBuilder builder, GBufferObjects objects) {
        // A technique in a later slot can change it.
        objects.setProbesPerPixel(false);
        FrameTexture color = builder.createTexture("GBufferColor", desc(Format.RGBA8));
        FrameTexture normals = builder.createTexture("Normals", desc(Format.RG16F));
        FrameTexture material = builder.createTexture("GBufferMaterial", desc(Format.RGBA8));
        FrameTexture emissive = builder.createTexture("GBufferEmissive", desc(Format.RGB111110F));
        FrameTexture depth = builder.createTexture("SceneDepth", TextureDesc.screen(builder.getDepthFormat()));
        // The order is the one of GBuffer.glsllib.
        builder.addPass("G-buffer")
                .write(color, EMPTY)
                .write(normals, EMPTY)
                .write(material, EMPTY)
                .write(emissive, EMPTY)
                .clearDepth(depth)
                .execute(context -> {
                    // Finding the lights of each object takes long, and nothing uses them here.
                    RenderManager renderManager = context.getRenderManager();
                    objects.refresh(context.getViewPort(), renderManager);
                    LightFilter lightFilter = renderManager.getLightFilter();
                    renderManager.setLightFilter(null);
                    try {
                        context.renderQueue(Bucket.Opaque, GBufferObjects.TECHNIQUE, objects);
                    } finally {
                        renderManager.setLightFilter(lightFilter);
                    }
                });
        builder.publish(FrameKeys.GBUFFER_COLOR, color);
        builder.publish(FrameKeys.NORMALS, normals);
        builder.publish(FrameKeys.GBUFFER_MATERIAL, material);
        builder.publish(FrameKeys.GBUFFER_EMISSIVE, emissive);
        builder.publish(FrameKeys.SCENE_DEPTH, depth);
        builder.publish(FrameKeys.GBUFFER_OBJECTS, objects);
    }

    private static TextureDesc desc(Format format) {
        return TextureDesc.screen(format).withLinearFilter(false);
    }
}
