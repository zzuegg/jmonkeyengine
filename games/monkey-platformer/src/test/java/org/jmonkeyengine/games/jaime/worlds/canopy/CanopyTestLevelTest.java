package org.jmonkeyengine.games.jaime.worlds.canopy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Solves the places of the grey test level the way a player would, and checks that one size alone is not enough. */
class CanopyTestLevelTest {

    static final String SHELF = "go 7.4 9; go 7.4 11.18; push 13 11.18; go 15 10; go 15 9; shrink; near 12.6 10.3; leap 12.6 10.8; "
            + "leap 12.6 11.45; leap 12.1 11.5; near 12 12.5; tiny 15 13.5; wait 1";
    static final String KNIGHT = "go 12 -3; shrink; near 12 -5.6; knight 12 -10.2 2; near 12 -10.4; wait 1";
    static final String ANTS = "go -9.4 4; shrink; near -12.4 5.2; board; ride 10.3; over; ride 18; near -12 18.4; wait 1";
    static final String LID = "go -9.2 -15; shrink; tiny -10.8 -15; tiny -14 -14; bait; near -13.2 -13.6; wait 1.5; tiny -14 -14; wait 1";
    static final String OWL = "go -9.2 -15; shrink; tiny -10.8 -15; tiny -12.6 -12.4; bait; grow; wait 1.5; go -10 -10; wait 1";

    private static final Session.Messages QUIET = new Session.Messages() {
        @Override
        public void lantern(String title) {
        }

        @Override
        public void hint(String text) {
        }
    };

    private static final boolean TRACE = System.getenv("TRACE") != null;
    private static AssetManager assets;
    private CanopyRules rules;
    private Session session;

    @BeforeAll
    static void loadAssets() {
        assets = JmeSystem.newAssetManager(CanopyTestLevelTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
    }

    @BeforeEach
    void setUp() {
        rules = new CanopyRules();
        session = new Session(assets, new Level(new LevelLoader(assets).load("Levels/CanopyTest/CanopyTest.gltf").getScene()),
                rules, new Camera(640, 360), new Sounds(assets, true), QUIET);
        session.getScene().updateGeometricState();
    }

    private Script play(String plan) {
        Script script = new Script(plan);
        int steps = 0;
        while (!script.isDone()) {
            assertTrue(steps++ < 60 * 120, "the script never ends");
            session.update(Session.STEP + 1e-6f, in -> script.play(session, in), 0);
            if (TRACE && steps % 12 == 0) {
                System.out.printf("%.1f %s %s size %.1f health %d%n", steps / 60f, session.getPlayer().getMove(),
                        session.getPlayer().getPosition(), session.getPlayer().getSize(), session.getPlayer().getHealth());
            }
        }
        return script;
    }

    private void assertFound(String lantern) {
        assertTrue(session.getLanterns().contains(lantern), () -> "found " + session.getLanterns() + ", he is at "
                + session.getPlayer().getPosition());
    }

    @Test
    void theBooksAreHisStairs() {
        play(SHELF);
        assertFound("shelf");
    }

    @Test
    void withoutTheBooksTheShelfIsTooHigh() {
        play("go 15 9; shrink; tiny 12.6 10.8; flip 12.1 11.5; tiny 12.6 10.8; hover 12.1 11.5; wait .5");
        assertTrue(session.getPlayer().getPosition().y < .1f, () -> "at " + session.getPlayer().getPosition());
    }

    @Test
    void heShrinksOnlyBetweenTheMushrooms() {
        play("go 0 3; wear ACORN_COPTER; press; wait .2");
        assertEquals(1, session.getPlayer().getSize());
        play("go -9.4 4; use; wait .2");
        assertEquals(CanopyRules.TINY, session.getPlayer().getSize());
        play("go -9.4 -4; grow; wait .2");
        assertEquals(1, session.getPlayer().getSize());
    }

    @Test
    void aSoldierOnItsBackThrowsHimUp() {
        play(KNIGHT);
        assertFound("armour");
    }

    @Test
    void theAntsCarryHimOverTheHoney() {
        play(ANTS);
        assertFound("ants");
    }

    @Test
    void theHoneyIsTooWideToFlyOver() {
        play("go -9.4 4; shrink; tiny -12 5; hover -12 17.5; wait 2");
        assertFalse(session.getLanterns().contains("ants"));
        assertTrue(session.getPlayer().getPosition().z < 9, () -> "back at " + session.getPlayer().getPosition());
        assertTrue(session.getPlayer().isTiny());
    }

    /** Presses the jump button all the time, also while he sticks and before he lands. */
    @Test
    void nobodyJumpsOutOfTheHoney() {
        play("go -9.4 4; shrink; tiny -12 5.4");
        rules.getTrails().forEach(AntTrail::makeGhosts);
        int[] steps = {0};
        for (int i = 0; i < 60 * 25; i++) {
            session.update(Session.STEP + 1e-6f, in -> {
                Script.steer(session, in, -12, 18, 1);
                in.jump = steps[0]++ % 4 == 0;
                in.jumpHeld = true;
            }, 0);
            assertTrue(session.getPlayer().getPosition().z < 13, "crossed the honey without the ants");
        }
    }

    @Test
    void theOwlOpensTheLid() {
        play("go -14 -14; pound; pound; go -9 -11");
        assertFalse(rules.getLids().get(0).isBroken(), "only the owl can do it");
        play(LID);
        assertFound("lid");
        assertEquals(4, session.getPlayer().getHealth());
    }

    @Test
    void theOwlBumpsIntoAMonkey() {
        play(OWL);
        assertFound("owl");
    }

    @Test
    void theOwlCatchesWhoStaysSmallAndStill() {
        play("go -9.2 -15; shrink; tiny -10.8 -15; tiny -12.6 -12.4; wait 3");
        assertEquals(3, session.getPlayer().getHealth());
    }

    @Test
    void theOwlSeesNobodyUnderALeaf() {
        play("go -9.2 -15; shrink; tiny -10.8 -15; wait 5");
        assertEquals(4, session.getPlayer().getHealth());
    }
}
