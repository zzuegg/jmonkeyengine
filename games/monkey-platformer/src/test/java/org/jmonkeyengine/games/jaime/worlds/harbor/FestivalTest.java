package org.jmonkeyengine.games.jaime.worlds.harbor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.FogBankFilter;
import org.junit.jupiter.api.Test;

/** The end of the game. */
class FestivalTest {

    @Test
    void theLightReachesEveryHouseAndTheTextsEnd() {
        Progress progress = Progress.withAllAbilities();
        progress.getWorld("MangoCove").getLanterns().addAll(java.util.List.of("a", "b", "c"));
        progress.addSeconds(3 * 3600 + 120);
        Festival festival = new Festival();
        HarborRules rules = new HarborRules(festival);
        HeadlessRun run = new HeadlessRun("LanternHarbor", rules, progress);
        Session session = run.getSession();
        Camera camera = new Camera(640, 360);
        run.play("wait 5", 6);
        assertFalse(rules.getField().isLit(35, -40), "the music quarter is dark at first");
        assertNotNull(festival.getText());
        run.play("wait 9; wait 9; wait 9", 28);
        for (Vector3f house : new Vector3f[] {new Vector3f(-44, 0, 8), new Vector3f(45, 0, 8), new Vector3f(36, 0, -43), new Vector3f(-35, 0, -42)}) {
            assertTrue(rules.getField().isLit(house), () -> house + " is still dark");
        }
        float last = 0;
        boolean counted = false;
        while (!festival.isOver() && last < 200) {
            run.play("wait .5", 1);
            last += .5f;
            festival.look(camera);
            assertTrue(Vector3f.isValidVector(camera.getLocation()));
            assertTrue(festival.getTextStrength() >= 0 && festival.getTextStrength() <= 1);
            counted |= festival.getText() != null && festival.getText().startsWith("3 sky lanterns");
        }
        assertTrue(counted);
        assertNull(festival.getText());
        assertEquals("3 of 90 lanterns in 3 h 2 min", festival.getResult());
        assertEquals(0, session.getMangoes());
        assertEquals(10, progress.getWorld("LanternHarbor").getLanternsInWorld(), "the harbor keeps its lanterns");
    }

    @Test
    void theSunComesOutOfTheSeaLittleByLittle() {
        Festival festival = new Festival();
        HeadlessRun run = new HeadlessRun("LanternHarbor", new HarborRules(festival), Progress.withAllAbilities());
        DaylightState daylight = new DaylightState();
        new HarborRules(false).light(daylight);
        FogBankFilter fog = new FogBankFilter(0, 0, 1, 2);
        for (int i = 0; i < 5; i++) {
            run.play("wait 8", 9);                      // to the last seconds of the night
        }
        Vector3f direction = null;
        float glow = 1;                                     // what is seen, not what was asked for
        boolean risen = false;
        boolean crossed = false;
        for (int i = 0; i < 100; i++) {
            run.play("wait .25", 1);
            festival.show(daylight, fog);
            assertEquals(glow, strongest(daylight), .12f, "the sky must not change at once");
            glow = strongest(daylight);
            Vector3f now = daylight.getSunDirection().clone();
            if (direction != null && now.dot(direction) < .99f) {
                assertEquals(0, glow, .12f, "nobody may see how the moon becomes the sun");
                assertTrue(now.y > 0, "the sun starts below the horizon");
                risen = true;
            }
            if (risen && now.y < 0 && now.y > -.01f) {
                assertTrue(glow > .25f, "the sun is seen when it crosses the horizon");
                crossed = true;
            }
            direction = now;
        }
        assertTrue(risen);
        assertTrue(crossed);
        assertEquals(1, glow, .001f);
    }

    private static float strongest(DaylightState daylight) {
        ColorRGBA seen = daylight.getSunGlow();
        return Math.max(seen.r, Math.max(seen.g, seen.b));
    }
}
