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
package jme3test.guide;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Compiles the Java examples in the guides, so that they stay correct when the
 * engine changes. Also checks the links in them to files and headings of the repository.
 *
 * <p>There are two kinds of examples:
 * <ul>
 * <li>Those that start with "public class" or an import are complete files.
 * <li>All others are statements inside a method of a SimpleApplication. What they
 * use without declaring it is listed in a comment right above the example, which
 * readers don't see: {@code <!-- given: Spatial model, float speed -->}
 * </ul>
 * A class in one example can be used by others: "public class Karts" is in the package
 * guide.karts.
 * <p>Classes of the engine are imported automatically, except those whose name exists
 * several times. These need an import in the comment, before "given", such as
 * {@code <!-- import com.jme3.ui.widget.Button; given: ... -->}.
 */
public class GuideExamplesTest {

    private static final Pattern EXAMPLE = Pattern.compile(
            "(?:<!--\\s*(?<imports>(?:import [^;]+;\\s*)*)(?:given:(?<given>.*?))?\\s*-->\\s*\\n)?"
            + "```java\\n(?<code>.*?)\\n```", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("]\\((?!https?:)([^)#\\s]*)(?:#([^)]*))?\\)");
    private static final Pattern FENCE = Pattern.compile("(?m)^\\s*```(.*)$");
    /**
     * What a guide can contain beside Java. Anything else is probably a typo that keeps an example from being compiled.
     */
    private static final Set<String> OTHER_LANGUAGES = Set.of("", "bash", "groovy", "hlsl", "css");
    private static final Pattern CLASS_NAME = Pattern.compile("(?<![.\\w])[A-Z]\\w*");

    private static final class Example extends SimpleJavaFileObject {

        private final String source;
        private final String place;
        /**
         * Added to a line of the source, gives the line in the guide.
         */
        private final int lineOffset;

        Example(String className, String source, String place, int lineOffset) {
            super(URI.create("string:///" + className.replace('.', '/') + ".java"), Kind.SOURCE);
            this.source = source;
            this.place = place;
            this.lineOffset = lineOffset;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
        }
    }

    @Test
    public void testExamplesCompile(@TempDir Path output) throws IOException {
        String classpath = System.getProperty("guides.classpath");
        assumeTrue(classpath != null, "Run this test with Gradle");
        Map<String, Set<String>> engineClasses = findEngineClasses(classpath);
        List<Example> examples = new ArrayList<>();
        for (Path guide : findGuides()) {
            examples.addAll(readExamples(guide, engineClasses));
        }
        assertFalse(examples.isEmpty());

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StringWriter messages = new StringWriter();
        boolean success = compiler.getTask(messages, null, diagnostics,
                List.of("-classpath", classpath, "-d", output.toString(), "--release", "11",
                        "-proc:none", "-Xmaxerrs", "1000"),
                null, examples).call();
        String errors = diagnostics.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                .map(GuideExamplesTest::describe)
                .collect(Collectors.joining("\n"));
        assertTrue(success, "Some examples in the guides don't compile:\n" + errors + messages);
    }

    @Test
    public void testLinks() throws IOException {
        assumeTrue(System.getProperty("guides.folder") != null, "Run this test with Gradle");
        List<String> missing = new ArrayList<>();
        for (Path guide : findGuides()) {
            Matcher matcher = LINK.matcher(readText(guide));
            while (matcher.find()) {
                Path target = matcher.group(1).isEmpty() ? guide : guide.resolveSibling(matcher.group(1));
                String anchor = matcher.group(2);
                if (!Files.exists(target) || anchor != null && !findAnchors(target).contains(anchor)) {
                    missing.add(guide.getFileName() + ": " + matcher.group());
                }
            }
        }
        assertTrue(missing.isEmpty(), "Links to missing files or headings:\n" + String.join("\n", missing));
    }

    /**
     * Names the headings of a file like GitHub does.
     */
    private static Set<String> findAnchors(Path file) throws IOException {
        return readText(file).lines()
                .filter(line -> line.matches("#+ .*"))
                .map(line -> line.replaceFirst("#+ ", "").strip().toLowerCase(Locale.ROOT)
                        .replaceAll("[^\\p{L}\\p{N} _-]", "").replace(' ', '-'))
                .collect(Collectors.toSet());
    }

    private static List<Path> findGuides() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of(System.getProperty("guides.folder")))) {
            return files.filter(file -> file.toString().endsWith(".md")).sorted().collect(Collectors.toList());
        }
    }

    private static String readText(Path file) throws IOException {
        return Files.readString(file).replace("\r\n", "\n");
    }

    private static List<Example> readExamples(Path guide, Map<String, Set<String>> engineClasses)
            throws IOException {
        List<Example> result = new ArrayList<>();
        String text = readText(guide);
        Matcher matcher = EXAMPLE.matcher(text);
        while (matcher.find()) {
            String code = matcher.group("code");
            int line = (int) text.substring(0, matcher.start("code")).lines().count() + 1;
            String name = guide.getFileName().toString().replaceAll("\\W", "_");
            boolean isComplete = code.startsWith("import ") || code.contains("public class ");
            // Other examples can import the class Karts from guide.karts.
            Matcher publicClass = Pattern.compile("public class (\\w+)").matcher(code);
            String packageName = publicClass.find()
                    ? "guide." + publicClass.group(1).toLowerCase(Locale.ROOT)
                    : "guide." + name + "_line" + line;

            String imports = matcher.group("imports") == null ? "" : matcher.group("imports");
            String given = matcher.group("given") == null ? "" : matcher.group("given");
            StringBuilder header = new StringBuilder("package " + packageName + "; import java.util.*;"
                    + " import com.jme3.app.SimpleApplication; ");
            header.append(imports.replace('\n', ' '));
            Matcher names = CLASS_NAME.matcher(given + "\n" + code);
            Set<String> used = new TreeSet<>();
            while (names.find()) {
                used.add(names.group());
            }
            used.remove("SimpleApplication");
            for (String simpleName : used) {
                Set<String> candidates = engineClasses.getOrDefault(simpleName, Set.of());
                boolean isImported = Pattern.compile("import (static )?[\\w.]+\\." + simpleName + "\\b")
                        .matcher(imports + code).find();
                if (candidates.size() == 1 && !isImported) {
                    header.append("import ").append(candidates.iterator().next()).append("; ");
                }
            }

            String className = "Example";
            String source;
            if (isComplete) {
                assertTrue(publicClass.find(0), "No public class in line " + line + " of " + guide);
                className = publicClass.group(1);
                source = header + "\n" + code;
            } else {
                header.append("public abstract class Example extends SimpleApplication { void example(")
                        .append(given.replace('\n', ' ')).append(") throws Exception {");
                source = header + "\n" + code + "\n}}";
            }
            result.add(new Example(packageName + "." + className, source, guide.getFileName().toString(), line - 2));
        }
        Matcher fences = FENCE.matcher(text);
        while (fences.find()) {
            String language = fences.group(1);
            assertTrue(language.equals("java") || OTHER_LANGUAGES.contains(language),
                    "Unknown language \"" + language + "\" in " + guide);
        }
        // Otherwise, an example would be skipped without notice.
        long count = text.lines().filter(textLine -> textLine.strip().startsWith("```java")).count();
        assertTrue(count == result.size(), "An example in " + guide + " is indented or not closed");
        return result;
    }

    private static Map<String, Set<String>> findEngineClasses(String classpath) throws IOException {
        Map<String, Set<String>> result = new TreeMap<>();
        for (String entry : classpath.split(File.pathSeparator)) {
            Path path = Path.of(entry);
            Collection<String> files;
            if (Files.isDirectory(path)) {
                try (Stream<Path> stream = Files.walk(path)) {
                    files = stream.map(file -> path.relativize(file).toString().replace(File.separatorChar, '/'))
                            .collect(Collectors.toList());
                }
            } else if (Files.exists(path)) {
                try (JarFile jar = new JarFile(path.toFile())) {
                    files = jar.stream().map(file -> file.getName()).collect(Collectors.toList());
                }
            } else {
                continue;
            }
            for (String file : files) {
                if (file.startsWith("com/jme3/") && file.endsWith(".class") && !file.contains("$")) {
                    String className = file.substring(0, file.length() - ".class".length()).replace('/', '.');
                    result.computeIfAbsent(className.substring(className.lastIndexOf('.') + 1),
                            key -> new TreeSet<>()).add(className);
                }
            }
        }
        return result;
    }

    private static String describe(Diagnostic<? extends JavaFileObject> diagnostic) {
        String message = diagnostic.getMessage(null);
        if (diagnostic.getSource() instanceof Example) {
            Example example = (Example) diagnostic.getSource();
            return example.place + ":" + (example.lineOffset + diagnostic.getLineNumber()) + ": " + message;
        }
        return message;
    }
}
