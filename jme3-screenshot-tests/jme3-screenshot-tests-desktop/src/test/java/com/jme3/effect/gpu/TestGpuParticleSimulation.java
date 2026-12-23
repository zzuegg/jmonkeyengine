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
package com.jme3.effect.gpu;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.effect.shapes.EmitterBoxShape;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.TestContainingApp;
import org.jmonkeyengine.screenshottests.testframework.desktop.DesktopRunner;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs GPU particles on a real renderer, and compares the particles that are
 * read back from video memory with exact physics.
 */
@Tag("integration")
public class TestGpuParticleSimulation {

    private static final int SIZE = 128;

    private interface Scenario {
        void run(World world) throws Exception;
    }

    /**
     * A small scene that is rendered with exact frame times.
     */
    private static final class World {

        final AssetManager assets;
        final RenderManager manager;
        final Node root = new Node("root");
        final Camera camera = new Camera(SIZE, SIZE);
        final ViewPort viewPort = new ViewPort("test", camera);
        final FrameBuffer target = new FrameBuffer(SIZE, SIZE, 1);

        World(AssetManager assets, RenderManager manager) {
            this.assets = assets;
            this.manager = manager;
            camera.setFrustumPerspective(60f, 1f, 0.1f, 100f);
            camera.setLocation(new Vector3f(0f, 1f, 10f));
            camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            target.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth24));
            target.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
            viewPort.setOutputFrameBuffer(target);
            viewPort.setClearFlags(true, true, true);
            viewPort.setBackgroundColor(ColorRGBA.Black);
            viewPort.attachScene(root);
        }

        GpuParticleEmitter emitter(int maxParticles) {
            GpuParticleEmitter emitter = new GpuParticleEmitter("particles", assets, maxParticles);
            emitter.setParticlesPerSec(0f);
            emitter.setLifetime(100f, 100f);
            emitter.setGravity(new Vector3f());
            emitter.setVelocityVariation(0f);
            root.attachChild(emitter);
            return emitter;
        }

        void frame(float tpf) {
            root.updateLogicalState(tpf);
            root.updateGeometricState();
            manager.renderViewPort(viewPort, tpf);
        }

        /**
         * Returns position, age, velocity and lifetime of the slots in use.
         */
        float[][] read(GpuParticleEmitter emitter) {
            GpuParticleSimulation simulation = emitter.getSimulation();
            FrameBuffer state = simulation.getStateBuffer();
            int width = state.getWidth();
            float[] a = readTexture(state, simulation.getStateA(), Image.Format.RGBA32F, 4);
            float[] b = readTexture(state, simulation.getStateB(), Image.Format.RGBA32F, 4);
            assertEquals(width * state.getHeight() * 4, a.length);
            int count = emitter.getNumParticlesInUse();
            float[][] result = new float[count][8];
            for (int i = 0; i < count; i++) {
                int slot = (emitter.getMaterial().<Integer>getParamValue("First") + i)
                        % emitter.getMaxNumParticles();
                System.arraycopy(a, slot * 4, result[i], 0, 4);
                System.arraycopy(b, slot * 4, result[i], 4, 4);
            }
            return result;
        }

        float[] readTexture(FrameBuffer size, com.jme3.texture.Texture2D texture, Image.Format format,
                int components) {
            FrameBuffer reader = new FrameBuffer(size.getWidth(), size.getHeight(), 1);
            reader.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(texture));
            ByteBuffer data = BufferUtils.createByteBuffer(
                    size.getWidth() * size.getHeight() * components * 4);
            manager.getRenderer().readFrameBufferWithFormat(reader, data, format);
            manager.getRenderer().setFrameBuffer(null);
            float[] values = new float[data.capacity() / 4];
            data.asFloatBuffer().get(values);
            reader.dispose();
            return values;
        }

        /**
         * Returns the first and the last column with light in it, as positions
         * between the edges of the view (0 to 1), or null.
         */
        float[] litColumns() {
            ByteBuffer data = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            manager.getRenderer().readFrameBufferWithFormat(target, data, Image.Format.RGBA8);
            manager.getRenderer().setFrameBuffer(null);
            int first = SIZE;
            int last = -1;
            for (int i = 0; i < SIZE * SIZE; i++) {
                if ((data.get(i * 4) & 255) > 8) {
                    first = Math.min(first, i % SIZE);
                    last = Math.max(last, i % SIZE);
                }
            }
            return last < 0 ? null : new float[]{first / (float) SIZE, (last + 1) / (float) SIZE};
        }

        int[] readPixels() {
            ByteBuffer data = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            manager.getRenderer().readFrameBufferWithFormat(target, data, Image.Format.RGBA8);
            manager.getRenderer().setFrameBuffer(null);
            int[] red = new int[SIZE * SIZE];
            for (int i = 0; i < red.length; i++) {
                red[i] = data.get(i * 4) & 255;
            }
            return red;
        }

        int litPixels() {
            ByteBuffer data = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
            manager.getRenderer().readFrameBufferWithFormat(target, data, Image.Format.RGBA8);
            manager.getRenderer().setFrameBuffer(null);
            int lit = 0;
            for (int i = 0; i < SIZE * SIZE; i++) {
                if ((data.get(i * 4) & 255) > 8) {
                    lit++;
                }
            }
            return lit;
        }
    }

    private static void run(Scenario scenario) throws Exception {
        CompletableFuture<Void> result = new CompletableFuture<>();
        CountDownLatch finished = new CountDownLatch(1);
        TestContainingApp app = new TestContainingApp() {
            @Override
            public void simpleInitApp() {
                try {
                    scenario.run(new World(assetManager, renderManager));
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    finished.countDown();
                }
            }

            @Override
            public void handleError(String message, Throwable failure) {
                result.completeExceptionally(failure == null ? new AssertionError(message) : failure);
                stop();
                finished.countDown();
            }
        };
        AppSettings settings = new AppSettings(true);
        settings.setResolution(SIZE, SIZE);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        // renders to a frame buffer inside of the application, like most games
        settings.setGammaCorrection(true);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL45));
        app.setSettings(settings);
        app.setShowSettings(false);
        new DesktopRunner().runApplicationUntilScenarioCompletes(app, finished);
        result.get(1, TimeUnit.SECONDS);
    }

    @Test
    public void followsExactPathAtAnyFrameRate() throws Exception {
        run(world -> {
            for (float drag : new float[]{0f, 0.8f}) {
                for (int framesPerSecond : new int[]{7, 60, 200}) {
                    GpuParticleEmitter emitter = world.emitter(1000);
                    emitter.setInitialVelocity(new Vector3f(1f, 6f, -2f));
                    emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
                    emitter.setWind(new Vector3f(2f, 0f, 0f));
                    emitter.setDrag(drag);
                    emitter.emitParticles(1000);
                    world.frame(0f);
                    for (int i = 0; i < framesPerSecond; i++) {
                        world.frame(1f / framesPerSecond);
                    }
                    // solution of v' = a - drag * (v - wind) after one second
                    Vector3f acceleration = new Vector3f(0f, -9.81f, 0f);
                    Vector3f start = new Vector3f(1f, 6f, -2f);
                    Vector3f position;
                    if (drag == 0f) {
                        position = start.add(acceleration.mult(0.5f));
                    } else {
                        Vector3f terminal = acceleration.divide(drag).add(2f, 0f, 0f);
                        position = terminal.add(start.subtract(terminal)
                                .mult((1f - FastMath.exp(-drag)) / drag));
                    }
                    float[][] particles = world.read(emitter);
                    assertEquals(1000, particles.length);
                    for (float[] p : particles) {
                        String message = "drag " + drag + ", " + framesPerSecond + " fps, axis ";
                        assertEquals(position.x, p[0], 2e-3f, message + "x");
                        assertEquals(position.y, p[1], 2e-3f, message + "y");
                        assertEquals(position.z, p[2], 2e-3f, message + "z");
                        assertEquals(1f, p[3], 1e-3f, "age");
                    }
                    world.root.detachChild(emitter);
                }
            }
        });
    }

    @Test
    public void movingEmitterLeavesEvenTrail() throws Exception {
        run(world -> {
            GpuParticleEmitter emitter = world.emitter(1000);
            emitter.setParticlesPerSec(200f);
            // slow frames that emit 21 or 22 particles each
            float tpf = 0.1067f;
            world.frame(0f);
            float x = 0f;
            for (int i = 0; i < 10; i++) {
                x += 3f * tpf;
                emitter.setLocalTranslation(x, 0f, 0f);
                world.frame(tpf);
            }
            float[][] particles = world.read(emitter);
            assertEquals(213, particles.length);
            for (int i = 1; i < particles.length; i++) {
                assertEquals(3f / 200f, particles[i][0] - particles[i - 1][0], 1e-3f, "distance at " + i);
                assertEquals(-1f / 200f, particles[i][3] - particles[i - 1][3], 1e-3f, "age at " + i);
            }
        });
    }

    @Test
    public void keepsLivingParticlesWhileSlotsAreReused() throws Exception {
        run(world -> {
            GpuParticleEmitter emitter = world.emitter(5000);
            emitter.setParticlesPerSec(3000f);
            emitter.setLifetime(0.5f, 1.5f);
            for (int i = 0; i < 360; i++) {
                world.frame(1f / 60f);
            }
            int alive = 0;
            float last = Float.POSITIVE_INFINITY;
            for (float[] p : world.read(emitter)) {
                // no slot was overwritten early: birth times are in order
                assertTrue(p[3] <= last + 0.02f || p[3] >= p[7], "order of birth");
                if (p[3] < p[7]) {
                    alive++;
                    last = p[3];
                }
            }
            // 3000 per second with an average life of one second
            assertEquals(3000, alive, 150);
            assertTrue(emitter.getNumParticlesInUse() < 4700);

            emitter.setParticlesPerSec(0f);
            for (int i = 0; i < 100; i++) {
                world.frame(1f / 60f);
            }
            assertEquals(0, emitter.getNumParticlesInUse());
            assertEquals(0, world.litPixels());
        });
    }

    @Test
    public void sortsFromFarToNear() throws Exception {
        run(world -> {
            for (int count : new int[]{2, 3, 7, 100, 256, 257, 777, 4097, 70001, 100000}) {
                sortAndCheck(world, count, true);
                sortAndCheck(world, count, false);
            }
        });
    }

    private void sortAndCheck(World world, int count, boolean compute) {
        GpuParticleEmitter emitter = world.emitter(count + 7);
        emitter.setShape(new EmitterBoxShape(new Vector3f(-5f, -5f, -5f), new Vector3f(5f, 5f, 5f)));
        emitter.setSorting(GpuParticleEmitter.Sorting.Always);
        emitter.emitParticles(count);
        world.camera.setLocation(new Vector3f(3f, 4f, 20f));
        world.camera.lookAt(new Vector3f(1f, 0f, 0f), Vector3f.UNIT_Y);
        world.frame(1f / 60f);
        GpuParticleSimulation simulation = emitter.getSimulation();
        simulation.setComputeAllowed(compute);
        world.frame(1f / 60f);

        float[] order = world.readTexture(simulation.getStateBuffer(), simulation.getOrder(),
                Image.Format.RG32F, 2);
        float[][] particles = world.read(emitter);
        BitSet seen = new BitSet();
        float last = Float.POSITIVE_INFINITY;
        Vector3f position = new Vector3f();
        for (int i = 0; i < count; i++) {
            int slot = (int) order[i * 2 + 1];
            seen.set(slot);
            position.set(particles[slot][0], particles[slot][1], particles[slot][2]);
            float distance = position.subtract(world.camera.getLocation())
                    .dot(world.camera.getDirection());
            assertTrue(distance <= last + 1e-3f,
                    count + " particles, entry " + i + ", compute " + compute);
            last = distance;
        }
        assertEquals(count, seen.cardinality(), "every particle is drawn once");
        world.root.detachChild(emitter);
    }

    @Test
    public void restsOnTheSceneWithoutMoving() throws Exception {
        run(world -> {
            Geometry floor = new Geometry("floor", new Box(5f, 0.5f, 5f));
            floor.setLocalTranslation(0f, -1.5f, 0f); // top at -1
            floor.rotate(0f, 0.3f, 0f);
            Material material = new Material(world.assets, "Common/MatDefs/Misc/Unshaded.j3md");
            floor.setMaterial(material);
            world.root.attachChild(floor);
            FilterPostProcessor processor = new FilterPostProcessor(world.assets);
            processor.addFilter(new TranslucentBucketFilter(true));
            world.viewPort.addProcessor(processor);

            GpuParticleEmitter emitter = world.emitter(2000);
            emitter.setShape(new EmitterBoxShape(new Vector3f(-2f, 0f, -2f), new Vector3f(2f, 1f, 2f)));
            emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
            emitter.setCollisionEnabled(true);
            emitter.setCollisionResponse(0.05f, 0.4f, 0.5f, 0f);
            emitter.emitParticles(2000);
            world.camera.setLocation(new Vector3f(0f, 3f, 8f));
            world.camera.lookAt(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Y);
            for (int i = 0; i < 240; i++) {
                world.frame(1f / 60f);
            }
            float[][] before = world.read(emitter);
            assertEquals(2000, before.length);
            for (float[] p : before) {
                assertEquals(-0.95f, p[1], 0.02f, "height above the floor");
            }
            // the camera moves, resting particles must not
            for (int i = 0; i < 60; i++) {
                world.camera.setLocation(new Vector3f(i * 0.03f, 3f + i * 0.01f, 8f));
                world.camera.lookAt(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Y);
                world.frame(1f / 60f);
            }
            float[][] after = world.read(emitter);
            for (int i = 0; i < before.length; i++) {
                for (int axis = 0; axis < 3; axis++) {
                    assertEquals(before[i][axis], after[i][axis], 0.01f, "particle " + i + " axis " + axis);
                }
            }
        });
    }

    @Test
    public void collidesWhenOtherViewsDrawTheSceneFirst() throws Exception {
        run(world -> {
            Geometry floor = new Geometry("floor", new Box(5f, 0.5f, 5f));
            floor.setLocalTranslation(0f, -1.5f, 0f); // top at -1
            floor.setMaterial(new Material(world.assets, "Common/MatDefs/Misc/Unshaded.j3md"));
            world.root.attachChild(floor);
            FilterPostProcessor processor = new FilterPostProcessor(world.assets);
            processor.addFilter(new TranslucentBucketFilter(true));
            world.viewPort.addProcessor(processor);

            // like the reflection of a water surface, without depth for particles
            ViewPort mirror = new ViewPort("mirror", world.camera.clone());
            FrameBuffer mirrorTarget = new FrameBuffer(SIZE, SIZE, 1);
            mirrorTarget.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth24));
            mirrorTarget.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
            mirror.setOutputFrameBuffer(mirrorTarget);
            mirror.setClearFlags(true, true, true);
            mirror.attachScene(world.root);

            GpuParticleEmitter emitter = world.emitter(500);
            emitter.setShape(new EmitterBoxShape(new Vector3f(-2f, 0f, -2f), new Vector3f(2f, 1f, 2f)));
            emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
            emitter.setCollisionEnabled(true);
            emitter.setCollisionResponse(0.05f, 0.4f, 0.5f, 0f);
            emitter.emitParticles(500);
            world.camera.setLocation(new Vector3f(0f, 3f, 8f));
            world.camera.lookAt(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Y);
            for (int i = 0; i < 180; i++) {
                world.root.updateLogicalState(1f / 60f);
                world.root.updateGeometricState();
                world.manager.renderViewPort(mirror, 1f / 60f);
                world.manager.renderViewPort(world.viewPort, 1f / 60f);
            }
            for (float[] p : world.read(emitter)) {
                assertEquals(-0.95f, p[1], 0.02f, "height above the floor");
                assertEquals(3f, p[3], 0.05f, "age");
            }

            // without the main view, the other one lets time pass
            for (int i = 0; i < 60; i++) {
                world.root.updateLogicalState(1f / 60f);
                world.root.updateGeometricState();
                world.manager.renderViewPort(mirror, 1f / 60f);
            }
            assertEquals(4f, world.read(emitter)[0][3], 0.05f, "age");
        });
    }

    @Test
    public void looksTheSameInAFrameGraph() throws Exception {
        run(world -> {
            Geometry floor = new Geometry("floor", new Box(5f, 0.5f, 5f));
            floor.setLocalTranslation(0f, -1.5f, 0f); // top at -1
            Geometry wall = new Geometry("wall", new Box(1f, 1.5f, 0.1f));
            wall.setLocalTranslation(1.5f, 0f, 2.5f);
            Material material = new Material(world.assets, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.1f, 0.1f, 0.1f, 1f));
            floor.setMaterial(material);
            wall.setMaterial(material);
            world.root.attachChild(floor);
            world.root.attachChild(wall);
            world.camera.setLocation(new Vector3f(0f, 1f, 8f));
            world.camera.lookAt(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y);

            for (int variant = 0; variant < 4; variant++) {
                float softness = variant % 2 == 0 ? 0.5f : 0f;
                boolean reversedDepth = variant >= 2;
                int[][] images = new int[3][];
                int[] resting = new int[2];
                for (int mode = 0; mode < 3; mode++) {
                    world.viewPort.clearProcessors();
                    world.viewPort.setPipeline(null);
                    FrameGraph graph = new FrameGraph(world.assets);
                    graph.setReversedDepth(reversedDepth);
                    if (mode == 0) {
                        FilterPostProcessor processor = new FilterPostProcessor(world.assets);
                        processor.setFrameBufferFormat(Image.Format.RGBA16F);
                        processor.addFilter(new TranslucentBucketFilter(true));
                        world.viewPort.addProcessor(processor);
                    } else {
                        graph.setTechnique(RenderSlots.PARTICLES, new GpuParticlesTechnique());
                        world.viewPort.setPipeline(graph);
                    }
                    GpuParticleEmitter emitter = world.emitter(300);
                    if (mode < 2) {
                        FastMath.rand.setSeed(1);
                        emitter.setShape(new EmitterBoxShape(new Vector3f(-2f, 0f, -2f),
                                new Vector3f(2f, 1f, 2f)));
                        emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
                        emitter.setCollisionEnabled(true);
                        emitter.setCollisionResponse(0.05f, 0.4f, 0.5f, 0f);
                        emitter.setSizeOverLife(ParticleCurve.constant(0.2f));
                        emitter.setSoftness(softness);
                        emitter.setAdditive(0f);
                        emitter.setColorOverLife(ParticleGradient.of(ColorRGBA.White));
                        emitter.emitParticles(300);
                    }
                    for (int i = 0; i < 180; i++) {
                        world.frame(1f / 60f);
                    }
                    images[mode] = world.readPixels();
                    if (mode < 2) {
                        // those behind the wall do not see the floor and fall through it
                        for (float[] p : world.read(emitter)) {
                            if (Math.abs(p[1] + 0.95f) < 0.02f) {
                                resting[mode]++;
                            }
                        }
                    }
                    world.root.detachChild(emitter);
                }
                assertTrue(resting[0] > 150, resting[0] + " particles rest on the floor");
                assertEquals(resting[0], resting[1], 2, "particles on the floor");
                int particles = 0;
                double difference = 0;
                int largest = 0;
                for (int i = 0; i < SIZE * SIZE; i++) {
                    if (images[1][i] - images[2][i] > 8) {
                        particles++;
                    }
                    int d = Math.abs(images[0][i] - images[1][i]);
                    difference += d;
                    largest = Math.max(largest, d);
                }
                String message = "softness " + softness + ", mean " + difference / (SIZE * SIZE)
                        + ", largest " + largest;
                assertTrue(particles > 200, particles + " pixels with particles, " + message);
                assertTrue(difference / (SIZE * SIZE) < 0.5, message);
            }
        });
    }

    @Test
    public void leavesTheRestOfTheSceneAlone() throws Exception {
        run(world -> {
            Geometry box = new Geometry("box", new Box(2f, 2f, 2f));
            box.setMaterial(new Material(world.assets, "Common/MatDefs/Misc/Unshaded.j3md"));
            world.root.attachChild(box);
            world.frame(1f / 60f);
            int expected = world.litPixels();
            assertTrue(expected > 1000);

            // all particles are hidden inside the box
            GpuParticleEmitter emitter = world.emitter(1000);
            emitter.setSizeOverLife(ParticleCurve.constant(0.5f));
            emitter.setSorting(GpuParticleEmitter.Sorting.Always);
            emitter.emitParticles(1000);
            world.root.detachChild(emitter);
            world.root.attachChildAt(emitter, 0);
            world.frame(1f / 60f);
            world.frame(1f / 60f);
            assertEquals(expected, world.litPixels());
        });
    }

    @Test
    public void staysInsideTheEstimatedBound() throws Exception {
        run(world -> {
            for (float drag : new float[]{0f, 1.5f}) {
                GpuParticleEmitter emitter = world.emitter(5000);
                emitter.setShape(new EmitterSphereShape(new Vector3f(), 0.5f));
                emitter.setInitialVelocity(new Vector3f(2f, 5f, 0f));
                emitter.setVelocityVariation(0.4f);
                emitter.setNormalVelocity(1f);
                emitter.setInheritedVelocity(1f);
                emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
                emitter.setWind(new Vector3f(0f, 0f, 3f));
                emitter.setDrag(drag);
                emitter.setTurbulence(6f, 1f, 1f);
                emitter.addForce(ParticleForce.attractor(new Vector3f(1f, 2f, 0f), 5f, 3f));
                emitter.setLifetime(1f, 2f);
                emitter.setParticlesPerSec(2000f);
                for (int i = 0; i < 180; i++) {
                    emitter.setLocalTranslation(3f * FastMath.sin(i * 0.05f), 0f, 0f);
                    world.frame(1f / 60f);
                    if (i % 20 != 19) {
                        continue;
                    }
                    for (float[] p : world.read(emitter)) {
                        assertTrue(p[3] >= p[7]
                                || emitter.getWorldBound().contains(new Vector3f(p[0], p[1], p[2])),
                                "frame " + i + ", drag " + drag);
                    }
                }
                world.root.detachChild(emitter);
            }
        });
    }

    @Test
    public void convertsOldEmitters() throws Exception {
        run(world -> {
            ParticleEmitter original = new ParticleEmitter("Flame", ParticleMesh.Type.Triangle, 32);
            Material material = new Material(world.assets, "Common/MatDefs/Misc/Particle.j3md");
            material.setTexture("Texture", world.assets.loadTexture("Effects/Explosion/flame.png"));
            original.setMaterial(material);
            original.setImagesX(2);
            original.setImagesY(2);
            original.setSelectRandomImage(true);
            original.setShape(new EmitterSphereShape(Vector3f.ZERO, 1f));
            original.setParticlesPerSec(0f);
            original.setLowLife(0.4f);
            original.setHighLife(0.5f);
            original.getParticleInfluencer().setInitialVelocity(new Vector3f(0f, 7f, 0f));
            original.setLocalTranslation(0f, -1f, 0f);

            GpuParticleEmitter converted = GpuParticleEmitter.fromParticleEmitter(world.assets, original);
            assertEquals(original.getLocalTranslation(), converted.getLocalTranslation());
            assertEquals(7f, converted.getInitialVelocity().y);
            for (Geometry emitter : new Geometry[]{original, converted}) {
                world.root.attachChild(emitter);
                world.frame(1f / 60f);
                if (emitter == original) {
                    original.emitAllParticles();
                } else {
                    converted.emitAllParticles();
                }
                world.frame(0.1f);
                world.frame(0.1f);
                assertTrue(world.litPixels() > 300, emitter.getClass() + " " + world.litPixels());
                world.root.detachChild(emitter);
            }
        });
    }

    @Test
    public void drawsTrailsOfTheRightLength() throws Exception {
        run(world -> {
            // the view is 10 units wide at the particles
            world.camera.setParallelProjection(true);
            world.camera.setFrustum(0.1f, 100f, -5f, 5f, 5f, -5f);
            world.camera.setLocation(new Vector3f(0f, 0f, 10f));
            world.camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            for (int framesPerSecond : new int[]{12, 60, 240}) {
                String message = framesPerSecond + " fps";
                GpuParticleEmitter emitter = world.emitter(5);
                emitter.setLocalTranslation(-4f, 0f, 0f);
                emitter.setLifetime(2f, 2f);
                emitter.setInitialVelocity(new Vector3f(4f, 0f, 0f));
                emitter.setSizeOverLife(ParticleCurve.constant(0.3f));
                emitter.setColorOverLife(ParticleGradient.of(ColorRGBA.White));
                emitter.setTrail(0.5f, 8);
                emitter.setTrailEnd(1f, 1f);
                emitter.emitParticles(1);
                world.frame(0f);
                // twice, so that the second particle uses other slots and old points
                for (int round = 0; round < 2; round++) {
                    for (int i = 1; i < framesPerSecond * 2; i++) {
                        world.frame(1f / framesPerSecond);
                        float time = i / (float) framesPerSecond;
                        float length = Math.min(0.5f, Math.min(time, 2f - time));
                        float[] lit = world.litColumns();
                        if (length < 0.05f) {
                            continue;
                        }
                        assertNotNull(lit, message + ", time " + time);
                        float head = -4f + 4f * time;
                        // the round tip is in front of the particle, and has a faint edge
                        assertEquals(Math.min(1f, (head + 0.27f) / 10f + 0.5f), lit[1], 0.02f,
                                message + ", head at time " + time);
                        assertEquals(Math.min(1f, (head - 4f * length) / 10f + 0.5f), lit[0], 0.02f,
                                message + ", end at time " + time);
                    }
                    emitter.killAllParticles();
                    emitter.emitParticles(1);
                    world.frame(0f);
                }
                world.root.detachChild(emitter);
            }
        });
    }

    @Test
    public void changesTrailsWhileTheyAreDrawn() throws Exception {
        run(world -> {
            GpuParticleEmitter emitter = world.emitter(100);
            emitter.setInitialVelocity(new Vector3f(1f, 0f, 0f));
            emitter.setSizeOverLife(ParticleCurve.constant(0.3f));
            emitter.emitParticles(1);
            for (int segments : new int[]{32, 3, 2, 0, 16}) {
                emitter.setTrail(segments == 0 ? 0f : 0.5f, segments);
                for (int i = 0; i < 60; i++) {
                    world.frame(1f / 60f);
                }
                assertTrue(world.litPixels() > 10, segments + " segments");
            }
        });
    }

    /**
     * Returns the number of living particles, then mean and spread of their
     * position on each axis, and the mean age.
     */
    private static float[] describe(float[][] particles) {
        float[] result = new float[8];
        double[] squares = new double[3];
        for (float[] p : particles) {
            if (p[3] < p[7]) {
                result[0]++;
                result[7] += p[3];
                for (int axis = 0; axis < 3; axis++) {
                    result[1 + axis] += p[axis];
                    squares[axis] += p[axis] * p[axis];
                }
            }
        }
        result[7] /= result[0];
        for (int axis = 0; axis < 3; axis++) {
            result[1 + axis] /= result[0];
            result[4 + axis] = (float) Math.sqrt(squares[axis] / result[0] - result[1 + axis] * result[1 + axis]);
        }
        return result;
    }

    @Test
    public void warmUpLooksLikePlayedTime() throws Exception {
        run(world -> {
            float[][] results = new float[3][];
            for (int mode = 0; mode < 3; mode++) {
                GpuParticleEmitter emitter = world.emitter(5000);
                emitter.setLifetime(10f, 20f);
                emitter.setParticlesPerSec(200f);
                emitter.setInitialVelocity(new Vector3f(0f, 1f, 0f));
                emitter.setVelocityVariation(0.3f);
                emitter.setGravity(new Vector3f(0f, -0.1f, 0f));
                emitter.setDrag(0.5f);
                emitter.setWind(new Vector3f(0.4f, 0f, 0f));
                emitter.setTurbulence(1f, 0.5f, 0.2f);
                emitter.addForce(ParticleForce.vortex(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y, 0.5f, 5f));
                emitter.setCustomBound(new BoundingBox(new Vector3f(), 50f, 50f, 50f));
                emitter.setTrail(0.5f, 8);
                if (mode == 0) {
                    for (int i = 0; i < 30 * 60; i++) {
                        world.frame(1f / 60f);
                    }
                } else if (mode == 1) {
                    emitter.setWarmUp(30f);
                    world.frame(0f);
                } else {
                    world.frame(1f);
                    emitter.skipTime(29f);
                    world.frame(0f);
                }
                results[mode] = describe(world.read(emitter));
                assertTrue(world.litPixels() > 100, "trails are there at once");
                world.frame(0f);
                assertEquals(results[mode][7], describe(world.read(emitter))[7], 1e-4f, "only once");
                world.root.detachChild(emitter);
            }
            String message = Arrays.deepToString(results);
            assertEquals(3000f, results[0][0], 150f, message);
            for (int mode = 1; mode < 3; mode++) {
                assertEquals(results[0][0], results[mode][0], 100f, "particles " + message);
                assertEquals(results[0][7], results[mode][7], 0.3f, "age " + message);
                for (int axis = 1; axis < 4; axis++) {
                    float spread = results[0][3 + axis];
                    assertEquals(results[0][axis], results[mode][axis], 0.15f * spread, "mean " + message);
                    assertEquals(spread, results[mode][3 + axis], 0.1f * spread, "spread " + message);
                }
            }
        });
    }

    /**
     * A particle that faces the light is as bright as a rough surface next to it.
     */
    @Test
    public void litLikeSurfaces() throws Exception {
        run(world -> {
            world.camera.setLocation(new Vector3f(0f, 0f, 10f));
            world.camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            world.root.addLight(new DirectionalLight(new Vector3f(0f, 0f, -1f), ColorRGBA.White.mult(2.4f)));
            ColorRGBA color = new ColorRGBA(0.6f, 0.6f, 0.6f, 1f);

            Geometry wall = new Geometry("wall", new Quad(8f, 8f));
            wall.setLocalTranslation(-4f, -4f, 0f);
            Material pbr = new Material(world.assets, "Common/MatDefs/Light/PBRLighting.j3md");
            pbr.setColor("BaseColor", color);
            pbr.setFloat("Metallic", 0f);
            pbr.setFloat("Roughness", 1f);
            Material phong = new Material(world.assets, "Common/MatDefs/Light/Lighting.j3md");
            phong.setBoolean("UseMaterialColors", true);
            phong.setColor("Diffuse", color);

            int center = SIZE * SIZE / 2 + SIZE / 2;
            for (boolean isPbr : new boolean[]{true, false}) {
                // brighter by pi
                ((DirectionalLight) world.root.getLocalLightList().get(0)).setColor(
                        ColorRGBA.White.mult(isPbr ? 2.4f : 0.8f));
                wall.setMaterial(isPbr ? pbr : phong);
                world.root.attachChild(wall);
                world.frame(0f);
                int expected = world.readPixels()[center];
                world.root.detachChild(wall);

                GpuParticleEmitter emitter = world.emitter(1);
                emitter.setSizeOverLife(ParticleCurve.constant(4f));
                emitter.setColorOverLife(ParticleGradient.of(color));
                emitter.setAdditive(0f);
                emitter.setLit(true);
                emitter.setPbrLighting(isPbr);
                emitter.emitParticles(1);
                world.frame(0f);
                world.frame(0.01f);
                int found = world.readPixels()[center];
                world.root.detachChild(emitter);
                assertTrue(expected > 60, "the wall is lit: " + expected);
                assertEquals(expected, found, 0.12f * expected, isPbr ? "like PBRLighting" : "like Lighting");
            }
        });
    }

    /**
     * Dense smoke is dark on the side that is away from the light.
     */
    @Test
    public void denseSmokeShadowsItself() throws Exception {
        run(world -> {
            Light[] lights = {
                new DirectionalLight(new Vector3f(-1f, 0f, 0f), ColorRGBA.White.mult(3f)),
                new PointLight(new Vector3f(8f, 0f, 0f), ColorRGBA.White.mult(12f), 40f),
            };
            for (Light light : lights) {
                world.root.addLight(light);
                float[] with = sideBrightness(world, 1f);
                float[] without = sideBrightness(world, 0f);
                String values = light.getType() + ": " + Arrays.toString(with) + ", without shadow "
                        + Arrays.toString(without);
                assertTrue(with[0] < 0.6f * without[0], "the far side is dark, " + values);
                assertTrue(with[1] > 0.4f * without[1], "the near side stays bright, " + values);
                assertTrue(with[1] > 4f * with[0], "the sides differ, " + values);
                world.root.removeLight(light);
            }
        });
    }

    /** Returns the average brightness of the left and of the right quarter of a ball of smoke. */
    private static float[] sideBrightness(World world, float selfShadow) {
        GpuParticleEmitter emitter = world.emitter(2000);
        emitter.setShape(new EmitterSphereShape(new Vector3f(), 3f));
        emitter.setSizeOverLife(ParticleCurve.constant(0.7f));
        emitter.setColorOverLife(ParticleGradient.of(new ColorRGBA(0.6f, 0.6f, 0.6f, 0.4f)));
        emitter.setAdditive(0f);
        emitter.setLit(true);
        emitter.setSelfShadow(selfShadow);
        emitter.emitParticles(2000);
        world.frame(0f);
        world.frame(0.01f);
        int[] pixels = world.readPixels();
        world.root.detachChild(emitter);
        // The ball is about 0.52 times as wide as the view
        float[] result = new float[2];
        int width = SIZE / 8;
        for (int y = SIZE * 3 / 8; y < SIZE * 5 / 8; y++) {
            for (int x = 0; x < width; x++) {
                result[0] += pixels[y * SIZE + SIZE / 4 + x];
                result[1] += pixels[y * SIZE + SIZE * 3 / 4 - 1 - x];
            }
        }
        result[0] /= width * SIZE / 4;
        result[1] /= width * SIZE / 4;
        return result;
    }

    @Test
    public void survivesCopyAndSave() throws Exception {
        run(world -> {
            GpuParticleEmitter emitter = world.emitter(500);
            emitter.setShape(new EmitterSphereShape(new Vector3f(), 1f));
            emitter.setNormalVelocity(2f);
            emitter.setTurbulence(1f, 0.5f, 0.1f);
            emitter.addForce(ParticleForce.vortex(new Vector3f(1f, 0f, 0f), Vector3f.UNIT_Y, 3f, 4f));
            emitter.setFlipbook(2, 2, 1f, 0f);
            emitter.setAdditive(0.5f);
            emitter.setTrail(0.4f, 6);
            emitter.setPbrLighting(false);
            emitter.setSelfShadow(0.5f);
            emitter.setWarmUp(3f); // changes nothing, because nothing is streamed
            emitter.emitParticles(500);
            world.frame(0.1f);
            world.frame(0.2f); // trails need time to grow
            assertTrue(world.litPixels() > 100);

            GpuParticleEmitter copy = (GpuParticleEmitter) emitter.clone();
            GpuParticleEmitter loaded = (GpuParticleEmitter) BinaryExporter.saveAndLoad(world.assets, emitter);
            assertNotNull(emitter.getMaterial().getParam("StateA"), "saving does not change the emitter");
            world.root.detachAllChildren();
            for (GpuParticleEmitter other : new GpuParticleEmitter[]{copy, loaded}) {
                assertEquals(2f, other.getNormalVelocity());
                assertEquals(0.4f, other.getTrailSeconds());
                assertEquals(6, other.getTrailSegments());
                assertEquals(3f, other.getWarmUp());
                assertFalse(other.isPbrLighting());
                assertEquals(0.5f, other.getSelfShadow());
                assertEquals(500, other.getMaxNumParticles());
                assertEquals(0.5f, other.getAdditiveOverLife().sample(0.3f));
                world.root.attachChild(other);
                world.frame(0f);
                assertEquals(0, world.litPixels(), "starts without particles");
                other.emitParticles(500);
                world.frame(0.1f);
                world.frame(0.2f); // trails need time to grow
                assertTrue(world.litPixels() > 100);
                world.root.detachChild(other);
            }
        });
    }
}
