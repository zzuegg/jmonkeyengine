package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackLoader;
import monkeykart.track.TrackPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CreatureTest {

    private Race race;
    private Kart kart;

    @BeforeEach
    void start() {
        DesktopAssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        race = new Race((Track) assets.loadAsset("Tracks/LagoonLoop.track"), 1);
        kart = race.addKart(KartStats.BALANCED, Ability.NOSE_BALLOON);
        while (!race.isRunning()) {
            race.step();
        }
        race.clearEvents();
    }

    private <T extends Creature> T first(Class<T> type) {
        return race.creatures().stream().filter(type::isInstance).map(type::cast).filter(c -> c.isOut(race))
                .findFirst().orElseThrow();
    }

    private void run(float seconds) {
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
        }
    }

    private boolean saw(RaceEvent.Type type) {
        return race.events().stream().anyMatch(e -> e.type == type);
    }

    /** Puts the kart before a place, driving there along the road. */
    private void approach(Creature creature, float gap, float side, float speed) {
        TrackPosition place = new TrackPosition();
        race.track().locate(creature.position, creature.danger.distance, place);
        kart.placeAt(race.track(), place.distance - gap, side);
        kart.progress = kart.place.distance;
        kart.forward(kart.velocity).multLocal(speed);
        kart.input.throttle = 1f;
    }

    @Test
    void crabsStayOnTheRoad() {
        for (int i = 0; i < 60f / Race.STEP; i++) {
            race.step();
            for (Creature creature : race.creatures()) {
                if (creature instanceof Crab && creature.isOut(race)) {
                    TrackPosition place = new TrackPosition();
                    race.track().locate(creature.position, creature.danger.distance, place);
                    assertTrue(Math.abs(place.side) < race.track().halfWidth(place.distance));
                }
            }
        }
    }

    @Test
    void crabSpinsOutAKartAndComesBack() {
        Crab crab = first(Crab.class);
        approach(crab, 6f, crab.danger.side, 22f);
        run(0.4f);
        assertTrue(kart.spinTime > 0f);
        assertFalse(saw(RaceEvent.Type.CLOSE_CALL), "a crash is no close call");
        assertTrue(crab.flying >= 0f);
        assertTrue(saw(RaceEvent.Type.CREATURE_KNOCKED));
        run(6.5f);
        assertTrue(crab.flying < 0f);
    }

    @Test
    void balloonKnocksACrabAway() {
        Crab crab = first(Crab.class);
        approach(crab, 6f, crab.danger.side, 22f);
        race.useAbility(kart);
        run(0.4f);
        assertEquals(0f, kart.spinTime);
        assertTrue(crab.flying >= 0f);
    }

    @Test
    void passingACrabCloselyGivesLight() {
        Crab crab = first(Crab.class);
        float side = crab.danger.side > 0f ? crab.danger.side - 2.8f : crab.danger.side + 2.8f;
        approach(crab, 8f, side, 24f);
        run(0.6f);
        assertEquals(0f, kart.spinTime);
        assertTrue(saw(RaceEvent.Type.CLOSE_CALL));
        assertTrue(kart.lantern > 0.1f);
    }

    @Test
    void snapvineEatsTheItemOfAKartThatKeepsItsLine() {
        Snapvine vine = first(Snapvine.class);
        race.give(kart, ItemType.COCONUT);
        approach(vine, 14f, FastMath.sign(vine.danger.side) * (Math.abs(vine.danger.side) - 3f), 22f);
        run(1f);
        assertTrue(saw(RaceEvent.Type.BITTEN));
        assertNull(kart.item);
        assertEquals(0f, kart.spinTime, "the item was enough");
        assertEquals(Snapvine.Mood.DAZED, vine.mood);
    }

    /** Also at the one on the slope of a side road. */
    @Test
    void snapvinesBiteAtFullSpeed() {
        for (Creature creature : race.creatures()) {
            if (creature instanceof Snapvine) {
                Snapvine vine = (Snapvine) creature;
                vine.mood = Snapvine.Mood.SWAY;
                float side = FastMath.sign(vine.danger.side) * (Math.abs(vine.danger.side) - 2.5f);
                approach(vine, 16f, side, 27f);
                // Straight to a place beside the plant, although the road bends.
                Vector3f way = race.track().point(vine.danger.distance, side, new Vector3f())
                        .subtractLocal(kart.position);
                kart.yaw = FastMath.atan2(way.x, way.z);
                kart.forward(kart.velocity).multLocal(27f);
                for (int i = 0; i < 120; i++) {
                    kart.step(race, Race.STEP);
                    vine.step(race, Race.STEP);
                }
                assertTrue(saw(RaceEvent.Type.BITTEN), "at " + vine.danger.distance);
                race.clearEvents();
                kart.spinTime = 0f;
                kart.safeTime = 0f;
            }
        }
    }

    @Test
    void brakingMakesASnapvineMiss() {
        Snapvine vine = first(Snapvine.class);
        approach(vine, 14f, FastMath.sign(vine.danger.side) * (Math.abs(vine.danger.side) - 3f), 22f);
        while (!saw(RaceEvent.Type.SNAPVINE_AIMS)) {
            race.step();
        }
        kart.input.throttle = 0f;
        kart.input.brake = 1f;
        run(0.8f);
        assertFalse(saw(RaceEvent.Type.BITTEN));
        assertEquals(0f, kart.spinTime);
    }

    @Test
    void toucanDropsGourdsInFrontOfKarts() {
        TrackDefinition.Creatures definition = race.track().definition().creatures.stream()
                .filter(c -> c.kind.equals("toucan")).findFirst().orElseThrow();
        Toucan toucan = first(Toucan.class);
        kart.placeAt(race.track(), race.track().at(0, definition.at) - 50f, 0f);
        kart.progress = kart.place.distance;
        race.addComputer(kart, 0.5f);
        for (int i = 0; i < 8f / Race.STEP && !saw(RaceEvent.Type.GOURD_BURST); i++) {
            race.step();
        }
        assertTrue(saw(RaceEvent.Type.GOURD_DROPPED));
        assertTrue(saw(RaceEvent.Type.GOURD_BURST));
        TrackPosition place = toucan.markPlace();
        assertTrue(Math.abs(place.side) < race.track().halfWidth(place.distance) + 1f, "on the road");
        assertTrue(kart.position.distance(toucan.mark) < 14f, "close to the kart");
    }

    @Test
    void drumStunsCreatures() {
        Race drummers = new Race(race.track(), 1);
        Kart drummer = drummers.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        while (!drummers.isRunning()) {
            drummers.step();
        }
        Crab crab = drummers.creatures().stream().filter(Crab.class::isInstance).map(Crab.class::cast)
                .filter(c -> c.isOut(drummers)).findFirst().orElseThrow();
        drummer.placeAt(race.track(), crab.danger.distance - 8f, 0f);
        drummer.progress = drummer.place.distance;
        drummers.useAbility(drummer);
        drummers.step();
        assertTrue(crab.flying >= 0f);
    }
}
