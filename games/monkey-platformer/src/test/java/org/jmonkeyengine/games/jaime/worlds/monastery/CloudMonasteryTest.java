package org.jmonkeyengine.games.jaime.worlds.monastery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Plays the finished monastery without graphics: every lantern can be reached. */
class CloudMonasteryTest {

    private HeadlessRun run;
    private Session session;
    private Level level;

    @BeforeEach
    void load() {
        run = new HeadlessRun("CloudMonastery");
        session = run.getSession();
        level = session.getLevel();
    }

    @ParameterizedTest
    @EnumSource
    void solves(Place place) {
        session.getPlayer().place(place.start(), 0);
        assertTrue(run.play(place.plan(), 200), () -> "stuck at " + session.getPlayer().getPosition() + " " + session.getPlayer().getMove());
        assertTrue(session.getLanterns().contains(place.lantern),
                () -> "found " + session.getLanterns() + ", he is at " + session.getPlayer().getPosition());
    }

    /** He crosses every bridge on foot, from the arrival to each island. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "arrival to the courtyard  | 0 0 86    | go 0 57; go 0 44; go 0 20; go 0 14",
        "crossing to the ferry     | 0 2 52    | go 8 51; go 48 58; go 55 58",
        "ferry to the courtyard    | 52 3 3    | go 48 3; go 17 3; go 13 3",
        "courtyard to the garden   | -12 8 4   | go -17 4; go -35 4; go -40 4",
        "crossing to the clouds    | -2 2 51   | go -8 51; go -33.6 60; go -40 62",
        "around the hall           | 0 8 14    | go 13.6 10; go 14.6 -12; go 14.6 -26; go 5 -31; go 0 -45; go 0 -56"})
    void walks(String way, String from, String plan) {
        String[] f = from.split(" ");
        session.getPlayer().place(new Vector3f(Float.parseFloat(f[0]), Float.parseFloat(f[1]) + .05f, Float.parseFloat(f[2])), 0);
        assertTrue(run.play(plan, 60), () -> way + ": stuck at " + session.getPlayer().getPosition());
    }

    /** Each from a glow flower nearby. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "pagoda  | 0 22.2 -18 | rise 4 -14; paint 14 27 -6; paint 30 31 -5; paint 42 35 -16; paint 36 39 -32; paint 27 42.5 -21; wait .3",
        "south   | 0 0 90     | rise 0 88; paint 12 8 82; paint 24 10 84; paint 31 8 84; furl; wait 1",
        "west    | -36.5 8 4   | rise -39 4; paint -50 14 -10; paint -62 18 -24; paint -76 16.4 -28; wait .3",
        "hall    | 0 8 18      | rise 0 14; paint 10 15 6; paint 8 21 -4; paint 0 23.8 -18; furl; land; wait .5",
        "boat    | 58 3 65     | rise 58 61; paint 58 5 50; paint 58 -1 40; paint 58 -5.5 28; wait .3"})
    void findsChimes(String name, String from, String plan) {
        String[] f = from.split(" ");
        session.getPlayer().place(new Vector3f(Float.parseFloat(f[0]), Float.parseFloat(f[1]) + .05f, Float.parseFloat(f[2])), 0);
        run.play("wait .5", 1);
        int before = session.getQuests().getDone("chimes");     // one hangs right above the lookout
        run.play(plan, 60);
        assertEquals(before + 1, session.getQuests().getDone("chimes"), () -> name + ": he is at " + session.getPlayer().getPosition());
    }

    @Test
    void aHundredMangoesEarnALantern() {
        run.play("wait .1", 1);
        for (int i = 0; i < 100; i++) {
            session.addMango(session.getPlayer().getPosition());
        }
        run.play("wait .1", 1);
        assertTrue(session.getQuests().isComplete("mangoes"));
    }

    @Test
    void hasEverythingThatAWorldNeeds() {
        Set<String> lanterns = new TreeSet<>();
        level.getMarkers().stream().filter(m -> m.kind().equals("lantern")).forEach(m -> lanterns.add(m.text("id", "")));
        assertEquals(9, lanterns.size(), lanterns::toString);
        level.getMarkers().stream().filter(m -> m.kind().equals("lantern"))
                .forEach(m -> assertFalse(m.text("name", "").isEmpty(), () -> m.text("id", "") + " has no name"));
        assertEquals(5, level.getMarkers().stream().filter(m -> m.kind().equals("chime")).count());
        long mangoes = level.getMarkers().stream().filter(m -> m.kind().equals("mango")).count();
        assertTrue(mangoes >= 110, () -> "only " + mangoes + " mangoes");
    }

    @Test
    void theStormKeepsTheGlowOfItsEyes() {
        Node storm = Looks.model(session, "Storm");
        List<ColorRGBA> before = glows(storm);
        assertFalse(before.isEmpty());
        Looks.glow(storm, 1);
        assertTrue(glows(storm).size() > before.size(), "the cloud does not flash");
        Looks.glow(storm, 0);
        assertEquals(before, glows(storm));
    }

    private static List<ColorRGBA> glows(Node model) {
        return model.descendantMatches(Geometry.class).stream()
                .map(g -> g.getMaterial().<ColorRGBA>getParamValue("Emissive")).filter(Objects::nonNull).toList();
    }

    /** With more lights an object is drawn in a second pass, which the shadows of the sun do not support. */
    @Test
    void fewLightsReachEachObject() {
        session.getScene().addLight(new DirectionalLight());   // the sun
        session.getScene().updateGeometricState();
        List<String> tooMany = new ArrayList<>();
        TempVars vars = TempVars.get();
        for (Geometry g : session.getScene().descendantMatches(Geometry.class)) {
            int count = 0;
            for (Light light : g.getWorldLightList()) {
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
