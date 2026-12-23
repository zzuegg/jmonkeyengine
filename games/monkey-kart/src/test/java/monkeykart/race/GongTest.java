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
    void standingInAGongRingsItOnce() {
        Gong gong = gongOnMainRoad(0);
        kart.placeAt(track, gong.distance(), gong.side());
        race.clearEvents();
        for (int i = 0; i < 600; i++) {
            race.step();
        }
        assertEquals(1, gongEvents().size());
    }

    @Test
    void thrownThingsRingGongs() {
        Gong gong = gongOnMainRoad(0);
        kart.placeAt(track, gong.distance() - 12f, gong.side());
        race.clearEvents();
        kart.item = ItemType.COCONUT;
        kart.input.useItem = true;
        for (int i = 0; i < 120 && gongEvents().isEmpty(); i++) {
            race.step();
            kart.input.useItem = false;
        }
        assertEquals(1, gongEvents().size());
        assertEquals(kart, gongEvents().get(0).kart);
        assertTrue(track.ahead(kart.place.distance, gong.distance()) > 5f, "the kart rang it by itself");
    }

    @Test
    void echoLeavesTheGongAlone() {
        Gong gong = gongOnMainRoad(0);
        driveThrough(gong.distance(), gong.side());
        for (int i = 0; i < 180; i++) {
            race.step();
        }
        race.clearEvents();
        race.useItem(kart, ItemType.ECHO_MASK);
        Projectile echo = race.projectiles().get(0);
        while (!race.projectiles().isEmpty()) {
            race.step();
        }
        assertTrue(track.ahead(echo.place.distance, gong.distance()) > -1f, "the echo did not get there");
        assertTrue(gongEvents().isEmpty());
    }

    @Test
    void whoeverIsOnAClosedBridgeMayFinishIt() {
        for (int number = 0; number < track.definition().switches.size(); number++) {
            TrackDefinition.Switch each = track.definition().switches.get(number);
            int road = isOpen(each.first) ? each.first : each.second;
            Race other = new Race(track, 1);
            Kart driver = other.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
            other.addComputer(driver, 0.8f);
            while (!other.isRunning()) {
                other.step();
            }
            driver.placeAt(track, track.at(road, 0.1f), 0f);
            if ((other.openRoads() >> road - 1 & 1) != 0) {
                other.turn(number);
            }
            float end = track.mainDistance(track.at(road, 1f));
            float highest = 0f;
            for (int i = 0; i < 2400 && track.ahead(end, driver.place.distance) < 15f; i++) {
                int before = track.roadAt(driver.place.distance);
                assertTrue(before != road || (other.usedRoads() >> road - 1 & 1) != 0);
                other.step();
                highest = Math.max(highest, Math.abs(driver.position.y
                        - track.height(driver.place.distance, driver.place.side)));
            }
            assertEquals(0, track.roadAt(driver.place.distance), "road " + road);
            assertTrue(track.ahead(end, driver.place.distance) >= 15f, "did not leave road " + road);
            assertTrue(highest < 1.5f, "a jump of " + highest + " m on road " + road);
        }
    }

    @Test
    void everyGongHangsOverItsRoad() {
        for (Gong gong : race.gongs()) {
            assertTrue(Math.abs(gong.side()) + 1f < track.halfWidth(gong.distance()));
            assertEquals(track.roadHeight(gong.distance(), gong.side()), gong.position.y, 0.01f);
        }
    }
}
