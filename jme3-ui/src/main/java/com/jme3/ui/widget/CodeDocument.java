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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The lines of a {@link CodeEditor} and what was done to them. A change only
 * touches the lines that it is about, so the length of the text hardly matters.
 */
final class CodeDocument {

    private static final int MAX_STEPS = 1000;

    /** A place between two characters. */
    static final class Place implements Comparable<Place> {
        final int line;
        final int column;

        Place(int line, int column) {
            this.line = line;
            this.column = column;
        }

        @Override
        public int compareTo(Place o) {
            return line != o.line ? Integer.compare(line, o.line) : Integer.compare(column, o.column);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Place && compareTo((Place) o) == 0;
        }

        @Override
        public int hashCode() {
            return line * 31 + column;
        }

        @Override
        public String toString() {
            return line + ":" + column;
        }
    }

    /** One text in place of another. */
    private static final class Edit {
        private final Place from;
        private final String removed;
        private final String added;

        Edit(Place from, String removed, String added) {
            this.from = from;
            this.removed = removed;
            this.added = added;
        }
    }

    /** What an editor remembers beside the text. */
    static final class State {
        final Place anchor;
        final Place caret;
        final Map<Integer, String> marks;
        /** Tells apart marks that the application has set anew. */
        final int marksVersion;

        State(Place anchor, Place caret, Map<Integer, String> marks, int marksVersion) {
            this.anchor = anchor;
            this.caret = caret;
            this.marks = marks;
            this.marksVersion = marksVersion;
        }
    }

    /** What is undone at once. */
    private static final class Step {
        private final List<Edit> edits = new ArrayList<>();
        /** What the editor needs to go back to before the step, and to after it. */
        private final State before;
        private State after;

        Step(State before) {
            this.before = before;
            after = before;
        }
    }

    private final List<String> lines = new ArrayList<>(List.of(""));
    private final List<Step> undo = new ArrayList<>();
    private final List<Step> redo = new ArrayList<>();
    private Step open;
    private boolean typing;
    private Syntax syntax = new Syntax();
    /** What each line starts in, as far as that is known. */
    private int[] states = new int[1];
    private int known = 1;
    private String text = "";
    private LineListener listener = (from, to, added) -> { };

    /** Hears that a text over several lines was replaced, before it is gone, and how many line feeds the new one has. */
    @FunctionalInterface
    interface LineListener {
        void linesChanged(Place from, Place to, int added);
    }

    void setLineListener(LineListener listener) {
        this.listener = listener;
    }

    void setSyntax(Syntax syntax) {
        this.syntax = syntax;
        known = 1;
    }

    Syntax getSyntax() {
        return syntax;
    }

    /** Replaces everything and forgets the history. */
    void setText(String next) {
        lines.clear();
        lines.addAll(split(next));
        text = next;
        undo.clear();
        redo.clear();
        typing = false;
        known = 1;
    }

    private static List<String> split(String text) {
        return Arrays.asList(text.split("\n", -1));
    }

    String getText() {
        if (text == null) {
            text = String.join("\n", lines);
        }
        return text;
    }

    int getLineCount() {
        return lines.size();
    }

    String getLine(int line) {
        return lines.get(line);
    }

    Place getEnd() {
        int last = lines.size() - 1;
        return new Place(last, lines.get(last).length());
    }

    /** Returns the closest place that exists. */
    Place clamp(Place p) {
        int line = Math.max(0, Math.min(lines.size() - 1, p.line));
        return new Place(line, Math.max(0, Math.min(lines.get(line).length(), p.column)));
    }

    String getText(Place from, Place to) {
        if (from.line == to.line) {
            return lines.get(from.line).substring(from.column, to.column);
        }
        StringBuilder sb = new StringBuilder(lines.get(from.line).substring(from.column));
        for (int i = from.line + 1; i < to.line; i++) {
            sb.append('\n').append(lines.get(i));
        }
        return sb.append('\n').append(lines.get(to.line), 0, to.column).toString();
    }

    // -------------------------------------------------------------- changing

    /**
     * Starts a step that is undone at once.
     *
     * @param isTyping true if it can go on with the last one
     */
    void begin(boolean isTyping, State before) {
        if (isTyping && typing && !undo.isEmpty()) {
            open = undo.get(undo.size() - 1);
        } else {
            open = new Step(before);
            undo.add(open);
            if (undo.size() > MAX_STEPS) {
                undo.remove(0);
            }
        }
        typing = isTyping;
    }

    /** Ends the step. Returns false if nothing was done in it. */
    boolean end() {
        boolean changed = !open.edits.isEmpty();
        if (!changed) {
            undo.remove(undo.size() - 1);
        }
        open = null;
        return changed;
    }

    /** Tells what the editor goes to when the last step is done again. */
    void setAfter(State after) {
        if (!undo.isEmpty()) {
            undo.get(undo.size() - 1).after = after;
        }
    }

    /** The next typed letter starts a new step. */
    void stopTyping() {
        typing = false;
    }

    /** Puts a text in place of another one, and returns where it ends. */
    Place replace(Place from, Place to, String added) {
        String removed = getText(from, to);
        if (!removed.isEmpty() || !added.isEmpty()) {
            open.edits.add(new Edit(from, removed, added));
            redo.clear();
        }
        return apply(from, to, added);
    }

    private Place apply(Place from, Place to, String added) {
        String head = lines.get(from.line).substring(0, from.column);
        String tail = lines.get(to.line).substring(to.column);
        List<String> next = new ArrayList<>(split(added));
        int last = next.size() - 1;
        Place end = new Place(from.line + last, (last == 0 ? from.column : 0) + next.get(last).length());
        next.set(0, head + next.get(0));
        next.set(last, next.get(last) + tail);
        if (from.line == to.line && last == 0) {
            lines.set(from.line, next.get(0));
        } else {
            listener.linesChanged(from, to, last);
            lines.subList(from.line, to.line + 1).clear();
            lines.addAll(from.line, next);
        }
        known = Math.min(known, from.line + 1);
        text = null;
        return end;
    }

    /** Takes a step back. Returns what was before it, or null. */
    State undo() {
        if (undo.isEmpty()) {
            return null;
        }
        Step step = undo.remove(undo.size() - 1);
        for (int i = step.edits.size() - 1; i >= 0; i--) {
            Edit e = step.edits.get(i);
            apply(e.from, endOf(e.from, e.added), e.removed);
        }
        redo.add(step);
        typing = false;
        return step.before;
    }

    /** Does the last step that was undone again. Returns what was after it, or null. */
    State redo() {
        if (redo.isEmpty()) {
            return null;
        }
        Step step = redo.remove(redo.size() - 1);
        for (Edit e : step.edits) {
            apply(e.from, endOf(e.from, e.removed), e.added);
        }
        undo.add(step);
        typing = false;
        return step.after;
    }

    private static Place endOf(Place from, String text) {
        List<String> parts = split(text);
        int last = parts.size() - 1;
        return new Place(from.line + last, (last == 0 ? from.column : 0) + parts.get(last).length());
    }

    // --------------------------------------------------------------- reading

    /** Returns what each character of a line is. */
    Syntax.Kind[] getKinds(int line) {
        if (states.length < lines.size()) {
            states = Arrays.copyOf(states, lines.size() + lines.size() / 2);
        }
        while (known <= line) {
            // Only the end counts here, but it can't be known without the rest.
            states[known] = scan(known - 1, new Syntax.Kind[lines.get(known - 1).length()]);
            known++;
        }
        Syntax.Kind[] kinds = new Syntax.Kind[lines.get(line).length()];
        scan(line, kinds);
        return kinds;
    }

    private int scan(int line, Syntax.Kind[] kinds) {
        Arrays.fill(kinds, Syntax.Kind.PLAIN);
        return syntax.scan(lines.get(line), states[line], kinds);
    }

    private static boolean isWordPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /** Returns the place one letter or one word on. */
    Place move(Place p, boolean forward, boolean word) {
        String s = lines.get(p.line);
        if (p.column == (forward ? s.length() : 0)) {
            int line = p.line + (forward ? 1 : -1);
            return line < 0 || line >= lines.size() ? p : new Place(line, forward ? 0 : lines.get(line).length());
        }
        int i = p.column;
        if (!word) {
            i += forward ? 1 : -1;
            while (!com.jme3.ui.text.TextLayout.isCaretStop(s, i)) {
                i += forward ? 1 : -1;
            }
        } else if (forward) {
            while (i < s.length() && !isWordPart(s.charAt(i))) {
                i++;
            }
            while (i < s.length() && isWordPart(s.charAt(i))) {
                i++;
            }
        } else {
            while (i > 0 && !isWordPart(s.charAt(i - 1))) {
                i--;
            }
            while (i > 0 && isWordPart(s.charAt(i - 1))) {
                i--;
            }
        }
        return new Place(p.line, i);
    }

    /** Returns the start and the end of the word around a place. Both are the same if there is none. */
    Place[] wordAt(Place p) {
        String s = lines.get(p.line);
        int from = p.column;
        int to = p.column;
        while (from > 0 && isWordPart(s.charAt(from - 1))) {
            from--;
        }
        while (to < s.length() && isWordPart(s.charAt(to))) {
            to++;
        }
        return new Place[]{new Place(p.line, from), new Place(p.line, to)};
    }

    /** Finds the bracket at a place and the one that belongs to it, or returns null. */
    Place[] findBrackets(Place p, int maxLines) {
        String s = lines.get(p.line);
        for (int column : new int[]{p.column, p.column - 1}) {
            if (column < 0 || column >= s.length() || !isCode(getKinds(p.line)[column])) {
                continue;
            }
            for (String pair : Syntax.BRACKETS) {
                int side = pair.indexOf(s.charAt(column));
                if (side >= 0) {
                    Place from = new Place(p.line, column);
                    Place to = findOther(from, pair, side == 0, maxLines);
                    return to == null ? null : new Place[]{from, to};
                }
            }
        }
        return null;
    }

    private static boolean isCode(Syntax.Kind kind) {
        return kind != Syntax.Kind.COMMENT && kind != Syntax.Kind.STRING;
    }

    private Place findOther(Place from, String pair, boolean forward, int maxLines) {
        int depth = 0;
        int step = forward ? 1 : -1;
        for (int n = 0; n < maxLines; n++) {
            int line = from.line + n * step;
            if (line < 0 || line >= lines.size()) {
                return null;
            }
            String s = lines.get(line);
            if (s.indexOf(pair.charAt(0)) < 0 && s.indexOf(pair.charAt(1)) < 0) {
                continue;
            }
            Syntax.Kind[] kinds = getKinds(line);
            for (int i = n == 0 ? from.column : forward ? 0 : s.length() - 1; i >= 0 && i < s.length(); i += step) {
                int side = isCode(kinds[i]) ? pair.indexOf(s.charAt(i)) : -1;
                if (side >= 0) {
                    depth += side == 0 == forward ? 1 : -1;
                    if (depth == 0) {
                        return new Place(line, i);
                    }
                }
            }
        }
        return null;
    }

    /** Finds a text in all lines. Each match is the place where it starts. */
    List<Place> find(String wanted, boolean matchCase) {
        List<Place> found = new ArrayList<>();
        for (int line = 0; line < lines.size() && !wanted.isEmpty(); line++) {
            String s = lines.get(line);
            for (int i = 0; i <= s.length() - wanted.length(); i++) {
                if (s.regionMatches(!matchCase, i, wanted, 0, wanted.length())) {
                    found.add(new Place(line, i));
                    i += wanted.length() - 1;
                }
            }
        }
        return found;
    }
}
