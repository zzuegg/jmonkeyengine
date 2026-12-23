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
package com.jme3.ui;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Speaks with the voice of a desktop system, by starting the program that comes with it:
 * System.Speech on Windows, "say" on macOS and "spd-say" of Speech Dispatcher on Linux. Nothing is
 * spoken if it is missing.
 */
public class SystemSpeech implements Speech, AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(SystemSpeech.class.getName());

    /** Reads one text per line. Those that start with a plus sign wait for the ones before. */
    private static final String WINDOWS =
            "[Console]::InputEncoding = New-Object System.Text.UTF8Encoding $false; Add-Type"
                + " -AssemblyName System.Speech; $s = New-Object"
                + " System.Speech.Synthesis.SpeechSynthesizer; while (($l ="
                + " [Console]::In.ReadLine()) -ne $null) { if (-not $l.StartsWith('+')) {"
                + " $s.SpeakAsyncCancelAll() }; if ($l.Length -gt 1) {"
                + " [void]$s.SpeakAsync($l.Substring(1)) } }";

    /** A command line can't be longer than about 128 KB, and nobody wants to listen for longer. */
    private static final int MOST_LETTERS = 2000;
    private static final int MOST_FAILURES = 3;

    /** A text to speak, or none to stop. */
    private static final class Line {
        /** A minus sign to interrupt or a plus sign to go on, and then the text. */
        private final String text;
        private final int turn;

        Line(String text, int turn) {
            this.text = text;
            this.turn = turn;
        }
    }

    private final LinkedBlockingDeque<Line> waiting = new LinkedBlockingDeque<>();
    private final boolean windows;
    private final boolean mac;
    /** Counts the interruptions, so that a text that is just starting can be stopped too. */
    private final AtomicInteger turn = new AtomicInteger();
    private Thread thread;
    private volatile boolean closed;
    /** The program that reads texts on Windows, or speaks the current one on macOS. */
    private volatile Process process;
    private int failures;

    /**
     * Creates a voice. Its program starts with the first text.
     */
    public SystemSpeech() {
        this(System.getProperty("os.name", ""));
    }

    SystemSpeech(String system) {
        String name = system.toLowerCase(Locale.ROOT);
        windows = name.startsWith("windows");
        mac = name.startsWith("mac");
    }

    @Override
    public synchronized void speak(String text, boolean interrupt) {
        // One line each, because that is how they are sent.
        String line = shorten(text.replaceAll("[\\s\\p{Cntrl}]+", " ").trim());
        if (closed || line.isEmpty()) {
            return;
        }
        if (interrupt) {
            interrupt();
        }
        waiting.add(new Line((interrupt ? "-" : "+") + line, turn.get()));
        if (thread == null) {
            // Starting a program can take longer than a frame.
            thread = new Thread(this::run, "Speech");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static String shorten(String text) {
        if (text.length() <= MOST_LETTERS) {
            return text;
        }
        int end = text.lastIndexOf(' ', MOST_LETTERS);
        return text.substring(0, end > MOST_LETTERS / 2 ? end : text.offsetByCodePoints(0,
                text.codePointCount(0, MOST_LETTERS) - 1));
    }

    @Override
    public synchronized void stop() {
        if (!closed && thread != null) {
            interrupt();
            waiting.add(new Line("-", turn.get()));
        }
    }

    /**
     * Stops speaking and ends the program.
     */
    @Override
    public synchronized void close() {
        if (!closed) {
            stop();
            closed = true;
            waiting.add(new Line("", turn.get()));
        }
    }

    private void interrupt() {
        turn.incrementAndGet();
        waiting.clear();
        Process now = process;
        if (mac && now != null) {
            now.destroy();
        }
    }

    private void run() {
        try {
            for (Line line = waiting.take(); !line.text.isEmpty(); line = waiting.take()) {
                try {
                    send(line);
                    failures = 0;
                } catch (IOException ex) {
                    LOGGER.log(Level.WARNING, "Could not speak: {0}", ex.getMessage());
                    if (++failures == MOST_FAILURES) {
                        // There is no such program.
                        closed = true;
                        break;
                    }
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            Process last = process;
            if (last != null) {
                last.destroy();
            }
        }
    }

    private void send(Line line) throws IOException, InterruptedException {
        String text = line.text;
        if (windows) {
            if (process == null || !process.isAlive()) {
                process = start(command(text), true);
            }
            process.getOutputStream().write((text + "\n").getBytes(StandardCharsets.UTF_8));
            process.getOutputStream().flush();
        } else if (mac) {
            if (text.length() > 1) {
                Process say = start(command(text), true);
                process = say;
                if (line.turn != turn.get()) {
                    say.destroy();
                }
                try (OutputStream out = say.getOutputStream()) {
                    out.write(text.substring(1).getBytes(StandardCharsets.UTF_8));
                } catch (IOException ex) {
                    // It was interrupted before it had read everything.
                    LOGGER.log(Level.FINE, "Speaking was interrupted", ex);
                }
                say.waitFor();
            }
        } else {
            if (text.startsWith("-")) {
                start(List.of("spd-say", "--cancel"), false).waitFor();
            }
            if (text.length() > 1) {
                start(command(text), false).waitFor();
            }
        }
    }

    /** Returns the program for a text. No shell sees the text, so it can contain anything. */
    List<String> command(String line) {
        if (windows) {
            return List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", WINDOWS);
        }
        List<String> command = new ArrayList<>();
        if (mac) {
            Collections.addAll(command, "say", "-f", "-");
        } else {
            Collections.addAll(
                    command,
                    "spd-say",
                    "--language",
                    Locale.getDefault().getLanguage(),
                    "--",
                    line.substring(1));
        }
        return command;
    }

    private static Process start(List<String> command, boolean writing) throws IOException {
        return new ProcessBuilder(command)
                .redirectOutput(Redirect.DISCARD)
                .redirectError(Redirect.DISCARD)
                .redirectInput(writing ? Redirect.PIPE : Redirect.INHERIT)
                .start();
    }
}
