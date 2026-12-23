package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.system.JmeSystem;
import java.util.List;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.junit.jupiter.api.Test;

/** Explores the Clockwork Carnival without doubles and abilities. ClockworkCarnivalTest tries what needs those. */
class CarnivalWalkTest {

    @Test
    void everythingElseCanBeReached() {
        AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        Level level = new Level(new LevelLoader(assets).load("Levels/ClockworkCarnival/ClockworkCarnival.gltf").getScene());
        level.getMarkers().removeIf(m -> m.kind().equals("lantern")
                || m.kind().equals("chime") && List.of(3f, 4f).contains(m.number("note", 0)));
        Explorer explorer = new Explorer(level);
        explorer.run(10_000_000);
        List<Explorer.Goal> missed = explorer.getGoals().stream().filter(g -> !g.reached).toList();
        List<?> traps = explorer.findTraps();
        assertTrue(missed.isEmpty(), () -> "Out of reach: " + missed);
        assertTrue(traps.isEmpty(), () -> "No way back from " + traps);
        assertTrue(explorer.getHoles().isEmpty(), () -> "Fell through the ground at " + explorer.getHoles());
    }
}
