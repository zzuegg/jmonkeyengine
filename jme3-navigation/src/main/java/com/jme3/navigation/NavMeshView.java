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

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.Poly;
import org.recast4j.detour.PolyDetail;

/**
 * Shows a navigation mesh, to find out where characters can walk and where they can't. Each area
 * has a color of its own. Links are drawn as arcs, and closed or unconnected ones in red.
 *
 * <pre>
 * rootNode.attachChild(new NavMeshView(assetManager, navMesh));
 * </pre>
 *
 * <p>It follows changes of the navigation mesh while it is attached to the scene.
 */
public class NavMeshView extends Node {

    private static final int NUM_COLORS = 7;
    private static final ColorRGBA CLOSED = new ColorRGBA(0.9f, 0.05f, 0.05f, 1f);
    private static final int ARC_SEGMENTS = 12;

    private final NavMesh navMesh;
    private final Material surfaceMaterial;
    private final Material lineMaterial;
    private final Map<MeshData, Node> tiles = new IdentityHashMap<>();
    private Geometry links;
    private int version = -1;

    /**
     * Creates a view.
     *
     * @param assetManager for loading materials (not null)
     * @param navMesh the navigation mesh to show (not null, alias created)
     */
    public NavMeshView(AssetManager assetManager, NavMesh navMesh) {
        super("Navigation mesh");
        this.navMesh = navMesh;
        setShadowMode(RenderQueue.ShadowMode.Off);
        setUserData(NavArea.USER_DATA, NavArea.IGNORED);

        surfaceMaterial = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        surfaceMaterial.setBoolean("VertexColor", true);
        RenderState state = surfaceMaterial.getAdditionalRenderState();
        state.setBlendMode(RenderState.BlendMode.Alpha);
        state.setDepthWrite(false);
        state.setPolyOffset(-1f, -1f);

        lineMaterial = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        lineMaterial.setBoolean("VertexColor", true);

        setLocalTranslation(0f, navMesh.getSettings().getCellHeight() * 0.5f, 0f);
        updateView();
    }

    /**
     * Returns the color of an area.
     *
     * @param area the area, see {@link NavArea}
     * @return a new color in linear space
     */
    public static ColorRGBA getColor(int area) {
        switch (Math.floorMod(area - NavArea.GROUND, NUM_COLORS)) {
            case 0:
                return new ColorRGBA(0.0f, 0.15f, 0.7f, 1f);
            case 1:
                return new ColorRGBA(0.9f, 0.2f, 0.0f, 1f);
            case 2:
                return new ColorRGBA(0.1f, 0.6f, 0.1f, 1f);
            case 3:
                return new ColorRGBA(0.6f, 0.1f, 0.65f, 1f);
            case 4:
                return new ColorRGBA(0.85f, 0.7f, 0.0f, 1f);
            case 5:
                return new ColorRGBA(0.0f, 0.65f, 0.6f, 1f);
            default:
                return new ColorRGBA(0.8f, 0.2f, 0.4f, 1f);
        }
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        if (version != navMesh.getVersion()) {
            updateView();
        }
    }

    private void updateView() {
        List<MeshData> current = new ArrayList<>();
        Geometry newLinks = navMesh.read(query -> {
            version = navMesh.getVersion();
            navMesh.forEachTile(current::add);
            return createLinks();
        });

        Set<MeshData> remaining = Collections.newSetFromMap(new IdentityHashMap<>());
        remaining.addAll(current);
        tiles.entrySet().removeIf(entry -> {
            boolean gone = !remaining.contains(entry.getKey());
            if (gone) {
                entry.getValue().removeFromParent();
            }
            return gone;
        });
        for (MeshData tile : current) {
            if (!tiles.containsKey(tile)) {
                Node node = createTile(tile);
                tiles.put(tile, node);
                attachChild(node);
            }
        }

        if (links != null) {
            links.removeFromParent();
        }
        links = newLinks;
        if (links != null) {
            attachChild(links);
        }
    }

    /**
     * Collects vertices that all have a color of their own.
     */
    private static final class Vertices {
        private final List<Vector3f> positions = new ArrayList<>();
        private final List<ColorRGBA> colors = new ArrayList<>();

        void add(Vector3f position, ColorRGBA color) {
            positions.add(position);
            colors.add(color);
        }

        Geometry createGeometry(String name, Mesh.Mode mode, Material material) {
            Mesh mesh = new Mesh();
            mesh.setMode(mode);
            mesh.setBuffer(VertexBuffer.Type.Position, 3,
                    BufferUtils.createFloatBuffer(positions.toArray(new Vector3f[0])));
            mesh.setBuffer(VertexBuffer.Type.Color, 4,
                    BufferUtils.createFloatBuffer(colors.toArray(new ColorRGBA[0])));
            mesh.updateBound();
            Geometry geometry = new Geometry(name, mesh);
            geometry.setMaterial(material);
            return geometry;
        }
    }

    private static Vector3f vector(float[] array, int index) {
        return new Vector3f(array[index * 3], array[index * 3 + 1], array[index * 3 + 2]);
    }

    private Node createTile(MeshData data) {
        Vertices surface = new Vertices();
        Vertices lines = new Vertices();
        for (int i = 0; i < data.header.offMeshBase; ++i) {
            Poly polygon = data.polys[i];
            ColorRGBA color = getColor(polygon.getArea());
            ColorRGBA fill = color.clone().setAlpha(0.5f);
            ColorRGBA inner = color.mult(0.5f).setAlpha(1f);
            ColorRGBA border = new ColorRGBA(0.01f, 0.01f, 0.02f, 1f);

            PolyDetail detail = data.detailMeshes[i];
            for (int t = 0; t < detail.triCount; ++t) {
                int triangle = (detail.triBase + t) * 4;
                Vector3f[] corners = new Vector3f[3];
                for (int c = 0; c < 3; ++c) {
                    int vertex = data.detailTris[triangle + c];
                    corners[c] = vertex < polygon.vertCount
                            ? vector(data.verts, polygon.verts[vertex])
                            : vector(data.detailVerts,
                                    detail.vertBase + vertex - polygon.vertCount);
                    surface.add(corners[c], fill);
                }
                // Lines follow the ground, so take them from the triangles.
                int flags = data.detailTris[triangle + 3];
                for (int c = 0; c < 3; ++c) {
                    if (org.recast4j.detour.NavMesh.getDetailTriEdgeFlags(flags, c) != 0) {
                        Vector3f from = corners[c];
                        Vector3f to = corners[(c + 1) % 3];
                        ColorRGBA line = isBorder(data, polygon, from, to) ? border : inner;
                        lines.add(from, line);
                        lines.add(to, line);
                    }
                }
            }
        }

        Node node = new Node("Tile " + data.header.x + ", " + data.header.y);
        Geometry surfaceGeometry =
                surface.createGeometry("Surface", Mesh.Mode.Triangles, surfaceMaterial);
        surfaceGeometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        node.attachChild(surfaceGeometry);
        node.attachChild(lines.createGeometry("Lines", Mesh.Mode.Lines, lineMaterial));
        return node;
    }

    /**
     * Returns whether a line lies on an edge of a polygon that leads nowhere.
     */
    private static boolean isBorder(MeshData data, Poly polygon, Vector3f from, Vector3f to) {
        float x = (from.x + to.x) / 2f;
        float z = (from.z + to.z) / 2f;
        float smallest = Float.POSITIVE_INFINITY;
        boolean border = false;
        for (int i = 0; i < polygon.vertCount; ++i) {
            Vector3f a = vector(data.verts, polygon.verts[i]);
            Vector3f b = vector(data.verts, polygon.verts[(i + 1) % polygon.vertCount]);
            float dx = b.x - a.x;
            float dz = b.z - a.z;
            float lengthSquared = dx * dx + dz * dz;
            float t = lengthSquared == 0f ? 0f
                    : FastMath.clamp(((x - a.x) * dx + (z - a.z) * dz) / lengthSquared, 0f, 1f);
            float distance = FastMath.sqr(a.x + dx * t - x) + FastMath.sqr(a.z + dz * t - z);
            if (distance < smallest) {
                smallest = distance;
                border = polygon.neis[i] == 0;
            }
        }
        return border;
    }

    private Geometry createLinks() {
        Vertices lines = new Vertices();
        for (NavLink link : navMesh.getLinks()) {
            boolean usable = navMesh.isLinkEnabled(link) && navMesh.isConnected(link);
            ColorRGBA color = usable ? getColor(link.getArea() + 4) : CLOSED;
            Vector3f start = link.getStart();
            Vector3f end = link.getEnd();
            float height = start.distance(end) * 0.25f;
            Vector3f previous = start;
            for (int i = 1; i <= ARC_SEGMENTS; ++i) {
                float t = (float) i / ARC_SEGMENTS;
                Vector3f next = new Vector3f().interpolateLocal(start, end, t);
                next.y += height * 4f * t * (1f - t);
                lines.add(previous, color);
                lines.add(next, color);
                previous = next;
            }
            addArrow(lines, start, end, height, color);
            if (link.isTwoWay()) {
                addArrow(lines, end, start, height, color);
            }
        }
        return lines.positions.isEmpty() ? null
                : lines.createGeometry("Links", Mesh.Mode.Lines, lineMaterial);
    }

    /**
     * Adds the tip of an arrow at the end of an arc.
     */
    private void addArrow(Vertices lines, Vector3f start, Vector3f end, float height,
            ColorRGBA color) {
        Vector3f direction = end.subtract(start);
        direction.y -= height * 4f; // the slope of the arc at its end
        if (direction.lengthSquared() == 0f) {
            return;
        }
        direction.normalizeLocal();
        Vector3f side = direction.cross(Vector3f.UNIT_Y);
        if (side.lengthSquared() < 1e-4f) {
            side.set(Vector3f.UNIT_X);
        }
        float size = navMesh.getSettings().getAgentRadius() * 0.7f;
        side.normalizeLocal().multLocal(size * 0.5f);
        Vector3f back = end.subtract(direction.mult(size));
        lines.add(end, color);
        lines.add(back.add(side), color);
        lines.add(end, color);
        lines.add(back.subtract(side), color);
    }
}
