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
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A box looks the same if a negative scale mirrors it, so its light must not change. An instance must
 * look like an object that is drawn on its own, also with an uneven scale.
 */
@Tag("integration")
class TestMirroredObjects {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 240;

    enum Path {
        SLANG, GLSL, SLANG_MULTI_PASS, GLSL_MULTI_PASS, DEFERRED
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void mirroredBoxLooksTheSame(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, path),
                List.of(app -> { }, app -> mirror(app)));
        frames.get(0).save("mirrored-" + path + "-expected", 1f);
        frames.get(1).save("mirrored-" + path, 1f);

        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare("mirrored-" + path, frames.get(0), frames.get(1), 0.002, problems);
        assertTrue(problems.length() == 0, problems.toString());
    }

    @ParameterizedTest
    @EnumSource(Path.class)
    void instancesLookLikeSingleObjects(Path path) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, path);
            mirror(app);
            for (Spatial box : app.getRootNode().getChildren()) {
                box.scale(1f, 0.4f, 1f);
                // Instances share the state of the faces, so their backs can't be left out.
                ((Geometry) box).getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            }
        }, List.of(app -> { }, app -> {
            InstancedNode instances = new InstancedNode("Instances");
            for (Spatial box : new ArrayList<>(app.getRootNode().getChildren())) {
                ((Geometry) box).getMaterial().setBoolean("UseInstancing", true);
                instances.attachChild(box);
            }
            instances.instance();
            app.getRootNode().attachChild(instances);
        }));
        frames.get(0).save("mirrored-instances-" + path + "-expected", 1f);
        frames.get(1).save("mirrored-instances-" + path, 1f);

        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare("mirrored-instances-" + path, frames.get(0), frames.get(1), 0.002, problems);
        assertTrue(problems.length() == 0, problems.toString());
    }

    private static void mirror(SimpleApplication app) {
        app.getRootNode().depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                spatial.setLocalScale(-1f, 1f, 1f);
            }
        });
    }

    private static void setUp(SimpleApplication app, Path path) {
        if (path == Path.GLSL || path == Path.GLSL_MULTI_PASS) {
            app.getRenderer().getCaps().remove(Caps.Slang);
        }
        app.getRenderManager().setPreferredLightMode(
                path.name().endsWith("MULTI_PASS") ? LightMode.MultiPass : LightMode.SinglePass);
        if (path == Path.DEFERRED) {
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            app.getViewPort().setPipeline(graph);
        }
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -1f, -2f).normalizeLocal()));

        String[] definitions = {"Lighting", "Lighting", "PBRLighting"};
        for (int i = 0; i < definitions.length; i++) {
            Material material = new Material(app.getAssetManager(),
                    "Common/MatDefs/Light/" + definitions[i] + ".j3md");
            if (i == 2) {
                material.setColor("BaseColor", new ColorRGBA(0.8f, 0.5f, 0.2f, 1f));
                material.setFloat("Metallic", 0f);
            } else {
                material.setBoolean("UseMaterialColors", true);
                material.setColor("Diffuse", new ColorRGBA(0.2f, 0.4f, 0.8f, 1f));
                material.setColor("Specular", ColorRGBA.White);
                material.setFloat("Shininess", 20f);
            }
            if (i == 1) {
                // Drawing both sides must not make a difference either.
                material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            }
            Geometry box = new Geometry("Box " + i, new Box(0.8f, 0.8f, 0.8f));
            box.rotate(0.4f, 0.5f, 0f);
            box.setLocalTranslation(i * 3f - 3f, 0f, 0f);
            box.setMaterial(material);
            app.getRootNode().attachChild(box);
        }
        app.getCamera().setLocation(new Vector3f(0f, 0f, 9f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    }
}
