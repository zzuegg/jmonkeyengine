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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.TangentBinormalGenerator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks screen space reflections against the real thing, a mirrored copy of the scene below a
 * mirror, and measures noise and blur in motion.
 */
@Tag("integration")
class TestScreenSpaceReflections {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    private Geometry ball;

    private static Geometry add(SimpleApplication app, Node parent, Mesh mesh, ColorRGBA color, float metallic,
            float roughness) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        parent.attachChild(geometry);
        return geometry;
    }

    private static void setPipeline(SimpleApplication app, ScreenSpaceReflections reflections) {
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        if (reflections != null) {
            graph.setTechnique(RenderSlots.REFLECTIONS, reflections);
        }
        app.getViewPort().setPipeline(graph);
    }

    private static List<Consumer<SimpleApplication>> wait(int frames) {
        return Collections.nCopies(frames, app -> { });
    }

    private static void setCamera(SimpleApplication app, float x) {
        app.getCamera().setLocation(new Vector3f(x, 2.5f, 8f));
        app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
    }

    private void setUp(SimpleApplication app) {
        setCamera(app, 0f);
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1.6f, -0.7f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
        root.addLight(probe.getLocalLightList().get(0));
        // A glossy floor, rougher from left to right
        for (int i = 0; i < 4; i++) {
            add(app, root, new Box(1.5f, 0.1f, 6f), ColorRGBA.DarkGray, 0.5f, 0.02f + 0.15f * i)
                    .setLocalTranslation(-4.5f + 3f * i, -0.1f, 0f);
        }
        for (int i = 0; i < 4; i++) {
            Geometry pillar = add(app, root, new Box(0.3f, 1f, 0.3f), ColorRGBA.Orange, 0f, 0.8f);
            pillar.setLocalTranslation(-4.5f + 3f * i, 1f, -2f);
        }
        ball = add(app, root, new Sphere(48, 48, 0.8f), ColorRGBA.White, 1f, 0.05f);
        ball.setLocalTranslation(0f, 0.9f, 0f);
        add(app, root, new Sphere(32, 32, 0.4f), ColorRGBA.Green, 0f, 0.4f).setLocalTranslation(-2f, 0.4f, 1f);
        setPipeline(app, new ScreenSpaceReflections());
    }

    @ParameterizedTest
    @EnumSource(names = {"LOW", "MEDIUM"})
    void sharpAlsoInMotion(Quality quality) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        long[] times = new long[2];
        for (int i = 0; i < 140; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == 0) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setQuality(quality);
                } else if (frame == 10 || frame == 39) {
                    times[frame / 39] = System.nanoTime();
                }
                if (frame >= 40 && frame < 60) {
                    ball.move(0.05f, 0f, 0f);
                } else if (frame >= 90 && frame < 110) {
                    setCamera(app, (frame - 89) * 0.08f);
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int i : new int[]{0, 39, 59, 89, 109, 139}) {
            frames.get(i).save("ss-reflections-" + quality + "-" + i, 1f);
        }
        double flicker = 0;
        for (int i = 30; i < 39; i++) {
            flicker = Math.max(flicker, getDifference(frames.get(i), frames.get(i + 1)));
        }
        double ballError = getDifference(frames.get(59), frames.get(89));
        double cameraError = getDifference(frames.get(109), frames.get(139));
        String values = quality + ", " + (times[1] - times[0]) / 29 / 1000 + " us per frame, still " + flicker + ", ball moving " + ballError + ", camera moving " + cameraError;
        System.out.println("measure " + values);
        assertTrue(flicker < 0.01, "Noise in a still picture: " + values);
        assertTrue(ballError < 0.03, "A trail or blur behind the ball: " + values);
        assertTrue(cameraError < 0.03, "Blur while the camera moves: " + values);
    }

    /**
     * Looks at a mirror on the floor, and compares it with an opening to a mirrored copy of the
     * scene.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mirrorMatchesMirroredScene(boolean parallel) throws Exception {
        List<Frame> pictures = new ArrayList<>();
        int[] horizon = new int[1];
        for (int variant = 0; variant < 3; variant++) {
            boolean copy = variant == 1;
            boolean without = variant == 2;
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                Camera camera = app.getCamera();
                if (parallel) {
                    // The near plane is behind the location.
                    camera.setParallelProjection(true);
                    float width = 3f * WIDTH / HEIGHT;
                    camera.setFrustum(-20f, 30f, -width, width, 3f, -3f);
                }
                camera.setLocation(new Vector3f(0f, 1.2f, 7f));
                camera.lookAt(new Vector3f(0f, 0.4f, 0f), Vector3f.UNIT_Y);
                camera.update();
                horizon[0] = (int) camera.getScreenCoordinates(new Vector3f(0f, 0f, -6f)).y;
                Node root = app.getRootNode();
                addObjects(app, root, 1f);
                // Looks the same from above and below.
                root.addLight(new DirectionalLight(new Vector3f(-0.4f, 0f, -1f).normalizeLocal(),
                        ColorRGBA.White.mult(3f)));
                if (copy) {
                    addObjects(app, root, -1f);
                } else {
                    Geometry mirror = add(app, root, new Quad(40f, 40f), ColorRGBA.White, 1f, 0f);
                    mirror.rotate(-FastMath.HALF_PI, 0f, 0f);
                    mirror.setLocalTranslation(-20f, 0f, 20f);
                }
                setPipeline(app, without ? null : new ScreenSpaceReflections());
            }, wait(20));
            pictures.add(frames.get(19));
        }
        String name = "ss-reflections-mirror" + (parallel ? "-parallel" : "");
        pictures.get(0).save(name, 1f);
        pictures.get(1).save(name + "-expected", 1f);
        pictures.get(2).save(name + "-without", 1f);

        // The middle of the mirror. Closer to the camera, it shows what is above the picture.
        int found = 0;
        int wrong = 0;
        int count = 0;
        for (int y = horizon[0] / 3; y < horizon[0] - 2; y++) {
            for (int x = WIDTH / 5; x < WIDTH * 4 / 5; x++) {
                double light = 0;
                double difference = 0;
                for (int c = 0; c < 3; c++) {
                    float value = pictures.get(0).get(x, y, c);
                    light = Math.max(light, value);
                    difference = Math.max(difference, Math.abs(value - pictures.get(1).get(x, y, c)));
                }
                // Without light probes, what the picture doesn't show is black.
                found += light > 0.02 ? 1 : 0;
                wrong += light > 0.02 && difference > 0.15 ? 1 : 0;
                count++;
            }
        }
        System.out.println("measure " + name + " found " + (double) found / count + ", wrong " + (double) wrong / found);
        assertTrue(found > 0.8 * count, "Found too little: " + found + " of " + count);
        assertTrue(wrong < 0.03 * found, "The mirror shows something else: " + wrong + " of " + found);
    }

    /**
     * A bumpy floor alone in the dark, seen at a flat angle. It has nothing to reflect, not even
     * itself, and an object with normals without a length must not spread through the picture.
     */
    @Test
    void bumpyFloorReflectsNothing() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (boolean reflections : new boolean[]{false, true}) {
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                app.getCamera().setLocation(new Vector3f(0f, 0.6f, 7f));
                app.getCamera().lookAt(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y);
                Node root = app.getRootNode();
                root.addLight(new DirectionalLight(new Vector3f(-0.4f, -1f, -0.2f).normalizeLocal(),
                        ColorRGBA.White.mult(3f)));
                Quad quad = new Quad(40f, 40f);
                quad.scaleTextureCoordinates(new Vector2f(10f, 10f));
                TangentBinormalGenerator.generate(quad);
                Geometry floor = add(app, root, quad, ColorRGBA.White, 0.3f, 0.1f);
                Texture bumps = app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
                bumps.setWrap(Texture.WrapMode.Repeat);
                floor.getMaterial().setTexture("NormalMap", bumps);
                floor.rotate(-FastMath.HALF_PI, 0f, 0f);
                floor.setLocalTranslation(-20f, 0f, 20f);
                Mesh broken = new Quad(0.3f, 0.3f);
                broken.setBuffer(VertexBuffer.Type.Normal, 3, new float[12]);
                add(app, root, broken, ColorRGBA.Black, 0f, 0.2f).setLocalTranslation(2f, 0.8f, 1f);
                setPipeline(app, reflections ? new ScreenSpaceReflections() : null);
            }, wait(20));
            pictures.add(frames.get(19));
        }
        Frame difference = new Frame(WIDTH, HEIGHT);
        for (int i = 0; i < difference.rgba.length; i++) {
            difference.rgba[i] = pictures.get(1).rgba[i] - pictures.get(0).rgba[i];
        }
        pictures.get(1).save("ss-reflections-bumpy", 1f);
        difference.save("ss-reflections-bumpy-difference", 1f);
        int broken = 0;
        int changed = 0;
        int lit = 0;
        for (int i = 0; i < pictures.get(0).rgba.length; i++) {
            float before = pictures.get(0).rgba[i];
            float after = pictures.get(1).rgba[i];
            if (Float.isNaN(after) || Float.isInfinite(after)) {
                broken++;
            } else if (i % 4 != 3) {
                changed += Math.abs(after - before) > 0.02f ? 1 : 0;
                lit += before > 0.1f ? 1 : 0;
            }
        }
        System.out.println("measure bumpy broken " + broken + ", changed " + changed + " of " + lit);
        assertTrue(lit > 10000, "No floor");
        // The quad itself is lit with its broken normals, and nothing around it.
        assertTrue(broken < 4 * 1000, broken + " broken values");
        assertTrue(changed < 0.01 * lit, "The floor reflects itself: " + changed + " of " + lit);
    }

    /** Adds a wall and some objects above the mirror (side = 1) or below it (-1). */
    private static void addObjects(SimpleApplication app, Node root, float side) {
        Box box = new Box(20f, 4f, 0.5f);
        box.scaleTextureCoordinates(new Vector2f(4f, side));
        Geometry wall = add(app, root, box, ColorRGBA.LightGray, 0f, 1f);
        Texture bricks = app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg");
        bricks.setWrap(Texture.WrapMode.Repeat);
        wall.getMaterial().setTexture("BaseColorMap", bricks);
        wall.setLocalTranslation(0f, 4f * side, -6.5f);
        add(app, root, new Box(0.4f, 0.7f, 0.4f), ColorRGBA.Red, 0f, 1f).setLocalTranslation(-1.5f, 0.7f * side, 1f);
        add(app, root, new Box(0.3f, 0.5f, 0.3f), ColorRGBA.Blue, 0f, 1f).setLocalTranslation(1.6f, 1f * side, -1f);
        add(app, root, new Sphere(32, 32, 0.5f), ColorRGBA.Green, 0f, 1f).setLocalTranslation(0f, 0.7f * side, -2f);
    }

    /** Returns the root mean square difference, for colors limited to 1. */
    private static double getDifference(Frame a, Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                double d = Math.min(1f, a.rgba[i]) - Math.min(1f, b.rgba[i]);
                sum += d * d;
            }
        }
        return Math.sqrt(sum / (3.0 * a.width * a.height));
    }
}
