package org.jmonkeyengine.games.jaime.worlds.clockwork;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Friend;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Plays the finished fairground without graphics: every lantern can be reached. */
class ClockworkCarnivalTest {

    private HeadlessRun run;
    private Session session;
    private Level level;

    @BeforeEach
    void load() {
        run = new HeadlessRun("ClockworkCarnival");
        session = run.getSession();
        level = session.getLevel();
    }

    private void assertFound(String lantern) {
        assertTrue(session.getLanterns().contains(lantern),
                () -> "found " + session.getLanterns() + ", he is at " + session.getPlayer().getPosition());
    }

    @ParameterizedTest
    @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "WHEEL")
    void solves(Attraction attraction) {
        session.getPlayer().place(attraction.start(level), 0);
        assertTrue(run.play(attraction.plan(level), 200), () -> "stuck at " + session.getPlayer().getPosition());
        assertFound(attraction.lantern);
    }

    private int chimes() {
        return session.getQuests().getDone("chimes");
    }

    @Test
    void chimeAboveTheBigWheel() {
        session.getPlayer().place(Attraction.WHEEL.start(level), 0);
        run.play(Attraction.WHEEL.plan(level), 30);
        assertEquals(1, chimes(), () -> "he is at " + session.getPlayer().getPosition());
    }

    @Test
    void chimeAboveTheScrap() {
        Vector3f scrap = level.getMarkers().stream().filter(m -> m.kind().equals("scrap")).findFirst().orElseThrow().position();
        session.getPlayer().place(scrap.add(1.6f, .1f, 0), 0);
        run.play("wear QUICK_FIX; press; press; wait .5; go " + scrap.x + " " + scrap.z + "; wait 3", 30);
        assertEquals(1, chimes(), () -> "he is at " + session.getPlayer().getPosition());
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
    void findsTheLateReflection() {
        HallOfMirrors hall = ((CarnivalRules) session.getRules()).getHall();
        Vector3f middle = hall.getMirrors().get(0).getFoot().add(hall.getMirrors().get(4).getFoot()).multLocal(.5f);
        session.getPlayer().place(middle, 0);
        run.play("wait .5", 2);
        for (int round = 0; round < 3; round++) {
            Mirror late = hall.getMirrors().stream().filter(m -> m.getLate() > 0).findFirst().orElseThrow();
            Vector3f near = late.getFoot().subtract(late.getInto().mult(1));
            assertTrue(run.play("go " + middle.x + " " + middle.z + "; go " + near.x + " " + near.z + "; hit; wait .5", 20));
        }
        Vector3f cage = middle.subtract(hall.getMirrors().get(2).getInto().mult(2.85f));
        run.play("wait 1.5; go " + cage.x + " " + cage.z + "; wait 4", 20);
        assertFound("mirrors");
    }

    @Test
    void aWrongMirrorStartsAgain() {
        HallOfMirrors hall = ((CarnivalRules) session.getRules()).getHall();
        Vector3f foot = hall.getMirrors().get(2).getFoot();
        session.getPlayer().place(foot.subtract(hall.getMirrors().get(2).getInto().mult(4)), 0);
        run.play("wait .5", 2);
        for (int i = 0; i < 6; i++) {
            Mirror right = hall.getMirrors().stream().filter(m -> m.getLate() == 0).findFirst().orElseThrow();
            Vector3f near = right.getFoot().subtract(right.getInto().mult(1));
            run.play("go " + near.x + " " + near.z + "; hit; wait 1", 20);
        }
        assertTrue(session.getLanterns().isEmpty());
        assertEquals(1, hall.getMirrors().stream().filter(m -> m.getLate() == 90).count());
    }

    /** There is time to look around and to talk to Nana Orang. */
    @Test
    void inspectorLeavesTheFinderAlone() {
        session.getPlayer().place(Attraction.TICKETS.start(level), 0);
        run.play(Attraction.TICKETS.plan(level) + "wait 6;wait 6", 200);
        Vector3f lantern = Attraction.TICKETS.place(level, 0, 0, 9.4f);
        assertTrue(session.getPlayer().getPosition().distance(lantern) < 2, () -> "thrown to " + session.getPlayer().getPosition());
    }

    @Test
    void nanaCanBeFreed() {
        Progress beginner = new Progress();
        HeadlessRun visit = new HeadlessRun("ClockworkCarnival", beginner);
        PlayerBody jaime = visit.getSession().getPlayer();
        jaime.place(Attraction.TICKETS.place(level, 0, 0, 10.6f), 0);
        visit.play("use; wait .5", 5);
        assertFalse(beginner.getAbilities().contains(Ability.QUICK_FIX), "talked through the bars");
        visit.play("hit; wait 1; use; wait .5; use; use; use; use; wait 1", 10);
        assertEquals(Ability.QUICK_FIX, jaime.getAbility(), () -> "he is at " + jaime.getPosition());
        assertTrue(beginner.getAbilities().contains(Ability.QUICK_FIX));
        // whoever comes back finds her outside
        HeadlessRun again = new HeadlessRun("ClockworkCarnival", beginner);
        again.play("wait .1", 1);
        assertTrue(again.getSession().getEntities().stream().anyMatch(e -> e instanceof Friend));
    }

    /** Doubles only stay in step with what is back in its place after the length of a tape. */
    @Test
    void everythingRepeatsInTwelveSeconds() {
        for (Level.Marker m : level.getMarkers()) {
            float period = m.number("period", Tape.SECONDS);
            assertEquals(0, Tape.SECONDS % period, 1e-4f, m.kind());
        }
    }

    @Test
    void hasEverythingThatAWorldNeeds() {
        Set<String> lanterns = new TreeSet<>();
        level.getMarkers().stream().filter(m -> m.kind().equals("lantern")).forEach(m -> lanterns.add(m.text("id", "")));
        assertEquals(9, lanterns.size(), lanterns::toString);
        assertEquals(5, level.getMarkers().stream().filter(m -> m.kind().equals("chime")).count());
        long mangoes = level.getMarkers().stream().filter(m -> m.kind().equals("mango")).count();
        assertTrue(mangoes >= 110, () -> "only " + mangoes + " mangoes");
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
