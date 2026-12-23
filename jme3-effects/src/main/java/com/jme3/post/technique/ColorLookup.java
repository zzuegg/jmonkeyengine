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
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import java.io.IOException;

/**
 * Replaces the colors of the finished picture with those of a lookup table, for
 * {@link RenderSlots#FINISHING}. Most programs for photos and videos can save a look as a
 * <code>.cube</code> file:
 * <pre>
 * new ColorLookup(assetManager.loadTexture("Looks/Night.cube"))
 * </pre>
 * The table must be made for pictures as they are on a display (sRGB), not for the
 * logarithmic colors of a film camera.
 */
public class ColorLookup extends RenderTechnique {

    private Texture table;
    private float strength = 1f;
    private Material material;

    /** For loading. Without a table, the picture stays as it is. */
    public ColorLookup() {
    }

    /**
     * Creates a color lookup.
     *
     * @param table see {@link #setTable(Texture)}
     */
    public ColorLookup(Texture table) {
        setTable(table);
    }

    public Texture getTable() {
        return table;
    }

    /**
     * Sets the new colors.
     *
     * @param table a three-dimensional texture with the same size in all directions: red
     *     along the width, green along the height and blue along the depth. Null to leave
     *     the picture as it is.
     */
    public final void setTable(Texture table) {
        if (table != null) {
            Image image = table.getImage();
            if (table.getType() != Texture.Type.ThreeDimensional || image == null || image.getWidth() < 2
                    || image.getHeight() != image.getWidth() || image.getDepth() != image.getWidth()) {
                throw new IllegalArgumentException("not a color table: " + table);
            }
        }
        boolean passThrough = isPassThrough();
        this.table = table;
        update(passThrough);
    }

    public float getStrength() {
        return strength;
    }

    /**
     * Sets how much of the new colors is mixed in, for example to fade to another look.
     *
     * @param strength 0 for the old colors, 1 for the new ones (0 to 1, default 1)
     */
    public void setStrength(float strength) {
        if (!(strength >= 0f && strength <= 1f)) {
            throw new IllegalArgumentException("strength must be between 0 and 1: " + strength);
        }
        boolean passThrough = isPassThrough();
        this.strength = strength;
        update(passThrough);
    }

    private boolean isPassThrough() {
        return table == null || strength == 0f;
    }

    private void update(boolean wasPassThrough) {
        if (wasPassThrough != isPassThrough()) {
            invalidate();
        }
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null && table != null) {
            material.setTexture("Table", table);
            material.setFloat("Strength", strength);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/ColorGrading/ColorLookup.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (isPassThrough()) {
            return;
        }
        FrameTexture result = builder.createTexture("Looked up color",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Color lookup").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(table, "table", null);
        oc.write(strength, "strength", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        table = (Texture) ic.readSavable("table", null);
        strength = ic.readFloat("strength", 1f);
    }
}
