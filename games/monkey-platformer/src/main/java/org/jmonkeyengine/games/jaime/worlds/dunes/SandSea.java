package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import org.jmonkeyengine.games.jaime.world.Level;

/** Dunes that wander like slow waves. Nobody can walk on them, but the sand glider rides them. */
final class SandSea {

    /** Direction, length and height of each wave, and how far it wanders in a second. */
    private static final float[][] WAVES = {{.35f, .94f, 31, 1.55f, 3.4f}, {-.62f, .78f, 21, .85f, 2.6f}, {.97f, .26f, 43, .8f, 2.1f}};
    private static final float SHORE = 11;
    private static final float CELL = 1.25f;

    private final Vector3f center;
    private final float halfX;
    private final float halfZ;
    private float time;
    private Geometry geometry;
    private FloatBuffer positions;
    private FloatBuffer normals;
    private int columns;
    private int rows;

    SandSea(Level.Marker m) {
        center = m.position();
        halfX = m.number("width", 100) / 2;
        halfZ = m.number("depth", 80) / 2;
    }

    void step(float dt) {
        time += dt;
    }

    /** How far a place is from the shore; negative on land. */
    float depth(float x, float z) {
        return Math.min(halfX - Math.abs(x - center.x), halfZ - Math.abs(z - center.z));
    }

    private float calm(float x, float z) {
        float t = FastMath.clamp(depth(x, z) / SHORE, 0, 1);
        return t * t * (3 - 2 * t);
    }

    float height(float x, float z) {
        return height(x, z, time);
    }

    private float height(float x, float z, float now) {
        float h = 0;
        for (float[] w : WAVES) {
            float phase = FastMath.TWO_PI / w[2] * (x * w[0] + z * w[1] - w[4] * now);
            // steeper on the lee side, as real dunes are
            h += w[3] * FastMath.sin(phase + .45f * FastMath.sin(phase));
        }
        return center.y + calm(x, z) * h;
    }

    Vector3f normal(float x, float z) {
        return normal(x, z, time);
    }

    private Vector3f normal(float x, float z, float now) {
        float e = .3f;
        return new Vector3f(height(x - e, z, now) - height(x + e, z, now), 2 * e, height(x, z - e, now) - height(x, z + e, now)).normalizeLocal();
    }

    Geometry build(Material sand) {
        columns = Math.round(halfX * 2 / CELL) + 1;
        rows = Math.round(halfZ * 2 / CELL) + 1;
        positions = BufferUtils.createVector3Buffer(columns * rows);
        normals = BufferUtils.createVector3Buffer(columns * rows);
        FloatBuffer colors = BufferUtils.createFloatBuffer(columns * rows * 4);
        for (int i = 0; i < columns * rows; i++) {
            colors.put(0).put(1).put(0).put(1);                // all sand, see MatDefs/Nature/Ground
        }
        colors.flip();
        int[] index = new int[(columns - 1) * (rows - 1) * 6];
        int at = 0;
        for (int r = 0; r < rows - 1; r++) {
            for (int c = 0; c < columns - 1; c++) {
                int v = r * columns + c;
                for (int corner : new int[]{v, v + columns, v + 1, v + 1, v + columns, v + columns + 1}) {
                    index[at++] = corner;
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.setBuffer(VertexBuffer.Type.Normal, 3, normals);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, colors);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index);
        geometry = new Geometry("Sand sea", mesh);
        geometry.setMaterial(sand);
        geometry.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        geometry.setUserData("collide", false);
        show(0);
        mesh.updateBound();
        geometry.setModelBound(mesh.getBound().transform(com.jme3.math.Transform.IDENTITY));
        return geometry;
    }

    /** Draws the dunes as they are at the moment that is shown, which lies a little before the last step. */
    void show(float behind) {
        float now = time - behind;
        positions.clear();
        normals.clear();
        float[] heights = new float[(columns + 2) * (rows + 2)];
        for (int r = 0; r < rows + 2; r++) {
            for (int c = 0; c < columns + 2; c++) {
                heights[r * (columns + 2) + c] = height(center.x - halfX + (c - 1) * CELL, center.z - halfZ + (r - 1) * CELL, now);
            }
        }
        Vector3f n = new Vector3f();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                int k = (r + 1) * (columns + 2) + c + 1;
                positions.put(center.x - halfX + c * CELL).put(heights[k]).put(center.z - halfZ + r * CELL);
                n.set(heights[k - 1] - heights[k + 1], 2 * CELL, heights[k - columns - 2] - heights[k + columns + 2]).normalizeLocal();
                normals.put(n.x).put(n.y).put(n.z);
            }
        }
        positions.flip();
        normals.flip();
        geometry.getMesh().getBuffer(VertexBuffer.Type.Position).updateData(positions);
        geometry.getMesh().getBuffer(VertexBuffer.Type.Normal).updateData(normals);
    }
}
