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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * Describes how far light gets below the surface of a material before it comes out again.
 * <p>
 * Red light gets much further in skin than blue light. This makes the edges of shadows red,
 * and lets ears glow red when the sun is behind them.
 * <p>
 * All lengths are in world units. The ready-made profiles are real sizes for worlds where one
 * unit is a meter. For other worlds, or to exaggerate the effect, use {@link #scale(float)}.
 */
public final class SubsurfaceProfile implements Savable {

    private Vector3f distance;
    private float maxThickness;

    /**
     * Creates a profile.
     *
     * @param red how far red light gets, in world units (at least 0). Most of the light comes out
     *     within three times this distance.
     * @param green how far green light gets
     * @param blue how far blue light gets
     * @param maxThickness the thickness of the object where the material has a translucency of 0,
     *     in world units. No light shines through there. With a translucency of 1, the object has
     *     no thickness. (greater than 0)
     */
    public SubsurfaceProfile(float red, float green, float blue, float maxThickness) {
        set(red, green, blue, maxThickness);
    }

    /**
     * For serialization only. Do not use.
     */
    protected SubsurfaceProfile() {
        this(0f, 0f, 0f, 1f);
    }

    /**
     * Returns a profile for human skin.
     *
     * @return a new instance
     */
    public static SubsurfaceProfile skin() {
        return new SubsurfaceProfile(0.00105f, 0.00039f, 0.00019f, 0.01f);
    }

    /**
     * Returns a profile for candles and similar objects.
     *
     * @return a new instance
     */
    public static SubsurfaceProfile wax() {
        return new SubsurfaceProfile(0.004f, 0.0025f, 0.0013f, 0.04f);
    }

    /**
     * Returns a profile for leaves and grass.
     *
     * @return a new instance
     */
    public static SubsurfaceProfile leaf() {
        return new SubsurfaceProfile(0.00015f, 0.0003f, 0.00005f, 0.002f);
    }

    /**
     * Returns a profile for white marble.
     *
     * @return a new instance
     */
    public static SubsurfaceProfile marble() {
        return new SubsurfaceProfile(0.0024f, 0.0016f, 0.0011f, 0.02f);
    }

    private void set(float red, float green, float blue, float maxThickness) {
        if (!isLength(red) || !isLength(green) || !isLength(blue)) {
            throw new IllegalArgumentException("distances must be at least 0: " + red + ", " + green + ", " + blue);
        }
        if (!isLength(maxThickness) || maxThickness == 0f) {
            throw new IllegalArgumentException("maxThickness must be greater than 0: " + maxThickness);
        }
        this.distance = new Vector3f(red, green, blue);
        this.maxThickness = maxThickness;
    }

    private static boolean isLength(float value) {
        return value >= 0f && value < Float.POSITIVE_INFINITY;
    }

    /**
     * Returns the same material at another size.
     *
     * @param factor what all lengths are multiplied with (greater than 0)
     * @return a new instance
     */
    public SubsurfaceProfile scale(float factor) {
        return new SubsurfaceProfile(distance.x * factor, distance.y * factor, distance.z * factor,
                maxThickness * factor);
    }

    /**
     * Returns how far light gets.
     *
     * @return a new vector with the distances for red, green and blue, in world units
     */
    public Vector3f getDistance() {
        return distance.clone();
    }

    /**
     * Returns the thickness that no light gets through.
     *
     * @return the thickness in world units
     */
    public float getMaxThickness() {
        return maxThickness;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(distance, "distance", null);
        oc.write(maxThickness, "maxThickness", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        Vector3f d = (Vector3f) ic.readSavable("distance", new Vector3f());
        set(d.x, d.y, d.z, ic.readFloat("maxThickness", 1f));
    }

    @Override
    public String toString() {
        return "SubsurfaceProfile[" + distance + ", " + maxThickness + "]";
    }
}
