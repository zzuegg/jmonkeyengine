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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.util.TangentBinormalGenerator;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Material definitions of older games may use the fragment shaders of Lighting with vertex shaders of
 * their own. They must still work, and look like Lighting.
 */
@Tag("integration")
class TestOldLightingDefinition {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 200;

    @ParameterizedTest
    @EnumSource(value = LightMode.class, names = {"SinglePass", "MultiPass"})
    void looksLikeLighting(LightMode mode) throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, mode),
                List.of(app -> setMaterials(app, "Common/MatDefs/Light/Lighting.j3md"),
                        app -> setMaterials(app, "TestMatDefs/OldLighting.j3md")));
        frames.get(0).save("old-lighting-" + mode + "-expected", 1f);
        frames.get(1).save("old-lighting-" + mode, 1f);

        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare("old-lighting-" + mode, frames.get(0), frames.get(1), 0.002, problems);
        assertEquals("", problems.toString());
    }

    private static void setUp(SimpleApplication app, LightMode mode) {
        app.getRenderer().getCaps().remove(Caps.Slang);
        app.getRenderManager().setPreferredLightMode(mode);
        app.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.1f, 0.1f, 0.1f, 1f)));
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-0.5f, -0.5f, -2f).normalizeLocal()));
        app.getRootNode().addLight(new PointLight(new Vector3f(1f, 1f, 3f), new ColorRGBA(1f, 0.5f, 0.2f, 1f), 20f));
        for (int i = 0; i < 3; i++) {
            Box box = new Box(1f, 1f, 1f);
            if (i == 1) {
                TangentBinormalGenerator.generate(box);
            }
            Geometry geometry = new Geometry("Box " + i, box);
            geometry.setLocalTranslation(i * 3f - 3f, 0f, 0f);
            geometry.rotate(0.4f, 0.5f, 0f);
            app.getRootNode().attachChild(geometry);
        }
        setMaterials(app, "Common/MatDefs/Light/Lighting.j3md");
        app.getCamera().setLocation(new Vector3f(0f, 0f, 9f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    }

    /** The first box has no normal map, and the last one has a normal map without tangents in a single pass. */
    private static void setMaterials(SimpleApplication app, String definition) {
        boolean isSinglePass = app.getRenderManager().getPreferredLightMode() == LightMode.SinglePass;
        for (int i = 0; i < 3; i++) {
            Material material = new Material(app.getAssetManager(), definition);
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Ambient", ColorRGBA.White);
            material.setColor("Diffuse", ColorRGBA.White);
            material.setColor("Specular", ColorRGBA.White);
            material.setFloat("Shininess", 20f);
            material.setTexture("DiffuseMap", app.getAssetManager().loadTexture("Textures/BumpMapTest/Simple_height.png"));
            if (i == 1 || i == 2 && isSinglePass) {
                material.setTexture("NormalMap",
                        app.getAssetManager().loadTexture("Textures/BumpMapTest/Simple_normal.png"));
            }
            app.getRootNode().getChild("Box " + i).setMaterial(material);
        }
    }
}
