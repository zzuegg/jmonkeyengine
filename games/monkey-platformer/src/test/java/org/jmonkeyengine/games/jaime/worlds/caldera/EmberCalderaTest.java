package org.jmonkeyengine.games.jaime.worlds.caldera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.WindChime;
import org.jmonkeyengine.games.jaime.world.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Plays Ember Caldera by script: every lantern and every chime can be reached, and the rules of the volcano matter. */
class EmberCalderaTest {

    private static final String SHAFT = """
            at -3 12.2 15.3; wait .2; go 0 14.8; go 0 7; go 0 4.6; drum; go -.6 0; beat 4.7; jump 2.3 0; beat 2.7; jump 0 -2.3;
            beat 4.7; jump -2.3 0; beat 2.7; jump 0 2.3; beat 4.7; jump 2.3 0; beat 2.7; jump 0 -2.3; beat 4.7; jump -2.3 0;
            beat 2.7; jump 0 2.3; beat 4.7; jump 2.3 0; beat 2.7; jump 0 -2.3; beat 4.6; jump 0 -6.5; go 0 -7.4; wait .2
            """;
    private static final String FIRE = """
            at -55 2.2 5; wait .3; wear STRIPE_RUSH; dash -63.5 20 11.4; dash -60.5 38.5 99; go -59.5 41; wait .2
            """;
    private static final Map<String, String> LANTERNS = Map.of(
            "organ", """
                    at 48 2.2 4; wait .2; go 50 4.7; drum; go 53.7 4.7; beat 1.5; beat 2.1; jump 58 4.7; go 64 4; go 66 -5; wait .2
                    """,
            "melody", """
                    at 31 2.2 -55; wait .2; go 27 -54; go 23 -54; wait .4; pound; wait .3; pound; go 23 -62; wait .4; pound; wait .5;
                    go 23 -60; go 18.4 -60; beat 4.1; leap 14 -60 1.05; over 8.4 -60 2.05; over 2.8 -60 3.05;
                    over -2.8 -60 4.05; over -11 -60 2; go -14 -65; wait .2
                    """,
            "shaft", SHAFT,
            "rings", "at 3 30.5 -7.5; wait .3; go 6.6 -4; rings rings; flyto -29.5 13 11; go -29.5 11; wait .2",
            "golem", """
                    at -46 2.2 0; wait .2; drum; go -50 0; wait 6; go -50.5 2; wait 3; go -61 9; wait 9; wait 5; go -70 6;
                    go -74.5 0; wait .2
                    """,
            "cart", "at -32 13.8 -32; wait .2; go -29.4 -29.4; hop -27.6 -27.6; song 8; song 20; song 32; wait 1; go -33.5 23; wait .2",
            "fire", FIRE);
    private static final Map<Integer, String> CHIMES = Map.of(
            1, "at 0 2.2 65; herd; wait 3; go 9.8 66",
            2, "at 9.3 6.8 -17; wait .5; jump 6.5 -15.5; go 6.5 -15.5",
            3, """
                    at 64.6 10.6 8.2; wait .2; beat 4.9; go 66.4 8.2; beat 2.1; jump 70 6; beat 3.55; hop 73.4 3.4; go 73.4 3.6;
                    beat 4.1; jump 77.4 .6; go 77.5 .6
                    """,
            4, "at -71 2.2 -5; wait .3; go -71 -3; flip -71 -7.5; go -71 -7.5",
            5, "at -7 3 -20.8; wait .3; beat 2.95; jump -9 -27; jump -11 -32; go -11 -32");

    private final HeadlessRun run = new HeadlessRun("EmberCaldera");

    @ParameterizedTest
    @ValueSource(strings = {"organ", "melody", "shaft", "rings", "golem", "cart", "fire"})
    void lanternCanBeReached(String id) {
        run.play(LANTERNS.get(id), 90);
        assertEquals(Set.of(id), run.getSession().getLanterns(), () -> "at " + run.getSession().getPlayer().getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void chimeCanBeReached(int note) {
        run.play(CHIMES.get(note), 60);
        assertEquals(1, run.getSession().getQuests().getDone(WindChime.GROUP), () -> "at " + run.getSession().getPlayer().getPosition());
    }

    @Test
    void aLanternAppearsForAHundredMangoes() {
        run.play("at 0 1.8 92; go -5 93; wait .2", 10);
        assertEquals(Set.of(), run.getSession().getLanterns());
        for (int i = 0; i < 100; i++) {
            run.getSession().addMango(run.getSession().getPlayer().getPosition());
        }
        run.play("at 0 1.8 92; wait 1; go -5 93; wait .2", 10);
        assertEquals(Set.of("mangoes"), run.getSession().getLanterns());
    }

    @Test
    void aLanternAppearsForAllChimes() {
        run.play("at 0 1.8 92; go 5 93; wait .2", 10);
        assertEquals(Set.of(), run.getSession().getLanterns());
        for (int note = 1; note <= CHIMES.size(); note++) {
            run.play(CHIMES.get(note), 60);
            assertEquals(note, run.getSession().getQuests().getDone(WindChime.GROUP));
        }
        run.play("at 0 1.8 92; wait 1; go 5 93; wait .2", 10);
        assertEquals(Set.of("chimes"), run.getSession().getLanterns());
    }

    @Test
    void theWayFromTheSpawnLeadsToTheCone() {
        assertTrue(run.play("""
                wait .3; go 0 84; go 0 82.8; beat 2.95; jump 0 75; jump 0 70; go 0 62; go 0 60.8; beat 2.95; jump 0 52; hop 0 50;
                wait .3; go 0 47.2; beat 2.95; jump 0 39; go 0 36; go 0 32; beat 2.95; jump 0 24; go 0 21.5
                """, 60), () -> "stuck at " + run.getSession().getPlayer().getPosition());
        assertEquals(4, run.getSession().getPlayer().getHealth());
    }

    @Test
    void everythingIsThere() {
        Map<String, Long> kinds = run.getSession().getLevel().getMarkers().stream()
                .collect(Collectors.groupingBy(Level.Marker::kind, Collectors.counting()));
        assertEquals(LANTERNS.size() + 2, kinds.get("lantern"));
        assertEquals(CHIMES.size(), kinds.get("chime"));
        assertTrue(run.getSession().getLevel().getMarkers().stream().filter(m -> m.kind().equals("lantern"))
                .noneMatch(m -> m.text("name", "").isEmpty()), "a lantern without a name");
        assertTrue(kinds.get("mango") >= 100, "only " + kinds.get("mango") + " mangoes");
    }

    @Test
    void aCalmHeartIsTooSlowForTheShaft() {
        run.play(SHAFT.replace("drum;", ""), 40);
        assertFalse(run.getSession().getLanterns().contains("shaft"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LANTERN_WINGS", "ACORN_COPTER", "NOSE_BALLOON"})
    void onlyStripesPassTheWallOfFire(String other) {
        String way = switch (other) {
            case "LANTERN_WINGS" -> "jump -60 10.5; jump -60 11.6; hold -60.4 34 3; hold -60.4 36 3";
            case "ACORN_COPTER" -> "press; hover -60.4 20; hover -60.4 36";
            default -> "hop -60.4 13; hold -60.4 24 3; hold -60.4 36 3";
        };
        run.play("at -60 2.2 6; wait .3; wear " + other + "; " + way + "; go -59.5 41", 40);
        assertFalse(run.getSession().getLanterns().contains("fire"));
    }

    @Test
    void theBarsOpenOnceImpsStandOnAllPlates() {
        run.play("at 9.8 2.2 70; go 9.8 66; wait .5", 8);
        assertEquals(0, run.getSession().getQuests().getDone(WindChime.GROUP), "reached through the bars");
        run.play("go 0 65; herd", 60);
        assertTrue(run.getSession().getQuests().isComplete("dance"));
        run.play("wait 3", 4);
        assertTrue(run.play("go 9.8 66", 8), "the bars are still shut");
    }

    @Test
    void theCartCarriesHimWithoutNewFalls() {
        board();
        for (int i = 0; i < 1000; i++) {
            float before = run.getSession().getPlayer().getMoveTime();
            run.play("song 99", Session.STEP);
            assertTrue(run.getSession().getPlayer().getMoveTime() > before, "lands again in step " + i);
        }
    }

    @Test
    void theCartLetsGoOfWhoeverReturnsToTheCheckpoint() {
        board();
        run.getSession().returnToCheckpoint();
        Vector3f back = run.getSession().getPlayer().getPosition().clone();
        run.play("wait 1", 2);
        assertTrue(run.getSession().getPlayer().getPosition().distance(back) < 1, () -> "at " + run.getSession().getPlayer().getPosition());
    }

    @Test
    void theCartIsNoSafePlace() {
        board();
        run.play("song 16", 20);
        Vector3f safe = ((CalderaRules) run.getSession().getRules()).getSafePlace();
        assertTrue(safe.distance(new Vector3f(-30, 13.6f, -30)) < 5, () -> "safe at " + safe);
        assertTrue(run.getSession().getPlayer().getPosition().distance(safe) > 10);
    }

    /** Gets into the mine cart and rolls for a while. */
    private void board() {
        assertTrue(run.play("at -32 13.8 -32; wait .2; go -29.4 -29.4; hop -27.6 -27.6; song 4", 20));
    }

    @Test
    void aCalmGolemBreaksNothing() {
        run.play("at -46 2.2 0; wait .2; go -50 0; wait 8", 12);
        assertEquals(0, run.getSession().getQuests().getDone("golem"));
    }

    @Test
    void anImpComesBackForItsRiddle() {
        run.play("at 0 2.2 65; chase Imp", 4);
        run.play("go 0 90; wait 8", 14);
        assertEquals(3, ((CalderaRules) run.getSession().getRules()).getImps().stream()
                .filter(i -> !i.isAway() && i.getPlace().z > 58).count());
    }
}
