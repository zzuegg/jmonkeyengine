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
package com.jme3.water.ocean;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import java.io.IOException;

/**
 * Describes how much wave energy there is at each wavelength and direction.
 * <p>
 * The energy per frequency is the JONSWAP spectrum measured in the North Sea,
 * with the TMA correction for finite depth. The spread of directions follows
 * Hasselmann, narrowed by an optional amount of swell. All lengths are in
 * world units, which are taken to be meters.
 * <p>
 * Changes take effect in {@link OceanWaves} on its next update.
 */
public class OceanSpectrum implements Savable, Cloneable {

    private static final double GRAVITY = 9.81;
    /**
     * Peak sharpness of the average JONSWAP spectrum.
     */
    private static final double PEAK_ENHANCEMENT = 3.3;

    private float windSpeed = 9f;
    private Vector2f windDirection = new Vector2f(1f, 0f);
    private float fetch = 150_000f;
    private float depth = 200f;
    private float swell = 0.3f;
    private float amplitude = 1f;
    private float choppiness = 1f;
    private float shortestWave = 0.05f;
    private int revision;

    /**
     * Instantiates a moderate sea: a 9 m/s wind over 150 km of open water.
     */
    public OceanSpectrum() {
    }

    /**
     * @return the wind speed 10 m above the surface (in m/s)
     */
    public float getWindSpeed() {
        return windSpeed;
    }

    /**
     * Sets the wind speed, the main control for how rough the sea is. 3 m/s is
     * a light breeze with ripples, 8 m/s gives the first whitecaps and 20 m/s
     * is a gale.
     *
     * @param windSpeed the speed 10 m above the surface (in m/s, &gt;0, default=9)
     */
    public void setWindSpeed(float windSpeed) {
        this.windSpeed = requirePositive(windSpeed, "windSpeed");
        revision++;
    }

    /**
     * @return the direction the wind blows to, on the X and Z axes (a copy)
     */
    public Vector2f getWindDirection() {
        return windDirection.clone();
    }

    /**
     * Sets the direction the wind blows to.
     *
     * @param windDirection the X and Z components of the direction (not null,
     * not zero, unaffected, default=(1,0))
     */
    public void setWindDirection(Vector2f windDirection) {
        if (!(windDirection.lengthSquared() > 0f) || !Vector2f.isValidVector(windDirection)) {
            throw new IllegalArgumentException("windDirection must be finite and not zero: " + windDirection);
        }
        this.windDirection = windDirection.normalize();
        revision++;
    }

    /**
     * @return the length of open water the wind has blown over (in m)
     */
    public float getFetch() {
        return fetch;
    }

    /**
     * Sets the length of open water the wind has blown over. Small values give
     * the short, low waves of a lake.
     *
     * @param fetch the length (in m, &gt;0, default=150000)
     */
    public void setFetch(float fetch) {
        this.fetch = requirePositive(fetch, "fetch");
        revision++;
    }

    /**
     * @return the average depth of the water (in m)
     */
    public float getDepth() {
        return depth;
    }

    /**
     * Sets the average depth of the water. Long waves travel more slowly and
     * carry less energy in shallow water.
     *
     * @param depth the depth (in m, &gt;0, default=200)
     */
    public void setDepth(float depth) {
        this.depth = requirePositive(depth, "depth");
        revision++;
    }

    /**
     * @return the amount of swell (&ge;0, &le;1)
     */
    public float getSwell() {
        return swell;
    }

    /**
     * Sets how strongly the long waves line up into parallel crests, as they do
     * after travelling far from the wind that raised them.
     *
     * @param swell the amount (&ge;0, &le;1, default=0.3)
     */
    public void setSwell(float swell) {
        if (!(swell >= 0f && swell <= 1f)) {
            throw new IllegalArgumentException("swell must be between 0 and 1: " + swell);
        }
        this.swell = swell;
        revision++;
    }

    /**
     * @return the factor applied to all wave heights
     */
    public float getAmplitude() {
        return amplitude;
    }

    /**
     * Scales all wave heights. 1 is physically correct.
     *
     * @param amplitude the factor (&ge;0, default=1)
     */
    public void setAmplitude(float amplitude) {
        if (!(amplitude >= 0f) || Float.isInfinite(amplitude)) {
            throw new IllegalArgumentException("amplitude must be finite and not negative: " + amplitude);
        }
        this.amplitude = amplitude;
        revision++;
    }

    /**
     * @return the factor applied to the horizontal motion of the surface
     */
    public float getChoppiness() {
        return choppiness;
    }

    /**
     * Scales the horizontal motion of the surface, which sharpens the crests
     * and widens the troughs. 1 is physically correct. Larger values let
     * steep waves fold over.
     *
     * @param choppiness the factor (&ge;0, default=1)
     */
    public void setChoppiness(float choppiness) {
        if (!(choppiness >= 0f) || Float.isInfinite(choppiness)) {
            throw new IllegalArgumentException("choppiness must be finite and not negative: " + choppiness);
        }
        this.choppiness = choppiness;
        revision++;
    }

    /**
     * @return the wavelength below which waves fade out (in m)
     */
    public float getShortestWave() {
        return shortestWave;
    }

    /**
     * Sets the wavelength below which waves fade out. Larger values give a
     * smoother surface.
     *
     * @param shortestWave the wavelength (in m, &gt;0, default=0.05)
     */
    public void setShortestWave(float shortestWave) {
        this.shortestWave = requirePositive(shortestWave, "shortestWave");
        revision++;
    }

    /**
     * Counts the changes, so that users of the spectrum can tell when to
     * recalculate what they derived from it.
     *
     * @return a number that differs after every change
     */
    int getRevision() {
        return revision;
    }

    /**
     * Returns the angular frequency of waves with the specified wave number,
     * in water of the configured depth.
     *
     * @param k the wave number (in rad/m, &gt;0)
     * @return the frequency (in rad/s)
     */
    double frequency(double k) {
        return Math.sqrt(GRAVITY * k * Math.tanh(k * depth));
    }

    private double frequencyDerivative(double k) {
        double kd = k * depth;
        double tanh = Math.tanh(kd);
        double cosh = Math.cosh(Math.min(kd, 100.0));
        return GRAVITY * (tanh + kd / (cosh * cosh)) / (2.0 * frequency(k));
    }

    /**
     * Returns the angular frequency at which the waves carry most energy.
     *
     * @return the frequency (in rad/s)
     */
    double peakFrequency() {
        return 22.0 * Math.cbrt(GRAVITY * GRAVITY / (windSpeed * (double) fetch));
    }

    /**
     * Returns the energy per frequency, the variance of the surface height that
     * waves within 1 rad/s contribute.
     *
     * @param omega the angular frequency (in rad/s, &gt;0)
     * @return the spectral density (in m^2 s)
     */
    double energy(double omega) {
        double peak = peakFrequency();
        double alpha = 0.076 * Math.pow(windSpeed * (double) windSpeed / (fetch * GRAVITY), 0.22);
        double sigma = omega <= peak ? 0.07 : 0.09;
        double offset = (omega - peak) / (sigma * peak);
        double enhancement = Math.pow(PEAK_ENHANCEMENT, Math.exp(-0.5 * offset * offset));
        double jonswap = alpha * GRAVITY * GRAVITY / Math.pow(omega, 5.0)
                * Math.exp(-1.25 * Math.pow(peak / omega, 4.0)) * enhancement;

        double omegaDepth = omega * Math.sqrt(depth / GRAVITY);
        double depthFactor;
        if (omegaDepth <= 1.0) {
            depthFactor = 0.5 * omegaDepth * omegaDepth;
        } else if (omegaDepth < 2.0) {
            depthFactor = 1.0 - 0.5 * (2.0 - omegaDepth) * (2.0 - omegaDepth);
        } else {
            depthFactor = 1.0;
        }
        return jonswap * depthFactor * amplitude * amplitude;
    }

    /**
     * Returns the share of the energy at the specified frequency that travels
     * in a direction, per radian. It integrates to 1 over a full circle.
     */
    private double directionalSpread(double omega, double angleFromWind) {
        double peak = peakFrequency();
        double ratio = omega / peak;
        double spread;
        if (ratio <= 1.0) {
            spread = 6.97 * Math.pow(ratio, 4.06);
        } else {
            double exponent = -2.33 - 1.45 * (windSpeed * peak / GRAVITY - 1.17);
            spread = 9.77 * Math.pow(ratio, exponent);
        }
        spread += 16.0 * Math.tanh(1.0 / ratio) * swell * swell;
        double logNormalization = logGamma(spread + 1.0) - logGamma(spread + 0.5)
                - Math.log(2.0 * Math.sqrt(Math.PI));
        double cosHalf = Math.abs(Math.cos(0.5 * angleFromWind));
        return Math.exp(logNormalization) * Math.pow(cosHalf, 2.0 * spread);
    }

    /**
     * Returns the energy per area of the wave vector plane.
     *
     * @param kx the X component of the wave vector (in rad/m)
     * @param kz the Z component of the wave vector (in rad/m)
     * @return the spectral density (in m^4)
     */
    double waveVectorEnergy(double kx, double kz) {
        double k = Math.hypot(kx, kz);
        if (k == 0.0) {
            return 0.0;
        }
        double omega = frequency(k);
        double angle = Math.atan2(kz, kx) - Math.atan2(windDirection.y, windDirection.x);
        double fadeLength = k * shortestWave / FastMath.TWO_PI;
        double fade = Math.exp(-fadeLength * fadeLength);
        return energy(omega) * directionalSpread(omega, angle) * frequencyDerivative(k) / k * fade;
    }

    /**
     * Returns the natural logarithm of the gamma function (Lanczos approximation).
     */
    static double logGamma(double x) {
        double[] coefficients = {76.18009172947146, -86.50532032941677, 24.01409824083091,
            -1.231739572450155, 0.1208650973866179e-2, -0.5395239384953e-5};
        double shifted = x + 5.5;
        shifted -= (x + 0.5) * Math.log(shifted);
        double series = 1.000000000190015;
        for (int i = 0; i < coefficients.length; i++) {
            series += coefficients[i] / (x + 1.0 + i);
        }
        return -shifted + Math.log(2.5066282746310005 * series / x);
    }

    private static float requirePositive(float value, String name) {
        if (!(value > 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be finite and positive: " + value);
        }
        return value;
    }

    @Override
    public OceanSpectrum clone() {
        try {
            OceanSpectrum clone = (OceanSpectrum) super.clone();
            clone.windDirection = windDirection.clone();
            return clone;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(windSpeed, "windSpeed", 9f);
        oc.write(windDirection, "windDirection", null);
        oc.write(fetch, "fetch", 150_000f);
        oc.write(depth, "depth", 200f);
        oc.write(swell, "swell", 0.3f);
        oc.write(amplitude, "amplitude", 1f);
        oc.write(choppiness, "choppiness", 1f);
        oc.write(shortestWave, "shortestWave", 0.05f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        windSpeed = ic.readFloat("windSpeed", 9f);
        windDirection = (Vector2f) ic.readSavable("windDirection", new Vector2f(1f, 0f));
        fetch = ic.readFloat("fetch", 150_000f);
        depth = ic.readFloat("depth", 200f);
        swell = ic.readFloat("swell", 0.3f);
        amplitude = ic.readFloat("amplitude", 1f);
        choppiness = ic.readFloat("choppiness", 1f);
        shortestWave = ic.readFloat("shortestWave", 0.05f);
        revision++;
    }
}
