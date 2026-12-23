package org.jmonkeyengine.games.jaime.worlds.temple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Plays the grey test level of the temple, one idea at a time and then from its start to its end. */
class TempleTestLevelTest {

    private static final String WALL = """
            wait .3; go 0 2.6; hit; wait 1.8; go 1.6 4; go 1.6 5.4; jump 1.6 10; go 1.6 19; strokeuntil 7; leap 0 24;
            go -4 29; wait 3.6
            """;
    private static final String CEILING = """
            go 4.6 29.6; go 5.5 30.2; hit; wait 3; hit; wait 2.4; go 0 31; jump 0 34; dip 0 36; strokeover 0 59.2; leap 0 62;
            go 4.5 65; wait 3.6
            """;
    private static final String KEY = """
            go 3.5 66.4; hit; wait 9; go 3.5 66.4; hit; wait 2.4; go 5 69.3; dip 5 73; strokeover 5.5 77;
            strokeover 5 82.8; leap 5 86; go 0 86; wait 1.8; go 0 91; go 4 91.5; wait 3.6
            """;
    private static final String COLUMN = """
            go 0 96; dip 0 100; strokeover 2 105; leap 2 109; go 2 111.5; wait 4.4; dodge -1 111.2; column; leap 0 116;
            go -4.5 118; wait 3.6
            """;
    private static final String RIDE = """
            go 0 120.4; hit; wait 1.9; go 2 121.5; dip 2 126; strokeover 0 130; hanging; strokeover 0 138; leap 0 141; go 0 141.5; wait 3.6
            """;

    private final HeadlessRun run = new HeadlessRun("temple-test");
    private final PlayerBody player = run.getSession().getPlayer();

    private void lantern(String id, float x, float y, float z, String plan) {
        player.place(new Vector3f(x, y, z), 0);
        assertTrue(run.play(plan, 60), () -> "stuck at " + player.getPosition() + " " + player.getMove());
        assertTrue(run.getSession().getLanterns().contains(id), () -> "no lantern, at " + player.getPosition());
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
    }

    @Test
    void waterOnTheWallLeadsUp() {
        lantern("wall", 0, 0, -5, WALL);
    }

    @Test
    void waterOnTheCeilingLeadsAcross() {
        lantern("ceiling", -4, 8, 29, CEILING);
    }

    @Test
    void theKeyTravelsWithTheWater() {
        lantern("key", 4, 8, 65, KEY);
    }

    @Test
    void theColumnOfTheArcherfishCarriesHimUp() {
        lantern("column", 4, 8, 94, COLUMN);
    }

    @Test
    void theWaterTakesHimAlongWhenItTurns() {
        lantern("ride", -4, 14.6f, 118, RIDE);
    }

    @Test
    void theWallCannotBeClimbedWithoutTheWater() {
        player.place(new Vector3f(0, -1.6f, 19), 0);
        run.play("wait .5; jump 0 23; jump 0 23; jump 0 23", 10);
        assertFalse(player.getPosition().y > 4);
    }

    @Test
    void everyWayOutOfHangingWaterWorks() {
        // down at the lower edge of a wall
        run.play("wait .3; go 0 2.6; hit; wait 1.8; go 1.6 4; go 1.6 5.4; jump 1.6 10; go 1.6 19; strokeuntil 4", 20);
        assertEquals(Move.FLOAT, player.getMove());
        run.play("strokedown", 6);
        assertTrue(player.isGrounded(), "at " + player.getPosition());
        assertTrue(player.getPosition().y < 0);
        // and with a leap away from it
        run.play("go 1.6 19; strokeuntil 5; leap 1.6 15; wait .2", 12);
        assertTrue(player.isGrounded(), "at " + player.getPosition());
        assertTrue(player.getPosition().z < 19.5f);
    }

    @Test
    void aJellyWithoutWaterIsATrampoline() {
        player.place(new Vector3f(4.6f, 8, 29.6f), 0);
        run.play("wait .2; go 5.5 30.2; hit; wait 4; hit; wait 4", 20);  // down to the jellies' bed and away from them again
        Jelly jelly = find(Jelly.class);
        assertTrue(jelly.isDry(), "the jelly went with the water");
        player.place(jelly.getPosition().add(0, 2.5f, 0), 0);
        float top = 0;
        for (int i = 0; i < 20; i++) {
            run.play("wait .05", 1);
            top = Math.max(top, player.getVelocity().y);
        }
        assertTrue(top > 12, "thrown up with " + top + " m/s");
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
    }

    @Test
    void aJellyInWaterHurts() {
        run.play("wait .1", 1);
        player.place(find(Jelly.class).getPosition().add(.5f, -.5f, 0), 0);
        run.play("wait .5", 2);
        assertTrue(player.getHealth() < PlayerBody.MAX_HEALTH);
    }

    private <T> T find(Class<T> kind) {
        return run.getSession().getEntities().stream().filter(kind::isInstance).map(kind::cast).findFirst().orElseThrow();
    }
}
