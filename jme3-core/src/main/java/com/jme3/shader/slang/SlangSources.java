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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the files that a Slang program is made of, and remembers their content,
 * so that a compiled program is only used again while they are the same.
 *
 * <p>Slang looks for an import in several folders. The places where it found
 * nothing are remembered too, because a new file there would be used instead.
 */
public final class SlangSources {

    private static final byte[] MISSING = new byte[0];

    /**
     * Maps each asset name to the digest of its content.
     */
    private final Map<String, byte[]> digests = new LinkedHashMap<>();

    /**
     * Reads a file that the program needs.
     *
     * @param assetManager for reading the file (not null)
     * @param name the asset name (not null)
     * @return the content (not null)
     * @throws AssetNotFoundException if there is no such file
     */
    public byte[] load(AssetManager assetManager, String name) {
        byte[] content;
        try {
            content = read(assetManager, name);
        } catch (AssetNotFoundException ex) {
            digests.put(name, MISSING);
            throw ex;
        }
        digests.put(name, digest(content));
        return content;
    }

    /**
     * Compares the files with those that the program was compiled from. This
     * reads all of them, so that whoever watches the asset manager learns that
     * the program depends on them.
     *
     * @param assetManager for reading the files (not null)
     * @param changed receives the names of files with another content, and of
     *     new files that the compiler looked for (not null)
     * @param missing receives the names of files that are missing now (not null)
     */
    void compare(AssetManager assetManager, Collection<String> changed, Collection<String> missing) {
        for (Map.Entry<String, byte[]> entry : digests.entrySet()) {
            try {
                byte[] content = read(assetManager, entry.getKey());
                if (!Arrays.equals(digest(content), entry.getValue())) {
                    changed.add(entry.getKey());
                }
            } catch (AssetNotFoundException ex) {
                if (entry.getValue().length != 0) {
                    missing.add(entry.getKey());
                }
            }
        }
    }

    void write(DataOutput out) throws IOException {
        out.writeInt(digests.size());
        for (Map.Entry<String, byte[]> entry : digests.entrySet()) {
            out.writeUTF(entry.getKey());
            out.writeByte(entry.getValue().length);
            out.write(entry.getValue());
        }
    }

    static SlangSources read(DataInput in) throws IOException {
        SlangSources result = new SlangSources();
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            byte[] digest = new byte[in.readUnsignedByte()];
            in.readFully(digest);
            result.digests.put(name, digest);
        }
        return result;
    }

    private static byte[] read(AssetManager assetManager, String name) {
        AssetKey<Object> key = new AssetKey<>(name);
        if (key.getExtension().equals("slang")) {
            return ((String) assetManager.loadAsset(key)).getBytes(StandardCharsets.UTF_8);
        }
        // An included file of any other type
        AssetInfo info = assetManager.locateAsset(key);
        if (info == null) {
            throw new AssetNotFoundException(name);
        }
        try (InputStream in = info.openStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int length = in.read(buffer); length != -1; length = in.read(buffer)) {
                out.write(buffer, 0, length);
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new AssetLoadException("Failed to read " + name, ex);
        }
    }

    static byte[] digest(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex); // every Java platform has it
        }
    }
}
