package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Whole races, twice each. Apart from {@link FinishTest}, so that both run at the same time. */
class RepeatTest {

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void sameSeedGivesTheSameRace(String name) {
        String[] ends = new String[2];
        for (int run = 0; run < 2; run++) {
            Race race = new Race(RaceTest.load(name), 42);
            Ability[] abilities = Ability.values();
            for (int i = 0; i < 8; i++) {
                race.addComputer(race.addKart(KartStats.BALANCED, abilities[i]), 0.3f + 0.08f * i);
            }
            // Into the third lap, when all side roads were open.
            RaceTest.run(race, 110f);
            assertEquals(3, race.stage());
            StringBuilder end = new StringBuilder();
            for (Kart kart : race.karts()) {
                end.append(kart.progress).append(' ').append(kart.position).append(kart.lantern).append('\n');
            }
            ends[run] = end.toString();
        }
        assertEquals(ends[0], ends[1]);
    }
}
