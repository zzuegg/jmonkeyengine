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
package com.jme3.ui.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.material.Material;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.ListView;
import com.jme3.ui.widget.TextField;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the list of assets, the browser and the fields for assets.
 */
public class AssetTest {

    private final AssetManager assets = new DesktopAssetManager(true);
    private TestPanel panel;
    private AssetLibrary library;

    @TempDir
    Path folder;

    /**
     * Makes some files.
     *
     * @throws IOException if that fails
     */
    @BeforeEach
    public void setUp() throws IOException {
        panel = new TestPanel(assets, 800, 600);
        Files.createDirectories(folder.resolve("Textures/Wood"));
        Files.createDirectories(folder.resolve("Models"));
        for (String name : new String[]{"readme.txt", ".hidden", "Models/House.j3o", "Textures/b.png",
            "Textures/A.JPG", "Textures/Wood/oak.png"}) {
            Files.createFile(folder.resolve(name));
        }
        library = new AssetLibrary(assets, null, folder);
    }

    private static List<String> names(List<? extends Asset> list) {
        return list.stream().map(Asset::getName).collect(Collectors.toList());
    }

    @Test
    public void listsFolders() {
        assertEquals(List.of("Models/", "Textures/", "readme.txt"), names(library.list(new Asset(""))));
        assertEquals(List.of("Textures/Wood/", "Textures/A.JPG", "Textures/b.png"),
                names(library.list(new Asset("Textures/"))));
        assertEquals(Asset.Kind.IMAGE, new Asset("Textures/A.JPG").getKind());
        assertEquals("Wood", new Asset("Textures/Wood/").getFileName());
        assertEquals(List.of("Textures/A.JPG", "Textures/b.png", "Textures/Wood/oak.png"),
                names(library.find(new Asset(""), asset -> asset.getKind() == Asset.Kind.IMAGE, 10)));
    }

    @SuppressWarnings("unchecked")
    private ListView<Asset> tiles(AssetBrowser browser) {
        // The first list is that of the tree.
        return (ListView<Asset>) panel.find("list-view", 1);
    }

    @Test
    public void browsesAndSearches() {
        AssetBrowser browser = new AssetBrowser(library);
        browser.css("size: 800px 600px");
        List<Asset> opened = new ArrayList<>();
        browser.onOpen(opened::add);
        panel.getRoot().add(browser);
        panel.update(3);
        ListView<Asset> tiles = tiles(browser);
        panel.getInput().setFocus(tiles, false);
        panel.key(KeyInput.KEY_HOME);
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("Textures/", browser.getFolder().getName());
        panel.update(2);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of("Textures/b.png"), names(opened));

        TextField search = (TextField) panel.find("text-field", 0);
        search.requestFocus();
        panel.type("oa");
        assertEquals(List.of("Textures/Wood/oak.png"), names(tiles.getItems()));
        browser.reveal(new Asset("Models/House.j3o"));
        assertEquals("Models/", browser.getFolder().getName());
        assertEquals(List.of("Models/House.j3o"), names(tiles.getSelection()));
    }

    @Test
    public void tilesAreInRows() {
        ListView<Integer> list = ListView.ofText(i -> "" + i);
        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            items.add(i);
        }
        list.setItems(items).setTiles(90, 100);
        list.css("size: 400px 300px; border-width: 0; padding: 0");
        panel.getRoot().add(list);
        panel.update(3);
        panel.getInput().setFocus(list, false);
        panel.key(KeyInput.KEY_HOME);
        panel.key(KeyInput.KEY_DOWN);
        assertEquals(List.of(4), list.getSelection());
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_UP);
        assertEquals(List.of(1), list.getSelection());
        int shown = 0;
        for (UiElement e : list.getContent().getElements()) {
            shown += e.isShown() ? 1 : 0;
        }
        assertTrue(shown >= 12 && shown <= 16, "rows " + shown);
        panel.key(KeyInput.KEY_END);
        panel.update(60);
        assertEquals(250 * 100 - 300, list.getScrollTop(), 1);
    }

    @Test
    public void assetsAreDroppedOnFields() {
        AssetField image = new AssetField(library, Asset.Kind.IMAGE, "");
        AssetField model = new AssetField(library, Asset.Kind.MODEL, "");
        AssetBrowser browser = new AssetBrowser(library);
        browser.setFolder(new Asset("Textures/"));
        browser.css("size: 800px 400px");
        panel.getRoot().add(image, model, browser);
        panel.update(3);
        ListView<Asset> tiles = tiles(browser);
        UiElement tile = null;
        for (int i = 0; tile == null; i++) {
            UiElement next = panel.find("asset-tile", i);
            tile = tiles.getItemAt(next).getName().equals("Textures/b.png") ? next : null;
        }
        float x = panel.left(tile) + 20;
        float y = panel.top(tile) + 20;
        panel.dragFrom(x, y, panel.left(model) + 40 - x, panel.top(model) + 10 - y);
        assertEquals("", model.getValue());
        panel.dragFrom(x, y, panel.left(image) + 40 - x, panel.top(image) + 10 - y);
        assertEquals("Textures/b.png", image.getValue());
        panel.update(2);
        assertNull(panel.find("drag-label", 0));
    }

    @Test
    public void texturesOfMaterials() {
        Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        Texture inModel = new Texture2D(1, 1, com.jme3.texture.Image.Format.RGBA8);
        material.setTexture("ColorMap", inModel);
        History history = new History();
        panel.getRoot().add(new PropertyPanel().setHistory(history).setAssets(library).material(material));
        panel.update(2);
        AssetField field = null;
        for (int i = 0; field == null; i++) {
            AssetField next = (AssetField) panel.find("asset-field", i);
            field = next.getValue().isEmpty() ? null : next;
        }
        panel.click(field.getElements().get(2));
        assertNull(material.getParamValue("ColorMap"));
        assertTrue(field.getValue().isEmpty());
        assertFalse(history.getRedoAction().isEnabled());
        panel.getInput().setFocus(null, false);
        history.undo();
        assertSame(inModel, material.getParamValue("ColorMap"));
    }
}
