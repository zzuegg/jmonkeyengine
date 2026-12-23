package org.jmonkeyengine.games.jaime.worlds.circus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.PointLight;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.junit.jupiter.api.Test;

/** Plays the airship with the buttons: the way from deck to deck, and every lantern of it. */
class AirshipCircusTest {

    private final HeadlessRun run = new HeadlessRun(World.AIRSHIP_CIRCUS.getLevel());
    private final Session session = run.getSession();
    private final PlayerBody player = session.getPlayer();
    private final CircusRules rules = (CircusRules) session.getRules();

    private void play(String plan) {
        assertTrue(run.play(plan, 200), () -> "stuck at " + player.getPosition() + " with " + plan);
    }

    private void found(String lantern) {
        assertTrue(session.getLanterns().contains(lantern), () -> "at " + player.getPosition() + " with " + session.getLanterns());
    }

    @Test
    void theHatsLeadFromTheFirstDeckToTheEndOfTheGame() {
        play("go 0 -6; go 0 -13.5; wait 2.6");
        assertTrue(player.getPosition().z < -23 && player.getPosition().z > -39, () -> "not on the second deck but at " + player.getPosition());
        play("at 0 0 -31; go 0 -37; go 0 -45.5; wait 2.6");
        assertTrue(player.getPosition().z < -67 && player.getPosition().z > -85, () -> "not in the middle but at " + player.getPosition());
        play("at 4.6 .1 -72.5; go 4.6 -75; wait 3.5");
        found("hats");
        play("at 0 0 -80; go 0 -84; go 0 -91; wait 4");
        found("faller");
        play("wait 3.5; at 0 0 -115; go 0 -119; go 0 -127; wait 2.5; trick 1; trick 2; trick 3; wait 2");
        assertFalse(session.isWon());
        play("go 0 -142; wait 6");
        found("baron");
        assertTrue(session.isWon(), "the end of the game has to follow");
    }

    @Test
    void aDiveFromTheTowerGoesThroughAllRings() {
        StringBuilder plan = new StringBuilder("at -15 .1 -31; wait .2; go -17.4 -31; ");
        for (int k = 1; k <= 17; k++) {                        // up the ramp around the mast
            float a = FastMath.HALF_PI + k * FastMath.QUARTER_PI;
            plan.append(String.format("go %.2f %.2f; ", -20 + 2.05f * FastMath.sin(a), -31 + 2.05f * FastMath.cos(a)));
        }
        play(plan + "go -20 -33.2; go -20 -37.2; go -20 -41.2; wait 2.2");
        assertTrue(session.getQuests().isComplete("rings"));
        play("go -30.5 -36.8; wait .5");
        found("rings");
    }

    @Test
    void theRightHatsLeadTheBallToTheCage() {
        aim("c2", 1);
        assertEquals(0, rules.getHat("c4").getDirection().y, .01f);
        run.play("wait 8", 9);
        assertFalse(session.getQuests().isComplete("cage"), "one hat is not enough");
        aim("c4", 2);
        play("wait 8");
        assertTrue(session.getQuests().isComplete("cage"));
    }

    /** Whips a hat from its side towards the ship. */
    private void aim(String hat, int times) {
        Vector3f at = rules.getHat(hat).getMiddle();
        play("at " + (at.x + 1.8f) + " .1 " + at.z + "; wait .3; go " + (at.x + 1.6f) + " " + at.z + "; hit; wait 1".repeat(times));
    }

    @Test
    void nobodyLeavesTheEndlessFall() {
        play("at 0 0 -133; wait .3; trick 1; trick 2");
        Baron baron = rules.getBaron();
        while (baron.getAct() != Baron.Act.FALL && run.getSeconds() < 200) {
            run.play("go 0 -147; wait .2", 3);
        }
        assertEquals(Baron.Act.FALL, baron.getAct());
        for (String corner : List.of("40 -147", "0 -100", "-40 -190")) {
            run.play("go " + corner, 4);
            Vector3f p = player.getPosition();
            assertTrue(p.y > 25, () -> "fell out at " + p);
            assertTrue(FastMath.sqr(p.x) + FastMath.sqr(p.z + 147) < 49, () -> "outside of the shaft at " + p);
        }
    }

    @Test
    void theLevelIsComplete() {
        Set<String> names = new TreeSet<>();
        int mangoes = 0;
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("lantern")) {
                names.add(m.text("id", ""));
            }
            mangoes += m.kind().equals("mango") ? 1 : 0;
        }
        assertEquals(World.AIRSHIP_CIRCUS.getHeldLanterns(), names.size(), names::toString);
        assertTrue(mangoes >= 110, mangoes + " mangoes");
        for (Hat hat : rules.getHats()) {
            assertTrue(hat.getTo().isEmpty() || rules.getHat(hat.getTo()) != null, () -> hat.getId() + " leads to " + hat.getTo());
        }
    }

    /** More than 8 lights on one object flicker, because a different one is left out each time. */
    @Test
    void noObjectHasTooManyLights() {
        List<PointLight> lights = new ArrayList<>();
        session.getScene().depthFirstTraversal(s -> s.getLocalLightList().forEach(l -> {
            if (l instanceof PointLight p) {
                lights.add(p);
            }
        }));
        assertTrue(lights.size() > 10);
        List<String> bad = new ArrayList<>();
        for (Geometry g : ((Node) session.getScene()).descendantMatches(Geometry.class)) {
            BoundingBox box = (BoundingBox) g.getWorldBound();
            long near = lights.stream().filter(l -> box.distanceToEdge(l.getPosition()) < l.getRadius()).count();
            if (near > 7) {                                    // the moon is the eighth
                bad.add(g.getParent().getName() + " " + near);
            }
        }
        assertTrue(bad.isEmpty(), bad::toString);
    }
}
