package monkeykart.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import monkeykart.view.Driver;

/** Several races with the same rivals. Each place gives points, and most points win. */
public final class Cup {

    /** For the first place, the second and so on. */
    private static final int[] POINTS = {10, 8, 6, 5, 4, 3, 2, 1};

    public final String name;
    public final List<String> tracks;
    /** From 0 to 1. */
    public final float difficulty;
    private final List<Driver> players;
    /** The best first. Rivals stay as good as they are for the whole cup. */
    private final List<Driver> rivals;
    private final Map<Driver, Integer> points = new EnumMap<>(Driver.class);
    /** The order at the end of the last race. */
    private List<Driver> lastOrder;
    private int racesDone;

    public Cup(String name, List<String> tracks, List<Driver> players, float difficulty, long seed) {
        this.name = name;
        this.tracks = List.copyOf(tracks);
        this.players = List.copyOf(players);
        this.difficulty = difficulty;
        List<Driver> field = RaceSetup.forPlayers(RaceSetup.Mode.CUP, tracks.get(0), players, difficulty, seed).drivers;
        rivals = List.copyOf(field.subList(players.size(), field.size()));
        for (Driver driver : field) {
            points.put(driver, 0);
        }
        // Until the first race nobody is ahead of anybody.
        lastOrder = new ArrayList<>(field);
        Collections.shuffle(lastOrder, new Random(seed));
    }

    /** @return what a place gives, 1 being the first */
    static int pointsFor(int place) {
        return place >= 1 && place <= POINTS.length ? POINTS[place - 1] : 0;
    }

    /**
     * @return the race that comes next. Players start at the back, and of the rivals the one with the
     *         fewest points starts in front, which keeps the cup open for long.
     */
    public RaceSetup nextRace(long seed) {
        if (isOver()) {
            throw new IllegalStateException("The cup is over");
        }
        List<Driver> drivers = standings();
        drivers.removeAll(players);
        drivers.addAll(0, players);
        return new RaceSetup(RaceSetup.Mode.CUP, tracks.get(racesDone), drivers, players.size(), difficulty, seed,
                rivals);
    }

    /** Gives everyone their points. @param order the drivers, the winner first */
    public void finishRace(List<Driver> order) {
        if (isOver()) {
            throw new IllegalStateException("The cup is over");
        }
        if (order.size() != points.size() || !points.keySet().equals(EnumSet.copyOf(order))) {
            throw new IllegalArgumentException("Not the drivers of this cup: " + order);
        }
        lastOrder = List.copyOf(order);
        for (int i = 0; i < order.size(); i++) {
            points.merge(order.get(i), pointsFor(i + 1), Integer::sum);
        }
        racesDone++;
    }

    public int racesDone() {
        return racesDone;
    }

    public boolean isOver() {
        return racesDone == tracks.size();
    }

    public int points(Driver driver) {
        return points.get(driver);
    }

    /** @return what a driver got in the last race */
    public int lastPoints(Driver driver) {
        return racesDone == 0 ? 0 : pointsFor(lastOrder.indexOf(driver) + 1);
    }

    /** @return all drivers, the leader first. With equal points the last race decides. */
    public List<Driver> standings() {
        List<Driver> result = new ArrayList<>(lastOrder);
        result.sort(Comparator.comparing(points::get, Comparator.reverseOrder()));
        return result;
    }

    /** @return the place of a driver, 1 being the first */
    public int placeOf(Driver driver) {
        return standings().indexOf(driver) + 1;
    }

    /** @return the drivers of the players at this computer */
    public List<Driver> players() {
        return players;
    }
}
