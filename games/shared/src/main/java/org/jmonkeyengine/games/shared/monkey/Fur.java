package org.jmonkeyengine.games.shared.monkey;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.control.AbstractControl;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Real fur for the monkeys: layers of hair over every part whose material is named "Fur". A layer is an instance of
 * the part's own mesh, so each part costs one more draw call and no copy of its vertices, and it follows the skeleton.
 *
 * <pre>model.addControl(new Fur(assetManager, cam));</pre>
 *
 * Without this control, or beyond the distance at which it stops drawing, the model shows its plain fur texture, which
 * is the cheap version for slow machines. Lights and probes reach the fur; shadows do too when they come from a shadow
 * filter, not from a shadow renderer.
 */
public class Fur extends AbstractControl {
    /** Layers from near to far, and the distance up to which each is used, for a monkey of about one metre. */
    private static final int[] LAYERS = {24, 16, 10, 6};
    private static final float[] DISTANCE = {3, 6, 11, 20};

    private final Material material;
    private final Camera cam;
    private final float quality;
    private final List<Shells> shells = new ArrayList<>();

    /**
     * Fur in full quality.
     *
     * @param assetManager loads Materials/Monkey/Fur.j3m
     * @param cam the camera that decides how many layers are worth drawing
     */
    public Fur(AssetManager assetManager, Camera cam) {
        this(assetManager, cam, 1);
    }

    /**
     * Fur with fewer or more layers.
     *
     * @param assetManager loads Materials/Monkey/Fur.j3m
     * @param cam the camera that decides how many layers are worth drawing
     * @param quality factor on the number of layers, 0.5 is good for small screens
     */
    public Fur(AssetManager assetManager, Camera cam, float quality) {
        this(assetManager.loadMaterial("Materials/Monkey/Fur.j3m"), cam, quality);
    }

    private Fur(Material material, Camera cam, float quality) {
        this.material = material;
        this.cam = cam;
        this.quality = quality;
    }

    /**
     * The material of this model's fur, for wind, length or tint.
     *
     * @return the live instance
     */
    public Material getMaterial() {
        return material;
    }

    @Override
    public void setSpatial(Spatial model) {
        for (Shells s : shells) {
            s.geometry.removeFromParent();
        }
        shells.clear();
        super.setSpatial(model);
        if (model == null) {
            return;
        }
        List<Geometry> skins = new ArrayList<>();
        model.depthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry g) {
                if ("Fur".equals(g.getMaterial().getName()) && g.getMesh().getBuffer(Type.TexCoord3) != null) {
                    skins.add(g);
                }
            }
        });
        for (Geometry skin : skins) {
            Shells s = new Shells(skin);
            skin.getParent().attachChild(s.geometry);
            shells.add(s);
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        for (Shells s : shells) {
            s.geometry.setCullHint(enabled ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        }
    }

    @Override
    protected void controlUpdate(float tpf) {
        float size = Math.max(spatial.getWorldScale().y, 1e-3f);
        float distance = cam.getLocation().distance(spatial.getWorldTranslation()) * cam.getProjectionMatrix().m11
                / (2.4f * size);
        int level = 0;
        while (level < DISTANCE.length && distance > DISTANCE[level]) {
            level++;
        }
        for (Shells s : shells) {
            s.show(level);
        }
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // everything happens on the graphics card
    }

    private final class Shells {
        final Geometry geometry;
        final Mesh[] levels = new Mesh[LAYERS.length];

        Shells(Geometry skin) {
            for (int i = 0; i < levels.length; i++) {
                levels[i] = layered(skin.getMesh(), Math.max(4, Math.round(LAYERS[i] * quality)));
            }
            geometry = new Geometry(skin.getName() + "Shells", levels[0]);
            geometry.setLocalTransform(skin.getLocalTransform());
            geometry.setMaterial(material);
            geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
            geometry.setShadowMode(RenderQueue.ShadowMode.Off);
        }

        void show(int level) {
            boolean visible = isEnabled() && level < levels.length;
            geometry.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
            if (visible && geometry.getMesh() != levels[level]) {
                geometry.setMesh(levels[level]);
            }
        }
    }

    /** The same mesh, drawn once per layer. */
    private static Mesh layered(Mesh skin, int layers) {
        Mesh mesh = new Mesh();
        for (VertexBuffer b : skin.getBufferList()) {
            mesh.setBuffer(b);
        }
        FloatBuffer heights = BufferUtils.createFloatBuffer(layers);
        for (int i = 1; i <= layers; i++) {
            heights.put((i - .5f) / layers);
        }
        heights.flip();
        VertexBuffer layer = new VertexBuffer(Type.TexCoord8);
        layer.setupData(Usage.Static, 1, Format.Float, heights);
        layer.setInstanceSpan(1);
        mesh.setBuffer(layer);
        mesh.setMaxNumWeights(skin.getMaxNumWeights());
        mesh.updateCounts();
        mesh.updateBound();
        return mesh;
    }
}
