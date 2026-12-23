package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.Node;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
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

    private static final int NEAR = 48;                         // cells
    private static final int ROWS = 12;                         // far rows that are drawn in each picture

    private final float x0;
    private final float z0;
    private final int width;
    private final int depth;
    private final float[] takenAt;
    private final float[] trodAt;
    private float time;
    private Texture2D picture;
    private ByteBuffer pixels;
    private int row;

    SnowCover(Node scene) {
        BoundingBox box = scene.getWorldBound() instanceof BoundingBox b ? b : new BoundingBox(Vector3f.ZERO, 1, 1, 1);
        x0 = box.getCenter().x - Math.min(box.getXExtent(), 200);
        z0 = box.getCenter().z - Math.min(box.getZExtent(), 200);
        width = (int) Math.ceil(Math.min(box.getXExtent(), 200) * 2 / CELL) + 1;
        depth = (int) Math.ceil(Math.min(box.getZExtent(), 200) * 2 / CELL) + 1;
        takenAt = new float[width * depth];
        trodAt = new float[width * depth];
        Arrays.fill(takenAt, Float.NEGATIVE_INFINITY);
        Arrays.fill(trodAt, Float.NEGATIVE_INFINITY);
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

    /** Presses a shallow trace into the snow that takes nothing away, such as a footprint. */
    void tread(float x, float z) {
        int i = (int) FastMath.floor((x - x0) / CELL);
        int j = (int) FastMath.floor((z - z0) / CELL);
        if (i >= 0 && j >= 0 && i < width && j < depth) {
            trodAt[j * width + i] = time;
        }
    }

    /** The map for the snow shader: 0 is fresh, 255 is gone. It is brought up to date by {@link #show}. */
    Texture2D getPicture() {
        if (picture == null) {
            pixels = BufferUtils.createByteBuffer(width * depth);
            picture = new Texture2D(new Image(Image.Format.Luminance8, width, depth, pixels, null, ColorSpace.Linear));
            picture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            picture.setMagFilter(Texture.MagFilter.Bilinear);
            picture.setWrap(Texture.WrapMode.EdgeClamp);
        }
        return picture;
    }

    /** World x and z of the corner of the picture, and its size. */
    Vector4f getArea() {
        return new Vector4f(x0, z0, width * CELL, depth * CELL);
    }

    /** Draws what changed around a place at once, and the rest little by little. */
    void show(float x, float z) {
        if (picture == null) {
            return;
        }
        int i = (int) ((x - x0) / CELL);
        int j = (int) ((z - z0) / CELL);
        boolean changed = draw(i - NEAR, j - NEAR, i + NEAR, j + NEAR);
        for (int k = 0; k < ROWS; k++) {
            changed |= draw(0, row, width - 1, row);
            row = (row + 1) % depth;
        }
        if (changed) {
            picture.getImage().setUpdateNeeded();
        }
    }

    private boolean draw(int i0, int j0, int i1, int j1) {
        boolean changed = false;
        for (int j = Math.max(0, j0); j <= Math.min(depth - 1, j1); j++) {
            for (int i = Math.max(0, i0); i <= Math.min(width - 1, i1); i++) {
                int cell = j * width + i;
                float trod = .5f * (1 - Math.min(1, (time - trodAt[cell]) / RETURN));
                byte b = (byte) (int) (255 * Math.max(trod, 1 - fresh(cell)));
                if (pixels.get(cell) != b) {
                    pixels.put(cell, b);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private float fresh(int cell) {
        return Math.min(1, (time - takenAt[cell]) / RETURN);
    }
}
