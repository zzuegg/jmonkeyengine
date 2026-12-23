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
package org.jmonkeyengine.screenshottests.scenarios.terrain;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.AirShadowTechnique;
import com.jme3.atmosphere.AtmosphereState;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.effect.gpu.GpuParticleEmitter;
import com.jme3.effect.gpu.GpuParticlesTechnique;
import com.jme3.effect.gpu.ParticleCurve;
import com.jme3.effect.gpu.ParticleGradient;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.ProcessorTechnique;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.terrain.noise.basis.ImprovedNoise;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.water.ocean.HullVolume;
import com.jme3.water.ocean.Ocean;
import com.jme3.water.ocean.OceanFloatControl;
import com.jme3.water.ocean.OceanTechnique;
import com.jme3.water.ocean.WaterType;
import java.nio.ByteBuffer;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * A volcanic island of 16 by 16 kilometers with streamed terrain, ocean, sky, clouds, haze, smoke
 * and shadows, all drawn by one frame graph.
 */
public class ScenarioOpenWorld {

    /** Where to stand, where to look, and the position of the sun. */
    public enum View {
        /** From a boat off the coast. */
        COAST(new Vector3f(-300f, 6f, 6600f), 0f, 3f, 35f, 120f, 0.45f),
        /** From an aircraft below the clouds. */
        FLIGHT(new Vector3f(-1500f, 1100f, 6500f), -12f, -8f, 45f, 230f, 0.5f),
        /** From above the clouds. */
        HIGH(new Vector3f(-2000f, 6000f, 9000f), -12f, -25f, 30f, 60f, 0.6f),
        /** Along the shaded side of the mountains, with the setting sun behind them. */
        SUNSET(new Vector3f(-2200f, 500f, 6500f), 12f, 3f, 7f, 14f, 0.45f);

        final Vector3f location;
        final float yaw;
        final float pitch;
        final float sunElevation;
        final float sunAzimuth;
        final float coverage;

        View(Vector3f location, float yaw, float pitch, float sunElevation, float sunAzimuth, float coverage) {
            this.location = location;
            this.yaw = yaw * FastMath.DEG_TO_RAD;
            this.pitch = pitch * FastMath.DEG_TO_RAD;
            this.sunElevation = sunElevation * FastMath.DEG_TO_RAD;
            this.sunAzimuth = sunAzimuth * FastMath.DEG_TO_RAD;
            this.coverage = coverage;
        }
    }

    private static final int CELLS = 1024;
    private static final float CELL_SIZE = 16f;

    private ScenarioOpenWorld() {
    }

    public static ScreenshotTest testOpenWorld(View view) {
        return new ScreenshotTest(createState(view))
                .setTestResolution(new TestResolution(640, 360))
                .setBaseImageFileName("org.jmonkeyengine.screenshottests.terrain.TestOpenWorld." + view)
                .setFramesToTakeScreenshotsOn(10);
    }

    private static BaseAppState createState(View view) {
        return new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                Node rootNode = ((SimpleApplication) app).getRootNode();
                AssetManager assetManager = app.getAssetManager();
                Camera camera = app.getCamera();
                camera.setFrustumPerspective(60f, camera.getAspect(), Math.max(1f, 0.004f * view.location.y), 60000f);
                camera.setLocation(view.location);
                camera.lookAtDirection(new Vector3f(FastMath.sin(view.yaw) * FastMath.cos(view.pitch),
                        FastMath.sin(view.pitch), -FastMath.cos(view.yaw) * FastMath.cos(view.pitch)),
                        Vector3f.UNIT_Y);

                DirectionalLight sun = new DirectionalLight();
                EnvironmentProbeControl probe = new EnvironmentProbeControl(assetManager, 128);
                rootNode.addLight(sun);
                rootNode.addControl(probe);
                AtmosphereState sky = new AtmosphereState(assetManager, sun);
                sky.setSkyProbe(probe);
                sky.setSunAngles(view.sunAzimuth, view.sunElevation);
                getStateManager().attach(sky);

                rootNode.attachChild(createIsland(assetManager, camera));
                rootNode.attachChild(createSmoke(assetManager));

                Ocean ocean = new Ocean();
                ocean.setAtmosphere(sky.getAtmosphere());
                ocean.setShadowDistance(10000f);
                ocean.setWaterType(WaterType.Tropical);
                ocean.getWaves().getSpectrum().setWindSpeed(8f);
                Spatial boat = assetManager.loadModel("Models/Boat/boat.j3o");
                boat.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                boat.setLocalTranslation(-290f, 0f, 6570f);
                boat.addControl(new OceanFloatControl(ocean.getWaves(), 5f, 2f));
                rootNode.attachChild(boat);
                ocean.addDryVolume(HullVolume.attachTo((Node) boat));

                DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 1024, 4);
                shadows.setLight(sun);
                shadows.setShadowZExtend(10000f);
                shadows.setLambda(0.8f);
                shadows.setEdgeFilteringMode(EdgeFilteringMode.PCFPOISSON);

                CloudsTechnique clouds = new CloudsTechnique(sky.getAtmosphere());
                clouds.getParameters().setCoverage(view.coverage);
                FrameGraph graph = new FrameGraph(assetManager);
                graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds));
                graph.setTechnique(RenderSlots.REFLECTIONS, new ProcessorTechnique(shadows));
                graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(sky.getAtmosphere()));
                graph.addTechnique(view == View.HIGH ? RenderSlots.VOLUMETRICS : RenderSlots.CLOUDS, clouds);
                graph.setTechnique(RenderSlots.WATER, new OceanTechnique(ocean));
                AirShadowTechnique airShadow = new AirShadowTechnique(sky.getAtmosphere());
                airShadow.setSeaLevel(0f);
                graph.addTechnique(RenderSlots.WATER, airShadow);
                graph.setTechnique(RenderSlots.PARTICLES, new GpuParticlesTechnique());
                app.getViewPort().setPipeline(graph);

                FilterPostProcessor filters = new FilterPostProcessor(assetManager);
                filters.setFrameBufferFormat(Image.Format.RGBA16F);
                filters.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
                app.getViewPort().addProcessor(filters);
            }

            @Override
            protected void cleanup(Application app) {
            }

            @Override
            protected void onEnable() {
            }

            @Override
            protected void onDisable() {
            }
        };
    }

    private static StreamingTerrain createIsland(AssetManager assetManager, Camera camera) {
        float[] heights = createHeights();
        StreamingTerrain terrain = new StreamingTerrain("Island", new HeightMapTileSource(heights, 128));
        terrain.setLocalScale(CELL_SIZE, 1f, CELL_SIZE);
        // Load at once, so that every run shows the same.
        terrain.setExecutor(Runnable::run);
        terrain.setMaxUploadsPerFrame(1000);
        terrain.setLodFadeTime(0f);
        terrain.setCamera(camera);
        terrain.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);

        Material material = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        material.setTexture("AlphaMap", createSplatMap(heights));
        material.setBoolean("HideTiling", true);
        String[] names = {"Ground037", "Rock035", "Snow006", "Gravel015"};
        float[] sizes = {12f, 40f, 30f, 10f};
        for (int i = 0; i < names.length; i++) {
            material.setTexture("AlbedoMap_" + i, loadTexture(assetManager, names[i] + "_1K_Color.png"));
            material.setTexture("NormalMap_" + i, loadTexture(assetManager, names[i] + "_1K_Normal.png"));
            material.setFloat("AlbedoMap_" + i + "_scale", Math.round(CELLS * CELL_SIZE / sizes[i]));
            material.setFloat("Roughness_" + i, 0.9f);
            material.setFloat("Metallic_" + i, 0f);
        }
        terrain.setMaterial(material);
        return terrain;
    }

    private static Texture loadTexture(AssetManager assetManager, String name) {
        Texture texture = assetManager.loadTexture("Textures/Terrain/PBR/" + name);
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    private static float[] createHeights() {
        int samples = CELLS + 1;
        float[] heights = new float[samples * samples];
        for (int z = 0; z < samples; z++) {
            for (int x = 0; x < samples; x++) {
                // in kilometers
                float px = (x - CELLS / 2) * CELL_SIZE / 1000f;
                float pz = (z - CELLS / 2) * CELL_SIZE / 1000f;
                float distance = FastMath.sqrt(px * px + pz * pz) + 1.2f * noise(px * 0.3f, pz * 0.3f, 7f, 4);
                float ridges = 0f;
                float amplitude = 0.5f;
                float frequency = 0.45f;
                float weight = 1f;
                for (int octave = 0; octave < 7; octave++) {
                    float ridge = 1f - Math.abs(ImprovedNoise.noise(px * frequency, octave * 3.7f, pz * frequency));
                    ridge = ridge * ridge * weight;
                    weight = FastMath.saturate(ridge * 1.6f);
                    ridges += amplitude * ridge;
                    amplitude *= 0.5f;
                    frequency *= 2.03f;
                }
                float land = 1f - smoothstep(0.5f, 6.5f, distance);
                float height = 2600f * land * land * ridges * (0.35f + 0.65f * land)
                        + 120f * (land - 0.06f) * 2f;
                // a crater at the top
                float fromCrater = FastMath.sqrt(px * px + pz * pz);
                height += 700f * FastMath.exp(-fromCrater * fromCrater / 1.2f)
                        - 900f * FastMath.exp(-fromCrater * fromCrater / 0.08f);
                heights[z * samples + x] = Math.max(height, -120f);
            }
        }
        return heights;
    }

    private static float noise(float x, float z, float seed, int octaves) {
        float sum = 0f;
        float amplitude = 1f;
        for (int i = 0; i < octaves; i++) {
            sum += amplitude * ImprovedNoise.noise(x, seed + i * 5.3f, z);
            x *= 2f;
            z *= 2f;
            amplitude *= 0.5f;
        }
        return sum;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = FastMath.saturate((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    /** Grass everywhere, covered by rock on slopes, snow at the top, and gravel at the beach. */
    private static Texture2D createSplatMap(float[] heights) {
        int samples = CELLS + 1;
        ByteBuffer data = BufferUtils.createByteBuffer(CELLS * CELLS * 4);
        // The V axis points up.
        for (int row = 0; row < CELLS; row++) {
            int z = CELLS - 1 - row;
            for (int x = 0; x < CELLS; x++) {
                float height = heights[z * samples + x];
                float slope = FastMath.sqrt(FastMath.sqr(heights[z * samples + x + 1] - height)
                        + FastMath.sqr(heights[(z + 1) * samples + x] - height)) / CELL_SIZE;
                float variation = noise(x * 0.05f, z * 0.05f, 31f, 4);
                float rock = smoothstep(0.45f, 0.75f, slope + 0.15f * variation);
                float snow = smoothstep(1250f, 1500f, height + 200f * variation)
                        * (1f - smoothstep(0.8f, 1.2f, slope));
                float gravel = 1f - smoothstep(4f, 16f, height + 6f * variation);
                data.put((byte) 255).put((byte) (255f * rock)).put((byte) (255f * snow))
                        .put((byte) (255f * gravel));
            }
        }
        data.flip();
        Texture2D texture = new Texture2D(new Image(Image.Format.RGBA8, CELLS, CELLS, data, ColorSpace.Linear));
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        return texture;
    }

    private static GpuParticleEmitter createSmoke(AssetManager assetManager) {
        GpuParticleEmitter smoke = new GpuParticleEmitter("Smoke", assetManager, 4000);
        smoke.setShape(new EmitterSphereShape(new Vector3f(), 90f));
        smoke.setLocalTranslation(0f, 1500f, 0f);
        smoke.setTexture(assetManager.loadTexture("Effects/Smoke/Smoke.png"));
        smoke.setFlipbook(15, 1, 1f, 0f);
        smoke.setRandomAngle(true);
        smoke.setLifetime(60f, 100f);
        smoke.setInitialVelocity(new Vector3f(3f, 22f, 2f));
        smoke.setVelocityVariation(0.2f);
        smoke.setGravity(new Vector3f());
        smoke.setWind(new Vector3f(9f, 4f, 3f));
        smoke.setDrag(0.03f);
        smoke.setTurbulence(3f, 0.004f, 0.05f);
        smoke.setSizeOverLife(ParticleCurve.linear(70f, 380f));
        smoke.setColorOverLife(ParticleGradient.of(new ColorRGBA(0.12f, 0.11f, 0.1f, 0.5f),
                new ColorRGBA(0.25f, 0.24f, 0.23f, 0.25f), new ColorRGBA(0.4f, 0.4f, 0.4f, 0f)));
        smoke.setAdditive(0f);
        smoke.setSoftness(60f);
        smoke.setLit(true);
        smoke.setTranslucency(0.4f);
        smoke.setParticlesPerSec(40f);
        smoke.setWarmUp(100f);
        return smoke;
    }
}
