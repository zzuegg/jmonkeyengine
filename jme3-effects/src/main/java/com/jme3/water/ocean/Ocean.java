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

import com.jme3.atmosphere.Atmosphere;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.light.DirectionalLight;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * An ocean: its waves, the color of its water, and how it is drawn.
 * <p>
 * Show it with an {@link OceanTechnique} in a frame graph, or with an
 * {@link OceanFilter}. Several views can show the same ocean, for example in a
 * split screen. Changes to the settings show in the next frame.
 * <p>
 * One unit of length is taken to be 1 meter.
 */
public class Ocean implements Savable {

    private OceanWaves waves = new OceanWaves();
    private Vector3f absorption = WaterType.OpenOcean.getAbsorption();
    private Vector3f scattering = WaterType.OpenOcean.getScattering();
    private float speed = 1f;
    private float foamAmount = 1f;
    private float foamLifetime = 6f;
    private float foamTextureLength = 7f;
    private float shoreFoamDepth = 0.5f;
    private float refractionStrength = 1f;
    private float hazeDistance = 15_000f;
    private Atmosphere atmosphere;
    private float causticsStrength = 0.7f;
    private boolean reflectObjects = true;
    private float reflectionScale = 0.5f;
    private float shadowDistance = 0f;
    private int shadowMapSize = 1024;
    private Texture foamTexture;

    private final List<Geometry> dryVolumes = new ArrayList<>();
    private DirectionalLight sun;
    private Spatial reflectionScene;
    private final Set<Object> viewsThisFrame = Collections.newSetFromMap(new WeakHashMap<>());

    /**
     * Instantiates an ocean with moderate waves at height 0.
     */
    public Ocean() {
    }

    /**
     * Instantiates an ocean with the specified waves.
     *
     * @param waves the waves to draw (not null, alias created)
     */
    public Ocean(OceanWaves waves) {
        if (waves == null) {
            throw new IllegalArgumentException("waves cannot be null.");
        }
        this.waves = waves;
    }

    /**
     * Returns the waves, with the settings for wind, wave shape and sea level.
     *
     * @return the pre-existing instance (not null)
     */
    public OceanWaves getWaves() {
        return waves;
    }

    /**
     * Sets the color and clarity of the water.
     *
     * @param type a typical kind of water (not null, default=OpenOcean)
     */
    public void setWaterType(WaterType type) {
        setAbsorption(type.getAbsorption());
        setScattering(type.getScattering());
    }

    /**
     * @return the share of light absorbed per unit of length, by color (a copy)
     */
    public Vector3f getAbsorption() {
        return absorption.clone();
    }

    /**
     * Sets how much light the water absorbs. The color that is absorbed least
     * becomes the color of the water.
     *
     * @param absorption the share per unit of length in red, green and blue
     * (not null, each &gt;0, unaffected)
     */
    public void setAbsorption(Vector3f absorption) {
        if (!(absorption.x > 0f && absorption.y > 0f && absorption.z > 0f)) {
            throw new IllegalArgumentException("absorption must be positive: " + absorption);
        }
        this.absorption = absorption.clone();
    }

    /**
     * @return the share of light scattered per unit of length, by color (a copy)
     */
    public Vector3f getScattering() {
        return scattering.clone();
    }

    /**
     * Sets how much light the water scatters. More scattering makes it brighter
     * and murkier.
     *
     * @param scattering the share per unit of length in red, green and blue
     * (not null, each &ge;0, unaffected)
     */
    public void setScattering(Vector3f scattering) {
        if (!(scattering.x >= 0f && scattering.y >= 0f && scattering.z >= 0f)) {
            throw new IllegalArgumentException("scattering cannot be negative: " + scattering);
        }
        this.scattering = scattering.clone();
    }

    /**
     * @return the speed of time for the waves
     */
    public float getSpeed() {
        return speed;
    }

    /**
     * Sets the speed of time for the waves. With 0 the ocean leaves the time
     * alone, so that the application can control it with
     * {@link OceanWaves#setTime(double)}, for example to match a server.
     *
     * @param speed the factor (&ge;0, default=1)
     */
    public void setSpeed(float speed) {
        requireNotNegative(speed, "speed");
        this.speed = speed;
    }

    /**
     * @return the factor applied to the area covered by whitecaps
     */
    public float getFoamAmount() {
        return foamAmount;
    }

    /**
     * Scales the area covered by breaking waves. 1 is realistic for the wind.
     *
     * @param foamAmount the factor (&ge;0, default=1)
     */
    public void setFoamAmount(float foamAmount) {
        requireNotNegative(foamAmount, "foamAmount");
        this.foamAmount = foamAmount;
    }

    /**
     * @return the time in which foam fades to about a third (in seconds)
     */
    public float getFoamLifetime() {
        return foamLifetime;
    }

    /**
     * Sets how long foam stays after a wave broke.
     *
     * @param seconds the time to fade to about a third (in seconds, &gt;0, default=6)
     */
    public void setFoamLifetime(float seconds) {
        requirePositive(seconds, "foamLifetime");
        foamLifetime = seconds;
    }

    /**
     * Sets the look of the foam.
     *
     * @param foamTexture a repeating pattern, bright where foam is dense
     * (alias created), or null for the default
     * @param length the length after which the pattern repeats (in world units, &gt;0, default=7)
     */
    public void setFoamTexture(Texture foamTexture, float length) {
        requirePositive(length, "length");
        this.foamTexture = foamTexture;
        foamTextureLength = length;
    }

    /**
     * @return the pattern of the foam (the pre-existing instance), or null for
     * the default
     */
    public Texture getFoamTexture() {
        return foamTexture;
    }

    /**
     * @return the length after which the pattern of the foam repeats (in world units)
     */
    public float getFoamTextureLength() {
        return foamTextureLength;
    }

    /**
     * @return the depth of water in which foam appears along the shore
     */
    public float getShoreFoamDepth() {
        return shoreFoamDepth;
    }

    /**
     * Sets the depth of water in which foam appears along the shore and around
     * objects.
     *
     * @param depth the depth (in world units, 0 for no foam, default=0.5)
     */
    public void setShoreFoamDepth(float depth) {
        requireNotNegative(depth, "shoreFoamDepth");
        shoreFoamDepth = depth;
    }

    /**
     * @return how much waves distort what is behind them
     */
    public float getRefractionStrength() {
        return refractionStrength;
    }

    /**
     * Sets how much waves distort what is behind them.
     *
     * @param strength between 0 for none and 1 for realistic (default=1)
     */
    public void setRefractionStrength(float strength) {
        if (!(strength >= 0f && strength <= 1f)) {
            throw new IllegalArgumentException("strength must be between 0 and 1: " + strength);
        }
        refractionStrength = strength;
    }

    /**
     * @return the distance at which the sea has mostly faded into the sky
     */
    public float getHazeDistance() {
        return hazeDistance;
    }

    /**
     * Sets the distance at which the sea has mostly faded into the sky. This has
     * no effect while there is an {@link #setAtmosphere(Atmosphere) atmosphere}.
     *
     * @param distance the distance (in world units, &gt;0, default=15000)
     */
    public void setHazeDistance(float distance) {
        requirePositive(distance, "hazeDistance");
        hazeDistance = distance;
    }

    /**
     * @return the atmosphere that dims the distant sea (the pre-existing
     * instance), or null for a simple haze
     */
    public Atmosphere getAtmosphere() {
        return atmosphere;
    }

    /**
     * Gives the distant sea the same air as the sky and the land.
     * <p>
     * Draw the ocean after the air over the rest of the scene has been added:
     * a frame graph does so by itself. In a filter chain, add an
     * {@link com.jme3.atmosphere.AerialPerspectiveFilter} before the
     * {@link OceanFilter}.
     *
     * @param atmosphere the atmosphere, for example
     * {@link com.jme3.atmosphere.AtmosphereState#getAtmosphere()} (alias
     * created), or null for a simple haze (default=null)
     */
    public void setAtmosphere(Atmosphere atmosphere) {
        this.atmosphere = atmosphere;
    }

    /**
     * @return the contrast of the light that waves focus on the ground
     */
    public float getCausticsStrength() {
        return causticsStrength;
    }

    /**
     * Sets the contrast of the moving pattern of light that waves focus on
     * whatever is below the surface.
     *
     * @param strength between 0 for none and 1 for full contrast (default=0.7)
     */
    public void setCausticsStrength(float strength) {
        if (!(strength >= 0f && strength <= 1f)) {
            throw new IllegalArgumentException("strength must be between 0 and 1: " + strength);
        }
        causticsStrength = strength;
    }

    /**
     * @return true if the sea mirrors the scene, not only the sky
     */
    public boolean isReflectObjects() {
        return reflectObjects;
    }

    /**
     * Sets whether the sea mirrors the scene in addition to the sky. This
     * renders the scene a second time, so turn it off if there is nothing close
     * to the water.
     *
     * @param reflectObjects true to mirror the scene (default=true)
     */
    public void setReflectObjects(boolean reflectObjects) {
        this.reflectObjects = reflectObjects;
    }

    /**
     * Sets which part of the scene is mirrored.
     *
     * @param scene the root of that part (alias created) or null for everything
     * (default=null)
     */
    public void setReflectionScene(Spatial scene) {
        reflectionScene = scene;
    }

    /**
     * @return the root of the part that is mirrored (the pre-existing instance),
     * or null for everything
     */
    public Spatial getReflectionScene() {
        return reflectionScene;
    }

    /**
     * @return the size of the mirrored picture relative to the view
     */
    public float getReflectionScale() {
        return reflectionScale;
    }

    /**
     * Sets the resolution of the mirrored scene.
     *
     * @param scale the size relative to the view (&gt;0, &le;1, default=0.5)
     */
    public void setReflectionScale(float scale) {
        if (!(scale > 0f && scale <= 1f)) {
            throw new IllegalArgumentException("scale must be above 0 and at most 1: " + scale);
        }
        reflectionScale = scale;
    }

    /**
     * @return how far from the eye there are shadows on the sea (in world
     * units), or 0 for no shadows
     */
    public float getShadowDistance() {
        return shadowDistance;
    }

    /**
     * Sets how far from the eye objects cast shadows on the sea and into the
     * water. These are the objects that have {@link
     * com.jme3.renderer.queue.RenderQueue.ShadowMode#Cast} or
     * {@link com.jme3.renderer.queue.RenderQueue.ShadowMode#CastAndReceive}. A
     * shorter distance makes the shadows sharper.
     * <p>
     * This works with and without a shadow renderer. The ground below the water
     * is part of the scene, so its shadows come from that renderer.
     *
     * @param distance the distance (in world units), or 0 for no shadows
     * (default=0)
     */
    public void setShadowDistance(float distance) {
        requireNotNegative(distance, "shadowDistance");
        shadowDistance = distance;
    }

    /**
     * @return the width and height of each of the 3 shadow maps (in texels)
     */
    public int getShadowMapSize() {
        return shadowMapSize;
    }

    /**
     * Sets the resolution of the shadows on the sea.
     *
     * @param size the width and height of each of the 3 shadow maps (in texels,
     * a power of two between 64 and 4096, default=1024)
     */
    public void setShadowMapSize(int size) {
        if (size < 64 || size > 4096 || !FastMath.isPowerOfTwo(size)) {
            throw new IllegalArgumentException(
                    "shadowMapSize must be a power of two between 64 and 4096: " + size);
        }
        shadowMapSize = size;
    }

    /**
     * Keeps the water out of a volume, for example the inside of a boat.
     * {@link HullVolume#attachTo(com.jme3.scene.Node)} finds that of a model.
     * <p>
     * The volume moves with the scene graph, and has an effect while it is part
     * of a scene that is shown together with the ocean. It isn't saved with the
     * ocean.
     *
     * @param volume a closed mesh whose triangles face outward. It doesn't have
     * to be visible. (not null, alias created)
     */
    public void addDryVolume(Geometry volume) {
        if (volume == null) {
            throw new IllegalArgumentException("volume cannot be null.");
        }
        if (!dryVolumes.contains(volume)) {
            dryVolumes.add(volume);
        }
    }

    /**
     * Lets the water into a volume again.
     *
     * @param volume the volume to remove
     * @return true if it was there
     */
    public boolean removeDryVolume(Geometry volume) {
        return dryVolumes.remove(volume);
    }

    /**
     * @return the volumes that the water is kept out of (an unmodifiable view)
     */
    public List<Geometry> getDryVolumes() {
        return Collections.unmodifiableList(dryVolumes);
    }

    /**
     * Selects the light that is the sun.
     *
     * @param sun the light (alias created) or null to use the first directional
     * light in the scene (default=null)
     */
    public void setSun(DirectionalLight sun) {
        this.sun = sun;
    }

    /**
     * @return the light that is the sun (the pre-existing instance), or null if
     * it is the first directional light in the scene
     */
    public DirectionalLight getSun() {
        return sun;
    }

    /**
     * Moves the waves on by one frame. All views that show this ocean call it in
     * each frame, but only one of them moves the time.
     *
     * @param view the caller (not null)
     * @param tpf the time since the last frame (in seconds)
     */
    void advance(Object view, float tpf) {
        if (viewsThisFrame.isEmpty() || viewsThisFrame.contains(view)) {
            // This view was here before, so a new frame has begun.
            viewsThisFrame.clear();
            if (speed > 0f) {
                waves.setTime(waves.getTime() + tpf * speed);
            }
        }
        viewsThisFrame.add(view);
    }

    private static void requirePositive(float value, String name) {
        if (!(value > 0f)) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requireNotNegative(float value, String name) {
        if (!(value >= 0f)) {
            throw new IllegalArgumentException(name + " cannot be negative: " + value);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(waves, "waves", null);
        oc.write(absorption, "absorption", null);
        oc.write(scattering, "scattering", null);
        oc.write(speed, "speed", 1f);
        oc.write(foamAmount, "foamAmount", 1f);
        oc.write(foamLifetime, "foamLifetime", 6f);
        oc.write(foamTexture, "foamTexture", null);
        oc.write(foamTextureLength, "foamTextureLength", 7f);
        oc.write(shoreFoamDepth, "shoreFoamDepth", 0.5f);
        oc.write(refractionStrength, "refractionStrength", 1f);
        oc.write(hazeDistance, "hazeDistance", 15_000f);
        oc.write(atmosphere, "atmosphere", null);
        oc.write(causticsStrength, "causticsStrength", 0.7f);
        oc.write(reflectObjects, "reflectObjects", true);
        oc.write(reflectionScale, "reflectionScale", 0.5f);
        oc.write(shadowDistance, "shadowDistance", 0f);
        oc.write(shadowMapSize, "shadowMapSize", 1024);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        waves = (OceanWaves) ic.readSavable("waves", new OceanWaves());
        absorption = (Vector3f) ic.readSavable("absorption", WaterType.OpenOcean.getAbsorption());
        scattering = (Vector3f) ic.readSavable("scattering", WaterType.OpenOcean.getScattering());
        speed = ic.readFloat("speed", 1f);
        foamAmount = ic.readFloat("foamAmount", 1f);
        foamLifetime = ic.readFloat("foamLifetime", 6f);
        foamTexture = (Texture) ic.readSavable("foamTexture", null);
        foamTextureLength = ic.readFloat("foamTextureLength", 7f);
        shoreFoamDepth = ic.readFloat("shoreFoamDepth", 0.5f);
        refractionStrength = ic.readFloat("refractionStrength", 1f);
        hazeDistance = ic.readFloat("hazeDistance", 15_000f);
        atmosphere = (Atmosphere) ic.readSavable("atmosphere", null);
        causticsStrength = ic.readFloat("causticsStrength", 0.7f);
        reflectObjects = ic.readBoolean("reflectObjects", true);
        reflectionScale = ic.readFloat("reflectionScale", 0.5f);
        shadowDistance = ic.readFloat("shadowDistance", 0f);
        shadowMapSize = ic.readInt("shadowMapSize", 1024);
    }
}
