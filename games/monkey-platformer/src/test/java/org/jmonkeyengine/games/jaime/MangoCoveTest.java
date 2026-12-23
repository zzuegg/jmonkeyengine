package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.system.JmeSystem;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Checks without graphics that the first island can be played to the end. */
class MangoCoveTest {

    private AssetManager assets;
    private Level level;

    @BeforeEach
    void load() {
        assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        level = new Level(new LevelLoader(assets).load("Levels/MangoCove/MangoCove.gltf").getScene());
    }

    @Test
    void everythingCanBeReached() {
        Explorer explorer = new Explorer(level);
        assertEquals(9, explorer.getGoals().stream().filter(g -> g.marker.kind().equals("lantern")).count());
        explorer.run(20_000_000);
        List<Explorer.Goal> missed = explorer.getGoals().stream().filter(g -> !g.reached).toList();
        List<?> traps = explorer.findTraps();
        assertTrue(missed.isEmpty(), () -> "Out of reach: " + missed);
        assertTrue(traps.isEmpty(), () -> "No way back from " + traps);
        assertTrue(explorer.getHoles().isEmpty(), () -> "Fell through the ground at " + explorer.getHoles());
    }

    @Test
    void ringsCanBeFlown() {
        List<Level.Marker> rings = level.getMarkers().stream().filter(m -> m.kind().equals("ring"))
                .sorted(Comparator.comparingDouble(m -> m.number("order", 0))).toList();
        Level.Marker flower = level.getMarkers().stream().filter(m -> m.kind().equals("glowflower"))
                .min(Comparator.comparingDouble(m -> m.position().distance(level.getSpawn()))).orElseThrow();
        Pilot pilot = new Pilot(level, flower.position());
        for (Level.Marker ring : rings) {
            assertTrue(pilot.flyThrough(ring), () -> "Missed ring " + ring.number("order", 0) + ", now at " + pilot);
        }
    }

    /** With more lights an object is drawn in a second pass, which the shadows of the sun do not support. */
    @Test
    void fewLightsReachEachObject() {
        new Session(assets, level, WorldRules.of("MangoCove"), new Camera(640, 360), new Sounds(assets, true), new Session.Messages() {
            @Override
            public void lantern(String title) {
                // nobody watches
            }

            @Override
            public void hint(String text) {
                // nobody watches
            }
        });
        Node scene = level.getScene();
        scene.addLight(new DirectionalLight());                // the sun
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
