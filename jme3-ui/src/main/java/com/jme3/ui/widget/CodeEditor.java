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

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.Narrator;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.TextEvent;
import com.jme3.ui.event.UiEvent;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import com.jme3.ui.widget.CodeDocument.Place;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Edits scripts, shaders and other files of any length, with line numbers and
 * colors. It can find and replace, show messages of a compiler beside the lines,
 * and be used only to read.
 *
 * <p>Besides the usual keys, ctrl+F finds and F3 goes to the next match, ctrl+H
 * replaces, ctrl+/ makes lines comments, ctrl+D doubles a line, alt with the
 * arrow keys moves lines, and tab changes how far they are indented.
 *
 * <p>Style sheets call it "code-editor", the numbers "line-numbers", the text
 * "code", and the bar to find something "find-bar". The style "syntax-colors"
 * gives the colors for each {@link Syntax.Kind}.
 */
public class CodeEditor extends ValueElement<String> {

    private static final int TAB = 4;
    private static final int BRACKET_LINES = 2000;
    /** The smallest space between letters turns ligatures off, which would hide what is typed. */
    private static final float NO_LIGATURES = 1e-6f;
    private static final int GUTTER_SPACE = 14;

    /** A line as it is drawn: parts of one color beside each other. */
    private static final class Row {
        private String source;
        private Syntax.Kind[] kinds;
        /** The index in the drawn text for each char, since a tab becomes several spaces. */
        private int[] shownAt;
        private final List<TextLayout> parts = new ArrayList<>();
        private final List<Syntax.Kind> partKinds = new ArrayList<>();
        private final List<Integer> starts = new ArrayList<>();
        private final List<Float> lefts = new ArrayList<>();
        private float width;

        float caretX(int column) {
            int at = shownAt[column];
            int found = Collections.binarySearch(starts, at);
            int part = found >= 0 ? found : Math.max(0, -found - 2);
            return parts.isEmpty() ? 0 : lefts.get(part) + parts.get(part).getCaretX(at - starts.get(part));
        }

        int columnAt(float x) {
            int best = 0;
            for (int i = 1; i < shownAt.length; i++) {
                if (TextLayout.isCaretStop(source, i) && Math.abs(caretX(i) - x) <= Math.abs(caretX(best) - x)) {
                    best = i;
                }
            }
            return best;
        }
    }

    private final class Page extends UiElement {
        Page() {
            super("code");
            set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
            caretElement.css("position: absolute");
            caretElement.setShown(false);
            add(caretElement);
        }

        @Override
        protected void onStyleChanged() {
            // The old sizes are good enough until the next layout.
            measured = false;
        }

        @Override
        protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
            measureLetters();
            int longest = 0;
            for (int i = 0; i < document.getLineCount(); i++) {
                longest = Math.max(longest, cells(document.getLine(i)));
            }
            for (Map.Entry<Integer, String> mark : marks.entrySet()) {
                // The message is behind the line.
                longest = Math.max(longest, mark.getKey() >= document.getLineCount() ? 0
                        : cells(document.getLine(mark.getKey())) + 3 + cells(mark.getValue()));
            }
            store.set((longest + 2) * cell, document.getLineCount() * lineHeight);
        }

        @Override
        protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
            placeCaret();
        }

        @Override
        protected void paintContent(Painter painter) {
            paintCode(painter);
        }
    }

    private final class Gutter extends UiElement {
        Gutter() {
            super("line-numbers");
            set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        }

        @Override
        protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
            measureLetters();
            int digits = Math.max(3, String.valueOf(document.getLineCount()).length());
            store.set((float) Math.ceil(digits * cell) + GUTTER_SPACE, 0);
        }

        @Override
        protected void paintContent(Painter painter) {
            ColorRGBA color = getStyle(Styles.COLOR);
            ColorRGBA bright = CodeEditor.this.getStyle(Styles.COLOR);
            for (int i = firstLine(); i <= lastLine(); i++) {
                TextLayout t = letters(String.valueOf(i + 1));
                float y = i * lineHeight - pane.getScroll(true);
                if (marks.containsKey(i)) {
                    painter.circle(5, y + lineHeight * 0.5f, 3.5f, Paint.color(markColor));
                }
                painter.text(t, (float) Math.floor(getWidth() - GUTTER_SPACE * 0.5f - t.getWidth()), y,
                        i == caret.line ? bright : color);
            }
        }
    }

    private final CodeDocument document = new CodeDocument();
    private final UiElement caretElement = new UiElement("caret");
    private final Map<Integer, Row> rows = new HashMap<>();
    /** The messages of the marked lines, which start at 0 here. */
    private final TreeMap<Integer, String> marks = new TreeMap<>();
    private int marksVersion;
    /** The line of the number that was clicked last, and the selection which that made. */
    private int pressedNumber;
    private Place[] pressedLines;
    /** Whether the caret goes to the middle once the editor has a size. */
    private boolean centering;
    private final ColorRGBA markColor = new ColorRGBA(0.9f, 0.33f, 0.3f, 1);
    private final ScrollPane pane;
    private final Page page;
    private final Gutter gutter;
    private final FindBar findBar;
    private final List<Runnable> caretListeners = new ArrayList<>();
    private String indent = "    ";
    private boolean editable = true;
    private boolean measured;
    private float lineHeight;
    private float cell;
    private Place caret = new Place(0, 0);
    private Place anchor = caret;
    private float wantedX = Float.NaN;
    private float blink;
    private String composed = "";
    private int composedCaret;
    private Place[] brackets;
    private List<Place> matches = List.of();
    private int matchLength;
    /** The last place of the pointer while it selects, from the corner of the visible part. */
    private Vector2f selecting;
    private int clicks;

    /**
     * Creates an editor.
     *
     * @param text the text at first
     */
    public CodeEditor(String text) {
        super("code-editor", text);
        page = new Page();
        gutter = new Gutter();
        pane = new ScrollPane(page) {
            @Override
            protected void onScrolled() {
                page.requestPaint();
                gutter.requestPaint();
            }
        };
        pane.setHorizontal(true).css("flex: 1; min-width: 0");
        findBar = new FindBar(this);
        findBar.setShown(false);
        add(new UiElement("code-view").css("flex-direction: row; flex: 1; min-height: 0").add(gutter, pane), findBar);
        document.setLineListener(this::linesChanged);
        getInteraction().setFocusable(true);
        on(EventType.TEXT, this::type);
        on(EventType.COMPOSE, e -> {
            if (e.getTarget() == this) {
                e.consume();
                compose(e.getText(), e.getCaret());
            }
        });
        on(EventType.KEY_DOWN, this::key);
        on(EventType.FOCUS, e -> focusChanged(true));
        on(EventType.BLUR, e -> focusChanged(false));
        pane.on(EventType.POINTER_DOWN, this::press);
        pane.on(EventType.POINTER_MOVE, this::drag);
        pane.on(EventType.POINTER_UP, e -> selecting = null);
        pane.on(EventType.POINTER_CANCEL, e -> selecting = null);
        // Selecting text must not move the window around it.
        pane.on(EventType.DRAG, UiEvent::consume);
        gutter.on(EventType.POINTER_DOWN, this::pressNumber);
        setValue(text);
    }

    // ------------------------------------------------------------- settings

    /**
     * Sets the language, which gives the colors.
     *
     * @param syntax the syntax, or an empty one for plain text
     * @return this editor
     */
    public CodeEditor setSyntax(Syntax syntax) {
        document.setSyntax(syntax);
        rows.clear();
        caretMoved();
        page.requestPaint();
        return this;
    }

    /**
     * Sets what the tab key adds.
     *
     * @param indent some spaces, or a tab
     * @return this editor
     */
    public CodeEditor setIndent(String indent) {
        this.indent = indent;
        return this;
    }

    /**
     * Chooses whether the user can change the text, or only read and copy it.
     *
     * @param editable false to protect the text
     * @return this editor
     */
    public CodeEditor setEditable(boolean editable) {
        this.editable = editable;
        setState("read-only", !editable);
        return this;
    }

    /**
     * Tells whether the user can change the text.
     *
     * @return false if they can only read it
     */
    public boolean isEditable() {
        return editable;
    }

    /**
     * Shows or hides the numbers of the lines.
     *
     * @param shown true to show them
     * @return this editor
     */
    public CodeEditor setLineNumbers(boolean shown) {
        gutter.setShown(shown);
        return this;
    }

    /**
     * Shows a message at a line, such as an error of a compiler. It moves with
     * the line when the user changes something above it.
     *
     * @param line the line, where the first one is 1. Compilers that don't know
     *     the line give 0, which shows at the first one too
     * @param message the message
     */
    public void mark(int line, String message) {
        marks.put(Math.max(0, Math.min(document.getLineCount(), line) - 1), message);
        marksVersion++;
        page.requestLayout();
        page.requestPaint();
        gutter.requestPaint();
    }

    /**
     * Takes all messages away.
     */
    public void clearMarks() {
        marks.clear();
        marksVersion++;
        page.requestLayout();
        page.requestPaint();
        gutter.requestPaint();
    }

    /** The messages, by the index of their line. */
    Map<Integer, String> getMarks() {
        return marks;
    }

    /**
     * Returns the line with the caret.
     *
     * @return the line, where the first one is 1
     */
    public int getCaretLine() {
        return caret.line + 1;
    }

    /**
     * Returns where in its line the caret is.
     *
     * @return the number of the character behind the caret, where the first one
     *     is 1
     */
    public int getCaretColumn() {
        return caret.column + 1;
    }

    /**
     * Calls back when the caret has moved, for a status bar.
     *
     * @param listener called after it has moved
     * @return this editor
     */
    public CodeEditor onCaret(Runnable listener) {
        caretListeners.add(listener);
        return this;
    }

    /**
     * Puts the caret at a place and shows it in the middle.
     *
     * @param line the line, where the first one is 1
     * @param column the character, where the first one is 1
     */
    public void goTo(int line, int column) {
        select(new Place(line - 1, column - 1), new Place(line - 1, column - 1));
        centering = true;
        showCentered();
    }

    private void showCentered() {
        if (centering && getRoot() != null && lineHeight > 0 && pane.getViewHeight() > 0) {
            centering = false;
            pane.scrollTo(0, (caret.line + 0.5f) * lineHeight - pane.getViewHeight() / 2);
        }
    }

    /**
     * Returns the selected text.
     *
     * @return the text, or an empty string
     */
    public String getSelectedText() {
        return document.getText(first(), last());
    }

    /**
     * Selects everything.
     */
    public void selectAll() {
        select(new Place(0, 0), document.getEnd());
    }

    /**
     * Opens the bar to find something, as ctrl+F does. The selected text is
     * looked for at first.
     *
     * @param replacing true to replace it too
     */
    public void find(boolean replacing) {
        String selected = getSelectedText();
        findBar.open(selected.indexOf('\n') >= 0 ? "" : selected, replacing && editable);
    }

    // --------------------------------------------------------------- finding

    /** Shows all matches of a text. */
    void setSearch(String wanted, boolean matchCase) {
        matches = document.find(wanted, matchCase);
        matchLength = wanted.length();
        page.requestPaint();
    }

    int getMatchCount() {
        return matches.size();
    }

    /** Returns the number of the match that is selected, from 1, or 0. */
    int getMatch() {
        int i = Collections.binarySearch(matches, first());
        return i >= 0 && last().equals(new Place(first().line, first().column + matchLength)) ? i + 1 : 0;
    }

    /** Selects the next match, or the one at the selection if there is one. */
    void goToMatch(boolean forward, boolean stay) {
        if (matches.isEmpty()) {
            return;
        }
        int i = Collections.binarySearch(matches, first());
        if (i < 0) {
            i = forward ? -i - 1 : -i - 2;
        } else if (!stay) {
            i += forward ? 1 : -1;
        }
        Place p = matches.get(Math.floorMod(i, matches.size()));
        select(p, new Place(p.line, p.column + matchLength));
    }

    void replaceMatch(String next) {
        if (editable && getMatch() > 0) {
            change(false, () -> document.replace(first(), last(), next));
        }
        goToMatch(true, true);
    }

    void replaceAll(String next) {
        if (editable && !matches.isEmpty()) {
            List<Place> all = matches;
            change(false, () -> {
                Place end = all.get(all.size() - 1);
                int column = end.column + next.length();
                // From the end, so that the places before stay right.
                for (int i = all.size() - 1; i >= 0; i--) {
                    Place p = all.get(i);
                    document.replace(p, new Place(p.line, p.column + matchLength), next);
                    if (i < all.size() - 1 && p.line == end.line) {
                        column += next.length() - matchLength;
                    }
                }
                return new Place(end.line, column);
            });
        }
    }

    // --------------------------------------------------------------- changes

    /** A change that returns where the caret is afterwards. */
    @FunctionalInterface
    private interface Change {
        Place run();
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return document.getLine(caret.line);
    }

    @Override
    protected boolean isSpokenByLetter() {
        return true;
    }

    @Override
    protected int getSpokenLine() {
        return caret.line;
    }

    private Place first() {
        return caret.compareTo(anchor) < 0 ? caret : anchor;
    }

    private Place last() {
        return caret.compareTo(anchor) < 0 ? anchor : caret;
    }

    private void change(boolean typing, Change change) {
        document.begin(typing, state());
        Place end;
        boolean changed;
        try {
            end = change.run();
        } finally {
            changed = document.end();
        }
        caret = end;
        anchor = end;
        if (changed) {
            document.setAfter(state());
        }
        textChanged();
    }

    private CodeDocument.State state() {
        return new CodeDocument.State(anchor, caret, marks.isEmpty() ? Map.of() : new TreeMap<>(marks), marksVersion);
    }

    /** Selects something after a change, and also when the change is done again. */
    private void selectChanged(Place from, Place to) {
        select(from, to);
        document.setAfter(state());
    }

    private void textChanged() {
        wantedX = Float.NaN;
        page.requestLayout();
        gutter.requestLayout();
        findBar.refresh();
        edit(document.getText());
        caretMoved();
    }

    private void linesChanged(Place from, Place to, int added) {
        rows.clear();
        if (marks.isEmpty()) {
            return;
        }
        boolean atStart = document.getLine(from.line).substring(0, from.column).isBlank();
        Map<Integer, String> after = new HashMap<>();
        for (Map.Entry<Integer, String> mark : marks.entrySet()) {
            int at = mark.getKey();
            if (at > to.line || at == to.line && (at > from.line || atStart)) {
                // The code of the line is behind the change, and moves with it.
                after.put(at + added - (to.line - from.line), mark.getValue());
            } else if (at < from.line || at == from.line && !atStart) {
                after.put(at, mark.getValue());
            }
        }
        marks.clear();
        marks.putAll(after);
    }

    @Override
    protected String accept(String next) {
        return next == null ? "" : next.replace("\r\n", "\n").replace('\r', '\n');
    }

    @Override
    protected void onValueChanged() {
        String next = isMixed() ? "" : getValue();
        if (!document.getText().equals(next)) {
            document.setText(next);
            rows.clear();
            marks.clear();
            caret = document.clamp(caret);
            anchor = document.clamp(anchor);
            page.requestLayout();
            gutter.requestLayout();
            findBar.refresh();
            caretMoved();
        }
    }

    @Override
    protected boolean isEditing() {
        return hasState("focus");
    }

    private void type(TextEvent e) {
        if (e.getTarget() != this) {
            // A button of the bar to find something has the keyboard.
            return;
        }
        e.consume();
        compose("", 0);
        if (editable) {
            String text = e.getText();
            change(caret.equals(anchor), () -> {
                Place from = first();
                String before = document.getLine(from.line).substring(0, from.column);
                if ("}".equals(text) && isIndent(before)) {
                    // The end of a block goes back to where the block began.
                    from = new Place(from.line, outdent(before).length());
                }
                return document.replace(from, last(), text);
            });
        }
    }

    private void compose(String next, int caretInside) {
        if (!next.isEmpty() && editable && !caret.equals(anchor)) {
            change(false, () -> document.replace(first(), last(), ""));
        }
        if (editable && !(next.isEmpty() && composed.isEmpty())) {
            composed = next;
            composedCaret = Math.max(0, Math.min(next.length(), caretInside));
            rows.remove(caret.line);
            caretMoved();
        }
    }

    private String indentOf(int line) {
        String s = document.getLine(line);
        int i = 0;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return s.substring(0, i);
    }

    private static boolean isIndent(String s) {
        return !s.isEmpty() && s.chars().allMatch(c -> c == ' ' || c == '\t');
    }

    private String outdent(String space) {
        if (space.endsWith("\t")) {
            return space.substring(0, space.length() - 1);
        }
        int width = indent.equals("\t") ? TAB : indent.length();
        int take = 0;
        while (take < width && take < space.length() && space.charAt(space.length() - 1 - take) == ' ') {
            take++;
        }
        return space.substring(0, space.length() - take);
    }

    private Place breakLine() {
        Place from = first();
        Place to = last();
        String space = indentOf(from.line);
        space = space.substring(0, Math.min(space.length(), from.column));
        String before = document.getLine(from.line).substring(0, from.column).stripTrailing();
        String after = document.getLine(to.line).substring(to.column).stripLeading();
        int open = before.isEmpty() ? -1 : "([{".indexOf(before.charAt(before.length() - 1));
        Place end = document.replace(from, to, "\n" + space + (open >= 0 ? indent : ""));
        if (open >= 0 && !after.isEmpty() && after.charAt(0) == ")]}".charAt(open)) {
            // The other bracket gets its own line.
            document.replace(end, end, "\n" + space);
        }
        return end;
    }

    /** The last line of the selection. One that is only touched at its start is left out. */
    private int lastSelected() {
        return last().line > first().line && last().column == 0 ? last().line - 1 : last().line;
    }

    /** Changes each selected line, and keeps the selection. */
    private void changeLines(java.util.function.UnaryOperator<String> change) {
        int from = first().line;
        int to = lastSelected();
        boolean one = caret.equals(anchor);
        Place[] places = {anchor, caret};
        change(false, () -> {
            for (int i = from; i <= to; i++) {
                String old = document.getLine(i);
                String next = change.apply(old);
                if (!next.equals(old)) {
                    document.replace(new Place(i, 0), new Place(i, old.length()), next);
                    for (int k = 0; k < 2; k++) {
                        if (places[k].line == i && places[k].column > 0) {
                            places[k] = new Place(i, Math.max(0, places[k].column + next.length() - old.length()));
                        }
                    }
                }
            }
            return document.clamp(places[1]);
        });
        if (!one) {
            selectChanged(places[0], places[1]);
        }
    }

    private void toggleComment() {
        String mark = document.getSyntax().getLineComment();
        boolean all = true;
        int least = Integer.MAX_VALUE;
        for (int i = first().line; i <= lastSelected(); i++) {
            String s = document.getLine(i);
            if (!s.isBlank()) {
                all &= s.stripLeading().startsWith(mark);
                least = Math.min(least, indentOf(i).length());
            }
        }
        if (mark.isEmpty() || least == Integer.MAX_VALUE) {
            return;
        }
        boolean remove = all;
        int column = least;
        changeLines(s -> {
            if (s.isBlank()) {
                return s;
            }
            if (!remove) {
                return s.substring(0, column) + mark + " " + s.substring(column);
            }
            int at = s.indexOf(mark);
            int end = at + mark.length();
            return s.substring(0, at) + s.substring(end < s.length() && s.charAt(end) == ' ' ? end + 1 : end);
        });
    }

    private void doubleLines() {
        int from = first().line;
        int to = lastSelected();
        Place at = caret;
        String copy = document.getText(new Place(from, 0), new Place(to, document.getLine(to).length()));
        change(false, () -> {
            document.replace(new Place(from, 0), new Place(from, 0), copy + "\n");
            return new Place(at.line + to - from + 1, at.column);
        });
    }

    private void moveLines(boolean down) {
        int from = first().line;
        int to = lastSelected();
        int other = down ? to + 1 : from - 1;
        if (other < 0 || other >= document.getLineCount()) {
            return;
        }
        Place a = anchor;
        Place c = caret;
        int by = down ? 1 : -1;
        int start = Math.min(from, other);
        int end = Math.max(to, other);
        String moved = document.getText(new Place(from, 0), new Place(to, document.getLine(to).length()));
        String line = document.getLine(other);
        Map<Integer, String> after = new HashMap<>();
        for (Map.Entry<Integer, String> mark : marks.entrySet()) {
            int at = mark.getKey();
            after.put(at == other ? (down ? from : to) : at >= from && at <= to ? at + by : at, mark.getValue());
        }
        change(false, () -> {
            document.replace(new Place(start, 0), new Place(end, document.getLine(end).length()),
                    down ? line + "\n" + moved : moved + "\n" + line);
            return document.clamp(c);
        });
        marks.clear();
        marks.putAll(after);
        selectChanged(new Place(a.line + by, a.column), new Place(c.line + by, c.column));
    }

    // ------------------------------------------------------------- keyboard

    private void key(KeyEvent e) {
        if (e.getTarget() != this) {
            // In the bar to find something.
            return;
        }
        if (!composed.isEmpty()) {
            // These keys are for the input method.
            e.consume();
            return;
        }
        if (e.isCommand() && command(e) || editable && editKey(e) || moveKey(e)) {
            e.consume();
        }
    }

    private boolean command(KeyEvent e) {
        boolean shift = e.isHeld(KeyEvent.SHIFT);
        UiInput.Clipboard clipboard = getRoot().getContext().getInput().getClipboard();
        switch (e.getKeyCode()) {
            case KeyInput.KEY_A:
                selectAll();
                return true;
            case KeyInput.KEY_F:
                find(false);
                return true;
            case KeyInput.KEY_H:
                find(true);
                return true;
            case KeyInput.KEY_C:
            case KeyInput.KEY_X:
                copy(clipboard, editable && e.getKeyCode() == KeyInput.KEY_X);
                return true;
            default:
                break;
        }
        if (!editable) {
            return false;
        }
        switch (e.getKeyCode()) {
            case KeyInput.KEY_V:
                String text = accept(clipboard.getText());
                if (!text.isEmpty()) {
                    change(false, () -> document.replace(first(), last(), text));
                }
                return true;
            case KeyInput.KEY_Z:
                step(!shift);
                return true;
            case KeyInput.KEY_Y:
                step(false);
                return true;
            case KeyInput.KEY_D:
                doubleLines();
                return true;
            case KeyInput.KEY_SLASH:
            case KeyInput.KEY_DIVIDE:
                toggleComment();
                return true;
            default:
                return false;
        }
    }

    /** Copies the selection, or the whole line if nothing is selected. */
    private void copy(UiInput.Clipboard clipboard, boolean cut) {
        boolean line = caret.equals(anchor);
        boolean copied = clipboard.setText(line ? document.getLine(caret.line) + "\n" : getSelectedText());
        if (!copied || !cut) {
            return;
        }
        if (line) {
            boolean end = caret.line == document.getLineCount() - 1;
            change(false, () -> document.replace(new Place(caret.line, 0),
                    end ? document.getEnd() : new Place(caret.line + 1, 0), ""));
        } else {
            change(false, () -> document.replace(first(), last(), ""));
        }
    }

    private void step(boolean back) {
        CodeDocument.State state = back ? document.undo() : document.redo();
        if (state != null) {
            anchor = document.clamp(state.anchor);
            caret = document.clamp(state.caret);
            if (state.marksVersion == marksVersion) {
                marks.clear();
                marks.putAll(state.marks);
            }
            textChanged();
        }
    }

    private boolean editKey(KeyEvent e) {
        boolean word = e.isHeld(KeyEvent.CTRL) || e.isHeld(KeyEvent.ALT);
        boolean one = caret.equals(anchor);
        switch (e.getKeyCode()) {
            case KeyInput.KEY_BACK:
            case KeyInput.KEY_DELETE:
                boolean forward = e.getKeyCode() == KeyInput.KEY_DELETE;
                String before = document.getLine(caret.line).substring(0, caret.column);
                if (one && !forward && !word && isIndent(before)) {
                    // A step of the indent goes at once.
                    change(false, () -> document.replace(new Place(caret.line, outdent(before).length()), caret, ""));
                    return true;
                }
                Place other = one ? document.move(caret, forward, word) : anchor;
                Place from = other.compareTo(caret) < 0 ? other : caret;
                Place to = other.compareTo(caret) < 0 ? caret : other;
                if (!from.equals(to)) {
                    change(false, () -> document.replace(from, to, ""));
                }
                return true;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
                change(false, this::breakLine);
                return true;
            case KeyInput.KEY_TAB:
                if (e.isHeld(KeyEvent.CTRL)) {
                    return false;
                }
                if (e.isHeld(KeyEvent.SHIFT)) {
                    changeLines(s -> {
                        String space = s.substring(0, s.length() - s.stripLeading().length());
                        return outdent(space) + s.substring(space.length());
                    });
                } else if (first().line != last().line) {
                    changeLines(s -> s.isBlank() ? s : indent + s);
                } else {
                    // Up to the next stop.
                    int over = first().column % indent.length();
                    change(false, () -> document.replace(first(), last(), indent.substring(over)));
                }
                return true;
            case KeyInput.KEY_UP:
            case KeyInput.KEY_DOWN:
                if (e.isHeld(KeyEvent.ALT)) {
                    moveLines(e.getKeyCode() == KeyInput.KEY_DOWN);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    private boolean moveKey(KeyEvent e) {
        boolean shift = e.isHeld(KeyEvent.SHIFT);
        boolean word = e.isHeld(KeyEvent.CTRL) || e.isHeld(KeyEvent.ALT);
        int page = Math.max(1, (int) (pane.getViewHeight() / Math.max(1, lineHeight)) - 1);
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_RIGHT:
                boolean right = e.getKeyCode() == KeyInput.KEY_RIGHT;
                int line = caret.line;
                if (caret.equals(anchor) || shift) {
                    moveTo(document.move(caret, right, word), shift);
                } else {
                    moveTo(right ? last() : first(), false);
                }
                if (caret.line == line) {
                    TextEditor.tellLetter(this, document.getLine(line), caret.column);
                }
                return true;
            case KeyInput.KEY_UP:
                moveBy(-1, shift);
                return true;
            case KeyInput.KEY_DOWN:
                moveBy(1, shift);
                return true;
            case KeyInput.KEY_PGUP:
                pane.scrollBy(0, -page * lineHeight);
                moveBy(-page, shift);
                return true;
            case KeyInput.KEY_PGDN:
                pane.scrollBy(0, page * lineHeight);
                moveBy(page, shift);
                return true;
            case KeyInput.KEY_HOME:
                int text = indentOf(caret.line).length();
                moveTo(e.isCommand() ? new Place(0, 0)
                        : new Place(caret.line, caret.column == text ? 0 : text), shift);
                return true;
            case KeyInput.KEY_END:
                moveTo(e.isCommand() ? document.getEnd()
                        : new Place(caret.line, document.getLine(caret.line).length()), shift);
                return true;
            case KeyInput.KEY_F3:
                goToMatch(!shift, false);
                return true;
            case KeyInput.KEY_ESCAPE:
                if (findBar.isShown()) {
                    findBar.close();
                    return true;
                }
                return false;
            case KeyInput.KEY_SPACE:
                // The text event brings the space.
                return true;
            default:
                return false;
        }
    }

    private void moveBy(int lines, boolean keepAnchor) {
        float x = Float.isNaN(wantedX) ? row(caret.line).caretX(caret.column) : wantedX;
        int line = caret.line + lines;
        if (line < 0) {
            moveTo(new Place(0, 0), keepAnchor);
        } else if (line >= document.getLineCount()) {
            moveTo(document.getEnd(), keepAnchor);
        } else {
            moveTo(new Place(line, row(line).columnAt(x)), keepAnchor);
        }
        wantedX = x;
    }

    private void moveTo(Place p, boolean keepAnchor) {
        select(keepAnchor ? anchor : p, p);
    }

    private void select(Place from, Place to) {
        anchor = document.clamp(from);
        caret = document.clamp(to);
        wantedX = Float.NaN;
        document.stopTyping();
        caretMoved();
        reveal();
    }

    private void caretMoved() {
        blink = 0;
        brackets = document.findBrackets(caret, BRACKET_LINES);
        page.requestPaint();
        gutter.requestPaint();
        if (getRoot() != null && page.getWidth() > 0) {
            // The lines can have moved, and the caret can be below what fitted before.
            getRoot().update(0);
            placeCaret();
            reveal();
        }
        findBar.showCount();
        for (Runnable listener : new ArrayList<>(caretListeners)) {
            listener.run();
        }
    }

    private void reveal() {
        if (getRoot() != null && lineHeight > 0) {
            float x = row(caret.line).caretX(caret.column + (composed.isEmpty() ? 0 : composedCaret));
            // Something of the text beside it is good to see too.
            pane.reveal(Math.max(0, x - cell * 2), caret.line * lineHeight, cell * 5, lineHeight);
        }
    }

    private void focusChanged(boolean focused) {
        if (!focused) {
            compose("", 0);
            selecting = null;
            finishEdit();
        }
        blink = 0;
        caretElement.setShown(focused);
        page.requestPaint();
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        super.update(tpf);
        getRoot().addUpdating(this);
        showCentered();
        blink += tpf;
        caretElement.setState("off", blink % 1.06f > 0.53f);
        if (selecting != null && (selecting.y < 0 || selecting.y > pane.getViewHeight() || selecting.x < 0
                || selecting.x > pane.getViewWidth())) {
            // It goes on while the pointer rests beyond the edge.
            dragTo();
        }
    }

    // -------------------------------------------------------------- pointer

    private Place placeAt(float x, float y) {
        int line = Math.max(0, Math.min(document.getLineCount() - 1, (int) Math.floor(y / lineHeight)));
        return new Place(line, row(line).columnAt(x));
    }

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(page);
        if (e.getButton() != PointerEvent.PRIMARY || p == null || lineHeight == 0 || e.getTarget() != page) {
            return;
        }
        e.consume();
        compose("", 0);
        clicks = e.getClickCount();
        selecting = p.subtract(pane.getScroll(false), pane.getScroll(true));
        Place at = placeAt(p.x, p.y);
        if (clicks == 2) {
            Place[] word = document.wordAt(at);
            select(word[0], word[1]);
        } else if (clicks >= 3) {
            selectLines(at.line, at.line);
        } else {
            moveTo(at, e.isHeld(KeyEvent.SHIFT));
        }
    }

    private void drag(PointerEvent e) {
        Vector2f p = e.getPoint(page);
        if (selecting != null && e.getButton() == PointerEvent.PRIMARY && p != null) {
            e.consume();
            selecting = p.subtract(pane.getScroll(false), pane.getScroll(true));
            dragTo();
        }
    }

    private void dragTo() {
        Place at = placeAt(selecting.x + pane.getScroll(false), selecting.y + pane.getScroll(true));
        if (clicks == 2) {
            Place[] word = document.wordAt(at);
            at = at.compareTo(anchor) < 0 ? word[0] : word[1];
        }
        if (clicks < 3 && !at.equals(caret)) {
            select(anchor, at);
        }
    }

    private void pressNumber(PointerEvent e) {
        Vector2f p = e.getPoint(gutter);
        if (e.getButton() == PointerEvent.PRIMARY && p != null && lineHeight > 0) {
            e.consume();
            int line = document.clamp(new Place((int) ((p.y + pane.getScroll(true)) / lineHeight), 0)).line;
            Place[] now = {anchor, caret};
            if (!e.isHeld(KeyEvent.SHIFT)) {
                pressedNumber = line;
            } else if (!Arrays.equals(now, pressedLines)) {
                pressedNumber = anchor.line;
            }
            selectLines(pressedNumber, line);
            pressedLines = new Place[]{anchor, caret};
        }
    }

    private void selectLines(int from, int to) {
        int line = Math.max(from, to);
        Place end = line + 1 < document.getLineCount() ? new Place(line + 1, 0) : document.getEnd();
        select(new Place(Math.min(from, to), 0), end);
    }

    // -------------------------------------------------------------- drawing

    private static int cells(String line) {
        int count = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            // Signs of East Asia are as wide as two letters.
            count += c == '\t' ? TAB - count % TAB : c > 0x2e80 ? 2 : 1;
        }
        return count;
    }

    private TextLayout letters(String text) {
        ComputedStyle s = page.getStyle();
        return new TextLayout(text, getRoot().getContext().getFont(s.get(Styles.FONT)),
                s.get(Styles.FONT_SIZE).getValue(), s.get(Styles.LINE_HEIGHT), NO_LIGATURES, Float.POSITIVE_INFINITY,
                false, false);
    }

    private void measureLetters() {
        if (!measured) {
            measured = true;
            rows.clear();
            TextLayout t = letters("0000000000");
            lineHeight = t.getLineHeight();
            cell = t.getWidth() / 10;
        }
    }

    private int firstLine() {
        return Math.max(0, (int) (pane.getScroll(true) / Math.max(1, lineHeight)));
    }

    private int lastLine() {
        return Math.min(document.getLineCount() - 1,
                (int) ((pane.getScroll(true) + pane.getViewHeight()) / Math.max(1, lineHeight)));
    }

    /** Returns a line that is ready to draw. */
    private Row row(int line) {
        measureLetters();
        String source = document.getLine(line);
        Syntax.Kind[] kinds = document.getKinds(line);
        if (line == caret.line && !composed.isEmpty()) {
            source = source.substring(0, caret.column) + composed + source.substring(caret.column);
            kinds = new Syntax.Kind[source.length()];
            Arrays.fill(kinds, Syntax.Kind.PLAIN);
        }
        Row row = rows.get(line);
        if (row == null || !row.source.equals(source) || !Arrays.equals(row.kinds, kinds)) {
            row = makeRow(source, kinds);
            rows.put(line, row);
        }
        return row;
    }

    private Row makeRow(String source, Syntax.Kind[] kinds) {
        Row row = new Row();
        row.source = source;
        row.kinds = kinds;
        row.shownAt = new int[source.length() + 1];
        StringBuilder shown = new StringBuilder();
        List<Syntax.Kind> shownKinds = new ArrayList<>();
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            row.shownAt[i] = shown.length();
            // A space takes the color of what is before it, which makes fewer parts.
            Syntax.Kind kind = Character.isWhitespace(c) && i > 0 ? shownKinds.get(shownKinds.size() - 1) : kinds[i];
            int count = c == '\t' ? TAB - shown.length() % TAB : 1;
            for (int k = 0; k < count; k++) {
                shown.append(c == '\t' ? ' ' : c);
                shownKinds.add(kind);
            }
        }
        row.shownAt[source.length()] = shown.length();
        int from = 0;
        for (int i = 1; i <= shown.length(); i++) {
            if (i == shown.length() || shownKinds.get(i) != shownKinds.get(from)) {
                TextLayout part = letters(shown.substring(from, i));
                row.parts.add(part);
                row.partKinds.add(shownKinds.get(from));
                row.starts.add(from);
                row.lefts.add(row.width);
                row.width += part.getCaretX(i - from);
                from = i;
            }
        }
        return row;
    }

    private void placeCaret() {
        if (lineHeight > 0) {
            float x = row(caret.line).caretX(caret.column + (composed.isEmpty() ? 0 : composedCaret));
            caretElement.set(Styles.LEFT, Length.px(Math.round(x)));
            caretElement.set(Styles.TOP, Length.px(caret.line * lineHeight));
            caretElement.set(Styles.HEIGHT, Length.px(lineHeight));
        }
    }

    private void paintCode(Painter painter) {
        measureLetters();
        boolean focused = hasState("focus");
        int top = firstLine();
        int bottom = lastLine();
        rows.keySet().removeIf(line -> line < top - 100 || line > bottom + 100);
        if (focused && caret.equals(anchor)) {
            painter.rect(0, caret.line * lineHeight, page.getWidth(), lineHeight,
                    Paint.color(getStyle(Styles.GRID_COLOR)));
        }
        ColorRGBA selected = getStyle(Styles.SELECTION_COLOR);
        ColorRGBA quiet = new ColorRGBA(selected.r, selected.g, selected.b, selected.a * 0.55f);
        for (int line = top; line <= bottom; line++) {
            paintMatches(painter, line, new ColorRGBA(0.95f, 0.75f, 0.2f, 0.3f));
            paintSelection(painter, line, focused ? selected : quiet);
        }
        if (focused && brackets != null) {
            for (Place p : brackets) {
                if (p.line >= top && p.line <= bottom && composed.isEmpty()) {
                    float x = row(p.line).caretX(p.column);
                    painter.box(x - 1, p.line * lineHeight, row(p.line).caretX(p.column + 1) - x + 2, lineHeight,
                            new float[]{2, 2, 2, 2}, Paint.NONE, new float[]{1, 1, 1, 1},
                            page.getStyle(Styles.COLOR));
                }
            }
        }
        List<ColorRGBA> colors = getStyle(Styles.SYNTAX_COLORS);
        ColorRGBA plain = page.getStyle(Styles.COLOR);
        // Lines can be much longer than what is seen of them.
        float left = pane.getScroll(false);
        float right = left + pane.getViewWidth();
        for (int line = top; line <= bottom; line++) {
            Row row = row(line);
            for (int i = 0; i < row.parts.size(); i++) {
                if (row.lefts.get(i) > right || i + 1 < row.parts.size() && row.lefts.get(i + 1) < left) {
                    continue;
                }
                int kind = row.partKinds.get(i).ordinal();
                painter.text(row.parts.get(i), row.lefts.get(i), line * lineHeight,
                        kind == 0 || kind > colors.size() ? plain : colors.get(kind - 1));
            }
            String message = marks.get(line);
            if (message != null) {
                float y = line * lineHeight;
                painter.rect(0, y + lineHeight - 1, Math.max(cell, row.width), 1, Paint.color(markColor));
                painter.text(letters(message.replace('\n', ' ')), row.width + cell * 3, y, markColor);
            }
        }
        if (!composed.isEmpty()) {
            float x = row(caret.line).caretX(caret.column);
            painter.rect(x, (caret.line + 1) * lineHeight - 2,
                    row(caret.line).caretX(caret.column + composed.length()) - x, 1, Paint.color(plain));
        }
    }

    private void paintMatches(Painter painter, int line, ColorRGBA color) {
        if (matches.isEmpty() || !findBar.isShown()) {
            return;
        }
        int i = Collections.binarySearch(matches, new Place(line, 0));
        for (i = i < 0 ? -i - 1 : i; i < matches.size() && matches.get(i).line == line; i++) {
            int from = matches.get(i).column;
            float x = row(line).caretX(from);
            painter.roundRect(x, line * lineHeight, row(line).caretX(from + matchLength) - x, lineHeight, 2,
                    Paint.color(color));
        }
    }

    private void paintSelection(Painter painter, int line, ColorRGBA color) {
        Place from = first();
        Place to = last();
        if (from.equals(to) || line < from.line || line > to.line) {
            return;
        }
        Row row = row(line);
        float x = line == from.line ? row.caretX(from.column) : 0;
        // A line feed that is selected shows as half a letter.
        float end = line == to.line ? row.caretX(to.column) : row.width + cell * 0.5f;
        painter.rect(x, line * lineHeight, end - x, lineHeight, Paint.color(color));
    }

    @Override
    protected boolean isTextWanted() {
        return editable;
    }

    @Override
    protected float[] getTextInputArea() {
        Vector2f at = page.convertPoint(row(caret.line).caretX(caret.column), caret.line * lineHeight, this);
        return new float[]{Math.max(0, Math.min(getWidth(), at.x)), Math.max(0, Math.min(getHeight(), at.y)), 2,
            lineHeight};
    }
}
