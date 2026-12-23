/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.terrain.vegetation;

import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.util.BufferUtils;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * The plants of one type in one square. Every plant belongs to a point of a grid that covers the
 * whole world, so the result doesn't depend on how the world is divided into squares.
 */
final class Placement {

    static final int INSTANCE_SIZE = 16;
    static final Placement EMPTY
            = new Placement(null, new float[0], new Vector3f(), new Vector3f());

    /** Matrices for the shader, sorted by rank. See Vegetation.glsllib for the layout. */
    final FloatBuffer instances;
    /** The order in which plants disappear with the distance: those with a high rank go first. */
    final float[] ranks;
    /** The bounds of the origins of all plants. */
    final Vector3f min;
    final Vector3f max;

    private Placement(FloatBuffer instances, float[] ranks, Vector3f min, Vector3f max) {
        this.instances = instances;
        this.ranks = ranks;
        this.min = min;
        this.max = max;
    }

    /**
     * Returns the distance between two points of the grid.
     */
    static double getSpacing(VegetationType type) {
        return 1.0 / Math.sqrt(type.getDensity());
    }

    /**
     * Places the plants whose grid points lie in a square.
     *
     * @param type what to place (unaffected)
     * @param seed the seed of the whole vegetation
     * @param startX the first grid point along the X axis
     * @param startZ the first grid point along the Z axis
     * @param count the number of grid points along each edge
     */
    static Placement create(VegetationType type, long seed, VegetationGround ground,
            long startX, long startZ, int count) throws IOException {
        VegetationGround.Reader reader = ground.createReader();
        double step = ground.getSampleDistance();
        double spacing = getSpacing(type);
        long typeSeed = PlacementRandom.mix(seed * 31 + type.getName().hashCode());
        PlacementRandom random = new PlacementRandom();
        Matrix3f matrix = new Matrix3f();
        Vector3f normal = new Vector3f();
        Vector3f min = new Vector3f(Vector3f.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Vector3f.NEGATIVE_INFINITY);

        float[] data = new float[16 * INSTANCE_SIZE];
        int size = 0;
        for (long gridZ = startZ; gridZ < startZ + count; gridZ++) {
            for (long gridX = startX; gridX < startX + count; gridX++) {
                random.setPosition(typeSeed, gridX, gridZ);
                float irregularity = type.getIrregularity();
                double x = (gridX + 0.5 + (random.next() - 0.5) * irregularity) * spacing;
                double z = (gridZ + 0.5 + (random.next() - 0.5) * irregularity) * spacing;
                float threshold = random.next();
                float yaw = random.next() * FastMath.TWO_PI;
                float scale = FastMath.interpolateLinear(
                        random.next(), type.getMinScale(), type.getMaxScale());
                float rank = random.next();

                float density = type.getMaskDensity(typeSeed, x, z);
                if (threshold >= density) {
                    continue;
                }
                float height = reader.getHeight(x, z);
                float slopeX = (float) ((reader.getHeight(x + step, z)
                        - reader.getHeight(x - step, z)) / (2 * step));
                float slopeZ = (float) ((reader.getHeight(x, z + step)
                        - reader.getHeight(x, z - step)) / (2 * step));
                if (Float.isNaN(height + slopeX + slopeZ)) {
                    continue;
                }
                float slope = FastMath.atan(FastMath.sqrt(slopeX * slopeX + slopeZ * slopeZ));
                density *= type.getGroundDensity(height, slope);
                if (threshold >= density) {
                    continue;
                }

                normal.set(-slopeX, 1f, -slopeZ).normalizeLocal();
                setOrientation(matrix, type.getAlignment(), yaw, normal, slopeX, slopeZ);
                float sink = type.getSinkDepth() * scale;
                Vector3f up = type.getAlignment() == VegetationType.Alignment.Tilt
                        ? normal : Vector3f.UNIT_Y;
                float originX = (float) x - sink * up.x;
                float originY = height - sink * up.y;
                float originZ = (float) z - sink * up.z;

                if (size == data.length) {
                    data = Arrays.copyOf(data, 2 * size);
                }
                for (int column = 0; column < 3; column++) {
                    for (int row = 0; row < 3; row++) {
                        data[size + 4 * column + row] = scale * matrix.get(row, column);
                    }
                }
                data[size + 3] = rank;
                data[size + 7] = normal.x;
                data[size + 11] = normal.z;
                data[size + 12] = originX;
                data[size + 13] = originY;
                data[size + 14] = originZ;
                data[size + 15] = scale;
                size += INSTANCE_SIZE;
                min.minLocal(new Vector3f(originX, originY, originZ));
                max.maxLocal(new Vector3f(originX, originY, originZ));
            }
        }
        return sort(data, size / INSTANCE_SIZE, min, max);
    }

    private static void setOrientation(Matrix3f matrix, VegetationType.Alignment alignment,
            float yaw, Vector3f normal, float slopeX, float slopeZ) {
        float cos = FastMath.cos(yaw);
        float sin = FastMath.sin(yaw);
        Vector3f axisX = new Vector3f(cos, 0f, -sin);
        Vector3f axisY = new Vector3f(0f, 1f, 0f);
        Vector3f axisZ = new Vector3f(sin, 0f, cos);
        if (alignment == VegetationType.Alignment.Shear) {
            axisX.y = axisX.x * slopeX + axisX.z * slopeZ;
            axisZ.y = axisZ.x * slopeX + axisZ.z * slopeZ;
        } else if (alignment == VegetationType.Alignment.Tilt) {
            axisY.set(normal);
            axisX.subtractLocal(normal.mult(axisX.dot(normal))).normalizeLocal();
            axisX.cross(axisY, axisZ);
        }
        matrix.fromAxes(axisX, axisY, axisZ);
    }

    private static Placement sort(float[] data, int count, Vector3f min, Vector3f max) {
        // The rank has 24 bits, so it fits next to the index.
        long[] order = new long[count];
        for (int i = 0; i < count; i++) {
            order[i] = (long) (data[i * INSTANCE_SIZE + 3] * (1 << 24)) << 32 | i;
        }
        Arrays.sort(order);
        FloatBuffer buffer = BufferUtils.createFloatBuffer(Math.max(1, count) * INSTANCE_SIZE);
        float[] ranks = new float[count];
        for (int i = 0; i < count; i++) {
            int start = (int) order[i] * INSTANCE_SIZE;
            ranks[i] = data[start + 3];
            buffer.put(data, start, INSTANCE_SIZE);
        }
        buffer.flip();
        return new Placement(buffer, ranks, min, max);
    }
}
