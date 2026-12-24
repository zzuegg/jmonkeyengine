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

import com.jme3.light.Light;
import com.jme3.renderer.framegraph.technique.ClusteredLights;
import com.jme3.texture.Image.Format;

/**
 * The keys that the built-in techniques use to exchange their results.
 */
public final class FrameKeys {

    /**
     * The image of the scene. Linear HDR until tone mapping, display-ready after it.
     * What this key holds after the last slot is what ends up on the screen.
     */
    public static final FrameKey<FrameTexture> SCENE_COLOR = FrameKey.texture("SceneColor");
    /**
     * The depth buffer of the scene. Read it with Common/ShaderLib/Depth.glsllib, because
     * it can be {@link FrameGraph#setReversedDepth(boolean) reversed}. A technique that
     * publishes another depth texture has to fill it in the same way.
     */
    public static final FrameKey<FrameTexture> SCENE_DEPTH = FrameKey.texture("SceneDepth");
    /**
     * World space normals of the opaque scene. {@link Format#RG16F}, packed with
     * {@code GBuffer_packNormal} of {@code Common/ShaderLib/GBuffer.glsllib}. Holds
     * only {@link #GBUFFER_OBJECTS}.
     */
    public static final FrameKey<FrameTexture> NORMALS = FrameKey.texture("Normals");
    /**
     * Screen space motion since the previous frame, in texture coordinates:
     * where something is now, minus where it was, without jitter. Values above 1 mean that
     * it was not visible. Usually made with
     * {@link com.jme3.renderer.framegraph.technique.MotionVectors}.
     */
    public static final FrameKey<FrameTexture> VELOCITY = FrameKey.texture("Velocity");
    /**
     * A copy of the scene without transparent objects, with mip maps. Transparent objects
     * read it to refract what is behind them. Slightly larger than the screen, see
     * {@code Common/ShaderLib/OpaqueScene.glsllib}. Made with
     * {@link com.jme3.renderer.framegraph.technique.OpaqueScene}, only when it is needed.
     */
    public static final FrameKey<FrameTexture> OPAQUE_COLOR = FrameKey.texture("OpaqueColor");
    /**
     * The distance of the scene without transparent objects from the camera, along the
     * view direction and in world units, in the red channel. Made together with
     * {@link #OPAQUE_COLOR}.
     */
    public static final FrameKey<FrameTexture> OPAQUE_DEPTH = FrameKey.texture("OpaqueDepth");
    /**
     * What the tone mapping multiplies the scene with. A single pixel, with the factor in
     * the red channel and its base 2 logarithm in the green one. {@link #SCENE_COLOR} does
     * not contain it.
     */
    public static final FrameKey<FrameTexture> EXPOSURE = FrameKey.texture("Exposure");
    /**
     * Ambient occlusion in the red channel, at the resolution of the scene. 1 means not
     * occluded.
     */
    public static final FrameKey<FrameTexture> AMBIENT_OCCLUSION = FrameKey.texture("AmbientOcclusion");
    /**
     * World space directions from which most of the light of the environment can reach
     * the opaque scene. Packed like {@link #NORMALS}. Only published by techniques for
     * ambient occlusion, and only if that is turned on.
     */
    public static final FrameKey<FrameTexture> BENT_NORMALS = FrameKey.texture("BentNormals");

    /**
     * The color of the surfaces, and in alpha how much light of the environment
     * reaches them. {@link Format#RGBA8}. All parts of the G-buffer are written and
     * read with {@code Common/ShaderLib/GBuffer.glsllib}.
     */
    public static final FrameKey<FrameTexture> GBUFFER_COLOR = FrameKey.texture("GBufferColor");
    /**
     * Metallic, roughness, reflectance and shading model. {@link Format#RGBA8}.
     */
    public static final FrameKey<FrameTexture> GBUFFER_MATERIAL = FrameKey.texture("GBufferMaterial");
    /**
     * Light that does not depend on the lights of the scene, from glowing surfaces
     * and light maps. {@link Format#RGB111110F}. Where the shading model is the one of
     * the Lighting material, it is the specular color instead, which is no light.
     */
    public static final FrameKey<FrameTexture> GBUFFER_EMISSIVE = FrameKey.texture("GBufferEmissive");
    /**
     * Tells which objects are in the G-buffer. A lighting technique that uses the
     * G-buffer draws the others with their own materials.
     */
    public static final FrameKey<GBufferObjects> GBUFFER_OBJECTS =
            FrameKey.of("GBufferObjects", GBufferObjects.class);
    /**
     * The part of {@link #SCENE_COLOR} that surfaces reflect from light probes, for
     * techniques that replace it with better reflections. {@link Format#RGBA16F},
     * with the distance from the camera plane in alpha. All channels are 0 where
     * the lighting did not use the G-buffer. If the distance differs from
     * {@link #SCENE_DEPTH}, another object covers the pixel.
     * <p>
     * Lighting techniques publish it only if a technique
     * {@link RenderTechnique.Requirements#needs(FrameKey) needs} it.
     */
    public static final FrameKey<FrameTexture> AMBIENT_SPECULAR = FrameKey.texture("AmbientSpecular");
    /**
     * How light spreads below the surface of materials such as skin. Published before
     * {@link RenderSlots#SHADOWS} by a technique for subsurface scattering, which asks
     * the lighting for {@link #SUBSURFACE_LIGHT} this way.
     */
    public static final FrameKey<SubsurfaceProfiles> SUBSURFACE_PROFILES =
            FrameKey.of("SubsurfaceProfiles", SubsurfaceProfiles.class);
    /**
     * The diffuse light on surfaces with subsurface scattering, without the color of the
     * surface. It is missing in {@link #SCENE_COLOR}. {@link Format#RGBA16F}, with the
     * distance from the camera plane in alpha, which is 0 for all other surfaces. If the
     * distance differs from {@link #SCENE_DEPTH}, another object covers the pixel.
     */
    public static final FrameKey<FrameTexture> SUBSURFACE_LIGHT = FrameKey.texture("SubsurfaceLight");
    /**
     * How much of the light of up to four lights reaches the surfaces, one light per
     * channel. 1 means fully lit. {@link #SHADOW_LIGHTS} names the lights.
     */
    public static final FrameKey<FrameTexture> SHADOW_MASK = FrameKey.texture("ShadowMask");
    /**
     * The lights of the channels of {@link #SHADOW_MASK}, in order.
     */
    public static final FrameKey<Light[]> SHADOW_LIGHTS = FrameKey.of("ShadowLights", Light[].class);
    /**
     * How much of the light of the sun gets through the clouds, for everything that the
     * sun shines on.
     */
    public static final FrameKey<SunLightMap> SUN_LIGHT_MAP = FrameKey.of("SunLightMap", SunLightMap.class);

    /**
     * Point and spot lights for objects that are drawn with their own materials. A
     * technique that draws lit objects should do so through
     * {@link ClusteredLights#render}, if a lighting technique has published this.
     */
    public static final FrameKey<ClusteredLights> CLUSTERED_LIGHTS =
            FrameKey.of("ClusteredLights", ClusteredLights.class);

    /**
     * Light that bounces between surfaces. Replaces the diffuse light of light probes where
     * it is known.
     */
    public static final FrameKey<IlluminationGrid> GLOBAL_ILLUMINATION =
            FrameKey.of("GlobalIllumination", IlluminationGrid.class);

    /**
     * Light that surfaces in the image reflect onto the opaque scene, at the resolution of the
     * scene. {@link Format#RGBA16F}. The colors are the light, which only has to be multiplied
     * with the diffuse color. Alpha is the part of the surroundings that these surfaces leave
     * visible. Lighting that reads this multiplies the light of its surroundings with alpha,
     * whether that comes from light probes or from {@link #GLOBAL_ILLUMINATION}, and adds the
     * colors.
     */
    public static final FrameKey<FrameTexture> INDIRECT_LIGHT = FrameKey.texture("IndirectLight");

    /**
     * The shadow maps of the sun, for what {@link #SHADOW_MASK} does not cover.
     */
    public static final FrameKey<SunShadows> SUN_SHADOWS = FrameKey.of("SunShadows", SunShadows.class);
    /**
     * Fog and the light in it, for what is drawn after the opaque scene.
     */
    public static final FrameKey<FogGrid> FOG_GRID = FrameKey.of("FogGrid", FogGrid.class);

    /**
     * How much of the light of all point, spot and area lights together reaches the surfaces, from
     * 0 to 1, except for {@link #SHADOW_LIGHTS}. The colors are for diffuse light, because lights
     * with different colors leave colored shadows. Alpha is for reflections of the lights.
     */
    public static final FrameKey<FrameTexture> LAMP_VISIBILITY = FrameKey.texture("LampVisibility");
    /**
     * The shadow maps of point and spot lights.
     */
    public static final FrameKey<LampShadowMaps> LAMP_SHADOWS =
            FrameKey.of("LampShadows", LampShadowMaps.class);
    /**
     * The light probes of the scene, for lighting that chooses them for each pixel. See
     * {@link ReflectionProbes}.
     */
    public static final FrameKey<ReflectionProbes> LOCAL_REFLECTIONS =
            FrameKey.of("LocalReflections", ReflectionProbes.class);

    private FrameKeys() {
    }
}
