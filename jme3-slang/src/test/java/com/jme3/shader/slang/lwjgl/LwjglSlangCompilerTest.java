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
package com.jme3.shader.slang.lwjgl;

import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.Uniform;
import com.jme3.shader.UniformBlock;
import com.jme3.shader.UniformBlockLayout;
import com.jme3.shader.UniformBlockLayout.Member;
import com.jme3.shader.VarType;
import com.jme3.shader.slang.SlangCompiler;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangProgram;
import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compiles real shaders with the native compiler.
 */
public class LwjglSlangCompilerTest {

    private final AssetManager assetManager = new DesktopAssetManager(true);

    private SlangProgram load(String vertex, String fragment, String defines, String language) {
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Vertex, vertex);
        stages.put(ShaderType.Fragment, fragment);
        return assetManager.loadAsset(new SlangKey(stages, defines, language));
    }

    private static ShaderSource source(SlangProgram program, ShaderType type) {
        return program.getSources().stream().filter(s -> s.getType() == type).findFirst().get();
    }

    @Test
    public void testCompilerIsFound() {
        assertNotNull(SlangCompiler.getInstance());
    }

    @Test
    public void testSpirv() {
        SlangProgram program = load("Shaders/Test.slang", "Shaders/Test.slang#fragmentMain", "",
                "SpirV");
        ShaderSource vertex = source(program, ShaderType.Vertex);
        byte[] code = vertex.getByteCode();
        assertEquals(0x03, code[0]);
        assertEquals(0x02, code[1]);
        String names = new String(code, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(names.contains("inPosition"));
        assertFalse(names.contains("input.inPosition"));
    }

    @Test
    public void testUniformLayout() {
        SlangProgram program = load("Shaders/Test.slang", "Shaders/Test.slang#fragmentMain", "",
                "GLSL330");
        assertEquals(1, program.getUniformBlocks().size(), "m_Material is a buffer of the user");
        UniformBlockLayout block = program.getUniformBlocks().get(0);
        Map<String, Member> members = block.getMembers().stream()
                .collect(Collectors.toMap(Member::getName, m -> m));

        Member normalMatrix = members.get("g_NormalMatrix");
        assertEquals(64, normalMatrix.getOffset());
        assertEquals(3, normalMatrix.getColumns());
        assertEquals(16, normalMatrix.getMatrixStride());
        Member offsets = members.get("m_Offsets");
        assertEquals(3, offsets.getArrayLength());
        assertEquals(2, offsets.getRows());
        assertEquals(16, offsets.getArrayStride());
        assertEquals(UniformBlockLayout.BaseType.Int, members.get("m_Index").getBaseType());
        assertTrue(source(program, ShaderType.Vertex).getSource()
                .contains("uniform " + block.getName()));
    }

    @Test
    public void testDefines() {
        String fragment = "Shaders/Test.slang#fragmentMain";
        String without = source(load("Shaders/Test.slang", fragment, "", "GLSL430"),
                ShaderType.Fragment).getSource();
        String with = source(load("Shaders/Test.slang", fragment, "#define USE_DATA 1\n",
                "GLSL430"), ShaderType.Fragment).getSource();
        assertFalse(without.contains("buffer m_Data"));
        assertTrue(with.contains("buffer m_Data"), with);
    }

    @Test
    public void testWorldParametersAreBound() {
        SlangProgram program = load("Shaders/Test.slang", "Shaders/Test.slang#fragmentMain", "",
                "GLSL300");
        assertEquals(2, program.createShader().getBoundUniforms().size());
    }

    @Test
    public void testDrawBufferOfOpenGlEs() {
        String fragment = "Shaders/Test.slang#fragmentMain";
        String defines = "#define BOUND_DRAW_BUFFER 2\n";
        assertTrue(source(load("Shaders/Test.slang", fragment, defines, "GLSL300"),
                ShaderType.Fragment).getSource().contains("layout(location = 2) out"));
        assertTrue(source(load("Shaders/Test.slang", fragment, defines, "GLSL330"),
                ShaderType.Fragment).getSource().contains("layout(location = 0) out"));
    }

    @Test
    public void testMatrixAttribute() {
        for (String language : new String[]{"GLSL330", "GLSL300"}) {
            String source = source(load("Common/MatDefs/Misc/Unshaded.slang",
                    "Common/MatDefs/Misc/Unshaded.slang", "#define INSTANCING 1\n", language),
                    ShaderType.Vertex).getSource();
            assertTrue(source.contains("in mat4 inInstanceData;"), source);
        }
    }

    @Test
    public void testBonesHaveTheirOwnBlock() {
        SlangProgram program = load("Common/MatDefs/Misc/Unshaded.slang",
                "Common/MatDefs/Misc/Unshaded.slang", "#define NUM_BONES 255\n", "GLSL330");
        assertEquals(2, program.getUniformBlocks().size());
        for (UniformBlockLayout block : program.getUniformBlocks()) {
            assertTrue(block.getSize() <= 16384, block.getName());
        }
    }

    @Test
    public void testStagesThatDeclareTheSameUniform() {
        SlangProgram program = load("Shaders/SameUniform.slang", "Shaders/Tint.slang#fragmentMain", "",
                "GLSL330");
        UniformBlock block = new UniformBlock(program.getUniformBlocks().get(0));
        long count = block.getLayout().getMembers().stream()
                .filter(member -> member.getName().equals("m_Color")).count();
        assertEquals(2, count);

        Uniform color = new Uniform();
        color.setName("m_Color");
        color.setValue(VarType.Vector4, ColorRGBA.White);
        assertTrue(block.put(color));
        for (Member member : block.getLayout().getMembers()) {
            assertEquals(1f, block.getBufferObject().getData().getFloat(member.getOffset()));
        }
    }

    @Test
    public void testPushConstantsAreRejected() {
        AssetLoadException ex = assertThrows(AssetLoadException.class,
                () -> load("Shaders/SameUniform.slang", "Shaders/Tint.slang#pushedMain", "",
                        "GLSL330"));
        assertTrue(ex.getMessage().contains("push constants"), ex.getMessage());
    }

    @Test
    public void testBlocksAreBoundAgainAfterAProgramIsDeleted() {
        Shader shader = load("Shaders/Test.slang", "Shaders/Test.slang#fragmentMain", "",
                "GLSL330").createShader();
        shader.getUniformBlocks()[0].setBindingPoint(3);
        shader.resetObject();
        assertEquals(-1, shader.getUniformBlocks()[0].getBindingPoint());
    }

    /**
     * A visibility buffer finds surfaces without a fragment shader.
     */
    @Test
    public void testPbrMaterialInComputeShader() {
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Compute, "Shaders/PbrCompute.slang");
        SlangProgram program = assetManager.loadAsset(new SlangKey(stages,
                "#define EXPLICIT_GRADIENTS 1\n#define NB_LIGHTS 12\n#define NB_PROBES 1\n"
                        + "#define SPECULAR_AA 1\n#define BASECOLORMAP 1\n#define NORMALMAP 1\n"
                        + "#define NORMAL_TYPE -1.0\n#define PARALLAXMAP 1\n"
                        + "#define STEEP_PARALLAX 1\n#define DISCARD_ALPHA 1\n", "SpirV"));
        assertNotNull(source(program, ShaderType.Compute).getByteCode());
    }

    @Test
    public void testPhongMaterialInComputeShader() {
        String defines = "#define EXPLICIT_GRADIENTS 1\n#define SINGLE_PASS_LIGHTING 1\n"
                + "#define NB_LIGHTS 12\n#define DIFFUSEMAP 1\n#define NORMALMAP 1\n"
                + "#define PARALLAXMAP 1\n#define STEEP_PARALLAX 1\n#define SPECULARMAP 1\n"
                + "#define ALPHAMAP 1\n#define LIGHTMAP 1\n#define COLORRAMP 1\n"
                + "#define USE_REFLECTION 1\n#define DISCARD_ALPHA 1\n";
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Compute, "Shaders/PhongCompute.slang");
        for (String environment : new String[] {"", "#define SPHERE_MAP 1\n"}) {
            SlangProgram program = assetManager.loadAsset(
                    new SlangKey(stages, defines + environment, "SpirV"));
            assertNotNull(source(program, ShaderType.Compute).getByteCode());
        }
    }

    @Test
    public void testPbrTerrainMaterialInComputeShader() {
        StringBuilder defines = new StringBuilder("#define EXPLICIT_GRADIENTS 1\n"
                + "#define NB_LIGHTS 12\n#define NB_PROBES 1\n#define SPECULAR_AA 1\n"
                + "#define ALPHAMAP 1\n#define ALPHAMAP_1 1\n#define ALPHAMAP_2 1\n"
                + "#define TRI_PLANAR_MAPPING_0 1\n#define HIDE_TILING 1\n"
                + "#define USE_VERTEX_COLORS_AS_SUN_EXPOSURE 1\n#define AFFLICTIONTEXTURE 1\n"
                + "#define AFFLICTIONALBEDOMAP 1\n#define AFFLICTIONNORMALMAP 1\n"
                + "#define AFFLICTIONROUGHNESSMETALLICMAP 1\n#define AFFLICTIONEMISSIVEMAP 1\n"
                + "#define USE_SPLAT_NOISE 1\n#define TILELOCATION 1\n#define DISCARD_ALPHA 1\n");
        for (int layer = 0; layer < 12; layer++) {
            defines.append("#define ALBEDOMAP_").append(layer).append(" 1\n#define NORMALMAP_")
                    .append(layer).append(" 1\n");
        }
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Compute, "Shaders/PbrTerrainCompute.slang");
        // The variant with texture arrays needs fewer texture units.
        for (String arrays : new String[] {"", "#define USE_TEXTURE_ARRAYS 1\n"}) {
            SlangProgram program = assetManager.loadAsset(
                    new SlangKey(stages, defines + arrays, "SpirV"));
            assertNotNull(source(program, ShaderType.Compute).getByteCode());
        }
    }

    @Test
    public void testPhongTerrainMaterialInComputeShader() {
        String defines = "#define EXPLICIT_GRADIENTS 1\n#define SINGLE_PASS_LIGHTING 1\n"
                + "#define NB_LIGHTS 12\n#define DIFFUSEMAP 1\n#define DIFFUSEMAP_1 1\n"
                + "#define NORMALMAP_1 1\n#define ALPHAMAP 1\n#define SPECULARMAP 1\n"
                + "#define USE_ALPHA 1\n#define TRI_PLANAR_MAPPING 1\n";
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Compute, "Shaders/PhongTerrainCompute.slang");
        SlangProgram program = assetManager.loadAsset(new SlangKey(stages, defines, "SpirV"));
        assertNotNull(source(program, ShaderType.Compute).getByteCode());
    }

    @Test
    public void testPositionIsInvariant() {
        String source = source(load("Shaders/Test.slang", "Shaders/Test.slang#fragmentMain", "",
                "GLSL330"), ShaderType.Vertex).getSource();
        assertTrue(source.contains("invariant gl_Position;"), source);
    }

    @Test
    public void testSeveralEntryPointsNeedAName() {
        AssetLoadException ex = assertThrows(AssetLoadException.class,
                () -> load("Shaders/Test.slang", "Shaders/Test.slang", "", "SpirV"));
        assertTrue(ex.getMessage().contains("#functionName"), ex.getMessage());
    }

    @Test
    public void testErrorsNameTheLine() {
        AssetLoadException ex = assertThrows(AssetLoadException.class,
                () -> load("Shaders/Broken.slang", "Shaders/Broken.slang", "", "SpirV"));
        assertTrue(ex.getMessage().contains("Broken.slang"), ex.getMessage());
        assertTrue(ex.getMessage().contains("undefinedName"), ex.getMessage());
    }

    @Test
    public void testMissingImport() {
        assertThrows(AssetLoadException.class, () -> load("Shaders/MissingImport.slang",
                "Shaders/MissingImport.slang", "", "SpirV"));
    }
}
