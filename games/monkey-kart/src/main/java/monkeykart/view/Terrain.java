package monkeykart.view;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import java.util.Random;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * The land around a track: hills on an island that give way to the road. The heights are
 * calculated once on a grid.
 */
final class Terrain {

    private static final float CELL = 4f;
    private static final float MARGIN = 190f;
    /** How far below the shoulder the land passes under the road's own mesh. */
    private static final float CLEARANCE = 0.5f;

    private final TrackDefinition.Theme theme;
    private final int laps;
    private final float minX;
    private final float minZ;
    private final int columns;
    private final int rows;
    private final float[] heights;
    /** Distance to the nearest barrier, negative on the road. */
    private final float[] distances;
    private final int[] permutation = new int[512];

    Terrain(Track track) {
        laps = track.definition().laps;
        theme = track.definition().theme;
        Random random = new Random(theme.terrainSeed);
        for (int i = 0; i < 256; i++) {
            permutation[i] = i;
        }
        for (int i = 255; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int swap = permutation[i];
            permutation[i] = permutation[j];
            permutation[j] = swap;
        }
        System.arraycopy(permutation, 0, permutation, 256, 256);

        int[] first = new int[track.sideRoadCount() + 2];
        for (int r = 0; r <= track.sideRoadCount(); r++) {
            first[r + 1] = first[r] + (int) ((r == 0 ? track.length() : track.sideRoadLength(r - 1)) / 3f);
        }
        int samples = first[first.length - 1];
        float[] x = new float[samples];
        float[] z = new float[samples];
        float[] edge = new float[samples];
        float[] left = new float[samples];
        float[] right = new float[samples];
        boolean[] gap = new boolean[samples];
        Vector3f[] direction = new Vector3f[samples];
        Vector3f point = new Vector3f();
        float x0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float z0 = Float.MAX_VALUE;
        float z1 = -Float.MAX_VALUE;
        int road = 0;
        for (int i = 0; i < samples; i++) {
            while (i >= first[road + 1]) {
                road++;
            }
            float d = track.at(road, (i - first[road]) / (float) (first[road + 1] - first[road]));
            track.point(d, 0f, point);
            x[i] = point.x;
            z[i] = point.z;
            edge[i] = track.barrier(d);
            left[i] = track.roadHeight(d, -edge[i]);
            right[i] = track.roadHeight(d, edge[i]);
            gap[i] = track.isGap(d);
            direction[i] = track.direction(d, new Vector3f());
            x0 = Math.min(x0, point.x);
            x1 = Math.max(x1, point.x);
            z0 = Math.min(z0, point.z);
            z1 = Math.max(z1, point.z);
        }
        minX = x0 - MARGIN;
        minZ = z0 - MARGIN;
        columns = (int) ((x1 - x0 + 2f * MARGIN) / CELL) + 1;
        rows = (int) ((z1 - z0 + 2f * MARGIN) / CELL) + 1;
        heights = new float[columns * rows];
        distances = new float[columns * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                float px = minX + c * CELL;
                float pz = minZ + r * CELL;
                float best = Float.MAX_VALUE;
                float lowest = Float.MAX_VALUE;
                float weightSum = 0f;
                float heightSum = 0f;
                float gapDistance = Float.MAX_VALUE;
                for (int i = 0; i < samples; i++) {
                    float ex = px - x[i];
                    float ez = pz - z[i];
                    float square = ex * ex + ez * ez;
                    float away = FastMath.sqrt(square) - edge[i];
                    float side = -direction[i].z * ex + direction[i].x * ez;
                    float t = FastMath.clamp(side / edge[i], -1f, 1f) * 0.5f + 0.5f;
                    float height = left[i] + (right[i] - left[i]) * t;
                    if (gap[i]) {
                        gapDistance = Math.min(gapDistance,
                                Math.abs(direction[i].x * ex + direction[i].z * ez)
                                + Math.max(0f, Math.abs(side) - theme.gapReach));
                    }
                    if (away < 3f) {
                        lowest = Math.min(lowest, height);
                    }
                    best = Math.min(best, away);
                    // Heights of nearby stretches blend, the nearest one counting most.
                    float weight = 1f / (square * square * 1e-4f + 1f);
                    weightSum += weight;
                    heightSum += weight * height;
                }
                float beside = lowest < Float.MAX_VALUE
                        ? Math.min(lowest, heightSum / weightSum) : heightSum / weightSum;
                float wild = wild(px, pz, best);
                float blend = smooth(1f, 42f, best);
                if (theme.raised) {
                    blend = 1f;
                }
                float height = (beside - CLEARANCE) * (1f - blend) + wild * blend;
                if (gapDistance < 16f) {
                    float bed = theme.waterHeight - 3.5f;
                    float bank = smooth(3f, 16f, gapDistance);
                    height = Math.min(height, bed + (height - bed) * bank);
                }
                for (TrackDefinition.Lake lake : theme.lakes) {
                    float ex = px - lake.x;
                    float ez = pz - lake.z;
                    // An uneven shore.
                    float out = FastMath.sqrt(ex * ex + ez * ez) + 9f * noise(px * 0.035f, pz * 0.035f) - lake.radius;
                    float bed = theme.waterHeight - 2.5f;
                    height = Math.min(height, bed + (height - bed) * smooth(-22f, 24f, out));
                }
                for (TrackDefinition.Peak peak : theme.peaks) {
                    height = Math.max(height, peakHeight(peak, px, pz));
                }
                heights[r * columns + c] = height;
                distances[r * columns + c] = best;
            }
        }
    }

    /** Steep at the top, with a crater, and ribs that run down. */
    private float peakHeight(TrackDefinition.Peak peak, float x, float z) {
        float ex = x - peak.x;
        float ez = z - peak.z;
        float away = FastMath.sqrt(ex * ex + ez * ez) / peak.radius;
        if (away > 1.2f) {
            return -1000f;
        }
        float angle = FastMath.atan2(ez, ex);
        float ribs = noise(FastMath.cos(angle) * 3.1f + 5f, FastMath.sin(angle) * 3.1f + away * 1.4f);
        float t = Math.max(0f, 1f - away * (1f + 0.22f * ribs));
        float height = peak.height * (0.35f * t + 0.65f * t * t) + 2.5f * noise(x * 0.11f, z * 0.11f) * Math.min(1f, 3f * t);
        float crater = 0.17f;
        if (away < crater) {
            float edge = peak.height * (0.35f * (1f - crater) + 0.65f * (1f - crater) * (1f - crater));
            height = Math.min(height, edge - 9f * (1f - away * away / (crater * crater)));
        }
        return theme.waterHeight - 3f + height;
    }

    private float wild(float x, float z, float distance) {
        float hills = 0f;
        float size = 0.0075f;
        float strength = 0.55f;
        for (int octave = 0; octave < 5; octave++) {
            hills += noise(x * size, z * size) * strength;
            size *= 2.1f;
            strength *= 0.46f;
        }
        float height = theme.waterHeight + 5f + theme.hillHeight * hills * 1.25f;
        float shore = smooth(theme.landReach, 2.0625f * theme.landReach, distance + 0.325f * theme.landReach * noise(x * 0.011f + 7f, z * 0.011f));
        float beyond = theme.rimHeight > 0f ? theme.rimHeight * (1f + 0.6f * hills) : theme.waterHeight - 9f;
        return height * (1f - shore) + beyond * shore;
    }

    static float smooth(float a, float b, float x) {
        float t = FastMath.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Gradient noise between about -1 and 1. */
    float noise(float x, float y) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        float fx = x - ix;
        float fy = y - iy;
        float u = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f);
        float v = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f);
        float a = gradient(ix, iy, fx, fy);
        float b = gradient(ix + 1, iy, fx - 1f, fy);
        float c = gradient(ix, iy + 1, fx, fy - 1f);
        float d = gradient(ix + 1, iy + 1, fx - 1f, fy - 1f);
        return 1.5f * ((a + (b - a) * u) * (1f - v) + (c + (d - c) * u) * v);
    }

    private float gradient(int ix, int iy, float x, float y) {
        int hash = permutation[permutation[ix & 255] + (iy & 255)];
        float angle = hash * FastMath.TWO_PI / 256f;
        return x * FastMath.cos(angle) + y * FastMath.sin(angle);
    }

    float height(float x, float z) {
        return sample(heights, x, z);
    }

    /** @return the distance to the nearest barrier, negative on the road */
    float roadDistance(float x, float z) {
        return sample(distances, x, z);
    }

    private float sample(float[] values, float x, float z) {
        float c = FastMath.clamp((x - minX) / CELL, 0f, columns - 1.001f);
        float r = FastMath.clamp((z - minZ) / CELL, 0f, rows - 1.001f);
        int ic = (int) c;
        int ir = (int) r;
        float fc = c - ic;
        float fr = r - ir;
        int i = ir * columns + ic;
        float a = values[i] + (values[i + 1] - values[i]) * fc;
        float b = values[i + columns] + (values[i + columns + 1] - values[i + columns]) * fc;
        return a + (b - a) * fr;
    }

    Vector3f normal(float x, float z, Vector3f store) {
        float e = CELL;
        return store.set(height(x - e, z) - height(x + e, z), 2f * e,
                height(x, z - e) - height(x, z + e)).normalizeLocal();
    }

    /** Builds the land in square pieces, so that the ones out of view are skipped. */
    Iterable<Mesh> buildMeshes() {
        java.util.List<Mesh> meshes = new java.util.ArrayList<>();
        int size = 32;
        for (int r = 0; r < rows - 1; r += size) {
            for (int c = 0; c < columns - 1; c += size) {
                meshes.add(piece(c, r, Math.min(c + size, columns - 1), Math.min(r + size, rows - 1)));
            }
        }
        return meshes;
    }

    private Mesh piece(int c0, int r0, int c1, int r1) {
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                int i = r * columns + c;
                float x = minX + c * CELL;
                float z = minZ + r * CELL;
                position.set(x, heights[i], z);
                normal(x, z, normal);
                data.vertex(position, normal, x, z);
                float patch = noise(x * 0.05f, z * 0.05f);
                float beach = 1f - smooth(1.2f, 2.8f, heights[i] - theme.waterHeight + patch);
                float verge = 1f - smooth(0f, 5f, distances[i] + 3f * patch);
                float sand = Math.max(beach, verge);
                float rock = smooth(0.80f, 0.68f, normal.y);
                data.color(0f, sand * (1f - rock), (1f - sand) * (1f - rock), rock);
            }
        }
        int width = c1 - c0 + 1;
        for (int r = 0; r < r1 - r0; r++) {
            for (int c = 0; c < c1 - c0; c++) {
                int i = r * width + c;
                // The shorter diagonal follows ridges better.
                if (((r + c) & 1) == 0) {
                    data.triangle(i, i + width, i + 1);
                    data.triangle(i + 1, i + width, i + width + 1);
                } else {
                    data.triangle(i, i + width, i + width + 1);
                    data.triangle(i, i + width + 1, i + 1);
                }
            }
        }
        return data.build(false);
    }

    /** Builds a flat square over all of the land. */
    Mesh buildLayer(float height) {
        MeshData data = new MeshData();
        float maxX = minX + (columns - 1) * CELL;
        float maxZ = minZ + (rows - 1) * CELL;
        data.vertex(new Vector3f(minX, height, minZ), Vector3f.UNIT_Y, 0f, 0f);
        data.vertex(new Vector3f(minX, height, maxZ), Vector3f.UNIT_Y, 0f, 1f);
        data.vertex(new Vector3f(maxX, height, maxZ), Vector3f.UNIT_Y, 1f, 1f);
        data.vertex(new Vector3f(maxX, height, minZ), Vector3f.UNIT_Y, 1f, 0f);
        data.quad(0, 1, 2, 3);
        return data.build(false);
    }

    /** Builds the water surface, whose vertex colour holds the depth. */
    Mesh buildWater() {
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        // It may rise during the race.
        float highest = theme.waterHeight + Math.max(0f, -theme.tide * (laps - 1));
        int[] index = new int[columns * rows];
        java.util.Arrays.fill(index, -1);
        for (int r = 0; r < rows - 1; r++) {
            for (int c = 0; c < columns - 1; c++) {
                int i = r * columns + c;
                float lowest = Math.min(Math.min(heights[i], heights[i + 1]),
                        Math.min(heights[i + columns], heights[i + columns + 1]));
                if (lowest > highest) {
                    continue;
                }
                int[] corners = {i, i + columns, i + columns + 1, i + 1};
                for (int k : corners) {
                    if (index[k] < 0) {
                        position.set(minX + (k % columns) * CELL, theme.waterHeight,
                                minZ + (k / columns) * CELL);
                        index[k] = data.vertex(position, Vector3f.UNIT_Y, 0f, 0f);
                        // Metres to the flat part around the land.
                        int column = k % columns;
                        int row = k / columns;
                        float inside = CELL * Math.min(Math.min(column, columns - 1 - column), Math.min(row, rows - 1 - row));
                        data.color((theme.waterHeight - heights[k]) / 8f, smooth(0f, 50f, inside), 0f, 1f);
                    }
                }
                data.quad(index[corners[0]], index[corners[1]], index[corners[2]], index[corners[3]]);
            }
        }
        // The open sea around the land.
        float far = 4000f;
        float maxX = minX + (columns - 1) * CELL;
        float maxZ = minZ + (rows - 1) * CELL;
        float[] xs = {minX - far, minX, maxX, maxX + far};
        float[] zs = {minZ - far, minZ, maxZ, maxZ + far};
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                if (r == 1 && c == 1) {
                    continue;
                }
                int[] corner = new int[4];
                for (int k = 0; k < 4; k++) {
                    position.set(xs[c + (k == 2 || k == 3 ? 1 : 0)], theme.waterHeight,
                            zs[r + (k == 1 || k == 2 ? 1 : 0)]);
                    corner[k] = data.vertex(position, Vector3f.UNIT_Y, 0f, 0f);
                    data.color(1f, 0f, 0f, 1f);
                }
                data.quad(corner[0], corner[1], corner[2], corner[3]);
            }
        }
        return data.build(false);
    }
}
