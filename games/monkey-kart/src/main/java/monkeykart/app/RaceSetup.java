package monkeykart.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import monkeykart.view.Driver;

/** What to race: the track, the drivers and who controls them. */
public final class RaceSetup {
    /** What the race is about. */
    public enum Mode { RACE, TIME_TRIAL }

    /** How many karts race. */
    private static final int FIELD = 8;

    public final Mode mode;
    public final String track;
    public final List<Driver> drivers;
    /** The first karts of the list belong to players, the others to the computer. */
    public final int players;
    /** From 0 to 1. */
    public final float difficulty;
    public final long seed;

    public RaceSetup(Mode mode, String track, List<Driver> drivers, int players, float difficulty, long seed) {
        this.mode = mode;
        this.track = track;
        this.drivers = List.copyOf(drivers);
        this.players = players;
        this.difficulty = difficulty;
        this.seed = seed;
    }

    /** One player alone, against the clock. */
    public static RaceSetup timeTrial(String track, Driver player) {
        return new RaceSetup(Mode.TIME_TRIAL, track, List.of(player), 1, 0f, 1L);
    }

    /** One player against everyone else. */
    public static RaceSetup forPlayer(String track, Driver player, float difficulty, long seed) {
        List<Driver> drivers = new ArrayList<>(List.of(Driver.values()));
        drivers.remove(player);
        Collections.shuffle(drivers, new Random(seed));
        drivers.add(0, player);
        return new RaceSetup(Mode.RACE, track, drivers.subList(0, FIELD), 1, difficulty, seed);
    }
}
