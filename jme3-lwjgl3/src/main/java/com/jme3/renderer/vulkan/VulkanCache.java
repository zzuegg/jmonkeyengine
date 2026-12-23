/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps compiled shaders and pipelines on disk, so that they need no time in the
 * next run. Files that can't be read or written only cost that time again.
 * <p>
 * Each file starts with a checksum, because drivers may crash on damaged data.
 */
final class VulkanCache {

    private static final Logger logger = Logger.getLogger(VulkanCache.class.getName());
    private static final String EXTENSION = ".vkcache";
    private static final int CHECKSUM_SIZE = 32;
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;
    private static final long KEPT_DAYS = 90;

    /** Reads or writes the contents of a file. */
    interface Reader {
        void read(DataInputStream in) throws IOException;
    }

    interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private final Path folder;

    /**
     * @param folder where to keep the files, or null to keep nothing
     */
    VulkanCache(File folder) {
        this.folder = folder == null ? null : folder.toPath();
        clean();
    }

    boolean isEnabled() {
        return folder != null;
    }

    /** @return the name for data that depends on everything passed to the digest */
    static String name(MessageDigest digest) {
        StringBuilder name = new StringBuilder();
        byte[] bytes = digest.digest();
        for (int i = 0; i < 16; i++) {
            name.append(Character.forDigit(bytes[i] >> 4 & 15, 16)).append(Character.forDigit(bytes[i] & 15, 16));
        }
        return name.toString();
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new AssertionError(exception); // every Java platform has it
        }
    }

    /**
     * Reads a file.
     *
     * @return false if there is none, or it is damaged
     */
    boolean read(String name, Reader reader) {
        byte[] data = load(name);
        if (data == null) {
            return false;
        }
        try (DataInputStream in = new DataInputStream(
                new ByteArrayInputStream(data, CHECKSUM_SIZE, data.length - CHECKSUM_SIZE))) {
            reader.read(in);
            return true;
        } catch (IOException | RuntimeException exception) {
            logger.log(Level.FINE, "Cannot use " + name, exception);
            return false;
        }
    }

    /**
     * Reads a file as it is.
     *
     * @return the contents in native byte order, or null if there is none
     */
    ByteBuffer readBuffer(String name) {
        byte[] data = load(name);
        if (data == null) {
            return null;
        }
        int size = data.length - CHECKSUM_SIZE;
        ByteBuffer result = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        result.put(data, CHECKSUM_SIZE, size).flip();
        return result;
    }

    private byte[] load(String name) {
        if (folder == null) {
            return null;
        }
        Path file = folder.resolve(name + EXTENSION);
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            byte[] data = Files.readAllBytes(file);
            if (data.length < CHECKSUM_SIZE) {
                return null;
            }
            MessageDigest digest = digest();
            digest.update(data, CHECKSUM_SIZE, data.length - CHECKSUM_SIZE);
            byte[] checksum = digest.digest();
            for (int i = 0; i < CHECKSUM_SIZE; i++) {
                if (checksum[i] != data[i]) {
                    return null;
                }
            }
            File used = file.toFile();
            long now = System.currentTimeMillis();
            if (now - used.lastModified() > DAY_MILLIS) {
                used.setLastModified(now); // still in use, see clean()
            }
            return data;
        } catch (IOException exception) {
            logger.log(Level.FINE, "Cannot read " + file, exception);
            return null;
        }
    }

    /** Writes or replaces a file. */
    void write(String name, Writer writer) {
        if (folder == null) {
            return;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            writer.write(new DataOutputStream(bytes));
            byte[] data = bytes.toByteArray();
            Files.createDirectories(folder);
            // Another process must not find a file that is not complete.
            Path partial = Files.createTempFile(folder, "new", EXTENSION + ".part");
            try {
                try (OutputStream out = Files.newOutputStream(partial)) {
                    out.write(digest().digest(data));
                    out.write(data);
                }
                Files.move(partial, folder.resolve(name + EXTENSION), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(partial);
            }
        } catch (IOException exception) {
            logger.log(Level.FINE, "Cannot write " + name, exception);
        }
    }

    void writeBuffer(String name, ByteBuffer data) {
        byte[] bytes = new byte[data.remaining()];
        data.duplicate().get(bytes);
        write(name, out -> out.write(bytes));
    }

    /** Deletes what was not used for a long time, such as the pipelines of an older driver. */
    private void clean() {
        File[] files = folder == null ? null : folder.toFile().listFiles(
                (parent, name) -> name.endsWith(EXTENSION) || name.endsWith(EXTENSION + ".part"));
        if (files != null) {
            long oldest = System.currentTimeMillis() - KEPT_DAYS * DAY_MILLIS;
            for (File file : files) {
                if (file.lastModified() < oldest) {
                    file.delete();
                }
            }
        }
    }
}
