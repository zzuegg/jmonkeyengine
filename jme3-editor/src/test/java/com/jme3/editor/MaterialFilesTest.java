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
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.decal.Decal;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.BatchNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.texture.Texture2D;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that editing a j3m file changes nothing but what the user has changed. */
public class MaterialFilesTest {

    private static final String WALL = "// Made by hand\n"
            + "Material Old wall : Common/MatDefs/Light/PBRLighting.j3md {\n"
            + "    Transparent On // like glass\n"
            + "    MaterialParameters {\n"
            + "        BaseColor : 1.0 0.5 0.25 1.0 // Roughness : 3 is not a value\n"
            + "        Metallic : 0.0; Roughness : 0.75\n"
            + "        BaseColorMap : Flip Repeat Textures/Terrain/BrickWall/BrickWall.jpg\n"
            + "        // the end\n"
            + "    }\n"
            + "    AdditionalRenderState {\n"
            + "        Blend Alpha\n"
            + "    }\n"
            + "}\n";

    @TempDir
    private Path folder;
    private AssetManager assetManager;
    private MaterialFiles files;

    @BeforeEach
    void setUp() throws IOException {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        AssetFolders folders = new AssetFolders(assetManager);
        folders.set(List.of(folder));
        files = new MaterialFiles(assetManager, folders);
        Files.writeString(folder.resolve("Wall.j3m"), WALL);
    }

    private String text() throws IOException {
        return Files.readString(folder.resolve("Wall.j3m"));
    }

    private Material editWall() throws IOException {
        Geometry wall = new Geometry("Wall", new Box(1, 1, 1));
        wall.setMaterial(assetManager.loadMaterial("Wall.j3m"));
        assertTrue(files.canEdit(wall.getMaterial()));
        files.edit(wall.getMaterial());
        files.update(wall, false);
        return wall.getMaterial();
    }

    @Test
    void onlyChangedValuesAreReplaced() throws IOException {
        Material wall = editWall();
        assertEquals(Map.of(), files.save());
        assertEquals(WALL, text());

        wall.setFloat("Roughness", 0.5f);
        wall.setColor("BaseColor", new ColorRGBA(0, 0, 1, 1));
        wall.setFloat("EmissivePower", 2);
        assertTrue(files.isChanged(wall));
        assertEquals(Map.of(), files.save());
        assertFalse(files.isChanged(wall));
        assertEquals(WALL.replace("1.0 0.5 0.25 1.0", "0.0 0.0 1.0 1.0").replace("0.75", "0.5")
                .replace("the end\n", "the end\n        EmissivePower : 2.0\n"), text());
        assertEquals(WALL, Files.readString(folder.resolve(".Wall.j3m.backup")));
        assertEquals(0.5f, assetManager.loadMaterial("Wall.j3m").<Float>getParamValue("Roughness"));
    }

    @Test
    void valuesAndTexturesCanBeRemovedAndReplaced() throws IOException {
        Material wall = editWall();
        wall.clearParam("BaseColorMap");
        assertEquals(Map.of(), files.save());
        String without = WALL.replaceAll("        BaseColorMap.*\n", "");
        assertEquals(without, text());
        TextureKey key = new TextureKey("Textures/Terrain/Pond/Pond.jpg", false);
        key.setGenerateMips(true);
        Texture texture = assetManager.loadTexture(key);
        texture.setWrap(WrapMode.MirroredRepeat);
        wall.setTexture("BaseColorMap", texture);
        assertEquals(Map.of(), files.save());
        String line = "        BaseColorMap : WrapMirroredRepeat \"Textures/Terrain/Pond/Pond.jpg\"\n";
        assertEquals(without.replace("the end\n", "the end\n" + line), text());
    }

    @Test
    void aFileThatWouldMeanSomethingElseIsNotWritten() throws IOException {
        Material wall = editWall();
        wall.setTexture("BaseColorMap", new Texture2D(4, 4, com.jme3.texture.Image.Format.RGBA8));
        assertEquals(Set.of("Wall.j3m"), files.save().keySet());
        assertEquals(WALL, text());
        wall.clearParam("BaseColorMap");
        // Somebody else has changed it too.
        String other = WALL.replace("Blend Alpha", "Blend Additive");
        Files.writeString(folder.resolve("Wall.j3m"), other);
        assertEquals(Set.of("Wall.j3m"), files.save().keySet());
        assertEquals(other, text());
        files.discard("Wall.j3m");
        assertFalse(files.isAnyChanged());
        assertEquals(BlendMode.Additive, wall.getAdditionalRenderState().getBlendMode());
        assertTrue(wall.getParamValue("BaseColorMap") != null);
        wall.setFloat("Roughness", 0.25f);
        assertEquals(Map.of(), files.save());
        assertEquals(other.replace("0.75", "0.25"), text());
    }

    @Test
    void aNewFileHoldsEverything() throws IOException {
        Material glass = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        glass.setColor("BaseColor", new ColorRGBA(0.1f, 0.2f, 0.3f, 0.4f));
        glass.setFloat("Roughness", 1e-5f);
        glass.setBoolean("UseVertexColor", true);
        glass.setTransparent(true);
        glass.setReceivesShadows(true);
        glass.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        glass.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        glass.getAdditionalRenderState().setDepthWrite(false);
        glass.getAdditionalRenderState().setPolyOffset(1, 2);
        // Compares the file with the material, or else it fails.
        Material made = files.create("Materials/Glass.j3m", folder.resolve("Materials/Glass.j3m"), glass);
        assertEquals("Materials/Glass.j3m", made.getAssetName());
        assertEquals(1e-5f, made.<Float>getParamValue("Roughness"));
    }

    @Test
    void allObjectsWithTheFileChange() throws IOException {
        Node scene = new Node("Scene");
        for (int i = 0; i < 2; i++) {
            Geometry wall = new Geometry("Wall", new Box(1, 1, 1));
            wall.setMaterial(assetManager.loadMaterial("Wall.j3m"));
            scene.attachChild(wall);
        }
        Geometry first = (Geometry) scene.getChild(0);
        Geometry second = (Geometry) scene.getChild(1);
        files.update(scene, false);
        assertNotSame(first.getMaterial(), second.getMaterial());
        files.edit(first.getMaterial());
        files.update(scene, false);
        assertSame(first.getMaterial(), second.getMaterial());
        assertFalse(files.canEdit(assetManager.loadMaterial("Textures/Terrain/Pond/Pond.j3m")));
    }

    @Test
    void whatPlaysHasItsOwnMaterials() throws IOException {
        editWall().setFloat("Roughness", 0.5f);
        Geometry copy = new Geometry("Wall", new Box(1, 1, 1));
        copy.setMaterial(assetManager.loadMaterial("Wall.j3m"));
        files.update(copy, true);
        assertEquals(0.5f, copy.getMaterial().<Float>getParamValue("Roughness"));
        // As a control of a game does.
        copy.getMaterial().setFloat("Roughness", 0.99f);
        files.update(copy, true);
        assertEquals(Map.of(), files.save());
        assertEquals(WALL.replace("0.75", "0.5"), text());

        BatchNode batch = new BatchNode("Batch");
        Geometry part = new Geometry("Wall", new Box(1, 1, 1));
        part.setMaterial(assetManager.loadMaterial("Wall.j3m"));
        batch.attachChild(part);
        batch.batch();
        files.update(batch, false);
    }

    @Test
    void anUndoAfterSavingIsAChange() throws IOException {
        Material wall = editWall();
        wall.setFloat("Roughness", 0.000001f);
        assertEquals(Map.of(), files.save());
        assertFalse(files.isAnyChanged());
        wall.setFloat("Roughness", 0.000009f);
        assertTrue(files.isAnyChanged());
        assertEquals(Map.of(), files.save());
        assertEquals(WALL.replace("0.75", "9.0E-6"), text());
    }

    @Test
    void whatTheEngineAddsWhileDrawingIsLeftOut() throws IOException {
        Material wall = editWall();
        wall.setInt("NumberOfMorphTargets", 2);
        wall.setParam("MorphWeights", VarType.FloatArray, new float[] {0, 1});
        assertFalse(files.isAnyChanged());
        wall.setFloat("Roughness", 0.5f);
        assertEquals(Map.of(), files.save());
        assertEquals(WALL.replace("0.75", "0.5"), text());
    }

    @Test
    void unusualFilesCanBeChanged() throws IOException {
        for (String unusual : new String[] {
            WALL.replace("Made by hand", "Gr\u00f6\u00dfe"), WALL.replace("MaterialParameters {", "MaterialParameters PBR {")}) {
            Files.write(folder.resolve("Wall.j3m"), unusual.getBytes(StandardCharsets.ISO_8859_1));
            files.clear();
            editWall().setFloat("Roughness", 0.5f);
            assertEquals(Map.of(), files.save());
            assertEquals(unusual.replace("0.75", "0.5"),
                    Files.readString(folder.resolve("Wall.j3m"), StandardCharsets.ISO_8859_1));
        }
        Files.writeString(folder.resolve("Wall.j3m"), "Material A : Common/MatDefs/Light/PBRLighting.j3md // { x\n{\n}\n");
        files.clear();
        editWall().setFloat("Roughness", 0.5f);
        assertEquals(Map.of(), files.save());
        assertTrue(text().startsWith("Material A : Common/MatDefs/Light/PBRLighting.j3md // { x\n{\n    MaterialParameters {"));
    }

    @Test
    void texturesOfModelsCanBeInNewFiles() throws IOException {
        Material model = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        Texture texture = assetManager.loadTexture(new TextureKey("Textures/Terrain/Pond/Pond.jpg", false));
        // As the loader of glTF files leaves it.
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        model.setTexture("BaseColorMap", texture);
        Material made = files.create("Pond.j3m", folder.resolve("Pond.j3m"), model);
        assertEquals("Textures/Terrain/Pond/Pond.jpg", made.<Texture>getParamValue("BaseColorMap").getKey().getName());
    }

    @Test
    void decalsStayInTheSameOrder() throws IOException {
        Files.writeString(folder.resolve("Hole.j3m"), "Material Hole : Common/MatDefs/Decal/Decal.j3md {\n"
                + "    MaterialParameters {\n        Roughness : 0.3\n    }\n}\n");
        Node scene = new Node("Scene");
        Decal low = new Decal("Low", assetManager.loadMaterial("Hole.j3m"), 1, 1, 1);
        scene.attachChild(low);
        scene.attachChild(new Decal("Top", new Material(assetManager, Decal.MATERIAL), 1, 1, 1));
        Node before = (Node) scene.clone(false);
        files.edit(low.getMaterial());
        files.update(scene, false);
        assertNull(SceneComparison.compare(before, scene));
        files.shownFor(low.getMaterial()).setFloat("Roughness", 0.6f);
        files.update(scene, false);
        assertEquals(0.6f, low.getMaterial().<Float>getParamValue("Roughness"));
        assertTrue(files.isChanged(low.getMaterial()));
        // A material for objects would go to everything that hangs on the decal.
        assertThrows(IllegalArgumentException.class, () -> Materials.set(low, assetManager.loadMaterial("Wall.j3m")));
    }
}
