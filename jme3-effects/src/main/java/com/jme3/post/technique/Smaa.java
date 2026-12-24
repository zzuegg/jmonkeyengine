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
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;

/**
 * Smooths edges in a single frame, by finding out which shape makes the steps in them (SMAA).
 * Textures and letters stay sharper than with {@link Fxaa}, and slightly tilted lines get
 * smoother. It works with all lighting techniques, and leaves no trails behind moving objects.
 * Goes into {@link RenderSlots#ANTI_ALIASING}.
 * <p>
 * Things that are thinner than a pixel still flicker while they move. Only
 * {@link TemporalAntiAliasing} helps against that.
 * <p>
 * The quality LOW finds differences in brightness, and follows edges for 8 pixels to each side.
 * MEDIUM follows them for 16 pixels and keeps corners sharp. HIGH also finds differences in
 * color and diagonal lines, and follows edges for 32 pixels. ULTRA finds edges that are only
 * half as strong, and follows them for 64 pixels.
 * <p>
 * If {@link com.jme3.renderer.framegraph.FrameGraph#setRenderScale(float)} is below 1, the
 * picture is enlarged afterwards, like with {@link SpatialUpscaling}.
 */
public class Smaa extends RenderTechnique {

    private Material display;
    private Material edges;
    private Material weights;
    private Material blend;
    private final DisplayColors displayColors = new DisplayColors(this);
    private final Upscaler upscaler = new Upscaler(displayColors);

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        displayColors.initialize(assetManager);
        upscaler.initialize(assetManager);
        display = new Material(assetManager, "Common/MatDefs/AntiAliasing/DisplayColor.j3md");
        edges = new Material(assetManager, "Common/MatDefs/AntiAliasing/SmaaEdges.j3md");
        weights = new Material(assetManager, "Common/MatDefs/AntiAliasing/SmaaWeights.j3md");
        weights.setTexture("Area", loadTable(assetManager, "Common/MatDefs/AntiAliasing/SmaaArea.png",
                Texture.MagFilter.Bilinear));
        weights.setTexture("Search", loadTable(assetManager, "Common/MatDefs/AntiAliasing/SmaaSearch.png",
                Texture.MagFilter.Nearest));
        blend = new Material(assetManager, "Common/MatDefs/AntiAliasing/SmaaBlend.j3md");
    }

    private static Texture loadTable(AssetManager assetManager, String name, Texture.MagFilter filter) {
        // The first row of the file is the first one of the table.
        Texture table = assetManager.loadTexture(new TextureKey(name, false));
        table.setMagFilter(filter);
        table.setMinFilter(filter == Texture.MagFilter.Nearest
                ? Texture.MinFilter.NearestNoMipMaps : Texture.MinFilter.BilinearNoMipMaps);
        table.setWrap(Texture.WrapMode.EdgeClamp);
        return table;
    }

    @Override
    protected void declare(Requirements requirements) {
        displayColors.declare(requirements);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        displayColors.begin(builder);
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture shown = displayColors.buildTexture(builder, scene, display);
        FrameTexture edgeTexture = builder.createTexture("Edges", TextureDesc.screen(Format.RGBA8));
        builder.addPass("SMAA edges").write(edgeTexture).fullscreen(edges)
                .texture("Display", shown)
                .param("Quality", getQuality().ordinal());
        FrameTexture weightTexture = builder.createTexture("Weights", TextureDesc.screen(Format.RGBA8));
        builder.addPass("SMAA weights").write(weightTexture).fullscreen(weights)
                .texture("Edges", edgeTexture)
                .param("Quality", getQuality().ordinal());
        FrameTexture result = builder.createTexture("Smooth color", TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("SMAA").write(result).fullscreen(blend)
                .texture("Texture", scene)
                .texture("Weights", weightTexture);
        displayColors.apply(builder, pass, blend);
        builder.publish(FrameKeys.SCENE_COLOR, upscaler.build(builder, result, getQuality()));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        display = null;
        edges = null;
        weights = null;
        blend = null;
    }
}
