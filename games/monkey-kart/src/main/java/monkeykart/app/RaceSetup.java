package monkeykart.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import monkeykart.view.Driver;

/** What to race: the track, the drivers and who controls them. */
public final class RaceSetup {
    /** What the race is about. */
    public enum Mode { RACE, TIME_TRIAL, CUP }

    /** How many karts race. */
    static final int FIELD = 8;

    public final Mode mode;
    public final String track;
    public final List<Driver> drivers;
    /** The first karts of the list belong to players, the others to the computer. */
    public final int players;
    /** From 0 to 1. */
    public final float difficulty;
    public final long seed;
    /** The computer drivers, the best first. */
    private final List<Driver> strongestFirst;

    public RaceSetup(Mode mode, String track, List<Driver> drivers, int players, float difficulty, long seed) {
        this(mode, track, drivers, players, difficulty, seed, reversed(drivers.subList(players, drivers.size())));
    }

    /** @param strongestFirst the drivers of the computer, the best one first, whatever their places at the start */
    RaceSetup(Mode mode, String track, List<Driver> drivers, int players, float difficulty, long seed,
            List<Driver> strongestFirst) {
        this.mode = mode;
        this.track = track;
        this.drivers = List.copyOf(drivers);
        this.players = players;
        this.difficulty = difficulty;
        this.seed = seed;
        this.strongestFirst = List.copyOf(strongestFirst);
    }

    private static List<Driver> reversed(List<Driver> drivers) {
        List<Driver> result = new ArrayList<>(drivers);
        Collections.reverse(result);
        return result;
    }

    /** @return how well the computer drives with a driver, about 0 to 1 */
    float skill(Driver driver) {
        return difficulty + 0.3f * (0.5f - strongestFirst.indexOf(driver) / (float) strongestFirst.size());
    }

    /** @return whether beginners should get help on the track */
    boolean isEasy() {
        return mode != Mode.TIME_TRIAL && difficulty < 0.4f;
    }

    boolean isMedium() {
        return mode != Mode.TIME_TRIAL && !isEasy() && difficulty < 0.8f;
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
