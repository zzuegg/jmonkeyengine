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
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * The moon and the stars of an {@link Atmosphere}.
 *
 * <pre>
 * NightSky night = new NightSky();
 * night.setMoonDirection(new Vector3f(0.3f, 0.5f, -0.8f));
 * sky.getAtmosphere().setNightSky(night);
 * </pre>
 *
 * <p>The phase of the moon follows from the directions of the sun and the moon:
 * it is full on the opposite side of the sun. Once the sun is about 8 degrees
 * below the horizon, the moon becomes the light of the clouds, the haze and the
 * scene, see {@link Atmosphere#getLightDirection(Vector3f)}.</p>
 *
 * <p>The real moon is 400000 times darker than the sun. The one here is much
 * brighter, so that a picture can show both.</p>
 */
public class NightSky implements Savable, Cloneable {

    private float starBrightness = 1f;
    private Quaternion starRotation = new Quaternion();
    private Vector3f moonDirection = new Vector3f(0.3f, 0.6f, -0.5f).normalizeLocal();
    private float moonBrightness = 0.02f;
    private float moonAngularRadius = 0.0093f;

    /**
     * Creates a night sky with a moon and stars.
     */
    public NightSky() {
    }

    /**
     * Returns the brightness of the stars.
     *
     * @return the factor
     */
    public float getStarBrightness() {
        return starBrightness;
    }

    /**
     * Sets the brightness of the stars.
     *
     * @param brightness the desired factor, or 0 for no stars (&ge;0, default=1)
     */
    public void setStarBrightness(float brightness) {
        if (!(brightness >= 0f) || Float.isInfinite(brightness)) {
            throw new IllegalArgumentException("The brightness must not be negative: " + brightness);
        }
        this.starBrightness = brightness;
    }

    /**
     * Returns the rotation of the stars.
     *
     * @param store storage for the result, or null for a new quaternion
     * @return the rotation
     */
    public Quaternion getStarRotation(Quaternion store) {
        return store == null ? starRotation.clone() : store.set(starRotation);
    }

    /**
     * Turns the stars. They turn around the Y axis of the rotation, which points
     * to the pole of the sky, once in a day.
     *
     * @param rotation the desired rotation (not null, unaffected, default=identity)
     */
    public void setStarRotation(Quaternion rotation) {
        if (!(Math.abs(rotation.norm() - 1f) < 0.01f)) {
            throw new IllegalArgumentException("Not a rotation: " + rotation);
        }
        starRotation.set(rotation).normalizeLocal();
    }

    /**
     * Returns the direction towards the moon.
     *
     * @param store storage for the result, or null for a new vector
     * @return the direction (length 1)
     */
    public Vector3f getMoonDirection(Vector3f store) {
        return store == null ? moonDirection.clone() : store.set(moonDirection);
    }

    /**
     * Sets the direction towards the moon.
     *
     * @param direction the desired direction in world space (not zero, unaffected)
     */
    public void setMoonDirection(Vector3f direction) {
        if (!Vector3f.isValidVector(direction) || direction.lengthSquared() == 0f) {
            throw new IllegalArgumentException("Not a direction: " + direction);
        }
        moonDirection.set(direction).normalizeLocal();
    }

    /**
     * Returns the strength of the light of the full moon.
     *
     * @return the brightness, relative to the sun
     */
    public float getMoonBrightness() {
        return moonBrightness;
    }

    /**
     * Sets the strength of the light of the full moon.
     *
     * @param brightness the desired brightness, relative to the sun, or 0 for no
     *     moon (&ge;0, default=0.02)
     */
    public void setMoonBrightness(float brightness) {
        if (!(brightness >= 0f) || Float.isInfinite(brightness)) {
            throw new IllegalArgumentException("The brightness must not be negative: " + brightness);
        }
        this.moonBrightness = brightness;
    }

    /**
     * Returns the size of the moon.
     *
     * @return the angle between the center and the edge of its disk (in radians)
     */
    public float getMoonAngularRadius() {
        return moonAngularRadius;
    }

    /**
     * Sets the size of the moon. It does not change the light.
     *
     * @param radius the desired angle between the center and the edge of the disk
     *     (in radians, &gt;0, &lt;1, default=0.0093, twice the size of the real moon)
     */
    public void setMoonAngularRadius(float radius) {
        if (!(radius > 0f && radius < 1f)) {
            throw new IllegalArgumentException("The radius must be between 0 and 1: " + radius);
        }
        this.moonAngularRadius = radius;
    }

    @Override
    public NightSky clone() {
        try {
            NightSky result = (NightSky) super.clone();
            result.starRotation = starRotation.clone();
            result.moonDirection = moonDirection.clone();
            return result;
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(starBrightness, "starBrightness", 1f);
        oc.write(starRotation, "starRotation", null);
        oc.write(moonDirection, "moonDirection", null);
        oc.write(moonBrightness, "moonBrightness", 0.02f);
        oc.write(moonAngularRadius, "moonAngularRadius", 0.0093f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        starBrightness = ic.readFloat("starBrightness", 1f);
        starRotation = (Quaternion) ic.readSavable("starRotation", starRotation);
        moonDirection = (Vector3f) ic.readSavable("moonDirection", moonDirection);
        moonBrightness = ic.readFloat("moonBrightness", 0.02f);
        moonAngularRadius = ic.readFloat("moonAngularRadius", 0.0093f);
    }
}
