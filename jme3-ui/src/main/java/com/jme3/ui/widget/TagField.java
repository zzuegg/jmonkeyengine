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
import com.jme3.ui.event.PointerEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A list of short words that the user types, such as the tags of an asset. The
 * enter key or a comma ends a word, and the backspace key takes the last one
 * out. Style sheets call it "tag-field", and each word "tag".
 */
public class TagField extends ValueElement<List<String>> {

    private final TextField field = new TextField("");
    /** What is shown for each word. It stays the same while others come and go, so that it can be clicked. */
    private final Map<String, UiElement> shown = new HashMap<>();
    /** Whether the last key or letter has changed the word that is typed. */
    private boolean typed;

    /**
     * Creates a field.
     *
     * @param tags the words at first
     */
    public TagField(List<String> tags) {
        super("tag-field", List.copyOf(tags));
        field.onSubmit(this::take);
        field.onChange(text -> {
            typed = true;
            // Pasted text can hold several.
            int comma = text.lastIndexOf(',');
            if (comma >= 0) {
                take(text.substring(0, comma));
                field.setValue(text.substring(comma + 1).stripLeading());
            }
        });
        field.on(EventType.KEY_DOWN, this::key);
        field.on(EventType.BLUR, e -> take(field.getValue()));
        on(EventType.POINTER_DOWN, e -> {
            if (e.getButton() == PointerEvent.PRIMARY && e.getTarget() == this) {
                // After the press has moved the focus to where it was.
                e.consume();
                field.requestFocus();
            }
        });
        setValue(tags);
    }

    /**
     * Shows a hint while no word is being typed.
     *
     * @param text the hint
     * @return this field
     */
    public TagField setPlaceholder(String text) {
        field.setPlaceholder(text);
        return this;
    }

    private void take(String text) {
        field.setValue("");
        typed = false;
        List<String> next = new ArrayList<>(getValue());
        for (String part : text.split(",")) {
            String word = part.trim();
            if (!word.isEmpty() && !next.contains(word)) {
                next.add(word);
            }
        }
        if (next.size() > getValue().size()) {
            edit(next);
            finishEdit();
        }
    }

    private void remove(String word) {
        List<String> next = new ArrayList<>(getValue());
        next.remove(word);
        edit(next);
        finishEdit();
    }

    private void key(KeyEvent e) {
        // The field has seen the key already.
        if (e.getKeyCode() == KeyInput.KEY_BACK && !typed && !e.isRepeating() && field.getValue().isEmpty()
                && !getValue().isEmpty()) {
            remove(getValue().get(getValue().size() - 1));
        }
        typed = false;
    }

    @Override
    protected List<String> accept(List<String> next) {
        return List.copyOf(next);
    }

    @Override
    protected void onValueChanged() {
        List<UiElement> wanted = new ArrayList<>();
        if (isMixed()) {
            wanted.add(new Label(MIXED));
            shown.clear();
        } else {
            shown.keySet().retainAll(getValue());
            for (String word : getValue()) {
                wanted.add(shown.computeIfAbsent(word, this::makeTag));
            }
        }
        wanted.add(field);
        for (UiElement old : getElements()) {
            if (!wanted.contains(old)) {
                old.removeFromParent();
            }
        }
        for (int i = 0; i < wanted.size(); i++) {
            UiElement e = wanted.get(i);
            if (i >= getElements().size() || getElements().get(i) != e) {
                e.removeFromParent();
                attachChildAt(e, i);
            }
        }
    }

    private UiElement makeTag(String word) {
        UiElement cross = new UiElement("tag-close").add(new Icon("close"));
        cross.onClick(e -> {
            e.consume();
            remove(word);
        });
        return new UiElement("tag").add(new Label(word), cross);
    }
}
