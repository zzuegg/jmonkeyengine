package monkeykart.online;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import monkeykart.app.RaceSetup;

/**
 * Runs the lobby of a quick match, in which nobody has to decide anything: it waits a while for others, starts, and
 * takes everybody back for the next race. Belongs to the host, who calls {@link #update(float)} besides that of the
 * {@link RaceHost}.
 */
public final class QuickRace {

    /** How long a player waits for somebody else, in seconds. */
    public static final float PATIENCE = 60f;
    /** The time for more players, once there are two. */
    private static final float GATHERING = 15f;
    /** Whoever comes at the last moment can still see who is there. */
    private static final float LAST_MOMENT = 6f;
    private static final float FULL = 4f;
    /** When all others have left, there is at least this much time for somebody new. */
    private static final float SECOND_CHANCE = 10f;
    /** The time for the results. */
    private static final float RESULTS = 12f;
    /** Nobody has to wait longer than this for those who are still driving. */
    private static final float STRAGGLERS = 45f;
    /** The race ends then, even if no player has come home. */
    private static final float LONGEST_RACE = 600f;
    /** After this many seconds with others, new ones do not put off the start any more. */
    private static final float LONGEST_GATHERING = 40f;

    private final RaceHost host;
    private final List<String> tracks;
    private final Random random;
    /** Whose wish comes next, one after the other. */
    private final List<OnlineGame.Player> turns = new ArrayList<>();
    private int players = 1;
    private float alone;
    private float together;
    private float sinceFirst;
    private float sinceLast;

    /**
     * @param waited how many seconds the player has waited already
     * @param tracks the names of the tracks to choose from
     */
    public QuickRace(RaceHost host, float waited, List<String> tracks, long seed) {
        this.host = host;
        this.tracks = List.copyOf(tracks);
        this.random = new Random(seed);
        alone = Math.min(waited, PATIENCE);
        host.setUntilStart(PATIENCE - alone);
        chooseMode();
        chooseTrack();
    }

    /** Never the same track twice in a row. */
    private void chooseTrack() {
        int last = tracks.indexOf(host.track());
        int next = random.nextInt(tracks.size());
        if (next == last) {
            next = (next + 1) % tracks.size();
        }
        host.choose(tracks.get(next), host.difficulty());
    }

    /** Everybody's wish has its turn, so nobody has to look for others who want the same. */
    private void chooseMode() {
        List<? extends OnlineGame.Player> all = host.players();
        turns.removeIf(player -> !all.contains(player));
        for (OnlineGame.Player player : all) {
            if (!turns.contains(player)) {
                turns.add(player);
            }
        }
        RaceSetup.Mode next = turns.get(0).wish();
        if (next != host.mode()) {
            host.chooseMode(next, false);
        }
    }

    /** @return for how many seconds the player has been waiting for somebody else */
    public float waited() {
        return alone;
    }

    /** @return whether nobody has come in time, so that the player should race the computer */
    public boolean isGivenUp() {
        return host.race() == null && host.players().size() == 1 && alone >= PATIENCE;
    }

    public void update(float seconds) {
        if (host.race() != null) {
            updateRace(seconds);
            return;
        }
        chooseMode();
        int now = host.players().size();
        if (now == 1) {
            if (players > 1) {
                alone = Math.min(alone, PATIENCE - SECOND_CHANCE);
                host.setUntilStart(PATIENCE - alone);
            }
            alone += seconds;
        } else {
            together += seconds;
            boolean isLong = together > LONGEST_GATHERING;
            if (players == 1) {
                host.setUntilStart(isLong ? LAST_MOMENT : GATHERING);
            }
            if (now > players && !isLong && host.untilStart() < LAST_MOMENT) {
                host.setUntilStart(LAST_MOMENT);
            }
            if (now == OnlineGame.MOST_PLAYERS && host.untilStart() > FULL) {
                host.setUntilStart(FULL);
            }
            if (host.untilStart() <= 0f) {
                together = 0f;
                sinceFirst = 0f;
                sinceLast = 0f;
                host.startRace(random.nextLong());
            }
        }
        players = now;
    }

    private void updateRace(float seconds) {
        sinceFirst = host.isAnybodyHome() ? sinceFirst + seconds : 0f;
        sinceLast = host.isEverybodyHome() ? sinceLast + seconds : 0f;
        if (sinceLast > RESULTS || sinceFirst > STRAGGLERS || host.race().clock() > LONGEST_RACE) {
            host.endRace();
            OnlineGame.Player served = turns.get(0);
            chooseMode();
            if (turns.remove(served)) {
                // Behind those who came during the race.
                turns.add(served);
            }
            chooseMode();
            chooseTrack();
            alone = 0f;
            players = host.players().size();
            host.setUntilStart(players == 1 ? PATIENCE : GATHERING);
        }
    }
}
