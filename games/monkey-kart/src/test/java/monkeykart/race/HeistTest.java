package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.util.EnumMap;
import java.util.Map;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.Test;

/** Two teams and a golden mango. */
class HeistTest {

    private static final DesktopAssetManager ASSETS = new DesktopAssetManager();

    static {
        ASSETS.registerLocator("/", ClasspathLocator.class);
        ASSETS.registerLoader(TrackLoader.class, "track");
    }

    private static Race race(String track, long seed, int karts) {
        Race race = new Race((Track) ASSETS.loadAsset("Tracks/" + track + ".track"), seed);
        for (int i = 0; i < karts; i++) {
            race.addKart(KartStats.BALANCED, Ability.values()[i % Ability.values().length]);
        }
        race.startHeist();
        return race;
    }

    /** Karts at speed, the first one with the mango. The others are too far away to disturb. */
    private static Race carried(float... gaps) {
        Race race = race("LagoonLoop", 1L, gaps.length + 1);
        while (race.clock() < 0.05f) {
            race.step();
        }
        Heist heist = race.heist();
        race.moveTo(race.karts().get(0), heist.place.distance, heist.place.side);
        for (int i = 0; i < gaps.length; i++) {
            race.moveTo(race.karts().get(i + 1), heist.place.distance + gaps[i], 0f);
        }
        race.step();
        assertSame(race.karts().get(0), heist.carrier());
        race.clearEvents();
        return race;
    }

    /** Puts a kart beside or in front of another one, whatever has happened to it before. */
    private static void place(Race race, Kart kart, Kart beside, float ahead, float side) {
        kart.spinTime = 0f;
        kart.rescueTime = 0f;
        race.moveTo(kart, race.track().wrap(beside.place.distance + ahead), beside.place.side + side);
        kart.velocity.set(beside.velocity);
    }

    private static void run(Race race, float seconds) {
        float end = race.clock() + seconds;
        while (race.clock() < end) {
            race.step();
        }
    }

    private static long count(Race race, RaceEvent.Type type) {
        return race.events().stream().filter(event -> event.type == type).count();
    }

    @Test
    void aPartnerCatchesWhatTheCarrierThrows() {
        Race race = carried(60f, 25f);
        Kart carrier = race.karts().get(0);
        race.give(carrier, ItemType.CHILI);
        run(race, 1.3f);
        assertNull(carrier.item);
        place(race, race.karts().get(2), carrier, 25f, 0f);
        carrier.input.useItem = true;
        race.step();
        assertNull(race.heist().carrier());
        run(race, 1f);
        assertSame(race.karts().get(2), race.heist().carrier());
        assertEquals(1, count(race, RaceEvent.Type.HEIST_THROWN));
    }

    @Test
    void anOpponentStealsByTouching() {
        Race race = carried(60f, 80f);
        run(race, 1.3f);
        Kart carrier = race.karts().get(0);
        // Down on the road, because nobody touches a kart that jumps over them.
        place(race, carrier, carrier, 0f, 0f);
        place(race, race.karts().get(2), carrier, 0f, 1f);
        race.step();
        assertSame(carrier, race.heist().carrier());
        place(race, race.karts().get(1), carrier, 0f, -1f);
        race.step();
        assertSame(race.karts().get(1), race.heist().carrier());
    }

    @Test
    void whoeverIsHitDropsIt() {
        Race race = carried(100f);
        Kart carrier = race.karts().get(0);
        carrier.hit(race);
        race.step();
        assertNull(race.heist().carrier());
        assertFalse(race.heist().isFlying());
        assertEquals(1, count(race, RaceEvent.Type.HEIST_DROPPED));
        assertTrue(Math.abs(race.heist().gapFrom(carrier)) < 5f);
    }

    @Test
    void onlyTheWholeWayGivesAPoint() {
        Race race = carried(100f);
        Kart carrier = race.karts().get(0);
        float length = race.track().length();
        // Back over the line and forward again.
        for (int i = 0; i < 12; i++) {
            race.moveTo(carrier, race.track().wrap(carrier.place.distance - length * 0.05f), 0f);
            race.step();
        }
        for (int i = 0; i < 4; i++) {
            race.moveTo(carrier, race.track().wrap(carrier.place.distance + length * 0.05f), 0f);
            race.step();
        }
        assertEquals(0, race.heist().points(0));
        for (int i = 0; i < 28 && race.heist().carrier() == carrier; i++) {
            race.moveTo(carrier, race.track().wrap(carrier.place.distance + length * 0.05f), 0f);
            race.step();
        }
        assertEquals(1, race.heist().points(0));
        assertEquals(1, race.heist().deliveries(carrier));
        assertNull(race.heist().carrier());
    }

    @Test
    void whoeverIsLeftBehindCatchesUp() {
        Race race = carried(-250f, -20f);
        Heist heist = race.heist();
        assertTrue(heist.paceOf(race.karts().get(0)) < 1f);
        assertEquals(1.22f, heist.paceOf(race.karts().get(1)), 1e-3f);
        assertEquals(1f, heist.paceOf(race.karts().get(2)), 1e-3f);
    }

    @Test
    void itsWayStartsWhereItAppears() {
        Race race = race("LagoonLoop", 1L, 2);
        Heist heist = race.heist();
        float before = heist.place.distance;
        while (heist.place.distance == before) {
            assertTrue(race.clock() < 30f);
            race.step();
        }
        assertEquals(race.track().length() - heist.place.distance, heist.distanceLeft(), 0.1f);
    }

    @Test
    void aHeistWithoutDriversEnds() {
        Race race = race("LagoonLoop", 1L, 2);
        run(race, Heist.LAST_LIMIT + 5f);
        assertTrue(race.heist().winner() >= 0);
        assertTrue(race.karts().stream().allMatch(kart -> kart.finished));
    }

    @Test
    void computersPlayItToTheEndOnAllTracks() {
        for (String track : new String[]{"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"}) {
            int[] wins = new int[2];
            int games = Integer.getInteger("heist.games", 1);
            Map<RaceEvent.Type, Integer> happened = new EnumMap<>(RaceEvent.Type.class);
            float time = 0f;
            for (int seed = 0; seed < games; seed++) {
                Race race = race(track, seed, 8);
                for (Kart kart : race.karts()) {
                    race.addComputer(kart, 0.6f);
                }
                while (race.heist().winner() < 0 && race.clock() < 600f) {
                    race.step();
                    race.events().forEach(event -> happened.merge(event.type, 1, Integer::sum));
                    race.clearEvents();
                }
                int winner = race.heist().winner();
                assertTrue(winner >= 0, track + " goes on for ever");
                assertTrue(race.karts().stream().allMatch(kart -> kart.finished));
                assertEquals(winner, Heist.teamOf(race.karts().stream().filter(k -> k.finishPlace == 1).findAny().get()));
                wins[winner]++;
                time += race.clock();
            }
            happened.keySet().removeIf(type -> !type.name().startsWith("HEIST") && type != RaceEvent.Type.FELL);
            System.out.println(track + ": " + wins[0] + " to " + wins[1] + ", " + time / games + " s each, " + happened);
            assertTrue(happened.getOrDefault(RaceEvent.Type.HEIST_STOLEN, 0) > games, track);
            assertTrue(happened.getOrDefault(RaceEvent.Type.HEIST_THROWN, 0) > games, track);
        }
    }
}
