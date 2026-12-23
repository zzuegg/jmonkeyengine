package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads models and gives them the game's materials. Models only name their materials, which
 * are Materials/&lt;name&gt;.j3m.
 */
final class Models {

    private final AssetManager assets;
    private final Map<String, Material> materials = new HashMap<>();

    Models(AssetManager assets) {
        this.assets = assets;
    }

    /** @return a new copy of a model */
    Spatial load(String name) {
        Spatial model = assets.loadModel(name);
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Geometry geometry = (Geometry) spatial;
                String material = geometry.getMaterial().getName();
                geometry.setMaterial(material(material));
            }
        });
        return model;
    }

    /** @return a material of the game, which all models share */
    Material material(String name) {
        return materials.computeIfAbsent(name, this::find);
    }

    /** Gives a model its own copy of one material, so that it can be changed. */
    static Material own(Spatial model, String material) {
        Material[] copy = new Material[1];
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Geometry geometry = (Geometry) spatial;
                if (material.equals(geometry.getMaterial().getName())) {
                    if (copy[0] == null) {
                        copy[0] = geometry.getMaterial().clone();
                    }
                    geometry.setMaterial(copy[0]);
                }
            }
        });
        return copy[0];
    }

    private Material find(String name) {
        Material material = Blending.load(assets, "Materials/" + name + ".j3m");
        material.setName(name);
        return material;
    }
}
