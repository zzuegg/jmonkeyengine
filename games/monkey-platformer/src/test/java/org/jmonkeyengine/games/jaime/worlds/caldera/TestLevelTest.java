package org.jmonkeyengine.games.jaime.worlds.caldera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import java.util.Set;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Plays the grey test level from its start to its end, and checks that the rules of the volcano matter. */
class TestLevelTest {

    private static final String CRUST = """
            wait .3; go 0 2.6; beat 2.5; go 0 5.5; jump 0 13; jump 0 18; go 0 18.7; wait .2; beat 2.4; go 0 21.6;
            jump 0 29; hop 0 32; wait .3; go 0 32.7; beat 2.95; jump 0 41; jump 0 45
            """;
    private static final String IMPS_AND_COLUMNS = """
            go 0 43.8; drum; wait .2; go -1 47; hit; chase Imp; chase Imp; chase Imp; go -4.5 51; drum; go -4.5 51.7; beat 1.2;
            beat 2.12; jump -4.5 57; go -7 58.5; wait 3.4
            """;
    private static final String HIGH_LEDGE = """
            go -2 56; go -2 51; go 4.5 50; go 4.5 51.2; drum; go 4.5 51.7; beat 1.5; beat 2.1; jump 4.5 57; go 4.5 62;
            drum; go 6 73; wait .4; pound; wait .3; pound; go -2 73; wait .4; pound; wait .5
            """;
    private static final String GEYSERS = """
            go 0 77.6; wait .3; go 0 77.6; beat 4.1; leap 0 82 1.05; over 0 87.6 2.05; over 0 93.2 3.05;
            over 0 98.8 4.05; over 0 107 2
            """;
    private static final String SONG = """
            go 0 107; go 5 108; wait 3.4; go 0 109.5; go 0 113
            """;
    private static final String SHAFT = """
            drum; go 0.6 116; beat 4.7; jump 2.3 116; beat 2.7; jump 0 118.3; beat 4.7; jump -2.3 116; beat 2.7;
            jump 0 113.7; beat 4.7; jump 2.3 116; beat 2.7; jump 0 118.3; beat 4.7; jump -2.3 116; beat 2.7;
            jump 0 113.7; beat 4.7; jump 2.3 116; beat 2.7; jump 0 118.3; beat 4.6; jump 0 122.5; go 0 123.5;
            wait 3.5
            """;

    private final HeadlessRun run = new HeadlessRun("ember-test");
    private final PlayerBody player = run.getSession().getPlayer();

    @Test
    void everyLanternCanBeReachedWithoutAScratch() {
        for (String plan : new String[] {CRUST, IMPS_AND_COLUMNS, HIGH_LEDGE, GEYSERS, SONG, SHAFT}) {
            assertTrue(run.play(plan, 60), () -> "stuck at " + player.getPosition());
        }
        assertEquals(Set.of("ledge", "melody", "shaft"), run.getSession().getLanterns());
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
    }

    @Test
    void aCalmHeartIsTooSlowForTheShaft() {
        player.place(new Vector3f(0, 16.2f, 113), 0);
        run.play("wait .5; " + SHAFT.replace("drum;", ""), 40);
        assertFalse(run.getSession().getLanterns().contains("shaft"));
    }

    @Test
    void lavaThrowsHimBackToSafeGround() {
        run.play("wait .3; go 0 5; beat 1; over 0 9 1.8; wait 1.5", 9);
        assertEquals(PlayerBody.MAX_HEALTH - 1, player.getHealth());
        assertTrue(player.isGrounded());
        assertTrue(player.getPosition().z < 6.2f, "at " + player.getPosition());
    }
}
