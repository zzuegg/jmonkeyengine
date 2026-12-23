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
package com.jme3.raytracing;

import com.jme3.anim.SkinningControl;
import com.jme3.asset.AssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.VarType;
import com.jme3.util.SafeArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Keeps a {@link RayTracingScene} in line with a scene graph, so that rays hit
 * what the camera sees and also what is outside its view.
 * <p>
 * Contains all opaque triangles, including those of instanced objects and of
 * models with hardware skinning. Objects that are hidden with
 * {@link com.jme3.scene.Spatial.CullHint#Always} are left out, and so are
 * the sky and transparent objects.
 * <p>
 * Materials with an {@code AlphaDiscardThreshold} have holes for rays too, if the
 * renderer supports {@link Caps#BindlessTexture}. Without that they are left out.
 * The texture is the one named BaseColorMap, DiffuseMap or ColorMap, and the
 * alpha of vertex colors has no effect.
 */
public class RayTracingWorld {

    /** The mask bit of objects that cast shadows. */
    public static final int CASTS_SHADOW = 1;
    /** The mask bit of objects that can be seen, for example in reflections. */
    public static final int VISIBLE = 2;

    /** How many frames a mesh is kept after its last use, because it often comes back. */
    private static final int MESH_LIFETIME = 300;

    /** A mesh that all geometries without skinning share. */
    private static final class SharedMesh {
        final RayTracingMesh mesh;
        VertexBuffer positions;
        VertexBuffer indices;
        long lastFrame;

        SharedMesh(Mesh mesh) {
            this.mesh = new RayTracingMesh(mesh);
        }
    }

    private static final class Entry {
        Mesh mesh;
        RayTracingScene.Instance instance;
        /** Null without skinning. */
        SkinnedPositions skin;
        /** The number in {@link HitSurfaces}, or -1 without holes. */
        int surface = -1;
        long lastFrame;
    }

    private final AssetManager assetManager;
    private final RayTracingScene scene = new RayTracingScene();
    private final Map<Geometry, Entry> entries = new IdentityHashMap<>();
    private final Map<Mesh, SharedMesh> meshes = new IdentityHashMap<>();
    private SkinnedPositions.Program skinning;
    private HitSurfaces surfaces;
    private boolean surfacesNeeded;
    /** True once an object had holes. */
    private boolean hasHoles;
    /** True if the renderer can find holes in textures. */
    private boolean bindless;
    private long frame;
    private int visited;

    /**
     * Creates an empty world.
     *
     * @param assetManager for loading the shader that deforms models (not null)
     */
    public RayTracingWorld(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    /**
     * Returns the scene to pass to shaders.
     *
     * @return the scene, always the same one (not null)
     */
    public RayTracingScene getScene() {
        return scene;
    }

    /**
     * Passes the scene to a material that traces rays. Its definition needs the
     * parameter {@code AccelerationStructure Scene}. For rays that go through the
     * holes of leaves and fences, add
     * <pre>
     * ShaderStorageBufferObject HitObjects
     * ShaderStorageBufferObject HitGeometry
     * ShaderStorageBufferObject HitMaterials
     * ShaderStorageBufferObject HitNormals
     * TextureTable Textures
     * </pre>
     * to the parameters, and {@code HAS_HIT_SURFACES : HitObjects} to the
     * defines. The functions in Common/ShaderLib/RayTracing.slang do the rest.
     *
     * @param material the material (not null, modified)
     */
    public void apply(Material material) {
        material.setParam("Scene", VarType.AccelerationStructure, scene);
        if (hasHoles && material.getMaterialDef().getMaterialParam("HitObjects") != null) {
            surfaces.apply(material);
        }
    }

    /**
     * Like {@link #apply(Material)}, for materials that also use the colors of what
     * their rays hit, with the functions in Common/ShaderLib/HitSurfaces.slang.
     *
     * @param material the material, whose definition has all parameters (not null, modified)
     * @see #setSurfacesNeeded(boolean)
     */
    public void applySurfaces(Material material) {
        apply(material);
        createSurfaces().apply(material);
    }

    /**
     * Tells whether shaders want to know the colors, normals and textures of all
     * objects, and not only the holes of some. This needs more memory, and
     * {@link Caps#BindlessTexture}.
     *
     * @param surfacesNeeded true for {@link #applySurfaces(Material)} (default is false)
     */
    public void setSurfacesNeeded(boolean surfacesNeeded) {
        this.surfacesNeeded = surfacesNeeded;
    }

    public boolean isSurfacesNeeded() {
        return surfacesNeeded;
    }

    private HitSurfaces createSurfaces() {
        if (surfaces == null) {
            surfaces = new HitSurfaces();
        }
        return surfaces;
    }

    /**
     * Applies all changes since the last call. Call it once in every frame, after
     * the scene graph was updated.
     *
     * @param renderManager the render manager, whose renderer must support ray queries (not null)
     * @param viewPort the view port with the scene graphs (not null)
     */
    public void update(RenderManager renderManager, ViewPort viewPort) {
        Renderer renderer = renderManager.getRenderer();
        frame++;
        visited = 0;
        bindless = renderer.getCaps().contains(Caps.BindlessTexture);
        List<Spatial> roots = viewPort.getScenes();
        for (int i = 0; i < roots.size(); i++) {
            animate(renderManager, viewPort, roots.get(i));
            visit(renderer, roots.get(i));
        }
        if (visited != entries.size()) {
            for (Iterator<Entry> it = entries.values().iterator(); it.hasNext();) {
                Entry entry = it.next();
                if (entry.lastFrame != frame) {
                    release(entry);
                    it.remove();
                }
            }
        }
        if (frame % MESH_LIFETIME == 0) {
            for (Iterator<SharedMesh> it = meshes.values().iterator(); it.hasNext();) {
                SharedMesh shared = it.next();
                if (shared.lastFrame < frame - MESH_LIFETIME) {
                    shared.mesh.dispose();
                    it.remove();
                }
            }
        }
        if (surfaces != null) {
            surfaces.endFrame();
        }
        if (scene.isUpdateNeeded()) {
            renderer.updateRayTracingScene(scene);
        }
    }

    /**
     * Frees the memory on the GPU. The world can be used again afterwards.
     */
    public void dispose() {
        for (Entry entry : entries.values()) {
            release(entry);
        }
        entries.clear();
        for (SharedMesh shared : meshes.values()) {
            shared.mesh.dispose();
        }
        meshes.clear();
        scene.dispose();
        if (surfaces != null) {
            surfaces.dispose();
            surfaces = null;
            hasHoles = false;
        }
        if (skinning != null) {
            skinning.dispose();
            skinning = null;
        }
    }

    /**
     * Moves the vertices of animated models. The engine does it only for models that
     * the camera sees, but the others also cast shadows and appear in mirrors.
     */
    private static void animate(RenderManager renderManager, ViewPort viewPort, Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        SkinningControl control = spatial.getControl(SkinningControl.class);
        if (control != null) {
            // Does nothing if it already happened in this frame.
            control.render(renderManager, viewPort);
        }
        if (spatial instanceof Node) {
            List<Spatial> children = ((Node) spatial).getChildren();
            for (int i = 0; i < children.size(); i++) {
                animate(renderManager, viewPort, children.get(i));
            }
        }
    }

    private void visit(Renderer renderer, Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        if (spatial instanceof Node) {
            List<Spatial> children = ((Node) spatial).getChildren();
            for (int i = 0; i < children.size(); i++) {
                visit(renderer, children.get(i));
            }
        } else if (spatial instanceof InstancedGeometry) {
            InstancedGeometry instanced = (InstancedGeometry) spatial;
            int mask = getMask(instanced);
            if (mask != 0) {
                for (Geometry geometry : instanced.getGeometries()) {
                    if (geometry != null) {
                        place(renderer, geometry, instanced, mask);
                    }
                }
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            // Grouped geometries are part of a batch or an instanced geometry.
            int mask = geometry.isGrouped() ? 0 : getMask(geometry);
            if (mask != 0) {
                place(renderer, geometry, geometry, mask);
            }
        }
    }

    /** Returns which rays can hit a geometry, or 0 for none. */
    private int getMask(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        Bucket bucket = geometry.getQueueBucket();
        if (mesh == null || mesh.getTriangleCount() == 0 || !RayTracingMesh.isSupported(mesh)
                || bucket == Bucket.Gui || bucket == Bucket.Sky || bucket == Bucket.Translucent) {
            return 0;
        }
        // Leaves are often in the transparent bucket for smooth edges, but still mostly opaque.
        if (hasHoles(geometry) ? !bindless : bucket == Bucket.Transparent
                && !isPartlyClear(geometry.getMaterial()) && !isOpaque(geometry.getMaterial())) {
            return 0;
        }
        ShadowMode shadows = geometry.getShadowMode();
        return shadows == ShadowMode.Cast || shadows == ShadowMode.CastAndReceive
                ? CASTS_SHADOW | VISIBLE : VISIBLE;
    }

    /** Returns true for materials that ask to be drawn without looking at their alpha. */
    private static boolean isOpaque(Material material) {
        MatParam ignoreAlpha = material == null ? null : material.getParam("IgnoreAlpha");
        return ignoreAlpha != null && Boolean.TRUE.equals(ignoreAlpha.getValue())
                && material.getAdditionalRenderState().getBlendMode() == RenderState.BlendMode.Off;
    }

    /**
     * Returns true for materials whose texture tells which parts are glass, such as a car with its
     * windows. They are in the transparent bucket for the glass, but mostly opaque.
     */
    private static boolean isPartlyClear(Material material) {
        return material.getParam("Transmission") != null && material.getTextureParam("TransmissionMap") != null;
    }

    private static boolean hasHoles(Geometry geometry) {
        return HitSurfaces.getAlphaThreshold(geometry.getMaterial()) > 0f;
    }

    /**
     * Adds or updates one object.
     *
     * @param placed the object with the transform
     * @param drawn the object with the mesh and the material, usually the same one
     */
    private void place(Renderer renderer, Geometry placed, Geometry drawn, int mask) {
        Mesh mesh = drawn.getMesh();
        Matrix4f[] bones = getBones(drawn);
        Entry entry = entries.get(placed);
        if (entry != null && (entry.mesh != mesh || (entry.skin != null) != (bones != null))) {
            release(entry);
            entries.remove(placed);
            entry = null;
        }
        if (entry == null) {
            entry = new Entry();
            entry.mesh = mesh;
            if (bones != null) {
                entry.skin = new SkinnedPositions(mesh);
                entry.instance = scene.add(entry.skin.getMesh());
            } else {
                entry.instance = scene.add(share(mesh).mesh);
            }
            entries.put(placed, entry);
        }
        if (entry.lastFrame != frame) {
            entry.lastFrame = frame;
            visited++;
        }
        if (bones != null) {
            boolean normals = surfacesNeeded && bindless;
            if (skinning != null && skinning.hasNormals() != normals) {
                skinning.dispose();
                skinning = null;
            }
            if (skinning == null) {
                skinning = new SkinnedPositions.Program(assetManager, renderer,
                        normals ? createSurfaces().getSkinnedNormals() : null);
            }
            if (entry.skin.update(renderer, skinning, bones)) {
                scene.setUpdateNeeded();
            }
        } else {
            notice(share(mesh));
        }
        updateSurface(entry, drawn);
        entry.instance.setMask(mask);
        entry.instance.setTransform(placed.isIgnoreTransform() ? Matrix4f.IDENTITY : placed.getWorldMatrix());
    }

    /** Lets shaders find the holes in an object if it has any. */
    private void updateSurface(Entry entry, Geometry drawn) {
        boolean holes = hasHoles(drawn);
        hasHoles |= holes;
        if (holes || surfacesNeeded && bindless && drawn.getMaterial() != null) {
            createSurfaces();
            if (entry.surface < 0) {
                entry.surface = surfaces.createObject();
                entry.instance.setCustomId(entry.surface);
            }
            surfaces.update(entry.surface, entry.mesh, drawn.getMaterial(),
                    entry.skin == null ? -1 : entry.skin.getFirstNormal());
        } else if (entry.surface >= 0) {
            surfaces.releaseObject(entry.surface);
            entry.surface = -1;
        }
        entry.instance.setOpaque(!holes);
    }

    private SharedMesh share(Mesh mesh) {
        SharedMesh shared = meshes.get(mesh);
        if (shared == null) {
            shared = new SharedMesh(mesh);
            meshes.put(mesh, shared);
        }
        return shared;
    }

    /** Looks for new vertex data. The renderer finds out what exactly has to be built. */
    private void notice(SharedMesh shared) {
        if (shared.lastFrame == frame) {
            return;
        }
        shared.lastFrame = frame;
        Mesh mesh = shared.mesh.getMesh();
        VertexBuffer positions = mesh.getBuffer(VertexBuffer.Type.Position);
        VertexBuffer indices = mesh.getBuffer(VertexBuffer.Type.Index);
        if (positions != shared.positions || indices != shared.indices || shared.mesh.isDeforming()
                || positions.isUpdateNeeded() || indices != null && indices.isUpdateNeeded()) {
            shared.positions = positions;
            shared.indices = indices;
            scene.setUpdateNeeded();
        }
    }

    /** Returns the matrices that the vertex shader deforms a geometry with, or null if it doesn't. */
    private static Matrix4f[] getBones(Geometry geometry) {
        Material material = geometry.getMaterial();
        if (!SkinnedPositions.isSupported(geometry.getMesh()) || material == null
                || material.getMaterialDef().getMaterialParam("BoneMatrices") == null) {
            return null;
        }
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        Matrix4f[] bones = null;
        for (MatParamOverride override : overrides.getArray()) {
            if (!override.isEnabled()) {
                continue;
            }
            if (override.getName().equals("NumberOfBones") && override.getValue() == null) {
                return null;
            } else if (override.getName().equals("BoneMatrices")) {
                bones = (Matrix4f[]) override.getValue();
            }
        }
        return bones;
    }

    private void release(Entry entry) {
        scene.remove(entry.instance);
        if (entry.surface >= 0) {
            surfaces.releaseObject(entry.surface);
        }
        if (entry.skin != null) {
            entry.skin.dispose();
        }
    }
}
