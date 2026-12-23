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
package com.jme3.decal;

import com.jme3.asset.AssetNotFoundException;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.SceneGraphVisitor;
import com.jme3.scene.Spatial;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A box that projects a picture onto every opaque surface inside of it, for example a
 * bullet hole, dirt, a footprint or a sign.
 *
 * <pre>
 * Material holes = new Material(assetManager, Decal.MATERIAL);
 * holes.setTexture("ColorMap", assetManager.loadTexture("Textures/BulletHoles.png"));
 *
 * Decal hole = new Decal("Hole", holes, 0.2f, 0.2f, 0.1f);
 * hole.setAtlasTile(4, 4, 7);
 * hole.placeOn(collision.getContactPoint(), collision.getContactNormal(), 0f);
 * rootNode.attachChild(hole);
 * </pre>
 *
 * The picture lies in the XY plane of the box, and is seen from its positive Z side.
 * Decals are part of the scene: they move with the node they are attached to, and are
 * saved and loaded with it. They are only visible if the view port has a
 * {@link DecalTechnique} in its frame graph, or a {@link DecalFilter}.
 *
 * <p>{@link #MATERIAL} describes what a material can change: the color, the bumps, the
 * roughness, or only some of them.</p>
 *
 * <p>Decals that share a material are drawn together, so put the pictures of many decals
 * into one texture. Where decals overlap, the one with the higher
 * {@link #setSortOrder(int) sort order} is on top. With the same order and material it is
 * the one that was created last.</p>
 */
public class Decal extends Spatial {

    /** The material definition for decals. */
    public static final String MATERIAL = "Common/MatDefs/Decal/Decal.j3md";

    private static final Logger logger = Logger.getLogger(Decal.class.getName());
    private static final AtomicLong NEXT_SEQUENCE = new AtomicLong();

    private Material material;
    private BoundingBox modelBound = new BoundingBox(new Vector3f(), 0.5f, 0.5f, 0.5f);
    private ColorRGBA color = new ColorRGBA(ColorRGBA.White);
    private Vector4f atlasRect = new Vector4f(0f, 0f, 1f, 1f);
    private float fadeStartAngle = 60f * FastMath.DEG_TO_RAD;
    private float fadeEndAngle = 80f * FastMath.DEG_TO_RAD;
    private float maxDistance;
    private int sortOrder;
    private int layer;
    private float lifetime;
    private float fadeInTime;
    private float fadeOutTime;
    private float age;

    /** Tells which one of two decals is newer. */
    long sequence = NEXT_SEQUENCE.getAndIncrement();
    /** Groups decals that can be drawn together. */
    long materialId;

    /**
     * Creates a decal.
     *
     * @param name the name of the spatial
     * @param material a material made from {@link #MATERIAL} (not null, alias created)
     * @param width the width of the picture (&gt;0)
     * @param height the height of the picture (&gt;0)
     * @param depth how far apart surfaces can be along the direction of the projection
     *     to get the picture (&gt;0)
     */
    public Decal(String name, Material material, float width, float height, float depth) {
        super(name);
        if (!isDecalMaterial(material)) {
            throw new IllegalArgumentException("Decals need a material made from " + MATERIAL
                    + ", not from " + material.getMaterialDef().getAssetName());
        }
        this.material = material;
        this.materialId = DecalQueue.getId(material);
        setSize(width, height, depth);
    }

    /**
     * For serialization only. Do not use.
     */
    protected Decal() {
    }

    /**
     * Moves this decal to a point of a surface, such as the result of a collision test.
     *
     * @param point the center of the picture, in the coordinates of the parent node (not null)
     * @param normal the direction the surface faces, in the coordinates of the parent node
     *     (not null, not zero)
     * @param angle turns the picture counterclockwise (in radians). With 0, its top points
     *     up on walls, and to negative Z on floors.
     */
    public void placeOn(Vector3f point, Vector3f normal, float angle) {
        Vector3f direction = normal.normalize();
        Vector3f up = Math.abs(direction.y) > 0.99f ? new Vector3f(0f, 0f, -1f) : Vector3f.UNIT_Y;
        Quaternion rotation = new Quaternion();
        rotation.lookAt(direction, up);
        rotation.multLocal(new Quaternion().fromAngleNormalAxis(angle, Vector3f.UNIT_Z));
        setLocalTranslation(point);
        setLocalRotation(rotation);
    }

    /**
     * Sets the size of the box, before the scale of this spatial.
     *
     * @param width the width of the picture (&gt;0)
     * @param height the height of the picture (&gt;0)
     * @param depth the size along the direction of the projection (&gt;0)
     */
    public final void setSize(float width, float height, float depth) {
        if (!(width > 0f && height > 0f && depth > 0f)) {
            throw new IllegalArgumentException("The size must be positive: "
                    + width + " x " + height + " x " + depth);
        }
        modelBound = new BoundingBox(new Vector3f(), width / 2f, height / 2f, depth / 2f);
        setBoundRefresh();
    }

    /**
     * Returns the size of the box.
     *
     * @return a new vector with width, height and depth
     */
    public Vector3f getSize() {
        return modelBound.getExtent(null).multLocal(2f);
    }

    BoundingBox getModelBoundingBox() {
        return modelBound;
    }

    /**
     * Returns the material.
     *
     * @return the pre-existing instance
     */
    public Material getMaterial() {
        return material;
    }

    /**
     * Sets the material. Decals that share one are drawn together. Materials that are not for
     * decals are ignored, because {@link com.jme3.scene.Node#setMaterial(Material)} passes the
     * material of a model to everything that is attached to it.
     *
     * @param material a material made from {@link #MATERIAL}, or from a definition with the
     *     same parameters (not null, alias created)
     */
    @Override
    public void setMaterial(Material material) {
        if (isDecalMaterial(material)) {
            this.material = material;
            this.materialId = DecalQueue.getId(material);
        }
    }

    private static boolean isDecalMaterial(Material material) {
        return material.getMaterialDef().getMaterialParam(DecalRenderer.WORLD_TO_CLIP) != null;
    }

    /**
     * Returns the color that the picture is multiplied with.
     *
     * @return the pre-existing instance (not null). Its alpha is the opacity.
     */
    public ColorRGBA getColor() {
        return color;
    }

    /**
     * Multiplies the picture with a color, on top of the color of the material.
     *
     * @param color the color, with the opacity in alpha (not null, unaffected, default=white)
     */
    public void setColor(ColorRGBA color) {
        this.color.set(color);
    }

    /**
     * Uses one tile of a texture that is divided into tiles of the same size.
     *
     * @param columns the number of tiles from left to right (&gt;0)
     * @param rows the number of tiles from bottom to top (&gt;0)
     * @param index the tile, counted in reading order from the upper left (&ge;0)
     */
    public void setAtlasTile(int columns, int rows, int index) {
        if (columns < 1 || rows < 1 || index < 0 || index >= columns * rows) {
            throw new IllegalArgumentException(
                    "There is no tile " + index + " in an atlas of " + columns + " x " + rows);
        }
        int row = rows - 1 - index / columns;
        setAtlasRect((index % columns) / (float) columns, row / (float) rows, 1f / columns, 1f / rows);
    }

    /**
     * Uses a part of the textures.
     *
     * @param x the left side, in texture coordinates
     * @param y the lower side, in texture coordinates
     * @param width the width, in texture coordinates. Negative to mirror the picture.
     *     The left side is then the one with the larger coordinate.
     * @param height the height, in texture coordinates. Negative to mirror the picture.
     */
    public void setAtlasRect(float x, float y, float width, float height) {
        atlasRect.set(x, y, width, height);
    }

    /**
     * Returns the part of the textures that is used.
     *
     * @return the pre-existing instance (not null). X and y are the lower left corner, z and
     *     w the size.
     */
    public Vector4f getAtlasRect() {
        return atlasRect;
    }

    /**
     * Hides the decal on surfaces that do not face it, where the picture would be stretched.
     *
     * @param start the angle between the surface and the picture at which it begins to fade
     *     (in radians, &ge;0, default=60 degrees)
     * @param end the angle at which it is invisible (in radians, &gt;start, &le;Pi, default=80 degrees)
     */
    public void setAngleFade(float start, float end) {
        if (!(start >= 0f && end > start && end <= FastMath.PI)) {
            throw new IllegalArgumentException("Not a valid range of angles: " + start + " to " + end);
        }
        this.fadeStartAngle = start;
        this.fadeEndAngle = end;
    }

    /**
     * Returns the angle at which the decal begins to fade.
     *
     * @return the angle (in radians)
     */
    public float getFadeStartAngle() {
        return fadeStartAngle;
    }

    /**
     * Returns the angle at which the decal is invisible.
     *
     * @return the angle (in radians)
     */
    public float getFadeEndAngle() {
        return fadeEndAngle;
    }

    /**
     * Returns the distance from the camera at which the decal disappears.
     *
     * @return the distance, or 0 if there is no limit
     */
    public float getMaxDistance() {
        return maxDistance;
    }

    /**
     * Sets the distance from the camera at which the decal disappears. It fades over the last
     * fifth of the distance. Decals smaller than a pixel are never drawn.
     *
     * @param distance the distance, or 0 for no limit (&ge;0, default=0)
     */
    public void setMaxDistance(float distance) {
        this.maxDistance = requireNotNegative(distance);
    }

    /**
     * Returns the sort order.
     *
     * @return the order
     */
    public int getSortOrder() {
        return sortOrder;
    }

    /**
     * Sets which decals are on top where several overlap.
     *
     * @param order decals with a higher order cover those with a lower one (default=0)
     */
    public void setSortOrder(int order) {
        this.sortOrder = order;
    }

    /**
     * Returns the layer.
     *
     * @return the layer (&ge;0, &lt;{@link DecalLayers#COUNT})
     */
    public int getLayer() {
        return layer;
    }

    /**
     * Sets the layer. Objects can choose which layers they receive, see {@link DecalLayers}.
     *
     * @param layer the layer (&ge;0, &lt;{@link DecalLayers#COUNT}, default=0)
     */
    public void setLayer(int layer) {
        DecalLayers.check(layer);
        this.layer = layer;
    }

    /**
     * Lets the decal appear slowly.
     *
     * @param seconds the time until it is fully visible (&ge;0, default=0)
     */
    public void setFadeInTime(float seconds) {
        this.fadeInTime = requireNotNegative(seconds);
    }

    /**
     * Returns the time in which the decal appears.
     *
     * @return the time (in seconds)
     */
    public float getFadeInTime() {
        return fadeInTime;
    }

    /**
     * Removes the decal from the scene after some time.
     *
     * @param seconds the time after which it is removed, or 0 to keep it (&ge;0, default=0)
     * @param fadeOutTime how long it fades before that (in seconds, &ge;0)
     */
    public void setLifetime(float seconds, float fadeOutTime) {
        this.lifetime = requireNotNegative(seconds);
        this.fadeOutTime = requireNotNegative(fadeOutTime);
    }

    /**
     * Returns the time after which the decal is removed.
     *
     * @return the time (in seconds), or 0 if it is not removed
     */
    public float getLifetime() {
        return lifetime;
    }

    /**
     * Returns how long the decal fades before it is removed.
     *
     * @return the time (in seconds)
     */
    public float getFadeOutTime() {
        return fadeOutTime;
    }

    /**
     * Returns how long the decal has been part of an updated scene.
     *
     * @return the time (in seconds)
     */
    public float getAge() {
        return age;
    }

    /**
     * Sets the age, for example 0 to use a decal again.
     *
     * @param seconds the age (&ge;0)
     */
    public void setAge(float seconds) {
        this.age = requireNotNegative(seconds);
    }

    private static float requireNotNegative(float value) {
        if (!(value >= 0f)) {
            throw new IllegalArgumentException("The value must not be negative: " + value);
        }
        return value;
    }

    /**
     * Returns how visible the decal is at its current age.
     *
     * @return the opacity, from 0 to 1
     */
    float getAgeOpacity() {
        float opacity = 1f;
        if (age < fadeInTime) {
            opacity = age / fadeInTime;
        }
        if (lifetime > 0f && fadeOutTime > 0f) {
            opacity = Math.min(opacity, FastMath.clamp((lifetime - age) / fadeOutTime, 0f, 1f));
        }
        return opacity;
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        if (lifetime > 0f || age < fadeInTime) {
            age += tpf;
        }
        if (lifetime > 0f && age >= lifetime) {
            removeFromParent();
        }
    }

    @Override
    protected void updateWorldBound() {
        super.updateWorldBound();
        worldBound = modelBound.transform(getWorldTransform(), worldBound);
    }

    /** Called for every view port that sees the decal. */
    @Override
    public void runControlRender(RenderManager renderManager, ViewPort viewPort) {
        super.runControlRender(renderManager, viewPort);
        DecalQueue queue = DecalQueue.find(viewPort);
        if (queue != null) {
            queue.add(this);
        }
    }

    /** Does nothing, because the bound follows from the size. */
    @Override
    public void updateModelBound() {
    }

    /**
     * Not supported. Use {@link #setSize(float, float, float)}.
     */
    @Override
    public void setModelBound(BoundingVolume modelBound) {
        throw new UnsupportedOperationException("The bound of a decal is given by its size.");
    }

    @Override
    public int getVertexCount() {
        return 0;
    }

    @Override
    public int getTriangleCount() {
        return 0;
    }

    /** Decals have no surface of their own, so nothing collides with them. */
    @Override
    public int collideWith(Collidable other, CollisionResults results) {
        return 0;
    }

    @Override
    public void depthFirstTraversal(SceneGraphVisitor visitor, DFSMode mode) {
        visitor.visit(this);
    }

    @Override
    protected void breadthFirstTraversal(SceneGraphVisitor visitor, Queue<Spatial> queue) {
        visitor.visit(this);
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        modelBound = (BoundingBox) modelBound.clone();
        color = color.clone();
        atlasRect = atlasRect.clone();
        sequence = NEXT_SEQUENCE.getAndIncrement();
        material = cloner.clone(material);
        materialId = DecalQueue.getId(material);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        // As for geometries, a material from a file is loaded from there again.
        oc.write(material.getAssetName(), "materialName", null);
        oc.write(material, "material", null);
        oc.write(getSize(), "size", null);
        oc.write(color, "color", null);
        oc.write(atlasRect, "atlasRect", null);
        oc.write(fadeStartAngle, "fadeStartAngle", 0f);
        oc.write(fadeEndAngle, "fadeEndAngle", 0f);
        oc.write(maxDistance, "maxDistance", 0f);
        oc.write(sortOrder, "sortOrder", 0);
        oc.write(layer, "layer", 0);
        oc.write(lifetime, "lifetime", 0f);
        oc.write(fadeInTime, "fadeInTime", 0f);
        oc.write(fadeOutTime, "fadeOutTime", 0f);
        oc.write(age, "age", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        String materialName = ic.readString("materialName", null);
        if (materialName != null) {
            try {
                material = im.getAssetManager().loadMaterial(materialName);
            } catch (AssetNotFoundException ex) {
                logger.log(Level.FINE, "Cannot find {0}, using the saved material.", materialName);
            }
        }
        if (material == null) {
            material = (Material) ic.readSavable("material", null);
        }
        materialId = DecalQueue.getId(material);
        Vector3f size = (Vector3f) ic.readSavable("size", new Vector3f(1f, 1f, 1f));
        setSize(size.x, size.y, size.z);
        color = (ColorRGBA) ic.readSavable("color", color);
        atlasRect = (Vector4f) ic.readSavable("atlasRect", atlasRect);
        fadeStartAngle = ic.readFloat("fadeStartAngle", 0f);
        fadeEndAngle = ic.readFloat("fadeEndAngle", 0f);
        maxDistance = ic.readFloat("maxDistance", 0f);
        sortOrder = ic.readInt("sortOrder", 0);
        layer = ic.readInt("layer", 0);
        lifetime = ic.readFloat("lifetime", 0f);
        fadeInTime = ic.readFloat("fadeInTime", 0f);
        fadeOutTime = ic.readFloat("fadeOutTime", 0f);
        age = ic.readFloat("age", 0f);
    }
}
