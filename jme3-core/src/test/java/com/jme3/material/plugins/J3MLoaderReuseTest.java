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
package com.jme3.material.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLocator;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks that one loader can load several files after each other. The asset
 * manager keeps one loader for each thread when "j3m" and "j3md" are
 * registered together, as the default configuration does.
 */
public class J3MLoaderReuseTest {

    private static final Map<String, String> FILES = new HashMap<>();
    private AssetManager assetManager;

    /**
     * Finds the files of this test.
     */
    public static class MapLocator implements AssetLocator {
        @Override
        public void setRootPath(String rootPath) {
            // not needed
        }

        @Override
        @SuppressWarnings("rawtypes")
        public AssetInfo locate(AssetManager manager, AssetKey key) {
            String text = FILES.get(key.getName());
            if (text == null) {
                return null;
            }
            return new AssetInfo(manager, key) {
                @Override
                public InputStream openStream() {
                    return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
                }
            };
        }
    }

    @BeforeEach
    public void setUp() {
        FILES.clear();
        FILES.put("first.j3md", definition("First", "Float Size : 1.0"));
        FILES.put("second.j3md", definition("Second", "Float Size : 2.0"));
        FILES.put("some.j3m", "Material Some : first.j3md {\n MaterialParameters {\n Size : 3.0\n }\n}\n");
        assetManager = new DesktopAssetManager();
        assetManager.registerLocator("", MapLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
    }

    private static String definition(String name, String parameter) {
        return "MaterialDef " + name + " {\n MaterialParameters {\n " + parameter + "\n }\n"
                + " Technique {\n VertexShader GLSL100 : a.vert\n FragmentShader GLSL100 : a.frag\n"
                + " Defines {\n SIZE : Size\n }\n }\n}\n";
    }

    @Test
    public void testDefinitionAfterMaterial() {
        assetManager.loadMaterial("some.j3m");
        Object second = assetManager.loadAsset(new AssetKey<>("second.j3md"));
        assertEquals("Second", assertInstanceOf(MaterialDef.class, second).getName());
    }

    @Test
    public void testMaterialKeepsItsKey() {
        // the definition is loaded in the middle of loading the material
        Material material = assetManager.loadMaterial("some.j3m");
        assertEquals("some.j3m", material.getKey().getName());
        assertEquals("first.j3md", material.getMaterialDef().getAssetName());
        assertEquals(3f, material.<Float>getParamValue("Size"));
    }

    @Test
    public void testDefinitionAfterBrokenDefinition() {
        // fails after its shaders and its define for presets were read
        FILES.put("broken.j3md", "MaterialDef Broken {\n Technique {\n"
                + " VertexShader GLSL300 GLSL100 : b.vert\n FragmentShader GLSL300 GLSL100 : b.frag\n"
                + " Defines {\n BROKEN\n }\n Nonsense\n }\n}\n");
        assertThrows(RuntimeException.class, () -> assetManager.loadAsset(new AssetKey<>("broken.j3md")));

        MaterialDef second = (MaterialDef) assetManager.loadAsset(new AssetKey<>("second.j3md"));
        assertEquals(1, second.getTechniqueDefs(TechniqueDef.DEFAULT_TECHNIQUE_NAME).size());
        TechniqueDef technique = second.getTechniqueDefs(TechniqueDef.DEFAULT_TECHNIQUE_NAME).get(0);
        assertFalse(technique.getShaderPrologue().contains("BROKEN"));
    }
}
