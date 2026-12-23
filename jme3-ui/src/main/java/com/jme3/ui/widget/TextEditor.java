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

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.Narrator;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * The text of a {@link TextInput}, with its caret, selection and history. Style
 * sheets call it "text" and the caret "caret".
 */
final class TextEditor extends UiElement {

    private static final int MAX_HISTORY = 200;
    private static final int CARET_ROOM = 2;
    private static final int LINE_FEED_WIDTH = 5;

    private static final class State {
        private final String text;
        private final int caret;
        private final int anchor;

        private State(String text, int caret, int anchor) {
            this.text = text;
            this.caret = caret;
            this.anchor = anchor;
        }
    }

    private final TextInput host;
    private final boolean multiline;
    private final UiElement caretElement = new UiElement("caret");
    private int pageLines = 10;
    /** Text of an input method that is not finished yet, and the caret in it. */
    private String composed = "";
    private int composedCaret;
    private final List<State> undo = new ArrayList<>();
    private final List<State> redo = new ArrayList<>();
    private String text = "";
    private boolean password;
    private int caret;
    private int anchor;
    private float wantedX = Float.NaN;
    private boolean typing;
    private boolean byWord;
    private float blink;
    private TextLayout layout;
    private ComputedStyle layoutStyle;
    private float layoutWidth;

    TextEditor(TextInput host, boolean multiline) {
        super("text");
        this.host = host;
        this.multiline = multiline;
        caretElement.set(Styles.POSITION, Styles.Position.ABSOLUTE);
        add(caretElement);
        caretElement.setShown(false);
    }

    String getText() {
        return text;
    }

    /** Replaces everything, without a step in the history. */
    void setText(String next) {
        if (!next.equals(text)) {
            text = next;
            undo.clear();
            redo.clear();
            typing = false;
            caret = Math.min(caret, text.length());
            anchor = Math.min(anchor, text.length());
            textChanged();
        }
    }

    /** Sets how many lines the page keys move. */
    void setPageLines(int lines) {
        pageLines = Math.max(1, lines);
    }

    boolean isPassword() {
        return password;
    }

    void setPassword(boolean password) {
        this.password = password;
        textChanged();
    }

    private void textChanged() {
        layout = null;
        requestLayout();
    }

    @Override
    protected void onStyleChanged() {
        layout = null;
    }

    private TextLayout layout(float width) {
        ComputedStyle s = getStyle();
        if (layout == null || layoutStyle != s || multiline && layoutWidth != width) {
            String shown = text.substring(0, caret) + composed + text.substring(caret);
            shown = password ? "\u2022".repeat(shown.length()) : shown;
            layout = new TextLayout(shown, getRoot().getContext().getFont(s.get(Styles.FONT)),
                    s.get(Styles.FONT_SIZE).getValue(), s.get(Styles.LINE_HEIGHT), s.get(Styles.LETTER_SPACING),
                    multiline ? width : Float.POSITIVE_INFINITY, multiline, false);
            layoutStyle = s;
            layoutWidth = width;
        }
        // Leaves room for a caret at the right edge.
        layout.align(s.get(Styles.TEXT_ALIGN), width - CARET_ROOM);
        return layout;
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        TextLayout t = layout(availableWidth);
        store.set((float) Math.ceil(t.getWidth()) + CARET_ROOM, t.getHeight());
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        placeCaret();
    }

    private void placeCaret() {
        TextLayout t = layout(getContentWidth());
        Vector2f size = new Vector2f();
        caretElement.measure(getWidth(), t.getLineHeight(), Float.NaN, t.getLineHeight(), size);
        float x = getContentLeft() + t.getCaretX(caret + composedCaret);
        float y = getContentTop() + t.getCaretLine(caret + composedCaret) * t.getLineHeight();
        caretElement.set(Styles.LEFT, Length.px(Math.round(x)));
        caretElement.set(Styles.TOP, Length.px(y));
        caretElement.set(Styles.HEIGHT, Length.px(t.getLineHeight()));
    }

    /** The place of the caret: x, y, width, height. */
    float[] getCaretBox() {
        TextLayout t = layout(getContentWidth());
        return new float[]{getContentLeft() + t.getCaretX(caret + composedCaret),
            getContentTop() + t.getCaretLine(caret + composedCaret) * t.getLineHeight(), 2, t.getLineHeight()};
    }

    /** Shows text that is not finished yet at the caret, or ends that with an empty text. */
    void compose(String next, int caretInside) {
        if (!next.isEmpty() && caret != anchor) {
            delete(Math.min(caret, anchor), Math.max(caret, anchor));
        }
        composed = next;
        composedCaret = Math.max(0, Math.min(next.length(), caretInside));
        blink = 0;
        textChanged();
        if (getRoot() != null && getWidth() > 0) {
            host.revealCaret();
        }
    }

    @Override
    protected void paintContent(Painter painter) {
        TextLayout t = layout(getContentWidth());
        float left = getContentLeft();
        float top = getContentTop();
        if (caret != anchor && host.hasState("focus")) {
            int from = Math.min(caret, anchor);
            int to = Math.max(caret, anchor);
            Paint paint = Paint.color(getStyle(Styles.SELECTION_COLOR));
            for (int line = t.getCaretLine(from); line <= t.getCaretLine(to); line++) {
                int start = Math.max(from, t.getLineStart(line));
                int end = Math.min(to, t.getLineEnd(line));
                float y = top + line * t.getLineHeight();
                float[] ranges = t.getRanges(line, start, end);
                for (int i = 0; i < ranges.length; i += 2) {
                    painter.rect(left + ranges[i], y, ranges[i + 1] - ranges[i], t.getLineHeight(), paint);
                }
                if (to > t.getLineEnd(line)) {
                    // A line feed that is selected shows as a short bar.
                    float x = t.getCaretX(t.getLineEnd(line)) - (t.isRightToLeft(line) ? LINE_FEED_WIDTH : 0);
                    painter.rect(left + x, y, LINE_FEED_WIDTH, t.getLineHeight(), paint);
                }
            }
        }
        Label.paintText(painter, t, left, top, getStyle());
        if (!composed.isEmpty()) {
            int end = caret + composed.length();
            ColorRGBA color = getStyle(Styles.COLOR);
            for (int line = t.getCaretLine(caret); line <= t.getCaretLine(end); line++) {
                float y = top + (line + 1) * t.getLineHeight() - 2;
                float[] ranges = t.getRanges(line, Math.max(caret, t.getLineStart(line)),
                        Math.min(end, t.getLineEnd(line)));
                for (int i = 0; i < ranges.length; i += 2) {
                    painter.rect(left + ranges[i], y, ranges[i + 1] - ranges[i], 1, Paint.color(color));
                }
            }
        }
    }

    // -------------------------------------------------------------- editing

    private void remember(boolean isTyping) {
        if (!(isTyping && typing)) {
            undo.add(new State(text, caret, anchor));
            if (undo.size() > MAX_HISTORY) {
                undo.remove(0);
            }
        }
        typing = isTyping;
        redo.clear();
    }

    private void endComposing() {
        if (!composed.isEmpty()) {
            compose("", 0);
        }
    }

    /** Puts text in place of the selection, as the user. */
    void insert(String added, boolean isTyping) {
        endComposing();
        String clean = added.replace("\r\n", "\n").replace('\r', '\n');
        if (!multiline) {
            clean = clean.replace('\n', ' ');
        }
        int from = Math.min(caret, anchor);
        int to = Math.max(caret, anchor);
        String next = text.substring(0, from) + clean + text.substring(to);
        if (!host.allows(next)) {
            return;
        }
        remember(isTyping);
        text = next;
        caret = from + clean.length();
        anchor = caret;
        changed();
    }

    private void delete(int from, int to) {
        if (from == to) {
            return;
        }
        String next = text.substring(0, from) + text.substring(to);
        if (!host.allows(next)) {
            return;
        }
        remember(false);
        text = next;
        caret = from;
        anchor = from;
        changed();
    }

    private void changed() {
        wantedX = Float.NaN;
        blink = 0;
        textChanged();
        host.textEdited(text);
    }

    private void step(List<State> from, List<State> to) {
        if (from.isEmpty()) {
            return;
        }
        State s = from.remove(from.size() - 1);
        to.add(new State(text, caret, anchor));
        text = s.text;
        caret = s.caret;
        anchor = s.anchor;
        typing = false;
        changed();
    }

    void select(int from, int to) {
        anchor = Math.max(0, Math.min(from, text.length()));
        setCaret(Math.max(0, Math.min(to, text.length())), true);
    }

    String getSelected() {
        return text.substring(Math.min(caret, anchor), Math.max(caret, anchor));
    }

    private void setCaret(int index, boolean keepAnchor) {
        caret = index;
        if (!keepAnchor) {
            anchor = index;
        }
        typing = false;
        wantedX = Float.NaN;
        caretMoved();
    }

    private void caretMoved() {
        blink = 0;
        requestPaint();
        if (getRoot() != null && getWidth() > 0) {
            placeCaret();
            host.revealCaret();
        }
    }

    private int next(int i) {
        int to = Math.min(i + 1, text.length());
        while (!TextLayout.isCaretStop(text, to)) {
            to++;
        }
        return to;
    }

    private int previous(int i) {
        int to = Math.max(i - 1, 0);
        while (!TextLayout.isCaretStop(text, to)) {
            to--;
        }
        return to;
    }

    private void moveSideways(boolean forward, boolean word, boolean keepAnchor) {
        if (caret != anchor && !keepAnchor) {
            setCaret(forward ? Math.max(caret, anchor) : Math.min(caret, anchor), false);
        } else if (forward) {
            setCaret(word ? wordEnd(caret) : next(caret), keepAnchor);
        } else {
            setCaret(word ? wordStart(caret) : previous(caret), keepAnchor);
        }
    }

    /** Speaks the letter behind the caret after the user has moved it. */
    static void tellLetter(UiElement e, String text, int at) {
        Narrator narrator = e.getRoot() == null ? null : e.getRoot().getContext().getNarrator();
        if (narrator != null) {
            narrator.sayNow(at >= text.length() ? narrator.translate("end")
                    : narrator.textOfLetter(new String(Character.toChars(text.codePointAt(at)))));
        }
    }

    private void tellLine() {
        TextLayout t = layout(getContentWidth());
        int line = t.getCaretLine(caret);
        Narrator narrator = getRoot() == null ? null : getRoot().getContext().getNarrator();
        if (narrator != null) {
            String shown = text.substring(t.getLineStart(line), t.getLineEnd(line));
            narrator.sayNow(shown.isBlank() ? narrator.translate("empty") : shown);
        }
    }

    private boolean isWordPart(int i) {
        return Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_';
    }

    private int wordStart(int from) {
        int i = from;
        while (i > 0 && !isWordPart(i - 1)) {
            i--;
        }
        while (i > 0 && isWordPart(i - 1)) {
            i--;
        }
        return i;
    }

    private int wordEnd(int from) {
        int i = from;
        while (i < text.length() && !isWordPart(i)) {
            i++;
        }
        while (i < text.length() && isWordPart(i)) {
            i++;
        }
        return i;
    }

    private void moveLines(int lines, boolean keepAnchor) {
        TextLayout t = layout(getContentWidth());
        int line = t.getCaretLine(caret) + lines;
        float x = Float.isNaN(wantedX) ? t.getCaretX(caret) : wantedX;
        int to = line < 0 ? 0 : line >= t.getLineCount() ? text.length()
                : t.getIndexAt(x, (line + 0.5f) * t.getLineHeight());
        setCaret(to, keepAnchor);
        wantedX = x;
    }

    void key(KeyEvent e) {
        boolean shift = e.isHeld(KeyEvent.SHIFT);
        boolean word = e.isHeld(KeyEvent.CTRL) || e.isHeld(KeyEvent.ALT);
        if (!composed.isEmpty()) {
            // These keys are for the input method.
            e.consume();
            return;
        }
        TextLayout t = layout(getContentWidth());
        if (e.isCommand() && command(e, shift)) {
            e.consume();
            return;
        }
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_RIGHT:
                boolean right = e.getKeyCode() == KeyInput.KEY_RIGHT;
                moveSideways(right != t.isRightToLeft(t.getCaretLine(caret)), word, shift);
                if (!password) {
                    tellLetter(this, text, caret);
                }
                break;
            case KeyInput.KEY_UP:
            case KeyInput.KEY_DOWN:
                if (!multiline) {
                    return;
                }
                moveLines(e.getKeyCode() == KeyInput.KEY_UP ? -1 : 1, shift);
                tellLine();
                break;
            case KeyInput.KEY_PGUP:
            case KeyInput.KEY_PGDN:
                if (!multiline) {
                    return;
                }
                int lines = e.getKeyCode() == KeyInput.KEY_PGUP ? -pageLines : pageLines;
                host.scrollLines(lines);
                moveLines(lines, shift);
                tellLine();
                break;
            case KeyInput.KEY_HOME:
                setCaret(e.isCommand() ? 0 : t.getLineStart(t.getCaretLine(caret)), shift);
                break;
            case KeyInput.KEY_END:
                setCaret(e.isCommand() ? text.length() : t.getLineEnd(t.getCaretLine(caret)), shift);
                break;
            case KeyInput.KEY_BACK:
                delete(caret != anchor ? Math.min(caret, anchor) : word ? wordStart(caret) : previous(caret),
                        Math.max(caret, anchor));
                break;
            case KeyInput.KEY_DELETE:
                delete(Math.min(caret, anchor),
                        caret != anchor ? Math.max(caret, anchor) : word ? wordEnd(caret) : next(caret));
                break;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
                if (!multiline) {
                    return;
                }
                insert("\n", false);
                break;
            case KeyInput.KEY_SPACE:
                // The text event brings the space.
                break;
            default:
                return;
        }
        e.consume();
    }

    private boolean command(KeyEvent e, boolean shift) {
        UiInput.Clipboard clipboard = getRoot().getContext().getInput().getClipboard();
        switch (e.getKeyCode()) {
            case KeyInput.KEY_A:
                select(0, text.length());
                return true;
            case KeyInput.KEY_C:
            case KeyInput.KEY_X:
                if (caret != anchor && !password) {
                    boolean copied = clipboard.setText(getSelected());
                    if (copied && e.getKeyCode() == KeyInput.KEY_X) {
                        delete(Math.min(caret, anchor), Math.max(caret, anchor));
                    }
                }
                return true;
            case KeyInput.KEY_V:
                if (!clipboard.getText().isEmpty()) {
                    insert(clipboard.getText(), false);
                }
                return true;
            case KeyInput.KEY_Z:
                step(shift ? redo : undo, shift ? undo : redo);
                return true;
            case KeyInput.KEY_Y:
                step(redo, undo);
                return true;
            default:
                return false;
        }
    }

    void pointer(PointerEvent e, boolean press) {
        Vector2f p = e.getPoint(this);
        if (p == null) {
            return;
        }
        endComposing();
        int index = layout(getContentWidth()).getIndexAt(p.x - getContentLeft(), p.y - getContentTop());
        if (press) {
            byWord = e.getClickCount() == 2;
            if (e.getClickCount() >= 3) {
                select(0, text.length());
            } else if (byWord) {
                int start = index > 0 && isWordPart(index - 1) ? wordStart(index) : index;
                int end = index < text.length() && isWordPart(index) ? wordEnd(index) : index;
                select(start, end);
            } else {
                setCaret(index, e.isHeld(KeyEvent.SHIFT));
            }
        } else if (e.getClickCount() < 3) {
            int to = !byWord ? index : index >= anchor ? wordEnd(index) : wordStart(index);
            setCaret(to, true);
        }
    }

    void updateCaret(float tpf, boolean focused) {
        blink += tpf;
        if (!focused) {
            endComposing();
        }
        caretElement.setShown(focused);
        // Stays on for a moment after each move.
        caretElement.setState("off", blink % 1.06f > 0.53f);
    }
}
