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
package com.jme3.shader.slang;

import com.jme3.system.JmeSystem;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps compiled Slang programs on disk, so that they don't have to be compiled
 * again when the application starts the next time.
 */
public final class SlangCache {

    private static final Logger logger = Logger.getLogger(SlangCache.class.getName());
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;
    private static final long KEPT_DAYS = 90;

    private static File folder;
    private static boolean isFolderChosen;
    private static boolean isCleaned;

    private SlangCache() {
    }

    /**
     * Chooses where programs are kept. The default is a folder in the storage
     * folder of the engine. Call this before the first shader is loaded.
     *
     * @param folder the folder, or null to keep no programs on disk
     * @see JmeSystem#getStorageFolder(JmeSystem.StorageFolderType)
     */
    public static synchronized void setFolder(File folder) {
        SlangCache.folder = folder;
        isFolderChosen = true;
        isCleaned = false;
    }

    /**
     * Returns the folder where programs are kept.
     *
     * @return the folder, or null if no programs are kept on disk
     */
    public static synchronized File getFolder() {
        if (!isFolderChosen) {
            isFolderChosen = true;
            try {
                File storage = JmeSystem.getStorageFolder(JmeSystem.StorageFolderType.Internal);
                folder = storage == null ? null : new File(storage, "slang-cache");
            } catch (UnsupportedOperationException ex) {
                logger.log(Level.FINE, "Compiled shaders are not kept on disk.", ex);
            }
        }
        return folder;
    }

    /**
     * Finds a program.
     *
     * @return a new instance, or null if it is not in the cache
     */
    static SlangProgram load(SlangKey key, String compilerVersion) {
        File file = getFile(key, compilerVersion);
        if (file == null || !file.isFile()) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file.toPath())) {
            SlangProgram result = SlangBundle.read(in).get(key);
            long now = System.currentTimeMillis();
            if (now - file.lastModified() > DAY_MILLIS) {
                file.setLastModified(now); // still in use, see clean()
            }
            return result;
        } catch (IOException | RuntimeException ex) {
            logger.log(Level.FINE, "Cannot use " + file, ex);
            return null;
        }
    }

    /**
     * Keeps a program. Failing to do so only costs time at the next start.
     */
    static void store(SlangKey key, SlangProgram program) {
        File file = getFile(key, program.getCompilerVersion());
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParentFile().toPath());
            // Another process must not find a file that is not complete.
            Path partial = Files.createTempFile(file.getParentFile().toPath(), "new", ".part");
            try {
                try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(partial))) {
                    SlangBundle bundle = new SlangBundle();
                    bundle.put(key, program);
                    bundle.write(out);
                }
                Files.move(partial, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(partial);
            }
            clean(file.getParentFile());
        } catch (IOException | RuntimeException ex) {
            logger.log(Level.FINE, "Cannot write " + file, ex);
        }
    }

    /**
     * Deletes programs that were not used for a long time, once per start.
     */
    private static synchronized void clean(File parent) {
        if (isCleaned) {
            return;
        }
        isCleaned = true;
        File[] files = parent.listFiles((dir, name) -> name.endsWith("." + SlangBundle.EXTENSION)
                || name.endsWith(".part"));
        if (files != null) {
            long oldest = System.currentTimeMillis() - KEPT_DAYS * DAY_MILLIS;
            for (File file : files) {
                if (file.lastModified() < oldest) {
                    file.delete();
                }
            }
        }
    }

    private static File getFile(SlangKey key, String compilerVersion) {
        File parent = getFolder();
        if (parent == null) {
            return null;
        }
        byte[] digest = SlangSources.digest(
                (compilerVersion + "\n" + key.getId()).getBytes(StandardCharsets.UTF_8));
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            name.append(String.format("%02x", digest[i]));
        }
        return new File(parent, name + "." + SlangBundle.EXTENSION);
    }
}
