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

import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import java.util.ArrayList;
import java.util.List;

/**
 * A question or a message that has to be answered before anything else.
 *
 * <pre>new MessageBox(MessageKind.QUESTION, "Save the level?", "It has changes.")
 *         .option("Save", this::save)
 *         .option("Don't save", this::quit)
 *         .cancel("Cancel")
 *         .openModal(root);</pre>
 *
 * <p>The first option is the one that the enter key chooses. The escape key and
 * the button in the title close the box without choosing. Style sheets call it
 * "message-box", and its last row "dialog-buttons". More widgets, such as a
 * text field, can be added to {@link #getContent()}.
 */
public class MessageBox extends Window {

    private final UiElement content = new UiElement("message-content");
    private final UiElement buttons = new UiElement("dialog-buttons");
    private final List<Runnable> dismissListeners = new ArrayList<>();
    private final String text;
    private boolean answered;

    /**
     * Creates a box without buttons.
     *
     * @param kind what it is about, or null for no icon
     * @param title the text of the title bar
     * @param text the message
     */
    public MessageBox(MessageKind kind, String title, String text) {
        super(title);
        addType("message-box");
        this.text = text;
        Label message = new Label(text);
        message.addClass("message");
        content.add(message);
        UiElement row = new UiElement("message-row");
        if (kind != null) {
            row.add(kind.createIcon());
        }
        super.getContent().add(row.add(content), buttons);
        onClose(() -> {
            if (!answered) {
                for (Runnable listener : new ArrayList<>(dismissListeners)) {
                    listener.run();
                }
            }
        });
    }

    /**
     * Adds a button that closes the box and does something.
     *
     * @param text the text of the button, best a verb such as "Delete"
     * @param command what to do then
     * @return this box
     */
    public MessageBox option(String text, Runnable command) {
        Button button = new Button(text);
        if (buttons.getElements().isEmpty()) {
            button.addClass("primary");
        }
        button.onClick(e -> {
            e.consume();
            answered = true;
            close();
            command.run();
        });
        buttons.add(button);
        return this;
    }

    /**
     * Shows the last added option as one that destroys something. The enter key
     * then chooses another one, if there is one.
     *
     * @return this box
     */
    public MessageBox dangerous() {
        List<UiElement> all = buttons.getElements();
        all.get(all.size() - 1).removeClass("primary").addClass("danger");
        return this;
    }

    /**
     * Adds a button that only closes the box.
     *
     * @param text the text of the button, for example "Cancel"
     * @return this box
     */
    public MessageBox cancel(String text) {
        Button button = new Button(text);
        if (buttons.getElements().isEmpty()) {
            button.addClass("primary");
        }
        button.onClick(e -> {
            e.consume();
            close();
        });
        buttons.add(button);
        return this;
    }

    /**
     * Calls back when the box is closed without choosing an option.
     *
     * @param listener called after it has closed
     * @return this box
     */
    public MessageBox onDismiss(Runnable listener) {
        dismissListeners.add(listener);
        return this;
    }

    /** Returns the part below the message. */
    @Override
    public UiElement getContent() {
        return content;
    }

    @Override
    public void openModal(UiRoot root) {
        answered = false;
        if (buttons.getElements().isEmpty()) {
            cancel("OK");
        }
        super.openModal(root);
        // Elements can only get the focus once their style is known.
        root.update(0);
        List<UiElement> all = buttons.getElements();
        UiElement first = all.stream().filter(b -> !b.hasStyleClass("danger")).findFirst().orElse(all.get(0));
        root.getContext().getInput().setFocus(first, false);
    }

    @Override
    protected String findSpokenName(Narrator narrator) {
        return super.findSpokenName(narrator) + ", " + text;
    }
}
