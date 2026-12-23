package org.jmonkeyengine.games.shared.monkey;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns the parts of a model whose material is named "Mist" into real mist, without an edge and with slow billows.
 *
 * <pre>model.addControl(new Mist(assetManager));</pre>
 *
 * The model then casts no shadow. Without this control such parts are plain and half transparent, which is the cheap version for slow machines.
 */
public class Mist extends AbstractControl {
    private static final int LAYERS = 10;

    private final Material material;
    private final Material core;
    private final List<Geometry> plain = new ArrayList<>();
    private final List<Geometry> layers = new ArrayList<>();
    private float density = 1;

    /**
     * Mist that is there in full.
     *
     * @param assetManager loads Materials/Creatures/Mist.j3m
     */
    public Mist(AssetManager assetManager) {
        material = assetManager.loadMaterial("Materials/Creatures/Mist.j3m");
        core = material.clone();
        core.setBoolean("Core", true);
        core.getAdditionalRenderState().setColorWrite(false);
        core.getAdditionalRenderState().setDepthWrite(true);
    }

    /**
     * Lets the mist dissolve or gather.
     *
     * @param density 1 is all of it, 0 is none
     */
    public void setDensity(float density) {
        if (density != this.density) {
            this.density = density;
            material.setFloat("Density", density);
            core.setFloat("Density", density);
            show();
        }
    }

    /**
     * How much mist there is.
     *
     * @return 0 to 1
     */
    public float getDensity() {
        return density;
    }

    @Override
    public void setSpatial(Spatial model) {
        for (Geometry g : layers) {
            g.removeFromParent();
        }
        for (Geometry g : plain) {
            g.setCullHint(Spatial.CullHint.Inherit);
        }
        layers.clear();
        plain.clear();
        super.setSpatial(model);
        if (model == null) {
            return;
        }
        model.depthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry g) {
                if ("Mist".equals(g.getMaterial().getName())) {
                    plain.add(g);
                }
            }
        });
        // light passes through mist, and shadows of the parts that it wears would lie on it with hard edges
        model.setShadowMode(RenderQueue.ShadowMode.Receive);
        for (Geometry g : plain) {
            // the middle comes first, so that the far side of the mist and what is stuck to it stay hidden
            attach(g, g.getMesh(), core);
            attach(g, Fur.layered(g.getMesh(), LAYERS), material);
        }
        show();
    }

    private void attach(Geometry original, Mesh mesh, Material material) {
        Geometry g = new Geometry(original.getName() + "Mist", mesh);
        g.setLocalTransform(original.getLocalTransform());
        g.setMaterial(material);
        g.setQueueBucket(RenderQueue.Bucket.Transparent);
        g.setShadowMode(RenderQueue.ShadowMode.Off);
        g.setModelBound(original.getMesh().getBound().clone());
        original.getParent().attachChild(g);
        layers.add(g);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        show();
    }

    private void show() {
        for (Geometry g : layers) {
            g.setCullHint(isEnabled() && density > 0 ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        }
        for (Geometry g : plain) {
            g.setCullHint(isEnabled() ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        }
    }

    @Override
    protected void controlUpdate(float tpf) {
        // everything happens on the graphics card
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // everything happens on the graphics card
    }
}
