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
package com.jme3.decal;

import com.jme3.asset.AssetManager;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;

/**
 * Draws the {@link Decal}s of a scene. Add it before all other filters. Shadow filters, for
 * example, then also darken the decals.
 *
 * <p>The filter sees the finished image of the scene, so it lights the decals itself, with the
 * lights of the nodes they are attached to. Some things are therefore only right with a
 * {@link DecalTechnique} and a G-buffer:</p>
 * <ul>
 *   <li>Shadows that are not made by a later filter do not darken decals.</li>
 *   <li>Decals that change the roughness but not the color have no effect.</li>
 *   <li>All decals get the lights of all visible decals, also a decal that is attached to a node
 *       without some of them. Of the light probes, only the three that reach the most decals are
 *       used.</li>
 *   <li>Decals are drawn over transparent objects in front of them.</li>
 * </ul>
 */
public class DecalFilter extends Filter {

    private DecalRenderer decalRenderer;
    private DecalQueue queue;
    private ViewPort viewPort;
    private Texture2D depthTexture;
    private Texture2D[] decals;
    private Texture2D[] light;
    private Texture2D mask;
    private FrameBuffer decalBuffer;
    private FrameBuffer lightBuffer;
    private FrameBuffer maskBuffer;
    private Geometry fullscreen;
    private int width;
    private int height;

    /**
     * Creates a filter.
     */
    public DecalFilter() {
        super("Decals");
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        if (!DecalRenderer.isSupported(renderManager.getRenderer())) {
            throw new UnsupportedOperationException(
                    "Decals need OpenGL 3.3 or OpenGL ES 3.0 with floating point color buffers.");
        }
        viewPort = vp;
        width = w;
        height = h;
        queue = DecalQueue.open(vp);
        decalRenderer = new DecalRenderer(manager);
        material = new Material(manager, "Common/MatDefs/Decal/DecalBlend.j3md");
        decals = new Texture2D[]{
            createTexture(1, DecalRenderer.COLOR_FORMAT),
            createTexture(1, DecalRenderer.NORMAL_FORMAT),
            createTexture(1, DecalRenderer.MATERIAL_FORMAT)
        };
        light = new Texture2D[]{createTexture(1, Format.RGBA16F), createTexture(1, Format.RGBA16F)};
        decalBuffer = createBuffer(1, decals);
        lightBuffer = createBuffer(1, light);
        fullscreen = new Geometry("Decal lighting", new FullscreenTriangle());
        Material lighting = decalRenderer.getLightingMaterial();
        lighting.getAdditionalRenderState().setDepthTest(false);
        lighting.getAdditionalRenderState().setDepthWrite(false);
        lighting.setTexture("DecalColor", decals[0]);
        lighting.setTexture("DecalNormal", decals[1]);
        lighting.setTexture("DecalMaterial", decals[2]);
        fullscreen.setMaterial(lighting);
        fullscreen.updateGeometricState();
        material.setTexture("DecalColor", decals[0]);
        material.setTexture("DecalLight", light[0]);
        material.setTexture("DecalBumps", light[1]);
    }

    private Texture2D createTexture(int samples, Format format) {
        Texture2D texture = new Texture2D(width, height, samples, format);
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        return texture;
    }

    private FrameBuffer createBuffer(int samples, Texture2D... textures) {
        FrameBuffer buffer = new FrameBuffer(width, height, samples);
        for (Texture2D texture : textures) {
            buffer.addColorTarget(FrameBufferTarget.newTarget(texture));
        }
        buffer.setMultiTarget(textures.length > 1);
        return buffer;
    }

    @Override
    protected void setDepthTexture(Texture depthTexture) {
        super.setDepthTexture(depthTexture);
        this.depthTexture = (Texture2D) depthTexture;
        int samples = Math.max(1, depthTexture.getImage().getMultiSamples());
        mask = createTexture(samples, DecalRenderer.MASK_FORMAT);
        maskBuffer = createBuffer(samples, mask);
        maskBuffer.setDepthTarget(FrameBufferTarget.newTarget(this.depthTexture));
        Material lighting = decalRenderer.getLightingMaterial();
        lighting.setTexture("DepthTexture", depthTexture);
        if (samples > 1) {
            lighting.setInt("NumSamplesDepth", samples);
        }
    }

    @Override
    protected void preFrame(float tpf) {
        queue.begin();
    }

    @Override
    protected void postQueue(RenderQueue renderQueue) {
        queue.finish(renderQueue);
    }

    @Override
    protected void postFrame(RenderManager renderManager, ViewPort viewPort, FrameBuffer prevFilterBuffer,
            FrameBuffer sceneBuffer) {
        Renderer renderer = renderManager.getRenderer();
        ColorRGBA background = viewPort.getBackgroundColor();
        renderer.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        renderManager.setCamera(viewPort.getCamera(), false, width, height);

        boolean masked = !queue.getExcluded().isEmpty();
        if (masked) {
            renderer.setFrameBuffer(maskBuffer);
            renderer.clearBuffers(true, false, false);
            decalRenderer.drawMask(renderManager, queue);
        }
        renderer.setFrameBuffer(decalBuffer);
        renderer.clearBuffers(true, false, false);
        decalRenderer.draw(renderManager, queue, viewPort.getCamera(), height, depthTexture, null, null,
                masked ? mask : null);
        renderer.setFrameBuffer(lightBuffer);
        renderer.clearBuffers(true, false, false);
        if (decalRenderer.getBatchCount() > 0) {
            LightList lights = decalRenderer.prepareLighting(queue);
            DecalRenderer.withoutSceneState(renderManager, () -> renderManager.renderGeometry(fullscreen, lights));
        }
        renderer.setBackgroundColor(background);
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (decalRenderer == null) {
            return;
        }
        queue.close(viewPort);
        decalRenderer.cleanup();
        decalRenderer = null;
        for (Texture2D texture : decals) {
            texture.getImage().dispose();
        }
        for (Texture2D texture : light) {
            texture.getImage().dispose();
        }
        decalBuffer.dispose();
        lightBuffer.dispose();
        if (mask != null) {
            mask.getImage().dispose();
            maskBuffer.dispose();
            mask = null;
        }
    }
}
