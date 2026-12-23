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

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.ui.Narrator;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.List;

/**
 * Options in a circle, such as weapons or spells. The direction of the pointer
 * or of a stick selects, so the exact place does not matter.
 *
 * <p>There are two ways to use it. The game can open it on the press of a key
 * and call {@link #choose()} on the release. Or it stays open until the user
 * clicks or presses enter. Escape closes it without choosing.
 *
 * <p>Style sheets call it "radial-menu", with "grid-color" for the circle and
 * "selection-color" for the selected part, and each option "radial-option".
 */
public class RadialMenu extends UiElement implements UiRoot.Updating {

    /** How far a stick must be pushed. */
    private static final float DEAD_ZONE = 0.4f;
    private static final float INNER = 0.42f;
    private static final float GAP = 5;

    /** One of the options. */
    private static final class Option {
        private final String text;
        private final Runnable command;
        private final UiElement element;
        /** How much it is lit, from 0 to 1. */
        private float light;

        Option(String text, Runnable command, UiElement element) {
            this.text = text;
            this.command = command;
            this.element = element;
        }
    }

    private final List<Option> options = new ArrayList<>();
    private final Label text = new Label("");
    private final List<Runnable> closeListeners = new ArrayList<>();
    private int selected = -1;
    private UiInput input;

    /**
     * Creates a menu without options.
     */
    public RadialMenu() {
        super("radial-menu");
        set(Styles.POSITION, Styles.Position.ABSOLUTE);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        add(text.addClass("text"));
        getInteraction().setFocusable(true);
        on(EventType.CLICK, e -> {
            e.consume();
            point(e);
            choose();
        });
        on(EventType.KEY_DOWN, this::key);
    }

    /**
     * Adds an option.
     *
     * @param icon the name of a symbol
     * @param text the text in the middle while it is selected
     * @param command what it does
     * @return this menu
     */
    public RadialMenu option(String icon, String text, Runnable command) {
        return option(new Icon(icon), text, command);
    }

    /**
     * Adds an option.
     *
     * @param content what to show in its part of the circle
     * @param text the text in the middle while it is selected
     * @param command what it does
     * @return this menu
     */
    public RadialMenu option(UiElement content, String text, Runnable command) {
        UiElement element = new UiElement("radial-option").add(content);
        element.set(Styles.POSITION, Styles.Position.ABSOLUTE);
        element.set(Styles.POINTER_EVENTS, Styles.PointerEvents.NONE);
        options.add(new Option(text, command, element));
        add(element);
        return this;
    }

    /**
     * Opens the menu in the middle of a panel. Only the menu gets events until
     * it closes.
     *
     * @param root the panel
     */
    public void open(UiRoot root) {
        if (getRoot() != null) {
            return;
        }
        select(-1);
        for (Option option : options) {
            option.light = 0;
        }
        input = root.getContext().getInput();
        root.add(this);
        root.addUpdating(this);
        input.addModal(this, this::close);
        root.update(0);
        input.setFocus(this, false);
        setState("open", true);
    }

    /**
     * Closes the menu without choosing.
     */
    public void close() {
        if (getRoot() != null) {
            removeFromParent();
        }
    }

    @Override
    protected void onDetached() {
        super.onDetached();
        setState("open", false);
        UiInput before = input;
        input = null;
        if (before != null) {
            before.removeModal(this);
            for (Runnable listener : new ArrayList<>(closeListeners)) {
                listener.run();
            }
        }
    }

    /**
     * Calls back when the menu closes, with or without a choice.
     *
     * @param listener called after it has closed
     * @return this menu
     */
    public RadialMenu onClose(Runnable listener) {
        closeListeners.add(listener);
        return this;
    }

    /**
     * Closes the menu and does what the selected option is for, if one is.
     */
    public void choose() {
        if (getRoot() == null) {
            return;
        }
        Option option = selected < 0 ? null : options.get(selected);
        close();
        if (option != null) {
            option.command.run();
        }
    }

    /**
     * Returns the selected option.
     *
     * @return its index, or -1 if none is
     */
    public int getSelected() {
        return selected;
    }

    /**
     * Selects an option.
     *
     * @param index its index, or -1 for none
     */
    public final void select(int index) {
        if (index == selected) {
            return;
        }
        if (selected >= 0) {
            options.get(selected).element.setState("selected", false);
        }
        selected = index;
        text.setText(index < 0 ? "" : options.get(index).text);
        if (index >= 0) {
            options.get(index).element.setState("selected", true);
        }
    }

    /**
     * Selects by the direction of a stick. Nothing changes while it is close to
     * the middle, so the choice stays when the stick is let go.
     *
     * @param x how far it is to the right, from -1 to 1
     * @param y how far it is up, from -1 to 1
     */
    public void point(float x, float y) {
        if (FastMath.sqrt(x * x + y * y) >= DEAD_ZONE && !options.isEmpty()) {
            float part = FastMath.atan2(x, y) / FastMath.TWO_PI * options.size();
            select(Math.floorMod(Math.round(part), options.size()));
        }
    }

    private void point(PointerEvent e) {
        point(e.getPoint(this));
    }

    private void point(Vector2f p) {
        if (p == null) {
            return;
        }
        float x = p.x - getWidth() / 2;
        float y = getHeight() / 2 - p.y;
        if (FastMath.sqrt(x * x + y * y) < getWidth() / 2 * INNER * 0.6f) {
            select(-1);
        } else {
            // Beyond the ring counts too.
            point(x, y);
        }
    }

    private void key(KeyEvent e) {
        int count = options.size();
        switch (e.getKeyCode()) {
            case KeyInput.KEY_RIGHT:
            case KeyInput.KEY_DOWN:
                select(count == 0 ? -1 : (selected + 1) % count);
                break;
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_UP:
                select(count == 0 ? -1 : selected <= 0 ? count - 1 : selected - 1);
                break;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_SPACE:
                choose();
                break;
            default:
                return;
        }
        e.consume();
    }

    private Vector2f pointer;

    @Override
    public void update(float tpf) {
        Vector2f now = input.getPointer(this);
        if (now != null && (pointer == null || pointer.distanceSquared(now) > 0.25f)) {
            // The first place says nothing: the pointer may have been there for long.
            if (pointer != null) {
                point(now);
            }
            pointer = now.clone();
        }
        boolean changed = false;
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            float goal = i == selected ? 1 : 0;
            if (option.light != goal) {
                option.light +=
                        (goal - option.light)
                                * (getRoot().getContext().isReducedMotion()
                                        ? 1
                                        : 1 - (float) Math.exp(-22 * tpf));
                option.light = Math.abs(goal - option.light) < 0.01f ? goal : option.light;
                changed = true;
            }
        }
        if (changed) {
            requestPaint();
        }
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        pointer = null;
    }

    @Override
    protected void onResized() {
        super.onResized();
        // The size of the options is known now.
        float middle = getWidth() / 2 * (1 + INNER) / 2;
        for (int i = 0; i < options.size(); i++) {
            UiElement e = options.get(i).element;
            float angle = FastMath.TWO_PI * i / options.size();
            e.set(Styles.TRANSLATE_X, getWidth() / 2 + FastMath.sin(angle) * middle - e.getWidth() / 2);
            e.set(Styles.TRANSLATE_Y, getHeight() / 2 - FastMath.cos(angle) * middle - e.getHeight() / 2);
        }
    }

    @Override
    protected Vector2f placeFloating(float left, float top, Vector2f size, float areaWidth, float areaHeight) {
        return new Vector2f(Math.round((areaWidth - size.x) / 2), Math.round((areaHeight - size.y) / 2));
    }

    @Override
    protected void paintContent(Painter painter) {
        float r = getWidth() / 2;
        float inner = r * INNER;
        ColorRGBA quiet = getStyle(Styles.GRID_COLOR);
        ColorRGBA lit = getStyle(Styles.SELECTION_COLOR);
        int count = options.size();
        painter.circle(r, r, inner - GAP, Paint.color(quiet));
        for (int i = 0; i < count; i++) {
            float light = options.get(i).light;
            float outer = r - 6 + 6 * light;
            ColorRGBA color = new ColorRGBA().interpolateLocal(quiet, lit, light);
            if (count == 1) {
                painter.ring(r, r, inner, outer, 0, 360, false, Paint.color(color));
                continue;
            }
            float gap = GAP / ((inner + outer) / 2) * FastMath.RAD_TO_DEG;
            float sweep = 360f / count;
            painter.ring(r, r, inner, outer, (i - 0.5f) * sweep + gap / 2, sweep - gap, false, Paint.color(color));
        }
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return text.getText();
    }
}
