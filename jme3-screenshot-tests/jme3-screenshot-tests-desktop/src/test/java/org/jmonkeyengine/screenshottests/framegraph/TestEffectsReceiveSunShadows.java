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
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalTechnique;
import com.jme3.effect.gpu.GpuParticleEmitter;
import com.jme3.effect.gpu.GpuParticlesTechnique;
import com.jme3.effect.gpu.ParticleCurve;
import com.jme3.effect.gpu.ParticleGradient;
import com.jme3.effect.shapes.EmitterBoxShape;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that what is not drawn with one of the common materials has the shadows of the sun, too.
 */
@Tag("integration")
class TestEffectsReceiveSunShadows {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    /** The frame to measure. Before that, particles and plants appear. */
    private static final int LAST = 5;

    enum Kind { PLANTS, DECALS, PARTICLES }

    /** What is between the sun and the scene. */
    private enum Above { NOTHING, ROOF_ON_THE_LEFT, CLOUDS }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void receivesShadows(Kind kind) throws Exception {
        float[][] light = new float[Above.values().length][];
        for (Above above : Above.values()) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i <= LAST; i++) {
                steps.add(app -> { });
            }
            HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, kind, above), steps)
                    .get(LAST);
            frame.save("effects-shadow-" + kind + "-" + above, 1f);
            light[above.ordinal()] = new float[] {getRed(frame, 0.1f, 0.4f), getRed(frame, 0.6f, 0.9f)};
        }
        float[] open = light[Above.NOTHING.ordinal()];
        float[] roof = light[Above.ROOF_ON_THE_LEFT.ordinal()];
        float[] clouds = light[Above.CLOUDS.ordinal()];
        System.out.printf("measure %s: open %.4f %.4f, roof %.4f %.4f, clouds %.4f %.4f%n",
                kind, open[0], open[1], roof[0], roof[1], clouds[0], clouds[1]);
        assertTrue(open[0] > 0.01f && open[1] > 0.01f, "nothing to see");
        assertTrue(roof[0] < 0.1f * open[0], "light below the roof");
        assertEquals(open[1], roof[1], 0.15f * open[1], "light next to the roof");
        // The light grows from the left to the right.
        assertEquals(0.3f, clouds[0] / open[0], 0.15f, "light below thick clouds");
        assertEquals(0.7f, clouds[1] / open[1], 0.15f, "light below thin clouds");
    }

    /**
     * Checks that nothing gets darker in the open when the things in the picture cast shadows
     * themselves: a leaf whose normals don't match its shape, a decal far away, where the
     * depth is not exact, and particles that touch the ground.
     */
    @ParameterizedTest
    @EnumSource(Kind.class)
    void hasNoWrongShadowsInTheOpen(Kind kind) throws Exception {
        HdrRenderer.Frame[] frames = new HdrRenderer.Frame[2];
        for (int i = 0; i < 2; i++) {
            ShadowMode mode = i == 0 ? ShadowMode.Receive : ShadowMode.CastAndReceive;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int step = 0; step <= LAST; step++) {
                steps.add(app -> { });
            }
            frames[i] = HdrRenderer.render(WIDTH, HEIGHT, app -> setUpOpen(app, kind, mode), steps).get(LAST);
            frames[i].save("effects-open-" + kind + "-" + mode, 1f);
        }
        if (kind == Kind.PARTICLES) {
            // They are not at the same places in both pictures.
            float expected = getRed(frames[0], 0f, 1f);
            float actual = getRed(frames[1], 0f, 1f);
            System.out.printf("measure open %s: %.4f, should be %.4f%n", kind, actual, expected);
            assertTrue(expected > 0.01f, "nothing to see");
            assertEquals(expected, actual, 0.03f * expected, "light above the ground");
            return;
        }
        int visible = 0;
        int wrong = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float expected = frames[0].get(x, y, 0);
                if (expected > 0.05f) {
                    visible++;
                    if (frames[1].get(x, y, 0) < 0.9f * expected) {
                        wrong++;
                    }
                }
            }
        }
        System.out.printf("measure open %s: %d of %d pixels too dark%n", kind, wrong, visible);
        assertTrue(visible > 1000, "nothing to see");
        assertTrue(wrong < 0.01f * visible, "wrong shadows");
    }

    private static void setUpOpen(SimpleApplication app, Kind kind, ShadowMode mode) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        app.getCamera().setFrustumPerspective(45f, WIDTH / (float) HEIGHT, 0.1f, 1000f);
        app.getCamera().setLocation(new Vector3f(0f, 7f, 12f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        // 40 degrees above the horizon
        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -0.84f, 0f).normalizeLocal(),
                ColorRGBA.White.mult(3f));
        root.addLight(sun);

        Geometry ground = new Geometry("ground", new Box(300f, 1f, 300f));
        Material black = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        black.setBoolean("UseMaterialColors", true);
        black.setColor("Diffuse", ColorRGBA.Black);
        ground.setMaterial(black);
        ground.setLocalTranslation(0f, -1f, 0f);
        ground.setShadowMode(mode);
        root.attachChild(ground);

        FrameGraph graph = new FrameGraph(assets);
        CascadedSunShadows shadows = new CascadedSunShadows(sun);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
        graph.setTechnique(RenderSlots.PARTICLES, new GpuParticlesTechnique());
        app.getViewPort().setPipeline(graph);

        ColorRGBA color = new ColorRGBA(0.8f, 0.4f, 0.2f, 1f);
        switch (kind) {
            case PLANTS:
                // Steep leaves that are lit as if they faced the sky, like those of a crown
                Quad quad = new Quad(1.5f, 1.5f);
                quad.setBuffer(VertexBuffer.Type.Normal, 3,
                        new float[] {0f, 0.6f, 0.8f, 0f, 0.6f, 0.8f, 0f, 0.6f, 0.8f, 0f, 0.6f, 0.8f});
                Geometry leaf = new Geometry("leaf", quad);
                Material plant = new Material(assets, "Common/MatDefs/Vegetation/Vegetation.j3md");
                plant.setColor("BaseColor", color);
                plant.setFloat("Metallic", 0f);
                plant.setBoolean("FixedNormals", true);
                leaf.setMaterial(plant);
                VegetationType type = new VegetationType("leaves");
                type.addModel(leaf, 100f);
                // Few, so that they don't cover each other from the sun.
                type.setDensity(0.03f);
                type.setShadowMode(mode);
                TerrainQuad field = new TerrainQuad("field", 33, 65, new float[65 * 65]);
                field.setMaterial(black);
                field.setShadowMode(ShadowMode.Off);
                root.attachChild(field);
                addPlants(app, field, type);
                break;
            case DECALS:
                shadows.setDistance(900f);
                app.getCamera().setLocation(new Vector3f(0f, 120f, 600f));
                app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                Material material = new Material(assets, "Common/MatDefs/Decal/Decal.j3md");
                material.setColor("Color", color);
                Decal decal = new Decal("decal", material, 500f, 500f, 5f);
                decal.placeOn(new Vector3f(), Vector3f.UNIT_Y, 0f);
                root.attachChild(decal);
                break;
            default:
                GpuParticleEmitter emitter = new GpuParticleEmitter("particles", assets, 3000);
                emitter.setShape(new EmitterBoxShape(new Vector3f(-6f, 0f, -3f), new Vector3f(6f, 0.3f, 3f)));
                emitter.setParticlesPerSec(0f);
                emitter.setLifetime(1000f, 1000f);
                emitter.setInitialVelocity(new Vector3f());
                emitter.setGravity(new Vector3f());
                emitter.setSizeOverLife(ParticleCurve.constant(1f));
                emitter.setColorOverLife(ParticleGradient.of(color));
                emitter.setAdditive(0f);
                emitter.setLit(true);
                emitter.setSelfShadow(0f);
                root.attachChild(emitter);
                emitter.emitParticles(3000);
                break;
        }
    }

    private static void setUp(SimpleApplication app, Kind kind, Above above) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        app.getCamera().setFrustumPerspective(45f, WIDTH / (float) HEIGHT, 0.5f, 200f);
        app.getCamera().setLocation(new Vector3f(0f, 7f, 12f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        DirectionalLight sun = new DirectionalLight(new Vector3f(0f, -1f, -0.1f).normalizeLocal(),
                ColorRGBA.White.mult(3f));
        root.addLight(sun);

        TerrainQuad ground = new TerrainQuad("ground", 33, 65, new float[65 * 65]);
        Material black = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        black.setBoolean("UseMaterialColors", true);
        black.setColor("Diffuse", ColorRGBA.Black);
        ground.setMaterial(black);
        root.attachChild(ground);
        if (above == Above.ROOF_ON_THE_LEFT) {
            Geometry roof = new Geometry("roof", new Box(15f, 0.5f, 25f));
            roof.setMaterial(black);
            roof.setLocalTranslation(-15f, 15f, 0f);
            roof.setShadowMode(ShadowMode.Cast);
            root.attachChild(roof);
        }

        FrameGraph graph = new FrameGraph(assets);
        CascadedSunShadows shadows = new CascadedSunShadows(sun);
        if (above == Above.CLOUDS) {
            graph.setTechnique(RenderSlots.SHADOWS, new TestSunShadows.TestClouds());
            graph.addTechnique(RenderSlots.SHADOWS, shadows);
        } else {
            graph.setTechnique(RenderSlots.SHADOWS, shadows);
        }
        graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
        graph.setTechnique(RenderSlots.PARTICLES, new GpuParticlesTechnique());
        app.getViewPort().setPipeline(graph);

        ColorRGBA color = new ColorRGBA(0.8f, 0.4f, 0.2f, 1f);
        switch (kind) {
            case PLANTS:
                VegetationType grass = new VegetationType("grass");
                grass.addModel(new GrassTuft().create(assets, 2), 60f);
                grass.setDensity(5f);
                grass.setShadowMode(ShadowMode.Receive);
                addPlants(app, ground, grass);
                break;
            case DECALS:
                Material material = new Material(assets, "Common/MatDefs/Decal/Decal.j3md");
                material.setColor("Color", color);
                Decal decal = new Decal("decal", material, 16f, 12f, 1f);
                decal.placeOn(new Vector3f(), Vector3f.UNIT_Y, 0f);
                root.attachChild(decal);
                break;
            default:
                GpuParticleEmitter emitter = new GpuParticleEmitter("particles", assets, 2000);
                emitter.setShape(new EmitterBoxShape(new Vector3f(-8f, 0f, -3f), new Vector3f(8f, 3f, 3f)));
                emitter.setParticlesPerSec(0f);
                emitter.setLifetime(1000f, 1000f);
                emitter.setInitialVelocity(new Vector3f());
                emitter.setGravity(new Vector3f());
                emitter.setSizeOverLife(ParticleCurve.constant(0.3f));
                emitter.setColorOverLife(ParticleGradient.of(color));
                emitter.setAdditive(0f);
                emitter.setLit(true);
                emitter.setSelfShadow(0f);
                root.attachChild(emitter);
                emitter.emitParticles(2000);
                break;
        }
    }

    private static void addPlants(SimpleApplication app, TerrainQuad ground, VegetationType type) {
        Vegetation vegetation = new Vegetation("vegetation", app.getAssetManager(), ground);
        vegetation.addType(type);
        vegetation.setCamera(app.getCamera());
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        app.getRootNode().attachChild(vegetation);
        app.getRootNode().updateGeometricState();
        vegetation.loadNow();
    }

    private static float getRed(HdrRenderer.Frame frame, float from, float to) {
        float sum = 0f;
        int count = 0;
        for (int y = HEIGHT / 4; y < HEIGHT * 3 / 4; y++) {
            for (int x = (int) (from * WIDTH); x < to * WIDTH; x++) {
                sum += frame.get(x, y, 0);
                count++;
            }
        }
        return sum / count;
    }
}
