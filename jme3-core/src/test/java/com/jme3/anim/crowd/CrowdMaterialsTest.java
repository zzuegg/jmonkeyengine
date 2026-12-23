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
package com.jme3.anim.crowd;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Each technique that supports instancing needs the defines for crowds.
 * Without them, characters are drawn without animation or not at all.
 */
public class CrowdMaterialsTest {

    private static final String[] MATERIALS = {"Common/MatDefs/Light/PBRLighting.j3md",
        "Common/MatDefs/Light/Lighting.j3md", "Common/MatDefs/Misc/Unshaded.j3md",
        "Common/MatDefs/FrameGraph/ObjectMotion.j3md"};
    private static final String[][] PARAMETERS = {{"JointPalette", "JOINT_PALETTE"},
        {"JointPaletteMap", "JOINT_PALETTE_MAP"}, {"BakedJoints", "BAKED_JOINTS"},
        {"BakedJointsMap", "BAKED_JOINTS_MAP"}};

    @Test
    public void testAllTechniquesSupportCrowds() {
        AssetManager assetManager = new DesktopAssetManager(true);
        List<String> missing = new ArrayList<>();
        for (String name : MATERIALS) {
            MaterialDef def = assetManager.loadAsset(new AssetKey<MaterialDef>(name));
            int numTechniques = 0;
            for (String techniqueName : def.getTechniqueDefsNames()) {
                for (TechniqueDef technique : def.getTechniqueDefs(techniqueName)) {
                    if (technique.getShaderParamDefine("UseInstancing") == null) {
                        continue;
                    }
                    numTechniques++;
                    for (String[] parameter : PARAMETERS) {
                        assertNotNull(def.getMaterialParam(parameter[0]), name + " lacks " + parameter[0]);
                        if (!parameter[1].equals(technique.getShaderParamDefine(parameter[0]))) {
                            missing.add(name + ", technique " + techniqueName + " with "
                                    + technique.getVertexShaderLanguage() + ": " + parameter[1] + " : "
                                    + parameter[0]);
                        }
                    }
                }
            }
            assertTrue(numTechniques > 0, name + " has no technique with instancing");
        }
        assertEquals(Collections.emptyList(), missing);
    }
}
