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
package com.jme3.meshopt;

import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.control.LodControl;
import com.jme3.scene.mesh.MeshletData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Prepares models for fast rendering: reorders triangles and vertices for the
 * GPU, and creates levels of detail and meshlets.
 * <p>
 * This takes time and needs native code that is only available on desktop
 * platforms. Run it once, when you import a model, and save the result:
 * <pre>
 * Spatial model = assetManager.loadModel("Models/Statue.gltf");
 * new ModelOptimizer().optimize(model);
 * BinaryExporter.getInstance().save(model, file);
 * </pre>
 * The saved model loads and draws on every platform.
 * <p>
 * The model must not be batched or attached to an
 * {@link com.jme3.scene.instancing.InstancedNode} yet, because those keep
 * copies of the vertex data.
 */
public class ModelOptimizer {

    private static final Logger logger = Logger.getLogger(ModelOptimizer.class.getName());

    /**
     * Coarser levels are not worth another draw call setup.
     */
    private static final int MIN_LOD_TRIANGLES = 32;
    /**
     * A level that keeps more than this part of the previous one is dropped.
     */
    private static final float MAX_LOD_RATIO = 0.85f;

    private int maxLodLevels = 5;
    private float lodReduction = 0.5f;
    private float maxLodError = 0.05f;
    private boolean lodControls = true;
    private boolean meshlets = true;

    /**
     * Creates an optimizer that makes LOD levels and meshlets.
     */
    public ModelOptimizer() {
    }

    /**
     * Returns the largest number of LOD levels per mesh.
     *
     * @return the number of levels, including full detail
     * @see #setMaxLodLevels(int)
     */
    public int getMaxLodLevels() {
        return maxLodLevels;
    }

    /**
     * Sets the largest number of LOD levels per mesh. A mesh gets fewer if it
     * can't be simplified further without passing the largest error. New levels
     * replace those a mesh already has. If none can be made, the old ones stay.
     *
     * @param maxLodLevels the number of levels including full detail
     * (default=5), or 1 to keep the levels a mesh already has
     */
    public void setMaxLodLevels(int maxLodLevels) {
        if (maxLodLevels < 1) {
            throw new IllegalArgumentException("There must be at least 1 level.");
        }
        this.maxLodLevels = maxLodLevels;
    }

    /**
     * Returns the part of the triangles each LOD level keeps.
     *
     * @return the part, between 0 and 1
     * @see #setLodReduction(float)
     */
    public float getLodReduction() {
        return lodReduction;
    }

    /**
     * Sets the part of the triangles each LOD level keeps from the level
     * before it.
     *
     * @param lodReduction the part, between 0 and 0.8 (default=0.5)
     */
    public void setLodReduction(float lodReduction) {
        if (!(lodReduction > 0f && lodReduction <= 0.8f)) {
            throw new IllegalArgumentException("The reduction must be between 0 and 0.8.");
        }
        this.lodReduction = lodReduction;
    }

    /**
     * Returns the largest error of LOD levels.
     *
     * @return the error relative to the size of the mesh
     * @see #setMaxLodError(float)
     */
    public float getMaxLodError() {
        return maxLodError;
    }

    /**
     * Sets how far the surface may move in LOD levels. This does not limit
     * meshlets, where the renderer decides which error it accepts.
     *
     * @param maxLodError the error relative to the longest side of the
     * bounding box of the mesh (default=0.05)
     */
    public void setMaxLodError(float maxLodError) {
        if (!(maxLodError > 0f)) {
            throw new IllegalArgumentException("The error must be above 0.");
        }
        this.maxLodError = maxLodError;
    }

    /**
     * Tells whether LOD controls are added.
     *
     * @return true if they are
     * @see #setLodControls(boolean)
     */
    public boolean isLodControls() {
        return lodControls;
    }

    /**
     * Sets whether geometries with LOD levels get a {@link LodControl}, which
     * picks the level by size on screen. A geometry that has a control keeps
     * it, unless its mesh has no LOD levels.
     *
     * @param lodControls true to add controls (default=true)
     */
    public void setLodControls(boolean lodControls) {
        this.lodControls = lodControls;
    }

    /**
     * Tells whether meshlets are created.
     *
     * @return true if they are
     * @see #setMeshlets(boolean)
     */
    public boolean isMeshlets() {
        return meshlets;
    }

    /**
     * Sets whether meshlets are created, for renderers that can draw them.
     *
     * @param meshlets true to create meshlets (default=true)
     */
    public void setMeshlets(boolean meshlets) {
        this.meshlets = meshlets;
    }

    /**
     * Optimizes all meshes of a model. Meshes that can't be optimized, such
     * as lines, stay as they are. So do meshes that something else keeps
     * changing: those of {@link Geometry} subclasses, such as particles and
     * terrain, and those with a streamed position buffer, unless that is for
     * skinning.
     * <p>
     * Models with several materials consist of several meshes. Where they
     * touch, all their levels of detail keep the edge as it is, so that no
     * gaps open between them.
     *
     * @param model the model to change
     */
    public void optimize(Spatial model) {
        List<Geometry> geometries = new ArrayList<>();
        Set<Mesh> managed = Collections.newSetFromMap(new IdentityHashMap<>());
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry && ((Geometry) spatial).getMesh() != null) {
                Geometry geometry = (Geometry) spatial;
                geometries.add(geometry);
                if (geometry.getClass() != Geometry.class || isChanging(geometry.getMesh())) {
                    managed.add(geometry.getMesh());
                }
            }
        });
        geometries.removeIf(geometry -> managed.contains(geometry.getMesh()));

        Map<Mesh, Set<Vector3f>> locked = findSharedBorders(geometries);
        Map<Mesh, Boolean> done = new IdentityHashMap<>();
        for (Geometry geometry : geometries) {
            Mesh mesh = geometry.getMesh();
            if (!done.containsKey(mesh)) {
                try {
                    optimize(mesh, locked.getOrDefault(mesh, Collections.emptySet()));
                    done.put(mesh, true);
                } catch (UnsupportedMeshException ex) {
                    done.put(mesh, false);
                    logger.log(Level.INFO, "The mesh of {0} was not optimized because {1}.",
                            new Object[]{geometry.getName(), ex.getMessage()});
                }
            }
            if (done.get(mesh)) {
                updateLodControl(geometry);
            }
        }
    }

    private static boolean isChanging(Mesh mesh) {
        VertexBuffer positions = mesh.getBuffer(Type.Position);
        return positions != null && !mesh.isAnimated()
                && positions.getUsage() == Usage.Stream;
    }

    /**
     * Makes a geometry work with the new LOD levels of its mesh.
     */
    private void updateLodControl(Geometry geometry) {
        boolean hasLods = geometry.getMesh().getNumLodLevels() > 1;
        if (hasLods) {
            geometry.setLodLevel(0);
        }
        LodControl control = geometry.getControl(LodControl.class);
        if (control != null) {
            // The control reads the levels when it is added.
            geometry.removeControl(control);
        } else if (lodControls) {
            control = new LodControl();
        }
        if (control != null && hasLods) {
            geometry.addControl(control);
        }
    }

    /**
     * Optimizes a single mesh.
     *
     * @param mesh the mesh to change
     * @return false if the mesh can't be optimized and stays as it is, for
     * example because it is made of lines
     */
    public boolean optimize(Mesh mesh) {
        try {
            optimize(mesh, Collections.emptySet());
            return true;
        } catch (UnsupportedMeshException ex) {
            logger.log(Level.INFO, "The mesh was not optimized because {0}.", ex.getMessage());
            return false;
        }
    }

    private void optimize(Mesh mesh, Set<Vector3f> lockedPositions)
            throws UnsupportedMeshException {
        TriangleMesh triangles = TriangleMesh.load(mesh);
        triangles.weld();
        if (triangles.getIndices().length == 0) {
            throw new UnsupportedMeshException("it has no triangles");
        }

        if (maxLodLevels > 1) {
            try (Simplifier simplifier = new Simplifier(triangles, lockedPositions)) {
                int[][] lods = createLods(triangles.getIndices(), simplifier);
                if (lods.length > 0) {
                    triangles.setLods(lods);
                }
            }
        }
        triangles.optimizeOrder();

        // After ordering, because meshlets refer to the final vertices.
        MeshletData data = null;
        if (meshlets) {
            try (Simplifier simplifier = new Simplifier(triangles, lockedPositions)) {
                data = MeshletBuilder.build(triangles, simplifier);
            }
        }
        triangles.store();
        mesh.setMeshletData(data);
    }

    private int[][] createLods(int[] indices, Simplifier simplifier) {
        List<int[]> result = new ArrayList<>();
        float maxError = simplifier.getSize(indices) * maxLodError;
        int previous = indices.length;
        float target = indices.length;
        while (result.size() < maxLodLevels - 1) {
            target *= lodReduction;
            int targetTriangles = (int) (target / 3f);
            if (targetTriangles < MIN_LOD_TRIANGLES) {
                break;
            }
            // Always start from full detail, so that errors don't add up.
            int[] lod = simplifier.simplify(indices, targetTriangles * 3, maxError);
            if (lod.length == 0 || lod.length > previous * MAX_LOD_RATIO) {
                break;
            }
            result.add(lod);
            previous = lod.length;
        }
        return result.toArray(new int[0][]);
    }

    /**
     * Finds the positions where the open edge of one mesh touches the open
     * edge of another.
     */
    private static Map<Mesh, Set<Vector3f>> findSharedBorders(List<Geometry> geometries) {
        Map<Transform, Set<Mesh>> places = new HashMap<>();
        for (Geometry geometry : geometries) {
            places.computeIfAbsent(geometry.getWorldTransform().clone(),
                    key -> Collections.newSetFromMap(new IdentityHashMap<>()))
                    .add(geometry.getMesh());
        }

        Map<Mesh, Set<Vector3f>> borders = new IdentityHashMap<>();
        Map<Mesh, Set<Vector3f>> result = new IdentityHashMap<>();
        for (Set<Mesh> meshes : places.values()) {
            if (meshes.size() < 2) {
                continue;
            }
            Map<Vector3f, Integer> users = new HashMap<>();
            for (Mesh mesh : meshes) {
                for (Vector3f position : borders.computeIfAbsent(
                        mesh, ModelOptimizer::findBorder)) {
                    users.merge(position, 1, Integer::sum);
                }
            }
            for (Mesh mesh : meshes) {
                for (Vector3f position : borders.get(mesh)) {
                    if (users.get(position) > 1) {
                        result.computeIfAbsent(mesh, key -> new HashSet<>()).add(position);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns the positions on edges that belong to only one triangle. The two
     * faces of a sheet that is modelled from both sides count as one.
     */
    private static Set<Vector3f> findBorder(Mesh mesh) {
        TriangleMesh triangles;
        try {
            triangles = TriangleMesh.load(mesh);
        } catch (UnsupportedMeshException ex) {
            return Collections.emptySet();
        }
        float[] positions = triangles.getPositions();
        Map<Vector3f, Integer> ids = new HashMap<>();
        List<Vector3f> uniquePositions = new ArrayList<>();
        int[] idByVertex = new int[triangles.getVertexCount()];
        for (int v = 0; v < idByVertex.length; v++) {
            Vector3f position = Simplifier.getPosition(positions, v, new Vector3f());
            Integer id = ids.putIfAbsent(position, uniquePositions.size());
            if (id == null) {
                id = uniquePositions.size();
                uniquePositions.add(position);
            }
            idByVertex[v] = id;
        }

        int[] indices = triangles.getIndices();
        Set<List<Integer>> faces = new HashSet<>();
        for (int i = 0; i < indices.length; i += 3) {
            Integer[] corners = {idByVertex[indices[i]], idByVertex[indices[i + 1]],
                idByVertex[indices[i + 2]]};
            Arrays.sort(corners);
            faces.add(Arrays.asList(corners));
        }
        Map<Long, Integer> edges = new HashMap<>();
        for (List<Integer> face : faces) {
            edges.merge(edge(face.get(0), face.get(1)), 1, Integer::sum);
            edges.merge(edge(face.get(1), face.get(2)), 1, Integer::sum);
            edges.merge(edge(face.get(0), face.get(2)), 1, Integer::sum);
        }
        Set<Vector3f> result = new HashSet<>();
        edges.forEach((edge, count) -> {
            if (count == 1) {
                result.add(uniquePositions.get((int) (edge >>> 32)));
                result.add(uniquePositions.get(edge.intValue()));
            }
        });
        return result;
    }

    private static long edge(int from, int to) {
        return (long) from << 32 | to;
    }
}
