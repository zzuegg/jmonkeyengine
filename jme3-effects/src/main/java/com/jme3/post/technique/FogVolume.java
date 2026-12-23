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

import com.jme3.bounding.BoundingBox;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Fog in one place of the scene, such as mist over a pond or smoke in a room. Visible if the
 * view port has a {@link VolumetricLight} in its frame graph:
 * <pre>
 * FogVolume mist = new FogVolume("Mist", FogVolume.Shape.Box, new Vector3f(10f, 1f, 10f));
 * mist.setDensity(0.3f);
 * mist.setLocalTranslation(0f, 1f, 0f);
 * rootNode.attachChild(mist);
 * </pre>
 * It moves, turns and grows with the node it is attached to, and is saved with the scene.
 * Where volumes overlap, their densities add up.
 * <p>
 * A volume with a negative density takes away the fog of others, for example to keep the
 * inside of a house clear.
 */
public class FogVolume extends Node {

    /** The shapes of volumes. */
    public enum Shape {
        /** A box. */
        Box,
        /** A ball, or an ellipsoid if the extents differ. */
        Sphere
    }

    /** What the view ports with fog see in the current frame. */
    private static final WeakHashMap<ViewPort, List<FogVolume>> VISIBLE = new WeakHashMap<>();

    private Shape shape = Shape.Box;
    private Vector3f extent = new Vector3f(1f, 1f, 1f);
    private ColorRGBA color = new ColorRGBA(ColorRGBA.White);
    private float density = 0.1f;
    private float softness = 0.3f;

    /**
     * Creates a volume with a density of 0.1.
     *
     * @param name the name of the spatial
     * @param shape the shape (not null)
     * @param extent the distance from the center to the sides (all components greater than
     *     0, not null, unaffected)
     */
    public FogVolume(String name, Shape shape, Vector3f extent) {
        super(name);
        setShape(shape);
        setExtent(extent);
    }

    /**
     * For serialization only. Do not use.
     */
    protected FogVolume() {
    }

    public Shape getShape() {
        return shape;
    }

    public final void setShape(Shape shape) {
        this.shape = Objects.requireNonNull(shape, "shape");
    }

    /**
     * Returns the size.
     *
     * @return the distance from the center to the sides, in local units (a new vector)
     */
    public Vector3f getExtent() {
        return extent.clone();
    }

    /**
     * Sets the size.
     *
     * @param extent the distance from the center to the sides, in local units (all
     *     components greater than 0, not null, unaffected)
     */
    public final void setExtent(Vector3f extent) {
        if (!(extent.x > 0f && extent.y > 0f && extent.z > 0f)) {
            throw new IllegalArgumentException("extent must be greater than 0: " + extent);
        }
        this.extent.set(extent);
        setBoundRefresh();
    }

    public float getDensity() {
        return density;
    }

    /**
     * Sets how thick the fog is. The light of an object gets down to 37% on a way of
     * 1 / density world units.
     *
     * @param density the density, or a negative one to take away other fog (default 0.1)
     */
    public void setDensity(float density) {
        if (Float.isNaN(density) || Float.isInfinite(density)) {
            throw new IllegalArgumentException("density must be a number: " + density);
        }
        this.density = density;
    }

    /**
     * Returns the color.
     *
     * @return the part of the light that the fog scatters (a new color)
     */
    public ColorRGBA getColor() {
        return color.clone();
    }

    /**
     * Sets how much of the light that hits the fog is scattered, for each color. The rest is
     * lost, so black makes dark smoke.
     *
     * @param color the color, from 0 to 1. Alpha is ignored. (not null, unaffected, default
     *     white)
     */
    public void setColor(ColorRGBA color) {
        this.color.set(color);
    }

    public float getSoftness() {
        return softness;
    }

    /**
     * Sets how wide the soft edge is.
     *
     * @param softness the part of the way from the sides to the center on which the density
     *     grows, from 0 to 1 (default 0.3)
     */
    public void setSoftness(float softness) {
        if (!(softness >= 0f && softness <= 1f)) {
            throw new IllegalArgumentException("softness must be between 0 and 1: " + softness);
        }
        this.softness = softness;
    }

    /** Starts to collect the volumes that a view port sees. Call it before the scene is culled. */
    static void collect(ViewPort viewPort) {
        synchronized (VISIBLE) {
            VISIBLE.computeIfAbsent(viewPort, key -> new ArrayList<>()).clear();
        }
    }

    /** Returns the volumes that were seen since {@link #collect}, and stops to collect them. */
    static List<FogVolume> take(ViewPort viewPort) {
        synchronized (VISIBLE) {
            List<FogVolume> result = VISIBLE.remove(viewPort);
            return result == null ? new ArrayList<>() : result;
        }
    }

    @Override
    protected void updateWorldBound() {
        super.updateWorldBound();
        // Without children, the bound of a node is a point at its position.
        worldBound = new BoundingBox(Vector3f.ZERO, extent.x, extent.y, extent.z)
                .transform(getWorldTransform(), null).mergeLocal(worldBound);
    }

    /** Called for every view port that sees the volume. */
    @Override
    public void runControlRender(RenderManager renderManager, ViewPort viewPort) {
        super.runControlRender(renderManager, viewPort);
        synchronized (VISIBLE) {
            List<FogVolume> list = VISIBLE.get(viewPort);
            if (list != null) {
                list.add(this);
            }
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        extent = extent.clone();
        color = color.clone();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(shape, "shape", Shape.Box);
        oc.write(extent, "extent", null);
        oc.write(color, "color", null);
        oc.write(density, "density", 0.1f);
        oc.write(softness, "softness", 0.3f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        shape = ic.readEnum("shape", Shape.class, Shape.Box);
        extent = (Vector3f) ic.readSavable("extent", extent);
        color = (ColorRGBA) ic.readSavable("color", color);
        density = ic.readFloat("density", 0.1f);
        softness = ic.readFloat("softness", 0.3f);
        setBoundRefresh();
    }
}
