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
import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.LightClusters;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shadows of all point, spot and area lights at once, for {@link RenderSlots#SHADOWS}:
 * <pre>
 * graph.addTechnique(RenderSlots.SHADOWS, new RayTracedLampShadows(), new LampShadows());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * </pre>
 * Shadows are sharp where objects touch and get softer with the distance and the size of the
 * lamp. Each pixel only traces a few rays, no matter how many lamps there are, so all of them
 * can move, and there are no maps to keep in memory. Rays go to the lamps that matter most for
 * the pixel. Neighbors and earlier frames help to find out which ones are visible (this is
 * known as ReSTIR).
 * <p>
 * Things to know:
 * <ul>
 * <li>It needs {@link DeferredLighting}. Objects that are drawn with their own materials don't
 * receive these shadows, except if {@link LampShadows} is in the graph as well.</li>
 * <li>Lights of other shadow techniques, such as {@link RayTracedShadows}, keep their shadows if
 * those techniques were added before this one.</li>
 * <li>Objects cast shadows according to their shadow mode. A mesh around a lamp, such as a
 * light bulb, needs the shadow mode Off or Receive, or it blocks all light.</li>
 * </ul>
 */
public class RayTracedLampShadows extends RayTracedTechnique {

    /** How many frames are averaged at most. */
    private static final int MAX_FRAMES = 24;

    /** What is remembered about the previous frame. */
    private static final class Past {
        final PreviousCamera camera = new PreviousCamera();
        final Map<Light, Lamp> lamps = new IdentityHashMap<>();
    }

    /** What a light looked like in the previous frame. */
    private static final class Lamp {
        /** Its position in the list for the shader. */
        int place;
        boolean exists;
        private final Vector3f[] shape = {new Vector3f(), new Vector3f(), new Vector3f()};
        private final Vector3f[] newShape = {new Vector3f(), new Vector3f(), new Vector3f()};

        /** Remembers where the light is, and returns true if it was somewhere else before. */
        boolean move(Light light) {
            if (light instanceof PointLight) {
                newShape[0].set(((PointLight) light).getPosition());
            } else if (light instanceof SpotLight) {
                newShape[0].set(((SpotLight) light).getPosition());
                newShape[1].set(((SpotLight) light).getDirection());
            } else if (light instanceof AreaLight) {
                newShape[0].set(((AreaLight) light).getPosition());
                ((AreaLight) light).getHalfWidth(newShape[1]);
                ((AreaLight) light).getHalfHeight(newShape[2]);
            }
            boolean moved = false;
            for (int i = 0; i < shape.length; i++) {
                moved |= !shape[i].equals(newShape[i]);
                shape[i].set(newShape[i]);
            }
            return moved;
        }
    }

    private float lampRadius = 0.05f;

    private final Denoiser denoiser = new Denoiser("Lamp", MAX_FRAMES);
    private final MotionVectors motion = new MotionVectors();
    private final LightList noLights = new LightList(null);
    private LightClusters clusters;
    private BufferObject lampChanges;
    private BufferObject movedLamps;
    private Material trace;
    private Material resolve;

    /**
     * Creates shadows for all lights with a position.
     */
    public RayTracedLampShadows() {
    }

    public float getLampRadius() {
        return lampRadius;
    }

    /**
     * Sets how large point and spot lights are. Larger ones have softer shadows. Area lights
     * have their own size.
     *
     * @param radius the radius in world units (0 or more, default 0.05)
     */
    public void setLampRadius(float radius) {
        if (!(radius >= 0f)) {
            throw new IllegalArgumentException("radius must not be negative: " + radius);
        }
        lampRadius = radius;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        trace = createTraceMaterial(assetManager, "Common/MatDefs/RayTracing/LampTrace.j3md");
        resolve = createTraceMaterial(assetManager, "Common/MatDefs/RayTracing/LampResolve.j3md");
        denoiser.initialize(assetManager);
        motion.initialize(assetManager);
        clusters = new LightClusters(assetManager);
        lampChanges = createBuffer("Lamp changes");
        movedLamps = createBuffer("Moved lamps");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        GBufferObjects objects = builder.find(FrameKeys.GBUFFER_OBJECTS);
        if (objects == null) {
            throw new IllegalStateException("RayTracedLampShadows needs DeferredLighting in the slot Lighting");
        }
        RayTracingWorld world = getWorld(builder);
        Light[] otherLights = builder.find(FrameKeys.SHADOW_LIGHTS);
        FrameHistory surface = denoiser.createSurface(builder);
        FrameHistory reservoirs = builder.createHistory("Lamp reservoirs", TextureDesc.screen(Format.RGBA32F));
        Past past = new Past();
        builder.addPass("Lamps").keep().execute(context -> update(context, world, objects, otherLights, past,
                context.isHistoryValid(surface) && context.isHistoryValid(reservoirs)));

        FrameTexture velocity = motion.build(builder);
        FrameTexture light = builder.createTexture("Lamp light", TextureDesc.screen(Format.RGBA16F));
        FrameTexture fresh = builder.createTexture("Lamp first rays", TextureDesc.screen(Format.RGBA16F));
        FramePass pass = builder.addPass("Choose lamps").write(reservoirs.current()).write(surface.current())
                .write(light).write(fresh).fullscreen(trace).lights(context -> noLights)
                .texture("PreviousSurface", surface.previous())
                .texture("PreviousReservoirs", reservoirs.previous())
                .texture("Velocity", velocity);
        addSurface(builder, pass);

        FrameTexture noisy = builder.createTexture("Lamp rays", TextureDesc.screen(Format.RGBA16F));
        pass = builder.addPass("Share lamps").write(noisy).fullscreen(resolve).lights(context -> noLights)
                .texture("Reservoirs", reservoirs.current())
                .texture("Surfaces", surface.current())
                .texture("Light", light)
                .texture("FreshVisibility", fresh);
        addSurface(builder, pass);
        builder.publish(FrameKeys.LAMP_VISIBILITY, denoiser.build(builder, noisy, surface));
    }

    private static void addSurface(FrameGraphBuilder builder, FramePass pass) {
        pass.texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                .texture("GBufferEmissive", builder.get(FrameKeys.GBUFFER_EMISSIVE));
    }

    private void update(PassContext context, RayTracingWorld world, GBufferObjects objects, Light[] otherLights,
            Past past, boolean historyValid) {
        Camera camera = context.getCamera();
        Camera original = context.getViewPort().getCamera();
        clusters.update(camera, objects.getLights(), otherLights, null);
        for (Material material : new Material[]{trace, resolve}) {
            updateTraceMaterial(material, context, world);
            clusters.apply(material);
            material.setFloat("LampRadius", lampRadius);
        }

        boolean valid = historyValid && past.camera.frame == context.getFrame() - 1;
        if (!valid) {
            past.camera.set(camera, original, context.getFrame());
        }
        trace.setVector3("PreviousLocation", past.camera.location.clone());
        trace.setVector3("PreviousForward", past.camera.direction.clone());
        trace.setBoolean("HistoryValid", valid);
        trace.setVector2("JitterChange", past.camera.getJitterChange(camera, original));
        past.camera.set(camera, original, context.getFrame());
        updateLampChanges(past.lamps, clusters.getLightOrder());
        trace.setShaderStorageBufferObject("LampChanges", lampChanges);
        trace.setShaderStorageBufferObject("MovedLamps", movedLamps);
    }

    /** Tells the shader where the lights of the previous frame are now, and which have moved. */
    private void updateLampChanges(Map<Light, Lamp> lamps, List<Light> now) {
        int before = lamps.size();
        reserve(lampChanges, before);
        reserve(movedLamps, now.size());
        for (Lamp lamp : lamps.values()) {
            lampChanges.getData().putInt(lamp.place * 4, -1);
            lamp.exists = false;
        }
        for (int i = 0; i < now.size(); i++) {
            Lamp lamp = lamps.get(now.get(i));
            boolean isNew = lamp == null;
            if (isNew) {
                lamp = new Lamp();
                lamps.put(now.get(i), lamp);
            } else {
                lampChanges.getData().putInt(lamp.place * 4, i);
            }
            lamp.exists = true;
            lamp.place = i;
            movedLamps.getData().putInt(i * 4, lamp.move(now.get(i)) || isNew ? 1 : 0);
        }
        lamps.values().removeIf(lamp -> !lamp.exists);
        lampChanges.setUpdateNeeded();
        movedLamps.setUpdateNeeded();
    }

    private static BufferObject createBuffer(String name) {
        BufferObject result = new BufferObject();
        result.setName(name);
        result.initializeEmpty(1024);
        return result;
    }

    private static void reserve(BufferObject buffer, int count) {
        if (buffer.getData().capacity() < count * 4) {
            buffer.initializeEmpty(count * 8);
        }
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        denoiser.cleanup();
        motion.cleanup();
        clusters.dispose();
        clusters = null;
        lampChanges.dispose();
        lampChanges = null;
        movedLamps.dispose();
        movedLamps = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(lampRadius, "lampRadius", 0.05f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        lampRadius = ic.readFloat("lampRadius", 0.05f);
    }
}
