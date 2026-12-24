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
import com.jme3.math.FastMath;
import com.jme3.math.Vector4f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Blurs what is not in focus, like the lens of a camera: small highlights turn into disks with
 * the shape of the aperture. For {@link RenderSlots#DEPTH_OF_FIELD}.
 *
 * @see FastDepthOfField
 */
public class DepthOfField extends LensBlur {

    private static final String MATERIALS = "Common/MatDefs/DepthOfField/";
    /** The corners of a pentagon are this far away, compared with a disk of the same area. */
    private static final float LONGEST_CORNER = 1.15f;

    private int bladeCount = 0;
    private float bladeRotation = 0f;

    private Material split;
    private Material tiles;
    private Material gather;
    private Material fill;
    private Material composite;

    public int getBladeCount() {
        return bladeCount;
    }

    public float getBladeRotation() {
        return bladeRotation;
    }

    /**
     * Sets the shape of the disks, which is visible in blurred highlights.
     *
     * @param count the number of corners, 5 to 12, or 0 for round disks (default 0)
     * @param rotation the angle of the first corner in radians, counterclockwise from the
     *     right (default 0)
     */
    public void setBlades(int count, float rotation) {
        if (count != 0 && (count < 5 || count > 12)) {
            throw new IllegalArgumentException("count must be 0 or between 5 and 12: " + count);
        }
        if (!Float.isFinite(rotation)) {
            throw new IllegalArgumentException("rotation must be finite: " + rotation);
        }
        bladeCount = count;
        bladeRotation = rotation;
        updateKernel();
    }

    @Override
    protected void qualityChanged() {
        updateKernel();
    }

    private void updateKernel() {
        if (gather == null) {
            return;
        }
        int rings = byQuality(3, 4, 6, 8);
        Vector4f[] kernel = new Vector4f[2 * rings * (rings + 1)];
        int index = 0;
        for (int ring = 1; ring <= rings; ring++) {
            for (int i = 0; i < ring * 8; i++) {
                float angle = FastMath.TWO_PI * i / (ring * 8);
                // A pixel sees a disk from the other side.
                float length = -getApertureRadius(angle - bladeRotation);
                float x = FastMath.cos(angle) * length;
                float y = FastMath.sin(angle) * length;
                if (index % 2 == 0) {
                    kernel[index / 2] = new Vector4f(x, y, 0f, 0f);
                } else {
                    kernel[index / 2].z = x;
                    kernel[index / 2].w = y;
                }
                index++;
            }
        }
        gather.setInt("Rings", rings);
        gather.setParam("Kernel", VarType.Vector4Array, kernel);
        fill.setInt("Rings", rings);
    }

    /** Returns the distance of the edge from the center. The area is always that of a disk. */
    private float getApertureRadius(float angle) {
        if (bladeCount == 0) {
            return 1f;
        }
        float sector = FastMath.TWO_PI / bladeCount;
        float inSector = angle - sector * FastMath.floor(angle / sector);
        float corner = FastMath.sqrt(FastMath.TWO_PI / (bladeCount * FastMath.sin(sector)));
        return corner * FastMath.cos(sector / 2f) / FastMath.cos(inSector - sector / 2f);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        split = new Material(assetManager, MATERIALS + "Split.j3md");
        tiles = new Material(assetManager, MATERIALS + "Tiles.j3md");
        gather = new Material(assetManager, MATERIALS + "Gather.j3md");
        fill = new Material(assetManager, MATERIALS + "Fill.j3md");
        composite = new Material(assetManager, MATERIALS + "Composite.j3md");
        updateKernel();
    }

    @Override
    protected void build(FrameGraphBuilder builder, FrameTexture color, FrameTexture radii) {
        int width = Math.max(1, (builder.getWidth() + 1) / 2);
        int height = Math.max(1, (builder.getHeight() + 1) / 2);
        TextureDesc half = TextureDesc.fixed(Format.RGBA16F, width, height);
        FrameTexture back = builder.createTexture("Back", half);
        FrameTexture near = builder.createTexture("Near", half);
        builder.addPass("Depth of field split").write(back).write(near).fullscreen(split)
                .texture("Texture", color)
                .texture("Circles", radii)
                .param("Height", (float) height);

        int tileSize = (int) Math.ceil(getMaxRadius() * height * LONGEST_CORNER) + 1;
        TextureDesc tileDesc = TextureDesc.fixed(Format.RG16F,
                (width + tileSize - 1) / tileSize, (height + tileSize - 1) / tileSize);
        FrameTexture largest = builder.createTexture("Tiles", tileDesc);
        FrameTexture around = builder.createTexture("Tiles around", tileDesc);
        builder.addPass("Depth of field tiles").write(largest).fullscreen(tiles)
                .texture("Texture", near)
                .prepare(context -> tiles.setInt("TileSize", tileSize));
        builder.addPass("Depth of field tiles around").write(around).fullscreen(tiles)
                .texture("Texture", largest)
                .prepare(context -> tiles.clearParam("TileSize"));

        FrameTexture blurredBack = builder.createTexture("Blurred back", half);
        FrameTexture blurredNear = builder.createTexture("Blurred near", half);
        builder.addPass("Depth of field gather").write(blurredBack).write(blurredNear).fullscreen(gather)
                .texture("Back", back)
                .texture("Near", near)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize);
        FrameTexture filledBack = builder.createTexture("Filled back", half);
        FrameTexture filledNear = builder.createTexture("Filled near", half);
        builder.addPass("Depth of field fill").write(filledBack).write(filledNear).fullscreen(fill)
                .texture("Back", blurredBack)
                .texture("Near", blurredNear)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize);

        FrameTexture result = builder.createTexture("Color with depth of field",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Depth of field").write(result).fullscreen(composite)
                .texture("Texture", color)
                .texture("Circles", radii)
                .texture("Back", filledBack)
                .texture("Near", filledNear);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        split = null;
        tiles = null;
        gather = null;
        fill = null;
        composite = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(bladeCount, "bladeCount", 0);
        oc.write(bladeRotation, "bladeRotation", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        bladeCount = ic.readInt("bladeCount", 0);
        bladeRotation = ic.readFloat("bladeRotation", 0f);
    }
}
