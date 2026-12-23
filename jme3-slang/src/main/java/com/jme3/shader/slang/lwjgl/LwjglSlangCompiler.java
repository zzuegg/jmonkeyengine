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

import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.UniformBlockLayout;
import com.jme3.shader.slang.SlangCompiler;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangProgram;
import com.jme3.shader.slang.SlangProgramMissingException;
import com.jme3.shader.slang.SlangSources;
import com.jme3.shader.slang.SlangVariants;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.Version;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Compiles Slang shaders with the native Slang compiler. For OpenGL, the
 * resulting SPIR-V is translated to GLSL.
 */
public class LwjglSlangCompiler implements SlangCompiler {

    private static final Logger logger = Logger.getLogger(LwjglSlangCompiler.class.getName());

    /**
     * Everything that has an influence on the result: the Slang library, the
     * code of this module that changes and translates its output, and LWJGL,
     * which contains SPIRV-Cross.
     */
    private static final String VERSION = SlangLibrary.VERSION + "-" + SlangLibrary.TRANSLATOR
            + "-lwjgl-" + Version.getVersion();

    private static final int TARGET_SPIRV = 6;
    private static final int GENERATE_SPIRV_DIRECTLY = 1 << 10;
    private static final int MATRIX_LAYOUT_COLUMN_MAJOR = 2;
    private static final int TARGET_DESC_SIZE = 48;
    private static final int SESSION_DESC_SIZE = 96;

    /**
     * The shader types in the order of the SlangStage constants.
     */
    private static final ShaderType[] STAGES = {
        null, ShaderType.Vertex, ShaderType.TessellationControl,
        ShaderType.TessellationEvaluation, ShaderType.Geometry, ShaderType.Fragment,
        ShaderType.Compute, ShaderType.RayGeneration, ShaderType.Intersection, ShaderType.AnyHit,
        ShaderType.ClosestHit, ShaderType.Miss, ShaderType.Callable, ShaderType.Mesh,
        ShaderType.Task
    };

    /**
     * Created on first use, and then kept, because starting it takes a while.
     */
    private SlangLibrary library;
    /**
     * False if there is no compiler for this platform, or if it cannot start.
     */
    private volatile boolean isSupported = SlangLibrary.isAvailable();

    @Override
    public boolean isSupported() {
        return isSupported;
    }

    @Override
    public synchronized boolean start() {
        if (library == null && isSupported) {
            try {
                SpirvReader.checkLibrary();
                library = createLibrary();
            } catch (IOException | RuntimeException | LinkageError ex) {
                isSupported = false;
                logger.log(Level.WARNING, "Cannot start the Slang compiler."
                        + " Materials use their GLSL shaders.", ex);
            }
        }
        return library != null;
    }

    /**
     * Loads and starts the native library, which tests replace.
     */
    SlangLibrary createLibrary() throws IOException {
        return new SlangLibrary();
    }

    @Override
    public String getVersion() {
        return VERSION;
    }

    @Override
    public synchronized SlangProgram compile(AssetManager assetManager, SlangKey key) {
        if (!start()) {
            throw new SlangProgramMissingException("The Slang compiler cannot run on this computer,"
                    + " and this program is not precompiled: " + SlangVariants.format(key));
        }

        List<Stage> stages;
        SlangSources files = new SlangSources();
        try (Compilation compilation = new Compilation(assetManager, key, files)) {
            stages = compilation.run();
        }

        String language = key.getTargetLanguage();
        List<ShaderSource> sources = new ArrayList<>();
        Map<String, UniformBlockLayout> blocks = new LinkedHashMap<>();
        for (Stage stage : stages) {
            ShaderSource source = new ShaderSource(stage.type);
            source.setName(stage.path);
            source.setGroup(stage.group);
            byte[] module = SpirvAttributes.simplify(stage.module);
            try (SpirvReader reader = new SpirvReader(source.getName(), module)) {
                for (UniformBlockLayout block : reader.readUniformBlocks()) {
                    blocks.merge(block.getName(), block, LwjglSlangCompiler::merge);
                }
                if (language.equals(ShaderSource.SPIRV_LANGUAGE)) {
                    source.setByteCode(module);
                } else {
                    int version = Integer.parseInt(language.substring("GLSL".length()));
                    source.setSource(reader.translate(version, isEs(language),
                            getDrawBuffer(key)));
                    source.setLanguage(language);
                }
            }
            sources.add(source);
        }
        return new SlangProgram(sources, new ArrayList<>(blocks.values()), files, getVersion());
    }

    /**
     * Finds the color buffer that the technique draws to.
     */
    private static int getDrawBuffer(SlangKey key) {
        for (String[] define : parseDefines(key.getDefines())) {
            if (define[0].equals("BOUND_DRAW_BUFFER")) {
                return Integer.parseInt(define[1].trim());
            }
        }
        return 0;
    }

    /**
     * One entry point of a program.
     */
    private static final class Stage {
        final ShaderType type;
        final int group;
        final String path;
        byte[] module;

        Stage(ShaderType type, int group, String path) {
            this.type = type;
            this.group = group;
            this.path = path;
        }
    }

    /**
     * The native objects of one compilation.
     */
    private final class Compilation implements AutoCloseable {

        private final AssetManager assetManager;
        private final SlangKey key;
        private final SlangSources files;
        private final AssetFileSystem fileSystem;
        private final MemoryStack stack = MemoryStack.stackPush();
        private final PointerBuffer out = stack.callocPointer(1);
        private final PointerBuffer diagnostics = stack.callocPointer(1);
        private final Deque<Long> objects = new ArrayDeque<>();

        Compilation(AssetManager assetManager, SlangKey key, SlangSources files) {
            this.assetManager = assetManager;
            this.key = key;
            this.files = files;
            this.fileSystem = new AssetFileSystem(library, assetManager, files);
        }

        @Override
        public void close() {
            while (!objects.isEmpty()) {
                SlangLibrary.release(objects.pop());
            }
            fileSystem.close();
            stack.pop();
        }

        List<Stage> run() {
            List<Stage> stages = new ArrayList<>();
            for (Map.Entry<ShaderType, String> entry : key.getStages().entrySet()) {
                String[] paths = SlangKey.splitPaths(entry.getValue());
                for (int i = 0; i < paths.length; i++) {
                    if (paths[i] != null) {
                        stages.add(new Stage(entry.getKey(), i, paths[i]));
                    }
                }
            }
            long session = createSession();

            Map<String, Long> modules = new LinkedHashMap<>();
            for (Stage stage : stages) {
                String file = SlangKey.getFile(stage.path);
                if (!modules.containsKey(file)) {
                    modules.put(file, loadModule(session, file));
                }
            }
            List<Long> components = new ArrayList<>(modules.values());
            for (Stage stage : stages) {
                long module = modules.get(SlangKey.getFile(stage.path));
                components.add(findEntryPoint(module, stage.type, stage.path));
            }

            PointerBuffer array = stack.mallocPointer(components.size());
            for (long component : components) {
                array.put(component);
            }
            array.flip();
            check(SlangLibrary.createComposite(session, MemoryUtil.memAddress(array),
                    array.remaining(), address(out), address(diagnostics)));
            long composite = own(out.get(0));
            check(SlangLibrary.link(composite, address(out), address(diagnostics)));
            long program = own(out.get(0));

            for (int i = 0; i < stages.size(); i++) {
                check(SlangLibrary.getEntryPointCode(program, i, address(out), address(diagnostics)));
                stages.get(i).module = SlangLibrary.readBlob(own(out.get(0)));
            }
            return stages;
        }

        private long createSession() {
            ByteBuffer target = stack.calloc(8, TARGET_DESC_SIZE);
            target.putLong(0, TARGET_DESC_SIZE);
            target.putInt(8, TARGET_SPIRV);
            target.putInt(16, GENERATE_SPIRV_DIRECTLY);

            List<String[]> macros = parseDefines(key.getDefines());
            if (key.getTargetLanguage().equals(ShaderSource.SPIRV_LANGUAGE)) {
                // Only the Vulkan renderer reads SPIR-V. GLSL shaders get the same define there.
                macros.add(new String[]{"JME_VULKAN", "1"});
            } else if (key.getTargetLanguage().equals("GLSL300")) {
                // OpenGL ES 3.0 lacks functions that all other targets have, such as Gather.
                macros.add(new String[]{"JME_GLSL300", "1"});
            }
            PointerBuffer macroArray = stack.mallocPointer(Math.max(macros.size() * 2, 1));
            for (String[] macro : macros) {
                macroArray.put(stack.UTF8(macro[0])).put(stack.UTF8(macro[1]));
            }
            macroArray.rewind();
            PointerBuffer searchPaths = stack.pointers(stack.UTF8("."));

            ByteBuffer desc = stack.calloc(8, SESSION_DESC_SIZE);
            desc.putLong(0, SESSION_DESC_SIZE);
            desc.putLong(8, MemoryUtil.memAddress(target));
            desc.putLong(16, 1L);
            desc.putInt(28, MATRIX_LAYOUT_COLUMN_MAJOR);
            desc.putLong(32, address(searchPaths));
            desc.putLong(40, 1L);
            desc.putLong(48, address(macroArray));
            desc.putLong(56, macros.size());
            desc.putLong(64, fileSystem.address());
            check(library.createSession(MemoryUtil.memAddress(desc), address(out)));
            return own(out.get(0));
        }

        private long loadModule(long session, String file) {
            byte[] bytes = files.load(assetManager, file);
            ByteBuffer content = MemoryUtil.memAlloc(Math.max(bytes.length, 1));
            content.put(bytes).flip();
            long blob = library.createBlob(content);
            MemoryUtil.memFree(content);

            ByteBuffer path = stack.UTF8(file);
            long module = SlangLibrary.loadModule(session, MemoryUtil.memAddress(path),
                    MemoryUtil.memAddress(path), blob, address(diagnostics));
            SlangLibrary.release(blob);
            check(module == MemoryUtil.NULL ? -1 : SlangLibrary.OK);
            return module; // belongs to the session
        }

        private long findEntryPoint(long module, ShaderType type, String stagePath) {
            String name = SlangKey.getEntryPoint(stagePath);
            if (name != null) {
                int result = SlangLibrary.findEntryPoint(module,
                        MemoryUtil.memAddress(stack.UTF8(name)), address(out));
                if (result < 0) {
                    throw new AssetLoadException("There is no entry point " + name + " in "
                            + SlangKey.getFile(stagePath) + ". Is it marked with [shader(...)]?");
                }
                long entryPoint = own(out.get(0));
                ShaderType actual = getType(entryPoint);
                if (actual != type) {
                    throw new AssetLoadException("The entry point " + stagePath + " is a "
                            + actual + " shader, but the technique uses it as " + type
                            + " shader.");
                }
                return entryPoint;
            }

            long found = MemoryUtil.NULL;
            boolean isAmbiguous = false;
            for (int i = 0; i < SlangLibrary.getEntryPointCount(module); i++) {
                check(SlangLibrary.getEntryPoint(module, i, address(out)));
                long entryPoint = own(out.get(0));
                if (getType(entryPoint) == type) {
                    isAmbiguous |= found != MemoryUtil.NULL;
                    found = entryPoint;
                }
            }
            if (found == MemoryUtil.NULL) {
                throw new AssetLoadException("There is no " + type + " entry point in "
                        + stagePath + ". Mark one with [shader(...)].");
            }
            if (isAmbiguous) {
                String usualName = type.name().toLowerCase(Locale.ROOT) + "Main";
                int result = SlangLibrary.findEntryPoint(module,
                        MemoryUtil.memAddress(stack.UTF8(usualName)), address(out));
                if (result < 0) {
                    throw new AssetLoadException(stagePath + " has several " + type
                            + " entry points, and none is named " + usualName
                            + ". Name one of them, as in \"" + stagePath + "#functionName\".");
                }
                found = own(out.get(0));
                if (getType(found) != type) {
                    throw new AssetLoadException("The entry point " + usualName + " in " + stagePath
                            + " is no " + type + " shader.");
                }
            }
            return found;
        }

        private ShaderType getType(long entryPoint) {
            int stage = library.getStage(entryPoint);
            return stage < STAGES.length ? STAGES[stage] : null;
        }

        private long own(long object) {
            objects.push(object);
            return object;
        }

        /**
         * Reports the messages of the compiler after a call.
         */
        private void check(int result) {
            fileSystem.rethrow();
            String text = "";
            if (diagnostics.get(0) != MemoryUtil.NULL) {
                text = SlangLibrary.readText(own(diagnostics.get(0))).trim();
                diagnostics.put(0, MemoryUtil.NULL);
            }
            if (result < 0) {
                throw new AssetLoadException("Slang cannot compile " + key.getStages().values()
                        + " with " + key.getDefines().trim().replace("\n", ", ") + ":\n" + text);
            } else if (!text.isEmpty()) {
                logger.log(Level.WARNING, "Slang messages for {0}:\n{1}",
                        new Object[]{key.getStages().values(), text});
            }
        }
    }

    /**
     * Joins the members that two stages use of the same block.
     */
    private static UniformBlockLayout merge(UniformBlockLayout a, UniformBlockLayout b) {
        Map<Integer, UniformBlockLayout.Member> members = new TreeMap<>();
        a.getMembers().forEach(member -> members.put(member.getOffset(), member));
        b.getMembers().forEach(member -> members.put(member.getOffset(), member));
        return new UniformBlockLayout(a.getName(), Math.max(a.getSize(), b.getSize()),
                new ArrayList<>(members.values()));
    }

    private static boolean isEs(String language) {
        return language.startsWith("GLSL3") && !language.equals("GLSL330");
    }

    private static long address(PointerBuffer buffer) {
        return MemoryUtil.memAddress(buffer);
    }

    /**
     * Splits lines such as "#define NAME VALUE".
     */
    static List<String[]> parseDefines(String defines) {
        List<String[]> result = new ArrayList<>();
        for (String line : defines.split("\n")) {
            if (line.startsWith("#define ")) {
                String[] parts = line.trim().split("\\s+", 3);
                result.add(new String[]{parts[1], parts.length > 2 ? parts[2] : ""});
            }
        }
        return result;
    }
}
