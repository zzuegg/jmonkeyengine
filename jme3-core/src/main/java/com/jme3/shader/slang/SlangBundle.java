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

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.shader.UniformBlockLayout;
import com.jme3.shader.UniformBlockLayout.BaseType;
import com.jme3.shader.UniformBlockLayout.Member;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Compiled programs in one file. Precompiled programs are in a bundle next to
 * their source: those of "Shaders/Water.slang" are in "Shaders/Water.slangc".
 */
public final class SlangBundle {

    /**
     * The extension of the asset name.
     */
    public static final String EXTENSION = "slangc";

    private static final Logger logger = Logger.getLogger(SlangBundle.class.getName());
    private static final int MAGIC = 0x4A53_4C42;
    private static final int FORMAT_VERSION = 2;
    private static final BaseType[] BASE_TYPES = {BaseType.Float, BaseType.Int};

    /**
     * Maps {@link SlangKey#getId()} to a compressed program.
     */
    private final Map<String, byte[]> programs = new TreeMap<>();

    /**
     * Returns the asset name of the bundle that holds a precompiled program.
     *
     * @param key describes the program (not null)
     * @return the asset name (not null)
     */
    public static String getName(SlangKey key) {
        String file = key.getName();
        int dot = file.lastIndexOf('.');
        return (dot < 0 ? file : file.substring(0, dot)) + "." + EXTENSION;
    }

    /**
     * Loads the bundle that may hold a precompiled program.
     *
     * @param assetManager for reading the file (not null)
     * @param key describes the program (not null)
     * @return the bundle, or null if there is none that can be used
     */
    static SlangBundle load(AssetManager assetManager, SlangKey key) {
        try {
            return assetManager.loadAsset(new AssetKey<SlangBundle>(getName(key)));
        } catch (AssetNotFoundException ex) {
            return null;
        } catch (AssetLoadException ex) {
            logger.log(Level.WARNING, "Cannot use the precompiled shaders in " + getName(key), ex);
            return null;
        }
    }

    /**
     * Adds a program, or replaces the one with the same key.
     *
     * @param key describes the program (not null)
     * @param program the compiled program (not null)
     */
    public void put(SlangKey key, SlangProgram program) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            writeProgram(out, program);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Cannot store " + key.getStages(), ex);
        }
        programs.put(key.getId(), bytes.toByteArray());
    }

    /**
     * Returns a program.
     *
     * @param key describes the program (not null)
     * @return a new instance, or null if this bundle does not have it
     * @throws IOException if the data is damaged
     */
    public SlangProgram get(SlangKey key) throws IOException {
        byte[] bytes = programs.get(key.getId());
        if (bytes == null) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(
                new InflaterInputStream(new ByteArrayInputStream(bytes)))) {
            return readProgram(in);
        }
    }

    /**
     * Tests whether there are programs in a language.
     *
     * @param stages the path of each stage (not null)
     * @param languages the accepted target languages (not null)
     * @return true if there is a program for these stages, with any definitions
     */
    boolean contains(Map<ShaderType, String> stages, List<String> languages) {
        for (String language : languages) {
            String prefix = new SlangKey(stages, "", language).getId();
            for (String id : programs.keySet()) {
                if (id.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Writes all programs. The same programs always give the same bytes.
     *
     * @param stream the target, not closed by this method (not null)
     * @throws IOException if writing fails
     */
    public void write(OutputStream stream) throws IOException {
        DataOutputStream out = new DataOutputStream(stream);
        out.writeInt(MAGIC);
        out.writeInt(FORMAT_VERSION);
        out.writeInt(programs.size());
        for (Map.Entry<String, byte[]> entry : programs.entrySet()) {
            writeBytes(out, entry.getKey().getBytes(StandardCharsets.UTF_8));
            writeBytes(out, entry.getValue());
            // Detects files that were cut off or damaged.
            out.write(SlangSources.digest(entry.getValue()));
        }
        out.flush();
    }

    /**
     * Reads a bundle.
     *
     * @param stream the source, not closed by this method (not null)
     * @return a new instance (not null)
     * @throws IOException if reading fails, or the format is not supported
     */
    public static SlangBundle read(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        if (in.readInt() != MAGIC) {
            throw new IOException("This is not a bundle of Slang programs.");
        }
        int version = in.readInt();
        if (version != FORMAT_VERSION) {
            throw new IOException("Unsupported version of a Slang bundle: " + version
                    + ". Precompile the shaders again.");
        }
        SlangBundle result = new SlangBundle();
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            String id = new String(readBytes(in), StandardCharsets.UTF_8);
            byte[] program = readBytes(in);
            byte[] digest = new byte[32];
            in.readFully(digest);
            if (!Arrays.equals(digest, SlangSources.digest(program))) {
                throw new IOException("A bundle of Slang programs is damaged.");
            }
            result.programs.put(id, program);
        }
        return result;
    }

    private static void writeProgram(DataOutput out, SlangProgram program) throws IOException {
        out.writeUTF(program.getCompilerVersion());
        program.getFiles().write(out);

        out.writeInt(program.getSources().size());
        for (ShaderSource source : program.getSources()) {
            out.writeUTF(source.getType().name());
            out.writeInt(source.getGroup());
            out.writeUTF(source.getName());
            out.writeUTF(source.getLanguage());
            out.writeUTF(source.getEntryPoint());
            boolean isText = source.getByteCode() == null;
            writeBytes(out, isText ? source.getSource().getBytes(StandardCharsets.UTF_8)
                    : source.getByteCode());
        }

        out.writeInt(program.getUniformBlocks().size());
        for (UniformBlockLayout block : program.getUniformBlocks()) {
            out.writeUTF(block.getName());
            out.writeInt(block.getSize());
            out.writeInt(block.getMembers().size());
            for (Member member : block.getMembers()) {
                out.writeUTF(member.getName());
                out.writeByte(Arrays.asList(BASE_TYPES).indexOf(member.getBaseType()));
                out.writeInt(member.getRows());
                out.writeInt(member.getColumns());
                out.writeInt(member.getArrayLength());
                out.writeInt(member.getOffset());
                out.writeInt(member.getArrayStride());
                out.writeInt(member.getMatrixStride());
            }
        }
    }

    private static SlangProgram readProgram(DataInputStream in) throws IOException {
        String compilerVersion = in.readUTF();
        SlangSources files = SlangSources.read(in);

        List<ShaderSource> sources = new ArrayList<>();
        int sourceCount = in.readInt();
        for (int i = 0; i < sourceCount; i++) {
            ShaderSource source = new ShaderSource(ShaderType.valueOf(in.readUTF()));
            source.setGroup(in.readInt());
            source.setName(in.readUTF());
            String language = in.readUTF();
            source.setEntryPoint(in.readUTF());
            byte[] content = readBytes(in);
            if (language.equals(ShaderSource.SPIRV_LANGUAGE)) {
                source.setByteCode(content);
            } else {
                source.setSource(new String(content, StandardCharsets.UTF_8));
                source.setLanguage(language);
            }
            sources.add(source);
        }

        List<UniformBlockLayout> blocks = new ArrayList<>();
        int blockCount = in.readInt();
        for (int i = 0; i < blockCount; i++) {
            String name = in.readUTF();
            int size = in.readInt();
            int memberCount = in.readInt();
            List<Member> members = new ArrayList<>();
            for (int j = 0; j < memberCount; j++) {
                members.add(new Member(in.readUTF(), BASE_TYPES[in.readUnsignedByte()], in.readInt(),
                        in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt()));
            }
            blocks.add(new UniformBlockLayout(name, size, members));
        }
        return new SlangProgram(sources, blocks, files, compilerVersion);
    }

    private static void writeBytes(DataOutput out, byte[] bytes) throws IOException {
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static byte[] readBytes(DataInputStream in) throws IOException {
        int length = in.readInt();
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        // Without trusting the length, which is wrong if the file is damaged.
        for (int left = length; left > 0;) {
            int count = in.read(buffer, 0, Math.min(left, buffer.length));
            if (count < 0) {
                throw new IOException("A bundle of Slang programs ends too early.");
            }
            result.write(buffer, 0, count);
            left -= count;
        }
        return result.toByteArray();
    }
}
