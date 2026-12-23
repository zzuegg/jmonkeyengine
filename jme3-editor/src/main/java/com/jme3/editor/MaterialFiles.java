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
import com.jme3.decal.Decal;
import com.jme3.asset.TextureKey;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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
        private byte[] data;
        /** What the user has made of it. */
        private final Material shown;

        private Edited(Material material, byte[] data) {
            shown = material;
            saved = material.clone();
            this.data = data;
        }

        /** The editor only changes parameters. */
        private boolean isChanged() {
            return isDifferent(saved, shown);
        }

        private static boolean isDifferent(Material one, Material other) {
            return isAnyDifferent(one, other) || isAnyDifferent(other, one);
        }

        private static boolean isAnyDifferent(Material one, Material other) {
            for (MatParam param : one.getParams()) {
                if (!MaterialText.MADE_BY_ENGINE.contains(param.getName())
                        && MaterialText.isDifferent(param, other.getParam(param.getName()))) {
                    return true;
                }
            }
            return false;
        }
    }

    private final AssetManager assetManager;
    private final AssetFolders folders;
    private final Map<String, Edited> edited = new LinkedHashMap<>();
    private boolean playing;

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

    boolean isAnyChanged() {
        for (Edited file : edited.values()) {
            if (file.isChanged()) {
                return true;
            }
        }
        return false;
    }

    /** Returns the material that holds the changes of an edited file, or the same one. Decals have copies of it. */
    Material shownFor(Material material) {
        return isEdited(material) ? edited.get(material.getAssetName()).shown : material;
    }

    /** Starts to edit the file of a material. */
    void edit(Material material) throws IOException {
        String name = material.getAssetName();
        if (!edited.containsKey(name)) {
            byte[] data = Files.readAllBytes(folders.fileOf(name));
            // Not the material of the object, and nothing that was loaded before: another program may have changed the file.
            assetManager.deleteFromCache(new MaterialKey(name));
            edited.put(name, new Edited(assetManager.loadMaterial(name), data));
        }
    }

    /** Takes back what the user has made of a file, and shows what it says now. */
    void discard(String name) throws IOException {
        Edited file = edited.get(name);
        byte[] data = Files.readAllBytes(folders.fileOf(name));
        assetManager.deleteFromCache(new MaterialKey(name));
        Material now = assetManager.loadMaterial(name);
        // The same object stays, because undo knows it.
        copyAll(now, file.shown);
        file.saved = now;
        file.data = data;
    }

    private static void copyAll(Material from, Material to) {
        copyParameters(from, to);
        to.getAdditionalRenderState().set(from.getAdditionalRenderState());
        to.setTransparent(from.isTransparent());
        to.setReceivesShadows(from.isReceivesShadows());
    }

    private static void copyParameters(Material from, Material to) {
        new ArrayList<>(to.getParams()).forEach(param -> to.clearParam(param.getName()));
        for (MatParam param : from.getParams()) {
            if (param.getValue() instanceof Texture) {
                to.setTexture(param.getName(), (Texture) param.getValue());
            } else {
                to.setParam(param.getName(), param.getVarType(), param.getValue());
            }
        }
    }

    /** Forgets all changes that were not saved. */
    void clear() {
        edited.clear();
    }

    /**
     * Gives all objects that use an edited file the same material, and decals the same values. Call it once a frame.
     *
     * @param copy true if the scene is a copy that plays. Its controls can do anything to its materials, so it gets
     *     copies of them, and only once.
     */
    void update(Spatial scene, boolean copy) {
        boolean ready = copy && playing;
        playing = copy;
        if (edited.isEmpty() || ready) {
            return;
        }
        scene.depthFirstTraversal(part -> {
            Material material = Materials.of(part);
            Edited file = material == null || material.getAssetName() == null ? null
                    : edited.get(material.getAssetName());
            if (file != null && part instanceof Decal) {
                // They keep their materials, because these decide which decal is on top.
                if (Edited.isDifferent(file.shown, material)
                        || !file.shown.getAdditionalRenderState().equals(material.getAdditionalRenderState())) {
                    copyAll(file.shown, material);
                    if (copy) {
                        SceneFiles.ownValues(material);
                    }
                }
                return;
            }
            // Parts of a batch can't have another one.
            if (file != null && file.shown != material && !(part instanceof Geometry && ((Geometry) part).isGrouped())) {
                Materials.set(part, copy ? file.shown.clone() : file.shown);
            }
        });
    }

    /**
     * Saves all files that have changed.
     *
     * @return why files were not saved, by their names. These are as they were.
     */
    Map<String, Exception> save() {
        Map<String, Exception> failures = new LinkedHashMap<>();
        for (Map.Entry<String, Edited> entry : edited.entrySet()) {
            Edited file = entry.getValue();
            if (!file.isChanged()) {
                continue;
            }
            String name = entry.getKey();
            try {
                Path path = folders.fileOf(name);
                byte[] before = path == null ? null : Files.readAllBytes(path);
                if (!Arrays.equals(before, file.data)) {
                    throw new IOException("Another program has changed the file since you began to edit it.");
                }
                Charset charset = charsetOf(before);
                byte[] now = MaterialText.change(new String(before, charset), file.saved, file.shown).getBytes(charset);
                // Everything else is still as in the file.
                Material wanted = file.saved.clone();
                copyParameters(file.shown, wanted);
                write(name, path, now, wanted);
                file.saved = wanted;
                file.data = now;
            } catch (IOException | RuntimeException ex) {
                failures.put(name, ex);
            }
        }
        return failures;
    }

    /** Old files can have comments that are not UTF-8. */
    private static Charset charsetOf(byte[] data) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException ex) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    /** Writes a new file, and returns the material that uses it. */
    Material create(String name, Path path, Material material) throws IOException {
        String title = path.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        write(name, path, MaterialText.create(title, material).getBytes(StandardCharsets.UTF_8), material);
        edited.remove(name);
        return assetManager.loadMaterial(name);
    }

    private void write(String name, Path path, byte[] data, Material wanted) throws IOException {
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
        for (MatParam param : new ArrayList<>(copy.getParams())) {
            if (MaterialText.MADE_BY_ENGINE.contains(param.getName())) {
                copy.clearParam(param.getName());
            } else if (param.getValue() instanceof Texture && ((Texture) param.getValue()).getKey() instanceof TextureKey) {
                // Material files make mip maps whenever they are used, and models only leave that to the renderer.
                Texture texture = ((Texture) param.getValue()).clone();
                TextureKey key = (TextureKey) texture.getKey().clone();
                key.setGenerateMips(texture.getMinFilter().usesMipMapLevels());
                texture.setKey(key);
                copy.setTexture(param.getName(), texture);
            }
        }
        return copy;
    }
}
