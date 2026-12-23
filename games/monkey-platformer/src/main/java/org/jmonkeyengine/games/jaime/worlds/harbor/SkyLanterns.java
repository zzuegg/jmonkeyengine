package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Random;

/** Many paper lanterns that rise from the harbor and drift out to sea. All are one mesh, moved once per step. */
final class SkyLanterns {

    private static final int SIDES = 10;
    /** Half widths and heights of the rings of a lantern, from the open bottom to the round top. */
    private static final float[][] RINGS = {{.23f, -.42f}, {.37f, .05f}, {.35f, .34f}, {.19f, .47f}, {.001f, .50f}};
    private static final int POINTS = RINGS.length * (SIDES + 1);

    private final Vector3f[] from;
    private final float[] late;
    private final float[] speed;
    private final float[] shape = new float[POINTS * 3];
    private final FloatBuffer positions;
    private final Mesh mesh = new Mesh();
    private final Geometry geometry = new Geometry("Sky lanterns", mesh);

    SkyLanterns(AssetManager assets, int count) {
        Random random = new Random(90);
        from = new Vector3f[count];
        late = new float[count];
        speed = new float[count];
        for (int i = 0; i < count; i++) {
            // the first ones from the square, the others from all over the town
            float spread = Math.min(1, .15f + (float) i / Math.min(count, 60));
            from[i] = new Vector3f((random.nextFloat() - .5f) * 76 * spread, -.6f, 4 - random.nextFloat() * 46 * spread);
            late[i] = 14f * i / count + random.nextFloat();
            speed[i] = 1.5f + .7f * random.nextFloat();
        }
        for (int r = 0; r < RINGS.length; r++) {
            for (int s = 0; s <= SIDES; s++) {
                int p = (r * (SIDES + 1) + s) * 3;
                float a = s * FastMath.TWO_PI / SIDES;
                shape[p] = RINGS[r][0] * FastMath.sin(a);
                shape[p + 1] = RINGS[r][1];
                shape[p + 2] = RINGS[r][0] * FastMath.cos(a);
            }
        }
        positions = BufferUtils.createFloatBuffer(count * POINTS * 3);
        FloatBuffer normals = BufferUtils.createFloatBuffer(count * POINTS * 3);
        IntBuffer index = BufferUtils.createIntBuffer(count * (RINGS.length - 1) * SIDES * 6);
        Vector3f n = new Vector3f();
        for (int i = 0; i < count; i++) {
            for (int p = 0; p < POINTS; p++) {
                n.set(shape[p * 3], shape[p * 3 + 1] * .5f, shape[p * 3 + 2]).normalizeLocal();
                normals.put(n.x).put(n.y).put(n.z);
            }
            for (int r = 0; r < RINGS.length - 1; r++) {
                for (int s = 0; s < SIDES; s++) {
                    int a = i * POINTS + r * (SIDES + 1) + s;
                    int b = a + SIDES + 1;
                    index.put(a).put(a + 1).put(b + 1).put(a).put(b + 1).put(b);
                }
            }
        }
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.getBuffer(Type.Position).setUsage(VertexBuffer.Usage.Stream);
        mesh.setBuffer(Type.Normal, 3, normals.flip());
        mesh.setBuffer(Type.Index, 3, index.flip());
        mesh.setBound(new BoundingBox(new Vector3f(0, 40, 0), 90, 60, 140));
        geometry.updateModelBound();
        geometry.setShadowMode(ShadowMode.Off);
        if (assets != null) {
            geometry.setMaterial(assets.loadMaterial("Materials/Harbor/SkyLantern.j3m"));
        }
        step(0, 0);
    }

    Geometry getGeometry() {
        return geometry;
    }

    /**
     * @param time in seconds since the first one was lit
     * @param lost in seconds since a storm took them all, or 0
     */
    void step(float time, float lost) {
        float away = 1 + lost * lost * .035f;
        geometry.setCullHint(time <= 0 ? Geometry.CullHint.Always : Geometry.CullHint.Inherit);
        for (int i = 0; i < from.length; i++) {
            float t = Math.max(0, time - late[i]);
            float size = Math.min(1, t * 1.4f);
            float rise = speed[i] * (t < 3 ? t * t / 6 : t - 1.5f);
            float x = from[i].x * away + .5f * FastMath.sin(t * .5f + i);
            float y = from[i].y + 1 + rise;
            float z = from[i].z * away + t * t * .012f + .4f * FastMath.sin(t * .37f + i * 2);
            int base = i * POINTS * 3;
            for (int p = 0; p < shape.length; p += 3) {
                positions.put(base + p, x + shape[p] * size);
                positions.put(base + p + 1, y + shape[p + 1] * size);
                positions.put(base + p + 2, z + shape[p + 2] * size);
            }
        }
        mesh.getBuffer(Type.Position).setUpdateNeeded();
    }
}
