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
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.event.KeyEvent;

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

    private static final float WHEEL_NOTCH = 120;

    private final UiInput input = new UiInput();
    private final Listener listener = new Listener();
    private final Node layer = new Node("UI");
    private UiContext context;
    private UiRoot screen;
    private float scale = 1;
    private int cameraWidth;
    private int cameraHeight;

    /** Passes device events on. */
    private final class Listener extends RawInputListenerAdapter {

        @Override
        public void onMouseMotionEvent(MouseMotionEvent evt) {
            if (!getApplication().getInputManager().isCursorVisible()) {
                return;
            }
            boolean used = false;
            if (evt.getDX() != 0 || evt.getDY() != 0) {
                used = input.pointerMoved(evt.getX(), evt.getY());
            }
            if (evt.getDeltaWheel() != 0) {
                used |= input.scrolled(0, evt.getDeltaWheel() / WHEEL_NOTCH);
            }
            if (used) {
                evt.setConsumed();
            }
        }

        @Override
        public void onMouseButtonEvent(MouseButtonEvent evt) {
            if (getApplication().getInputManager().isCursorVisible()
                    && input.pointerButton(evt.getButtonIndex(), evt.isPressed(), evt.getX(), evt.getY())) {
                evt.setConsumed();
            }
        }

        @Override
        public void onKeyEvent(KeyInputEvent evt) {
            int modifier = modifierOf(evt.getKeyCode());
            if (modifier != 0) {
                int held = input.getModifiers();
                input.setModifiers(evt.isPressed() ? held | modifier : held & ~modifier);
            }
            boolean used = input.key(evt.getKeyCode(), evt.isPressed() || evt.isRepeating(), evt.isRepeating());
            char c = evt.getKeyChar();
            boolean command = (input.getModifiers() & (KeyEvent.CTRL | KeyEvent.META)) != 0
                    && (input.getModifiers() & KeyEvent.ALT) == 0;
            if (!used && !command && (evt.isPressed() || evt.isRepeating()) && c >= ' ' && c != 127) {
                used = input.text(String.valueOf(c));
            }
            if (used) {
                evt.setConsumed();
            }
        }

        private int modifierOf(int keyCode) {
            switch (keyCode) {
                case KeyInput.KEY_LSHIFT:
                case KeyInput.KEY_RSHIFT:
                    return KeyEvent.SHIFT;
                case KeyInput.KEY_LCONTROL:
                case KeyInput.KEY_RCONTROL:
                    return KeyEvent.CTRL;
                case KeyInput.KEY_LMENU:
                case KeyInput.KEY_RMENU:
                    return KeyEvent.ALT;
                case KeyInput.KEY_LMETA:
                case KeyInput.KEY_RMETA:
                    return KeyEvent.META;
                default:
                    return 0;
            }
        }
    }

    @Override
    protected void initialize(Application app) {
        context = new UiContext(app.getAssetManager());
        context.setInput(input);
        context.setLinearOutput(app.getContext().getSettings().isGammaCorrection());
        screen = new UiRoot(context);
        screen.id("screen");
        layer.attachChild(screen);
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
        input.removeScene(layer);
        layer.removeFromParent();
        app.getGuiViewPort().detachScene(layer);
    }

    @Override
    protected void onEnable() {
        InputManager manager = getApplication().getInputManager();
        if (manager != null) {
            manager.addRawInputListener(listener);
        }
        layer.setCullHint(Spatial.CullHint.Inherit);
    }

    @Override
    protected void onDisable() {
        InputManager manager = getApplication().getInputManager();
        if (manager != null) {
            manager.removeRawInputListener(listener);
        }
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
        input.update(tpf);
        context.update();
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
