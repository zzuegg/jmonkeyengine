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
import com.jme3.export.Savable;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.Arrays;

/**
 * Shadows with exact shapes, that are sharp where objects touch and get softer with the
 * distance, for {@link RenderSlots#SHADOWS}. They need no shadow maps, so they have no
 * resolution, no maximum distance and no settings that depend on the scene.
 * <p>
 * Works with up to {@link #MAX_LIGHTS} directional, point and spot lights, and with
 * all materials. Objects cast shadows according to their shadow mode. Receiving can't be
 * turned off for single objects.
 * <p>
 * If a technique in an earlier slot fills a G-buffer, the shadows become the
 * {@link FrameKeys#SHADOW_MASK}, and the lighting leaves out exactly the light that is
 * blocked. Otherwise they darken the finished picture, like the shadow map renderers do.
 */
public class RayTracedShadows extends RayTracedTechnique {

    /** The most lights that one instance can handle. */
    public static final int MAX_LIGHTS = 4;

    private static final int FILTER_PASSES = 4;
    /** How many frames are averaged at most. */
    private static final int MAX_FRAMES = 24;

    private Light[] lights;
    private float sunAngle = 0.53f;
    private float lampRadius = 0.05f;
    private float intensity = 0.7f;

    private boolean usesGBuffer;
    private FrameHistory surface;
    private Material trace;
    private Material temporal;
    private Material filter;
    private Material apply;
    private Material merge;
    private final Vector4f[] positions = createVectors();
    private final Vector4f[] cones = createVectors();
    private final Vector4f[] shapes = createVectors();

    /**
     * For serialization only. Do not use.
     */
    protected RayTracedShadows() {
        lights = new Light[0];
    }

    /**
     * Creates shadows for some lights.
     *
     * @param lights 1 to {@link #MAX_LIGHTS} directional, point or spot lights, which can be
     *     moved and turned off later (not null, no null elements)
     */
    public RayTracedShadows(Light... lights) {
        setLights(lights);
    }

    private static Vector4f[] createVectors() {
        Vector4f[] result = new Vector4f[MAX_LIGHTS];
        for (int i = 0; i < MAX_LIGHTS; i++) {
            result[i] = new Vector4f();
        }
        return result;
    }

    public Light[] getLights() {
        return lights.clone();
    }

    /**
     * Sets which lights cast shadows.
     *
     * @param lights 1 to {@link #MAX_LIGHTS} directional, point or spot lights (not null, no
     *     null elements)
     */
    public final void setLights(Light... lights) {
        if (lights.length < 1 || lights.length > MAX_LIGHTS) {
            throw new IllegalArgumentException("1 to " + MAX_LIGHTS + " lights are supported, not " + lights.length);
        }
        for (Light light : lights) {
            if (!(light instanceof DirectionalLight || light instanceof PointLight || light instanceof SpotLight)) {
                throw new IllegalArgumentException("Shadows need a directional, point or spot light, not " + light);
            }
        }
        this.lights = lights.clone();
        invalidate();
    }

    public float getSunAngle() {
        return sunAngle;
    }

    /**
     * Sets how large directional lights look in the sky. Larger ones have softer shadows.
     *
     * @param degrees the diameter as an angle, between 0 for sharp shadows and 45 (default
     *     0.53, like the real sun)
     */
    public void setSunAngle(float degrees) {
        if (!(degrees >= 0f && degrees <= 45f)) {
            throw new IllegalArgumentException("degrees must be between 0 and 45: " + degrees);
        }
        sunAngle = degrees;
    }

    public float getLampRadius() {
        return lampRadius;
    }

    /**
     * Sets how large point and spot lights are. Larger ones have softer shadows.
     *
     * @param radius the radius in world units (0 or more, default 0.05)
     */
    public void setLampRadius(float radius) {
        if (!(radius >= 0f)) {
            throw new IllegalArgumentException("radius must not be negative: " + radius);
        }
        lampRadius = radius;
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how dark the shadows are where they darken the finished picture. It has no effect
     * with a G-buffer, because there the light itself is left out.
     *
     * @param intensity between 0 for invisible and 1 for black (default 0.7, as in the shadow
     *     map renderers)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 1f)) {
            throw new IllegalArgumentException("intensity must be between 0 and 1: " + intensity);
        }
        this.intensity = intensity;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        trace = new Material(assetManager, "Common/MatDefs/RayTracing/ShadowTrace.j3md");
        trace.setTexture("BlueNoise", loadBlueNoise(assetManager));
        temporal = new Material(assetManager, "Common/MatDefs/RayTracing/ShadowTemporal.j3md");
        temporal.setFloat("MaxLength", MAX_FRAMES - 1);
        filter = new Material(assetManager, "Common/MatDefs/RayTracing/ShadowFilter.j3md");
        apply = new Material(assetManager, "Common/MatDefs/RayTracing/ShadowApply.j3md");
        merge = new Material(assetManager, "Common/MatDefs/RayTracing/ShadowMerge.j3md");
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.needs(FrameKeys.VELOCITY);
        requirements.after(RenderSlots.LIGHTING, builder -> {
            if (!usesGBuffer) {
                darken(builder, addPasses(builder, null));
            }
        });
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture normals = builder.find(FrameKeys.NORMALS);
        // Without a G-buffer, the depth only exists after lighting.
        usesGBuffer = normals != null && builder.find(FrameKeys.SCENE_DEPTH) != null;
        if (usesGBuffer) {
            publishMask(builder, addPasses(builder, normals));
        }
    }

    /**
     * Adds the passes that find out how much of each light arrives.
     *
     * @param normals the normals of the G-buffer, or null
     * @return the result, one light per channel
     */
    private FrameTexture addPasses(FrameGraphBuilder builder, FrameTexture normals) {
        RayTracingWorld world = getWorld(builder);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        surface = builder.createHistory("Shadow surface", TextureDesc.screen(Format.RGBA16F));
        FrameHistory average = builder.createHistory("Shadow average", TextureDesc.screen(Format.RGBA16F));
        FrameHistory length = builder.createHistory("Shadow length", TextureDesc.screen(Format.R16F));
        CameraHistory camera = new CameraHistory();
        builder.addPass("Shadow settings").keep().execute(context -> {
            camera.update(context);
            updateMaterials(context, world, camera, context.isHistoryValid(average)
                    && context.isHistoryValid(surface));
        });

        FrameTexture noisy = builder.createTexture("Shadow rays", TextureDesc.screen(Format.RGBA8));
        FramePass pass = builder.addPass("Shadow rays").write(noisy).write(surface.current()).fullscreen(trace)
                .texture("Depth", depth);
        if (normals != null) {
            pass.texture("Normals", normals);
        }

        pass = builder.addPass("Shadow average").write(average.current()).write(length.current())
                .fullscreen(temporal)
                .texture("Visibility", noisy)
                .texture("Surface", surface.current())
                .texture("PreviousSurface", surface.previous())
                .texture("PreviousVisibility", average.previous())
                .texture("PreviousLength", length.previous())
                .texture("Depth", depth);
        FrameTexture velocity = builder.find(FrameKeys.VELOCITY);
        if (velocity != null) {
            pass.texture("Velocity", velocity);
        }

        FrameTexture result = average.current();
        for (int i = 0; i < FILTER_PASSES; i++) {
            FrameTexture smoother = builder.createTexture("Shadow filter " + i, TextureDesc.screen(Format.RGBA8));
            builder.addPass("Shadow filter " + i).write(smoother).fullscreen(filter)
                    .texture("Visibility", result)
                    .texture("Length", length.current())
                    .texture("Surface", surface.current())
                    .param("Step", 1 << i);
            result = smoother;
        }
        return result;
    }

    /** Publishes the shadows, together with those that another technique has already published. */
    private void publishMask(FrameGraphBuilder builder, FrameTexture mask) {
        FrameTexture otherMask = builder.find(FrameKeys.SHADOW_MASK);
        if (otherMask == null) {
            builder.publish(FrameKeys.SHADOW_MASK, mask);
            builder.publish(FrameKeys.SHADOW_LIGHTS, lights.clone());
            return;
        }
        Light[] otherLights = builder.get(FrameKeys.SHADOW_LIGHTS);
        int count = otherLights.length + lights.length;
        if (count > MAX_LIGHTS) {
            throw new IllegalStateException("The shadow mask can hold " + MAX_LIGHTS + " lights, but there are "
                    + count + " with those of the other shadow techniques");
        }
        FrameTexture merged = builder.createTexture("Merged shadow mask", TextureDesc.screen(Format.RGBA8));
        builder.addPass("Merge shadow masks").write(merged).fullscreen(merge)
                .texture("First", otherMask)
                .texture("Second", mask)
                .param("FirstCount", otherLights.length);
        Light[] all = Arrays.copyOf(otherLights, count);
        System.arraycopy(lights, 0, all, otherLights.length, lights.length);
        builder.publish(FrameKeys.SHADOW_MASK, merged);
        builder.publish(FrameKeys.SHADOW_LIGHTS, all);
    }

    /** Darkens the finished picture. */
    private void darken(FrameGraphBuilder builder, FrameTexture visibility) {
        FrameTexture shaded = builder.createTexture("Shadowed", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Shadows").write(shaded).fullscreen(apply)
                .texture("Color", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Visibility", visibility)
                .texture("Surface", surface.current())
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH));
        builder.publish(FrameKeys.SCENE_COLOR, shaded);
    }

    private void updateMaterials(PassContext context, RayTracingWorld world, CameraHistory view,
            boolean historyValid) {
        int count = lights.length;
        for (int i = 0; i < count; i++) {
            describe(lights[i], i);
        }
        trace.setParam("Scene", VarType.AccelerationStructure, world.getScene());
        trace.setMatrix4("InverseViewProjection", view.inverseViewProjection);
        trace.setVector3("CameraLocation", view.location);
        trace.setVector3("CameraForward", view.forward);
        trace.setInt("Frame", (int) (context.getFrame() & 1023));
        trace.setInt("LightCount", count);
        trace.setParam("LightPositions", positions);
        trace.setParam("LightCones", cones);
        trace.setParam("LightShapes", shapes);

        temporal.setMatrix4("InverseViewProjection", view.inverseViewProjection);
        temporal.setMatrix4("PreviousViewProjection", view.previousViewProjection);
        temporal.setVector3("PreviousLocation", view.previousLocation);
        temporal.setVector3("PreviousForward", view.previousForward);
        temporal.setBoolean("HistoryValid", historyValid);

        Camera camera = context.getCamera();
        float height = (camera.getFrustumTop() - camera.getFrustumBottom()) / camera.getFrustumNear();
        filter.setFloat("PixelSize", height / camera.getHeight());

        apply.setMatrix4("InverseViewProjection", view.inverseViewProjection);
        apply.setInt("LightCount", count);
        apply.setParam("LightPositions", positions);
        apply.setFloat("Intensity", intensity);
    }

    private void describe(Light light, int i) {
        cones[i].set(0f, 0f, 0f, -2f);
        if (!light.isEnabled()) {
            // A lamp without a range. The other lights keep their channels.
            positions[i].set(0f, 0f, 0f, 1f);
            shapes[i].set(0f, 0f, 0f, 0f);
            return;
        }
        if (light instanceof DirectionalLight) {
            Vector3f direction = ((DirectionalLight) light).getDirection();
            float scale = -1f / direction.length();
            positions[i].set(direction.x * scale, direction.y * scale, direction.z * scale, 0f);
            shapes[i].set(FastMath.tan(sunAngle * 0.5f * FastMath.DEG_TO_RAD), 0f, 0f, 0f);
            return;
        }
        Vector3f position;
        float range;
        if (light instanceof PointLight) {
            position = ((PointLight) light).getPosition();
            range = ((PointLight) light).getRadius();
        } else {
            SpotLight spot = (SpotLight) light;
            position = spot.getPosition();
            range = spot.getSpotRange();
            Vector3f direction = spot.getDirection();
            cones[i].set(direction.x, direction.y, direction.z, FastMath.cos(spot.getSpotOuterAngle()));
        }
        positions[i].set(position.x, position.y, position.z, 1f);
        boolean endless = range <= 0f || range == Float.POSITIVE_INFINITY;
        shapes[i].set(lampRadius, endless ? Float.MAX_VALUE : range, 0f, 0f);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(lights, "lights", null);
        oc.write(sunAngle, "sunAngle", 0.53f);
        oc.write(lampRadius, "lampRadius", 0.05f);
        oc.write(intensity, "intensity", 0.7f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        Savable[] saved = ic.readSavableArray("lights", null);
        lights = new Light[saved == null ? 0 : saved.length];
        for (int i = 0; i < lights.length; i++) {
            lights[i] = (Light) saved[i];
        }
        sunAngle = ic.readFloat("sunAngle", 0.53f);
        lampRadius = ic.readFloat("lampRadius", 0.05f);
        intensity = ic.readFloat("intensity", 0.7f);
    }
}
