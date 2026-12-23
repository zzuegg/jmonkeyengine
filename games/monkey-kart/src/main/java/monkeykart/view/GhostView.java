package monkeykart.view;

import com.jme3.anim.AnimComposer;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import monkeykart.race.Ghost;
import org.jmonkeyengine.games.shared.monkey.Cast;

/** A kart of light that drives as in a recording. */
public final class GhostView {

    private static final ColorRGBA COLOR = new ColorRGBA(0.35f, 0.75f, 1f, 1f);
    private static final float STRENGTH = 0.42f;

    private final Ghost ghost;
    private final Ghost.Pose pose = new Ghost.Pose();
    private final Node node = new Node("Ghost");
    private final Material light;
    private final AnimComposer animations;
    private final Vector3f left = new Vector3f();
    private final Vector3f forward = new Vector3f();
    private final Quaternion rotation = new Quaternion();
    private float leaving;

    public GhostView(AssetManager assets, Ghost ghost, Driver driver) {
        this.ghost = ghost;
        light = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        light.setColor("Color", COLOR.clone());
        light.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        Spatial kart = new Models(assets).load("Models/Karts/Kart.glb");
        node.attachChild(kart);
        Cast.Member character = Cast.load(assets).get(driver.character);
        Spatial monkey = character.loadModel(assets);
        monkey.setLocalScale(0.92f * character.getKartScale());
        monkey.setLocalTranslation(((Node) kart).getChild("DriverSeat").getWorldTranslation().add(0f, -0.10f, 0f));
        node.attachChild(monkey);
        animations = KartView.findComposer(monkey);
        animations.setCurrentAction("Kart_Idle");
        node.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                // Skinning sets the number of bones on the material, which differs between models.
                spatial.setMaterial(light.clone());
            }
        });
        node.setQueueBucket(Bucket.Transparent);
        node.setShadowMode(ShadowMode.Off);
    }

    public Node node() {
        return node;
    }

    /** @param eye where the camera is */
    public void update(float tpf, float clock, Vector3f eye) {
        ghost.poseAt(clock, pose);
        node.setLocalTranslation(pose.position);
        forward.set(FastMath.sin(pose.yaw), 0f, FastMath.cos(pose.yaw));
        left.set(pose.up).crossLocal(forward).normalizeLocal();
        forward.set(left).crossLocal(pose.up);
        node.setLocalRotation(rotation.fromAxes(left, pose.up, forward));

        // Up close it would hide the road.
        float near = FastMath.clamp((eye.distance(pose.position) - 4f) / 5f, 0.12f, 1f);
        leaving = clock > ghost.duration() ? Math.min(1f, leaving + tpf) : 0f;
        float alpha = STRENGTH * near * (1f - leaving);
        node.setCullHint(alpha > 0.01f ? CullHint.Inherit : CullHint.Always);
        node.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                ((ColorRGBA) ((Geometry) spatial).getMaterial().getParamValue("Color")).a = alpha;
            }
        });
    }
}
