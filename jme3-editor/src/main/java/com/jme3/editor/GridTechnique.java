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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.CenterQuad;

/**
 * Draws the grid on the ground over the finished picture, so that no effect
 * changes it. Its shader makes smooth lines, and temporal anti-aliasing would
 * smear them, because it can't see how something transparent moves.
 */
final class GridTechnique extends RenderTechnique {

    /** How far from the camera the last lines are. */
    private static final float REACH = 250;

    private Geometry grid;
    private boolean shown = true;

    void setShown(boolean shown) {
        this.shown = shown;
        invalidate();
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        Material material = new Material(assetManager, "com/jme3/editor/Grid.j3md");
        material.setColor("Color", new ColorRGBA(0.4f, 0.44f, 0.52f, 0.5f));
        material.setColor("AxisX", new ColorRGBA(0.75f, 0.12f, 0.14f, 0.9f));
        material.setColor("AxisZ", new ColorRGBA(0.12f, 0.3f, 0.85f, 0.9f));
        material.setFloat("Reach", REACH);
        grid = new Geometry("Grid", new CenterQuad(4 * REACH, 4 * REACH));
        grid.rotate(-FastMath.HALF_PI, 0, 0);
        grid.setMaterial(material);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (shown) {
            FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
            FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
            FramePass pass = builder.addPass("Grid").modify(color).execute(this::draw);
            if (color.getWidth() == depth.getWidth() && color.getHeight() == depth.getHeight()) {
                pass.modify(depth);
            } else {
                // The picture has been enlarged, and both can't be used together. The shader compares the depth.
                pass.sceneTexture("SceneDepth", depth);
            }
        }
    }

    private void draw(PassContext context) {
        grid.updateGeometricState();
        RenderManager renderManager = context.getRenderManager();
        // The one of the pass moves a little in each frame, for the anti-aliasing.
        renderManager.setCamera(context.getViewPort().getCamera(), false, context.getWidth(), context.getHeight());
        renderManager.renderGeometry(grid);
        renderManager.setCamera(context.getCamera(), false, context.getWidth(), context.getHeight());
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        grid = null;
    }
}
