package monkeykart.view;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import monkeykart.race.Heist;

/** The golden mango: in a column of light on the road, in the air, or turning above whoever has it. */
final class HeistView {

    private static final float LYING_SIZE = 2.6f;
    private static final float CARRIED_SIZE = 1.25f;
    private static final float COLUMN_HEIGHT = 14f;
    private static final int SIDES = 32;
    private static final ColorRGBA GOLD = new ColorRGBA(1f, 0.56f, 0.05f, 1f);
    /** Darker, because the light of the evening would bleach it. */
    private static final ColorRGBA SKIN = new ColorRGBA(0.48f, 0.28f, 0.02f, 1f);

    private final Heist heist;
    private final Spatial mango;
    private final Spatial column;
    private final Material light;
    private final Vector3f shown = new Vector3f();
    private final Quaternion turn = new Quaternion();
    /** Jumps when somebody takes it. */
    private final Spring jump = new Spring(200f, 12f);
    private float size = LYING_SIZE;
    private float columnSize;
    private float time;
    private boolean started;

    HeistView(Models models, Node world, Heist heist) {
        this.heist = heist;
        mango = models.load("Models/Items/Mango.glb");
        Material skin = Models.own(mango, "MangoSkin");
        skin.setColor("BaseColor", SKIN);
        skin.setFloat("Metallic", 0.55f);
        skin.setFloat("Roughness", 0.24f);
        skin.setColor("Emissive", GOLD);
        skin.setFloat("EmissiveIntensity", 0.32f);
        mango.setShadowMode(ShadowMode.Cast);
        light = models.material("Wave").clone();
        column = new Geometry("Column", column());
        column.setMaterial(light);
        column.setQueueBucket(Bucket.Transparent);
        column.setShadowMode(ShadowMode.Off);
        world.attachChild(mango);
        world.attachChild(column);
    }

    /** @return an open tube of light, one metre in radius and height, which fades out towards the top */
    private static Mesh column() {
        FloatBuffer positions = BufferUtils.createFloatBuffer((SIDES + 1) * 6);
        FloatBuffer texture = BufferUtils.createFloatBuffer((SIDES + 1) * 4);
        for (int i = 0; i <= SIDES; i++) {
            float angle = FastMath.TWO_PI * i / SIDES;
            for (int k = 0; k < 2; k++) {
                positions.put(FastMath.cos(angle)).put(k).put(FastMath.sin(angle));
                // The material is transparent at both 0 and 1.
                texture.put(i / (float) SIDES).put(k == 0 ? 0.5f : 1f);
            }
        }
        positions.flip();
        texture.flip();
        Mesh mesh = new Mesh();
        mesh.setMode(Mesh.Mode.TriangleStrip);
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.TexCoord, 2, texture);
        mesh.updateBound();
        return mesh;
    }

    void taken() {
        jump.push(7f);
    }

    /** @return where it is drawn */
    Vector3f position() {
        return shown;
    }

    /** @param carrier where the kart that has it is drawn, or null */
    void update(float tpf, Vector3f carrier) {
        time += tpf;
        jump.update(tpf, 0f);
        boolean isLying = carrier == null && !heist.isFlying();
        mango.setCullHint(heist.winner() < 0 ? CullHint.Inherit : CullHint.Always);
        if (carrier != null) {
            // Where the race has it, but as smooth as the kart.
            shown.set(heist.position).subtractLocal(heist.carrier().position).addLocal(carrier);
        } else if (!started || isLying) {
            shown.set(heist.position);
        } else {
            // It moves on in the steps of the race, which are finer or coarser than the pictures.
            shown.interpolateLocal(heist.position, 1f - FastMath.exp(-35f * tpf));
        }
        started = true;
        float follow = 1f - FastMath.exp(-9f * tpf);
        size += ((isLying ? LYING_SIZE : CARRIED_SIZE) - size) * follow;
        float lift = Math.max(-0.4f, jump.value()) + (isLying ? 0.14f * FastMath.sin(time * 2.6f) : 0f);
        mango.setLocalTranslation(shown.x, shown.y + lift, shown.z);
        mango.setLocalScale(size);
        mango.setLocalRotation(turn.fromAngles(0.22f, time * (heist.isFlying() ? 11f : 2.2f), 0f));

        columnSize += ((isLying && heist.winner() < 0 ? 1f : 0f) - columnSize) * follow;
        column.setCullHint(columnSize > 0.02f ? CullHint.Inherit : CullHint.Always);
        column.setLocalTranslation(shown.x, shown.y - 1.1f, shown.z);
        column.setLocalScale(1.5f, COLUMN_HEIGHT, 1.5f);
        light.setFloat("Strength", columnSize * (0.32f + 0.08f * FastMath.sin(time * 3.4f)));
    }
}
