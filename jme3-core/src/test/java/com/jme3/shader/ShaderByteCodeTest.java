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
package com.jme3.shader;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.Caps;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import java.util.EnumMap;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests shader sources that hold SPIR-V instead of text.
 */
public class ShaderByteCodeTest {

    @Test
    public void testByteCodeSource() {
        byte[] code = {3, 2, 35, 7};
        Shader shader = new Shader();
        shader.addByteCode(ShaderType.Mesh, "Test.slang", code, "meshMain");

        ShaderSource source = shader.getSources().iterator().next();
        assertSame(code, source.getByteCode());
        assertNull(source.getSource());
        assertEquals("meshMain", source.getEntryPoint());
        assertEquals(ShaderSource.SPIRV_LANGUAGE, source.getLanguage());
        assertTrue(source.isUpdateNeeded());
    }

    @Test
    public void testCapsForByteCode() {
        Shader shader = new Shader();
        shader.addByteCode(ShaderType.Vertex, "Test.slang", new byte[4], "main");

        assertFalse(Caps.supports(EnumSet.of(Caps.GLSL100), shader));
        assertTrue(Caps.supports(EnumSet.of(Caps.SpirV), shader));
    }

    @Test
    public void testTextSourceStartsAtMain() {
        Shader shader = new Shader();
        shader.addSource(ShaderType.Vertex, "a.vert", "void main(){}", null, "GLSL150");

        ShaderSource source = shader.getSources().iterator().next();
        assertNull(source.getByteCode());
        assertEquals("main", source.getEntryPoint());
    }

    @Test
    public void testTextReplacesByteCode() {
        ShaderSource source = new ShaderSource(ShaderType.Vertex);
        source.setByteCode(new byte[4]);
        source.setSource("void main(){}");

        assertNull(source.getByteCode());
        assertNull(source.getLanguage());
    }

    @Test
    public void testStageNeedsCaps() {
        Shader shader = new Shader();
        shader.addByteCode(ShaderType.Mesh, "Test.slang", new byte[4], "main");

        assertFalse(Caps.supports(EnumSet.of(Caps.SpirV), shader));
        assertTrue(Caps.supports(EnumSet.of(Caps.SpirV, Caps.MeshShader), shader));
    }

    @Test
    public void testTechniqueKeepsAddedStages() {
        EnumMap<ShaderType, String> names = new EnumMap<>(ShaderType.class);
        EnumMap<ShaderType, String> languages = new EnumMap<>(ShaderType.class);
        for (ShaderType type : new ShaderType[]{ShaderType.Mesh, ShaderType.Fragment}) {
            names.put(type, "Shaders/Test." + type.getExtension());
            languages.put(type, ShaderSource.SPIRV_LANGUAGE);
        }
        TechniqueDef technique = new TechniqueDef("Test", 0);
        technique.setShaderFile(names, languages);
        assertEquals(EnumSet.of(Caps.SpirV, Caps.MeshShader), technique.getRequiredCaps());

        TechniqueDef copy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), technique);
        assertEquals("Shaders/Test.mesh", copy.getShaderProgramName(ShaderType.Mesh));
        assertEquals("SpirV", copy.getShaderProgramLanguage(ShaderType.Mesh));
    }
}
