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
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The base of techniques that trace rays. All of them in a graph use the same
 * {@link RayTracingWorld}, which is updated once in every frame.
 * <p>
 * Few computers support them, so always give the graph an alternative:
 * <pre>
 * graph.setTechnique(RenderSlots.SHADOWS, new RayTracedShadows(sun),
 *         new ProcessorTechnique(shadowRenderer));
 * </pre>
 */
public abstract class RayTracedTechnique extends RenderTechnique {

    /** The objects that rays can hit in the current frame. */
    public static final FrameKey<RayTracingWorld> WORLD = FrameKey.of("RayTracingWorld", RayTracingWorld.class);

    private final Map<ViewPort, RayTracingWorld> worlds = new WeakHashMap<>();
    private AssetManager assetManager;

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.RayQuery) && renderer.getCaps().contains(Caps.Slang);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
    }

    /**
     * Returns the world that rays are traced in, and makes sure that a pass before
     * this one updates it.
     *
     * @param builder the builder (not null)
     * @return the world (not null)
     */
    protected final RayTracingWorld getWorld(FrameGraphBuilder builder) {
        RayTracingWorld world = builder.find(WORLD);
        if (world == null) {
            RayTracingWorld created
                    = worlds.computeIfAbsent(builder.getViewPort(), key -> new RayTracingWorld(assetManager));
            builder.addPass("Ray tracing world").keep().execute(context ->
                    created.update(context.getRenderer(), context.getViewPort().getScenes()));
            builder.publish(WORLD, created);
            world = created;
        }
        return world;
    }

    /**
     * Creates the material of a pass that traces one or more rays from each pixel.
     *
     * @param matDefName the material definition, whose shader imports
     *     {@code Common.MatDefs.RayTracing.Surface} (not null)
     */
    static Material createTraceMaterial(AssetManager assetManager, String matDefName) {
        Material material = new Material(assetManager, matDefName);
        material.setTexture("BlueNoise", loadBlueNoise(assetManager));
        return material;
    }

    /** Sets what all materials of {@link #createTraceMaterial} need in each frame. */
    static void updateTraceMaterial(Material material, PassContext context, RayTracingWorld world) {
        Camera camera = context.getCamera();
        material.setParam("Scene", VarType.AccelerationStructure, world.getScene());
        material.setMatrix4("InverseViewProjection", camera.getViewProjectionMatrix().invert());
        material.setVector3("CameraLocation", camera.getLocation());
        material.setVector3("CameraForward", camera.getDirection());
        material.setInt("Frame", (int) (context.getFrame() & 1023));
    }

    /**
     * Returns the normals of the G-buffer if there is one with a depth buffer.
     *
     * @return the normals, or null if the passes have to wait for the lighting
     */
    static FrameTexture findNormals(FrameGraphBuilder builder) {
        return builder.find(FrameKeys.SCENE_DEPTH) == null ? null : builder.find(FrameKeys.NORMALS);
    }

    private static Texture loadBlueNoise(AssetManager assetManager) {
        Texture noise = assetManager.loadTexture(new TextureKey("Common/Textures/BlueNoise128.png", false));
        noise.getImage().setColorSpace(ColorSpace.Linear);
        noise.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        noise.setMagFilter(Texture.MagFilter.Nearest);
        return noise;
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (RayTracingWorld world : worlds.values()) {
            world.dispose();
        }
        worlds.clear();
    }
}
