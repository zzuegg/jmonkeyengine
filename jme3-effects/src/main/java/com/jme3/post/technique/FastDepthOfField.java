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
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;

/**
 * Blurs what is not in focus, in less time than {@link DepthOfField}. For
 * {@link RenderSlots#DEPTH_OF_FIELD}. Small highlights turn into soft round spots instead of
 * disks with a clear edge.
 * <p>
 * The stronger the blur, the more time it saves. With the quality ULTRA it saves nothing.
 */
public class FastDepthOfField extends LensBlur {

    private static final String MATERIALS = "Common/MatDefs/DepthOfField/";
    /** The spots are wider than the disks of a lens. The same value is in FastBlur.frag. */
    private static final float WIDTH = 1.25f;

    private Material split;
    private Material tiles;
    private Material horizontal;
    private Material vertical;
    private Material composite;

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        split = new Material(assetManager, MATERIALS + "FastSplit.j3md");
        tiles = new Material(assetManager, MATERIALS + "Tiles.j3md");
        horizontal = new Material(assetManager, MATERIALS + "FastBlur.j3md");
        vertical = new Material(assetManager, MATERIALS + "FastBlur.j3md");
        vertical.setBoolean("Vertical", true);
        composite = new Material(assetManager, MATERIALS + "FastComposite.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder, FrameTexture color, FrameTexture radii) {
        int divisor = byQuality(4, 4, 3, 2);
        float spacing = byQuality(2f, 1.25f, 1.25f, 1f);
        int width = Math.max(1, (builder.getWidth() + divisor - 1) / divisor);
        int height = Math.max(1, (builder.getHeight() + divisor - 1) / divisor);
        float maxRadius = getMaxRadius() * height;
        int samples = (int) Math.ceil(maxRadius * WIDTH / spacing);
        TextureDesc desc = TextureDesc.fixed(Format.RGBA16F, width, height);
        FrameTexture back = builder.createTexture("Back", desc);
        FrameTexture near = builder.createTexture("Near", desc);
        TextureDesc sizesDesc = TextureDesc.fixed(Format.RG16F, width, height);
        FrameTexture nearSizes = builder.createTexture("Near sizes", sizesDesc);
        builder.addPass("Fast depth of field split").write(back).write(near).write(nearSizes).fullscreen(split)
                .texture("Texture", color)
                .texture("Circles", radii)
                .prepare(context -> {
                    split.setInt("Divisor", divisor);
                    split.setFloat("MaxRadius", getMaxRadius());
                });

        int tileSize = (int) Math.ceil(maxRadius * WIDTH) + 1;
        TextureDesc tileDesc = TextureDesc.fixed(Format.RG16F,
                (width + tileSize - 1) / tileSize, (height + tileSize - 1) / tileSize);
        FrameTexture largest = builder.createTexture("Tiles", tileDesc);
        FrameTexture around = builder.createTexture("Tiles around", tileDesc);
        builder.addPass("Fast depth of field tiles").write(largest).fullscreen(tiles)
                .texture("Texture", near)
                .prepare(context -> tiles.setInt("TileSize", tileSize));
        builder.addPass("Fast depth of field tiles around").write(around).fullscreen(tiles)
                .texture("Texture", largest)
                .prepare(context -> tiles.clearParam("TileSize"));

        FrameTexture horizontalBack = builder.createTexture("Horizontal back", desc);
        FrameTexture horizontalNear = builder.createTexture("Horizontal near", desc);
        FrameTexture sizes = builder.createTexture("Horizontal sizes",
                TextureDesc.fixed(Format.RGBA16F, width, height));
        builder.addPass("Fast depth of field horizontal").write(horizontalBack).write(horizontalNear)
                .write(sizes).fullscreen(horizontal)
                .texture("Back", back)
                .texture("Near", near)
                .texture("Sizes", nearSizes)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize)
                .param("MaxRadius", maxRadius)
                .prepare(context -> horizontal.setInt("Samples", samples));
        FrameTexture blurredBack = builder.createTexture("Blurred back", desc);
        FrameTexture blurredNear = builder.createTexture("Blurred near", desc);
        builder.addPass("Fast depth of field vertical").write(blurredBack).write(blurredNear).fullscreen(vertical)
                .texture("Back", horizontalBack)
                .texture("Near", horizontalNear)
                .texture("Sizes", sizes)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize)
                .param("MaxRadius", maxRadius)
                .prepare(context -> vertical.setInt("Samples", samples));

        FrameTexture result = builder.createTexture("Color with fast depth of field",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Fast depth of field").write(result).fullscreen(composite)
                .texture("Texture", color)
                .texture("Circles", radii)
                .texture("Back", blurredBack)
                .texture("Near", blurredNear)
                .param("MaxRadius", getMaxRadius());
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        split = null;
        tiles = null;
        horizontal = null;
        vertical = null;
        composite = null;
    }
}
