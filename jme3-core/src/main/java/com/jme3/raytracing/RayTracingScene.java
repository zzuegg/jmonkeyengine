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

import com.jme3.math.Matrix4f;
import com.jme3.renderer.Renderer;
import com.jme3.util.NativeObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Everything that rays can hit: a list of meshes, each with its own transform.
 * Shaders receive it as a material parameter of the type
 * {@link com.jme3.shader.VarType#AccelerationStructure}, and trace rays with ray
 * queries. That requires {@link com.jme3.renderer.Caps#RayQuery}.
 * <p>
 * The renderer updates the scene when a shader uses it for the first time after
 * something changed, such as an instance or the vertices of a mesh.
 */
public class RayTracingScene extends NativeObject {

    /** Rays with this mask can hit everything. */
    public static final int ALL = 0xff;

    /**
     * One object in the scene.
     */
    public static final class Instance {

        private final RayTracingScene scene;
        private final RayTracingMesh mesh;
        private final Matrix4f transform = new Matrix4f();
        private int customId;
        private int mask = ALL;
        private int hitGroup;
        private boolean opaque = true;
        private boolean faceCulled;
        private int index;

        private Instance(RayTracingScene scene, RayTracingMesh mesh) {
            this.scene = scene;
            this.mesh = mesh;
        }

        public RayTracingMesh getMesh() {
            return mesh;
        }

        /**
         * Places the instance.
         *
         * @param transform from the space of the mesh to world space (not null,
         *     unaffected)
         */
        public void setTransform(Matrix4f transform) {
            if (!this.transform.equals(transform)) {
                this.transform.set(transform);
                scene.setUpdateNeeded();
            }
        }

        /**
         * Returns the transform.
         *
         * @return the matrix from the space of the mesh to world space (not null,
         *     do not modify)
         */
        public Matrix4f getTransform() {
            return transform;
        }

        /**
         * Sets the number that shaders read as the instance's custom index, for
         * example to find its material.
         *
         * @param customId from 0 to 2^24 - 1 (default is 0)
         */
        public void setCustomId(int customId) {
            if (customId < 0 || customId >= 1 << 24) {
                throw new IllegalArgumentException("customId must be from 0 to 2^24 - 1: " + customId);
            }
            if (this.customId != customId) {
                this.customId = customId;
                scene.setUpdateNeeded();
            }
        }

        public int getCustomId() {
            return customId;
        }

        /**
         * Chooses which rays can hit the instance: those that have at least one
         * bit of their mask in common with this one.
         *
         * @param mask from 0 (invisible) to 255 (default is {@link #ALL})
         */
        public void setMask(int mask) {
            if (mask < 0 || mask > ALL) {
                throw new IllegalArgumentException("mask must be from 0 to 255: " + mask);
            }
            if (this.mask != mask) {
                this.mask = mask;
                scene.setUpdateNeeded();
            }
        }

        public int getMask() {
            return mask;
        }

        /**
         * Chooses the hit shaders of {@link Renderer#traceRays} that run for this
         * instance. Ray queries don't use them.
         *
         * @param hitGroup the number of a hit group that all shaders have which trace
         *     rays in this scene (default is 0)
         * @see com.jme3.shader.Shader.ShaderSource#setGroup(int)
         */
        public void setHitGroup(int hitGroup) {
            if (hitGroup < 0 || hitGroup >= 1 << 24) {
                throw new IllegalArgumentException("hitGroup must be from 0 to 2^24 - 1: " + hitGroup);
            }
            if (this.hitGroup != hitGroup) {
                this.hitGroup = hitGroup;
                scene.setUpdateNeeded();
            }
        }

        public int getHitGroup() {
            return hitGroup;
        }

        /**
         * Tells whether every hit counts. If not, shaders get each hit as a
         * candidate, and can let the ray pass through holes in a texture.
         *
         * @param opaque false to let shaders decide (default is true)
         */
        public void setOpaque(boolean opaque) {
            if (this.opaque != opaque) {
                this.opaque = opaque;
                scene.setUpdateNeeded();
            }
        }

        public boolean isOpaque() {
            return opaque;
        }

        /**
         * Allows rays to skip one side of the triangles. This has an effect only
         * on rays with a flag to cull front or back faces.
         *
         * @param faceCulled true to allow it (default is false)
         */
        public void setFaceCulled(boolean faceCulled) {
            if (this.faceCulled != faceCulled) {
                this.faceCulled = faceCulled;
                scene.setUpdateNeeded();
            }
        }

        public boolean isFaceCulled() {
            return faceCulled;
        }
    }

    private final List<Instance> instances = new ArrayList<>();
    private final List<Instance> view = Collections.unmodifiableList(instances);

    /**
     * Creates an empty scene.
     */
    public RayTracingScene() {
    }

    /** For {@link #createDestructableClone()}. */
    private RayTracingScene(int id) {
        super(id);
    }

    /**
     * Adds an object at the origin.
     *
     * @param mesh its triangles (not null, alias created)
     * @return a new instance, for placing it
     */
    public Instance add(RayTracingMesh mesh) {
        Instance instance = new Instance(this, Objects.requireNonNull(mesh, "mesh"));
        instance.index = instances.size();
        instances.add(instance);
        setUpdateNeeded();
        return instance;
    }

    /**
     * Removes an object. The last instance takes its place in the list.
     *
     * @param instance an instance returned by {@link #add(RayTracingMesh)}
     * @return false if it isn't in this scene
     */
    public boolean remove(Instance instance) {
        if (instance.index >= instances.size() || instances.get(instance.index) != instance) {
            return false;
        }
        Instance last = instances.remove(instances.size() - 1);
        if (last != instance) {
            instances.set(instance.index, last);
            last.index = instance.index;
        }
        setUpdateNeeded();
        return true;
    }

    /**
     * Removes all objects.
     */
    public void clear() {
        instances.clear();
        setUpdateNeeded();
    }

    /**
     * Returns all objects.
     *
     * @return an unmodifiable view (not null)
     */
    public List<Instance> getInstances() {
        return view;
    }

    @Override
    public void resetObject() {
        id = INVALID_ID;
        setUpdateNeeded();
    }

    @Override
    public void deleteObject(Object rendererObject) {
        ((Renderer) rendererObject).deleteRayTracingScene(this);
    }

    @Override
    public NativeObject createDestructableClone() {
        return new RayTracingScene(id);
    }

    @Override
    public long getUniqueId() {
        return ((long) OBJTYPE_RAYTRACINGSCENE << 32) | (0xffffffffL & (long) id);
    }
}
