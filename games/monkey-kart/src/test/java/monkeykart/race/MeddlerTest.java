package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.util.ArrayList;
import java.util.List;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.Test;

/** The last driver changes the race. */
class MeddlerTest {

    private static final DesktopAssetManager ASSETS = new DesktopAssetManager();

    static {
        ASSETS.registerLocator("/", ClasspathLocator.class);
        ASSETS.registerLoader(TrackLoader.class, "track");
    }

    private static Race race(String track, long seed, int karts, boolean withComputers) {
        Race race = new Race((Track) ASSETS.loadAsset("Tracks/" + track + ".track"), seed);
        for (int i = 0; i < karts; i++) {
            race.addKart(KartStats.BALANCED, Ability.values()[i % Ability.values().length]);
        }
        race.startMeddler();
        for (Kart kart : race.karts()) {
            if (withComputers) {
                race.addComputer(kart, 0.6f);
            }
        }
        return race;
    }

    private static void runTo(Race race, float clock) {
        while (race.clock() < clock) {
            race.step();
        }
    }

    @Test
    void theLastOneTakesTheCardUnderTheLight() {
        Race race = race("LagoonLoop", 3L, 4, false);
        Meddler meddler = race.meddler();
        runTo(race, 1.9f);
        assertNull(meddler.chooser());
        runTo(race, 2.1f);
        Kart last = race.standings().get(3);
        assertSame(last, meddler.chooser());
        assertEquals(3, List.copyOf(meddler.hand()).stream().distinct().count());
        last.item = ItemType.CHILI;
        // The item that was meant before the cards came does not play one.
        last.input.useItem = true;
        race.step();
        assertNotNull(meddler.chooser());
        assertEquals(ItemType.CHILI, last.item, "The button belongs to the cards now");
        // Others can't choose.
        runTo(race, 3.3f);
        race.karts().get(0).input.useItem = true;
        race.step();
        assertNotNull(meddler.chooser());
        assertEquals(1, meddler.pointer());
        Meddler.Card second = meddler.hand().get(1);
        last.input.useItem = true;
        race.step();
        assertEquals(second, meddler.active());
        assertNull(meddler.chooser());
        assertTrue(meddler.hand().isEmpty());
        last.input.useItem = true;
        race.step();
        assertNull(last.item, "Afterwards it uses the item again");
        runTo(race, 20f);
        assertNull(meddler.chooser(), "Only once in a lap");
    }

    @Test
    void whoeverWaitsGetsOneAnyway() {
        Race race = race("LagoonLoop", 4L, 2, false);
        runTo(race, 2.1f);
        assertNotNull(race.meddler().chooser());
        runTo(race, 2.1f + Meddler.PATIENCE);
        assertNull(race.meddler().chooser());
        assertNotNull(race.meddler().active());
    }

    @Test
    void aComputerWithAnItemTakesItsTime() {
        Race race = race("LagoonLoop", 4L, 3, true);
        runTo(race, 2.02f);
        Kart last = race.meddler().chooser();
        assertNotNull(last);
        last.item = ItemType.CHILI;
        while (race.clock() < 3.4f) {
            last.input.useItem = true;
            race.step();
            assertSame(last, race.meddler().chooser());
        }
        runTo(race, 8f);
        assertNull(race.meddler().chooser());
    }

    @Test
    void cardsChangeTheRace() {
        Race race = race("LagoonLoop", 5L, 2, false);
        Kart kart = race.karts().get(0);
        runTo(race, 0.1f);
        race.meddler().play(Meddler.Card.LANTERNS);
        // Cards count from the next step on, for everybody.
        race.step();
        float lantern = kart.lantern;
        kart.light(race, 0.1f);
        assertEquals(0.3f, kart.lantern - lantern, 1e-4f);
        race.meddler().play(Meddler.Card.HOT_ROAD);
        race.step();
        kart.boost(race, 1f);
        assertEquals(2f, kart.boostTime, 0.02f);
        int before = race.projectiles().size();
        race.meddler().play(Meddler.Card.PEELS);
        assertTrue(race.projectiles().size() > before + 8);
        runTo(race, 3f);
        assertTrue(race.projectiles().stream().allMatch(peel -> peel.resting), "All have landed");
        race.meddler().play(Meddler.Card.MOON);
        assertEquals(before, race.projectiles().size(), "They go with their card");
        race.moveTo(kart, 60f, 0f);
        float ground = kart.position.y;
        kart.input.drift = true;
        float highest = 0f;
        for (int i = 0; i < 100; i++) {
            race.step();
            highest = Math.max(highest, kart.position.y - ground);
        }
        assertTrue(highest > 0.35f, "A hop goes up " + highest);
    }

    /** With each card on each track, everybody has to arrive in about the usual time. */
    @Test
    void theComputerCanDriveWithEveryCard() {
        List<String> problems = new ArrayList<>();
        StringBuilder table = new StringBuilder();
        List<String> tracks = List.of("LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop");
        // All cards on all tracks take minutes: gradlew test -Pcards=all
        boolean isAll = "all".equals(System.getProperty("kart.cards"));
        for (String track : tracks) {
            float usual = 0f;
            for (int c = -1; c < Meddler.Card.values().length; c++) {
                if (!isAll && c >= 0 && c % tracks.size() != tracks.indexOf(track)) {
                    continue;
                }
                Race race = new Race((Track) ASSETS.loadAsset("Tracks/" + track + ".track"), 11L);
                for (int i = 0; i < 8; i++) {
                    race.addKart(KartStats.BALANCED, Ability.values()[i]);
                }
                Meddler meddler = race.startMeddler();
                race.karts().forEach(kart -> race.addComputer(kart, 0.6f));
                int falls = 0;
                runTo(race, 2.05f);
                while (!race.isOver() && race.clock() < 400f) {
                    if (meddler.chooser() != null) {
                        meddler.play(Meddler.Card.values()[Math.max(0, c)]);
                    }
                    if (c < 0) {
                        meddler.playNothing();
                    }
                    race.step();
                    falls += race.events().stream().filter(event -> event.type == RaceEvent.Type.FELL).count();
                    race.clearEvents();
                }
                float mean = (float) race.karts().stream().mapToDouble(kart -> kart.finishTime).average().orElse(0);
                usual = c < 0 ? mean : usual;
                String line = track + " " + (c < 0 ? "none" : Meddler.Card.values()[c]) + ": " + mean + " s, " + falls + " falls";
                table.append(line).append('\n');
                if (!race.isOver() || mean > usual * 1.35f) {
                    problems.add(line);
                }
            }
        }
        System.out.println(table);
        assertTrue(problems.isEmpty(), problems + "\n" + table);
    }

    @Test
    void halfwayAroundThePlayerChoosesUnlessInFront() {
        for (boolean leads : new boolean[]{false, true}) {
            Race race = race("LagoonLoop", 6L, 5, false);
            Kart human = race.karts().get(4);
            race.karts().stream().filter(kart -> kart != human).forEach(kart -> race.addComputer(kart, 0.6f));
            runTo(race, 2.1f);
            race.meddler().play(Meddler.Card.RAIN);
            float half = 0.55f * race.track().length();
            race.karts().forEach(kart -> race.moveTo(kart, 0.3f * race.track().length(), 0f));
            for (Kart kart : race.karts()) {
                race.moveTo(kart, half + (kart == human ? leads ? 60f : 0f : -5f * kart.index - 5f), 0f);
            }
            race.moveTo(race.karts().get(0), half + 30f, 0f);
            runTo(race, race.clock() + 2.4f);
            assertEquals(!leads, race.meddler().chooser() == human);
            assertNotNull(race.meddler().chooser());
        }
    }

    @Test
    void everyLapBringsNewCardsTwice() {
        Race race = race("LagoonLoop", 6L, 8, true);
        int dealt = 0;
        int played = 0;
        Meddler.Card before = null;
        while (!race.isOver() && race.clock() < 400f) {
            race.step();
            for (RaceEvent event : race.events()) {
                if (event.type == RaceEvent.Type.CARDS_DEALT) {
                    dealt++;
                    assertFalse(race.meddler().hand().contains(before), "Never the same twice in a row");
                } else if (event.type == RaceEvent.Type.CARD_PLAYED) {
                    played++;
                    before = race.meddler().active();
                }
            }
            race.clearEvents();
        }
        assertEquals(2 * race.track().definition().laps, dealt);
        assertEquals(dealt, played);
    }
}
