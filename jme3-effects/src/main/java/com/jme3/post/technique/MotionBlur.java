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
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Blurs what moves, like a camera whose shutter is open for a moment. Moving objects also smear
 * over what is next to them. For {@link RenderSlots#MOTION_BLUR}.
 *
 * @see FastMotionBlur
 */
public class MotionBlur extends ShutterBlur {

    private static final String MATERIALS = "Common/MatDefs/MotionBlur/";


    private Material streaks;
    private Material tiles;
    private Material gather;

    @Override
    protected void qualityChanged() {
        updateMaterial();
    }

    private void updateMaterial() {
        if (gather != null) {
            gather.setInt("Samples", byQuality(8, 16, 32, 64));
        }
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        streaks = new Material(assetManager, MATERIALS + "Streaks.j3md");
        tiles = new Material(assetManager, MATERIALS + "Tiles.j3md");
        gather = new Material(assetManager, MATERIALS + "Gather.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder, FrameTexture velocity) {
        FrameTexture motion = builder.createTexture("Streaks",
                TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
        builder.addPass("Motion blur streaks").write(motion).fullscreen(streaks)
                .texture("Velocity", velocity)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .prepare(context -> prepareStreaks(context, streaks));

        int tileSize = (int) Math.ceil(getMaxLength() / 2f * builder.getHeight()) + 1;
        TextureDesc tileDesc = TextureDesc.fixed(Format.RG16F, (builder.getWidth() + tileSize - 1) / tileSize,
                (builder.getHeight() + tileSize - 1) / tileSize).withLinearFilter(false);
        FrameTexture longest = builder.createTexture("Tiles", tileDesc);
        FrameTexture around = builder.createTexture("Tiles around", tileDesc);
        builder.addPass("Motion blur tiles").write(longest).fullscreen(tiles)
                .texture("Texture", motion)
                .prepare(context -> tiles.setInt("TileSize", tileSize));
        builder.addPass("Motion blur tiles around").write(around).fullscreen(tiles)
                .texture("Texture", longest)
                .prepare(context -> tiles.clearParam("TileSize"));

        FrameTexture result = builder.createTexture("Color with motion blur",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Motion blur").write(result).fullscreen(gather)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Streaks", motion)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        streaks = null;
        tiles = null;
        gather = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
    }
}
