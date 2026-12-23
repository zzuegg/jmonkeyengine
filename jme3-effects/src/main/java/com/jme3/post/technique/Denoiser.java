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
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.texture.Image.Format;

/**
 * Turns a few random samples per pixel into a smooth picture, for techniques such as
 * shadows or ambient occlusion. It averages up to four values between 0 and 1 at each
 * surface point over the last frames, and then smooths what still varies along the
 * surface. Where the values change, for example behind a moving shadow, it starts again
 * instead of leaving a trail.
 * <p>
 * The values should have another random offset in each frame, evenly spread among
 * neighboring pixels and frames. A technique uses it like this:
 * <pre>
 * // in initialize()
 * denoiser.initialize(assetManager);
 *
 * // in build()
 * FrameHistory surface = denoiser.createSurface(builder);
 * builder.addPass("Rays").write(noisy).write(surface.current())...
 * FrameTexture smooth = denoiser.build(builder, noisy, surface);
 * </pre>
 * The pass that creates the values also has to write the surface: the distance from the
 * camera plane in the red channel, or 0 where there is nothing to smooth, and the normal
 * in green and blue, packed with {@code GBuffer_packNormal}. The normals of the flat
 * triangles are best, since those of normal maps keep neighbors from helping each other.
 */
public final class Denoiser {

    private static final int FILTER_PASSES = 4;

    private final String name;
    private final int maxFrames;
    private final boolean hasLargeValues;
    private final MotionVectors motion = new MotionVectors();
    private Material temporal;
    private Material filter;

    /**
     * Creates a denoiser.
     *
     * @param name the beginning of the names of its passes and textures, unique within the
     *     technique (not null)
     * @param maxFrames how many frames are averaged at most. More have less noise, but take
     *     longer to follow slow changes. (at least 1)
     */
    public Denoiser(String name, int maxFrames) {
        this(name, maxFrames, false);
    }

    /**
     * Creates a denoiser for values that may be larger than 1. Only their average has to be
     * between 0 and 1. This happens if few samples stand for many, and count more to make up
     * for that.
     *
     * @param name the beginning of the names of its passes and textures, unique within the
     *     technique (not null)
     * @param maxFrames how many frames are averaged at most (at least 1)
     * @param hasLargeValues true if values can be larger than 1. This needs more memory.
     */
    public Denoiser(String name, int maxFrames, boolean hasLargeValues) {
        if (maxFrames < 1) {
            throw new IllegalArgumentException("maxFrames must be at least 1: " + maxFrames);
        }
        this.name = name;
        this.maxFrames = maxFrames;
        this.hasLargeValues = hasLargeValues;
    }

    /**
     * Loads the shaders. Call it when the technique is initialized.
     *
     * @param assetManager the asset manager (not null)
     */
    public void initialize(AssetManager assetManager) {
        motion.initialize(assetManager);
        temporal = new Material(assetManager, "Common/MatDefs/Denoise/Temporal.j3md");
        temporal.setFloat("MaxLength", maxFrames - 1);
        filter = new Material(assetManager, "Common/MatDefs/Denoise/Filter.j3md");
    }

    /**
     * Creates the texture for the surfaces, as described at the class.
     *
     * @param builder the builder (not null)
     * @return the texture, to be written in each frame (not null)
     */
    public FrameHistory createSurface(FrameGraphBuilder builder) {
        return builder.createHistory(name + " surface", TextureDesc.screen(Format.RGBA16F));
    }

    /**
     * Adds the passes. Needs {@link FrameKeys#SCENE_DEPTH}. Adds
     * {@link FrameKeys#VELOCITY} if it doesn't exist yet.
     *
     * @param builder the builder (not null)
     * @param noisy the values to smooth (not null)
     * @param surface the result of {@link #createSurface(FrameGraphBuilder)} (not null)
     * @return the smooth values (not null)
     */
    public FrameTexture build(FrameGraphBuilder builder, FrameTexture noisy, FrameHistory surface) {
        Format format = hasLargeValues ? Format.RGBA16F : Format.RGBA8;
        FrameHistory average = builder.createHistory(name + " average", TextureDesc.screen(Format.RGBA16F));
        FrameHistory length = builder.createHistory(name + " length", TextureDesc.screen(hasLargeValues ? Format.RG16F : Format.R16F));
        FrameHistory recent = builder.createHistory(name + " recent", TextureDesc.screen(format));
        PreviousCamera previous = new PreviousCamera();
        builder.addPass(name + " settings").keep().execute(context -> update(context, previous,
                context.isHistoryValid(average) && context.isHistoryValid(surface)));

        FrameTexture velocity = motion.build(builder);
        builder.addPass(name + " average").write(average.current()).write(length.current())
                .write(recent.current())
                .fullscreen(temporal)
                .texture("Signal", noisy)
                .texture("Surface", surface.current())
                .texture("PreviousSurface", surface.previous())
                .texture("PreviousSignal", average.previous())
                .texture("PreviousLength", length.previous())
                .texture("PreviousRecent", recent.previous())
                .texture("Velocity", velocity)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH));

        FrameTexture result = average.current();
        for (int i = 0; i < FILTER_PASSES; i++) {
            FrameTexture smoother = builder.createTexture(name + " filter " + i, TextureDesc.screen(format));
            builder.addPass(name + " filter " + i).write(smoother).fullscreen(filter)
                    .texture("Signal", result)
                    .texture("Length", length.current())
                    .texture("Surface", surface.current())
                    .param("Step", 1 << i);
            result = smoother;
        }
        return result;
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
        temporal.setVector3("PreviousLocation", previous.location.clone());
        temporal.setVector3("PreviousForward", previous.direction.clone());
        temporal.setBoolean("HistoryValid", valid);
        temporal.setVector2("JitterChange", previous.getJitterChange(camera, original));
        previous.set(camera, original, context.getFrame());

        filter.setFloat("PixelSize", PreviousCamera.getPixelSize(camera));
    }
}
