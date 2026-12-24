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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.ReflectionProbeData;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureCubeMap;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reflections of everything in the scene, also of what is outside the picture. They
 * replace those of light probes on smooth surfaces. For
 * {@link com.jme3.renderer.framegraph.RenderSlots#REFLECTIONS}:
 * <pre>
 * graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections());
 * </pre>
 * Only objects in the G-buffer reflect others. Without deferred lighting there are none,
 * and this does nothing. Without ray tracing, the light probes stay.
 * <p>
 * What is reflected looks exactly like in the picture if it is visible there. Otherwise it
 * is lit again with the 16 strongest lights and the light probes. That works for the
 * parameters of Unshaded, Lighting and PBRLighting, and other materials that use the same
 * names. Normal maps are left out. With
 * {@link com.jme3.renderer.framegraph.technique.LocalReflections} all light probes count,
 * otherwise only three of them.
 * <p>
 * The sky can be a cube map from {@code SkyFactory}. With other kinds, reflections show the
 * light probes where the sky is not visible in the picture.
 */
public class RayTracedReflections extends RayTracedTechnique {

    /** Must match ReflectionTrace.slang. */
    private static final int MAX_LIGHTS = 16;

    private float intensity = 1f;
    private float maxRoughness = 0.6f;
    private float maxDistance = 1000f;

    private final ReflectionResolver resolver = new ReflectionResolver();
    private Material trace;
    private final LightList probes = new LightList(new Geometry("Reflections"));
    private final ReflectionProbeData probeData = new ReflectionProbeData();
    private final List<Light> lights = new ArrayList<>();
    private final Vector4f[] lightData = new Vector4f[MAX_LIGHTS * 3];

    /**
     * Creates the technique.
     */
    public RayTracedReflections() {
        for (int i = 0; i < lightData.length; i++) {
            lightData[i] = new Vector4f();
        }
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how much of the reflections of light probes is replaced.
     *
     * @param intensity 0 for nothing, 1 for all of it (default)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 1f)) {
            throw new IllegalArgumentException("intensity must be from 0 to 1: " + intensity);
        }
        this.intensity = intensity;
    }

    public float getMaxRoughness() {
        return maxRoughness;
    }

    /**
     * Sets which surfaces are too rough. They cost no time, and keep the reflections of the
     * light probes. Rougher surfaces need more time because their rays go everywhere.
     *
     * @param maxRoughness more than 0, up to 1 (default 0.6)
     */
    public void setMaxRoughness(float maxRoughness) {
        if (!(maxRoughness > 0f && maxRoughness <= 1f)) {
            throw new IllegalArgumentException("maxRoughness must be more than 0 and up to 1: " + maxRoughness);
        }
        this.maxRoughness = maxRoughness;
    }

    public float getMaxDistance() {
        return maxDistance;
    }

    /**
     * Sets how far away an object can be from the surface that reflects it.
     *
     * @param maxDistance in world units (more than 0, default 1000)
     */
    public void setMaxDistance(float maxDistance) {
        if (!(maxDistance > 0f)) {
            throw new IllegalArgumentException("maxDistance must be positive: " + maxDistance);
        }
        this.maxDistance = maxDistance;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return super.isSupported(renderer) && renderer.getCaps().contains(Caps.BindlessTexture);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        trace = createTraceMaterial(assetManager, "Common/MatDefs/RayTracing/ReflectionTrace.j3md");
        resolver.initialize(assetManager);
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.needs(FrameKeys.AMBIENT_SPECULAR);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture ambientSpecular = builder.find(FrameKeys.AMBIENT_SPECULAR);
        if (ambientSpecular == null) {
            return;
        }
        RayTracingWorld world = getWorld(builder);
        world.setSurfacesNeeded(true);
        GBufferObjects objects = builder.get(FrameKeys.GBUFFER_OBJECTS);
        FrameHistory surface = resolver.createSurface(builder);
        FrameTexture picture = resolver.addEarlierReflections(builder);
        FrameTexture noisy = builder.createTexture("Reflected light", TextureDesc.screen(Format.RGBA16F));
        ReflectionProbes localProbes = builder.find(FrameKeys.LOCAL_REFLECTIONS);
        FramePass rays = builder.addPass("Reflection rays").write(noisy).write(surface.current()).fullscreen(trace)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                .texture("AmbientSpecular", ambientSpecular)
                .texture("SceneColor", picture)
                .lights(context -> updateMaterial(context, world, objects, localProbes));
        if (localProbes != null) {
            localProbes.bind(rays);
        }
        resolver.setQuality(getQuality());
        resolver.build(builder, noisy);
    }

    private LightList updateMaterial(PassContext context, RayTracingWorld world, GBufferObjects objects,
            ReflectionProbes localProbes) {
        updateTraceMaterial(trace, context, world);
        trace.setFloat("DistanceShift", PreviousCamera.getDistanceShift(context.getCamera()));
        world.applySurfaces(trace);
        trace.setMatrix4("ViewProjection", context.getCamera().getViewProjectionMatrix());
        trace.setFloat("MaxRoughness", maxRoughness);
        trace.setFloat("MaxDistance", maxDistance);
        resolver.setIntensity(intensity);
        resolver.setMaxRoughness(maxRoughness);
        updateSky(context);
        updateLights(context.getCamera(), objects);

        probes.clear();
        probeData.apply(trace, localProbes);
        if (localProbes == null) {
            for (LightProbe probe : objects.getLightProbes()) {
                probes.add(probe);
            }
        }
        return probes;
    }

    /** Looks for a cube map in the sky. */
    private void updateSky(PassContext context) {
        GeometryList sky = context.getViewPort().getQueue().getList(Bucket.Sky);
        for (int i = 0; i < sky.size(); i++) {
            Geometry geometry = sky.get(i);
            Material material = geometry.getMaterial();
            Texture texture = material.getTextureParam("Texture") == null ? null
                    : material.getTextureParam("Texture").getTextureValue();
            if (texture instanceof TextureCubeMap && !isTrue(material, "SphereMap")
                    && !isTrue(material, "EquirectMap")) {
                trace.setTexture("Sky", texture);
                Matrix3f rotation = geometry.getWorldRotation().toRotationMatrix().transposeLocal();
                Object scale = material.getParamValue("NormalScale");
                if (scale instanceof Vector3f) {
                    Vector3f s = (Vector3f) scale;
                    rotation = rotation.mult(new Matrix3f(s.x, 0f, 0f, 0f, s.y, 0f, 0f, 0f, s.z));
                }
                if (pointsInwards(geometry.getMesh())) {
                    rotation.multLocal(-1f);
                }
                trace.setParam("SkyRotation", rotation);
                return;
            }
        }
        if (trace.getParam("Sky") != null) {
            trace.clearParam("Sky");
        }
    }

    /** The sky material reads the cube map with the normals, which point inwards in SkyFactory. */
    private static boolean pointsInwards(Mesh mesh) {
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        FloatBuffer normals = mesh.getFloatBuffer(Type.Normal);
        if (positions == null || normals == null) {
            return false;
        }
        float product = 0f;
        for (int i = 0; i < 3; i++) {
            product += positions.get(i) * normals.get(i);
        }
        return product < 0f;
    }

    private static boolean isTrue(Material material, String name) {
        MatParam param = material.getParam(name);
        return param != null && Boolean.TRUE.equals(param.getValue());
    }

    /** Selects the lights that matter most around the camera. */
    private void updateLights(Camera camera, GBufferObjects objects) {
        lights.clear();
        Vector3f ambient = new Vector3f();
        for (Light light : objects.getLights()) {
            if (light instanceof DirectionalLight || light instanceof PointLight || light instanceof SpotLight) {
                lights.add(light);
            } else if (light instanceof AmbientLight) {
                ColorRGBA color = light.getColor();
                ambient.addLocal(color.r, color.g, color.b);
            }
        }
        if (lights.size() > MAX_LIGHTS) {
            Vector3f location = camera.getLocation();
            lights.sort(Comparator.comparingDouble(light -> -getStrength(light, location)));
        }
        int count = Math.min(MAX_LIGHTS, lights.size());
        for (int i = 0; i < count; i++) {
            write(lights.get(i), i * 3);
        }
        trace.setParam("Lights", lightData);
        trace.setInt("LightCount", count);
        trace.setVector3("AmbientLight", ambient);
    }

    private static double getStrength(Light light, Vector3f location) {
        ColorRGBA color = light.getColor();
        double strength = color.r + color.g + color.b;
        if (light instanceof DirectionalLight) {
            return 1e6 * strength;
        }
        Vector3f position = light instanceof PointLight ? ((PointLight) light).getPosition()
                : ((SpotLight) light).getPosition();
        return strength / Math.max(1.0, position.distanceSquared(location));
    }

    private void write(Light light, int i) {
        ColorRGBA color = light.getColor();
        lightData[i].set(color.r, color.g, color.b, light.getType().getId());
        lightData[i + 2].set(0f, 0f, 0f, 0f);
        if (light instanceof DirectionalLight) {
            Vector3f direction = ((DirectionalLight) light).getDirection();
            lightData[i + 1].set(direction.x, direction.y, direction.z, -1f);
        } else if (light instanceof PointLight) {
            PointLight point = (PointLight) light;
            Vector3f position = point.getPosition();
            lightData[i + 1].set(position.x, position.y, position.z, point.getInvRadius());
        } else {
            SpotLight spot = (SpotLight) light;
            Vector3f position = spot.getPosition();
            Vector3f direction = spot.getDirection();
            lightData[i + 1].set(position.x, position.y, position.z, spot.getInvSpotRange());
            lightData[i + 2].set(direction.x, direction.y, direction.z, spot.getPackedAngleCos());
        }
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        resolver.cleanup();
        probeData.dispose();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(intensity, "intensity", 1f);
        oc.write(maxRoughness, "maxRoughness", 0.6f);
        oc.write(maxDistance, "maxDistance", 1000f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        intensity = ic.readFloat("intensity", 1f);
        maxRoughness = ic.readFloat("maxRoughness", 0.6f);
        maxDistance = ic.readFloat("maxDistance", 1000f);
    }
}
