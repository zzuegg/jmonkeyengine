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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.system.NanoTimer;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the motion vectors of plants in the wind: with them, the previous picture has to
 * turn into the current one.
 */
@Tag("integration")
class TestPlantMotion {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    /** The frame to measure. */
    private static final int LAST = 8;

    /** Impostors are flat pictures, which only look right from far away. */
    enum Kind {
        GRASS(3.5f, 45f, 1.1f), TREES(9f, 45f, 1.9f), IMPOSTORS(90f, 7f, 1.25f);

        final float distance;
        final float fieldOfView;
        /**
         * How much greater the error may be with anti-aliasing, which always softens textures
         * that move fast. When the plants are treated as if they stood still, it is 1.4 to 2.6.
         */
        final float maxBlur;

        Kind(float distance, float fieldOfView, float maxBlur) {
            this.distance = distance;
            this.fieldOfView = fieldOfView;
            this.maxBlur = maxBlur;
        }
    }

    /** Every frame takes the same time, so that two runs show the same. */
    private static final class SteadyTimer extends NanoTimer {
        @Override
        public float getTimePerFrame() {
            return 1f / 15f;
        }
    }

    @ParameterizedTest
    @CsvSource({"GRASS, false, false", "GRASS, true, false", "GRASS, true, true", "TREES, false, false",
        "TREES, true, false", "IMPOSTORS, false, false", "IMPOSTORS, true, false", "IMPOSTORS, true, true"})
    void followsThePlants(Kind kind, boolean cameraMoves, boolean reversedDepth) throws Exception {
        List<HdrRenderer.Frame> pictures = render(kind, cameraMoves, 1, null, reversedDepth);
        HdrRenderer.Frame before = pictures.get(LAST - 1);
        HdrRenderer.Frame now = pictures.get(LAST);
        HdrRenderer.Frame motion = render(kind, cameraMoves, 1, new TestMotionVectors.ShowMotion(), reversedDepth).get(LAST);
        String name = "plant-motion-" + kind + "-" + cameraMoves + (reversedDepth ? "-reversed" : "");
        now.save(name, 1f);
        double still = 0;
        double followed = 0;
        double fastest = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float dx = motion.get(x, y, 0) * WIDTH;
                float dy = motion.get(x, y, 1) * HEIGHT;
                fastest = Math.max(fastest, Math.hypot(dx, dy));
                still += Math.abs(now.get(x, y, 1) - before.get(x, y, 1));
                followed += Math.abs(now.get(x, y, 1) - read(before, x - dx, y - dy));
            }
        }
        still /= WIDTH * HEIGHT;
        followed /= WIDTH * HEIGHT;
        System.out.printf("measure %s: difference %.5f, with motion vectors %.5f, fastest %.2f pixels%n",
                name, still, followed, fastest);
        assertTrue(still > 0.002, "nothing moves");
        // Thin blades have many edges, which are never at the same part of a pixel again.
        assertTrue(followed < (kind == Kind.GRASS ? 0.65 : 0.35) * still, "the motion vectors are wrong");
    }

    /**
     * Compares pictures with and without temporal anti-aliasing with one that has many more pixels.
     */
    @ParameterizedTest
    @EnumSource(Kind.class)
    void staysSharpWithTemporalAntiAliasing(Kind kind) throws Exception {
        HdrRenderer.Frame exact = render(kind, true, 1, null, false).get(LAST);
        HdrRenderer.Frame plain = render(kind, true, 4, null, false).get(LAST);
        HdrRenderer.Frame smooth = render(kind, true, 4, new TemporalAntiAliasing(), false).get(LAST);
        smooth.save("plant-motion-" + kind + "-taa", 1f);
        double plainError = 0;
        double smoothError = 0;
        for (int y = 0; y < smooth.height; y++) {
            for (int x = 0; x < smooth.width; x++) {
                double expected = 0;
                for (int i = 0; i < 16; i++) {
                    expected += exact.get(4 * x + i % 4, 4 * y + i / 4, 1) / 16;
                }
                plainError += Math.pow(plain.get(x, y, 1) - expected, 2);
                smoothError += Math.pow(smooth.get(x, y, 1) - expected, 2);
            }
        }
        plainError = Math.sqrt(plainError / (smooth.width * smooth.height));
        smoothError = Math.sqrt(smoothError / (smooth.width * smooth.height));
        System.out.printf("measure plant-taa-%s: error %.5f, without anti-aliasing %.5f%n", kind, smoothError,
                plainError);
        assertTrue(smoothError < kind.maxBlur * plainError, "anti-aliasing blurs the plants");
    }

    private static double read(HdrRenderer.Frame frame, float x, float y) {
        x = Math.max(0f, Math.min(WIDTH - 1.001f, x));
        y = Math.max(0f, Math.min(HEIGHT - 1.001f, y));
        int left = (int) x;
        int bottom = (int) y;
        float fx = x - left;
        float fy = y - bottom;
        return (1 - fy) * ((1 - fx) * frame.get(left, bottom, 1) + fx * frame.get(left + 1, bottom, 1))
                + fy * ((1 - fx) * frame.get(left, bottom + 1, 1) + fx * frame.get(left + 1, bottom + 1, 1));
    }

    private static List<HdrRenderer.Frame> render(Kind kind, boolean cameraMoves, int reduction,
            RenderTechnique technique, boolean reversedDepth) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i <= LAST; i++) {
            float place = cameraMoves ? i * 0.03f : 0f;
            steps.add(app -> app.getCamera().setLocation(new Vector3f(place, 2f, kind.distance)));
        }
        return HdrRenderer.render(WIDTH / reduction, HEIGHT / reduction,
                app -> setUp(app, kind, technique, reversedDepth), steps);
    }

    private static void setUp(SimpleApplication app, Kind kind, RenderTechnique technique,
            boolean reversedDepth) {
        AssetManager assets = app.getAssetManager();
        app.setTimer(new SteadyTimer());
        app.getCamera().setFrustumPerspective(kind.fieldOfView, WIDTH / (float) HEIGHT, 0.5f, 400f);
        app.getCamera().setLocation(new Vector3f(0f, 2f, kind.distance));
        app.getCamera().lookAt(new Vector3f(0f, 1f, 0f), Vector3f.UNIT_Y);
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-0.5f, -1f, -1f).normalizeLocal(),
                ColorRGBA.White.mult(2f)));

        TerrainQuad ground = new TerrainQuad("ground", 33, 65, new float[65 * 65]);
        Material black = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        black.setColor("Color", ColorRGBA.Black);
        ground.setMaterial(black);
        app.getRootNode().attachChild(ground);

        VegetationType type = new VegetationType("plants");
        if (kind == Kind.GRASS) {
            GrassTuft tuft = new GrassTuft();
            tuft.setSize(0.4f, 1.5f, 0.3f);
            type.addModel(tuft.create(assets, 4), 8f);
            type.setDensity(0.6f);
        } else {
            Box box = new Box(0.5f, 1.5f, 0.5f);
            box.scaleTextureCoordinates(new Vector2f(0.5f, 1.5f));
            Geometry trunk = new Geometry("trunk", box);
            Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
            Texture wall = assets.loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg");
            wall.setWrap(Texture.WrapMode.Repeat);
            material.setTexture("BaseColorMap", wall);
            material.setFloat("Metallic", 0f);
            trunk.setMaterial(material);
            trunk.setLocalTranslation(0f, 1.5f, 0f);
            type.addModel(trunk, kind == Kind.TREES ? 60f : 0.5f);
            if (kind == Kind.IMPOSTORS) {
                type.setImpostor(new ImpostorBaker(assets).bake(app.getRenderManager(), trunk), 300f);
            }
            type.setDensity(0.1f);
        }
        type.setWindResponse(1f, 1f, 1f);
        Vegetation vegetation = new Vegetation("vegetation", assets, ground);
        vegetation.addType(type);
        vegetation.setCamera(app.getCamera());
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        vegetation.setWind(1f, 0.3f, 1f);
        app.getRootNode().attachChild(vegetation);
        app.getRootNode().updateGeometricState();
        vegetation.loadNow();

        FrameGraph graph = new FrameGraph(assets);
        graph.setReversedDepth(reversedDepth);
        if (technique != null) {
            graph.setTechnique(RenderSlots.ANTI_ALIASING, technique);
        }
        app.getViewPort().setPipeline(graph);
    }
}
