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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.PointerEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests moving the mouse from a menu to one inside of it.
 */
public class SubmenuTest {

    private TestPanel panel;
    private final List<String> log = new ArrayList<>();
    private Menu light;
    private Menu shape;
    private Menu menu;
    private float x;
    private float y;

    /**
     * Opens a menu, and with the mouse the first one inside of it.
     */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 800, 600);
        open(100);
    }

    private void open(float left) {
        light = new Menu();
        for (String name : List.of("Sun", "Lamp", "Spot", "Ambient")) {
            light.add(name, () -> log.add(name));
        }
        shape = new Menu().add("Box", () -> log.add("Box"));
        menu = new Menu().addMenu("Light", light).add("Insert models as links", () -> log.add("Insert"))
                .addMenu("Shape", shape).add("Other", () -> log.add("Other"));
        UiElement area = new UiElement("div");
        area.css("width: 800px; height: 600px");
        panel.getRoot().add(area);
        panel.update();
        menu.openAt(area, left, 100);
        panel.update(2);
        go(item(menu, 0), 0.5f);
        panel.update(2);
        assertTrue(light.isOpen());
    }

    private static UiElement item(Menu in, int index) {
        return in.getElements().get(index);
    }

    private void moveTo(float newX, float newY) {
        x = newX;
        y = newY;
        panel.getInput().pointerMoved(x, 600 - y);
    }

    private void go(UiElement to, float across) {
        moveTo(panel.left(to) + to.getWidth() * across, panel.top(to) + to.getHeight() / 2);
    }

    /** Moves in a straight line, with a frame for every few pixels, as a hand does. */
    private void glide(UiElement to, float across, float step) {
        float fromX = x;
        float fromY = y;
        float dx = panel.left(to) + to.getWidth() * across - fromX;
        float dy = panel.top(to) + to.getHeight() / 2 - fromY;
        int steps = (int) Math.ceil(Math.hypot(dx, dy) / step);
        for (int i = 1; i <= steps; i++) {
            // Mice count whole pixels.
            moveTo(Math.round(fromX + dx * i / steps), Math.round(fromY + dy * i / steps));
            panel.update();
        }
    }

    private void click() {
        panel.getInput().pointerButton(PointerEvent.PRIMARY, true, x, 600 - y);
        panel.getInput().pointerButton(PointerEvent.PRIMARY, false, x, 600 - y);
        panel.update();
    }

    @Test
    public void testDiagonalWayToEveryItem() {
        for (float step : new float[]{1, 3, 10, 40}) {
            for (int i = 0; i < 4; i++) {
                go(item(menu, 0), 0.5f);
                panel.update(2);
                glide(item(light, i), 0.3f, step);
                assertTrue(light.isOpen(), "item " + i + " with steps of " + step);
                panel.update(40);
                assertTrue(light.isOpen(), "It stays open once the mouse is there");
                assertTrue(item(light, i).hasState("focus"));
            }
        }
        click();
        assertEquals(List.of("Ambient"), log);
        assertFalse(menu.isOpen());
    }

    @Test
    public void testWayToTheLeft() {
        menu.close();
        panel.getRoot().detachAllChildren();
        // Only on the screen do menus stay inside of the panel.
        panel.getRoot().setQueueBucket(Bucket.Gui);
        open(780);
        assertTrue(panel.left(light) < panel.left(menu));
        glide(item(light, 3), 0.7f, 3);
        panel.update(40);
        assertTrue(light.isOpen());
    }

    @Test
    public void testStraightDownClosesAtOnce() {
        glide(item(menu, 1), 0.5f, 2);
        assertFalse(light.isOpen());
        assertTrue(item(menu, 1).hasState("focus"));
        glide(item(menu, 2), 0.5f, 2);
        panel.update();
        assertTrue(shape.isOpen());
    }

    @Test
    public void testStoppingOnTheWayChoosesTheItem() {
        UiElement next = item(menu, 1);
        glide(next, 0.7f, 3);
        assertTrue(light.isOpen());
        assertFalse(next.hasState("focus"));
        panel.update(20);
        assertFalse(light.isOpen());
        assertTrue(next.hasState("focus"));
    }

    @Test
    public void testTurningBackChoosesTheItem() {
        glide(item(menu, 1), 0.7f, 3);
        assertTrue(light.isOpen());
        glide(item(menu, 1), 0.2f, 3);
        assertFalse(light.isOpen());
    }

    @Test
    public void testClickOnTheWay() {
        glide(item(menu, 1), 0.7f, 3);
        assertTrue(light.isOpen());
        click();
        assertEquals(List.of("Insert"), log);
        assertFalse(menu.isOpen());
        assertFalse(light.isOpen());
    }

    @Test
    public void testKeyboardOnTheWay() {
        glide(item(menu, 1), 0.7f, 3);
        panel.key(KeyInput.KEY_DOWN);
        panel.update(40);
        assertTrue(light.isOpen(), "The mouse must not take over again");
    }

    @Test
    public void testOtherKeysChangeNothing() {
        glide(item(menu, 1), 0.7f, 3);
        panel.key(KeyInput.KEY_LCONTROL);
        panel.update(20);
        assertTrue(item(menu, 1).hasState("focus"));
        assertFalse(light.isOpen());
    }

    @Test
    public void testJumpOverTheSecondMenu() {
        menu.close();
        Menu third = new Menu().add("One", () -> { }).add("Two", () -> { }).add("Three", () -> { });
        Menu second = new Menu().addMenu("More", third).add("A", () -> { }).add("B", () -> { });
        menu = new Menu().addMenu("First", second).add("Below the first one", () -> { });
        menu.openAt(panel.getRoot().getElements().get(0), 20, 60);
        panel.update(2);
        go(item(menu, 0), 0.5f);
        panel.update(2);
        glide(item(second, 0), 0.5f, 3);
        panel.update(2);
        glide(item(menu, 0), 0.5f, 3);
        glide(item(menu, 1), 0.8f, 3);
        assertTrue(third.isOpen());
        go(item(third, 2), 0.2f);
        panel.update(40);
        assertTrue(second.isOpen() && third.isOpen(), "The mouse is in the third menu");
    }

    @Test
    public void testItemTakenOutWhileItWaits() {
        menu.close();
        menu = new Menu().addMenu("Light", light).addMenu("Shape with a long name", shape);
        menu.openAt(panel.getRoot().getElements().get(0), 100, 100);
        panel.update(2);
        go(item(menu, 0), 0.5f);
        panel.update(2);
        glide(item(menu, 1), 0.7f, 3);
        assertTrue(light.isOpen());
        item(menu, 1).removeFromParent();
        panel.update(30);
        assertFalse(shape.isOpen());
        assertTrue(menu.isOpen());
    }
}
