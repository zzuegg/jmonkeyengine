package org.jmonkeyengine.games.jaime.worlds.harbor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.effect.ParticleEmitter;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Friend;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.Test;

/** Plays the hub: every lantern that is hidden in it, and what the lanterns of other worlds do there. */
class LanternHarborTest {

    private static final String LEVEL = "LanternHarbor";

    private HeadlessRun run;
    private Session session;
    private PlayerBody player;
    private HarborRules rules;

    /** Enters the harbor with great lanterns on some stands, and at least enough found lanterns to have earned them. */
    private void enter(String... stands) {
        Progress progress = Progress.withAllAbilities();
        for (int i = 0; i < stands.length; i++) {
            progress.getWorld(LEVEL).getNotes().put("lantern" + i, stands[i]);
        }
        for (int i = 0; stands.length > 0 && i < HarborRules.GREAT[stands.length - 1]; i++) {
            progress.getWorld(World.CLOUD_MONASTERY.getLevel()).getLanterns().add("test " + i);
        }
        enter(progress);
    }

    private void enter(Progress progress) {
        run = new HeadlessRun(LEVEL, progress);
        session = run.getSession();
        player = session.getPlayer();
        rules = (HarborRules) session.getRules();
        play("wait .3");
    }

    private void play(String plan) {
        assertTrue(run.play(plan, 90), () -> "stuck at " + player.getPosition() + " with " + plan);
    }

    private void found(String lantern) {
        assertTrue(session.getLanterns().contains(lantern), () -> "at " + player.getPosition() + " with " + session.getLanterns());
    }

    @Test
    void theFirstLanternTakesLessThanAMinute() {
        enter();
        play("go 3 7; go 3.8 6.8; wait .1; use; wait .2; go 7.2 6.4; wait .1; use; wait 1; go 9.4 7.9; go 22.5 8; wait .3");
        found("jetty");
        assertTrue(run.getSeconds() < 60, () -> run.getSeconds() + " seconds");
    }

    @Test
    void aLanternInTheHandOpensEveryQuarter() {
        String[][] ways = {{"west", "go -4 6; go -10 5; go -12 0; go -28 0; go -30 -2"}, {"east", "go 8 4; go 12 0; go 28 0; go 30 -2"},
            {"north west", "go -5 5; go -5 -8; go -7.2 -10.4; go -17.5 -26; go -19 -28.7"},
            {"north east", "go 2.8 5; go 4.2 3; go 5.8 -2; go 5.8 -8; go 7.2 -10.4; go 17.5 -26; go 19 -28.7"}};
        for (String[] way : ways) {
            enter();
            play("go 3 7; go 3.8 6.8; wait .1; use; wait .2; " + way[1] + "; wait .1; use; wait 2");
            assertEquals(way[0], session.getProgress().getNotes().get("lantern0"));
            // and the way back stays open without it
            Vector3f middle = way[0].contains("north") ? new Vector3f(12.3f, 0, -18.2f) : new Vector3f(20, 0, 0);
            middle.x *= way[0].contains("west") ? -1 : 1;
            assertTrue(rules.getField().isLit(middle), () -> way[0] + " leaves its pier in the dark");
        }
    }

    @Test
    void withoutALanternThePiersSleep() {
        enter();
        run.play("go -5 6; go -12 0; go -28 0", 12);
        assertTrue(player.getPosition().x > -27, "nobody crosses sleeping timber, not even by swimming");
    }

    @Test
    void theMastCanBeClimbed() {
        enter("west");
        StringBuilder plan = new StringBuilder("at -40 .1 -4.5; wait .2; ");
        for (int k = 0; k < 7; k++) {
            float a = .4f + k * 1.75f;                         // from floor to floor around the mast
            plan.append(String.format("jump %.2f %.2f; walk %.2f %.2f; wait .5; ", -40 + 1.9f * FastMath.cos(a - .3f), -1.9f * FastMath.sin(a - .3f),
                    -40 + 1.9f * FastMath.cos(a), -1.9f * FastMath.sin(a)));
        }
        play(plan + "jump -38.4 0; wait .5");
        found("mast");
    }

    @Test
    void stonesOfFogLeadToTheFogDeck() {
        enter("west");
        play("at -48 .1 -8.5; wait .2; go -47.8 -11.4; hop -47.6 -15; go -47.6 -15.2; wait .3; jump -50.2 -18.5; go -50.2 -18.7; wait .3; jump -48.2 -22.2; go -48.2 -22.4; wait .3; "
                + "jump -49 -28.4; go -49 -31; wait .2");
        found("fog");
    }

    @Test
    void theRayCarriesHimToTheDeckFarOut() {
        enter("east");
        play("at 53.6 .6 -6; wait 5; jump 73.5 -6; go 77.4 -6; wait .2");
        found("ray");
    }

    @Test
    void theMothHasToGiveBackTheLight() {
        enter("east");
        play("wait 6");
        Vector3f pier = new Vector3f(36, 0, 24);
        assertFalse(rules.getField().isLit(pier), "the moth covers the lantern");
        play("at 36.9 .1 9; wait .3; hit; wait .6; go 38 10.8; go 36 12.4; go 36 27.5; go 32.4 36.6; wait .2");
        found("moth");
    }

    @Test
    void twoBeamsLightTheLighthouse() {
        enter("mirror west", "mirror east");
        play("at -18.2 .1 -45.8; wait .2; use; wait .3; use; wait .3; use; wait 3");
        assertFalse(rules.getLamp().isFound(), "one light is not enough");
        play("at 18.2 .1 -45.8; wait .2; use; wait .3; use; wait .3; use; wait .3; use; wait .3; use; wait 3");
        assertTrue(rules.getLamp().isBurning());
        play("wait 4");
        assertTrue(rules.getField().isLit(-60, 30), "all of the town is lit");
        play("at 2.4 1 -61.2; wait .3; use; wait 4");
        assertFalse(rules.getField().isLit(-60, 30), "the lever brings the fog back");
    }

    @Test
    void aBeamWakesTheWayToTheDunes() {
        enter("mirror west");
        assertFalse(rules.getField().isLit(-44, -47));
        play("at -18.2 .1 -45.8; wait .2; " + "use; wait .3; ".repeat(6) + "wait 3");
        assertTrue(rules.getField().isLit(-44, -47));
        play("go -20 -44; go -23 -47; go -38 -47.2; go -54 -47; wait .2");
    }

    @Test
    void theLighthouseCanBeClimbed() {
        enter("north west");
        StringBuilder plan = new StringBuilder("at 1.5 1.2 -61.2; wait .2; ");
        for (float t = .015f; t < 1; t += .012f) {
            float a = -FastMath.HALF_PI + .35f + 3 * FastMath.TWO_PI * t;
            float r = 3.3f - 1.2f * (float) Math.pow(t, .8) + 1;
            plan.append(String.format("go %.2f %.2f; ", FastMath.cos(a) * r, -66 - FastMath.sin(a) * r));
        }
        play(plan + "wait .1");
        assertTrue(player.getPosition().y > 19, () -> "at " + player.getPosition());
    }

    @Test
    void theBandPlaysWithHim() {
        enter("north east");
        play("at 29.5 1.2 -37; wait .2; conduct; wait 1");
        assertTrue(session.getQuests().isComplete("band"));
        play("jump 27.2 -34.4; go 26.1 -32; wait .3");
        found("band");
    }

    @Test
    void theFlightLeadsAroundTheTown() {
        enter("west");
        Vector3f flower = session.getLevel().getMarkers().stream().filter(m -> m.kind().equals("glowflower")).findFirst().orElseThrow().position();
        run.play(String.format("at %.2f %.2f %.2f; rings flight", flower.x, flower.y + .1f, flower.z), 80);
        assertTrue(session.getQuests().isComplete("flight"), () -> session.getQuests().getDone("flight") + " rings, at " + player.getPosition());
    }

    @Test
    void friendsMoveInWhenTheirWorldIsDone() {
        Progress progress = Progress.withAllAbilities();
        enter(progress);
        assertEquals(0, friends());
        for (int i = 0; i < 5; i++) {
            progress.getWorld(World.MANGO_COVE.getLevel()).getLanterns().add("test " + i);
        }
        enter(progress);
        assertEquals(1, friends());
    }

    private long friends() {
        return session.getEntities().stream().filter(Friend.class::isInstance).count();
    }

    @Test
    void theLevelIsComplete() {
        enter();
        Set<String> names = new TreeSet<>();
        Set<String> worlds = new TreeSet<>();
        int mangoes = 0;
        for (Level.Marker m : session.getLevel().getMarkers()) {
            switch (m.kind()) {
                case "lantern" -> names.add(m.text("id", ""));
                case "travel" -> worlds.add(m.text("world", ""));
                case "mango" -> mangoes++;
                default -> {
                    // counted elsewhere
                }
            }
        }
        assertEquals(10, names.size(), names::toString);
        assertEquals(World.values().length - 3, worlds.size(), "a balloon for every other world, the boat for the beach and the toy chest");
        assertTrue(mangoes >= 100, mangoes + " mangoes");
    }

    /** Puts him to every mango and chime in a lit town: there has to be a floor below, and nothing around that pushes him away. */
    @Test
    void everythingToCollectHasAFloor() {
        Progress progress = Progress.withAllAbilities();
        progress.getWorld(LEVEL).getNotes().put("lighthouse", "on");
        enter(progress);
        play("wait 3");
        List<String> bad = new ArrayList<>();
        for (Level.Marker m : session.getLevel().getMarkers()) {
            boolean overFog = m.position().z < -13 && m.position().z > -24 && m.position().x < -46;
            if ((m.kind().equals("mango") || m.kind().equals("chime")) && !overFog) {
                Vector3f p = m.position().add(0, -.8f, 0);
                player.place(p, 0);
                run.play("wait .5", 1);
                Vector3f now = player.getPosition();
                if (now.y < p.y - 1.2f || FastMath.sqr(now.x - p.x) + FastMath.sqr(now.z - p.z) > .1f) {
                    bad.add(m.kind() + " at " + p + " leaves him at " + now);
                }
            }
        }
        assertTrue(bad.isEmpty(), bad::toString);
        assertTrue(session.getQuests().isComplete("chimes"));
    }

    /** With more lights an object is drawn in a second pass, which the shadows of the moon do not support. */
    @Test
    void fewLightsReachEachObject() {
        enter("west", "north west", "north east", "east", "jetty", "berth", "mirror west", "mirror east", "dunes", "clouds", "far west");
        Node scene = session.getScene();
        scene.addLight(new DirectionalLight());                // the moon
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("travel")) {                   // all balloons are lit at the end of the game
                scene.addLight(new com.jme3.light.PointLight(m.position().add(0, 2.6f, 0), com.jme3.math.ColorRGBA.White, 9));
            }
        }
        run.play("wait 1", 2);
        session.update(.016f, in -> { }, 0);
        scene.updateGeometricState();
        List<String> tooMany = new ArrayList<>();
        TempVars vars = TempVars.get();
        for (Geometry g : scene.descendantMatches(Geometry.class)) {
            int count = 0;
            for (Light light : g.getWorldLightList()) {
                count += light.intersectsBox((BoundingBox) g.getWorldBound(), vars) ? 1 : 0;
            }
            if (count > DaylightState.LIGHTS_PER_PASS && !(g instanceof ParticleEmitter)) {//lightState.LIGHTS_PER_PASS) {
                tooMany.add(g.getParent().getName() + "/" + g.getName() + " has " + count);
            }
        }
        vars.release();
        assertTrue(tooMany.isEmpty(), () -> "Too many lights: " + tooMany);
    }
}
