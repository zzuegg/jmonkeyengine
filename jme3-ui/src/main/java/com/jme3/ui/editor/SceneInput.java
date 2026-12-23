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
package com.jme3.ui.editor;

import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.ui.UiInput;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;

/**
 * Passes the pointer and the keyboard of a {@link SceneView} on to what reacts in
 * the scene.
 */
final class SceneInput {

    private final SceneView view;
    private final UiInput input;
    /** Whether something in the scene took the last press. */
    private boolean pressed;
    /** Whether that button is still down. */
    private boolean held;
    private boolean cursorChanged;

    SceneInput(SceneView view, UiInput input) {
        this.view = view;
        this.input = input;
        input.addScene(view.getScene(), view.getViewPort());
    }

    UiInput getInput() {
        return input;
    }

    /** Leaves the input as it was before. */
    void end() {
        reset();
        input.removeScene(view.getScene());
    }

    void reset() {
        input.setPointerPresent(false);
        input.reset();
        pressed = false;
        held = false;
        showCursor();
    }

    /** Tells whether the press that an event belongs to is for the scene. */
    boolean isPressed() {
        return pressed;
    }

    private Vector2f place(PointerEvent e) {
        Vector2f p = e.getPoint(view);
        Camera camera = view.getCamera();
        return p == null ? null : new Vector2f(p.x / view.getWidth() * camera.getWidth(),
                (1 - p.y / view.getHeight()) * camera.getHeight());
    }

    void move(PointerEvent e) {
        Vector2f p = place(e);
        // A gizmo or a button over the scene covers what is behind it.
        input.setPointerPresent(p != null && (held || e.getTarget() == view));
        input.setModifiers(e.getModifiers());
        if (p != null) {
            input.pointerMoved(p.x, p.y);
        }
    }

    void leave() {
        input.setPointerPresent(false);
        input.update(0);
    }

    /** Returns true if something in the scene takes the press. */
    boolean press(PointerEvent e) {
        pressed = false;
        held = false;
        move(e);
        Vector2f p = place(e);
        pressed = p != null && e.getTarget() == view && input.pointerButton(e.getButton(), true, p.x, p.y);
        held = pressed;
        return pressed;
    }

    void release(PointerEvent e) {
        held = false;
        Vector2f p = place(e);
        if (pressed && p != null) {
            input.setModifiers(e.getModifiers());
            input.pointerButton(e.getButton(), false, p.x, p.y);
        }
    }

    void cancel() {
        held = false;
        if (pressed) {
            input.cancelPointer();
        }
    }

    /** The keyboard goes to something outside of the view. */
    void blur() {
        input.setFocus(null, false);
    }

    boolean scroll(PointerEvent e) {
        input.setModifiers(e.getModifiers());
        return e.getTarget() == view && input.scrolled(e.getDeltaX(), e.getDeltaY());
    }

    boolean key(KeyEvent e, boolean down) {
        input.setModifiers(e.getModifiers());
        return input.key(e.getKeyCode(), down, e.isRepeating());
    }

    void update(float tpf) {
        input.update(tpf);
        showCursor();
    }

    private void showCursor() {
        boolean over = input.getHovered() != null || input.getCaptured() != null;
        if (over) {
            view.set(Styles.CURSOR, input.getCursor());
        } else if (cursorChanged) {
            view.set(Styles.CURSOR, null);
        }
        cursorChanged = over;
    }

    /** Returns the caret in the view, see {@link SceneView#getTextInputArea()}. */
    float[] getTextArea() {
        float[] box = input.getTextArea();
        if (box == null) {
            return null;
        }
        float x = view.getWidth() / view.getCamera().getWidth();
        float y = view.getHeight() / view.getCamera().getHeight();
        return new float[]{box[0] * x, view.getHeight() - (box[1] + box[3]) * y, box[2] * x, box[3] * y};
    }

    static void check(UiInput input, UiInput outer) {
        if (input == outer) {
            throw new IllegalArgumentException("The scene needs its own input, not that of the panel around it.");
        }
    }

    /** Shares the copied text with the interface around the view. */
    void connect(UiInput outer) {
        check(input, outer);
        input.setClipboard(outer.getClipboard());
    }

    /** Registers what does not depend on whether the scene has an input. */
    static void listen(SceneView view) {
        view.on(EventType.TEXT, e -> {
            SceneInput in = view.getSceneInput();
            if (in != null && in.input.text(e.getText())) {
                e.consume();
            }
        });
        view.on(EventType.COMPOSE, e -> {
            SceneInput in = view.getSceneInput();
            if (in != null && in.input.compose(e.getText(), e.getCaret())) {
                e.consume();
            }
        });
    }
}
