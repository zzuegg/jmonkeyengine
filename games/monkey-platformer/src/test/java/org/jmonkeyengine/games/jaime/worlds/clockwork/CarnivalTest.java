package org.jmonkeyengine.games.jaime.worlds.clockwork;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Solves the puzzles of the grey test level the way a player would, and checks that they can't be solved alone. */
class CarnivalTest {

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
    private CarnivalRules rules;
    private Session session;

    @BeforeAll
    static void loadAssets() {
        assets = JmeSystem.newAssetManager(CarnivalTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
    }

    @BeforeEach
    void setUp() {
        rules = new CarnivalRules();
        session = new Session(assets, new Level(new LevelLoader(assets).load("Levels/ClockworkTest/ClockworkTest.gltf").getScene()),
                rules, new Camera(640, 360), new Sounds(assets, true), QUIET);
        session.getScene().updateGeometricState();
    }

    /** One picture of one step, as the game does it. */
    private void frame(Consumer<InputFrame> source) {
        session.update(Session.STEP + 1e-6f, source, 0);
        session.getScene().updateLogicalState(Session.STEP);
        session.getScene().updateGeometricState();
    }

    /** Plays a script to its end, and a little longer. */
    private void play(String plan) {
        Script script = new Script(plan);
        int steps = 0;
        while (!script.isDone()) {
            assertTrue(steps++ < 60 * 180, "the script never ends");
            frame(in -> script.play(session, 0, in));
            if (TRACE && steps % 12 == 0) {
                System.out.printf("%.1f %s %s%n", steps / 60f, session.getPlayer().getMove(), session.getPlayer().getPosition());
            }
        }
    }

    private void assertFound(String lantern) {
        assertTrue(session.getLanterns().contains(lantern), () -> "found " + session.getLanterns() + ", he is at "
                + session.getPlayer().getPosition() + ", doubles at " + rules.getDoubles().stream().map(d -> d.now().position()).toList());
    }

    private void assertNothingFound() {
        assertTrue(session.getLanterns().isEmpty(), () -> "found " + session.getLanterns());
    }

    @Test
    void aDoubleRepeatsTheLastTwelveSeconds() {
        play("wait .5; go 0 5; go 5 5; go 5 0; wait 11");
        Vector3f[] real = new Vector3f[Tape.LENGTH];
        Script more = new Script("go 0 0; jump 0 6; go -4 6; wait 20");
        for (int i = 0; i < Tape.LENGTH; i++) {
            frame(in -> more.play(session, 0, in));
            real[i] = session.getPlayer().getPosition().clone();
        }
        play("use");
        // winding it up took a few steps
        WindUpDouble d = rules.getDoubles().get(0);
        float worst = 0;
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < Tape.LENGTH; i++) {
                Vector3f p = d.now().position();
                float best = Float.MAX_VALUE;
                for (Vector3f r : real) {
                    best = Math.min(best, r.distance(p));
                }
                worst = Math.max(worst, best);
                frame(in -> in.clear());
            }
        }
        assertTrue(worst < .15f, "off by " + worst);
    }

    @Test
    void doorIsShutForOne() {
        play("go -5 5; wait 1; go -14 10; go -14 14.5; wait .5");
        assertNothingFound();
    }

    @Test
    void holdsTheDoor() {
        play(CarnivalPlans.HOLD);
        assertFound("hold");
    }

    @Test
    void throwsHimself() {
        play(CarnivalPlans.THROW);
        assertFound("throw");
    }

    @Test
    void climbsOnHisOwnShoulders() {
        play(CarnivalPlans.TOWER);
        assertFound("tower");
    }

    @Test
    void oneShoulderIsNotEnough() {
        play("go 0 16; wait 12; use; go 0 12.6; wait .4; jump 0 16; wait .3; back 0 21; wait 1");
        assertNothingFound();
    }

    @Test
    void ticketCollectorShowsHimOut() {
        play("go -14 -24; go -14 -14; wait 1");
        assertNothingFound();
        assertFalse(rules.getGuards().isEmpty());
        assertEquals(4, session.getPlayer().getHealth());
    }

    @Test
    void tricksTheTicketCollector() {
        play(CarnivalPlans.GUARD);
        assertFound("guard");
    }

    @Test
    void ringsThreeBellsAtOnce() {
        play(CarnivalPlans.CHORD);
        assertFound("chord");
    }

    @Test
    void oldTricksDoNotFoolTheTicketCollector() {
        play("wait 1; go -14 -24; wait 3; use; go -30 -20; go -30 0; wait 12; wait 12");
        assertTrue(rules.getDoubles().isEmpty(), "it caught the double that came twice");
    }

    @Test
    void acrobatJumpsAfterTheDouble() {
        play(CarnivalPlans.ACROBAT);
        assertFound("acrobat");
    }

    @Test
    void acrobatIsRepairedWhenJaimeFallsToo() {
        play("go -20 31; go -20 39; wait 3; jump -13 39; wait 1.5; go -20 31; go -20 50; wait 1");
        assertNothingFound();
        assertFalse(rules.getAcrobats().get(0).isBroken());
    }

    @Test
    void neverMoreThanThreeDoubles() {
        play("wait 1; use; go 0 3; use; go 3 3; use; go 3 0; use; wait 1");
        assertEquals(CarnivalRules.MOST_DOUBLES, rules.getDoubles().size());
    }
}
