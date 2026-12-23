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

import com.jme3.asset.AssetManager;
import com.jme3.renderer.RenderManager;
import com.jme3.ui.Painter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * All assets of a project, with small pictures of them. The asset manager loads
 * them, but it can't tell which there are, so a function lists the folders.
 */
public class AssetLibrary {

    private static final Logger LOGGER = Logger.getLogger(AssetLibrary.class.getName());
    private static final Comparator<Asset> ORDER = Comparator
            .comparing((Asset asset) -> asset.getKind() != Asset.Kind.FOLDER)
            .thenComparing(asset -> asset.getName().toLowerCase(Locale.ROOT));

    private final AssetManager assetManager;
    private final Function<String, List<String>> lister;
    private final Map<String, List<Asset>> folders = new HashMap<>();
    private final ThumbnailCache thumbnails;

    /**
     * Creates a library for a folder on the disk. The asset manager needs a
     * locator for the same folder.
     *
     * @param assetManager loads the assets
     * @param renderManager draws the small pictures, or null for none
     * @param folder the folder with the assets
     */
    public AssetLibrary(AssetManager assetManager, RenderManager renderManager, Path folder) {
        this(assetManager, renderManager, name -> listFolder(folder, name));
    }

    /**
     * Creates a library.
     *
     * @param assetManager loads the assets
     * @param renderManager draws the small pictures, or null for none
     * @param lister lists a folder: it gets a name such as "Textures/", or an
     *     empty string for the outermost folder, and returns the names of what
     *     is in it, with a slash at the end of each folder
     */
    public AssetLibrary(AssetManager assetManager, RenderManager renderManager,
            Function<String, List<String>> lister) {
        this.assetManager = assetManager;
        this.lister = lister;
        thumbnails = renderManager == null ? null : new ThumbnailCache(assetManager, renderManager);
    }

    private static List<String> listFolder(Path root, String name) {
        List<String> result = new ArrayList<>();
        try (Stream<Path> files = Files.list(root.resolve(name))) {
            files.forEach(file -> {
                String fileName = file.getFileName().toString().replace("/", "");
                if (fileName.startsWith(".")) {
                    return;
                }
                if (!Files.isDirectory(file)) {
                    result.add(fileName);
                } else if (!Files.isSymbolicLink(file) || !leadsBack(root, name, file)) {
                    result.add(fileName + "/");
                }
            });
        } catch (IOException ex) {
            LOGGER.log(Level.WARNING, "Cannot list the folder " + root.resolve(name), ex);
        }
        return result;
    }

    /** Tells whether a link goes to a folder that it is in itself, which would never end. */
    private static boolean leadsBack(Path root, String name, Path link) {
        try {
            Path target = link.toRealPath();
            Path folder = root;
            boolean back = root.toRealPath().startsWith(target);
            for (Path part : Path.of(name)) {
                folder = folder.resolve(part);
                back |= folder.toRealPath().startsWith(target);
            }
            return back;
        } catch (IOException ex) {
            return true;
        }
    }

    /**
     * Returns the asset manager.
     *
     * @return loads the assets
     */
    public AssetManager getAssetManager() {
        return assetManager;
    }

    /**
     * Lists a folder.
     *
     * @param folder the folder
     * @return what is in it, folders first, else by name
     */
    public List<Asset> list(Asset folder) {
        return folders.computeIfAbsent(folder.getName(), name -> {
            List<Asset> assets = new ArrayList<>();
            for (String file : lister.apply(name)) {
                assets.add(new Asset(name + file));
            }
            assets.sort(ORDER);
            return assets;
        });
    }

    /**
     * Finds assets in a folder and the folders in it.
     *
     * @param folder where to look
     * @param filter chooses the assets
     * @param limit the largest number of assets to return
     * @return the assets, without folders
     */
    public List<Asset> find(Asset folder, Predicate<Asset> filter, int limit) {
        List<Asset> result = new ArrayList<>();
        List<Asset> open = new ArrayList<>(List.of(folder));
        for (int i = 0; i < open.size() && result.size() < limit; i++) {
            for (Asset asset : list(open.get(i))) {
                if (asset.getKind() == Asset.Kind.FOLDER) {
                    open.add(asset);
                } else if (result.size() < limit && filter.test(asset)) {
                    result.add(asset);
                }
            }
        }
        return result;
    }

    /**
     * Reads all folders and draws all pictures again when they are needed next.
     */
    public void refresh() {
        folders.clear();
        if (thumbnails != null) {
            thumbnails.refresh();
        }
    }

    /**
     * Frees everything that belongs to the pictures.
     */
    public void dispose() {
        if (thumbnails != null) {
            thumbnails.dispose();
        }
    }

    /**
     * Asks for the picture of an asset. Call this in every frame while it is
     * shown, because the pictures that nobody asked for are replaced first.
     *
     * @return a number that changes when the picture does, or 0 while there is
     *     none
     */
    int request(Asset asset, boolean linear) {
        return thumbnails == null ? 0 : thumbnails.request(asset, linear);
    }

    /** Draws the picture of an asset, or returns false if there is none. */
    boolean paint(Painter painter, Asset asset, float x, float y, float size, float[] radii) {
        return thumbnails != null && thumbnails.paint(painter, asset, x, y, size, radii);
    }
}
