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
package com.jme3.ui;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.event.PointerEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * A panel on the screen with the default style that tests can use like a
 * person: with a mouse and a keyboard, but without a window.
 */
public class TestPanel {

    /**
     * For all tests that don't add own files. The engine keeps every asset
     * manager until its thread ends, so one for each test fills the memory.
     */
    public static final AssetManager ASSETS = new DesktopAssetManager(true);

    private final int height;
    private final UiRoot root;
    private final UiInput input;
    private final Node gui = new Node("gui");
    private float time;

    /**
     * Creates an empty panel.
     *
     * @param assets loads fonts and styles
     * @param width the width of the screen
     * @param height the height of the screen
     */
    public TestPanel(AssetManager assets, int width, int height) {
        this.height = height;
        root = new UiRoot(new UiContext(assets), width, height);
        root.setLocalTranslation(0, height, 0);
        root.css("align-items: start");
        gui.setQueueBucket(Bucket.Gui);
        gui.attachChild(root);
        input = root.getContext().getInput();
        input.addScene(gui, new ViewPort("test", new Camera(width, height)));
        update();
    }

    /** Returns the panel. */
    public UiRoot getRoot() {
        return root;
    }

    /** Returns the input. */
    public UiInput getInput() {
        return input;
    }

    /** Runs one frame. */
    public void update() {
        gui.updateLogicalState(0.02f);
        gui.updateGeometricState();
        input.update(0.02f);
        if (root.getContext().getNarrator() != null) {
            root.getContext().getNarrator().update(input, 0.02f);
        }
    }

    /** Runs some frames. */
    public void update(int frames) {
        for (int i = 0; i < frames; i++) {
            update();
        }
    }

    /** Returns the left edge of an element on the panel. */
    public float left(UiElement e) {
        return e.localToWorld(Vector3f.ZERO, null).x;
    }

    /** Returns the distance of an element from the top of the panel. */
    public float top(UiElement e) {
        return height - e.localToWorld(Vector3f.ZERO, null).y;
    }

    /** Clicks the middle of an element. */
    public void click(UiElement e) {
        update();
        clickAt(left(e) + e.getWidth() / 2, top(e) + e.getHeight() / 2, 0);
    }

    /** Clicks a place, measured from the top left corner, while some modifier keys are held. */
    public void clickAt(float x, float y, int modifiers) {
        // Long enough after the last click to not be a double click.
        update(30);
        input.setModifiers(modifiers);
        input.pointerMoved(x, height - y);
        input.pointerButton(PointerEvent.PRIMARY, true, x, height - y);
        input.pointerButton(PointerEvent.PRIMARY, false, x, height - y);
        input.setModifiers(0);
        update();
    }

    /** Drags from the middle of an element. */
    public void drag(UiElement e, float dx, float dy) {
        update(30);
        dragFrom(left(e) + e.getWidth() / 2, top(e) + e.getHeight() / 2, dx, dy);
    }

    /** Drags from a place, measured from the top left corner. */
    public void dragFrom(float x, float y, float dx, float dy) {
        input.pointerMoved(x, height - y);
        input.pointerButton(PointerEvent.PRIMARY, true, x, height - y);
        for (int i = 1; i <= 10; i++) {
            input.pointerMoved(x + dx * i / 10, height - y - dy * i / 10);
            update();
        }
        input.pointerButton(PointerEvent.PRIMARY, false, x + dx, height - y - dy);
        update();
    }

    /** Presses a key. */
    public void key(int keyCode) {
        key(keyCode, 0);
    }

    /** Presses a key while some modifier keys are held. */
    public void key(int keyCode, int modifiers) {
        input.setModifiers(modifiers);
        input.key(keyCode, true, false);
        input.key(keyCode, false, false);
        input.setModifiers(0);
        update();
    }

    /** Types text. */
    public void type(String text) {
        input.text(text);
        update();
    }

    /** Finds a visible element by its type and its place among those with the same type, or returns null. */
    public UiElement find(String type, int index) {
        List<UiElement> found = new ArrayList<>();
        collect(root, type, found);
        return index < found.size() ? found.get(index) : null;
    }

    private static void collect(Spatial s, String type, List<UiElement> found) {
        if (s instanceof UiElement) {
            UiElement e = (UiElement) s;
            if (!e.isShown()) {
                return;
            }
            if (e.isStyleType(type)) {
                found.add(e);
            }
        }
        if (s instanceof Node) {
            for (Spatial child : ((Node) s).getChildren()) {
                collect(child, type, found);
            }
        }
    }
}
