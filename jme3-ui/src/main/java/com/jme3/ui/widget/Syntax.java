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
package com.jme3.ui.widget;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Knows the parts of a language, so that a {@link CodeEditor} can color them. It
 * looks at one line at a time and knows no grammar, which is fast and works for
 * unfinished code. For other needs, override {@link #scan}.
 */
public class Syntax {

    /**
     * What a part of a line is. The colors of the style "syntax-colors" are in
     * this order.
     */
    public enum Kind {
        /** Anything else. */
        PLAIN,
        /** A word of the language. */
        KEYWORD,
        /** The name of a type. */
        TYPE,
        /** A name in front of a bracket. */
        FUNCTION,
        /** A text or a character. */
        STRING,
        /** A number. */
        NUMBER,
        /** A comment. */
        COMMENT,
        /** An annotation, or a line for the preprocessor. */
        DIRECTIVE
    }

    /** What a line starts in. */
    private static final int CODE = 0;
    private static final int BLOCK_COMMENT = 1;
    private static final int TEXT_BLOCK = 2;

    private static final Pattern PART = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_]*"
            + "|(?:0[xX][0-9a-fA-F_]+|(?:\\d[\\d_]*\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?)[a-zA-Z]*");

    private final Set<String> keywords = new HashSet<>();
    private Pattern types = Pattern.compile("(?!)");
    private String lineComment = "";
    private String blockStart = "";
    private String blockEnd = "";
    private String quotes = "";
    private boolean textBlocks;
    private char directive;
    private boolean wholeDirective;

    /**
     * Sets the words of the language.
     *
     * @param words the words
     * @return this syntax
     */
    public Syntax setKeywords(String... words) {
        keywords.clear();
        keywords.addAll(Arrays.asList(words));
        return this;
    }

    /**
     * Sets which names are types.
     *
     * @param types a pattern for the whole name
     * @return this syntax
     */
    public Syntax setTypes(String types) {
        this.types = Pattern.compile(types);
        return this;
    }

    /**
     * Sets how comments are written.
     *
     * @param line starts a comment up to the end of the line, or an empty text
     * @param start starts a comment of any length, or an empty text
     * @param end ends that comment
     * @return this syntax
     */
    public Syntax setComments(String line, String start, String end) {
        lineComment = line;
        blockStart = start;
        blockEnd = end;
        return this;
    }

    /**
     * Sets what is around texts. A backslash protects the next character.
     *
     * @param quotes the characters that start and end a text
     * @return this syntax
     */
    public Syntax setQuotes(String quotes) {
        this.quotes = quotes;
        return this;
    }

    /**
     * Returns what starts a comment up to the end of the line.
     *
     * @return the characters, or an empty text if there are no such comments
     */
    public String getLineComment() {
        return lineComment;
    }

    /**
     * Returns the syntax of Java.
     *
     * @return a new syntax
     */
    public static Syntax java() {
        Syntax s = new Syntax().setComments("//", "/*", "*/").setQuotes("\"'").setTypes("\\p{Lu}.*").setKeywords(
                "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
                "continue", "default", "do", "double", "else", "enum", "extends", "false", "final", "finally", "float",
                "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native", "new",
                "null", "package", "private", "protected", "public", "record", "return", "short", "static", "strictfp",
                "super", "switch", "synchronized", "this", "throw", "throws", "transient", "true", "try", "var",
                "void", "volatile", "while", "yield");
        s.textBlocks = true;
        s.directive = '@';
        return s;
    }

    /**
     * Returns the syntax of shaders in GLSL and Slang.
     *
     * @return a new syntax
     */
    public static Syntax shader() {
        Syntax s = new Syntax().setComments("//", "/*", "*/").setQuotes("\"")
                .setTypes("(?:void|bool|int|uint|half|float|double|uint8_t|int16_t|uint16_t|int64_t|uint64_t)"
                        + "(?:[1-4](?:x[1-4])?)?|[biud]?vec[234]|d?mat[234](?:x[234])?|[iu]?sampler\\w+|[iu]?image\\w+"
                        + "|\\p{Lu}\\p{L}*\\p{Ll}\\w*")
                .setKeywords("associatedtype", "attribute", "break", "case", "cbuffer", "centroid", "const", "continue",
                        "default", "discard", "do", "else", "enum", "extension", "false", "flat", "for", "func",
                        "groupshared", "if", "import", "in", "inout", "interface", "invariant", "layout", "let",
                        "module", "namespace", "noperspective", "out", "precision", "property", "public", "register",
                        "return", "shared", "smooth", "static", "struct", "switch", "this", "true", "typedef",
                        "uniform", "using", "var", "varying", "while", "highp", "mediump", "lowp", "buffer",
                        "readonly", "writeonly", "coherent", "row_major", "column_major");
        s.directive = '#';
        s.wholeDirective = true;
        return s;
    }

    /**
     * Returns the syntax of JSON.
     *
     * @return a new syntax
     */
    public static Syntax json() {
        return new Syntax().setQuotes("\"").setKeywords("true", "false", "null");
    }

    /**
     * Finds out what each character of a line is.
     *
     * @param line the line
     * @param state what the line before this one has returned, or 0 for the
     *     first line
     * @param kinds gets the kind of each character; all are PLAIN at first
     * @return a number that tells the next line how it starts, for example in a
     *     comment
     */
    protected int scan(String line, int state, Kind[] kinds) {
        int at = 0;
        if (state == BLOCK_COMMENT || state == TEXT_BLOCK) {
            at = state == BLOCK_COMMENT ? end(line, 0, blockEnd) : endOfBlock(line, 0);
            Arrays.fill(kinds, 0, Math.min(at, line.length()), state == BLOCK_COMMENT ? Kind.COMMENT : Kind.STRING);
            if (at > line.length()) {
                return state;
            }
        }
        Matcher part = PART.matcher(line);
        boolean first = true;
        while (at < line.length()) {
            char c = line.charAt(at);
            if (Character.isWhitespace(c)) {
                at++;
                continue;
            }
            int from = at;
            if (starts(line, at, lineComment)) {
                Arrays.fill(kinds, at, line.length(), Kind.COMMENT);
                return CODE;
            } else if (starts(line, at, blockStart)) {
                at = end(line, at + blockStart.length(), blockEnd);
                Arrays.fill(kinds, from, Math.min(at, line.length()), Kind.COMMENT);
                if (at > line.length()) {
                    return BLOCK_COMMENT;
                }
            } else if (textBlocks && starts(line, at, "\"\"\"")) {
                at = endOfBlock(line, at + 3);
                Arrays.fill(kinds, from, Math.min(at, line.length()), Kind.STRING);
                if (at > line.length()) {
                    return TEXT_BLOCK;
                }
            } else if (quotes.indexOf(c) >= 0) {
                at = endOfText(line, at);
                Arrays.fill(kinds, from, at, Kind.STRING);
            } else if (directive != 0 && c == directive && (first || !wholeDirective)) {
                at++;
                while (at < line.length() && (Character.isLetterOrDigit(line.charAt(at))
                        || at == from + 1 && line.charAt(at) == ' ')) {
                    at++;
                }
                Arrays.fill(kinds, from, at, Kind.DIRECTIVE);
            } else if (part.region(at, line.length()).lookingAt()) {
                at = part.end();
                Arrays.fill(kinds, from, at, kindOf(line, part.group(), at));
            } else {
                at++;
            }
            first = false;
        }
        return CODE;
    }

    private Kind kindOf(String line, String word, int end) {
        if (Character.isDigit(word.charAt(0)) || word.charAt(0) == '.') {
            return Kind.NUMBER;
        }
        if (keywords.contains(word)) {
            return Kind.KEYWORD;
        }
        if (types.matcher(word).matches()) {
            return Kind.TYPE;
        }
        int next = end;
        while (next < line.length() && line.charAt(next) == ' ') {
            next++;
        }
        return next < line.length() && line.charAt(next) == '(' ? Kind.FUNCTION : Kind.PLAIN;
    }

    private static boolean starts(String line, int at, String mark) {
        return !mark.isEmpty() && line.startsWith(mark, at);
    }

    /** Finds the end of a text over several lines, whose quotes can be escaped. */
    private static int endOfBlock(String line, int from) {
        for (int i = from; i < line.length(); i++) {
            if (line.charAt(i) == '\\') {
                i++;
            } else if (line.startsWith("\"\"\"", i)) {
                return i + 3;
            }
        }
        return line.length() + 1;
    }

    /** Returns the index after a mark, or one that is too large if the line doesn't have it. */
    private static int end(String line, int from, String mark) {
        int i = line.indexOf(mark, from);
        return i < 0 ? line.length() + 1 : i + mark.length();
    }

    private static int endOfText(String line, int start) {
        char quote = line.charAt(start);
        for (int i = start + 1; i < line.length(); i++) {
            if (line.charAt(i) == '\\') {
                i++;
            } else if (line.charAt(i) == quote) {
                return i + 1;
            }
        }
        return line.length();
    }

    /** The kinds of some brackets that belong together. */
    static final List<String> BRACKETS = List.of("()", "[]", "{}");
}
