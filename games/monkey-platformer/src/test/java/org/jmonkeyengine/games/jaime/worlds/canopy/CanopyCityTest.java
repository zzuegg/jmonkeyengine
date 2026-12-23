package org.jmonkeyengine.games.jaime.worlds.canopy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.TestIsland;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Solves every place of Canopy City the way a player would. */
class CanopyCityTest {

    static final String SHELF = "at 23.6 3 -17.5; go 23.6 -15.32; push 29 -15.32; go 26 -18; go 31.2 -17.3; shrink; near 28.7 -16.8; leap 28.6 -15.75; "
            + "leap 28.6 -15.05; leap 28.4 -14.45; near 28 -14.45; near 28 -13.4; near 28.9 -12.4; wait 1";
    static final String ANTS = "at 3 0 -9; shrink; near -.7 -8.2; wait .3; board; carried -.42 -4.1; over; carried -.42 .9; carried 3 1.42; near 3.6 1.1; wait 1";
    static final String KNIGHT = "at -27 1 -10; go -27 -11.4; shrink; near -27 -13; knight -27 -21 3; near -27 -21.5; wait 1";
    static final String LID = "at -25.2 2 13; shrink; tiny -26.8 13; tiny -30 14; bait; near -29.2 14.4; wait 1.5; tiny -30 14; wait 1";
    static final String BUMP = "at -25.2 2 13; shrink; tiny -26.8 13; tiny -28.6 15.6; bait; grow; wait 1.5";
    static final String DEW = "at 4 4 27.4; shrink; near -.4 29.4; bounce -.4 30.55 -1.1 31.9; near -1.3 32.15; carry; stroll -.45 32.3; stroll .6 32.9; stroll 1.9 33.9; "
            + "stroll 3.1 35.7; stroll 4.6 36.3; stroll 6.2 36.4; stroll 7.4 35.7; stroll 8.1 35.05; wait 1; near 7.4 33.8; wait 1";
    // yellow for two pots, blue on top of it makes green for two more, and a second visit to the blue flower is for the last
    static final String GARDEN = "at 27.6 6.04 10; shrink; bees 27.6 10; near 25.6 14.8; wait .6; near 26.8 17.4; near 28.9 18.1; near 29.4 15.9; near 31.9 13.6; "
            + "near 33.2 13.7; bounce 34.2 13.3 35.2 12.3; wait 1.2; near 35.6 15.0; near 35.2 17.6; wait .5; near 35.4 15.0; near 33 11.8; near 29.4 10.8; wait .8; near 30.4 10.4; "
            + "near 33 11.8; near 33.2 13; bounce 34.2 13.3 35.2 12.3; wait 1.2; near 35.4 15.0; near 33.6 15.6; near 32.2 17.2; wait 1; near 33.4 15.2; near 33.2 11.5; near 31.3 9.4; wait 1";
    static final String CHIMNEY = "at 0 12 5; wear TAIL_HOOK; go 0 0; hoist 24; swing 0 -1.75; go 0 -1.75; wait 1";

    static final String CROWN = "at -3.4 12 -4.7; vine -4.38 -6.02 22.9; jump -3 -4.1; go -3 -4.1";

    private static final boolean TRACE = System.getenv("TRACE") != null;
    private CanopyRules rules;
    private Session session;

    @BeforeEach
    void setUp() {
        rules = new CanopyRules();
        session = TestIsland.session(TestIsland.level("CanopyCity"), rules);
        session.getScene().updateGeometricState();
    }

    private void play(String plan) {
        Script script = new Script(plan);
        int steps = 0;
        while (!script.isDone()) {
            assertTrue(steps++ < 60 * 150, "the script never ends");
            session.update(Session.STEP + 1e-6f, in -> script.play(session, in), 0);
            if (TRACE && steps % 12 == 0) {
                System.out.printf("%.1f %s %s size %.1f health %d%n", steps / 60f, session.getPlayer().getMove(),
                        session.getPlayer().getPosition(), session.getPlayer().getSize(), session.getPlayer().getHealth());
            }
        }
    }

    private void assertFound(String lantern) {
        assertTrue(session.getLanterns().contains(lantern), () -> "found " + session.getLanterns() + ", he is at "
                + session.getPlayer().getPosition());
    }

    @Test
    void theBooksLeadBehindTheShelf() {
        play(SHELF);
        assertFound("shelf");
    }

    @Test
    void theAntsCarryHimThroughTheTree() {
        play(ANTS);
        assertFound("ants");
    }

    @Test
    void nobodyFliesOverTheHoney() {
        play("at 3 0 -9; shrink; tiny 0 -7; hover 0 .5; hover 3.6 1; wait 2");
        assertFalse(session.getLanterns().contains("ants"));
    }

    @Test
    void theKnightThrowsHimUp() {
        play(KNIGHT);
        assertFound("armour");
    }

    @Test
    void theOwlOpensTheLid() {
        play(LID);
        assertFound("lid");
        assertEquals(4, session.getPlayer().getHealth());
    }

    @Test
    void theOwlBumpsIntoHim() {
        play(BUMP);
        assertTrue(session.getQuests().isComplete("owl"));
    }

    @Test
    void aSteadyHandBringsTheDewToTheFlower() {
        play(DEW);
        assertFound("flower");
    }

    @Test
    void whoRunsSpillsTheDew() {
        play("at 4 4 27.4; shrink; near -.4 29.4; bounce -.4 30.55 -1.1 31.9; near -1.3 32.15; carry; near -.45 32.3; near .6 32.9; near 1.9 33.9; near 3.1 35.7");
        assertFalse(rules.getDrops().get(0).isCarried());
    }

    @Test
    void theBeesPaintTheGarden() {
        play(GARDEN);
        assertFound("garden");
        assertEquals(4, session.getPlayer().getHealth());
    }

    @Test
    void theChimneyNeedsTheTailHook() {
        play(CHIMNEY);
        assertFound("chimney");
    }

    @Test
    void aVineLeadsToTheCrown() {
        play(CROWN);
        assertTrue(session.getPlayer().isGrounded() && session.getPlayer().getPosition().y > 23.9f, () -> "He is at " + session.getPlayer().getPosition());
    }
}
