package org.jmonkeyengine.games.jaime.worlds.pinch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.junit.jupiter.api.Test;

class BigPinchTest {

    private final HeadlessRun run = new HeadlessRun("pinch-test");
    private final BigPinch pinch = ((PinchRules) run.getSession().getRules()).getPinch();

    @Test
    void theFightCanBeWonWithTheButtons() {
        for (int round = 1; round <= BigPinch.ROUNDS; round++) {
            boolean won = run.play("fight " + round, 90);
            System.out.printf("Round %d: %s after %.0f s, health %d%n", round, won, run.getSeconds(), run.getSession().getPlayer().getHealth());
            assertTrue(won, "round " + round + ", " + pinch.getAct() + " at " + pinch.getPosition()
                    + ", Jaime at " + run.getSession().getPlayer().getPosition());
        }
        assertTrue(run.getSession().getQuests().isComplete(BigPinch.GROUP));
        run.play("wait 1; go 0 -11; wait 1", 20);
        assertEquals(1, run.getSession().getLanterns().size());
    }

    /** From the pier to the lantern, with the mask that Pip gives him here. */
    @Test
    void newPlayersCanWinOnTheRealBeach() {
        HeadlessRun beach = new HeadlessRun("BigPinch", new Progress());
        assertTrue(beach.play("go -1.5 38; go -.6 25; go -2.2 23.4; use; wait .5", 30), "the way to Pip");
        for (int round = 1; round <= BigPinch.ROUNDS; round++) {
            assertTrue(beach.play("fight " + round, 120), "round " + round + ", Jaime at " + beach.getSession().getPlayer().getPosition());
        }
        assertTrue(beach.play("wait 1; go 0 10; wait 1", 30));
        assertEquals(1, beach.getSession().getLanterns().size());
    }

    /** Only the sea before the fight, a tango in it, and fewer instruments once his shell is gone. */
    @Test
    void theMusicFollowsTheFight() {
        PinchRules rules = (PinchRules) run.getSession().getRules();
        assertNull(rules.getPlaying());
        run.play("fight 1", 90);
        assertEquals("Sounds/BigPinch.ogg", rules.getPlaying());
        run.play("fight 2; fight 3", 180);
        assertEquals("Sounds/BigPinchBare.ogg", rules.getPlaying());
        run.getSession().returnToCheckpoint();
        run.play("wait .1", 1);
        assertNull(rules.getPlaying());
        run.play("fight 4", 90);
        run.play("wait 1", 2);
        assertEquals("Sounds/MangoCove.ogg", rules.getPlaying());
    }

    @Test
    void hisClawsBlockShellsUntilOneIsStuck() {
        run.play("at 0 .1 -10; wait .5", 5);
        int blocked = 0;
        for (int i = 0; i < 60 * 8; i++) {
            blocked += pinch.getAct() == BigPinch.Act.BOWL ? 1 : 0;
            run.play("hit", 1 / 60f);
        }
        assertTrue(blocked > 0);
        assertEquals(1, pinch.getRound());
    }

    @Test
    void afterSleepingTheRoundStartsAgain() {
        assertTrue(run.play("fight 1", 90));
        while (run.getSession().getPlayer().getHealth() > 0) {
            run.getSession().getPlayer().hurt(new Vector3f());
            run.play("wait .1", 2);
        }
        for (int i = 0; i < 60 && pinch.getAct() != BigPinch.Act.WAIT; i++) {
            run.play("wait .2", 1);
        }
        assertEquals(BigPinch.Act.WAIT, pinch.getAct());
        assertEquals(2, pinch.getRound());
        assertTrue(run.play("fight 2", 90));
    }

    @Test
    void withoutHisShellHeStaysOutOfIt() {
        run.play("fight 1; fight 2; fight 3", 180);
        assertEquals(4, pinch.getRound());
        run.play("wait 3", 5);
        run.getSession().returnToCheckpoint();
        run.play("wait .5", 1);
        assertEquals(BigPinch.Act.WAIT, pinch.getAct());
        assertTrue(pinch.isBare());
        assertTrue(pinch.getShell().distance(pinch.getPosition()) > 4);
        assertTrue(run.play("fight 4", 90));
    }

    @Test
    void nobodyTicklesHimWhoIsBig() {
        run.play("fight 1; fight 2", 180);
        assertEquals(3, pinch.getRound());
        run.getSession().getPlayer().wear(Ability.CHEST_DRUM);
        run.play("go 0 0; hit; hit; hit; hit", 10);
        assertEquals(3, pinch.getRound());
    }

    @Test
    void heWaitsAgainWhenJaimeLeaves() {
        run.play("at 0 .1 -10; wait 2", 5);
        assertNotEquals(BigPinch.Act.WAIT, pinch.getAct());
        run.getSession().returnToCheckpoint();
        run.play("wait .2", 1);
        assertEquals(BigPinch.Act.WAIT, pinch.getAct());
        assertNull(run.getSession().getSight());
    }
}
