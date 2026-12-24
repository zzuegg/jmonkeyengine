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
package com.jme3.post.technique;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Plane;
import com.jme3.math.Transform;
import com.jme3.math.Triangle;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.control.AbstractControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Turns a flat object, such as a polished floor, a mirror or a window, into a mirror for
 * {@link PlanarReflections}:
 * <pre>
 * floor.addControl(new FlatMirror());
 * </pre>
 * Which side of the object reflects is found out from its shape: the front of a surface, or, for
 * closed objects such as a box, that of the two large sides which the camera is at. For objects
 * where that is not right, name the direction that the flat side faces.
 * <p>
 * The material decides how much is reflected, and how sharp. It should be smooth.
 */
public class FlatMirror extends AbstractControl {

    /** All mirrors that were updated at least once, in any scene. */
    private static final Set<FlatMirror> MIRRORS = Collections.newSetFromMap(new WeakHashMap<>());

    private Vector3f normal;
    private float tolerance = 0.03f;

    // What was found out from the shape, in local space
    private boolean known;
    private Vector3f localNormal = new Vector3f();
    private float front;
    private float back;
    private boolean twoSided;
    private boolean listed;

    /**
     * Creates a mirror that finds out itself which side reflects.
     */
    public FlatMirror() {
    }

    /**
     * Creates a mirror with a given side.
     *
     * @param normal the direction that the flat side faces, in the local space of the object (not
     *     null, not zero, unaffected)
     */
    public FlatMirror(Vector3f normal) {
        if (!(normal.lengthSquared() > 0f)) {
            throw new IllegalArgumentException("normal must have a length: " + normal);
        }
        this.normal = normal.normalize();
    }

    /**
     * Returns the direction that the flat side faces.
     *
     * @return the direction in local space (a new vector), or null if it is found out from the
     *     shape
     */
    public Vector3f getNormal() {
        return normal == null ? null : normal.clone();
    }

    public float getTolerance() {
        return tolerance;
    }

    /**
     * Sets how far the surface can be from being flat. Parts further away from where most of the
     * surface is, such as those of a frame, do not reflect.
     *
     * @param tolerance the distance in world units (not negative, default 0.03)
     */
    public void setTolerance(float tolerance) {
        if (!(tolerance >= 0f) || Float.isInfinite(tolerance)) {
            throw new IllegalArgumentException("tolerance must not be negative: " + tolerance);
        }
        this.tolerance = tolerance;
        known = false;
    }

    /**
     * Looks at the shape of the object again. Call this after a mesh has changed. It is not needed
     * when the object moves.
     */
    public void updateShape() {
        known = false;
    }

    @Override
    public void setSpatial(Spatial spatial) {
        super.setSpatial(spatial);
        known = false;
    }

    /**
     * Finds the mirrors that are turned on.
     *
     * @param scenes the roots of the scene (not null)
     * @param result where to add the mirrors (not null)
     */
    static void collect(List<Spatial> scenes, List<FlatMirror> result) {
        synchronized (MIRRORS) {
            for (FlatMirror mirror : MIRRORS) {
                Spatial root = mirror.spatial;
                if (root == null || !mirror.isEnabled() || root.getCullHint() == CullHint.Always) {
                    continue;
                }
                while (root.getParent() != null && !scenes.contains(root)) {
                    root = root.getParent();
                }
                if (scenes.contains(root)) {
                    result.add(mirror);
                }
            }
        }
    }

    /**
     * Finds the plane that reflects.
     *
     * @param viewer where the camera is (not null, unaffected)
     * @param store gets the plane in the world, with the camera at its positive side (not null)
     * @return false if the camera is behind the mirror, or if the object has no such side
     */
    boolean findPlane(Vector3f viewer, Plane store) {
        if (!known) {
            findShape();
            known = true;
        }
        Transform transform = spatial.getWorldTransform();
        // Directions of surfaces are scaled the other way round than positions.
        Vector3f scale = transform.getScale();
        Vector3f worldNormal = new Vector3f(localNormal.x / scale.x, localNormal.y / scale.y,
                localNormal.z / scale.z);
        transform.getRotation().multLocal(worldNormal);
        worldNormal.normalizeLocal();
        if (!Vector3f.isValidVector(worldNormal)) {
            return false;
        }
        Vector3f onPlane = transform.transformVector(localNormal.mult(front), null);
        store.setNormal(worldNormal);
        store.setConstant(worldNormal.dot(onPlane));
        if (store.pseudoDistance(viewer) > 0f) {
            return true;
        }
        if (!twoSided) {
            return false;
        }
        transform.transformVector(localNormal.mult(back), onPlane);
        worldNormal.negateLocal();
        store.setNormal(worldNormal);
        store.setConstant(worldNormal.dot(onPlane));
        return store.pseudoDistance(viewer) > 0f;
    }

    /** Finds the flat side in the local space of the object. */
    private void findShape() {
        List<Vector3f[]> triangles = new ArrayList<>();
        Transform toLocal = spatial.getWorldTransform().invert();
        spatial.depthFirstTraversal(child -> {
            if (child instanceof Geometry) {
                addTriangles((Geometry) child, toLocal, triangles);
            }
        });
        twoSided = false;
        if (normal != null) {
            localNormal.set(normal);
        } else {
            // The sides of closed objects cancel each other out.
            Vector3f sum = new Vector3f();
            Matrix3f axes = new Matrix3f(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
            float area = 0f;
            for (Vector3f[] triangle : triangles) {
                Vector3f cross = triangle[1].subtract(triangle[0]).crossLocal(triangle[2].subtract(triangle[0]));
                float size = cross.length();
                sum.addLocal(cross);
                area += size;
                if (size > 0f) {
                    for (int i = 0; i < 3; i++) {
                        for (int k = 0; k < 3; k++) {
                            axes.set(i, k, axes.get(i, k) + cross.get(i) * cross.get(k) / size);
                        }
                    }
                }
            }
            if (sum.length() > 0.3f * area) {
                localNormal.set(sum).normalizeLocal();
            } else {
                localNormal.set(findMainAxis(axes));
                twoSided = true;
            }
        }
        float scale = spatial.getWorldScale().dot(new Vector3f(Math.abs(localNormal.x), Math.abs(localNormal.y),
                Math.abs(localNormal.z)));
        float gap = Math.max(tolerance / Math.max(Math.abs(scale), FastMath.FLT_EPSILON), 0f);
        front = findHeight(triangles, localNormal, gap);
        back = -findHeight(triangles, localNormal.negate(), gap);
    }

    /**
     * Finds where most of the surface that faces a direction is, so that frames and the like do not
     * count.
     *
     * @param gap how much the heights of the same side can differ
     * @return the height along the direction, or NaN if nothing faces it
     */
    private static float findHeight(List<Vector3f[]> triangles, Vector3f direction, float gap) {
        // The height and size of each triangle
        List<float[]> parts = new ArrayList<>();
        for (Vector3f[] triangle : triangles) {
            Vector3f cross = triangle[1].subtract(triangle[0]).crossLocal(triangle[2].subtract(triangle[0]));
            float size = cross.length();
            if (size > 0f && cross.dot(direction) > 0.9f * size) {
                float height = (triangle[0].dot(direction) + triangle[1].dot(direction)
                        + triangle[2].dot(direction)) / 3f;
                parts.add(new float[] {height, size});
            }
        }
        parts.sort((a, b) -> Float.compare(a[0], b[0]));
        double most = 0.0;
        double size = 0.0;
        double sum = 0.0;
        double result = Double.NaN;
        int first = 0;
        for (float[] part : parts) {
            size += part[1];
            sum += (double) part[0] * part[1];
            while (part[0] - parts.get(first)[0] > gap) {
                size -= parts.get(first)[1];
                sum -= (double) parts.get(first)[0] * parts.get(first)[1];
                first++;
            }
            if (size > most) {
                most = size;
                result = sum / size;
            }
        }
        return (float) result;
    }

    private static void addTriangles(Geometry geometry, Transform toLocal, List<Vector3f[]> triangles) {
        Mesh mesh = geometry.getMesh();
        if (mesh == null || mesh.getMode() != Mesh.Mode.Triangles && mesh.getMode() != Mesh.Mode.TriangleStrip
                && mesh.getMode() != Mesh.Mode.TriangleFan) {
            return;
        }
        Triangle triangle = new Triangle();
        for (int i = 0; i < mesh.getTriangleCount(); i++) {
            mesh.getTriangle(i, triangle);
            Vector3f[] corners = new Vector3f[3];
            for (int k = 0; k < 3; k++) {
                corners[k] = geometry.getWorldTransform().transformVector(triangle.get(k), null);
                toLocal.transformVector(corners[k], corners[k]);
            }
            triangles.add(corners);
        }
    }

    /** Finds the direction that most of the surface faces or turns its back to. */
    private static Vector3f findMainAxis(Matrix3f axes) {
        Vector3f best = null;
        float most = -1f;
        for (int i = 0; i < 3; i++) {
            Vector3f axis = new Vector3f();
            axis.set(i, 1f);
            // Converges to the axis with the largest share.
            for (int k = 0; k < 32; k++) {
                Vector3f next = axes.mult(axis);
                if (next.length() < FastMath.FLT_EPSILON) {
                    break;
                }
                axis.set(next.normalizeLocal());
            }
            float share = axes.mult(axis).dot(axis);
            if (share > most * 1.001f) {
                most = share;
                best = axis;
            }
        }
        return best;
    }

    @Override
    protected void controlUpdate(float tpf) {
        if (!listed) {
            listed = true;
            synchronized (MIRRORS) {
                MIRRORS.add(this);
            }
        }
    }

    @Override
    protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        localNormal = new Vector3f();
        known = false;
        listed = false;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(normal, "normal", null);
        oc.write(tolerance, "tolerance", 0.03f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        normal = (Vector3f) ic.readSavable("normal", null);
        tolerance = ic.readFloat("tolerance", 0.03f);
    }
}
