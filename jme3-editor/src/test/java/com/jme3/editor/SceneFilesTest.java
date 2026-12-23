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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.decal.Decal;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.collision.CollisionResults;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ColorGrading;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.geomipmap.TerrainQuad;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that opening and saving never damages a scene. */
public class SceneFilesTest {

    /** One for the whole class, because the engine keeps each one until its thread ends. */
    private static AssetManager assetManager;

    @TempDir
    private Path folder;
    private SceneFiles files;

    @BeforeAll
    static void createAssetManager() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    }

    @BeforeEach
    void setUp() {
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        files = new SceneFiles(assetManager);
    }

    @AfterEach
    void tearDown() {
        assetManager.unregisterLocator(folder.toString(), FileLocator.class);
        assetManager.clearCache();
    }

    private static Material material() {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", ColorRGBA.Orange);
        return material;
    }

    private static Node scene() {
        Node scene = new Node("Scene");
        Geometry box = new Geometry("Box", new Box(1, 2, 3));
        box.setMaterial(material());
        box.setLocalTranslation(1, 2, 3);
        box.setUserData("points", 7);
        scene.attachChild(box);
        scene.addLight(new DirectionalLight(new Vector3f(1, -2, 1), ColorRGBA.White));
        return scene;
    }

    private void expectUnchanged(String name) throws Exception {
        SceneFiles.Loaded first = files.open(name);
        assertEquals(List.of(), first.losses);
        files.save(first.scene, folder.resolve("copy.j3o"), List.of());
        Spatial copy = files.open("copy.j3o").scene;
        // The first one again, because saving could also have changed the scene itself.
        assertNull(SceneComparison.compare(files.open(name).scene, copy));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Models/Teapot/Teapot.j3o", "Models/Oto/Oto.j3o", "Models/Oto/OtoOldAnim.j3o",
        "Models/Ferrari/Car.j3o", "Models/Ninja/Ninja.j3o", "Models/Jaime/Jaime.j3o", "Models/Sinbad/Sinbad.j3o",
        "Models/gltf/duck/Duck.gltf", "Models/gltf/box/box.gltf", "Models/Terrain/Terrain.mesh.xml",
        "Models/Boat/boat.j3o", "Models/HoverTank/Tank2.j3o"})
    void aModelIsTheSameAfterOpeningAndSaving(String name) throws Exception {
        expectUnchanged(name);
    }

    @Test
    void ownScenesKeepLightsMaterialFilesAndUserData() throws Exception {
        Node scene = scene();
        Geometry linked = new Geometry("Linked", new Box(1, 1, 1));
        linked.setMaterial(assetManager.loadMaterial("Textures/Terrain/BrickWall/BrickWall.j3m"));
        scene.attachChild(linked);
        scene.attachChild(new AssetLinkNode("Link", new ModelKey("Models/Teapot/Teapot.j3o")));
        SpotLight spot = new SpotLight(new Vector3f(0, 5, 0), new Vector3f(0, -1, 0));
        scene.addLight(spot);
        AreaLight area = new AreaLight();
        area.setPosition(new Vector3f(1, 2, 3));
        scene.addLight(area);
        files.save(scene, folder.resolve("scene.j3o"), List.of());

        Node read = (Node) files.open("scene.j3o").scene;
        assertNull(SceneComparison.compare(scene, read));
        assertEquals(3, read.getLocalLightList().size());
        assertEquals(Integer.valueOf(7), read.getChild("Box").getUserData("points"));
        assertEquals("Textures/Terrain/BrickWall/BrickWall.j3m",
                ((Geometry) read.getChild("Linked")).getMaterial().getKey().getName());
        assertEquals(1, ((Node) read.getChild("Link")).getQuantity());
        expectUnchanged("scene.j3o");
    }

    @Test
    void extrasOfGltfFilesAreKept() throws Exception {
        Files.writeString(folder.resolve("level.gltf"), "{\"asset\":{\"version\":\"2.0\"},\"scene\":0,"
                + "\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"name\":\"Start\",\"extras\":"
                + "{\"kind\":\"spawn\",\"height\":2.5}}]}");
        Spatial level = files.open("level.gltf").scene;
        Path file = folder.resolve("level.j3o");
        files.save(level, file, List.of());
        Spatial start = ((Node) files.open("level.j3o").scene).getChild("Start");
        assertEquals("spawn", start.getUserData("kind"));
        assertEquals(2.5, ((Number) start.getUserData("height")).doubleValue());
    }

    @Test
    void linksStayLinksAndAreFound() throws Exception {
        files.save(new Node("Part"), folder.resolve("part.j3o"), List.of());
        Node scene = new Node("Scene");
        scene.attachChild(link("part.j3o"));
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        Spatial read = files.open("scene.j3o").scene;
        assertEquals("Part", ((Node) ((Node) read).getChild("Link")).getChild(0).getName());
        assertTrue(SceneFiles.hasLink(read, "part.j3o"));
        assertFalse(SceneFiles.hasLink(read, "scene.j3o"));
    }

    @Test
    void aLinkedModelMayMissFilesThatItsLoaderDoesNotNeed() throws Exception {
        Files.writeString(folder.resolve("chair.obj"), "mtllib chair.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");
        Node scene = new Node("Scene");
        scene.attachChild(link("chair.obj"));
        Path file = folder.resolve("scene.j3o");
        files.save(scene, file, List.of());
        SceneFiles.Loaded again = files.open("scene.j3o");
        assertEquals(List.of(), again.losses);
        files.save(again.scene, file, List.of());
    }

    @Test
    void aMissingLinkedFileIsNamed() throws Exception {
        files.save(new Node("Part"), folder.resolve("part.j3o"), List.of());
        Node scene = new Node("Scene");
        scene.attachChild(link("part.j3o"));
        Files.delete(folder.resolve("part.j3o"));
        assetManager.clearCache();
        SceneFiles.SceneFileException ex = assertThrows(SceneFiles.SceneFileException.class,
                () -> files.save(scene, folder.resolve("scene.j3o"), List.of()));
        assertTrue(ex.getMessage().contains("part.j3o"), ex.getMessage());
    }

    private AssetLinkNode link(String name) throws Exception {
        ModelKey key = new ModelKey(name);
        AssetLinkNode link = new AssetLinkNode("Link", key);
        link.attachLinkedChild(files.openLinked(key), key);
        return link;
    }

    @Test
    void theCopyForPlayingSharesNothing() throws Exception {
        Geometry box = new Geometry("Box", new Box(1, 1, 1));
        box.setMaterial(material());
        files.save(box, folder.resolve("part.j3o"), List.of());
        Node scene = new Node("Scene");
        scene.attachChild(link("part.j3o"));
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        Spatial opened = files.open("scene.j3o").scene;
        Geometry one = (Geometry) ((Node) opened).getChild("Box");
        Geometry other = (Geometry) ((Node) files.duplicate(opened)).getChild("Box");
        assertNotSame(one.getMesh(), other.getMesh());
        assertNotSame(one.getMaterial(), other.getMaterial());
        assertNull(SceneComparison.compare(one, other));
    }

    @Test
    void lightingIsSavedWithTheScene() throws Exception {
        Node scene = new Node("Scene");
        DirectionalLight sun = new DirectionalLight(new Vector3f(1, -1, 0).normalizeLocal());
        scene.addLight(sun);
        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
        ColorGrading grading = new ColorGrading();
        grading.setSaturation(0.2f);
        graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
        scene.setUserData(SceneDocument.LIGHTING, graph);
        files.save(scene, folder.resolve("Lit.j3o"), List.of());

        // This is how the readme tells games to use it.
        Spatial loaded = assetManager.loadModel("Lit.j3o");
        FrameGraph own = loaded.getUserData("FrameGraph");
        CascadedSunShadows shadows = own.getTechnique(CascadedSunShadows.class);
        for (Light light : loaded.getLocalLightList()) {
            if (light instanceof DirectionalLight
                    && ((DirectionalLight) light).getDirection().equals(shadows.getLight().getDirection())) {
                shadows.setLight((DirectionalLight) light);
            }
        }
        assertSame(loaded.getLocalLightList().get(0), shadows.getLight());
        assertTrue(own.getTechnique(RenderSlots.LIGHTING) instanceof DeferredLighting);
        assertNotNull(own.getTechnique(LampShadows.class));
        assertEquals(0.2f, own.getTechnique(ColorGrading.class).getSaturation());

        // A lost value is found.
        Spatial other = files.duplicate(scene);
        assertNull(SceneComparison.compare(scene, other));
        SceneDocument.lightingOf(other).getTechnique(ColorGrading.class).setSaturation(1);
        assertNotNull(SceneComparison.compare(scene, other));
    }

    @Test
    void clicksDoNotMakeFilesLarger() throws Exception {
        Geometry box = new Geometry("Box", new Box(1, 1, 1));
        box.setMaterial(material());
        box.updateGeometricState();
        Path file = folder.resolve("box.j3o");
        files.save(box, file, List.of());
        long before = Files.size(file);
        assertEquals(2, box.collideWith(new Ray(new Vector3f(0.3f, 9, 0.1f), new Vector3f(0, -1, 0)), new CollisionResults()));
        files.save(box, file, List.of());
        assertEquals(before, Files.size(file));
    }

    @Test
    void anAutomaticBackupLeavesTheFileAlone() throws Exception {
        Path file = folder.resolve("scene.j3o");
        files.save(new Node("Saved"), file, List.of());
        byte[] before = Files.readAllBytes(file);
        SceneFiles.autosave(new Node("Changed"), SceneFiles.autosaveOf(file));
        assertArrayEquals(before, Files.readAllBytes(file));
        assertEquals("Changed", files.openAutosave("scene.j3o", SceneFiles.autosaveOf(file)).scene.getName());
        assertEquals("Saved", files.open("scene.j3o").scene.getName());

        // Models of other formats have backups too.
        Path model = folder.resolve("level.gltf");
        Files.writeString(model, "{}");
        SceneFiles.autosave(new Node("Changed"), SceneFiles.autosaveOf(model));
        assertEquals("Changed", files.openAutosave("level.gltf", SceneFiles.autosaveOf(model)).scene.getName());
    }

    @Test
    void theFirstOfSeveralFoldersCounts() throws Exception {
        Path one = Files.createDirectories(folder.resolve("one/Models"));
        Path two = Files.createDirectories(folder.resolve("two/Models"));
        Files.writeString(one.resolve("both.txt"), "1");
        Files.writeString(two.resolve("both.txt"), "2");
        Files.writeString(two.resolve("second.txt"), "2");
        Files.writeString(two.resolve(".hidden"), "2");
        AssetFolders folders = new AssetFolders(assetManager);
        folders.set(List.of(one.getParent(), two.getParent()));
        try {
            assertEquals(List.of("both.txt", "second.txt"), folders.list("Models"));
            assertEquals(List.of("Models/"), folders.list(""));
            assertEquals(one.resolve("both.txt"), folders.fileOf("Models/both.txt"));
            assertEquals(two.resolve("second.txt"), folders.fileOf("Models/second.txt"));
            assertEquals(one.resolve("new.txt"), folders.fileOf("Models/new.txt"));
            assertEquals("Models/second.txt", folders.nameOf(two.resolve("second.txt")));
            assertNull(folders.nameOf(folder.resolve("else.txt")));
            assertEquals(one.resolve("both.txt"), folders.hiding("Models/both.txt", two.resolve("both.txt")));
            assertNull(folders.hiding("Models/both.txt", one.resolve("both.txt")));
            assertNull(folders.hiding("Models/new.txt", two.resolve("new.txt")));
        } finally {
            folders.set(List.of());
        }
    }

    @Test
    void theVersionBeforeIsKept() throws Exception {
        Path file = folder.resolve("scene.j3o");
        Node scene = scene();
        files.save(scene, file, List.of());
        byte[] first = Files.readAllBytes(file);
        assertFalse(Files.exists(SceneFiles.backupOf(file)));
        scene.getChild("Box").setLocalTranslation(9, 9, 9);
        files.save(scene, file, List.of());
        assertArrayEquals(first, Files.readAllBytes(SceneFiles.backupOf(file)));
        assertEquals(new Vector3f(9, 9, 9),
                ((Node) files.open("scene.j3o").scene).getChild("Box").getLocalTranslation());
        try (Stream<Path> all = Files.list(folder)) {
            assertEquals(2, all.count(), "Something else was left in the folder");
        }
    }

    /** Forgets its value in a file, like many controls that people write. */
    public static class Forgetful extends Node {
        private int value;

        @Override
        public void write(JmeExporter ex) throws IOException {
            super.write(ex);
            ex.getCapsule(this).write(value, "value", 0);
        }

        @Override
        public void read(JmeImporter im) throws IOException {
            super.read(im);
            value = 0;
        }
    }

    /** Can't be written at all. */
    public static class Broken extends Node {
        @Override
        public void write(JmeExporter ex) throws IOException {
            throw new IOException("no");
        }
    }

    @Test
    void aFileStaysAsItIsWhenSavingFails() throws Exception {
        Path file = folder.resolve("scene.j3o");
        files.save(scene(), file, List.of());
        byte[] before = Files.readAllBytes(file);

        Node scene = scene();
        Forgetful part = new Forgetful();
        part.value = 5;
        scene.attachChild(part);
        SceneFiles.SceneFileException ex = assertThrows(SceneFiles.SceneFileException.class,
                () -> files.save(scene, file, List.of()));
        assertTrue(ex.getMessage().contains("value"), ex.getMessage());
        assertArrayEquals(before, Files.readAllBytes(file));

        part.removeFromParent();
        scene.attachChild(new Broken());
        assertThrows(SceneFiles.SceneFileException.class, () -> files.save(scene, file, List.of()));
        assertArrayEquals(before, Files.readAllBytes(file));
        try (Stream<Path> all = Files.list(folder)) {
            assertEquals(1, all.count(), "Something was left in the folder");
        }
    }

    @Test
    void aSceneWithUnknownClassesIsNotOpened() throws Exception {
        Node scene = scene();
        scene.attachChild(new Forgetful());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(scene, out);
        // A class of a game that the editor does not have, with a name of the same length.
        String text = new String(out.toByteArray(), StandardCharsets.ISO_8859_1).replace("Forgetful", "Forgotten");
        Files.write(folder.resolve("game.j3o"), text.getBytes(StandardCharsets.ISO_8859_1));
        SceneFiles.SceneFileException ex = assertThrows(SceneFiles.SceneFileException.class,
                () -> files.open("game.j3o"));
        assertEquals(1, ex.missingClasses.size());
        assertTrue(ex.missingClasses.get(0).contains("Forgotten"), ex.missingClasses.toString());
    }

    @Test
    void damagedAndMissingFilesAreReported() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(scene(), out);
        byte[] half = Arrays.copyOf(out.toByteArray(), out.size() / 2);
        Files.write(folder.resolve("half.j3o"), half);
        expectReported("half.j3o");
        Files.write(folder.resolve("empty.j3o"), new byte[0]);
        assertThrows(SceneFiles.SceneFileException.class, () -> files.open("empty.j3o"));
        assertThrows(SceneFiles.SceneFileException.class, () -> files.open("nothing.j3o"));
    }

    @Test
    void lossesOfMissingAssetsAreReported() throws Exception {
        Files.write(folder.resolve("own.j3m"), ("Material Own : Common/MatDefs/Misc/Unshaded.j3md {\n"
                + "  MaterialParameters {\n    Color : 1 0 0 1\n  }\n}\n").getBytes(StandardCharsets.UTF_8));
        Node scene = scene();
        ((Geometry) scene.getChild("Box")).setMaterial(assetManager.loadMaterial("own.j3m"));
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        assertEquals(List.of(), files.open("scene.j3o").losses);
        Files.delete(folder.resolve("own.j3m"));
        expectReported("scene.j3o");
    }

    @Test
    void aMissingTextureIsReported() throws Exception {
        try (InputStream in = SceneFilesTest.class.getResourceAsStream("/Models/Ferrari/Car.jpg")) {
            Files.copy(in, folder.resolve("own.jpg"));
        }
        Node scene = scene();
        ((Geometry) scene.getChild("Box")).getMaterial().setTexture("BaseColorMap",
                assetManager.loadTexture("own.jpg"));
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        assertEquals(List.of(), files.open("scene.j3o").losses);
        Files.delete(folder.resolve("own.jpg"));
        expectReported("scene.j3o");
        // The scene keeps the name, so it can be saved when the user knows about it.
        SceneFiles.Loaded loaded = files.open("scene.j3o");
        SceneFiles.SceneFileException ex = assertThrows(SceneFiles.SceneFileException.class,
                () -> files.save(loaded.scene, folder.resolve("other.j3o"), List.of()));
        assertEquals(loaded.losses, ex.missingFiles);
        files.save(loaded.scene, folder.resolve("other.j3o"), loaded.losses);
        try (InputStream in = SceneFilesTest.class.getResourceAsStream("/Models/Ferrari/Car.jpg")) {
            Files.copy(in, folder.resolve("own.jpg"));
        }
        SceneFiles.Loaded again = files.open("other.j3o");
        assertEquals(List.of(), again.losses);
        assertNotNull(((Geometry) ((Node) again.scene).getChild("Box")).getMaterial()
                .getTextureParam("BaseColorMap"));
        Files.delete(folder.resolve("own.jpg"));
        // Nor is it saved again when the file has gone in the meantime.
        assertThrows(SceneFiles.SceneFileException.class, () -> files.save(scene, folder.resolve("scene.j3o"), List.of()));
    }

    /** What can't be read has to be told, or else it would be missing after the next save. */
    private void expectReported(String name) {
        try {
            assertFalse(files.open(name).losses.isEmpty(), "Losses were not reported");
        } catch (SceneFiles.SceneFileException ex) {
            assertNotNull(ex.getMessage());
        }
    }

    @Test
    void instancedNodesFlatTerrainsAndParticlesCanBeSaved() throws Exception {
        Node scene = scene();
        InstancedNode instanced = new InstancedNode("Many");
        Mesh mesh = new Box(1, 1, 1);
        Material material = material();
        material.setBoolean("UseInstancing", true);
        for (int i = 0; i < 3; i++) {
            Geometry part = new Geometry("Part " + i, mesh);
            part.setMaterial(material);
            part.setLocalTranslation(i, 0, 0);
            instanced.attachChild(part);
        }
        instanced.instance();
        scene.attachChild(instanced);
        TerrainQuad terrain = new TerrainQuad("Flat", 17, 33, new float[33 * 33]);
        terrain.setMaterial(material());
        scene.attachChild(terrain);
        ParticleEmitter particles = new ParticleEmitter("Smoke", ParticleMesh.Type.Point, 10);
        particles.setMaterial(assetManager.loadMaterial("Textures/Terrain/BrickWall/BrickWall.j3m"));
        // As the engine does while it draws them.
        particles.getMaterial().setFloat("Shininess", 3);
        scene.attachChild(particles);
        scene.updateGeometricState();
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        scene.attachChild(terrain.clone(false));
        files.save(scene, folder.resolve("scene.j3o"), List.of());
        expectUnchanged("scene.j3o");
        Node read = (Node) files.open("scene.j3o").scene;
        assertNotNull(read.getChild("Part 2"));
    }

    @Test
    void comparingFindsSmallDifferences() throws Exception {
        Node scene = scene();
        Node other = (Node) scene.deepClone();
        assertNull(SceneComparison.compare(scene, other));
        ((Geometry) other.getChild("Box")).getMaterial().setColor("BaseColor", new ColorRGBA(1, 0.5f, 0.02f, 1));
        String difference = SceneComparison.compare(scene, other);
        assertNotNull(difference);
        assertTrue(difference.contains("BaseColor"), difference);
        other = (Node) scene.deepClone();
        ((DirectionalLight) other.getLocalLightList().get(0)).setDirection(new Vector3f(1, -2, 1.01f));
        assertNotNull(SceneComparison.compare(scene, other));
        other = (Node) scene.deepClone();
        other.getChild("Box").setUserData("points", 8);
        assertNotNull(SceneComparison.compare(scene, other));
    }

    @Test
    void decalsKeepTheirOrderAndMaterials() throws Exception {
        Files.writeString(folder.resolve("Hole.j3m"), "Material Hole : Common/MatDefs/Decal/Decal.j3md {\n"
                + "    MaterialParameters {\n        Roughness : 0.3\n    }\n}\n");
        Material shared = new Material(assetManager, Decal.MATERIAL);
        Decal old = new Decal("Old", shared, 1, 2, 0.5f);
        Decal fresh = new Decal("Fresh", shared, 1, 1, 0.5f);
        fresh.setAtlasTile(4, 2, 5);
        Decal other = new Decal("Other", assetManager.loadMaterial("Hole.j3m"), 1, 1, 0.5f);
        Node scene = scene();
        // The one that is on top comes first.
        scene.attachChild(fresh);
        scene.attachChild(other);
        scene.attachChild(old);
        files.save(scene, folder.resolve("decals.j3o"), List.of());
        Node read = (Node) files.open("decals.j3o").scene;
        assertEquals("Hole.j3m", ((Decal) read.getChild("Other")).getMaterial().getAssetName());
        expectUnchanged("decals.j3o");
        // Which one is on top is a part of the picture.
        Node swapped = scene.clone(false);
        swapped.detachChildNamed("Old");
        swapped.attachChild(new Decal("Old", ((Decal) swapped.getChild("Fresh")).getMaterial(), 1, 2, 0.5f));
        assertNotNull(SceneComparison.compare(scene, swapped));
    }
}
