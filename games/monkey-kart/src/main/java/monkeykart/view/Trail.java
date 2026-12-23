package monkeykart.view;

import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** A ribbon that follows something and fades at its end. */
final class Trail {

    private static final int POINTS = 40;
    private static final float SPACING = 0.6f;

    private final Geometry geometry;
    private final Mesh mesh = new Mesh();
    private final Vector3f[] places = new Vector3f[POINTS];
    private final Vector3f[] sides = new Vector3f[POINTS];
    private final FloatBuffer positions = BufferUtils.createFloatBuffer(POINTS * 6);
    private final FloatBuffer texture = BufferUtils.createFloatBuffer(POINTS * 4);
    private final BoundingBox bounds = new BoundingBox();
    private int used;
    /** Distance travelled, so that the pattern stays in place on the ground. */
    private float travelled;

    Trail(Material material) {
        for (int i = 0; i < POINTS; i++) {
            places[i] = new Vector3f();
            sides[i] = new Vector3f();
        }
        ShortBuffer indices = BufferUtils.createShortBuffer((POINTS - 1) * 6);
        for (int i = 0; i < POINTS - 1; i++) {
            int a = i * 2;
            indices.put((short) a).put((short) (a + 1)).put((short) (a + 3));
            indices.put((short) a).put((short) (a + 3)).put((short) (a + 2));
        }
        indices.flip();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.TexCoord, 2, texture);
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.getBuffer(Type.Position).setUsage(Usage.Stream);
        mesh.getBuffer(Type.TexCoord).setUsage(Usage.Stream);
        geometry = new Geometry("Trail", mesh);
        geometry.setMaterial(material);
        geometry.setQueueBucket(Bucket.Transparent);
        geometry.setShadowMode(ShadowMode.Off);
        geometry.setCullHint(CullHint.Always);
    }

    Geometry geometry() {
        return geometry;
    }

    /**
     * Moves the front of the ribbon.
     *
     * @param side half the width, as a vector to one edge
     * @param growing whether the ribbon gets longer. Otherwise it shrinks from its end.
     */
    void update(Vector3f place, Vector3f side, boolean growing) {
        if (growing) {
            if (used == 0) {
                used = 1;
                places[0].set(place);
                sides[0].set(side);
            }
            if (used == 1 || places[1].distanceSquared(place) > SPACING * SPACING) {
                travelled += used == 1 ? 0f : places[1].distance(place);
                for (int i = Math.min(used, POINTS - 1); i > 0; i--) {
                    places[i].set(places[i - 1]);
                    sides[i].set(sides[i - 1]);
                }
                used = Math.min(used + 1, POINTS);
            }
            places[0].set(place);
            sides[0].set(side);
        } else if (used > 0) {
            used = Math.max(0, used - 2);
        }
        if (used < 2) {
            used = growing ? used : 0;
            geometry.setCullHint(CullHint.Always);
            return;
        }
        geometry.setCullHint(CullHint.Inherit);
        fill();
    }

    private void fill() {
        positions.clear();
        texture.clear();
        for (int i = 0; i < POINTS; i++) {
            int from = Math.min(i, used - 1);
            float taper = 1f - from / (float) (used - 1);
            Vector3f p = places[from];
            Vector3f s = sides[from];
            float u = travelled - from * SPACING;
            positions.put(p.x + s.x * taper).put(p.y + s.y * taper).put(p.z + s.z * taper);
            positions.put(p.x - s.x * taper).put(p.y - s.y * taper).put(p.z - s.z * taper);
            texture.put(u).put(0f).put(u).put(1f);
        }
        positions.flip();
        texture.flip();
        VertexBuffer buffer = mesh.getBuffer(Type.Position);
        buffer.updateData(positions);
        mesh.getBuffer(Type.TexCoord).updateData(texture);
        bounds.computeFromPoints(positions);
        positions.rewind();
        mesh.setBound(bounds);
        geometry.updateModelBound();
    }
}
