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
package com.jme3.navigation;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.NavMeshBuilder;
import org.recast4j.detour.NavMeshDataCreateParams;
import org.recast4j.recast.AreaModification;
import org.recast4j.recast.CompactHeightfield;
import org.recast4j.recast.ContourSet;
import org.recast4j.recast.ConvexVolume;
import org.recast4j.recast.Heightfield;
import org.recast4j.recast.PolyMesh;
import org.recast4j.recast.PolyMeshDetail;
import org.recast4j.recast.RecastArea;
import org.recast4j.recast.RecastCompact;
import org.recast4j.recast.RecastConfig;
import org.recast4j.recast.RecastConstants;
import org.recast4j.recast.RecastConstants.PartitionType;
import org.recast4j.recast.RecastContour;
import org.recast4j.recast.RecastFilter;
import org.recast4j.recast.RecastMesh;
import org.recast4j.recast.RecastMeshDetail;
import org.recast4j.recast.RecastRegion;
import org.recast4j.recast.Telemetry;

/**
 * Builds single tiles of a navigation mesh. Tiles can be built on several threads at once.
 */
final class TileBuilder {

    /** The number of corners that a polygon can have at most. */
    static final int MAX_CORNERS = 6;

    private final NavMeshSettings settings;
    private final RecastConfig config;

    TileBuilder(NavMeshSettings settings) {
        this.settings = settings.clone();
        float cellSize = settings.getCellSize();
        float regionArea = settings.getMinRegionSize() * settings.getMinRegionSize();
        // Heights are rounded, so a step that is exactly as high as allowed needs some tolerance.
        float climb = settings.getMaxClimb() + settings.getCellHeight() * 0.01f;
        config = new RecastConfig(true, settings.getTileCells(), settings.getTileCells(),
                RecastConfig.calcBorder(settings.getAgentRadius(), cellSize),
                PartitionType.WATERSHED, cellSize, settings.getCellHeight(), settings.getMaxSlope(),
                true, true, true, settings.getAgentHeight(), settings.getAgentRadius(), climb,
                regionArea, regionArea * 4f, 12f * settings.getAgentRadius() * 2f, 1.3f,
                MAX_CORNERS, true, 6f, 1f, new AreaModification(NavArea.GROUND));
    }

    /**
     * Returns the part of the world that a tile depends on, which is larger than the tile.
     */
    BoundingBox getRegion(int tileX, int tileZ) {
        float size = settings.getTileSize();
        float border = config.borderSize * settings.getCellSize();
        BoundingBox region = new BoundingBox();
        region.setCenter((tileX + 0.5f) * size, 0f, (tileZ + 0.5f) * size);
        region.setXExtent(size / 2f + border);
        region.setZExtent(size / 2f + border);
        region.setYExtent(Float.POSITIVE_INFINITY);
        return region;
    }

    /**
     * Builds a tile.
     *
     * @param links all links; those that start elsewhere are left out
     * @return the tile, or null if there is nowhere to walk
     */
    MeshData build(int tileX, int tileZ, List<? extends NavMeshSource> sources,
            List<NavVolume> volumes, List<NavMesh.LinkEntry> links) throws IOException {
        BoundingBox region = getRegion(tileX, tileZ);
        NavGeometry geometry = new NavGeometry(settings.getMaxSlope());
        for (NavMeshSource source : sources) {
            BoundingBox bounds = source.getBounds();
            if (bounds == null || SceneSource.overlaps(region, bounds)) {
                source.collect(region, geometry);
            }
        }
        if (geometry.isEmpty()) {
            return null;
        }

        List<ConvexVolume> convexVolumes = new ArrayList<>();
        for (NavVolume volume : volumes) {
            if (SceneSource.overlaps(region, volume.getBounds())) {
                convexVolumes.add(volume.toConvexVolume());
            }
        }

        try {
            return build(tileX, tileZ, true, region, geometry, convexVolumes, links);
        } catch (IndexOutOfBoundsException exception) {
            // recast4j 1.5.11 fails for polygons where no detail can be found. Without details,
            // heights are less exact.
            return build(tileX, tileZ, false, region, geometry, convexVolumes, links);
        }
    }

    private MeshData build(int tileX, int tileZ, boolean withDetail, BoundingBox region,
            NavGeometry geometry, List<ConvexVolume> volumes, List<NavMesh.LinkEntry> links) {
        // Surfaces are rounded up to whole cells. With the half cell here and below, that becomes
        // rounding to the nearest one. Whole numbers of cells make neighbors agree on the steps.
        float cellHeight = settings.getCellHeight();
        float minY = ((float) Math.floor(geometry.getMinY() / cellHeight) - 1.5f) * cellHeight;
        float maxY = ((float) Math.ceil(geometry.getMaxY() / cellHeight) + 1.5f) * cellHeight;
        Vector3f min = region.getMin(null);
        Vector3f max = region.getMax(null);
        int width = config.tileSizeX + config.borderSize * 2;
        int depth = config.tileSizeZ + config.borderSize * 2;
        Heightfield heightfield = new Heightfield(width, depth, new float[] {min.x, minY, min.z},
                new float[] {max.x, maxY, max.z}, config.cs, config.ch, config.borderSize);
        Telemetry telemetry = new Telemetry();
        geometry.rasterize(heightfield, config.walkableClimb, telemetry);

        RecastFilter.filterLowHangingWalkableObstacles(telemetry, config.walkableClimb,
                heightfield);
        RecastFilter.filterLedgeSpans(telemetry, config.walkableHeight, config.walkableClimb,
                heightfield);
        RecastFilter.filterWalkableLowHeightSpans(telemetry, config.walkableHeight, heightfield);

        CompactHeightfield field = RecastCompact.buildCompactHeightfield(telemetry,
                config.walkableHeight, config.walkableClimb, heightfield);
        for (int i = 0; i < field.spanCount; ++i) {
            if (field.areas[i] == NavGeometry.BLOCKED) {
                field.areas[i] = NavArea.NOT_WALKABLE;
            }
        }
        // Volumes come before the edges are cut off, so that characters also keep away from
        // forbidden ones.
        for (ConvexVolume volume : volumes) {
            RecastArea.markConvexPolyArea(telemetry, volume.verts, volume.hmin, volume.hmax,
                    volume.areaMod, field);
        }
        RecastArea.erodeWalkableArea(telemetry, config.walkableRadius, field);
        RecastRegion.buildDistanceField(telemetry, field);
        RecastRegion.buildRegions(telemetry, field, config.minRegionArea, config.mergeRegionArea);
        ContourSet contours = RecastContour.buildContours(telemetry, field,
                config.maxSimplificationError, config.maxEdgeLen,
                RecastConstants.RC_CONTOUR_TESS_WALL_EDGES);
        PolyMesh mesh = RecastMesh.buildPolyMesh(telemetry, contours, config.maxVertsPerPoly);
        if (mesh.npolys == 0) {
            return null;
        }
        PolyMeshDetail detail = !withDetail ? null : RecastMeshDetail.buildPolyMeshDetail(telemetry,
                mesh, field, config.detailSampleDist, config.detailSampleMaxError);

        NavMeshDataCreateParams params = new NavMeshDataCreateParams();
        params.verts = mesh.verts;
        params.vertCount = mesh.nverts;
        params.polys = mesh.polys;
        params.polyAreas = mesh.areas;
        params.polyFlags = new int[mesh.npolys];
        for (int i = 0; i < mesh.npolys; ++i) {
            params.polyFlags[i] = NavFilter.flags(true);
        }
        params.polyCount = mesh.npolys;
        params.nvp = mesh.nvp;
        if (detail != null) {
            // Recast puts them one cell higher than the corners of the polygons.
            for (int i = 0; i < detail.nverts; ++i) {
                detail.verts[i * 3 + 1] -= cellHeight * 1.5f;
            }
            params.detailMeshes = detail.meshes;
            params.detailVerts = detail.verts;
            params.detailVertsCount = detail.nverts;
            params.detailTris = detail.tris;
            params.detailTriCount = detail.ntris;
        }
        params.walkableHeight = settings.getAgentHeight();
        params.walkableRadius = settings.getAgentRadius();
        params.walkableClimb = settings.getMaxClimb();
        mesh.bmin[1] -= cellHeight * 0.5f;
        mesh.bmax[1] -= cellHeight * 0.5f;
        params.bmin = mesh.bmin;
        params.bmax = mesh.bmax;
        params.cs = config.cs;
        params.ch = config.ch;
        params.buildBvTree = true;
        params.tileX = tileX;
        params.tileZ = tileZ;
        addLinks(params, tileX, tileZ, links);
        return NavMeshBuilder.createNavMeshData(params);
    }

    private void addLinks(NavMeshDataCreateParams params, int tileX, int tileZ,
            List<NavMesh.LinkEntry> links) {
        float size = settings.getTileSize();
        List<NavMesh.LinkEntry> used = new ArrayList<>();
        for (NavMesh.LinkEntry entry : links) {
            Vector3f start = entry.link.getStart();
            if ((int) Math.floor(start.x / size) == tileX && (int) Math.floor(start.z / size) == tileZ) {
                used.add(entry);
            }
        }
        int count = used.size();
        params.offMeshConCount = count;
        params.offMeshConVerts = new float[count * 6];
        params.offMeshConRad = new float[count];
        params.offMeshConDir = new int[count];
        params.offMeshConAreas = new int[count];
        params.offMeshConFlags = new int[count];
        params.offMeshConUserID = new int[count];
        for (int i = 0; i < count; ++i) {
            NavLink link = used.get(i).link;
            Vector3f start = link.getStart();
            Vector3f end = link.getEnd();
            System.arraycopy(new float[] {start.x, start.y, start.z, end.x, end.y, end.z}, 0,
                    params.offMeshConVerts, i * 6, 6);
            params.offMeshConRad[i] = link.getRadius() > 0f ? link.getRadius()
                    : settings.getAgentRadius() * 2f;
            params.offMeshConDir[i] =
                    link.isTwoWay() ? org.recast4j.detour.NavMesh.DT_OFFMESH_CON_BIDIR : 0;
            params.offMeshConAreas[i] = link.getArea();
            params.offMeshConFlags[i] = NavFilter.flags(link.isEnabled());
            params.offMeshConUserID[i] = used.get(i).id;
        }
    }
}
