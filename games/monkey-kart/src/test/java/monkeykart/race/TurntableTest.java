package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    private static Track load(String name) {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/" + name + ".track");
    }

    @BeforeEach
    void setUp() {
        track = load("ClockworkCarnival");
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

    @Test
    void theRoadIsStraightAndLevelBelowTurntables() {
        Vector3f point = new Vector3f();
        for (Turntable turntable : race.turntables()) {
            Vector3f direction = track.direction(turntable.distance, new Vector3f());
            for (float along = -turntable.radius; along <= turntable.radius; along += 1f) {
                track.point(track.wrap(turntable.distance + along), 0f, point).subtractLocal(turntable.position);
                assertEquals(0f, point.x * direction.z - point.z * direction.x, 0.05f, "beside at " + along);
                assertEquals(0f, point.y, 0.02f, "height at " + along);
            }
        }
    }

    @Test
    void theMiddleAlsoStopsKartsInTheAir() {
        kart.placeAt(track, carousel.distance - 12f, 0f);
        kart.forward(kart.velocity).multLocal(27f).setY(9f);
        kart.grounded = false;
        for (int i = 0; i < 100; i++) {
            race.step();
            assertTrue(kart.position.distance(carousel.position) > carousel.hub + Kart.RADIUS - 0.05f);
        }
    }

    @Test
    void jumpingOnTurningGroundIsNoCollision() {
        Kart front = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        kart.placeAt(track, carousel.distance - 2f, 13f);
        front.placeAt(track, carousel.distance - 0.4f, 13f);
        for (Kart each : race.karts()) {
            each.forward(each.velocity).multLocal(20f);
        }
        race.step();
        // The one behind leaves the ground, so its velocity is now measured in the world.
        kart.velocity.addLocal(kart.carried);
        kart.carried.zero();
        kart.grounded = false;
        kart.position.y += 0.4f;
        race.clearEvents();
        steps(0.1f);
        assertTrue(race.events().stream().noneMatch(e -> e.type == RaceEvent.Type.KART_HIT
                || e.type == RaceEvent.Type.CLOSE_CALL));
    }

    @Test
    void aPeelThrownForwardTakesTheSpeedOfTheGroundAlong() {
        kart.placeAt(track, carousel.distance, 13f);
        carousel.speedAt(kart.position, kart.velocity);
        steps(0.1f);
        kart.item = ItemType.BANANA_PEEL;
        kart.input.lookBack = true;
        kart.input.useItem = true;
        Vector3f before = kart.worldVelocity(new Vector3f());
        race.step();
        Vector3f thrown = race.projectiles().get(0).velocity.subtract(before);
        assertEquals(14f, FastMath.sqrt(thrown.x * thrown.x + thrown.z * thrown.z), 0.5f);
    }

    @Test
    void aRestingPeelStaysOnItsCircle() {
        kart.placeAt(track, carousel.distance, 13f);
        carousel.speedAt(kart.position, kart.velocity);
        steps(0.1f);
        kart.item = ItemType.BANANA_PEEL;
        kart.input.useItem = true;
        race.step();
        kart.placeAt(track, 0f, 0f);
        Projectile peel = race.projectiles().get(0);
        steps(1f);
        assertTrue(peel.resting);
        float radius = peel.position.distance(carousel.position);
        Vector3f before = peel.position.clone();
        steps(3f);
        assertTrue(before.distance(peel.position) > 5f);
        steps(30f);
        assertEquals(radius, peel.position.distance(carousel.position), 0.05f);
    }

    @Test
    void coconutsBounceOffTheMiddle() {
        kart.placeAt(track, carousel.distance - 16f, 0f);
        kart.item = ItemType.COCONUT;
        kart.input.useItem = true;
        race.step();
        Projectile coconut = race.projectiles().get(0);
        for (int i = 0; i < 100 && !coconut.gone; i++) {
            race.step();
            assertTrue(coconut.position.distance(carousel.position) > carousel.hub);
        }
        assertTrue(coconut.bounces > 0);
    }

    @Test
    void noRampIsBuiltOnTurningGround() {
        kart.placeAt(track, carousel.distance - 17f, 0f);
        assertFalse(race.canBuild(kart));
        kart.placeAt(track, 60f, 0f);
        assertTrue(race.canBuild(kart));
    }

    @Test
    void computerDriversSeePeelsInFrontOfACarousel() {
        int hits = 0;
        for (int seed = 0; seed < 10; seed++) {
            Race other = new Race(track, seed);
            Kart driver = other.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
            other.addComputer(driver, 0.8f);
            while (!other.isRunning()) {
                other.step();
            }
            driver.placeAt(track, carousel.distance - 65f, 6f);
            Kart thrower = new Kart(1, KartStats.BALANCED, Ability.CHEST_DRUM);
            thrower.placeAt(track, carousel.distance - 22f, 10f);
            other.launch(thrower, ItemType.BANANA_PEEL);
            for (int i = 0; i < 600 && track.ahead(carousel.distance, driver.place.distance) < 0f; i++) {
                other.step();
                hits += driver.spinTime > 1f ? 1 : 0;
                if (driver.spinTime > 1f) {
                    break;
                }
            }
        }
        assertTrue(hits <= 2, hits + " of 10 hit the peel");
    }

    @Test
    void beginnersCannotLeaveTheGears() {
        race.makeEasy();
        for (int g = 1; g < race.turntables().size(); g++) {
            Turntable gear = race.turntables().get(g);
            if (gear.teeth == 0) {
                continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                kart.placeAt(track, gear.distance, 0f);
                // Straight to the side, as fast as karts get.
                Vector3f direction = track.direction(gear.distance, new Vector3f());
                kart.velocity.set(-direction.z, 0f, direction.x).multLocal(25f * side);
                for (int i = 0; i < 240; i++) {
                    race.step();
                    assertTrue(kart.position.distance(gear.position) < gear.reach(), "gear " + g + " side " + side);
                }
                assertTrue(kart.grounded);
            }
        }
    }

    @Test
    void theFencesLeaveTheWayAlongTheRoadOpen() {
        race.makeEasy();
        kart.placeAt(track, track.wrap(race.turntables().get(1).distance - 25f), 0f);
        race.clearEvents();
        Turntable last = race.turntables().get(4);
        for (int i = 0; i < 1200 && track.ahead(last.distance, kart.place.distance) < last.reach() + 3f; i++) {
            // Always along the road, but carried aside.
            Vector3f direction = track.direction(kart.place.distance, new Vector3f());
            kart.yaw = FastMath.atan2(direction.x, direction.z) + 0.03f * kart.place.side;
            kart.velocity.set(kart.forward(new Vector3f())).multLocal(22f);
            race.step();
        }
        assertTrue(track.ahead(last.distance, kart.place.distance) >= last.reach() + 3f, "the kart got stuck");
        assertTrue(race.events().stream().noneMatch(e -> e.type == RaceEvent.Type.WALL_HIT || e.type == RaceEvent.Type.FELL));
    }

    /** Drops the kart beside the second gear. @return how far ahead of that gear it is when it is back */
    private float fallAndReturn() {
        Turntable gear = race.turntables().get(2);
        // Reaches the pit from the road, which it goes back to.
        kart.placeAt(track, track.wrap(race.turntables().get(1).distance - 30f), 0f);
        race.step();
        kart.progress += track.ahead(kart.place.distance, gear.distance);
        kart.placeAt(track, gear.distance, gear.reach() + 2f);
        kart.position.y -= 3f;
        kart.grounded = false;
        for (int i = 0; i < 1200 && !(kart.rescued && kart.rescueTime <= 0f); i++) {
            race.step();
        }
        assertTrue(kart.rescued);
        kart.rescued = false;
        assertEquals(Surface.ROAD, race.surface(kart.place.distance, kart.place.side, kart.position.y));
        return track.ahead(gear.distance, kart.place.distance);
    }

    @Test
    void whoFallsTwiceIsCarriedAcross() {
        assertTrue(fallAndReturn() < 0f);
        assertTrue(fallAndReturn() > 0f);
        // The next lap starts afresh.
        kart.progress += track.length();
        assertTrue(fallAndReturn() < 0f);
    }

    @Test
    void beginnersAreCarriedAcrossAtOnce() {
        race.makeEasy();
        assertTrue(fallAndReturn() > 0f);
    }

    @Test
    void slowBeginnersFindNoHolesAtTheEndsOfTheGears() {
        race.makeEasy();
        Turntable first = race.turntables().get(1);
        Turntable last = race.turntables().get(4);
        for (float side = -11f; side <= 11f; side += 2f) {
            crossSlowly(first.distance - 20f, side);
            crossSlowly(last.distance + 6f, side * 0.8f);
        }
    }

    /** Drives slowly straight along the road for a while. */
    private void crossSlowly(float from, float side) {
        kart.placeAt(track, track.wrap(from), side);
        race.clearEvents();
        for (int i = 0; i < 300; i++) {
            Vector3f direction = track.direction(kart.place.distance, new Vector3f());
            kart.yaw = FastMath.atan2(direction.x, direction.z);
            kart.velocity.set(5f * direction.x, kart.velocity.y, 5f * direction.z);
            race.step();
            assertTrue(kart.position.y > race.turntables().get(1).position.y - 0.6f, "fell from " + from + " side " + side);
        }
        assertTrue(race.events().stream().noneMatch(e -> e.type == RaceEvent.Type.FELL));
    }

    @Test
    void twoFallsIntoDifferentPitsAreNotTheSame() {
        Track temple = load("DrumTemple");
        Race other = new Race(temple, 1);
        Kart faller = other.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS);
        while (!other.isRunning()) {
            other.step();
        }
        assertTrue(fallAt(other, faller, 0.786f) < 0f);
        assertTrue(fallAt(other, faller, 0.826f) < 0f);
        assertTrue(fallAt(other, faller, 0.826f) > 0f);
    }

    /** @return how far ahead of the pit the kart goes on */
    private static float fallAt(Race race, Kart kart, float at) {
        Track track = race.track();
        float pit = at * track.length();
        kart.progress = pit;
        // Flew here from far away.
        kart.placeAt(track, pit, 0f);
        kart.grounded = false;
        kart.position.y -= 3f;
        for (int i = 0; i < 1200 && !(kart.rescued && kart.rescueTime <= 0f); i++) {
            race.step();
        }
        assertTrue(kart.rescued);
        kart.rescued = false;
        float ahead = track.ahead(pit, kart.place.distance);
        assertTrue(Math.abs(ahead) < 60f, "went on " + ahead + " away");
        return ahead;
    }
}
