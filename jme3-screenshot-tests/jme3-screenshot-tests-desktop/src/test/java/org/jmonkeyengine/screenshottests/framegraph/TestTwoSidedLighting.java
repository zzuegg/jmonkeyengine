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
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.CenterQuad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With TwoSidedLighting, the back of a sheet must look like the front of a sheet that faces the
 * other way.
 */
@Tag("integration")
class TestTwoSidedLighting {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 240;

    enum Path {
        SLANG, GLSL, DEFERRED, DEFERRED_GLSL, VISIBILITY_BUFFER
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void backLooksLikeFront(Path path) throws Exception {
        compareSides("two-sided-" + path, app -> setUp(app, path));
    }

    /** Without shadows on faces that are turned away from the light, the lit back still needs them. */
    @ParameterizedTest
    @EnumSource(value = Path.class, names = {"SLANG", "GLSL"})
    void backHasShadows(Path path) throws Exception {
        compareSides("two-sided-shadow-" + path, app -> {
            setUp(app, path);
            addShadows(app);
        });
    }

    /** Lighting always lights both sides. */
    @ParameterizedTest
    @EnumSource(value = Path.class, names = {"SLANG", "GLSL"})
    void backOfLightingHasShadows(Path path) throws Exception {
        compareSides("two-sided-lighting-" + path, app -> {
            setUp(app, path);
            for (int i = 0; i < 3; i++) {
                Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
                material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
                app.getRootNode().getChild("Sheet " + i).setMaterial(material);
            }
            addShadows(app);
        });
    }

    private static void addShadows(SimpleApplication app) {
        Node root = app.getRootNode();
        root.setShadowMode(ShadowMode.Receive);
        for (int i = 0; i < 3; i++) {
            Geometry ball = new Geometry("Ball", new Sphere(16, 16, 0.3f));
            ball.setMaterial(new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md"));
            ball.setLocalTranslation(i * 2.5f - 2f, 0.5f, 2f);
            ball.setShadowMode(ShadowMode.Cast);
            root.attachChild(ball);
        }
        DirectionalLightShadowRenderer shadows
                = new DirectionalLightShadowRenderer(app.getAssetManager(), 512, 1);
        shadows.setLight((DirectionalLight) root.getLocalLightList().get(0));
        shadows.setShadowIntensity(1f);
        shadows.setRenderBackFacesShadows(false);
        app.getViewPort().addProcessor(shadows);
    }

    private static void compareSides(String name, Consumer<SimpleApplication> setUp) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, setUp,
                List.of(app -> { }, app -> {
                    Node root = app.getRootNode();
                    // Shows the back of the first sheet, and that of a mirrored one.
                    root.getChild("Sheet 0").rotate(0f, FastMath.PI, 0f);
                    root.getChild("Sheet 1").rotate(0f, FastMath.PI, 0f);
                    root.getChild("Sheet 1").setLocalScale(-1f, 1f, 1f);
                    // Its front, but a negative scale swaps the order of the vertices.
                    root.getChild("Sheet 2").setLocalScale(-1f, 1f, 1f);
                }));
        frames.get(0).save(name + "-expected", 1f);
        frames.get(1).save(name, 1f);

        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare(name, frames.get(0), frames.get(1), 0.002, problems);
        assertTrue(problems.length() == 0, problems.toString());
        // A point next to the middle of the sheet, which has no shadow. The light comes from the camera.
        assertTrue(frames.get(1).get(WIDTH / 2 - 25, HEIGHT / 2, 0) > 0.1f, "The back is dark.");
    }

    private static void setUp(SimpleApplication app, Path path) {
        if (path == Path.GLSL || path == Path.DEFERRED_GLSL) {
            app.getRenderer().getCaps().remove(Caps.Slang);
        }
        if (path != Path.SLANG && path != Path.GLSL) {
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            if (path == Path.VISIBILITY_BUFFER) {
                VisibilityBuffer buffer = new VisibilityBuffer();
                Assumptions.assumeTrue(buffer.isSupported(app.getRenderer()), "needs compute shaders and Slang");
                graph.setTechnique(RenderSlots.GEOMETRY, buffer);
            }
            app.getViewPort().setPipeline(graph);
        }
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-0.5f, -0.5f, -2f).normalizeLocal()));
        for (int i = 0; i < 3; i++) {
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
            material.setColor("BaseColor", new ColorRGBA(0.8f, 0.5f, 0.2f, 1f));
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 0.4f);
            material.setBoolean("TwoSidedLighting", true);
            material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            Geometry sheet = new Geometry("Sheet " + i, new CenterQuad(2f, 2f));
            sheet.setMaterial(material);
            sheet.setLocalTranslation(i * 2.5f - 2.5f, 0f, 0f);
            app.getRootNode().attachChild(sheet);
        }
        app.getCamera().setLocation(new Vector3f(0f, 0f, 7f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    }
}
