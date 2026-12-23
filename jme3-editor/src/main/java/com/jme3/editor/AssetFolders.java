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
import com.jme3.asset.plugins.FileLocator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * The folders with the assets of a game. Some games have more than one, for
 * example for what several games share. If a name is in several folders, the
 * first one counts, as it does for the asset manager.
 */
final class AssetFolders {

    private static final Logger LOGGER = Logger.getLogger(AssetFolders.class.getName());

    private final AssetManager assetManager;
    private final List<Path> folders = new ArrayList<>();

    AssetFolders(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    void set(List<Path> next) {
        folders.forEach(folder -> assetManager.unregisterLocator(folder.toString(), FileLocator.class));
        folders.clear();
        next.forEach(this::add);
        assetManager.clearCache();
    }

    void add(Path folder) {
        Path full = folder.toAbsolutePath().normalize();
        if (!folders.contains(full)) {
            folders.add(full);
            assetManager.registerLocator(full.toString(), FileLocator.class);
            assetManager.clearCache();
        }
    }

    List<Path> getAll() {
        return folders;
    }

    boolean isEmpty() {
        return folders.isEmpty();
    }

    /** Returns the first folder, or null if there is none. */
    Path getFirst() {
        return folders.isEmpty() ? null : folders.get(0);
    }

    /** Returns the file of an asset. One that does not exist belongs to the first folder. */
    Path fileOf(String name) {
        for (Path folder : folders) {
            if (Files.exists(folder.resolve(name))) {
                return folder.resolve(name);
            }
        }
        return isEmpty() ? null : getFirst().resolve(name);
    }

    /** Returns the name of a file for the asset manager, or null if no game could load it. */
    String nameOf(Path file) {
        Path full = file.toAbsolutePath().normalize();
        for (Path folder : folders) {
            if (full.startsWith(folder)) {
                return folder.relativize(full).toString().replace('\\', '/');
            }
        }
        return null;
    }

    /** Returns the file that is loaded in place of this one, or null if it is this one or none. */
    Path hiding(String name, Path file) {
        Path found = fileOf(name);
        return found == null || !Files.exists(found) || isSame(found, file) ? null : found;
    }

    /** Upper and lower case can be the same file. */
    static boolean isSame(Path one, Path other) {
        try {
            return one.equals(other) || other != null && Files.exists(one) && Files.exists(other)
                    && Files.isSameFile(one, other);
        } catch (IOException ex) {
            return true;
        }
    }

    /** Returns when a file was changed, or null if it does not exist. */
    static FileTime timeOf(Path file) {
        try {
            return file == null || !Files.exists(file) ? null : Files.getLastModifiedTime(file);
        } catch (IOException ex) {
            return null;
        }
    }

    /** Lists what is in a folder of all folders together, for the library. Names of folders end with a slash. */
    List<String> list(String name) {
        Set<String> result = new TreeSet<>();
        for (Path folder : folders) {
            Path inside = folder.resolve(name);
            if (!Files.isDirectory(inside)) {
                continue;
            }
            try (Stream<Path> found = Files.list(inside)) {
                found.filter(file -> !file.getFileName().toString().startsWith(".") && !leadsBack(file))
                        .forEach(file -> result.add(file.getFileName() + (Files.isDirectory(file) ? "/" : "")));
            } catch (IOException ex) {
                LOGGER.log(Level.WARNING, "Cannot list the folder " + inside, ex);
            }
        }
        return new ArrayList<>(result);
    }

    /** Finds links to a folder that they are in, which would never end. */
    private static boolean leadsBack(Path link) {
        try {
            return Files.isSymbolicLink(link) && Files.isDirectory(link)
                    && link.toAbsolutePath().getParent().toRealPath().startsWith(link.toRealPath());
        } catch (IOException ex) {
            // Such a link leads nowhere.
            return true;
        }
    }
}
