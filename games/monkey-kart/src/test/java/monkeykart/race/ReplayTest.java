package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival"})
    void aRepeatedDriveEndsAtTheSamePlace(String name) {
        Track track = load(name);
        Race race = new Race(track, 1, false);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        ComputerDriver driver = new ComputerDriver(race, kart, 0.7f, 5);
        KartState start = new KartState();
        KartState end = new KartState();
        int repeated = 0;
        while (!kart.finished) {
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
            boolean met = race.events().stream().anyMatch(e -> !e.type.isOfDriving());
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
            assertEquals(0f, end.position.distance(kart.position), 1e-4f, "at " + race.clock() + " s, "
                    + kart.place.distance / track.length());
            assertEquals(0f, end.velocity.distance(kart.velocity), 1e-4f);
            assertEquals(end.yaw, kart.yaw, 1e-5f);
            assertEquals(end.boostTime, kart.boostTime, 1e-5f);
            assertEquals(end.progress, kart.progress, 1e-3f);
            assertTrue(race.events().isEmpty());
            kart.load(race, end);
            repeated++;
        }
        assertTrue(repeated > 60, "only " + repeated);
    }

    @Test
    void aStateHoldsEverythingOfAKart() throws ReflectiveOperationException {
        // What does not decide how a kart goes on, or belongs to the race.
        Set<String> others = Set.of("index", "stats", "ability", "input", "place", "recent", "rank", "finishTime",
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
        }
    }
}
