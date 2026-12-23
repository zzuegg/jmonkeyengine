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
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.Impostor;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.ValueElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Grows plants without a window. */
class PlantsTest {

    @TempDir
    private Path folder;
    private AssetManager assetManager;
    private SceneDocument document;
    private TerrainGround ground;

    @BeforeEach
    void makeScene() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        TerrainQuad terrain = TerrainShaper.create("Terrain", 64, 1, TerrainShaper.Ground.HILLS,
                TerrainLayers.create(assetManager, 64, 64), 5);
        Node root = new Node("scene");
        root.attachChild(terrain);
        root.updateGeometricState();
        document = new SceneDocument();
        document.open(root, null, List.of(), null);
        document.update();
        ground = document.getTerrains().get(0);
    }

    private Vegetation addGrass() {
        assertTrue(Plants.add(ground, Plants.createGrass(assetManager, "Grass"), document, assetManager));
        document.update();
        return document.getPlants().get(0);
    }

    /** Lets everything grow around the middle. */
    private void grow() throws InterruptedException {
        Camera camera = new Camera(64, 64);
        camera.setLocation(new Vector3f(0, 5, 0));
        for (int i = 0; i < 500; i++) {
            document.updatePlants(camera, 0.02f, false);
            document.updateGeometry();
            if (document.getPlants().get(0).isFullyLoaded()) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("The plants do not grow");
    }

    @Test
    void grassIsSaved() throws Exception {
        Vegetation plants = addGrass();
        Plants.moveToLayer(plants, plants.getTypes().get(0), 1, document);
        grow();
        // What has grown is not a part of the scene.
        document.update();
        assertEquals(1, document.getPlants().size());
        SceneFiles files = new SceneFiles(assetManager);
        files.save(document.getRoot(), folder.resolve("Grass.j3o"), List.of());
        Node read = (Node) files.open("Grass.j3o").scene;
        assertNull(SceneComparison.compare(document.getRoot(), read));
        Vegetation same = (Vegetation) read.getChild("Plants");
        assertSame(read.getChild("Terrain"), same.getTerrain());
        VegetationType grass = same.getTypes().get(0);
        assertEquals(1, Plants.getLayer(grass, (TerrainQuad) same.getTerrain()));
        assertTrue(Plants.isGrass(grass));
        grass.setDensity(3);
        assertFalse(SceneComparison.compare(document.getRoot(), read) == null);
    }

    @Test
    void everythingCanBeUndone() throws Exception {
        Node before = (Node) document.getRoot().deepClone();
        Vegetation plants = addGrass();
        Spatial one = document.getRoot().deepClone();
        VegetationType grass = plants.getTypes().get(0);
        VegetationType second = Plants.createGrass(assetManager, "Grass 2");
        Plants.add(ground, second, document, assetManager);
        assertEquals(List.of(grass, second), plants.getTypes());
        Plants.moveToLayer(plants, grass, 0, document);
        assertEquals(0, Plants.getLayer(grass, ground.getTerrain()));
        Plants.remove(plants, grass, document);
        assertEquals(List.of(second), plants.getTypes());
        document.getHistory().undo();
        assertEquals(List.of(grass, second), plants.getTypes());
        document.getHistory().undo();
        assertEquals(Plants.EVERYWHERE, Plants.getLayer(grass, ground.getTerrain()));
        document.getHistory().undo();
        assertNull(SceneComparison.compare(one, document.getRoot()));
        Plants.remove(plants, grass, document);
        document.update();
        assertTrue(document.getPlants().isEmpty());
        document.getHistory().undo();
        assertNull(SceneComparison.compare(one, document.getRoot()));
        document.getHistory().undo();
        assertNull(SceneComparison.compare(before, document.getRoot()));
    }

    @Test
    void plantsGoWithTheirTerrain() {
        Vegetation plants = addGrass();
        SceneCommands commands = new SceneCommands(document, assetManager);
        // The plants first, so that their terrain has no copy yet.
        document.getSelection().set(List.of(plants, ground.getTerrain()));
        commands.copy();
        commands.duplicate();
        document.update();
        assertEquals(2, document.getPlants().size());
        Vegetation copy = document.getPlants().get(1);
        assertSame(document.getTerrains().get(1).getTerrain(), copy.getTerrain());
        document.getHistory().undo();
        document.update();

        document.getSelection().set(ground.getTerrain());
        commands.delete();
        document.update();
        assertTrue(document.getPlants().isEmpty());
        document.getHistory().undo();
        document.update();
        assertSame(plants, document.getPlants().get(0));

        // Alone, they have nothing to grow on in another scene.
        document.getSelection().set(plants);
        commands.copy();
        document.open(new Node("other"), null, List.of(), null);
        document.update();
        assertTrue(commands.paste());
        document.update();
        assertTrue(document.getPlants().isEmpty());
        assertEquals(0, ((Node) document.getRoot()).getQuantity());
    }

    @Test
    void modelsAreLinks() throws Exception {
        SceneFiles files = new SceneFiles(assetManager);
        Node tree = new Node("tree");
        Geometry box = new Geometry("Box", new Box(1, 1, 1));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md"));
        tree.attachChild(box);
        files.save(tree, folder.resolve("Tree.j3o"), List.of());
        ModelKey key = new ModelKey("Tree.j3o");
        AssetLinkNode link = new AssetLinkNode("Tree", key);
        link.attachLinkedChild(files.openLinked(key), key);
        Plants.add(ground, Plants.create(link, "Tree"), document, assetManager);
        document.update();
        grow();
        files.save(document.getRoot(), folder.resolve("Wood.j3o"), List.of());
        Node read = (Node) files.open("Wood.j3o").scene;
        AssetLinkNode same = (AssetLinkNode) ((Vegetation) read.getChild("Plants")).getTypes().get(0).getModel(0);
        assertEquals("Tree.j3o", same.getAssetLoaderKeys().get(0).getName());
        assertEquals(1, same.getQuantity());

        // Without its file there is nothing to see, but no crash either.
        Files.delete(folder.resolve("Tree.j3o"));
        AssetManager fresh = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        fresh.registerLocator(folder.toString(), FileLocator.class);
        SceneFiles.Loaded opened = new SceneFiles(fresh).open("Wood.j3o");
        assertFalse(opened.losses.isEmpty());
        document.open(opened.scene, null, List.of(), null);
        document.update();
        grow();
    }

    @Test
    void distancesAndGrassComeBack() {
        VegetationType grass = Plants.createGrass(assetManager, "Grass");
        float[] before = Plants.getDistances(grass);
        Plants.setDistances(grass, new float[] {7, 30, 0});
        assertEquals(30, Plants.getDistance(grass));
        assertTrue(Plants.isGrass(grass));
        Plants.setDistances(grass, before);
        assertEquals(90, Plants.getDistance(grass));
        Plants.setGrass(grass, assetManager, 1, ColorRGBA.Yellow, 90);
        assertEquals(1, Plants.getGrassHeight(grass));
        assertEquals(ColorRGBA.Yellow, Plants.getGrassColor(grass));
        assertEquals(before[0], grass.getDistance(0));
    }

    @Test
    void linksOfPlantsAreFound() throws Exception {
        AssetLinkNode link = new AssetLinkNode("Tree", new ModelKey("Tree.j3o"));
        addGrass();
        assertFalse(SceneFiles.hasLink(document.getRoot(), "Tree.j3o"));
        Plants.add(ground, Plants.create(link, "Tree"), document, assetManager);
        assertTrue(SceneFiles.hasLink(document.getRoot(), "Tree.j3o"));
    }

    @Test
    void plantsWithoutModelStay() {
        Vegetation plants = addGrass();
        VegetationType grass = plants.getTypes().get(0);
        VegetationType gone = new VegetationType("Gone");
        plants.setTypes(List.of(grass, gone));
        VegetationType third = Plants.createGrass(assetManager, "Grass 2");
        Plants.add(ground, third, document, assetManager);
        assertEquals(List.of(grass, gone, third), plants.getTypes());
        Plants.remove(plants, grass, document);
        assertEquals(List.of(gone, third), plants.getTypes());
        document.getHistory().undo();
        assertEquals(List.of(grass, gone, third), plants.getTypes());
    }

    @Test
    void modelsThatCanNotBePlantsAreRefused() throws Exception {
        VegetationType bad = Plants.create(new Geometry("Bare", new Box(1, 1, 1)), "Bare");
        assertThrows(RuntimeException.class, () -> Plants.check(bad, assetManager));
        Plants.check(Plants.createGrass(assetManager, "Grass"), assetManager);

        // A game can have saved one all the same. Everything else must go on.
        Vegetation plants = addGrass();
        VegetationType grass = plants.getTypes().get(0);
        plants.setTypes(List.of(bad));
        Camera camera = new Camera(64, 64);
        assertNotNull(document.updatePlants(camera, 0.02f, false));
        assertNull(document.updatePlants(camera, 0.02f, false));
        plants.setTypes(List.of(grass));
        grow();
    }

    @Test
    void flatPicturesCanBeUndone() throws Exception {
        Geometry box = new Geometry("Box", new Box(1, 1, 1));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md"));
        VegetationType tree = Plants.create(box, "Tree");
        Plants.add(ground, tree, document, assetManager);
        document.update();
        Vegetation plants = document.getPlants().get(0);
        // Without a graphics card, there is nothing to take a real one with.
        Constructor<Impostor> constructor = Impostor.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Impostor pictures = constructor.newInstance();
        float[] before = Plants.getDistances(tree);
        Plants.addPictures(plants, tree, pictures, document);
        assertSame(pictures, tree.getImpostor());
        assertEquals(60, Plants.getModelDistance(tree));
        assertEquals(600, Plants.getDistance(tree));
        Plants.removePictures(plants, tree, document);
        assertNull(tree.getImpostor());
        assertEquals(150, Plants.getDistance(tree), 0.001f);
        document.getHistory().undo();
        assertEquals(600, Plants.getDistance(tree));
        document.getHistory().undo();
        assertNull(tree.getImpostor());
        assertArrayEquals(before, Plants.getDistances(tree));
    }

    @Test
    void distancesAreUndoneTogether() throws Exception {
        VegetationType tree = Plants.create(box(), "Tree");
        Plants.add(ground, tree, document, assetManager);
        Constructor<Impostor> constructor = Impostor.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        document.update();
        Plants.addPictures(document.getPlants().get(0), tree, constructor.newInstance(), document);
        UiRoot root = new UiRoot(new UiContext(assetManager), 800, 1600);
        PlantPanel panel = new PlantPanel(document, new AssetLibrary(assetManager, null, folder),
                new RenderManager(new NullRenderer()), name -> null, message -> { });
        root.add(panel.getPanel());
        // The same number appears again, while the other distance is not the same any more.
        String[] rows = {"Models up to", "Seen from", "Models up to", "Seen from"};
        double[] values = {80, 1200, 60, 600};
        List<float[]> states = new ArrayList<>(List.of(Plants.getDistances(tree)));
        for (int i = 0; i < rows.length; i++) {
            panel.update();
            root.update(0.02f);
            type(find(panel.getPanel(), rows[i]), values[i]);
            states.add(Plants.getDistances(tree));
        }
        assertArrayEquals(new float[] {60, 1200}, states.get(3), 0.001f);
        // The rows are made again when something else was shown.
        panel.getPanel().removeFromParent();
        for (int i = rows.length - 1; i >= 0; i--) {
            document.getHistory().undo();
            assertArrayEquals(states.get(i), Plants.getDistances(tree));
        }
        for (int i = 1; i <= rows.length; i++) {
            document.getHistory().redo();
            assertArrayEquals(states.get(i), Plants.getDistances(tree));
        }
    }

    @Test
    void wrongDistancesKeepTheModels() {
        VegetationType tree = new VegetationType("Tree");
        tree.addModel(box(), 20);
        tree.addModel(box(), 50);
        for (float[] wrong : new float[][] {{0, 50, 0}, {50, 50, 0}, {20, Float.NaN, 0}}) {
            Plants.setDistances(tree, wrong);
            assertArrayEquals(new float[] {20, 50, 0}, Plants.getDistances(tree));
        }
    }

    private Geometry box() {
        Geometry box = new Geometry("Box", new Box(1, 1, 1));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md"));
        return box;
    }

    /** Finds the number behind a name. */
    private static NumberField find(UiElement in, String name) {
        List<UiElement> elements = in.getElements();
        for (int i = 0; i < elements.size(); i++) {
            UiElement element = elements.get(i);
            if (i > 0 && element instanceof NumberField && elements.get(i - 1) instanceof Label
                    && ((Label) elements.get(i - 1)).getText().equals(name)) {
                return (NumberField) element;
            }
            NumberField found = find(element, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static void type(NumberField field, double value) throws Exception {
        Method edit = ValueElement.class.getDeclaredMethod("edit", Object.class);
        edit.setAccessible(true);
        edit.invoke(field, value);
        Method finish = ValueElement.class.getDeclaredMethod("finishEdit");
        finish.setAccessible(true);
        finish.invoke(field);
    }
}
