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
package com.jme3.renderer.framegraph;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The slots every new {@link FrameGraph} starts with, in the order they run.
 */
public final class RenderSlots {

    /**
     * Fills depth, normals and other surface data before lighting. Lighting
     * techniques that need such data add their own passes here.
     */
    public static final RenderSlot GEOMETRY = new RenderSlot("Geometry");
    /**
     * Changes surface data before lighting, for example to project decals.
     */
    public static final RenderSlot DECALS = new RenderSlot("Decals");
    /**
     * Renders shadow maps.
     */
    public static final RenderSlot SHADOWS = new RenderSlot("Shadows");
    /**
     * Publishes {@link FrameKeys#AMBIENT_OCCLUSION}.
     */
    public static final RenderSlot AMBIENT_OCCLUSION = new RenderSlot("AmbientOcclusion");
    /**
     * Publishes {@link FrameKeys#GLOBAL_ILLUMINATION}, light that bounces between surfaces.
     */
    public static final RenderSlot GLOBAL_ILLUMINATION = new RenderSlot("GlobalIllumination");
    /**
     * Publishes {@link FrameKeys#LOCAL_REFLECTIONS}, what light probes see in their rooms.
     */
    public static final RenderSlot LOCAL_REFLECTIONS = new RenderSlot("LocalReflections");
    /**
     * Renders the opaque scene, and publishes
     * {@link FrameKeys#SCENE_COLOR} and {@link FrameKeys#SCENE_DEPTH}.
     */
    public static final RenderSlot LIGHTING = new RenderSlot("Lighting");
    /**
     * Spreads light below the surface of skin, wax and similar materials.
     */
    public static final RenderSlot SUBSURFACE_SCATTERING = new RenderSlot("SubsurfaceScattering");
    /**
     * Fills the pixels where no object was drawn.
     */
    public static final RenderSlot SKY = new RenderSlot("Sky");
    /**
     * Adds reflections to the lit opaque scene.
     */
    public static final RenderSlot REFLECTIONS = new RenderSlot("Reflections");
    /**
     * Applies the air between the camera and the opaque scene.
     */
    public static final RenderSlot ATMOSPHERE = new RenderSlot("Atmosphere");
    /**
     * Renders clouds.
     */
    public static final RenderSlot CLOUDS = new RenderSlot("Clouds");
    /**
     * Renders water, which can refract the opaque scene.
     */
    public static final RenderSlot WATER = new RenderSlot("Water");
    /**
     * Renders transparent objects over the opaque scene.
     */
    public static final RenderSlot TRANSPARENCY = new RenderSlot("Transparency");
    /**
     * Renders particle systems that do not use the transparent bucket.
     */
    public static final RenderSlot PARTICLES = new RenderSlot("Particles");
    /**
     * Adds volumetric light and fog.
     */
    public static final RenderSlot VOLUMETRICS = new RenderSlot("Volumetrics");
    /**
     * Effects on the HDR image before anti-aliasing. What they add should follow the
     * jitter of the camera.
     */
    public static final RenderSlot EFFECTS = new RenderSlot("Effects");
    /**
     * Anti-aliasing and upscaling.
     */
    public static final RenderSlot ANTI_ALIASING = new RenderSlot("AntiAliasing");
    /**
     * Blurs what is not in focus. Comes after anti-aliasing, so that small highlights do
     * not flicker as large disks. The image can then be larger than the depth buffer.
     */
    public static final RenderSlot DEPTH_OF_FIELD = new RenderSlot("DepthOfField");
    /**
     * Blurs what moves while the shutter of the camera is open. The image can be larger
     * than the depth buffer, like in {@link #DEPTH_OF_FIELD}.
     */
    public static final RenderSlot MOTION_BLUR = new RenderSlot("MotionBlur");
    /**
     * Measures how bright the scene is, and publishes {@link FrameKeys#EXPOSURE}.
     */
    public static final RenderSlot EXPOSURE = new RenderSlot("Exposure");
    /**
     * Glow around bright areas.
     */
    public static final RenderSlot BLOOM = new RenderSlot("Bloom");
    /**
     * Reflections of bright lights inside the lens. Adds to the HDR image.
     */
    public static final RenderSlot LENS_FLARES = new RenderSlot("LensFlares");
    /**
     * Changes the colors of the HDR image. {@link FrameKeys#EXPOSURE} is not applied yet.
     */
    public static final RenderSlot COLOR_GRADING = new RenderSlot("ColorGrading");
    /**
     * Converts the HDR image to the range of the display.
     */
    public static final RenderSlot TONE_MAPPING = new RenderSlot("ToneMapping");
    /**
     * Makes details of the display-ready image clearer, for example after upscaling.
     */
    public static final RenderSlot SHARPENING = new RenderSlot("Sharpening");
    /**
     * Effects on the display-ready image, such as color lookup tables.
     */
    public static final RenderSlot FINISHING = new RenderSlot("Finishing");
    /**
     * What lens and film do to the display-ready image, such as dark corners, color fringes
     * and grain. Comes last, so that nothing smooths or sharpens the grain.
     */
    public static final RenderSlot LENS_EFFECTS = new RenderSlot("LensEffects");

    static final List<RenderSlot> STANDARD = Collections.unmodifiableList(Arrays.asList(
            GEOMETRY, DECALS, SHADOWS, AMBIENT_OCCLUSION, GLOBAL_ILLUMINATION, LOCAL_REFLECTIONS, LIGHTING,
            SUBSURFACE_SCATTERING, SKY, REFLECTIONS, ATMOSPHERE, CLOUDS, WATER, TRANSPARENCY,
            PARTICLES, VOLUMETRICS, EFFECTS, ANTI_ALIASING, DEPTH_OF_FIELD, MOTION_BLUR,
            EXPOSURE, BLOOM, LENS_FLARES, COLOR_GRADING,
            TONE_MAPPING, SHARPENING, FINISHING, LENS_EFFECTS));

    private RenderSlots() {
    }
}
