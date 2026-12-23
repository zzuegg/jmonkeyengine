package org.jmonkeyengine.games.jaime.worlds.dunes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.system.JmeSystem;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays the way to every lantern of Shifting Dunes without graphics, always from the shore that leads there. */
class ShiftingDunesTest {

    private static final AssetManager ASSETS = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    private static final String HUB = "at -1 .6 -6.4; ";

    private Session session;

    @BeforeEach
    void open() {
        LevelLoader loader = new LevelLoader(ASSETS);
        Session.Messages silent = new Session.Messages() {
            @Override
            public void lantern(String title) {
                // nobody reads it
            }

            @Override
            public void hint(String text) {
                // nobody reads it
            }
        };
        session = new Session(ASSETS, new Level(loader.load("Levels/ShiftingDunes/ShiftingDunes.gltf").getScene()), new DunesRules(false),
                new Camera(640, 360), new Sounds(ASSETS, true), silent);
    }

    private void play(String plan, float seconds) {
        Script script = new Script(plan);
        float time = 0;
        while (!script.isDone() && time < seconds) {
            session.update(Session.STEP * 1.0001f, in -> script.play(session, in), 0);
            session.getScene().updateLogicalState(Session.STEP);
            session.getScene().updateGeometricState();
            time += Session.STEP;
            if (System.getenv("TRACE") != null && (int) (time * 60) % 20 == 0) {
                System.out.printf("    %.1f (%.1f %.1f %.1f) %s sun %.2f%n", time, at().x, at().y, at().z, session.getPlayer().getMove(),
                        ((DunesRules) session.getRules()).getCourse("sun").getPlace());
            }
        }
        assertFalse(script.hasFailed(), "gave up at " + at());
        assertTrue(script.isDone(), "still busy at " + at());
    }

    private Vector3f at() {
        return session.getPlayer().getPosition();
    }

    private void finds(String lantern, String plan) {
        play(plan, 100);
        assertTrue(session.getLanterns().contains(lantern), "no lantern at " + at() + ", but " + session.getLanterns());
    }

    @Test
    void firstBridge() {
        play("wait .4; go -.8 -43.2; turn .62; go 3.4 -39.5; go 5.2 -37.4; go .3 -25; jump -.5 -20", 60);
        assertTrue(at().z > -22 && at().y > .2f, at().toString());
    }

    /** From the sundial to the shores in the east, the south and the west, and to the rock between them. */
    @Test
    void sundialLeadsEverywhere() {
        play(HUB + "turn .07; go 3.8 -2.5; go 4.6 .8; go 14 3; jump 19.5 4", 40);
        assertTrue(at().x > 17 && at().y > .2f, "east: " + at());
        play(HUB + "turn .5; go -3.8 -2; go -3 3; go 0 5; go 0 28; jump 0 34; wait .3", 40);
        assertTrue(at().z > 30 && at().y > .2f, "south: " + at());
        play(HUB + "turn .9; go -3.8 -2; go -4.4 1.4; go -20 6.5; jump -31 10; go -39 12.7; jump -45.5 14; wait .5", 50);
        assertTrue(at().x < -42 && at().y > .2f, "west: " + at());
    }

    @Test
    void handOfTheSundial() {
        finds("hand", HUB + "turn .27; go 3.8 -2; go 3.4 3.8; go 11.4 12.9; jump 13.4 14.8; wait .5");
    }

    @Test
    void marketInLine() {
        finds("market", "at 19.3 .6 -13.8; turn .32; go 20 -15.4; go 23 -14.6; jump 26.8 -13.5; jump 31 -11.6; jump 35.2 -14.4; jump 39.4 -12; jump 43.4 -13.4;"
                + "jump 48 -13; go 50 -13; wait .5");
    }

    @Test
    void fromKiteToKite() {
        finds("kites", "at 20.5 .6 11.5; wait .5; swing 37 12; swing 45 12; wait .1; go 52 12; wait .5");
    }

    @Test
    void whileTheEyesSleep() {
        finds("eyes", "at -.8 .6 36.7; turn .72; wait 3; go -2.5 48; go 0 56; go 0 63.4; jump -2.4 67.3; wait .3; go -2 68; jump 0 73.4; wait .5");
    }

    @Test
    void carriedByTheSunset() {
        finds("wall", "at 41.5 .6 52; go 40.9 55.9; use; go 43 57; jump 43 59.3; await .62; jump 36 63; go 36 65; wait .5");
    }

    @Test
    void fasterThanTheSun() {
        finds("regatta", "at 36 9.5 66; go 36 80; jump 36 87.6; " + "race; ".repeat(11) + "wait 1; at 36 .9 83; go 31 83.6; wait .5");
    }

    @Test
    void catGoesToBed() {
        play("at -46 .6 14; go -53.5 8; go -54.5 0; go -57 -11.5; go -68.8 -12.9; turn .95; wait 1; go -66.4 -7; go -66 -4; wait 4", 60);
        assertTrue(((DunesRules) session.getRules()).isOpen("cat"), "the cat is still awake");
        play("go -66 6; jump -66 11; wait 2; go -66 22", 30);
        assertTrue(at().z > 20, at().toString());
    }

    @Test
    void shadowTheatre() {
        finds("theatre", "at -61 .6 22.5; turn .95; wait 1; go -61 34.4; jump -60.9 36.4; wait .4; jump -64.1 36.4; wait .4; jump -67.7 36.4; wait .4; jump -71.6 36.4; wait .4; jump -70 39.5; go -66 39.8; wait .5");
    }

    /** Each eye is content for itself as soon as it has what it wants, and no longer when the sun moves on. */
    @Test
    void eyesShowWhoIsContent() {
        DunesRules rules = (DunesRules) session.getRules();
        play("at -.8 .6 36.7; turn .3; wait 1", 20);
        int early = rules.countContent("eyes");
        play("turn .685; wait 1", 20);
        assertEquals(2, rules.countContent("eyes"), "early there were " + early);
        play("turn .3; wait .2", 20);
        assertEquals(early, rules.countContent("eyes"));
        assertFalse(rules.isOpen("eyes"));
        play("turn .72; wait 1.5", 20);
        assertTrue(rules.isOpen("eyes"));
    }

    @Test
    void fiveVoicesInTheWind() {
        play("at -10 .6 -14; wait .5", 5);
        assertFalse(session.getLanterns().contains("chimes"), "the lantern is there before the chimes ring");
        play("at -52 .7 24; wait .5; at 58.2 .7 23; wait .5; at -15.5 1.5 27.2; wait .5; at -21.6 .7 56.4; wait .5; at 46.7 9.5 63.4; wait .5", 20);
        finds("chimes", "at -14 .6 -14; go -10 -14; wait .5");
    }

    /** Takes every mango of the level from the place where it hangs. */
    @Test
    void hundredDesertMangoes() {
        play("at 9 .6 -51; wait .5", 5);
        assertFalse(session.getLanterns().contains("mangoes"), "the lantern is there before the mangoes are found");
        for (Level.Marker mango : session.getLevel().getMarkers()) {
            if (mango.kind().equals("mango")) {
                Vector3f p = mango.position();
                play(String.format(Locale.ROOT, "at %.2f %.2f %.2f; wait .1", p.x, p.y - .5f, p.z), 5);
            }
        }
        assertTrue(session.getQuests().isComplete("mangoes"), "too few mangoes");
        finds("mangoes", "at 9 .6 -47; go 9 -51; wait .5");
        assertEquals(9, session.getLanternsInLevel());
    }

    /** With more lights an object is drawn in a second pass, which the shadows of the sun do not support. */
    @Test
    void fewLightsReachEachObject() {
        Node scene = session.getScene();
        scene.addLight(new DirectionalLight());                // the sun
        scene.updateGeometricState();
        List<String> tooMany = new ArrayList<>();
        TempVars vars = TempVars.get();
        for (Geometry g : scene.descendantMatches(Geometry.class)) {
            int count = 0;
            for (com.jme3.light.Light light : g.getWorldLightList()) {
                count += light.intersectsBox((BoundingBox) g.getWorldBound(), vars) ? 1 : 0;
            }
            if (count > DaylightState.LIGHTS_PER_PASS) {
                tooMany.add(g.getParent().getName() + "/" + g.getName() + " has " + count);
            }
        }
        vars.release();
        assertTrue(tooMany.isEmpty(), () -> "Too many lights: " + tooMany);
    }
}
