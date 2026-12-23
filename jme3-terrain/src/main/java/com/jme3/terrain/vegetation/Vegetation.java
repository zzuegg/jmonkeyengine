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

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.material.MatParamOverride;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.geomipmap.TerrainGrid;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.util.SafeArrayList;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Covers a terrain with grass, plants, rocks and forests. Only the surroundings of the camera are
 * kept in memory. Plants are placed in the background, according to the rules of each
 * {@link VegetationType}, and always at the same spots for the same seed.
 *
 * <pre>
 * Vegetation vegetation = new Vegetation("Vegetation", assetManager, terrain);
 * vegetation.addType(grass);
 * vegetation.addType(pine);
 * vegetation.setCamera(cam);
 * rootNode.attachChild(vegetation);
 * </pre>
 *
 * <p>Plants are drawn with instancing, in cells that are culled one by one. They are lit like
 * PBRLighting, move in the wind, and fade from one level of detail to the next. This needs OpenGL
 * 3.2 or OpenGL ES 3.
 *
 * <p>The plants stand in world space, whatever the transform of this node. They don't take part in
 * collisions.
 */
public class Vegetation extends Node {

    private static final Logger logger = Logger.getLogger(Vegetation.class.getName());
    private static final int NUM_THREADS = Math.max(1,
            Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    /** The number of cells that wait for a thread or are being placed. */
    private static final int MAX_LOADS = 4 * NUM_THREADS;
    /** All periods in the shader fit into this time, in seconds. */
    private static final float WIND_PERIOD = 1000f * FastMath.PI;

    private static Executor defaultExecutor;

    // settings
    private AssetManager assetManager;
    private Terrain terrain;
    private VegetationGround customGround;
    private List<VegetationType> types = new ArrayList<>();
    private long seed = 1;
    private Vector2f windDirection = new Vector2f(1f, 0f);
    private float windStrength = 1f;
    private float gustSize = 25f;
    private float gustSpeed = 8f;
    private float fadeTime = 1f;
    private Camera camera;
    private Executor executor;

    // state
    private VegetationGround ground;
    private Vector3f terrainTranslation = new Vector3f();
    private Vector3f terrainScale = new Vector3f();
    private List<List<VegetationLayer>> layers;
    private Queue<VegetationRequest> results = new ConcurrentLinkedQueue<>();
    private List<VegetationRequest> requests = new ArrayList<>();
    private int numLoading;
    private boolean settling = true;
    private boolean complete;
    private Vector3f lastCenter = new Vector3f();
    private float windTime;
    private float gustX;
    private float gustZ;

    // shader parameters
    private Vector4f cameraParam;
    private Vector4f windParam;
    private Vector4f gustParam;
    private Vector4f previousWindParam;
    private Vector4f previousGustParam;
    /** The wind and the gusts when each view port was last rendered. */
    private Map<ViewPort, Vector4f[]> renderedWind;

    /**
     * For serialization only. Do not use.
     */
    protected Vegetation() {
    }

    /**
     * Creates vegetation for a terrain.
     *
     * @param name the name of the node
     * @param assetManager for loading the material definition
     * @param terrain the terrain to grow on (alias created), such as a {@link StreamingTerrain} or
     *     a {@link com.jme3.terrain.geomipmap.TerrainQuad}. It must not be rotated. After its
     *     heights change, call {@link #refresh(float, float, float, float)}. A
     *     {@link TerrainGrid} isn't supported, because its heights move with the camera: use a
     *     StreamingTerrain.
     */
    public Vegetation(String name, AssetManager assetManager, Terrain terrain) {
        super(name);
        if (terrain instanceof TerrainGrid) {
            throw new IllegalArgumentException(
                    "TerrainGrid isn't supported. Use a StreamingTerrain for large terrain.");
        }
        this.assetManager = assetManager;
        this.terrain = terrain;
        initialize();
    }

    /**
     * Creates vegetation for any kind of ground.
     *
     * @param name the name of the node
     * @param assetManager for loading the material definition
     * @param ground the ground to grow on (alias created)
     */
    public Vegetation(String name, AssetManager assetManager, VegetationGround ground) {
        super(name);
        this.assetManager = assetManager;
        this.customGround = ground;
        initialize();
    }

    private void initialize() {
        cameraParam = new Vector4f();
        windParam = new Vector4f();
        gustParam = new Vector4f();
        previousWindParam = new Vector4f();
        previousGustParam = new Vector4f();
        renderedWind = new WeakHashMap<>();
        setOverride("VegetationCamera", cameraParam);
        setOverride("VegetationWind", windParam);
        setOverride("VegetationGust", gustParam);
        setOverride("VegetationPreviousWind", previousWindParam);
        setOverride("VegetationPreviousGust", previousGustParam);
    }

    /**
     * Adds a parameter for the shaders, in place of the one that came with a clone or a file.
     */
    private void setOverride(String name, Vector4f value) {
        for (MatParamOverride override : getLocalMatParamOverrides().getArray()) {
            if (override.getName().equals(name)) {
                removeMatParamOverride(override);
            }
        }
        addMatParamOverride(new MatParamOverride(VarType.Vector4, name, value));
    }

    /**
     * Adds a kind of plant.
     *
     * @param type the type (alias created)
     */
    public void addType(VegetationType type) {
        if (type.getNumModels() == 0 && type.getImpostor() == null) {
            throw new IllegalArgumentException(
                    "The vegetation type " + type.getName() + " has no model.");
        }
        types.add(type);
        refresh();
    }

    /**
     * Returns the kinds of plants. After changing one of them, call {@link #refresh()}.
     *
     * @return a new list of the pre-existing instances
     */
    public List<VegetationType> getTypes() {
        return new ArrayList<>(types);
    }

    /**
     * Replaces all kinds of plants. Unlike {@link #addType(VegetationType)}, this also takes types
     * without a model, such as those whose file was missing. They show nothing.
     *
     * @param types the new types (aliases created)
     */
    public void setTypes(List<VegetationType> types) {
        this.types = new ArrayList<>(types);
        refresh();
    }

    /**
     * Returns the terrain on which the plants grow.
     *
     * @return the pre-existing instance, or null for another kind of ground
     */
    public Terrain getTerrain() {
        return terrain;
    }

    /**
     * Removes a kind of plant.
     *
     * @param type the type to remove
     */
    public void removeType(VegetationType type) {
        types.remove(type);
        refresh();
    }

    /**
     * Sets the camera that plants are placed around. Other cameras, such as those of shadows and
     * reflections, show the same plants. The camera isn't saved with the vegetation, so it must be
     * set again after loading.
     *
     * @param camera the camera to follow (alias created), or null to stop
     */
    public void setCamera(Camera camera) {
        this.camera = camera;
    }

    /**
     * Sets the seed of all random numbers.
     *
     * @param seed the seed (default=1)
     */
    public void setSeed(long seed) {
        this.seed = seed;
        refresh();
    }

    /**
     * Returns the seed of all random numbers.
     *
     * @return the seed
     */
    public long getSeed() {
        return seed;
    }

    /**
     * Sets the wind.
     *
     * @param directionX the X component of the direction in which it blows
     * @param directionZ the Z component of the direction in which it blows
     * @param strength 0 for calm air, 1 for a breeze (default) or 3 for a storm
     */
    public void setWind(float directionX, float directionZ, float strength) {
        windDirection.set(directionX, directionZ);
        if (windDirection.lengthSquared() == 0f) {
            windDirection.set(1f, 0f);
        }
        windDirection.normalizeLocal();
        this.windStrength = strength;
    }

    /**
     * Sets the gusts, which pass over the plants as waves.
     *
     * @param size the typical size of a gust, in world units (&gt;0, default=25)
     * @param speed the speed at which gusts move, in world units per second (default=8)
     */
    public void setGusts(float size, float speed) {
        this.gustSize = size;
        this.gustSpeed = speed;
    }

    /**
     * Sets how long plants take to appear when they were placed too late, for instance because the
     * camera moves very fast.
     *
     * @param seconds the time in seconds, or 0 to show them at once (default=1)
     */
    public void setFadeTime(float seconds) {
        this.fadeTime = seconds;
    }

    /**
     * Sets what places the plants. By default, all vegetation shares a small pool of threads. The
     * executor isn't saved with the vegetation.
     *
     * @param executor the executor to use (alias created), or null for the default
     */
    public void setExecutor(Executor executor) {
        this.executor = executor;
    }

    /**
     * Returns whether all plants around the camera are shown, for instance to decide when to hide a
     * loading screen.
     *
     * @return true if nothing is waiting to be placed
     */
    public boolean isFullyLoaded() {
        return complete;
    }

    /**
     * Places all plants again. Call this after a type or a mask was changed.
     */
    public void refresh() {
        if (layers != null) {
            for (List<VegetationLayer> typeLayers : layers) {
                for (VegetationLayer layer : typeLayers) {
                    layer.clear();
                    detachChild(layer.node);
                }
            }
        }
        layers = null;
        ground = null;
        settling = true;
        complete = false;
        // Whatever is still being placed is thrown away.
        results = new ConcurrentLinkedQueue<>();
        numLoading = 0;
    }

    /**
     * Places the plants in a rectangle again, after the ground was changed there. Until this is
     * done, the old ones stay visible.
     *
     * @param minX the least X coordinate in world space
     * @param minZ the least Z coordinate in world space
     * @param maxX the greatest X coordinate in world space
     * @param maxZ the greatest Z coordinate in world space
     */
    public void refresh(float minX, float minZ, float maxX, float maxZ) {
        if (layers == null) {
            return;
        }
        if (hasTerrainMoved()) {
            refresh();
            return;
        }
        ground = createGround();
        // The slope depends on the neighborhood.
        float border = 2f * ground.getSampleDistance();
        for (List<VegetationLayer> typeLayers : layers) {
            for (VegetationLayer layer : typeLayers) {
                layer.invalidate(minX - border, minZ - border, maxX + border, maxZ + border);
            }
        }
        complete = false;
    }

    /**
     * Returns whether the terrain has moved since the plants were placed.
     */
    private boolean hasTerrainMoved() {
        if (customGround != null) {
            return false;
        }
        Spatial spatial = (Spatial) terrain;
        return !spatial.getWorldTranslation().equals(terrainTranslation)
                || !spatial.getWorldScale().equals(terrainScale);
    }

    private VegetationGround createGround() {
        for (VegetationType type : types) {
            type.prepareMasks();
        }
        if (customGround != null) {
            return customGround;
        }
        Spatial spatial = (Spatial) terrain;
        terrainTranslation.set(spatial.getWorldTranslation());
        terrainScale.set(spatial.getWorldScale());
        if (terrain instanceof StreamingTerrain) {
            return new StreamingTerrainGround((StreamingTerrain) terrain);
        }
        return new HeightMapGround(terrain.getHeightMap(), terrainTranslation, terrainScale);
    }

    private static synchronized Executor getDefaultExecutor() {
        if (defaultExecutor == null) {
            ThreadPoolExecutor pool = new ThreadPoolExecutor(NUM_THREADS, NUM_THREADS, 5,
                    TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
                        Thread thread = new Thread(task, "jME3 Vegetation");
                        thread.setDaemon(true);
                        thread.setPriority(Thread.MIN_PRIORITY);
                        return thread;
                    });
            pool.allowCoreThreadTimeOut(true);
            defaultExecutor = pool;
        }
        return defaultExecutor;
    }

    private void createLayers() {
        ground = createGround();
        layers = new ArrayList<>();
        for (VegetationType original : types) {
            // Background threads read it, so it must not change.
            VegetationType type = original.clone();
            List<VegetationLayer> typeLayers = new ArrayList<>();
            // Added first, so that refreshing also removes what is there when a later model can't be used.
            layers.add(typeLayers);
            VegetationLayer previous = null;
            PlantModel previousModel = null;
            float plantHeight = 0f;
            int numModels = type.getNumModels();
            boolean hasImpostor = type.getImpostor() != null && (numModels == 0
                    || type.getImpostorDistance() > type.getDistance(numModels - 1));
            for (int i = 0; i < numModels + (hasImpostor ? 1 : 0); i++) {
                boolean impostor = i == numModels;
                PlantModel model = impostor
                        ? PlantModel.createImpostor(assetManager, type.getImpostor(), previousModel)
                        : PlantModel.create(assetManager, type.getModel(i), type.getMeshLod(i));
                if (i == 0) {
                    plantHeight = model.bounds.getCenter().y + model.bounds.getYExtent();
                }
                previousModel = model;
                boolean last = i == numModels - (hasImpostor ? 0 : 1);
                previous = new VegetationLayer(type, model,
                        impostor ? type.getImpostorDistance() : type.getDistance(i),
                        previous, last, plantHeight);
                typeLayers.add(previous);
                attachChild(previous.node);
            }
        }
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        if (camera != null) {
            update(tpf);
        }
    }

    private void update(float tpf) {
        Vector3f center = camera.getLocation();
        prepare(center);
        VegetationRequest result;
        while ((result = results.poll()) != null) {
            numLoading--;
            finish(result);
        }

        findMissingCells(center);
        requests.sort((a, b) -> Float.compare(a.urgency, b.urgency));
        Executor currentExecutor = executor != null ? executor : getDefaultExecutor();
        for (int i = 0; i < requests.size() && numLoading < MAX_LOADS; i++) {
            VegetationRequest request = requests.get(i);
            request.layer.startLoading(request.x, request.z);
            numLoading++;
            VegetationGround currentGround = ground;
            Queue<VegetationRequest> currentResults = results;
            long currentSeed = seed;
            try {
                currentExecutor.execute(() -> {
                    request.run(currentGround, currentSeed);
                    currentResults.add(request);
                });
            } catch (RejectedExecutionException exception) {
                // The executor is full, so ask again in the next frame.
                numLoading--;
                request.layer.cancelLoading(request.x, request.z);
                break;
            }
        }

        updateWind(tpf);
        showPlants(center, tpf);
    }

    private void prepare(Vector3f center) {
        if (layers != null && hasTerrainMoved()) {
            refresh();
        }
        if (layers == null) {
            createLayers();
            lastCenter.set(center);
        }
        // After a jump, there is nothing to fade from.
        for (List<VegetationLayer> typeLayers : layers) {
            for (VegetationLayer layer : typeLayers) {
                if (center.distance(lastCenter) > 0.5f * layer.fullRadius + layer.cellSize) {
                    settling = true;
                }
            }
        }
        lastCenter.set(center);
    }

    private void findMissingCells(Vector3f center) {
        requests.clear();
        for (List<VegetationLayer> typeLayers : layers) {
            for (VegetationLayer layer : typeLayers) {
                layer.findMissingCells(center, requests);
            }
        }
    }

    private void finish(VegetationRequest request) {
        if (request.error != null) {
            logger.log(Level.WARNING, "Could not place " + request.layer.type.getName()
                    + " in cell (" + request.x + ", " + request.z + ")", request.error);
        }
        request.layer.finishLoading(request.x, request.z, request.placement);
    }

    private void showPlants(Vector3f center, float tpf) {
        cameraParam.set(center.x, center.y, center.z, 0f);
        float maxGrowth = settling || fadeTime <= 0f ? 1f : tpf / fadeTime;
        boolean allComplete = true;
        for (List<VegetationLayer> typeLayers : layers) {
            float greatestRadius = 0f;
            for (VegetationLayer layer : typeLayers) {
                allComplete &= layer.updateRadius(maxGrowth);
                greatestRadius = Math.max(greatestRadius, layer.getRadius());
            }
            for (VegetationLayer layer : typeLayers) {
                layer.updateVisibility(center, greatestRadius);
            }
        }
        complete = allComplete && requests.isEmpty() && numLoading == 0;
        if (allComplete) {
            settling = false;
        }
    }

    private void updateWind(float tpf) {
        windTime = (windTime + tpf) % WIND_PERIOD;
        gustX += tpf * gustSpeed * windDirection.x;
        gustZ += tpf * gustSpeed * windDirection.y;
        windParam.set(windDirection.x, windDirection.y, windStrength, windTime);
        gustParam.set(gustX, gustZ, 1f / gustSize, 0f);
    }

    @Override
    public void runControlRender(RenderManager rm, ViewPort vp) {
        super.runControlRender(rm, vp);
        // Each view port has a previous picture of its own, which can be older than the last update.
        Vector4f[] rendered = renderedWind.computeIfAbsent(vp,
                key -> new Vector4f[]{windParam.clone(), gustParam.clone()});
        previousWindParam.set(rendered[0]);
        previousGustParam.set(rendered[1]);
        rendered[0].set(windParam);
        rendered[1].set(gustParam);
    }

    /**
     * Places all plants around the camera before it returns, for instance while a loading screen
     * is shown. Uses all processors.
     */
    public void loadNow() {
        if (camera == null) {
            throw new IllegalStateException("The vegetation has no camera.");
        }
        Vector3f center = camera.getLocation();
        prepare(center);
        // Don't wait for the background threads.
        results = new ConcurrentLinkedQueue<>();
        numLoading = 0;
        for (List<VegetationLayer> typeLayers : layers) {
            for (VegetationLayer layer : typeLayers) {
                layer.cancelLoading();
            }
        }
        findMissingCells(center);
        List<VegetationRequest> batch = new ArrayList<>(requests);
        for (VegetationRequest request : batch) {
            request.layer.startLoading(request.x, request.z);
        }
        VegetationGround currentGround = ground;
        long currentSeed = seed;
        batch.parallelStream().forEach(request -> request.run(currentGround, currentSeed));
        for (VegetationRequest request : batch) {
            finish(request);
        }
        settling = true;
        findMissingCells(center);
        updateWind(0f);
        showPlants(center, 0f);
    }

    // ---- cloning and saving ----

    /**
     * Returns the children without the plants, which are created on demand.
     */
    private SafeArrayList<Spatial> getOtherChildren() {
        SafeArrayList<Spatial> result = new SafeArrayList<>(Spatial.class, children);
        if (layers != null) {
            for (List<VegetationLayer> typeLayers : layers) {
                for (VegetationLayer layer : typeLayers) {
                    result.remove(layer.node);
                }
            }
        }
        return result;
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        children = getOtherChildren();
        super.cloneFields(cloner, original);

        terrain = cloneTerrain(cloner, terrain);
        List<VegetationType> originalTypes = types;
        types = new ArrayList<>();
        for (VegetationType type : originalTypes) {
            VegetationType copy = type.clone();
            copy.replaceTerrains(maskTerrain -> cloneTerrain(cloner, maskTerrain));
            types.add(copy);
        }
        windDirection = windDirection.clone();
        terrainTranslation = new Vector3f();
        terrainScale = new Vector3f();
        lastCenter = new Vector3f();
        requests = new ArrayList<>();
        layers = null;
        refresh();
        initialize();
    }

    /**
     * Returns the copy of the terrain if it is cloned as well, or else the terrain itself.
     */
    private static <T extends Terrain> T cloneTerrain(Cloner cloner, T terrain) {
        for (Spatial spatial = (Spatial) terrain; spatial != null; spatial = spatial.getParent()) {
            if (cloner.isCloned(spatial)) {
                // The parent of everything that is cloned counts as cloned too, but as null.
                return cloner.clone(spatial) != null ? cloner.clone(terrain) : terrain;
            }
        }
        return terrain;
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
        capsule.write((Savable) terrain, "terrain", null);
        if (customGround != null) {
            if (!(customGround instanceof Savable)) {
                throw new IOException("The vegetation can't be saved, because its ground doesn't"
                        + " implement Savable: " + customGround.getClass().getName());
            }
            capsule.write((Savable) customGround, "ground", null);
        }
        capsule.writeSavableArrayList(new ArrayList<>(types), "types", null);
        capsule.write(seed, "seed", 1L);
        capsule.write(windDirection, "windDirection", null);
        capsule.write(windStrength, "windStrength", 1f);
        capsule.write(gustSize, "gustSize", 25f);
        capsule.write(gustSpeed, "gustSpeed", 8f);
        capsule.write(fadeTime, "fadeTime", 1f);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        assetManager = im.getAssetManager();
        InputCapsule capsule = im.getCapsule(this);
        terrain = (Terrain) capsule.readSavable("terrain", null);
        customGround = (VegetationGround) capsule.readSavable("ground", null);
        types = capsule.readSavableArrayList("types", new ArrayList<VegetationType>());
        seed = capsule.readLong("seed", 1L);
        windDirection = (Vector2f) capsule.readSavable("windDirection", windDirection);
        windStrength = capsule.readFloat("windStrength", 1f);
        gustSize = capsule.readFloat("gustSize", 25f);
        gustSpeed = capsule.readFloat("gustSpeed", 8f);
        fadeTime = capsule.readFloat("fadeTime", 1f);
        initialize();
    }
}
