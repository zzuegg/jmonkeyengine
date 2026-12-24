package monkeykart.app;

import com.jme3.input.InputManager;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.KeyInput;
import java.util.ArrayList;
import java.util.List;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.controls.Bindings;
import org.jmonkeyengine.games.shared.controls.PlayerControls;
import org.jmonkeyengine.games.shared.controls.Press;

/** Several players at one computer. Each has a gamepad or a half of the keyboard. */
final class Party implements JoystickConnectionListener {

    /** Before the menus, like the controls of a player alone. */
    private static final int PRIORITY = 201;

    /** Somebody who plays, or could if they pressed the gas. */
    static final class Member {
        final PlayerControls<KartAction> controls;
        /** What they hold in their hands. */
        final String device;
        /** The number of their gamepad, or that of the keyboard. */
        private int number;
        /** Whether the gamepad has been pulled out. */
        private boolean isMissing;
        /** Null until they have joined. */
        Driver driver;

        private Member(Bindings<KartAction> bindings, String device, int number) {
            controls = new PlayerControls<>(KartAction.class, bindings);
            controls.hearOnly(number);
            controls.setGamepad(number != PlayerControls.DESK);
            this.device = device;
            this.number = number;
        }

        boolean isGamepad() {
            return number != PlayerControls.DESK;
        }
    }

    private final InputManager input;
    private final Bindings<KartAction> bindings;
    /** Everybody who could play. */
    private final List<Member> all = new ArrayList<>();
    private final List<Member> members = new ArrayList<>();
    /** How many have been seen. */
    private int gamepads;
    /** Holds the right half of the keyboard, where the enter key is. */
    private final Member right;

    /** @param bindings the buttons of all gamepads */
    Party(InputManager input, Bindings<KartAction> bindings) {
        this.input = input;
        this.bindings = bindings;
        add(new Member(half(KeyInput.KEY_A, KeyInput.KEY_D, KeyInput.KEY_W, KeyInput.KEY_S, KeyInput.KEY_LSHIFT,
                KeyInput.KEY_E, KeyInput.KEY_F, KeyInput.KEY_Q), "Keys W A S D", PlayerControls.DESK));
        right = new Member(half(KeyInput.KEY_LEFT, KeyInput.KEY_RIGHT, KeyInput.KEY_UP, KeyInput.KEY_DOWN,
                KeyInput.KEY_RSHIFT, KeyInput.KEY_RETURN, KeyInput.KEY_BACK, KeyInput.KEY_RCONTROL), "Arrow keys",
                PlayerControls.DESK);
        add(right);
        if (input.getJoysticks() != null) {
            for (Joystick joystick : input.getJoysticks()) {
                onConnected(joystick);
            }
        }
        input.addJoystickConnectionListener(this);
    }

    private static Bindings<KartAction> half(int left, int right, int gas, int brake, int drift, int item, int ability,
            int back) {
        int[] keys = {left, right, gas, brake, drift, item, ability, back};
        Bindings<KartAction> half = new Bindings<>(KartAction.class);
        for (int i = 0; i < keys.length; i++) {
            KartAction action = KartAction.values()[i];
            half.add(action, KartAction.bindings().label(action), List.of(Press.key(keys[i])), List.of());
        }
        return half;
    }

    private void add(Member member) {
        all.add(member);
        input.addRawInputListener(member.controls, PRIORITY);
    }

    private void remove(Member member) {
        all.remove(member);
        input.removeRawInputListener(member.controls);
    }

    void dispose() {
        input.removeJoystickConnectionListener(this);
        List.copyOf(all).forEach(this::remove);
        members.clear();
    }

    /** @return everybody who could play */
    List<Member> all() {
        return all;
    }

    /** @return who plays, in the order in which they came */
    List<Member> members() {
        return members;
    }

    /** @return whether the enter key was pressed */
    boolean takeEnter() {
        return right.controls.take(KartAction.ITEM);
    }

    /** Forgets what was pressed before anybody asked. */
    void settle() {
        all.forEach(member -> member.controls.settle(KartAction.GOING));
    }

    /**
     * Lets somebody play, with a driver that is free.
     *
     * @param wish who they would like to be
     */
    void join(Member member, Driver wish) {
        if (members.size() < SplitScreen.MOST && !members.contains(member)) {
            member.driver = isFree(wish) ? wish : next(wish, 1);
            members.add(member);
        }
    }

    void leave(Member member) {
        member.driver = null;
        members.remove(member);
    }

    /** Takes the next driver whom nobody has. @param step 1 or -1 */
    void change(Member member, int step) {
        member.driver = next(member.driver, step);
    }

    private boolean isFree(Driver driver) {
        return members.stream().noneMatch(member -> member.driver == driver);
    }

    private Driver next(Driver from, int step) {
        Driver[] every = Driver.values();
        int number = from.ordinal();
        do {
            number = Math.floorMod(number + step, every.length);
        } while (!isFree(every[number]));
        return every[number];
    }

    /** @return the drivers of the players */
    List<Driver> drivers() {
        List<Driver> drivers = new ArrayList<>();
        members.forEach(member -> drivers.add(member.driver));
        return drivers;
    }

    List<PlayerControls<KartAction>> controls() {
        List<PlayerControls<KartAction>> controls = new ArrayList<>();
        members.forEach(member -> controls.add(member.controls));
        return controls;
    }

    /** @return the players whose gamepads are gone */
    List<Member> missing() {
        List<Member> missing = new ArrayList<>(members);
        missing.removeIf(member -> !member.isMissing);
        return missing;
    }

    /** Forgets the players whose gamepads are gone. @return whether there were any */
    boolean dropMissing() {
        List<Member> missing = missing();
        missing.forEach(member -> {
            leave(member);
            remove(member);
        });
        return !missing.isEmpty();
    }

    /** @return whether a half of the keyboard needs one of the keys for this */
    boolean needsKeyOf(KartAction action) {
        for (Press press : bindings.get(action, false)) {
            if (all.stream().anyMatch(member -> !member.isGamepad() && member.controls.bindings().find(press) != null)) {
                return true;
            }
        }
        return false;
    }

    /** Lets go of everything that anybody holds. */
    void clear() {
        all.forEach(member -> member.controls.clear());
    }

    @Override
    public void onConnected(Joystick joystick) {
        Member waiting;
        if (missing().isEmpty()) {
            waiting = new Member(bindings, "Gamepad " + ++gamepads, joystick.getJoyId());
            add(waiting);
        } else {
            waiting = missing().get(0);
            waiting.isMissing = false;
            waiting.number = joystick.getJoyId();
            waiting.controls.hearOnly(waiting.number);
        }
        waiting.controls.expect(joystick);
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        for (Member member : List.copyOf(all)) {
            if (member.isGamepad() && member.number == joystick.getJoyId() && !member.isMissing) {
                // Otherwise the kart would go on with the gas that was held.
                member.controls.onDisconnected(joystick);
                if (members.contains(member)) {
                    member.isMissing = true;
                } else {
                    remove(member);
                }
            }
        }
    }
}
