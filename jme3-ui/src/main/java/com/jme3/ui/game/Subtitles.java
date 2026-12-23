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
package com.jme3.ui.game;

import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.List;

/**
 * What someone says, at the bottom of the screen. Style sheets call it
 * "subtitles", each text "subtitle", and the name of who speaks ".speaker".
 */
public class Subtitles extends UiElement implements UiRoot.Updating {

    /** A text and how long it stays. */
    private static final class Line {
        private final UiElement element;
        private float timeLeft;

        Line(UiElement element, float timeLeft) {
            this.element = element;
            this.timeLeft = timeLeft;
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private int most = 3;

    /**
     * Creates an area without texts.
     */
    public Subtitles() {
        super("subtitles");
        set(Styles.POSITION, Styles.Position.ABSOLUTE);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
    }

    /**
     * Sets how many texts there can be. The oldest go first.
     *
     * @param most the largest number
     * @return this area
     */
    public Subtitles setMost(int most) {
        this.most = most;
        while (lines.size() > most) {
            remove(lines.get(0));
        }
        return this;
    }

    /**
     * Shows a text for as long as it takes to read it.
     *
     * @param speaker who says it, or null
     * @param text the text
     */
    public void show(String speaker, String text) {
        show(speaker, text, Math.max(1.5f, 0.8f + text.length() / 16f));
    }

    /**
     * Shows a text.
     *
     * @param speaker who says it, or null
     * @param text the text
     * @param seconds how long it stays, for example the length of the sound
     */
    public void show(String speaker, String text, float seconds) {
        show(speaker, new Label(text), seconds);
    }

    /**
     * Shows a text with several looks.
     *
     * @param speaker who says it, or null
     * @param text the text, for example a {@link com.jme3.ui.widget.RichText}
     * @param seconds how long it stays
     */
    public void show(String speaker, UiElement text, float seconds) {
        UiElement element = new UiElement("subtitle");
        if (speaker != null) {
            element.add(new Label(speaker).addClass("speaker"));
        }
        element.add(text);
        lines.add(new Line(element, seconds));
        add(element);
        setMost(most);
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
    }

    /**
     * Takes all texts away.
     */
    public void clear() {
        for (Line line : new ArrayList<>(lines)) {
            remove(line);
        }
    }

    private void remove(Line line) {
        lines.remove(line);
        line.element.removeFromParent();
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        for (Line line : new ArrayList<>(lines)) {
            line.timeLeft -= tpf;
            if (line.timeLeft <= 0) {
                remove(line);
            }
        }
        if (lines.isEmpty()) {
            getRoot().removeUpdating(this);
        }
    }
}
