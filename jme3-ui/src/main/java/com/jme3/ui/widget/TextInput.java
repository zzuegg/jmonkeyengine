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

import com.jme3.math.Vector2f;
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.TextEvent;
import com.jme3.ui.style.Styles;
import com.jme3.ui.event.UiEvent;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What {@link TextField} and {@link TextArea} have in common: text that the
 * user can select, change, copy and undo.
 */
public abstract class TextInput extends ValueElement<String> {

    /** The problem that a narrator has told. */
    private String told;
    private final TextEditor editor;
    private String hint = "";
    private final Label placeholder = new Label("");
    private Predicate<String> filter = s -> true;
    private Function<? super String, String> check = s -> null;
    /** Says what is wrong with the text. */
    private final Popup problem = new Popup() {
        @Override
        boolean isDismissable() {
            return false;
        }
    };

    TextInput(String type, String text, boolean multiline) {
        super(type, text);
        editor = new TextEditor(this, multiline);
        placeholder.addClass("placeholder");
        problem.addClass("problem").set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
        getInteraction().setFocusable(true);
        on(EventType.TEXT, this::type);
        on(EventType.COMPOSE, e -> {
            e.consume();
            editor.compose(e.getText(), e.getCaret());
        });
        on(EventType.KEY_DOWN, editor::key);
        on(EventType.POINTER_DOWN, e -> pointer(e, true));
        on(EventType.POINTER_MOVE, e -> pointer(e, false));
        // Selecting text must not move the window around it.
        on(EventType.DRAG, UiEvent::consume);
        on(EventType.FOCUS, e -> focusChanged(true));
        on(EventType.BLUR, e -> focusChanged(false));
    }

    TextEditor getEditor() {
        return editor;
    }

    Label getPlaceholderLabel() {
        return placeholder;
    }

    private void type(TextEvent e) {
        e.consume();
        editor.insert(e.getText(), true);
    }

    private void pointer(PointerEvent e, boolean press) {
        if (e.getButton() == PointerEvent.PRIMARY) {
            e.consume();
            editor.pointer(e, press);
        }
    }

    private void focusChanged(boolean focused) {
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
        editor.updateCaret(0, focused);
        editor.requestPaint();
        onFocusChanged(focused);
        if (!focused && isWrong()) {
            // The last good text comes back.
            showProblem(null);
            onValueChanged();
        }
    }

    void onFocusChanged(boolean focused) {
    }

    boolean allows(String text) {
        return filter.test(text);
    }

    void textEdited(String text) {
        showProblem(check.apply(text));
        placeholder.setShown(text.isEmpty());
        if (!isWrong()) {
            edit(text);
        }
    }

    /** Tells whether the text does not pass the check now. */
    final boolean isWrong() {
        return hasState("invalid");
    }

    private void showProblem(String message) {
        setState("invalid", message != null);
        if (message == null || message.isEmpty() || getRoot() == null) {
            problem.close();
            told = null;
            return;
        }
        problem.detachAllChildren();
        problem.add(new Label(message));
        if (!problem.isOpen()) {
            problem.open(this, Popup.Side.BELOW);
        }
        if (!message.equals(told)) {
            announce(message, false);
        }
        told = message;
    }

    @Override
    protected void onDetached() {
        problem.close();
        super.onDetached();
    }

    /** Scrolls down by a number of lines, or up if it is negative. */
    void scrollLines(int lines) {
    }

    /** Scrolls so that the caret can be seen. */
    abstract void revealCaret();

    /**
     * Refuses some texts while the user types.
     *
     * @param filter gets the text that would result, and returns false to
     *     refuse the change
     * @return this widget
     */
    public TextInput setFilter(Predicate<String> filter) {
        this.filter = filter;
        return this;
    }

    /**
     * Tells the user what is wrong with the text while they type. Listeners
     * don't get such a text, and the last good one comes back when the user
     * leaves the widget. It has the state "invalid" meanwhile, and the message
     * is a popup with the class "problem".
     *
     * @param check gets the text, and returns a message, or null if the text is
     *     good
     * @return this widget
     */
    public TextInput setCheck(Function<? super String, String> check) {
        this.check = check;
        return this;
    }

    /**
     * Sets a hint that is shown while there is no text.
     *
     * @param text the hint
     * @return this widget
     */
    public TextInput setPlaceholder(String text) {
        hint = text;
        placeholder.setText(isMixed() ? MIXED : hint);
        return this;
    }

    /**
     * Selects a part of the text and puts the caret at its end.
     *
     * @param from the index of the first selected char
     * @param to the index after the last selected char
     */
    public void select(int from, int to) {
        editor.select(from, to);
    }

    /**
     * Returns the selected text.
     *
     * @return the text, or an empty string
     */
    public String getSelectedText() {
        return editor.getSelected();
    }

    /**
     * Gives the keyboard to this widget. It must be a part of a panel.
     */
    public void requestFocus() {
        getRoot().getContext().getInput().setFocus(this, false);
    }

    @Override
    protected String accept(String next) {
        return next == null ? "" : next;
    }

    @Override
    protected boolean isEditing() {
        return hasState("focus");
    }

    @Override
    protected String findSpokenName(Narrator narrator) {
        String name = super.findSpokenName(narrator);
        return name.isEmpty() ? hint : name;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return editor.isPassword() ? "" : editor.getText();
    }

    @Override
    protected boolean isSpokenByLetter() {
        return true;
    }

    @Override
    protected void onValueChanged() {
        showProblem(null);
        editor.setText(isMixed() ? "" : getValue());
        placeholder.setText(isMixed() ? MIXED : hint);
        placeholder.setShown(isMixed() || getValue().isEmpty());
    }

    @Override
    public void update(float tpf) {
        super.update(tpf);
        editor.updateCaret(tpf, hasState("focus"));
    }

    @Override
    protected float[] getTextInputArea() {
        float[] box = editor.getCaretBox();
        Vector2f at = editor.convertPoint(box[0], box[1], this);
        // A caret that is scrolled out of view is at the nearest edge.
        box[0] = Math.max(0, Math.min(getWidth(), at.x));
        box[1] = Math.max(0, Math.min(getHeight(), at.y));
        return box;
    }

    static void fill(UiElement e) {
        e.css("position: absolute; left: 0; top: 0; right: 0");
    }
}
