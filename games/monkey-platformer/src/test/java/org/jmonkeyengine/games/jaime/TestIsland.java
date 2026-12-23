package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeSystem;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** Mango Cove without graphics. All tests share one asset manager, so that the big meshes are in memory only once. */
public final class TestIsland {

    private static final AssetManager ASSETS = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());

    private TestIsland() {
    }

    /** Only the ground and the markers. */
    public static Level level() {
        return new Level(new LevelLoader(ASSETS).load("Levels/MangoCove/MangoCove.gltf").getScene());
    }

    /** The island with everything that lives there, and nobody who reads the messages. */
    public static Session session(Level level) {
        return new Session(ASSETS, level, WorldRules.of("MangoCove"), new Camera(640, 360), new Sounds(ASSETS, true), new Session.Messages() {
            @Override
            public void lantern(String title) {
                // nobody watches
            }

            @Override
            public void hint(String text) {
                // nobody watches
            }
        });
    }
}
