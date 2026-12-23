package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.util.EnumMap;
import java.util.Map;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RaceTest {

    private static Track load(String name) {
        DesktopAssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/" + name + ".track");
    }

    private static Race running(int karts) {
        Race race = new Race(load("LagoonLoop"), 1);
        for (int i = 0; i < karts; i++) {
            race.addKart(KartStats.BALANCED);
        }
        while (!race.isRunning()) {
            race.step();
        }
        return race;
    }

    private static void run(Race race, float seconds) {
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop"})
    void computerDriversFinishTheRace(String name) {
        Track track = load(name);
        for (long seed = 1; seed <= 12; seed++) {
            Race race = new Race(track, seed);
            for (int i = 0; i < 8; i++) {
                race.addComputer(race.addKart(KartStats.BALANCED), 0.3f + i * 0.1f);
            }
            Map<RaceEvent.Type, Integer> seen = new EnumMap<>(RaceEvent.Type.class);
            float limit = track.definition().laps * track.length() / 13f;
            while (!race.isOver() && race.clock() < limit) {
                race.step();
                for (RaceEvent event : race.events()) {
                    seen.merge(event.type, 1, Integer::sum);
                }
                race.clearEvents();
            }
            StringBuilder report = new StringBuilder(name + " " + track.length() + " m, seed " + seed + ": " + seen);
            for (Kart kart : race.standings()) {
                report.append(String.format("%n%d. kart %d %.1f s, best lap %.1f, progress %.0f",
                        kart.rank, kart.index, kart.finishTime, kart.bestLap, kart.progress));
            }
            assertTrue(race.isOver(), report.toString());
            assertTrue(seen.getOrDefault(RaceEvent.Type.FELL, 0) < 24, report.toString());
        }
    }

    @Test
    void sameSeedGivesTheSameRace() {
        float[] progress = new float[2];
        for (int run = 0; run < 2; run++) {
            Race race = new Race(load("LagoonLoop"), 42);
            for (int i = 0; i < 4; i++) {
                race.addComputer(race.addKart(KartStats.BALANCED), 0.5f);
            }
            run(race, 40f);
            progress[run] = race.standings().get(0).progress;
        }
        assertEquals(progress[0], progress[1]);
    }

    @Test
    void nobodyMovesBeforeTheStartSignal() {
        Race race = new Race(load("LagoonLoop"), 1);
        Kart kart = race.addKart(KartStats.BALANCED);
        kart.input.throttle = 1f;
        run(race, 3.5f);
        assertFalse(race.isRunning());
        assertEquals(0f, kart.speed(), 0.01f);
    }

    @Test
    void kartReachesItsTopSpeedAndBrakes() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        kart.input.throttle = 1f;
        run(race, 3.5f);
        assertEquals(Kart.TOP_SPEED, kart.speed(), 1.5f);
        kart.input.throttle = 0f;
        kart.input.brake = 1f;
        run(race, 0.85f);
        assertTrue(kart.speed() < 1f);
    }

    @Test
    void steeringRightTurnsRight() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        kart.input.throttle = 1f;
        run(race, 1f);
        float side = kart.place.side;
        kart.input.steer = 1f;
        run(race, 0.6f);
        assertTrue(kart.place.side > side + 1f, "moved from " + side + " to " + kart.place.side);
    }

    @Test
    void longDriftEarnsABoost() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        // On the left edge of the long straight, for room to drift to the right.
        kart.placeAt(race.track(), race.track().length() - 40f, -7.5f);
        kart.input.throttle = 1f;
        run(race, 2.2f);
        kart.input.steer = 1f;
        kart.input.drift = true;
        run(race, 0.1f);
        assertEquals(1, kart.driftDirection);
        // Counter-steering keeps the drift on the straight long enough.
        kart.input.steer = -1f;
        run(race, 1.6f);
        assertTrue(kart.driftLevel() >= 1, "after " + kart.driftTime + " s, " + kart.place.side
                + " m from the middle, direction " + kart.driftDirection + ", speed " + kart.speed());
        kart.input.drift = false;
        run(race, 0.05f);
        assertTrue(kart.boostTime > 0f);
    }

    @Test
    void slowJumpsEndInARescueAndThenSucceed() {
        for (float speed = 0f; speed <= 26f; speed += 1f) {
            Race race = running(1);
            Track track = race.track();
            Kart kart = race.karts().get(0);
            TrackDefinition.Ramp ramp = track.definition().ramps.get(0);
            float start = ramp.at * track.length();
            kart.placeAt(track, start, 0f);
            kart.progress = start;
            track.direction(start, kart.velocity).multLocal(speed);
            race.addComputer(kart, 0.3f);
            run(race, 14f);
            assertTrue(kart.progress > start + 40f, "from " + speed + " m/s to " + (kart.progress - start));
            long falls = race.events().stream().filter(e -> e.type == RaceEvent.Type.FELL).count();
            assertTrue(falls <= 1, falls + " falls from " + speed + " m/s");
            float drift = track.ahead(track.wrap(kart.progress), kart.place.distance);
            assertEquals(0f, drift, 0.5f, "progress must match the place on the track");
        }
    }

    @Test
    void sideOfARampIsAWall() {
        for (float speed = 5f; speed <= 25f; speed += 5f) {
            for (float along = 5f; along < 11f; along += 2f) {
                Race race = running(1);
                Track track = race.track();
                Kart kart = race.karts().get(0);
                TrackDefinition.Ramp ramp = track.definition().ramps.get(0);
                float distance = ramp.at * track.length() + along;
                kart.placeAt(track, distance, ramp.width / 2f + 0.9f);
                kart.yaw += 0.6f;
                kart.forward(kart.velocity).multLocal(speed);
                float highest = 0f;
                for (int i = 0; i < 60; i++) {
                    race.step();
                    highest = Math.max(highest, kart.position.y
                            - track.roadHeight(kart.place.distance, kart.place.side));
                }
                assertTrue(highest < 2.8f, highest + " m high at " + speed + " m/s, " + along + " m along");
            }
        }
    }

    @Test
    void peelSpinsOutAFollower() {
        Race race = running(2);
        Kart front = race.karts().get(0);
        Kart behind = race.karts().get(1);
        behind.placeAt(race.track(), front.place.distance - 14f, front.place.side);
        race.give(front, ItemType.BANANA_PEEL);
        front.input.useItem = true;
        front.input.throttle = 1f;
        run(race, 0.1f);
        assertNull(front.item);
        assertEquals(1, race.projectiles().size());
        behind.input.throttle = 1f;
        run(race, 1.6f);
        assertTrue(behind.spinTime > 0f);
        assertEquals(0f, front.spinTime);
        assertTrue(race.projectiles().isEmpty());
    }

    @Test
    void shieldTakesOneHit() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        race.give(kart, ItemType.LEAF_SHIELD);
        kart.input.useItem = true;
        run(race, 0.05f);
        assertTrue(kart.shield);
        assertFalse(kart.hit(race));
        assertFalse(kart.shield);
        run(race, 1f);
        assertTrue(kart.hit(race));
    }

    @Test
    void parrotReachesTheKartAhead() {
        Race race = running(2);
        Kart leader = race.karts().get(0);
        Kart chaser = race.karts().get(1);
        leader.placeAt(race.track(), 220f, 0f);
        leader.progress = 220f;
        run(race, 0.05f);
        race.give(chaser, ItemType.PARROT);
        chaser.input.useItem = true;
        run(race, 9f);
        boolean hit = race.events().stream()
                .anyMatch(e -> e.type == RaceEvent.Type.SPIN_OUT && e.kart == leader);
        assertTrue(hit);
    }

    @Test
    void everyRollPicksAnItem() {
        for (float standing = 0f; standing <= 1f; standing += 0.25f) {
            for (float roll = 0f; roll < 1f; roll += 0.01f) {
                assertNotNull(ItemType.pick(standing, roll));
            }
        }
    }
}
