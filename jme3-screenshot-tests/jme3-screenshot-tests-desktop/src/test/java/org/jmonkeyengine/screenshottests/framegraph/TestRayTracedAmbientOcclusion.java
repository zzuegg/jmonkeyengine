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
import com.jme3.light.AmbientLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.RayTracedAmbientOcclusion;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Checks ray traced ambient occlusion where the right amount is known, and measures how much
 * noise and blur it has while something moves.
 */
@Tag("integration")
class TestRayTracedAmbientOcclusion {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int WIDTH_OF_AREA = 10;

    /** A place on the floor, by its distance from the wall. */
    private static final float NEAR_WALL = 0.2f;

    /** How the scene is lit, and what fills the G-buffer. */
    enum Lighting {
        FORWARD, DEFERRED, VISIBILITY_BUFFER
    }

    private Lighting lighting = Lighting.FORWARD;
    private Geometry ball;

    @BeforeEach
    void requireVulkan() {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
    }

    private void setUp(SimpleApplication app) {
        setCamera(app, 0f);
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        if (lighting != Lighting.FORWARD) {
            // PBR materials get their ambient light from probes.
            Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
            app.getRootNode().addLight(probe.getLocalLightList().get(0));
        }
        add(app, new Box(20f, 0.1f, 20f)).setLocalTranslation(0f, -0.1f, 0f);
        // The front of the wall is at z = 0.
        add(app, new Box(20f, 10f, 0.1f)).setLocalTranslation(0f, 10f, -0.1f);
        add(app, new Box(0.5f, 0.5f, 0.5f)).setLocalTranslation(2f, 0.5f, 1.5f);
        ball = add(app, new Sphere(32, 32, 0.5f));
        ball.setLocalTranslation(-2f, 0.5f, 2f);

        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new RayTracedAmbientOcclusion());
        if (lighting != Lighting.FORWARD) {
            graph.setTechnique(RenderSlots.GEOMETRY, lighting == Lighting.DEFERRED
                    ? new GBufferGeometry() : new VisibilityBuffer());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        }
        app.getViewPort().setPipeline(graph);
    }

    private static void setCamera(SimpleApplication app, float x) {
        app.getCamera().setLocation(new Vector3f(x, 3f, 8f));
        app.getCamera().lookAt(new Vector3f(0f, 0.5f, 0f), Vector3f.UNIT_Y);
    }

    private Geometry add(SimpleApplication app, Mesh mesh) {
        Material material = new Material(app.getAssetManager(), lighting != Lighting.FORWARD ? "Common/MatDefs/Light/PBRLighting.j3md"
                : "Common/MatDefs/Light/Lighting.j3md");
        if (lighting != Lighting.FORWARD) {
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 1f);
        }
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    @ParameterizedTest
    @EnumSource
    void rightAmountAlsoInMotion(Lighting lighting) throws Exception {
        this.lighting = lighting;
        Vector3f corner = new Vector3f();
        Vector3f open = new Vector3f();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 140; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == 39) {
                    app.getCamera().getScreenCoordinates(new Vector3f(0f, 0f, NEAR_WALL), corner);
                    app.getCamera().getScreenCoordinates(new Vector3f(0f, 0f, 3f), open);
                } else if (frame >= 40 && frame < 60) {
                    ball.move(0.05f, 0f, 0f);
                } else if (frame >= 90 && frame < 110) {
                    setCamera(app, (frame - 89) * 0.08f);
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        String name = "rt-occlusion-" + lighting.name().toLowerCase(Locale.ROOT);
        for (int i : new int[]{0, 39, 59, 89, 109, 139}) {
            frames.get(i).save(name + "-" + i, 1f);
        }

        Frame still = frames.get(39);
        double lit = getAverage(still, open, 4);
        double flicker = 0;
        for (int i = 30; i < 39; i++) {
            flicker = Math.max(flicker, getDifference(frames.get(i), frames.get(i + 1)) / lit);
        }
        double ballError = getDifference(frames.get(59), frames.get(89)) / lit;
        double cameraError = getDifference(frames.get(109), frames.get(139)) / lit;
        String values = "still " + flicker + ", ball moving " + ballError + ", camera moving " + cameraError
                + ", at the wall " + getAverage(still, corner, 0) / lit
                + " instead of " + getExpected(NEAR_WALL);
        System.out.println("SHADOWS rt " + name + " " + values);
        assertTrue(lit > 0.1, "Too dark: " + lit);
        assertEquals(getExpected(NEAR_WALL), getAverage(still, corner, 0) / lit, 0.05, values);
        assertTrue(flicker < 0.008, "Noise in a still picture: " + values);
        assertTrue(ballError < 0.015, "A trail or blur behind the ball: " + values);
        assertTrue(cameraError < 0.01, "Blur while the camera moves: " + values);
    }

    /** Integrates how much ambient light the floor gets at some distance from an endless wall. */
    private static double getExpected(double distance) {
        int steps = 500;
        double sum = 0;
        for (int i = 0; i < steps; i++) {
            double radius = Math.sqrt((i + 0.5) / steps);
            for (int j = 0; j < steps; j++) {
                // The part of the direction that points to the wall
                double toWall = radius * Math.cos(2 * Math.PI * (j + 0.5) / steps);
                double hit = toWall > 0 ? distance / toWall : Double.POSITIVE_INFINITY;
                sum += 1 - Math.max(0, Math.min(1, (1 - hit) / 0.615));
            }
        }
        return sum / (steps * steps);
    }

    private static double getAverage(Frame frame, Vector3f place, int size) {
        double sum = 0;
        for (int y = -size; y <= size; y++) {
            for (int x = -WIDTH_OF_AREA; x <= WIDTH_OF_AREA; x++) {
                sum += frame.get((int) place.x + x, (int) place.y + y, 1);
            }
        }
        return sum / ((2 * size + 1) * (2 * WIDTH_OF_AREA + 1));
    }

    private static double getDifference(Frame a, Frame b) {
        double sum = 0;
        for (int i = 1; i < a.rgba.length; i += 4) {
            double d = a.rgba[i] - b.rgba[i];
            sum += d * d;
        }
        return Math.sqrt(sum / (a.width * a.height));
    }
}
