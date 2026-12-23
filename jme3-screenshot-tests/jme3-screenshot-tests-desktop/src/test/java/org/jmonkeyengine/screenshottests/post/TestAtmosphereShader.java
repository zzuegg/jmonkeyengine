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
package org.jmonkeyengine.screenshottests.post;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.AirShadowFilter;
import com.jme3.atmosphere.AirShadowTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsFilter;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jmonkeyengine.screenshottests.testframework.TestContainingApp;
import org.jmonkeyengine.screenshottests.testframework.desktop.DesktopRunner;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Checks that the sky's shaders agree with the CPU version of the atmosphere,
 * which the unit tests of jme3-effects check against the real sky.
 */
@Tag("integration")
public class TestAtmosphereShader {

    private static final int WIDTH = 48;
    private static final int HEIGHT = 32;

    /** A check that runs on the render thread. */
    private interface Check {
        void run(RenderManager renderManager, AssetManager assetManager);
    }

    @Test
    public void testSkyMatchesModel() throws Exception {
        run(TestAtmosphereShader::compare);
    }

    /**
     * Steps in the table lookups would show up as flicker during a sunset or a climb.
     */
    @Test
    public void testSkyChangesSmoothly() throws Exception {
        run(TestAtmosphereShader::animate);
    }

    /**
     * A display restart deletes all textures. So does cleanup(), at the end of the frame.
     */
    @Test
    public void testTablesAreRestored() throws Exception {
        run((renderManager, assetManager) -> {
            Atmosphere atmosphere = new Atmosphere(assetManager);
            Geometry sky = createSky(assetManager);
            Camera camera = createCamera();
            FrameBuffer target = createTarget();
            float[] before = render(renderManager, atmosphere, sky, camera, target);
            atmosphere.cleanup();
            render(renderManager, atmosphere, sky, camera, target);
            renderManager.getRenderer().postFrame();
            float[] afterCleanup = render(renderManager, atmosphere, sky, camera, target);
            renderManager.getRenderer().cleanup();
            renderManager.getRenderer().initialize();
            float[] afterRestart = render(renderManager, atmosphere, sky, camera, target);
            assertTrue(before[0] > 0f);
            assertArrayEquals(before, afterCleanup, 1e-4f);
            assertArrayEquals(before, afterRestart, 1e-4f);
        });
    }

    @Test
    public void testEffectsSurviveSaving() throws Exception {
        run((renderManager, assetManager) -> save(assetManager));
    }

    private static void save(AssetManager assetManager) {
        Atmosphere atmosphere = new Atmosphere(assetManager);
        atmosphere.setSunDirection(new Vector3f(0f, 0.6f, 0.8f));
        atmosphere.setUnitsPerKilometer(100f);
        atmosphere.getParameters().setHaze(3f);

        CloudsTechnique clouds = new CloudsTechnique(atmosphere);
        clouds.getParameters().setCoverage(0.9f);
        clouds.setResolutionScale(0.25f);
        CloudsTechnique loaded = BinaryExporter.saveAndLoad(assetManager, clouds);
        assertEquals(0.9f, loaded.getParameters().getCoverage());
        assertEquals(0.25f, loaded.getResolutionScale());
        CloudShadowTechnique shadow = BinaryExporter.saveAndLoad(assetManager, new CloudShadowTechnique(clouds));
        assertEquals(0.9f, shadow.getClouds().getParameters().getCoverage());
        CloudsFilter loadedFilter = BinaryExporter.saveAndLoad(assetManager,
                new CloudsFilter(atmosphere, clouds.getParameters()));
        assertEquals(0.9f, loadedFilter.getParameters().getCoverage());

        AerialPerspectiveTechnique air = new AerialPerspectiveTechnique(atmosphere);
        air.setMaxDistance(50f);
        assertEquals(50f, BinaryExporter.saveAndLoad(assetManager, air).getMaxDistance());
        AerialPerspectiveFilter filter = new AerialPerspectiveFilter(atmosphere);
        filter.setMaxDistance(40f);
        assertEquals(40f, BinaryExporter.saveAndLoad(assetManager, filter).getMaxDistance());
        AirShadowTechnique airShadow = new AirShadowTechnique(atmosphere);
        airShadow.setDistance(5f);
        airShadow.setSeaLevel(3f);
        assertEquals(3f, BinaryExporter.saveAndLoad(assetManager, airShadow).getSeaLevel());
        assertEquals(5f, BinaryExporter.saveAndLoad(assetManager, airShadow).getDistance());
        AirShadowFilter airShadowFilter = new AirShadowFilter(atmosphere);
        airShadowFilter.setDistance(6f);
        assertEquals(6f, BinaryExporter.saveAndLoad(assetManager, airShadowFilter).getDistance());

        Atmosphere loadedAtmosphere = BinaryExporter.saveAndLoad(assetManager, atmosphere);
        assertEquals(100f, loadedAtmosphere.getUnitsPerKilometer());
        assertEquals(0.8f, loadedAtmosphere.getSunDirection(null).z, 1e-6f);
        assertNotNull(loadedAtmosphere.getModel());
    }

    private static void run(Check check) throws Exception {
        CompletableFuture<Void> result = new CompletableFuture<>();
        CountDownLatch finished = new CountDownLatch(1);
        TestContainingApp app = new TestContainingApp() {
            @Override
            public void simpleInitApp() {
                try {
                    check.run(renderManager, assetManager);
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
        settings.setResolution(WIDTH, HEIGHT);
        settings.setAudioRenderer(null);
        settings.setUseInput(false);
        settings.setRenderer(System.getProperty("jme.screenshot.renderer", AppSettings.LWJGL_OPENGL45));
        app.setSettings(settings);
        app.setShowSettings(false);
        new DesktopRunner().runApplicationUntilScenarioCompletes(app, finished);
        result.get(1, TimeUnit.SECONDS);
    }

    private static void compare(RenderManager renderManager, AssetManager assetManager) {
        Atmosphere atmosphere = new Atmosphere(assetManager);
        atmosphere.setSunIlluminance(ColorRGBA.White);
        Geometry sky = createSky(assetManager);
        Camera camera = createCamera();
        FrameBuffer target = createTarget();

        StringBuilder report = new StringBuilder();
        boolean good = true;
        for (float altitude : new float[]{0.001f, 1f, 12f, 400f}) {
            for (float elevation : new float[]{60f, 10f, 0f, -4f}) {
                float angle = elevation * FastMath.DEG_TO_RAD;
                atmosphere.setSunDirection(new Vector3f(FastMath.cos(angle), FastMath.sin(angle), 0f));
                camera.setLocation(new Vector3f(0f, altitude * 1000f, 0f));
                float pitch = altitude > 100f ? -20f * FastMath.DEG_TO_RAD : 0f;
                camera.lookAtDirection(new Vector3f(0.7f * FastMath.cos(pitch), FastMath.sin(pitch),
                        0.714f * FastMath.cos(pitch)), Vector3f.UNIT_Y);
                float[] error = measure(renderManager, atmosphere, sky, camera, target, altitude);
                report.append(String.format("%n%8.3f km, sun %5.1f deg: mean error %.4f, worst %.4f",
                        altitude, elevation, error[0], error[1]));
                // From space the limb is thinner than a pixel, so single pixels may differ.
                good &= error[0] < 0.025f && (altitude > 100f || error[1] < 0.05f);
            }
        }
        atmosphere.cleanup();
        target.dispose();
        assertTrue(good, report.toString());
    }

    /**
     * Returns the average and the largest difference, relative to the brightest part of the sky.
     */
    private static float[] measure(RenderManager renderManager, Atmosphere atmosphere, Geometry sky,
            Camera camera, FrameBuffer target, float altitude) {
        float[] pixels = render(renderManager, atmosphere, sky, camera, target);
        Vector3f sun = atmosphere.getSunDirection(null);
        ColorRGBA expected = new ColorRGBA();
        float brightest = 0f;
        float sum = 0f;
        float worst = 0f;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                Vector3f direction = camera.getWorldCoordinates(new Vector2f(x + 0.5f, y + 0.5f), 0f)
                        .subtractLocal(camera.getLocation()).normalizeLocal();
                atmosphere.getModel().getSkyRadiance(altitude, direction, sun, expected);
                int i = (y * WIDTH + x) * 4;
                float difference = Math.max(Math.abs(pixels[i] - expected.r),
                        Math.max(Math.abs(pixels[i + 1] - expected.g),
                                Math.abs(pixels[i + 2] - expected.b)));
                assertTrue(difference < Float.MAX_VALUE, "not a number at " + x + ", " + y);
                brightest = Math.max(brightest, Math.max(expected.r, Math.max(expected.g, expected.b)));
                sum += difference;
                worst = Math.max(worst, difference);
            }
        }
        return new float[]{sum / (WIDTH * HEIGHT) / brightest, worst / brightest};
    }

    private static void animate(RenderManager renderManager, AssetManager assetManager) {
        Atmosphere atmosphere = new Atmosphere(assetManager);
        atmosphere.setSunIlluminance(ColorRGBA.White);
        Geometry sky = createSky(assetManager);
        Camera camera = createCamera();
        FrameBuffer target = createTarget();

        float[][] frames = new float[40][];
        for (boolean climb : new boolean[]{false, true}) {
            for (int f = 0; f < frames.length; f++) {
                float angle = (climb ? 5f : 0.1f - 0.01f * f) * FastMath.DEG_TO_RAD;
                atmosphere.setSunDirection(new Vector3f(FastMath.cos(angle), FastMath.sin(angle), 0f));
                camera.setLocation(new Vector3f(0f, climb ? 2f + 5f * f : 100f, 0f));
                camera.lookAtDirection(new Vector3f(1f, 0.1f, 0.3f).normalizeLocal(), Vector3f.UNIT_Y);
                frames[f] = render(renderManager, atmosphere, sky, camera, target);
            }
            float worst = 0f;
            for (int f = 1; f < frames.length - 1; f++) {
                float brightest = 0f;
                float jump = 0f;
                for (int i = 0; i < frames[f].length; i++) {
                    if (i % 4 != 3) {
                        brightest = Math.max(brightest, frames[f][i]);
                        jump = Math.max(jump,
                                Math.abs(frames[f - 1][i] - 2f * frames[f][i] + frames[f + 1][i]));
                    }
                }
                worst = Math.max(worst, jump / brightest);
            }
            assertTrue(worst < 0.002f, (climb ? "climb: " : "sunset: ") + worst);
        }
        atmosphere.cleanup();
        target.dispose();
    }

    private static Geometry createSky(AssetManager assetManager) {
        Material material = new Material(assetManager, "Common/MatDefs/Atmosphere/AtmosphereSky.j3md");
        material.setFloat("SunDiskLimit", 0f);
        Geometry sky = new Geometry("Sky", new FullscreenTriangle());
        sky.setMaterial(material);
        sky.updateGeometricState();
        return sky;
    }

    private static Camera createCamera() {
        Camera camera = new Camera(WIDTH, HEIGHT);
        camera.setFrustumPerspective(90f, (float) WIDTH / HEIGHT, 1f, 1000f);
        return camera;
    }

    private static FrameBuffer createTarget() {
        FrameBuffer target = new FrameBuffer(WIDTH, HEIGHT, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA32F));
        return target;
    }

    private static float[] render(RenderManager renderManager, Atmosphere atmosphere, Geometry sky,
            Camera camera, FrameBuffer target) {
        atmosphere.update(renderManager, camera);
        atmosphere.applyToSky(sky.getMaterial());
        Renderer renderer = renderManager.getRenderer();
        renderManager.setCamera(camera, false);
        renderer.setFrameBuffer(target);
        renderer.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        renderer.clearBuffers(true, false, false);
        renderManager.renderGeometry(sky);
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 16);
        renderer.readFrameBufferWithFormat(target, pixels, Image.Format.RGBA32F);
        float[] result = new float[WIDTH * HEIGHT * 4];
        pixels.asFloatBuffer().get(result);
        BufferUtils.destroyDirectBuffer(pixels);
        return result;
    }
}
