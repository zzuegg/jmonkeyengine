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

import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;

/**
 * Messages that appear in a corner and go away by themselves. Add it to the
 * element that they lie over, such as the screen. Style sheets call it
 * "notifications", which has the place of the corner, and each message
 * "notification", with the state "shown" while it is not coming or going.
 */
public class Notifications extends UiElement implements UiRoot.Updating {

    private static final float FADE = 0.2f;

    private final List<Notice> notices = new ArrayList<>();
    private int most = 5;

    /**
     * A message.
     */
    public final class Notice extends UiElement {
        private final UiElement text = new UiElement("notification-text");
        private final Label message;
        private ProgressBar progress;
        private float timeLeft;
        private float age;
        private boolean closing;

        private Notice(MessageKind kind, String title, String message) {
            super("notification");
            this.message = new Label(message);
            if (title != null) {
                text.add(new Label(title).addClass("notification-title"));
            }
            text.add(this.message.addClass("message"));
            Button close = new Button();
            close.addClass("quiet").add(new Icon("close"));
            close.onClick(e -> close());
            add(kind.createIcon(), text, close);
            set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        }

        /**
         * Adds a button that does something and closes the message.
         *
         * @param name the text of the button
         * @param command what to do
         * @return this message
         */
        public Notice option(String name, Runnable command) {
            Button button = new Button(name);
            button.addClass("small").onClick(e -> {
                close();
                command.run();
            });
            text.add(button);
            return this;
        }

        /**
         * Sets how long the message stays.
         *
         * @param seconds the time, or a negative number to stay until it is
         *     closed
         * @return this message
         */
        public Notice setDuration(float seconds) {
            timeLeft = seconds;
            return this;
        }

        /**
         * Changes the text below the title.
         *
         * @param message the new text
         * @return this message
         */
        public Notice setText(String message) {
            this.message.setText(message);
            return this;
        }

        /**
         * Shows how far something is. The message stays until it is closed.
         *
         * @param value how much is done, from 0 to 1, or a negative number if
         *     nobody knows
         * @return this message
         */
        public Notice setProgress(float value) {
            if (progress == null) {
                progress = new ProgressBar(Math.max(0, value));
                text.add(progress);
                timeLeft = -1;
            }
            progress.setBusy(value < 0);
            if (value >= 0) {
                progress.setValue(value);
            }
            return this;
        }

        /** Lets the message go. */
        public void close() {
            if (!closing) {
                closing = true;
                age = 0;
                setState("shown", false);
            }
        }
    }

    /**
     * Creates an area without messages.
     */
    public Notifications() {
        super("notifications");
        set(Styles.POSITION, Styles.Position.ABSOLUTE);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
    }

    /**
     * Sets how many messages there can be. The oldest go first.
     *
     * @param most the largest number
     * @return this area
     */
    public Notifications setMost(int most) {
        this.most = most;
        return this;
    }

    /**
     * Shows a message for some seconds, longer for longer texts.
     *
     * @param kind what it is about
     * @param title the first line, or null for none
     * @param text the message
     * @return the message, to change it
     */
    public Notice show(MessageKind kind, String title, String text) {
        Notice notice = new Notice(kind, title, text);
        announce(title == null ? text : title + ", " + text, false);
        notice.timeLeft = 4 + text.length() * 0.05f;
        notices.add(notice);
        add(notice);
        int open = 0;
        for (int i = notices.size() - 1; i >= 0; i--) {
            if (!notices.get(i).closing && ++open > most) {
                notices.get(i).close();
            }
        }
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
        return notice;
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        for (Notice notice : new ArrayList<>(notices)) {
            // A long step, such as loading a level, must not swallow a message.
            float step = Math.min(tpf, 0.1f);
            notice.age += step;
            if (notice.closing) {
                if (notice.age >= FADE) {
                    notices.remove(notice);
                    notice.removeFromParent();
                }
                continue;
            }
            notice.setState("shown", true);
            // The user can still read it.
            if (notice.timeLeft >= 0 && !notice.hasState("hover")) {
                notice.timeLeft = Math.max(0, notice.timeLeft - step);
                if (notice.timeLeft == 0) {
                    notice.close();
                }
            }
        }
        if (notices.isEmpty()) {
            getRoot().removeUpdating(this);
        }
    }
}
