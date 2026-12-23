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
import com.jme3.editor.TerrainShaper.Ground;
import com.jme3.editor.TerrainShaper.Stroke;
import com.jme3.editor.TerrainShaper.Tool;
import com.jme3.material.Material;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.geomipmap.TerrainQuad;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        stroke.getBefore().apply();
        assertArrayEquals(new float[129 * 129], terrain.getHeightMap());
        stroke.getAfter().apply();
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
        stroke.getBefore().apply();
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
        assetManager.registerLocator(folder.toString(), com.jme3.asset.plugins.FileLocator.class);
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
}
