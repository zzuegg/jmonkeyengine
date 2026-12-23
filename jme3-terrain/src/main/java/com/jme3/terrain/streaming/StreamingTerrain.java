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
package com.jme3.terrain.streaming;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Ray;
import com.jme3.math.Triangle;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.VarType;
import com.jme3.terrain.ProgressMonitor;
import com.jme3.terrain.Terrain;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.SafeArrayList;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Terrain of any size, up to endless worlds. Only the surroundings of the camera are kept in
 * memory. They are loaded in the background from a {@link TerrainTileSource}, with less
 * detail the farther away they are.
 *
 * <p>Heights are read from a texture by the vertex shader, and each level of detail blends
 * smoothly into the next, without cracks or popping. All material
 * definitions in <i>Common/MatDefs/Terrain</i> support this. It needs OpenGL 3.2 or OpenGL ES 3.
 * A post-processing effect that renders the scene with a material of its own doesn't see the
 * heights, unless the terrain's material has a technique for it.
 *
 * <pre>
 * TerrainTileSource source = new AssetTileSource(assetManager, "Terrains/Island");
 * StreamingTerrain terrain = new StreamingTerrain("Terrain", source);
 * terrain.setMaterial(assetManager.loadMaterial("Materials/Island.j3m"));
 * terrain.setCamera(cam);
 * rootNode.attachChild(terrain);
 * </pre>
 *
 * <p>As with {@link com.jme3.terrain.geomipmap.TerrainQuad}, neighboring samples are one local
 * unit apart, and local scale and translation can be used to resize and move the terrain. The
 * X and Z scale must be equal. For a bounded terrain, texture coordinates range from 0 to 1
 * across the whole terrain. For an endless one, they repeat at an interval that can be set
 * with {@link #setTextureRepeat(float)}. An endless terrain levels off to height 0 and ends at
 * lodDistance * patchSize * 2<sup>numLevels-1</sup> units, so choose enough levels to hide this
 * in the distance.
 *
 * <p>Heights are only known where tiles have been loaded, and are only exact near the camera:
 * within about lodDistance * patchSize units.
 */
public class StreamingTerrain extends Node implements Terrain {

    private static final Logger logger = Logger.getLogger(StreamingTerrain.class.getName());
    private static final int DEFAULT_PATCH_SIZE = 64;
    private static final int MAX_LOADS = Math.max(2,
            Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
    /** The render origin moves in steps of this many tiles of level 0. */
    private static final int ORIGIN_STEP = 4;
    /** The number of textures after which the pattern of HideTiling.glsllib repeats. */
    private static final double HIDE_TILING_PERIOD = 128;
    /** What most desktop GPUs support. The actual limit is known once the terrain is rendered. */
    private static final int DEFAULT_MAX_ATLAS_SIZE = 16384;

    private static Executor defaultExecutor;

    // settings
    private TerrainTileSource source;
    private TerrainWeightSource weightSource;
    private int patchSize;
    private Material terrainMaterial;
    private float lodDistance = 6f;
    private float lodFadeTime = 1f;
    private float textureRepeat;
    private int maxTiles;
    private int maxUploadsPerFrame = 4;
    private Executor executor;
    private Camera camera;

    // state
    private TerrainEdits edits;
    private TileStreamer streamer;
    private Mesh patchMesh;
    private Node patchNode;
    private Map<TileKey, PatchGeometry> patches;
    private Deque<PatchGeometry>[] unusedPatches;
    private long updateCount;
    private double originX;
    private double originZ;
    private int uploadsLeft;
    private int maxAtlasSize = DEFAULT_MAX_ATLAS_SIZE;
    private boolean uploadPending;

    // shader parameters
    private Texture2D atlas;
    private int atlasColumns;
    private Image uploadImage;
    private Texture2D[] weightAtlases;
    private Image weightUploadImage;
    private Vector4f centerParam;
    private Vector4f textureParam;
    private Vector4f originParam;
    private Vector4f[] morphParams;
    private MatParamOverride[] morphOverrides;

    /** The overrides that depend on the number of tiles. */
    private List<MatParamOverride> atlasOverrides;
    private List<MatParamOverride> unusedMapOverrides;

    // temporary storage
    private TileKey tempKey = new TileKey();

    /**
     * For serialization only. Do not use.
     */
    protected StreamingTerrain() {
    }

    /**
     * Creates a terrain with patches of 64x64 cells, or smaller ones if the tiles are small.
     *
     * @param name the name of the node
     * @param source supplies the heights
     */
    public StreamingTerrain(String name, TerrainTileSource source) {
        this(name, source, Math.min(DEFAULT_PATCH_SIZE, source.getTileSize() / 2));
    }

    /**
     * Creates a terrain.
     *
     * @param name the name of the node
     * @param source supplies the heights
     * @param patchSize the number of cells along the edge of the squares that are culled and
     *     drawn individually (a power of two, at most half the tile size). All squares have
     *     the same number of cells, so a smaller size also lowers the detail in the distance.
     */
    public StreamingTerrain(String name, TerrainTileSource source, int patchSize) {
        super(name);
        if (patchSize < 2 || patchSize > 128 || !FastMath.isPowerOfTwo(patchSize)
                || patchSize > source.getTileSize() / 2) {
            throw new IllegalArgumentException("The patch size must be a power of two between 2"
                    + " and 128, and at most half the tile size: " + patchSize);
        }
        this.source = source;
        this.patchSize = patchSize;
        this.edits = new TerrainEdits(source.getTileSize());
        initialize();
    }

    /**
     * Creates everything that isn't saved or cloned.
     */
    @SuppressWarnings("unchecked")
    private void initialize() {
        int numLevels = source.getNumLevels();
        patches = new HashMap<>();
        unusedPatches = new Deque[numLevels];
        morphParams = new Vector4f[numLevels];
        morphOverrides = new MatParamOverride[numLevels];
        for (int level = 0; level < numLevels; level++) {
            unusedPatches[level] = new ArrayDeque<>();
            morphParams[level] = new Vector4f();
            morphOverrides[level]
                    = new MatParamOverride(VarType.Vector4, "TerrainMorph", morphParams[level]);
        }
        centerParam = new Vector4f();
        textureParam = new Vector4f();
        originParam = new Vector4f();
        atlasOverrides = new ArrayList<>();
        unusedMapOverrides = new ArrayList<>();
        patchMesh = createPatchMesh(patchSize);

        patchNode = new Node("Terrain patches");
        patchNode.addMatParamOverride(
                new MatParamOverride(VarType.Vector4, "TerrainCenter", centerParam));
        patchNode.addMatParamOverride(
                new MatParamOverride(VarType.Vector4, "TerrainTexCoord", textureParam));
        patchNode.addMatParamOverride(
                new MatParamOverride(VarType.Vector4, "TerrainOrigin", originParam));
        attachChildAt(patchNode, 0);
        streamer = null;
        uploadPending = false;
    }

    private static Mesh createPatchMesh(int size) {
        int width = size + 1;
        float[] positions = new float[width * width * 3];
        int index = 0;
        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                positions[index++] = x;
                positions[index++] = 0f;
                positions[index++] = z;
            }
        }

        // The diagonals must all have the same direction, so that a coarser grid is contained
        // in a finer one.
        short[] indices = new short[size * size * 6];
        index = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int corner = z * width + x;
                indices[index++] = (short) corner;
                indices[index++] = (short) (corner + width);
                indices[index++] = (short) (corner + width + 1);
                indices[index++] = (short) corner;
                indices[index++] = (short) (corner + width + 1);
                indices[index++] = (short) (corner + 1);
            }
        }

        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, positions);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, indices);
        mesh.setStatic();
        mesh.updateBound();
        return mesh;
    }

    /**
     * Creates the parts that depend on the settings.
     */
    private void createStreamer() {
        int tilesInMemory = maxTiles > 0 ? maxTiles
                : TileStreamer.suggestMaxTiles(source, patchSize, lodDistance);
        int stride = source.getTileSize() + 3;
        int weightStride = weightSource == null ? 0 : getWeightStride();
        int maxColumns = Math.max(1, maxAtlasSize / Math.max(stride, weightStride));
        if (tilesInMemory > maxColumns * maxColumns) {
            logger.log(Level.WARNING, "{0} tiles don''t fit into a texture of {1} x {1}. The"
                    + " detail near the camera is reduced.",
                    new Object[]{tilesInMemory, maxAtlasSize});
            tilesInMemory = maxColumns * maxColumns;
        }
        streamer = new TileStreamer(source, weightSource, patchSize, lodDistance, tilesInMemory,
                MAX_LOADS, executor != null ? executor : getDefaultExecutor(), edits);

        atlasColumns = (int) Math.ceil(Math.sqrt(tilesInMemory));
        int atlasRows = (tilesInMemory + atlasColumns - 1) / atlasColumns;
        Image atlasImage = new Image(Image.Format.Luminance32F, atlasColumns * stride,
                atlasRows * stride, null, ColorSpace.Linear);
        atlas = new Texture2D(atlasImage);
        atlas.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        atlas.setMagFilter(Texture.MagFilter.Nearest);
        ByteBuffer uploadBuffer = BufferUtils.createByteBuffer(stride * stride * 4);
        uploadImage = new Image(
                Image.Format.Luminance32F, stride, stride, uploadBuffer, ColorSpace.Linear);

        for (MatParamOverride override : atlasOverrides) {
            patchNode.removeMatParamOverride(override);
        }
        atlasOverrides.clear();
        unusedMapOverrides.clear();
        atlasOverrides.add(new MatParamOverride(VarType.Texture2D, "TerrainHeights", atlas));
        weightAtlases = null;
        if (weightSource != null) {
            createWeightAtlases(atlasRows);
        }
        for (MatParamOverride override : atlasOverrides) {
            patchNode.addMatParamOverride(override);
        }
    }

    private void createWeightAtlases(int atlasRows) {
        int stride = getWeightStride();
        int width = atlasColumns * stride;
        int height = atlasRows * stride;
        weightAtlases = new Texture2D[weightSource.getNumMaps()];
        for (int map = 0; map < weightAtlases.length; map++) {
            Texture2D texture = new Texture2D(
                    new Image(Image.Format.RGBA8, width, height, null, ColorSpace.Linear));
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            texture.setMagFilter(Texture.MagFilter.Bilinear);
            weightAtlases[map] = texture;
            atlasOverrides.add(new MatParamOverride(VarType.Texture2D,
                    map == 0 ? "AlphaMap" : "AlphaMap_" + map, texture));
        }
        // The material may have been made for more maps, which don't fit to the tiles.
        Texture2D none = new Texture2D(new Image(Image.Format.RGBA8, 1, 1,
                BufferUtils.createByteBuffer(4), ColorSpace.Linear));
        for (int map = weightAtlases.length; map < 3; map++) {
            MatParamOverride override
                    = new MatParamOverride(VarType.Texture2D, "AlphaMap_" + map, none);
            unusedMapOverrides.add(override);
            atlasOverrides.add(override);
        }
        // Terrain.j3md has another name for it.
        atlasOverrides.add(new MatParamOverride(VarType.Texture2D, "Alpha", weightAtlases[0]));
        atlasOverrides.add(new MatParamOverride(VarType.Vector4, "TerrainWeightSize",
                new Vector4f(1f / width, 1f / height, weightSource.getSamplesPerCell(), 0f)));
        weightUploadImage = new Image(Image.Format.RGBA8, stride, stride,
                BufferUtils.createByteBuffer(4 * stride * stride), ColorSpace.Linear);
    }

    private static synchronized Executor getDefaultExecutor() {
        if (defaultExecutor == null) {
            ThreadPoolExecutor pool = new ThreadPoolExecutor(MAX_LOADS, MAX_LOADS, 5,
                    TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
                        Thread thread = new Thread(task, "jME3 Terrain Streaming");
                        thread.setDaemon(true);
                        thread.setPriority(Thread.MIN_PRIORITY);
                        return thread;
                    });
            pool.allowCoreThreadTimeOut(true);
            defaultExecutor = pool;
        }
        return defaultExecutor;
    }

    /**
     * Drops all tiles and patches, after a setting was changed that they depend on.
     */
    private void reset() {
        for (PatchGeometry patch : patches.values()) {
            patchNode.detachChild(patch);
        }
        patches.clear();
        streamer = null;
        uploadPending = false;
    }

    /**
     * Returns the source of the heights.
     *
     * @return the pre-existing instance
     */
    public TerrainTileSource getTileSource() {
        return source;
    }

    /**
     * Streams the strength of the texture layers too, instead of using alpha maps that cover the
     * whole terrain. The material doesn't need any alpha maps then. All material definitions in
     * <i>Common/MatDefs/Terrain</i> that have alpha maps support this, on terrain with and
     * without bounds.
     *
     * @param weightSource supplies the strength of the layers (alias created). Its tiles must
     *     have the same size as those of the heights. Null for the alpha maps of the material
     *     (default=null)
     */
    public void setWeightSource(TerrainWeightSource weightSource) {
        if (weightSource != null) {
            if (weightSource.getTileSize() != source.getTileSize()) {
                throw new IllegalArgumentException("The tiles must have the same size as those of"
                        + " the heights, which is " + source.getTileSize() + ", but not "
                        + weightSource.getTileSize() + ".");
            }
            if (weightSource.getNumMaps() < 1 || weightSource.getNumMaps() > 3) {
                throw new IllegalArgumentException("There must be between 1 and 3 maps, but there"
                        + " are " + weightSource.getNumMaps() + ".");
            }
            if (!FastMath.isPowerOfTwo(weightSource.getSamplesPerCell())) {
                throw new IllegalArgumentException("The samples per cell must be a power of two: "
                        + weightSource.getSamplesPerCell());
            }
        }
        this.weightSource = weightSource;
        reset();
    }

    /**
     * Returns the source of the strength of the texture layers.
     *
     * @return the pre-existing instance, or null
     */
    public TerrainWeightSource getWeightSource() {
        return weightSource;
    }

    /**
     * Sets the camera that the detail is centered on. Other cameras, such as those of shadows
     * and reflections, show the same patches. The camera isn't saved with the terrain, so it
     * must be set again after loading.
     *
     * @param camera the camera to follow (alias created), or null to stop streaming
     */
    public void setCamera(Camera camera) {
        this.camera = camera;
        if (camera == null && uploadPending) {
            uploadPending = false;
            setBoundRefresh();
        }
    }

    /**
     * Returns the camera that the detail is centered on.
     *
     * @return the pre-existing instance, or null
     */
    public Camera getCamera() {
        return camera;
    }

    /**
     * Sets how far each level of detail reaches. Higher values show more detail, but quadruple
     * the number of triangles and the memory when doubled.
     *
     * @param lodDistance the radius of a level, in patches of that level (&ge;4, default=6)
     */
    public void setLodDistance(float lodDistance) {
        if (!(lodDistance >= 4f)) {
            throw new IllegalArgumentException("The LOD distance must be at least 4.");
        }
        this.lodDistance = lodDistance;
        reset();
    }

    /**
     * Returns how far each level of detail reaches.
     *
     * @return the radius of a level, in patches of that level
     */
    public float getLodDistance() {
        return lodDistance;
    }

    /**
     * Sets how long a level of detail takes to blend in when its tiles arrive late.
     *
     * @param seconds the time in seconds, or 0 to show it at once (default=1)
     */
    public void setLodFadeTime(float seconds) {
        this.lodFadeTime = seconds;
    }

    /**
     * Returns how long a level of detail takes to blend in when its tiles arrive late.
     *
     * @return the time in seconds
     */
    public float getLodFadeTime() {
        return lodFadeTime;
    }

    /**
     * Sets the interval at which texture coordinates repeat on an endless terrain. Texture
     * scales of the material are relative to it, and should be whole numbers. Has no effect on
     * a bounded terrain.
     *
     * @param interval the interval in local units, or 0 for the default of one tile
     */
    public void setTextureRepeat(float interval) {
        this.textureRepeat = interval;
    }

    /**
     * Returns the interval at which texture coordinates repeat.
     *
     * @return the interval in local units
     */
    public float getTextureRepeat() {
        if (source.getWorldSize() > 0) {
            return source.getWorldSize();
        }
        return textureRepeat > 0f ? textureRepeat : source.getTileSize();
    }

    /**
     * Sets the number of tiles to keep in memory. Each takes about 8 * tileSize<sup>2</sup>
     * bytes, half of them on the GPU, and as much again for each streamed alpha map, times the
     * square of its samples per cell. With too few, the detail near the camera is reduced.
     *
     * @param maxTiles the number of tiles, or 0 to choose automatically (default=0)
     */
    public void setMaxTiles(int maxTiles) {
        this.maxTiles = maxTiles;
        reset();
    }

    /**
     * Sets how many tiles may be copied to the GPU per frame.
     *
     * @param maxUploads the number of tiles (&ge;1, default=4)
     */
    public void setMaxUploadsPerFrame(int maxUploads) {
        this.maxUploadsPerFrame = Math.max(1, maxUploads);
    }

    /**
     * Sets what loads the tiles. By default, all terrains share a small pool of threads. The
     * executor isn't saved with the terrain.
     *
     * @param executor the executor to use (alias created), or null for the default
     */
    public void setExecutor(Executor executor) {
        this.executor = executor;
        reset();
    }

    /**
     * Returns whether everything around the camera is shown with full detail, for instance to
     * decide when to hide a loading screen. If the number of tiles is limited, this means as
     * much detail as they allow.
     *
     * @return true if nothing is waiting to be loaded
     */
    public boolean isFullyLoaded() {
        return streamer != null && streamer.isComplete();
    }

    /**
     * Sets the material of the terrain, but not of other children.
     *
     * @param material the material to use (alias created). It must support streaming.
     */
    @Override
    public void setMaterial(Material material) {
        if (material != null && material.getMaterialDef().getMaterialParam("TerrainHeights") == null) {
            throw new IllegalArgumentException("The material definition "
                    + material.getMaterialDef().getAssetName() + " can't be used for a streaming"
                    + " terrain, because it has no parameter \"TerrainHeights\".");
        }
        this.terrainMaterial = material;
        for (PatchGeometry patch : patches.values()) {
            patch.setMaterial(material);
        }
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        if (camera == null || terrainMaterial == null) {
            return;
        }

        if (streamer == null) {
            createStreamer();
        }
        uploadsLeft = maxUploadsPerFrame;
        Vector3f center = worldToLocal(camera.getLocation(), null);
        Vector3f scale = getWorldScale();
        float altitude = Math.max(0f, center.y - source.getMaxHeight()) * scale.y / scale.x;
        float maxGrowth = lodFadeTime > 0f ? tpf / lodFadeTime : 1f;
        streamer.update(center.x, center.z, altitude, maxGrowth);

        updateOrigin();
        updateSharedParams();
        updatePatches();

        boolean wasPending = uploadPending;
        uploadPending = needsUpload();
        if (uploadPending || wasPending) {
            setBoundRefresh();
        }
    }

    private boolean needsUpload() {
        for (Tile tile : streamer.getTiles()) {
            if (tile.state == Tile.State.LOADED || tile.modified) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps the numbers that reach the shader small, since they are exact only up to 2^24.
     */
    private void updateOrigin() {
        double step = ORIGIN_STEP * source.getTileSize();
        if (Math.abs(streamer.getCenterX() - originX) > step
                || Math.abs(streamer.getCenterZ() - originZ) > step) {
            originX = Math.rint(streamer.getCenterX() / step) * step;
            originZ = Math.rint(streamer.getCenterZ() / step) * step;
        }
        if (patchNode.getLocalTranslation().x != (float) originX
                || patchNode.getLocalTranslation().z != (float) originZ) {
            patchNode.setLocalTranslation((float) originX, 0f, (float) originZ);
        }
    }

    private void updateSharedParams() {
        centerParam.set((float) (streamer.getCenterX() - originX),
                (float) (streamer.getCenterZ() - originZ), streamer.getAltitude(),
                source.getWorldSize() > 0 ? 0f : streamer.getRadius(source.getNumLevels() - 1));
        originParam.set((float) originX, 0f, (float) originZ, 0f);

        for (MatParamOverride override : unusedMapOverrides) {
            // Without a map, the shader doesn't even read these layers.
            override.setEnabled(terrainMaterial.getParam(override.getName()) != null);
        }

        // The V axis is flipped, as for TerrainQuad.
        double repeat = getTextureRepeat();
        double offsetU = originX / repeat;
        double offsetV = -originZ / repeat;
        if (source.getWorldSize() > 0) {
            offsetU += 0.5;
            offsetV += 0.5;
        } else {
            // Small numbers are the most precise. Any whole number can be left out, unless the
            // material hides the repetition of textures.
            boolean hideTiling
                    = Boolean.TRUE.equals(terrainMaterial.getParamValue("HideTiling"));
            double period = hideTiling ? HIDE_TILING_PERIOD : 1.0;
            offsetU -= period * Math.rint(offsetU / period);
            offsetV -= period * Math.rint(offsetV / period);
        }
        textureParam.set((float) (1.0 / repeat), (float) offsetU, (float) offsetV, 0f);

        for (int level = 0; level < morphParams.length; level++) {
            if (level == morphParams.length - 1) {
                // There is nothing to blend with.
                morphParams[level].set(0f, 0f, 0f, 0f);
            } else {
                float start = streamer.getMorphStart(level);
                float range = Math.max(streamer.getMorphEnd(level) - start, 0.001f);
                morphParams[level].set(start, 1f / range, 0f, 0f);
            }
        }
    }

    private void updatePatches() {
        updateCount++;
        int topLevel = source.getNumLevels() - 1;
        int patchesPerTile = source.getTileSize() / patchSize;
        for (Tile tile : streamer.getTiles()) {
            if (tile.key.level == topLevel && tile.state == Tile.State.READY) {
                for (int z = 0; z < patchesPerTile; z++) {
                    for (int x = 0; x < patchesPerTile; x++) {
                        selectPatches(topLevel, tile.key.x * patchesPerTile + x,
                                tile.key.z * patchesPerTile + z);
                    }
                }
            }
        }

        for (Iterator<PatchGeometry> it = patches.values().iterator(); it.hasNext();) {
            PatchGeometry patch = it.next();
            if (patch.lastUsed != updateCount) {
                it.remove();
                patchNode.detachChild(patch);
                patch.tile = null;
                unusedPatches[patch.level].push(patch);
            }
        }
    }

    private void selectPatches(int level, int patchX, int patchZ) {
        float width = streamer.getPatchWidth(level);
        float distance = streamer.getDistance(
                (double) patchX * width, (double) patchZ * width, width);
        if (level > 0 && distance < streamer.getRadius(level - 1)) {
            selectPatches(level - 1, 2 * patchX, 2 * patchZ);
            selectPatches(level - 1, 2 * patchX + 1, 2 * patchZ);
            selectPatches(level - 1, 2 * patchX, 2 * patchZ + 1);
            selectPatches(level - 1, 2 * patchX + 1, 2 * patchZ + 1);
        } else if (distance < streamer.getRadius(level) || level < source.getNumLevels() - 1) {
            showPatch(level, patchX, patchZ, width);
        }
    }

    private void showPatch(int level, int patchX, int patchZ, float width) {
        int tileSize = source.getTileSize();
        int patchesPerTile = tileSize / patchSize;
        Tile tile = streamer.getTile(level, Math.floorDiv(patchX, patchesPerTile),
                Math.floorDiv(patchZ, patchesPerTile));
        Tile parent = level == source.getNumLevels() - 1 ? tile : streamer.getTile(level + 1,
                Math.floorDiv(patchX, 2 * patchesPerTile),
                Math.floorDiv(patchZ, 2 * patchesPerTile));

        PatchGeometry patch = patches.get(tempKey.set(level, patchX, patchZ));
        if (patch == null) {
            patch = unusedPatches[level].poll();
            if (patch == null) {
                patch = new PatchGeometry(patchMesh, level, morphOverrides[level]);
            }
            patch.patchX = patchX;
            patch.patchZ = patchZ;
            patch.setMaterial(terrainMaterial);
            patches.put(new TileKey(tempKey), patch);
            patchNode.attachChild(patch);
        }
        patch.tile = tile;
        patch.lastUsed = updateCount;

        float x = (float) ((double) patchX * width - originX);
        float z = (float) ((double) patchZ * width - originZ);
        patch.setPatchParam(x, z, 1L << level, patchSize);

        // the position of the patch within its tile, in patches and in samples
        int column = patchX - tile.key.x * patchesPerTile;
        int row = patchZ - tile.key.z * patchesPerTile;
        int parentColumn = column;
        int parentRow = row;
        int parentX = column * patchSize;
        int parentZ = row * patchSize;
        if (parent != tile) {
            parentX = (parentX + (tile.key.x - 2 * parent.key.x) * tileSize) / 2;
            parentZ = (parentZ + (tile.key.z - 2 * parent.key.z) * tileSize) / 2;
            parentColumn = parentX / patchSize;
            parentRow = parentZ / patchSize;
        }
        patch.setAtlasParam(getAtlasX(tile.slot) + 1 + column * patchSize,
                getAtlasY(tile.slot) + 1 + row * patchSize,
                getAtlasX(parent.slot) + 1 + parentX, getAtlasY(parent.slot) + 1 + parentZ);
        if (weightSource != null) {
            int stride = getWeightStride();
            int samples = weightSource.getSamplesPerCell();
            patch.setWeightAtlasParam(
                    tile.slot % atlasColumns * stride + 1 + column * patchSize * samples,
                    tile.slot / atlasColumns * stride + 1 + row * patchSize * samples,
                    parent.slot % atlasColumns * stride + 1 + parentX * samples,
                    parent.slot / atlasColumns * stride + 1 + parentZ * samples);
        }

        int index = row * patchesPerTile + column;
        int parentIndex = parentRow * patchesPerTile + parentColumn;
        float minY = Math.min(tile.patchMin[index], parent.patchMin[parentIndex]);
        float maxY = Math.max(tile.patchMax[index], parent.patchMax[parentIndex]);
        if (level == source.getNumLevels() - 1 && source.getWorldSize() <= 0) {
            // Heights blend to 0 at the end of an endless terrain.
            minY = Math.min(minY, 0f);
            maxY = Math.max(maxY, 0f);
        }
        patch.setLocalBound(x, minY, z, width, maxY);
    }

    private int getAtlasX(int slot) {
        return slot % atlasColumns * (source.getTileSize() + 3);
    }

    private int getAtlasY(int slot) {
        return slot / atlasColumns * (source.getTileSize() + 3);
    }

    /**
     * Returns the number of samples along the edge of an alpha map tile, with its border.
     */
    private int getWeightStride() {
        return weightSource.getTileSize() * weightSource.getSamplesPerCell() + 3;
    }

    @Override
    protected void updateWorldBound() {
        super.updateWorldBound();
        if (uploadPending) {
            // Tiles are copied to the GPU while the terrain is rendered. Without this, they would
            // get stuck as long as the terrain is out of view.
            float near = camera.getFrustumNear();
            Vector3f inView = camera.getDirection().multLocal(2f * near)
                    .addLocal(camera.getLocation());
            BoundingBox box = new BoundingBox(inView, near / 2f, near / 2f, near / 2f);
            worldBound = worldBound == null ? box : worldBound.mergeLocal(box);
        }
    }

    @Override
    public void runControlRender(RenderManager rm, ViewPort vp) {
        super.runControlRender(rm, vp);
        if (streamer != null && uploadsLeft > 0) {
            uploadTiles(rm.getRenderer());
        }
    }

    /**
     * Copies new and modified tiles to the GPU.
     */
    private void uploadTiles(Renderer renderer) {
        Integer limit = renderer.getLimits().get(Limits.TextureSize);
        if (limit != null && limit > 0) {
            maxAtlasSize = limit;
            // The alpha maps can be larger than the heights.
            Image largest = weightAtlases != null && getWeightStride() > source.getTileSize() + 3
                    ? weightAtlases[0].getImage() : atlas.getImage();
            if (Math.max(largest.getWidth(), largest.getHeight()) > limit && atlasColumns > 1) {
                // Nothing has been drawn yet, so start again with fewer tiles.
                streamer = null;
                return;
            }
        }

        // After the context was lost, everything has to be copied again.
        boolean uploadAll = atlas.getImage().isUpdateNeeded();
        if (weightAtlases != null) {
            for (Texture2D weightAtlas : weightAtlases) {
                uploadAll |= weightAtlas.getImage().isUpdateNeeded();
            }
        }
        for (Tile tile : streamer.getTiles()) {
            // Neighbors share samples, so modified ones must not wait for another frame.
            if (tile.state == Tile.State.READY && (tile.modified || uploadAll)) {
                uploadHeights(renderer, tile);
                if (uploadAll) {
                    uploadWeights(renderer, tile);
                }
            }
        }
        for (Tile tile : streamer.getTilesToUpload()) {
            if (uploadsLeft == 0) {
                break;
            }
            uploadHeights(renderer, tile);
            uploadWeights(renderer, tile);
            tile.state = Tile.State.READY;
            uploadsLeft--;
        }
        uploadsLeft = 0;
    }

    private void uploadHeights(Renderer renderer, Tile tile) {
        ByteBuffer buffer = uploadImage.getData(0);
        buffer.clear();
        buffer.asFloatBuffer().put(tile.heights);
        renderer.modifyTexture(atlas, uploadImage, getAtlasX(tile.slot), getAtlasY(tile.slot));
        tile.modified = false;
    }

    private void uploadWeights(Renderer renderer, Tile tile) {
        if (weightAtlases == null) {
            return;
        }
        int stride = getWeightStride();
        int mapLength = 4 * stride * stride;
        for (int map = 0; map < weightAtlases.length; map++) {
            ByteBuffer buffer = weightUploadImage.getData(0);
            buffer.clear();
            buffer.put(tile.weights, map * mapLength, mapLength).flip();
            renderer.modifyTexture(weightAtlases[map], weightUploadImage,
                    tile.slot % atlasColumns * stride, tile.slot / atlasColumns * stride);
        }
    }

    // ---- heights ----

    private float toLocalX(float worldX) {
        return (worldX - getWorldTranslation().x) / getWorldScale().x;
    }

    private float toLocalZ(float worldZ) {
        return (worldZ - getWorldTranslation().z) / getWorldScale().z;
    }

    private int getTileIndex(float coordinate, double tileWidth) {
        int index = (int) Math.floor(coordinate / tileWidth);
        // The far edge of a bounded terrain belongs to its last tile.
        return coordinate == source.getWorldSize() / 2 && coordinate > 0f ? index - 1 : index;
    }

    /**
     * Finds the finest tile in memory at a local position.
     */
    private Tile findTile(float x, float z) {
        if (streamer != null) {
            for (int level = 0; level < source.getNumLevels(); level++) {
                double width = (double) source.getTileSize() * (1L << level);
                Tile tile = streamer.getTile(
                        level, getTileIndex(x, width), getTileIndex(z, width));
                if (tile != null) {
                    return tile;
                }
            }
        }
        return null;
    }

    /**
     * Returns the height of a local position, in local units.
     */
    private float getLocalHeight(float x, float z) {
        Tile tile = findTile(x, z);
        if (tile == null) {
            return Float.NaN;
        }
        double cellWidth = 1L << tile.key.level;
        return tile.interpolate(
                (float) (x / cellWidth - (double) tile.key.x * tile.tileSize),
                (float) (z / cellWidth - (double) tile.key.z * tile.tileSize));
    }

    /**
     * {@inheritDoc}
     *
     * <p>As for TerrainQuad, the result is relative to the origin of the terrain.
     *
     * @return the height, or NaN if no tile has been loaded there
     */
    @Override
    public float getHeight(Vector2f xz) {
        return getLocalHeight(toLocalX(xz.x), toLocalZ(xz.y)) * getWorldScale().y;
    }

    /**
     * {@inheritDoc}
     *
     * @return the normal, or null if no tile has been loaded there
     */
    @Override
    public Vector3f getNormal(Vector2f xz) {
        float x = toLocalX(xz.x);
        float z = toLocalZ(xz.y);
        Tile tile = findTile(x, z);
        if (tile == null) {
            return null;
        }

        double cellWidth = 1L << tile.key.level;
        float cellX = (float) (x / cellWidth - (double) tile.key.x * tile.tileSize);
        float cellZ = (float) (z / cellWidth - (double) tile.key.z * tile.tileSize);
        int column = Math.max(0, Math.min((int) cellX, tile.tileSize - 1));
        int row = Math.max(0, Math.min((int) cellZ, tile.tileSize - 1));
        float fx = cellX - column;
        float fz = cellZ - row;
        float slopeX = 0f;
        float slopeZ = 0f;
        for (int i = 0; i < 4; i++) {
            int sampleX = column + (i & 1);
            int sampleZ = row + (i >> 1);
            float weight = ((i & 1) == 0 ? 1f - fx : fx) * ((i >> 1) == 0 ? 1f - fz : fz);
            slopeX += weight
                    * (tile.getSample(sampleX + 1, sampleZ) - tile.getSample(sampleX - 1, sampleZ));
            slopeZ += weight
                    * (tile.getSample(sampleX, sampleZ + 1) - tile.getSample(sampleX, sampleZ - 1));
        }
        Vector3f scale = getWorldScale();
        float toWorld = scale.y / (2f * (float) cellWidth);
        return new Vector3f(-slopeX * toWorld / scale.x, 1f, -slopeZ * toWorld / scale.z)
                .normalizeLocal();
    }

    @Override
    public float getHeightmapHeight(Vector2f xz) {
        return getLocalHeight(Math.round(toLocalX(xz.x)), Math.round(toLocalZ(xz.y)));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Changes are kept in memory, and are saved with the terrain. If the location is far
     * from the camera, its tile is loaded first, which blocks the calling thread.
     */
    @Override
    public void setHeight(Vector2f xzCoordinate, float height) {
        setHeight(Arrays.asList(xzCoordinate), Arrays.asList(height));
    }

    @Override
    public void setHeight(List<Vector2f> xz, List<Float> height) {
        if (xz.size() != height.size()) {
            throw new IllegalArgumentException("Both lists must be the same length!");
        }
        Map<TileKey, float[]> loaded = new HashMap<>();
        Map<TileKey, Float> deltas = new HashMap<>();
        for (int i = 0; i < xz.size(); i++) {
            int x = Math.round(toLocalX(xz.get(i).x));
            int z = Math.round(toLocalZ(xz.get(i).y));
            if (isInside(x, z)) {
                // If a sample is listed twice, the last value counts.
                deltas.put(new TileKey().set(0, x, z),
                        height.get(i) - getFinestSample(x, z, loaded));
            }
        }
        applyEdits(deltas);
    }

    @Override
    public void adjustHeight(Vector2f xzCoordinate, float delta) {
        adjustHeight(Arrays.asList(xzCoordinate), Arrays.asList(delta));
    }

    @Override
    public void adjustHeight(List<Vector2f> xz, List<Float> height) {
        if (xz.size() != height.size()) {
            throw new IllegalArgumentException("Both lists must be the same length!");
        }
        Map<TileKey, Float> deltas = new HashMap<>();
        for (int i = 0; i < xz.size(); i++) {
            int x = Math.round(toLocalX(xz.get(i).x));
            int z = Math.round(toLocalZ(xz.get(i).y));
            if (isInside(x, z)) {
                deltas.merge(new TileKey().set(0, x, z), height.get(i), Float::sum);
            }
        }
        applyEdits(deltas);
    }

    private boolean isInside(int x, int z) {
        int half = source.getWorldSize() / 2;
        return half == 0 || (x >= -half && x <= half && z >= -half && z <= half);
    }

    /**
     * Returns a sample of level 0, even if it isn't in memory.
     *
     * @param loaded the tiles that were loaded for this purpose (modified)
     */
    private float getFinestSample(int x, int z, Map<TileKey, float[]> loaded) {
        int tileSize = source.getTileSize();
        int end = source.getWorldSize() > 0 ? source.getWorldSize() / 2 / tileSize - 1
                : Integer.MAX_VALUE;
        // The far edge of a bounded terrain belongs to the last tile.
        int tileX = Math.min(Math.floorDiv(x, tileSize), end);
        int tileZ = Math.min(Math.floorDiv(z, tileSize), end);
        Tile tile = streamer == null ? null : streamer.getTile(0, tileX, tileZ);
        if (tile != null) {
            return tile.getSample(x - tileX * tileSize, z - tileZ * tileSize);
        }

        float[] heights = loaded.get(tempKey.set(0, tileX, tileZ));
        if (heights == null) {
            try {
                heights = loadHeights(0, tileX, tileZ);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not load the terrain tile to modify.", exception);
            }
            loaded.put(new TileKey().set(0, tileX, tileZ), heights);
        }
        return heights[(z - tileZ * tileSize + 1) * (tileSize + 3) + x - tileX * tileSize + 1];
    }

    /**
     * Loads the heights of a tile, including all changes that were made to the terrain. This
     * doesn't depend on which tiles the terrain has in memory. It may be called from any thread,
     * and blocks until the tile is loaded.
     *
     * @param level the level of detail, 0 being the finest
     * @param x the X coordinate of the tile
     * @param z the Z coordinate of the tile
     * @return a new array, laid out as described in
     *     {@link TerrainTileSource#loadTile(int, int, int, float[])}
     * @throws IOException if the tile can't be read
     */
    public float[] loadHeights(int level, int x, int z) throws IOException {
        int tileSize = source.getTileSize();
        float[] heights = new float[(tileSize + 3) * (tileSize + 3)];
        if (!source.loadTile(level, x, z, heights)) {
            Tile tile = new Tile(new TileKey().set(level, x, z), 0, tileSize, patchSize, 0, null);
            if (level < source.getNumLevels() - 1) {
                float[] parent = loadHeights(level + 1, x >> 1, z >> 1);
                float[] parentEdits = new float[parent.length];
                TileKey parentKey = new TileKey().set(level + 1, x >> 1, z >> 1);
                tile.addInterpolated(parentKey, parent, 1f);
                if (edits.apply(level + 1, x >> 1, z >> 1, parentEdits)) {
                    tile.addInterpolated(parentKey, parentEdits, -1f);
                }
            }
            heights = tile.heights;
        }
        edits.apply(level, x, z, heights);
        return heights;
    }

    /**
     * Returns how strong four of the texture layers are at a position, for instance to choose the
     * sound of footsteps. Needs a weight source.
     *
     * @param xz the X and Z coordinates in world space
     * @param map the index of the alpha map: 0 for the first four layers, 1 for the next four
     * @return a new color with one layer per channel, or null if no tile has been loaded there
     */
    public ColorRGBA getLayerWeights(Vector2f xz, int map) {
        if (weightSource == null) {
            throw new IllegalStateException("The terrain has no weight source.");
        }
        if (map < 0 || map >= weightSource.getNumMaps()) {
            throw new IllegalArgumentException("There is no alpha map " + map + ".");
        }
        float x = toLocalX(xz.x);
        float z = toLocalZ(xz.y);
        Tile tile = findTile(x, z);
        if (tile == null) {
            return null;
        }

        int samples = tile.tileSize * weightSource.getSamplesPerCell();
        double sampleWidth = (double) (1L << tile.key.level) / weightSource.getSamplesPerCell();
        float sampleX = (float) (x / sampleWidth - (double) tile.key.x * samples);
        float sampleZ = (float) (z / sampleWidth - (double) tile.key.z * samples);
        int column = Math.max(0, Math.min((int) sampleX, samples - 1));
        int row = Math.max(0, Math.min((int) sampleZ, samples - 1));
        float fx = sampleX - column;
        float fz = sampleZ - row;
        int stride = samples + 3;
        float[] result = new float[4];
        for (int i = 0; i < 4; i++) {
            int index = 4 * ((map * stride + row + (i >> 1) + 1) * stride + column + (i & 1) + 1);
            float weight = ((i & 1) == 0 ? 1f - fx : fx) * ((i >> 1) == 0 ? 1f - fz : fz) / 255f;
            for (int channel = 0; channel < 4; channel++) {
                result[channel] += weight * (tile.weights[index + channel] & 0xFF);
            }
        }
        return new ColorRGBA(result[0], result[1], result[2], result[3]);
    }

    /**
     * Loads the strength of the texture layers of a tile. This doesn't depend on which tiles the
     * terrain has in memory. It may be called from any thread, and blocks until the tile is
     * loaded. Needs a weight source.
     *
     * @param level the level of detail, 0 being the finest
     * @param x the X coordinate of the tile
     * @param z the Z coordinate of the tile
     * @return a new array, laid out as described in
     *     {@link TerrainWeightSource#loadWeights(int, int, int, byte[])}
     * @throws IOException if the tile can't be read
     */
    public byte[] loadWeights(int level, int x, int z) throws IOException {
        if (weightSource == null) {
            throw new IllegalStateException("The terrain has no weight source.");
        }
        byte[] weights = new byte[Tile.getNumWeights(weightSource)];
        if (!weightSource.loadWeights(level, x, z, weights)) {
            int samples = weightSource.getTileSize() * weightSource.getSamplesPerCell();
            if (level < source.getNumLevels() - 1) {
                Tile.interpolateWeights(new TileKey().set(level, x, z),
                        new TileKey().set(level + 1, x >> 1, z >> 1),
                        loadWeights(level + 1, x >> 1, z >> 1), weights, samples);
            } else {
                Tile.fillFirstLayer(weights, samples);
            }
        }
        return weights;
    }

    /**
     * Applies height changes of level 0 to all levels. Coarser levels receive a filtered
     * version, just like the source is expected to filter its heights.
     */
    private void applyEdits(Map<TileKey, Float> deltas) {
        int numLevels = source.getNumLevels();
        for (int level = 0; level < numLevels; level++) {
            Map<TileKey, Float> coarser = new HashMap<>();
            for (Map.Entry<TileKey, Float> entry : deltas.entrySet()) {
                int x = entry.getKey().x;
                int z = entry.getKey().z;
                float delta = entry.getValue();
                edits.add(level, x, z, delta);
                editTiles(level, x, z, delta);

                if (level < numLevels - 1) {
                    // Even samples count half, and odd ones a quarter for each neighbor.
                    int x0 = x >> 1;
                    int z0 = z >> 1;
                    float weight = ((x & 1) == 0 ? 0.5f : 0.25f) * ((z & 1) == 0 ? 0.5f : 0.25f);
                    for (int coarseZ = z0; coarseZ <= z0 + (z & 1); coarseZ++) {
                        for (int coarseX = x0; coarseX <= x0 + (x & 1); coarseX++) {
                            coarser.merge(new TileKey().set(level + 1, coarseX, coarseZ),
                                    weight * delta, Float::sum);
                        }
                    }
                }
            }
            deltas = coarser;
        }

        if (streamer != null) {
            for (Tile tile : streamer.getTiles()) {
                if (tile.modified) {
                    tile.updateBounds();
                }
            }
        }
    }

    /**
     * Changes a sample in all tiles that contain it, be it in their border.
     */
    private void editTiles(int level, int x, int z, float delta) {
        if (streamer == null) {
            return;
        }
        int tileSize = source.getTileSize();
        for (int tileZ = Math.floorDiv(z - 2, tileSize); tileZ <= Math.floorDiv(z + 1, tileSize); tileZ++) {
            for (int tileX = Math.floorDiv(x - 2, tileSize); tileX <= Math.floorDiv(x + 1, tileSize); tileX++) {
                Tile tile = streamer.getTile(level, tileX, tileZ);
                if (tile != null) {
                    tile.heights[(z - tileZ * tileSize + 1) * (tileSize + 3)
                            + x - tileX * tileSize + 1] += delta;
                    tile.modified = true;
                }
            }
        }
    }

    // ---- collision ----

    /**
     * {@inheritDoc}
     *
     * <p>Rays and bounding volumes collide with the patches that are currently shown, with
     * their level of detail. For each patch, only the first hit of a ray is reported.
     */
    @Override
    public int collideWith(Collidable other, CollisionResults results) {
        int total = 0;
        if (other instanceof Ray) {
            total += collideWithRay((Ray) other, results);
        } else if (other instanceof BoundingVolume) {
            total += collideWithVolume((BoundingVolume) other, results);
        }
        for (Spatial child : children.getArray()) {
            if (child != patchNode) {
                total += child.collideWith(other, results);
            }
        }
        return total;
    }

    /**
     * Returns the transform from the space of the patches to the world.
     */
    private Matrix4f getPatchMatrix() {
        Matrix4f matrix = new Matrix4f();
        matrix.setTransform(patchNode.getWorldTranslation(), patchNode.getWorldScale(),
                patchNode.getWorldRotation().toRotationMatrix());
        return matrix;
    }

    private int collideWithRay(Ray ray, CollisionResults results) {
        if (patches.isEmpty()) {
            return 0;
        }

        // Lengths along the ray stay the same, since the direction isn't normalized.
        Matrix4f toLocal = getPatchMatrix().invertLocal();
        Vector3f start = toLocal.mult(ray.getOrigin(), null);
        Vector3f direction = toLocal.multNormal(ray.getDirection(), null);
        Ray localRay = new Ray();
        localRay.origin = start;
        localRay.direction = direction;

        int total = 0;
        float[] range = new float[2];
        for (PatchGeometry patch : patches.values()) {
            if (clipRay(patch.getLocalBound(), start, direction, ray.getLimit(), range)
                    && collideWithPatch(patch, localRay, range, ray, results)) {
                total++;
            }
        }
        return total;
    }

    private static boolean clipRay(BoundingBox box, Vector3f start, Vector3f direction,
            float limit, float[] range) {
        range[0] = 0f;
        range[1] = limit;
        for (int axis = 0; axis < 3; axis++) {
            float center = box.getCenter().get(axis);
            float extent = axis == 1 ? box.getYExtent() : box.getXExtent();
            // Rounding must not hide the edges, nor a flat patch.
            extent += 1e-4f * (1f + Math.abs(center) + extent);
            float distance = center - start.get(axis);
            float speed = direction.get(axis);
            if (Math.abs(speed) < 1e-20f) {
                if (Math.abs(distance) > extent) {
                    return false;
                }
            } else {
                float t0 = (distance - extent) / speed;
                float t1 = (distance + extent) / speed;
                range[0] = Math.max(range[0], Math.min(t0, t1));
                range[1] = Math.min(range[1], Math.max(t0, t1));
            }
        }
        return range[0] <= range[1];
    }

    /**
     * Follows the ray from cell to cell until it hits the ground.
     */
    private boolean collideWithPatch(PatchGeometry patch, Ray localRay, float[] range,
            Ray worldRay, CollisionResults results) {
        Vector3f start = localRay.origin;
        Vector3f direction = localRay.direction;
        float cellWidth = 1L << patch.level;
        float minX = patch.getLocalBound().getCenter().x - patch.getLocalBound().getXExtent();
        float minZ = patch.getLocalBound().getCenter().z - patch.getLocalBound().getZExtent();
        float cellX = (start.x + range[0] * direction.x - minX) / cellWidth;
        float cellZ = (start.z + range[0] * direction.z - minZ) / cellWidth;
        int column = Math.max(0, Math.min((int) Math.floor(cellX), patchSize - 1));
        int row = Math.max(0, Math.min((int) Math.floor(cellZ), patchSize - 1));
        int stepX = direction.x < 0f ? -1 : 1;
        int stepZ = direction.z < 0f ? -1 : 1;

        Triangle triangle = new Triangle();
        while (column >= 0 && column < patchSize && row >= 0 && row < patchSize) {
            float nearest = Float.POSITIVE_INFINITY;
            int nearestIndex = 0;
            for (int i = 0; i < 2; i++) {
                getTriangle(patch, column, row, i, triangle);
                float distance = localRay.intersects(
                        triangle.get1(), triangle.get2(), triangle.get3());
                if (distance < nearest && distance <= range[1]) {
                    nearest = distance;
                    nearestIndex = i;
                }
            }
            if (nearest < Float.POSITIVE_INFINITY) {
                getTriangle(patch, column, row, nearestIndex, triangle);
                Vector3f point = worldRay.getDirection().mult(nearest)
                        .addLocal(worldRay.getOrigin());
                CollisionResult result = new CollisionResult(patch, point,
                        point.distance(worldRay.getOrigin()),
                        (row * patchSize + column) * 2 + nearestIndex);
                result.setContactNormal(toWorldNormal(triangle));
                results.addCollision(result);
                return true;
            }

            float nextX = minX + (column + (stepX > 0 ? 1 : 0)) * cellWidth;
            float nextZ = minZ + (row + (stepZ > 0 ? 1 : 0)) * cellWidth;
            float timeX = direction.x == 0f ? Float.POSITIVE_INFINITY
                    : (nextX - start.x) / direction.x;
            float timeZ = direction.z == 0f ? Float.POSITIVE_INFINITY
                    : (nextZ - start.z) / direction.z;
            if (Math.min(timeX, timeZ) > range[1]) {
                break;
            }
            if (timeX < timeZ) {
                column += stepX;
            } else {
                row += stepZ;
            }
        }
        return false;
    }

    /**
     * Calculates one of the two triangles of a cell, relative to patchNode.
     */
    private void getTriangle(PatchGeometry patch, int column, int row, int index,
            Triangle store) {
        Tile tile = patch.tile;
        int patchesPerTile = tile.tileSize / patchSize;
        int x = (patch.patchX - tile.key.x * patchesPerTile) * patchSize + column;
        int z = (patch.patchZ - tile.key.z * patchesPerTile) * patchSize + row;
        float cellWidth = 1L << patch.level;
        float minX = (float) (((double) tile.key.x * tile.tileSize + x) * cellWidth - originX);
        float minZ = (float) (((double) tile.key.z * tile.tileSize + z) * cellWidth - originZ);

        store.get1().set(minX, tile.getSample(x, z), minZ);
        Vector3f far = index == 0 ? store.get3() : store.get2();
        far.set(minX + cellWidth, tile.getSample(x + 1, z + 1), minZ + cellWidth);
        if (index == 0) {
            store.get2().set(minX, tile.getSample(x, z + 1), minZ + cellWidth);
        } else {
            store.get3().set(minX + cellWidth, tile.getSample(x + 1, z), minZ);
        }
        store.setNormal(null);
    }

    private Vector3f toWorldNormal(Triangle localTriangle) {
        Vector3f normal = localTriangle.get2().subtract(localTriangle.get1())
                .crossLocal(localTriangle.get3().subtract(localTriangle.get1()));
        normal.divideLocal(getWorldScale());
        return getWorldRotation().multLocal(normal).normalizeLocal();
    }

    private int collideWithVolume(BoundingVolume volume, CollisionResults results) {
        if (patches.isEmpty()) {
            return 0;
        }

        // the bounds of the volume in the space of the patches
        BoundingVolume worldBox = volume;
        if (volume instanceof BoundingSphere) {
            float radius = ((BoundingSphere) volume).getRadius();
            worldBox = new BoundingBox(volume.getCenter(), radius, radius, radius);
        }
        BoundingBox box
                = (BoundingBox) worldBox.transform(getPatchMatrix().invertLocal(), null);

        Matrix4f toWorld = getPatchMatrix();
        Triangle triangle = new Triangle();
        CollisionResults triangleResults = new CollisionResults();
        int total = 0;
        for (PatchGeometry patch : patches.values()) {
            BoundingBox bound = patch.getLocalBound();
            if (!bound.intersects(box)) {
                continue;
            }
            float cellWidth = 1L << patch.level;
            float minX = bound.getCenter().x - bound.getXExtent();
            float minZ = bound.getCenter().z - bound.getZExtent();
            int firstColumn = toCell(box.getCenter().x - box.getXExtent() - minX, cellWidth);
            int lastColumn = toCell(box.getCenter().x + box.getXExtent() - minX, cellWidth);
            int firstRow = toCell(box.getCenter().z - box.getZExtent() - minZ, cellWidth);
            int lastRow = toCell(box.getCenter().z + box.getZExtent() - minZ, cellWidth);
            for (int row = firstRow; row <= lastRow; row++) {
                for (int column = firstColumn; column <= lastColumn; column++) {
                    for (int i = 0; i < 2; i++) {
                        getTriangle(patch, column, row, i, triangle);
                        Vector3f normal = toWorldNormal(triangle);
                        toWorld.mult(triangle.get1(), triangle.get1());
                        toWorld.mult(triangle.get2(), triangle.get2());
                        toWorld.mult(triangle.get3(), triangle.get3());
                        triangle.setNormal(normal);
                        triangleResults.clear();
                        volume.collideWith(triangle, triangleResults);
                        for (CollisionResult result : triangleResults) {
                            result.setGeometry(patch);
                            result.setTriangleIndex((row * patchSize + column) * 2 + i);
                            results.addCollision(result);
                            total++;
                        }
                    }
                }
            }
        }
        return total;
    }

    private int toCell(float position, float cellWidth) {
        return Math.max(0, Math.min((int) Math.floor(position / cellWidth), patchSize - 1));
    }

    // ---- other parts of the Terrain interface ----

    /**
     * Always returns null, because the terrain is never completely in memory.
     *
     * @return null
     */
    @Override
    public float[] getHeightMap() {
        return null;
    }

    @Override
    public int getMaxLod() {
        return source.getNumLevels() - 1;
    }

    /**
     * Has no effect, since the terrain can always be modified.
     *
     * @param locked ignored
     */
    @Override
    public void setLocked(boolean locked) {
        // nothing to do
    }

    /**
     * Has no effect, since the level of detail depends only on the distance.
     *
     * @param monitor notified that the work is complete, or null
     */
    @Override
    public void generateEntropy(ProgressMonitor monitor) {
        if (monitor != null) {
            monitor.progressComplete();
        }
    }

    @Override
    public Material getMaterial() {
        return terrainMaterial;
    }

    @Override
    public Material getMaterial(Vector3f worldLocation) {
        return terrainMaterial;
    }

    /**
     * Returns the number of samples along the edge of the terrain.
     *
     * @return the number of samples, or that of a single tile if the terrain has no bounds
     */
    @Override
    public int getTerrainSize() {
        int size = source.getWorldSize();
        return (size > 0 ? size : source.getTileSize()) + 1;
    }

    @Override
    public int getNumMajorSubdivisions() {
        return 1;
    }

    // ---- cloning and saving ----

    /**
     * Returns the children without the patches, which are created on demand.
     */
    private SafeArrayList<Spatial> getOtherChildren() {
        SafeArrayList<Spatial> result = new SafeArrayList<>(Spatial.class, children);
        result.remove(patchNode);
        return result;
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        children = getOtherChildren();
        super.cloneFields(cloner, original);

        terrainMaterial = cloner.clone(terrainMaterial);
        tempKey = new TileKey();
        TerrainEdits originalEdits = edits;
        edits = new TerrainEdits(source.getTileSize());
        for (Map.Entry<TileKey, float[]> entry : originalEdits.getBlocks().entrySet()) {
            edits.getBlocks().put(new TileKey(entry.getKey()), entry.getValue().clone());
        }
        initialize();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        SafeArrayList<Spatial> allChildren = children;
        children = getOtherChildren();
        try {
            super.write(ex);
        } finally {
            children = allChildren;
        }

        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(source, "tileSource", null);
        capsule.write(weightSource, "weightSource", null);
        capsule.write(patchSize, "patchSize", DEFAULT_PATCH_SIZE);
        capsule.write(terrainMaterial, "terrainMaterial", null);
        capsule.write(lodDistance, "lodDistance", 6f);
        capsule.write(lodFadeTime, "lodFadeTime", 1f);
        capsule.write(textureRepeat, "textureRepeat", 0f);
        capsule.write(maxTiles, "maxTiles", 0);
        capsule.write(maxUploadsPerFrame, "maxUploadsPerFrame", 4);

        List<TileKey> keys = new ArrayList<>(edits.getBlocks().keySet());
        int[] editKeys = new int[keys.size() * 3];
        float[][] editBlocks = new float[keys.size()][];
        for (int i = 0; i < editBlocks.length; i++) {
            TileKey key = keys.get(i);
            editKeys[3 * i] = key.level;
            editKeys[3 * i + 1] = key.x;
            editKeys[3 * i + 2] = key.z;
            editBlocks[i] = edits.getBlocks().get(key);
        }
        if (editBlocks.length > 0) {
            capsule.write(editKeys, "editKeys", null);
            capsule.write(editBlocks, "editBlocks", null);
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        source = (TerrainTileSource) capsule.readSavable("tileSource", null);
        weightSource = (TerrainWeightSource) capsule.readSavable("weightSource", null);
        patchSize = capsule.readInt("patchSize", DEFAULT_PATCH_SIZE);
        terrainMaterial = (Material) capsule.readSavable("terrainMaterial", null);
        lodDistance = capsule.readFloat("lodDistance", 6f);
        lodFadeTime = capsule.readFloat("lodFadeTime", 1f);
        textureRepeat = capsule.readFloat("textureRepeat", 0f);
        maxTiles = capsule.readInt("maxTiles", 0);
        maxUploadsPerFrame = capsule.readInt("maxUploadsPerFrame", 4);

        edits = new TerrainEdits(source.getTileSize());
        int[] editKeys = capsule.readIntArray("editKeys", null);
        if (editKeys != null) {
            float[][] editBlocks = capsule.readFloatArray2D("editBlocks", null);
            for (int i = 0; i < editBlocks.length; i++) {
                TileKey key = new TileKey().set(
                        editKeys[3 * i], editKeys[3 * i + 1], editKeys[3 * i + 2]);
                edits.getBlocks().put(key, editBlocks[i]);
            }
        }
        initialize();
    }
}
