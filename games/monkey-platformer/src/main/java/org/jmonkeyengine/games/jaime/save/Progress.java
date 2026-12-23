package org.jmonkeyengine.games.jaime.save;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jmonkeyengine.games.jaime.player.Ability;

/** Everything one player has reached. Kept in a file, so new fields need a sensible value when they are missing. */
public final class Progress {

    /** What was found in one world. */
    public static final class World {
        private Set<String> lanterns = new TreeSet<>();
        private Map<String, String> notes = new TreeMap<>();
        private int lanternsInWorld;
        private int mostMangoes;

        /** The ids of the lanterns that were found. */
        public Set<String> getLanterns() {
            return lanterns;
        }

        /** How many lanterns there are, or 0 before the first visit. */
        public int getLanternsInWorld() {
            return lanternsInWorld;
        }

        public void setLanternsInWorld(int count) {
            lanternsInWorld = count;
        }

        /** Anything else that the world wants to remember. Saved with the next lantern, on a pause and on leaving. */
        public Map<String, String> getNotes() {
            return notes;
        }

        public int getMostMangoes() {
            return mostMangoes;
        }

        /** Remembers the number if it is a new record. */
        public void setMangoes(int count) {
            mostMangoes = Math.max(mostMangoes, count);
        }
    }

    private Map<String, World> worlds = new LinkedHashMap<>();
    private Set<Ability> abilities = EnumSet.of(Ability.LANTERN_WINGS);
    private String lastWorld;
    private double seconds;

    /** A game in which all friends have shared what they can, for trying out a level. */
    public static Progress withAllAbilities() {
        Progress progress = new Progress();
        progress.abilities.addAll(EnumSet.allOf(Ability.class));
        return progress;
    }

    /** Fills in what an edited file, or one from another version, leaves empty. */
    void check() {
        worlds = worlds == null ? new LinkedHashMap<>() : new LinkedHashMap<>(worlds);
        worlds.values().removeIf(Objects::isNull);
        Set<Ability> known = EnumSet.of(Ability.LANTERN_WINGS);
        if (abilities != null) {
            abilities.stream().filter(Objects::nonNull).forEach(known::add);
        }
        abilities = known;
        for (World world : worlds.values()) {
            world.lanterns = world.lanterns == null ? new TreeSet<>() : new TreeSet<>(world.lanterns);
            world.notes = world.notes == null ? new TreeMap<>() : new TreeMap<>(world.notes);
        }
    }

    /** What was found in a world, never null. */
    public World getWorld(String level) {
        return worlds.computeIfAbsent(level, k -> new World());
    }

    /** What the friends have taught him. */
    public Set<Ability> getAbilities() {
        return abilities;
    }

    /** All lanterns of all worlds. */
    public int getLanternCount() {
        return worlds.values().stream().mapToInt(w -> w.lanterns.size()).sum();
    }

    /** The level that was visited last, or null. */
    public String getLastWorld() {
        return lastWorld;
    }

    public void setLastWorld(String level) {
        lastWorld = level;
    }

    /** How long this player has played. */
    public double getSeconds() {
        return seconds;
    }

    public void addSeconds(double more) {
        seconds += more;
    }
}
