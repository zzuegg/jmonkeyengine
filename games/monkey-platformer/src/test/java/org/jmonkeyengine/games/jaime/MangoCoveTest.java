package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.system.JmeSystem;
import java.util.List;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.Test;

/** Checks without graphics that the first island can be played to the end. */
class MangoCoveTest {

    @Test
    void everythingCanBeReached() {
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        Level level = new Level(new LevelLoader(assets).load("Levels/MangoCove/MangoCove.gltf").getScene());
        Explorer explorer = new Explorer(level);
        assertEquals(7, explorer.getGoals().stream().filter(g -> g.lantern).count());
        explorer.run(20_000_000);
        List<Explorer.Goal> missed = explorer.getGoals().stream().filter(g -> !g.reached).toList();
        List<?> traps = explorer.findTraps();
        assertTrue(missed.isEmpty(), () -> "Out of reach: " + missed);
        assertTrue(traps.isEmpty(), () -> "No way back from " + traps);
        assertTrue(explorer.getHoles().isEmpty(), () -> "Fell through the ground at " + explorer.getHoles());
    }
}
