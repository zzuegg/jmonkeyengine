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
package com.jme3.light;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.jme3.util.TempVars;
import java.io.IOException;
import java.util.Objects;

/**
 * A light with a size, such as a window, a screen, a lit panel or a neon tube. Its reflections
 * have its shape, and close to it, light comes from many directions:
 * <pre>
 * AreaLight window = new AreaLight(AreaLight.Shape.Rectangle, 2f, 1.5f);
 * window.setPosition(new Vector3f(0f, 2f, -3f));
 * window.setDirection(Vector3f.UNIT_Z, Vector3f.UNIT_Y);
 * window.setColor(ColorRGBA.White.mult(4f));
 * rootNode.addLight(window);
 * </pre>
 * The light itself is not visible. A mesh with the material Unshaded and the same color looks
 * as bright as the light is. For a rectangle, that is a centered Quad with the same position
 * and rotation.
 * <p>
 * The color is the brightness of the area, unlike that of other lights. So larger lights are
 * brighter as a whole, and the light gets weaker with the distance by itself.
 * <p>
 * Area lights need a {@link com.jme3.renderer.framegraph.FrameGraph} with
 * {@link com.jme3.renderer.framegraph.technique.ForwardPlusLighting} or
 * {@link com.jme3.renderer.framegraph.technique.DeferredLighting}, and light objects with the
 * materials PBRLighting and Lighting. Everything else ignores them. They have soft shadows with
 * {@link com.jme3.renderer.framegraph.technique.LampShadows}, or with the ray traced
 * {@code RayTracedLampShadows} of jme3-effects. Like all lights in
 * clusters, they belong to a node that contains all visible objects, for example the root node.
 */
public final class AreaLight extends Light {

    /**
     * The shape of a light.
     */
    public enum Shape {
        /** A rectangle in the XY plane, which shines along +Z like a Quad. */
        Rectangle,
        /** An ellipse in the XY plane, which shines along +Z. */
        Disk,
        /** A ball with the width as diameter. */
        Sphere,
        /**
         * A tube along the X axis with the height as diameter. Its ends do not shine.
         */
        Tube
    }

    private Shape shape = Shape.Rectangle;
    private final Vector3f position = new Vector3f();
    private final Quaternion rotation = new Quaternion();
    private float width = 1f;
    private float height = 1f;
    private float range;
    private boolean twoSided;

    /**
     * Creates a square with a width of 1 that shines along the Z axis.
     */
    public AreaLight() {
    }

    /**
     * Creates a light at the origin.
     *
     * @param shape the shape (not null)
     * @param width the size along the X axis of the light (&gt;0)
     * @param height the size along the Y axis of the light (&gt;0), ignored for balls
     */
    public AreaLight(Shape shape, float width, float height) {
        setShape(shape);
        setSize(width, height);
    }

    /**
     * Creates a light.
     *
     * @param shape the shape (not null)
     * @param width the size along the X axis of the light (&gt;0)
     * @param height the size along the Y axis of the light (&gt;0), ignored for balls
     * @param position the center in world space (not null, unaffected)
     * @param color the brightness of the area (not null, unaffected)
     */
    public AreaLight(Shape shape, float width, float height, Vector3f position, ColorRGBA color) {
        this(shape, width, height);
        setPosition(position);
        setColor(color);
    }

    public Shape getShape() {
        return shape;
    }

    public final void setShape(Shape shape) {
        this.shape = Objects.requireNonNull(shape, "shape");
    }

    /**
     * Returns the center of the light.
     *
     * @return the pre-existing vector in world space (not null)
     */
    public Vector3f getPosition() {
        return position;
    }

    public final void setPosition(Vector3f position) {
        this.position.set(position);
    }

    /**
     * Returns the orientation of the light.
     *
     * @return the pre-existing rotation from the space of the light to the world (not null)
     */
    public Quaternion getRotation() {
        return rotation;
    }

    public void setRotation(Quaternion rotation) {
        this.rotation.set(rotation).normalizeLocal();
    }

    /**
     * Turns the light.
     *
     * @param direction the direction in which it shines (not null, unaffected)
     * @param up the direction in which its height is measured, roughly. If it is the same line
     *     as the direction, another one is chosen. (not null, unaffected)
     */
    public void setDirection(Vector3f direction, Vector3f up) {
        Vector3f z = direction.normalize();
        Vector3f y = up.normalize();
        if (z.cross(y).lengthSquared() < 1e-8f) {
            y = Math.abs(z.z) < 0.9f ? Vector3f.UNIT_Z : Vector3f.UNIT_Y;
        }
        rotation.lookAt(z, y);
        rotation.normalizeLocal();
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    /**
     * Changes the size.
     *
     * @param width the size along the X axis of the light (&gt;0)
     * @param height the size along the Y axis of the light (&gt;0), ignored for balls
     */
    public final void setSize(float width, float height) {
        if (!(width > 0f) || !(height > 0f) || Float.isInfinite(width) || Float.isInfinite(height)) {
            throw new IllegalArgumentException("not a size: " + width + " x " + height);
        }
        this.width = width;
        this.height = height;
    }

    /**
     * Returns the distance from the center at which the light ends.
     *
     * @return the distance, or 0 if the light has no end
     */
    public float getRange() {
        return range;
    }

    /**
     * Limits the light to objects close to it, which makes scenes with many lights faster.
     * The light fades out smoothly.
     *
     * @param range the distance from the center at which the light ends, or 0 for no end
     *     (default 0)
     */
    public void setRange(float range) {
        if (!(range >= 0f)) {
            throw new IllegalArgumentException("not a range: " + range);
        }
        this.range = Math.min(range, Float.MAX_VALUE / 4f);
    }

    public boolean isTwoSided() {
        return twoSided;
    }

    /**
     * Chooses whether a rectangle or a disk shines on both sides.
     *
     * @param twoSided true for both sides (default false)
     */
    public void setTwoSided(boolean twoSided) {
        this.twoSided = twoSided;
    }

    /**
     * Returns the vector from the center to the side, for shaders. Its length is half of the
     * width.
     *
     * @param store storage for the result (not null, modified)
     * @return store
     */
    public Vector3f getHalfWidth(Vector3f store) {
        return rotation.mult(store.set(width * 0.5f, 0f, 0f), store);
    }

    /**
     * Returns the vector from the center to the top, for shaders. Its length is half of the
     * height.
     *
     * @param store storage for the result (not null, modified)
     * @return store
     */
    public Vector3f getHalfHeight(Vector3f store) {
        return rotation.mult(store.set(0f, (shape == Shape.Sphere ? width : height) * 0.5f, 0f), store);
    }

    @Override
    public boolean intersectsBox(BoundingBox box, TempVars vars) {
        return range == 0f || box.distanceSquaredTo(position) <= FastMath.sqr(Math.min(range, 1e18f));
    }

    @Override
    public boolean intersectsSphere(BoundingSphere sphere, TempVars vars) {
        return range == 0f || sphere.getCenter().distance(position) <= range + sphere.getRadius();
    }

    @Override
    public boolean intersectsFrustum(Camera camera, TempVars vars) {
        if (range == 0f) {
            return true;
        }
        for (int i = 5; i >= 0; i--) {
            if (camera.getWorldPlane(i).pseudoDistance(position) <= -range) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void computeLastDistance(Spatial owner) {
        lastDistance = owner.getWorldBound() != null ? owner.getWorldBound().distanceSquaredTo(position)
                : owner.getWorldTranslation().distanceSquared(position);
    }

    @Override
    public Type getType() {
        return Type.Area;
    }

    @Override
    public AreaLight clone() {
        // The fields are final, so this copies them itself.
        AreaLight clone = new AreaLight(shape, width, height, position, color);
        clone.rotation.set(rotation);
        clone.range = range;
        clone.twoSided = twoSided;
        clone.enabled = enabled;
        clone.global = global;
        clone.name = name;
        return clone;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(shape, "shape", Shape.Rectangle);
        capsule.write(position, "position", null);
        capsule.write(rotation, "rotation", null);
        capsule.write(width, "width", 1f);
        capsule.write(height, "height", 1f);
        capsule.write(range, "range", 0f);
        capsule.write(twoSided, "twoSided", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        shape = capsule.readEnum("shape", Shape.class, Shape.Rectangle);
        position.set((Vector3f) capsule.readSavable("position", Vector3f.ZERO));
        rotation.set((Quaternion) capsule.readSavable("rotation", Quaternion.IDENTITY));
        width = capsule.readFloat("width", 1f);
        height = capsule.readFloat("height", 1f);
        range = capsule.readFloat("range", 0f);
        twoSided = capsule.readBoolean("twoSided", false);
    }
}
