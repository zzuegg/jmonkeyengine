/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.renderer.framegraph.technique;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.SunShadows;

/**
 * Places the cascades of {@link CascadedSunShadows}.
 * <p>
 * Each cascade is a square around the sphere that contains the view up to some distance.
 * The size of the sphere only depends on the projection, and its position moves in steps
 * of whole texels, so that shadow edges stay still when the camera moves or turns.
 */
final class ShadowCascades {

    /** What the filter of the shader reads outside of the area it shadows, in texels. */
    private static final int BORDER = 12;
    /** How far a cascade moves at a time if static objects are cached, in texels. */
    static final int CACHE_STEP = 64;

    /**
     * Turns the maps around the direction of the light. Without this, the edges of upright
     * objects would be parallel to the texels, and jump by a whole texel along their full
     * length when the sun moves. The slope of the golden ratio spreads these steps best.
     */
    private static final Quaternion TURN = new Quaternion().fromAngleAxis(
            (float) Math.atan(0.381966), Vector3f.UNIT_Z);

    final Camera[] cameras = new Camera[SunShadows.MAX_CASCADES];
    /** Positions of the centers in the space of the light. */
    final double[] centerX = new double[SunShadows.MAX_CASCADES];
    final double[] centerY = new double[SunShadows.MAX_CASCADES];
    /** Half of the sizes in world units. */
    final double[] halfSize = new double[SunShadows.MAX_CASCADES];
    final double[] texelSize = new double[SunShadows.MAX_CASCADES];
    final Vector3f right = new Vector3f();
    final Vector3f up = new Vector3f();
    final Vector3f direction = new Vector3f();
    int count;
    /** The depth where the shadows of the largest cascade end. */
    double farDepth;
    double nearDepth;

    private int mapSize;
    private final Vector3f location = new Vector3f();

    ShadowCascades() {
        for (int i = 0; i < cameras.length; i++) {
            cameras[i] = new Camera(1, 1);
            cameras[i].setParallelProjection(true);
        }
    }

    static int getColumns(int count) {
        return count > 1 ? 2 : 1;
    }

    static int getRows(int count) {
        return count > 2 ? 2 : 1;
    }

    /**
     * Places the cascades. Call {@link #setDepthRange(double)} afterwards.
     */
    void update(Camera view, Vector3f lightDirection, int count, int mapSize, float distance, float lambda,
            boolean coarseSteps) {
        this.count = count;
        this.mapSize = mapSize;
        Camera first = cameras[0];
        direction.set(lightDirection).normalizeLocal();
        first.lookAtDirection(direction, Math.abs(direction.y) > 0.999f ? Vector3f.UNIT_Z : Vector3f.UNIT_Y);
        first.setRotation(first.getRotation().mult(TURN));
        // What the camera really uses, after rounding.
        first.getDirection(direction);
        first.getUp(up);
        first.getLeft(right).negateLocal();
        location.set(view.getLocation());

        double end = Math.min(distance, view.getFrustumFar());
        double near = Math.max(view.getFrustumNear(), 0.0);
        // Very close near planes would waste the first cascade.
        double start = Math.min(Math.max(near, end / 200.0), end / 2.0);
        Vector3f viewDirection = view.getDirection();
        double farthest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double part = (i + 1.0) / count;
            double split = lambda * start * Math.pow(end / start, part) + (1.0 - lambda) * (start + (end - start) * part);
            double center;
            double radius;
            double x = Math.max(Math.abs(view.getFrustumLeft()), Math.abs(view.getFrustumRight()));
            double y = Math.max(Math.abs(view.getFrustumTop()), Math.abs(view.getFrustumBottom()));
            if (view.isParallelProjection()) {
                double nearest = Math.min(view.getFrustumNear(), split);
                center = (nearest + split) / 2.0;
                radius = Math.sqrt(x * x + y * y + (split - center) * (split - center));
            } else {
                // All cascades start at the camera, so a larger one contains the smaller ones.
                double slope = (x * x + y * y) / ((double) view.getFrustumNear() * view.getFrustumNear());
                center = Math.min(split, split / 2.0 * (1.0 + slope));
                radius = Math.max(center, Math.sqrt(split * split * slope + (split - center) * (split - center)));
            }
            int unused = 2 * BORDER + (coarseSteps ? CACHE_STEP : 1);
            texelSize[i] = 2.0 * radius / (mapSize - unused);
            halfSize[i] = texelSize[i] * mapSize / 2.0;

            double px = location.x + viewDirection.x * center;
            double py = location.y + viewDirection.y * center;
            double pz = location.z + viewDirection.z * center;
            double step = texelSize[i] * (coarseSteps ? CACHE_STEP : 1);
            centerX[i] = Math.rint(dot(right, px, py, pz) / step) * step;
            centerY[i] = Math.rint(dot(up, px, py, pz) / step) * step;
            farthest = Math.max(farthest, dot(direction, px, py, pz) + radius);
        }
        farDepth = farthest;
        nearDepth = farthest - 2.0 * halfSize[count - 1];
    }

    /**
     * Sets the range of depths, which is the same in all cascades.
     *
     * @param nearest the depth of the object that is closest to the sun
     */
    void setDepthRange(double nearest) {
        double near = Math.min(nearest, nearDepth);
        // Moves in large steps, because maps that are not rendered again must still match.
        double step = Math.pow(2.0, Math.ceil(Math.log(farDepth - near) / Math.log(2.0)) - 3.0);
        nearDepth = Math.floor(near / step) * step;
        farDepth = Math.ceil(farDepth / step) * step;

        int columns = getColumns(count);
        int rows = getRows(count);
        for (int i = 0; i < count; i++) {
            Camera camera = cameras[i];
            if (camera.getWidth() != mapSize * columns || camera.getHeight() != mapSize * rows) {
                camera.resize(mapSize * columns, mapSize * rows, false);
            }
            float left = (float) (i % 2) / columns;
            float bottom = (float) (i / 2) / rows;
            camera.setViewPort(left, left + 1f / columns, bottom, bottom + 1f / rows);
            float half = (float) halfSize[i];
            camera.setFrustum(0f, (float) (farDepth - nearDepth), -half, half, half, -half);
            camera.setRotation(cameras[0].getRotation());
            camera.setLocation(new Vector3f(
                    (float) (right.x * centerX[i] + up.x * centerY[i] + direction.x * nearDepth),
                    (float) (right.y * centerX[i] + up.y * centerY[i] + direction.y * nearDepth),
                    (float) (right.z * centerX[i] + up.z * centerY[i] + direction.z * nearDepth)));
        }
    }

    /**
     * Writes the values that SunShadows.glsllib describes, except for the settings.
     */
    void write(Vector4f[] data) {
        double x = dot(right, location.x, location.y, location.z);
        double y = dot(up, location.x, location.y, location.z);
        double z = dot(direction, location.x, location.y, location.z);
        double depthScale = 1.0 / (farDepth - nearDepth);
        data[0].set(right.x, right.y, right.z, data[0].w);
        data[1].set(up.x, up.y, up.z, (float) depthScale);
        data[2].set(direction.x, direction.y, direction.z, (float) ((z - nearDepth) * depthScale));
        for (int i = 0; i < count; i++) {
            double scale = 0.5 / halfSize[i];
            data[4 + i].set((float) scale, (float) ((x - centerX[i]) * scale + 0.5),
                    (float) ((y - centerY[i]) * scale + 0.5), (float) texelSize[i]);
        }
        // Rounding of 32 bit numbers, far from the origin and in a long range of depths.
        double largest = Math.max(Math.abs(location.x), Math.max(Math.abs(location.y), Math.abs(location.z)));
        data[9].set(location.x, location.y, location.z,
                (float) (largest * 6e-7 + (farDepth - nearDepth) * 1.2e-7));
    }

    /**
     * Copies what decides where the texels of a cascade are.
     */
    void getPlacement(int cascade, double[] store) {
        store[0] = centerX[cascade];
        store[1] = centerY[cascade];
        store[2] = halfSize[cascade];
        store[3] = nearDepth;
        store[4] = farDepth;
        store[5] = right.x;
        store[6] = right.y;
        store[7] = right.z;
        store[8] = direction.x;
        store[9] = direction.y;
        store[10] = direction.z;
    }

    static final int PLACEMENT_SIZE = 11;

    static double dot(Vector3f axis, double x, double y, double z) {
        return axis.x * x + axis.y * y + axis.z * z;
    }
}
