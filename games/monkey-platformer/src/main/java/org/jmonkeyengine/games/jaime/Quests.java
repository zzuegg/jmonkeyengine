package org.jmonkeyengine.games.jaime;

import java.util.HashMap;
import java.util.Map;

/**
 * Things that belong together, such as the rings of one flight or the totems of one riddle. Each group has a
 * name, and a lantern of the same group appears when all of it is done.
 */
public final class Quests {

    private static final class Group {
        int total;
        int done;
        boolean ordered;
    }

    private final Map<String, Group> groups = new HashMap<>();

    /** Adds one part to a group. If any part needs an order, they all have to be done in order, from 1. */
    public void add(String group, boolean ordered) {
        Group g = groups.computeIfAbsent(group, k -> new Group());
        g.total++;
        g.ordered |= ordered;
    }

    /** True if this part would be the right one to do now. */
    public boolean isNext(String group, int order) {
        Group g = groups.get(group);
        return g != null && (!g.ordered || order == g.done + 1);
    }

    /** Marks a part as done. Returns false, and changes nothing, if it was not its turn. */
    public boolean advance(String group, int order) {
        if (!isNext(group, order)) {
            return false;
        }
        groups.get(group).done++;
        return true;
    }

    public void reset(String group) {
        groups.get(group).done = 0;
    }

    /** How many parts are done. */
    public int getDone(String group) {
        Group g = groups.get(group);
        return g == null ? 0 : g.done;
    }

    /** How many parts there are. */
    public int getTotal(String group) {
        Group g = groups.get(group);
        return g == null ? 0 : g.total;
    }

    /** True once every part is done. A group without parts is never complete. */
    public boolean isComplete(String group) {
        Group g = groups.get(group);
        return g != null && g.done >= g.total;
    }
}
