package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Ruts, ice and snowballs of the Frostcap Run. */
class SnowTest {

    private Track track;
    private Race race;

    @BeforeEach
    void load() {
        track = RaceTest.load("FrostcapRun");
        race = new Race(track, 1);
    }

    private static void run(Race race, float seconds) {
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
        }
    }

    /** Lets a kart drive over a place some times, beside the middle. */
    private void drive(Kart kart, float distance, float side, int times) {
        for (int i = 0; i < times; i++) {
            kart.place.side = side;
            for (float d = -4f; d <= 4f; d += 0.4f) {
                kart.place.distance = track.wrap(distance + d);
                kart.grounded = true;
                race.snow().step(race.karts(), 0f);
            }
            kart.place.distance = track.wrap(distance + 60f);
            race.snow().step(race.karts(), 0f);
        }
    }

    @Test
    void onlyThisTrackHasSnow() {
        assertNotNull(race.snow());
        assertNull(new Race(RaceTest.load("LagoonLoop"), 1).snow());
    }

    @Test
    void rutsAreFastUntilTheyAreIce() {
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        float place = 0.1f * track.length();
        float fresh = race.snow().speed(place, 2f);
        drive(kart, place, 2f, 1);
        float once = race.snow().speed(place, 2f);
        drive(kart, place, 2f, 2);
        float rut = race.snow().speed(place, 2f);
        assertTrue(fresh < once && once < rut, fresh + ", " + once + ", " + rut);
        assertTrue(rut > 1.05f, "speed in a rut " + rut);
        assertEquals(1f, race.snow().grip(place, 2f), 0.01f, "a rut still holds");
        assertEquals(fresh, race.snow().speed(place, 6f), 0.001f, "beside it nobody has driven");
        drive(kart, place, 2f, 12);
        assertTrue(race.snow().grip(place, 2f) < 0.65f, "ice is slippery");
    }

    @Test
    void newSnowFillsTheRuts() {
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        float place = 0.1f * track.length();
        drive(kart, place, 2f, 3);
        float before = race.snow().below(place, 2f);
        kart.grounded = false;
        for (int i = 0; i < 40 / Race.STEP; i++) {
            race.snow().step(race.karts(), Race.STEP);
        }
        float after = race.snow().below(place, 2f);
        assertEquals(before - 0.28f, after, 0.02f);
        // Where the wind blows, the ice stays bare.
        assertEquals(1f, race.snow().below(track.length() * 0.77f, 0f), 0.001f);
    }

    @Test
    void everyPassCountsOnceAtAnySpeed() {
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        kart.grounded = true;
        float[] result = new float[2];
        for (int i = 0; i < 2; i++) {
            float start = track.length() * (0.1f + 0.05f * i);
            kart.place.side = 0f;
            kart.place.distance = start - 20f;
            race.snow().step(race.karts(), 0f);
            for (float d = -10f; d < 10f; d += i == 0 ? 0.1f : 0.7f) {
                kart.place.distance = start + d;
                race.snow().step(race.karts(), 0f);
            }
            result[i] = race.snow().below(start, 0f);
        }
        assertTrue(result[0] > 0.2f);
        assertEquals(result[0], result[1], 0.001f);
    }

    private Snowball ball() {
        return race.creatures().stream().filter(c -> c instanceof Snowball).map(c -> (Snowball) c).findFirst().orElseThrow();
    }

    @Test
    void ballsRollDownAndGrowUntilTheyBlockTheRoad() {
        Snowball ball = ball();
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        run(race, 8f);
        assertEquals(Snowball.SMALLEST, ball.radius, 0.001f, "nobody has come near");
        TrackPlace start = new TrackPlace(ball.position);
        race.moveTo(kart, track.wrap(start.distance - 30f), 0f);
        kart.velocity.set(track.direction(start.distance - 30f, new Vector3f())).multLocal(12f);
        race.step();
        race.moveTo(kart, 10f, 0f);
        run(race, 24f);
        TrackPlace end = new TrackPlace(ball.position);
        float way = track.ahead(start.distance, end.distance);
        assertTrue(way > 100f, "rolled " + way + " m");
        assertTrue(ball.radius > 2.5f, "radius " + ball.radius);
    }

    @Test
    void smallBallsArePushedAndLargeOnesThrowKartsOver() {
        Snowball ball = ball();
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        run(race, 4f);
        meet(kart, ball);
        assertTrue(ball.broken < 0f);
        assertEquals(0f, kart.spinTime, "a small ball does no harm");
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.SNOWBALL_PUSHED));
        ball.radius = 2.5f;
        race.moveTo(kart, 10f, 0f);
        meet(race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM), ball);
        assertTrue(race.karts().get(1).spinTime > 0f);
        assertTrue(ball.broken >= 0f, "it breaks, so the next one has a free way");
    }

    @Test
    void whoeverPushesABallIsNotThrownOverByIt() {
        Snowball ball = ball();
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        run(race, 4f);
        meet(kart, ball);
        ball.radius = 1.6f;
        meet(kart, ball);
        assertTrue(ball.broken < 0f, "goes on rolling");
        ball.radius = 2.5f;
        meet(kart, ball);
        assertTrue(ball.broken >= 0f);
        assertEquals(0f, kart.spinTime);
    }

    /** A guest of an online race only hears where a ball is. */
    @Test
    void aBallClearsTheSnowOfGuestsToo() {
        Snowball ball = ball();
        Race guest = new Race(track, 1);
        Snowball shown = (Snowball) guest.creatures().get(race.creatures().indexOf(ball));
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        run(race, 4f);
        meet(kart, ball);
        race.moveTo(kart, 10f, 0f);
        CreatureState state = new CreatureState();
        for (int life = 0; life < 2; life++) {
            for (int i = 0; i < 120; i++) {
                race.step();
                ball.save(state);
                shown.load(state);
                shown.follow(guest);
            }
            TrackPlace now = new TrackPlace(ball.position);
            assertTrue(guest.snow().below(now.distance, now.side) > 0.2f, "life " + life);
            if (life == 0) {
                // It breaks and comes again at its start.
                ball.knock(race, Vector3f.ZERO);
                for (int i = 0; i < 8f / Race.STEP; i++) {
                    race.step();
                    ball.save(state);
                    shown.load(state);
                    shown.follow(guest);
                }
                assertTrue(shown.broken < 0f);
                meet(kart, ball);
                race.moveTo(kart, 10f, 0f);
            }
        }
    }

    private void meet(Kart kart, Snowball ball) {
        TrackPlace place = new TrackPlace(ball.position);
        race.moveTo(kart, track.wrap(place.distance - 1f), place.side);
        kart.velocity.set(track.direction(place.distance, new Vector3f())).multLocal(20f);
        kart.yaw = FastMath.atan2(kart.velocity.x, kart.velocity.z);
        race.step();
    }

    @Test
    void aRaceLeavesRutsAndPushesBalls() {
        for (int i = 0; i < 8; i++) {
            race.addComputer(race.addKart(KartStats.BALANCED, Ability.values()[i]), 0.3f + 0.1f * i);
        }
        float largest = 0f;
        int pushed = 0;
        for (int second = 0; second < 110 && !race.isOver(); second++) {
            run(race, 1f);
            for (Creature creature : race.creatures()) {
                if (creature instanceof Snowball && ((Snowball) creature).broken < 0f) {
                    largest = Math.max(largest, ((Snowball) creature).radius);
                }
            }
            for (RaceEvent event : race.events()) {
                pushed += event.type == RaceEvent.Type.SNOWBALL_PUSHED ? 1 : 0;
            }
            race.clearEvents();
        }
        int ruts = 0;
        int ice = 0;
        for (int r = 0; r < race.snow().rows(); r++) {
            for (int c = 24; c < Snow.COLUMNS - 24; c++) {
                float pressed = race.snow().at(r, c);
                ruts += pressed > 0.15f && pressed < Snow.ICE ? 1 : 0;
                ice += pressed >= Snow.ICE ? 1 : 0;
            }
        }
        float all = race.snow().rows() * (Snow.COLUMNS - 48);
        assertTrue(ruts > 0.2f * all && ruts < 0.6f * all, "ruts " + ruts / all);
        assertTrue(ice < 0.15f * all, "ice " + ice / all);
        assertTrue(largest > 2f);
        assertTrue(pushed > 0);
    }

    /** Where on the road a point is. */
    private final class TrackPlace {
        final float distance;
        final float side;

        TrackPlace(Vector3f point) {
            TrackPosition place = new TrackPosition();
            float best = Float.MAX_VALUE;
            float distance = 0f;
            Vector3f middle = new Vector3f();
            for (float d = 0f; d < track.length(); d += 2f) {
                float away = track.point(d, 0f, middle).distanceSquared(point);
                if (away < best) {
                    best = away;
                    distance = d;
                }
            }
            track.locate(point, distance, place);
            this.distance = place.distance;
            this.side = place.side;
        }
    }
}
