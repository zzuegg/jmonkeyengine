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
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.EnumSet;

/**
 * Reflections of what is visible in the picture. They replace those of light probes on smooth
 * surfaces. For {@link com.jme3.renderer.framegraph.RenderSlots#REFLECTIONS}:
 * <pre>
 * graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * graph.setTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
 * </pre>
 * Only objects in the G-buffer reflect others. Without deferred lighting there are none, and
 * this does nothing. Everything opaque can be reflected.
 * <p>
 * It needs no ray tracing, so it is a good alternative for computers without it:
 * {@code graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections(), new
 * ScreenSpaceReflections())}. The price is that it can't show what is outside the picture, behind
 * other objects, or the back of an object. The light probes fill in there, so they should look
 * like the surroundings.
 */
public class ScreenSpaceReflections extends RenderTechnique {

    /** Each level has a quarter of the width and height of the one before. */
    private static final int LEVELS = 3;

    private float intensity = 1f;
    private float maxRoughness = 0.6f;
    private float maxDistance = 1000f;
    private float thickness = 0.5f;
    private int maxSteps = 64;

    private final ReflectionResolver resolver = new ReflectionResolver();
    private Material firstRange;
    private Material nextRange;
    private Material trace;

    /**
     * Creates the technique.
     */
    public ScreenSpaceReflections() {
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
     * light probes.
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
     * @param maxDistance in world units (more than 0, up to 1e9, default 1000)
     */
    public void setMaxDistance(float maxDistance) {
        if (!(maxDistance > 0f && maxDistance <= 1e9f)) {
            throw new IllegalArgumentException("maxDistance must be more than 0 and up to 1e9: " + maxDistance);
        }
        this.maxDistance = maxDistance;
    }

    public float getThickness() {
        return thickness;
    }

    /**
     * Sets how thick objects are taken to be, because the picture only shows their front. What
     * passes further behind an object is not stopped by it. If objects smear in reflections,
     * choose a smaller value. If reflections have holes, choose a larger one.
     *
     * @param thickness in world units (more than 0, default 0.5)
     */
    public void setThickness(float thickness) {
        if (!(thickness > 0f)) {
            throw new IllegalArgumentException("thickness must be positive: " + thickness);
        }
        this.thickness = thickness;
    }

    public int getMaxSteps() {
        return maxSteps;
    }

    /**
     * Sets after how many steps the search for a reflected object ends. Most need far fewer.
     *
     * @param maxSteps at least 1 (default 64)
     */
    public void setMaxSteps(int maxSteps) {
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps must be at least 1: " + maxSteps);
        }
        this.maxSteps = maxSteps;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferR)
                && caps.contains(Caps.HalfFloatColorBufferRG)
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        firstRange = new Material(assetManager, "Common/MatDefs/Reflections/DepthRange.j3md");
        nextRange = new Material(assetManager, "Common/MatDefs/Reflections/DepthRange.j3md");
        trace = new Material(assetManager, "Common/MatDefs/Reflections/ScreenSpaceTrace.j3md");
        trace.setTexture("BlueNoise", RayTracedTechnique.loadBlueNoise(assetManager));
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
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture[] ranges = addDepthRanges(builder, depth);
        FrameHistory surface = resolver.createSurface(builder);
        FrameTexture picture = resolver.addEarlierReflections(builder);
        FrameTexture noisy = builder.createTexture("Reflected light", TextureDesc.screen(Format.RGBA16F));
        builder.addPass("Screen space rays").write(noisy).write(surface.current()).fullscreen(trace)
                .texture("Depth", depth)
                .texture("DepthRange1", ranges[0])
                .texture("DepthRange2", ranges[1])
                .texture("DepthRange3", ranges[2])
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                .texture("AmbientSpecular", ambientSpecular)
                .texture("SceneColor", picture)
                .prepare(this::update);
        resolver.build(builder, noisy);
    }

    /** Finds the nearest and farthest distance in squares of 4, 16 and 64 pixels. */
    private FrameTexture[] addDepthRanges(FrameGraphBuilder builder, FrameTexture depth) {
        FrameTexture[] ranges = new FrameTexture[LEVELS];
        int width = builder.getWidth();
        int height = builder.getHeight();
        for (int i = 0; i < LEVELS; i++) {
            // Rounded up, so that each square starts at a multiple of its size.
            width = (width + 3) / 4;
            height = (height + 3) / 4;
            ranges[i] = builder.createTexture("Depth range " + (i + 1),
                    TextureDesc.fixed(Format.RG16F, width, height).withLinearFilter(false));
            if (i == 0) {
                builder.addPass("Depth range 1").write(ranges[i]).fullscreen(firstRange)
                        .texture("Source", depth)
                        .prepare(context -> firstRange.setVector4("DepthToDistance",
                                getDepthToDistance(context.getCamera())));
            } else {
                builder.addPass("Depth range " + (i + 1)).write(ranges[i]).fullscreen(nextRange)
                        .texture("Source", ranges[i - 1]);
            }
        }
        return ranges;
    }

    private void update(PassContext context) {
        Camera camera = context.getCamera();
        trace.setMatrix4("ViewProjection", camera.getViewProjectionMatrix());
        trace.setMatrix4("InverseViewProjection", camera.getViewProjectionMatrix().invert());
        trace.setVector3("CameraLocation", PreviousCamera.getEye(camera));
        trace.setVector3("CameraForward", camera.getDirection());
        trace.setVector4("DepthToDistance", getDepthToDistance(camera));
        trace.setFloat("DistanceShift", PreviousCamera.getDistanceShift(camera));
        trace.setInt("Frame", (int) (context.getFrame() & 1023));
        trace.setInt("MaxSteps", maxSteps);
        trace.setFloat("MaxRoughness", maxRoughness);
        trace.setFloat("MaxDistance", maxDistance);
        trace.setFloat("Thickness", thickness);
        resolver.setIntensity(intensity);
        resolver.setMaxRoughness(maxRoughness);
    }

    /**
     * Returns numbers that turn values of the depth buffer into distances from
     * {@link PreviousCamera#getEye}: (x * depth + y) / (z * depth + w).
     */
    static Vector4f getDepthToDistance(Camera camera) {
        Matrix4f p = camera.getProjectionMatrix();
        if (camera.isParallelProjection()) {
            return new Vector4f(-2f, p.m23 + 1f + PreviousCamera.getDistanceShift(camera) * p.m22, 0f, p.m22);
        }
        return new Vector4f(0f, p.m23, 2f, p.m22 - 1f);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        resolver.cleanup();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(intensity, "intensity", 1f);
        oc.write(maxRoughness, "maxRoughness", 0.6f);
        oc.write(maxDistance, "maxDistance", 1000f);
        oc.write(thickness, "thickness", 0.5f);
        oc.write(maxSteps, "maxSteps", 64);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        intensity = ic.readFloat("intensity", 1f);
        maxRoughness = ic.readFloat("maxRoughness", 0.6f);
        maxDistance = ic.readFloat("maxDistance", 1000f);
        thickness = ic.readFloat("thickness", 0.5f);
        maxSteps = ic.readInt("maxSteps", 64);
    }
}
