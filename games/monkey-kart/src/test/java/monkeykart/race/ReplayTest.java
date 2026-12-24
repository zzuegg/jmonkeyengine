package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.Vector3f;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import monkeykart.track.Surface;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A player on another computer simulates the own kart ahead and repeats steps after corrections. */
class ReplayTest {

    private static Track load(String name) {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/" + name + ".track");
    }

    private static KartInput copy(KartInput from) {
        KartInput input = new KartInput();
        copy(from, input);
        return input;
    }

    private static void copy(KartInput from, KartInput to) {
        to.throttle = from.throttle;
        to.brake = from.brake;
        to.steer = from.steer;
        to.drift = from.drift;
        to.lookBack = from.lookBack;
    }

    /** Drives a race alone, then goes back again and again and repeats what came after. */
    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void aRepeatedDriveEndsAtTheSamePlace(String name) {
        Track track = load(name);
        Race race = new Race(track, 1, false);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        ComputerDriver driver = new ComputerDriver(race, kart, 0.7f, 5);
        KartState start = new KartState();
        KartState end = new KartState();
        int repeated = 0;
        while (!kart.finished) {
            // Balls change the snow, and a repeated step does not repeat them.
            race.creatures().stream().filter(c -> c instanceof Snowball).forEach(c -> c.knock(race, Vector3f.ZERO));
            race.clearEvents();
            kart.save(race, start);
            int from = race.tick();
            int lap = kart.lap;
            List<KartInput> inputs = new ArrayList<>();
            for (int i = 0; i < 60; i++) {
                driver.update(Race.STEP);
                kart.input.useAbility = false;
                inputs.add(copy(kart.input));
                race.step();
            }
            boolean met = race.events().stream().anyMatch(e -> !e.isOfDriving);
            race.clearEvents();
            if (kart.lap != lap || kart.finished || race.clock() < 0f || met) {
                // Animals, mangoes and laps belong to the race.
                continue;
            }
            kart.save(race, end);
            kart.load(race, start);
            for (int i = 0; i < inputs.size(); i++) {
                copy(inputs.get(i), kart.input);
                race.drive(kart, from + i + 1, true);
            }
            assertEquals(from + 60, race.tick());
            // The snow that falls in a second changes the speed by up to 0.11 m/s, and does not fall again.
            float close = race.snow() == null ? 1e-4f : 0.12f;
            assertEquals(0f, end.position.distance(kart.position), close, "at " + race.clock() + " s, "
                    + kart.place.distance / track.length());
            assertEquals(0f, end.velocity.distance(kart.velocity), close);
            assertEquals(end.yaw, kart.yaw, close * 0.1f);
            assertEquals(end.boostTime, kart.boostTime, 1e-5f);
            assertEquals(end.progress, kart.progress, 10f * close);
            assertTrue(race.events().isEmpty());
            kart.load(race, end);
            repeated++;
        }
        assertTrue(repeated > 60, "only " + repeated);
    }

    @Test
    void whoeverIsTiedToAReplayedKartStaysAsItIs() {
        Race race = new Race(load("LagoonLoop"), 1, false);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        Kart other = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        while (race.clock() < 1f) {
            race.step();
        }
        kart.tie(other, 5f);
        KartState start = new KartState();
        KartState before = new KartState();
        KartState after = new KartState();
        kart.save(race, start);
        start.driftDirection = 1;
        start.driftLevel = 3;
        start.gumTime = 0.2f;
        other.save(race, before);
        float remembered = kart.recent.seconds();
        for (int i = 0; i < 5; i++) {
            kart.load(race, start);
            for (int t = 1; t < 60; t++) {
                race.drive(kart, race.tick() + 1, true);
            }
            assertTrue(kart.boostTime > 0f);
            assertNull(kart.gummed);
        }
        other.save(race, after);
        assertSame(kart, other.gummed);
        assertEquals(before.boostTime, after.boostTime);
        assertEquals(before.velocity, after.velocity);
        assertEquals(remembered, kart.recent.seconds());
    }

    @Test
    void aReplayedStepHasTheRoadsOfItsTime() {
        for (String name : List.of("LagoonLoop", "CanopySwitchyard")) {
            Race race = new Race(load(name), 1);
            Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
            race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
            List<Integer> roads = new ArrayList<>();
            for (int i = 0; i < 1500; i++) {
                if (i == 1000) {
                    kart.progress = 2f * race.track().length() + 1f;
                }
                // What a step begins with is what the karts drive on in it.
                roads.add(race.openRoads());
                race.step();
                if (i == 1300 && !race.gongs().isEmpty()) {
                    race.turn(0);
                }
            }
            assertTrue(new HashSet<>(roads).size() > 1, name);
            for (int i = 1499; i >= 1150 || i >= 0 && race.gongs().isEmpty(); i--) {
                race.setMoment(i + 1);
                assertEquals(roads.get(i), race.openRoads(), name + ", step " + i);
            }
        }
    }

    /** Fills every field of a state with something else, to see whether it comes back out of a kart. */
    @Test
    void aStateSurvivesTheWayThroughAKart() throws ReflectiveOperationException {
        Race race = new Race(load("ClockworkCarnival"), 1);
        race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        KartState state = new KartState();
        int number = 1;
        for (Field field : KartState.class.getDeclaredFields()) {
            number++;
            if (field.getType() == float.class) {
                field.setFloat(state, number);
            } else if (field.getType() == int.class) {
                field.setInt(state, Set.of("hooked", "gummed", "ground").contains(field.getName()) ? 1 : number);
            } else if (field.getType() == boolean.class) {
                field.setBoolean(state, true);
            } else if (field.getType() == Vector3f.class) {
                ((Vector3f) field.get(state)).set(number, number + 0.25f, number + 0.5f);
            }
        }
        state.surface = Surface.BOOST;
        state.item = ItemType.COCONUT;
        kart.load(race, state);
        KartState copy = new KartState();
        kart.save(race, copy);
        for (Field field : KartState.class.getDeclaredFields()) {
            assertEquals(field.get(state), field.get(copy), field.getName());
        }
    }

    @Test
    void aStateHoldsEverythingOfAKart() throws ReflectiveOperationException {
        // What does not decide how a kart goes on, or belongs to the race.
        Set<String> others = Set.of("index", "team", "stats", "ability", "input", "place", "recent", "rank", "finishTime",
                "finishPlace", "bestLap", "lastLap", "lapStart", "forward", "right", "normal");
        for (Field field : Kart.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !others.contains(field.getName())) {
                KartState.class.getDeclaredField(field.getName());
            }
        }
    }

    @Test
    void turningGroundOnlyDependsOnTheTimesOfTheLaps() {
        Track track = load("ClockworkCarnival");
        Race race = new Race(track, 1);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        List<float[]> angles = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            if (i == 1000 || i == 1100) {
                kart.progress = track.length() * (i == 1000 ? 1 : 2) + 1f;
            }
            race.step();
            angles.add(new float[] {race.turntables().get(0).angle, race.turntables().get(2).angle, race.beat()});
        }
        for (int i = 2999; i >= 0; i -= 7) {
            race.setMoment(i + 1);
            assertEquals(angles.get(i)[0], race.turntables().get(0).angle, 1e-3f, "step " + i);
            assertEquals(angles.get(i)[1], race.turntables().get(2).angle, 1e-3f);
            assertEquals(angles.get(i)[2], race.beat(), 1e-3f);
        }
    }
}
