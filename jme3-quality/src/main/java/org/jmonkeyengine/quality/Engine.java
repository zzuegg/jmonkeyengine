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
package org.jmonkeyengine.quality;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One side of a comparison: an engine version and the renderer it uses. Written as
 * {@code version:renderer}, where the version is {@code current} for this checkout, {@code release}
 * for the latest release, or the directory of another checkout that has been built.
 */
record Engine(String version, String renderer) {

    static final String OPENGL = "LWJGL-OpenGL45";
    /** Runs the engine's own code without drawing anything. */
    static final String NO_RENDERER = "none";

    static Engine parse(String text, String defaultRenderer) {
        int colon = text.lastIndexOf(':');
        String version = colon < 0 ? text : text.substring(0, colon);
        String renderer = colon < 0 ? defaultRenderer : text.substring(colon + 1);
        return new Engine(version.isEmpty() ? "current" : version, renderer);
    }

    private String classpath() throws IOException {
        String current = System.getProperty("java.class.path");
        String release = System.getProperty("quality.classpath.release");
        if (version.equals("current")) {
            return current;
        }
        if (version.equals("release")) {
            return release;
        }
        Path checkout = Path.of(version).toAbsolutePath();
        List<String> entries = new ArrayList<>();
        try (Stream<Path> modules = Files.list(checkout)) {
            for (Path module : modules.sorted().collect(Collectors.toList())) {
                if (module.getFileName().toString().equals("jme3-quality")) {
                    continue;
                }
                for (String output : List.of("build/classes/java/main", "build/resources/main", "build/generated/slang")) {
                    if (Files.isDirectory(module.resolve(output))) {
                        entries.add(module.resolve(output).toString());
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            throw new IOException(checkout + " is not a built checkout. Run ./gradlew classes in it first");
        }
        entries.addAll(slangCompiler(checkout, current));
        // The tools themselves and the libraries, without the modules of this checkout.
        for (String entry : current.split(File.pathSeparator)) {
            if (entry.contains("jme3-quality") || !entry.contains(File.separator + "build" + File.separator)) {
                entries.add(entry);
            }
        }
        return String.join(File.pathSeparator, entries);
    }

    /** Finds the Slang compiler that a checkout uses. Without it, only its GLSL shaders would be measured. */
    private static List<String> slangCompiler(Path checkout, String current) throws IOException {
        String version = "build/generated/slang/com/jme3/shader/slang/lwjgl/slang.properties";
        Path module = checkout.resolve("jme3-slang");
        if (!Files.isRegularFile(module.resolve(version))) {
            return List.of();
        }
        Path libs = module.resolve("build/libs");
        if (Files.isDirectory(libs)) {
            try (Stream<Path> jars = Files.list(libs)) {
                String properties = Files.readString(module.resolve(version));
                List<String> own = new ArrayList<>();
                for (Path path : jars.collect(Collectors.toList())) {
                    if (path.toString().contains("-natives-")) {
                        try (JarFile jar = new JarFile(path.toFile())) {
                            String packed = jar.getManifest().getMainAttributes().getValue("Slang-Version");
                            // Older ones do not tell.
                            if (packed == null || properties.contains("version=" + packed)) {
                                own.add(path.toString());
                            }
                        }
                    }
                }
                if (!own.isEmpty()) {
                    return own;
                }
            }
        }
        for (String entry : current.split(File.pathSeparator)) {
            Path jar = Path.of(entry);
            if (entry.contains("jme3-slang") && entry.contains("-natives-")) {
                Path thisModule = jar.getParent().getParent().getParent();
                if (Files.mismatch(thisModule.resolve(version), module.resolve(version)) < 0) {
                    return List.of(entry);
                }
            }
        }
        throw new IOException(checkout + " uses another version of Slang. Run its Gradle task"
                + " :jme3-slang:slangNativesJar-<platform> first");
    }

    /** Runs a command of {@link Main} on this engine, and waits for it. */
    void run(Path log, String command, List<String> arguments) throws IOException, InterruptedException {
        List<String> line = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", classpath(), "-Xmx3g", "-XX:+UseSerialGC", "--enable-native-access=ALL-UNNAMED",
                "-Djava.awt.headless=true", Main.class.getName(), command));
        line.addAll(arguments);
        Files.createDirectories(log.toAbsolutePath().getParent());
        Process process = new ProcessBuilder(line).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        int status = process.waitFor();
        if (status != 0) {
            List<String> output = Files.readAllLines(log);
            throw new IOException(this + " failed. The end of " + log + ":\n"
                    + String.join("\n", output.subList(Math.max(0, output.size() - 40), output.size())));
        }
    }

    @Override
    public String toString() {
        return version + ":" + renderer;
    }
}
