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

import com.jme3.app.Application;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Mesh;
import com.jme3.texture.Texture;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the passes that the bloom and SSAO filters use, with their GLSL
 * shaders and with their Slang shaders. Both must look the same.
 */
public class ScenarioPassFeatures {

    private ScenarioPassFeatures() {
    }

    public static ScreenshotTest testGlowPass() {
        return MaterialFeatures.compareLanguages(
                useSlang -> new PassFeatures("Glow", useSlang));
    }

    public static ScreenshotTest testNormalPass() {
        return MaterialFeatures.compareLanguages(
                useSlang -> new PassFeatures("PreNormalPass", useSlang));
    }

    private static class PassFeatures extends MaterialFeatures {

        private final String technique;

        PassFeatures(String technique, boolean useSlang) {
            super("Common/MatDefs/Misc/Unshaded.j3md", useSlang);
            this.technique = technique;
        }

        @Override
        protected void initialize(Application app) {
            super.initialize(app);
            app.getRenderManager().setForcedTechnique(technique);
        }

        @Override
        protected void addFeatures() {
            Material points = add();
            points.setColor("GlowColor", ColorRGBA.Yellow);
            points.setFloat("PointSize", 6);
            getLast().getMesh().setMode(Mesh.Mode.Points);

            addMaterial("ColorMap", "GlowMap", "GlowColor");
            setDefinition("Common/MatDefs/Light/Lighting.j3md");
            addMaterial("DiffuseMap", "GlowMap", "GlowColor");
            setDefinition("Common/MatDefs/Light/PBRLighting.j3md");
            addMaterial("BaseColorMap", "EmissiveMap", "Emissive");

            setDefinition("Common/MatDefs/Terrain/TerrainLighting.j3md");
            add().setColor("GlowColor", ColorRGBA.Orange);
            add().setTexture("GlowMap", assetManager.loadTexture("Interface/Logo/Monkey.png"));
        }

        private void addMaterial(String colorMap, String glowMap, String glowColor) {
            Texture monkey = assetManager.loadTexture("Interface/Logo/Monkey.png");
            add();

            Material color = add();
            color.setColor(glowColor, new ColorRGBA(1, 0.5f, 0.1f, 1));
            color.setTexture(colorMap, monkey);
            color.setFloat("AlphaDiscardThreshold", 0.5f);

            Material map = add();
            map.setTexture(glowMap, monkey);
            map.setTexture(colorMap, monkey);

            Material both = addSkinned();
            both.setTexture(glowMap, monkey);
            both.setColor(glowColor, ColorRGBA.Green);

            addMorphed(2, 1).setColor(glowColor, ColorRGBA.Cyan);
            addMorphed(2, 2).setColor(glowColor, ColorRGBA.Pink);
            addInstanced().setTexture(glowMap, monkey);
        }
    }
}
