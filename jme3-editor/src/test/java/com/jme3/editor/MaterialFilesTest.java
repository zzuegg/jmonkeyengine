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
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.texture.Texture2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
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

    private Material editWall() {
        Geometry wall = new Geometry("Wall", new Box(1, 1, 1));
        wall.setMaterial(assetManager.loadMaterial("Wall.j3m"));
        assertTrue(files.canEdit(wall.getMaterial()));
        files.edit(wall.getMaterial());
        files.update(wall);
        return wall.getMaterial();
    }

    @Test
    void onlyChangedValuesAreReplaced() throws IOException {
        Material wall = editWall();
        files.save();
        assertEquals(WALL, text());

        wall.setFloat("Roughness", 0.5f);
        wall.setColor("BaseColor", new ColorRGBA(0, 0, 1, 1));
        wall.setFloat("EmissivePower", 2);
        assertTrue(files.isChanged(wall));
        files.save();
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
        files.save();
        String without = WALL.replaceAll("        BaseColorMap.*\n", "");
        assertEquals(without, text());
        TextureKey key = new TextureKey("Textures/Terrain/Pond/Pond.jpg", false);
        key.setGenerateMips(true);
        Texture texture = assetManager.loadTexture(key);
        texture.setWrap(WrapMode.MirroredRepeat);
        wall.setTexture("BaseColorMap", texture);
        files.save();
        String line = "        BaseColorMap : WrapMirroredRepeat \"Textures/Terrain/Pond/Pond.jpg\"\n";
        assertEquals(without.replace("the end\n", "the end\n" + line), text());
    }

    @Test
    void aFileThatWouldMeanSomethingElseIsNotWritten() throws IOException {
        Material wall = editWall();
        wall.setTexture("BaseColorMap", new Texture2D(4, 4, com.jme3.texture.Image.Format.RGBA8));
        assertThrows(IllegalArgumentException.class, files::save);
        assertEquals(WALL, text());
        wall.clearParam("BaseColorMap");
        // Somebody else has changed it too.
        String other = WALL.replace("Blend Alpha", "Blend Additive");
        Files.writeString(folder.resolve("Wall.j3m"), other);
        assertThrows(IOException.class, files::save);
        assertEquals(other, text());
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
    void allObjectsWithTheFileChange() {
        Node scene = new Node("Scene");
        for (int i = 0; i < 2; i++) {
            Geometry wall = new Geometry("Wall", new Box(1, 1, 1));
            wall.setMaterial(assetManager.loadMaterial("Wall.j3m"));
            scene.attachChild(wall);
        }
        Geometry first = (Geometry) scene.getChild(0);
        Geometry second = (Geometry) scene.getChild(1);
        files.update(scene);
        assertNotSame(first.getMaterial(), second.getMaterial());
        files.edit(first.getMaterial());
        files.update(scene);
        assertSame(first.getMaterial(), second.getMaterial());
        assertFalse(files.canEdit(assetManager.loadMaterial("Textures/Terrain/Pond/Pond.j3m")));
    }
}
