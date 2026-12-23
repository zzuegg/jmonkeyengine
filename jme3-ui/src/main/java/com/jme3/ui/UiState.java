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

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.CursorShape;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.KeyModifiers;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.InputEvent;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.input.event.NavigationEvent;
import com.jme3.input.event.TextEditingEvent;
import com.jme3.input.event.TextInputEvent;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.event.KeyEvent;
import java.util.Arrays;

/**
 * Brings the user interface into an application:
 * <pre>
 * UiState ui = new UiState();
 * stateManager.attach(ui);
 * // later, for example in initialize() of another state:
 * ui.getScreen().add(new Button("Play").onClick(e -&gt; play()));
 * </pre>
 * It provides the style sheets and fonts, a panel that covers the screen, and
 * the input for all scenes. Clicks on the user interface do not reach the
 * input mappings of the game.
 */
public class UiState extends BaseAppState {

    /** Gets events before the game does. */
    private static final int PRIORITY = 100;

    private final UiInput input = new UiInput();
    private final Listener listener = new Listener();
    private Node layer;
    private boolean gamepadNavigation = true;
    private boolean navigationBefore;
    private boolean typing;
    private float[] textArea;
    private UiContext context;
    private UiRoot screen;
    private float scale = 1;
    private int cameraWidth;
    private int cameraHeight;

    /** Passes device events on. */
    private final class Listener extends RawInputListenerAdapter {

        @Override
        public void onMouseMotionEvent(MouseMotionEvent evt) {
            if (!followCursor()) {
                return;
            }
            input.setModifiers(modifiersOf(evt));
            boolean used = false;
            if (evt.getDX() != 0 || evt.getDY() != 0) {
                used = input.pointerMoved(evt.getX(), evt.getY());
            }
            if (evt.getScrollX() != 0 || evt.getScrollY() != 0) {
                used |= input.scrolled(evt.getScrollX(), evt.getScrollY());
            }
            if (used) {
                evt.setConsumed();
            }
        }

        @Override
        public void onMouseButtonEvent(MouseButtonEvent evt) {
            // A release always counts, because the cursor can be hidden during a press.
            boolean visible = followCursor();
            if (!visible && evt.isPressed()) {
                return;
            }
            input.setModifiers(modifiersOf(evt));
            if (input.pointerButton(evt.getButtonIndex(), evt.isPressed(), evt.getX(), evt.getY())) {
                evt.setConsumed();
            }
        }

        @Override
        public void onKeyEvent(KeyInputEvent evt) {
            input.setModifiers(modifiersOf(evt));
            boolean pressed = evt.isPressed() || evt.isRepeating();
            boolean used = input.key(evt.getKeyCode(), pressed, evt.isRepeating());
            // A key that types must not also move the player.
            used |= pressed && input.isForTyping(evt.getKeyCode());
            followFocus();
            if (used) {
                evt.setConsumed();
            }
        }

        @Override
        public void onTextInput(TextInputEvent evt) {
            if (input.text(evt.getText())) {
                evt.setConsumed();
            }
        }

        @Override
        public void onTextEditing(TextEditingEvent evt) {
            if (input.compose(evt.getText(), evt.getStart() + evt.getLength())) {
                evt.setConsumed();
            }
        }

        @Override
        public void onNavigation(NavigationEvent evt) {
            if (gamepadNavigation && input.navigate(keyFor(evt.getAction()), evt.isPressed(), evt.isRepeating(),
                    evt.getAction() == NavigationEvent.Action.PREVIOUS)) {
                evt.setConsumed();
            }
        }

        @Override
        public void onJoyAxisEvent(JoyAxisEvent evt) {
            // Behind a dialog the player stands still.
            if (gamepadNavigation && input.getModal() != null) {
                evt.setConsumed();
            }
        }

        @Override
        public void onJoyButtonEvent(JoyButtonEvent evt) {
            if (gamepadNavigation && input.getModal() != null && evt.isPressed()) {
                evt.setConsumed();
            }
        }

        private int keyFor(NavigationEvent.Action action) {
            switch (action) {
                case UP:
                    return KeyInput.KEY_UP;
                case DOWN:
                    return KeyInput.KEY_DOWN;
                case LEFT:
                    return KeyInput.KEY_LEFT;
                case RIGHT:
                    return KeyInput.KEY_RIGHT;
                case ACCEPT:
                    return KeyInput.KEY_RETURN;
                case CANCEL:
                    return KeyInput.KEY_ESCAPE;
                default:
                    return KeyInput.KEY_TAB;
            }
        }

        private int modifiersOf(InputEvent evt) {
            int held = evt.getModifiers();
            return ((held & KeyModifiers.SHIFT) != 0 ? KeyEvent.SHIFT : 0)
                    | ((held & KeyModifiers.CTRL) != 0 ? KeyEvent.CTRL : 0)
                    | ((held & KeyModifiers.ALT) != 0 ? KeyEvent.ALT : 0)
                    | ((held & KeyModifiers.META) != 0 ? KeyEvent.META : 0);
        }
    }

    /** The clipboard of the operating system. */
    private final class SystemClipboard implements UiInput.Clipboard {

        @Override
        public String getText() {
            return getApplication().getInputManager().getClipboardText();
        }

        @Override
        public boolean setText(String text) {
            return getApplication().getInputManager().setClipboardText(text);
        }
    }

    /** Returns whether the cursor can be seen, and tells the input. */
    private boolean followCursor() {
        InputManager manager = getApplication().getInputManager();
        boolean visible = manager == null || manager.isCursorVisible();
        input.setPointerPresent(visible);
        return visible;
    }

    /** Tells the system whether text can be entered, and where. */
    private void followFocus() {
        InputManager manager = getApplication().getInputManager();
        if (manager == null) {
            return;
        }
        boolean wanted = isEnabled() && input.isTextWanted();
        if (wanted != typing) {
            typing = wanted;
            if (wanted) {
                manager.startTextInput();
            } else {
                manager.stopTextInput();
            }
        }
        float[] area = wanted ? input.getTextArea() : null;
        if (area != null && !Arrays.equals(area, textArea)) {
            manager.setTextInputArea(Math.round(area[0]), Math.round(area[1]), Math.max(1, Math.round(area[2])),
                    Math.max(1, Math.round(area[3])), 0);
        }
        textArea = area;
    }

    private static CursorShape shapeOf(String cursor) {
        switch (cursor) {
            case "text":
                return CursorShape.TEXT;
            case "pointer":
            case "grab":
                return CursorShape.POINTER;
            case "crosshair":
                return CursorShape.CROSSHAIR;
            case "move":
            case "grabbing":
                return CursorShape.MOVE;
            case "ew-resize":
            case "col-resize":
                return CursorShape.RESIZE_HORIZONTAL;
            case "ns-resize":
            case "row-resize":
                return CursorShape.RESIZE_VERTICAL;
            case "nwse-resize":
                return CursorShape.RESIZE_NWSE;
            case "nesw-resize":
                return CursorShape.RESIZE_NESW;
            case "not-allowed":
                return CursorShape.NOT_ALLOWED;
            case "wait":
                return CursorShape.WAIT;
            default:
                return CursorShape.DEFAULT;
        }
    }

    @Override
    protected void initialize(Application app) {
        context = new UiContext(app.getAssetManager());
        context.setInput(input);
        context.setLinearOutput(app.getContext().getSettings().isGammaCorrection());
        screen = new UiRoot(context);
        screen.id("screen");
        layer = new Node("UI");
        layer.attachChild(screen);
        if (app.getInputManager() != null) {
            input.setClipboard(new SystemClipboard());
        }
        layer.setQueueBucket(Bucket.Gui);
        screen.setQueueBucket(Bucket.Inherit);
        if (app instanceof SimpleApplication) {
            input.addScene(((SimpleApplication) app).getRootNode(), app.getViewPort());
            ((SimpleApplication) app).getGuiNode().attachChild(layer);
        } else {
            app.getGuiViewPort().attachScene(layer);
        }
        input.addScene(layer, app.getGuiViewPort());
        resize();
    }

    @Override
    protected void cleanup(Application app) {
        // Everything is made again if the state is attached another time.
        screen.detachAllChildren();
        screen.removeFromParent();
        input.removeScene(layer);
        if (app instanceof SimpleApplication) {
            input.removeScene(((SimpleApplication) app).getRootNode());
            layer.removeFromParent();
        } else {
            app.getGuiViewPort().detachScene(layer);
        }
        input.setFocus(null, false);
        input.reset();
        layer = null;
        screen = null;
        context = null;
    }

    @Override
    protected void onEnable() {
        InputManager manager = getApplication().getInputManager();
        if (manager != null) {
            manager.addRawInputListener(listener, PRIORITY);
            navigationBefore = manager.isNavigationEventsEnabled();
            manager.setNavigationEventsEnabled(gamepadNavigation || navigationBefore);
        }
        layer.setCullHint(Spatial.CullHint.Inherit);
    }

    @Override
    protected void onDisable() {
        InputManager manager = getApplication().getInputManager();
        if (manager != null) {
            manager.removeRawInputListener(listener);
            manager.setNavigationEventsEnabled(navigationBefore);
            manager.setCursorShape(CursorShape.DEFAULT);
        }
        input.reset();
        followFocus();
        layer.setCullHint(Spatial.CullHint.Always);
    }

    private void resize() {
        Camera cam = getApplication().getGuiViewPort().getCamera();
        cameraWidth = cam.getWidth();
        cameraHeight = cam.getHeight();
        screen.setLocalTranslation(0, cameraHeight, 0);
        screen.setLocalScale(scale);
        screen.setPixelsPerUnit(scale);
        screen.setSize(cameraWidth / scale, cameraHeight / scale);
    }

    @Override
    public void update(float tpf) {
        Camera cam = getApplication().getGuiViewPort().getCamera();
        if (cam.getWidth() != cameraWidth || cam.getHeight() != cameraHeight) {
            resize();
        }
        if (layer.getParent() == null) {
            layer.updateLogicalState(tpf);
        }
        boolean visible = followCursor();
        input.update(tpf);
        followFocus();
        if (visible && getApplication().getInputManager() != null) {
            getApplication().getInputManager().setCursorShape(shapeOf(input.getCursor()));
        }
        if (context.getNarrator() != null) {
            context.getNarrator().update(input, tpf);
        }
        context.update();
    }

    /**
     * Chooses whether a gamepad can move the focus and press buttons. This is on
     * at first. While a modal window is open, the game gets nothing from
     * gamepads then.
     *
     * @param on false to keep gamepads for the game
     */
    public void setGamepadNavigation(boolean on) {
        gamepadNavigation = on;
        if (isInitialized() && isEnabled() && getApplication().getInputManager() != null) {
            getApplication().getInputManager().setNavigationEventsEnabled(on || navigationBefore);
        }
    }

    @Override
    public void render(RenderManager rm) {
        if (layer.getParent() == null) {
            layer.updateGeometricState();
        }
    }

    /**
     * Lets the pointer reach another scene.
     *
     * @param scene the root of the scene
     * @param viewPort the view that shows it
     */
    public void addScene(Spatial scene, ViewPort viewPort) {
        input.addScene(scene, viewPort);
    }

    /**
     * Makes everything on the screen panel larger or smaller.
     *
     * @param scale the number of pixels for one unit, for example 2 on a screen
     *     with very small pixels
     */
    public void setScale(float scale) {
        this.scale = scale;
        if (screen != null) {
            resize();
        }
    }

    /**
     * Returns the number of pixels for one unit of the screen panel.
     *
     * @return the scale
     */
    public float getScale() {
        return scale;
    }

    /**
     * Returns the style sheets, fonts and assets that panels share.
     *
     * @return the context, or null before the state is initialized
     */
    public UiContext getContext() {
        return context;
    }

    /**
     * Returns the panel that covers the screen. Where nothing is drawn, the
     * pointer reaches the game behind it.
     *
     * @return the panel, or null before the state is initialized
     */
    public UiRoot getScreen() {
        return screen;
    }

    /**
     * Returns the events and the focus of the user interface.
     *
     * @return the input (not null)
     */
    public UiInput getInput() {
        return input;
    }
}
