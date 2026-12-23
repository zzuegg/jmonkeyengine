package org.jmonkeyengine.games.jaime.worlds.circus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Falls through hats, and expects to fly as far on the other side as he fell deep. */
class HatTest {

    private final HeadlessRun run = new HeadlessRun("circus-test");
    private final PlayerBody jaime = run.getSession().getPlayer();

    private float flight(String plan) {
        assertTrue(run.play(plan, 20), plan);
        assertTrue(jaime.isGrounded(), () -> "he fell down at " + jaime.getPosition());
        return jaime.getPosition().z;
    }

    @Test
    void aDeepFallIsALongFlight() {
        float near = -9 - flight("go 0 -3; go 0 -8; wait 2");
        float far = -31 - flight("go 0 -25; go 0 -30; wait 2.5");
        assertTrue(near > 12, "only " + near);
        assertTrue(far > near * 1.6f, near + " and " + far);
    }

    @Test
    void anEndlessFallShootsHimOut() {
        flight("at 0 0 -60; go 0 -64; go 0 -69; wait 3");
        assertTrue(jaime.getPosition().z < -84, () -> "only to " + jaime.getPosition());
    }

    @Test
    void aWhipTurnsAHat() {
        Hat hat = ((CircusRules) run.getSession().getRules()).getHat("h");
        assertEquals(1, hat.getDirection().y, .01f);
        assertTrue(run.play("at 4 0 -95.5; wait .3; go 5 -96; hit; wait .5", 5));
        assertEquals(.707f, hat.getDirection().y, .01f);
        flight("at 0 0 -100; go 0 -105; wait 2; go 0 -115");
        assertTrue(run.getSession().getPlayer().getPosition().z < -112);
    }
}
