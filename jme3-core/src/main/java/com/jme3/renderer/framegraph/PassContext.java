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
package com.jme3.renderer.framegraph;

import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Texture2D;
import java.util.function.Predicate;

/**
 * What the code of a pass can use while it runs.
 */
public final class PassContext {

    private final Geometry fullscreen = new Geometry("Frame graph pass", new FullscreenTriangle());
    private final LightList noLights = new LightList(fullscreen);

    // Set by GraphInstance.
    RenderManager renderManager;
    ViewPort viewPort;
    Camera camera;
    FramePass pass;
    FrameBuffer frameBuffer;
    int width;
    int height;
    float tpf;
    long frame;

    PassContext() {
    }

    public RenderManager getRenderManager() {
        return renderManager;
    }

    public Renderer getRenderer() {
        return renderManager.getRenderer();
    }

    public ViewPort getViewPort() {
        return viewPort;
    }

    /**
     * Returns the camera this pass renders with. It is a copy of the camera of the
     * view port, with changes such as sub-pixel jitter applied.
     *
     * @return the camera (not null)
     */
    public Camera getCamera() {
        return camera;
    }

    /**
     * Returns the frame buffer this pass renders to.
     *
     * @return the frame buffer, or null for the screen or a pass without targets
     */
    public FrameBuffer getFrameBuffer() {
        return frameBuffer;
    }

    /**
     * Returns the width of the area this pass renders to.
     *
     * @return the width in pixels
     */
    public int getWidth() {
        return width;
    }

    /**
     * Returns the height of the area this pass renders to.
     *
     * @return the height in pixels
     */
    public int getHeight() {
        return height;
    }

    /**
     * Returns the time per frame.
     *
     * @return the time since the previous frame in seconds
     */
    public float getTpf() {
        return tpf;
    }

    /**
     * Returns how many frames this graph has rendered for this view port.
     *
     * @return the frame number, starting with 0
     */
    public long getFrame() {
        return frame;
    }

    /**
     * Returns the real texture behind a handle. Do not keep it: it can be a
     * different one in the next frame.
     *
     * @param texture a texture that this pass has declared as read
     * @return the texture (not null)
     */
    public Texture2D getTexture(FrameTexture texture) {
        for (int i = 0; i < pass.accesses.size(); i++) {
            FramePass.Access access = pass.accesses.get(i);
            if (access.texture == texture) {
                if (access.isTarget()) {
                    throw pass.error("cannot read '" + texture + "' while rendering to it");
                }
                return texture.physical[(int) (frame & 1)];
            }
        }
        throw pass.error("uses '" + texture + "' without declaring it with read()");
    }

    /**
     * Tests whether a history texture holds the previous frame.
     *
     * @param history the history (not null)
     * @return false in the first frame, after a resize, and when the technique was
     *     not active in the previous frame
     */
    public boolean isHistoryValid(FrameHistory history) {
        return history.storage != null && history.storage.lastWritten == frame - 1;
    }

    /**
     * Draws a material over the whole target.
     *
     * @param material the material (not null)
     */
    public void drawFullscreen(Material material) {
        noLights.clear();
        drawFullscreen(material, noLights);
    }

    /**
     * Draws a material over the whole target, with lights for materials whose
     * technique uses them.
     *
     * @param material the material (not null)
     * @param lights the lights, which rendering may remove from the list (not null)
     */
    public void drawFullscreen(Material material, LightList lights) {
        fullscreen.setMaterial(material);
        fullscreen.updateGeometricState();
        // These are meant for the objects of the scene.
        Predicate<Geometry> filter = renderManager.getRenderFilter();
        Material forcedMaterial = renderManager.getForcedMaterial();
        RenderState forcedState = renderManager.getForcedRenderState();
        String forcedTechnique = renderManager.getForcedTechnique();
        renderManager.setRenderFilter(null);
        renderManager.setForcedMaterial(null);
        renderManager.setForcedRenderState(null);
        renderManager.setForcedTechnique(null);
        boolean reversedDepth = renderManager.isReversedDepth();
        renderManager.setReversedDepth(false);
        try {
            renderManager.renderGeometry(fullscreen, lights);
        } finally {
            renderManager.setReversedDepth(reversedDepth);
            renderManager.setRenderFilter(filter);
            renderManager.setForcedMaterial(forcedMaterial);
            renderManager.setForcedRenderState(forcedState);
            renderManager.setForcedTechnique(forcedTechnique);
        }
    }

    /**
     * Draws the visible objects of a bucket with their own materials.
     *
     * @param bucket the bucket (not null, not Gui)
     */
    public void renderQueue(Bucket bucket) {
        RenderQueue queue = viewPort.getQueue();
        if (queue.isQueueEmpty(bucket)) {
            return;
        }
        boolean sky = bucket == Bucket.Sky;
        if (sky) {
            getRenderer().setDepthRange(1, 1);
        }
        queue.renderQueue(bucket, renderManager, camera, false);
        if (sky) {
            getRenderer().setDepthRange(0, 1);
        }
    }

    /**
     * Draws the visible objects of a bucket with a technique of their material
     * definitions. Objects whose material does not have it are skipped.
     *
     * @param bucket the bucket (not null, not Gui)
     * @param technique the name of the technique in the material definition (not null)
     */
    public void renderQueue(Bucket bucket, String technique) {
        String previous = renderManager.getForcedTechnique();
        renderManager.setForcedTechnique(technique);
        try {
            renderQueue(bucket);
        } finally {
            renderManager.setForcedTechnique(previous);
        }
    }

    /**
     * Draws some of the visible objects of a bucket with their own materials.
     *
     * @param bucket the bucket (not null, not Gui)
     * @param filter returns true for the objects to draw (not null)
     */
    public void renderQueue(Bucket bucket, Predicate<Geometry> filter) {
        Predicate<Geometry> previous = renderManager.getRenderFilter();
        renderManager.setRenderFilter(previous == null ? filter : previous.and(filter));
        try {
            renderQueue(bucket);
        } finally {
            renderManager.setRenderFilter(previous);
        }
    }

    /**
     * Draws some of the visible objects of a bucket with a technique of their
     * material definitions. Objects whose material does not have it are skipped.
     *
     * @param bucket the bucket (not null, not Gui)
     * @param technique the name of the technique in the material definition (not null)
     * @param filter returns true for the objects to draw (not null)
     */
    public void renderQueue(Bucket bucket, String technique, Predicate<Geometry> filter) {
        String previous = renderManager.getForcedTechnique();
        renderManager.setForcedTechnique(technique);
        try {
            renderQueue(bucket, filter);
        } finally {
            renderManager.setForcedTechnique(previous);
        }
    }
}
