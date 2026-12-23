package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.Random;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;

/** The pieces of ice that has just broken. They fly, tumble, bounce and vanish, all drawn as one object. */
final class Shards extends Entity {

    private static final float LIFE = 2.2f;
    private static final float VANISH = .7f;                    // how long they take to become small at the end
    private static final float GRAVITY = 16;
    private static final int CORNERS = 12;                      // four triangles
    private static final int[] FACES = {0, 2, 1, 0, 1, 3, 1, 2, 3, 2, 0, 3};

    private static final class Shard {
        final Vector3f at = new Vector3f();
        final Vector3f before = new Vector3f();
        final Vector3f velocity = new Vector3f();
        final Vector3f axis = new Vector3f();
        final Vector3f[] corners = new Vector3f[4];
        float spin;
        float angle;
    }

    private final Shard[] shards;
    private final float floor;
    private final Mesh mesh = new Mesh();
    private float age;

    /**
     * @param push where the thing that broke it was going, and how fast
     */
    Shards(AssetManager assets, Vector3f middle, Vector3f extent, Vector3f push) {
        // its own dice, so that the look does not change how the level plays
        Random random = new Random(Float.floatToIntBits(middle.x) * 31L + Float.floatToIntBits(middle.z));
        float volume = 8 * extent.x * extent.y * extent.z;
        shards = new Shard[Math.round(FastMath.clamp(volume * 2, 30, 90))];
        float size = FastMath.clamp(FastMath.pow(volume / shards.length, 1 / 3f) * 1.3f, .3f, 1.3f);
        boolean plate = extent.y < Math.min(extent.x, extent.z);
        floor = plate ? Float.NEGATIVE_INFINITY : middle.y - extent.y;      // what lay on a hole falls into it
        for (int i = 0; i < shards.length; i++) {
            Shard s = shards[i] = new Shard();
            Vector3f out = new Vector3f(side(random), side(random), side(random));
            s.at.set(middle).addLocal(out.x * extent.x, out.y * extent.y, out.z * extent.z);
            s.before.set(s.at);
            s.velocity.set(push).multLocal(.4f + .7f * random.nextFloat());
            s.velocity.addLocal(side(random) * 3, (plate ? 1 : 2.5f) + side(random) * 2.5f, side(random) * 3);
            s.axis.set(side(random), side(random), side(random)).normalizeLocal();
            s.spin = 3 + 7 * random.nextFloat();
            float mine = size * (.35f + .85f * random.nextFloat() * random.nextFloat());
            s.corners[0] = new Vector3f(-.5f, -.4f, -.3f + .2f * side(random)).multLocal(mine);
            s.corners[1] = new Vector3f(.6f, -.35f + .2f * side(random), -.2f).multLocal(mine);
            s.corners[2] = new Vector3f(.1f * side(random), 1.1f, 0).multLocal(mine);
            s.corners[3] = new Vector3f(.2f * side(random), -.1f, .45f).multLocal(mine);
        }
        for (Type type : new Type[] {Type.Position, Type.Normal}) {
            VertexBuffer b = new VertexBuffer(type);
            b.setupData(Usage.Stream, 3, VertexBuffer.Format.Float, BufferUtils.createFloatBuffer(shards.length * CORNERS * 3));
            mesh.setBuffer(b);
        }
        float[] shade = new float[shards.length * CORNERS * 4];     // no hollows, no second colour, and each a little different
        for (int i = 0; i < shade.length; i += 4) {
            shade[i] = 1;
            shade[i + 2] = (i / (CORNERS * 4) * 7 % 10) / 9f;
            shade[i + 3] = 1;
        }
        mesh.setBuffer(Type.Color, 4, shade);
        int[] index = new int[shards.length * CORNERS];
        for (int i = 0; i < index.length; i++) {
            index[i] = i;
        }
        mesh.setBuffer(Type.Index, 3, index);
        fill(1);
        Geometry g = new Geometry("Shards", mesh);
        g.setMaterial(assets.loadMaterial("Materials/Frost/Ice.j3m"));
        g.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(g);
    }

    private static float side(Random random) {
        return random.nextFloat() * 2 - 1;
    }

    @Override
    public void step(Session session, float dt) {
        age += dt;
        if (age > LIFE) {
            remove();
            return;
        }
        for (Shard s : shards) {
            s.before.set(s.at);
            s.velocity.y -= GRAVITY * dt;
            s.at.addLocal(s.velocity.x * dt, s.velocity.y * dt, s.velocity.z * dt);
            s.angle += s.spin * dt;
            if (s.at.y < floor && s.velocity.y < 0) {
                s.at.y = floor;
                s.velocity.multLocal(.55f, -.3f, .55f);
                s.spin *= .5f;
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        fill(alpha);
    }

    private void fill(float alpha) {
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        FloatBuffer normals = mesh.getFloatBuffer(Type.Normal);
        positions.clear();
        normals.clear();
        float scale = FastMath.clamp((LIFE - age) / VANISH, 0, 1);
        Quaternion turn = new Quaternion();
        Vector3f at = new Vector3f();
        Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        for (Shard s : shards) {
            turn.fromAngleNormalAxis(s.angle, s.axis);
            at.interpolateLocal(s.before, s.at, alpha);
            for (int i = 0; i < p.length; i++) {
                turn.mult(s.corners[i], p[i]).multLocal(scale).addLocal(at);
            }
            for (int f = 0; f < FACES.length; f += 3) {
                Vector3f a = p[FACES[f]];
                Vector3f b = p[FACES[f + 1]];
                Vector3f c = p[FACES[f + 2]];
                Vector3f n = b.subtract(a).crossLocal(c.subtract(a)).normalizeLocal();
                for (Vector3f v : new Vector3f[] {a, b, c}) {
                    positions.put(v.x).put(v.y).put(v.z);
                    normals.put(n.x).put(n.y).put(n.z);
                }
            }
        }
        positions.flip();
        normals.flip();
        mesh.getBuffer(Type.Position).updateData(positions);
        mesh.getBuffer(Type.Normal).updateData(normals);
        mesh.updateBound();
        for (com.jme3.scene.Spatial g : node.getChildren()) {
            g.updateModelBound();
        }
    }
}
