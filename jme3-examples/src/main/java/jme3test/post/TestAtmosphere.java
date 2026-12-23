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
package jme3test.post;

import com.jme3.app.SimpleApplication;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AirShadowFilter;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.atmosphere.CloudParameters;
import com.jme3.atmosphere.Clouds;
import com.jme3.atmosphere.CloudsFilter;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.heightmap.AbstractHeightMap;
import com.jme3.terrain.heightmap.ImageBasedHeightMap;

/**
 * A physically based sky and volumetric clouds over a mountain range. The arrow
 * keys move the sun, H and J change the amount of haze, and C and V the amount
 * of clouds.
 */
public class TestAtmosphere extends SimpleApplication {

    private final CloudParameters clouds = new CloudParameters();
    private AtmosphereState sky;
    private float azimuth = -20f * FastMath.DEG_TO_RAD;
    private float elevation = 8f * FastMath.DEG_TO_RAD;
    private float haze = 1f;

    public static void main(String[] args) {
        new TestAtmosphere().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(1000f);
        cam.setFrustumPerspective(60f, cam.getAspect(), 1f, 100000f);
        cam.setLocation(new Vector3f(0f, 1200f, 9000f));

        DirectionalLight sun = new DirectionalLight();
        rootNode.addLight(sun);
        sky = new AtmosphereState(assetManager, sun);
        EnvironmentProbeControl probe = new EnvironmentProbeControl(assetManager, 128);
        rootNode.addControl(probe);
        sky.setSkyProbe(probe);
        sky.setSunAngles(azimuth, elevation);
        stateManager.attach(sky);

        rootNode.attachChild(createTerrain());

        FilterPostProcessor processor = new FilterPostProcessor(assetManager);
        processor.addFilter(new AerialPerspectiveFilter(sky.getAtmosphere()));
        if (Clouds.isSupported(renderer)) {
            processor.addFilter(new CloudsFilter(sky.getAtmosphere(), clouds));
        }
        processor.addFilter(new AirShadowFilter(sky.getAtmosphere()));
        processor.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
        viewPort.addProcessor(processor);

        inputManager.addMapping("SunUp", new KeyTrigger(KeyInput.KEY_UP));
        inputManager.addMapping("SunDown", new KeyTrigger(KeyInput.KEY_DOWN));
        inputManager.addMapping("SunLeft", new KeyTrigger(KeyInput.KEY_LEFT));
        inputManager.addMapping("SunRight", new KeyTrigger(KeyInput.KEY_RIGHT));
        inputManager.addMapping("HazeLess", new KeyTrigger(KeyInput.KEY_H));
        inputManager.addMapping("HazeMore", new KeyTrigger(KeyInput.KEY_J));
        inputManager.addMapping("CloudsLess", new KeyTrigger(KeyInput.KEY_C));
        inputManager.addMapping("CloudsMore", new KeyTrigger(KeyInput.KEY_V));
        inputManager.addListener((AnalogListener) this::onKey,
                "SunUp", "SunDown", "SunLeft", "SunRight", "HazeLess", "HazeMore",
                "CloudsLess", "CloudsMore");
    }

    private void onKey(String name, float value, float tpf) {
        switch (name) {
            case "SunUp":
                elevation += 0.2f * tpf;
                break;
            case "SunDown":
                elevation -= 0.2f * tpf;
                break;
            case "SunLeft":
                azimuth -= 0.4f * tpf;
                break;
            case "SunRight":
                azimuth += 0.4f * tpf;
                break;
            case "HazeLess":
            case "HazeMore":
                haze = FastMath.clamp(haze * (name.equals("HazeMore") ? 1f + tpf : 1f - tpf), 0.1f, 50f);
                sky.getAtmosphere().getParameters().setHaze(haze);
                break;
            case "CloudsLess":
            case "CloudsMore":
                float change = name.equals("CloudsMore") ? 0.2f * tpf : -0.2f * tpf;
                clouds.setCoverage(FastMath.saturate(clouds.getCoverage() + change));
                break;
            default:
                break;
        }
        sky.setSunAngles(azimuth, elevation);
    }

    private TerrainQuad createTerrain() {
        AbstractHeightMap heightMap = new ImageBasedHeightMap(
                assetManager.loadTexture("Textures/Terrain/splat/mountains512.png").getImage(), 1f);
        heightMap.load();
        TerrainQuad terrain = new TerrainQuad("Terrain", 65, 513, heightMap.getHeightMap());
        terrain.setLocalScale(40f, 10f, 40f);
        Material rock = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        rock.setColor("BaseColor", new ColorRGBA(0.22f, 0.2f, 0.14f, 1f));
        rock.setFloat("Metallic", 0f);
        rock.setFloat("Roughness", 0.95f);
        terrain.setMaterial(rock);
        terrain.setShadowMode(RenderQueue.ShadowMode.Cast);
        return terrain;
    }
}
