package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import monkeykart.track.Track;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Whole races of the computer. Apart from {@link RaceTest}, so that both run at the same time. */
class FinishTest {

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void computerDriversFinishTheRace(String name) {
        Track track = RaceTest.load(name);
        for (long seed = 1; seed <= 6; seed++) {
            Race race = new Race(track, seed);
            Ability[] abilities = Ability.values();
            for (int i = 0; i < 8; i++) {
                Ability ability = abilities[(int) (i + seed) % abilities.length];
                race.addComputer(race.addKart(KartStats.BALANCED, ability), 0.3f + i * 0.1f);
            }
            Map<RaceEvent.Type, Integer> seen = new EnumMap<>(RaceEvent.Type.class);
            float limit = track.definition().laps * track.length() / 13f;
            int opened = 0;
            while (!race.isOver() && race.clock() < limit) {
                race.step();
                opened |= race.openRoads();
                for (RaceEvent event : race.events()) {
                    seen.merge(event.type, 1, Integer::sum);
                }
                race.clearEvents();
            }
            for (int r = 1; r <= track.sideRoadCount(); r++) {
                assertTrue((opened >> r - 1 & 1) == 1, "side road " + r + " never opened");
            }
            StringBuilder report = new StringBuilder(name + " " + track.length() + " m, seed " + seed + ": " + seen);
            for (Kart kart : race.standings()) {
                report.append(String.format("%n%d. kart %d %.1f s, best lap %.1f, progress %.0f",
                        kart.rank, kart.index, kart.finishTime, kart.bestLap, kart.progress));
            }
            assertTrue(race.isOver(), report.toString());
            assertTrue(seen.getOrDefault(RaceEvent.Type.FELL, 0) < 24, report.toString());
        }
    }
}
