package org.jmonkeyengine.games.jaime.worlds.temple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.entity.WindChime;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Plays the Sunken Temple by script: every lantern and every chime can be reached, and the water keeps its rules. */
class SunkenTempleTest {

    private static final String DROPS = """
            at -5 13.1 16.5; wait .3; wear NOSE_BALLOON; balloon -5 11; balloon 0 7.5; balloon -5 4; balloon 0 .5; wait 1; leap 4 -3.5; go 4.5 -4; wait .3
            """;
    private static final Map<String, String> LANTERNS = Map.of(
            "wall", """
                    at 0 .6 -17; wait .2; dip 0 -11; strokeover 0 -5.6; leap 0 -2; go 0 -1; hit; wait 2; go 2 4; go 2 12.4;
                    strokeuntil 11.8; leap 2 17; go 0 24; wait .2
                    """,
            "ceiling", """
                    at 24 .5 -17; wait .2; go 28.2 -15.6; go 28.2 -25; go 27.8 -26.7; hit; wait 2.5; go 28.6 -25.2; dip 32 -25.2;
                    strokeover 33.5 -22; strokeover 41 -22.2; strokeover 44 -24.6; strokeover 52 -22.3; strokeover 58.6 -22;
                    leap 62 -22; go 65 -25; wait .2
                    """,
            "key", """
                    at -25 .5 -18; wait .2; go -26.2 -17.5; hit; wait 9; go -26.2 -17.5; hit; wait 1.9; go -26.2 -17.5; hit; wait 2.6;
                    go -29 -18.5; dip -33 -18.5; chase Key; strokeover -42.6 -18; leap -46 -18; go -46.5 -22; wait 2;
                    go -54 -22; wait .2
                    """,
            "school", """
                    at -29 13.1 -4; wait .2; go -30.4 -6.2; hit; go -32 -4; dip -35 -3; strokeover -36 -1; hanging; wait .5;
                    strokeover -35.8 5.8; wait 2; strokeover -40.4 5.8; wait 2; strokeover -40.6 -7.6; wait 2.5; strokeover -46 -7.4;
                    wait 2; strokeover -47 4.6; wait 5; strokeover -49 2; leap -52 0; go -52 -1; wait 2; go -57.5 -1; wait .2
                    """,
            "river", """
                    at -10 .5 -26; wait .2; go -13.2 -27.4; go -13.4 -28.6; wait 3; go -13.4 -32; go -20 -33; go -25 -33; wait .5; pearls;
                    go -13 -39; go -16.5 -40; go -18 -41; wait .2
                    """,
            "drops", DROPS,
            "hook", """
                    at 66 26.1 2; wait .3; go 66 4; swoop 51 15; swoop 41 17.5; swoop 31.5 18.3; swoop 17 17.5;
                    wait 1.5; go 16.5 17.5; wait .2
                    """);
    private static final Map<Integer, String> CHIMES = Map.of(
            1, "at 0 .6 0; wait .2; hit; wait 2; go 8 8; go 11.8 11.8; wait .2",
            2, "at -17.5 13.1 -13.6; wait .3; walk -17.5 -12.8; flip -17.5 -17; go -17.5 -17.5",
            3, "at 56 -5.4 -20; wait .5; strokeover 56 -27.8; dive 56 -28",
            4, """
                    at -26.2 .5 -17.5; wait .2; hit; wait 2.4; at -31 8 -20; wait .5; strokeover -37 -22.5; plunge; wait .3; go -37 -22.5
                    """,
            5, "at 66 26.1 0; wait .3; go 68 -7.5");

    private final HeadlessRun run = new HeadlessRun("SunkenTemple");
    private final PlayerBody player = run.getSession().getPlayer();

    private String place() {
        return "at " + player.getPosition() + " " + player.getMove();
    }

    @ParameterizedTest
    @ValueSource(strings = {"wall", "ceiling", "key", "school", "river", "drops", "hook"})
    void lanternCanBeReached(String id) {
        run.play(LANTERNS.get(id), 90);
        assertEquals(Set.of(id), run.getSession().getLanterns(), this::place);
        assertTrue(player.getHealth() > 0);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void chimeCanBeReached(int note) {
        run.play(CHIMES.get(note), 60);
        assertEquals(1, run.getSession().getQuests().getDone(WindChime.GROUP), this::place);
    }

    @Test
    void everythingIsThere() {
        Map<String, Long> kinds = run.getSession().getLevel().getMarkers().stream()
                .collect(Collectors.groupingBy(Level.Marker::kind, Collectors.counting()));
        assertEquals(LANTERNS.size() + 2, kinds.get("lantern"));   // and those for mangoes and chimes
        assertEquals(CHIMES.size(), kinds.get("chime"));
        assertTrue(kinds.get("mango") >= 100, "only " + kinds.get("mango") + " mangoes");
    }

    @Test
    void theArchersLeadUpToTheHooks() {
        run.play("at 29 13.1 2; wait .2; go 29.4 2; dip 32 2; strokeover 37 2; leap 40 1; go 42.5 0; dodge 43.5 1; column; leap 47 0", 40);
        assertTrue(player.getPosition().y > 19, this::place);
        run.play("go 47 2; dip 50 2; strokeover 55 2; leap 58 1; go 60.5 0; dodge 61.5 1; column; leap 65 0", 40);
        assertTrue(player.getPosition().y > 25.5, this::place);
    }

    @Test
    void theWellLeadsBackUp() {
        run.play("at -13 -16 -31; wait .5; well -16 -28.5 0; leap -12 -26", 30);
        assertTrue(player.getPosition().y > 0, this::place);
    }

    @Test
    void theOtherGalleriesCanBeReached() {
        run.play("at 0 .5 0; wait .2; hit; wait 3; go 0 -1.2; hit; wait 2.2; go 4 0; go 12.4 0; strokeuntil 11.8; leap 18 0", 30);
        assertTrue(player.getPosition().y > 12.9 && player.getPosition().x > 14, this::place);
    }

    @Test
    void withoutTheSchoolTheDoorStaysShut() {
        run.play("at -52 13.1 -1; wait .5; go -57.5 -1", 20);
        assertFalse(run.getSession().getLanterns().contains("school"));
    }

    @Test
    void anArcherfishOnDryTilesIsBeaten() {
        run.play("at 28.8 13.1 -6.6; wait .2; hit; wait 2.6", 10);
        run.play("chase Archerfish", 8);
        assertTrue(run.getSession().getEntities().stream().anyMatch(e -> e instanceof Archerfish a && a.isBeaten()), this::place);
        assertTrue(player.getHealth() > 0);
    }

    /** With more lights an object is drawn in a second pass, which the shadows of the sun do not support. */
    @Test
    void fewLightsReachEachObject() {
        Node scene = run.getSession().getScene();
        scene.addLight(new DirectionalLight());                    // the sun
        scene.updateGeometricState();
        List<String> tooMany = new ArrayList<>();
        TempVars vars = TempVars.get();
        for (Geometry g : scene.descendantMatches(Geometry.class)) {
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
