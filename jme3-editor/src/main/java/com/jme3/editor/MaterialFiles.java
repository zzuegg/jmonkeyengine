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
import com.jme3.asset.MaterialKey;
import com.jme3.material.Material;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The j3m files that the user edits. All objects of the scene that use such a
 * file share one material as long as it is edited, so a change is seen on all
 * of them. The file itself only changes when it is saved.
 */
final class MaterialFiles {

    static final String ENDING = ".j3m";

    /** One file. */
    private static final class Edited {
        /** What the file says. */
        private Material saved;
        /** What the user has made of it. */
        private final Material shown;

        private Edited(Material material) {
            shown = material;
            saved = material.clone();
        }

        private boolean isChanged() {
            return difference(saved, shown) != null;
        }
    }

    private final AssetManager assetManager;
    private final AssetFolders folders;
    private final Map<String, Edited> edited = new LinkedHashMap<>();

    MaterialFiles(AssetManager assetManager, AssetFolders folders) {
        this.assetManager = assetManager;
        this.folders = folders;
    }

    /** Tells whether a material comes from a file that can be changed, and not from a library. */
    boolean canEdit(Material material) {
        String name = material.getAssetName();
        Path file = name == null || !name.endsWith(ENDING) ? null : folders.fileOf(name);
        return file != null && Files.isWritable(file);
    }

    boolean isEdited(Material material) {
        return material.getAssetName() != null && edited.containsKey(material.getAssetName());
    }

    /** Tells whether the file of a material has to be saved. */
    boolean isChanged(Material material) {
        return isEdited(material) && edited.get(material.getAssetName()).isChanged();
    }

    /** Starts to edit the file of a material. */
    void edit(Material material) {
        // Not the one of the object, because undo could bring back an older one.
        String name = material.getAssetName();
        edited.computeIfAbsent(name, n -> new Edited(assetManager.loadMaterial(n)));
    }

    /** Forgets all changes that were not saved. */
    void clear() {
        edited.clear();
    }

    /** Gives all objects that use an edited file the same material. Call it once a frame. */
    void update(Spatial scene) {
        if (edited.isEmpty()) {
            return;
        }
        scene.depthFirstTraversal(part -> {
            Material material = part instanceof Geometry ? ((Geometry) part).getMaterial() : null;
            Edited file = material == null || material.getAssetName() == null ? null
                    : edited.get(material.getAssetName());
            if (file != null && file.shown != material) {
                part.setMaterial(file.shown);
            }
        });
    }

    /**
     * Saves all files that have changed.
     *
     * @throws IOException if one can't be written, or would not mean the same;
     *     then this file is as it was
     */
    void save() throws IOException {
        for (Map.Entry<String, Edited> entry : edited.entrySet()) {
            Edited file = entry.getValue();
            if (!file.isChanged()) {
                continue;
            }
            Path path = folders.fileOf(entry.getKey());
            String before = Files.readString(path, StandardCharsets.UTF_8);
            write(entry.getKey(), path, MaterialText.change(before, file.saved, file.shown), file.shown);
            file.saved = file.shown.clone();
        }
    }

    /** Writes a new file, and returns the material that uses it. */
    Material create(String name, Path path, Material material) throws IOException {
        String title = path.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        write(name, path, MaterialText.create(title, material), material);
        edited.remove(name);
        return assetManager.loadMaterial(name);
    }

    private void write(String name, Path path, String text, Material wanted) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        String difference;
        try {
            difference = difference(wanted, read(name, data));
        } catch (RuntimeException ex) {
            throw new IOException(name + " could not be read again: " + ex.getMessage(), ex);
        }
        if (difference != null) {
            throw new IOException(name + " was not saved, because this would be different: " + difference);
        }
        SceneFiles.replace(path, data, true);
        // Everything that loads it from now on gets the new one.
        assetManager.deleteFromCache(new MaterialKey(name));
    }

    private Material read(String name, byte[] data) {
        MaterialKey key = new MaterialKey(name);
        return assetManager.loadAssetFromStream(key, new ByteArrayInputStream(data));
    }

    /** Compares two materials, and not only the names of their files. */
    private static String difference(Material one, Material other) {
        try {
            return SceneComparison.compare(withoutFile(one), withoutFile(other));
        } catch (IOException ex) {
            throw new IllegalStateException("The material can't be compared", ex);
        }
    }

    private static Material withoutFile(Material material) {
        Material copy = material.clone();
        copy.setKey(null);
        // The name is only a title.
        copy.setName(null);
        return copy;
    }
}
