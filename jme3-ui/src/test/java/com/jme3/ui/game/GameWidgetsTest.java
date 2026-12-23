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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.JoyAxisTrigger;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.texture.Texture2D;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the widgets for games.
 */
public class GameWidgetsTest {

    private final List<String> log = new ArrayList<>();
    private Runnable nextEvent;
    private final DummyKeyInput keys = new DummyKeyInput() {
        @Override
        public void update() {
            super.update();
            if (nextEvent != null) {
                nextEvent.run();
            }
        }
    };
    private TestPanel panel;

    /** Makes a panel. */
    @BeforeEach
    public void setUp() {
        panel = new TestPanel(new DesktopAssetManager(true), 800, 600);
    }

    private RadialMenu menu() {
        RadialMenu menu = new RadialMenu().onClose(() -> log.add("closed"));
        for (String name : new String[]{"up", "right", "down", "left"}) {
            menu.option("star", name, () -> log.add(name));
        }
        menu.open(panel.getRoot());
        panel.update(2);
        return menu;
    }

    @Test
    public void choosesFromCircle() {
        RadialMenu menu = menu();
        assertEquals(-1, menu.getSelected());
        panel.clickAt(400 + 100, 300, 0);
        assertEquals(List.of("closed", "right"), log);
        assertNull(panel.getInput().getModal());

        // A stick, and the choice stays when it goes back.
        log.clear();
        menu = menu();
        menu.point(0.1f, -0.9f);
        menu.point(0, 0.1f);
        assertEquals(2, menu.getSelected());
        menu.choose();
        menu = menu();
        panel.key(KeyInput.KEY_LEFT);
        panel.key(KeyInput.KEY_RETURN);
        menu = menu();
        panel.key(KeyInput.KEY_ESCAPE);
        menu = menu();
        // The middle selects nothing.
        panel.clickAt(400, 300, 0);
        assertEquals(List.of("closed", "down", "closed", "left", "closed", "closed"), log);
    }

    private ItemGrid<String> grid(int count) {
        ItemGrid<String> grid = new ItemGrid<>(String.class, 4, count, Label::new);
        panel.getRoot().add(grid);
        return grid;
    }

    private void drag(ItemGrid<?> from, int fromIndex, ItemGrid<?> to, int toIndex) {
        UiElement a = from.getElements().get(fromIndex);
        UiElement b = to.getElements().get(toIndex);
        panel.drag(a, panel.left(b) - panel.left(a), panel.top(b) - panel.top(a));
    }

    @Test
    public void movesItems() {
        ItemGrid<String> bag = grid(8);
        ItemGrid<String> hands = grid(2).setFilter((index, item) -> item.startsWith("s"));
        bag.setItem(0, "sword");
        bag.setItem(1, "apple");
        panel.update(3);
        assertEquals(panel.top(bag.getElements().get(0)), panel.top(bag.getElements().get(3)));
        assertTrue(panel.top(bag.getElements().get(4)) > panel.top(bag.getElements().get(0)));
        drag(bag, 0, bag, 1);
        assertEquals("apple", bag.getItem(0));
        drag(bag, 0, hands, 1);
        assertNull(hands.getItem(1));
        drag(bag, 1, hands, 0);
        assertEquals("sword", hands.getItem(0));
        assertNull(bag.getItem(1));
        // The apple must not come into the hand by changing places.
        drag(hands, 0, bag, 0);
        assertEquals("sword", hands.getItem(0));

        bag.onUse(index -> log.add("used " + index));
        panel.getInput().setFocus(bag.getElements().get(0), false);
        panel.key(KeyInput.KEY_SPACE);
        panel.key(KeyInput.KEY_RETURN);
        assertTrue(bag.getElements().get(0).hasState("held"));
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals("apple", bag.getItem(1));
        assertFalse(bag.getElements().get(0).hasState("held"));
        assertEquals(List.of("used 0"), log);
    }

    @Test
    public void takesKeys() {
        keys.initialize();
        DummyMouseInput mouse = new DummyMouseInput();
        mouse.initialize();
        InputManager manager = new InputManager(mouse, keys, null, null);
        KeyField field = new KeyField(manager, new KeyTrigger(KeyInput.KEY_SPACE));
        panel.getRoot().add(field);
        field.onChange(trigger -> log.add(KeyField.nameOf(trigger)));
        panel.update(2);
        panel.click(field);
        assertTrue(field.hasState("listening"));
        press(manager, KeyInput.KEY_ESCAPE);
        assertFalse(field.hasState("listening"));
        assertTrue(log.isEmpty());
        panel.click(field);
        press(manager, KeyInput.KEY_SPACE);
        assertTrue(log.isEmpty(), "It was the same");
        panel.click(field);
        press(manager, KeyInput.KEY_E);
        panel.click(field);
        send(manager, () -> manager.onMouseButtonEvent(new MouseButtonEvent(1, true, 10, 10)));
        panel.click(field);
        press(manager, KeyInput.KEY_DELETE);
        assertEquals(List.of("E", KeyField.nameOf(new MouseButtonTrigger(1)), "None"), log);
        assertEquals("Gamepad axis 2 −", KeyField.nameOf(new JoyAxisTrigger(0, 1, true)));
        // Once gone, it must not take the keys of the game.
        panel.click(field);
        field.removeFromParent();
        press(manager, KeyInput.KEY_Q);
        assertNull(field.getValue());
    }

    private void press(InputManager manager, int key) {
        send(manager, () -> manager.onKeyEvent(new KeyInputEvent(key, (char) 0, true, false)));
    }

    /** Events are only allowed while the devices are asked for them. */
    private void send(InputManager manager, Runnable event) {
        nextEvent = event;
        manager.update(0);
        nextEvent = null;
    }

    @Test
    public void markersFollow() {
        Camera camera = new Camera(800, 600);
        camera.setFrustumPerspective(60, 4 / 3f, 0.1f, 1000);
        camera.setLocation(new Vector3f(0, 0, 10));
        camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        WorldMarkers layer = new WorldMarkers(camera);
        panel.getRoot().add(layer);
        Node world = new Node("world");
        Node thing = new Node("thing");
        world.attachChild(thing);
        UiElement box = new UiElement().css("size: 40px 20px");
        WorldMarkers.Marker marker = layer.follow(thing, 0, box);
        panel.update(4);
        assertEquals(380, panel.left(box), 1);
        assertEquals(280, panel.top(box), 1);
        thing.setLocalTranslation(0, 0, 50);
        world.updateGeometricState();
        panel.update(2);
        assertFalse(marker.isShown());
        // To the right and behind, it waits at the right edge.
        marker.keepOnScreen(10);
        thing.setLocalTranslation(500, 0, 20);
        world.updateGeometricState();
        panel.update(4);
        assertTrue(marker.isShown() && marker.hasState("outside"));
        assertEquals(750, panel.left(box), 1);
        marker.setRange(0, 50);
        panel.update(2);
        assertFalse(marker.isShown());
        thing.removeFromParent();
        marker.setRange(0, 1e6f);
        panel.update(2);
        assertFalse(marker.isShown());
    }

    @Test
    public void mapTurns() {
        Vector3f player = new Vector3f(10, 0, 20);
        Vector3f look = new Vector3f(1, 0, 0);
        UiElement icon = new UiElement().css("size: 10px");
        Minimap map = new Minimap(new Texture2D(), -100, -100, 100, 100).follow(() -> player).turnWith(() -> look)
                .addPlace(icon, () -> new Vector3f(20, 0, 20), true);
        map.css("size: 200px; border-width: 0");
        panel.getRoot().add(map);
        panel.update(4);
        // Ten units ahead is up on the map, at two pixels each.
        assertEquals(panel.left(map) + 95, panel.left(icon), 0.1f);
        assertEquals(panel.top(map) + 75, panel.top(icon), 0.1f);
        UiElement picture = panel.find("map-picture", 0);
        Vector3f there = picture.localToWorld(new Vector3f(220, -240, 0), null);
        assertEquals(panel.left(map) + 100, there.x, 0.1f);
        assertEquals(panel.top(map) + 100, 600 - there.y, 0.1f);
        look.set(0, 0, -1);
        player.set(-90, 0, 20);
        panel.update(2);
        assertTrue(icon.getParentElement().hasState("outside"));
        assertEquals(0f, picture.getStyle(Styles.ROTATE), 1e-3f);
    }

    @Test
    public void subtitlesGo() {
        Subtitles subtitles = new Subtitles().setMost(2);
        panel.getRoot().add(subtitles);
        subtitles.show("Jaime", "Bananas!", 0.3f);
        subtitles.show(null, "Wind blows.", 5);
        panel.update(40);
        assertEquals(1, subtitles.getElements().size());
        subtitles.show(null, "a", 5);
        subtitles.show(null, "b", 5);
        assertEquals(2, subtitles.getElements().size());
    }

    @Test
    public void typesOnTheScreen() {
        TextField field = new TextField("");
        OnScreenKeyboard keyboard = new OnScreenKeyboard(field).onDone(() -> log.add(field.getValue()));
        panel.getRoot().add(field, keyboard);
        panel.update(3);
        for (String key : new String[]{"h", "i", "x"}) {
            panel.click(find(keyboard, key));
        }
        panel.click(keyboard.getElements().get(3).getElements().get(8));
        panel.click(keyboard.getElements().get(3).getElements().get(0));
        panel.click(find(keyboard, "J"));
        panel.click(find(keyboard, "o"));
        panel.click(find(keyboard, "Done"));
        assertEquals(List.of("hiJo"), log);
    }

    private static UiElement find(OnScreenKeyboard keyboard, String text) {
        for (UiElement row : keyboard.getElements()) {
            for (UiElement key : row.getElements()) {
                if (((com.jme3.ui.widget.Button) key).getText().equals(text)) {
                    return key;
                }
            }
        }
        throw new AssertionError("No key " + text);
    }
}
