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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.AmbientLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.shader.VarType;
import java.io.IOException;
import java.util.List;

/**
 * What the techniques for fog have in common: where the fog is, and how it scatters light.
 * With the same settings, {@link HeightFog} and {@link VolumetricLight} look the same where
 * both can show the light.
 */
public abstract class FogTechnique extends RenderTechnique {

    /** The last slice is about 90 times as deep as the first one. */
    private static final float GROWTH = 4.5f;

    private final ColorRGBA color = new ColorRGBA(ColorRGBA.White);
    private float density = 0.01f;
    private float heightDensity;
    private float groundHeight;
    private float falloff = 5f;
    private float anisotropy = 0.5f;
    private float distance = 100f;
    private float seaLevel = Float.NEGATIVE_INFINITY;
    private final Vector3f[] ambient = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private final Vector4f fog = new Vector4f();
    private final Vector3f heightFog = new Vector3f();

    /**
     * Only the techniques of this package are fog.
     */
    FogTechnique() {
    }

    /**
     * Returns the color of the fog.
     *
     * @return the part of the light that it scatters (a new color)
     */
    public ColorRGBA getColor() {
        return color.clone();
    }

    /**
     * Sets how much of the light that hits the fog is scattered, for each color. The rest is
     * lost.
     *
     * @param color the color, from 0 to 1. Alpha is ignored. (not null, unaffected, default
     *     white)
     */
    public void setColor(ColorRGBA color) {
        this.color.set(color);
    }

    public float getDensity() {
        return density;
    }

    /**
     * Sets how thick the fog is that is everywhere. The light of an object gets down to 37% on
     * a way of 1 / density world units.
     *
     * @param density the density, or 0 for none (not negative, default 0.01)
     */
    public void setDensity(float density) {
        this.density = requireNotNegative(density, "density");
    }

    /**
     * Adds fog that lies on the ground. It gets thinner with the height above it, and stays
     * the same below it.
     *
     * @param density the density at the ground, or 0 for none (not negative, default 0)
     * @param groundHeight the Y coordinate of the ground in the world (default 0)
     * @param falloff the height above the ground at which 37% of the density are left, in
     *     world units (greater than 0, default 5)
     */
    public void setHeightFog(float density, float groundHeight, float falloff) {
        requireNotNegative(density, "density");
        if (!(falloff > 0f)) {
            throw new IllegalArgumentException("falloff must be greater than 0: " + falloff);
        }
        if (Float.isNaN(groundHeight) || Float.isInfinite(groundHeight)) {
            throw new IllegalArgumentException("groundHeight must be a number: " + groundHeight);
        }
        this.heightDensity = density;
        this.groundHeight = groundHeight;
        this.falloff = falloff;
    }

    public float getHeightFogDensity() {
        return heightDensity;
    }

    public float getHeightFogGround() {
        return groundHeight;
    }

    public float getHeightFogFalloff() {
        return falloff;
    }

    public float getAnisotropy() {
        return anisotropy;
    }

    /**
     * Sets in which direction the fog scatters light. With values above 0, fog is brighter
     * when looking towards a light, as in reality.
     *
     * @param anisotropy from -0.95 for back where it came from, over 0 for all directions, to
     *     0.95 for straight ahead (default 0.5)
     */
    public void setAnisotropy(float anisotropy) {
        if (!(anisotropy >= -0.95f && anisotropy <= 0.95f)) {
            throw new IllegalArgumentException("anisotropy must be between -0.95 and 0.95: " + anisotropy);
        }
        this.anisotropy = anisotropy;
    }

    public float getDistance() {
        return distance;
    }

    /**
     * Sets how far from the camera the fog ends. A larger distance leaves less detail for what
     * is close. With a parallel projection, this is the size of a space around the camera
     * instead.
     *
     * @param distance the distance along the view direction in world units (greater than 0,
     *     default 100)
     */
    public void setDistance(float distance) {
        if (!(distance > 0f) || Float.isInfinite(distance)) {
            throw new IllegalArgumentException("distance must be greater than 0: " + distance);
        }
        this.distance = distance;
    }

    public float getSeaLevel() {
        return seaLevel;
    }

    /**
     * Sets the height of the surface of the water, if there is water that shades the view on
     * its own while the camera is in it. There is no fog then.
     *
     * @param height the Y coordinate in the world, or negative infinity for no water (default)
     */
    public void setSeaLevel(float height) {
        if (Float.isNaN(height) || height == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("The height must be a number: " + height);
        }
        this.seaLevel = height;
    }

    private static float requireNotNegative(float value, String name) {
        if (!(value >= 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
        return value;
    }

    final boolean isUnderWater(Vector3f location) {
        return location.y < seaLevel;
    }

    /** Sets the parameters Fog and HeightFog. */
    final void updateFog(Material material, boolean underWater) {
        material.setVector4("Fog", fog.set(color.r, color.g, color.b, underWater ? 0f : density));
        material.setVector3("HeightFog",
                heightFog.set(underWater ? 0f : heightDensity, groundHeight, 1f / falloff));
    }

    /** Returns the distance from a camera with parallel projection at which the fog starts. */
    final float getStart(Camera camera) {
        // The camera can be anywhere, often in the middle of the scene.
        return Math.min(Math.max(camera.getFrustumNear(), -0.5f * distance), camera.getFrustumFar() - 1e-3f);
    }

    /**
     * Finds out where a grid of cells in front of the camera is.
     *
     * @param mapping gets the second value of the data for FogGrid.glsllib
     * @param viewScaleOffset gets what turns positions in the view into view space positions at a
     *     distance of 1
     */
    final void updateMapping(Camera camera, Vector4f mapping, Vector4f viewScaleOffset) {
        Matrix4f projection = camera.getProjectionMatrix();
        float far = camera.getFrustumFar();
        if (camera.isParallelProjection()) {
            viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (-1f - projection.m03) / projection.m00, (-1f - projection.m13) / projection.m11);
            float start = getStart(camera);
            mapping.set(1f / (Math.min(far, start + distance) - start), start, 0f, 1f);
        } else {
            viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (projection.m02 - 1f) / projection.m00, (projection.m12 - 1f) / projection.m11);
            mapping.set((float) Math.expm1(GROWTH) / Math.min(distance, far), 1f / GROWTH, 0f, 0f);
        }
    }

    /**
     * Adds up the light that comes from everywhere, as it is at the camera. Like in
     * PBRLighting, ambient light changes the brightness of light probes. Where no probe
     * reaches, it is the light itself. Sets the parameters Ambient
     * and Anisotropy.
     */
    final void updateAmbient(Material material, List<Light> lights, Vector3f location) {
        for (Vector3f value : ambient) {
            value.set(0f, 0f, 0f);
        }
        ColorRGBA ambientColor = new ColorRGBA(0f, 0f, 0f, 1f);
        boolean hasAmbient = false;
        float weights = 0f;
        for (Light light : lights) {
            if (light instanceof AmbientLight) {
                hasAmbient = true;
                ambientColor.addLocal(light.getColor());
            } else if (light instanceof LightProbe && ((LightProbe) light).isReady()) {
                weights += getWeight((LightProbe) light, location);
            }
        }
        Vector3f brightness = hasAmbient ? new Vector3f(ambientColor.r, ambientColor.g, ambientColor.b)
                : new Vector3f(1f, 1f, 1f);
        if (hasAmbient) {
            ambient[0].addLocal(brightness.mult(Math.max(1f - weights, 0f)));
        }
        for (Light light : lights) {
            if (light instanceof LightProbe && ((LightProbe) light).isReady()) {
                Vector3f weight = brightness.mult(getWeight((LightProbe) light, location) / Math.max(weights, 1f));
                Vector3f[] sh = ((LightProbe) light).getShCoeffs();
                ambient[0].addLocal(sh[0].mult(weight));
                // These are for the light on a surface, which is smoother than the light itself.
                weight.multLocal(1.5f);
                ambient[1].addLocal(sh[3].mult(weight));
                ambient[2].addLocal(sh[1].mult(weight));
                ambient[3].addLocal(sh[2].mult(weight));
            }
        }
        material.setFloat("Anisotropy", anisotropy);
        material.setParam("Ambient", VarType.Vector3Array, ambient);
    }

    /** Fades a probe out at the edge of its area. */
    private static float getWeight(LightProbe probe, Vector3f position) {
        Vector3f fromProbe = position.subtract(probe.getPosition());
        float outwards;
        if (probe.getAreaType() == LightProbe.AreaType.OrientedBox) {
            // The axes of the box are in the columns, with its size below.
            Matrix4f area = probe.getUniformMatrix();
            outwards = 0f;
            for (int i = 0; i < 3; i++) {
                float along = fromProbe.x * area.get(0, i) + fromProbe.y * area.get(1, i)
                        + fromProbe.z * area.get(2, i);
                outwards = Math.max(outwards, Math.abs(along / area.get(3, i)));
            }
        } else {
            outwards = fromProbe.length() / probe.getArea().getRadius();
        }
        return FastMath.clamp(5f * (1f - outwards), 0f, 1f);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(color, "color", null);
        oc.write(density, "density", 0.01f);
        oc.write(heightDensity, "heightDensity", 0f);
        oc.write(groundHeight, "groundHeight", 0f);
        oc.write(falloff, "falloff", 5f);
        oc.write(anisotropy, "anisotropy", 0.5f);
        oc.write(distance, "distance", 100f);
        oc.write(seaLevel, "seaLevel", Float.NEGATIVE_INFINITY);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        color.set((ColorRGBA) ic.readSavable("color", ColorRGBA.White));
        density = ic.readFloat("density", 0.01f);
        heightDensity = ic.readFloat("heightDensity", 0f);
        groundHeight = ic.readFloat("groundHeight", 0f);
        falloff = ic.readFloat("falloff", 5f);
        anisotropy = ic.readFloat("anisotropy", 0.5f);
        distance = ic.readFloat("distance", 100f);
        seaLevel = ic.readFloat("seaLevel", Float.NEGATIVE_INFINITY);
    }
}
