package org.jmonkeyengine.games.shared.controls;

import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Shows which keys and buttons do what, and lets the player change them. After a click on one it waits for what the player
 * presses instead. Escape keeps the old one, the delete key takes it away.
 *
 * <p>Style sheets call it ".controls", with lines ".control" that have a ".what" and buttons ".press". A button is
 * ":listening" while it waits, and ".empty" without a key. The line ".note" below tells what happened.
 *
 * @param <A> what the player can do
 */
public final class ControlsTable<A extends Enum<A>> extends UiElement {

    /** Before the menus and the game, which would use the keys themselves. */
    private static final int PRIORITY = 2000;
    /** How far a stick or trigger has to be, and how far from where it was, to be meant. */
    private static final float PUSHED = 0.65f;
    private static final float MOVED = 0.5f;
    private static final float LET_GO = 0.3f;
    /** How many nanoseconds to wait until the player lets go. */
    private static final long PATIENCE = 2_000_000_000L;

    private final InputManager input;
    private final PlayerControls<A> player;
    private final Bindings<A> bindings;
    private final Runnable changed;
    private final List<Cell> cells = new ArrayList<>();
    private final Label note = new Label("");
    private final String advice;
    private Listener listener;

    /** A button that shows one key. */
    private final class Cell extends Button {
        private final A action;
        private final boolean isGamepad;
        private final int place;

        private Cell(A action, boolean isGamepad, int place) {
            this.action = action;
            this.isGamepad = isGamepad;
            this.place = place;
            addClass("press");
            onClick(event -> listen(this));
        }

        private void show() {
            Press press = bindings.get(action, isGamepad, place);
            boolean isWaiting = listener != null && listener.cell == this && !listener.isDone;
            setText(isWaiting ? "Press…" : press == null ? "–" : player.nameOf(press));
            setState("listening", isWaiting);
            setState("empty", press == null && !isWaiting);
            getInteraction().setSpokenName(bindings.label(action) + (isGamepad ? ", gamepad: " : ", keyboard: ")
                    + (press == null ? "nothing" : player.nameOf(press)));
        }
    }

    /** Takes everything that is pressed until the player has chosen and let go. */
    private final class Listener extends RawInputListenerAdapter {
        private final Cell cell;
        private final boolean navigationBefore = input.isNavigationEventsEnabled();
        /** The press that started this comes with the same events. */
        private int frames;
        private boolean isDone;
        /** What the player has to let go of, or the menu would react to it. */
        private Press last;
        private int lastPad;
        private long doneTime;
        /** Where the sticks and triggers were when this began. */
        private final Map<String, Float> rests = new HashMap<>();

        private Listener(Cell cell) {
            this.cell = cell;
        }

        @Override
        public void beginInput() {
            frames++;
            // A window that has lost the keyboard never hears that a key is free.
            if (isDone && (last == null || System.nanoTime() - doneTime > PATIENCE)) {
                stop();
            }
        }

        private boolean isReady() {
            return frames > 1 && !isDone;
        }

        private void finish(Press press, int pad) {
            isDone = true;
            doneTime = System.nanoTime();
            last = press;
            lastPad = pad;
        }

        private void take(Press press, int pad) {
            finish(press, pad);
            choose(cell, press);
        }

        private void cancel(Press press, int pad) {
            finish(press, pad);
            showAll();
            note.setText(advice);
        }

        private void letGo(Press press, int pad) {
            if (isDone && press.equals(last) && pad == lastPad) {
                last = null;
            }
        }

        @Override
        public void onKeyEvent(KeyInputEvent event) {
            Press press = Press.key(event.getKeyCode());
            if (event.isReleased()) {
                letGo(press, 0);
                // The game still has to hear that it is free.
                return;
            }
            event.setConsumed();
            if (!isReady() || event.isRepeating()) {
                return;
            }
            if (event.getKeyCode() == KeyInput.KEY_ESCAPE) {
                cancel(press, 0);
            } else if (event.getKeyCode() == KeyInput.KEY_DELETE || event.getKeyCode() == KeyInput.KEY_BACK) {
                finish(press, 0);
                choose(cell, null);
            } else if (!cell.isGamepad && event.getKeyCode() != KeyInput.KEY_UNKNOWN) {
                take(press, 0);
            }
        }

        @Override
        public void onMouseButtonEvent(MouseButtonEvent event) {
            Press press = Press.mouse(event.getButtonIndex());
            if (event.isReleased()) {
                letGo(press, 0);
                return;
            }
            if (isReady()) {
                event.setConsumed();
                if (cell.isGamepad) {
                    cancel(press, 0);
                } else {
                    take(press, 0);
                }
            }
        }

        @Override
        public void onJoyButtonEvent(JoyButtonEvent event) {
            Press press = Press.of(event.getButton());
            if (press == null) {
                return;
            }
            if (!event.isPressed()) {
                letGo(press, event.getJoyIndex());
                return;
            }
            event.setConsumed();
            if (isReady()) {
                player.use(event.getButton().getJoystick());
                if (cell.isGamepad) {
                    take(press, event.getJoyIndex());
                } else {
                    cancel(press, event.getJoyIndex());
                }
            }
        }

        @Override
        public void onJoyAxisEvent(JoyAxisEvent event) {
            if (Press.isDouble(event.getAxis())) {
                return;
            }
            // Passed on, because the game has to know where sticks are.
            Press press = Press.axis(event.getAxis().getLogicalId(), event.getValue() > 0f);
            float value = Math.abs(event.getValue());
            if (last != null && last.device() == Press.Device.AXIS && lastPad == event.getJoyIndex()
                    && last.logicalId().equals(press.logicalId()) && (value < LET_GO || !press.equals(last))) {
                last = null;
            }
            // Some triggers rest at the end of their way.
            float rest = rests.computeIfAbsent(event.getJoyIndex() + " " + press.logicalId(),
                    key -> player.position(event.getJoyIndex(), press.logicalId()));
            float way = Math.abs(event.getValue() - rest);
            if (value < LET_GO) {
                // It may have been pushed when this began, and now the player means it.
                rests.put(event.getJoyIndex() + " " + press.logicalId(), event.getValue());
            }
            if (isReady() && cell.isGamepad && value > PUSHED && way > MOVED) {
                player.use(event.getAxis().getJoystick());
                take(press, event.getJoyIndex());
            }
        }
    }

    /**
     * Creates the table.
     *
     * @param input the input of the application
     * @param player what the player does now, with the keys and buttons to change
     * @param advice what the line below says first
     * @param changed is called after each change, to save it
     */
    public ControlsTable(InputManager input, PlayerControls<A> player, String advice, Runnable changed) {
        this.input = Objects.requireNonNull(input);
        this.player = player;
        this.bindings = player.bindings();
        this.advice = advice;
        this.changed = changed;
        addClass("controls");
        add(new UiElement().addClass("control", "head").add(new Label("").addClass("what"),
                new Label("Keyboard and mouse").addClass("device"), new Label("Gamepad").addClass("device")));
        for (A action : bindings.actions()) {
            UiElement line = new UiElement().addClass("control").add(new Label(bindings.label(action)).addClass("what"));
            for (int i = 0; i < 2 * Bindings.PLACES; i++) {
                Cell cell = new Cell(action, i >= Bindings.PLACES, i % Bindings.PLACES);
                cells.add(cell);
                line.add(cell);
            }
            add(line);
        }
        note.addClass("note");
        note.setText(advice);
        add(note);
        showAll();
    }

    /** @return the button for the first key of the first action, to begin there */
    public UiElement first() {
        return cells.get(0);
    }

    /** Calls something each time that one of the buttons gets the focus, for a sound. */
    public void onMove(Runnable action) {
        cells.forEach(cell -> cell.on(EventType.FOCUS, event -> action.run()));
    }

    /** Gives every action the keys and buttons that it had at first. */
    public void reset() {
        bindings.reset();
        showAll();
        note.setText("Everything is as it was at first.");
        changed.run();
    }

    public boolean isListening() {
        return listener != null;
    }

    private void showAll() {
        cells.forEach(Cell::show);
    }

    private void listen(Cell cell) {
        if (listener != null) {
            return;
        }
        listener = new Listener(cell);
        // Otherwise the buttons of a gamepad would move in the menu.
        input.setNavigationEventsEnabled(false);
        input.addRawInputListener(listener, PRIORITY);
        showAll();
        note.setText(cell.isGamepad ? "Press a button, or push a stick or trigger. Escape or a click keeps the old one."
                : "Press a key or a mouse button. Escape keeps the old one, Delete takes it away.");
    }

    private void choose(Cell cell, Press press) {
        String name = press == null ? "" : player.nameOf(press);
        if (press != null && bindings.isReserved(press)) {
            showAll();
            note.setText(name + " always does the same and can't be used here.");
            return;
        }
        A other = bindings.set(cell.action, cell.isGamepad, cell.place, press);
        showAll();
        note.setText(describe(cell.action, cell.isGamepad) + (other == null ? "" : " " + describe(other, cell.isGamepad)));
        changed.run();
    }

    /** @return a sentence on what an action has now */
    private String describe(A action, boolean isGamepad) {
        List<Press> presses = bindings.get(action, isGamepad);
        return bindings.label(action) + (presses.isEmpty() ? " has no " + (isGamepad ? "gamepad button" : "key") + " now."
                : ": " + presses.stream().map(player::nameOf).collect(Collectors.joining(" or ")) + ".");
    }

    private void stop() {
        if (listener != null) {
            input.removeRawInputListener(listener);
            input.setNavigationEventsEnabled(listener.navigationBefore);
            listener = null;
            showAll();
        }
    }

    @Override
    protected void onDetached() {
        stop();
        super.onDetached();
    }
}
