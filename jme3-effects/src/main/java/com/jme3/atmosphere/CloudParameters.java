/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector2f;
import java.io.IOException;

/**
 * Describes a layer of clouds. The defaults make scattered cumulus clouds. All
 * values may change at any time, for example to let the weather turn.
 */
public class CloudParameters implements Savable, Cloneable {

    private float coverage = 0.5f;
    private float development = 0.6f;
    private float density = 60f;
    private float detail = 0.45f;
    private float baseAltitude = 1.5f;
    private float thickness = 3f;
    private float scale = 1f;
    private Vector2f wind = new Vector2f(8f, 3f);
    /** How far the wind has moved the clouds, in kilometers. */
    private double driftX;
    private double driftZ;
    /** The time for which the drift was calculated, in seconds. */
    private double time;

    /**
     * Creates the clouds of a fair day.
     */
    public CloudParameters() {
    }

    /**
     * Returns the share of the sky that is cloudy, roughly.
     *
     * @return the value (between 0 for a clear sky and 1 for a closed one)
     */
    public float getCoverage() {
        return coverage;
    }

    /**
     * Sets the share of the sky that is cloudy, roughly.
     *
     * @param value the desired value (between 0 for a clear sky and 1 for a closed one, default=0.5)
     */
    public void setCoverage(float value) {
        checkRange(value, 1f, "Coverage");
        this.coverage = value;
    }

    /**
     * Returns how tall the clouds grow.
     *
     * @return the value (between 0 for a flat layer and 1 for towers that reach the top of the layer)
     */
    public float getDevelopment() {
        return development;
    }

    /**
     * Sets how tall the clouds grow.
     *
     * @param value the desired value (between 0 for a flat layer and 1 for towers that reach the top of the layer, default=0.6)
     */
    public void setDevelopment(float value) {
        checkRange(value, 1f, "Development");
        this.development = value;
    }

    /**
     * Returns how much light the densest parts of the clouds take away.
     *
     * @return the value (per kilometer, not negative)
     */
    public float getDensity() {
        return density;
    }

    /**
     * Sets how much light the densest parts of the clouds take away.
     *
     * @param value the desired value (per kilometer, not negative, default=60)
     */
    public void setDensity(float value) {
        checkRange(value, Float.MAX_VALUE, "Density");
        this.density = value;
    }

    /**
     * Returns how strongly fine detail erodes the edges of the clouds.
     *
     * @return the value (between 0 and 1)
     */
    public float getDetail() {
        return detail;
    }

    /**
     * Sets how strongly fine detail erodes the edges of the clouds.
     *
     * @param value the desired value (between 0 and 1, default=0.45)
     */
    public void setDetail(float value) {
        checkRange(value, 1f, "Detail");
        this.detail = value;
    }

    /**
     * Returns the altitude at which the clouds begin.
     *
     * @return the value (in kilometers, not negative)
     */
    public float getBaseAltitude() {
        return baseAltitude;
    }

    /**
     * Sets the altitude at which the clouds begin.
     *
     * @param value the desired value (in kilometers, not negative, default=1.5)
     */
    public void setBaseAltitude(float value) {
        checkRange(value, Float.MAX_VALUE, "BaseAltitude");
        this.baseAltitude = value;
    }

    /**
     * Returns the height of the layer that may contain clouds.
     *
     * @return the value (in kilometers, positive)
     */
    public float getThickness() {
        return thickness;
    }

    /**
     * Sets the height of the layer that may contain clouds.
     *
     * @param value the desired value (in kilometers, positive, default=3)
     */
    public void setThickness(float value) {
        checkPositive(value, "Thickness");
        this.thickness = value;
    }

    /**
     * Returns the size of the clouds, as a multiple of natural clouds.
     *
     * @return the value (positive)
     */
    public float getScale() {
        return scale;
    }

    /**
     * Sets the size of the clouds, as a multiple of natural clouds.
     *
     * @param value the desired value (positive, default=1)
     */
    public void setScale(float value) {
        checkPositive(value, "Scale");
        this.scale = value;
    }

    /**
     * Returns the speed of the clouds.
     *
     * @param store storage for the result, or null for a new vector
     * @return the velocity along X and Z (in meters per second)
     */
    public Vector2f getWind(Vector2f store) {
        return store == null ? wind.clone() : store.set(wind);
    }

    /**
     * Sets the speed of the clouds.
     *
     * @param wind the desired velocity along X and Z (in meters per second,
     *     unaffected, default=(8,3))
     */
    public void setWind(Vector2f wind) {
        if (!Vector2f.isValidVector(wind)) {
            throw new IllegalArgumentException("Not a velocity: " + wind);
        }
        this.wind.set(wind);
    }

    /**
     * Moves the clouds with the wind. All views that share these parameters
     * see the same clouds: only the first one in a frame moves them.
     *
     * @param viewTime the result of the view's previous call, or NaN for its first
     * @param tpf the time since the last frame (in seconds)
     * @return the time of this frame
     */
    double advance(double viewTime, float tpf) {
        double now = viewTime + tpf;
        // Views that are new or were paused join the others.
        if (!(time - now <= 0.5 * tpf)) {
            boolean alone = Double.isNaN(now) && time == 0.0;
            return alone ? moveTo(tpf) : time;
        }
        return now > time ? moveTo(now) : now;
    }

    private double moveTo(double now) {
        double kilometers = (now - time) / 1000.0;
        driftX += wind.x * kilometers;
        driftZ += wind.y * kilometers;
        time = now;
        return now;
    }

    /** Returns everything that decides what the clouds look like, except for the wind. */
    float[] getShape() {
        return new float[] {coverage, development, density, detail, baseAltitude, thickness, scale};
    }

    double getDriftX() {
        return driftX;
    }

    double getDriftZ() {
        return driftZ;
    }

    @Override
    public CloudParameters clone() {
        try {
            CloudParameters clone = (CloudParameters) super.clone();
            clone.wind = wind.clone();
            return clone;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        // Defaults that never occur, so that every value is stored and files survive new defaults.
        oc.write(coverage, "coverage", -1f);
        oc.write(development, "development", -1f);
        oc.write(density, "density", -1f);
        oc.write(detail, "detail", -1f);
        oc.write(baseAltitude, "baseAltitude", -1f);
        oc.write(thickness, "thickness", -1f);
        oc.write(scale, "scale", -1f);
        oc.write(wind, "wind", null);
        oc.write(driftX, "driftX", 0.0);
        oc.write(driftZ, "driftZ", 0.0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        coverage = ic.readFloat("coverage", coverage);
        development = ic.readFloat("development", development);
        density = ic.readFloat("density", density);
        detail = ic.readFloat("detail", detail);
        baseAltitude = ic.readFloat("baseAltitude", baseAltitude);
        thickness = ic.readFloat("thickness", thickness);
        scale = ic.readFloat("scale", scale);
        wind = (Vector2f) ic.readSavable("wind", wind);
        driftX = ic.readDouble("driftX", 0.0);
        driftZ = ic.readDouble("driftZ", 0.0);
    }

    private static void checkRange(float value, float max, String name) {
        if (!(value >= 0f && value <= max)) {
            throw new IllegalArgumentException(name + " is out of range: " + value);
        }
    }

    private static void checkPositive(float value, String name) {
        if (!(value > 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
