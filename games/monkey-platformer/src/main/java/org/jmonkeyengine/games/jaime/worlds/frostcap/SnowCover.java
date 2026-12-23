package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.Arrays;

/**
 * Where the snow is fresh. A ball takes the snow it rolls over with it, so its track gives nothing until new snow has
 * fallen there. Seen from above there is one layer of snow for the whole level.
 */
final class SnowCover {

    /** The size of a cell in metres. */
    static final float CELL = .25f;
    /** Seconds until new snow covers a track. */
    static final float RETURN = 40;

    private final float x0;
    private final float z0;
    private final int width;
    private final int depth;
    private final float[] takenAt;
    private float time;

    SnowCover(Node scene) {
        BoundingBox box = scene.getWorldBound() instanceof BoundingBox b ? b : new BoundingBox(Vector3f.ZERO, 1, 1, 1);
        x0 = box.getCenter().x - Math.min(box.getXExtent(), 200);
        z0 = box.getCenter().z - Math.min(box.getZExtent(), 200);
        width = (int) Math.ceil(Math.min(box.getXExtent(), 200) * 2 / CELL) + 1;
        depth = (int) Math.ceil(Math.min(box.getZExtent(), 200) * 2 / CELL) + 1;
        takenAt = new float[width * depth];
        Arrays.fill(takenAt, Float.NEGATIVE_INFINITY);
    }

    void step(float dt) {
        time += dt;
    }

    /** Takes the snow below a disc. Returns how many square metres of fresh snow that was. */
    float take(float x, float z, float radius) {
        float area = 0;
        int i0 = Math.max(0, (int) FastMath.floor((x - radius - x0) / CELL));
        int i1 = Math.min(width - 1, (int) FastMath.floor((x + radius - x0) / CELL));
        int j0 = Math.max(0, (int) FastMath.floor((z - radius - z0) / CELL));
        int j1 = Math.min(depth - 1, (int) FastMath.floor((z + radius - z0) / CELL));
        for (int j = j0; j <= j1; j++) {
            for (int i = i0; i <= i1; i++) {
                float dx = x0 + (i + .5f) * CELL - x;
                float dz = z0 + (j + .5f) * CELL - z;
                if (dx * dx + dz * dz <= radius * radius) {
                    area += fresh(j * width + i) * CELL * CELL;
                    takenAt[j * width + i] = time;
                }
            }
        }
        return area;
    }

    /** How much snow there is at a place, from 0 to 1. */
    float getDepth(float x, float z) {
        int i = (int) FastMath.floor((x - x0) / CELL);
        int j = (int) FastMath.floor((z - z0) / CELL);
        return i < 0 || j < 0 || i >= width || j >= depth ? 1 : fresh(j * width + i);
    }

    private float fresh(int cell) {
        return Math.min(1, (time - takenAt[cell]) / RETURN);
    }
}
