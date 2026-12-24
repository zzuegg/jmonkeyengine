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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.framegraph.SunLightMap;
import java.util.Arrays;

/**
 * The shadow of the clouds around a camera, as a map in the base of the clouds.
 *
 * <p>The wind moves clouds without changing them, and so it moves the map. It
 * only has to be rendered again when the camera gets far from its center, when
 * the sun moves, or when the clouds change.</p>
 */
final class CloudShadow {

    static final int SIZE = 1024;
    /** Width of the map in kilometers. */
    private static final double WIDTH = 32.0;
    /** The center moves in such steps, a multiple of the size of a texel. */
    private static final double STEP = WIDTH / 16.0;
    /** The lowest sun has shadows of about this many times the height of the clouds. */
    private static final float MIN_SUN_HEIGHT = 0.1f;
    /**
     * How far the sun moves before the map is rendered again, in kilometers per
     * kilometer of height. The map moves with the sun all the time, so only the
     * outline of the clouds is late.
     */
    private static final float SUN_TOLERANCE = 0.004f;
    /** Size of a pixel relative to its distance, with some reserve. */
    private static final float PIXEL_SIZE = 0.002f;

    private final Material material;
    private final Vector4f[] data = new Vector4f[SunLightMap.DATA_LENGTH];
    private final Vector3f slope = new Vector3f();
    private final Vector3f renderedSlope = new Vector3f(Float.NaN, 0f, 0f);
    private double centerX;
    private double centerZ;
    /** The shape of the clouds in the map. */
    private float[] renderedShape;

    CloudShadow(AssetManager assetManager) {
        material = new Material(assetManager, "Common/MatDefs/Atmosphere/CloudShadow.j3md");
        for (int i = 0; i < data.length; i++) {
            data[i] = new Vector4f();
        }
    }

    /** Returns the material that renders the map. */
    Material getMaterial() {
        return material;
    }

    /** Returns the values that place the map in the world, see SunLightMap.glsllib. */
    Vector4f[] getData() {
        return data;
    }

    /**
     * Places the map for a frame.
     *
     * @param location the location of the camera (not null, unaffected)
     */
    void update(Atmosphere atmosphere, CloudParameters clouds, Vector3f location) {
        atmosphere.getLightDirection(slope);
        slope.divideLocal(Math.max(slope.y, MIN_SUN_HEIGHT));
        slope.y = 1f;

        double units = atmosphere.getUnitsPerKilometer();
        double altitude = atmosphere.toAltitude(location.y);
        double toBase = clouds.getBaseAltitude() - altitude;
        // Where the light to the camera passes through the base, in the space of the noise
        double x = location.x / units - clouds.getDriftX() + slope.x * toBase;
        double z = location.z / units - clouds.getDriftZ() + slope.z * toBase;
        // The map is for the ground below the camera, which can be far away.
        double groundX = x + slope.x * altitude;
        double groundZ = z + slope.z * altitude;
        if (Math.abs(groundX - centerX) > 0.75 * STEP || Math.abs(groundZ - centerZ) > 0.75 * STEP) {
            centerX = Math.rint(groundX / STEP) * STEP;
            centerZ = Math.rint(groundZ / STEP) * STEP;
            invalidate();
        }

        float scale = (float) (1.0 / (units * WIDTH));
        data[0].set(scale, -slope.x * scale, 0f, (float) ((x - centerX) / WIDTH + 0.5));
        data[1].set(0f, -slope.z * scale, scale, (float) ((z - centerZ) / WIDTH + 0.5));
        data[2].set((float) (1.0 / (units * clouds.getThickness())),
                (float) (-toBase / clouds.getThickness()), PIXEL_SIZE * SIZE * scale, 0f);
    }

    /** Tells whether the map has to be rendered. */
    boolean isOutdated(CloudParameters clouds) {
        return !Arrays.equals(clouds.getShape(), renderedShape)
                || !(slope.distance(renderedSlope) < SUN_TOLERANCE);
    }

    /** Has the map rendered again, for example because its texture is new. */
    void invalidate() {
        renderedSlope.x = Float.NaN;
    }

    /** Prepares the material. After that, the map counts as rendered. */
    void prepare(CloudNoise noise, CloudParameters clouds) {
        noise.applyTo(material, clouds, centerX, centerZ);
        material.setVector3("SunSlope", slope.clone());
        material.setFloat("MapWidth", (float) WIDTH);
        renderedSlope.set(slope);
        renderedShape = clouds.getShape();
    }
}
