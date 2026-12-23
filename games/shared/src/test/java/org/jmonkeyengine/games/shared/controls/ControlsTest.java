package org.jmonkeyengine.games.shared.controls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.input.AbstractJoystick;
import com.jme3.input.DefaultJoystickAxis;
import com.jme3.input.DefaultJoystickButton;
import com.jme3.input.InputManager;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.KeyInput;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Node;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays with a keyboard, a mouse and gamepads that exist only here. */
public class ControlsTest {

    private enum Act { GO, JUMP, THROW }

    private static final String TRIGGER = JoystickAxis.AXIS_XBOX_RIGHT_TRIGGER;

    private static final class Pad extends AbstractJoystick {
        private Pad(InputManager manager, int id, String south) {
            super(manager, null, id, "Pad " + id);
            addButton(new DefaultJoystickButton(manager, this, 0, south, JoystickButton.BUTTON_XBOX_A));
            addButton(new DefaultJoystickButton(manager, this, 1, "RIGHT SHOULDER", JoystickButton.BUTTON_XBOX_RB));
            addButton(new DefaultJoystickButton(manager, this, 2, "START", JoystickButton.BUTTON_XBOX_START));
            addButton(new DefaultJoystickButton(manager, this, 3, "RIGHT TRIGGER", JoystickButton.BUTTON_XBOX_RT));
            addButton(new DefaultJoystickButton(manager, this, 4, "D-PAD UP", JoystickButton.BUTTON_XBOX_DPAD_UP));
            addAxis(new DefaultJoystickAxis(manager, this, 2, "POV", JoystickAxis.POV_Y, true, false, 0f));
            addAxis(new DefaultJoystickAxis(manager, this, 0, "TRIGGER", TRIGGER, true, false, 0f));
            addAxis(new DefaultJoystickAxis(manager, this, 1, "X", JoystickAxis.X_AXIS, true, false, 0f));
        }

        @Override
        public JoystickAxis getXAxis() {
            return getAxis(JoystickAxis.X_AXIS);
        }

        @Override
        public JoystickAxis getYAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovXAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovYAxis() {
            return null;
        }

        @Override
        public int getXAxisIndex() {
            return 1;
        }

        @Override
        public int getYAxisIndex() {
            return -1;
        }
    }

    private Runnable events = () -> { };
    private InputManager manager;
    private Pad pad;
    private Pad other;
    private final Bindings<Act> bindings = new Bindings<>(Act.class, Press.key(KeyInput.KEY_ESCAPE),
            Press.button(JoystickButton.BUTTON_XBOX_START))
            .add(Act.GO, "Go", List.of(Press.key(KeyInput.KEY_W), Press.key(KeyInput.KEY_UP)),
                    List.of(Press.axis(TRIGGER, true)))
            .add(Act.JUMP, "Jump", List.of(Press.key(KeyInput.KEY_SPACE)),
                    List.of(Press.button(JoystickButton.BUTTON_XBOX_A)))
            .add(Act.THROW, "Throw", List.of(Press.key(KeyInput.KEY_E)),
                    List.of(Press.button(JoystickButton.BUTTON_XBOX_RB)));
    private final PlayerControls<Act> player = new PlayerControls<>(Act.class, bindings);

    @BeforeEach
    public void plugIn() {
        DummyKeyInput keys = new DummyKeyInput() {
            @Override
            public void update() {
                events.run();
            }
        };
        keys.initialize();
        DummyMouseInput mouse = new DummyMouseInput();
        mouse.initialize();
        manager = new InputManager(mouse, keys, null, null);
        manager.addRawInputListener(player, 200);
        pad = new Pad(manager, 0, "A");
        other = new Pad(manager, 1, "CROSS");
    }

    /** Events are only allowed while the devices are asked for them. */
    private void send(Runnable event) {
        events = event;
        manager.update(0);
        events = () -> { };
    }

    private void key(int code, boolean isDown) {
        send(() -> manager.onKeyEvent(new KeyInputEvent(code, (char) 0, isDown, false)));
    }

    private void tap(int code) {
        key(code, true);
        key(code, false);
    }

    private void button(Pad pad, String id, boolean isDown) {
        send(() -> manager.onJoyButtonEvent(new JoyButtonEvent(pad.getButton(id), isDown)));
    }

    private void push(Pad pad, String id, float value) {
        send(() -> manager.onJoyAxisEvent(new JoyAxisEvent(pad.getAxis(id), value)));
    }

    // ---------------------------------------------------------------- who has which key

    private String keys(Act act) {
        return bindings.get(act, false).toString();
    }

    @Test
    public void nothingBelongsToTwoActions() {
        assertEquals(Act.THROW, bindings.set(Act.JUMP, false, 0, Press.key(KeyInput.KEY_E)));
        assertEquals("[key 18]", keys(Act.JUMP));
        assertEquals("[key 57]", keys(Act.THROW));
        // An empty place has nothing to give in exchange.
        assertEquals(Act.THROW, bindings.set(Act.JUMP, false, 1, Press.key(KeyInput.KEY_SPACE)));
        assertEquals("[]", keys(Act.THROW));
        // Two places of the same action change.
        assertNull(bindings.set(Act.JUMP, false, 0, Press.key(KeyInput.KEY_SPACE)));
        assertEquals("[key 57, key 18]", keys(Act.JUMP));
        assertNull(bindings.set(Act.JUMP, false, 0, null));
        assertEquals("[key 18]", keys(Act.JUMP));
        assertFalse(bindings.isOriginal());
        bindings.reset();
        assertTrue(bindings.isOriginal());
        assertThrows(IllegalArgumentException.class, () -> bindings.set(Act.JUMP, false, 0, Press.key(KeyInput.KEY_ESCAPE)));
        assertThrows(IllegalArgumentException.class, () -> bindings.set(Act.JUMP, true, 0, Press.key(KeyInput.KEY_X)));
    }

    @Test
    public void changesAreSaved() {
        Map<String, String> file = new HashMap<>();
        file.put("controls.jump.pad", "old");
        bindings.set(Act.JUMP, false, 0, Press.key(KeyInput.KEY_E));
        bindings.set(Act.GO, true, 1, Press.axis(JoystickAxis.POV_Y, true));
        bindings.set(Act.GO, false, 0, null);
        bindings.write((name, text) -> {
            if (text == null) {
                file.remove(name);
            } else {
                file.put(name, text);
            }
        });
        assertEquals(Set.of("controls.jump.keys", "controls.throw.keys", "controls.go.keys", "controls.go.pad"), file.keySet());
        bindings.reset();
        bindings.read(file::get);
        assertEquals("[key 18]", keys(Act.JUMP));
        assertEquals("[key 57]", keys(Act.THROW));
        assertEquals("[key 200]", keys(Act.GO));
        assertNull(bindings.get(Act.GO, false, 0));
        assertEquals("[axis ry+, axis pov_y+]", bindings.get(Act.GO, true).toString());
    }

    @Test
    public void brokenFilesDoNoHarm() {
        Map<String, String> file = Map.of("controls.go.keys", "key 18, key 1, key 30", "controls.jump.keys", "none",
                "controls.throw.pad", "button 4,mouse 0", "controls.jump.pad", " ,,axis ,button");
        bindings.read(file::get);
        // The new key of an action goes before the first one of another.
        assertEquals("[key 18]", keys(Act.GO));
        assertEquals("[]", keys(Act.THROW));
        assertEquals("[]", keys(Act.JUMP));
        assertEquals("[button 4]", bindings.get(Act.THROW, true).toString());
        assertEquals("[button 2]", bindings.get(Act.JUMP, true).toString(), "What can't be read changes nothing");
    }

    // ---------------------------------------------------------------- what the player does

    @Test
    public void everyDeviceWorks() {
        tap(KeyInput.KEY_SPACE);
        assertTrue(player.take(Act.JUMP), "Even if it was let go in the same frame");
        assertFalse(player.take(Act.JUMP));
        push(pad, TRIGGER, 0.4f);
        assertEquals(0.4f, player.axis(Act.GO), 0f);
        assertFalse(player.isHeld(Act.GO));
        push(pad, TRIGGER, 0.8f);
        assertTrue(player.isHeld(Act.GO));
        assertFalse(player.isButtonHeld(Act.GO));
        // Another gamepad that lies on the table does not let go of it.
        push(other, TRIGGER, 0.01f);
        assertEquals(0.8f, player.axis(Act.GO), 0f);
        player.onDisconnected(pad);
        assertEquals(0.01f, player.axis(Act.GO), 0f);
        assertFalse(player.isHeld(Act.GO));
        // Two keys for the same thing.
        key(KeyInput.KEY_W, true);
        key(KeyInput.KEY_UP, true);
        key(KeyInput.KEY_W, false);
        assertTrue(player.isHeld(Act.GO));
        player.clear();
        assertFalse(player.isHeld(Act.GO));
    }

    @Test
    public void severalPlayersDoNotHearEachOther() {
        PlayerControls<Act> second = new PlayerControls<>(Act.class, bindings);
        manager.addRawInputListener(second);
        player.hearOnly(PlayerControls.DESK);
        second.hearOnly(other.getJoyId());
        assertTrue(second.isGamepad());
        key(KeyInput.KEY_W, true);
        button(pad, JoystickButton.BUTTON_XBOX_A, true);
        assertTrue(player.isHeld(Act.GO));
        assertFalse(player.isHeld(Act.JUMP));
        assertFalse(second.isHeld(Act.GO) || second.isHeld(Act.JUMP));
        button(other, JoystickButton.BUTTON_XBOX_A, true);
        push(other, TRIGGER, 0.8f);
        assertTrue(second.isHeld(Act.JUMP));
        assertTrue(second.value(Act.GO) > 0.7f);
        assertFalse(player.isHeld(Act.JUMP));
        // Another gamepad takes the place of one that is gone.
        second.hearOnly(pad.getJoyId());
        assertFalse(second.isHeld(Act.JUMP));
        button(pad, JoystickButton.BUTTON_XBOX_A, false);
        button(pad, JoystickButton.BUTTON_XBOX_A, true);
        assertTrue(second.isHeld(Act.JUMP));
    }

    @Test
    public void menusLeaveNothingBehind() {
        key(KeyInput.KEY_SPACE, true);
        key(KeyInput.KEY_W, true);
        player.settle(Set.of(Act.GO));
        assertFalse(player.take(Act.JUMP));
        assertFalse(player.isHeld(Act.JUMP));
        assertTrue(player.isHeld(Act.GO));
        key(KeyInput.KEY_SPACE, false);
        key(KeyInput.KEY_SPACE, true);
        assertTrue(player.isHeld(Act.JUMP));
    }

    @Test
    public void hintsFollowTheDevice() {
        assertEquals("Space", player.nameOf(Act.JUMP, "Jump button"));
        button(pad, JoystickButton.BUTTON_XBOX_A, true);
        assertEquals("A", player.nameOf(Act.JUMP, "Jump button"));
        assertEquals("Right shoulder", player.nameOf(Act.THROW, ""));
        assertEquals("Right trigger", player.nameOf(Act.GO, ""));
        button(other, JoystickButton.BUTTON_XBOX_A, true);
        assertEquals("Cross", player.nameOf(Act.JUMP, "Jump button"));
        bindings.set(Act.JUMP, true, 0, null);
        assertEquals("Jump button", player.nameOf(Act.JUMP, "Jump button"));
        tap(KeyInput.KEY_UP);
        assertEquals("Space", player.nameOf(Act.JUMP, "Jump button"));
        // A gamepad that the engine does not know has only numbers.
        button(new Pad(manager, 2, "0"), JoystickButton.BUTTON_XBOX_A, true);
        assertEquals("Button 1", player.nameOf(Press.button(JoystickButton.BUTTON_XBOX_A)));
    }

    @Test
    public void whatIsReportedTwiceDoesOneThing() {
        bindings.set(Act.JUMP, true, 0, Press.button(JoystickButton.BUTTON_XBOX_RT));
        bindings.set(Act.THROW, true, 0, Press.axis(JoystickAxis.POV_Y, true));
        button(pad, JoystickButton.BUTTON_XBOX_RT, true);
        push(pad, TRIGGER, 1f);
        push(pad, JoystickAxis.POV_Y, 1f);
        button(pad, JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        assertTrue(player.take(Act.GO));
        assertFalse(player.take(Act.JUMP));
        assertFalse(player.take(Act.THROW));
    }

    @Test
    public void aRestingPedalOfAnUnknownWheelIsNotPushed() {
        Pad wheel = new Pad(manager, 3, "0");
        bindings.set(Act.THROW, true, 1, Press.axis(TRIGGER, false));
        push(wheel, TRIGGER, -1f);
        assertFalse(player.isHeld(Act.THROW));
        assertEquals(0f, player.value(Act.THROW), 0f);
        assertFalse(player.isGamepad());
        player.clear();
        push(wheel, TRIGGER, -0.98f);
        assertFalse(player.isHeld(Act.THROW));
        push(wheel, TRIGGER, 1f);
        assertEquals(1f, player.value(Act.GO), 1e-3f);
    }

    @Test
    public void aStickAtRestIsNoGas() {
        bindings.set(Act.GO, true, 1, Press.axis(JoystickAxis.X_AXIS, true));
        push(pad, JoystickAxis.X_AXIS, 0.12f);
        assertEquals(0f, player.value(Act.GO), 0f);
        push(pad, JoystickAxis.X_AXIS, 1f);
        assertEquals(1f, player.value(Act.GO), 1e-3f);
        push(pad, JoystickAxis.X_AXIS, 0f);
        push(pad, TRIGGER, 0.1f);
        assertEquals(0.05f, player.value(Act.GO), 0.01f);
        key(KeyInput.KEY_W, true);
        assertEquals(1f, player.value(Act.GO), 0f);
    }

    // ---------------------------------------------------------------- the table

    private final class Page {
        private final UiRoot root = new UiRoot(new UiContext(new DesktopAssetManager(true)), 1200, 700);
        private final UiInput input = root.getContext().getInput();
        private final Node gui = new Node("gui");
        private int saved;
        private final ControlsTable<Act> table = new ControlsTable<>(manager, player, "Choose", () -> saved++);

        private Page() {
            root.setLocalTranslation(0, 700, 0);
            gui.setQueueBucket(Bucket.Gui);
            gui.attachChild(root);
            input.addScene(gui, new ViewPort("test", new Camera(1200, 700)));
            root.add(table);
            update(2);
        }

        private void update(int frames) {
            for (int i = 0; i < frames; i++) {
                gui.updateLogicalState(0.02f);
                gui.updateGeometricState();
                input.update(0.02f);
                manager.update(0);
            }
        }

        private Button cell(int line, int place) {
            return (Button) ((UiElement) table.getChild(1 + line)).getChild(1 + place);
        }

        private void click(int line, int place) {
            update(30);
            Button cell = cell(line, place);
            Vector3f corner = cell.localToWorld(Vector3f.ZERO, null);
            float x = corner.x + cell.getWidth() / 2;
            float y = corner.y - cell.getHeight() / 2;
            input.pointerMoved(x, y);
            input.pointerButton(PointerEvent.PRIMARY, true, x, y);
            input.pointerButton(PointerEvent.PRIMARY, false, x, y);
            update(2);
        }

        private String note() {
            return ((Label) table.getChild(table.getQuantity() - 1)).getText();
        }
    }

    @Test
    public void aClickAndAKeyChangeIt() {
        Page page = new Page();
        assertEquals("Space", page.cell(1, 0).getText());
        page.click(1, 0);
        assertTrue(page.table.isListening());
        assertTrue(page.cell(1, 0).hasState("listening"));
        key(KeyInput.KEY_E, true);
        assertFalse(player.take(Act.THROW), "The game must not hear it");
        assertTrue(page.table.isListening(), "Until the key is let go");
        key(KeyInput.KEY_E, false);
        page.update(2);
        assertFalse(page.table.isListening());
        assertEquals("E", page.cell(1, 0).getText());
        assertEquals("Space", page.cell(2, 0).getText());
        assertEquals("Jump: E. Throw: Space.", page.note());
        assertEquals(1, page.saved);

        page.click(1, 0);
        tap(KeyInput.KEY_ESCAPE);
        page.update(2);
        assertFalse(page.table.isListening());
        assertEquals("E", page.cell(1, 0).getText());

        page.click(1, 1);
        send(() -> manager.onMouseButtonEvent(new MouseButtonEvent(1, true, 10, 10)));
        send(() -> manager.onMouseButtonEvent(new MouseButtonEvent(1, false, 10, 10)));
        page.update(2);
        assertEquals("Right click", page.cell(1, 1).getText());

        page.click(2, 0);
        tap(KeyInput.KEY_DELETE);
        page.update(2);
        assertEquals("Throw has no key now.", page.note());
        page.table.reset();
        assertTrue(bindings.isOriginal());
        assertEquals("Space", page.cell(1, 0).getText());
    }

    @Test
    public void aGamepadChangesIt() {
        manager.setNavigationEventsEnabled(true);
        Page page = new Page();
        page.click(1, 2);
        assertFalse(manager.isNavigationEventsEnabled(), "Its buttons would move in the menu");
        tap(KeyInput.KEY_E);
        assertTrue(page.table.isListening(), "A key is not for a gamepad");
        button(other, JoystickButton.BUTTON_XBOX_START, true);
        button(other, JoystickButton.BUTTON_XBOX_START, false);
        page.update(2);
        assertEquals("Start always does the same and can't be used here.", page.note());
        assertEquals("Cross", page.cell(1, 2).getText(), "The names are those of the gamepad that is used");

        // This trigger rests at the end of its way.
        push(pad, TRIGGER, -1f);
        page.click(1, 2);
        push(pad, TRIGGER, -0.9f);
        assertTrue(page.table.isListening());
        push(pad, TRIGGER, 0.9f);
        assertEquals("Right trigger", page.cell(1, 2).getText());
        assertEquals("Jump: Right trigger. Go: A.", page.note());
        assertTrue(page.table.isListening());
        push(pad, TRIGGER, -1f);
        page.update(2);
        assertFalse(page.table.isListening());
        assertTrue(manager.isNavigationEventsEnabled());

        page.click(2, 2);
        push(pad, JoystickAxis.POV_Y, 1f);
        button(pad, JoystickButton.BUTTON_XBOX_DPAD_UP, true);
        button(pad, JoystickButton.BUTTON_XBOX_DPAD_UP, false);
        page.update(2);
        assertEquals("Pad up", page.cell(2, 2).getText());

        // A stick that moved the choice until now has to come back first.
        push(pad, JoystickAxis.X_AXIS, 0.9f);
        page.click(0, 3);
        push(pad, JoystickAxis.X_AXIS, 1f);
        assertEquals("Press…", page.cell(0, 3).getText());
        push(pad, JoystickAxis.X_AXIS, 0.1f);
        push(pad, JoystickAxis.X_AXIS, 0.9f);
        assertEquals("Left stick right", page.cell(0, 3).getText());
        push(pad, JoystickAxis.X_AXIS, 0f);
        page.update(2);

        // Whoever leaves the page meanwhile gets the menu back.
        page.click(1, 2);
        page.table.removeFromParent();
        assertFalse(page.table.isListening());
        assertTrue(manager.isNavigationEventsEnabled());
        push(pad, JoystickAxis.X_AXIS, 1f);
        assertEquals("[axis ry+]", bindings.get(Act.JUMP, true).toString());
    }
}
