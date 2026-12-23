package org.jmonkeyengine.games.jaime.worlds.monastery;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Plays the grey test level of the monastery, one idea at a time. */
class MonasteryTestLevelTest {

    private static final String BELLS = """
            wait .3; rise 0 5; paint 0 6 16; paint 8 6.5 24; paint 0 7 36; paint -9 7.5 26; paint 0 5 14; paint 1 3 5; furl; land;
            go 4 0; wait 3.6
            """;
    private static final String BAMBOO = """
            wait .3; rise 11.6 47; paint 11.7 2.6 56; paint 11.7 2.2 62; paint 11.7 3.6 72; paint 11.8 5 79; paint 18 8 84;
            paint 24 7 74; paint 20 5 58; paint 12 3 47; paint 6 1.5 48; furl; land; wear ACORN_COPTER; press; go 10 53;
            go 10 58; catch 10 61; surf 10 4 81 3; go 8.4 83; wait 3.6
            """;
    private static final String FERRY = """
            wait .3; rise -4 95; paint -4 3 106; paint -4 2 112; paint -4 3 124; paint -4 2 138; paint -4 1 150; furl; land; wait 5;
            go 0 149; wait 3.6
            """;
    private static final String SLEEPER = """
            wait .3; rise -4 155; paint 4 5 174; whirl -4 186 11 6 2; wait 2; paint -4 2 186; furl; land; go -4 186; wait 3.6
            """;
    private static final String STORM = """
            wait .3; rise -4 217; paint -16 7 224; paint -24 7 234; paint -22 7 244; paint -14 7 254; paint -4 7 257;
            paint 8 7 252; paint 14 7 240; paint 14 6 230; paint 4 4 222; paint -4 2 219; furl; land; wait 7; go -4 221; wait 3.6
            """;
    private static final String GATE = """
            wait .3; rise -4 274; paint -12 4 282; paint -10 1.6 276; paint -4 .8 286; paint -4 .8 296; furl; land; wait 2;
            go -4 296; go -4 307; wait 3.6
            """;
    private static final String CLOUD = "wait .3; rise -84 108; seek 1; seek 2; paint -84 12 122; seek 3; wait 1";

    private final HeadlessRun run = new HeadlessRun("monastery-test");
    private final PlayerBody player = run.getSession().getPlayer();

    private void lantern(String id, float x, float y, float z, String plan) {
        player.place(new Vector3f(x, y, z), 0);
        assertTrue(run.play(plan, 120), () -> "stuck at " + player.getPosition() + " " + player.getMove());
        assertTrue(run.getSession().getLanterns().contains(id), () -> "no lantern, at " + player.getPosition());
    }

    @Test
    void oneStrokeRingsAllBells() {
        lantern("bells", 0, 0, -5, BELLS);
    }

    @Test
    void theWindCarriesHimThroughTheBamboo() {
        lantern("bamboo", 11.6f, 0, 43.5f, BAMBOO);
    }

    @Test
    void theBoatFollowsTheWind() {
        lantern("ferry", -4, 0, 92, FERRY);
    }

    @Test
    void aWhirlLiftsTheIsland() {
        lantern("sleeper", -4, 0, 150, SLEEPER);
    }

    @Test
    void theStormGoesAroundTheGarden() {
        lantern("storm", -4, 0, 214, STORM);
    }

    @Test
    void theGoatBreaksTheGateWithTheWind() {
        lantern("gate", -4, 0, 272, GATE);
    }

    @Test
    void theCloudIsBehindHim() {
        player.place(new Vector3f(-84, 0, 103), 0);
        assertTrue(run.play(CLOUD, 120), () -> "stuck at " + player.getPosition() + " " + player.getMove());
        assertTrue(run.getSession().getQuests().isComplete("cloud"));
    }

    @Test
    void kitesFollowTheWindIntoEachOther() {
        player.place(new Vector3f(-4, 0, 272), 0);
        run.play("wait .3; rise -4 274; paint -12 8 280; paint -9 8 286; paint 5 8 289; paint 8 8 280; paint -2 10 276; furl; land; wait 4", 40);
        assertTrue(run.getSession().getQuests().isComplete("kites"));
    }

    @Test
    void theWindEndsAfterAWhile() {
        run.play("wait .3; rise 0 5; paint 0 5 20; paint 5 4 26; paint 4 3 5; furl; land; go 0 0; wait 1", 30);
        MonasteryRules rules = (MonasteryRules) run.getSession().getRules();
        assertFalse(rules.getWind().getStrokes().isEmpty());
        run.play("wait 27", 40);
        assertTrue(rules.getWind().getStrokes().isEmpty());
    }

    /** A fourth ribbon ends the oldest one as a whole, also when that one carries him: he falls, and nothing breaks. */
    @Test
    void theRibbonThatCarriesHimEndsAtOnce() {
        run.play("wait .3; rise 0 5; paint 0 6 16; paint 8 6.5 24; paint 0 7 36; paint -9 7.5 26; paint 0 5 14; fold; wait .5", 30);
        Wind wind = ((MonasteryRules) run.getSession().getRules()).getWind();
        Stroke stroke = wind.getRiding();
        assertNotNull(stroke, () -> "at " + player.getPosition() + " " + player.getMove());
        stroke.hurry(wind.getNow());
        boolean rode = true;
        for (int i = 0; i < 60 && wind.getStrokes().contains(stroke); i++) {
            rode = wind.getRiding() == stroke;
            run.play("wait .1", 1);
        }
        assertTrue(rode, "he had left it before it ended");
        assertFalse(wind.getStrokes().contains(stroke));
        assertNotSame(stroke, wind.getRiding());
        run.play("wait .5", 1);
        assertNotEquals(Move.WIND, player.getMove());
    }

    @Test
    void theBambooIsTooNarrowForHimself() {
        player.place(new Vector3f(10, 0, 52), 0);
        run.play("go 10 60", 5);
        assertFalse(player.getPosition().z > 56, "at " + player.getPosition());
    }
}
