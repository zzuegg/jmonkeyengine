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

import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.DragLabel;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ListView;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.SplitPane;
import com.jme3.ui.widget.TextField;
import com.jme3.ui.widget.Tooltip;
import com.jme3.ui.widget.TreeView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Shows the assets of a project as pictures, with a tree of the folders and a
 * search. The user can drag an asset out of it, for example into an {@link
 * AssetField} or a {@link SceneView}; the drag then carries the {@link Asset}.
 * Style sheets call it "asset-browser", and each asset "asset-tile".
 */
public class AssetBrowser extends UiElement {

    private static final Asset ROOT = new Asset("");
    private static final int MOST_FOUND = 2000;
    private static final float LABEL = 26;

    private final AssetLibrary library;
    private final TreeView<Asset> tree;
    private final ListView<Asset> tiles;
    private final UiElement path = new UiElement("asset-path");
    private final TextField search = new TextField("");
    private final Label status = new Label("");
    private final List<Consumer<? super Asset>> openListeners = new ArrayList<>();
    private Predicate<Asset> filter = asset -> true;
    private Asset folder = ROOT;

    private final class Tile extends UiElement {
        private final AssetPreview preview = new AssetPreview(library);
        private final Label label = new Label("");
        private Asset asset;

        Tile() {
            super("asset-tile");
            add(preview, label);
            on(EventType.DRAG_START, e -> {
                if (e.getButton() == PointerEvent.PRIMARY && asset.getKind() != Asset.Kind.FOLDER) {
                    DragLabel.start(e, getRoot(), asset, new Icon(asset.getKind().getIcon()),
                            new Label(asset.getFileName()));
                }
            });
        }

        void show(Asset next) {
            asset = next;
            preview.setAsset(next);
            label.setText(next.getFileName());
        }
    }

    /**
     * Creates a browser.
     *
     * @param library the assets to show
     */
    public AssetBrowser(AssetLibrary library) {
        super("asset-browser");
        this.library = library;
        tree = new TreeView<>(this::foldersIn, asset -> asset == ROOT ? "Assets" : asset.getFileName());
        tree.setIcons(asset -> "folder").setRoots(List.of(ROOT));
        tree.setExpanded(ROOT, true);
        tree.setParents(AssetBrowser::parentOf);
        tree.onSelect(items -> {
            if (!items.isEmpty()) {
                setFolder(items.get(0));
            }
        });
        tiles = new ListView<>(Tile::new, (row, asset) -> ((Tile) row).show(asset));
        tiles.onOpen(this::open);
        setTileSize(96);

        search.setPlaceholder("Search");
        search.onChange(text -> showFolder());
        Slider size = new Slider(56, 160, 96);
        size.onChange(value -> setTileSize(value.floatValue()));
        Tooltip.attach(size, "Size of the pictures");
        Button refresh = new Button("");
        refresh.add(new Icon("refresh"));
        refresh.addClass("quiet").onClick(e -> refresh());
        Tooltip.attach(refresh, "Read the folders again");
        UiElement tools = new UiElement("asset-tools").add(path, search, size, refresh);
        UiElement right = new UiElement().css("flex: 1; min-width: 0").add(tools, tiles.css("flex: 1"), status);
        status.addClass("asset-status");
        add(new SplitPane(false, 0.22f, tree, right).css("flex: 1"));
        setFolder(ROOT);
    }

    /** The folder around a folder, or null for the outermost one. */
    private static Asset parentOf(Asset asset) {
        String name = asset.getName();
        if (name.isEmpty()) {
            return null;
        }
        String around = name.substring(0, name.lastIndexOf('/', name.length() - 2) + 1);
        return around.isEmpty() ? ROOT : new Asset(around);
    }

    private List<Asset> foldersIn(Asset parent) {
        List<Asset> result = new ArrayList<>(library.list(parent));
        result.removeIf(asset -> asset.getKind() != Asset.Kind.FOLDER);
        return result;
    }

    /**
     * Shows only some of the assets. Folders are always shown.
     *
     * @param filter chooses the assets
     * @return this browser
     */
    public AssetBrowser setFilter(Predicate<Asset> filter) {
        this.filter = filter;
        showFolder();
        return this;
    }

    /**
     * Sets how large the pictures are.
     *
     * @param size the width and height
     */
    public final void setTileSize(float size) {
        tiles.setTiles(size, size + LABEL);
    }

    /**
     * Goes to a folder.
     *
     * @param next the folder
     */
    public final void setFolder(Asset next) {
        folder = next;
        search.setValue("");
        path.detachAllChildren();
        List<Asset> way = new ArrayList<>();
        for (Asset asset = next.getName().isEmpty() ? ROOT : next; asset != null; asset = parentOf(asset)) {
            way.add(0, asset);
        }
        for (Asset parent : way) {
            if (parent != ROOT) {
                path.add(new Icon("chevron-right"));
            }
            Button button = new Button(parent == ROOT ? "Assets" : parent.getFileName());
            button.addClass("quiet").onClick(e -> setFolder(parent));
            path.add(button);
        }
        if (next.getName().isEmpty()) {
            tree.setSelection(List.of(ROOT));
        } else {
            tree.reveal(next);
            tree.setSelection(List.of(next));
        }
        tiles.jumpTo(0, 0);
        showFolder();
    }

    /**
     * Returns the folder that is shown.
     *
     * @return the folder
     */
    public Asset getFolder() {
        return folder;
    }

    /**
     * Goes to the folder of an asset and selects it.
     *
     * @param asset the asset
     */
    public void reveal(Asset asset) {
        setFolder(new Asset(asset.getName().substring(0, asset.getName().lastIndexOf('/') + 1)));
        tiles.setSelection(List.of(asset));
        tiles.reveal(asset);
    }

    /**
     * Selects assets of the folder that is shown. Listeners are not told.
     *
     * @param assets the assets
     */
    public void setSelection(List<Asset> assets) {
        tiles.setSelection(assets);
    }

    private void showFolder() {
        String text = search.getValue().trim().toLowerCase(Locale.ROOT);
        List<Asset> shown;
        if (text.isEmpty()) {
            shown = new ArrayList<>(library.list(folder));
            shown.removeIf(asset -> asset.getKind() != Asset.Kind.FOLDER && !filter.test(asset));
        } else {
            shown = library.find(folder, asset -> asset.getFileName().toLowerCase(Locale.ROOT).contains(text)
                    && filter.test(asset), MOST_FOUND);
        }
        tiles.setItems(shown);
        status.setText(shown.isEmpty() ? text.isEmpty() ? "This folder is empty" : "Nothing found"
                : shown.size() == 1 ? "1 item" : shown.size() + " items");
    }

    private void open(Asset asset) {
        if (asset.getKind() == Asset.Kind.FOLDER) {
            setFolder(asset);
            return;
        }
        for (Consumer<? super Asset> listener : new ArrayList<>(openListeners)) {
            listener.accept(asset);
        }
    }

    /**
     * Reads the folders again, because files were added or changed.
     */
    public void refresh() {
        library.refresh();
        tree.refresh();
        showFolder();
    }

    /**
     * Calls back when the user selects an asset.
     *
     * @param listener gets the selected assets, which can be folders
     * @return this browser
     */
    public AssetBrowser onSelect(Consumer<? super List<Asset>> listener) {
        tiles.onSelect(listener);
        return this;
    }

    /**
     * Calls back when the user double-clicks an asset or presses enter on it.
     *
     * @param listener gets the asset, which is not a folder
     * @return this browser
     */
    public AssetBrowser onOpen(Consumer<? super Asset> listener) {
        openListeners.add(listener);
        return this;
    }
}
