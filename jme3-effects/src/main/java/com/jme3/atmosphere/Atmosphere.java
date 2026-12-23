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

    private AtmosphereParameters parameters;
    private AtmosphereModel model;
    private Vector3f sunDirection = new Vector3f(0.4f, 0.6f, 0.4f).normalizeLocal();
    private ColorRGBA sunIlluminance = new ColorRGBA(10f, 10f, 10f, 1f);
    private float unitsPerKilometer = 1000f;
    private float groundHeight = 0f;

    private LutPass transmittance;
    private LutPass multiScattering;
    private LutPass skyView;
    private int tableVersion;
    private int skyVersion;
    private float skyAltitude;
    private float skySunHeight;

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
        return applyIlluminance(result, (float) (1.0 / Math.PI));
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
            applyViewTo(material, altitude);
            skyView.render(renderManager);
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
        applyViewTo(material, skyAltitude);
        material.setVector3("SunIlluminance", illuminanceVector());
        material.setTexture("TransmittanceLut", transmittance.getTexture());
        material.setTexture("SkyViewLut", skyView.getTexture());
    }

    void applyTransmittanceTo(Material material) {
        material.setTexture("TransmittanceLut", transmittance.getTexture());
    }

    void applyTablesTo(Material material) {
        applyTransmittanceTo(material);
        material.setTexture("MultiScatteringLut", multiScattering.getTexture());
    }

    void applyViewTo(Material material, float altitude) {
        material.setFloat("CameraAltitude", altitude);
        material.setVector3("SunDirection", sunDirection.clone());
    }

    Vector3f illuminanceVector() {
        return new Vector3f(sunIlluminance.r, sunIlluminance.g, sunIlluminance.b);
    }

    /**
     * Frees the tables. The next update renders them again.
     */
    public void cleanup() {
        transmittance.cleanup();
        multiScattering.cleanup();
        skyView.cleanup();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(parameters, "parameters", null);
        oc.write(sunDirection, "sunDirection", null);
        oc.write(sunIlluminance, "sunIlluminance", null);
        oc.write(unitsPerKilometer, "unitsPerKilometer", 1000f);
        oc.write(groundHeight, "groundHeight", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        parameters = (AtmosphereParameters) ic.readSavable("parameters", null);
        sunDirection = (Vector3f) ic.readSavable("sunDirection", sunDirection);
        sunIlluminance = (ColorRGBA) ic.readSavable("sunIlluminance", sunIlluminance);
        unitsPerKilometer = ic.readFloat("unitsPerKilometer", 1000f);
        groundHeight = ic.readFloat("groundHeight", 0f);
        createTables(im.getAssetManager());
    }
}
