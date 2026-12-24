package monkeykart.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.track.Track;
import monkeykart.view.Driver;

/** What to race: the track, the drivers and who controls them. */
public final class RaceSetup {
    /** What the race is about. */
    public enum Mode {
        RACE("Race"), TIME_TRIAL("Time trial"), CUP("Cup"), HEIST("Mango Heist"), MEDDLER("Meddler");

        public final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    /** What can be raced with players on other computers. */
    public static final List<Mode> ONLINE_MODES = List.of(Mode.RACE, Mode.HEIST, Mode.MEDDLER);

    /** How many karts race. */
    public static final int FIELD = 8;

    /** How fast carousels and gears turn on the middle level. */
    private static final float MEDIUM_TURNING = 0.6f;

    public final Mode mode;
    /** Whether the players sit at several computers. */
    public final boolean online;
    public final String track;
    public final List<Driver> drivers;
    /** The first karts of the list belong to players, the others to the computer. */
    public final int players;
    /** How many people look at the race on this computer. */
    public final int views;
    /** Whether all players are in one team of a heist, and not each second one. */
    public final boolean together;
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
        this(mode, track, drivers, players, Math.max(1, players), difficulty, seed, strongestFirst, false, false);
    }

    private RaceSetup(Mode mode, String track, List<Driver> drivers, int players, int views, float difficulty, long seed,
            List<Driver> strongestFirst, boolean together, boolean online) {
        this.together = together;
        this.online = online;
        this.views = views;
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

    /** @return the same race, but the computer drives for everybody */
    RaceSetup demo(int views, float difficulty, long seed) {
        return new RaceSetup(mode, track, drivers, 0, views, difficulty, seed, reversed(drivers), false, false);
    }

    /** @return the same race, with all players in one team */
    RaceSetup inOneTeam(boolean isWanted) {
        return new RaceSetup(mode, track, drivers, players, views, difficulty, seed, strongestFirst, isWanted, online);
    }

    /** @return the team of each kart in a heist, 0 or 1. They are equally large */
    private int[] teams() {
        int[] teams = new int[drivers.size()];
        int free = drivers.size() / 2 - players;
        for (int i = 0; i < teams.length; i++) {
            boolean isPlayer = i >= teams.length - players;
            teams[i] = !together ? i % 2 : isPlayer || i % 2 == 1 && free-- > 0 ? 1 : 0;
        }
        return teams;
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

    /** @return the race with all karts, the players at the back, but nobody drives yet */
    public Race createRace(Track loaded) {
        Race race = new Race(loaded, seed, mode != Mode.TIME_TRIAL);
        if (isEasy()) {
            race.makeEasy();
        } else if (isMedium()) {
            race.slowTurntables(MEDIUM_TURNING);
        }
        for (Driver driver : grid()) {
            race.addKart(driver.stats, driver.ability);
        }
        if (mode == Mode.HEIST) {
            race.startHeist(teams());
        } else if (mode == Mode.MEDDLER) {
            race.startMeddler();
        }
        return race;
    }

    /** Lets the computer drive all karts that have no player. */
    public void addComputers(Race race) {
        List<Driver> grid = grid();
        for (int i = 0; i < grid.size() - players; i++) {
            race.addComputer(race.karts().get(i), skill(grid.get(i)));
        }
    }

    /** @return the drivers in the order of the karts */
    public List<Driver> grid() {
        return reversed(drivers);
    }

    /** @param player from 0 */
    public Kart kartOf(Race race, int player) {
        return race.karts().get(drivers.size() - 1 - player);
    }

    /** @return whether so many players can be in one team of a heist */
    public static boolean canBeTogether(int players) {
        return players <= FIELD / 2;
    }

    /**
     * Players on several computers, and the computer for the rest of the field.
     *
     * @param together whether all players are in one team of a heist, if they fit
     */
    public static RaceSetup online(Mode mode, String track, List<Driver> players, boolean together, float difficulty,
            long seed) {
        List<Driver> others = new ArrayList<>(List.of(Driver.values()));
        others.removeAll(players);
        Collections.shuffle(others, new Random(seed));
        List<Driver> drivers = new ArrayList<>(players);
        drivers.addAll(others.subList(0, FIELD - players.size()));
        return new RaceSetup(mode, track, drivers, players.size(), 1, difficulty, seed,
                reversed(drivers.subList(players.size(), drivers.size())),
                mode == Mode.HEIST && together && canBeTogether(players.size()), true);
    }

    /** One player alone, against the clock. */
    public static RaceSetup timeTrial(String track, Driver player) {
        return new RaceSetup(Mode.TIME_TRIAL, track, List.of(player), 1, 0f, 1L);
    }

    /** One player against everyone else. */
    public static RaceSetup forPlayer(String track, Driver player, float difficulty, long seed) {
        return forPlayer(Mode.RACE, track, player, difficulty, seed);
    }

    /** One player and seven others, for a race or a heist. */
    static RaceSetup forPlayer(Mode mode, String track, Driver player, float difficulty, long seed) {
        return forPlayers(mode, track, List.of(player), difficulty, seed);
    }

    /** Players at one computer, and others up to a full field. */
    static RaceSetup forPlayers(Mode mode, String track, List<Driver> players, float difficulty, long seed) {
        List<Driver> drivers = new ArrayList<>(List.of(Driver.values()));
        drivers.removeAll(players);
        Collections.shuffle(drivers, new Random(seed));
        drivers.addAll(0, players);
        return new RaceSetup(mode, track, drivers.subList(0, FIELD), players.size(), difficulty, seed);
    }
}
