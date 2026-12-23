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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.input.KeyInput;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Flying through a scene view, and using what is in the scene.
 */
public class SceneViewTest {

    private final Node scene = new Node("scene");
    private final Geometry box = new Geometry("box", new Box(1, 1, 1));
    private final List<String> events = new ArrayList<>();
    private TestPanel panel;
    private SceneView view;
    private Selection<Spatial> selection;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
        box.setModelBound(new BoundingBox());
        box.updateModelBound();
        scene.attachChild(box);
        scene.updateGeometricState();
        view = new SceneView(new RenderManager(new NullRenderer()), scene, 1);
        view.css("size: 400px 300px");
        view.getCamera().setLocation(new Vector3f(0, 0, 10));
        view.lookAt(Vector3f.ZERO);
        selection = new Selection<>();
        view.add(new SceneSelector(view, selection));
        panel.getRoot().add(view);
        panel.update(3);
    }

    private void hold(int button, boolean down) {
        panel.getInput().pointerButton(button, down, 200, 600 - 40);
        panel.update();
    }

    private void drag(float x, float y) {
        panel.getInput().pointerMoved(200 + x, 600 - 40 - y);
        panel.update();
    }

    @Test
    public void keysFlyWhileTheButtonIsHeld() {
        panel.getInput().setFocus(view, false);
        panel.getInput().key(KeyInput.KEY_W, true, false);
        panel.update(20);
        assertEquals(10, view.getCamera().getLocation().z, 1e-4f, "without the button, the keys are for others");
        panel.getInput().key(KeyInput.KEY_W, false, false);
        panel.getInput().pointerMoved(200, 600 - 40);
        hold(PointerEvent.SECONDARY, true);
        assertTrue(panel.getInput().key(KeyInput.KEY_W, true, false));
        panel.update(30);
        float z = view.getCamera().getLocation().z;
        assertTrue(z < 8, "z " + z);
        assertEquals(10, view.getCenter().distance(view.getCamera().getLocation()), 1e-3f);
        panel.getInput().scrolled(0, 2);
        assertEquals(6 * 1.44f, view.getFlySpeed(), 1e-3f);
        hold(PointerEvent.SECONDARY, false);
        panel.update(60);
        z = view.getCamera().getLocation().z;
        panel.update(10);
        assertEquals(z, view.getCamera().getLocation().z, 1e-4f, "stops when the button is let go");
    }

    @Test
    public void dragLooksAroundWhileFlying() {
        panel.getInput().pointerMoved(200, 600 - 40);
        hold(PointerEvent.SECONDARY, true);
        panel.getInput().key(KeyInput.KEY_E, true, false);
        panel.getInput().key(KeyInput.KEY_E, false, false);
        panel.update(60);
        Vector3f place = view.getCamera().getLocation().clone();
        drag(100, 50);
        assertEquals(0, place.distance(view.getCamera().getLocation()), 1e-4f, "it turns where it is");
        Vector3f d = view.getCamera().getDirection();
        assertTrue(d.x > 0.2f && d.y < -0.1f, "looks to the right and down: " + d);
        hold(PointerEvent.SECONDARY, false);
        hold(PointerEvent.SECONDARY, true);
        drag(150, 50);
        assertTrue(place.distance(view.getCamera().getLocation()) > 0.5f, "without keys it turns around the center");
    }

    private void useBox() {
        Interaction.of(box).on(EventType.CLICK, e -> events.add("click"));
        Interaction.of(box).on(EventType.DRAG, e -> events.add("drag"));
        view.setInput(new UiInput());
        panel.update();
    }

    @Test
    public void spatialsInTheSceneCanBeClicked() {
        useBox();
        panel.clickAt(200, 150, 0);
        assertEquals(List.of("click"), events);
        assertTrue(selection.getItems().isEmpty(), "the click was for the scene");
        panel.clickAt(20, 20, 0);
        assertEquals(1, events.size());
        view.setInput(null);
        panel.clickAt(200, 150, 0);
        assertEquals(1, events.size());
        assertEquals(List.of(box), selection.getItems());
    }

    @Test
    public void dragsInTheSceneLeaveTheViewAlone() {
        useBox();
        Vector3f place = view.getCamera().getLocation().clone();
        panel.dragFrom(200, 150, 60, 20);
        assertTrue(events.contains("drag"), events.toString());
        assertFalse(events.contains("click"));
        assertEquals(place, view.getCamera().getLocation());
        assertTrue(selection.getItems().isEmpty());
        assertNull(view.getInput().getCaptured());
    }

    @Test
    public void panelInTheSceneTakesText() {
        UiContext context = new UiContext(TestPanel.ASSETS);
        UiRoot screen = new UiRoot(context, 400, 200);
        screen.setLocalScale(0.01f);
        screen.setLocalTranslation(-2, 1, 3);
        TextField field = new TextField("");
        field.css("size: 400px 200px");
        screen.add(field);
        scene.attachChild(screen);
        view.setInput(context.getInput());
        for (int i = 0; i < 3; i++) {
            scene.updateLogicalState(0.02f);
            scene.updateGeometricState();
            panel.update();
        }
        assertFalse(panel.getInput().isTextWanted());
        panel.clickAt(200, 150, 0);
        assertTrue(panel.getInput().isTextWanted());
        assertEquals("text", panel.getInput().getCursor());
        assertTrue(panel.getInput().text("abc"));
        assertEquals("abc", field.getValue());
        panel.getInput().key(KeyInput.KEY_BACK, true, false);
        assertEquals("ab", field.getValue());
        float[] caret = panel.getInput().getTextArea();
        assertTrue(caret[0] > 0 && caret[0] < 400 && caret[1] > 300 && caret[1] < 600, "caret in the view");
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        assertEquals("ab", field.getSelectedText());
        // A click beside it gives the keys back.
        panel.clickAt(20, 20, 0);
        assertFalse(panel.getInput().isTextWanted());
        assertEquals("default", panel.getInput().getCursor());
    }

    @Test
    public void sceneNeedsItsOwnInput() {
        assertThrows(IllegalArgumentException.class, () -> view.setInput(panel.getInput()));
        assertNull(view.getInput());
    }

    @Test
    public void gizmoCoversTheScene() {
        useBox();
        com.jme3.ui.widget.Button cover = new com.jme3.ui.widget.Button("X");
        cover.css("position: absolute; left: 180px; top: 130px; size: 40px 40px");
        view.add(cover);
        panel.update(2);
        panel.clickAt(200, 150, 0);
        assertTrue(events.isEmpty());
        assertNull(view.getInput().getHovered());
        Vector2f beside = new Vector2f(170, 150);
        panel.getInput().pointerMoved(beside.x, 600 - beside.y);
        panel.update();
        assertEquals(box, view.getInput().getHovered());
    }
}
