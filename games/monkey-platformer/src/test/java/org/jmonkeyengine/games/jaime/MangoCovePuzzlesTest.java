package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays the shell puzzles of the first island without a window. */
class MangoCovePuzzlesTest {

    private Session session;
    private PlayerBody body;

    @BeforeEach
    void setUp() {
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        Level level = new Level(new LevelLoader(assets).load("Levels/MangoCove/MangoCove.gltf").getScene());
        session = new Session(assets, level, WorldRules.of("MangoCove"), new Camera(640, 360), new Sounds(assets, true), new Session.Messages() {
            @Override
            public void lantern(String title) {
                // nobody watches
            }

            @Override
            public void hint(String text) {
                // nobody watches
            }
        });
        body = session.getPlayer();
        run(5, in -> { });
    }

    private void run(int steps, Consumer<InputFrame> hands) {
        for (int i = 0; i < steps; i++) {
            session.update(Session.STEP + 1e-6f, in -> hands.accept(in.clear()), 0);
        }
    }

    private Vector3f marker(String kind) {
        return session.getLevel().getMarkers().stream().filter(m -> m.kind().equals(kind)).findFirst().orElseThrow().position();
    }

    /** Places him so that he looks at something from a distance, coming from the given side. */
    private void face(Vector3f target, Vector3f from, float distance) {
        Vector3f way = target.subtract(from).setY(0).normalizeLocal();
        body.place(target.subtract(way.mult(distance)).setY(target.y), FastMath.atan2(way.x, way.z));
    }

    private void take(Shell shell) {
        face(shell.getPosition().clone(), shell.getPosition().add(1, 0, 0), .9f);
        run(3, in -> { });
        run(1, in -> in.interact = true);
        assertEquals(shell, session.getHeldShell());
    }

    private List<Shell> shellsNear(Vector3f place) {
        return session.getEntities().stream().filter(Shell.class::isInstance).map(Shell.class::cast)
                .sorted(Comparator.comparingDouble(s -> s.getPosition().distance(place))).toList();
    }

    @Test
    void bowledShellRingsTheBell() {
        Vector3f bell = marker("bell");
        Vector3f mouth = new Vector3f(4.5f, 0, -28.5f);
        take(shellsNear(mouth).get(0));
        body.place(mouth.setY(3), FastMath.atan2(bell.x - mouth.x, bell.z - mouth.z));
        run(20, in -> { });
        Shell shell = session.getHeldShell();
        assertNotNull(shell);
        run(1, in -> in.attack = true);
        run(90, in -> { });
        assertTrue(session.getQuests().isComplete("bell"), () -> "Shell stopped at " + shell.getPosition() + ", bell at " + bell);
    }

    @Test
    void towerOfFiveCanBeBuiltAndClimbed() {
        Vector3f base = marker("tower");
        List<Shell> shells = shellsNear(base);
        for (int i = 0; i < 4; i++) {
            take(shells.get(i));
            face(base, base.add(1, 0, 0), .85f);
            run(3, in -> { });
            run(1, in -> in.interact = true);
            run(10, in -> { });
            assertEquals(base.y + i * Shell.HEIGHT, shells.get(i).getPosition().y, .1f, "shell " + i);
        }
        // The fifth is out of reach. A step helps: he jumps from it, and drops the shell under his feet.
        Vector3f step = base.add(1.15f, 0, 0);
        take(shells.get(5));
        face(step, step.add(0, 0, 1), .85f);
        run(20, in -> { });                                    // the sand is lower than the plinth
        run(1, in -> in.interact = true);
        run(20, in -> { });
        take(shells.get(4));
        body.place(shells.get(5).getPosition().add(0, Shell.HEIGHT + .02f, 0), -FastMath.HALF_PI);
        run(10, in -> { });
        assertTrue(body.isGrounded());
        for (int i = 0; i < 90 && session.getHeldShell() != null; i++) {
            Vector3f p = body.getPosition();
            float away = p.x - base.x;
            run(1, in -> {
                in.jump = body.isGrounded();
                in.jumpHeld = true;
                // the camera looks along +Z, so right is -X
                in.moveX = FastMath.clamp(away * 2 + body.getVelocity().x * .5f, -1, 1);
                in.interact = Math.abs(away) < .3f && body.getVelocity().y < 0 && p.y > base.y + 5 * Shell.HEIGHT;
            });
        }
        run(40, in -> { });
        assertTrue(session.getQuests().isComplete("tower"), () -> "He is at " + body.getPosition().subtract(base) + ", shells at "
                + shells.stream().limit(6).map(s -> s.getPosition().subtract(base)).toList());
    }
}
