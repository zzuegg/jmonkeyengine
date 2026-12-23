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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests transparent materials that show the scene behind them.
 */
@Tag("integration")
class TestRefraction {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    /** How far the glass moves the picture behind it, in pixels. */
    private static final int OFFSET_X = 24;
    private static final int OFFSET_Y = -10;

    private boolean reversedDepth;
    private FrameGraph graph;
    private Geometry pane;
    private Geometry near;

    private void setUp(SimpleApplication app) {
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(1.5f)));
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        app.getRootNode().attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        for (int i = 0; i < 5; i++) {
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
            material.setTexture("DiffuseMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
            add(app, material, new Box(0.5f, 0.5f, 0.5f), i * 1.6f - 3.2f, i % 2 * 0.8f - 0.5f, -2f);
        }
        app.getCamera().setLocation(new Vector3f(0f, 0f, 6f));
        graph = new FrameGraph(app.getAssetManager());
        graph.setReversedDepth(reversedDepth);
        app.getViewPort().setPipeline(graph);
    }

    private static Geometry add(SimpleApplication app, Material material, Mesh mesh, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    private static Geometry glass(SimpleApplication app, Mesh mesh, float x, float y, float z) {
        Geometry geometry = add(app, new Material(app.getAssetManager(), "TestMatDefs/Refraction.j3md"), mesh, x, y, z);
        geometry.getMaterial().setBoolean("UseOpaqueColorMap", true);
        geometry.setQueueBucket(Bucket.Transparent);
        return geometry;
    }

    /** Returns what the mip map of level 4 should show. */
    private static float blur(HdrRenderer.Frame frame, int centerX, int centerY, int channel) {
        double sum = 0;
        double weights = 0;
        for (int y = -35; y <= 35; y++) {
            for (int x = -35; x <= 35; x++) {
                // 16 pixels wide squares, and the cubic filter over them.
                double weight = Math.exp(-(x * x + y * y) / (2 * 10.3 * 10.3));
                sum += weight * frame.get(centerX + x, centerY + y, channel);
                weights += weight;
            }
        }
        return (float) (sum / weights);
    }

    @Test
    void movesThePictureBehindItWithReversedDepth() throws Exception {
        reversedDepth = true;
        movesThePictureBehindIt();
    }

    @Test
    void movesThePictureBehindIt() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        // Already right in the first frame that shows it.
        steps.add(app -> {
            pane = glass(app, new Quad(2f, 1.4f), -1f, -0.7f, 0f);
            pane.getMaterial().setVector2("Offset", new Vector2f((float) OFFSET_X / WIDTH, (float) OFFSET_Y / HEIGHT));
            assertFalse(graph.describe(app.getViewPort()).contains("Opaque scene"));
        });
        steps.add(app -> {
            assertTrue(graph.describe(app.getViewPort()).contains("Opaque scene"));
            pane.getMaterial().setFloat("Level", 4f);
        });
        steps.add(app -> pane.getMaterial().setBoolean("ShowDistance", true));
        steps.add(app -> {
            // In front of the glass. Must neither be seen through it, nor be covered by it.
            pane.getMaterial().clearParam("ShowDistance");
            pane.getMaterial().setFloat("Level", 0f);
            Material red = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            red.setColor("Color", new ColorRGBA(50f, 0f, 0f, 1f));
            near = add(app, red, new Box(0.1f, 2f, 0.1f), 0.1f, 0f, 1f);
        });
        steps.add(app -> {
            near.removeFromParent();
            pane.setCullHint(Spatial.CullHint.Always);
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i = 0; i < frames.size(); i++) {
            frames.get(i).save("refraction-" + i, 1f);
        }
        HdrRenderer.Frame plain = frames.get(0);
        HdrRenderer.Frame glass = frames.get(1);
        HdrRenderer.Frame blurred = frames.get(2);
        HdrRenderer.Frame distance = frames.get(3);
        HdrRenderer.Frame covered = frames.get(4);
        for (int y = HEIGHT / 2 - 30; y < HEIGHT / 2 + 30; y++) {
            for (int x = WIDTH / 2 - 45; x < WIDTH / 2 + 45; x++) {
                for (int c = 0; c < 3; c++) {
                    float expected = plain.get(x + OFFSET_X, y + OFFSET_Y, c);
                    assertEquals(expected, glass.get(x, y, c), 0.01f + expected * 0.01f, x + ", " + y);
                    // The red box is much brighter than everything else.
                    if (covered.get(x, y, 0) < 40f && c == 0) {
                        assertTrue(covered.get(x, y, c) < 20f, "The red box is visible at " + x + ", " + y);
                    }
                }
            }
        }
        // Compared at many places, because the squares of a mip map don't move with the picture.
        double difference = 0;
        double wrongPlace = 0;
        double sum = 0;
        double blurredSum = 0;
        for (int y = HEIGHT / 2 - 28; y < HEIGHT / 2 + 30; y += 5) {
            for (int x = WIDTH / 2 - 40; x < WIDTH / 2 + 45; x += 5) {
                float value = blurred.get(x, y, 1);
                float expected = blur(plain, x + OFFSET_X, y + OFFSET_Y, 1);
                difference += Math.abs(value - expected);
                wrongPlace += Math.abs(value - blur(plain, x + OFFSET_X + 8, y + OFFSET_Y, 1));
                sum += expected;
                blurredSum += value;
            }
        }
        System.out.printf("blur: difference %.3f, eight pixels aside %.3f, brightness %.3f%n",
                difference / sum, wrongPlace / sum, blurredSum / sum);
        assertEquals(1, blurredSum / sum, 0.05, "brightness of the blurred picture");
        assertTrue(difference < sum * 0.12, "blurred picture");
        assertTrue(difference < wrongPlace, "place of the blurred picture");
        // The front of the box in the middle is 7.5 away.
        assertEquals(7.5f, distance.get(WIDTH / 2 - OFFSET_X, HEIGHT / 2 - OFFSET_Y - 18, 0), 0.02f);
        for (int i = 0; i < plain.rgba.length; i++) {
            // The scene goes through a texture of half floats now.
            assertEquals(plain.rgba[i], frames.get(5).rgba[i], plain.rgba[i] * 0.01f + 1e-3f, "after the glass is gone");
        }
    }

    @Test
    void glassBalls() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            for (int i = 0; i < 5; i++) {
                Geometry ball = glass(app, new Sphere(48, 64, 0.6f), i * 1.4f - 2.8f, 0f, 1f);
                ball.getMaterial().setFloat("Strength", 0.12f);
                ball.getMaterial().setFloat("Level", i * 1.5f);
                ball.getMaterial().setColor("Tint", new ColorRGBA(0.8f, 0.95f, 1f, 1f));
            }
        });
        HdrRenderer.render(WIDTH * 2, HEIGHT * 2, this::setUp, steps).get(0).save("refraction-balls", 1f);
    }
}
