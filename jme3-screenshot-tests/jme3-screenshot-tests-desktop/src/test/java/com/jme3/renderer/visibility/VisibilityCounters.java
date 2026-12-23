/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.visibility;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.util.function.IntToDoubleFunction;

/**
 * Replaces the picture by the numbers of what a visibility buffer has drawn, so that a
 * test can read them.
 */
public class VisibilityCounters extends RenderTechnique {

    private final VisibilityBuffer source;
    private Material material;
    public long triangles;
    /** How many of them are of materials with holes. */
    public long trianglesWithHoles;
    /** Whether the renderer can draw such materials with the visibility buffer. */
    public boolean supportsHoles;
    public long meshlets;
    /** The meshlets that seemed hidden first, but are not. */
    public long revealedMeshlets;
    public long hiddenMeshlets;

    public VisibilityCounters(VisibilityBuffer source) {
        this.source = source;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "VisibilityTest/Counters.j3md");
        supportsHoles = renderManager.getRenderer().getCaps().contains(Caps.BindlessTexture);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture numbers = builder.createTexture("Counters", TextureDesc.screen(Format.RGBA32F));
        builder.addPass("Counters").write(numbers).execute(context -> {
            material.setShaderStorageBufferObject("Arguments", source.getScene().getArguments());
            context.drawFullscreen(material);
        });
        builder.publish(FrameKeys.SCENE_COLOR, numbers);
    }

    /**
     * Takes the numbers from the picture.
     *
     * @param pixels returns the red value of a pixel in the lowest row
     */
    public void read(IntToDoubleFunction pixels) {
        trianglesWithHoles = Math.round(pixels.applyAsDouble(22) + pixels.applyAsDouble(27)) / 3;
        triangles = Math.round(pixels.applyAsDouble(9) + pixels.applyAsDouble(14)) / 3 + trianglesWithHoles;
        // Mesh shaders count the meshlets with holes on their own, and no triangles.
        meshlets = Math.round(pixels.applyAsDouble(19) + pixels.applyAsDouble(44));
        revealedMeshlets = meshlets - Math.round(pixels.applyAsDouble(20) + pixels.applyAsDouble(45));
        hiddenMeshlets = Math.round(pixels.applyAsDouble(21));
    }

    @Override
    public String toString() {
        return triangles + " triangles (" + trianglesWithHoles + " with holes) in " + meshlets + " meshlets, of which " + revealedMeshlets
                + " were revealed among " + hiddenMeshlets + " that seemed hidden";
    }
}
