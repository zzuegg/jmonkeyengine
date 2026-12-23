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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.KeyInput;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.UiAction;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests how input becomes events, without a window.
 */
public class UiInputTest {

    private UiInput input;
    private UiRoot root;
    private Node gui;
    private Node world;
    private final List<String> log = new ArrayList<>();

    /**
     * Creates a screen panel of 400 by 300 over a 3D scene.
     */
    @BeforeEach
    public void setUp() {
        Camera cam = new Camera(400, 300);
        cam.setFrustumPerspective(45, 4 / 3f, 1, 100);
        cam.setLocation(new Vector3f(0, 0, 10));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        ViewPort view = new ViewPort("test", cam);
        root = new UiRoot(new UiContext(new DesktopAssetManager(true), false), 400, 300);
        root.setQueueBucket(Bucket.Inherit);
        root.setLocalTranslation(0, 300, 0);
        root.css("align-items: start");
        gui = new Node("gui");
        gui.setQueueBucket(Bucket.Gui);
        gui.attachChild(root);
        world = new Node("world");
        input = root.getContext().getInput();
        input.addScene(world, view);
        input.addScene(gui, view);
    }

    private void update() {
        for (Node scene : new Node[]{world, gui}) {
            scene.updateLogicalState(0.02f);
            scene.updateGeometricState();
        }
        input.update(0.02f);
    }

    private UiElement box(String name) {
        UiElement e = new UiElement().css("size: 100px 50px; background: #fff").id(name);
        root.add(e);
        return e;
    }

    private void logEvents(UiElement e, List<EventType<?>> types) {
        for (EventType<?> type : types) {
            e.on(type, event -> log.add(e.getName() + " " + type));
        }
    }

    private void clickAt(float x, float y) {
        input.pointerButton(0, true, x, 300 - y);
        input.pointerButton(0, false, x, 300 - y);
    }

    @Test
    public void testHoverFollowsPointerAndLayout() {
        UiElement a = box("a");
        UiElement b = box("b");
        logEvents(a, List.of(EventType.POINTER_ENTER, EventType.POINTER_LEAVE));
        logEvents(b, List.of(EventType.POINTER_ENTER, EventType.POINTER_LEAVE));
        update();
        assertFalse(input.pointerMoved(300, 290));
        assertTrue(input.pointerMoved(50, 290));
        assertTrue(a.hasState("hover"));
        assertTrue(input.pointerMoved(50, 220));
        assertFalse(a.hasState("hover"));
        // The panel changes under a pointer that stays where it is.
        a.setShown(false);
        update();
        assertNull(input.getHovered());
        assertEquals(List.of("a pointer enter", "a pointer leave", "b pointer enter", "b pointer leave"), log);
    }

    @Test
    public void testClickNeedsPressAndReleaseOnSameElement() {
        UiElement a = box("a");
        UiElement b = box("b");
        logEvents(a, List.of(EventType.CLICK));
        logEvents(b, List.of(EventType.CLICK));
        update();
        clickAt(50, 25);
        input.pointerButton(0, true, 50, 275);
        assertTrue(a.hasState("pressed"));
        input.pointerButton(0, false, 50, 225);
        assertFalse(a.hasState("pressed"));
        // Pressed in the game, released over the panel: not for the panel.
        assertFalse(input.pointerButton(0, true, 300, 100));
        assertFalse(input.pointerButton(0, false, 50, 225));
        assertEquals(List.of("a click"), log);
    }

    @Test
    public void testDoubleClickCounts() {
        List<Integer> counts = new ArrayList<>();
        box("a").onClick(e -> counts.add(e.getClickCount()));
        update();
        clickAt(50, 25);
        clickAt(50, 25);
        input.update(1);
        clickAt(50, 25);
        assertEquals(List.of(1, 2, 1), counts);
    }

    @Test
    public void testDisabledCoversButGetsNothing() {
        UiElement a = box("a");
        logEvents(a, List.of(EventType.CLICK, EventType.POINTER_ENTER));
        a.setEnabled(false);
        update();
        assertTrue(input.pointerButton(0, true, 50, 275));
        assertTrue(input.pointerButton(0, false, 50, 275));
        assertEquals(List.of(), log);
    }

    @Test
    public void testDragAndDrop() {
        UiElement a = box("a");
        UiElement b = box("b");
        List<EventType<?>> all = List.of(EventType.DRAG_START, EventType.DRAG_END, EventType.CLICK);
        logEvents(a, all);
        a.on(EventType.DRAG_START, e -> e.setDragData("apple"));
        b.on(EventType.DRAG_OVER, e -> {
            if ("apple".equals(e.getDragData())) {
                e.consume();
            }
        });
        b.on(EventType.DROP, e -> log.add("got " + e.getDragData()));
        update();
        input.pointerButton(0, true, 50, 275);
        input.pointerMoved(52, 275);
        assertEquals(List.of(), log);
        input.pointerMoved(50, 225);
        assertTrue(b.hasState("drop"));
        input.pointerMoved(300, 100);
        assertFalse(b.hasState("drop"));
        input.pointerMoved(50, 225);
        input.pointerButton(0, false, 50, 225);
        assertEquals(List.of("a drag start", "got apple", "a drag end"), log);
        assertNull(input.getCaptured());
    }

    @Test
    public void testFocusMovesByKeysAndGeometry() {
        root.css("flex-direction: row; flex-wrap: wrap; align-items: start");
        UiElement[] boxes = new UiElement[6];
        for (int i = 0; i < 6; i++) {
            boxes[i] = box("b" + i);
            boxes[i].css("margin: 10px");
            boxes[i].getInteraction().setFocusable(true);
        }
        boxes[1].setEnabled(false);
        update();
        clickAt(20, 20);
        assertSame(boxes[0], input.getFocus());
        assertFalse(boxes[0].hasState("focus-visible"));
        input.key(KeyInput.KEY_TAB, true, false);
        assertSame(boxes[2], input.getFocus());
        assertTrue(boxes[2].hasState("focus-visible"));
        assertTrue(root.hasState("focus-within"));
        input.key(KeyInput.KEY_DOWN, true, false);
        assertSame(boxes[5], input.getFocus());
        input.key(KeyInput.KEY_LEFT, true, false);
        assertSame(boxes[4], input.getFocus());
        input.setModifiers(KeyEvent.SHIFT);
        input.key(KeyInput.KEY_TAB, true, false);
        assertSame(boxes[3], input.getFocus());
        boxes[3].removeFromParent();
        update();
        assertNull(input.getFocus());
        assertFalse(root.hasState("focus-within"));
    }

    @Test
    public void testKeysClickAndShortcutsRun() {
        UiElement a = box("a");
        logEvents(a, List.of(EventType.CLICK));
        a.getInteraction().setFocusable(true);
        UiAction save = new UiAction("Save", () -> log.add("save")).shortcut("ctrl+s");
        input.addAction(save);
        update();
        input.setFocus(a, true);
        assertTrue(input.key(KeyInput.KEY_SPACE, true, false));
        assertFalse(input.key(KeyInput.KEY_S, true, false));
        input.setModifiers(KeyEvent.CTRL);
        assertTrue(input.key(KeyInput.KEY_S, true, false));
        save.setEnabled(false);
        assertFalse(input.key(KeyInput.KEY_S, true, false));
        assertEquals(List.of("a click", "save"), log);
    }

    @Test
    public void testModalAndOverlay() {
        UiElement a = box("a");
        UiElement dialog = box("dialog");
        UiElement menu = box("menu");
        for (UiElement e : List.of(a, dialog, menu)) {
            logEvents(e, List.of(EventType.CLICK));
        }
        update();
        input.addModal(dialog, null);
        clickAt(50, 25);
        clickAt(50, 125);
        clickAt(50, 75);
        assertEquals(List.of("dialog click"), log);
        // A menu that the dialog opened gets input too.
        input.addOverlay(menu, dialog, () -> {
            input.removeOverlay(menu);
            log.add("dismissed");
        });
        clickAt(50, 125);
        clickAt(50, 75);
        clickAt(300, 200);
        clickAt(300, 200);
        assertEquals(List.of("dialog click", "menu click", "dialog click", "dismissed"), log);
    }

    @Test
    public void testAnySpatialReactsBehindPanel() {
        Geometry cube = new Geometry("cube", new Box(1, 1, 1));
        world.attachChild(cube);
        Interaction.of(cube).onClick(e -> log.add("cube " + Math.round(e.getContactPoint().z)));
        Interaction.of(cube).onState("hover", on -> log.add("hover " + on));
        update();
        clickAt(200, 150);
        UiElement cover = box("cover");
        cover.css("position: absolute; inset: 0; width: auto; height: auto");
        update();
        clickAt(200, 150);
        assertEquals(List.of("hover true", "cube 1", "hover false"), log);
    }

    @Test
    public void testHiddenPanelsLetThePointerThrough() {
        box("a");
        update();
        assertTrue(input.pointerMoved(50, 290));
        gui.setCullHint(Spatial.CullHint.Always);
        assertFalse(input.pointerMoved(50, 290));
    }

    @Test
    public void testPanelsThatStartHiddenCanBeShown() {
        gui.setCullHint(Spatial.CullHint.Always);
        UiElement a = box("a");
        update();
        gui.setCullHint(Spatial.CullHint.Inherit);
        assertTrue(input.pointerMoved(50, 290));
        a.setCullHint(Spatial.CullHint.Always);
        update();
        assertEquals(0, root.getTriangleCount());
        a.setCullHint(Spatial.CullHint.Inherit);
        update();
        assertTrue(root.getTriangleCount() > 0);
    }
}
