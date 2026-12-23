package org.jmonkeyengine.games.jaime.worlds.dunes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import java.util.List;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Plays the test level of solid shadows without graphics. */
class DunesTest {

    /** The way to the end of the test level; films use it too. */
    static final String RUN = """
            wait .5; go .3 .6; turn .64; wait 1.8; turn .25; wait 1.5; turn .64; go 4.6 5; go 3.6 9; go .8 15.2; jump -1.5 23.5; go 3 24;
            turn .5; wait .8; go -2.6 26; go -4 26.6; hit; wait 1; go 3 24; turn .85; wait 2; go 0 27; go 0 31.2; go 8 31; hit; go 11.8 32.6;
            await .02; jump 11.8 36; await .58; jump 0 57; go 2 60; go 4.6 68.2; hit; go 7.6 69.4; jump 7.6 71.3; await .34; jump 3.4 74.5; go 0 74.6; wait 2
            """;

    private static final Vector3f FAR = new Vector3f(1000, 0, 0);
    private static AssetManager assets;

    @BeforeAll
    static void load() {
        // Effects updates its emitters by themselves, between two updates of the scene
        DunesTest.class.getClassLoader().setClassAssertionStatus("com.jme3.scene.Spatial", false);
        assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    }

    private Session session;
    private final Session.Messages silent = new Session.Messages() {
        @Override
        public void lantern(String title) {
            // nobody reads it
        }

        @Override
        public void hint(String text) {
            // nobody reads it
        }
    };

    private Session open() {
        DunesRules rules = new DunesRules(true);
        return session = new Session(assets, new Level(rules.scene(assets)), rules, new Camera(640, 360), new Sounds(assets, true), silent);
    }

    private void play(String plan, float seconds) {
        Script script = new Script(plan);
        float time = 0;
        while (!script.isDone() && time < seconds) {
            session.update(Session.STEP * 1.0001f, in -> script.play(session, 0, in), 0);
            session.getScene().updateLogicalState(Session.STEP);
            session.getScene().updateGeometricState();
            time += Session.STEP;
            if (System.getenv("TRACE") != null && (int) (time * 60) % 20 == 0) {
                System.out.printf("%.1f %s %s sun %.2f%n", time, session.getPlayer().getPosition(), session.getPlayer().getMove(),
                        ((DunesRules) session.getRules()).getCourse("sun").getPlace());
            }
        }
        assertTrue(script.isDone(), "still busy at " + session.getPlayer().getPosition());
        assertFalse(script.hasFailed());
    }

    @Test
    void wholeLevel() {
        open();
        play(RUN, 150);
        assertTrue(session.getEntities().stream().noneMatch(e -> e instanceof MirrorScarab), "the scarab is still there");
        assertTrue(session.getLanterns().contains("wall"), session.getPlayer().getPosition().toString());
    }

    /** A lamp that sinks throws longer shadows, and the cat comes for him and finds its cushion. */
    @Test
    void lampAndCat() {
        open();
        session.getPlayer().place(new Vector3f(56, .1f, -5.5f), 0);
        play("wait .4; turn .95; wait 1; go 57 -2.6; go 59.6 -.5; wait 3; go 59.6 4; go 60 12.4; jump 60 19; wait 1", 60);
        assertTrue(((DunesRules) session.getRules()).isOpen("cat"), "the cat is still awake");
        assertTrue(session.getPlayer().getPosition().z > 16);
    }

    @Test
    void kiteFerry() {
        open();
        session.getPlayer().place(new Vector3f(107, .1f, 0), 0);
        DunesRules rules = (DunesRules) session.getRules();
        rules.getCourse("sun").move(0);
        Script script = new Script("wait .9; go 111.4 0; wait 10");
        float far = 0;
        for (int i = 0; i < 1200; i++) {
            session.update(Session.STEP * 1.0001f, in -> script.play(session, 0, in), 0);
            session.getScene().updateLogicalState(Session.STEP);
            session.getScene().updateGeometricState();
            if (session.getPlayer().isGrounded()) {
                far = Math.max(far, session.getPlayer().getPosition().x);
            }
        }
        assertTrue(far > 128, "only got to " + far);
    }

    private static ShadowScreen floor(Light light, List<Caster> casters) {
        return new ShadowScreen(new Vector3f(), new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X), 40, 40, 0, .5f, light, casters,
                new CollisionWorld());
    }

    private static Caster box(float x, float y, float z, float hx, float hy, float hz) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = new Vector3f(x + ((i & 1) == 0 ? -hx : hx), y + ((i & 2) == 0 ? -hy : hy), z + ((i & 4) == 0 ? -hz : hz));
        }
        return new Caster(p);
    }

    /** The outline must agree with a ray from every place to the light, whatever overlaps. */
    @Test
    void shadowsAreWhereNoLightArrives() {
        List<Caster> casters = List.of(box(0, 3, 0, 1, 3, 1), box(1, 5, -2, 3, .3f, 1), box(-4, 1, 4, 2, 1, .4f), box(2, -.2f, 6, 1, 1, 1));
        Light sun = Light.sun();
        for (float day = 0; day <= 1; day += .125f) {
            sun.set(Course.sunlight(day));
            check(sun, casters);
        }
        Light lamp = Light.lamp();
        lamp.set(new Vector3f(6, 9, -5));
        check(lamp, casters);
    }

    private void check(Light light, List<Caster> casters) {
        ShadowScreen screen = floor(light, casters);
        screen.update(FAR, 1);
        int dark = 0;
        for (float x = -19.03f; x < 19; x += .61f) {
            for (float z = -19.07f; z < 19; z += .61f) {
                Vector3f p = new Vector3f(x, 0, z);
                boolean covered = Shade.covers(casters, light, p);
                boolean shaded = screen.isShaded(screen.x(p), screen.y(p));
                float sum = 0;
                for (Shape s : screen.getPieces()) {
                    sum += s.contains(screen.x(p), screen.y(p)) ? 1 : 0;
                }
                boolean edge = false;                          // where rounding may go either way
                for (Shape s : screen.getPieces()) {
                    edge |= Math.abs(s.depth(screen.x(p), screen.y(p))) < .02f;
                }
                if (edge) {
                    continue;
                }
                if (Math.abs(x - 2) > 1 || Math.abs(z - 6) > 1) {  // under the box that is sunk into the floor
                    assertEquals(covered, shaded, "at " + p + " light " + light.get());
                }
                assertEquals(shaded ? 1 : 0, sum, "pieces at " + p);
                dark += shaded ? 1 : 0;
            }
        }
        assertTrue(dark > 50);
    }

    /** The outline closes: its edges enclose the same area as the pieces. */
    @Test
    void outlineEnclosesThePieces() {
        Light sun = Light.sun();
        sun.set(Course.sunlight(.6f));
        ShadowScreen screen = floor(sun, List.of(box(0, 3, 0, 1, 3, 1), box(1, 5, -2, 3, .3f, 1), box(-4, 1, 4, 2, 1, .4f)));
        screen.getSpots().add(new Shape(-2, -6, 1, -6, 1, -3, -2, -3));
        screen.getSpots().add(new Shape(0, -5, 3, -5, 3, -4, 0, -4));
        screen.update(FAR, 1);
        float area = 0;
        for (Shape s : screen.getPieces()) {
            area += s.area();
        }
        float around = 0;
        for (ShadowScreen.Edge e : screen.getEdges()) {
            around += (e.ax() * e.by() - e.bx() * e.ay()) / 2;
        }
        assertEquals(area, around, .02f);
    }

    /** Someone on the shadow of a level disc moves exactly as the disc's shadow does. */
    @Test
    void ridersAreCarried() {
        Light sun = Light.sun();
        sun.set(Course.sunlight(.3f));
        ShadowScreen screen = floor(sun, List.of(box(0, 8, 0, 2, .01f, 2)));
        screen.update(FAR, 1);
        Vector3f rider = new Vector3f(0, 8, 0).addLocal(sun.get().mult(-8 / sun.get().y)).setY(0);
        for (float day = .3f; day < .8f; day += .002f) {
            sun.set(Course.sunlight(day));
            rider.addLocal(screen.update(rider, 1));
        }
        Vector3f center = new Vector3f(0, 8, 0).addLocal(sun.get().mult(-8 / sun.get().y)).setY(0);
        assertTrue(rider.distance(center) < .15f, rider + " instead of " + center);
    }
}
