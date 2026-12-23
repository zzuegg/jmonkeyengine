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
package com.jme3.editor;

import com.jme3.asset.TextureKey;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapAxis;
import com.jme3.texture.Texture.WrapMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Writes the text of j3m files. Only the values that have changed are replaced,
 * so comments, order and everything else in a file stay as the author wrote them.
 */
final class MaterialText {

    private static final String BLOCK = "MaterialParameters";
    /** The engine writes these into the material while it draws a mesh with morph targets. */
    static final Set<String> MADE_BY_ENGINE = Set.of("MorphWeights", "NumberOfMorphTargets", "NumberOfTargetsBuffers");

    /** A part of the text without comments, from one separator to the next. */
    private static final class Statement {
        private final int start;
        private final int end;
        private final int depth;
        private final String text;

        private Statement(int start, int end, int depth, String text) {
            this.start = start;
            this.end = end;
            this.depth = depth;
            this.text = text;
        }

        private boolean isValueOf(String name) {
            int colon = text.indexOf(':');
            return colon > 0 && text.substring(0, colon).trim().equals(name);
        }
    }

    private MaterialText() {
    }

    /** Writes a new file. */
    static String create(String name, Material material) {
        // These would end the name.
        String safe = name.replaceAll("[:{};/\\n]", " ").trim();
        StringBuilder text = new StringBuilder("Material " + (safe.isEmpty() ? "Material" : safe) + " : "
                + material.getMaterialDef().getAssetName() + " {\n    " + BLOCK + " {\n    }\n");
        if (material.isTransparent()) {
            text.append("    Transparent On\n");
        }
        if (material.isReceivesShadows()) {
            text.append("    ReceivesShadows On\n");
        }
        List<String> state = stateOf(material.getAdditionalRenderState());
        if (!state.isEmpty()) {
            text.append("    AdditionalRenderState {\n");
            state.forEach(line -> text.append("        ").append(line).append('\n'));
            text.append("    }\n");
        }
        text.append("}\n");
        return change(text.toString(), new Material(material.getMaterialDef()), material);
    }

    /** Writes what is not usual. If something is not known here, reading the file again finds that it is missing. */
    private static List<String> stateOf(RenderState state) {
        RenderState usual = new RenderState();
        List<String> lines = new ArrayList<>();
        if (state.isWireframe()) {
            lines.add("Wireframe On");
        }
        if (state.getFaceCullMode() != FaceCullMode.Back) {
            lines.add("FaceCull " + state.getFaceCullMode());
        }
        if (!state.isDepthWrite()) {
            lines.add("DepthWrite Off");
        }
        if (!state.isDepthTest()) {
            lines.add("DepthTest Off");
        }
        if (!state.isColorWrite()) {
            lines.add("ColorWrite Off");
        }
        if (state.getBlendMode() != BlendMode.Off) {
            lines.add("Blend " + state.getBlendMode());
        }
        if (state.getBlendEquation() != usual.getBlendEquation()) {
            lines.add("BlendEquation " + state.getBlendEquation());
        }
        if (state.getBlendEquationAlpha() != usual.getBlendEquationAlpha()) {
            lines.add("BlendEquationAlpha " + state.getBlendEquationAlpha());
        }
        if (state.isPolyOffset()) {
            lines.add("PolyOffset " + state.getPolyOffsetFactor() + " " + state.getPolyOffsetUnits());
        }
        if (state.getDepthFunc() != usual.getDepthFunc()) {
            lines.add("DepthFunc " + state.getDepthFunc());
        }
        if (state.getLineWidth() != usual.getLineWidth()) {
            lines.add("LineWidth " + state.getLineWidth());
        }
        return lines;
    }

    /**
     * Changes the parameters in a file.
     *
     * @param text the file
     * @param before what the file means now
     * @param after what it has to mean
     * @throws IllegalArgumentException if a value can't be written in such a file
     */
    static String change(String text, Material before, Material after) {
        TreeSet<String> names = new TreeSet<>();
        before.getParams().forEach(param -> names.add(param.getName()));
        after.getParams().forEach(param -> names.add(param.getName()));
        names.removeAll(MADE_BY_ENGINE);
        String result = text;
        for (String name : names) {
            MatParam old = before.getParam(name);
            MatParam now = after.getParam(name);
            if (isDifferent(old, now)) {
                result = replace(result, name, now == null || now.getValue() == null ? null : format(now));
            }
        }
        return result;
    }

    /** Tells whether a parameter has another value. */
    static boolean isDifferent(MatParam one, MatParam other) {
        Object a = one == null ? null : one.getValue();
        Object b = other == null ? null : other.getValue();
        if (a != b && a instanceof Texture && b instanceof Texture) {
            Texture first = (Texture) a;
            Texture second = (Texture) b;
            return first.getKey() == null || !first.getKey().equals(second.getKey())
                    || first.getMinFilter() != second.getMinFilter() || first.getMagFilter() != second.getMagFilter()
                    || first.getWrap(WrapAxis.S) != second.getWrap(WrapAxis.S)
                    || first.getWrap(WrapAxis.T) != second.getWrap(WrapAxis.T);
        }
        return !Objects.equals(a, b);
    }

    private static String replace(String text, String name, String value) {
        List<Statement> statements = parse(text);
        String line = text.contains("\r\n") ? "\r\n" : "\n";
        Statement block = null;
        Statement found = null;
        for (Statement s : statements) {
            if (s.depth == 1 && s.text.trim().split("\\s")[0].equals(BLOCK)) {
                block = s;
            } else if (block != null && s.depth == 2 && s.start > block.end && s.isValueOf(name)
                    && isInside(statements, block, s)) {
                // The last one counts if there are several.
                found = s;
            }
        }
        if (found != null) {
            if (value == null) {
                int from = found.start;
                int to = found.end;
                boolean alone = to < text.length() && (text.charAt(to) == '\n' || text.charAt(to) == ';');
                return text.substring(0, from) + text.substring(alone ? to + 1 : to);
            }
            int colon = text.indexOf(':', found.start);
            int end = found.start + found.text.stripTrailing().length();
            return text.substring(0, colon + 1) + ' ' + value + text.substring(end);
        }
        if (value == null) {
            return text;
        }
        String added = "        " + name + " : " + value + line;
        if (block == null) {
            int open = find('{', text, statements.isEmpty() ? 0 : statements.get(0).start) + 1;
            return text.substring(0, open) + line + "    " + BLOCK + " {" + line + added + "    }"
                    + text.substring(open);
        }
        // Before the line with the bracket that ends the block.
        int close = find('}', text, block.end);
        int start = close;
        while (start > 0 && (text.charAt(start - 1) == ' ' || text.charAt(start - 1) == '\t')) {
            start--;
        }
        boolean own = start > 0 && text.charAt(start - 1) == '\n';
        return own ? text.substring(0, start) + added + text.substring(start)
                : text.substring(0, close) + line + added + "    " + text.substring(close);
    }

    private static boolean isInside(List<Statement> statements, Statement block, Statement s) {
        for (Statement other : statements) {
            if (other.depth == 1 && other.start > block.start && other.start < s.start && !other.text.isBlank()) {
                return false;
            }
        }
        return true;
    }

    /** Finds the next bracket that is not in a comment. */
    private static int find(char bracket, String text, int from) {
        boolean comment = false;
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                comment = false;
            } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
                comment = true;
            } else if (c == bracket && !comment) {
                return i;
            }
        }
        return text.length();
    }

    /** Splits a file in the same way as the engine. */
    private static List<Statement> parse(String text) {
        List<Statement> result = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            char c = i == text.length() ? '\n' : text.charAt(i);
            boolean comment = c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/';
            if (!comment && "{};\n".indexOf(c) < 0) {
                continue;
            }
            if (!text.substring(start, i).isBlank()) {
                result.add(new Statement(start, i, depth, text.substring(start, i)));
            }
            if (comment) {
                int end = text.indexOf('\n', i);
                i = end < 0 ? text.length() : end;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
            start = i + 1;
        }
        return result;
    }

    private static String format(MatParam param) {
        Object value = param.getValue();
        if (value instanceof Texture) {
            return format(param.getName(), (Texture) value);
        } else if (value instanceof Float || value instanceof Integer || value instanceof Boolean) {
            return value.toString();
        } else if (value instanceof ColorRGBA) {
            ColorRGBA c = (ColorRGBA) value;
            return c.r + " " + c.g + " " + c.b + " " + c.a;
        } else if (value instanceof Vector2f) {
            Vector2f v = (Vector2f) value;
            return v.x + " " + v.y;
        } else if (value instanceof Vector3f) {
            Vector3f v = (Vector3f) value;
            return v.x + " " + v.y + " " + v.z;
        } else if (value instanceof Vector4f) {
            Vector4f v = (Vector4f) value;
            return v.x + " " + v.y + " " + v.z + " " + v.w;
        } else if (value instanceof Matrix3f) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 9; i++) {
                text.append(i == 0 ? "" : " ").append(((Matrix3f) value).get(i / 3, i % 3));
            }
            return text.toString();
        }
        throw new IllegalArgumentException("A material file can't hold " + param.getName() + ".");
    }

    private static String format(String name, Texture texture) {
        if (!(texture.getKey() instanceof TextureKey)) {
            throw new IllegalArgumentException("The texture of " + name
                    + " is inside of the model and not a file, so a material file can't use it.");
        }
        TextureKey key = (TextureKey) texture.getKey();
        StringBuilder text = new StringBuilder(key.isFlipY() ? "Flip " : "");
        WrapMode s = texture.getWrap(WrapAxis.S);
        WrapMode t = texture.getWrap(WrapAxis.T);
        if (s == t) {
            text.append(s == WrapMode.EdgeClamp ? "" : "Wrap" + s + ' ');
        } else {
            text.append("Wrap").append(s).append("_S Wrap").append(t).append("_T ");
        }
        if (texture.getMinFilter() != Texture.MinFilter.Trilinear) {
            text.append("Min").append(texture.getMinFilter()).append(' ');
        }
        if (texture.getMagFilter() != Texture.MagFilter.Bilinear) {
            text.append("Mag").append(texture.getMagFilter()).append(' ');
        }
        return text.append('"').append(key.getName()).append('"').toString();
    }
}
