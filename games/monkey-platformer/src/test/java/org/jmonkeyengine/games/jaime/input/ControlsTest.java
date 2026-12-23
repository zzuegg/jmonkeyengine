package org.jmonkeyengine.games.jaime.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.jme3.input.event.MouseMotionEvent;
import java.nio.file.Path;
import java.util.List;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.shared.controls.Bindings;
import org.jmonkeyengine.games.shared.controls.Press;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Plays with a keyboard, a mouse and a gamepad that exist only here. */
class ControlsTest {

    private static final String LEFT_X = JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X;
    private static final String LEFT_Y = JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y;
    private static final String RIGHT_X = JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_X;
    private static final String RIGHT_Y = JoystickAxis.AXIS_XBOX_RIGHT_THUMB_STICK_Y;

    private static final class Pad extends AbstractJoystick {
        private Pad(InputManager manager) {
            super(manager, null, 0, "Pad");
            addButton(new DefaultJoystickButton(manager, this, 0, "A", JoystickButton.BUTTON_XBOX_A));
            addButton(new DefaultJoystickButton(manager, this, 1, "Y", JoystickButton.BUTTON_XBOX_Y));
            addButton(new DefaultJoystickButton(manager, this, 2, "START", JoystickButton.BUTTON_XBOX_START));
            for (String axis : List.of(LEFT_X, LEFT_Y, RIGHT_X, RIGHT_Y)) {
                addAxis(new DefaultJoystickAxis(manager, this, getAxisCount(), axis, axis, true, false, 0f));
            }
        }

        @Override
        public JoystickAxis getXAxis() {
            return getAxis(LEFT_X);
        }

        @Override
        public JoystickAxis getYAxis() {
            return getAxis(LEFT_Y);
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
            return 0;
        }

        @Override
        public int getYAxisIndex() {
            return 1;
        }
    }

    private final Controls controls = new Controls();
    private final InputFrame frame = new InputFrame();
    private Runnable events = () -> { };
    private InputManager manager;
    private Pad pad;

    @BeforeEach
    void plugIn() {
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
        controls.listen(manager, 201);
        pad = new Pad(manager);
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

    private void button(String id, boolean isDown) {
        send(() -> manager.onJoyButtonEvent(new JoyButtonEvent(pad.getButton(id), isDown)));
    }

    private void stick(String axis, float value) {
        send(() -> manager.onJoyAxisEvent(new JoyAxisEvent(pad.getAxis(axis), value, value)));
    }

    private InputFrame read() {
        controls.read(frame);
        return frame;
    }

    @Test
    void aPressReachesOneStep() {
        key(KeyInput.KEY_SPACE, true);
        assertTrue(read().jump);
        assertTrue(frame.jumpHeld);
        assertFalse(read().jump);
        assertTrue(frame.jumpHeld);
        key(KeyInput.KEY_SPACE, false);
        assertFalse(read().jumpHeld);
    }

    @Test
    void theStickIsAnalog() {
        stick(LEFT_Y, -1);
        assertEquals(1, read().moveY, .001f);
        stick(LEFT_Y, -.61f);
        assertEquals(.5f, read().moveY, .001f);
        stick(LEFT_Y, .2f);
        assertEquals(0, read().moveY);
        stick(LEFT_X, 1);
        key(KeyInput.KEY_W, true);
        assertEquals(1, Math.hypot(read().moveX, frame.moveY), .001f);
        assertEquals(frame.moveX, frame.moveY, .001f);
    }

    @Test
    void theOtherStickAndTheMouseTurnTheCamera() {
        stick(RIGHT_X, 1);
        stick(RIGHT_Y, 1);
        assertTrue(controls.takeLookX(.1f) < 0);
        float down = controls.takeLookY(.1f);
        stick(RIGHT_X, 0);
        stick(RIGHT_Y, 0);
        assertEquals(0, controls.takeLookX(.1f), 1e-6f);
        send(() -> manager.onMouseMotionEvent(new MouseMotionEvent(0, 0, 10, -10, 0, 0)));
        assertTrue(controls.takeLookX(.1f) < 0);
        assertTrue(controls.takeLookY(.1f) * down > 0, "the stick and the mouse go the same way");
    }

    @Test
    void anUnpluggedGamepadLetsGo() {
        stick(RIGHT_X, 1);
        stick(LEFT_X, 1);
        manager.fireJoystickDisconnectedEvent(pad);
        assertEquals(0, controls.takeLookX(.1f), 1e-6f);
        assertEquals(0, read().moveX);
    }

    @Test
    void sticksCanBeSwapped() {
        Bindings<Action> bindings = controls.getBindings();
        bindings.set(Action.UP, true, 0, Press.axis(RIGHT_Y, false));
        bindings.set(Action.DOWN, true, 0, Press.axis(RIGHT_Y, true));
        bindings.set(Action.LEFT, true, 0, Press.axis(RIGHT_X, false));
        bindings.set(Action.RIGHT, true, 0, Press.axis(RIGHT_X, true));
        stick(RIGHT_X, 1);
        assertEquals(1, read().moveX, .001f);
        assertEquals(0, controls.takeLookX(.1f), 1e-6f);
        stick(RIGHT_X, 0);
        stick(LEFT_X, 1);
        assertEquals(0, read().moveX);
        assertTrue(controls.takeLookX(.1f) < 0);
        assertEquals("Right stick to run, left stick to look", controls.explain("{move} to run, {look} to look"));
    }

    @Test
    void aStickThatDoesSomethingElseDoesNotTurnTheCamera() {
        controls.getBindings().set(Action.JUMP, true, 1, Press.axis(RIGHT_Y, false));
        stick(RIGHT_Y, -1);
        assertTrue(read().jump);
        assertEquals(0, controls.takeLookY(.1f), 1e-6f);
        stick(RIGHT_Y, 1);
        assertTrue(Math.abs(controls.takeLookY(.1f)) > 0);
    }

    @Test
    void hintsNameWhatThePlayerChose() {
        assertEquals("W, A, S, D to run, mouse to look", controls.explain("{move} to run, {look} to look"));
        controls.getBindings().set(Action.JUMP, false, 0, Press.key(KeyInput.KEY_G));
        assertEquals("Press G", controls.explain("Press {jump}"));
        button(JoystickButton.BUTTON_XBOX_Y, true);
        assertEquals("Press A or Y. Left stick", controls.explain("Press {jump} or {ability}. {move}"));
        controls.getBindings().set(Action.JUMP, true, 0, null);
        assertEquals("Press [Jump]", controls.explain("Press {jump}"));
    }

    @Test
    void aMenuLeavesNothingBehind() {
        key(KeyInput.KEY_W, true);
        key(KeyInput.KEY_ESCAPE, true);
        assertTrue(controls.takePause());
        assertFalse(controls.takePause());
        assertTrue(controls.isRunning());
        button(JoystickButton.BUTTON_XBOX_A, true);
        controls.settle();
        assertFalse(read().jump);
        assertFalse(frame.jumpHeld);
        assertEquals(1, frame.moveY, .001f, "he runs on");
        button(JoystickButton.BUTTON_XBOX_A, false);
        button(JoystickButton.BUTTON_XBOX_A, true);
        assertTrue(read().jump);
        button(JoystickButton.BUTTON_XBOX_START, true);
        controls.flush();
        assertFalse(controls.takePause());
    }

    @Test
    void theChoiceIsSaved(@TempDir Path folder) {
        Options options = new Options();
        controls.getBindings().set(Action.JUMP, false, 0, Press.key(KeyInput.KEY_G));
        controls.getBindings().write((name, text) -> {
            if (text != null) {
                options.controls.put(name, text);
            }
        });
        assertTrue(new Storage(folder).save(options));
        Controls next = new Controls();
        next.getBindings().read(new Storage(folder).loadOptions().controls::get);
        assertEquals(Press.key(KeyInput.KEY_G), next.getBindings().get(Action.JUMP, false, 0));
        assertEquals(Press.key(KeyInput.KEY_J), next.getBindings().get(Action.ATTACK, false, 1));
    }
}
