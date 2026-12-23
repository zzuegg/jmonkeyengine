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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jmonkeyengine.quality.SceneRecorder.Mode;

/**
 * The command line of the quality tools, see README.md.
 */
public final class Main {

    private final Map<String, String> options = new HashMap<>();
    private final Path output = Path.of(System.getProperty("quality.output", "build/quality"));
    private boolean failed;

    private Main(List<String> arguments) {
        for (String argument : arguments) {
            String[] parts = argument.replaceFirst("^--", "").split("=", 2);
            options.put(parts[0], parts.length == 1 ? "true" : parts[1]);
        }
    }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 0) {
            System.err.println("Usage: compare | motion | time | assets | scenes, see jme3-quality/README.md");
            System.exit(2);
        }
        Main main = new Main(Arrays.asList(arguments).subList(1, arguments.length));
        switch (arguments[0]) {
            case "compare" -> main.compare();
            case "motion" -> main.motion();
            case "time" -> main.time();
            case "assets" -> main.assets();
            case "scenes" -> Scenes.names().forEach(System.out::println);
            // The commands below are run by the ones above, in a process of their own.
            case "record" -> SceneRecorder.record(main.recordOptions());
            case "describe" -> AssetCheck.describe(Path.of(main.options.get("out")),
                    main.options.containsKey("saved") ? Path.of(main.options.get("saved")) : null);
            default -> throw new IllegalArgumentException("Unknown command " + arguments[0]);
        }
        System.exit(main.failed ? 1 : 0);
    }

    private String option(String name, String defaultValue) {
        return options.getOrDefault(name, defaultValue);
    }

    private int option(String name, int defaultValue) {
        return Integer.parseInt(option(name, Integer.toString(defaultValue)));
    }

    private float limit(String name, float defaultValue) {
        return Float.parseFloat(option(name, Float.toString(defaultValue)));
    }

    private RecordOptions recordOptions() {
        String[] size = option("size", "480x270").split("x");
        List<String> scenes = Arrays.asList(option("scenes", "pbr,shadows,post,detail,character").split(","));
        List<Mode> modes = Stream.of(option("modes", "PLAY").split(",")).map(Mode::valueOf)
                .collect(Collectors.toList());
        return new RecordOptions(scenes, modes, option("renderer", Engine.OPENGL), Integer.parseInt(size[0]),
                Integer.parseInt(size[1]), option("frames", 24), option("warmup", 12), option("hold", 16),
                option("block", 10), option("fps", 60), Path.of(option("out", output.toString())));
    }

    private void record(Engine engine, RecordOptions recording) throws IOException, InterruptedException {
        Files.createDirectories(recording.output());
        engine.run(recording.output().resolve("log.txt"), "record",
                recording.withRenderer(engine.renderer()).toArguments());
    }

    /** Draws the same frames with two engines and shows where they differ. */
    private void compare() throws Exception {
        Engine a = Engine.parse(option("a", "release"), Engine.OPENGL);
        Engine b = Engine.parse(option("b", "current"), Engine.OPENGL);
        float maximumUnexplained = limit("max-unexplained", 0.001f);
        float maximumFlip = limit("max-flip", 0.02f);
        Path directory = clean("compare");
        RecordOptions recording = recordOptions().withModes(Mode.PLAY);
        record(a, recording.withOutput(directory.resolve("a")));
        record(b, recording.withOutput(directory.resolve("b")));

        Report report = new Report(directory, a + " against " + b);
        for (String scene : recording.scenes()) {
            report.heading(scene);
            FrameSequence first = FrameSequence.load(
                    SceneRecorder.sequenceFile(directory.resolve("a"), scene, Mode.PLAY));
            FrameSequence second = FrameSequence.load(
                    SceneRecorder.sequenceFile(directory.resolve("b"), scene, Mode.PLAY));
            int worst = 0;
            ImageComparison worstComparison = null;
            for (int frame : new TreeSet<>(List.of(0, first.size() / 2, first.size() - 1))) {
                ImageComparison comparison = ImageComparison.of(first.get(frame), second.get(frame),
                        first.getWidth(), first.getHeight());
                if (worstComparison == null || comparison.getFlipMean() > worstComparison.getFlipMean()) {
                    worst = frame;
                    worstComparison = comparison;
                }
            }
            result(report, scene + " (frame " + worst + ")", worstComparison.toString(),
                    worstComparison.getUnexplainedPixels() > maximumUnexplained
                    || worstComparison.getFlipMean() > maximumFlip);
            report.picture(a.toString(), first.toImage(worst));
            report.picture(b.toString(), second.toImage(worst));
            report.picture("Visible difference (FLIP)", Report.heatMap(worstComparison.getFlipMap(),
                    first.getWidth(), first.getHeight()));
        }
        System.out.println("Report: " + report.write());
    }

    /** Looks for noise, flicker and ghosting while the camera moves, and for flicker while it does not. */
    private void motion() throws Exception {
        Engine engine = Engine.parse(option("engine", "current"), Engine.OPENGL);
        int supersampling = option("supersample", 0);
        float maximumNoise = limit("max-noise", 1);
        float maximumFlicker = limit("max-flicker", 1);
        float maximumGhosting = limit("max-ghosting", 0.05f);
        Path directory = clean("motion");
        RecordOptions recording = recordOptions();
        Path played = directory.resolve("played");
        Path reference = directory.resolve("reference");
        if (supersampling > 1) {
            record(engine, recording.withModes(Mode.PLAY, Mode.STILL).withOutput(played));
            record(engine, recording.scaled(supersampling).withModes(Mode.SETTLED).withOutput(reference));
        } else {
            record(engine, recording.withModes(Mode.PLAY, Mode.STILL, Mode.SETTLED).withOutput(played));
            reference = played;
        }

        Report report = new Report(directory, "Motion of " + engine);
        report.line("Noise and flicker are in steps of 1/255. Ghosting is the opacity of earlier frames.", false);
        for (String scene : recording.scenes()) {
            report.heading(scene);
            FrameSequence play = FrameSequence.load(SceneRecorder.sequenceFile(played, scene, Mode.PLAY));
            FrameSequence settled = FrameSequence.load(SceneRecorder.sequenceFile(reference, scene, Mode.SETTLED));
            if (supersampling > 1) {
                settled = settled.downsample(supersampling);
            }
            TemporalMetrics moving = TemporalMetrics.of(settled, play);
            result(report, scene + ", moving", moving.toString(), moving.getNoise() > maximumNoise
                    || moving.getFlicker() > maximumFlicker || moving.getWorstGhosting() > maximumGhosting);

            FrameSequence still = FrameSequence.load(SceneRecorder.sequenceFile(played, scene, Mode.STILL));
            FrameSequence frozen = new FrameSequence(still.getWidth(), still.getHeight());
            for (int i = 0; i < still.size(); i++) {
                frozen.add(still.get(still.size() - 1));
            }
            TemporalMetrics standing = TemporalMetrics.of(frozen, still);
            result(report, scene + ", standing still", String.format(Locale.ROOT, "flicker %.2f (p99.9 %.2f)",
                    standing.getFlicker(), standing.getWorstFlicker()),
                    standing.getFlicker() > maximumFlicker);

            int middle = play.size() / 2;
            report.picture("Moving, frame " + middle, play.toImage(middle));
            report.picture("Reference", settled.toImage(middle));
            report.picture("Flicker while moving",
                    FrameSequence.toImage(moving.getFlickerMap(), play.getWidth(), play.getHeight()));
            report.picture("Flicker while standing still",
                    FrameSequence.toImage(standing.getFlickerMap(), play.getWidth(), play.getHeight()));
        }
        System.out.println("Report: " + report.write());
    }

    /** Measures two engines in turns, so that a slow moment of the machine affects both. */
    private void time() throws Exception {
        Engine a = Engine.parse(option("a", "release"), Engine.NO_RENDERER);
        Engine b = Engine.parse(option("b", "current"), Engine.NO_RENDERER);
        options.putIfAbsent("scenes", "crowd,shadows,character");
        options.putIfAbsent("frames", "300");
        options.putIfAbsent("warmup", "300");
        int rounds = option("rounds", 6);
        Path directory = clean("time");
        RecordOptions recording = recordOptions().withModes(Mode.TIME);
        for (int round = 0; round < rounds; round++) {
            Path first = directory.resolve((round % 2 == 0 ? "a" : "b") + round);
            Path second = directory.resolve((round % 2 == 0 ? "b" : "a") + round);
            record(round % 2 == 0 ? a : b, recording.withOutput(first));
            record(round % 2 == 0 ? b : a, recording.withOutput(second));
        }

        String kind = a.renderer().equals(Engine.NO_RENDERER) && b.renderer().equals(Engine.NO_RENDERER)
                ? "engine code only, nothing is drawn"
                : "drawing on this machine's driver. On a software renderer this says nothing about a real GPU";
        System.out.println(a + " against " + b + ", " + rounds + " runs each (" + kind + ")");
        for (String scene : recording.scenes()) {
            TimeComparison time = new TimeComparison(runs(directory, "a", scene, rounds, 1),
                    runs(directory, "b", scene, rounds, 1));
            double allocatedBefore = TimeComparison.median(runs(directory, "a", scene, rounds, 2));
            double allocatedAfter = TimeComparison.median(runs(directory, "b", scene, rounds, 2));
            System.out.printf(Locale.ROOT, "%-12s %8.3f ms -> %8.3f ms per frame, x%.3f (95%%: %.3f to %.3f) %s;"
                    + " garbage %.1f KB -> %.1f KB per frame%n", scene, time.getBefore(), time.getAfter(),
                    time.getRatio(), time.getLow(), time.getHigh(), time.getVerdict(), allocatedBefore / 1024,
                    allocatedAfter / 1024);
        }
    }

    /** Reads the median of a column of the measurements for every run of one side. */
    private static double[] runs(Path directory, String side, String scene, int rounds, int column)
            throws IOException {
        double[] result = new double[rounds];
        for (int round = 0; round < rounds; round++) {
            result[round] = TimeComparison.median(Files.readAllLines(
                    directory.resolve(side + round).resolve("times.tsv")).stream()
                    .map(line -> line.split("\t")).filter(parts -> parts[0].equals(scene))
                    .mapToDouble(parts -> Double.parseDouble(parts[column])).toArray());
        }
        return result;
    }

    /** Loads all test assets with two engines, including models that the first one saved. */
    private void assets() throws Exception {
        Engine a = Engine.parse(option("a", "release"), Engine.NO_RENDERER);
        Engine b = Engine.parse(option("b", "current"), Engine.NO_RENDERER);
        Path directory = clean("assets");
        Path first = Files.createDirectories(directory.resolve("a"));
        Path second = Files.createDirectories(directory.resolve("b"));
        String saved = "--saved=" + first.resolve("models");
        a.run(first.resolve("log.txt"), "describe", List.of("--out=" + first));
        // Again, because only now are there saved models, and to see what is not repeatable.
        Path repeated = Files.createDirectories(directory.resolve("a2"));
        a.run(repeated.resolve("log.txt"), "describe", List.of("--out=" + repeated, saved));
        b.run(second.resolve("log.txt"), "describe", List.of("--out=" + second, saved));

        Map<String, List<String>> before = byAsset(repeated.resolve("assets.txt"));
        Map<String, List<String>> after = byAsset(second.resolve("assets.txt"));
        int different = 0;
        for (Map.Entry<String, List<String>> asset : before.entrySet()) {
            List<String> now = after.getOrDefault(asset.getKey(), List.of("missing"));
            if (!now.equals(asset.getValue())) {
                different++;
                System.out.println("DIFFERENT " + asset.getKey());
                int line = 0;
                while (line < now.size() && line < asset.getValue().size()
                        && now.get(line).equals(asset.getValue().get(line))) {
                    line++;
                }
                System.out.println("  " + a + ": " + lineAt(asset.getValue(), line));
                System.out.println("  " + b + ": " + lineAt(now, line));
            }
        }
        long failures = after.values().stream().filter(lines -> lines.get(0).contains("FAILED")).count();
        System.out.println(before.size() + " assets, " + different + " load differently, " + failures
                + " do not load at all with " + b);
        failed = different > 0;
    }

    private static String lineAt(List<String> lines, int index) {
        return index < lines.size() ? lines.get(index).trim() : "(nothing)";
    }

    private static Map<String, List<String>> byAsset(Path file) throws IOException {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file)) {
            int tab = line.indexOf('\t');
            result.computeIfAbsent(line.substring(0, tab), key -> new ArrayList<>()).add(line.substring(tab + 1));
        }
        return result;
    }

    private void result(Report report, String subject, String measurements, boolean bad) {
        String line = (bad ? "FAIL " : "ok   ") + subject + ": " + measurements;
        System.out.println(line);
        report.line(line, bad);
        failed |= bad;
    }

    /** Empties the directory of an earlier run of the same command. */
    private Path clean(String command) throws IOException {
        Path directory = output.resolve(command).toAbsolutePath();
        if (Files.isDirectory(directory)) {
            try (Stream<Path> files = Files.walk(directory)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                    Files.delete(file);
                }
            }
        }
        return Files.createDirectories(directory);
    }
}
