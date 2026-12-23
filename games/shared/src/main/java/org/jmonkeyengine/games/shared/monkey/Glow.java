package org.jmonkeyengine.games.shared.monkey;

import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;

/**
 * Dims whatever shines on a model by itself, for example to let an ember imp go cold and turn to stone.
 *
 * <pre>Glow glow = new Glow(model);  glow.set(0);</pre>
 */
public final class Glow {
    private static final ColorRGBA STONE = new ColorRGBA(.30f, .36f, .42f, 1);

    private final List<Material> materials = new ArrayList<>();
    private final List<ColorRGBA> lights = new ArrayList<>();
    private float amount = 1;

    /**
     * Finds the shining materials. Each copy of a model needs its own.
     *
     * @param model a model with emissive materials
     */
    public Glow(Spatial model) {
        model.depthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry g) {
                MatParam light = g.getMaterial().getParam("Emissive");
                if (light != null && !materials.contains(g.getMaterial())) {
                    materials.add(g.getMaterial());
                    lights.add(((ColorRGBA) light.getValue()).clone());
                }
            }
        });
    }

    /**
     * Changes the light.
     *
     * @param amount 1 is as it was made, 0 is cold grey stone, more than 1 flares up
     */
    public void set(float amount) {
        if (amount == this.amount) {
            return;
        }
        this.amount = amount;
        float cold = 1 - Math.min(1, amount);
        for (int i = 0; i < materials.size(); i++) {
            ColorRGBA light = lights.get(i);
            materials.get(i).setColor("Emissive", new ColorRGBA(light.r * amount, light.g * amount, light.b * amount, light.a));
            materials.get(i).setColor("BaseColor", new ColorRGBA().interpolateLocal(ColorRGBA.White, STONE, cold));
        }
    }

    /**
     * The value last set.
     *
     * @return 1 until it is changed
     */
    public float get() {
        return amount;
    }
}
