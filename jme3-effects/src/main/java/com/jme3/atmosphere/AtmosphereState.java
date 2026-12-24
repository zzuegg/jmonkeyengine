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

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingSphere;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Draws a physically based sky and lights the scene to match it.
 *
 * <pre>
 * AtmosphereState sky = new AtmosphereState(assetManager, sun);
 * sky.setSunAngles(30 * FastMath.DEG_TO_RAD, 10 * FastMath.DEG_TO_RAD);
 * stateManager.attach(sky);
 * // Optional: let distant objects fade into the sky.
 * filterPostProcessor.addFilter(new AerialPerspectiveFilter(sky.getAtmosphere()));
 * </pre>
 *
 * <p>With a {@link Atmosphere#setNightSky(NightSky) night sky}, the light of the
 * sun becomes the light of the moon after sunset. Shadows and all other effects
 * that use this light follow it.</p>
 *
 * <p>The sky is brighter than a screen can show, so add a tone mapping filter.
 * The sky is attached to the root node of a {@link SimpleApplication} and
 * follows the camera of its main view port. For other applications, override
 * {@link #getSkyParent(Application)}.</p>
 */
public class AtmosphereState extends BaseAppState {

    /** Movement of the sun that is worth baking the probe again, in radians. */
    private static final float PROBE_SUN_TOLERANCE = 0.5f * FastMath.DEG_TO_RAD;
    /** Movement of the camera that is worth baking the probe again, in kilometers. */
    private static final float PROBE_ALTITUDE_TOLERANCE = 0.5f;

    private final Atmosphere atmosphere;
    private final Geometry sky;
    private final DiskSwitch diskSwitch = new DiskSwitch();
    private DirectionalLight sun;
    private AmbientLight skyLight;
    private EnvironmentProbeControl skyProbe;
    private float sunDiskLimit = 1000f;
    private float lightingHeight = 0f;
    private boolean physicallyBasedLight = true;
    private ViewPort viewPort;

    // What the lights were last calculated for.
    private final Vector3f litSunDirection = new Vector3f();
    private final ColorRGBA litIlluminance = new ColorRGBA();
    private float litAltitude;
    private int litVersion;
    private List<Object> litMoon;

    // What the probe was last baked for.
    private final Vector3f bakedSunDirection = new Vector3f();
    private final ColorRGBA bakedIlluminance = new ColorRGBA();
    private float bakedAltitude;
    private int bakedVersion;
    private final Vector3f bakedLightDirection = new Vector3f();
    private List<Object> bakedMoon;

    /**
     * Creates the sky of the Earth.
     *
     * @param assetManager loads the shaders (not null)
     * @param sun the light that this state should point away from the sun and
     *     color to match the sky, or null for none (alias created)
     */
    public AtmosphereState(AssetManager assetManager, DirectionalLight sun) {
        this(assetManager, sun, new AtmosphereParameters());
    }

    /**
     * Creates the sky of any planet.
     *
     * @param assetManager loads the shaders (not null)
     * @param sun the light that this state should point away from the sun and
     *     color to match the sky, or null for none (alias created)
     * @param parameters describes the planet (not null, alias created)
     */
    public AtmosphereState(AssetManager assetManager, DirectionalLight sun, AtmosphereParameters parameters) {
        this(assetManager, sun, new Atmosphere(assetManager, parameters));
        if (sun != null) {
            atmosphere.setSunDirection(sun.getDirection().negate());
        }
    }

    /**
     * Creates the sky of an existing atmosphere, for example of a loaded
     * {@link CloudsFilter}. The sun stays where the atmosphere has it.
     *
     * @param assetManager loads the shaders (not null)
     * @param sun the light that this state should point away from the sun and
     *     color to match the sky, or null for none (alias created)
     * @param atmosphere the atmosphere to show (not null, alias created)
     */
    public AtmosphereState(AssetManager assetManager, DirectionalLight sun, Atmosphere atmosphere) {
        this.sun = sun;
        this.atmosphere = atmosphere;
        Material material = new Material(assetManager, "Common/MatDefs/Atmosphere/AtmosphereSky.j3md");
        material.setFloat("SunDiskLimit", 0f);
        sky = new Geometry("Atmosphere Sky", new FullscreenTriangle());
        sky.setMaterial(material);
        // Without an infinite bound the sky vanishes when the rest of the scene is out of view.
        sky.setModelBound(new BoundingSphere(Float.POSITIVE_INFINITY, Vector3f.ZERO));
        sky.setQueueBucket(RenderQueue.Bucket.Sky);
        sky.setCullHint(Spatial.CullHint.Never);
        sky.setShadowMode(RenderQueue.ShadowMode.Off);
    }

    /**
     * Returns the atmosphere, which holds the settings of the sun and the planet.
     *
     * @return the pre-existing instance (not null)
     */
    public Atmosphere getAtmosphere() {
        return atmosphere;
    }

    /**
     * Returns the geometry that draws the sky, for example to add it to the
     * scene of an environment probe.
     *
     * @return the pre-existing instance (not null)
     */
    public Geometry getSky() {
        return sky;
    }

    /**
     * Sets the position of the sun.
     *
     * @param azimuth the desired compass angle, from -Z (north) towards +X
     *     (east) (in radians)
     * @param elevation the desired angle above the horizon (in radians,
     *     negative at night)
     */
    public void setSunAngles(float azimuth, float elevation) {
        float horizontal = FastMath.cos(elevation);
        atmosphere.setSunDirection(new Vector3f(horizontal * FastMath.sin(azimuth), FastMath.sin(elevation),
                -horizontal * FastMath.cos(azimuth)));
    }

    /**
     * Changes the light that represents the sun.
     *
     * @param sun the light to control, or null for none (alias created)
     */
    public void setSun(DirectionalLight sun) {
        this.sun = sun;
        litVersion = 0;
    }

    /**
     * Lights physically based materials with this sky. The probe is baked
     * again whenever the sky has changed visibly. Attach the probe to the scene
     * as usual. Other objects may be tagged to appear in it too.
     *
     * @param skyProbe the probe to control, or null for none (alias created,
     *     default=null)
     */
    public void setSkyProbe(EnvironmentProbeControl skyProbe) {
        if (this.skyProbe != null) {
            this.skyProbe.untag(sky);
        }
        this.skyProbe = skyProbe;
        if (skyProbe != null) {
            skyProbe.tag(sky);
        }
        bakedVersion = 0;
    }

    /**
     * Changes the light that represents the sky for materials that do not use
     * light probes, such as Lighting.j3md. Use it together with
     * {@link #setPhysicallyBasedLight(boolean)}. An ambient light scales the
     * light of probes, so do not combine it with
     * {@link #setSkyProbe(EnvironmentProbeControl)}.
     *
     * @param skyLight the light to control, or null for none (alias created,
     *     default=null)
     */
    public void setSkyLight(AmbientLight skyLight) {
        this.skyLight = skyLight;
        litVersion = 0;
    }

    /**
     * Chooses the unit of the sun's light. Physically based materials divide
     * diffuse light by pi, but older ones such as Lighting.j3md do not and
     * would be too bright for the sky.
     *
     * @param physicallyBased true for PBRLighting.j3md, false for
     *     Lighting.j3md (default=true)
     */
    public void setPhysicallyBasedLight(boolean physicallyBased) {
        this.physicallyBasedLight = physicallyBased;
        litVersion = 0;
    }

    /**
     * Sets the height at which the lights are calculated. It does not follow
     * the camera, because the lights shine on the whole scene.
     *
     * @param height the desired height above the ground of the atmosphere (in
     *     world units, default=0)
     */
    public void setLightingHeight(float height) {
        this.lightingHeight = height;
    }

    /**
     * Limits the brightness of the sun's disk. The real value is tens of
     * thousands of times brighter than the sky, which makes bloom and
     * anti-aliasing unstable.
     *
     * <p>With 0, the disk of the moon and the stars of a {@link NightSky} are
     * hidden too, as in light probes.</p>
     *
     * @param limit the desired limit, or 0 to hide the disk (default=1000)
     */
    public void setSunDiskLimit(float limit) {
        if (!(limit >= 0f)) {
            throw new IllegalArgumentException("The limit must not be negative: " + limit);
        }
        sunDiskLimit = limit;
    }

    /**
     * Returns the node to which the sky is attached.
     *
     * @param app the application (not null)
     * @return the node (not null)
     */
    protected Node getSkyParent(Application app) {
        if (app instanceof SimpleApplication) {
            return ((SimpleApplication) app).getRootNode();
        }
        throw new IllegalStateException("Override getSkyParent() to use AtmosphereState without a SimpleApplication.");
    }

    @Override
    protected void initialize(Application app) {
        viewPort = app.getViewPort();
    }

    @Override
    protected void cleanup(Application app) {
        atmosphere.cleanup();
    }

    @Override
    protected void onEnable() {
        getSkyParent(getApplication()).attachChild(sky);
        viewPort.addProcessor(diskSwitch);
        updateLights();
    }

    @Override
    protected void onDisable() {
        sky.removeFromParent();
        viewPort.removeProcessor(diskSwitch);
    }

    @Override
    public void update(float tpf) {
        updateLights();
    }

    @Override
    public void render(RenderManager rm) {
        // This runs before all view ports, so none of them sees an outdated sky.
        atmosphere.update(rm, viewPort.getCamera());
        atmosphere.applyToSky(sky.getMaterial());
        updateProbe();
    }

    private void updateProbe() {
        if (skyProbe == null) {
            return;
        }
        float altitude = atmosphere.toAltitude(viewPort.getCamera().getLocation().y);
        Vector3f direction = atmosphere.getSunDirection(null);
        ColorRGBA illuminance = atmosphere.getSunIlluminance(null);
        Vector3f light = atmosphere.getLightDirection(null);
        NightSky night = atmosphere.getNightSky();
        List<Object> moon = night == null ? null : Arrays.asList(night.getMoonBrightness(), night.getStarBrightness());
        int version = atmosphere.getParameters().getVersion();
        if (bakedVersion == version && direction.distance(bakedSunDirection) < PROBE_SUN_TOLERANCE
                && light.distance(bakedLightDirection) < PROBE_SUN_TOLERANCE && Objects.equals(moon, bakedMoon)
                && illuminance.equals(bakedIlluminance)
                && Math.abs(altitude - bakedAltitude) < PROBE_ALTITUDE_TOLERANCE) {
            return;
        }
        bakedVersion = version;
        bakedSunDirection.set(direction);
        bakedIlluminance.set(illuminance);
        bakedAltitude = altitude;
        bakedLightDirection.set(light);
        bakedMoon = moon;
        skyProbe.rebake();
    }

    private void updateLights() {
        float height = atmosphere.getGroundHeight() + lightingHeight;
        float altitude = atmosphere.toAltitude(height);
        Vector3f direction = atmosphere.getSunDirection(null);
        ColorRGBA illuminance = atmosphere.getSunIlluminance(null);
        NightSky night = atmosphere.getNightSky();
        List<Object> moon = night == null ? null : Arrays.asList(night.getMoonDirection(null), night.getMoonBrightness());
        int version = atmosphere.getParameters().getVersion();
        if (litVersion == version && direction.equals(litSunDirection) && illuminance.equals(litIlluminance)
                && altitude == litAltitude && Objects.equals(moon, litMoon)) {
            return;
        }
        litVersion = version;
        litSunDirection.set(direction);
        litIlluminance.set(illuminance);
        litAltitude = altitude;
        litMoon = moon;
        if (sun != null) {
            sun.setDirection(atmosphere.getLightDirection(null).negateLocal());
            ColorRGBA color = atmosphere.getLightColor(height, null);
            if (!physicallyBasedLight) {
                color.multLocal(FastMath.INV_PI);
            }
            sun.setColor(color);
        }
        if (skyLight != null) {
            skyLight.setColor(atmosphere.getSkyLightColor(height, null));
        }
    }

    /**
     * Shows the sun's disk in the main view port only. In a probe it would
     * count the sunlight twice.
     */
    private class DiskSwitch implements SceneProcessor {

        private boolean initialized;

        @Override
        public void initialize(RenderManager rm, ViewPort vp) {
            initialized = true;
        }

        @Override
        public void reshape(ViewPort vp, int w, int h) {
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void preFrame(float tpf) {
        }

        @Override
        public void postQueue(RenderQueue rq) {
            sky.getMaterial().setFloat("SunDiskLimit", sunDiskLimit);
        }

        @Override
        public void postFrame(FrameBuffer out) {
            sky.getMaterial().setFloat("SunDiskLimit", 0f);
        }

        @Override
        public void cleanup() {
            initialized = false;
        }

        @Override
        public void setProfiler(AppProfiler profiler) {
        }
    }
}
