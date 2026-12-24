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

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.shader.VarType;
import java.io.IOException;
import java.util.Collection;

/**
 * Renders the lookup tables of a physically based sky and passes them to
 * materials.
 *
 * <p>This class knows nothing about scenes, filters or view ports. Most
 * applications use {@link AtmosphereState} instead. The tables are only
 * rendered again when something they depend on has changed.</p>
 */
public class Atmosphere implements Savable {

    /** Relative change of altitude that is too small to see. */
    private static final float ALTITUDE_TOLERANCE = 1e-3f;
    /** Lowest altitude in kilometers, where the horizon is still well defined. */
    private static final float MIN_ALTITUDE = 0.5e-3f;
    /** The sine of the sun's height at which the moon takes its place. Both are dark there, so that nothing jumps. */
    private static final float NIGHTFALL = -0.14f;
    private static final float DUSK = 0.04f;
    private static final float MOONRISE = 0.06f;

    /** What only a sky with a {@link NightSky} has. */
    private static final String[] NIGHT_PARAMETERS = {"StarBrightness", "StarRotation", "MoonDirection",
        "MoonAngularRadius", "MoonIlluminance", "MoonViewLut"};

    private AtmosphereParameters parameters;
    private AtmosphereModel model;
    private Vector3f sunDirection = new Vector3f(0.4f, 0.6f, 0.4f).normalizeLocal();
    private ColorRGBA sunIlluminance = new ColorRGBA(10f, 10f, 10f, 1f);
    private float unitsPerKilometer = 1000f;
    private float groundHeight = 0f;
    private NightSky nightSky;

    private LutPass transmittance;
    private LutPass multiScattering;
    private LutPass skyView;
    private int tableVersion;
    private int skyVersion;
    private float skyAltitude;
    private float skySunHeight;
    private LutPass moonView;
    private int moonVersion;
    private float moonAltitude;
    private float moonHeight;

    /**
     * Creates the atmosphere of the Earth.
     *
     * @param assetManager loads the shaders (not null)
     */
    public Atmosphere(AssetManager assetManager) {
        this(assetManager, new AtmosphereParameters());
    }

    /**
     * Creates an atmosphere.
     *
     * @param assetManager loads the shaders (not null)
     * @param parameters describes the planet (not null, alias created)
     */
    public Atmosphere(AssetManager assetManager, AtmosphereParameters parameters) {
        this.parameters = parameters;
        createTables(assetManager);
    }

    /**
     * For serialization only. Do not use.
     */
    protected Atmosphere() {
    }

    private void createTables(AssetManager assetManager) {
        model = new AtmosphereModel(parameters);
        transmittance = new LutPass(assetManager, "Transmittance", 256, 64);
        multiScattering = new LutPass(assetManager, "MultiScattering", 32, 32);
        multiScattering.getMaterial().setTexture("TransmittanceLut", transmittance.getTexture());
        skyView = new LutPass(assetManager, "SkyView", 256, 144);
        applyTablesTo(skyView.getMaterial());
        moonView = new LutPass(assetManager, "SkyView", 256, 144);
        applyTablesTo(moonView.getMaterial());
    }

    /**
     * Tests whether a renderer can draw an atmosphere. It takes OpenGL 3.2, or
     * OpenGL ES 3.0 with floating-point color buffers.
     *
     * @param renderer the renderer to test (not null)
     * @return true if it can, otherwise false
     */
    public static boolean isSupported(Renderer renderer) {
        Collection<Caps> caps = renderer.getCaps();
        return caps.contains(Caps.HalfFloatColorBufferRGBA)
                && (caps.contains(Caps.GLSL150) || caps.contains(Caps.OpenGLES30));
    }

    /**
     * Returns the description of the planet. Changes to it take effect in the
     * next frame.
     *
     * @return the pre-existing instance (not null)
     */
    public AtmosphereParameters getParameters() {
        return parameters;
    }

    /**
     * Returns the CPU version of this atmosphere.
     *
     * @return the pre-existing instance (not null)
     */
    public AtmosphereModel getModel() {
        return model;
    }

    /**
     * Returns the direction towards the sun.
     *
     * @param store storage for the result, or null for a new vector
     * @return the direction (length 1)
     */
    public Vector3f getSunDirection(Vector3f store) {
        return store == null ? sunDirection.clone() : store.set(sunDirection);
    }

    /**
     * Sets the direction towards the sun, which is the opposite of the
     * direction of its light.
     *
     * @param direction the desired direction in world space (not zero, unaffected)
     */
    public void setSunDirection(Vector3f direction) {
        if (!Vector3f.isValidVector(direction) || direction.lengthSquared() == 0f) {
            throw new IllegalArgumentException("Not a direction: " + direction);
        }
        sunDirection.set(direction).normalizeLocal();
    }

    /**
     * Returns the strength of the sun outside the atmosphere.
     *
     * @param store storage for the result, or null for a new color
     * @return the linear color
     */
    public ColorRGBA getSunIlluminance(ColorRGBA store) {
        return store == null ? sunIlluminance.clone() : store.set(sunIlluminance);
    }

    /**
     * Sets the strength of the sun outside the atmosphere, in the unit of a
     * light's color. The sky is brightened to match.
     *
     * @param illuminance the desired linear color (unaffected, default=(10,10,10,1))
     */
    public void setSunIlluminance(ColorRGBA illuminance) {
        sunIlluminance.set(illuminance);
    }

    /**
     * Returns the moon and the stars.
     *
     * @return the pre-existing instance, or null if the sky has none
     */
    public NightSky getNightSky() {
        return nightSky;
    }

    /**
     * Adds a moon and stars, which light the scene after sunset.
     *
     * @param nightSky the desired moon and stars, or null for none (alias created,
     *     default=null)
     */
    public void setNightSky(NightSky nightSky) {
        this.nightSky = nightSky;
    }

    /**
     * Tells whether the moon has taken the place of the sun as the light of the
     * scene, the clouds and the haze. This is never so without a
     * {@link #setNightSky(NightSky) night sky}.
     *
     * @return true for the moon, false for the sun
     */
    public boolean isMoonlit() {
        return hasMoon() && sunDirection.y < NIGHTFALL;
    }

    private boolean hasMoon() {
        return nightSky != null && nightSky.getMoonBrightness() > 0f;
    }

    /**
     * Returns the direction towards the light of the scene, which is the sun, or
     * the moon if {@link #isMoonlit()}. A {@link com.jme3.light.DirectionalLight}
     * needs the opposite direction.
     *
     * @param store storage for the result, or null for a new vector
     * @return the direction (length 1)
     */
    public Vector3f getLightDirection(Vector3f store) {
        return isMoonlit() ? nightSky.getMoonDirection(store) : getSunDirection(store);
    }

    /**
     * Calculates the color of the light of the scene, which is the sun, or the
     * moon if {@link #isMoonlit()}. See {@link #getSunLightColor(float, ColorRGBA)}
     * for its unit.
     *
     * @param worldHeight a Y coordinate
     * @param store storage for the result, or null for a new color
     * @return the color
     */
    public ColorRGBA getLightColor(float worldHeight, ColorRGBA store) {
        if (!isMoonlit()) {
            return getSunLightColor(worldHeight, store);
        }
        ColorRGBA result = model.getSunTransmittance(toAltitude(worldHeight),
                nightSky.getMoonDirection(null).y, store);
        Vector3f moon = moonIlluminance();
        return result.set(result.r * moon.x, result.g * moon.y, result.b * moon.z, 1f);
    }

    /** Returns the light of the moon outside the atmosphere. By day it is 0, because nobody would see it. */
    private Vector3f moonIlluminance() {
        if (!hasMoon()) {
            return new Vector3f();
        }
        float night = smoothstep((NIGHTFALL - sunDirection.y) / MOONRISE);
        float phase = 0.5f - 0.5f * sunDirection.dot(nightSky.getMoonDirection(null));
        return illuminanceVector().multLocal(night * phase * nightSky.getMoonBrightness());
    }

    private static float smoothstep(float value) {
        float x = Math.min(Math.max(value, 0f), 1f);
        return x * x * (3f - 2f * x);
    }

    /**
     * Returns the scale of the scene.
     *
     * @return the number of world units in a kilometer
     */
    public float getUnitsPerKilometer() {
        return unitsPerKilometer;
    }

    /**
     * Sets the scale of the scene. A low value makes distances look larger.
     *
     * @param units the desired number of world units in a kilometer (&gt;0,
     *     default=1000)
     */
    public void setUnitsPerKilometer(float units) {
        if (!(units > 0f)) {
            throw new IllegalArgumentException("The scale must be positive: " + units);
        }
        this.unitsPerKilometer = units;
    }

    /**
     * Returns the world space height of the planet's ground.
     *
     * @return the Y coordinate
     */
    public float getGroundHeight() {
        return groundHeight;
    }

    /**
     * Sets the world space height of the planet's ground, usually the sea level.
     *
     * @param height the desired Y coordinate (default=0)
     */
    public void setGroundHeight(float height) {
        this.groundHeight = height;
    }

    /**
     * Converts a height in the scene to an altitude in the atmosphere.
     *
     * @param worldHeight a Y coordinate
     * @return the altitude (in kilometers, at least half a meter)
     */
    public float toAltitude(float worldHeight) {
        return Math.max((worldHeight - groundHeight) / unitsPerKilometer, MIN_ALTITUDE);
    }

    /**
     * Calculates the color that the sun's light has at a height of the scene,
     * for use in a {@link com.jme3.light.DirectionalLight}. It suits materials that
     * divide diffuse light by pi, such as PBRLighting.j3md. Divide it by pi for
     * those that do not, such as Lighting.j3md.
     *
     * @param worldHeight a Y coordinate
     * @param store storage for the result, or null for a new color
     * @return the color, which is black at night
     */
    public ColorRGBA getSunLightColor(float worldHeight, ColorRGBA store) {
        ColorRGBA result = model.getSunTransmittance(toAltitude(worldHeight), sunDirection.y, store);
        return applyIlluminance(result, 1f);
    }

    /**
     * Calculates the average color of the sky and the sunlit ground at a height
     * of the scene, for use in an {@link com.jme3.light.AmbientLight}.
     *
     * @param worldHeight a Y coordinate
     * @param store storage for the result, or null for a new color
     * @return the color
     */
    public ColorRGBA getSkyLightColor(float worldHeight, ColorRGBA store) {
        ColorRGBA result = model.getAverageIrradiance(toAltitude(worldHeight), sunDirection, store);
        // An ambient light is multiplied by the surface color without the division by pi of a diffuse surface.
        float scale = (float) (1.0 / Math.PI);
        applyIlluminance(result, scale);
        if (isMoonlit()) {
            Vector3f moon = moonIlluminance();
            ColorRGBA light = model.getAverageIrradiance(toAltitude(worldHeight), nightSky.getMoonDirection(null), null);
            result.set(result.r + light.r * moon.x * scale, result.g + light.g * moon.y * scale,
                    result.b + light.b * moon.z * scale, 1f);
        }
        return result;
    }

    private ColorRGBA applyIlluminance(ColorRGBA color, float scale) {
        return color.set(color.r * sunIlluminance.r * scale, color.g * sunIlluminance.g * scale,
                color.b * sunIlluminance.b * scale, 1f);
    }

    /**
     * Renders the tables that are out of date. This changes the current frame
     * buffer and camera, so call it from
     * {@link com.jme3.post.SceneProcessor#preFrame(float)} or set both again.
     *
     * @param renderManager the render manager (not null)
     * @param camera the camera that views the sky (not null, unaffected)
     */
    public void update(RenderManager renderManager, Camera camera) {
        updateTables(renderManager);
        float altitude = toAltitude(camera.getLocation().y);
        boolean moved = Math.abs(altitude - skyAltitude) > skyAltitude * ALTITUDE_TOLERANCE;
        if (skyView.isLost() || skyVersion != tableVersion || moved || skySunHeight != sunDirection.y) {
            skyVersion = tableVersion;
            skyAltitude = altitude;
            skySunHeight = sunDirection.y;
            Material material = skyView.getMaterial();
            parameters.applyTo(material);
            applyViewTo(material, altitude, sunDirection);
            skyView.render(renderManager);
        }
        if (isMoonlit()) {
            Vector3f moon = nightSky.getMoonDirection(null);
            moved = Math.abs(altitude - moonAltitude) > moonAltitude * ALTITUDE_TOLERANCE;
            if (moonView.isLost() || moonVersion != tableVersion || moved || moonHeight != moon.y) {
                moonVersion = tableVersion;
                moonAltitude = altitude;
                moonHeight = moon.y;
                parameters.applyTo(moonView.getMaterial());
                applyViewTo(moonView.getMaterial(), altitude, moon);
                moonView.render(renderManager);
            }
        }
    }

    /**
     * Renders the tables that depend on neither the view nor the sun.
     */
    void updateTables(RenderManager renderManager) {
        if (transmittance.isLost() || multiScattering.isLost() || tableVersion != parameters.getVersion()) {
            tableVersion = parameters.getVersion();
            parameters.applyTo(transmittance.getMaterial());
            transmittance.render(renderManager);
            parameters.applyTo(multiScattering.getMaterial());
            multiScattering.render(renderManager);
        }
    }

    /**
     * Configures a material that uses AtmosphereSky.j3md. Call it once per
     * frame, after {@link #update(RenderManager, Camera)}.
     *
     * @param material the material to modify (not null)
     */
    public void applyToSky(Material material) {
        parameters.applyTo(material);
        applyViewTo(material, skyAltitude, sunDirection);
        material.setVector3("SunIlluminance", illuminanceVector());
        material.setTexture("TransmittanceLut", transmittance.getTexture());
        material.setTexture("SkyViewLut", skyView.getTexture());
        if (nightSky == null) {
            if (material.getParam("StarBrightness") != null) {
                for (String name : NIGHT_PARAMETERS) {
                    material.clearParam(name);
                }
            }
            return;
        }
        material.setFloat("StarBrightness", nightSky.getStarBrightness());
        material.setParam("StarRotation", VarType.Matrix3, nightSky.getStarRotation(null).toRotationMatrix());
        material.setVector3("MoonDirection", nightSky.getMoonDirection(null));
        material.setFloat("MoonAngularRadius", hasMoon() ? nightSky.getMoonAngularRadius() : 0f);
        material.setVector3("MoonIlluminance", moonIlluminance());
        // Before the first moonlight there is no table yet, and nothing to add either.
        if (isMoonlit()) {
            material.setTexture("MoonViewLut", moonView.getTexture());
        } else if (material.getParam("MoonViewLut") != null) {
            material.clearParam("MoonViewLut");
        }
    }

    void applyTransmittanceTo(Material material) {
        material.setTexture("TransmittanceLut", transmittance.getTexture());
    }

    void applyTablesTo(Material material) {
        applyTransmittanceTo(material);
        material.setTexture("MultiScatteringLut", multiScattering.getTexture());
    }

    /** Configures a material that knows only one light, which is the sun or the moon. */
    void applyViewTo(Material material, float altitude) {
        applyViewTo(material, altitude, getLightDirection(null));
    }

    private static void applyViewTo(Material material, float altitude, Vector3f sun) {
        material.setFloat("CameraAltitude", altitude);
        material.setVector3("SunDirection", sun.clone());
    }

    /** Returns the strength of the light in {@link #applyViewTo(Material, float)}. */
    Vector3f lightIlluminanceVector() {
        if (!hasMoon()) {
            return illuminanceVector();
        }
        return isMoonlit() ? moonIlluminance()
                : illuminanceVector().multLocal(smoothstep((sunDirection.y - NIGHTFALL) / DUSK));
    }

    private Vector3f illuminanceVector() {
        return new Vector3f(sunIlluminance.r, sunIlluminance.g, sunIlluminance.b);
    }

    /**
     * Frees the tables. The next update renders them again.
     */
    public void cleanup() {
        transmittance.cleanup();
        multiScattering.cleanup();
        skyView.cleanup();
        moonView.cleanup();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(parameters, "parameters", null);
        oc.write(sunDirection, "sunDirection", null);
        oc.write(sunIlluminance, "sunIlluminance", null);
        oc.write(unitsPerKilometer, "unitsPerKilometer", 1000f);
        oc.write(groundHeight, "groundHeight", 0f);
        oc.write(nightSky, "nightSky", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        parameters = (AtmosphereParameters) ic.readSavable("parameters", null);
        sunDirection = (Vector3f) ic.readSavable("sunDirection", sunDirection);
        sunIlluminance = (ColorRGBA) ic.readSavable("sunIlluminance", sunIlluminance);
        unitsPerKilometer = ic.readFloat("unitsPerKilometer", 1000f);
        groundHeight = ic.readFloat("groundHeight", 0f);
        nightSky = (NightSky) ic.readSavable("nightSky", null);
        createTables(im.getAssetManager());
    }
}
