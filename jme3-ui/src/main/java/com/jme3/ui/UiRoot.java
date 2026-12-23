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
package com.jme3.ui;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Transform;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;

/**
 * The outermost element of a panel. Attach it to the GUI node for a 2D
 * interface, or anywhere in the scene for a 3D one, where one unit of the panel
 * is one world unit unless the root is scaled. The layout never moves a root,
 * so its transform is free to use.
 *
 * <p>Styles, layout and meshes are brought up to date when the scene graph is
 * updated, and only where something has changed.
 */
public class UiRoot extends UiElement {

    /**
     * An element that a ray has hit.
     */
    public static final class Hit {
        private final UiElement element;
        private final Vector2f local;
        private final Vector3f contact;
        private final float distance;

        Hit(UiElement element, Vector2f local, Vector3f contact, float distance) {
            this.element = element;
            this.local = local;
            this.contact = contact;
            this.distance = distance;
        }

        /**
         * Returns the topmost element.
         *
         * @return the element (not null)
         */
        public UiElement getElement() {
            return element;
        }

        /**
         * Returns the point in the element.
         *
         * @return the distances from the left and from the top
         */
        public Vector2f getLocalPoint() {
            return local;
        }

        /**
         * Returns the point in the world.
         *
         * @return the point
         */
        public Vector3f getContactPoint() {
            return contact;
        }

        /**
         * Returns how far away the point is.
         *
         * @return the distance from the origin of the ray
         */
        public float getDistance() {
            return distance;
        }
    }

    private final UiContext context;
    private final List<UiElement> animated = new ArrayList<>();
    private final List<UiElement> updating = new ArrayList<>();
    private boolean needsUpdate = true;
    private boolean needsBatch = true;
    private int contextVersion = -1;
    private float pixelsPerUnit = 1;
    private float styledWidth;
    private float styledHeight;

    /**
     * Creates a root that is as large as its content.
     *
     * @param context the fonts, styles and assets to use (not null)
     */
    public UiRoot(UiContext context) {
        super("root");
        this.context = context;
        setRequiresUpdates(true);
        setQueueBucket(Bucket.Transparent);
        setShadowMode(ShadowMode.Off);
        setRoot(this);
    }

    /**
     * Creates a root of a given size.
     *
     * @param context the fonts, styles and assets to use (not null)
     * @param width the width
     * @param height the height
     */
    public UiRoot(UiContext context, float width, float height) {
        this(context);
        setSize(width, height);
    }

    /**
     * Sets the size of the panel.
     *
     * @param width the width
     * @param height the height
     */
    public void setSize(float width, float height) {
        set(Styles.WIDTH, Length.px(width));
        set(Styles.HEIGHT, Length.px(height));
    }

    /**
     * Returns the fonts, styles and assets that the panel uses.
     *
     * @return the context (not null)
     */
    public UiContext getContext() {
        return context;
    }

    /**
     * Sets the grid that edges are placed on.
     *
     * @param pixels the number of screen pixels for each unit of the panel, or
     *     0 to place edges anywhere, which suits panels that move in 3D
     */
    public void setPixelsPerUnit(float pixels) {
        if (pixels != pixelsPerUnit) {
            pixelsPerUnit = pixels;
            requestLayout();
        }
    }

    /**
     * Returns the grid that edges are placed on.
     *
     * @return the number of screen pixels for each unit of the panel, or 0
     */
    public float getPixelsPerUnit() {
        return pixelsPerUnit;
    }

    void requestUpdate() {
        needsUpdate = true;
        needsBatch = true;
    }

    void requestBatch() {
        needsBatch = true;
    }

    void addAnimated(UiElement element) {
        if (!animated.contains(element)) {
            animated.add(element);
        }
    }

    /**
     * Calls {@link Updating#update(float)} of an element in every frame until
     * the element is taken out of the panel.
     *
     * @param <T> the type of the element
     * @param element the element
     */
    public <T extends UiElement & Updating> void addUpdating(T element) {
        if (!updating.contains(element)) {
            updating.add(element);
        }
    }

    /**
     * Stops the calls that {@link #addUpdating(UiElement)} started.
     *
     * @param element the element
     */
    public void removeUpdating(UiElement element) {
        updating.remove(element);
    }

    void forget(UiElement element) {
        animated.remove(element);
        updating.remove(element);
    }

    /**
     * An element that does something in every frame.
     */
    public interface Updating {
        /**
         * Called once per frame.
         *
         * @param tpf the time since the last frame, in seconds
         */
        void update(float tpf);
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        update(tpf);
    }

    /**
     * Brings styles, layout and meshes up to date. The scene graph calls this
     * once per frame.
     *
     * @param tpf the time since the last frame, in seconds
     */
    public void update(float tpf) {
        for (int i = updating.size() - 1; i >= 0; i--) {
            if (i < updating.size()) {
                ((Updating) updating.get(i)).update(tpf);
            }
        }
        for (int i = animated.size() - 1; i >= 0; i--) {
            if (!animated.get(i).animate(tpf)) {
                animated.remove(i);
            }
        }
        if (contextVersion != context.getVersion()) {
            contextVersion = context.getVersion();
            refreshAll();
            requestStyle(true);
            requestLayout();
        }
        // A widget can ask for more while it is laid out, but not forever.
        for (int i = 0; i < 3 && needsUpdate; i++) {
            needsUpdate = false;
            updateStyles(false);
            Vector2f size = new Vector2f();
            measure(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, size);
            arrange(0, 0, size.x, size.y);
            if (styledWidth != getWidth() || styledHeight != getHeight()) {
                styledWidth = getWidth();
                styledHeight = getHeight();
                if (context.isViewportStyled()) {
                    // The units "vw" and "vh" depend on the size.
                    requestStyle(true);
                }
            }
        }
        if (needsBatch) {
            needsBatch = false;
            collect(null, Affine.IDENTITY, 1, null);
        }
    }

    /**
     * Returns the number of draw calls of the panel, for tuning.
     *
     * @return the number of meshes in the plane of the root
     */
    public int getBatchCount() {
        return getBatch().getPartCount();
    }

    /**
     * Finds what a ray hits first. Parts of a panel that draw nothing and do
     * not listen let the ray through.
     *
     * @param ray the ray, in world coordinates
     * @return the hit, or null if there is none
     */
    public Hit pick(Ray ray) {
        return pick(this, ray);
    }

    private static Hit pick(UiElement plane, Ray ray) {
        Hit best = pickPlane(plane, ray);
        return pickTilted(plane, ray, best);
    }

    private static Hit pickTilted(UiElement element, Ray ray, Hit bestSoFar) {
        Hit best = bestSoFar;
        for (UiElement e : element.getElements()) {
            if (!e.isDisplayed()) {
                continue;
            }
            if (e.isTilted()) {
                Hit hit = pickPlane(e, ray);
                if (hit != null && (best == null || hit.distance <= best.distance)) {
                    best = hit;
                }
            }
            best = pickTilted(e, ray, best);
        }
        return best;
    }

    static Hit pickPlane(UiElement plane, Ray ray) {
        Transform world = plane.getWorldTransform();
        Vector3f origin = world.transformInverseVector(ray.getOrigin(), new Vector3f());
        Vector3f target = world.transformInverseVector(ray.getOrigin().add(ray.getDirection()), new Vector3f());
        Vector3f direction = target.subtract(origin);
        if (Math.abs(direction.z) < 1e-9f) {
            return null;
        }
        float t = -origin.z / direction.z;
        if (t < 0 || t > ray.getLimit()) {
            return null;
        }
        float x = origin.x + direction.x * t;
        float y = -(origin.y + direction.y * t);
        UiElement hit = plane.pick(plane, x, y);
        return hit == null ? null : new Hit(hit, hit.fromPlane(x, y),
                ray.getOrigin().add(ray.getDirection().mult(t)), t * ray.getDirection().length());
    }

    /**
     * Finds the point of an element that a ray passes through, even if it is
     * outside of the box or covered by something else.
     *
     * @param element an element of this panel
     * @param ray the ray, in world coordinates
     * @return the distances from the left and from the top, or null if the ray
     *     runs along the panel
     */
    public Vector2f project(UiElement element, Ray ray) {
        Vector3f origin = element.worldToLocal(ray.getOrigin(), null);
        Vector3f target = element.worldToLocal(ray.getOrigin().add(ray.getDirection()), null);
        Vector3f direction = target.subtract(origin);
        if (Math.abs(direction.z) < 1e-9f) {
            return null;
        }
        float t = -origin.z / direction.z;
        return new Vector2f(origin.x + direction.x * t, -(origin.y + direction.y * t));
    }

    int collidePlane(UiElement plane, Ray ray, Geometry geometry, CollisionResults results) {
        Hit hit = pickPlane(plane, ray);
        if (hit == null) {
            return 0;
        }
        CollisionResult result = new CollisionResult(geometry, hit.contact, hit.distance, 0);
        result.setContactNormal(plane.getWorldRotation().mult(Vector3f.UNIT_Z));
        results.addCollision(result);
        return 1;
    }
}
