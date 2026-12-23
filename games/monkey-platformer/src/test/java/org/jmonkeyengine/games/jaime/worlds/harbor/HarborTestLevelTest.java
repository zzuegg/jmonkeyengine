package org.jmonkeyengine.games.jaime.worlds.harbor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Plays the grey test level from its start to the lighthouse, and checks that light and fog matter. */
class HarborTestLevelTest {

    private static final String FIRST_PIER = "wait .3; go 2.2 -.1; wait .2; use; wait .3; go 0 3; go 0 21; go 1.6 22; wait .1; use; wait .8";
    private static final String FOG_STONES = "go -1.2 26; go -1.2 29.4; hop -1 32.8; go -1 32.8; hop 1 36.3; go 1 36.3; wait .5; hop -1 39.8; go -1 39.8; wait .5; jump -1.2 45; go -2 45";
    private static final String LIGHTHOUSE = """
            go 1.6 47; wait .1; use; wait .3; go -1 50; go -1 70; go 0 71; jump 0 73; jump 0 74.8; use; wait 2
            """;

    private final HeadlessRun run = new HeadlessRun("harbor-test");
    private final PlayerBody player = run.getSession().getPlayer();
    private final HarborRules rules = (HarborRules) run.getSession().getRules();

    private void at(float x, float y, float z) {
        player.place(new Vector3f(x, y, z), 0);
    }

    @Test
    void theLighthouseCanBeLit() {
        for (String plan : new String[] {FIRST_PIER, FOG_STONES, LIGHTHOUSE}) {
            assertTrue(run.play(plan, 40), () -> "stuck at " + player.getPosition());
        }
        assertTrue(player.getPosition().z > 72, () -> "at " + player.getPosition());
        assertFalse(rules.isCarrying());
        assertTrue(rules.getField().isLit(20, 58), "the whole town is lit");
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
    }

    @Test
    void thePierSleepsWithoutALantern() {
        run.play("wait .3; go 0 3; go 0 16", 6);
        assertTrue(player.getPosition().z < 17, () -> "crossed to " + player.getPosition());
    }

    @Test
    void stonesOfFogMeltUnderTheLantern() {
        run.play(FIRST_PIER, 40);
        run.play("use; go -1.2 26; go -1.2 29.4; hop -1 32.8; go -1.2 34; hop 1 36.3", 14);
        assertTrue(player.getPosition().z < 35, () -> "crossed to " + player.getPosition());
        assertFalse(rules.isCarrying(), "the lantern went home when he fell");
        assertTrue(rules.getField().isLit(3, 22));
    }

    @Test
    void hushlingsMakeSleepyButFearLight() {
        run.play("wait .1", 1);
        at(-3, .1f, 54.5f);
        run.play("wait 1", 2);
        assertTrue(rules.getSleepiness() > .8f, "the fog makes sleepy");
        at(3, .1f, 45);
        run.play("wait 5", 6);
        assertEquals(0, rules.getSleepiness(), "light wakes him up");
        at(1, .2f, 36.3f);
        run.play("wait 3.5", 4);
        assertTrue(rules.getSleepiness() > 5.5f, "somebody yawned at him");
    }

    @Test
    void whoSleepsInTheFogWakesUpBesideHisLantern() {
        run.play("wait .1", 1);
        run.play(FIRST_PIER, 40);
        at(4, .1f, 54.5f);
        run.play("wait 9; wait 5.5", 15);
        assertTrue(player.getPosition().distance(new Vector3f(3, 0, 22)) < 3, () -> "at " + player.getPosition());
        assertTrue(rules.getField().isLit(player.getPosition()));
    }

    private Wickmoth moth() {
        return run.getSession().getEntities().stream().filter(Wickmoth.class::isInstance).map(Wickmoth.class::cast).findFirst().orElseThrow();
    }

    @Test
    void mothCoversALanternUntilItIsHit() {
        run.play("wait 6", 7);
        assertTrue(moth().isSitting());
        assertFalse(rules.getField().isLit(-55, 11), "the lantern is dimmed");
        at(-54, .1f, 5.5f);
        run.play("wait .3; hit; wait 1.5", 4);
        assertFalse(moth().isSitting());
        assertTrue(rules.getField().isLit(-55, 11), "the lantern shines again");
    }

    @Test
    void mistRayCarriesHimOverTheGap() {
        run.play("wait .1", 1);
        at(-55, .5f, 17);
        run.play("wait 4", 5);
        assertTrue(player.isGrounded());
        assertTrue(player.getPosition().z > 27, () -> "at " + player.getPosition());
    }

    @Test
    void greatLanternsStayWhereTheyWereLeft() {
        run.play("wait .3", 1);
        at(-57, .1f, 2);
        run.play("wait .2; use; wait .3", 2);
        assertTrue(rules.isCarrying(), "one lantern is always waiting");
        run.play("go -53.2 2; use; wait .5", 4);
        assertFalse(rules.isCarrying());
        assertEquals("corner", run.getSession().getProgress().getNotes().get("lantern0"));
        for (int i = 0; i < 2; i++) {
            run.getSession().getGame().getWorld("MangoCove").getLanterns().add("test " + i);
        }
        run.play("wait .3", 1);
        assertTrue(rules.getField().isLit(-58, 3), "the next one is on the rack");
    }
}
