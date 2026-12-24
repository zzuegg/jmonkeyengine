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
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;

/**
 * Darkens corners and gaps like {@link GroundTruthAmbientOcclusion}, in a fraction of the
 * time. For slow and mobile hardware:
 * <pre>
 * graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new FastAmbientOcclusion());
 * </pre>
 * It takes a few samples per pixel at half the resolution, and smooths them with a small
 * blur. It uses nothing from earlier frames, so it needs no motion vectors, nothing leaves a
 * trail, and the first frame is as good as all others. The price is less detail at thin
 * objects, and that they can shimmer a bit while the camera moves.
 * <p>
 * Works with the same lighting techniques, settings and limits as
 * {@link GroundTruthAmbientOcclusion}, and looks about the same, so one can replace the other.
 * There are no {@link FrameKeys#BENT_NORMALS}.
 */
public class FastAmbientOcclusion extends OcclusionTechnique {

    private Material depthMaterial;
    private Material traceMaterial;
    private Material blurMaterial;
    private Material upsampleMaterial;

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        depthMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDepth.j3md");
        traceMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionTrace.j3md");
        blurMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FastOcclusionBlur.j3md");
        upsampleMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FastOcclusionUpsample.j3md");
    }

    @Override
    FrameTexture addPasses(FrameGraphBuilder builder, boolean isLate, FrameTexture depth, FrameTexture normals) {
        String name = isLate ? "Late fast occlusion" : "Fast occlusion";
        int width = OcclusionCamera.half(depth.getWidth());
        int height = OcclusionCamera.half(depth.getHeight());
        FrameTexture distance = builder.createTexture(name + " distance",
                TextureDesc.fixed(camera.getDistanceFormat(), width, height).withLinearFilter(false));
        builder.addPass(name + " distance").write(distance).fullscreen(depthMaterial)
                .texture("Texture", depth)
                .param("FromDepth", true)
                .param("HalfPrecision", camera.getDistanceFormat() == Format.R16F)
                .prepare(context -> updateCamera(depthMaterial, context, depth));

        TextureDesc desc = TextureDesc.fixed(Format.R8, width, height).withLinearFilter(false);
        FrameTexture occlusion = builder.createTexture(name + " raw", desc);
        FramePass trace = builder.addPass(name + " trace").write(occlusion).fullscreen(traceMaterial)
                .texture("Distance0", distance)
                .texture("Depth", depth)
                .param("Pattern", true)
                .param("Slices", byQuality(1, 1, 2, 8))
                .param("Steps", byQuality(4, 8, 8, 16))
                .prepare(context -> {
                    updateCamera(traceMaterial, context, depth);
                    camera.applyNormals(traceMaterial, context);
                });
        if (normals != null) {
            trace.texture("Normals", normals);
        }

        for (int i = 0; i < 2; i++) {
            FrameTexture smooth = builder.createTexture(name + " smooth " + i, desc);
            builder.addPass(name + " blur " + i).write(smooth).fullscreen(blurMaterial)
                    .texture("Texture", occlusion)
                    .texture("Distance", distance)
                    .param("Vertical", i == 1)
                    .prepare(context -> updateCamera(blurMaterial, context, depth));
            occlusion = smooth;
        }

        FrameTexture output = builder.createTexture(name,
                TextureDesc.fixed(Format.R8, depth.getWidth(), depth.getHeight()).withLinearFilter(false));
        builder.addPass(name + " upsample").write(output).fullscreen(upsampleMaterial)
                .texture("Texture", occlusion)
                .texture("Distance", distance)
                .texture("Depth", depth)
                .prepare(context -> {
                    updateCamera(upsampleMaterial, context, depth);
                    upsampleMaterial.setFloat("Intensity", getIntensity());
                });
        builder.publish(FrameKeys.AMBIENT_OCCLUSION, output);
        return output;
    }

    private void updateCamera(Material material, PassContext context, FrameTexture depth) {
        camera.apply(material, context, depth, getRadius(), 0, 0);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        depthMaterial = null;
        traceMaterial = null;
        blurMaterial = null;
        upsampleMaterial = null;
    }
}
