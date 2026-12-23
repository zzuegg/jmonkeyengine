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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.util.NativeObject;

/**
 * Renders one of the atmosphere's lookup tables into a texture.
 */
final class LutPass {

    private final String technique;
    private final Material material;
    private final Texture2D texture;
    private final FrameBuffer frameBuffer;
    private final Camera camera;
    private final Geometry triangle;

    /**
     * @param assetManager loads the material (not null)
     * @param technique the technique of AtmosphereLut.j3md to run
     * @param width the width of the texture (in pixels)
     * @param height the height of the texture (in pixels)
     */
    LutPass(AssetManager assetManager, String technique, int width, int height) {
        this.technique = technique;
        material = new Material(assetManager, "Common/MatDefs/Atmosphere/AtmosphereLut.j3md");
        material.setVector2("LutSize", new Vector2f(width, height));
        texture = new Texture2D(width, height, Image.Format.RGBA16F);
        texture.setName("Atmosphere " + technique);
        texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        frameBuffer = new FrameBuffer(width, height, 1);
        frameBuffer.addColorTarget(FrameBufferTarget.newTarget(texture));
        camera = new Camera(width, height);
        triangle = new Geometry("Atmosphere " + technique, new FullscreenTriangle());
        triangle.setMaterial(material);
        triangle.updateGeometricState();
    }

    Material getMaterial() {
        return material;
    }

    Texture2D getTexture() {
        return texture;
    }

    /**
     * Renders the table. The caller must set the frame buffer and the camera
     * again before it renders anything else, which a view port does after its
     * processors' {@code preFrame()}.
     */
    void render(RenderManager renderManager) {
        String forcedTechnique = renderManager.getForcedTechnique();
        Material forcedMaterial = renderManager.getForcedMaterial();
        renderManager.setForcedTechnique(null);
        renderManager.setForcedMaterial(null);
        renderManager.setCamera(camera, false);
        renderManager.getRenderer().setFrameBuffer(frameBuffer);
        material.selectTechnique(technique, renderManager);
        renderManager.renderGeometry(triangle);
        renderManager.setForcedTechnique(forcedTechnique);
        renderManager.setForcedMaterial(forcedMaterial);
    }

    /**
     * Tests whether the texture has no contents, because it was never rendered
     * or because the display has been restarted since.
     */
    boolean isLost() {
        return texture.getImage().getId() == NativeObject.INVALID_ID;
    }

    void cleanup() {
        frameBuffer.dispose();
        texture.getImage().dispose();
    }
}
