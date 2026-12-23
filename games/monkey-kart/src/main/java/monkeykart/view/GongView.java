package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import monkeykart.race.Gong;
import monkeykart.track.Track;

/** A gong on a bent pole that reaches over the road. It swings when it is hit. */
final class GongView {

    /** Where the ropes are tied, above the road. */
    private static final float HEIGHT = 4.75f;

    private final Node node = new Node("Gong");
    private final Gong gong;
    private final Spatial disc;
    private final Spring swing = new Spring(11f, 0.9f);
    /** The bridge that it stands on, or null. */
    private final Sinking bridge;
    private float ringing;

    GongView(AssetManager assets, Models models, Track track, Gong gong, Sinking bridge) {
        this.bridge = bridge;
        this.gong = gong;
        this.ringing = gong.ringing;
        float distance = gong.distance();
        float side = gong.side();
        Vector3f direction = track.direction(distance, new Vector3f());
        node.setLocalTranslation(gong.position);
        node.setLocalRotation(new Quaternion().lookAt(direction, Vector3f.UNIT_Y));

        disc = models.load("Models/Scenery/Gong.glb");
        TrackView.fogAll(disc, track.definition().theme);
        disc.setLocalTranslation(0f, HEIGHT, 0f);
        node.attachChild(disc);

        // The pole stands beyond the nearer fence. To the right of the road is -X here.
        float edge = Math.signum(side) * (track.barrier(distance) + 0.55f);
        float foot = side - edge;
        float base = track.roadHeight(distance, edge) - gong.position.y;
        MeshData pole = new MeshData();
        Vector3f last = null;
        int steps = 14;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            // First upwards, then over the road and a little beyond the ropes.
            Vector3f next = new Vector3f(foot * (1f - t * t * 1.12f),
                    base - 0.8f + (HEIGHT + 0.92f - base) * FastMath.sin(t * 2.0f) * 1.04f, 0f);
            if (last != null) {
                pole.tube(last, next.add(next.subtract(last).normalizeLocal().multLocal(0.05f)),
                        0.24f - 0.10f * t, 12, 0.4f);
            }
            last = next;
        }
        Geometry wood = new Geometry("Pole", pole.build(true));
        Material material = assets.loadMaterial("Materials/BridgeWood.j3m");
        TrackView.fog(material, track.definition().theme);
        wood.setMaterial(material);
        node.attachChild(wood);
        node.setShadowMode(ShadowMode.CastAndReceive);
    }

    Node node() {
        return node;
    }

    void update(float tpf) {
        if (gong.ringing < ringing) {
            swing.push(4.6f);
        }
        ringing = gong.ringing;
        if (bridge != null) {
            node.setLocalTranslation(gong.position.x, gong.position.y - bridge.depth(), gong.position.z);
            bridge.hide(node);
        }
        swing.update(tpf, 0f);
        disc.setLocalRotation(new Quaternion().fromAngles(-swing.value(), 0f, 0f));
    }
}
