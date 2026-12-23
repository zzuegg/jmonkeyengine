package org.jmonkeyengine.games.jaime.worlds.mangocove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays against the bowler crab and the magpie crab on the island, without a window. */
class CleverCrabsTest {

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
        step(in -> { });
    }

    private void step(Consumer<InputFrame> hands) {
        session.update(Session.STEP + 1e-6f, in -> hands.accept(in.clear()), 0);
    }

    private boolean until(float seconds, Consumer<InputFrame> hands, BooleanSupplier done) {
        for (int i = 0; i < seconds * 60 && !done.getAsBoolean(); i++) {
            step(hands);
        }
        return done.getAsBoolean();
    }

    private <T extends Entity> List<T> all(Class<T> kind) {
        return session.getEntities().stream().filter(kind::isInstance).map(kind::cast).toList();
    }

    /** Places him at a distance from a creature, looking at it, on the ground. */
    private void face(Entity creature, float x, float z) {
        Vector3f to = creature.getMiddle();
        Vector3f at = to.add(x, 3, z);
        session.getLevel().getWorld().ray(at, new Vector3f(0, -1, 0), 8, session.getHit());
        body.place(at.setY(at.y - session.getHit().distance), FastMath.atan2(-x, -z));
    }

    private float distance(Shell s) {
        return s.getPosition().distance(body.getPosition());
    }

    @Test
    void bowlerHurtsWhoStandsStill() {
        BowlerCrab crab = all(BowlerCrab.class).get(0);
        face(crab, 6, 6);
        assertTrue(until(20, in -> { }, () -> body.getHealth() < PlayerBody.MAX_HEALTH));
    }

    @Test
    void bowlerIsBeatenByARally() {
        BowlerCrab crab = all(BowlerCrab.class).get(0);
        face(crab, 6, 6);
        int[] whips = {0};
        boolean beaten = until(40, in -> {
            Vector3f d = crab.getMiddle().subtract(body.getPosition());
            boolean coming = all(Shell.class).stream().anyMatch(s -> s.isSliding() && distance(s) < 3 && s.getVelocity().dot(d) < 0);
            if (coming && !body.isAttacking()) {
                in.attack = true;
                whips[0]++;
            }
            // he turns to the crab with a little step now and then; the camera looks along +Z
            in.moveX = -d.x * .02f;
            in.moveY = d.z * .02f;
        }, crab::isRemoved);
        assertTrue(beaten, () -> whips[0] + " whips, health " + body.getHealth() + ", he is at " + body.getPosition() + ", crab at " + crab.getMiddle());
        assertTrue(whips[0] >= 2, "one shell from the front is not enough");
        assertEquals(PlayerBody.MAX_HEALTH, body.getHealth());
    }

    @Test
    void dizzyBowlerCannotCatch() {
        BowlerCrab crab = all(BowlerCrab.class).get(0);
        body.place(crab.getMiddle().add(0, 2.5f, 0), 0);
        assertTrue(until(2, in -> { }, () -> body.getVelocity().y > 3), "bounces off");
        Shell shell = new Shell(session, crab.getMiddle().add(3, .3f, 0), false);
        session.add(shell);
        shell.push(new Vector3f(-1, 0, 0), 13);
        assertTrue(until(2, in -> { }, crab::isRemoved));
    }

    @Test
    void magpieStealsTheTopAndDropsItWhenCaught() {
        ShellTower tower = all(ShellTower.class).get(0);
        Vector3f base = tower.getBase();
        for (int i = 0; i < 3; i++) {
            session.add(new Shell(session, base.add(0, i * Shell.HEIGHT, 0), false));
        }
        body.place(base.add(2, 0, 0), 0);
        assertFalse(until(8, in -> { }, () -> tower.getCount() == 2), "does not dare while he is there");
        assertEquals(3, tower.getCount());
        body.place(base.add(-2, 1, -14), 0);
        assertTrue(until(25, in -> { }, () -> tower.getCount() == 2), "steals one, count is " + tower.getCount());
        MagpieCrab thief = all(MagpieCrab.class).stream().filter(MagpieCrab::isCarrying).findFirst().orElseThrow();
        int shells = all(Shell.class).size();
        until(.6f, in -> { }, () -> false);
        assertTrue(thief.hit(session, new Vector3f(2, 7, 0)));
        assertFalse(thief.isCarrying());
        assertTrue(until(2, in -> { }, thief::isRemoved));
        assertEquals(shells + 1, all(Shell.class).size(), "leaves its own shell as well");
    }
}
