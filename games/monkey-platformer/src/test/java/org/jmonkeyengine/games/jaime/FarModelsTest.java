package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.jmonkeyengine.games.shared.world.InstanceCulling;
import org.junit.jupiter.api.Test;

/** Models with a light version for the distance say so, and nobody looks for those that are not there. */
class FarModelsTest {

    @Test
    void modelsTellWhetherTheyHaveOne() throws IOException {
        int found = 0;
        for (String folder : List.of("src/main/resources/Models", "../shared/src/main/resources/Models")) {
            try (Stream<Path> files = Files.walk(Path.of(folder))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".gltf") && !f.toString().endsWith("_Far.gltf")).toList()) {
                    boolean there = Files.exists(Path.of(file.toString().replace(".gltf", "_Far.gltf")));
                    assertEquals(there, Files.readString(file).contains("\"far\":true"), file.toString());
                    found += there ? 1 : 0;
                }
            }
        }
        assertTrue(found > 40, "found " + found);
    }

    @Test
    void loadsThemWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                if (entry.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(entry.getMessage() + " " + Arrays.toString(entry.getParameters()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(DesktopAssetManager.class.getName());
        logger.addHandler(handler);
        List<Spatial> far = new ArrayList<>();
        try {
            AssetManager assets = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
            LevelLoader loader = new LevelLoader(assets);
            loader.setFarModels(true);
            loader.load("Levels/MangoCove/MangoCove.gltf").getScene().depthFirstTraversal(s -> {
                if (Integer.valueOf(InstanceCulling.FAR).equals(s.getUserData(InstanceCulling.DETAIL))) {
                    far.add(s);
                }
            });
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(List.of(), warnings);
        assertTrue(!far.isEmpty(), "light versions are in the level");
    }
}
