package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.util.List;
import java.util.stream.Collectors;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Gongs that switch bridges. */
class GongTest {

    private Track track;
    private Race race;
    private Kart kart;
    private TrackDefinition.Switch pair;

    @BeforeEach
    void setUp() {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        track = (Track) assets.loadAsset("Tracks/CanopySwitchyard.track");
        race = new Race(track, 1);
        kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        pair = track.definition().switches.get(0);
        while (!race.isRunning()) {
            race.step();
        }
    }

    private boolean isOpen(int road) {
        return (race.openRoads() >> road - 1 & 1) != 0;
    }

    private Gong gongOnMainRoad(int number) {
        return race.gongs().stream().filter(g -> g.number == number && track.roadAt(g.distance()) == 0)
                .findFirst().orElseThrow();
    }

    /** Takes a kart straight along the road from some metres before a place. */
    private void driveThrough(float distance, float side) {
        kart.placeAt(track, distance - 4f, side);
        kart.input.throttle = 1f;
        for (int i = 0; i < 300 && track.ahead(distance, kart.place.distance) < 3f; i++) {
            race.step();
        }
        assertTrue(track.ahead(distance, kart.place.distance) >= 3f, "the kart did not get there");
    }

    private List<RaceEvent> gongEvents() {
        return race.events().stream().filter(e -> e.type == RaceEvent.Type.GONG).collect(Collectors.toList());
    }

    @Test
    void oneBridgeOfEachPairIsOpen() {
        for (TrackDefinition.Switch each : track.definition().switches) {
            assertTrue(isOpen(each.first));
            assertFalse(isOpen(each.second));
        }
    }

    @Test
    void drivingThroughAGongSwitchesItsBridgesOnce() {
        Gong gong = gongOnMainRoad(0);
        race.clearEvents();
        driveThrough(gong.distance(), gong.side());
        List<RaceEvent> events = gongEvents();
        assertEquals(1, events.size());
        assertEquals(kart, events.get(0).kart);
        assertEquals(0f, events.get(0).value);
        assertFalse(isOpen(pair.first));
        assertTrue(isOpen(pair.second));
        // The other pair stays as it was.
        assertTrue(isOpen(track.definition().switches.get(1).first));
    }

    @Test
    void drivingPastAGongDoesNothing() {
        Gong gong = gongOnMainRoad(0);
        race.clearEvents();
        driveThrough(gong.distance(), gong.side() + Gong.REACH + 0.6f);
        assertTrue(gongEvents().isEmpty());
    }

    @Test
    void whoeverIsOnAClosedBridgeMayFinishIt() {
        kart.placeAt(track, track.at(pair.first, 0.5f), 0f);
        race.turn(0);
        assertFalse(isOpen(pair.first));
        assertTrue((race.usedRoads() >> pair.first - 1 & 1) != 0);
        for (int i = 0; i < 60; i++) {
            race.step();
        }
        assertEquals(pair.first, track.roadAt(kart.place.distance));
        assertTrue(kart.grounded);
        kart.placeAt(track, 5f, 0f);
        assertFalse((race.usedRoads() >> pair.first - 1 & 1) != 0);
    }

    @Test
    void everyGongHangsOverItsRoad() {
        for (Gong gong : race.gongs()) {
            assertTrue(Math.abs(gong.side()) + 1f < track.halfWidth(gong.distance()));
            assertEquals(track.roadHeight(gong.distance(), gong.side()), gong.position.y, 0.01f);
        }
    }
}
