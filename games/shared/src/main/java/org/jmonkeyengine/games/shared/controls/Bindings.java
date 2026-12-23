package org.jmonkeyengine.games.shared.controls;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Which keys and buttons do what in a game. Each action has two places for the keyboard and mouse and two for a gamepad,
 * and nothing that can be pressed belongs to two actions.
 *
 * <pre>new Bindings&lt;&gt;(Action.class, Press.key(KeyInput.KEY_ESCAPE))
 *     .add(Action.JUMP, "Jump", List.of(Press.key(KeyInput.KEY_SPACE)), List.of(Press.button(BUTTON_XBOX_A)));</pre>
 *
 * @param <A> what the player can do
 */
public final class Bindings<A extends Enum<A>> {

    /** How many keys, and how many buttons, an action can have. */
    public static final int PLACES = 2;
    /** What is saved for an empty place. */
    private static final String NOTHING = "none";

    private final Map<A, Entry> entries;
    private final Set<Press> reserved;

    private static final class Entry {
        private final String label;
        private final Press[][] first;
        private final Press[][] now;

        private Entry(String label, Press[][] first) {
            this.label = label;
            this.first = first;
            this.now = copy(first);
        }
    }

    /** @param reserved what no player can use for something else, because the menus need it at any time */
    public Bindings(Class<A> actions, Press... reserved) {
        entries = new EnumMap<>(actions);
        this.reserved = Set.of(reserved);
    }

    private static Press[][] copy(Press[][] presses) {
        return new Press[][]{presses[0].clone(), presses[1].clone()};
    }

    /** Adds an action with what it has at first, at most two for each device. */
    public Bindings<A> add(A action, String label, List<Press> keys, List<Press> pad) {
        if (keys.size() > PLACES || pad.size() > PLACES || Set.copyOf(keys).size() < keys.size()
                || Set.copyOf(pad).size() < pad.size()) {
            throw new IllegalArgumentException("Too many or the same twice for " + action);
        }
        for (Press press : keys) {
            check(press, false);
        }
        for (Press press : pad) {
            check(press, true);
        }
        entries.put(action, new Entry(label, new Press[][]{keys.toArray(new Press[PLACES]), pad.toArray(new Press[PLACES])}));
        return this;
    }

    private void check(Press press, boolean isGamepad) {
        if (press.isGamepad() != isGamepad || reserved.contains(press) || find(press) != null) {
            throw new IllegalArgumentException(press + " is reserved, used twice, or for the other device");
        }
    }

    private Entry entry(A action) {
        Entry entry = entries.get(action);
        if (entry == null) {
            throw new IllegalArgumentException(action + " was never added");
        }
        return entry;
    }

    /** @return all actions, in the order of their enum */
    public List<A> actions() {
        return new ArrayList<>(entries.keySet());
    }

    public String label(A action) {
        return entry(action).label;
    }

    public boolean isReserved(Press press) {
        return reserved.contains(press);
    }

    /** @return what an action has in one place, or null */
    public Press get(A action, boolean isGamepad, int place) {
        return entry(action).now[isGamepad ? 1 : 0][place];
    }

    /** @return what an action has on one device, in order */
    public List<Press> get(A action, boolean isGamepad) {
        List<Press> found = new ArrayList<>(Arrays.asList(entry(action).now[isGamepad ? 1 : 0]));
        found.removeAll(Collections.singleton(null));
        return found;
    }

    /** @return the action that something belongs to, or null */
    public A find(Press press) {
        for (Map.Entry<A, Entry> entry : entries.entrySet()) {
            for (Press[] presses : entry.getValue().now) {
                if (Arrays.asList(presses).contains(press)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /**
     * Gives an action a key or button. If another action has it, that one gets the old one of this place in exchange.
     *
     * @param press what to press from now on, or null for nothing
     * @return the other action, or null if there is none
     */
    public A set(A action, boolean isGamepad, int place, Press press) {
        if (press != null && (press.isGamepad() != isGamepad || reserved.contains(press))) {
            throw new IllegalArgumentException(press + " can't be used here");
        }
        Press[] own = entry(action).now[isGamepad ? 1 : 0];
        A other = press == null ? null : find(press);
        if (other != null) {
            Press[] theirs = entries.get(other).now[isGamepad ? 1 : 0];
            theirs[Arrays.asList(theirs).indexOf(press)] = own[place];
        }
        own[place] = press;
        return other == action ? null : other;
    }

    /** Gives every action what it had at first. */
    public void reset() {
        for (Entry entry : entries.values()) {
            for (int device = 0; device < 2; device++) {
                System.arraycopy(entry.first[device], 0, entry.now[device], 0, PLACES);
            }
        }
    }

    /** @return whether no player has changed anything */
    public boolean isOriginal() {
        return entries.values().stream().allMatch(entry -> Arrays.deepEquals(entry.first, entry.now));
    }

    private static String name(Enum<?> action, int device) {
        return "controls." + action.name().toLowerCase(Locale.ROOT) + (device == 0 ? ".keys" : ".pad");
    }

    /**
     * Saves what players have changed.
     *
     * @param out gets a name and a text for each device of each action. The text is null for what is as at first, which
     *     should be removed.
     */
    public void write(BiConsumer<String, String> out) {
        for (Map.Entry<A, Entry> entry : entries.entrySet()) {
            for (int device = 0; device < 2; device++) {
                Press[] now = entry.getValue().now[device];
                boolean isSame = Arrays.equals(now, entry.getValue().first[device]);
                out.accept(name(entry.getKey(), device), isSame ? null
                        : (now[0] == null ? NOTHING : now[0]) + ", " + (now[1] == null ? NOTHING : now[1]));
            }
        }
    }

    private static boolean isReadable(String text) {
        return Arrays.stream(text.split(",")).map(String::trim)
                .anyMatch(part -> part.equals(NOTHING) || Press.parse(part) != null);
    }

    /**
     * Reads what write has saved. What makes no sense is ignored.
     *
     * @param in returns the text for a name, or null
     */
    public void read(Function<String, String> in) {
        reset();
        Set<Press> used = new HashSet<>();
        Map<A, boolean[]> saved = new HashMap<>();
        for (Map.Entry<A, Entry> entry : entries.entrySet()) {
            for (int device = 0; device < 2; device++) {
                String text = in.apply(name(entry.getKey(), device));
                if (text == null || !isReadable(text)) {
                    continue;
                }
                saved.computeIfAbsent(entry.getKey(), action -> new boolean[2])[device] = true;
                Press[] now = entry.getValue().now[device];
                Arrays.fill(now, null);
                String[] parts = text.split(",");
                for (int place = 0; place < Math.min(PLACES, parts.length); place++) {
                    Press press = Press.parse(parts[place].trim());
                    if (press != null && press.isGamepad() == (device == 1) && !reserved.contains(press) && used.add(press)) {
                        now[place] = press;
                    }
                }
            }
        }
        // What players chose goes before what a newer version of the game uses at first.
        for (Map.Entry<A, Entry> entry : entries.entrySet()) {
            for (int device = 0; device < 2; device++) {
                if (saved.getOrDefault(entry.getKey(), new boolean[2])[device]) {
                    continue;
                }
                Press[] now = entry.getValue().now[device];
                for (int place = 0; place < PLACES; place++) {
                    if (now[place] != null && !used.add(now[place])) {
                        now[place] = null;
                    }
                }
            }
        }
    }
}
