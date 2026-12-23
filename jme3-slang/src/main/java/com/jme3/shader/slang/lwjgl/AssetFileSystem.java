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
package com.jme3.shader.slang.lwjgl;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.Callback;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libffi.LibFFI;

/**
 * Lets the native compiler read imported and included files with the asset
 * manager. This is a native object with the ISlangFileSystem interface.
 */
final class AssetFileSystem implements AutoCloseable {

    // The interfaces this object has, as the two halves of their identifiers.
    private static final long[][] INTERFACES = {
        {0x0000000000000000L, 0x46000000000000C0L}, // ISlangUnknown
        {0x44b0485287ede0e1L, 0x39e24d8731cbf28bL}, // ISlangCastable
        {0x4BA03A4D003A09FCL, 0xAB15A963D81F60ADL}, // ISlangFileSystem
    };

    private final SlangLibrary library;
    private final AssetManager assetManager;
    private final CallbackI[] functions;
    private final PointerBuffer table;
    private final PointerBuffer object;
    private RuntimeException failure;

    AssetFileSystem(SlangLibrary library, AssetManager assetManager) {
        this.library = library;
        this.assetManager = assetManager;

        ReferenceCount referenceCount = self -> 1; // lives until it is closed
        functions = new CallbackI[]{
            (QueryInterface) this::queryInterface,
            referenceCount,
            referenceCount,
            (CastAs) this::castAs,
            (LoadFile) this::loadFile
        };
        table = MemoryUtil.memAllocPointer(functions.length);
        for (int i = 0; i < functions.length; i++) {
            // Both reference counting functions share one native callback.
            table.put(i, i == 2 ? table.get(1) : functions[i].address());
        }
        object = MemoryUtil.memAllocPointer(1);
        object.put(0, MemoryUtil.memAddress(table));
    }

    long address() {
        return MemoryUtil.memAddress(object);
    }

    /**
     * Throws the exception that the asset manager threw while the native
     * compiler was reading files, if there was one.
     */
    void rethrow() {
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public void close() {
        for (int i = 0; i < functions.length; i++) {
            if (i != 2) {
                Callback.free(table.get(i));
            }
        }
        MemoryUtil.memFree(object);
        MemoryUtil.memFree(table);
    }

    private long castAs(long self, long id) {
        long low = MemoryUtil.memGetLong(id);
        long high = MemoryUtil.memGetLong(id + Long.BYTES);
        for (long[] known : INTERFACES) {
            if (known[0] == low && known[1] == high) {
                return self;
            }
        }
        return MemoryUtil.NULL;
    }

    private int queryInterface(long self, long id, long outObject) {
        long result = castAs(self, id);
        MemoryUtil.memPutAddress(outObject, result);
        return result == MemoryUtil.NULL ? SlangLibrary.NO_INTERFACE : SlangLibrary.OK;
    }

    private int loadFile(long self, long path, long outBlob) {
        MemoryUtil.memPutAddress(outBlob, MemoryUtil.NULL);
        byte[] content;
        try {
            content = read(MemoryUtil.memUTF8(path));
        } catch (RuntimeException ex) {
            failure = ex;
            return SlangLibrary.NOT_FOUND;
        }
        if (content == null) {
            return SlangLibrary.NOT_FOUND;
        }

        ByteBuffer buffer = MemoryUtil.memAlloc(Math.max(content.length, 1));
        buffer.put(content).flip();
        MemoryUtil.memPutAddress(outBlob, library.createBlob(buffer));
        MemoryUtil.memFree(buffer);
        return SlangLibrary.OK;
    }

    private byte[] read(String path) {
        if (path.endsWith(".slang-module")) {
            return null; // Slang looks for a compiled version of each import first.
        }
        AssetKey<Object> key = new AssetKey<>(normalize(path));
        if (key.getExtension().equals("slang")) {
            // Through the loader, so that whoever watches the asset manager
            // learns that the program depends on this file.
            try {
                return ((String) assetManager.loadAsset(key)).getBytes(StandardCharsets.UTF_8);
            } catch (AssetNotFoundException ex) {
                return null; // Slang tries several folders for each import.
            }
        }
        AssetInfo info = assetManager.locateAsset(key);
        if (info == null) {
            return null;
        }
        try (InputStream in = info.openStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int length = in.read(buffer); length != -1; length = in.read(buffer)) {
                out.write(buffer, 0, length);
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new AssetLoadException("Failed to read " + path, ex);
        }
    }

    private static String normalize(String path) {
        String result = path.replace('\\', '/');
        while (result.startsWith("./")) {
            result = result.substring(2);
        }
        return result;
    }

    @FunctionalInterface
    private interface QueryInterface extends CallbackI {

        Callback.Descriptor DESCRIPTOR = new Callback.Descriptor(QueryInterface.class,
                MethodHandles.lookup(), APIUtil.apiCreateCIF(LibFFI.ffi_type_sint32,
                        LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer));

        int invoke(long self, long id, long outObject);

        @Override
        default Callback.Descriptor getDescriptor() {
            return DESCRIPTOR;
        }

        @Override
        default void callback(long result, long arguments) {
            APIUtil.apiClosureRet(result, invoke(argument(arguments, 0), argument(arguments, 1),
                    argument(arguments, 2)));
        }
    }

    @FunctionalInterface
    private interface ReferenceCount extends CallbackI {

        Callback.Descriptor DESCRIPTOR = new Callback.Descriptor(ReferenceCount.class,
                MethodHandles.lookup(), APIUtil.apiCreateCIF(LibFFI.ffi_type_uint32,
                        LibFFI.ffi_type_pointer));

        int invoke(long self);

        @Override
        default Callback.Descriptor getDescriptor() {
            return DESCRIPTOR;
        }

        @Override
        default void callback(long result, long arguments) {
            APIUtil.apiClosureRet(result, invoke(argument(arguments, 0)));
        }
    }

    @FunctionalInterface
    private interface CastAs extends CallbackI {

        Callback.Descriptor DESCRIPTOR = new Callback.Descriptor(CastAs.class,
                MethodHandles.lookup(), APIUtil.apiCreateCIF(LibFFI.ffi_type_pointer,
                        LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer));

        long invoke(long self, long id);

        @Override
        default Callback.Descriptor getDescriptor() {
            return DESCRIPTOR;
        }

        @Override
        default void callback(long result, long arguments) {
            APIUtil.apiClosureRetP(result, invoke(argument(arguments, 0), argument(arguments, 1)));
        }
    }

    @FunctionalInterface
    private interface LoadFile extends CallbackI {

        Callback.Descriptor DESCRIPTOR = new Callback.Descriptor(LoadFile.class,
                MethodHandles.lookup(), APIUtil.apiCreateCIF(LibFFI.ffi_type_sint32,
                        LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer));

        int invoke(long self, long path, long outBlob);

        @Override
        default Callback.Descriptor getDescriptor() {
            return DESCRIPTOR;
        }

        @Override
        default void callback(long result, long arguments) {
            APIUtil.apiClosureRet(result, invoke(argument(arguments, 0), argument(arguments, 1),
                    argument(arguments, 2)));
        }
    }

    private static long argument(long arguments, int index) {
        return MemoryUtil.memGetAddress(
                MemoryUtil.memGetAddress(arguments + (long) index * Long.BYTES));
    }
}
