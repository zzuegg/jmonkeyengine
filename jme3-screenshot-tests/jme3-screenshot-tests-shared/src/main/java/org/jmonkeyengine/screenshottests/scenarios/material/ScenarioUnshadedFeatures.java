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
package org.jmonkeyengine.screenshottests.scenarios.material;

import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.texture.Texture;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the features of the Unshaded material with its GLSL shaders and with
 * its Slang shaders. Both must look the same.
 */
public class ScenarioUnshadedFeatures {

    private ScenarioUnshadedFeatures() {
    }

    public static ScreenshotTest testUnshadedFeatures() {
        return MaterialFeatures.compareLanguages(UnshadedFeatures::new)
                .setFramesToTakeScreenshotsOn(1, 5);
    }

    private static class UnshadedFeatures extends MaterialFeatures {

        UnshadedFeatures(boolean useSlang) {
            super("Common/MatDefs/Misc/Unshaded.j3md", useSlang);
        }

        @Override
        protected void addFeatures() {
            Texture monkey = assetManager.loadTexture("Interface/Logo/Monkey.jpg");
            Texture rock = assetManager.loadTexture("Textures/Terrain/splat/dirt.jpg");
            Texture leaves = assetManager.loadTexture(new TextureKey("Textures/Sky/Path.hdr", true));

            add().setColor("Color", new ColorRGBA(1, 0.5f, 0.1f, 1));
            add().setTexture("ColorMap", monkey);

            Material lightMap = add();
            lightMap.setTexture("ColorMap", monkey);
            lightMap.setTexture("LightMap", rock);

            Material separate = add();
            separate.setTexture("ColorMap", monkey);
            separate.setTexture("LightMap", rock);
            separate.setBoolean("SeparateTexCoord", true);

            add().setBoolean("VertexColor", true);

            Material hsv = add();
            hsv.setTexture("ColorMap", rock);
            hsv.setVector3("HSVOffset", new Vector3f(0.4f, 0.3f, 0.1f));

            Material gray = add();
            gray.setTexture("ColorMap", rock);
            gray.setFloat("DesaturationValue", 0.8f);

            Material discard = add();
            discard.setBoolean("VertexColor", true);
            discard.setFloat("AlphaDiscardThreshold", 0.5f);

            addSkinned().setTexture("ColorMap", monkey);
            addMorphed(1, 1).setBoolean("VertexColor", true);
            addMorphed(3, 1).setBoolean("VertexColor", true);
            addInstanced().setTexture("ColorMap", monkey);

            // Uses two materials with the same shader in turn, and changes one.
            Material tinted = add();
            tinted.setTexture("ColorMap", leaves);
            tinted.setColor("Color", ColorRGBA.Red);
            Material tinted2 = add();
            tinted2.setTexture("ColorMap", monkey);
            tinted2.setColor("Color", ColorRGBA.Green);

            Material points = add();
            points.setFloat("PointSize", 6);
            getLast().getMesh().setMode(Mesh.Mode.Points);
        }

        @Override
        public void update(float tpf) {
            Geometry changing = (Geometry) root.getChild("Feature 12");
            changing.getMaterial().setColor("Color",
                    ((ColorRGBA) changing.getMaterial().getParam("Color").getValue())
                            .add(new ColorRGBA(-0.1f, 0.1f, 0, 0)));
        }
    }
}
