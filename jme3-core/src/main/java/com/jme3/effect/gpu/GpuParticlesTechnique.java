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
package com.jme3.effect.gpu;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws all {@link GpuParticleEmitter GPU particle emitters} of a scene in a
 * frame graph, with soft edges and collisions:
 *
 * <pre>
 * graph.setTechnique(RenderSlots.PARTICLES, new GpuParticlesTechnique());
 * </pre>
 *
 * Emitters find it by themselves. They are drawn from far to near, after the
 * transparent objects. In a graph without this technique, they are drawn among
 * the transparent objects instead, without the depth of the scene.
 * <p>
 * Particles that are lit receive the shadows of the sun and of the clouds, if the graph has
 * {@link com.jme3.renderer.framegraph.technique.CascadedSunShadows}.
 */
public class GpuParticlesTechnique extends RenderTechnique implements ParticleDepthProvider {

    /**
     * A graph can serve several view ports, even one inside of another.
     */
    private final Map<ViewPort, List<GpuParticleEmitter>> visible = new WeakHashMap<>();
    private final List<Geometry> others = new ArrayList<>();
    private boolean collecting;

    /**
     * Creates the technique.
     */
    public GpuParticlesTechnique() {
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return GpuParticleEmitter.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        collecting = false;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        // only called while this technique is in use
        collecting = true;
    }

    @Override
    public boolean acceptParticles(GpuParticleEmitter emitter) {
        return collecting;
    }

    /**
     * Takes the emitters out of the render queue, so that no other technique
     * draws them.
     */
    @Override
    protected void postQueue(ViewPort viewPort) {
        collecting = false;
        List<GpuParticleEmitter> emitters = visible.computeIfAbsent(viewPort, key -> new ArrayList<>());
        emitters.clear();
        GeometryList queue = viewPort.getQueue().getList(RenderQueue.Bucket.Translucent);
        for (int i = 0; i < queue.size(); i++) {
            Geometry geometry = queue.get(i);
            if (geometry instanceof GpuParticleEmitter) {
                emitters.add((GpuParticleEmitter) geometry);
            } else {
                others.add(geometry);
            }
        }
        if (!emitters.isEmpty()) {
            queue.clear();
            for (Geometry geometry : others) {
                queue.add(geometry);
            }
        }
        others.clear();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        // Without a target, because the emitters render to their own textures
        builder.addPass("Simulate particles").read(depth).keep().execute(context -> simulate(context, depth));
        // The shader compares the depth, which cannot be read and tested against at the same time
        FramePass drawPass = builder.addPass("Particles").modify(builder.get(FrameKeys.SCENE_COLOR)).read(depth)
                .execute(this::draw);
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bindToScene(drawPass);
        }
    }

    private void simulate(PassContext context, FrameTexture depth) {
        List<GpuParticleEmitter> emitters = visible.get(context.getViewPort());
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        Camera camera = context.getCamera();
        emitters.sort(Comparator.comparingDouble(emitter -> -distance(emitter, camera)));
        Texture2D texture = context.getTexture(depth);
        for (GpuParticleEmitter emitter : emitters) {
            emitter.prepare(context.getRenderManager(), camera, texture,
                    texture.getImage().getMultiSamples(), true);
        }
    }

    private static double distance(GpuParticleEmitter emitter, Camera camera) {
        return camera.distanceToNearPlane(emitter.getWorldBound().getCenter());
    }

    private void draw(PassContext context) {
        List<GpuParticleEmitter> emitters = visible.get(context.getViewPort());
        if (emitters == null) {
            return;
        }
        for (GpuParticleEmitter emitter : emitters) {
            context.getRenderManager().renderGeometry(emitter);
        }
        emitters.clear();
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        visible.clear();
    }
}
