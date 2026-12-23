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

import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.UniformBlockLayout;
import com.jme3.shader.UniformBlockLayout.BaseType;
import com.jme3.shader.UniformBlockLayout.Member;
import com.jme3.system.NullRenderer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests how compiled Slang programs are stored and found, without a compiler.
 */
public class SlangStorageTest {

    private static final String FILE = "Common/MatDefs/Misc/Unshaded.slang";
    /** What Unshaded.j3md defines for a material that only has a color. */
    private static final String COLOR_DEFINES = "#define BOUND_DRAW_BUFFER 0\n"
            + "#define HAS_POINTSIZE 1.0\n#define HAS_COLOR 1\n";

    @TempDir
    File folder;

    private final AssetManager assetManager = new DesktopAssetManager(true);

    @AfterEach
    public void disableCache() {
        SlangCache.setFolder(null);
    }

    private static SlangKey key(String defines, String language) {
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Vertex, FILE);
        stages.put(ShaderType.Fragment, FILE);
        return new SlangKey(stages, defines, language);
    }

    private SlangProgram program(String text) {
        ShaderSource vertex = new ShaderSource(ShaderType.Vertex);
        vertex.setName("a");
        vertex.setByteCode(new byte[]{3, 2, 35, 7});
        vertex.setEntryPoint("start");
        vertex.setGroup(2);
        ShaderSource fragment = new ShaderSource(ShaderType.Fragment);
        fragment.setName("b");
        fragment.setSource(text);
        fragment.setLanguage("GLSL330");
        Member member = new Member("m_Index", BaseType.Int, 3, 4, 5, 6, 7, 8);
        SlangSources files = new SlangSources();
        files.load(assetManager, FILE);
        return new SlangProgram(Arrays.asList(vertex, fragment), Collections.singletonList(
                new UniformBlockLayout("Globals", 64, Collections.singletonList(member))),
                files, "1.0");
    }

    private static byte[] write(SlangBundle bundle) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bundle.write(out);
        return out.toByteArray();
    }

    @Test
    public void testBundleKeepsEverything() throws IOException {
        SlangBundle bundle = new SlangBundle();
        bundle.put(key("", "GLSL330"), program("first"));
        bundle.put(key("#define A 1\n", "GLSL330"), program("second"));
        bundle = SlangBundle.read(new ByteArrayInputStream(write(bundle)));

        assertNull(bundle.get(key("", "SpirV")));
        SlangProgram result = bundle.get(key("#define A 1\n", "GLSL330"));
        ShaderSource vertex = result.getSources().get(0);
        assertEquals(ShaderType.Vertex, vertex.getType());
        assertArrayEquals(new byte[]{3, 2, 35, 7}, vertex.getByteCode());
        assertEquals("start", vertex.getEntryPoint());
        assertEquals(2, vertex.getGroup());
        ShaderSource fragment = result.getSources().get(1);
        assertEquals("second", fragment.getSource());
        assertEquals("GLSL330", fragment.getLanguage());
        assertEquals("1.0", result.getCompilerVersion());
        UniformBlockLayout block = result.getUniformBlocks().get(0);
        assertEquals("Globals", block.getName());
        assertEquals(64, block.getSize());
        Member member = block.getMembers().get(0);
        assertEquals("m_Index", member.getName());
        assertEquals(BaseType.Int, member.getBaseType());
        assertArrayEquals(new int[]{3, 4, 5, 6, 7, 8}, new int[]{member.getRows(),
            member.getColumns(), member.getArrayLength(), member.getOffset(),
            member.getArrayStride(), member.getMatrixStride()});
    }

    @Test
    public void testDamagedBundle() throws IOException {
        SlangBundle bundle = new SlangBundle();
        bundle.put(key("", "GLSL330"), program("first"));
        byte[] bytes = write(bundle);
        for (int length = 0; length < bytes.length; length += 7) {
            byte[] cut = Arrays.copyOf(bytes, length);
            assertThrows(IOException.class, () -> SlangBundle.read(new ByteArrayInputStream(cut)));
        }
        bytes[bytes.length - 40]++;
        assertThrows(IOException.class, () -> SlangBundle.read(new ByteArrayInputStream(bytes)));
    }

    @Test
    public void testCompatibleLanguages() {
        assertEquals(Arrays.asList("GLSL400", "GLSL330"), SlangKey.getCompatibleLanguages("GLSL400"));
        assertEquals(Arrays.asList("GLSL310", "GLSL300"), SlangKey.getCompatibleLanguages("GLSL310"));
        assertEquals(Arrays.asList("SpirV"), SlangKey.getCompatibleLanguages("SpirV"));
    }

    @Test
    public void testCache() throws IOException {
        SlangCache.setFolder(new File(folder, "cache"));
        SlangKey key = key("", "GLSL330");
        assertNull(SlangCache.load(key, "1.0"));
        SlangCache.store(key, program("first"));
        assertEquals("first", SlangCache.load(key, "1.0").getSources().get(1).getSource());
        assertNull(SlangCache.load(key, "1.1"));
        assertNull(SlangCache.load(key("#define A 1\n", "GLSL330"), "1.0"));

        File[] files = new File(folder, "cache").listFiles();
        assertEquals(1, files.length);
        Files.write(files[0].toPath(), new byte[100]);
        assertNull(SlangCache.load(key, "1.0"));
    }

    @Test
    public void testVariants() {
        SlangKey key = key("#define A 1\n#define B x y\n#define C\n#define SRGB 1\n", "SpirV");
        String line = SlangVariants.format(key);
        assertFalse(line.contains("SRGB"));
        List<SlangKey> keys = SlangVariants.parse(line, "SpirV");
        assertEquals(2, keys.size());
        assertEquals(key("#define A 1\n#define B x y\n#define C\n", "SpirV"), keys.get(0));
        assertEquals(key, keys.get(1));
        assertTrue(SlangVariants.parse("# comment", "SpirV").isEmpty());
    }

    @Test
    public void testMissingProgram() {
        assertNull(SlangCompiler.getInstance(), "These tests are about platforms without a compiler.");
        assertThrows(SlangProgramMissingException.class,
                () -> assetManager.loadAsset(key("", "GLSL330")));
    }

    /**
     * Without a compiler, a material uses its precompiled Slang shaders, and its
     * GLSL shaders where a program is missing.
     */
    @Test
    public void testMaterialWithoutCompiler() throws IOException {
        assertFalse(selectsSlang(assetManager, false), "Nothing is precompiled.");

        SlangKey key = key(COLOR_DEFINES, "GLSL330");
        AssetManager withBundle = withBundle(key, writeProgram(key));
        assertTrue(selectsSlang(withBundle, false));
        assertFalse(selectsSlang(withBundle, true), "This variant is not precompiled.");
    }

    private byte[] writeProgram(SlangKey key) throws IOException {
        SlangBundle bundle = new SlangBundle();
        bundle.put(key, program("first"));
        return write(bundle);
    }

    private AssetManager withBundle(SlangKey key, byte[] content) throws IOException {
        File file = new File(folder, SlangBundle.getName(key));
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), content);
        AssetManager result = new DesktopAssetManager(true);
        result.registerLocator(folder.getPath(), FileLocator.class);
        return result;
    }

    @Test
    public void testMaterialWithDamagedBundle() throws IOException {
        SlangKey key = key(COLOR_DEFINES, "GLSL330");
        byte[] bytes = writeProgram(key);
        assertFalse(selectsSlang(withBundle(key, Arrays.copyOf(bytes, bytes.length / 2)), false));

        byte[] otherVersion = bytes.clone();
        otherVersion[7]++;
        assertFalse(selectsSlang(withBundle(key, otherVersion), false));
        assertTrue(selectsSlang(withBundle(key, bytes), false));
    }

    @Test
    public void testPrecompiledProgramWithoutSource() throws IOException {
        Map<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        stages.put(ShaderType.Vertex, "Shaders/NotIncluded.slang");
        SlangKey key = new SlangKey(stages, "", "GLSL330");
        assertThrows(AssetNotFoundException.class, () -> SlangPrograms.load(assetManager, key));

        AssetManager withBundle = withBundle(key, writeProgram(key));
        SlangProgram program = SlangPrograms.load(withBundle, new SlangKey(stages, "", "GLSL400"));
        assertEquals("first", program.getSources().get(1).getSource());
        assertThrows(SlangProgramMissingException.class, () -> SlangPrograms.load(withBundle,
                new SlangKey(stages, "#define A 1\n", "GLSL330")));
    }

    /**
     * The renderer has the capability until the compiler fails to start.
     */
    @Test
    public void testCompilerThatCannotStart() {
        EnumSet<Caps> caps = createCaps();
        caps.add(Caps.Slang);
        assertFalse(selectsSlang(assetManager, false, caps));
        assertFalse(caps.contains(Caps.Slang));
    }

    private static EnumSet<Caps> createCaps() {
        return EnumSet.of(Caps.OpenGL33, Caps.GLSL100, Caps.GLSL150, Caps.GLSL330, Caps.GLSL400,
                Caps.UniformBufferObject);
    }

    private static boolean selectsSlang(AssetManager assetManager, boolean vertexColor) {
        return selectsSlang(assetManager, vertexColor, createCaps());
    }

    private static boolean selectsSlang(AssetManager assetManager, boolean vertexColor,
            EnumSet<Caps> caps) {
        Material material = createMaterial(assetManager, vertexColor);
        return selectsSlang(material, createRenderManager(caps));
    }

    private static RenderManager createRenderManager(EnumSet<Caps> caps) {
        return new RenderManager(new NullRenderer() {
            @Override
            public EnumSet<Caps> getCaps() {
                return caps;
            }

            @Override
            public void dispatchCompute(Shader shader, int groupsX, int groupsY, int groupsZ) {
            }
        });
    }

    private static Material createMaterial(AssetManager assetManager, boolean vertexColor) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", ColorRGBA.Red);
        if (vertexColor) {
            material.setBoolean("VertexColor", true);
        }
        return material;
    }

    private static boolean selectsSlang(Material material, RenderManager renderManager) {
        Geometry geometry = new Geometry("Quad", new Quad(1, 1));
        geometry.setMaterial(material);
        geometry.updateGeometricState();
        material.render(geometry, renderManager);
        return isUsingSlang(material);
    }

    private static boolean isUsingSlang(Material material) {
        return material.getActiveTechnique().getDef().getRequiredCaps().contains(Caps.Slang);
    }

    @Test
    public void testComputeFallsBackToOtherShaders() {
        EnumSet<Caps> caps = createCaps();
        caps.add(Caps.Slang);
        Material material = createMaterial(assetManager, false);
        material.dispatchCompute(createRenderManager(caps), 1, 1, 1);
        assertFalse(isUsingSlang(material));
    }

    @Test
    public void testCanCompile() {
        EnumSet<Caps> caps = createCaps();
        caps.add(Caps.Slang);
        assertFalse(SlangPrograms.canCompile(caps));
        assertFalse(caps.contains(Caps.Slang));
    }

    /**
     * A changed material may need a program that is not precompiled.
     */
    @Test
    public void testReloadWithMissingProgram() throws IOException {
        SlangKey key = key(COLOR_DEFINES, "GLSL330");
        AssetManager withBundle = withBundle(key, writeProgram(key));
        RenderManager renderManager = createRenderManager(createCaps());
        Material material = createMaterial(withBundle, false);
        assertTrue(selectsSlang(material, renderManager));

        material.reloadFrom(createMaterial(withBundle, false), createMaterial(withBundle, true),
                renderManager);
        assertNotNull(material.getParam("VertexColor"));
        assertFalse(selectsSlang(material, renderManager));
    }
}
