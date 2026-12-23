package org.jmonkeyengine.games.jaime.worlds.circus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The last fight, played with the buttons. */
class BaronTest {

    private final HeadlessRun run = new HeadlessRun("circus-test");
    private final Baron baron = ((CircusRules) run.getSession().getRules()).getBaron();

    @BeforeEach
    void enter() {
        assertTrue(run.play("at -3.5 0 -121; wait .3; go 0 -132; wait .3", 10));
        assertTrue(baron.isFighting());
    }

    @Test
    void allThreeTricksCanBeSeenThrough() {
        assertTrue(run.play("trick 1; trick 2; trick 3; wait 2", 260), () -> "stopped in round " + baron.getRound() + " with " + baron.getAct());
        assertEquals(Baron.Act.BEATEN, baron.getAct());
        assertTrue(run.getSession().getQuests().isComplete(Baron.GROUP));
        assertTrue(run.getSession().getPlayer().getPosition().distance(baron.getHome()) < baron.getRadius(), "he is not back in the ring");
    }

    @Test
    void theWrongHatThrowsHimBack() {
        while (baron.getAct() != Baron.Act.GUESS) {
            run.play("wait .1", 1);
        }
        Hat wrong = baron.getHats().stream().filter(h -> h.getId().startsWith("row") && h.getMiddle().distance(baron.getHiding()) > 1).findFirst().orElseThrow();
        run.play("go " + (wrong.getMiddle().x) + " " + (wrong.getMiddle().z + 2.2f) + "; hit", 6);
        assertNotEquals(Baron.Act.DIZZY, baron.getAct());
        assertEquals(0, baron.getHits());
        assertTrue(run.play("trick 1", 90), "the trick does not start again");
    }

    @Test
    void aRoundThatIsWonStaysWon() {
        assertTrue(run.play("trick 1", 90));
        for (int i = 0; i < 4; i++) {
            run.getSession().getPlayer().hurt(baron.getHome());
            run.play("wait 2", 3);
        }
        run.play("wait 4", 5);
        assertFalse(baron.isFighting());
        assertEquals(2, baron.getRound());
        assertTrue(run.play("at 0 0 -128; wait .3; trick 2", 120));
    }
}
