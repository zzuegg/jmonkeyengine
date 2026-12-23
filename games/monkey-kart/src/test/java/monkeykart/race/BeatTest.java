package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.Vector3f;
import monkeykart.track.Surface;
import monkeykart.track.Tile;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What moves with the music. */
class BeatTest {

    private static final KartStats STATS = new KartStats(1f, 1f, 1f, 1f);

    private Track track;
    private Race race;
    private Kart kart;

    @BeforeEach
    void setUp() {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        track = (Track) assets.loadAsset("Tracks/DrumTemple.track");
        race = new Race(track, 1);
        kart = race.addKart(STATS, Ability.CHEST_DRUM);
        while (!race.isRunning()) {
            race.step();
        }
    }

    private Tile tile(Tile.Kind kind) {
        return track.tiles().stream().filter(t -> t.kind == kind).findFirst().orElseThrow();
    }

    private void waitUntil(Tile tile, boolean on) {
        // The moment of the change, not somewhere in between.
        while (tile.isOn(race.beat()) == on) {
            race.step();
        }
        while (tile.isOn(race.beat()) != on) {
            race.step();
        }
    }

    private boolean happened(RaceEvent.Type type) {
        return race.events().stream().anyMatch(e -> e.type == type && e.kart == kart);
    }

    @Test
    void theBeatFollowsTheTempo() {
        float before = race.beat();
        for (int i = 0; i < 1200; i++) {
            race.step();
        }
        assertEquals(10f * track.definition().tempo / 60f, race.beat() - before, 0.02f);
    }

    @Test
    void floorCarriesOnlyWhileItIsThere() {
        Tile floor = tile(Tile.Kind.FLOOR);
        float middle = floor.start + floor.length / 2f;
        waitUntil(floor, true);
        kart.placeAt(track, middle, floor.side);
        race.step();
        assertTrue(kart.grounded);
        assertSame(Surface.ROAD, kart.surface);
        waitUntil(floor, false);
        for (int i = 0; i < 60; i++) {
            race.step();
        }
        assertFalse(kart.grounded);
        assertTrue(kart.position.y < track.roadHeight(middle, floor.side) - 0.5f);
    }

    @Test
    void aFloorThatComesBackDoesNotLiftWhoeverFellFarBelowIt() {
        Tile floor = tile(Tile.Kind.FLOOR);
        float middle = floor.start + floor.length / 2f;
        waitUntil(floor, true);
        float road = track.roadHeight(middle, floor.side);
        assertSame(Surface.ROAD, race.surface(middle, floor.side, road));
        assertSame(Surface.NONE, race.surface(middle, floor.side, road - 3f));
    }

    @Test
    void ledgesAreAlwaysThereButSlow() {
        Tile ledge = tile(Tile.Kind.LEDGE);
        for (int i = 0; i < 1000; i++) {
            race.step();
            float d = ledge.start + 5f;
            assertSame(Surface.SHOULDER, race.surface(d, ledge.side, track.roadHeight(d, ledge.side)));
        }
    }

    @Test
    void padsBoostOnTheirBeats() {
        Tile pad = tile(Tile.Kind.BOOST);
        float d = pad.start + 2f;
        float y = track.roadHeight(d, pad.side);
        waitUntil(pad, true);
        assertSame(Surface.BOOST, race.surface(d, pad.side, y));
        waitUntil(pad, false);
        assertSame(Surface.ROAD, race.surface(d, pad.side, y));
    }

    private float jump(boolean onBeat) {
        Tile drum = tile(Tile.Kind.DRUM);
        // Slower than any kart that drives over it on purpose.
        waitUntil(drum, onBeat);
        kart.placeAt(track, drum.start + 0.1f, drum.side);
        race.clearEvents();
        race.step();
        assertTrue(happened(RaceEvent.Type.DRUM_HIT));
        float highest = 0f;
        while (!kart.grounded) {
            race.step();
            assertFalse(happened(RaceEvent.Type.FELL), "The jump is too short");
            highest = Math.max(highest, kart.position.y - track.roadHeight(kart.place.distance, kart.place.side));
        }
        return highest;
    }

    @Test
    void drumsThrowKartsOverThePit() {
        float high = jump(true);
        float low = jump(false);
        assertTrue(high > low + 1.5f, high + " and " + low);
    }

    @Test
    void whoeverFellIsPutDownOnRoad() {
        for (float d = 0f; d < track.length(); d += 1f) {
            assertFalse(track.isGap(track.rescuePoint(d)), "at " + d);
        }
    }

    private Totem totem() {
        return (Totem) race.creatures().stream().filter(Totem.class::isInstance).findFirst().orElseThrow();
    }

    @Test
    void totemsLandOnTheBeatAndKnockOverWhoStandsThere() {
        Totem totem = totem();
        while (!totem.isHopping()) {
            race.step();
        }
        // Beside the place of the landing, out of the way of the totem itself.
        float side = track.locate(totem.mark, totem.danger.distance, new monkeykart.track.TrackPosition()).side;
        kart.placeAt(track, totem.danger.distance - 2.4f, side);
        race.clearEvents();
        while (totem.isHopping()) {
            assertFalse(happened(RaceEvent.Type.SPIN_OUT));
            race.step();
        }
        assertTrue(happened(RaceEvent.Type.SPIN_OUT));
        float beat = race.beat() / Totem.BEATS;
        assertEquals(Math.round(beat), beat, 0.02f);
    }

    @Test
    void aTotemStaysDownAfterAKnock() {
        Totem totem = totem();
        totem.knock(race, Vector3f.ZERO);
        for (int i = 0; i < 4 * 120; i++) {
            race.step();
            assertTrue(totem.down >= 0f);
        }
        for (int i = 0; i < 3 * 120; i++) {
            race.step();
        }
        assertTrue(totem.down < 0f);
    }

    @Test
    void theMusicPlaysFasterInTheLastLap() {
        float rate = race.beatRate();
        kart.progress = track.length() * (track.definition().laps - 1) + 1f;
        race.step();
        assertTrue(race.beatRate() > rate * 1.05f);
    }
}
