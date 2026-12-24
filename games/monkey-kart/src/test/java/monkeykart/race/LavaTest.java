package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import monkeykart.track.Tile;
import monkeykart.track.Track;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Rising lava, geysers and bombs of the Ember Caldera. */
class LavaTest {

    /** The lowest place of the road, which the second lap floods. */
    private static final float BASIN = 0.28f;

    private Track track;
    private Race race;
    private Kart kart;

    @BeforeEach
    void load() {
        track = RaceTest.load("EmberCaldera");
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

    private void moveTo(float fraction) {
        race.moveTo(kart, fraction * track.length(), 0f);
    }

    @Test
    void lavaRisesWithEachLap() {
        float road = track.roadHeight(BASIN * track.length(), 0f);
        float first = race.lavaHeight();
        assertTrue(first < road);
        race.enterStage(2);
        assertEquals(first, race.lavaHeight(), 0.01f, "it takes time");
        run(1f);
        assertTrue(race.lavaHeight() > first && race.lavaHeight() < first + 2f);
        run(5f);
        assertEquals(first + 3f, race.lavaHeight(), 0.01f);
        assertTrue(race.isBelowLava(road));
        assertFalse(race.isBelowLava(track.roadHeight(0f, 0f)), "the start stays dry");
        // A guest repeats steps from before the lava rose.
        int now = race.tick();
        race.setMoment(now - (int) (6f / Race.STEP));
        assertEquals(first, race.lavaHeight(), 0.1f);
        race.setMoment(now);
        assertEquals(first + 3f, race.lavaHeight(), 0.01f);
    }

    @Test
    void onlyTracksWithLavaHaveIt() {
        assertTrue(new Race(RaceTest.load("LagoonLoop"), 1).lavaHeight() < -1000f);
    }

    @Test
    void kartsHopThroughLavaAndAreSlow() {
        moveTo(BASIN);
        kart.input.throttle = 1f;
        assertEquals(0, run(2f, RaceEvent.Type.BURNT));
        float dry = kart.speed();
        race.enterStage(2);
        run(5f);
        moveTo(BASIN);
        int hops = run(2f, RaceEvent.Type.BURNT);
        assertTrue(hops >= 3, "hops: " + hops);
        assertTrue(kart.speed() < 0.75f * dry, kart.speed() + " instead of " + dry);
        assertTrue(kart.speed() > 10f, "nobody gets stuck");
        run(6f);
        assertTrue(kart.grounded, "it is out of the lava again");
        assertTrue(kart.position.y > race.lavaHeight());
        assertEquals(0f, kart.rescueTime);
    }

    @Test
    void geysersThrowKartsOverTheLavaWhileTheyErupt() {
        race.enterStage(2);
        run(5f);
        Tile geyser = null;
        for (Tile tile : track.tiles()) {
            if (tile.kind == Tile.Kind.GEYSER && Math.abs(tile.side) < 0.1f && geyser == null) {
                geyser = tile;
            }
        }
        for (boolean erupts : new boolean[]{true, false}) {
            while (geyser.isOn(race.beat()) != erupts || geyser.untilChange(race.beat()) < 1.5f) {
                run(0.01f);
            }
            race.moveTo(kart, geyser.start + geyser.length / 2f, 0f);
            kart.input.throttle = 1f;
            int flights = run(0.3f, RaceEvent.Type.GEYSER);
            assertEquals(erupts ? 1 : 0, flights);
            if (erupts) {
                float before = kart.place.distance;
                assertEquals(0, run(1.0f, RaceEvent.Type.BURNT));
                assertTrue(track.ahead(before, kart.place.distance) > 25f);
                run(3f);
            }
        }
    }

    @Test
    void geysersWorkBelowLavaAndTheGreatOneCrossesTheLake() {
        race.enterStage(3);
        run(8f);
        for (Tile tile : track.tiles()) {
            if (tile.kind != Tile.Kind.GEYSER) {
                continue;
            }
            run(1f); // A kart rests between two throws.
            while (!tile.isOn(race.beat()) || tile.untilChange(race.beat()) < 1.5f) {
                run(0.01f);
            }
            race.moveTo(kart, tile.start + 0.4f * tile.length, tile.side);
            kart.input.throttle = 1f;
            assertEquals(1, run(0.3f, RaceEvent.Type.GEYSER), "geyser at " + tile.start + ", " + tile.side);
            if (track.roadAt(tile.start) == 2) {
                assertEquals(0, run(4f, RaceEvent.Type.BURNT));
            }
        }
    }

    @Test
    void itemsBurn() {
        race.enterStage(2);
        run(5f);
        moveTo(BASIN);
        race.useItem(kart, ItemType.BANANA_PEEL);
        assertTrue(run(1.5f, RaceEvent.Type.BURNT) > 0);
        assertTrue(race.projectiles().isEmpty());
    }

    @Test
    void bombsHitWhoeverStandsInTheRing() {
        Bomb bomb = (Bomb) race.creatures().get(0);
        while (bomb.isLying() || bomb.until > 1f) {
            run(0.01f);
        }
        Vector3f mark = bomb.mark.clone();
        race.moveTo(kart, bomb.danger.distance, bomb.danger.side);
        kart.safeTime = 0f;
        kart.input.throttle = 0f;
        assertEquals(0f, kart.spinTime);
        while (!bomb.isLying()) {
            kart.velocity.zero();
            run(0.01f);
        }
        assertTrue(kart.spinTime > 0f);
        assertEquals(0f, mark.distance(bomb.mark), 0.01f, "it lands where the ring was");
        assertEquals(bomb.dangerSide(race, 0f), bomb.danger.side, 0.01f);
    }
}
