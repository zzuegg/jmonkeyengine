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
package com.jme3.asset;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryLoader;
import com.jme3.light.AmbientLight;
import com.jme3.material.Material;
import com.jme3.material.plugins.J3MLoader;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.RendererException;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.control.Control;
import com.jme3.scene.shape.Box;
import com.jme3.shader.Shader;
import com.jme3.shader.plugins.GLSLLoader;
import com.jme3.system.NullRenderer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.plugins.TGALoader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link AssetManager#setHotReload(boolean)}.
 */
@Timeout(60)
public class HotReloadTest {

    private static final String DEF = "MaterialDef Test {\n"
            + "  MaterialParameters {\n    Color Color\n    Float Size : 1.0\n    Texture2D Map\n EXTRA }\n"
            + "  Technique {\n    VertexShader GLSL100 : test.vert\n    FragmentShader GLSL100 : test.frag\n"
            + "    WorldParameters {\n      WorldViewProjectionMatrix\n    }\n"
            + "    Defines {\n      HAS_MAP : Map\n    }\n  }\n}\n";

    @TempDir
    Path folder;

    private DesktopAssetManager assetManager;
    private RenderManager renderManager;
    private ViewPort viewPort;
    private final Node rootNode = new Node("root");
    private final List<String> reloaded = new ArrayList<>();
    private long time = 1_700_000_000_000L;
    private final List<Shader> usedShaders = new ArrayList<>();

    /**
     * Rejects shaders that contain the word "error", like a real renderer.
     */
    private class CheckingRenderer extends NullRenderer {

        @Override
        public void setShader(Shader shader) {
            for (Shader.ShaderSource source : shader.getSources()) {
                if (source.getSource().contains("error")) {
                    throw new RendererException("compile error");
                }
            }
            String fragment = "";
            String vertex = "";
            for (Shader.ShaderSource source : shader.getSources()) {
                if (source.getType() == Shader.ShaderType.Fragment) {
                    fragment = source.getSource();
                } else {
                    vertex = source.getSource();
                }
                if (source.getDefines().contains("error")) {
                    throw new RendererException("compile error");
                }
            }
            if (fragment.contains("varying1") && !vertex.contains("varying1")) {
                throw new RendererException("link error");
            }
            usedShaders.add(shader);
        }
    }

    @BeforeEach
    public void setUp() throws IOException {
        assetManager = new DesktopAssetManager();
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
        assetManager.registerLoader(GLSLLoader.class, "vert", "frag", "glsllib");
        assetManager.registerLoader(TGALoader.class, "tga", "png");
        assetManager.registerLoader(BinaryLoader.class, "j3o");
        assetManager.setHotReload(true);
        assetManager.addAssetEventListener(new AssetEventListener() {
            @Override
            public void assetLoaded(AssetKey key) {
            }

            @Override
            public void assetRequested(AssetKey key) {
            }

            @Override
            public void assetDependencyNotFound(AssetKey parentKey, AssetKey dependentAssetKey) {
            }

            @Override
            public void assetReloaded(AssetKey key) {
                reloaded.add(key.getName());
            }
        });
        renderManager = new RenderManager(new CheckingRenderer());
        viewPort = renderManager.createMainView("main", new Camera(16, 16));
        viewPort.attachScene(rootNode);

        write("test.j3md", DEF.replace("EXTRA", ""));
        write("test.vert", "void main(){}");
        write("test.frag", "#import \"lib.glsllib\"\nvoid main(){ first(); }");
        write("lib.glsllib", "void first(){}");
        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Color : 1 0 0 1\n    Map : a.tga\n  }\n}");
        writeImage("a.tga", 2, 100);
    }

    @AfterEach
    public void tearDown() {
        assetManager.setHotReload(false);
    }

    /**
     * Some file systems only store full seconds, so each version gets a time of its own.
     */
    private void write(String name, byte[] content) throws IOException {
        File file = folder.resolve(name).toFile();
        Files.write(file.toPath(), content);
        time += 5000L;
        assertTrue(file.setLastModified(time));
    }

    private void write(String name, String content) throws IOException {
        write(name, content.getBytes(StandardCharsets.UTF_8));
    }

    private void writeImage(String name, int size, int value) throws IOException {
        byte[] tga = new byte[18 + size * size * 3];
        tga[2] = 2;
        tga[12] = (byte) size;
        tga[14] = (byte) size;
        tga[16] = 24;
        Arrays.fill(tga, 18, tga.length, (byte) value);
        write(name, tga);
    }

    private void waitForReload(String name) throws InterruptedException {
        while (!reloaded.contains(name)) {
            assetManager.updateAsyncLoading(renderManager);
            Thread.sleep(10L);
        }
        reloaded.clear();
    }

    private void waitWithoutReload() throws InterruptedException {
        for (int i = 0; i < 120; i++) {
            assetManager.updateAsyncLoading(renderManager);
            Thread.sleep(10L);
        }
        assertTrue(reloaded.isEmpty(), reloaded.toString());
    }

    private Geometry addGeometry(Material material) {
        Geometry geometry = new Geometry("box", new Box(1f, 1f, 1f));
        geometry.setMaterial(material);
        rootNode.attachChild(geometry);
        rootNode.updateGeometricState();
        return geometry;
    }

    private String render(Geometry geometry) {
        usedShaders.clear();
        geometry.getMaterial().preload(renderManager, geometry);
        StringBuilder result = new StringBuilder();
        for (Shader.ShaderSource source : usedShaders.get(0).getSources()) {
            result.append(source.getDefines()).append(source.getSource());
        }
        return result.toString();
    }

    @Test
    public void testTexture() throws Exception {
        TextureKey key = new TextureKey("a.tga");
        key.setGenerateMips(true);
        Texture texture = assetManager.loadTexture(key);
        Texture copy = texture.clone();
        Image image = texture.getImage();
        image.clearUpdateNeeded();
        image.setMipmapsGenerated(true);

        writeImage("a.tga", 4, 50);
        waitForReload("a.tga");
        assertSame(image, texture.getImage());
        assertSame(image, copy.getImage());
        assertSame(image, assetManager.loadTexture(key).getImage());
        assertEquals(4, image.getWidth());
        assertEquals(50, image.getData(0).get(0));
        assertTrue(image.isUpdateNeeded());
        assertFalse(image.isMipmapsGenerated());

        // Broken files change nothing
        write("a.tga", new byte[] {0, 0, 2});
        waitWithoutReload();
        assertEquals(4, image.getWidth());
        writeImage("a.tga", 8, 50);
        waitForReload("a.tga");
        assertEquals(8, image.getWidth());
    }

    @Test
    public void testMaterialKeepsValuesOfApplication() throws Exception {
        Material material = assetManager.loadMaterial("test.j3m");
        Material changed = assetManager.loadMaterial("test.j3m");
        changed.setColor("Color", ColorRGBA.Blue);
        Material copyInScene = material.clone();
        addGeometry(copyInScene);

        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Color : 0 1 0 1\n    Size : 3\n  }\n"
                + "  AdditionalRenderState {\n    Wireframe On\n  }\n}");
        waitForReload("test.j3m");
        for (Material each : new Material[]{material, copyInScene, assetManager.loadMaterial("test.j3m")}) {
            assertEquals(ColorRGBA.Green, each.getParamValue("Color"));
            assertEquals(3f, (Float) each.getParamValue("Size"));
            assertNull(each.getParam("Map"));
            assertTrue(each.getAdditionalRenderState().isWireframe());
        }
        assertEquals(ColorRGBA.Blue, changed.getParamValue("Color"));
        assertEquals(3f, (Float) changed.getParamValue("Size"));
    }

    @Test
    public void testMaterialDefinition() throws Exception {
        Geometry geometry = addGeometry(new Material(assetManager, "test.j3md"));
        geometry.getMaterial().setColor("Color", ColorRGBA.Blue);
        assertFalse(render(geometry).contains("EXTRA_ON"));

        write("test.j3md", DEF.replace("EXTRA", "Boolean Extra : true\n").replace("1.0", "2.0")
                .replace("HAS_MAP : Map", "EXTRA_ON : Extra\n HAS_MAP : Map"));
        waitForReload("test.j3md");
        assertTrue(render(geometry).contains("EXTRA_ON"));
        assertEquals(2f, (Float) geometry.getMaterial().getParamValue("Size"));
        assertEquals(ColorRGBA.Blue, geometry.getMaterial().getParamValue("Color"));

        write("test.j3md", "nonsense");
        waitWithoutReload();
        assertTrue(render(geometry).contains("EXTRA_ON"));
    }

    @Test
    public void testShaderAndImportedFile() throws Exception {
        Geometry geometry = addGeometry(new Material(assetManager, "test.j3md"));
        assertTrue(render(geometry).contains("first(){}"));

        write("lib.glsllib", "void first(){ second; }");
        waitForReload("test.frag");
        assertTrue(render(geometry).contains("second"));

        // The working shader stays in use, also for defines that are new
        write("lib.glsllib", "void first(){ error; }");
        waitWithoutReload();
        assertTrue(render(geometry).contains("second"));
        geometry.getMaterial().setTexture("Map", assetManager.loadTexture("a.tga"));
        String source = render(geometry);
        assertTrue(source.contains("HAS_MAP"));
        assertTrue(source.contains("second"));

        write("test.frag", "#import \"missing.glsllib\"\nvoid main(){ third; }");
        waitWithoutReload();
        write("lib.glsllib", "void first(){}");
        write("test.frag", "#import \"lib.glsllib\"\nvoid main(){ third; }");
        waitForReload("test.frag");
        source = render(geometry);
        assertTrue(source.contains("third"));
        assertFalse(source.contains("error"));
        assertFalse(source.contains("second"));
    }

    /**
     * An error can be fixed in another file than the one that was changed first.
     */
    @Test
    public void testChangeThatNeedsTwoFiles() throws Exception {
        write("test.frag", "void main(){ one; }");
        Geometry geometry = addGeometry(new Material(assetManager, "test.j3md"));
        render(geometry);

        // Rejected by the renderer below, until the vertex shader has it too
        write("test.frag", "void main(){ varying1; }");
        waitWithoutReload();
        assertTrue(render(geometry).contains("one"));
        write("test.vert", "void main(){ varying1; }");
        waitForReload("test.frag");
        assertFalse(render(geometry).contains("one"));
    }

    @Test
    public void testDefaultsOverSeveralVersions() throws Exception {
        Material material = assetManager.loadMaterial("test.j3m");
        Geometry geometry = addGeometry(material);
        write("test.j3md", DEF.replace("EXTRA", "").replace("1.0", "2.0"));
        waitForReload("test.j3md");
        write("test.j3md", DEF.replace("EXTRA", "").replace("1.0", "3.0"));
        waitForReload("test.j3md");
        render(geometry);
        assertEquals(3f, (Float) material.getParamValue("Size"));

        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Size : 4\n  }\n}");
        waitForReload("test.j3m");
        assertEquals(4f, (Float) material.getParamValue("Size"));
        assertEquals(4f, (Float) assetManager.loadMaterial("test.j3m").getParamValue("Size"));
    }

    @Test
    public void testRemovedDefault() throws Exception {
        String withExtra = DEF.replace("HAS_MAP : Map", "EXTRA_ON : Extra\n HAS_MAP : Map");
        write("test.j3md", withExtra.replace("EXTRA }", "Boolean Extra : true\n }"));
        Geometry geometry = addGeometry(new Material(assetManager, "test.j3md"));
        assertTrue(render(geometry).contains("EXTRA_ON"));
        write("test.j3md", withExtra.replace("EXTRA }", "Boolean Extra\n }"));
        waitForReload("test.j3md");
        assertFalse(render(geometry).contains("EXTRA_ON"));
    }

    /**
     * An error in a part of the shader that was not in use before.
     */
    @Test
    public void testErrorInNewlyEnabledPart() throws Exception {
        Geometry geometry = addGeometry(assetManager.loadMaterial("test.j3m"));
        render(geometry);
        write("test.j3md", DEF.replace("EXTRA", "Boolean Extra : true\n")
                .replace("HAS_MAP : Map", "error : Extra\n HAS_MAP : Map"));
        waitWithoutReload();
        assertFalse(render(geometry).contains("error"));

        write("test.j3md", DEF.replace("EXTRA", "Boolean Extra\n")
                .replace("HAS_MAP : Map", "error : Extra\n HAS_MAP : Map"));
        waitForReload("test.j3md");
        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Extra : true\n  }\n}");
        waitWithoutReload();
        assertFalse(render(geometry).contains("error"));
    }

    @Test
    public void testFileThatIsCreatedLater() throws Exception {
        // The placeholder that is used for missing textures
        new File(folder.toFile(), "Common/Textures").mkdirs();
        writeImage("Common/Textures/MissingTexture.png", 1, 1);
        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Map : new.tga\n  }\n}");
        Material material = assetManager.loadMaterial("test.j3m");
        assertEquals(1, ((Texture) material.getParamValue("Map")).getImage().getWidth());
        writeImage("new.tga", 3, 1);
        waitForReload("test.j3m");
        assertEquals(3, ((Texture) material.getParamValue("Map")).getImage().getWidth());
    }

    @Test
    public void testMaterialInModelThatIsNotInTheScene() throws Exception {
        writeModel(1f, "a");
        Node model = (Node) assetManager.loadModel("model.j3o");
        write("test.j3m", "Material M : test.j3md {\n  MaterialParameters {\n    Color : 0 1 0 1\n  }\n}");
        waitForReload("test.j3m");
        assertEquals(ColorRGBA.Green, ((Geometry) model.getChild("a")).getMaterial().getParamValue("Color"));
    }

    private void writeAnimatedModel(float speed, String... parts) throws IOException {
        Node model = new Node("model");
        for (String part : parts) {
            Geometry geometry = new Geometry(part, new Box(1f, 1f, 1f));
            geometry.setMaterial(assetManager.loadMaterial("test.j3m"));
            model.attachChild(geometry);
        }
        Joint joint = new Joint("hand");
        Armature armature = new Armature(new Joint[]{joint});
        armature.saveBindPose();
        armature.saveInitialPose();
        SkinningControl skinning = new SkinningControl(armature);
        AnimComposer composer = new AnimComposer();
        AnimClip clip = new AnimClip("walk");
        clip.setTracks(new AnimTrack[]{new TransformTrack(joint, new float[]{0f, speed},
            new Vector3f[]{new Vector3f(), new Vector3f(1f, 0f, 0f)}, null, null)});
        composer.addAnimClip(clip);
        model.addControl(composer);
        model.addControl(skinning);
        model.setUserData("version", (int) speed);
        model.addLight(new AmbientLight(ColorRGBA.White.mult(speed)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(model, out);
        write("model.j3o", out.toByteArray());
    }

    @Test
    public void testAnimatedModel() throws Exception {
        writeAnimatedModel(10f, "a", "b");
        Node model = (Node) assetManager.loadModel("model.j3o");
        rootNode.attachChild(model);
        ((Geometry) model.getChild("a")).getMaterial().setColor("Color", ColorRGBA.Blue);
        AnimComposer composer = model.getControl(AnimComposer.class);
        composer.makeLayer("own", null);
        composer.setCurrentAction("walk", "own", false);
        composer.setTime("own", 2.0);
        Spatial sword = new Node("sword");
        model.getControl(SkinningControl.class).getAttachmentsNode("hand").attachChild(sword);
        Spatial own = new Node("own");
        model.attachChild(own);
        Control ownControl = new BillboardControl();
        model.addControl(ownControl);

        writeAnimatedModel(20f, "a", "c");
        waitForReload("model.j3o");
        AnimComposer newComposer = model.getControl(AnimComposer.class);
        assertNotSame(composer, newComposer);
        assertEquals(20.0, newComposer.getAnimClip("walk").getLength(), 0.001);
        assertEquals(2.0, newComposer.getTime("own"), 0.001);
        assertFalse(newComposer.getLayer("own").isLooping());
        assertEquals(3, model.getNumControls());
        assertSame(ownControl, model.getControl(BillboardControl.class));
        assertSame(model, newComposer.getSpatial());
        assertSame(own, model.getChild("own"));
        assertSame(sword, model.getChild("sword"));
        SkinningControl skinning = model.getControl(SkinningControl.class);
        assertSame(skinning.getAttachmentsNode("hand"), sword.getParent());
        assertNotNull(model.getChild("c"));
        assertNull(model.getChild("b"));
        assertEquals(ColorRGBA.Blue, ((Geometry) model.getChild("a")).getMaterial().getParamValue("Color"));
        assertEquals(20, (Integer) model.getUserData("version"));
        assertEquals(1, model.getLocalLightList().size());
        assertEquals(20f, model.getLocalLightList().get(0).getColor().r);
        rootNode.updateLogicalState(0.1f);
        rootNode.updateGeometricState();

        Node second = (Node) assetManager.loadModel("model.j3o");
        assertEquals(2, second.getQuantity());
        assertEquals(2, second.getNumControls());
    }

    private void writeModel(float size, String... parts) throws IOException {
        Node model = new Node("model");
        for (String part : parts) {
            Geometry geometry = new Geometry(part, new Box(size, size, size));
            geometry.setMaterial(assetManager.loadMaterial("test.j3m"));
            model.attachChild(geometry);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(model, out);
        write("model.j3o", out.toByteArray());
    }

    @Test
    public void testModelKeepsChangesOfApplication() throws Exception {
        writeModel(1f, "a", "b", "c");
        Node model = (Node) assetManager.loadModel("model.j3o");
        Node copy = (Node) model.clone();
        rootNode.attachChild(copy);
        model.setLocalTranslation(1f, 2f, 3f);
        model.getChild("a").setLocalScale(5f);
        Spatial own = new Node("own");
        model.attachChild(own);
        model.detachChildNamed("c");
        Geometry a = (Geometry) model.getChild("a");

        writeModel(2f, "a", "c", "d");
        waitForReload("model.j3o");
        assertSame(a, model.getChild("a"));
        assertEquals(2f, ((Box) a.getMesh()).getXExtent());
        assertEquals(5f, a.getLocalScale().x);
        assertEquals(3f, model.getLocalTranslation().z);
        assertNull(model.getChild("b"));
        assertNull(model.getChild("c"));
        assertNotNull(model.getChild("d"));
        assertSame(own, model.getChild("own"));
        assertEquals(3, copy.getQuantity());
        assertEquals(3, ((Node) assetManager.loadModel("model.j3o")).getQuantity());
        assertNotSame(copy.getChild("d"), model.getChild("d"));
    }

    @Test
    public void testOffByDefault() {
        assertFalse(new DesktopAssetManager().isHotReload());
        assertTrue(assetManager.isHotReload());
        assetManager.setHotReload(false);
        assertFalse(assetManager.isHotReload());
    }
}
