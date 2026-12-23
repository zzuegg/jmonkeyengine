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
package com.jme3.shader.slang;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import com.jme3.shader.Shader.ShaderType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Checks that material definitions pass the same parameters to their Slang
 * shaders as to their GLSL shaders.
 */
public class SlangTechniqueTest {

    private static final String[] MATERIALS = {
        "Common/MatDefs/Gui/Gui.j3md",
        "Common/MatDefs/Light/Lighting.j3md",
        "Common/MatDefs/Light/PBRLighting.j3md",
        "Common/MatDefs/Misc/Billboard.j3md",
        "Common/MatDefs/Misc/Dashed.j3md",
        "Common/MatDefs/Misc/DashedLine.j3md",
        "Common/MatDefs/Misc/Particle.j3md",
        "Common/MatDefs/Misc/ShowNormals.j3md",
        "Common/MatDefs/Misc/Sky.j3md",
        "Common/MatDefs/Misc/SkyNonCube.j3md",
        "Common/MatDefs/Misc/Unshaded.j3md",
        "Common/MatDefs/Misc/fakeLighting.j3md",
        "Common/MatDefs/Misc/reflect.j3md",
        "Common/MatDefs/Shadow/PreShadow.j3md",
        "Common/MatDefs/Shadow/PostShadow.j3md",
        "Common/MatDefs/Terrain/AdvancedPBRTerrain.j3md",
        "Common/MatDefs/Terrain/HeightBasedTerrain.j3md",
        "Common/MatDefs/Terrain/PBRTerrain.j3md",
        "Common/MatDefs/Terrain/Terrain.j3md",
        "Common/MatDefs/Terrain/TerrainLighting.j3md"
    };

    private final AssetManager assetManager = new DesktopAssetManager(true);

    static Stream<String> getMaterials() {
        return Stream.of(MATERIALS);
    }

    @ParameterizedTest
    @MethodSource("getMaterials")
    public void testDefinesOfAllLanguages(String name) {
        MaterialDef definition = (MaterialDef) assetManager.loadAsset(name);
        List<String> missing = new ArrayList<>();
        int slangCount = 0;
        for (String techniqueName : definition.getTechniqueDefsNames()) {
            List<TechniqueDef> techniques = definition.getTechniqueDefs(techniqueName);
            for (TechniqueDef slang : techniques) {
                if (!isSlang(slang)) {
                    continue;
                }
                slangCount++;
                for (TechniqueDef glsl : techniques) {
                    if (isSlang(glsl) || glsl.getLightMode() != slang.getLightMode()) {
                        continue;
                    }
                    for (MatParam param : definition.getMaterialParams()) {
                        if (glsl.getShaderParamDefine(param.getName()) != null
                                && slang.getShaderParamDefine(param.getName()) == null) {
                            missing.add(techniqueName + ": " + param.getName());
                        }
                    }
                }
            }
        }
        assertFalse(slangCount == 0, "No Slang technique in " + name);
        assertEquals(new ArrayList<>(), missing);
    }

    /**
     * OpenGL ES 3.0 lacks functions that all other targets have, mostly for textures.
     * Compiles each technique for it, without defines and with all of its textures.
     */
    @ParameterizedTest
    @MethodSource("getMaterials")
    public void testCompilesForOpenGlEs(String name) {
        SlangCache.setFolder(null);
        MaterialDef definition = (MaterialDef) assetManager.loadAsset(name);
        for (String techniqueName : definition.getTechniqueDefsNames()) {
            for (TechniqueDef technique : definition.getTechniqueDefs(techniqueName)) {
                String file = SlangKey.getFile(technique.getFragmentShaderName());
                // Visibility buffers need a compute shader. Not all files are in this classpath.
                if (!isSlang(technique) || file.endsWith("Visibility.slang")
                        || assetManager.locateAsset(new AssetKey<>(file)) == null) {
                    continue;
                }
                Set<String> textures = new TreeSet<>();
                for (MatParam param : definition.getMaterialParams()) {
                    String define = technique.getShaderParamDefine(param.getName());
                    if (define != null && param.getVarType().isTextureType()) {
                        textures.add(define);
                    }
                }
                compileForOpenGlEs(technique, Collections.emptySet());
                compileForOpenGlEs(technique, textures);
            }
        }
    }

    private void compileForOpenGlEs(TechniqueDef technique, Set<String> textures) {
        StringBuilder defines = new StringBuilder();
        if (technique.getFragmentShaderName().contains("PostShadow")) {
            // The shadow renderers always set these.
            defines.append("#define FILTER_MODE 1\n#define PCFEDGE 1.0\n")
                    .append("#define SHADOWMAP_SIZE 1024.0\n");
        }
        for (String texture : textures) {
            defines.append("#define ").append(texture).append(" 1\n");
        }
        // Throws an exception with the messages of the compiler.
        assertNotNull(assetManager.loadAsset(
                new SlangKey(technique.getShaderProgramNames(), defines.toString(), "GLSL300")));
    }

    private static boolean isSlang(TechniqueDef technique) {
        return "Slang".equals(technique.getShaderProgramLanguage(ShaderType.Fragment));
    }
}
