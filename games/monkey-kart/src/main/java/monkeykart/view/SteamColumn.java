package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;

/** Steam, smoke or molten rock that shoots up. It is made of two tubes, one inside the other. */
final class SteamColumn {

    private static final int SIDES = 20;
    private static final int RINGS = 12;

    private final Node node = new Node("Steam");
    private final Material material;

    /**
     * @param foot the radius at the ground
     * @param top the radius at the upper end
     * @param glow how much of it is lit from below, from 0 to 1
     * @param speed how many of its heights it rises in a second
     */
    SteamColumn(AssetManager assets, float foot, float top, float height, ColorRGBA color, ColorRGBA below, float glow, float speed) {
        material = Blending.load(assets, "Materials/Steam.j3m");
        material.setColor("Color", color);
        material.setColor("Foot", below);
        material.setFloat("Glow", glow);
        material.setFloat("Speed", speed);
        for (float part : new float[]{1f, 0.6f}) {
            Geometry tube = new Geometry("Steam", tube(foot * part, top * part, height * (0.7f + 0.3f * part), part).build(false));
            tube.setMaterial(material);
            tube.setQueueBucket(Bucket.Transparent);
            tube.setShadowMode(ShadowMode.Off);
            node.attachChild(tube);
        }
    }

    private static MeshData tube(float foot, float top, float height, float shift) {
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int r = 0; r <= RINGS; r++) {
            float t = r / (float) RINGS;
            float radius = foot + (top - foot) * FastMath.pow(t, 0.7f);
            for (int s = 0; s <= SIDES; s++) {
                float angle = s * FastMath.TWO_PI / SIDES;
                normal.set(FastMath.cos(angle), 0f, FastMath.sin(angle));
                position.set(normal.x * radius, t * height, normal.z * radius);
                data.vertex(position, normal, s / (float) SIDES + shift, t);
            }
        }
        int row = SIDES + 1;
        for (int r = 0; r < RINGS; r++) {
            for (int s = 0; s < SIDES; s++) {
                int i = r * row + s;
                data.quad(i, i + row, i + row + 1, i + 1);
            }
        }
        return data;
    }

    /** Lets wind bend it, by some metres at the upper end. */
    void lean(float x, float z) {
        material.setVector2("Lean", new Vector2f(x, z));
        for (Spatial tube : node.getChildren()) {
            BoundingBox straight = (BoundingBox) ((Geometry) tube).getMesh().getBound();
            Vector3f middle = straight.getCenter().add(x / 2f, 0f, z / 2f);
            tube.setModelBound(new BoundingBox(middle, straight.getXExtent() + Math.abs(x) / 2f, straight.getYExtent(),
                    straight.getZExtent() + Math.abs(z) / 2f));
        }
    }

    Node node() {
        return node;
    }

    /** @param height how high it stands, from 0 to 1 */
    void set(float height, float strength) {
        boolean isVisible = height > 0.01f && strength > 0.01f;
        node.setCullHint(isVisible ? CullHint.Inherit : CullHint.Always);
        if (isVisible) {
            material.setFloat("Height", height);
            material.setFloat("Strength", strength);
        }
    }
}
