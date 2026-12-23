/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.asset;

import com.jme3.asset.BackgroundAssetLoader.SharedKey;
import com.jme3.material.MaterialDef;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Watches the files of loaded assets, and updates the assets when a file is
 * changed.
 *
 * <p>An asset that is a {@link ReloadableAsset} is updated in place. Any other
 * asset, such as the text of a shader, is removed from the cache, and the assets
 * that were made from it are reloaded instead.
 */
final class AssetHotReloader {

    private static final Logger logger = Logger.getLogger(AssetHotReloader.class.getName());
    private static final long INTERVAL_MILLIS = 250L;
    /**
     * Missing files are looked for less often, because that takes longer.
     */
    private static final int MISSING_INTERVAL = 4;

    private static final class WatchedFile {

        private final File file;
        /**
         * The version that was loaded
         */
        private long loadedVersion;
        /**
         * The version that was found at the last check
         */
        private long foundVersion;

        WatchedFile(File file) {
            this.file = file;
            loadedVersion = file.lastModified();
            foundVersion = loadedVersion;
        }
    }

    private static final class Entry {

        private final AssetKey<?> key;
        /**
         * The assets that this one was needed for
         */
        private final Set<Entry> dependents = new LinkedHashSet<>();
        private final List<WeakReference<Object>> clones = new ArrayList<>();

        Entry(AssetKey<?> key) {
            this.key = key;
        }
    }

    private final DesktopAssetManager assetManager;
    private final Thread watcher;
    private volatile boolean stopped;

    /**
     * The assets which are being loaded by the current thread
     */
    private final ThreadLocal<ArrayDeque<AssetKey<?>>> loading = ThreadLocal.withInitial(ArrayDeque::new);

    // Guarded by "this"
    private final Map<String, WatchedFile> files = new HashMap<>();
    private final Map<SharedKey, Entry> entries = new HashMap<>();
    private final Map<String, Set<Entry>> entriesByName = new HashMap<>();
    /**
     * The names of the assets whose files have changed
     */
    private final Set<String> changed = new TreeSet<>();
    /**
     * Changed files which could not be used. They are tried again together
     * with the next change, because the error may be in another file.
     */
    private final Set<String> failed = new TreeSet<>();
    /**
     * Assets that were needed, but don't exist
     */
    private final Map<String, AssetKey<?>> missing = new HashMap<>();
    /**
     * How often each asset is being loaded at the moment
     */
    private final Map<String, Integer> loadCounts = new HashMap<>();

    AssetHotReloader(DesktopAssetManager assetManager) {
        this.assetManager = assetManager;
        watcher = new Thread(this::watch, "jME3-hot-reload");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MIN_PRIORITY);
        watcher.start();
    }

    void stop() {
        stopped = true;
        watcher.interrupt();
    }

    /**
     * Regularly compares the time stamps. Works for all kinds of file systems,
     * and with editors that replace a file instead of writing to it.
     */
    private void watch() {
        for (int check = 1; !stopped; check++) {
            try {
                Thread.sleep(INTERVAL_MILLIS);
            } catch (InterruptedException ex) {
                return;
            }
            if (check % MISSING_INTERVAL == 0) {
                findMissing();
            }
            Map<String, WatchedFile> current;
            synchronized (this) {
                current = new HashMap<>(files);
            }
            List<String> names = new ArrayList<>();
            boolean isWriting = false;
            for (Map.Entry<String, WatchedFile> entry : current.entrySet()) {
                WatchedFile watched = entry.getValue();
                long version = watched.file.lastModified();
                if (version == 0L || version == watched.loadedVersion) {
                    continue; // missing or unchanged
                }
                if (version == watched.foundVersion) {
                    names.add(entry.getKey());
                } else {
                    // Wait, because the file may still be written to
                    watched.foundVersion = version;
                    isWriting = true;
                }
            }
            // Files that are saved together are reloaded together.
            if (!isWriting && !names.isEmpty()) {
                for (String name : names) {
                    WatchedFile watched = current.get(name);
                    watched.loadedVersion = watched.foundVersion;
                }
                synchronized (this) {
                    changed.addAll(names);
                }
            }
        }
    }

    private void findMissing() {
        Map<String, AssetKey<?>> current;
        synchronized (this) {
            current = new HashMap<>(missing);
        }
        for (Map.Entry<String, AssetKey<?>> entry : current.entrySet()) {
            boolean found = false;
            try {
                found = assetManager.isLocated(entry.getValue());
            } catch (RuntimeException ex) {
                logger.log(Level.FINE, "Still can't be located: " + entry.getKey(), ex);
            }
            if (found) {
                synchronized (this) {
                    missing.remove(entry.getKey());
                    changed.add(entry.getKey());
                }
            }
        }
    }

    private Entry getEntry(AssetKey<?> key) {
        SharedKey sharedKey = new SharedKey(key);
        Entry entry = entries.get(sharedKey);
        if (entry == null) {
            entry = new Entry(key.clone());
            entries.put(sharedKey, entry);
            entriesByName.computeIfAbsent(key.getName(), name -> new LinkedHashSet<>()).add(entry);
        }
        return entry;
    }

    /**
     * Called before an asset is loaded or taken from the cache.
     */
    void begin(AssetKey<?> key) {
        loading.get().push(key);
        synchronized (this) {
            loadCounts.merge(key.getName(), 1, Integer::sum);
        }
    }

    /**
     * Called after an asset was loaded or has failed to load.
     */
    void end(AssetKey<?> key) {
        ArrayDeque<AssetKey<?>> stack = loading.get();
        stack.pop();
        AssetKey<?> parent = stack.peek();
        synchronized (this) {
            loadCounts.computeIfPresent(key.getName(), (name, count) -> count == 1 ? null : count - 1);
            Entry entry = getEntry(key);
            if (parent != null) {
                entry.dependents.add(getEntry(parent));
            }
        }
        if (parent == null) {
            loading.remove();
        }
    }

    /**
     * Called before a file is read.
     *
     * @param info the location, or null if the asset does not exist
     */
    synchronized void located(AssetKey<?> key, AssetInfo info) {
        if (info == null) {
            missing.put(key.getName(), key.clone());
            return;
        }
        missing.remove(key.getName());
        File file = info.getFile();
        if (file != null) {
            files.computeIfAbsent(key.getName(), name -> new WatchedFile(file));
        }
    }

    /**
     * Called for each clone that is given to the application.
     */
    synchronized void cloned(AssetKey<?> key, Object clone) {
        List<WeakReference<Object>> clones = getEntry(key).clones;
        clones.removeIf(reference -> reference.get() == null);
        clones.add(new WeakReference<>(clone));
    }

    private Object getFromCache(AssetKey<?> key) {
        return key.getCacheType() == null ? null : assetManager.getFromCache(key);
    }

    /**
     * Reloads what has changed. Must be called on the application thread.
     */
    void update(RenderManager renderManager) {
        // Assets to reload, material definitions first because materials use them
        List<Entry> reload = new ArrayList<>();
        Set<Entry> visited = new LinkedHashSet<>();
        Map<AssetKey<?>, Object> removed = new HashMap<>();
        Set<String> removedNames = new TreeSet<>();
        Set<String> names;
        synchronized (this) {
            names = new TreeSet<>(changed);
            // Those that are being loaded have to wait until that is finished.
            names.removeAll(loadCounts.keySet());
            if (names.isEmpty()) {
                return;
            }
            logger.log(Level.INFO, "Files have changed: {0}", names);
            changed.removeAll(names);
            names.addAll(failed);
            failed.clear();
            ArrayDeque<Entry> open = new ArrayDeque<>();
            for (String name : names) {
                open.addAll(entriesByName.getOrDefault(name, Collections.emptySet()));
            }
            while (!open.isEmpty()) {
                Entry entry = open.poll();
                if (!visited.add(entry)) {
                    continue;
                }
                Object asset = getFromCache(entry.key);
                if (asset instanceof MaterialDef) {
                    reload.add(0, entry);
                } else if (asset instanceof ReloadableAsset) {
                    reload.add(entry);
                } else {
                    removedNames.add(entry.key.getName());
                    if (asset != null) {
                        removed.put(entry.key, asset);
                    }
                    open.addAll(entry.dependents);
                }
            }
        }

        for (AssetKey<?> key : removed.keySet()) {
            assetManager.deleteFromCache(key);
        }
        boolean success = true;
        for (Entry entry : reload) {
            try {
                reload(entry, renderManager);
                logger.log(Level.INFO, "Reloaded {0}", entry.key);
                assetManager.fireAssetReloaded(entry.key);
            } catch (RuntimeException ex) {
                logger.log(Level.SEVERE, "The previous version stays in use, because the new one"
                        + " can't be used: " + entry.key, ex);
                success = false;
            }
        }
        if (reloadShaders(removedNames, renderManager)) {
            for (AssetKey<?> key : removed.keySet()) {
                assetManager.fireAssetReloaded(key);
            }
        } else {
            success = false;
            for (Map.Entry<AssetKey<?>, Object> entry : removed.entrySet()) {
                restore(entry.getKey(), entry.getValue());
            }
        }
        if (!success) {
            synchronized (this) {
                failed.addAll(names);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void restore(AssetKey<?> key, Object asset) {
        assetManager.addToCache((AssetKey<Object>) key, asset);
    }

    private void reload(Entry entry, RenderManager renderManager) {
        ReloadableAsset previous = (ReloadableAsset) getFromCache(entry.key);
        Object reloaded = assetManager.loadWithoutCache(entry.key.clone());
        for (ReloadableAsset asset : findClones(entry, renderManager)) {
            if (asset != previous) {
                try {
                    asset.reloadFrom(previous, reloaded, renderManager);
                } catch (RuntimeException ex) {
                    // The others may still work
                    logger.log(Level.SEVERE, "Can't update " + asset + " after a change of " + entry.key, ex);
                }
            }
        }
        // The asset in the cache comes last, because the others are compared to it.
        previous.reloadFrom(previous, reloaded, renderManager);
    }

    /**
     * Finds the assets that the application got from the asset manager, and
     * those in the scene. The latter can be copies made by the application.
     */
    private Collection<ReloadableAsset> findClones(Entry entry, RenderManager renderManager) {
        Set<ReloadableAsset> result = Collections.newSetFromMap(new IdentityHashMap<>());
        synchronized (this) {
            for (WeakReference<Object> reference : entry.clones) {
                Object clone = reference.get();
                if (clone instanceof ReloadableAsset) {
                    result.add((ReloadableAsset) clone);
                }
            }
        }
        List<Spatial> scenes = new ArrayList<>();
        synchronized (this) {
            // Models that are not part of a scene at the moment
            for (Entry other : entries.values()) {
                for (WeakReference<Object> reference : other.clones) {
                    Object clone = reference.get();
                    if (clone instanceof Spatial) {
                        scenes.add((Spatial) clone);
                    }
                }
            }
        }
        if (renderManager != null) {
            List<ViewPort> viewPorts = new ArrayList<>(renderManager.getPreViews());
            viewPorts.addAll(renderManager.getMainViews());
            viewPorts.addAll(renderManager.getPostViews());
            for (ViewPort viewPort : viewPorts) {
                scenes.addAll(viewPort.getScenes());
            }
        }
        SharedKey key = new SharedKey(entry.key);
        for (Spatial scene : scenes) {
            scene.depthFirstTraversal(spatial -> {
                addIfLoadedFrom(key, spatial, result);
                if (spatial instanceof Geometry && ((Geometry) spatial).getMaterial() != null) {
                    addIfLoadedFrom(key, ((Geometry) spatial).getMaterial(), result);
                }
            });
        }
        return result;
    }

    private static void addIfLoadedFrom(SharedKey key, CloneableSmartAsset asset, Set<ReloadableAsset> result) {
        if (asset.getKey() != null && key.equals(new SharedKey(asset.getKey()))) {
            result.add((ReloadableAsset) asset);
        }
    }

    /**
     * @return false if a new shader does not work
     */
    private boolean reloadShaders(Set<String> names, RenderManager renderManager) {
        if (names.isEmpty() || renderManager == null) {
            return true;
        }
        Set<MaterialDef> defs = new LinkedHashSet<>();
        synchronized (this) {
            for (Entry entry : entries.values()) {
                Object asset = getFromCache(entry.key);
                if (asset instanceof MaterialDef) {
                    defs.add((MaterialDef) asset);
                }
            }
        }
        boolean success = true;
        List<Runnable> replacements = new ArrayList<>();
        for (MaterialDef def : defs) {
            try {
                Runnable replacement = def.reloadShaders(names, renderManager);
                if (replacement != null) {
                    replacements.add(replacement);
                }
            } catch (RuntimeException ex) {
                logger.log(Level.SEVERE, "The previous shaders of " + def.getAssetName()
                        + " stay in use, because the new ones don't work", ex);
                success = false;
            }
        }
        if (success) {
            for (Runnable replacement : replacements) {
                replacement.run();
            }
            logger.log(Level.INFO, "Reloaded the shaders of {0} material definitions", replacements.size());
        }
        return success;
    }
}
