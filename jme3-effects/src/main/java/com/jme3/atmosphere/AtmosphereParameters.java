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
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import java.io.IOException;

/**
 * Describes a planet and its air: how much light the gas molecules, the haze
 * and the ozone layer scatter and absorb, and how they thin out with altitude.
 *
 * <p>The defaults describe the Earth on a clear day. All lengths are in
 * kilometers and all coefficients are per kilometer at ground level, for the
 * red, green and blue channel. For most scenes {@link #setHaze(float)} is the
 * only value worth changing.</p>
 */
public class AtmosphereParameters implements Savable, Cloneable {

    private static final float EARTH_MIE_SCATTERING = 3.996e-3f;
    private static final float EARTH_MIE_ABSORPTION = 4.4e-4f;

    private float planetRadius = 6360f;
    private float thickness = 100f;
    private Vector3f rayleighScattering = new Vector3f(5.802e-3f, 13.558e-3f, 33.1e-3f);
    private float rayleighScaleHeight = 8f;
    private Vector3f mieScattering = new Vector3f(EARTH_MIE_SCATTERING, EARTH_MIE_SCATTERING, EARTH_MIE_SCATTERING);
    private Vector3f mieAbsorption = new Vector3f(EARTH_MIE_ABSORPTION, EARTH_MIE_ABSORPTION, EARTH_MIE_ABSORPTION);
    private float mieScaleHeight = 1.2f;
    private float mieAnisotropy = 0.8f;
    private Vector3f ozoneAbsorption = new Vector3f(0.650e-3f, 1.881e-3f, 0.085e-3f);
    private float ozoneAltitude = 25f;
    private float ozoneHalfWidth = 15f;
    private Vector3f groundAlbedo = new Vector3f(0.3f, 0.3f, 0.3f);
    private float sunAngularRadius = 0.2665f * FastMath.DEG_TO_RAD;

    private int version = 1;

    /**
     * Creates the atmosphere of the Earth on a clear day.
     */
    public AtmosphereParameters() {
    }

    /**
     * Returns a number that changes whenever a parameter changes.
     *
     * @return the version
     */
    public int getVersion() {
        return version;
    }

    /**
     * Sets the amount of haze as a multiple of a clear day on Earth. Haze is
     * grey, hides distant objects and spreads a glow around the sun. Typical
     * values are 0 for none, 1 for a clear day and 10 for a misty one.
     *
     * @param haze the amount (not negative, default=1)
     */
    public void setHaze(float haze) {
        checkNotNegative(haze, "Haze");
        mieScattering.set(1f, 1f, 1f).multLocal(EARTH_MIE_SCATTERING * haze);
        mieAbsorption.set(1f, 1f, 1f).multLocal(EARTH_MIE_ABSORPTION * haze);
        version++;
    }

    /**
     * Returns the distance from the planet's center to the ground.
     *
     * @return the radius (in kilometers)
     */
    public float getPlanetRadius() {
        return planetRadius;
    }

    /**
     * Sets the distance from the planet's center to the ground.
     *
     * @param planetRadius the desired radius (in kilometers, &gt;0, default=6360)
     */
    public void setPlanetRadius(float planetRadius) {
        checkPositive(planetRadius, "Planet radius");
        this.planetRadius = planetRadius;
        version++;
    }

    /**
     * Returns the altitude at which the atmosphere ends.
     *
     * @return the thickness (in kilometers)
     */
    public float getThickness() {
        return thickness;
    }

    /**
     * Sets the altitude at which the atmosphere ends.
     *
     * @param thickness the desired thickness (in kilometers, &gt;0, default=100)
     */
    public void setThickness(float thickness) {
        checkPositive(thickness, "Thickness");
        this.thickness = thickness;
        version++;
    }

    /**
     * Returns the scattering by gas molecules, which makes the sky blue.
     *
     * @param store storage for the result, or null for a new vector
     * @return the coefficients (per kilometer, at ground level)
     */
    public Vector3f getRayleighScattering(Vector3f store) {
        return copy(rayleighScattering, store);
    }

    /**
     * Sets the scattering by gas molecules, which makes the sky blue.
     *
     * @param scattering the desired coefficients (per kilometer, at ground
     *     level, not negative, unaffected, default=(0.005802,0.013558,0.0331))
     */
    public void setRayleighScattering(Vector3f scattering) {
        checkNotNegative(scattering, "Rayleigh scattering");
        rayleighScattering.set(scattering);
        version++;
    }

    /**
     * Returns the altitude over which the gas gets thinner by a factor of e.
     *
     * @return the scale height (in kilometers)
     */
    public float getRayleighScaleHeight() {
        return rayleighScaleHeight;
    }

    /**
     * Sets the altitude over which the gas gets thinner by a factor of e.
     *
     * @param height the desired scale height (in kilometers, &gt;0, default=8)
     */
    public void setRayleighScaleHeight(float height) {
        checkPositive(height, "Rayleigh scale height");
        this.rayleighScaleHeight = height;
        version++;
    }

    /**
     * Returns the scattering by haze.
     *
     * @param store storage for the result, or null for a new vector
     * @return the coefficients (per kilometer, at ground level)
     */
    public Vector3f getMieScattering(Vector3f store) {
        return copy(mieScattering, store);
    }

    /**
     * Sets the scattering by haze. {@link #setHaze(float)} is an easier way to
     * change the amount of haze without coloring it.
     *
     * @param scattering the desired coefficients (per kilometer, at ground
     *     level, not negative, unaffected, default=(0.003996,0.003996,0.003996))
     */
    public void setMieScattering(Vector3f scattering) {
        checkNotNegative(scattering, "Mie scattering");
        mieScattering.set(scattering);
        version++;
    }

    /**
     * Returns the absorption by haze.
     *
     * @param store storage for the result, or null for a new vector
     * @return the coefficients (per kilometer, at ground level)
     */
    public Vector3f getMieAbsorption(Vector3f store) {
        return copy(mieAbsorption, store);
    }

    /**
     * Sets the absorption by haze. Absorbing haze, such as smoke or dust,
     * darkens the sky.
     *
     * @param absorption the desired coefficients (per kilometer, at ground
     *     level, not negative, unaffected, default=(0.00044,0.00044,0.00044))
     */
    public void setMieAbsorption(Vector3f absorption) {
        checkNotNegative(absorption, "Mie absorption");
        mieAbsorption.set(absorption);
        version++;
    }

    /**
     * Returns the altitude over which the haze gets thinner by a factor of e.
     *
     * @return the scale height (in kilometers)
     */
    public float getMieScaleHeight() {
        return mieScaleHeight;
    }

    /**
     * Sets the altitude over which the haze gets thinner by a factor of e. Low
     * values make ground fog.
     *
     * @param height the desired scale height (in kilometers, &gt;0, default=1.2)
     */
    public void setMieScaleHeight(float height) {
        checkPositive(height, "Mie scale height");
        this.mieScaleHeight = height;
        version++;
    }

    /**
     * Returns how strongly haze scatters light forward.
     *
     * @return the anisotropy (between 0 and 1)
     */
    public float getMieAnisotropy() {
        return mieAnisotropy;
    }

    /**
     * Sets how strongly haze scatters light forward. High values concentrate
     * the glow around the sun.
     *
     * @param anisotropy the desired anisotropy (&ge;0, &le;0.98, default=0.8)
     */
    public void setMieAnisotropy(float anisotropy) {
        if (!(anisotropy >= 0f && anisotropy <= 0.98f)) {
            throw new IllegalArgumentException("Mie anisotropy must be between 0 and 0.98: " + anisotropy);
        }
        this.mieAnisotropy = anisotropy;
        version++;
    }

    /**
     * Returns the absorption in the middle of the ozone layer.
     *
     * @param store storage for the result, or null for a new vector
     * @return the coefficients (per kilometer)
     */
    public Vector3f getOzoneAbsorption(Vector3f store) {
        return copy(ozoneAbsorption, store);
    }

    /**
     * Sets the absorption in the middle of the ozone layer, which keeps the
     * sky blue after sunset.
     *
     * @param absorption the desired coefficients (per kilometer, not
     *     negative, unaffected, default=(0.00065,0.001881,0.000085))
     */
    public void setOzoneAbsorption(Vector3f absorption) {
        checkNotNegative(absorption, "Ozone absorption");
        ozoneAbsorption.set(absorption);
        version++;
    }

    /**
     * Returns the altitude at which the ozone layer is densest.
     *
     * @return the altitude (in kilometers)
     */
    public float getOzoneAltitude() {
        return ozoneAltitude;
    }

    /**
     * Returns the vertical distance over which the ozone layer fades to nothing.
     *
     * @return the distance (in kilometers)
     */
    public float getOzoneHalfWidth() {
        return ozoneHalfWidth;
    }

    /**
     * Sets the position of the ozone layer.
     *
     * @param altitude the desired altitude of the densest point (in
     *     kilometers, not negative, default=25)
     * @param halfWidth the desired distance over which it fades to nothing (in
     *     kilometers, &gt;0, default=15)
     */
    public void setOzoneLayer(float altitude, float halfWidth) {
        checkNotNegative(altitude, "Ozone altitude");
        checkPositive(halfWidth, "Ozone half width");
        this.ozoneAltitude = altitude;
        this.ozoneHalfWidth = halfWidth;
        version++;
    }

    /**
     * Returns the average color of the planet's ground.
     *
     * @param store storage for the result, or null for a new vector
     * @return the linear color
     */
    public Vector3f getGroundAlbedo(Vector3f store) {
        return copy(groundAlbedo, store);
    }

    /**
     * Sets the average color of the planet's ground, which reflects light back
     * into the sky.
     *
     * @param albedo the desired linear color (components between 0 and 1,
     *     unaffected, default=(0.3,0.3,0.3))
     */
    public void setGroundAlbedo(Vector3f albedo) {
        checkNotNegative(albedo, "Ground albedo");
        if (albedo.x > 1f || albedo.y > 1f || albedo.z > 1f) {
            throw new IllegalArgumentException("Ground albedo must not exceed 1: " + albedo);
        }
        groundAlbedo.set(albedo);
        version++;
    }

    /**
     * Returns the apparent size of the sun.
     *
     * @return the angle between the center and the edge of the sun's disk (in radians)
     */
    public float getSunAngularRadius() {
        return sunAngularRadius;
    }

    /**
     * Sets the apparent size of the sun.
     *
     * @param radius the desired angle between the center and the edge of the
     *     sun's disk (in radians, &gt;0, default=0.00465)
     */
    public void setSunAngularRadius(float radius) {
        checkPositive(radius, "Sun angular radius");
        this.sunAngularRadius = radius;
        version++;
    }

    /**
     * Passes the parameters to a material that imports Atmosphere.glsllib.
     *
     * @param material the material to modify (not null)
     */
    void applyTo(Material material) {
        material.setVector3("RayleighScattering", rayleighScattering.clone());
        material.setVector3("MieScattering", mieScattering.clone());
        material.setVector3("MieExtinction", mieScattering.add(mieAbsorption));
        material.setVector3("OzoneAbsorption", ozoneAbsorption.clone());
        material.setVector3("GroundAlbedo", groundAlbedo.clone());
        material.setVector2("PlanetSize", new Vector2f(planetRadius, thickness));
        material.setVector4("DensityProfile", new Vector4f(1f / rayleighScaleHeight, 1f / mieScaleHeight,
                ozoneAltitude, 1f / ozoneHalfWidth));
        material.setFloat("MieAnisotropy", mieAnisotropy);
        material.setFloat("SunAngularRadius", sunAngularRadius);
    }

    @Override
    public AtmosphereParameters clone() {
        try {
            AtmosphereParameters clone = (AtmosphereParameters) super.clone();
            clone.rayleighScattering = rayleighScattering.clone();
            clone.mieScattering = mieScattering.clone();
            clone.mieAbsorption = mieAbsorption.clone();
            clone.ozoneAbsorption = ozoneAbsorption.clone();
            clone.groundAlbedo = groundAlbedo.clone();
            return clone;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        // Defaults that never occur, so that every value is stored and files survive new defaults.
        oc.write(planetRadius, "planetRadius", 0f);
        oc.write(thickness, "thickness", 0f);
        oc.write(rayleighScattering, "rayleighScattering", null);
        oc.write(rayleighScaleHeight, "rayleighScaleHeight", 0f);
        oc.write(mieScattering, "mieScattering", null);
        oc.write(mieAbsorption, "mieAbsorption", null);
        oc.write(mieScaleHeight, "mieScaleHeight", 0f);
        oc.write(mieAnisotropy, "mieAnisotropy", -1f);
        oc.write(ozoneAbsorption, "ozoneAbsorption", null);
        oc.write(ozoneAltitude, "ozoneAltitude", -1f);
        oc.write(ozoneHalfWidth, "ozoneHalfWidth", 0f);
        oc.write(groundAlbedo, "groundAlbedo", null);
        oc.write(sunAngularRadius, "sunAngularRadius", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        planetRadius = ic.readFloat("planetRadius", planetRadius);
        thickness = ic.readFloat("thickness", thickness);
        rayleighScattering = (Vector3f) ic.readSavable("rayleighScattering", rayleighScattering);
        rayleighScaleHeight = ic.readFloat("rayleighScaleHeight", rayleighScaleHeight);
        mieScattering = (Vector3f) ic.readSavable("mieScattering", mieScattering);
        mieAbsorption = (Vector3f) ic.readSavable("mieAbsorption", mieAbsorption);
        mieScaleHeight = ic.readFloat("mieScaleHeight", mieScaleHeight);
        mieAnisotropy = ic.readFloat("mieAnisotropy", mieAnisotropy);
        ozoneAbsorption = (Vector3f) ic.readSavable("ozoneAbsorption", ozoneAbsorption);
        ozoneAltitude = ic.readFloat("ozoneAltitude", ozoneAltitude);
        ozoneHalfWidth = ic.readFloat("ozoneHalfWidth", ozoneHalfWidth);
        groundAlbedo = (Vector3f) ic.readSavable("groundAlbedo", groundAlbedo);
        sunAngularRadius = ic.readFloat("sunAngularRadius", sunAngularRadius);
        version++;
    }

    private static Vector3f copy(Vector3f value, Vector3f store) {
        return store == null ? value.clone() : store.set(value);
    }

    private static void checkPositive(float value, String name) {
        if (!(value > 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void checkNotNegative(float value, String name) {
        if (!(value >= 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }

    private static void checkNotNegative(Vector3f value, String name) {
        checkNotNegative(value.x, name);
        checkNotNegative(value.y, name);
        checkNotNegative(value.z, name);
    }
}
