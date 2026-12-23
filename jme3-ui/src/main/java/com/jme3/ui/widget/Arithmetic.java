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

/**
 * Works out what is typed into a {@link NumberField}, such as "1.5 * (2 + 3)".
 */
final class Arithmetic {

    private static final int MAX_DEPTH = 200;

    private final String text;
    private int at;
    private int depth;

    private Arithmetic(String text) {
        this.text = text;
    }

    /**
     * Works out a text.
     *
     * @param text a number, or several with the signs + - * / and brackets
     * @return the result, or NaN if the text makes no sense
     */
    static double evaluate(String text) {
        Arithmetic a = new Arithmetic(text.replace(',', '.'));
        double result = a.sum();
        double finite = Double.isInfinite(result) ? Double.NaN : result;
        return a.peek() == 0 ? finite : Double.NaN;
    }

    /** Returns the next character that is no space, or 0 at the end. */
    private char peek() {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
        return at < text.length() ? text.charAt(at) : 0;
    }

    private double sum() {
        double result = product();
        for (char c = peek(); c == '+' || c == '-'; c = peek()) {
            at++;
            double next = product();
            result += c == '+' ? next : -next;
        }
        return result;
    }

    private double product() {
        double result = signed();
        for (char c = peek(); c == '*' || c == '/'; c = peek()) {
            at++;
            double next = signed();
            result = c == '*' ? result * next : result / next;
        }
        return result;
    }

    private double signed() {
        boolean minus = false;
        for (char c = peek(); c == '-' || c == '+'; c = peek()) {
            at++;
            minus ^= c == '-';
        }
        double result;
        if (peek() == '(') {
            if (++depth > MAX_DEPTH) {
                return Double.NaN;
            }
            at++;
            result = sum();
            depth--;
            if (peek() != ')') {
                return Double.NaN;
            }
            at++;
        } else {
            result = number();
        }
        return minus ? -result : result;
    }

    private double number() {
        int start = at;
        while (at < text.length() && isPart(start)) {
            at++;
        }
        try {
            return Double.parseDouble(text.substring(start, at));
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private boolean isPart(int start) {
        char c = text.charAt(at);
        boolean exponent = at > start && (text.charAt(at - 1) == 'e' || text.charAt(at - 1) == 'E');
        return c >= '0' && c <= '9' || c == '.' || at > start && (c == 'e' || c == 'E')
                || exponent && (c == '-' || c == '+');
    }
}
