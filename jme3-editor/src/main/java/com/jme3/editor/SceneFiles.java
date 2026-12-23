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

import com.jme3.asset.AssetEventListener;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.asset.ModelKey;
import com.jme3.export.Savable;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryImporter;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.plugins.gltf.GltfModelKey;
import com.jme3.scene.plugins.gltf.UserDataLoader;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Reads and writes scenes without ever damaging one. The engine only logs what
 * it can't read and goes on without it, which would be lost when the scene is
 * saved. So this class watches these messages, reads everything that it writes
 * again before it replaces a file, and keeps the version before.
 */
final class SceneFiles {

    /** The end of the name of scenes that can be saved. */
    static final String ENDING = ".j3o";

    /** A scene and what could not be read of it. */
    static final class Loaded {
        final Spatial scene;
        /** What would be missing if the scene was saved. */
        final List<String> losses;

        private Loaded(Spatial scene, List<String> losses) {
            this.scene = scene;
            this.losses = List.copyOf(losses);
        }
    }

    /** A scene can't be opened or saved. The message is for the user. */
    static final class SceneFileException extends Exception {
        /** The classes that the scene needs and the editor does not have. */
        final transient List<String> missingClasses;
        /** What stops the scene from being saved, if it is only that files are missing. */
        final transient List<String> missingFiles;

        SceneFileException(String message, List<String> missingClasses, Throwable cause) {
            this(message, missingClasses, List.of(), cause);
        }

        private SceneFileException(String message, List<String> missingClasses, List<String> missingFiles,
                Throwable cause) {
            super(message, cause);
            this.missingClasses = List.copyOf(missingClasses);
            this.missingFiles = List.copyOf(missingFiles);
        }
    }

    /** Collects what the engine reports while this thread reads a scene. */
    private static final class Watch extends Handler implements AssetEventListener, AutoCloseable {
        private static final Logger IMPORTER = Logger.getLogger(BinaryImporter.class.getName());
        private static final Logger MATERIAL = Logger.getLogger(Material.class.getName());

        private final AssetManager assetManager;
        private final boolean onlyScenes;
        private final Thread thread = Thread.currentThread();
        private final List<String> losses = new ArrayList<>();
        private final List<String> missingClasses = new ArrayList<>();
        private final List<String> missingFiles = new ArrayList<>();
        private final Set<AssetKey<?>> requested = new LinkedHashSet<>();
        /** What is being loaded now: a file, and what it needs. */
        private final List<AssetKey<?>> loading = new ArrayList<>();
        private final Set<AssetKey<?>> ofOthers = new HashSet<>();

        private Watch(AssetManager assetManager, boolean onlyScenes) {
            this.assetManager = assetManager;
            this.onlyScenes = onlyScenes;
            assetManager.addAssetEventListener(this);
            IMPORTER.addHandler(this);
            MATERIAL.addHandler(this);
        }

        @Override
        public void publish(LogRecord entry) {
            if (Thread.currentThread() != thread || entry.getLevel().intValue() < Level.WARNING.intValue()) {
                return;
            }
            Throwable cause = entry.getThrown();
            String text = cause == null ? new SimpleFormatter().formatMessage(entry) : cause.toString();
            if (cause instanceof ClassNotFoundException) {
                add(missingClasses, cause.getMessage());
            } else if (IMPORTER.getName().equals(entry.getLoggerName())
                    || entry.getMessage().startsWith("The material parameter is not defined")) {
                // The other messages of materials are about how they look, and nothing gets lost.
                add(losses, text);
            }
        }

        /** The engine leaves out a missing texture, and the link to a missing material, without a warning. */
        @Override
        @SuppressWarnings("rawtypes")
        public void assetDependencyNotFound(AssetKey parent, AssetKey missing) {
            // Loaders of other formats also look for files that do not have to be there.
            if (Thread.currentThread() != thread || !onlyScenes) {
                return;
            }
            loading.remove(missing);
            if (loading.stream().allMatch(key -> key.getExtension().isEmpty() || key.getExtension().startsWith("j3"))) {
                missing(missing);
            } else {
                // The scene only has a link to such a model, so it loses nothing.
                ofOthers.add(missing);
            }
        }

        @Override
        @SuppressWarnings("rawtypes")
        public void assetRequested(AssetKey key) {
            if (Thread.currentThread() == thread) {
                requested.add(key);
                // The engine does not say when it has found something in the cache.
                if (key.getCacheType() == null || assetManager.getFromCache((AssetKey<?>) key) == null) {
                    loading.add(key);
                }
            }
        }

        @Override
        @SuppressWarnings("rawtypes")
        public void assetLoaded(AssetKey key) {
            if (Thread.currentThread() == thread) {
                loading.remove(key);
            }
        }

        /** Finds files that were deleted and are only still there because the asset manager keeps them. */
        private void checkRequested() throws IOException {
            requested.removeAll(ofOthers);
            for (AssetKey<?> key : requested) {
                AssetInfo info = assetManager.locateAsset(key);
                if (info == null) {
                    missing(key);
                } else {
                    // Some locators have opened it already.
                    info.openStream().close();
                }
            }
        }

        private void missing(AssetKey<?> key) {
            String text = "The file " + key.getName() + " is missing";
            add(missingFiles, text);
            add(losses, text);
        }

        private static void add(List<String> list, String text) {
            if (!list.contains(text)) {
                list.add(text);
            }
        }

        @Override
        public void flush() {
            // Nothing is kept back.
        }

        @Override
        public void close() {
            IMPORTER.removeHandler(this);
            MATERIAL.removeHandler(this);
            assetManager.removeAssetEventListener(this);
        }
    }

    /** Turns extras into user data. Only one, because it is a part of the key in the cache. */
    private static final UserDataLoader EXTRAS = new UserDataLoader();

    private final AssetManager assetManager;

    SceneFiles(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    /**
     * Opens a scene or model in any format that the asset manager can load.
     *
     * @param name the name for the asset manager
     * @return the scene, which nothing else uses
     * @throws SceneFileException if it can't be read at all, or if classes are
     *     missing
     */
    Loaded open(String name) throws SceneFileException {
        // Materials, textures and linked models can have changed since they were loaded.
        assetManager.clearCache();
        return load(name, keyOf(name), null);
    }

    /** Opens the automatic backup of a scene instead of the scene. */
    Loaded openAutosave(String name, Path file) throws SceneFileException {
        assetManager.clearCache();
        // The model can have another format, but its backup is always a scene.
        return load(name, new ModelKey(name + ENDING), file);
    }

    /** Loads a model as a game does that finds a link to it. */
    Spatial openLinked(ModelKey key) throws SceneFileException {
        return part(load(key.getName(), key, null));
    }

    /**
     * Loads a model to put it into another scene. This is refused if something
     * in it can't be read, because it would be missing from the scene.
     */
    Spatial openPart(String name) throws SceneFileException {
        return part(load(name, keyOf(name), null));
    }

    private static Spatial part(Loaded loaded) throws SceneFileException {
        if (!loaded.losses.isEmpty()) {
            throw new SceneFileException("Some of it can't be read: " + loaded.losses.get(0), List.of(), null);
        }
        return loaded.scene;
    }

    private Loaded load(String name, ModelKey key, Path backup) throws SceneFileException {
        try (Watch watch = new Watch(assetManager, isScene(key.getName()))) {
            Object asset;
            try {
                asset = isScene(key.getName()) ? loadFile(key, backup) : assetManager.loadModel(key);
            } catch (AssetNotFoundException ex) {
                throw new SceneFileException("The file " + ex.getMessage() + " does not exist in the asset folder.",
                        List.of(), ex);
            } catch (IOException | RuntimeException | LinkageError | StackOverflowError ex) {
                // A class can also need another one that is missing.
                checkClasses(name, watch);
                String reason = watch.losses.isEmpty() ? String.valueOf(ex.getMessage()) : watch.losses.get(0);
                throw new SceneFileException(name + " can't be read: " + reason, List.of(), ex);
            }
            checkClasses(name, watch);
            if (!(asset instanceof Spatial)) {
                throw new SceneFileException(name + " holds no scene, but a "
                        + asset.getClass().getSimpleName() + '.', List.of(), null);
            }
            return new Loaded((Spatial) asset, watch.losses);
        }
    }

    static ModelKey keyOf(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".gltf") || lower.endsWith(".glb")) {
            // Games keep in the extras what the engine does not know, and it would be missing after saving.
            GltfModelKey key = new GltfModelKey(name);
            key.setExtrasLoader(EXTRAS);
            return key;
        }
        return new ModelKey(name);
    }

    /** Reads the file itself. From the cache it would be a copy that shares its meshes. */
    private Object loadFile(ModelKey key, Path backup) throws IOException {
        if (backup != null) {
            try (InputStream in = Files.newInputStream(backup)) {
                return assetManager.loadAssetFromStream(cast(key), in);
            }
        }
        AssetInfo info = assetManager.locateAsset(key);
        if (info == null) {
            throw new AssetNotFoundException(key.getName());
        }
        try (InputStream in = info.openStream()) {
            return assetManager.loadAssetFromStream(cast(key), in);
        }
    }

    /** Files can hold other things than the key says, such as a light probe. */
    @SuppressWarnings("unchecked")
    private static AssetKey<Object> cast(ModelKey key) {
        return (AssetKey<Object>) (AssetKey<?>) key;
    }

    private static void checkClasses(String name, Watch watch) throws SceneFileException {
        if (!watch.missingClasses.isEmpty()) {
            throw new SceneFileException(name + " needs classes that the editor does not have: "
                    + String.join(", ", watch.missingClasses)
                    + ". Add the jar of the game that they belong to, and open it again.",
                    watch.missingClasses, null);
        }
    }

    /** Tells whether a file has the format that this class writes. */
    static boolean isScene(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(ENDING);
    }

    /**
     * Saves a scene. If anything goes wrong, or would get lost, the file stays
     * as it is. Its version before is kept beside it, see {@link #backupOf}.
     *
     * @param scene the scene
     * @param file the file to write or replace
     * @param accepted missing files that the user knows about. The scene keeps their names
     * @throws SceneFileException if the file was not written
     */
    void save(Spatial scene, Path file, Collection<String> accepted) throws SceneFileException {
        byte[] data;
        try {
            data = verified(scene, accepted);
        } catch (IOException | RuntimeException | LinkageError ex) {
            throw new SceneFileException("The scene can't be written: " + ex, List.of(), ex);
        }
        try {
            replace(file, data, true);
        } catch (IOException ex) {
            throw new SceneFileException(file + " can't be written: " + ex, List.of(), ex);
        }
    }

    /** Tells whether a link to a file is in a scene, or in anything that it links to. */
    static boolean hasLink(Spatial scene, String name) {
        return linksOf(scene).stream().anyMatch(key -> key.getName().equals(name));
    }

    private static Set<ModelKey> linksOf(Spatial scene) {
        Set<ModelKey> keys = new LinkedHashSet<>();
        scene.depthFirstTraversal(item -> {
            if (item instanceof AssetLinkNode) {
                keys.addAll(((AssetLinkNode) item).getAssetLoaderKeys());
            } else if (item instanceof Vegetation) {
                // The models of plants are not in the scene, but in its file.
                for (VegetationType type : ((Vegetation) item).getTypes()) {
                    for (int i = 0; i < type.getNumModels(); i++) {
                        keys.addAll(linksOf(type.getModel(i)));
                    }
                }
            }
        });
        return keys;
    }

    /** Copies a scene in the way a game gets it, so that the copy shares nothing with the scene. */
    Spatial duplicate(Spatial scene) throws IOException {
        BinaryImporter importer = BinaryImporter.getInstance();
        importer.setAssetManager(assetManager);
        Spatial copy = (Spatial) importer.load(new ByteArrayInputStream(write(scene)));
        Map<Mesh, Mesh> meshes = new IdentityHashMap<>();
        copy.depthFirstTraversal(item -> {
            if (item instanceof Geometry && ((Geometry) item).getMesh() != null && isLinked(item)) {
                // The asset manager gives the same mesh to everything that links to a model.
                Geometry geometry = (Geometry) item;
                geometry.setMesh(meshes.computeIfAbsent(geometry.getMesh(), Mesh::deepClone));
            }
            Material material = Materials.of(item);
            if (material != null && (material.getKey() != null || isLinked(item))) {
                ownValues(material);
            }
        });
        return copy;
    }

    /** Gives a material its own colors and so on, because controls of games can change these in place. */
    static void ownValues(Material material) {
        for (MatParam value : new ArrayList<>(material.getParams())) {
            Object own = copyOf(value.getValue());
            if (own != value.getValue()) {
                material.setParam(value.getName(), value.getVarType(), own);
            }
        }
    }

    private static boolean isLinked(Spatial item) {
        Spatial at = item;
        while (at != null && !(at instanceof AssetLinkNode)) {
            at = at.getParent();
        }
        return at != null;
    }

    /** Copies the kinds of values that controls change in place. */
    private static Object copyOf(Object value) {
        if (value instanceof ColorRGBA) {
            return ((ColorRGBA) value).clone();
        } else if (value instanceof Vector4f) {
            return ((Vector4f) value).clone();
        } else if (value instanceof Vector3f) {
            return ((Vector3f) value).clone();
        } else if (value instanceof Vector2f) {
            return ((Vector2f) value).clone();
        }
        return value;
    }

    /** Writes what is there now, without any check. */
    static void autosave(Spatial scene, Path backup) throws IOException {
        replace(backup, write(scene), false);
    }

    private static byte[] write(Spatial scene) throws IOException {
        // Clicks leave search trees in meshes, which only make files larger. The engine makes them when it needs them.
        scene.depthFirstTraversal(item -> {
            if (item instanceof Geometry && ((Geometry) item).getMesh() != null) {
                ((Geometry) item).getMesh().clearCollisionData();
            }
        });
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(scene, out);
        return out.toByteArray();
    }

    /** Where the automatic backup is. */
    static Path autosaveOf(Path file) {
        return file.resolveSibling('.' + file.getFileName().toString() + ".autosave");
    }

    /** Replaces a file at once, so that there is always a complete one. */
    static void replace(Path file, byte[] data, boolean keepBefore) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Path part = folder.resolve('.' + file.getFileName().toString() + ".part");
        try {
            Files.createDirectories(folder);
            try (FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer rest = ByteBuffer.wrap(data);
                while (rest.hasRemaining()) {
                    out.write(rest);
                }
                // Otherwise a power failure can leave an empty file under the new name.
                out.force(true);
            }
            if (keepBefore && Files.exists(file)) {
                Files.copy(file, backupOf(file), StandardCopyOption.REPLACE_EXISTING);
            }
            move(part, file);
        } finally {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ex) {
                Logger.getLogger(SceneFiles.class.getName()).log(Level.WARNING, "Cannot delete " + part, ex);
            }
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Where the version before the last save is. The name starts with a dot, so asset browsers don't show it. */
    static Path backupOf(Path file) {
        return file.resolveSibling('.' + file.getFileName().toString() + ".backup");
    }

    /** Turns a scene into the content of a file, and makes sure that nothing is lost. */
    private byte[] verified(Spatial scene, Collection<String> accepted) throws IOException, SceneFileException {
        for (ModelKey key : linksOf(scene)) {
            if (assetManager.getFromCache(key) == null && assetManager.locateAsset(key) == null) {
                throw new SceneFileException("The scene was not saved. It has a link to " + key.getName()
                        + ", which is missing. Put the file back, or delete the link.", List.of(), null);
            }
        }
        byte[] data = write(scene);
        try (Watch watch = new Watch(assetManager, true)) {
            BinaryImporter importer = BinaryImporter.getInstance();
            importer.setAssetManager(assetManager);
            Savable copy = importer.load(new ByteArrayInputStream(data));
            watch.checkRequested();
            List<String> losses = new ArrayList<>(watch.losses);
            losses.addAll(watch.missingClasses);
            // Something else can also be known from opening, but that is not in the scene any more.
            losses.removeIf(loss -> watch.missingFiles.contains(loss) && accepted.contains(loss));
            boolean onlyFiles = watch.missingFiles.containsAll(losses);
            if (losses.isEmpty()) {
                String difference = SceneComparison.compare(scene, copy);
                if (difference == null) {
                    return data;
                }
                losses.add(difference);
                onlyFiles = false;
            }
            throw new SceneFileException("The scene was not saved, because this would be lost: "
                    + String.join("; ", losses), List.of(), onlyFiles ? losses : List.of(), null);
        }
    }
}
