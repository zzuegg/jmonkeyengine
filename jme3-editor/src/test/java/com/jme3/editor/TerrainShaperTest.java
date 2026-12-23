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
import com.jme3.asset.plugins.FileLocator;
import com.jme3.editor.TerrainShaper.Ground;
import com.jme3.editor.TerrainShaper.Stroke;
import com.jme3.editor.TerrainShaper.Tool;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.geomipmap.TerrainPatch;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.texture.Texture;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that brushes change the right place, and that nothing gets lost. */
public class TerrainShaperTest {

    private static AssetManager assetManager;

    @TempDir
    private Path folder;

    @BeforeAll
    static void setUp() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    }

    private static TerrainQuad terrain(Ground ground, float cell) {
        TerrainQuad terrain = TerrainShaper.create("Terrain", 128, cell, ground,
                new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"), 5);
        Node scene = new Node("Scene");
        scene.attachChild(terrain);
        scene.updateGeometricState();
        return terrain;
    }

    @Test
    void hillsAreRaisedWhereTheBrushIs() {
        TerrainQuad terrain = terrain(Ground.FLAT, 0.5f);
        terrain.setLocalTranslation(10, 3, -5);
        terrain.setLocalRotation(new Quaternion().fromAngleAxis(1, Vector3f.UNIT_Y));
        terrain.getParent().updateGeometricState();
        // On the edge between four patches.
        Vector3f place = terrain.localToWorld(new Vector3f(0, 0, 32), null);
        Stroke stroke = new Stroke(TerrainGround.of(terrain), place);
        assertTrue(stroke.isEmpty());
        for (int i = 0; i < 20; i++) {
            stroke.apply(Tool.RAISE, place, 4, 1, 0.05f);
        }
        assertEquals(4, terrain.getHeight(new Vector2f(10, 11)), 0.01f);
        assertEquals(0, terrain.getHeight(new Vector2f(10, 15.5f)), 0.001f);
        assertTrue(terrain.getHeight(new Vector2f(11, 12)) > 2);
        float[] raised = terrain.getHeightMap();
        stroke.getUndo().run();
        assertArrayEquals(new float[129 * 129], terrain.getHeightMap());
        stroke.getRedo().run();
        assertArrayEquals(raised, terrain.getHeightMap());
    }

    @Test
    void brushesReachOverTheEdge() {
        TerrainQuad terrain = terrain(Ground.HILLS, 1);
        float[] before = terrain.getHeightMap();
        Vector3f corner = terrain.localToWorld(new Vector3f(-64, before[0], -64), null);
        Stroke stroke = new Stroke(TerrainGround.of(terrain), corner);
        stroke.apply(Tool.LOWER, corner, 10, 0.5f, 0.05f);
        stroke.apply(Tool.SMOOTH, corner, 10, 0.5f, 0.05f);
        assertTrue(terrain.getHeightMap()[0] < before[0]);
        stroke.getUndo().run();
        assertArrayEquals(before, terrain.getHeightMap());
        Stroke outside = new Stroke(TerrainGround.of(terrain), corner);
        outside.apply(Tool.RAISE, new Vector3f(-90, 0, -90), 10, 0.5f, 0.05f);
        assertTrue(outside.isEmpty());
    }

    @Test
    void groundGetsFlatAndSmooth() {
        TerrainQuad terrain = terrain(Ground.HILLS, 1);
        float level = terrain.getHeight(new Vector2f(5, 5));
        Vector3f place = new Vector3f(5, level, 5);
        Stroke stroke = new Stroke(TerrainGround.of(terrain), place);
        for (int i = 0; i < 100; i++) {
            stroke.apply(Tool.FLATTEN, place, 12, 1, 0.05f);
        }
        assertEquals(level, terrain.getHeight(new Vector2f(8, 5)), 0.01f);
        // The light follows.
        terrain.getParent().updateGeometricState();
        TerrainShaper.updateNormals(terrain);
        assertEquals(1, terrain.getNormal(new Vector2f(5, 5)).y, 0.001f);
    }

    @Test
    void changedTerrainsAreSaved() throws Exception {
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        TerrainQuad terrain = terrain(Ground.HILLS, 2);
        Vector3f place = new Vector3f(0, 0, 0);
        Stroke stroke = new Stroke(TerrainGround.of(terrain), place);
        stroke.apply(Tool.RAISE, place, 30, 1, 0.05f);
        terrain.getParent().updateGeometricState();
        TerrainShaper.updateNormals(terrain);
        SceneFiles files = new SceneFiles(assetManager);
        files.save(terrain.getParent(), folder.resolve("Hills.j3o"), List.of());
        assertTrue(Files.size(folder.resolve("Hills.j3o")) > 0);
        Node read = (Node) files.open("Hills.j3o").scene;
        TerrainQuad same = (TerrainQuad) read.getChild("Terrain");
        assertArrayEquals(terrain.getHeightMap(), same.getHeightMap());
        assertNull(SceneComparison.compare(terrain.getParent(), read));
        // A change that was not saved would be noticed.
        same.setHeight(new Vector2f(10, 10), 3);
        assertTrue(SceneComparison.compare(terrain.getParent(), read) != null);
    }

    @Test
    void theGroundIsFoundWhateverItsPlace() {
        for (Vector3f scale : List.of(new Vector3f(1, 1, 1), new Vector3f(-2, 0.5f, 3))) {
            TerrainQuad terrain = new TerrainQuad("Old", 33, 65, new Vector3f(2, 3, 2),
                    TerrainShaper.create("Hills", 64, 1, Ground.HILLS, null, 9).getHeightMap());
            Node scene = new Node("Scene");
            // Something of a game.
            terrain.attachChildAt(new Node("Trees"), 0);
            scene.attachChild(terrain);
            terrain.setLocalTranslation(5, 6, 7);
            terrain.setLocalRotation(new Quaternion().fromAngles(0.2f, 2, 0.1f));
            terrain.setLocalScale(scale);
            scene.updateGeometricState();
            TerrainGround ground = TerrainGround.of(terrain);
            Vector3f wanted = ground.toWorld(41, 20);
            assertEquals(0, wanted.distance(terrain.localToWorld(
                    new Vector3f(18, ground.get(41, 20) * 3, -24), null)), 1e-3f);
            Vector3f up = ground.toWorld(41, 20).subtract(terrain.localToWorld(new Vector3f(18, -500, -24), null));
            Vector3f eye = wanted.add(up.normalizeLocal().multLocal(50)).addLocal(4, 3, 2);
            Ray ray = new Ray(eye, wanted.subtract(eye).normalizeLocal());
            assertEquals(eye.distance(wanted), ground.hit(ray), 0.01f);
            assertEquals(Float.POSITIVE_INFINITY, ground.hit(new Ray(eye, ray.getDirection().negate())));
            float before = ground.get(41, 20);
            Stroke stroke = new Stroke(ground, wanted);
            stroke.apply(Tool.RAISE, wanted, 6, 1, 0.05f);
            assertEquals(6 * 0.05f / (3 * scale.y), ground.get(41, 20) - before, 1e-3f);
        }
    }

    @Test
    void copiesHaveTheirOwnGround() {
        TerrainQuad terrain = terrain(Ground.FLAT, 1);
        SceneDocument document = new SceneDocument();
        document.open(terrain.getParent(), null, List.of(), null);
        document.getSelection().set(terrain);
        new SceneCommands(document, assetManager).duplicate();
        TerrainQuad copy = (TerrainQuad) document.getSelection().getLast();
        Stroke stroke = new Stroke(TerrainGround.of(copy), new Vector3f());
        stroke.apply(Tool.RAISE, new Vector3f(), 10, 1, 0.05f);
        assertTrue(copy.getHeightMap()[64 * 129 + 64] > 0);
        assertArrayEquals(new float[129 * 129], terrain.getHeightMap());
    }

    @Test
    void holesInTheNumbersDoNotGrow() {
        TerrainQuad terrain = terrain(Ground.FLAT, 1);
        terrain.setHeight(new Vector2f(3, 3), Float.NaN);
        Stroke stroke = new Stroke(TerrainGround.of(terrain), new Vector3f());
        for (int i = 0; i < 5; i++) {
            stroke.apply(Tool.SMOOTH, new Vector3f(), 10, 1, 0.05f);
        }
        int holes = 0;
        for (float height : terrain.getHeightMap()) {
            holes += Float.isNaN(height) ? 1 : 0;
        }
        assertEquals(1, holes);
    }

    private static int weight(TerrainQuad terrain, int layer, float x, float z) {
        Texture weights = terrain.getMaterial().getParamValue("AlphaMap");
        Vector2f uv = new Vector2f();
        // As the shader does it: with the texture coordinates of the ground.
        for (TerrainPatch patch : TerrainGround.of(terrain).getPatches()) {
            FloatBuffer places = patch.getMesh().getFloatBuffer(VertexBuffer.Type.Position);
            for (int i = 0; i < patch.getMesh().getVertexCount(); i++) {
                Vector3f at = patch.localToWorld(new Vector3f(places.get(i * 3), 0, places.get(i * 3 + 2)), null);
                if (Math.abs(at.x - x) < 0.01f && Math.abs(at.z - z) < 0.01f) {
                    FloatBuffer uvs = patch.getMesh().getFloatBuffer(VertexBuffer.Type.TexCoord);
                    uv.set(uvs.get(i * 2), uvs.get(i * 2 + 1));
                }
            }
        }
        int size = weights.getImage().getWidth();
        int pixel = Math.min(size - 1, (int) (uv.y * size)) * size + Math.min(size - 1, (int) (uv.x * size));
        return weights.getImage().getData(0).get(pixel * 4 + layer) & 255;
    }

    private static TerrainQuad painted() {
        TerrainQuad terrain = terrain(Ground.FLAT, 1);
        terrain.setMaterial(TerrainLayers.create(assetManager, 128, 128));
        TerrainLayers.Stroke stroke = new TerrainLayers.Stroke(TerrainGround.of(terrain), 1);
        for (int i = 0; i < 40; i++) {
            stroke.apply(Tool.PAINT, new Vector3f(30, 0, -20), 8, 1, 0.05f);
        }
        return terrain;
    }

    @Test
    void layersArePaintedWhereTheBrushIs() {
        TerrainQuad terrain = painted();
        assertEquals(255, weight(terrain, 1, 30, -20));
        assertEquals(0, weight(terrain, 1, 30, -29));
        assertEquals(0, weight(terrain, 1, 30, 20));
        assertEquals(0, weight(terrain, 1, -20, 30));
        assertEquals(255, weight(terrain, 0, 30, -20));
        byte[] before = bytes(terrain);
        // The third layer is above, so painting the second one again takes it away.
        TerrainLayers.Stroke third = new TerrainLayers.Stroke(TerrainGround.of(terrain), 2);
        third.apply(Tool.PAINT, new Vector3f(30, 0, -20), 8, 1, 0.05f);
        assertTrue(weight(terrain, 2, 30, -20) > 50);
        byte[] after = bytes(terrain);
        third.getUndo().run();
        assertArrayEquals(before, bytes(terrain));
        third.getRedo().run();
        assertArrayEquals(after, bytes(terrain));
        TerrainLayers.Stroke second = new TerrainLayers.Stroke(TerrainGround.of(terrain), 1);
        for (int i = 0; i < 40; i++) {
            second.apply(Tool.PAINT, new Vector3f(30, 0, -20), 8, 1, 0.05f);
        }
        assertEquals(0, weight(terrain, 2, 30, -20));
        for (int i = 0; i < 40; i++) {
            second.apply(Tool.ERASE, new Vector3f(30, 0, -20), 8, 1, 0.05f);
        }
        assertEquals(0, weight(terrain, 1, 30, -20));
    }

    private static byte[] bytes(TerrainQuad terrain) {
        Texture weights = terrain.getMaterial().getParamValue("AlphaMap");
        byte[] all = new byte[weights.getImage().getData(0).capacity()];
        weights.getImage().getData(0).duplicate().rewind().get(all);
        return all;
    }

    @Test
    void layersAreSaved() throws Exception {
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        TerrainQuad terrain = painted();
        SceneFiles files = new SceneFiles(assetManager);
        files.save(terrain.getParent(), folder.resolve("Painted.j3o"), List.of());
        Node read = (Node) files.open("Painted.j3o").scene;
        TerrainQuad same = (TerrainQuad) read.getChild("Terrain");
        assertNull(SceneComparison.compare(terrain.getParent(), read));
        assertArrayEquals(bytes(terrain), bytes(same));
        assertTrue(isReady(TerrainGround.of(same)));
        // Something that was painted later is a difference.
        new TerrainLayers.Stroke(TerrainGround.of(same), 2).apply(Tool.PAINT, new Vector3f(), 8, 1, 0.05f);
        assertNotNull(SceneComparison.compare(terrain.getParent(), read));
    }

    @Test
    void copiesHaveTheirOwnLayers() {
        TerrainQuad terrain = painted();
        byte[] before = bytes(terrain);
        SceneDocument document = new SceneDocument();
        document.open(terrain.getParent(), null, List.of(), null);
        document.getSelection().set(terrain);
        new SceneCommands(document, assetManager).duplicate();
        TerrainGround copy = TerrainGround.of((TerrainQuad) document.getSelection().getLast());
        assertTrue(isReady(copy));
        new TerrainLayers.Stroke(copy, 2).apply(Tool.PAINT, new Vector3f(), 8, 1, 0.05f);
        assertArrayEquals(before, bytes(terrain));
        assertFalse(Arrays.equals(before, bytes(copy.getTerrain())));
    }

    @Test
    void layersAreAddedAndRemoved() throws Exception {
        TerrainQuad terrain = painted();
        SceneDocument document = new SceneDocument();
        document.open(terrain.getParent(), null, List.of(), null);
        TerrainGround ground = TerrainGround.of(terrain);
        Node before = (Node) document.getRoot().deepClone();
        byte[] weights = bytes(terrain);
        TerrainLayers.change(ground, document, true);
        assertEquals(4, TerrainLayers.count(ground.getMaterial()));
        TerrainLayers.change(ground, document, false);
        TerrainLayers.change(ground, document, false);
        TerrainLayers.change(ground, document, false);
        assertEquals(1, TerrainLayers.count(ground.getMaterial()));
        assertEquals(0, weight(terrain, 1, 30, -20));
        for (int i = 0; i < 4; i++) {
            document.getHistory().undo();
        }
        assertArrayEquals(weights, bytes(terrain));
        assertNull(SceneComparison.compare(before, document.getRoot()));
    }

    @Test
    void oldTerrainsGetLayers() {
        TerrainQuad terrain = terrain(Ground.FLAT, 1);
        SceneDocument document = new SceneDocument();
        document.open(terrain.getParent(), null, List.of(), null);
        TerrainGround ground = TerrainGround.of(terrain);
        assertFalse(isReady(ground));
        Material old = ground.getMaterial();
        TerrainLayers.use(ground, TerrainLayers.prepare(ground, assetManager), document);
        assertTrue(isReady(ground));
        document.getHistory().undo();
        assertSame(old, ground.getMaterial());

        // Weights in a file of their own can't be changed, so the terrain gets a copy of them.
        Material file = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        file.setTexture("AlbedoMap_0", assetManager.loadTexture("Common/Textures/MissingTexture.png"));
        file.setTexture("AlphaMap", assetManager.loadTexture("Common/Textures/MissingTexture.png"));
        terrain.setMaterial(file);
        assertFalse(isReady(ground));
        TerrainLayers.use(ground, TerrainLayers.prepare(ground, assetManager), document);
        assertTrue(isReady(ground));
        assertEquals(1, TerrainLayers.count(ground.getMaterial()));
        assertSame(file.getParamValue("AlbedoMap_0"), ground.getMaterial().getParamValue("AlbedoMap_0"));
    }

    @Test
    void colorsStayAsTheyAre() {
        ColorRGBA color = TerrainLayers.colorOf(TerrainLayers.flat(new ColorRGBA(0.2f, 0.4f, 0.01f, 1)));
        assertEquals(0.4f, color.g, 0.005f);
        assertEquals(color, TerrainLayers.colorOf(TerrainLayers.flat(color)));
    }

    private static boolean isReady(TerrainGround ground) {
        return TerrainLayers.isReady(ground, List.of(ground));
    }

    @Test
    void terrainsDoNotShareWhatIsPainted() {
        TerrainQuad first = painted();
        TerrainQuad second = terrain(Ground.FLAT, 1);
        first.getParent().attachChild(second);
        second.setMaterial(first.getMaterial());
        SceneDocument document = new SceneDocument();
        document.open(first.getParent(), null, List.of(), null);
        List<TerrainGround> all = document.getTerrains();
        assertEquals(2, all.size());
        assertFalse(TerrainLayers.isReady(all.get(0), all));
        TerrainLayers.use(all.get(0), TerrainLayers.prepare(all.get(0), assetManager), document);
        assertTrue(TerrainLayers.isReady(all.get(0), all));
        assertTrue(TerrainLayers.isReady(all.get(1), all));
    }

    @Test
    void copiesOfCopiesHaveOnePicture() {
        TerrainQuad terrain = painted();
        // The engine gives each patch of a copy a material of its own.
        TerrainQuad cloned = terrain.clone();
        Node scene = new Node("scene");
        scene.attachChild(cloned);
        assertFalse(isReady(TerrainGround.of(cloned)));
        SceneDocument document = new SceneDocument();
        document.open(scene, null, List.of(), null);
        document.getSelection().set(cloned);
        new SceneCommands(document, assetManager).duplicate();
        TerrainGround copy = TerrainGround.of((TerrainQuad) document.getSelection().getLast());
        assertTrue(isReady(copy));
        assertArrayEquals(bytes(terrain), bytes(copy.getTerrain()));
    }

    @Test
    void manyLayersStay() {
        TerrainQuad terrain = painted();
        Material material = terrain.getMaterial();
        for (int i = 3; i < 6; i++) {
            material.setTexture("AlbedoMap_" + i, TerrainLayers.flat(ColorRGBA.Red));
        }
        TerrainGround ground = TerrainGround.of(terrain);
        assertFalse(isReady(ground));
        assertTrue(TerrainLayers.hasTooMany(ground));
    }

    @Test
    void erasingTheLowestLayerIsNoStep() {
        TerrainLayers.Stroke stroke = new TerrainLayers.Stroke(TerrainGround.of(painted()), 0);
        stroke.apply(Tool.ERASE, new Vector3f(30, 0, -20), 8, 1, 0.05f);
        assertTrue(stroke.isEmpty());
    }

    @Test
    void newLayersHaveNothingOfOldOnes() {
        TerrainQuad terrain = painted();
        Material material = terrain.getMaterial();
        Texture old = TerrainLayers.flat(ColorRGBA.Blue);
        material.setTexture("NormalMap_3", old);
        SceneDocument document = new SceneDocument();
        document.open(terrain.getParent(), null, List.of(), null);
        TerrainLayers.change(TerrainGround.of(terrain), document, true);
        assertNull(material.getParam("NormalMap_3"));
        document.getHistory().undo();
        assertSame(old, material.getParamValue("NormalMap_3"));
        assertNull(material.getParam("AlbedoMap_3"));
    }

    @Test
    void smallPicturesAreNoColors() {
        Texture picture = TerrainLayers.flat(ColorRGBA.Blue);
        picture.getImage().getData(0).put(20, (byte) 7);
        assertNull(TerrainLayers.colorOf(picture));
    }

    @Test
    void missingValuesAreFilledIn() {
        TerrainQuad terrain = painted();
        terrain.getMaterial().clearParam("AlbedoMap_1_scale");
        TerrainGround ground = TerrainGround.of(terrain);
        assertFalse(isReady(ground));
        Material material = TerrainLayers.prepare(ground, assetManager);
        assertNotNull(material.getParam("AlbedoMap_1_scale"));
        assertNull(terrain.getMaterial().getParam("AlbedoMap_1_scale"));
    }
}
