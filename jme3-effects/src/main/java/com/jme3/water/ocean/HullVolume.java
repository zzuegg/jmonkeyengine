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
package com.jme3.water.ocean;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds the space inside a boat, so that {@link Ocean#addDryVolume(Geometry)}
 * can keep the water out of it.
 * <p>
 * This cuts the model into slices across its longer side and measures the width
 * of each at several heights. Everything between the outer walls becomes part of
 * the volume, so this fits boats with one hull. For others, such as a catamaran,
 * model the volume by hand as a closed mesh.
 */
public final class HullVolume {

    private static final int SLICES = 32;
    /**
     * Heights on each side of a slice
     */
    private static final int LEVELS = 16;
    /**
     * The volume is this much narrower than the hull, so that it doesn't cut into
     * the water next to it.
     */
    private static final float SHRINK = 0.99f;
    /**
     * The same for its length
     */
    private static final float SHORTEN = 0.996f;

    private HullVolume() {
    }

    /**
     * Creates the volume inside a boat and attaches it to the boat. It is
     * invisible.
     *
     * @param boat the model (not null, modified)
     * @return a new instance, for {@link Ocean#addDryVolume(Geometry)}
     */
    public static Geometry attachTo(Node boat) {
        return attachTo(boat, Float.POSITIVE_INFINITY);
    }

    /**
     * Creates the volume inside a boat up to a height and attaches it to the
     * boat. It is invisible.
     *
     * @param boat the model (not null, modified)
     * @param top the upper end of the volume, in the coordinates of the boat.
     * Set it to the highest place of the hull if the boat has parts that reach
     * out over the water, such as a sail.
     * @return a new instance, for {@link Ocean#addDryVolume(Geometry)}
     */
    public static Geometry attachTo(Node boat, float top) {
        List<Vector3f> triangles = new ArrayList<>();
        for (Spatial child : boat.getChildren()) {
            collect(child, new ArrayList<>(), triangles);
        }
        Geometry volume = new Geometry("dry volume", create(triangles, top));
        volume.setCullHint(Spatial.CullHint.Always);
        boat.attachChild(volume);
        return volume;
    }

    /**
     * Collects the corners of all triangles in the coordinates of the boat.
     */
    private static void collect(Spatial spatial, List<Spatial> parents, List<Vector3f> triangles) {
        List<Spatial> path = new ArrayList<>(parents);
        path.add(0, spatial);
        if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                collect(child, path, triangles);
            }
        } else if (spatial instanceof Geometry && spatial.getLocalCullHint() != Spatial.CullHint.Always) {
            Mesh mesh = ((Geometry) spatial).getMesh();
            Vector3f[] corners = {new Vector3f(), new Vector3f(), new Vector3f()};
            for (int i = 0; i < mesh.getTriangleCount(); i++) {
                mesh.getTriangle(i, corners[0], corners[1], corners[2]);
                for (Vector3f corner : corners) {
                    Vector3f point = corner.clone();
                    for (Spatial step : path) {
                        step.getLocalTransform().transformVector(point, point);
                    }
                    triangles.add(point);
                }
            }
        }
    }

    /**
     * Creates the volume inside a hull.
     *
     * @param triangles the corners of all triangles of the hull
     * @param top the upper end of the volume
     * @return a new, closed mesh
     */
    static Mesh create(List<Vector3f> triangles, float top) {
        Vector3f min = new Vector3f(Vector3f.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Vector3f.NEGATIVE_INFINITY);
        for (Vector3f point : triangles) {
            min.minLocal(point);
            max.maxLocal(point);
        }
        int along = max.x - min.x > max.z - min.z ? 0 : 2;
        float length = max.get(along) - min.get(along);
        if (!(length > 0f) || !(top > min.y)) {
            throw new IllegalArgumentException("The boat has no parts to find its hull from.");
        }

        List<float[][]> outlines = new ArrayList<>();
        List<Float> places = new ArrayList<>();
        for (int i = 0; i < SLICES; i++) {
            // Closer together at bow and stern, where the shape changes most
            float t = 0.5f - 0.5f * SHORTEN * FastMath.cos(FastMath.PI * i / (SLICES - 1));
            float place = min.get(along) + t * length;
            float[][] outline = findOutline(slice(triangles, along, place), top);
            if (outline != null) {
                outlines.add(outline);
                places.add(place);
            }
        }
        if (outlines.size() < 2) {
            throw new IllegalArgumentException("The boat has no hull.");
        }
        return connect(outlines, places, along);
    }

    /**
     * Returns where the triangles cross a plane, as lines from one pair of the
     * position across the boat and the height to another.
     */
    private static List<float[]> slice(List<Vector3f> triangles, int along, float place) {
        List<float[]> lines = new ArrayList<>();
        int across = 2 - along;
        for (int i = 0; i < triangles.size(); i += 3) {
            float[] line = new float[4];
            int ends = 0;
            for (int side = 0; side < 3; side++) {
                Vector3f a = triangles.get(i + side);
                Vector3f b = triangles.get(i + (side + 1) % 3);
                float da = a.get(along) - place;
                float db = b.get(along) - place;
                if (da < 0f != db < 0f) {
                    float t = da / (da - db);
                    line[2 * ends] = FastMath.interpolateLinear(t, a.get(across), b.get(across));
                    line[2 * ends + 1] = FastMath.interpolateLinear(t, a.y, b.y);
                    ends++;
                }
            }
            if (ends == 2) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * Returns the left and right end of a slice and the height, at several
     * heights from the bottom to the top, or null if there is no area inside.
     */
    private static float[][] findOutline(List<float[]> lines, float limit) {
        float bottom = Float.POSITIVE_INFINITY;
        float top = Float.NEGATIVE_INFINITY;
        for (float[] line : lines) {
            bottom = Math.min(bottom, Math.min(line[1], line[3]));
            top = Math.max(top, Math.max(line[1], line[3]));
        }
        top = Math.min(top, limit);
        // Exactly at the ends, there may be nothing but a corner.
        float inset = 1e-3f * (top - bottom);
        if (!(inset > 0f)) {
            return null;
        }
        float[][] outline = new float[LEVELS][];
        float widest = 0f;
        for (int i = 0; i < LEVELS; i++) {
            // Closer together at the bottom, where a hull is round
            float t = i / (LEVELS - 1f);
            float height = FastMath.interpolateLinear(t * t, bottom + inset, top - inset);
            float left = Float.POSITIVE_INFINITY;
            float right = Float.NEGATIVE_INFINITY;
            for (float[] line : lines) {
                if (line[1] < height != line[3] < height) {
                    float x = FastMath.interpolateLinear((height - line[1]) / (line[3] - line[1]), line[0], line[2]);
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                }
            }
            if (left > right) {
                // A gap between two parts
                left = i == 0 ? 0f : 0.5f * (outline[i - 1][0] + outline[i - 1][1]);
                right = left;
            }
            float middle = 0.5f * (left + right);
            outline[i] = new float[]{middle + (left - middle) * SHRINK, middle + (right - middle) * SHRINK, height};
            widest = Math.max(widest, right - left);
        }
        return widest > 0f ? outline : null;
    }

    private static Mesh connect(List<float[][]> outlines, List<Float> places, int along) {
        int ring = 2 * LEVELS;
        int slices = outlines.size();
        FloatBuffer positions = BufferUtils.createFloatBuffer(3 * ring * slices);
        for (int s = 0; s < slices; s++) {
            for (int i = 0; i < ring; i++) {
                // Up on the right side and down on the left
                float[] level = outlines.get(s)[i < LEVELS ? i : ring - 1 - i];
                float across = i < LEVELS ? level[1] : level[0];
                positions.put(along == 0 ? places.get(s) : across).put(level[2])
                        .put(along == 0 ? across : places.get(s));
            }
        }
        int[] indices = new int[6 * ring * (slices - 1) + 2 * 3 * (ring - 2)];
        int n = 0;
        for (int s = 0; s + 1 < slices; s++) {
            for (int i = 0; i < ring; i++) {
                int a = s * ring + i;
                int b = s * ring + (i + 1) % ring;
                for (int index : new int[]{a, b, a + ring, b, b + ring, a + ring}) {
                    indices[n++] = index;
                }
            }
        }
        int last = (slices - 1) * ring;
        for (int i = 1; i < ring - 1; i++) {
            for (int index : new int[]{0, i + 1, i, last, last + i, last + i + 1}) {
                indices[n++] = index;
            }
        }
        if (along == 0) {
            // The other axis turns the outside in.
            for (int i = 0; i < indices.length; i += 3) {
                int swapped = indices[i];
                indices[i] = indices[i + 1];
                indices[i + 1] = swapped;
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, Arrays.copyOf(indices, n));
        mesh.updateBound();
        mesh.setStatic();
        return mesh;
    }
}
