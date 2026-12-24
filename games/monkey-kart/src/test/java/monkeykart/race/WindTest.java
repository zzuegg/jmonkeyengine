package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The wind of the Cloud Monastery, its roads, and the lanterns that it carries. */
class WindTest {

    /** Goes to +x, as the wind of the first beats. The other one goes to -x. */
    private static final int NORTH_RIDGE = 1;
    private static final int SOUTH_RIDGE = 2;
    private static final int PASS = 3;

    private Track track;
    private Race race;
    private Kart kart;

    @BeforeEach
    void load() {
        track = RaceTest.load("CloudMonastery");
        race = new Race(track, 1);
        kart = race.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS);
        run(3.1f);
    }

    /** @return how often something happened */
    private int run(float seconds, RaceEvent.Type... types) {
        int seen = 0;
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
            for (RaceEvent event : race.events()) {
                for (RaceEvent.Type type : types) {
                    seen += event.type == type ? 1 : 0;
                }
            }
            race.clearEvents();
        }
        return seen;
    }

    /** Drives for some seconds in the middle of the road. @return how often something happened */
    private int drive(float seconds, RaceEvent.Type... types) {
        int seen = 0;
        Vector3f target = new Vector3f();
        kart.input.throttle = 1f;
        for (float t = 0f; t < seconds; t += 0.05f) {
            track.point(track.wrap(kart.place.distance + 9f), 0f, target).subtractLocal(kart.position).setY(0f).normalizeLocal();
            Vector3f forward = kart.forward(new Vector3f());
            kart.input.steer = FastMath.clamp(3f * (target.z * forward.x - target.x * forward.z), -1f, 1f);
            seen += run(0.05f, types);
        }
        return seen;
    }

    private void runToBeat(float beat) {
        while (race.beat() < beat) {
            run(Race.STEP);
        }
    }

    /** @return how fast the kart is after some seconds on a ridge */
    private float speedOn(int road, float beat) {
        runToBeat(beat);
        race.moveTo(kart, track.at(road, 0.25f), 0f);
        drive(3.5f);
        assertEquals(road, track.roadAt(kart.place.distance));
        return kart.speed();
    }

    @Test
    void windTurnsWithTheMusicAndBellsRingBefore() {
        Wind wind = race.wind();
        assertTrue(wind.at(8f, new Vector3f()).x > 0.99f);
        assertTrue(wind.at(24f, new Vector3f()).x < -0.99f);
        assertTrue(wind.at(40f, new Vector3f()).x > 0.99f);
        assertTrue(wind.at(0f, new Vector3f()).x > 0.99f, "blows before the start");
        assertTrue(wind.at(16.1f, new Vector3f()).x > 0f, "takes time to turn");
        assertTrue(wind.settled(16.1f, new Vector3f()).x < -0.99f);
        assertTrue(wind.next(8f, new Vector3f()).x < -0.99f);
        assertFalse(wind.isRinging(11.5f));
        assertTrue(wind.isRinging(12.5f));
        assertFalse(wind.isRinging(16.1f));
        assertEquals(4f, wind.untilTurn(12f), 0.001f);
        runToBeat(3f);
        assertEquals(2, run(32f * 0.6f, RaceEvent.Type.BELLS), "once for each time that it turns");
    }

    @Test
    void ridgesAreFastWithTheWindAndSlowAgainstIt() {
        float with = speedOn(NORTH_RIDGE, 1f);
        float against = speedOn(NORTH_RIDGE, 17f);
        assertTrue(with > 1.2f * Kart.TOP_SPEED, "with it: " + with);
        assertTrue(against < 0.9f * Kart.TOP_SPEED, "against it: " + against);
        assertTrue(speedOn(SOUTH_RIDGE, 33f) < 0.9f * Kart.TOP_SPEED);
        assertTrue(speedOn(SOUTH_RIDGE, 49f) > 1.2f * Kart.TOP_SPEED);
        assertTrue(race.wind().gain(NORTH_RIDGE, 0f, 30f) < 0f, "it has just turned to the west");
        assertTrue(race.wind().gain(SOUTH_RIDGE, 0f, 30f) > 0f);
    }

    @Test
    void courtyardsAreShelteredAndOpenRoadsPushAside() {
        assertEquals(0f, race.wind().openness(track.at(0, 0.3f)));
        assertEquals(0f, race.wind().openness(track.at(PASS, 0.5f)));
        assertEquals(1f, race.wind().openness(track.at(0, 0.5f)));
        assertEquals(1f, race.wind().openness(track.at(NORTH_RIDGE, 0.5f)));
        runToBeat(3f);
        race.moveTo(kart, 0.5f * track.length(), 0f);
        kart.velocity.set(0f, 0f, 0f);
        float x = kart.position.x;
        run(1f);
        float moved = kart.position.x - x;
        assertTrue(moved > 1f && moved < 4f, "moved by " + moved);
    }

    @Test
    void lastLapBringsAStorm() {
        assertEquals(1f, race.wind().strength());
        race.enterStage(2);
        run(0.1f);
        assertEquals(1f, race.wind().strength());
        race.enterStage(3);
        run(0.1f);
        assertTrue(race.wind().strength() > 1.2f);
    }

    @Test
    void cloudsCarryKartsWhileTheEastWindBlows() {
        race.enterStage(2);
        runToBeat(32.2f);
        race.moveTo(kart, track.at(PASS, 0.1f), 0f);
        int falls = 0;
        while (track.roadAt(kart.place.distance) == PASS && race.beat() < 60f) {
            falls += drive(0.05f, RaceEvent.Type.FELL);
        }
        assertEquals(0, falls, "reaches the other side");
        assertTrue(race.beat() < 48f, "in time");
        kart.input.throttle = 0f;
        runToBeat(50f);
        race.moveTo(kart, track.at(PASS, 0.45f), 0f);
        assertEquals(1, run(2.5f, RaceEvent.Type.FELL), "no clouds in the west wind");
    }

    @Test
    void lanternsFillTheOwnOneAndComeBack() {
        SkyLantern lantern = null;
        for (Creature creature : race.creatures()) {
            lantern = creature instanceof SkyLantern && lantern == null ? (SkyLantern) creature : lantern;
        }
        float before = kart.lantern;
        race.moveTo(kart, lantern.danger.distance, lantern.danger.side);
        assertEquals(1, run(0.3f, RaceEvent.Type.LANTERN_TAKEN));
        assertEquals(before + 0.4f, kart.lantern, 0.05f);
        assertEquals(0f, lantern.shown());
        race.moveTo(kart, 0.3f * track.length(), 0f);
        run(8f);
        assertEquals(1f, lantern.shown());
    }

    @Test
    void lanternsCrossTheRoad() {
        for (Creature creature : race.creatures()) {
            float least = Float.MAX_VALUE;
            float most = -Float.MAX_VALUE;
            for (int i = 0; i < 40; i++) {
                run(0.5f);
                least = Math.min(least, creature.danger.side);
                most = Math.max(most, creature.danger.side);
            }
            assertTrue(most - least > 8f, "from " + least + " to " + most);
        }
    }

    @Test
    void otherTracksHaveNoWind() {
        assertNull(new Race(RaceTest.load("LagoonLoop"), 1).wind());
    }
}
