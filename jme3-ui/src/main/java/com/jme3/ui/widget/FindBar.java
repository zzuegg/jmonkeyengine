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
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;

/**
 * Finds and replaces in a {@link CodeEditor}.
 */
final class FindBar extends UiElement {

    private final CodeEditor editor;
    private final TextField wanted = new TextField("");
    private final TextField next = new TextField("");
    private final Label count = new Label("");
    private final UiElement replacing = new UiElement("find-row");
    private final Button matchCase = new Button("Aa");

    FindBar(CodeEditor editor) {
        super("find-bar");
        this.editor = editor;
        css("position: absolute");
        wanted.setPlaceholder("Find").css("width: 170px");
        next.setPlaceholder("Replace with").css("width: 170px");
        wanted.onChange(text -> search());
        wanted.onSubmit(text -> editor.goToMatch(!isShiftHeld(), false));
        next.onSubmit(text -> replace(false));
        matchCase.onClick(e -> {
            e.consume();
            matchCase.setState("checked", !matchCase.hasState("checked"));
            search();
        });
        Tooltip.attach(matchCase, "Only with the same upper and lower case");
        UiElement row = new UiElement("find-row").add(wanted, count.addClass("dim").css("width: 62px"), matchCase,
                button("arrow-up", () -> editor.goToMatch(false, false)),
                button("arrow-down", () -> editor.goToMatch(true, false)), button("close", this::close));
        Button one = new Button("Replace");
        one.onClick(e -> replace(false));
        Button all = new Button("All");
        all.onClick(e -> replace(true));
        replacing.add(next, one, all);
        add(row, replacing);
        on(EventType.KEY_DOWN, e -> {
            if (e.getKeyCode() == KeyInput.KEY_ESCAPE) {
                e.consume();
                close();
            } else if (e.getKeyCode() == KeyInput.KEY_F3) {
                e.consume();
                editor.goToMatch(!e.isHeld(KeyEvent.SHIFT), false);
            }
        });
    }

    private static Button button(String icon, Runnable command) {
        Button b = new Button("");
        b.add(new Icon(icon));
        b.onClick(e -> {
            e.consume();
            command.run();
        });
        return b;
    }

    private boolean isShiftHeld() {
        return (getRoot().getContext().getInput().getModifiers() & KeyEvent.SHIFT) != 0;
    }

    void open(String text, boolean replace) {
        setShown(true);
        replacing.setShown(replace);
        if (!text.isEmpty()) {
            wanted.setValue(text);
        }
        getRoot().update(0);
        wanted.requestFocus();
        wanted.select(0, wanted.getValue().length());
        search();
    }

    void close() {
        setShown(false);
        editor.setSearch("", false);
        getRoot().getContext().getInput().setFocus(editor, false);
    }

    private void search() {
        refresh();
        editor.goToMatch(true, true);
        showCount();
    }

    private void replace(boolean all) {
        if (all) {
            editor.replaceAll(next.getValue());
        } else {
            editor.replaceMatch(next.getValue());
        }
    }

    /** Finds the text again after the code has changed. */
    void refresh() {
        if (isShown()) {
            editor.setSearch(wanted.getValue(), matchCase.hasState("checked"));
        }
    }

    void showCount() {
        if (isShown()) {
            int all = editor.getMatchCount();
            int now = editor.getMatch();
            count.setText(wanted.getValue().isEmpty() ? "" : all == 0 ? "None" : now == 0 ? "" + all
                    : now + " of " + all);
        }
    }
}
