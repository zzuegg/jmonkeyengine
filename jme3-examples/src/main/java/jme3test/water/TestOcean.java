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
package jme3test.water;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.SkyFactory;
import com.jme3.util.SkyFactory.EnvMapType;
import com.jme3.water.ocean.HullVolume;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFilter;
import com.jme3.water.ocean.OceanFloatControl;
import com.jme3.water.ocean.OceanSpectrum;
import com.jme3.water.ocean.WaterType;

/**
 * Boats on an ocean at sunset. Fly below the surface to look at it from there.
 */
public class TestOcean extends SimpleApplication implements ActionListener {

    private final Ocean ocean = new Ocean();
    private BitmapText info;
    private int waterType = WaterType.OpenOcean.ordinal();

    public static void main(String[] args) {
        new TestOcean().start();
    }

    @Override
    public void simpleInitApp() {
        rootNode.attachChild(SkyFactory.createSky(assetManager,
                "Scenes/Beach/FullskiesSunset0068.dds", EnvMapType.CubeMap));
        Vector3f sunDirection = new Vector3f(-4.92f, -1.27f, 5.9f).normalizeLocal();
        rootNode.addLight(new DirectionalLight(sunDirection, new ColorRGBA(1.6f, 0.9f, 0.5f, 1f)));
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));

        FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
        ocean.setShadowDistance(200f);
        fpp.addFilter(new OceanFilter(ocean));
        fpp.addFilter(new ToneMapFilter(Vector3f.UNIT_XYZ.mult(11f)));
        fpp.addFilter(new FXAAFilter());
        viewPort.addProcessor(fpp);

        for (int i = 0; i < 6; i++) {
            Spatial boat = assetManager.loadModel("Models/Boat/boat.j3o");
            float angle = i * 2.4f;
            float distance = 12f + 9f * i;
            boat.setLocalTranslation(distance * FastMath.sin(angle), 0f, distance * FastMath.cos(angle));
            OceanFloatControl control = new OceanFloatControl(ocean.getWaves(), 5f, 2f);
            control.setHeading(3f * angle);
            boat.addControl(control);
            boat.setShadowMode(RenderQueue.ShadowMode.Cast);
            rootNode.attachChild(boat);
            ocean.addDryVolume(HullVolume.attachTo((Node) boat));
        }

        cam.setLocation(new Vector3f(0f, 4f, 0f));
        cam.lookAtDirection(new Vector3f(0.65f, -0.1f, -0.75f), Vector3f.UNIT_Y);
        cam.setFrustumFar(3000f);
        flyCam.setMoveSpeed(20f);

        inputManager.addMapping("wind+", new KeyTrigger(KeyInput.KEY_UP));
        inputManager.addMapping("wind-", new KeyTrigger(KeyInput.KEY_DOWN));
        inputManager.addMapping("water", new KeyTrigger(KeyInput.KEY_T));
        inputManager.addListener(this, "wind+", "wind-", "water");
        info = new BitmapText(guiFont);
        info.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(info);
        updateInfo();
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        OceanSpectrum spectrum = ocean.getWaves().getSpectrum();
        if (name.equals("wind+")) {
            spectrum.setWindSpeed(Math.min(spectrum.getWindSpeed() + 1f, 25f));
        } else if (name.equals("wind-")) {
            spectrum.setWindSpeed(Math.max(spectrum.getWindSpeed() - 1f, 1f));
        } else {
            waterType = (waterType + 1) % WaterType.values().length;
            ocean.setWaterType(WaterType.values()[waterType]);
        }
        updateInfo();
    }

    private void updateInfo() {
        info.setText(String.format("Up/Down: wind %.0f m/s, waves %.1f m high%nT: water type %s",
                ocean.getWaves().getSpectrum().getWindSpeed(),
                ocean.getWaves().getSignificantWaveHeight(), WaterType.values()[waterType]));
    }
}
