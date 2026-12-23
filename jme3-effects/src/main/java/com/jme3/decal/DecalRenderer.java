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

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.LightList;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Draws the decals of a view port. It knows nothing about filters or frame graphs, which
 * provide the textures and frame buffers.
 *
 * <p>All decals are first blended into three textures, each with its own coverage in alpha:
 * the color, the normal in world space, and roughness with metallic. The scene only changes
 * after that, in one pass over the screen. With a G-buffer, that pass changes the surfaces
 * before they are lit. Without one, it lights the decals itself.</p>
 */
final class DecalRenderer {

    /** Exists in all material definitions for decals. */
    static final String WORLD_TO_CLIP = "WorldToClip";
    /** The formats of the textures that decals are blended into. */
    static final Image.Format COLOR_FORMAT = Image.Format.RGBA16F;
    static final Image.Format NORMAL_FORMAT = Image.Format.RGBA16F;
    static final Image.Format MATERIAL_FORMAT = Image.Format.RGBA8;
    static final Image.Format MASK_FORMAT = Image.Format.RGBA8;

    private static final int FLOATS = 4;
    private static final Type[] ATTRIBUTES = {
        Type.TexCoord2, Type.TexCoord3, Type.TexCoord4, Type.TexCoord5, Type.TexCoord6, Type.TexCoord7
    };
    private static final float[] BOX = {
        -1f, -1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, 1f, -1f,
        -1f, -1f, 1f, 1f, -1f, 1f, 1f, 1f, 1f, -1f, 1f, 1f
    };
    private static final short[] BOX_INDICES = {
        0, 2, 1, 0, 3, 2, 4, 5, 6, 4, 6, 7, 0, 1, 5, 0, 5, 4,
        3, 6, 2, 3, 7, 6, 0, 4, 7, 0, 7, 3, 1, 2, 6, 1, 6, 5
    };

    /** Decals that are drawn with one call. */
    private static final class Batch {
        final Mesh mesh = new Mesh();
        final Geometry geometry = new Geometry("Decals", mesh);
        final float[][] data = new float[ATTRIBUTES.length][];
        final FloatBuffer[] buffers = new FloatBuffer[ATTRIBUTES.length];
        int size;

        Batch(MatParamOverride[] overrides) {
            mesh.setBuffer(Type.Position, 3, BOX);
            mesh.setBuffer(Type.Index, 3, BOX_INDICES);
            for (MatParamOverride override : overrides) {
                geometry.addMatParamOverride(override);
            }
            allocate(64);
        }

        private void allocate(int capacity) {
            for (int i = 0; i < ATTRIBUTES.length; i++) {
                float[] old = data[i];
                data[i] = new float[capacity * FLOATS];
                if (old != null) {
                    System.arraycopy(old, 0, data[i], 0, old.length);
                    BufferUtils.destroyDirectBuffer(buffers[i]);
                }
                buffers[i] = BufferUtils.createFloatBuffer(capacity * FLOATS);
            }
        }

        void put(int attribute, float x, float y, float z, float w) {
            float[] target = data[attribute];
            int offset = size * FLOATS;
            target[offset] = x;
            target[offset + 1] = y;
            target[offset + 2] = z;
            target[offset + 3] = w;
        }

        void next() {
            size++;
            if (size * FLOATS == data[0].length) {
                allocate(size * 2);
            }
        }

        void upload() {
            for (int i = 0; i < ATTRIBUTES.length; i++) {
                buffers[i].clear();
                buffers[i].put(data[i], 0, size * FLOATS).flip();
                VertexBuffer buffer = mesh.getBuffer(ATTRIBUTES[i]);
                if (buffer == null) {
                    buffer = new VertexBuffer(ATTRIBUTES[i]);
                    buffer.setupData(Usage.Stream, FLOATS, Format.Float, buffers[i]);
                    buffer.setInstanceSpan(1);
                    mesh.setBuffer(buffer);
                } else {
                    buffer.updateData(buffers[i]);
                }
            }
            mesh.updateCounts();
        }
    }

    private final Material lightingMaterial;
    private final RenderState maskState = new RenderState();
    private final LightList lights = new LightList(new Geometry("Decal lights"));
    private final List<Batch> batches = new ArrayList<>();
    private int batchCount;
    private int drawnCount;

    private final Matrix4f worldToClip = new Matrix4f();
    private final Matrix4f clipToView = new Matrix4f();
    private final Matrix3f viewToWorld = new Matrix3f();
    private final MatParamOverride depth = new MatParamOverride(VarType.Texture2D, "DepthTexture", null);
    private final MatParamOverride depthSamples = new MatParamOverride(VarType.Int, "NumSamplesDepth", null);
    private final MatParamOverride normals = new MatParamOverride(VarType.Texture2D, "SurfaceNormals", null);
    private final MatParamOverride flags = new MatParamOverride(VarType.Texture2D, "SurfaceMaterial", null);
    private final MatParamOverride mask = new MatParamOverride(VarType.Texture2D, "ExclusionMask", null);
    private final MatParamOverride[] overrides = {
        depth, depthSamples, normals, flags, mask,
        new MatParamOverride(VarType.Matrix4, WORLD_TO_CLIP, worldToClip),
        new MatParamOverride(VarType.Matrix4, "ClipToView", clipToView),
        new MatParamOverride(VarType.Matrix3, "ViewToWorld", viewToWorld)
    };

    DecalRenderer(AssetManager assetManager) {
        lightingMaterial = new Material(assetManager, "Common/MatDefs/Decal/DecalLighting.j3md");
        maskState.setDepthWrite(false);
        // The depth was drawn with another shader, which can round it in another way.
        maskState.setPolyOffset(-1f, -1f);
    }

    static boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.MeshInstancing)
                && caps.contains(Caps.FrameBufferMRT)
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    /**
     * Blends the decals into the three textures of the current frame buffer, which must
     * have been cleared to 0.
     *
     * @param camera the camera that the depth was rendered with
     * @param depthTexture the depth of the opaque scene
     * @param surfaceNormals the normals of the G-buffer, or null
     * @param surfaceMaterial the texture of the G-buffer with the excluded layers, or null
     * @param exclusionMask what {@link #drawMask} has drawn, or null
     */
    void draw(RenderManager renderManager, DecalQueue queue, Camera camera, int height, Texture2D depthTexture,
            Texture2D surfaceNormals, Texture2D surfaceMaterial, Texture2D exclusionMask) {
        updateCamera(camera);
        fillBatches(queue.getDecals(), camera, height);
        if (batchCount == 0) {
            return;
        }
        depth.setValue(depthTexture);
        int samples = depthTexture.getImage().getMultiSamples();
        depthSamples.setValue(samples > 1 ? samples : null);
        normals.setValue(surfaceNormals);
        flags.setValue(surfaceMaterial);
        mask.setValue(exclusionMask);
        withoutSceneState(renderManager, () -> {
            for (int i = 0; i < batchCount; i++) {
                Geometry geometry = batches.get(i).geometry;
                geometry.updateGeometricState();
                renderManager.renderGeometry(geometry);
            }
        });
    }

    private void updateCamera(Camera camera) {
        // Everything is relative to the camera, to stay precise far from the origin of the world.
        Matrix4f view = new Matrix4f(camera.getViewMatrix());
        view.setTranslation(0f, 0f, 0f);
        camera.getProjectionMatrix().mult(view, worldToClip);
        camera.getProjectionMatrix().invert(clipToView);
        view.toRotationMatrix(viewToWorld);
        viewToWorld.transposeLocal();
    }

    /** Collects what has to be drawn, with one batch for each run of decals with the same material. */
    void fillBatches(List<Decal> decals, Camera camera, int height) {
        batchCount = 0;
        drawnCount = 0;
        Batch batch = null;
        Material material = null;
        Vector3f eye = camera.getLocation();
        // The size of a pixel at distance 1, or at any distance without perspective.
        float pixel = 2f / (Math.abs(camera.getProjectionMatrix().m11) * height);
        for (int i = 0; i < decals.size(); i++) {
            Decal decal = decals.get(i);
            Vector3f position = decal.getWorldTranslation();
            Vector3f scale = decal.getWorldScale();
            BoundingBox bound = decal.getModelBoundingBox();
            float x = scale.x * bound.getXExtent();
            float y = scale.y * bound.getYExtent();
            float z = scale.z * bound.getZExtent();
            if (x == 0f || y == 0f || z == 0f) {
                continue;
            }
            float distance = position.distance(eye);
            float radius = Math.max(Math.abs(x), Math.abs(y));
            float footprint = camera.isParallelProjection() ? pixel : pixel * Math.max(distance - radius, 0f);
            float opacity = decal.getAgeOpacity() * decal.getColor().a;
            float maxDistance = decal.getMaxDistance();
            if (maxDistance > 0f) {
                opacity *= FastMath.clamp((1f - distance / maxDistance) * 5f, 0f, 1f);
            }
            if (opacity <= 0f || radius * 2f < footprint) {
                continue;
            }

            if (batch == null || decal.getMaterial() != material) {
                material = decal.getMaterial();
                batch = nextBatch();
                batch.geometry.setMaterial(material);
            }
            Quaternion rotation = decal.getWorldRotation();
            ColorRGBA color = decal.getColor();
            Vector4f rect = decal.getAtlasRect();
            batch.put(0, rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW());
            batch.put(1, position.x - eye.x, position.y - eye.y, position.z - eye.z, decal.getLayer());
            batch.put(2, x, y, z, FastMath.cos(decal.getFadeStartAngle()));
            batch.put(3, color.r, color.g, color.b, opacity);
            batch.put(4, rect.x, rect.y, rect.z, rect.w);
            batch.put(5, FastMath.cos(decal.getFadeEndAngle()), 0f, 0f, 0f);
            batch.next();
            drawnCount++;
        }
        for (int i = 0; i < batchCount; i++) {
            batches.get(i).upload();
        }
    }

    private Batch nextBatch() {
        if (batchCount == batches.size()) {
            batches.add(new Batch(overrides));
        }
        Batch batch = batches.get(batchCount++);
        batch.size = 0;
        return batch;
    }

    /** Returns the number of draw calls of the last frame. */
    int getBatchCount() {
        return batchCount;
    }

    /** Returns the number of decals of the last frame. */
    int getDrawnCount() {
        return drawnCount;
    }

    /**
     * Draws the excluded layers of the objects that have some, on top of the depth of the
     * scene. Only needed without a G-buffer. Objects that the scene leaves out are left out here
     * too.
     */
    void drawMask(RenderManager renderManager, DecalQueue queue) {
        if (queue.getExcluded().isEmpty()) {
            return;
        }
        Predicate<Geometry> sceneFilter = renderManager.getRenderFilter();
        withoutSceneState(renderManager, () -> {
            renderManager.setRenderFilter(sceneFilter);
            renderManager.setForcedTechnique(DecalLayers.TECHNIQUE);
            renderManager.setForcedRenderState(maskState);
            for (Geometry geometry : queue.getExcluded()) {
                RenderState state = geometry.getMaterial().getAdditionalRenderState();
                maskState.setFaceCullMode(state.getFaceCullMode());
                maskState.setWireframe(state.isWireframe());
                renderManager.renderGeometry(geometry);
            }
        });
    }

    /**
     * Returns the material that lights the decals, for a pass over the whole screen. It
     * needs the parameters DepthTexture, NumSamplesDepth, DecalColor, DecalNormal and
     * DecalMaterial, and writes the light of the decals and how much their bumps change the
     * light of the surface.
     */
    Material getLightingMaterial() {
        return lightingMaterial;
    }

    /**
     * Updates the lighting material. Call it after {@link #draw}.
     *
     * @return the lights to draw it with
     */
    LightList prepareLighting(DecalQueue queue) {
        lightingMaterial.setMatrix4("ClipToView", clipToView);
        lightingMaterial.setParam("ViewToWorld", viewToWorld);
        queue.getLights(lights);
        return lights;
    }

    /** Draws something without the filter and the forced states, which are meant for the scene. */
    static void withoutSceneState(RenderManager renderManager, Runnable action) {
        Predicate<Geometry> filter = renderManager.getRenderFilter();
        String technique = renderManager.getForcedTechnique();
        Material material = renderManager.getForcedMaterial();
        RenderState state = renderManager.getForcedRenderState();
        renderManager.setRenderFilter(null);
        renderManager.setForcedTechnique(null);
        renderManager.setForcedMaterial(null);
        renderManager.setForcedRenderState(null);
        try {
            action.run();
        } finally {
            renderManager.setRenderFilter(filter);
            renderManager.setForcedTechnique(technique);
            renderManager.setForcedMaterial(material);
            renderManager.setForcedRenderState(state);
        }
    }

    void cleanup() {
        for (Batch batch : batches) {
            for (VertexBuffer buffer : batch.mesh.getBufferList()) {
                buffer.dispose();
            }
        }
        batches.clear();
        batchCount = 0;
    }
}
