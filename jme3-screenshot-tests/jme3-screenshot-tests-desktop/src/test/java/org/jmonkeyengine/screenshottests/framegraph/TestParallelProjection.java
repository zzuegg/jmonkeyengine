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
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.List;
import org.jmonkeyengine.screenshottests.testframework.ShaderLanguage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With a parallel projection, highlights and reflections must look like those of a camera that is
 * very far away and has a very long lens, wherever the camera with the parallel projection is.
 */
@Tag("integration")
class TestParallelProjection {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 320;
    private static final float HALF_HEIGHT = 2f;
    private static final float FAR_AWAY = 2000f;

    enum Path {
        SLANG, GLSL, SLANG_MULTI_PASS, GLSL_MULTI_PASS, DEFERRED
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void looksLikeALongLens(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, path),
                List.of(app -> place(app, true), app -> place(app, false)));
        HdrRenderer.Frame parallel = frames.get(0);
        HdrRenderer.Frame longLens = frames.get(1);
        parallel.save("parallel-" + path, 1f);
        longLens.save("parallel-" + path + "-expected", 1f);

        double sum = 0;
        double brightness = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                for (int c = 0; c < 3; c++) {
                    double expected = Math.min(1f, longLens.get(x, y, c));
                    sum += Math.abs(expected - Math.min(1f, parallel.get(x, y, c)));
                    brightness += expected;
                }
            }
        }
        assertTrue(brightness / (3 * WIDTH * HEIGHT) > 0.03, "The picture is dark.");
        double difference = sum / brightness;
        assertTrue(difference < 0.01, "The pictures differ by " + 100 * difference + " %.");
    }

    private static void setUp(SimpleApplication app, Path path) {
        if (path == Path.GLSL || path == Path.GLSL_MULTI_PASS) {
            ShaderLanguage.useGlsl(app);
        }
        app.getRenderManager().setPreferredLightMode(path.name().endsWith("MULTI_PASS")
                ? TechniqueDef.LightMode.MultiPass : TechniqueDef.LightMode.SinglePass);
        if (path == Path.DEFERRED) {
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            app.getViewPort().setPipeline(graph);
        }

        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        Node probe = (Node) assets.loadModel("Scenes/defaultProbe.j3o");
        root.addLight(probe.getLocalLightList().get(0));
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -2f).normalizeLocal()));
        root.addLight(new PointLight(new Vector3f(0f, 0f, 4f), new ColorRGBA(2f, 2f, 1f, 1f), 20f));

        for (int i = 0; i < 6; i++) {
            Material material;
            if (i % 3 == 0) {
                material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
                material.setColor("BaseColor", new ColorRGBA(0.8f, 0.5f, 0.2f, 1f));
                material.setFloat("Metallic", 1f);
                material.setFloat("Roughness", 0.2f);
            } else {
                material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
                material.setBoolean("UseMaterialColors", true);
                material.setColor("Diffuse", new ColorRGBA(0.1f, 0.2f, 0.4f, 1f));
                material.setColor("Specular", ColorRGBA.White);
                material.setFloat("Shininess", 20f);
                material.setBoolean("VertexLighting", i == 2);
            }
            if (i > 2) {
                Texture bumps = assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
                material.setTexture("NormalMap", bumps);
            }
            Geometry ball = new Geometry("Ball " + i, new Sphere(48, 48, 0.9f));
            ball.rotate(FastMath.HALF_PI, 0f, 0f);
            MikktspaceTangentGenerator.generate(ball);
            ball.setMaterial(material);
            ball.setLocalTranslation(i % 3 * 2f - 2f, 1f - i / 3 * 2f, 0f);
            root.attachChild(ball);
        }
        // The material of the terrain also works on other objects.
        Material material = new Material(assets, "Common/MatDefs/Terrain/TerrainLighting.j3md");
        material.setTexture("DiffuseMap", assets.loadTexture("Common/Textures/MissingTexture.png"));
        material.setFloat("DiffuseMap_0_scale", 1f);
        material.setFloat("Shininess", 20f);
        Geometry ground = new Geometry("Ground", new Sphere(48, 48, 0.6f));
        ground.setMaterial(material);
        ground.setLocalTranslation(0f, 0f, 1f);
        root.attachChild(ground);
    }

    /** Shows the same area with both kinds of cameras. */
    private static void place(SimpleApplication app, boolean parallel) {
        Camera camera = app.getCamera();
        float halfWidth = HALF_HEIGHT * WIDTH / HEIGHT;
        Vector3f direction = new Vector3f(0.2f, -0.3f, -1f).normalizeLocal();
        float distance = parallel ? 3f : FAR_AWAY;
        camera.setLocation(direction.mult(-distance));
        camera.lookAtDirection(direction, Vector3f.UNIT_Y);
        camera.setParallelProjection(parallel);
        float near = parallel ? 0.1f : FAR_AWAY - 10f;
        float scale = parallel ? 1f : near / FAR_AWAY;
        camera.setFrustum(near, distance + 10f, -halfWidth * scale, halfWidth * scale,
                HALF_HEIGHT * scale, -HALF_HEIGHT * scale);
    }
}
