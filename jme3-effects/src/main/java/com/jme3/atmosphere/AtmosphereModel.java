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

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;

/**
 * Evaluates the atmosphere on the CPU, to light a scene with the same sun and
 * sky that the shaders draw.
 *
 * <p>The equations match Atmosphere.glsllib. Altitudes are in kilometers and
 * results are for a sun with an illuminance of 1 outside the atmosphere.</p>
 */
public class AtmosphereModel {

    private static final int TRANSMITTANCE_WIDTH = 64;
    private static final int TRANSMITTANCE_HEIGHT = 32;
    private static final int TRANSMITTANCE_STEPS = 64;
    private static final int MULTI_SIZE = 16;
    private static final int MULTI_RINGS = 8;
    /** Sectors of a half circle. The other half is a mirror image. */
    private static final int MULTI_SECTORS = 4;
    private static final int MULTI_STEPS = 20;
    private static final int SKY_STEPS = 32;

    private final AtmosphereParameters parameters;
    private int tableVersion;
    private int multiVersion;

    // Copied from the parameters, because these values are read in the innermost loops.
    private double radius;
    private double thickness;
    private double rayleighDensity;
    private double mieDensity;
    private double ozoneAltitude;
    private double ozoneDensity;
    private double anisotropy;
    private double sunAngularRadius;
    private final double[] rayleigh = new double[3];
    private final double[] mie = new double[3];
    private final double[] mieExtinction = new double[3];
    private final double[] ozone = new double[3];
    private final double[] albedo = new double[3];

    private final double[] transmittanceTable = new double[TRANSMITTANCE_WIDTH * TRANSMITTANCE_HEIGHT * 3];
    private final double[] multiTable = new double[MULTI_SIZE * MULTI_SIZE * 3];

    private final double[] scattering = new double[3];
    private final double[] extinction = new double[3];
    private final double[] toSun = new double[3];
    private final double[] multi = new double[3];

    /**
     * Creates a model for the given parameters. Later changes to them are
     * picked up automatically.
     *
     * @param parameters the parameters to use (not null, alias created)
     */
    public AtmosphereModel(AtmosphereParameters parameters) {
        if (parameters == null) {
            throw new IllegalArgumentException("The parameters must not be null.");
        }
        this.parameters = parameters;
    }

    /**
     * Calculates how much sunlight reaches a point. The result fades to black
     * while the sun sets.
     *
     * @param altitude the altitude of the point (in kilometers)
     * @param sunHeight the cosine of the angle between the sun and the zenith
     * @param store storage for the result, or null for a new color
     * @return the fraction of the light in each channel (alpha is 1)
     */
    public ColorRGBA getSunTransmittance(float altitude, float sunHeight, ColorRGBA store) {
        updateTables();
        transmittanceToSun(Math.max(altitude, 0f), sunHeight, toSun);
        return color(toSun, store);
    }

    /**
     * Calculates the light that arrives from one direction of the sky. The
     * sun's disk is not included.
     *
     * @param altitude the altitude of the viewer (in kilometers)
     * @param direction the view direction (length 1, +Y is up, unaffected)
     * @param sun the direction towards the sun (length 1, unaffected)
     * @param store storage for the result, or null for a new color
     * @return the radiance (alpha is 1)
     */
    public ColorRGBA getSkyRadiance(float altitude, Vector3f direction, Vector3f sun, ColorRGBA store) {
        updateSkyTables();
        double[] result = new double[3];
        skyRadiance(Math.max(altitude, 0f), direction.x, direction.y, direction.z, sun, result);
        return color(result, store);
    }

    /**
     * Calculates the light that the sky and the ground shed on a surface,
     * averaged over all orientations of the surface. Direct sunlight is not
     * included, but the sunlight that the ground reflects is.
     *
     * @param altitude the altitude of the surface (in kilometers)
     * @param sun the direction towards the sun (length 1, unaffected)
     * @param store storage for the result, or null for a new color
     * @return the irradiance (alpha is 1)
     */
    public ColorRGBA getAverageIrradiance(float altitude, Vector3f sun, ColorRGBA store) {
        ColorRGBA result = getSkyIrradiance(altitude, sun, store);
        ColorRGBA ground = getGroundRadiance(sun, null);
        // One half of the surroundings is sky and the other half is ground.
        float half = 0.5f;
        float pi = (float) Math.PI;
        return result.set(half * (result.r + pi * ground.r), half * (result.g + pi * ground.g),
                half * (result.b + pi * ground.b), 1f);
    }

    /**
     * Calculates the light that the planet's ground reflects upwards.
     *
     * @param sun the direction towards the sun (length 1, unaffected)
     * @param store storage for the result, or null for a new color
     * @return the radiance (alpha is 1)
     */
    public ColorRGBA getGroundRadiance(Vector3f sun, ColorRGBA store) {
        ColorRGBA result = getSkyIrradiance(0f, sun, store);
        ColorRGBA direct = getSunTransmittance(0f, sun.y, null);
        float cosine = Math.max(sun.y, 0f);
        float scale = (float) (1.0 / Math.PI);
        return result.set(scale * (float) albedo[0] * (result.r + cosine * direct.r),
                scale * (float) albedo[1] * (result.g + cosine * direct.g),
                scale * (float) albedo[2] * (result.b + cosine * direct.b), 1f);
    }

    /**
     * Calculates the light that the whole sky sheds on a horizontal surface.
     * Direct sunlight is not included.
     *
     * @param altitude the altitude of the surface (in kilometers)
     * @param sun the direction towards the sun (length 1, unaffected)
     * @param store storage for the result, or null for a new color
     * @return the irradiance (alpha is 1)
     */
    public ColorRGBA getSkyIrradiance(float altitude, Vector3f sun, ColorRGBA store) {
        updateSkyTables();
        double[] sum = new double[3];
        double[] sample = new double[3];
        int rings = 6;
        int sectors = 12;
        for (int i = 0; i < rings; i++) {
            // Equal steps of the squared cosine give every sample the same cosine weight.
            double y = Math.sqrt((i + 0.5) / rings);
            double s = Math.sqrt(1 - y * y);
            for (int j = 0; j < sectors; j++) {
                double phi = 2 * Math.PI * (j + 0.5) / sectors;
                skyRadiance(Math.max(altitude, 0f), s * Math.cos(phi), y, s * Math.sin(phi), sun, sample);
                for (int c = 0; c < 3; c++) {
                    sum[c] += sample[c] * Math.PI / (rings * sectors);
                }
            }
        }
        return color(sum, store);
    }

    private void skyRadiance(double altitude, double x, double y, double z, Vector3f sun, double[] result) {
        double cosTheta = x * sun.x + y * sun.y + z * sun.z;
        double rayleighPhase = 3 / (16 * Math.PI) * (1 + cosTheta * cosTheta);
        double miePhase = miePhase(cosTheta);
        boolean ground = hitsGround(altitude, y);
        double start = topDistance(altitude, y, false);
        double end = ground ? groundDistance(altitude, y) : topDistance(altitude, y, true);
        double r = 1;
        double g = 1;
        double b = 1;
        result[0] = result[1] = result[2] = 0;
        double previous = start;
        for (int i = 0; i < SKY_STEPS && end > start; i++) {
            double f = (i + 1.0) / SKY_STEPS;
            double next = start + (end - start) * f * f;
            double dt = next - previous;
            double t = previous + 0.5 * dt;
            previous = next;
            double h = altitudeAt(altitude, y, t);
            double sunHeight = ((radius + altitude) * sun.y + t * cosTheta) / (radius + h);
            h = Math.max(h, 0);
            medium(h);
            transmittanceToSun(h, sunHeight, toSun);
            multiScattering(h, sunHeight, multi);
            double haze = Math.exp(-h * mieDensity);
            double gas = Math.exp(-h * rayleighDensity);
            for (int c = 0; c < 3; c++) {
                double source = toSun[c] * (rayleigh[c] * gas * rayleighPhase + mie[c] * haze * miePhase)
                        + multi[c] * scattering[c];
                double step = Math.exp(-extinction[c] * dt);
                double before = c == 0 ? r : c == 1 ? g : b;
                result[c] += before * source * (1 - step) / Math.max(extinction[c], 1e-9);
                if (c == 0) {
                    r *= step;
                } else if (c == 1) {
                    g *= step;
                } else {
                    b *= step;
                }
            }
        }
        if (ground) {
            double sunHeight = ((radius + altitude) * sun.y + end * cosTheta) / radius;
            transmittanceToSun(0, sunHeight, toSun);
            multiScattering(0, sunHeight, multi);
            double[] through = {r, g, b};
            for (int c = 0; c < 3; c++) {
                result[c] += through[c] * albedo[c]
                        * (toSun[c] * Math.max(sunHeight, 0) / Math.PI + multi[c]);
            }
        }
    }

    private void updateTables() {
        if (tableVersion == parameters.getVersion()) {
            return;
        }
        tableVersion = parameters.getVersion();
        radius = parameters.getPlanetRadius();
        thickness = parameters.getThickness();
        rayleighDensity = 1.0 / parameters.getRayleighScaleHeight();
        mieDensity = 1.0 / parameters.getMieScaleHeight();
        ozoneAltitude = parameters.getOzoneAltitude();
        ozoneDensity = 1.0 / parameters.getOzoneHalfWidth();
        anisotropy = parameters.getMieAnisotropy();
        sunAngularRadius = parameters.getSunAngularRadius();
        Vector3f v = new Vector3f();
        copy(parameters.getRayleighScattering(v), rayleigh);
        copy(parameters.getMieScattering(v), mie);
        copy(parameters.getMieAbsorption(v), mieExtinction);
        copy(parameters.getOzoneAbsorption(v), ozone);
        copy(parameters.getGroundAlbedo(v), albedo);
        for (int c = 0; c < 3; c++) {
            mieExtinction[c] += mie[c];
        }
        fillTransmittance();
    }

    /**
     * Fills the table that only the sky needs, which takes far longer than the other.
     */
    private void updateSkyTables() {
        updateTables();
        if (multiVersion != tableVersion) {
            multiVersion = tableVersion;
            fillMultiScattering();
        }
    }

    private void fillTransmittance() {
        double top = horizonDistance(thickness);
        for (int y = 0; y < TRANSMITTANCE_HEIGHT; y++) {
            double rho = top * y / (TRANSMITTANCE_HEIGHT - 1);
            double altitude = rho * rho / (Math.sqrt(rho * rho + radius * radius) + radius);
            double min = thickness - altitude;
            double max = rho + top;
            for (int x = 0; x < TRANSMITTANCE_WIDTH; x++) {
                double d = min + (max - min) * x / (TRANSMITTANCE_WIDTH - 1);
                double mu = d <= 1e-9 ? 1
                        : clamp((top * top - rho * rho - d * d) / (2 * (radius + altitude) * d), -1, 1);
                double[] depth = new double[3];
                double dt = d / TRANSMITTANCE_STEPS;
                for (int i = 0; i < TRANSMITTANCE_STEPS; i++) {
                    medium(Math.max(altitudeAt(altitude, mu, (i + 0.5) * dt), 0));
                    for (int c = 0; c < 3; c++) {
                        depth[c] += extinction[c] * dt;
                    }
                }
                for (int c = 0; c < 3; c++) {
                    transmittanceTable[(y * TRANSMITTANCE_WIDTH + x) * 3 + c] = Math.exp(-depth[c]);
                }
            }
        }
    }

    private void fillMultiScattering() {
        int directions = MULTI_RINGS * MULTI_SECTORS;
        for (int row = 0; row < MULTI_SIZE; row++) {
            double altitude = thickness * row / (MULTI_SIZE - 1);
            for (int column = 0; column < MULTI_SIZE; column++) {
                double sunY = 2.0 * column / (MULTI_SIZE - 1) - 1;
                double sunX = Math.sqrt(Math.max(1 - sunY * sunY, 0));
                double[] second = new double[3];
                double[] transfer = new double[3];
                for (int i = 0; i < directions; i++) {
                    double y = 1 - 2 * (i / MULTI_SECTORS + 0.5) / MULTI_RINGS;
                    double phi = Math.PI * (i % MULTI_SECTORS + 0.5) / MULTI_SECTORS;
                    double cosTheta = Math.sqrt(1 - y * y) * Math.cos(phi) * sunX + y * sunY;
                    boolean ground = hitsGround(altitude, y);
                    double end = ground ? groundDistance(altitude, y) : topDistance(altitude, y, true);
                    double dt = end / MULTI_STEPS;
                    double[] through = {1, 1, 1};
                    for (int j = 0; j < MULTI_STEPS; j++) {
                        double t = (j + 0.5) * dt;
                        double h = Math.max(altitudeAt(altitude, y, t), 0);
                        medium(h);
                        transmittanceToSun(h, ((radius + altitude) * sunY + t * cosTheta) / (radius + h), toSun);
                        for (int c = 0; c < 3; c++) {
                            double step = Math.exp(-extinction[c] * dt);
                            double weight = through[c] * scattering[c] * (1 - step) / Math.max(extinction[c], 1e-9);
                            second[c] += weight * toSun[c] / (4 * Math.PI);
                            transfer[c] += weight;
                            through[c] *= step;
                        }
                    }
                    if (ground) {
                        double mu = ((radius + altitude) * sunY + end * cosTheta) / radius;
                        transmittanceToSun(0, mu, toSun);
                        for (int c = 0; c < 3; c++) {
                            second[c] += through[c] * toSun[c] * Math.max(mu, 0) * albedo[c] / Math.PI;
                        }
                    }
                }
                for (int c = 0; c < 3; c++) {
                    multiTable[(row * MULTI_SIZE + column) * 3 + c]
                            = second[c] / directions / (1 - transfer[c] / directions);
                }
            }
        }
    }

    private void medium(double h) {
        double gas = Math.exp(-h * rayleighDensity);
        double haze = Math.exp(-h * mieDensity);
        double layer = Math.max(0, 1 - Math.abs(h - ozoneAltitude) * ozoneDensity);
        for (int c = 0; c < 3; c++) {
            scattering[c] = rayleigh[c] * gas + mie[c] * haze;
            extinction[c] = rayleigh[c] * gas + mieExtinction[c] * haze + ozone[c] * layer;
        }
    }

    private void transmittanceToSun(double h, double mu, double[] result) {
        double sinHorizon = radius / (radius + h);
        double cosHorizon = -horizonDistance(h) / (radius + h);
        double softness = sinHorizon * sunAngularRadius;
        double visible = clamp((mu - cosHorizon + softness) / (2 * softness), 0, 1);
        visible = visible * visible * (3 - 2 * visible);
        if (visible == 0) {
            result[0] = result[1] = result[2] = 0;
            return;
        }
        if (h >= thickness) {
            double enter = topDistance(h, mu, false);
            if (topDistance(h, mu, true) <= enter) {
                result[0] = result[1] = result[2] = visible;
                return;
            }
            mu = ((radius + h) * mu + enter) / (radius + thickness);
            h = thickness;
        }
        double top = horizonDistance(thickness);
        double rho = horizonDistance(h);
        double min = thickness - h;
        double x = (topDistance(h, mu, true) - min) / (rho + top - min);
        lookup(transmittanceTable, TRANSMITTANCE_WIDTH, TRANSMITTANCE_HEIGHT, x, rho / top, result);
        for (int c = 0; c < 3; c++) {
            result[c] *= visible;
        }
    }

    private void multiScattering(double h, double sunHeight, double[] result) {
        lookup(multiTable, MULTI_SIZE, MULTI_SIZE, sunHeight * 0.5 + 0.5, h / thickness, result);
    }

    private static void lookup(double[] table, int width, int height, double u, double v, double[] result) {
        double x = clamp(u, 0, 1) * (width - 1);
        double y = clamp(v, 0, 1) * (height - 1);
        int x0 = Math.min((int) x, width - 2);
        int y0 = Math.min((int) y, height - 2);
        double fx = x - x0;
        double fy = y - y0;
        for (int c = 0; c < 3; c++) {
            int i = (y0 * width + x0) * 3 + c;
            double lower = table[i] + (table[i + 3] - table[i]) * fx;
            int j = i + width * 3;
            double upper = table[j] + (table[j + 3] - table[j]) * fx;
            result[c] = lower + (upper - lower) * fy;
        }
    }

    private double miePhase(double cosTheta) {
        double g2 = anisotropy * anisotropy;
        double base = 1 + g2 - 2 * anisotropy * cosTheta;
        return 3 / (8 * Math.PI) * (1 - g2) * (1 + cosTheta * cosTheta) / ((2 + g2) * base * Math.sqrt(base));
    }

    private double horizonDistance(double h) {
        return Math.sqrt(h * (2 * radius + h));
    }

    private double altitudeAt(double h, double mu, double t) {
        return Math.sqrt(Math.max((radius + h) * (radius + h) + 2 * (radius + h) * mu * t + t * t, 0)) - radius;
    }

    private double topDistance(double h, double mu, boolean exit) {
        double b = (radius + h) * mu;
        double disc = b * b + (radius + thickness) * (radius + thickness) - (radius + h) * (radius + h);
        if (disc < 0) {
            return 0;
        }
        return Math.max(exit ? Math.sqrt(disc) - b : -Math.sqrt(disc) - b, 0);
    }

    private double groundDistance(double h, double mu) {
        double b = (radius + h) * mu;
        double rho = horizonDistance(h);
        return Math.max(-b - Math.sqrt(Math.max(b * b - rho * rho, 0)), 0);
    }

    private boolean hitsGround(double h, double mu) {
        return mu < 0 && -(radius + h) * mu > horizonDistance(h);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void copy(Vector3f source, double[] target) {
        target[0] = source.x;
        target[1] = source.y;
        target[2] = source.z;
    }

    private static ColorRGBA color(double[] rgb, ColorRGBA store) {
        ColorRGBA result = store == null ? new ColorRGBA() : store;
        return result.set((float) rgb[0], (float) rgb[1], (float) rgb[2], 1f);
    }
}
