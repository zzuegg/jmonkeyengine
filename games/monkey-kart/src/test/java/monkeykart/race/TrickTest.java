package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.List;
import monkeykart.track.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The rules of Baron's Big Top, which change with each lap, the trampolines and the burning hoops. */
class TrickTest {

    private Track track;
    private Race race;
    private Kart kart;

    @BeforeEach
    void load() {
        track = RaceTest.load("BigTop");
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

    /** Drives on along a line beside the middle. @return how often something happened */
    private int drive(float seconds, float side, RaceEvent.Type... types) {
        int seen = 0;
        Vector3f target = new Vector3f();
        for (float t = 0f; t < seconds; t += 0.05f) {
            track.point(track.wrap(kart.place.distance + 12f), side, target).subtractLocal(kart.position).setY(0f).normalizeLocal();
            Vector3f forward = kart.forward(new Vector3f());
            kart.input.steer = FastMath.clamp(3f * (target.z * forward.x - target.x * forward.z), -1f, 1f);
            seen += run(0.05f, types);
        }
        return seen;
    }

    private void startLap(int lap, float at) {
        race.moveTo(kart, track.length() * at, 0f);
        kart.progress = (lap - 1 + at) * track.length();
        kart.lap = lap;
    }

    @Test
    void ruleChangesWithEachLapOfTheKart() {
        assertEquals(List.of(Trick.NO_BRAKES, Trick.MIRROR, Trick.FEATHER), race.tricks());
        Kart behind = race.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS);
        for (int lap = 1; lap <= 3; lap++) {
            startLap(lap, 0.4f);
            assertEquals(race.tricks().get(lap - 1), race.trick(kart));
            assertEquals(Trick.NO_BRAKES, race.trick(behind), "keeps the rule of its own lap");
        }
        Race other = new Race(RaceTest.load("LagoonLoop"), 1);
        assertEquals(null, other.trick(other.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS)));
    }

    @Test
    void withoutBrakesTheKartRunsOnAndIsFaster() {
        startLap(1, 0.46f);
        kart.input.throttle = 0f;
        kart.input.brake = 1f;
        drive(3f, 0f);
        float unbraked = kart.speed();
        assertTrue(unbraked > 15f, "nothing slows it down: " + unbraked);

        startLap(2, 0.46f);
        kart.input.throttle = 1f;
        kart.input.brake = 0f;
        drive(3f, 0f);
        float normal = kart.speed();
        assertTrue(unbraked > normal * 1.03f, unbraked + " against " + normal);
        kart.input.throttle = 0f;
        kart.input.brake = 1f;
        drive(1f, 0f);
        assertTrue(kart.speed() < normal - 10f, "brakes work again: " + kart.speed());
    }

    @Test
    void lightKartFliesHigherFromATrampoline() {
        float[] highest = new float[4];
        for (int lap : new int[]{2, 3}) {
            startLap(lap, 0.3f);
            race.moveTo(kart, track.length() * 0.008f, -5f);
            kart.input.throttle = 1f;
            kart.input.brake = 0f;
            int jumps = 0;
            float ground = kart.position.y;
            for (int i = 0; i < 100; i++) {
                jumps += drive(0.05f, -5f, RaceEvent.Type.TRAMPOLINE);
                highest[lap] = Math.max(highest[lap], kart.position.y - ground);
            }
            assertEquals(1, jumps);
        }
        assertTrue(highest[2] > 3f, "high enough for the first hoop: " + highest[2]);
        assertTrue(highest[3] > highest[2] * 1.4f, highest[3] + " against " + highest[2]);
    }

    @Test
    void hoopGivesABoostOnlyInTheAirAndThroughTheMiddle() {
        for (Hoop hoop : race.hoops()) {
            float ground = track.roadHeight(hoop.distance, hoop.side);
            float before = hoop.distance - 0.2f;
            race.moveTo(kart, hoop.distance + 0.1f, hoop.side);
            kart.grounded = false;
            kart.position.y = ground + hoop.height - 0.6f;
            assertTrue(hoop.isEntered(kart, before));
            assertFalse(hoop.isEntered(kart, hoop.distance + 0.05f), "is already behind it");
            kart.grounded = true;
            assertFalse(hoop.isEntered(kart, before));
            kart.grounded = false;
            kart.position.y += hoop.radius + 0.1f;
            assertFalse(hoop.isEntered(kart, before), "goes over it");
            race.moveTo(kart, hoop.distance + 0.1f, hoop.side + hoop.radius + 0.1f);
            kart.grounded = false;
            kart.position.y = ground + hoop.height - 0.6f;
            assertFalse(hoop.isEntered(kart, before), "goes past it");
        }
    }

    @Test
    void trampolinesReachTheHoops() {
        // The low hoop in every lap, the high one only when karts are light.
        assertEquals(1, hoopsAfterStart(2));
        assertTrue(hoopsAfterStart(3) >= 1);
    }

    private int hoopsAfterStart(int lap) {
        startLap(lap, 0.3f);
        race.moveTo(kart, track.length() * 0.005f, -5f);
        kart.input.throttle = 1f;
        return drive(5f, -5f, RaceEvent.Type.HOOP);
    }
}
