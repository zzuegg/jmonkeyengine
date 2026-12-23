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
package com.jme3.renderer.framegraph;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks {@link TextureUnits}.
 */
class TextureUnitsTest {

    private final RenderManager renderManager = new RenderManager(new NullRenderer());
    private final Texture2D texture = new Texture2D(1, 1, Image.Format.RGBA8);
    private Material material;
    private Geometry geometry;

    @BeforeEach
    void setUp() {
        material = new Material(new DesktopAssetManager(true), "Common/MatDefs/Light/PBRLighting.j3md");
        geometry = new Geometry("Object", new Quad(1f, 1f));
        geometry.setMaterial(material);
    }

    /** Finds the smallest limit with which one more texture fits. */
    private void assertUsed(int expected) {
        geometry.updateGeometricState();
        for (int limit = 1; limit < 32; limit++) {
            renderManager.getRenderer().getLimits().put(Limits.FragmentTextureUnits, limit);
            assertEquals(limit > expected, TextureUnits.fit(geometry, renderManager, "ClusterLights"),
                    expected + " textures plus 1 with a limit of " + limit);
        }
    }

    @Test
    void countsTexturesOfTheMaterial() {
        assertUsed(0);
        material.setTexture("BaseColorMap", texture);
        material.setTexture("NormalMap", texture);
        material.setFloat("Roughness", 0.5f);
        assertUsed(2);
        // It is among the additional ones.
        material.setTexture("ClusterLights", texture);
        assertUsed(2);
    }

    @Test
    void countsOverridesOnce() {
        material.setTexture("BaseColorMap", texture);
        geometry.addMatParamOverride(new MatParamOverride(VarType.Texture2D, "BaseColorMap", texture));
        geometry.addMatParamOverride(new MatParamOverride(VarType.Texture2D, "EmissiveMap", texture));
        geometry.addMatParamOverride(new MatParamOverride(VarType.Texture2D, "EmissiveMap", texture));
        geometry.addMatParamOverride(new MatParamOverride(VarType.Texture2D, "Unknown", texture));
        assertUsed(2);
        MatParamOverride shadows = new MatParamOverride(VarType.Texture2D, "SunShadowMap", texture);
        renderManager.addForcedMatParam(shadows);
        renderManager.addForcedMatParam(new MatParamOverride(VarType.Texture2D, "EmissiveMap", texture));
        assertUsed(3);
        shadows.setEnabled(false);
        assertUsed(2);
        // Takes the texture away.
        renderManager.addForcedMatParam(new MatParamOverride(VarType.Texture2D, "BaseColorMap", null));
        assertUsed(1);
    }

    @Test
    void countsUpToThreeLightProbes() {
        Node node = new Node("Lights");
        node.attachChild(geometry);
        node.addLight(new PointLight());
        LightProbe off = new LightProbe();
        off.setEnabled(false);
        node.addLight(off);
        int[] expected = {1, 2, 3, 3};
        for (int count : expected) {
            node.addLight(new LightProbe());
            node.updateGeometricState();
            assertUsed(count);
        }
    }

    @Test
    void countsTexturesOfFullscreenPasses() {
        material.setTexture("BaseColorMap", texture);
        material.setTexture("NormalMap", texture);
        material.setFloat("Roughness", 0.5f);
        LightList lights = new LightList(geometry);
        lights.add(new LightProbe());
        lights.add(new AmbientLight());
        renderManager.getRenderer().getLimits().put(Limits.FragmentTextureUnits, 3);
        assertTrue(TextureUnits.fit(material, lights, renderManager));
        lights.add(new LightProbe());
        assertFalse(TextureUnits.fit(material, lights, renderManager));
    }
}
