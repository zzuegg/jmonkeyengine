package monkeykart.online;

import com.jme3.asset.AssetManager;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import monkeykart.app.RaceSetup;
import monkeykart.race.Kart;
import monkeykart.race.KartInput;
import monkeykart.race.Race;
import monkeykart.view.Driver;

/**
 * A group of players on several computers: a lobby in which they meet, and the races they drive. One of them hosts, see
 * {@link RaceHost}, and the others are guests, see {@link RaceGuest}. Needs no window. All methods belong to the thread
 * of the game.
 */
public abstract class OnlineGame {

    /** Both sides need the same. Must grow whenever the messages, the {@link Fields} or the rules change. */
    public static final int VERSION = 5;
    public static final String GAME = "Canopy Kart";
    public static final int MOST_PLAYERS = RaceSetup.FIELD;
    private static final int LONGEST_NAME = 16;

    /** Somebody in the lobby. */
    public static class Player {
        String name;
        Driver driver;
        /** What this player would like to race. */
        RaceSetup.Mode wish;

        Player(String name, Driver driver, RaceSetup.Mode wish) {
            this.name = name;
            this.driver = driver;
            this.wish = wish;
        }

        public String name() {
            return name;
        }

        public Driver driver() {
            return driver;
        }

        public RaceSetup.Mode wish() {
            return wish;
        }
    }

    final AssetManager assets;
    /** What the threads of the network leave for the thread of the game. */
    final Queue<Runnable> arrived = new ConcurrentLinkedQueue<>();
    String track;
    RaceSetup.Mode mode = RaceSetup.Mode.RACE;
    /** Whether all players are in one team of a heist, if they fit. */
    boolean together;
    float difficulty = 0.5f;
    boolean racing;
    /** Seconds, or -1 if somebody has to start the race. */
    float untilStart = -1f;
    /** The number of the race, to tell the things of two races apart. */
    int number;
    RaceSetup setup;
    Race race;
    Kart kart;

    OnlineGame(AssetManager assets) {
        this.assets = assets;
    }

    /** @return the players, the host first */
    public abstract List<Player> players();

    /** @return which of the {@link #players()} is the one on this computer, or -1 while the host does not know it yet */
    public abstract int self();

    /** Changes the name and the driver of the player on this computer. Works in the lobby only. */
    public abstract void setPlayer(String name, Driver driver);

    /** Tells the others what the player on this computer would like to race. */
    public abstract void setWish(RaceSetup.Mode wish);

    /** @return the name of the track to race next */
    public String track() {
        return track;
    }

    /** @return what the next race is about */
    public RaceSetup.Mode mode() {
        return mode;
    }

    /** @return whether all players are in one team of the next heist, against the computer */
    public boolean isTogether() {
        return mode == RaceSetup.Mode.HEIST && together && RaceSetup.canBeTogether(players().size());
    }

    public float difficulty() {
        return difficulty;
    }

    /** @return the seconds until the race starts by itself, or -1 if the host starts it */
    public float untilStart() {
        return untilStart;
    }

    void countDown(float seconds) {
        if (untilStart > 0f && !racing) {
            untilStart = Math.max(0f, untilStart - seconds);
        }
    }

    /** @return whether the others race without this player, who came too late */
    public boolean isRaceOfOthers() {
        return racing && race == null;
    }

    /** @return the race to load and to show, or null in the lobby */
    public Race race() {
        return race;
    }

    public RaceSetup setup() {
        return setup;
    }

    /** @return the kart of the player on this computer */
    public Kart kart() {
        return kart;
    }

    /** @return the name of the player in a kart, or null if the computer drives it */
    public String nameOf(Kart driven) {
        int player = race.karts().size() - 1 - driven.index;
        List<String> names = racers();
        return player < names.size() ? names.get(player) : null;
    }

    /** @return the names of those who began the race */
    abstract List<String> racers();

    /** Tells that this computer has loaded the race and can begin. */
    public abstract void ready();

    /** @return whether the race waits for somebody who is still loading */
    public abstract boolean isWaiting();

    /** @return whether nothing has been heard of the host for a moment, so that the race stands still */
    public boolean isHostSilent() {
        return false;
    }

    /** @return where to put what the player does */
    public abstract KartInput controls();

    /**
     * Lets time pass, also while there is no race. News end up in the events of the race.
     *
     * @param seconds the time since the last call
     */
    public abstract void update(float seconds);

    /** @return the seconds by which everything that moves is ahead of what the race says */
    public abstract float ahead();

    /** @return the same for whatever follows the time and the music */
    public abstract float timeAhead();

    /** @return why the connection has ended, in words for the player, or null */
    public abstract String failure();

    /** Leaves the others. */
    public abstract void close();

    void runArrived() {
        for (Runnable next = arrived.poll(); next != null; next = arrived.poll()) {
            next.run();
        }
    }

    /** @return a name that is safe to show */
    public static String cleanName(String name) {
        String clean = cleanText(name, LONGEST_NAME);
        return clean.isEmpty() ? "Monkey" : clean;
    }

    /** @return a text from another computer as one line of at most this many letters */
    public static String cleanText(String text, int longest) {
        String clean = text.replaceAll("[\\p{Cntrl}\\p{Cf}\\p{Co}\\p{Cn}\\p{Zl}\\p{Zp}]", "").strip();
        return clean.codePointCount(0, clean.length()) > longest
                ? clean.substring(0, clean.offsetByCodePoints(0, longest)).strip() : clean;
    }

    static void writePlayers(DataOutputStream out, List<? extends Player> players) throws IOException {
        out.writeByte(players.size());
        for (Player player : players) {
            out.writeUTF(player.name);
            out.writeUTF(player.driver.name());
            out.writeUTF(player.wish.name());
        }
    }

    static List<Player> readPlayers(DataInputStream in) throws IOException {
        int count = in.readByte();
        if (count < 1 || count > MOST_PLAYERS) {
            throw new IOException(count + " players");
        }
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            players.add(new Player(cleanName(in.readUTF()), Driver.valueOf(in.readUTF()), readMode(in)));
        }
        return players;
    }

    static RaceSetup.Mode readMode(DataInputStream in) throws IOException {
        RaceSetup.Mode mode = RaceSetup.Mode.valueOf(in.readUTF());
        if (!RaceSetup.ONLINE_MODES.contains(mode)) {
            throw new IOException("Not online: " + mode);
        }
        return mode;
    }

    static List<Driver> drivers(List<? extends Player> players) {
        List<Driver> drivers = new ArrayList<>();
        for (Player player : players) {
            drivers.add(player.driver);
        }
        return Collections.unmodifiableList(drivers);
    }
}
