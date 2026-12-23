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

import com.jme3.bounding.BoundingBox;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.VarType;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * One level of detail of a {@link VegetationType}. It covers a disc around the camera with cells.
 * Farther levels have larger cells, so the number of cells is about the same for all of them.
 *
 * <p>The disc shrinks as soon as it would touch a cell that isn't ready, and grows back slowly
 * once the cell arrives. The shader fades from one level to the next at the edge of the disc, so
 * nothing pops up, however late cells arrive.
 */
final class VegetationLayer {

    /** The fraction of the radius over which a level fades into the next one. */
    private static final float FADE = 0.15f;
    /** Cells are requested this much earlier than they are drawn. */
    private static final float PREFETCH = 1.15f;
    /** Cells are dropped once they are this much farther away than they are drawn. */
    private static final float KEEP = 1.4f;
    /** Wider than the rank at which plants shrink, see Vegetation.glsllib. */
    private static final float RANK_RANGE = 1.1f;

    final VegetationType type;
    final float fullRadius;
    final Node node;
    /** The number of grid points along the edge of a cell. */
    final int gridSize;
    final double cellSize;

    private final PlantModel model;
    private final VegetationLayer inner;
    private final boolean outermost;
    private final Map<Long, VegetationCell> cells = new HashMap<>();
    private final Vector4f lodParam = new Vector4f();
    private final Vector2f thinningParam = new Vector2f();

    private float radius;
    private float missingDistance;
    private long updateCount;

    /**
     * @param inner the previous level of detail, or null
     * @param outermost true if there is no further level
     * @param plantHeight the height of the first model
     */
    VegetationLayer(VegetationType type, PlantModel model, float fullRadius,
            VegetationLayer inner, boolean outermost, float plantHeight) {
        this.type = type;
        this.model = model;
        this.fullRadius = fullRadius;
        this.inner = inner;
        this.outermost = outermost;

        double spacing = Placement.getSpacing(type);
        int size = 1;
        while (size < 64 && 1.5 * size * spacing < fullRadius / 4) {
            size *= 2;
        }
        this.gridSize = size;
        this.cellSize = size * spacing;

        node = new Node(type.getName());
        node.setShadowMode(type.getShadowMode());
        node.addMatParamOverride(new MatParamOverride(VarType.Vector4, "VegetationLod", lodParam));
        node.addMatParamOverride(
                new MatParamOverride(VarType.Vector2, "VegetationThinning", thinningParam));
        for (Geometry part : model.parts) {
            Material material = part.getMaterial();
            boolean leaf = PlantModel.isLeaf(material);
            material.setBoolean("UseInstancing", true);
            material.setFloat("PlantHeight", Math.max(plantHeight, 0.001f));
            if (type.getBend() != 0f || type.getSway() != 0f || type.getFlutter() != 0f) {
                material.setVector3("WindResponse", new Vector3f(
                        type.getBend(), type.getSway(), leaf ? type.getFlutter() : 0f));
            }
            if (type.getColorVariation() != 0f) {
                material.setFloat("ColorVariation", type.getColorVariation());
            }
            ColorRGBA light = type.getTranslucency();
            boolean impostor = material.getTextureParam("ImpostorColorMap") != null;
            if ((leaf || impostor) && light.r + light.g + light.b > 0f) {
                material.setColor("Translucency", light);
            }
        }
    }

    static long getKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    Collection<VegetationCell> getCells() {
        return cells.values();
    }

    float getRadius() {
        return radius;
    }

    /**
     * Finds the cells that are needed around a point.
     *
     * @param requests receives those that must be placed (modified)
     */
    void findMissingCells(Vector3f center, List<VegetationRequest> requests) {
        updateCount++;
        float reach = fullRadius * PREFETCH;
        int minX = (int) Math.floor((center.x - reach) / cellSize);
        int maxX = (int) Math.floor((center.x + reach) / cellSize);
        int minZ = (int) Math.floor((center.z - reach) / cellSize);
        int maxZ = (int) Math.floor((center.z + reach) / cellSize);
        missingDistance = Float.POSITIVE_INFINITY;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                float distance = getDistance(x, z, center);
                if (distance >= reach) {
                    continue;
                }
                VegetationCell cell = cells.get(getKey(x, z));
                boolean missing = cell == null || cell.placement == null;
                if (missing) {
                    missingDistance = Math.min(missingDistance, distance);
                }
                if (cell == null || (!cell.loading && (missing || cell.outdated))) {
                    requests.add(new VegetationRequest(this, x, z, distance / fullRadius));
                }
                if (cell != null) {
                    cell.lastNeeded = updateCount;
                }
            }
        }
    }

    private float getDistance(int x, int z, Vector3f center) {
        double minX = x * cellSize;
        double minZ = z * cellSize;
        double dx = Math.max(0, Math.max(minX - center.x, center.x - minX - cellSize));
        double dz = Math.max(0, Math.max(minZ - center.z, center.z - minZ - cellSize));
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Marks a cell as being placed.
     */
    void startLoading(int x, int z) {
        VegetationCell cell = cells.computeIfAbsent(getKey(x, z), key -> new VegetationCell(x, z));
        cell.loading = true;
        cell.outdated = false;
        cell.lastNeeded = updateCount;
    }

    /**
     * Forgets which cells are being placed, so that they are requested again.
     */
    void cancelLoading() {
        for (VegetationCell cell : cells.values()) {
            if (cell.loading) {
                cancelLoading(cell.x, cell.z);
            }
        }
    }

    /**
     * Forgets that a cell is being placed, so that it is requested again.
     */
    void cancelLoading(int x, int z) {
        VegetationCell cell = cells.get(getKey(x, z));
        cell.loading = false;
        cell.outdated = true;
    }

    /**
     * Shows the plants that were placed in a cell.
     *
     * @param placement the plants, or null if an error occurred
     */
    void finishLoading(int x, int z, Placement placement) {
        VegetationCell cell = cells.get(getKey(x, z));
        cell.loading = false;
        if (placement == null) {
            // Without its plants, the cell counts as empty, so that it isn't tried over and over.
            if (cell.placement == null) {
                cell.placement = Placement.EMPTY;
            }
            return;
        }
        removeGeometries(cell);
        cell.placement = placement;
        int count = placement.ranks.length;
        if (count == 0) {
            return;
        }

        cell.instances = new VertexBuffer(VertexBuffer.Type.InstanceData);
        cell.instances.setInstanced(true);
        cell.instances.setupData(VertexBuffer.Usage.Static, Placement.INSTANCE_SIZE,
                VertexBuffer.Format.Float, placement.instances);
        BoundingBox bounds = getBounds(placement);
        cell.geometries = new VegetationGeometry[model.parts.size()];
        for (int i = 0; i < cell.geometries.length; i++) {
            Geometry part = model.parts.get(i);
            cell.geometries[i] = new VegetationGeometry(type.getName(), part.getMesh(),
                    part.getMaterial(), cell.instances, bounds);
            node.attachChild(cell.geometries[i]);
        }
    }

    /**
     * Returns bounds that contain all plants, however they are turned or bent by the wind.
     */
    private BoundingBox getBounds(Placement placement) {
        BoundingBox box = model.bounds;
        Vector3f center = box.getCenter();
        float height = Math.max(Math.abs(center.y + box.getYExtent()),
                Math.abs(center.y - box.getYExtent()));
        float width = FastMath.sqrt(FastMath.sqr(Math.abs(center.x) + box.getXExtent())
                + FastMath.sqr(Math.abs(center.z) + box.getZExtent()));
        float below = Math.max(0f, box.getYExtent() - center.y);
        float above = Math.max(0f, box.getYExtent() + center.y);
        if (type.getAlignment() != VegetationType.Alignment.Upright) {
            float reach = FastMath.sqrt(width * width + height * height);
            width = reach;
            below = reach;
            above = reach;
        }
        width += 0.6f * height;
        above += 0.1f * height;
        float scale = type.getMaxScale();
        Vector3f min = placement.min.subtract(width * scale, below * scale, width * scale);
        Vector3f max = placement.max.add(width * scale, above * scale, width * scale);
        return new BoundingBox(min, max);
    }

    private void removeGeometries(VegetationCell cell) {
        if (cell.geometries != null) {
            for (VegetationGeometry geometry : cell.geometries) {
                node.detachChild(geometry);
            }
            cell.geometries = null;
            cell.instances.dispose();
            cell.instances = null;
        }
    }

    /**
     * Updates how far this level reaches.
     *
     * @param maxGrowth how much the radius may grow, as a fraction of its full size
     * @return true if it reaches as far as it should
     */
    boolean updateRadius(float maxGrowth) {
        float allowed = Math.min(fullRadius, missingDistance);
        radius = Math.min(allowed, radius + maxGrowth * fullRadius);
        return radius >= fullRadius;
    }

    /**
     * Updates the shader parameters and decides which plants are drawn.
     *
     * @param center the position of the camera
     * @param greatestRadius the radius of the last level of the same type
     */
    void updateVisibility(Vector3f center, float greatestRadius) {
        float innerStart = 0f;
        if (inner == null) {
            lodParam.x = -1f;
            lodParam.y = 1e6f;
        } else {
            innerStart = (1f - FADE) * inner.radius;
            lodParam.x = innerStart;
            lodParam.y = 1f / Math.max(FADE * inner.radius, 1e-4f);
        }
        if (outermost) {
            lodParam.z = 0f;
            lodParam.w = 0f;
        } else {
            lodParam.z = (1f - FADE) * radius;
            lodParam.w = 1f / Math.max(FADE * radius, 1e-4f);
        }
        float thinningStart = type.getThinningStart() * greatestRadius;
        float thinningScale = 1f / Math.max(greatestRadius - thinningStart, 1e-4f);
        thinningParam.set(thinningStart, thinningScale);

        for (Iterator<VegetationCell> it = cells.values().iterator(); it.hasNext();) {
            VegetationCell cell = it.next();
            if (cell.lastNeeded != updateCount && !cell.loading
                    && getDistance(cell.x, cell.z, center) > KEEP * fullRadius) {
                removeGeometries(cell);
                it.remove();
                continue;
            }
            if (cell.geometries == null) {
                continue;
            }
            float nearest = cell.getMinDistance(center);
            int count = 0;
            if (nearest < Math.min(radius, greatestRadius)
                    && cell.getMaxDistance(center) >= innerStart) {
                float t = FastMath.saturate((nearest - thinningStart) * thinningScale);
                // This leaves room for rounding errors in the shader.
                count = cell.countBelow(RANK_RANGE * (1f - t) * (1f - t) + 1e-3f);
            }
            for (VegetationGeometry geometry : cell.geometries) {
                geometry.setNumShown(count);
            }
        }
    }

    /**
     * Places the plants in a rectangle again, but shows the old ones until this is done.
     */
    void invalidate(float minX, float minZ, float maxX, float maxZ) {
        for (VegetationCell cell : cells.values()) {
            double x = cell.x * cellSize;
            double z = cell.z * cellSize;
            if (x <= maxX && x + cellSize >= minX && z <= maxZ && z + cellSize >= minZ) {
                cell.outdated = true;
            }
        }
    }

    /**
     * Frees the memory of all cells.
     */
    void clear() {
        for (VegetationCell cell : cells.values()) {
            removeGeometries(cell);
        }
        cells.clear();
    }
}
