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
import com.jme3.asset.AssetManager;
import com.jme3.light.AreaLight;
import com.jme3.light.AreaLight.Shape;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares {@link AreaLight} with the sum of many small parts of the light, and the lighting
 * techniques and shader languages with each other.
 */
@Tag("integration")
class TestAreaLights {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int STEP = 20;
    private static final int SAMPLES = 160;
    private static final String PHONG = "Common/MatDefs/Light/Lighting.j3md";

    private FrameGraph graph;

    private void setUp(SimpleApplication app, RenderTechnique lighting, boolean slang) {
        if (slang) {
            Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.Slang));
        } else {
            app.getRenderer().getCaps().remove(Caps.Slang);
        }
        app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 200f);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.LIGHTING, lighting);
        app.getViewPort().setPipeline(graph);
    }

    private static void look(SimpleApplication app, Vector3f from, Vector3f to) {
        app.getCamera().setLocation(from);
        app.getCamera().lookAt(to, Vector3f.UNIT_Y);
    }

    private static List<AreaLight> createLights() {
        ColorRGBA color = new ColorRGBA(3f, 2f, 1f, 1f);
        AreaLight window = new AreaLight(Shape.Rectangle, 2f, 1.2f, new Vector3f(0f, 1f, -2f), color);
        window.setDirection(new Vector3f(0.2f, -0.2f, 1f), Vector3f.UNIT_Y);
        // Partly below the floor
        AreaLight low = new AreaLight(Shape.Rectangle, 1.5f, 2f, new Vector3f(0.5f, 0.4f, -2f), color);
        low.setDirection(Vector3f.UNIT_Z, Vector3f.UNIT_Y);
        AreaLight lamp = new AreaLight(Shape.Disk, 1.6f, 1f, new Vector3f(-0.5f, 1.5f, -1f), color);
        lamp.setDirection(new Vector3f(0.1f, -1f, 0.3f), Vector3f.UNIT_Z);
        AreaLight ball = new AreaLight(Shape.Sphere, 1f, 1f, new Vector3f(0.4f, 0.8f, -1f), color);
        AreaLight tube = new AreaLight(Shape.Tube, 2.5f, 0.1f, new Vector3f(0f, 0.6f, -1f), color);
        tube.setRotation(new Quaternion().fromAngles(0f, 0.4f, 0.1f));
        return List.of(window, low, lamp, ball, tube);
    }

    /** Splits the surface of a light into parts, with a position, a normal, and the size in w. */
    static List<double[]> split(AreaLight light, int samples) {
        List<double[]> parts = new ArrayList<>();
        Vector3f x = light.getHalfWidth(new Vector3f());
        Vector3f y = light.getHalfHeight(new Vector3f());
        double halfWidth = x.length();
        double halfHeight = y.length();
        Vector3f normal = x.cross(y).normalizeLocal();
        Vector3f center = light.getPosition();
        for (int i = 0; i < samples; i++) {
            for (int j = 0; j < samples; j++) {
                double u = (i + 0.5) / samples;
                double v = (j + 0.5) / samples;
                double angle = v * 2 * Math.PI;
                double[] n = {normal.x, normal.y, normal.z};
                double[] p = new double[3];
                double a;
                double b;
                double c = 0;
                double area;
                switch (light.getShape()) {
                    case Rectangle:
                        a = u * 2 - 1;
                        b = v * 2 - 1;
                        area = 4 * halfWidth * halfHeight;
                        break;
                    case Disk:
                        a = Math.sqrt(u) * Math.cos(angle);
                        b = Math.sqrt(u) * Math.sin(angle);
                        area = Math.PI * halfWidth * halfHeight;
                        break;
                    case Sphere:
                        c = u * 2 - 1;
                        a = Math.sqrt(1 - c * c) * Math.cos(angle);
                        b = Math.sqrt(1 - c * c) * Math.sin(angle);
                        area = 4 * Math.PI * halfHeight * halfHeight;
                        break;
                    default:
                        a = u * 2 - 1;
                        b = Math.cos(angle);
                        c = Math.sin(angle);
                        area = 4 * Math.PI * halfWidth * halfHeight;
                }
                for (int k = 0; k < 3; k++) {
                    double away = y.get(k) * b + normal.get(k) * c * halfHeight;
                    p[k] = center.get(k) + x.get(k) * a + away;
                    if (light.getShape() == Shape.Sphere) {
                        n[k] = (p[k] - center.get(k)) / halfHeight;
                    } else if (light.getShape() == Shape.Tube) {
                        n[k] = away / halfHeight;
                    }
                }
                parts.add(new double[]{p[0], p[1], p[2], n[0], n[1], n[2], area / (samples * samples)});
            }
        }
        return parts;
    }

    /** Adds up the reflection of all parts at a point on the floor, like PBR.glsllib for each part. */
    private static double reflect(List<double[]> parts, Vector3f point, Vector3f eye, double diffuse,
            double f0, double roughness) {
        Vector3f view = eye.subtract(point).normalizeLocal();
        double alpha = roughness * roughness;
        double alpha2 = alpha * alpha;
        double k = alpha / 2;
        double nv = view.y;
        double sum = 0;
        for (double[] part : parts) {
            double x = part[0] - point.x;
            double y = part[1] - point.y;
            double z = part[2] - point.z;
            double distance = Math.sqrt(x * x + y * y + z * z);
            x /= distance;
            y /= distance;
            z /= distance;
            double facing = -(x * part[3] + y * part[4] + z * part[5]);
            if (y <= 0 || facing <= 0) {
                continue;
            }
            double hx = x + view.x;
            double hy = y + view.y;
            double hz = z + view.z;
            double length = Math.sqrt(hx * hx + hy * hy + hz * hz);
            double nh = hy / length;
            double hv = (hx * view.x + hy * view.y + hz * view.z) / length;
            double t = nh * nh * (alpha2 - 1) + 1;
            double d = alpha2 / (Math.PI * t * t);
            double g = (nv + Math.sqrt((nv - nv * k) * nv + k)) * (y + Math.sqrt((y - y * k) * y + k));
            double fresnel = f0 + (1 - f0) * Math.pow(1 - hv, 5);
            double reflected = diffuse * (1 - fresnel) / Math.PI + d * fresnel / Math.max(g, 0.01);
            sum += reflected * y * facing * part[6] / (distance * distance);
        }
        return sum;
    }

    private void compareWithParts(RenderTechnique lighting, boolean slang, String name) throws Exception {
        List<AreaLight> lights = createLights();
        double[][] surfaces = {{0, 0.9}, {0, 0.4}, {1, 0.6}, {1, 0.25}};
        Vector3f eye = new Vector3f(0.3f, 1.2f, 3.5f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (AreaLight light : lights) {
            for (double[] surface : surfaces) {
                steps.add(app -> {
                    app.getRootNode().getLocalLightList().clear();
                    app.getRootNode().addLight(light);
                    Material material = ((Geometry) app.getRootNode().getChild("Floor")).getMaterial();
                    material.setFloat("Metallic", (float) surface[0]);
                    material.setFloat("Roughness", (float) surface[1]);
                });
            }
        }
        Camera[] camera = new Camera[1];
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, lighting, slang);
            camera[0] = app.getCamera();
            Geometry floor = TestDeferredLighting.pbr(app.getAssetManager(), new Geometry("Floor", new Box(30f, 0.1f, 30f)),
                    new ColorRGBA(0.5f, 0.5f, 0.5f, 1f), 0f, 1f);
            TestDeferredLighting.place(app.getRootNode(), floor, 0f, -0.1f, 0f);
            TestDeferredLighting.smoothHighlights(app.getRootNode(), false);
            look(app, eye, new Vector3f(0f, 0f, 0f));
        }, steps);

        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            HdrRenderer.Frame frame = frames.get(i);
            AreaLight light = lights.get(i / surfaces.length);
            double[] surface = surfaces[i % surfaces.length];
            List<double[]> parts = split(light, SAMPLES);
            double sum = 0;
            double error = 0;
            double bias = 0;
            double worst = 0;
            double brightest = 0;
            for (int y = STEP / 2; y < HEIGHT; y += STEP) {
                for (int x = STEP / 2; x < WIDTH; x += STEP) {
                    Vector2f pixel = new Vector2f(x + 0.5f, y + 0.5f);
                    Vector3f near = camera[0].getWorldCoordinates(pixel, 0f);
                    Vector3f direction = camera[0].getWorldCoordinates(pixel, 0.9f).subtractLocal(near).normalizeLocal();
                    if (direction.y > -0.03f) {
                        continue;
                    }
                    Vector3f point = near.add(direction.mult(-near.y / direction.y));
                    double metallic = surface[0];
                    double expected = light.getColor().r * reflect(parts, point, eye, 0.5 * (1 - metallic),
                            0.04 + (0.5 - 0.04) * metallic, surface[1]);
                    double actual = frame.get(x, y, 0);
                    sum += expected;
                    error += Math.abs(actual - expected);
                    bias += actual - expected;
                    worst = Math.max(worst, Math.abs(actual - expected));
                    brightest = Math.max(brightest, expected);
                }
            }
            String label = light.getShape() + "-" + i;
            frame.save("area-" + name + "-" + label, 0.6f);
            String result = String.format("%s %s, metallic %.0f, roughness %.2f: mean error %.4f (bias %.4f), largest %.4f of the brightest %.4f%n",
                    name, label, surface[0], surface[1], error / sum, bias / sum, worst / brightest, brightest);
            System.out.print(result);
            // Rough metal reflects too much light from below the horizon, because one shape has to
            // stand for the whole reflection. Exact in the middle of highlights and for diffuse light.
            boolean isWorstCase = i / surfaces.length == 1 && surface[0] == 1 && surface[1] > 0.5;
            double allowed = isWorstCase ? 0.35 : surface[0] == 1 && surface[1] > 0.5 ? 0.2 : surface[1] > 0.8 ? 0.05 : 0.1;
            if (!(error < allowed * sum) || !(worst < Math.max(allowed * 0.75, 0.1) * brightest)) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    @Test
    void matchesSumOfPartsForwardPlus() throws Exception {
        compareWithParts(new ForwardPlusLighting(), false, "glsl");
    }

    @Test
    void matchesSumOfPartsForwardPlusSlang() throws Exception {
        compareWithParts(new ForwardPlusLighting(), true, "slang");
    }

    @Test
    void matchesSumOfPartsDeferred() throws Exception {
        compareWithParts(new DeferredLighting(), false, "deferred");
    }

    private static Geometry phong(AssetManager assets, Geometry geometry, ColorRGBA color, float shininess) {
        Material material = new Material(assets, PHONG);
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("Specular", ColorRGBA.Gray);
        material.setFloat("Shininess", shininess);
        geometry.setMaterial(material);
        return geometry;
    }

    /** All kinds of lights and materials together. */
    private static void addScene(SimpleApplication app) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        Geometry floor = TestDeferredLighting.pbr(assets, new Geometry("Floor", new Box(5f, 0.1f, 5f)), ColorRGBA.Gray, 0f, 0.35f);
        TestDeferredLighting.place(root, floor, 0f, -0.1f, 0f);
        for (int i = 0; i < 5; i++) {
            TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets, TestDeferredLighting.ball(),
                    new ColorRGBA(0.9f, 0.6f, 0.4f, 1f), i % 2, 0.15f + i * 0.2f), i * 1.1f - 2.2f, 0.45f, 0.5f);
            TestDeferredLighting.place(root, phong(assets, TestDeferredLighting.ball(),
                    new ColorRGBA(0.4f, 0.6f, 0.9f, 1f), i * i * 16f), i * 1.1f - 2.2f, 0.45f, 2f);
        }
        for (int i = 0; i < 2; i++) {
            Geometry wall = new Geometry("Wall", new Box(2f, 1f, 0.1f));
            MikktspaceTangentGenerator.generate(wall);
            if (i == 0) {
                TestDeferredLighting.pbr(assets, wall, ColorRGBA.White, 0f, 0.4f);
            } else {
                phong(assets, wall, ColorRGBA.White, 40f);
            }
            wall.getMaterial().setTexture("NormalMap", assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
            TestDeferredLighting.place(root, wall, i * 4.2f - 2.1f, 1f, -2.5f);
        }
        TestDeferredLighting.smoothHighlights(root, false);

        AreaLight panel = new AreaLight(Shape.Rectangle, 1.2f, 0.6f, new Vector3f(-2f, 2f, -0.8f), new ColorRGBA(4f, 4f, 3f, 1f));
        panel.setDirection(new Vector3f(0.2f, -1f, 0.2f), Vector3f.UNIT_Z);
        root.addLight(panel);
        AreaLight screen = new AreaLight(Shape.Rectangle, 1.6f, 0.9f, new Vector3f(4f, 0.8f, 0f), new ColorRGBA(0.5f, 1f, 4f, 1f));
        screen.setDirection(new Vector3f(-1f, 0f, 0f), Vector3f.UNIT_Y);
        screen.setTwoSided(true);
        root.addLight(screen);
        AreaLight disk = new AreaLight(Shape.Disk, 1f, 1f, new Vector3f(1.8f, 2.2f, -0.6f), new ColorRGBA(4f, 1f, 1f, 1f));
        disk.setDirection(new Vector3f(0f, -1f, -0.4f), Vector3f.UNIT_Z);
        disk.setRange(4f);
        root.addLight(disk);
        root.addLight(new AreaLight(Shape.Sphere, 0.5f, 0.5f, new Vector3f(-3.6f, 0.6f, 1.2f), new ColorRGBA(1f, 6f, 1f, 1f)));
        AreaLight tube = new AreaLight(Shape.Tube, 2.5f, 0.08f, new Vector3f(0f, 0.15f, 1.3f), new ColorRGBA(8f, 2f, 6f, 1f));
        root.addLight(tube);
        for (int i = 0; i < 6; i++) {
            root.addLight(new PointLight(new Vector3f(i - 3f, 0.5f, 3f), new ColorRGBA(0.5f, 0.5f, 0.2f, 1f), 1.5f));
        }
    }

    @Test
    void looksTheSameWithAllTechniques() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int view = 0; view < 3; view++) {
            int current = view;
            steps.add(app -> {
                app.getCamera().setParallelProjection(current == 2);
                if (current == 2) {
                    app.getCamera().setFrustum(-20f, 50f, -5f, 5f, 2.8f, -2.8f);
                }
                look(app, current == 1 ? new Vector3f(-3f, 0.3f, 4.5f) : new Vector3f(0.5f, 3f, 7f), new Vector3f(0f, 0.6f, 0f));
            });
        }
        List<List<HdrRenderer.Frame>> results = new ArrayList<>();
        for (int variant = 0; variant < 4; variant++) {
            boolean slang = variant % 2 == 1;
            RenderTechnique lighting = variant < 2 ? new ForwardPlusLighting() : new DeferredLighting();
            try {
                results.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                    setUp(app, lighting, slang);
                    addScene(app);
                }, steps));
            } catch (org.opentest4j.TestAbortedException noSlang) {
                results.add(null);
            }
        }
        StringBuilder problems = new StringBuilder();
        String[] names = {"forward-glsl", "forward-slang", "deferred-glsl", "deferred-slang"};
        for (int variant = 0; variant < names.length; variant++) {
            if (results.get(variant) == null) {
                continue;
            }
            for (int view = 0; view < steps.size(); view++) {
                String name = "area-" + names[variant] + "-" + view;
                results.get(variant).get(view).save(name, 0.6f);
                if (variant > 0) {
                    TestDeferredLighting.compare(name, results.get(0).get(view), results.get(variant).get(view), 0.002, problems);
                }
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    @Test
    void worksWithGlobalIllumination() throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            setUp(app, new DeferredLighting(), app.getRenderer().getCaps().contains(Caps.Slang));
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
            addScene(app);
            look(app, new Vector3f(0.5f, 3f, 7f), new Vector3f(0f, 0.6f, 0f));
        }, List.of(app -> { }, app -> { }, app -> { }));
        // In the light of the lamps
        assertTrue(frames.get(2).get(WIDTH / 4, HEIGHT / 8, 0) > 0.05f, "no light");
        for (float value : frames.get(2).rgba) {
            assertTrue(Float.isFinite(value));
        }
    }

    /** Light that moves slowly through the floor must fade without jumps. */
    @Test
    void changesSmoothlyWhileMoving() throws Exception {
        int count = 60;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            float height = 1f - i * 0.03f;
            steps.add(app -> {
                for (com.jme3.light.Light light : app.getRootNode().getLocalLightList()) {
                    AreaLight area = (AreaLight) light;
                    area.setPosition(new Vector3f(area.getPosition().x, height, 0f));
                }
            });
        }
        Camera[] camera = new Camera[1];
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            camera[0] = app.getCamera();
            setUp(app, new ForwardPlusLighting(), app.getRenderer().getCaps().contains(Caps.Slang));
            TestDeferredLighting.place(app.getRootNode(), TestDeferredLighting.pbr(app.getAssetManager(),
                    new Geometry("Floor", new Box(30f, 0.1f, 30f)), ColorRGBA.Gray, 0f, 0.4f), 0f, -0.1f, 0f);
            Shape[] shapes = Shape.values();
            for (int i = 0; i < shapes.length; i++) {
                AreaLight light = new AreaLight(shapes[i], 0.8f, shapes[i] == Shape.Tube ? 0.1f : 0.8f,
                        new Vector3f(i * 1.6f - 2.4f, 1f, 0f), ColorRGBA.White);
                light.setDirection(new Vector3f(0f, -0.3f, 1f), Vector3f.UNIT_Y);
                app.getRootNode().addLight(light);
            }
            look(app, new Vector3f(0f, 1.5f, 5f), new Vector3f(0f, 0f, 1f));
        }, steps);
        // Only below this row, because the lights pass through the floor behind it.
        int rows = (int) camera[0].getScreenCoordinates(new Vector3f(0f, 0f, 0.7f)).y;
        double jump = 0;
        for (int i = 1; i + 1 < count; i++) {
            float[] before = frames.get(i - 1).rgba;
            float[] now = frames.get(i).rgba;
            float[] after = frames.get(i + 1).rgba;
            int jumps = 0;
            for (int p = 0; p < rows * WIDTH / 2 * 4; p += 4) {
                assertTrue(now[p] >= 0f && now[p] < 2f, "strange brightness " + now[p]);
                double bend = Math.abs(before[p] - 2 * now[p] + after[p]);
                jump = Math.max(jump, bend);
                jumps += bend > 0.1 ? 1 : 0;
            }
            if (jumps > 0) {
                System.out.printf("step %d: %d pixels jump%n", i, jumps);
            }
        }
        frames.get(0).save("area-moving-first", 0.8f);
        frames.get(count / 2).save("area-moving-middle", 0.8f);
        frames.get(count - 1).save("area-moving-last", 0.8f);
        System.out.printf("largest change of speed %.4f%n", jump);
        // The part of the light that is below the floor does not reach it.
        assertEquals(0f, frames.get(count - 1).get(WIDTH / 4, HEIGHT / 8, 0), 0.02f);
        assertTrue(jump < 0.1, "the light jumps by " + jump);
    }
}
