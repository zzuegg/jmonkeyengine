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

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** A page with pictures and measurements, to look at after a run. */
final class Report {

    private final Path directory;
    private final StringBuilder body = new StringBuilder();
    private int pictures;

    Report(Path directory, String title) {
        this.directory = directory;
        body.append("<!doctype html><meta charset=utf-8><title>").append(title).append("</title><style>")
                .append("body{font:15px system-ui;margin:2em;background:#fff;color:#222}")
                .append("figure{display:inline-block;margin:.5em}img{max-width:46vw}")
                .append(".bad{color:#b00020}</style><h1>").append(title).append("</h1>\n");
    }

    void heading(String text) {
        body.append("<h2>").append(escape(text)).append("</h2>\n");
    }

    void line(String text, boolean bad) {
        body.append(bad ? "<p class=bad>" : "<p>").append(escape(text)).append("</p>\n");
    }

    void picture(String caption, BufferedImage image) throws IOException {
        String name = "picture" + pictures++ + ".png";
        Files.createDirectories(directory);
        ImageIO.write(image, "png", directory.resolve(name).toFile());
        body.append("<figure><img src=").append(name).append("><figcaption>").append(escape(caption))
                .append("</figcaption></figure>\n");
    }

    static BufferedImage heatMap(float[] values, int width, int height) {
        byte[] rgb = new byte[values.length * 3];
        for (int i = 0; i < values.length; i++) {
            float v = Math.max(0, Math.min(1, values[i]));
            rgb[3 * i] = (byte) Math.round(255 * Math.min(1, v * 3));
            rgb[3 * i + 1] = (byte) Math.round(255 * Math.max(0, Math.min(1, v * 3 - 1)));
            rgb[3 * i + 2] = (byte) Math.round(255 * Math.max(0, v * 3 - 2));
        }
        return FrameSequence.toImage(rgb, width, height);
    }

    File write() throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("index.html");
        Files.writeString(file, body);
        return file.toFile();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;");
    }
}
