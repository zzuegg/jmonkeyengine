package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.entity.Crab;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.MetalCrate;
import org.jmonkeyengine.games.jaime.entity.Scrap;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.entity.Snapvine;
import org.jmonkeyengine.games.jaime.entity.Toucan;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Playground;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays with the creatures and things of the playground, without a window. The camera looks along +Z. */
class SessionTest {

    private static final AssetManager ASSETS =
            new DesktopAssetManager(DesktopAssetManager.class.getResource("/com/jme3/asset/Desktop.cfg"));

    private Session session;
    private PlayerBody body;

    @BeforeEach
    void setUp() {
        session = new Session(ASSETS, new Level(Playground.build(ASSETS)), WorldRules.of("playground"), new Camera(640, 360),
                new Sounds(ASSETS, true), new Session.Messages() {
                    @Override
                    public void lantern(String title) {
                    }

                    @Override
                    public void hint(String text) {
                    }
                });
        body = session.getPlayer();
        run(5);
    }

    private void step(Consumer<InputFrame> hands) {
        session.update(Session.STEP + 1e-6f, in -> hands.accept(in.clear()), 0);
    }

    private void run(int steps) {
        for (int i = 0; i < steps; i++) {
            step(in -> { });
        }
    }

    private boolean until(int limit, Consumer<InputFrame> hands, BooleanSupplier done) {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) {
            step(hands);
        }
        return done.getAsBoolean();
    }

    private void place(float x, float y, float z, float yaw) {
        body.place(new Vector3f(x, y, z), yaw);
        run(10);
    }

    private <T extends Entity> T find(Class<T> kind) {
        return session.getEntities().stream().filter(kind::isInstance).map(kind::cast)
                .min((a, b) -> Float.compare(distance(a), distance(b))).orElse(null);
    }

    private float distance(Entity e) {
        return e.getNode().getLocalTranslation().distance(body.getPosition());
    }

    @Test
    void carriesStacksAndBowlsShells() {
        place(12, 0, 27, 0);
        Shell first = find(Shell.class);
        step(in -> in.interact = true);
        assertEquals(first, session.getHeldShell());
        place(14.5f, 0, 27, 0);
        step(in -> in.interact = true);
        assertNull(session.getHeldShell());
        assertEquals(Shell.HEIGHT, first.getPosition().y, .08f, "stacked on the next one");
        run(30);
        assertEquals(Shell.HEIGHT, first.getPosition().y, .08f, "stays there");
        step(in -> in.interact = true);
        assertEquals(first, session.getHeldShell(), "takes the upper one first");
        step(in -> in.attack = true);
        assertTrue(first.isSliding());
        float z = first.getPosition().z;
        run(30);
        assertTrue(first.getPosition().z > z + 4, "slides away: " + first.getPosition());
    }

    @Test
    void ridesAShell() {
        place(12, .6f, 28, -1.57f);
        run(20);
        Shell shell = find(Shell.class);
        assertTrue(body.isGrounded() && body.getPosition().y > .3f, "stands on it: " + body.getPosition());
        step(in -> in.attack = true);
        assertTrue(shell.isSliding());
        for (int i = 0; i < 90; i++) {
            step(in -> in.moveX = 1);
        }
        assertTrue(body.getPosition().x < 0 && body.getPosition().y > .3f, "carried along: " + body.getPosition());
        assertTrue(distance(shell) < .8f, "still on it");
    }

    @Test
    void bowledShellBeatsACrabWhichLeavesItsOwn() {
        Crab crab = (Crab) session.getEntities().stream().filter(Crab.class::isInstance).findFirst().orElseThrow();
        long shells = session.getEntities().stream().filter(Shell.class::isInstance).count();
        Vector3f at = crab.getMiddle().clone();
        Shell shell = new Shell(session, at.add(0, .1f, -4), false);
        session.add(shell);
        shell.push(Vector3f.UNIT_Z, 13);
        assertTrue(until(120, in -> { }, crab::isRemoved), "crab at " + crab.getMiddle() + ", shell at " + shell.getPosition());
        run(5);
        assertEquals(shells + 2, session.getEntities().stream().filter(Shell.class::isInstance).count());
        run(60);
        session.getEntities().stream().filter(Shell.class::isInstance).forEach(s ->
                assertTrue(s.getMiddle().y > -.1f, "lies on the ground: " + s.getMiddle()));
    }

    @Test
    void snapvineBitesAndCanBeHitAfterwards() {
        place(26, 0, -5.4f, 3.14f);
        Snapvine vine = find(Snapvine.class);
        assertTrue(until(200, in -> { }, () -> body.getHealth() < PlayerBody.MAX_HEALTH), "bites who stands still");
        // now its head lies on the ground
        body.place(vine.getMiddle().clone().setY(0).add(0, 0, 1), 3.14f);
        run(2);
        step(in -> in.attack = true);
        assertTrue(until(90, in -> { }, vine::isRemoved), "beaten by a whip");
    }

    @Test
    void toucanBombsAndServesAsAStep() {
        place(30, 0, 6, 0);
        assertTrue(until(60 * 12, in -> { }, () -> body.getHealth() < PlayerBody.MAX_HEALTH), "hits who stands still");
        Toucan toucan = find(Toucan.class);
        body.place(toucan.getMiddle().add(0, .4f, 0), 0);
        assertTrue(until(60, in -> { }, () -> body.getVelocity().y > 12), "bounces high off its back");
    }

    @Test
    void magnetLiftsTheCrateAndCarriesHim() {
        body.wear(Ability.QUICK_FIX);
        place(30, 0, -28, 3.14f);
        for (int i = 0; i < 3; i++) {
            body.addGlow(1);
            step(in -> in.ability = true);
            run(50);
        }
        Scrap scrap = find(Scrap.class);
        assertEquals(Scrap.Gadget.MAGNET, scrap.getGadget());
        MetalCrate crate = find(MetalCrate.class);
        assertNotNull(crate);
        assertTrue(until(300, in -> { }, () -> crate.getMiddle().distance(scrap.getPosition()) < 1.6f), "at " + crate.getMiddle());
        assertFalse(crate.isRemoved());
        place(30, 2.4f, -30, 0);
        run(30);
        assertTrue(body.isGrounded() && body.getPosition().y > 2, "stands on the crate: " + body.getPosition());
    }
}
