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
package com.jme3.network.discovery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and writes JSON as maps, lists, strings, numbers, booleans and null.
 * Text comes from strangers, so sizes and depths are limited.
 */
final class Json {

    private static final int MAX_DEPTH = 16;

    private final String text;
    private int position;

    private Json(String text) {
        this.text = text;
    }

    /**
     * @throws IllegalArgumentException if it isn't valid JSON
     */
    static Object parse(String text) {
        Json json = new Json(text);
        Object result = json.value(0);
        json.skipSpace();
        if (json.position != text.length()) {
            throw json.error();
        }
        return result;
    }

    /** Parses an object. */
    static Map<String, Object> parseObject(String text) {
        return object(parse(text));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value) {
        if (value instanceof Map) {
            return (Map<String, Object>) value;
        }
        throw new IllegalArgumentException("Not a JSON object");
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object value) {
        if (value instanceof List) {
            return (List<Object>) value;
        }
        throw new IllegalArgumentException("Not a JSON array");
    }

    static String string(Object value) {
        if (value instanceof String) {
            return (String) value;
        }
        throw new IllegalArgumentException("Not a JSON string");
    }

    static long number(Object value) {
        if (value instanceof Number && !(value instanceof Double)) {
            return ((Number) value).longValue();
        }
        throw new IllegalArgumentException("Not a whole JSON number");
    }

    private IllegalArgumentException error() {
        return new IllegalArgumentException("Invalid JSON at character " + position);
    }

    private void skipSpace() {
        while (position < text.length() && " \t\r\n".indexOf(text.charAt(position)) >= 0) {
            position++;
        }
    }

    private char next() {
        skipSpace();
        if (position == text.length()) {
            throw error();
        }
        return text.charAt(position);
    }

    private boolean take(char c) {
        if (next() == c) {
            position++;
            return true;
        }
        return false;
    }

    private void expect(String word) {
        if (!text.startsWith(word, position)) {
            throw error();
        }
        position += word.length();
    }

    private Object value(int depth) {
        if (depth > MAX_DEPTH) {
            throw error();
        }
        switch (next()) {
            case '{':
                position++;
                Map<String, Object> map = new LinkedHashMap<>();
                if (take('}')) {
                    return map;
                }
                do {
                    if (next() != '"') {
                        throw error();
                    }
                    String key = readString();
                    if (!take(':')) {
                        throw error();
                    }
                    map.put(key, value(depth + 1));
                } while (take(','));
                if (!take('}')) {
                    throw error();
                }
                return map;
            case '[':
                position++;
                List<Object> list = new ArrayList<>();
                if (take(']')) {
                    return list;
                }
                do {
                    list.add(value(depth + 1));
                } while (take(','));
                if (!take(']')) {
                    throw error();
                }
                return list;
            case '"':
                return readString();
            case 't':
                expect("true");
                return true;
            case 'f':
                expect("false");
                return false;
            case 'n':
                expect("null");
                return null;
            default:
                return readNumber();
        }
    }

    private Number readNumber() {
        int start = position;
        while (position < text.length() && "+-.eE0123456789".indexOf(text.charAt(position)) >= 0) {
            position++;
        }
        String number = text.substring(start, position);
        try {
            if (number.length() < 19 && number.matches("-?[0-9]+")) {
                return Long.valueOf(number);
            }
            if (number.length() > 40) {
                throw error();
            }
            return Double.valueOf(number);
        } catch (NumberFormatException e) {
            throw error();
        }
    }

    private String readString() {
        position++;
        StringBuilder result = new StringBuilder();
        while (position < text.length()) {
            char c = text.charAt(position++);
            if (c == '"') {
                return result.toString();
            }
            if (c != '\\') {
                result.append(c);
                continue;
            }
            if (position == text.length()) {
                break;
            }
            c = text.charAt(position++);
            int simple = "\"\\/bfnrt".indexOf(c);
            if (simple >= 0) {
                result.append("\"\\/\b\f\n\r\t".charAt(simple));
            } else if (c == 'u' && position + 4 <= text.length()) {
                try {
                    result.append((char) Integer.parseInt(text.substring(position, position + 4), 16));
                } catch (NumberFormatException e) {
                    throw error();
                }
                position += 4;
            } else {
                throw error();
            }
        }
        throw error();
    }

    /**
     * Writes a value without any spaces, and strings exactly like the hash of
     * a Nostr event needs them.
     */
    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value instanceof String) {
            writeString((String) value, out);
        } else if (value instanceof Map) {
            char separator = '{';
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                out.append(separator);
                separator = ',';
                writeString((String) entry.getKey(), out);
                out.append(':');
                write(entry.getValue(), out);
            }
            out.append(separator == '{' ? "{}" : "}");
        } else if (value instanceof List) {
            char separator = '[';
            for (Object element : (List<?>) value) {
                out.append(separator);
                separator = ',';
                write(element, out);
            }
            out.append(separator == '[' ? "[]" : "]");
        } else {
            out.append(value);
        }
    }

    private static void writeString(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            int simple = "\"\\\b\f\n\r\t".indexOf(c);
            if (simple >= 0) {
                out.append('\\').append("\"\\bfnrt".charAt(simple));
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        out.append('"');
    }
}
