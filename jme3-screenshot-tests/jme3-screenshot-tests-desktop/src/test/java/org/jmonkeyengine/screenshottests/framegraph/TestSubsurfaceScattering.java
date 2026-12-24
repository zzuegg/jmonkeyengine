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
import com.jme3.asset.TextureKey;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.DiscSubsurfaceScattering;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.post.technique.SubsurfaceTechnique;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.SubsurfaceProfile;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Compares subsurface scattering with the exact profile, summed up over all pixels, and checks
 * light through thin objects and pictures in motion.
 */
@Tag("integration")
class TestSubsurfaceScattering {

    private static final SubsurfaceProfile PROFILE = new SubsurfaceProfile(0.1f, 0.05f, 0.02f, 0.5f);

    private static Material createMaterial(SimpleApplication app, ColorRGBA color, float translucency) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.6f);
        material.setFloat("Subsurface", 1f);
        material.setInt("SubsurfaceProfile", 5);
        material.setFloat("SubsurfaceTranslucency", translucency);
        return material;
    }

    private static Geometry add(SimpleApplication app, Mesh mesh, Material material) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    private static SubsurfaceTechnique create(boolean disc) {
        return disc ? new DiscSubsurfaceScattering() : new SubsurfaceScattering();
    }

    private static FrameGraph setPipeline(SimpleApplication app, SubsurfaceTechnique scattering) {
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        if (scattering != null) {
            scattering.setProfile(5, PROFILE);
            graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, scattering);
        }
        app.getViewPort().setPipeline(graph);
        return graph;
    }

    private static Frame render(int width, int height, int count, Consumer<SimpleApplication> setup)
            throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
        return HdrRenderer.render(width, height, setup, steps).get(count - 1);
    }

    private static Frame render(int width, int height, Consumer<SimpleApplication> setup) throws Exception {
        return render(width, height, 3, setup);
    }

    /**
     * Lights spots on a wall, one of them on a tilted wall, and spreads the light with the exact
     * profile on the CPU.
     */
    @ParameterizedTest
    @CsvSource({
        "2.0, 0, false, false",
        "4.0, 0, false, false",
        "1.2, 0, false, false",
        "2.0, 1.0, false, false",
        "2.0, 0, true, false",
        "2.0, 0, false, true",
        "4.0, 0, false, true",
        "1.2, 0, false, true",
        "2.0, 1.0, false, true",
        "2.0, 0, true, true",
    })
    void matchesExactProfile(float distance, float tilt, boolean parallel, boolean disc) throws Exception {
        int width = 200;
        int height = 120;
        Camera[] camera = new Camera[1];
        Quaternion rotation = new Quaternion().fromAngles(0f, tilt, 0f);
        Frame[] frames = new Frame[2];
        for (int variant = 0; variant < 2; variant++) {
            boolean scatters = variant == 1;
            SubsurfaceTechnique scattering = create(disc);
            frames[variant] = render(width, height, app -> {
                camera[0] = app.getCamera();
                setUpSpots(app, distance, rotation, parallel);
                setPipeline(app, scatters ? scattering : null);
            });
        }
        String name = "subsurface-profile-" + (disc ? "disc-" : "") + distance + "-" + tilt + "-" + parallel;
        Frame expected = spread(frames[0], camera[0], rotation.mult(Vector3f.UNIT_Z));
        frames[0].save(name + "-without", 1f);
        expected.save(name + "-expected", 1f);
        frames[1].save(name, 1f);

        double sum = 0;
        double largest = 0;
        int compared = 0;
        double lightExpected = 0;
        double lightWith = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!isCompared(x, y)) {
                    continue;
                }
                compared++;
                for (int c = 0; c < 3; c++) {
                    double difference = frames[1].get(x, y, c) - expected.get(x, y, c);
                    sum += difference * difference;
                    largest = Math.max(largest, Math.abs(difference));
                    lightExpected += expected.get(x, y, c);
                    lightWith += frames[1].get(x, y, c);
                }
            }
        }
        double error = Math.sqrt(sum / (compared * 3));
        String values = "error " + error + ", largest " + largest + ", light " + lightWith / lightExpected;
        System.out.println("measure " + name + " " + values);
        assertTrue(lightExpected > 100, "No light: " + lightExpected);
        assertTrue(error < 0.015, values);
        assertEquals(1, lightWith / lightExpected, 0.05, values);
    }

    private static void setUpSpots(SimpleApplication app, float distance, Quaternion rotation, boolean parallel) {
        app.getCamera().setFrustumPerspective(45f, 5f / 3f, 0.1f, 100f);
        app.getCamera().setLocation(new Vector3f(0f, 0f, distance));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        if (parallel) {
            app.getCamera().setParallelProjection(true);
            app.getCamera().setFrustum(-5f, 50f, -5f / 3f, 5f / 3f, 1f, -1f);
        }
        app.getCamera().update();
        Geometry wall = add(app, new Quad(40f, 40f), createMaterial(app, ColorRGBA.White, 0f));
        wall.setLocalRotation(rotation);
        wall.setLocalTranslation(rotation.mult(new Vector3f(-20f, -20f, 0f)));
        wall.getMaterial().setFloat("Roughness", 1f);
        for (int i = 0; i < 2; i++) {
            SpotLight spot = new SpotLight();
            spot.setPosition(rotation.mult(new Vector3f(-0.1f + 0.4f * i, 0f, 5f)));
            spot.setDirection(rotation.mult(new Vector3f(0f, 0f, -1f)));
            spot.setSpotInnerAngle((i == 0 ? 1.6f : 0.4f) * FastMath.DEG_TO_RAD);
            spot.setSpotOuterAngle((i == 0 ? 1.7f : 0.5f) * FastMath.DEG_TO_RAD);
            spot.setSpotRange(100f);
            spot.setColor(ColorRGBA.White.mult(60f));
            app.getRootNode().addLight(spot);
        }
    }

    /**
     * The light gets across the whole picture here, so the places that are read are far apart. That
     * must not show as stripes.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fewSamplesLeaveNoStripes(boolean disc) throws Exception {
        Frame[] frames = new Frame[2];
        for (int variant = 0; variant < 2; variant++) {
            SubsurfaceTechnique scattering = create(disc);
            if (variant == 1 && disc) {
                ((DiscSubsurfaceScattering) scattering).setSamples(256);
            } else if (variant == 1) {
                ((SubsurfaceScattering) scattering).setSamples(64);
            }
            frames[variant] = render(200, 120, app -> {
                setUpSpots(app, 0.7f, Quaternion.IDENTITY, false);
                setPipeline(app, scattering);
            });
        }
        frames[0].save("subsurface-few-samples" + (disc ? "-disc" : ""), 1f);
        frames[1].save("subsurface-many-samples" + (disc ? "-disc" : ""), 1f);
        double[] stripes = new double[2];
        for (int variant = 0; variant < 2; variant++) {
            for (int y = 1; y < 119; y++) {
                for (int x = 1; x < 199; x++) {
                    Frame f = frames[variant];
                    float middle = f.get(x, y, 0);
                    stripes[variant] += Math.abs(f.get(x, y - 1, 0) + f.get(x, y + 1, 0) - 2 * middle)
                            + Math.abs(f.get(x - 1, y, 0) + f.get(x + 1, y, 0) - 2 * middle);
                }
            }
            stripes[variant] /= 118 * 198;
        }
        double difference = getDifference(frames[0], frames[1]);
        String values = "difference " + difference + ", stripes " + stripes[0] + " instead of " + stripes[1];
        System.out.println("measure subsurface samples " + (disc ? "disc " : "") + values);
        assertTrue(difference < 0.01, values);
        assertTrue(stripes[0] < 2 * stripes[1] + 0.001, values);
    }

    /** Spreads the light of a picture of a flat wall through the origin. */
    private static Frame spread(Frame frame, Camera camera, Vector3f normal) {
        int width = frame.width;
        int height = frame.height;
        Vector3f[] places = new Vector3f[(width + 1) * (height + 1)];
        for (int y = 0; y <= height; y++) {
            for (int x = 0; x <= width; x++) {
                Vector3f near = camera.getWorldCoordinates(new Vector2f(x, y), 0f);
                Ray ray = new Ray(near, camera.getWorldCoordinates(new Vector2f(x, y), 0.9f).subtract(near)
                        .normalizeLocal());
                places[y * (width + 1) + x] = near.add(
                        ray.getDirection().mult(-near.dot(normal) / ray.getDirection().dot(normal)));
            }
        }
        // Plain numbers, because there are hundreds of millions of pairs.
        int count = width * height;
        float[] centers = new float[count * 3];
        double[] areas = new double[count];
        for (int i = 0; i < count; i++) {
            int corner = i + i / width;
            Vector3f right = places[corner + 1].subtract(places[corner]);
            areas[i] = right.cross(places[corner + width + 1].subtract(places[corner])).length();
            System.arraycopy(getCenter(places, width, i).toArray(null), 0, centers, i * 3, 3);
        }
        double[] distances = {PROFILE.getDistance().x, PROFILE.getDistance().y, PROFILE.getDistance().z};
        Frame result = new Frame(width, height);
        IntStream.range(0, count).filter(i -> isCompared(i % width, i / width)).parallel().forEach(i -> {
            double[] light = new double[3];
            double[] weight = new double[3];
            for (int j = 0; j < count; j++) {
                double x = centers[j * 3] - centers[i * 3];
                double y = centers[j * 3 + 1] - centers[i * 3 + 1];
                double z = centers[j * 3 + 2] - centers[i * 3 + 2];
                double r = Math.sqrt(x * x + y * y + z * z);
                for (int c = 0; c < 3; c++) {
                    double d = distances[c];
                    if (r > 30 * d) {
                        continue;
                    }
                    double part;
                    if (i == j) {
                        // The profile is endless in the middle, so take the sum of a disk.
                        double e = Math.exp(-Math.sqrt(areas[j] / Math.PI) / d / 3);
                        part = 1 - 0.25 * e * e * e - 0.75 * e;
                    } else {
                        double e = Math.exp(-r / d / 3);
                        part = areas[j] * (e * e * e + e) / (8 * Math.PI * d * r);
                    }
                    light[c] += part * frame.rgba[j * 4 + c];
                    weight[c] += part;
                }
            }
            for (int c = 0; c < 3; c++) {
                result.rgba[i * 4 + c] = (float) (light[c] / weight[c]);
            }
        });
        return result;
    }

    /** One pixel in 9 is enough, and the exact sum takes long. */
    private static boolean isCompared(int x, int y) {
        return x % 3 == 1 && y % 3 == 1;
    }

    private static Vector3f getCenter(Vector3f[] corners, int width, int i) {
        int corner = i + i / width;
        return corners[corner].add(corners[corner + width + 2]).multLocal(0.5f);
    }

    /**
     * Looks at the back of a thin wall that the sun shines on. A bar in front of the wall has to
     * keep the light away, but not the wall itself.
     */
    @Test
    void lightShinesThroughThinWall() throws Exception {
        float[][] middle = new float[10][];
        for (int variant = 0; variant < 10; variant++) {
            float translucency = variant == 0 ? 0f : 0.9f;
            // Then three are lit by a lamp instead of the sun, and three by a light with a size.
            boolean lamp = variant >= 4;
            boolean area = variant >= 7;
            boolean shadows = variant == 2 || variant == 3 || variant >= 5 && variant != 7;
            boolean blocked = variant == 3 || variant == 6 || variant == 9;
            Frame frame = render(160, 120, app -> {
                app.getCamera().setLocation(new Vector3f(0f, 0f, 4f));
                app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                add(app, new Box(1f, 1f, 0.025f), createMaterial(app, ColorRGBA.White, translucency));
                if (blocked) {
                    add(app, new Box(0.6f, 0.6f, 0.05f), createMaterial(app, ColorRGBA.White, 0f))
                            .setLocalTranslation(0f, 0f, -1f);
                }
                app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
                DirectionalLight sun = new DirectionalLight(new Vector3f(0f, 0f, 1f), ColorRGBA.White.mult(4f));
                app.getRootNode().addLight(area ? new AreaLight(AreaLight.Shape.Sphere, 0.5f, 0.5f,
                        new Vector3f(0f, 0f, -3f), ColorRGBA.White.mult(144f)) : lamp
                        ? new PointLight(new Vector3f(0f, 0f, -6f), ColorRGBA.White.mult(144f), 100f) : sun);
                FrameGraph graph = setPipeline(app, new SubsurfaceScattering());
                if (shadows && lamp) {
                    graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
                } else if (shadows) {
                    graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
                }
            });
            frame.save("subsurface-through-wall-" + variant, 1f);
            middle[variant] = new float[]{frame.get(80, 60, 0), frame.get(80, 60, 1), frame.get(80, 60, 2)};
            System.out.println("measure through wall " + variant + " " + middle[variant][0] + " "
                    + middle[variant][1] + " " + middle[variant][2]);
        }
        assertEquals(0f, middle[0][0], 0.001f, "Light through a thick wall");
        // The thickness is 0.05, half the distance of red light.
        double red = 2 / Math.PI * (0.25 * Math.exp(-0.5) + 0.75 * Math.exp(-0.5 / 3)
                - 0.25 * Math.exp(-5) - 0.75 * Math.exp(-5 / 3.0));
        assertEquals(red, middle[1][0], 0.03, "Red light through a thin wall");
        assertTrue(middle[4][0] > 0.25f, "No light of a lamp through a thin wall");
        assertTrue(middle[7][0] > 0.25f, "No light of an area light through a thin wall");
        assertTrue(middle[1][0] > middle[1][1] && middle[1][1] > 1.5f * middle[1][2], "Not red");
        for (int c = 0; c < 3; c++) {
            assertEquals(middle[1][c], middle[2][c], 0.02f, "The wall shadows itself");
            // Some light spreads from beside the shadow.
            assertEquals(0f, middle[3][c], 0.07f, "No shadow on the other side");
            assertEquals(middle[4][c], middle[5][c], 0.02f, "The wall shadows itself from a lamp");
            assertEquals(0f, middle[6][c], 0.07f, "No shadow of a lamp on the other side");
            assertEquals(middle[7][c], middle[8][c], 0.02f, "The wall shadows itself from an area light");
            assertEquals(0f, middle[9][c], 0.07f, "No shadow of an area light on the other side");
        }
    }

    /**
     * A map makes the scattering weaker to the left. Two objects in front of the wall, one of them
     * drawn forward, must stay as they are.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mapAndOtherObjectsStopLight(boolean disc) throws Exception {
        int width = 200;
        int height = 100;
        Frame[] frames = new Frame[3];
        for (int variant = 0; variant < 3; variant++) {
            boolean scatters = variant > 0;
            boolean withoutSlang = variant == 2;
            frames[variant] = render(width, height, app -> {
                if (withoutSlang) {
                    app.getRenderer().getCaps().remove(Caps.Slang);
                }
                app.getCamera().setLocation(new Vector3f(0f, 0f, 3f));
                app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                Geometry wall = add(app, new Quad(8f, 8f), createMaterial(app, ColorRGBA.White, 1f));
                wall.setLocalTranslation(-4f, -4f, 0f);
                ByteBuffer pixels = BufferUtils.createByteBuffer(8);
                pixels.put(new byte[]{0, 0, 0, -1, -1, 0, 0, -1}).flip();
                wall.getMaterial().setTexture("SubsurfaceMap",
                        new Texture2D(new Image(Image.Format.RGBA8, 2, 1, pixels, ColorSpace.Linear)));
                Material plain = createMaterial(app, ColorRGBA.White, 0f);
                plain.clearParam("Subsurface");
                add(app, new Quad(0.3f, 0.3f), plain).setLocalTranslation(0.3f, 0.2f, 1f);
                Material forward = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
                forward.setColor("Color", ColorRGBA.Gray);
                add(app, new Quad(0.3f, 0.3f), forward).setLocalTranslation(0.3f, -0.5f, 1f);
                // So close that only an exact comparison keeps the light of the wall off it.
                add(app, new Quad(0.3f, 0.3f), forward).setLocalTranslation(-0.1f, -0.5f, 0.02f);
                SpotLight spot = new SpotLight();
                spot.setPosition(new Vector3f(0.5f, 0f, 5f));
                spot.setDirection(new Vector3f(0f, 0f, -1f));
                spot.setSpotInnerAngle(4f * FastMath.DEG_TO_RAD);
                spot.setSpotOuterAngle(4.1f * FastMath.DEG_TO_RAD);
                spot.setSpotRange(100f);
                spot.setColor(ColorRGBA.White.mult(60f));
                app.getRootNode().addLight(spot);
                setPipeline(app, scatters ? create(disc) : null);
            });
            frames[variant].save("subsurface-map-" + (disc ? "disc-" : "") + variant, 1f);
        }
        double others = 0;
        double wall = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double difference = Math.abs(frames[1].get(x, y, 0) - frames[0].get(x, y, 0));
                boolean covered = x >= 120 && x <= 134 && (y >= 63 && y <= 78 || y >= 20 && y <= 36)
                        || x >= 98 && x <= 106 && y >= 32 && y <= 40;
                if (covered) {
                    others = Math.max(others, difference);
                } else {
                    wall = Math.max(wall, difference);
                }
            }
        }
        System.out.println("measure subsurface covered " + others + ", wall " + wall);
        assertTrue(getDifference(frames[1], frames[2]) < 0.001, "GLSL and Slang differ: "
                + getDifference(frames[1], frames[2]));
        assertTrue(wall > 0.1, "Nothing happens on the wall");
        assertTrue(others < 0.002, "Light gets on other objects: " + others);
    }

    /**
     * Metal does not scatter light, also where its map is not completely white. Reflections in
     * screen space change skin as much as other surfaces.
     */
    @Test
    void metalAndReflectionsStay() throws Exception {
        for (boolean slang : new boolean[]{true, false}) {
            Frame[] metal = new Frame[2];
            for (int variant = 0; variant < 2; variant++) {
                boolean scatters = variant == 1;
                metal[variant] = render(160, 120, app -> {
                    if (!slang) {
                        app.getRenderer().getCaps().remove(Caps.Slang);
                    }
                    Material material = getMaterial(setUpHead(app, scatters));
                    material.setFloat("Metallic", 0.95f);
                    setPipeline(app, new SubsurfaceScattering());
                });
            }
            assertTrue(getDifference(metal[0], metal[1]) < 1e-6, "Metal changed, Slang " + slang);
        }
        double[] changes = new double[2];
        for (int scatters = 0; scatters < 2; scatters++) {
            Frame[] frames = new Frame[2];
            for (int variant = 0; variant < 2; variant++) {
                boolean skin = scatters == 1;
                boolean reflects = variant == 1;
                frames[variant] = render(160, 120, app -> {
                    getMaterial(setUpHead(app, skin)).setFloat("Roughness", 0.3f);
                    FrameGraph graph = setPipeline(app, new SubsurfaceScattering());
                    if (reflects) {
                        graph.setTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
                    }
                });
                frames[variant].save("subsurface-reflections-" + scatters + "-" + variant, 1f);
            }
            changes[scatters] = getDifference(frames[0], frames[1]);
        }
        // The head reflects parts of itself, with and without scattering.
        System.out.println("measure subsurface reflections " + changes[0] + " and " + changes[1]);
        assertEquals(changes[0], changes[1], 0.1 * changes[0], "Reflections change more on skin");
    }

    enum LightKind {
        SUN_AND_PROBE, LAMP, AREA, AREA_WITH_SHADOWS, BOUNCED
    }

    /**
     * Without a way below the surface, all light has to leave where it came in. The picture is then
     * the same as without scattering, so no kind of light may be missing or counted twice.
     */
    @ParameterizedTest
    @EnumSource(LightKind.class)
    void noLightGetsLost(LightKind kind) throws Exception {
        Frame[] frames = new Frame[4];
        for (int variant = 0; variant < 4; variant++) {
            boolean scatters = variant > 0;
            boolean reversed = variant == 2;
            boolean hasLight = variant < 3;
            // Bounced light takes a while.
            frames[variant] = render(160, 120, kind == LightKind.BOUNCED ? 60 : 3, app -> {
                Spatial head = setUpHead(app, scatters);
                getMaterial(head).setFloat("SubsurfaceTranslucency", 0f);
                getMaterial(head).setInt("SubsurfaceProfile", 6);
                Material floor = createMaterial(app, new ColorRGBA(0.8f, 0.3f, 0.2f, 1f), 0f);
                floor.clearParam("Subsurface");
                add(app, new Box(4f, 0.1f, 4f), floor).setLocalTranslation(0f, -2f, 0f);
                SubsurfaceScattering scattering = new SubsurfaceScattering();
                scattering.setProfile(6, new SubsurfaceProfile(1e-5f, 1e-5f, 1e-5f, 0.1f));
                FrameGraph graph = setPipeline(app, scattering);
                graph.setReversedDepth(reversed);
                if (!hasLight) {
                    if (kind == LightKind.SUN_AND_PROBE) {
                        app.getRootNode().getLocalLightList().clear();
                    }
                } else if (kind == LightKind.LAMP) {
                    app.getRootNode().addLight(new PointLight(new Vector3f(2f, 2f, 4f), ColorRGBA.White.mult(30f), 50f));
                    graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
                    app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
                } else if (kind == LightKind.AREA || kind == LightKind.AREA_WITH_SHADOWS) {
                    app.getRootNode().addLight(new AreaLight(AreaLight.Shape.Sphere, 1f, 1f,
                            new Vector3f(2f, 1f, 4f), ColorRGBA.White.mult(10f)));
                    if (kind == LightKind.AREA_WITH_SHADOWS) {
                        graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
                        app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
                    }
                } else if (kind == LightKind.BOUNCED) {
                    graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
                }
            });
            frames[variant].save("subsurface-" + kind + "-" + variant, 1f);
        }
        double lost = getDifference(frames[0], frames[1]);
        double reversedDepth = getDifference(frames[1], frames[2]);
        System.out.println("measure subsurface " + kind + " lost " + lost + ", reversed depth " + reversedDepth);
        assertTrue(getDifference(frames[1], frames[3]) > 0.02, "The light does nothing");
        assertTrue(lost < 0.003, "Light is missing or counted twice: " + lost);
        assertTrue(reversedDepth < 0.001, "Reversed depth looks different: " + reversedDepth);
    }

    /** The passes are skipped as long as nothing scatters light, and then must start again. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void startsWhenAnObjectNeedsIt(boolean disc) throws Exception {
        Spatial[] head = new Spatial[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            int step = i;
            steps.add(app -> {
                Material material = getMaterial(head[0]);
                if (step == 3) {
                    material.setFloat("Subsurface", 1f);
                } else if (step == 6) {
                    material.clearParam("Subsurface");
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(160, 120, app -> {
            head[0] = setUpHead(app, false);
            setPipeline(app, create(disc));
        }, steps);
        Frame without = render(160, 120, app -> {
            setUpHead(app, false);
            setPipeline(app, null);
        });
        Frame with = render(160, 120, app -> {
            setUpHead(app, true);
            setPipeline(app, create(disc));
        });
        assertTrue(getDifference(without, with) > 0.002, "Nothing to compare");
        assertTrue(getDifference(frames.get(2), without) < 1e-6, "Not the same without scattering");
        assertTrue(getDifference(frames.get(3), with) < 1e-6, "Did not start");
        assertTrue(getDifference(frames.get(8), without) < 1e-6, "Did not stop");
    }

    /** Without the technique, or without deferred lighting, the parameters change nothing. */
    @Test
    void otherLightingIgnoresIt() throws Exception {
        Frame[] frames = new Frame[4];
        for (int variant = 0; variant < 4; variant++) {
            boolean parameters = variant % 2 == 1;
            boolean forward = variant >= 2;
            frames[variant] = render(160, 120, app -> {
                setUpHead(app, parameters);
                FrameGraph graph = setPipeline(app, forward ? new SubsurfaceScattering() : null);
                if (forward) {
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                }
            });
        }
        assertTrue(getDifference(frames[0], frames[1]) < 0.002, "Deferred lighting changed");
        assertTrue(getDifference(frames[2], frames[3]) < 1e-6, "Forward lighting changed");
    }

    private static Material getMaterial(Spatial spatial) {
        return spatial instanceof Geometry ? ((Geometry) spatial).getMaterial()
                : getMaterial(((Node) spatial).getChild(0));
    }

    private static Spatial setUpHead(SimpleApplication app, boolean scatters) {
        app.getCamera().setFrustumPerspective(30f, app.getCamera().getAspect(), 0.1f, 100f);
        app.getCamera().setLocation(new Vector3f(0f, 0.4f, 9f));
        app.getCamera().lookAt(new Vector3f(0f, 0.1f, 0f), Vector3f.UNIT_Y);
        Spatial head = app.getAssetManager().loadModel("Models/MonkeyHead/MonkeyHead.j3o");
        Material material = createMaterial(app, ColorRGBA.White, 0.6f);
        Texture color = app.getAssetManager().loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_diffuse.jpg", false));
        material.setTexture("BaseColorMap", color);
        material.setTexture("NormalMap",
                app.getAssetManager().loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_normal.jpg", false)));
        if (!scatters) {
            material.clearParam("Subsurface");
        }
        head.setMaterial(material);
        app.getRootNode().attachChild(head);
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -0.6f, -0.3f).normalizeLocal(),
                ColorRGBA.White.mult(3f)));
        Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
        app.getRootNode().addLight(probe.getLocalLightList().get(0));
        return head;
    }

    /** The light must not add noise or flicker, neither in still pictures nor while the camera moves. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void calmInMotion(boolean disc) throws Exception {
        double[] still = new double[2];
        double[] moving = new double[2];
        for (int variant = 0; variant < 2; variant++) {
            boolean scatters = variant == 1;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                float x = Math.max(0, i - 10) * 0.01f;
                steps.add(app -> {
                    app.getCamera().setLocation(new Vector3f(x, 0.4f, 9f - x));
                    app.getCamera().lookAt(new Vector3f(0f, 0.1f, 0f), Vector3f.UNIT_Y);
                });
            }
            List<Frame> frames = HdrRenderer.render(480, 270, app -> {
                setUpHead(app, scatters);
                setPipeline(app, create(disc));
            }, steps);
            frames.get(0).save("subsurface-head-" + (scatters ? disc ? "disc" : "on" : "off"), 1f);
            frames.get(39).save("subsurface-head-moved-" + (scatters ? disc ? "disc" : "on" : "off"), 1f);
            still[variant] = getDifference(frames.get(4), frames.get(9));
            for (int i = 12; i < 39; i++) {
                moving[variant] += getJump(frames.get(i - 1), frames.get(i), frames.get(i + 1)) / 27;
            }
            // Edges stand out more in a brighter picture.
            double light = 0;
            for (int c = 0; c < 3; c++) {
                light += frames.get(20).measure(c)[0] / (3 * 480 * 270);
            }
            moving[variant] /= light;
        }
        String values = "still " + still[0] + " to " + still[1] + ", moving " + moving[0] + " to " + moving[1];
        System.out.println("measure subsurface " + (disc ? "disc " : "") + values);
        assertEquals(0, still[1], 1e-6, "Noise in a still picture: " + values);
        assertTrue(moving[1] < moving[0], "Flicker: " + values);
    }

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

    /** Returns how much a frame differs from the middle between its neighbors in time. */
    private static double getJump(Frame before, Frame now, Frame after) {
        double sum = 0;
        for (int i = 0; i < now.rgba.length; i++) {
            if (i % 4 != 3) {
                double d = Math.min(1f, now.rgba[i])
                        - 0.5 * (Math.min(1f, before.rgba[i]) + Math.min(1f, after.rgba[i]));
                sum += d * d;
            }
        }
        return Math.sqrt(sum / (3.0 * now.width * now.height));
    }
}
