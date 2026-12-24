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
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.texture.Image.Format;
import java.util.Objects;

/**
 * Turns one reflected color per pixel into smooth reflections, and replaces those of
 * the light probes with them. It is the second half of techniques for
 * {@link com.jme3.renderer.framegraph.RenderSlots#REFLECTIONS}, however they find out
 * what is reflected.
 * <p>
 * Such a technique declares that it needs {@link FrameKeys#AMBIENT_SPECULAR}, and has a
 * pass that writes two textures:
 * <ul>
 * <li>{@link Format#RGBA16F}: the reflected light (linear, any brightness), without the
 * color of the surface, and the distance from the surface to where the light comes
 * from. Rough surfaces reflect another random direction in each frame, chosen like
 * the microfacets that are visible (GGX).</li>
 * <li>The surface, from {@link #createSurface(FrameGraphBuilder)}: the distance from the
 * camera plane, or 0 to keep the pixel as it is, the normal packed with
 * {@code GBuffer_packNormal}, and the roughness.</li>
 * </ul>
 * Where nothing was found, {@code AMBIENT_SPECULAR} divided by the reflectance of the
 * surface is the light that keeps the pixel as it is.
 */
public final class ReflectionResolver {

    private static final int FILTER_PASSES = 4;

    private final MotionVectors motion = new MotionVectors();
    private Material temporal;
    private Material filter;
    private Material mix;
    private Material earlier;
    private Quality quality = Quality.MEDIUM;
    /** Of the view port that is being built. */
    private FrameHistory surface;
    private FrameHistory change;

    /**
     * Creates a resolver.
     */
    public ReflectionResolver() {
    }

    /**
     * Loads the shaders. Call it when the technique is initialized.
     *
     * @param assetManager the asset manager (not null)
     */
    public void initialize(AssetManager assetManager) {
        motion.initialize(assetManager);
        temporal = new Material(assetManager, "Common/MatDefs/Reflections/Temporal.j3md");
        filter = new Material(assetManager, "Common/MatDefs/Reflections/Filter.j3md");
        mix = new Material(assetManager, "Common/MatDefs/Reflections/Mix.j3md");
        earlier = new Material(assetManager, "Common/MatDefs/Reflections/Earlier.j3md");
        setIntensity(1f);
        setMaxRoughness(0.6f);
    }

    /**
     * Sets how much of the reflections of light probes is replaced.
     *
     * @param intensity 0 for nothing, 1 for all of it (default)
     */
    public void setIntensity(float intensity) {
        mix.setFloat("Intensity", intensity);
    }

    /**
     * Sets where the reflections end. They fade out before that.
     *
     * @param maxRoughness the roughness of the first surfaces without them (default 0.6)
     */
    public void setMaxRoughness(float maxRoughness) {
        mix.setFloat("MaxRoughness", maxRoughness);
    }

    /**
     * Sets how much work goes into smoothing. {@link Quality#LOW} looks at fewer pixels around each
     * one, which leaves a bit more noise on rough surfaces. The others are the same.
     *
     * @param quality the quality, for the next {@link #build(FrameGraphBuilder, FrameTexture)}
     *     (not null, default MEDIUM)
     */
    public void setQuality(Quality quality) {
        this.quality = Objects.requireNonNull(quality, "quality");
    }

    /**
     * Creates the texture for the surfaces, as described at the class.
     *
     * @param builder the builder (not null)
     * @return the texture, to be written in each frame (not null)
     */
    public FrameHistory createSurface(FrameGraphBuilder builder) {
        surface = builder.createHistory("Reflection surface",
                TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
        change = builder.createHistory("Reflection change", TextureDesc.screen(Format.RGBA16F));
        PreviousCamera previous = new PreviousCamera();
        FrameHistory surfaces = surface;
        FrameHistory changes = change;
        builder.addPass("Reflection settings").keep().execute(context -> update(context, previous,
                context.isHistoryValid(changes) && context.isHistoryValid(surfaces)));
        return surface;
    }

    /**
     * Adds a pass that combines {@link FrameKeys#SCENE_COLOR} with the reflections of the
     * previous frame. If rays look up what they hit in this picture, mirrors that are
     * visible in mirrors also have reflections.
     *
     * @param builder the builder, after {@link #createSurface(FrameGraphBuilder)} (not null)
     * @return the picture (not null)
     */
    public FrameTexture addEarlierReflections(FrameGraphBuilder builder) {
        FrameTexture velocity = motion.build(builder);
        FrameTexture result = builder.createTexture("Earlier reflections",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Earlier reflections").write(result).fullscreen(earlier)
                .texture("Color", builder.get(FrameKeys.SCENE_COLOR))
                .texture("AmbientSpecular", builder.get(FrameKeys.AMBIENT_SPECULAR))
                .texture("PreviousChange", change.previous())
                .texture("PreviousSurface", surface.previous())
                .texture("Velocity", velocity);
        return result;
    }

    /**
     * Adds the passes, and publishes the new {@link FrameKeys#SCENE_COLOR}.
     * Adds {@link FrameKeys#VELOCITY} if it doesn't exist yet.
     *
     * @param builder the builder (not null)
     * @param noisy the reflected light, as described at the class (not null)
     */
    public void build(FrameGraphBuilder builder, FrameTexture noisy) {
        FrameHistory average = builder.createHistory("Reflection average", TextureDesc.screen(Format.RGBA16F));
        FrameHistory length = builder.createHistory("Reflection length", TextureDesc.screen(Format.R16F));
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture velocity = motion.build(builder);
        builder.addPass("Reflection average").write(average.current()).write(length.current())
                .fullscreen(temporal)
                .texture("Signal", noisy)
                .texture("Surface", surface.current())
                .texture("PreviousSurface", surface.previous())
                .texture("PreviousSignal", average.previous())
                .texture("PreviousLength", length.previous())
                .texture("Velocity", velocity)
                .texture("Depth", depth)
                .param("Radius", quality == Quality.LOW ? 1 : 3);

        FrameTexture smooth = average.current();
        for (int i = 0; i < FILTER_PASSES; i++) {
            FrameTexture smoother = builder.createTexture("Reflection filter " + i, TextureDesc.screen(Format.RGBA16F));
            builder.addPass("Reflection filter " + i).write(smoother).fullscreen(filter)
                    .texture("Signal", smooth)
                    .texture("Length", length.current())
                    .texture("Surface", surface.current())
                    .param("Step", 1 << i);
            smooth = smoother;
        }

        FrameTexture result = builder.createTexture("Reflections", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Reflections").write(result).write(change.current()).fullscreen(mix)
                .texture("Color", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Reflection", smooth)
                .texture("Surface", surface.current())
                .texture("AmbientSpecular", builder.get(FrameKeys.AMBIENT_SPECULAR))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    /**
     * Frees what {@link #initialize(AssetManager)} created. Call it when the technique is
     * cleaned up.
     */
    public void cleanup() {
        motion.cleanup();
    }

    private void update(PassContext context, PreviousCamera previous, boolean historyValid) {
        Camera camera = context.getCamera();
        Camera original = context.getViewPort().getCamera();
        boolean valid = historyValid && previous.frame == context.getFrame() - 1;
        if (!valid) {
            previous.set(camera, original, context.getFrame());
        }
        temporal.setMatrix4("InverseViewProjection", camera.getViewProjectionMatrix().invert());
        temporal.setMatrix4("PreviousViewProjection", previous.viewProjection.clone());
        temporal.setMatrix4("PreviousInverseViewProjection", previous.viewProjection.invert());
        temporal.setVector3("PreviousLocation", previous.location.clone());
        temporal.setVector3("PreviousForward", previous.direction.clone());
        temporal.setBoolean("HistoryValid", valid);
        temporal.setVector2("JitterChange", previous.getJitterChange(camera, original));
        earlier.setFloat("DistanceShift", PreviousCamera.getDistanceShift(camera));
        earlier.setBoolean("HistoryValid", valid);
        earlier.setVector2("JitterChange", previous.getJitterChange(camera, original));
        previous.set(camera, original, context.getFrame());

        filter.setFloat("PixelSize", PreviousCamera.getPixelSize(camera));
        mix.setMatrix4("InverseViewProjection", camera.getViewProjectionMatrix().invert());
    }
}
