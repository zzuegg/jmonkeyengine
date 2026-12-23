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
package com.jme3.ktx;

import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Command line tool that converts images, or all images in a folder, to KTX2 textures
 * next to them. See {@link TextureCompressor} for the options.
 */
public final class CompressTextures {

    private static final String USAGE = String.join(System.lineSeparator(),
            "Usage: CompressTextures [options] <image or folder>...",
            "  --encoding uastc|etc1s|bc  high quality (default), small files, or desktop GPUs only",
            "  --linear                   the images are data, not colors",
            "  --normal                   the images are normal maps (implies --linear)",
            "  --tiling                   the images repeat",
            "  --no-mipmaps               store the full size only",
            "  --top-row-first            for glTF files and cube maps",
            "  --effort 0..4              time spent on uastc and bc (default 2)",
            "  --quality 1..255           quality of etc1s (default 128)",
            "  --rate-distortion 0..10    smaller uastc and bc files for less quality (default 0)");

    private final TextureCompressor compressor = new TextureCompressor();
    private final List<Path> inputs = new ArrayList<>();
    private boolean linear;
    private boolean topRowFirst;

    private CompressTextures(String[] args) {
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--encoding":
                    compressor.setEncoding(TextureCompressor.Encoding.valueOf(
                            value(args, ++i).toUpperCase(Locale.ROOT)));
                    break;
                case "--linear":
                    linear = true;
                    break;
                case "--normal":
                    linear = true;
                    compressor.setNormalMap(true);
                    break;
                case "--tiling":
                    compressor.setTiling(true);
                    break;
                case "--no-mipmaps":
                    compressor.setMipmaps(false);
                    break;
                case "--top-row-first":
                    topRowFirst = true;
                    compressor.setTopRowFirst(true);
                    break;
                case "--effort":
                    compressor.setEffort(Integer.parseInt(value(args, ++i)));
                    break;
                case "--quality":
                    compressor.setEtc1sQuality(Integer.parseInt(value(args, ++i)));
                    break;
                case "--rate-distortion":
                    compressor.setRateDistortion(Float.parseFloat(value(args, ++i)));
                    break;
                default:
                    if (args[i].startsWith("--")) {
                        throw new IllegalArgumentException("Unknown option " + args[i]);
                    }
                    inputs.add(Paths.get(args[i]));
            }
        }
        if (inputs.isEmpty()) {
            throw new IllegalArgumentException("No images given");
        }
    }

    private static String value(String[] args, int index) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + args[index - 1]);
        }
        return args[index];
    }

    /**
     * Converts the given images.
     *
     * @param args the options and files
     * @throws IOException if a file can't be read or written
     */
    public static void main(String[] args) throws IOException {
        CompressTextures tool;
        try {
            tool = new CompressTextures(args);
        } catch (IllegalArgumentException exception) {
            System.err.println(exception.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }
        for (Path input : tool.inputs) {
            for (Path file : findImages(input)) {
                tool.convert(file);
            }
        }
    }

    private static List<Path> findImages(Path input) throws IOException {
        if (!Files.isDirectory(input)) {
            return List.of(input);
        }
        try (Stream<Path> files = Files.walk(input)) {
            return files.filter(file -> file.toString().toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|tga|bmp)"))
                    .sorted().collect(Collectors.toList());
        }
    }

    private void convert(Path file) throws IOException {
        Path path = file.toAbsolutePath().normalize();
        AssetManager assetManager = JmeSystem.newAssetManager(
                CompressTextures.class.getResource("/com/jme3/asset/Desktop.cfg"));
        assetManager.registerLocator(path.getParent().toString(), FileLocator.class);
        String name = path.getFileName().toString();
        Image image = assetManager.loadTexture(new TextureKey(name, !topRowFirst)).getImage();
        image.setColorSpace(linear ? ColorSpace.Linear : ColorSpace.sRGB);
        byte[] data = compressor.compress(image);
        Path output = path.resolveSibling(name.substring(0, name.lastIndexOf('.')) + ".ktx2");
        Files.write(output, data);
        System.out.println(output + ": " + Files.size(path) / 1024 + " KB to " + data.length / 1024 + " KB");
    }
}
