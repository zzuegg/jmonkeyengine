package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Surface;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Carousels, gears and pendulums. */
class TurntableTest {

    private Track track;
    private Race race;
    private Kart kart;
    private Turntable carousel;

    @BeforeEach
    void setUp() {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        track = (Track) assets.loadAsset("Tracks/ClockworkCarnival.track");
        race = new Race(track, 1);
        kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        while (!race.isRunning()) {
            race.step();
        }
        carousel = race.turntables().get(0);
    }

    private void steps(float seconds) {
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
        }
    }

    @Test
    void carriesAStandingKartAround() {
        float radius = 13f;
        kart.placeAt(track, carousel.distance, radius);
        // Already as fast as the ground.
        carousel.speedAt(kart.position, kart.velocity);
        steps(0.1f);
        Vector3f before = kart.position.clone();
        float yaw = kart.yaw;
        steps(1f);
        float turned = carousel.rate;
        assertEquals(2f * radius * FastMath.sin(turned / 2f), before.distance(kart.position), 0.3f);
        assertEquals(turned, FastMath.normalize(kart.yaw - yaw, -FastMath.PI, FastMath.PI), 0.02f);
        assertEquals(radius, kart.position.distance(carousel.position), 0.3f);
        assertEquals(0f, kart.speed(), 0.3f);
    }

    /** @return the seconds that a kart needs across the carousel on one side */
    private float crossing(float side) {
        kart.placeAt(track, carousel.distance - carousel.radius, side);
        kart.velocity.set(kart.forward(new Vector3f())).multLocal(20f);
        float start = race.clock();
        while (track.ahead(carousel.distance, kart.place.distance) < 10f) {
            kart.velocity.set(kart.forward(new Vector3f())).multLocal(20f);
            race.step();
            assertTrue(race.clock() < start + 5f, "the kart did not get across");
        }
        return race.clock() - start;
    }

    @Test
    void theSideThatTurnsForwardsIsFaster() {
        // To the left, so that its right side moves on.
        assertTrue(carousel.rate > 0f);
        assertTrue(crossing(13f) < crossing(-13f) - 0.3f);
    }

    @Test
    void whoLeavesKeepsTheSpeedOfTheGround() {
        kart.placeAt(track, carousel.distance, 13f);
        carousel.speedAt(kart.position, kart.velocity);
        steps(0.1f);
        float carried = carousel.rate * 13f;
        kart.position.y += 0.5f;
        kart.grounded = false;
        race.step();
        assertEquals(carried, FastMath.sqrt(kart.velocity.x * kart.velocity.x + kart.velocity.z * kart.velocity.z), 0.6f);
    }

    @Test
    void theMiddleOfTheCarouselStopsKarts() {
        kart.placeAt(track, carousel.distance - 12f, 0f);
        kart.input.throttle = 1f;
        for (int i = 0; i < 400; i++) {
            race.step();
            assertTrue(kart.position.distance(carousel.position) > carousel.hub + Kart.RADIUS - 0.05f);
        }
    }

    @Test
    void everythingTurnsAroundWithTheNextLap() {
        float first = carousel.rate;
        Turntable gear = race.turntables().get(1);
        float gearFirst = gear.rate;
        kart.progress = track.length() + 1f;
        kart.lap = 1;
        race.step();
        assertEquals(2, race.stage());
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.TURNED_AROUND));
        assertEquals(first, carousel.rate, 0.02f);
        steps(4f);
        assertTrue(carousel.rate < -first);
        assertTrue(gear.rate * gearFirst < 0f);
    }

    @Test
    void theTeethOfNeighboursNeverMeet() {
        for (int i = 0; i < 600; i++) {
            race.step();
            for (int g = 1; g < 4; g++) {
                Turntable a = race.turntables().get(g);
                Turntable b = race.turntables().get(g + 1);
                assertTrue(a.teeth > 0 && b.teeth > 0);
                float middle = track.wrap(a.distance + track.ahead(a.distance, b.distance) / 2f);
                assertTrue(!(a.covers(middle, 0f) && b.covers(middle, 0f)));
            }
        }
    }

    @Test
    void betweenTheTeethIsNoGround() {
        Turntable gear = race.turntables().get(2);
        float height = gear.position.y;
        assertEquals(Surface.ROAD, race.surface(gear.distance, 5f, height));
        assertNotNull(race.turntableAt(gear.distance, 5f));
        assertEquals(Surface.NONE, race.surface(gear.distance, gear.radius + Turntable.TOOTH + 0.3f, height));
        assertNull(race.turntableAt(gear.distance, gear.radius + Turntable.TOOTH + 0.3f));
        // Who has fallen below it is not lifted again.
        assertEquals(Surface.NONE, race.surface(gear.distance, 5f, height - 3f));
        int solid = 0;
        int samples = 720;
        for (int i = 0; i < samples; i++) {
            float a = i * FastMath.TWO_PI / samples;
            float reach = gear.radius + 1f;
            if (gear.covers(track.wrap(gear.distance + reach * FastMath.cos(a)), reach * FastMath.sin(a))) {
                solid++;
            }
        }
        assertEquals(0.48f, solid / (float) samples, 0.03f);
    }

    @Test
    void aPendulumSpinsAndPushesKarts() {
        Pendulum pendulum = (Pendulum) race.creatures().get(0);
        kart.placeAt(track, pendulum.distance(), 0f);
        race.clearEvents();
        for (int i = 0; i < 600 && kart.spinTime <= 0f; i++) {
            race.step();
        }
        assertTrue(kart.spinTime > 0f);
        assertEquals(1, race.events().stream().filter(e -> e.type == RaceEvent.Type.PENDULUM_HIT).count());
        float side = kart.place.side;
        steps(0.3f);
        assertTrue(Math.abs(kart.place.side - side) > 0.3f);
    }
}
