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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.atmosphere.NightSky;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * Draws the sky of the scene, and lights the scene with it if it has no light
 * probes of its own. An {@link AtmosphereState} does the same in a game.
 */
final class SkyView {

    private static final float SUN_DISK = 1000;
    /** While the sun moves, the light follows it after so many frames. */
    private static final int LATEST = 15;
    private static final int CALM = 3;

    private final SceneDocument document;
    private final ViewPort viewPort;
    private final RenderManager renderManager;
    private final AssetManager assetManager;
    private final Function<Spatial, LightProbe> lightMaker;
    private final Node world = new Node("Sky");
    private Atmosphere atmosphere;
    private Geometry geometry;
    private LightProbe light;
    /** What the light was made for. */
    private List<Object> lit;
    private List<Object> last;
    private int calm;
    private int age;

    /**
     * Creates it.
     *
     * @param lightMaker makes a light probe that has seen a sky
     */
    SkyView(SceneDocument document, ViewPort viewPort, RenderManager renderManager, AssetManager assetManager,
            Function<Spatial, LightProbe> lightMaker) {
        this.lightMaker = lightMaker;
        this.document = document;
        this.viewPort = viewPort;
        this.renderManager = renderManager;
        this.assetManager = assetManager;
        viewPort.attachScene(world);
        world.updateGeometricState();
    }

    /** Follows the scene. Call it once a frame, before anything is drawn. */
    void update() {
        follow();
        if (geometry != null) {
            updateLight();
        }
        world.updateGeometricState();
    }

    private void follow() {
        Atmosphere now = SceneSky.of(document.getShown());
        if (now != atmosphere) {
            world.detachAllChildren();
            if (atmosphere != null) {
                atmosphere.cleanup();
            }
            atmosphere = now;
            light = null;
            lit = null;
            geometry = now == null || !Atmosphere.isSupported(renderManager.getRenderer()) ? null : draw(SUN_DISK);
            if (geometry != null) {
                world.attachChild(geometry);
            }
        }
        SceneSky.update(document);
        if (geometry != null) {
            atmosphere.update(renderManager, viewPort.getCamera());
            atmosphere.applyToSky(geometry.getMaterial());
        }
    }

    /** Returns the light of the sky, or null if there is none or the scene has probes that know better. */
    LightProbe getLight() {
        for (Light next : document.getLights()) {
            if (next instanceof LightProbe) {
                return null;
            }
        }
        return light;
    }

    /** Creates the sky for light probes, or returns null. The light of the sun itself does not come from there. */
    Geometry createForProbes() {
        // Playing can have stopped in this frame.
        follow();
        return make();
    }

    private Geometry make() {
        if (geometry == null) {
            return null;
        }
        Geometry result = draw(0);
        atmosphere.applyToSky(result.getMaterial());
        return result;
    }

    private Geometry draw(float sunDisk) {
        Geometry result = new AtmosphereState(assetManager, null, atmosphere).getSky();
        result.getMaterial().setFloat("SunDiskLimit", sunDisk);
        return result;
    }

    private void updateLight() {
        NightSky night = atmosphere.getNightSky();
        List<Object> now = Arrays.asList(atmosphere.getSunDirection(null), atmosphere.getSunIlluminance(null),
                atmosphere.getParameters().getVersion(), atmosphere.getLightDirection(null),
                night == null ? null : night.getMoonBrightness(), night == null ? null : night.getStarBrightness());
        calm = now.equals(last) ? calm + 1 : 0;
        last = now;
        age++;
        if (now.equals(lit) || lit != null && calm < CALM && age < LATEST) {
            return;
        }
        lit = now;
        age = 0;
        Node sky = new Node("Sky");
        sky.attachChild(make());
        light = lightMaker.apply(sky);
        light.setName("Light of the sky");
    }
}
