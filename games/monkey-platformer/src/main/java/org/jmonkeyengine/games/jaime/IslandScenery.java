package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jmonkeyengine.games.shared.level.LevelLoader;
import org.jmonkeyengine.games.shared.world.CoarseShapes;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.GrassField;

/** Loads the levels that were made by the art scripts, and lights them. */
final class IslandScenery {

    /** The kinds of ground whose first layer is grass. */
    private static final Set<String> MEADOWS = Set.of("Nature/Ground", "Temple/Ground", "Monastery/Ground");
    private static final String GRASS = "Nature/Grass";
    /** The radius of the basket of a travel lantern, with room for blades that lean over. */
    private static final float BASKET = 1.3f;

    private IslandScenery() {
    }

    /**
     * Loads a level with everything that stands in it, and grows the grass.
     *
     * @param assets the asset manager
     * @param name for example "MangoCove"
     * @param quality how much detail there is in the distance
     * @param camera the camera of the player
     * @return the scene, with its gameplay markers
     */
    static Node load(AssetManager assets, String name, Quality quality, Camera camera) {
        LevelLoader loader = new LevelLoader(assets);
        loader.setFarModels(true);
        org.jmonkeyengine.games.shared.level.Level level = loader.load("Levels/" + name + "/" + name + ".gltf");
        List<Geometry> terrain = new ArrayList<>();
        for (Geometry g : level.getColliders()) {
            if (g.getMaterial().getName() != null && MEADOWS.contains(g.getMaterial().getName())) {
                terrain.add(g);
            }
        }
        CoarseShapes.add(level.getScene());
        Geometry tuft = firstGeometry(loader.loadModel("Models/Nature/GrassTuft.gltf"));
        Geometry farTuft = firstGeometry(loader.loadModel("Models/Nature/GrassTuft_Far.gltf"));
        GrassField grass = new GrassField(tuft.getMesh(), farTuft.getMesh(), loader.material(GRASS, true));
        grass.setDistances(camera, quality.getGrassDetailDistance(), quality.getGrassDistance());
        level.getScene().depthFirstTraversal(s -> {
            if ("travel".equals(s.getUserData("kind"))) {
                grass.keepFree(s.getWorldTranslation(), BASKET);
            }
        });
        level.getScene().attachChild(grass.grow(terrain));
        return level.getScene();
    }

    /**
     * Makes sun, sky, sea, shadows and post effects for a level.
     *
     * @param seaLevel the height of the sea; negative infinity for a level without one
     * @param picture what the player has chosen
     * @return the state to attach
     */
    static DaylightState daylight(float seaLevel, PictureSettings picture) {
        DaylightState daylight = new DaylightState(picture);
        if (Float.isInfinite(seaLevel)) {
            daylight.setSeaEnabled(false);
        } else {
            daylight.setSeaHeight(seaLevel);
        }
        return daylight;
    }

    private static Geometry firstGeometry(Node model) {
        List<Geometry> found = model.descendantMatches(Geometry.class);
        return found.get(0);
    }
}
