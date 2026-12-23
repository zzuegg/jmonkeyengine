/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.visibility;

import com.jme3.asset.AssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.material.RenderState.TestFunction;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.mesh.MeshletData;
import com.jme3.shader.UniformBindingManager;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureImage;
import com.jme3.texture.TextureTable;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.SafeArrayList;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Finds and draws the visible triangles of many objects on the GPU, with one
 * indirect draw for all of them.
 * <p>
 * Each frame has two rounds. The first draws the meshlets that weren't hidden
 * in the previous frame. A pyramid of the farthest depths is made from the
 * result, and the second round draws those of the other meshlets that it
 * doesn't hide. The next frame starts with the pyramid of both rounds.
 * <p>
 * The layouts of the buffers are in Common/ShaderLib/Visibility.slang.
 */
final class VisibilityScene {

    /** What SkinningControl sets on its models. */
    static final String BONE_MATRICES = "BoneMatrices";
    static final String BONE_COUNT = "NumberOfBones";
    private static final String DEFINITION = "Common/MatDefs/Visibility/Visibility.j3md";
    private static final int BATCH_MESHLETS = 64;
    private static final int GROUPS_PER_ROW = 1024;
    private static final int INSTANCE_SIZE = 128;
    private static final int BATCH_SIZE = 16;
    private static final int CULL_BACK_FACES = 1;
    private static final int MIRRORED = 2;
    private static final int MASKED = 4;
    private static final int SKINNED = 8;
    private static final int FLOATS_PER_BONE = 12;
    private static final int MASK_SIZE = 16;
    private static final int NO_TEXTURE = -1;
    /** The number of frames that the opacity of an object outside the view stays loaded. */
    private static final int KEEP_TEXTURES = 300;
    /** Byte offsets of the indirect arguments. */
    private static final int ARGS_RETEST = 0;
    private static final int ARGS_TRIANGLES = 12;
    private static final int ARGS_DRAW = 36;
    private static final int ARGS_DRAW_MASKED = 88;
    private static final int ARGS_SIZE = 128;
    /** Three indices for each have to fit in a buffer with a 32-bit size. */
    private static final int MAX_TRIANGLES = 1 << 27;
    /** Materials are told apart by a depth, which is exact for this many. */
    static final int MAX_MATERIALS = 65535;

    /** What is remembered of an object between frames. */
    private static final class Tracked {
        final Matrix4f world = new Matrix4f();
        long frame = -2;
    }

    /** The matrices of the bones of a model. */
    private static final class Pose {
        /** Those of the previous frame, until the new ones are written. */
        float[] bones = new float[0];
        long frame = -2;
        /** Where they are in the buffer, in rows. */
        int start;
        int previousStart;
    }

    private static final int MATERIAL_TILE_SIZE = 16;
    /** The size of the arguments for drawing one material, with a counter behind them. */
    private static final int MATERIAL_ARGUMENTS_SIZE = 20;

    /** The parameters of one of the two rounds. */
    private static final class Round {
        final Material cull;
        final Material arguments;
        final Material triangles;
        final Material raster;
        final Material maskedRaster;

        Round(AssetManager assetManager, boolean retest) {
            cull = create(assetManager, "Cull", retest);
            arguments = create(assetManager, "Arguments", retest);
            triangles = create(assetManager, "Triangles", retest);
            raster = create(assetManager, "Raster", retest);
            maskedRaster = create(assetManager, "Masked raster", retest);
            maskedRaster.setBoolean("Holes", true);
        }

        private static Material create(AssetManager assetManager, String name, boolean retest) {
            Material material = new Material(assetManager, DEFINITION);
            material.setName(name);
            if (retest) {
                material.setBoolean("Retest", true);
            }
            return material;
        }
    }

    private final AssetManager assetManager;
    private final GeometryPool pool = new GeometryPool();
    private final BufferObject instances = createBuffer("Visibility instances");
    private final BufferObject poseData = createBuffer("Visibility poses");
    private final BufferObject batches = createBuffer("Visibility batches");
    private final BufferObject arguments = createBuffer("Visibility arguments");
    private final BufferObject visibleMeshlets = createBuffer("Visible meshlets");
    private final BufferObject hiddenMeshlets = createBuffer("Hidden meshlets");
    private final BufferObject triangleIndices = createBuffer("Visible triangles");
    private final BufferObject materialArguments = createBuffer("Material arguments");
    private final BufferObject materialTiles = createBuffer("Material tiles");
    private final BufferObject masks = createBuffer("Visibility masks");
    private final Round first;
    private final Round second;
    private final Material countTiles;
    private final Material placeTiles;
    private final Material writeTiles;

    private final Map<Geometry, Tracked> tracked = new WeakHashMap<>();
    /** Arrays are compared by identity. All geometries of a model share one. */
    private final Map<Matrix4f[], Pose> poses = new WeakHashMap<>();
    private final Map<Material, Integer> materialIds = new IdentityHashMap<>();
    private final List<Material> materials = new ArrayList<>();
    private long frame;
    private int batchCount;
    /** The triangles without holes, whose indices come first. */
    private int solidTriangles;
    private boolean hasMasks;
    /** Textures with holes, and when each was used last. */
    private final TextureTable maskTextures = new TextureTable();
    private final Map<Texture, Long> maskTextureUses = new IdentityHashMap<>();

    private Texture2D pyramid;
    private final List<Material> pyramidLevels = new ArrayList<>();
    private final Matrix4f pyramidViewProjection = new Matrix4f();
    private boolean pyramidValid;
    private boolean pyramidReversed;

    VisibilityScene(AssetManager assetManager) {
        this.assetManager = assetManager;
        first = new Round(assetManager, false);
        second = new Round(assetManager, true);
        countTiles = new Material(assetManager, DEFINITION);
        countTiles.setBoolean("Count", true);
        placeTiles = new Material(assetManager, DEFINITION);
        writeTiles = new Material(assetManager, DEFINITION);
        writeTiles.setBoolean("Write", true);
        arguments.initializeEmpty(ARGS_SIZE);
    }

    private static BufferObject createBuffer(String name) {
        BufferObject buffer = new BufferObject();
        buffer.setName(name);
        return buffer;
    }

    /** Returns whether an object can be drawn here, apart from its material definition. */
    static boolean isSupported(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        if (geometry instanceof InstancedGeometry || mesh.getMode() != Mesh.Mode.Triangles
                || mesh.isAnimated() && (getPose(geometry) == null || !GeometryPool.hasSkin(mesh))
                || mesh.hasMorphTargets()) {
            return false;
        }
        VertexBuffer positions = mesh.getBuffer(Type.Position);
        if (positions == null || positions.getUsage() == Usage.Stream
                || positions.getFormat() != VertexBuffer.Format.Float || positions.getNumComponents() != 3) {
            return false;
        }
        for (VertexBuffer buffer : mesh.getBufferList().getArray()) {
            // Interleaved buffers have no data of their own.
            if (buffer.getData() == null || buffer.getFormat() == VertexBuffer.Format.Half
                    || buffer.getFormat() == VertexBuffer.Format.Double) {
                return false;
            }
        }
        MeshletData meshlets = mesh.getMeshletData();
        if (meshlets == null && mesh.getTriangleCount() == 0) {
            return false;
        }
        RenderState state = geometry.getMaterial().getAdditionalRenderState();
        return !(state.isApplyWireFrame() && state.isWireframe())
                && !(state.isApplyPolyOffset() && state.isPolyOffset())
                && !(state.isApplyBlendMode() && state.getBlendMode() != BlendMode.Off)
                && !(state.isApplyDepthTest() && !state.isDepthTest())
                && !(state.isApplyDepthWrite() && !state.isDepthWrite())
                && !(state.isApplyDepthFunc() && state.getDepthFunc() != TestFunction.LessOrEqual
                        && state.getDepthFunc() != TestFunction.Less)
                && !state.isStencilTest()
                && !(state.isApplyColorWrite() && !state.isColorWrite())
                && (getCullMode(state) == FaceCullMode.Back || getCullMode(state) == FaceCullMode.Off);
    }

    /** Returns the matrices of the bones that move an object, or null if there are none. */
    private static Matrix4f[] getPose(Geometry geometry) {
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(BONE_MATRICES)) {
                return (Matrix4f[]) override.getValue();
            }
        }
        return null;
    }

    /** Returns whether a material has holes. */
    static boolean isMasked(Material material) {
        return getThreshold(material) > 0f;
    }

    /** Returns whether the holes of a material can be drawn here. */
    static boolean isMaskSupported(Material material, Renderer renderer) {
        Texture map = getColorMap(material);
        return renderer.getCaps().contains(Caps.BindlessTexture)
                && getValue(material, "AlphaMap") == null
                && getValue(material, "ParallaxMap") == null // moves the holes
                && !Boolean.TRUE.equals(getValue(material, "PackedNormalParallax"))
                && (map == null || map.getType() == Texture.Type.TwoDimensional
                        && map.getImage().getMultiSamples() <= 1);
    }

    /** Returns the texture whose alpha channel is the opacity of a material, or null. */
    private static Texture getColorMap(Material material) {
        Object map = getValue(material, "BaseColorMap");
        return (Texture) (map == null ? getValue(material, "DiffuseMap") : map);
    }

    private static float getOpacity(Material material) {
        Object color = getValue(material, "BaseColor");
        if (color == null && Boolean.TRUE.equals(getValue(material, "UseMaterialColors"))) {
            color = getValue(material, "Diffuse");
        }
        return color instanceof ColorRGBA ? ((ColorRGBA) color).a : 1f;
    }

    private static float getThreshold(Material material) {
        Object threshold = getValue(material, "AlphaDiscardThreshold");
        return threshold instanceof Float ? (Float) threshold : 0f;
    }

    private static Object getValue(Material material, String name) {
        MatParam param = material.getParam(name);
        return param == null ? null : param.getValue();
    }

    private static FaceCullMode getCullMode(RenderState state) {
        return state.isApplyCullMode() ? state.getFaceCullMode() : FaceCullMode.Back;
    }

    /**
     * Collects the objects of this frame.
     *
     * @param geometries supported objects
     * @param unsupported receives those that don't fit or change too often (not null)
     */
    void update(Iterable<Geometry> geometries, List<Geometry> unsupported) {
        frame++;
        pool.startFrame();
        materialIds.clear();
        materials.clear();

        List<Geometry> drawn = new ArrayList<>();
        List<GeometryPool.Entry> entries = new ArrayList<>();
        long meshletCount = 0;
        long triangleCount = 0;
        solidTriangles = 0;
        hasMasks = false;
        batchCount = 0;
        for (Geometry geometry : geometries) {
            GeometryPool.Entry entry = pool.get(geometry.getMesh());
            Material material = geometry.getMaterial();
            if (entry == null || triangleCount + entry.triangleCount > MAX_TRIANGLES
                    || materials.size() == MAX_MATERIALS && !materialIds.containsKey(material)) {
                unsupported.add(geometry);
                continue;
            }
            if (materialIds.putIfAbsent(material, materials.size() + 1) == null) {
                materials.add(material);
            }
            drawn.add(geometry);
            entries.add(entry);
            meshletCount += entry.meshletCount;
            triangleCount += entry.triangleCount;
            if (isMasked(material)) {
                hasMasks = true;
            } else {
                solidTriangles += entry.triangleCount;
            }
            batchCount += (entry.meshletCount + BATCH_MESHLETS - 1) / BATCH_MESHLETS;
        }

        writePoses(drawn);
        ByteBuffer instanceData = startWriting(instances, drawn.size() * INSTANCE_SIZE);
        ByteBuffer batchData = startWriting(batches, batchCount * BATCH_SIZE);
        for (int i = 0; i < drawn.size(); i++) {
            GeometryPool.Entry entry = entries.get(i);
            writeInstance(instanceData, drawn.get(i), entry);
            for (int meshlet = 0; meshlet < entry.meshletCount; meshlet += BATCH_MESHLETS) {
                batchData.putInt(i)
                        .putInt(entry.meshlets + meshlet * (MeshletData.MESHLET_STRIDE / 4))
                        .putInt(Math.min(BATCH_MESHLETS, entry.meshletCount - meshlet))
                        .putInt(0);
            }
        }
        instances.setUpdateNeeded();
        batches.setUpdateNeeded();
        if (hasMasks || !maskTextureUses.isEmpty()) {
            updateMasks();
        }
        reserve(visibleMeshlets, meshletCount * 8);
        reserve(hiddenMeshlets, meshletCount * 8);
        reserve(triangleIndices, triangleCount * 12);
    }

    /** Tells the shaders where the materials have holes. */
    private void updateMasks() {
        ByteBuffer data = startWriting(masks, materials.size() * MASK_SIZE);
        for (Material material : materials) {
            Texture texture = null;
            float opacity = 1f;
            if (isMasked(material)) {
                texture = getColorMap(material);
                opacity = getOpacity(material);
            }
            if (texture != null) {
                maskTextureUses.put(texture, frame);
            }
            data.putInt(texture == null ? NO_TEXTURE : maskTextures.add(texture))
                    .putFloat(getThreshold(material)).putFloat(opacity)
                    .putInt(Boolean.TRUE.equals(getValue(material, "UseVertexColor")) ? 1 : 0);
        }
        masks.setUpdateNeeded();
        maskTextureUses.entrySet().removeIf(use -> {
            boolean unused = use.getValue() < frame - KEEP_TEXTURES;
            if (unused) {
                maskTextures.remove(use.getKey());
            }
            return unused;
        });
    }

    private void writePoses(List<Geometry> geometries) {
        List<Matrix4f[]> used = new ArrayList<>();
        int rows = 0;
        for (Geometry geometry : geometries) {
            Matrix4f[] bones = geometry.getMesh().isAnimated() ? getPose(geometry) : null;
            Pose pose = bones == null ? null : poses.computeIfAbsent(bones, key -> new Pose());
            if (pose == null || pose.frame == frame) {
                continue;
            }
            int length = bones.length * FLOATS_PER_BONE;
            boolean hasPrevious = pose.frame == frame - 1 && pose.bones.length == length;
            if (!hasPrevious) {
                pose.bones = Arrays.copyOf(pose.bones, length);
            }
            pose.frame = frame;
            pose.start = rows;
            rows += length / 4;
            pose.previousStart = hasPrevious ? rows : pose.start;
            rows += hasPrevious ? length / 4 : 0;
            used.add(bones);
        }
        ByteBuffer data = startWriting(poseData, rows * 16);
        for (Matrix4f[] bones : used) {
            Pose pose = poses.get(bones);
            for (Matrix4f bone : bones) {
                writeRows(data, bone);
            }
            if (pose.previousStart != pose.start) {
                data.asFloatBuffer().put(pose.bones);
                data.position(data.position() + pose.bones.length * 4);
            }
            int end = data.position();
            data.position(pose.start * 16);
            data.asFloatBuffer().get(pose.bones);
            data.position(end);
        }
        poseData.setUpdateNeeded();
    }

    private void writeInstance(ByteBuffer out, Geometry geometry, GeometryPool.Entry entry) {
        Matrix4f world = geometry.getWorldMatrix();
        Tracked state = tracked.computeIfAbsent(geometry, key -> new Tracked());
        writeRows(out, world);
        writeRows(out, state.frame == frame - 1 ? state.world : world);
        state.world.set(world);
        state.frame = frame;

        int flags = isMasked(geometry.getMaterial()) ? MASKED : 0;
        if (getCullMode(geometry.getMaterial().getAdditionalRenderState()) == FaceCullMode.Back) {
            flags |= CULL_BACK_FACES;
            float determinant = world.m00 * (world.m11 * world.m22 - world.m12 * world.m21)
                    - world.m01 * (world.m10 * world.m22 - world.m12 * world.m20)
                    + world.m02 * (world.m10 * world.m21 - world.m11 * world.m20);
            if (determinant < 0f) {
                flags |= MIRRORED;
            }
        }
        Pose pose = geometry.getMesh().isAnimated() ? poses.get(getPose(geometry)) : null;
        if (pose != null) {
            flags |= SKINNED;
        }
        out.putInt(entry.positions).putInt(entry.attributes)
                .putInt(materialIds.get(geometry.getMaterial())).putInt(flags)
                .putInt(pose == null ? 0 : pose.start).putInt(pose == null ? 0 : pose.previousStart)
                .putInt(entry.skin).putInt(0);
    }

    private static void writeRows(ByteBuffer out, Matrix4f m) {
        out.putFloat(m.m00).putFloat(m.m01).putFloat(m.m02).putFloat(m.m03);
        out.putFloat(m.m10).putFloat(m.m11).putFloat(m.m12).putFloat(m.m13);
        out.putFloat(m.m20).putFloat(m.m21).putFloat(m.m22).putFloat(m.m23);
    }

    private static ByteBuffer startWriting(BufferObject buffer, int size) {
        int current = buffer.getData().capacity();
        if (current < size || current == 0) {
            buffer.initializeEmpty(Math.max(256, size + size / 2 + 15 & ~15));
        }
        return buffer.getData();
    }

    private static void reserve(BufferObject buffer, long size) {
        if (buffer.getGpuOnlySize() < size || buffer.getGpuOnlySize() == 0) {
            buffer.initializeGpuOnly((int) Math.min(Integer.MAX_VALUE & ~3, Math.max(1024, size + size / 2 + 15 & ~15)));
        }
    }

    /** Returns the materials of this frame. The number of a material in the shaders is its index plus 1. */
    List<Material> getMaterials() {
        return materials;
    }

    BufferObject getGeometryBuffer() {
        return pool.getBuffer();
    }

    /** Returns the matrices of the bones of all animated objects. */
    BufferObject getPoses() {
        return poseData;
    }

    BufferObject getInstances() {
        return instances;
    }

    BufferObject getVisibleMeshlets() {
        return visibleMeshlets;
    }

    BufferObject getTriangleIndices() {
        return triangleIndices;
    }

    BufferObject getMaterialTiles() {
        return materialTiles;
    }

    /** Finds out which parts of the screen show each material. */
    void findMaterialTiles(RenderManager renderManager, Texture2D visibility, Texture2D depth) {
        int width = visibility.getImage().getWidth();
        int height = visibility.getImage().getHeight();
        int tilesX = (width + MATERIAL_TILE_SIZE - 1) / MATERIAL_TILE_SIZE;
        int tilesY = (height + MATERIAL_TILE_SIZE - 1) / MATERIAL_TILE_SIZE;
        // No tile can show more materials than it has pixels.
        reserve(materialTiles, 4L * tilesX * tilesY
                * Math.min(materials.size(), MATERIAL_TILE_SIZE * MATERIAL_TILE_SIZE));
        ByteBuffer data = startWriting(materialArguments, materials.size() * MATERIAL_ARGUMENTS_SIZE);
        for (int i = 0; i < materials.size() * MATERIAL_ARGUMENTS_SIZE; i += 4) {
            data.putInt(i, 0);
        }
        materialArguments.setUpdateNeeded();

        for (Material material : new Material[]{countTiles, placeTiles, writeTiles}) {
            material.setShaderStorageBufferObject("MaterialArguments", materialArguments);
            if (material == placeTiles) {
                material.setInt("MaterialCount", materials.size());
            } else {
                material.setShaderStorageBufferObject("Instances", instances);
                material.setShaderStorageBufferObject("VisibleMeshlets", visibleMeshlets);
                material.setShaderStorageBufferObject("TriangleIndices", triangleIndices);
                material.setShaderStorageBufferObject("Tiles", materialTiles);
                material.setTexture("Visibility", visibility);
                material.setTexture("Depth", depth);
                material.setVector2("ViewportSize", new Vector2f(width, height));
            }
            material.selectTechnique("MaterialTiles", renderManager);
            if (material == placeTiles) {
                material.dispatchCompute(renderManager, 1, 1, 1);
            } else {
                material.dispatchCompute(renderManager, tilesX, tilesY, 1);
            }
        }
    }

    /**
     * Draws the parts of the screen that show a material, with its current technique.
     *
     * @param index the index of the material
     */
    void drawMaterial(RenderManager renderManager, int index) {
        materials.get(index).drawIndirect(renderManager, Mesh.Mode.Triangles, null, materialArguments,
                index * MATERIAL_ARGUMENTS_SIZE);
    }

    /** Returns the buffer with the numbers of what was drawn, see Visibility.slang. */
    BufferObject getArguments() {
        return arguments;
    }

    /** Finds the triangles of the first round. */
    void cullFirst(RenderManager renderManager, Camera camera, int width, int height, float maxPixelError) {
        if (pyramid == null || pyramid.getImage().getWidth() != previousPowerOfTwo(width)
                || pyramid.getImage().getHeight() != previousPowerOfTwo(height)) {
            createPyramid(previousPowerOfTwo(width), previousPowerOfTwo(height));
        }

        ByteBuffer data = arguments.getData();
        for (int i = 0; i < ARGS_SIZE; i += 4) {
            data.putInt(i, 0);
        }
        data.putInt(ARGS_DRAW + 4, 1);
        data.putInt(ARGS_DRAW + 24, 1);
        data.putInt(ARGS_DRAW_MASKED + 4, 1);
        data.putInt(ARGS_DRAW_MASKED + 8, solidTriangles * 3);
        data.putInt(ARGS_DRAW_MASKED + 24, 1);
        arguments.setUpdateNeeded();

        Material cull = first.cull;
        cull.setInt("BatchCount", batchCount);
        cull.setShaderStorageBufferObject("Batches", batches);
        cull.setParam("FrustumPlanes", VarType.Vector4Array, getFrustumPlanes(camera));
        Matrix4f projection = camera.getProjectionMatrix();
        float pixels = projection.m11 * height / 2f;
        cull.setFloat("PixelsPerUnit", camera.isParallelProjection() ? -pixels : pixels);
        cull.setFloat("MaxPixelError", maxPixelError);
        // The option can have changed since the last frame.
        bindCulling(cull, pyramidValid && pyramidReversed == renderManager.isReversedDepthTexture());
        cull.selectTechnique("Cull", renderManager);
        cull.dispatchCompute(renderManager, Math.min(batchCount, GROUPS_PER_ROW),
                (batchCount + GROUPS_PER_ROW - 1) / GROUPS_PER_ROW, 1);
        makeTriangles(renderManager, first, ARGS_TRIANGLES, width, height);
    }

    /** Finds the triangles that the first round has missed. */
    void cullSecond(RenderManager renderManager, int width, int height) {
        bindCulling(second.cull, true);
        second.cull.selectTechnique("Cull", renderManager);
        second.cull.dispatchComputeIndirect(renderManager, arguments, ARGS_RETEST);
        makeTriangles(renderManager, second, ARGS_TRIANGLES + 12, width, height);
    }

    private void bindCulling(Material cull, boolean usePyramid) {
        cull.setShaderStorageBufferObject("VisibilityGeometry", pool.getBuffer());
        cull.setShaderStorageBufferObject("VisibilityPoses", poseData);
        cull.setShaderStorageBufferObject("Instances", instances);
        cull.setShaderStorageBufferObject("VisibleMeshlets", visibleMeshlets);
        cull.setShaderStorageBufferObject("HiddenMeshlets", hiddenMeshlets);
        cull.setShaderStorageBufferObject("Arguments", arguments);
        cull.setTexture("DepthPyramid", pyramid);
        cull.setInt("PyramidLevels", usePyramid ? pyramidLevels.size() : 0);
        cull.setMatrix4("PyramidViewProjection", pyramidViewProjection);
    }

    private void makeTriangles(RenderManager renderManager, Round round, int offset, int width, int height) {
        round.arguments.setShaderStorageBufferObject("Arguments", arguments);
        round.arguments.selectTechnique("Arguments", renderManager);
        round.arguments.dispatchCompute(renderManager, 1, 1, 1);

        Material triangles = round.triangles;
        triangles.setShaderStorageBufferObject("VisibilityGeometry", pool.getBuffer());
        triangles.setShaderStorageBufferObject("VisibilityPoses", poseData);
        triangles.setShaderStorageBufferObject("Instances", instances);
        triangles.setShaderStorageBufferObject("VisibleMeshlets", visibleMeshlets);
        triangles.setShaderStorageBufferObject("Arguments", arguments);
        triangles.setShaderStorageBufferObject("TriangleIndices", triangleIndices);
        triangles.setVector2("ViewportSize", new Vector2f(width, height));
        triangles.selectTechnique("Triangles", renderManager);
        triangles.dispatchComputeIndirect(renderManager, arguments, offset);
    }

    void draw(RenderManager renderManager, boolean secondRound) {
        Round round = secondRound ? second : first;
        int offset = secondRound ? 20 : 0;
        draw(renderManager, round.raster, ARGS_DRAW + offset);
        if (hasMasks) {
            // Afterwards, because the GPU can't skip hidden pixels as early here.
            round.maskedRaster.setShaderStorageBufferObject("Masks", masks);
            round.maskedRaster.setParam("Textures", VarType.TextureTable, maskTextures);
            draw(renderManager, round.maskedRaster, ARGS_DRAW_MASKED + offset);
        }
    }

    private void draw(RenderManager renderManager, Material raster, int offset) {
        raster.setShaderStorageBufferObject("VisibilityGeometry", pool.getBuffer());
        raster.setShaderStorageBufferObject("VisibilityPoses", poseData);
        raster.setShaderStorageBufferObject("Instances", instances);
        raster.setShaderStorageBufferObject("VisibleMeshlets", visibleMeshlets);
        raster.setShaderStorageBufferObject("Arguments", arguments);
        raster.selectTechnique("Raster", renderManager);
        raster.drawIndirect(renderManager, Mesh.Mode.Triangles, triangleIndices, arguments, offset);
    }

    /** Fills the pyramid with the depths that were drawn so far. */
    void updatePyramid(RenderManager renderManager, Camera camera, Texture2D depth) {
        for (int i = 0; i < pyramidLevels.size(); i++) {
            Material level = pyramidLevels.get(i);
            if (i == 0) {
                level.setTexture("Depth", depth);
                level.setVector2("DepthSize",
                        new Vector2f(depth.getImage().getWidth(), depth.getImage().getHeight()));
            }
            level.selectTechnique("DepthPyramid", renderManager);
            int width = Math.max(1, pyramid.getImage().getWidth() >> i);
            int height = Math.max(1, pyramid.getImage().getHeight() >> i);
            level.dispatchCompute(renderManager, (width + 7) / 8, (height + 7) / 8, 1);
        }
        pyramidReversed = renderManager.isReversedDepthTexture();
        UniformBindingManager.getViewProjection(camera, pyramidReversed, pyramidViewProjection);
        pyramidValid = true;
    }

    /** Forgets what was visible, for example after the camera has jumped. */
    void reset() {
        pyramidValid = false;
    }

    private static int previousPowerOfTwo(int size) {
        return Integer.highestOneBit(Math.max(1, size));
    }

    private void createPyramid(int width, int height) {
        disposePyramid();
        Image image = new Image(Image.Format.R32F, width, height, null, ColorSpace.Linear);
        int levels = 32 - Integer.numberOfLeadingZeros(Math.max(width, height));
        int[] sizes = new int[levels];
        for (int i = 0; i < levels; i++) {
            sizes[i] = Math.max(1, width >> i) * Math.max(1, height >> i) * 4;
        }
        image.setMipMapSizes(sizes);
        pyramid = new Texture2D(image);
        pyramid.setMinFilter(Texture.MinFilter.NearestNearestMipMap);
        pyramid.setMagFilter(Texture.MagFilter.Nearest);
        for (int i = 0; i < levels; i++) {
            Material level = new Material(assetManager, DEFINITION);
            level.setName("DepthPyramid");
            if (i == 0) {
                level.setBoolean("FirstLevel", true);
            } else {
                level.setParam("Source", VarType.Image2D,
                        new TextureImage(pyramid, i - 1, -1, TextureImage.Access.ReadOnly));
            }
            level.setParam("Target", VarType.Image2D,
                    new TextureImage(pyramid, i, -1, TextureImage.Access.WriteOnly));
            level.setVector2("TargetSize", new Vector2f(Math.max(1, width >> i), Math.max(1, height >> i)));
            pyramidLevels.add(level);
        }
        pyramidValid = false;
    }

    private void disposePyramid() {
        if (pyramid != null) {
            pyramid.getImage().dispose();
            pyramid = null;
            pyramidLevels.clear();
        }
    }

    /** Returns planes with the normal pointing inside, and the distance to the origin along it in w. */
    private static Vector4f[] getFrustumPlanes(Camera camera) {
        Matrix4f m = camera.getViewProjectionMatrix();
        Vector4f[] planes = new Vector4f[6];
        float[] row = new float[4];
        for (int i = 0; i < 6; i++) {
            float sign = (i & 1) == 0 ? 1f : -1f;
            for (int column = 0; column < 4; column++) {
                row[column] = m.get(3, column) + sign * m.get(i / 2, column);
            }
            float length = FastMath.sqrt(row[0] * row[0] + row[1] * row[1] + row[2] * row[2]);
            planes[i] = length < 1e-12f ? new Vector4f(0f, 0f, 0f, -1f) // infinitely far
                    : new Vector4f(row[0] / length, row[1] / length, row[2] / length, -row[3] / length);
        }
        return planes;
    }

    void dispose() {
        disposePyramid();
        pool.dispose();
        BufferObject[] buffers = {instances, batches, arguments, visibleMeshlets, hiddenMeshlets,
            triangleIndices, materialArguments, materialTiles, masks, poseData};
        for (BufferObject buffer : buffers) {
            buffer.dispose();
        }
        maskTextures.dispose();
        tracked.clear();
        poses.clear();
    }
}
