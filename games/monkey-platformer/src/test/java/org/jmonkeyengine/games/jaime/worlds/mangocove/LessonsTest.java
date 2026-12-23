package org.jmonkeyengine.games.jaime.worlds.mangocove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.OrbitCamera;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.junit.jupiter.api.Test;

/** The first minutes of a new player on the first island. */
class LessonsTest {

    private static final Vector3f BESIDE_GOGO = new Vector3f(-7, 2.4f, 34.2f);

    @Test
    void tellsEachButtonOnceWhereItHelps() {
        Progress progress = new Progress();
        HeadlessRun run = new HeadlessRun("MangoCove", progress);
        run.play("wait 3", 4);
        assertEquals(1, run.getMessages().size());
        assertTrue(run.getMessages().get(0).contains("{move}"));
        run.getSession().getPlayer().place(BESIDE_GOGO, 0);
        run.play("wait 6", 7);
        assertTrue(run.getMessages().get(1).contains("{pound}"), () -> "told " + run.getMessages());

        HeadlessRun again = new HeadlessRun("MangoCove", progress);
        again.play("wait 3", 4);
        assertTrue(again.getMessages().stream().noneMatch(m -> m.contains("{move}")), "told twice");
    }

    @Test
    void aTalkIsSafeAndDoesNotStartAgainAtOnce() {
        HeadlessRun run = new HeadlessRun("MangoCove");
        Session session = run.getSession();
        session.getPlayer().place(BESIDE_GOGO, 0);
        run.play("wait .5; use", 3);
        assertNotNull(session.getPartner());
        int health = session.getPlayer().getHealth();
        run.play("wait .1", 1);
        assertFalse(session.getPlayer().hurt(Vector3f.UNIT_X), "hurt while he talks");
        assertFalse(session.getPlayer().isSafe(), "he blinks while he talks");
        assertEquals(health, session.getPlayer().getHealth());
        for (int i = 0; i < 6; i++) {
            run.play("use; wait .2", 2);
        }
        assertNull(session.getPartner(), "too many presses start it again");
        run.play("wait 4", 5);
        assertNotNull(session.getOffer(), "he can ask again later");
    }

    @Test
    void theCameraStaysOutOfTheShipwreck() {
        HeadlessRun run = new HeadlessRun("MangoCove");
        Session session = run.getSession();
        CollisionWorld world = session.getLevel().getWorld();
        Camera cam = new Camera(640, 360);
        cam.setFrustumPerspective(58, 640f / 360, .1f, 1200);
        for (Vector3f place : new Vector3f[] {new Vector3f(-35.4f, .8f, 27.6f), new Vector3f(-37.8f, .6f, 25.1f)}) {
            for (int k = 0; k < 12; k++) {
                session.getPlayer().place(place, 0);
                run.play("wait .8", 1);
                Vector3f at = session.getPlayer().getPosition().clone();
                OrbitCamera camera = new OrbitCamera();
                camera.placeBehind(k * .5236f);
                for (int i = 0; i < 120; i++) {
                    camera.update(cam, world, session.getPlayer(), at, 1 / 60f);
                }
                Vector3f head = at.add(0, .95f, 0);
                Vector3f way = cam.getLocation().subtract(head);
                float distance = way.length();
                String which = " from " + at + ", side " + k;
                assertFalse(world.view(head, way.divideLocal(distance), distance, new CollisionWorld.Hit()), "in the wood" + which);
                assertTrue(distance > 1.2f, "too close" + which + ": " + distance);
            }
        }
    }
}
