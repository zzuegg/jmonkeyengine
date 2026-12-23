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

import com.jme3.system.NativeLibraryLoader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.Library;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

/**
 * The functions of the native Slang library that the compiler needs.
 *
 * <p>Slang has a COM interface: an object starts with a pointer to a table of
 * its functions. The constants below are positions in these tables, as declared
 * in slang.h. Slang only ever appends to an interface.
 */
final class SlangLibrary {

    /**
     * The version of the native library.
     */
    static final String VERSION = readProperty("version");
    /**
     * Identifies the source code of this module. The build calculates it, so
     * that no change can be forgotten.
     */
    static final String TRANSLATOR = readProperty("translator");

    static final int OK = 0;
    static final int NOT_FOUND = 0x82000005;
    static final int NO_INTERFACE = 0x80004002;

    // ISlangUnknown
    private static final int RELEASE = 2;
    // ISlangBlob
    private static final int BLOB_GET_POINTER = 3;
    private static final int BLOB_GET_SIZE = 4;
    // IGlobalSession
    private static final int GLOBAL_CREATE_SESSION = 3;
    private static final int GLOBAL_SET_COMPILER_PATH = 5;
    // ISession
    private static final int SESSION_LOAD_MODULE_FROM_SOURCE = 5;
    private static final int SESSION_CREATE_COMPOSITE = 6;
    // IComponentType
    private static final int COMPONENT_GET_LAYOUT = 4;
    private static final int COMPONENT_GET_ENTRY_POINT_CODE = 6;
    private static final int COMPONENT_LINK = 10;
    // IModule
    private static final int MODULE_FIND_ENTRY_POINT = 17;
    private static final int MODULE_GET_ENTRY_POINT_COUNT = 18;
    private static final int MODULE_GET_ENTRY_POINT = 19;

    /**
     * SLANG_PASS_THROUGH_GLSLANG, SLANG_PASS_THROUGH_SPIRV_DIS and
     * SLANG_PASS_THROUGH_SPIRV_OPT, which are all in the slang-glslang library.
     */
    private static final int[] GLSLANG_TOOLS = {3, 4, 11};

    private static final int GLOBAL_SESSION_DESC_SIZE = 80;
    private static final int LANGUAGE_VERSION = 2026;

    private final long createBlob;
    private final long getEntryPointByIndex;
    private final long getEntryPointStage;
    private final long globalSession;

    /**
     * Unpacks and loads the library, and starts the compiler.
     */
    SlangLibrary() throws IOException {
        File folder = unpack();
        SharedLibrary library = Library.loadNative(SlangLibrary.class, "com.jme3.shader.slang",
                new File(folder, getFileNames()[0]).getAbsolutePath());
        createBlob = APIUtil.apiGetFunctionAddress(library, "slang_createBlob");
        getEntryPointByIndex
                = APIUtil.apiGetFunctionAddress(library, "spReflection_getEntryPointByIndex");
        getEntryPointStage
                = APIUtil.apiGetFunctionAddress(library, "spReflectionEntryPoint_getStage");
        long create = APIUtil.apiGetFunctionAddress(library, "slang_createGlobalSession2");

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer desc = stack.calloc(8, GLOBAL_SESSION_DESC_SIZE);
            desc.putInt(0, GLOBAL_SESSION_DESC_SIZE);
            desc.putInt(8, LANGUAGE_VERSION);
            PointerBuffer out = stack.callocPointer(1);
            int result = JNI.callPPI(MemoryUtil.memAddress(desc), MemoryUtil.memAddress(out), create);
            if (result < 0) {
                throw new IOException("Cannot start the Slang compiler: "
                        + Integer.toHexString(result));
            }
            globalSession = out.get(0);

            ByteBuffer path = stack.UTF8(folder.getAbsolutePath());
            for (int tool : GLSLANG_TOOLS) {
                JNI.callPPV(globalSession, tool, MemoryUtil.memAddress(path),
                        function(globalSession, GLOBAL_SET_COMPILER_PATH));
            }
        }
    }

    /**
     * Tests whether the native library for this platform is in the classpath.
     */
    static boolean isAvailable() {
        Platform.Architecture architecture = Platform.getArchitecture();
        if (architecture != Platform.Architecture.X64
                && architecture != Platform.Architecture.ARM64) {
            return false;
        }
        for (String fileName : getFileNames()) {
            if (SlangLibrary.class.getResource(getPlatformFolder() + "/" + fileName) == null) {
                return false;
            }
        }
        return true;
    }

    private static String readProperty(String name) {
        Properties properties = new Properties();
        try (InputStream in = SlangLibrary.class.getResourceAsStream("slang.properties")) {
            properties.load(in);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        return properties.getProperty(name);
    }

    private static String getPlatformFolder() {
        boolean isArm = Platform.getArchitecture() == Platform.Architecture.ARM64;
        String architecture = isArm ? "-arm64" : "-x64";
        switch (Platform.get()) {
            case WINDOWS:
                return "windows" + architecture;
            case MACOSX:
                return "macos" + architecture;
            default:
                return "linux" + architecture;
        }
    }

    /**
     * Returns the files to unpack, the compiler first.
     */
    private static String[] getFileNames() {
        switch (Platform.get()) {
            case WINDOWS:
                return new String[]{"slang-compiler.dll", "slang-glslang.dll"};
            case MACOSX:
                return new String[]{"libslang-compiler.dylib",
                    "libslang-glslang-" + VERSION + ".dylib"};
            default:
                return new String[]{"libslang-compiler.so", "libslang-glslang-" + VERSION + ".so"};
        }
    }

    private static File unpack() throws IOException {
        File folder = NativeLibraryLoader.getExtractionFolder();
        if (!NativeLibraryLoader.isExtractNativeLibraries()) {
            return folder;
        }
        // The compiler library has no version in its name.
        folder = new File(folder, "slang-" + VERSION);
        Files.createDirectories(folder.toPath());
        for (String fileName : getFileNames()) {
            File file = new File(folder, fileName);
            if (file.isFile()) {
                continue;
            }
            String resource = getPlatformFolder() + "/" + fileName;
            try (InputStream in = SlangLibrary.class.getResourceAsStream(resource)) {
                if (in == null) {
                    throw new IOException("Missing native library " + resource);
                }
                // Another process must not find a file that is not complete.
                Path partial = Files.createTempFile(folder.toPath(), fileName, ".part");
                Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(partial, file.toPath(), StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException ex) {
                    Files.delete(partial);
                    if (!file.isFile()) { // otherwise another process was faster
                        throw ex;
                    }
                }
            }
            file.deleteOnExit();
        }
        return folder;
    }

    private static long function(long object, int index) {
        long table = MemoryUtil.memGetAddress(object);
        return MemoryUtil.memGetAddress(table + (long) index * Long.BYTES);
    }

    static void release(long object) {
        if (object != MemoryUtil.NULL) {
            JNI.callPI(object, function(object, RELEASE));
        }
    }

    /**
     * Copies data to a new blob, which the caller must release.
     */
    long createBlob(ByteBuffer data) {
        return JNI.callPPP(MemoryUtil.memAddress(data), (long) data.remaining(), createBlob);
    }

    static byte[] readBlob(long blob) {
        long pointer = JNI.callPP(blob, function(blob, BLOB_GET_POINTER));
        long size = JNI.callPP(blob, function(blob, BLOB_GET_SIZE));
        byte[] result = new byte[Math.toIntExact(size)];
        MemoryUtil.memByteBuffer(pointer, result.length).get(result);
        return result;
    }

    static String readText(long blob) {
        String text = new String(readBlob(blob), StandardCharsets.UTF_8);
        int end = text.indexOf('\0');
        return end < 0 ? text : text.substring(0, end);
    }

    int createSession(long desc, long outSession) {
        return JNI.callPPPI(globalSession, desc, outSession,
                function(globalSession, GLOBAL_CREATE_SESSION));
    }

    static long loadModule(long session, long name, long path, long source, long outDiagnostics) {
        return JNI.callPJPPPP(session, name, path, source, outDiagnostics,
                function(session, SESSION_LOAD_MODULE_FROM_SOURCE));
    }

    static int createComposite(long session, long components, long count, long outComposite,
            long outDiagnostics) {
        return JNI.callPPPPPI(session, components, count, outComposite, outDiagnostics,
                function(session, SESSION_CREATE_COMPOSITE));
    }

    static int link(long component, long outLinked, long outDiagnostics) {
        return JNI.callPPPI(component, outLinked, outDiagnostics,
                function(component, COMPONENT_LINK));
    }

    static int getEntryPointCode(long component, long index, long outCode, long outDiagnostics) {
        return JNI.callPPPPPI(component, index, 0L, outCode, outDiagnostics,
                function(component, COMPONENT_GET_ENTRY_POINT_CODE));
    }

    static int findEntryPoint(long module, long name, long outEntryPoint) {
        return JNI.callPPPI(module, name, outEntryPoint,
                function(module, MODULE_FIND_ENTRY_POINT));
    }

    static int getEntryPointCount(long module) {
        return JNI.callPI(module, function(module, MODULE_GET_ENTRY_POINT_COUNT));
    }

    static int getEntryPoint(long module, int index, long outEntryPoint) {
        return JNI.callPPI(module, index, outEntryPoint, function(module, MODULE_GET_ENTRY_POINT));
    }

    /**
     * Returns the SlangStage of an entry point, or 0 if it is unknown.
     */
    int getStage(long entryPoint) {
        long layout = JNI.callPPPP(entryPoint, 0L, MemoryUtil.NULL,
                function(entryPoint, COMPONENT_GET_LAYOUT));
        if (layout == MemoryUtil.NULL) {
            return 0;
        }
        long reflection = JNI.callPPP(layout, 0L, getEntryPointByIndex);
        return reflection == MemoryUtil.NULL ? 0 : JNI.callPI(reflection, getEntryPointStage);
    }
}
