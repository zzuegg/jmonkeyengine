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
import com.jme3.bounding.BoundingBox;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.terrain.collision.BaseAWTTest;
import com.jme3.terrain.geomipmap.TerrainGrid;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.ImageWeightSource;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests where the vegetation places its plants and when it shows them, without a GPU.
 */
public class VegetationTest extends BaseAWTTest {

    private static final int SEED = 5;

    /**
     * A plane that rises along the X axis and ends at x = 200.
     */
    private static class Slope implements VegetationGround, VegetationGround.Reader {

        private final float steepness;

        Slope(float steepness) {
            this.steepness = steepness;
        }

        @Override
        public float getSampleDistance() {
            return 1f;
        }

        @Override
        public Reader createReader() {
            return this;
        }

        @Override
        public float getHeight(double x, double z) {
            return x > 200 ? Float.NaN : (float) x * steepness;
        }
    }

    private static VegetationType createType(float density) {
        VegetationType type = new VegetationType("plants");
        type.setDensity(density);
        return type;
    }

    private Geometry createBox(String name, float height) {
        Geometry box = new Geometry(name, new Box(0.5f, height / 2f, 0.5f));
        box.move(0f, height / 2f, 0f);
        box.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md"));
        return box;
    }

    private static Placement place(VegetationType type, VegetationGround ground, long start,
            int count) throws IOException {
        return Placement.create(type, SEED, ground, start, start, count);
    }

    private static List<String> getPlants(Placement placement) {
        List<String> result = new ArrayList<>();
        float[] values = new float[Placement.INSTANCE_SIZE];
        for (int i = 0; i < placement.ranks.length; i++) {
            for (int j = 0; j < values.length; j++) {
                values[j] = placement.instances.get(i * values.length + j);
            }
            result.add(Arrays.toString(values));
        }
        return result;
    }

    private static Vector3f getPosition(Placement placement, int index) {
        int start = index * Placement.INSTANCE_SIZE + 12;
        return new Vector3f(placement.instances.get(start), placement.instances.get(start + 1),
                placement.instances.get(start + 2));
    }

    // ---- placement ----

    /**
     * Verifies that plants don't depend on how the ground is divided into cells, since every
     * level of detail uses cells of another size.
     */
    @Test
    public void testSamePlantsForAllCellSizes() throws IOException {
        VegetationType type = createType(0.5f);
        type.setPatches(20f, 0.5f);
        VegetationGround ground = new Slope(0.3f);
        List<String> expected = getPlants(place(type, ground, -32, 64));
        Assertions.assertTrue(expected.size() > 1000 && expected.size() < 64 * 64);

        List<String> parts = new ArrayList<>();
        for (int z = -32; z < 32; z += 16) {
            for (int x = -32; x < 32; x += 16) {
                parts.addAll(getPlants(Placement.create(type, SEED, ground, x, z, 16)));
            }
        }
        Collections.sort(expected);
        Collections.sort(parts);
        Assertions.assertEquals(expected, parts);
    }

    @Test
    public void testSeedAndNameChangePlants() throws IOException {
        VegetationGround ground = new Slope(0f);
        VegetationType type = createType(1f);
        List<String> plants = getPlants(place(type, ground, 0, 8));
        Assertions.assertEquals(plants, getPlants(place(type.clone(), ground, 0, 8)));
        Assertions.assertNotEquals(plants,
                getPlants(Placement.create(type, SEED + 1, ground, 0, 0, 8)));
        VegetationType other = new VegetationType("others");
        other.setDensity(1f);
        Assertions.assertNotEquals(plants, getPlants(place(other, ground, 0, 8)));
    }

    /**
     * Verifies that plants stand on the ground with the expected density, sorted by their rank.
     */
    @Test
    public void testPlantsStandOnGround() throws IOException {
        VegetationType type = createType(4f);
        type.setScale(0.5f, 2f);
        type.setSinkDepth(0.1f);
        Placement placement = place(type, new Slope(0.5f), -64, 128);
        Assertions.assertEquals(128 * 128, placement.ranks.length);
        for (int i = 0; i < placement.ranks.length; i++) {
            int start = i * Placement.INSTANCE_SIZE;
            Assertions.assertEquals(placement.ranks[i], placement.instances.get(start + 3));
            if (i > 0) {
                Assertions.assertTrue(placement.ranks[i] >= placement.ranks[i - 1] - 1e-6f);
            }
            float scale = placement.instances.get(start + 15);
            Assertions.assertTrue(scale >= 0.5f && scale <= 2f);
            Vector3f position = getPosition(placement, i);
            Assertions.assertEquals(0.5f * position.x - 0.1f * scale, position.y, 1e-4f);
            Assertions.assertTrue(Math.abs(position.x) <= 32f && Math.abs(position.z) <= 32f);
        }
        // Half of the plants have a rank in the lower half.
        Assertions.assertEquals(0.5f, placement.ranks[64 * 128], 0.02f);
    }

    @Test
    public void testRules() throws IOException {
        VegetationType type = createType(1f);
        type.setHeightRange(10f, 20f, 0f);
        Placement placement = place(type, new Slope(0.5f), -64, 128);
        // The height is within the range for x between 20 and 40.
        Assertions.assertEquals(20 * 128, placement.ranks.length, 200);
        for (int i = 0; i < placement.ranks.length; i++) {
            float height = getPosition(placement, i).y;
            Assertions.assertTrue(height >= 10f && height <= 20f);
        }

        type = createType(1f);
        type.setSlopeRange(0f, 30f * FastMath.DEG_TO_RAD, 0f);
        Assertions.assertEquals(32 * 32, place(type, new Slope(0.55f), 0, 32).ranks.length);
        Assertions.assertEquals(0, place(type, new Slope(0.6f), 0, 32).ranks.length);
        // A fade must not remove plants from flat ground.
        type.setSlopeRange(0f, 30f * FastMath.DEG_TO_RAD, 10f * FastMath.DEG_TO_RAD);
        Assertions.assertEquals(32 * 32, place(type, new Slope(0f), 0, 32).ranks.length);

        // Nothing grows where there is no ground.
        Assertions.assertEquals(0, place(createType(1f), new Slope(0f), 201, 32).ranks.length);

        type = createType(1f);
        type.addMask((x, z) -> x < 16f ? 0.25f : 1f, false);
        type.addMask((x, z) -> z < 16f ? 1f : 0f, true);
        // Rows 0 to 15 are empty, and 1 of 4 plants remains in half of the others.
        Assertions.assertEquals(16 * 16 * 1.25f, place(type, new Slope(0f), 0, 32).ranks.length, 40);
    }

    @Test
    public void testPatchesCoverAsMuchAsAsked() throws IOException {
        VegetationType type = createType(1f);
        for (float coverage : new float[]{0.2f, 0.5f, 0.8f}) {
            type.setPatches(8f, coverage);
            // The area is much larger than the patches, so that they average out.
            int count = Placement.create(type, SEED, new Slope(0f), -300, -300, 450).ranks.length;
            Assertions.assertEquals(coverage, count / (450f * 450f), 0.08f);
        }
    }

    @Test
    public void testTiltedPlantsStandUprightOnSlope() throws IOException {
        VegetationType type = createType(1f);
        type.setAlignment(VegetationType.Alignment.Tilt);
        type.setScale(1f, 1f);
        Placement placement = place(type, new Slope(1f), 0, 4);
        for (int i = 0; i < placement.ranks.length; i++) {
            int start = i * Placement.INSTANCE_SIZE;
            Vector3f[] axes = new Vector3f[3];
            for (int j = 0; j < 3; j++) {
                axes[j] = new Vector3f(placement.instances.get(start + 4 * j),
                        placement.instances.get(start + 4 * j + 1),
                        placement.instances.get(start + 4 * j + 2));
            }
            Assertions.assertEquals(-FastMath.sqrt(0.5f), axes[1].x, 1e-3f);
            Assertions.assertEquals(FastMath.sqrt(0.5f), axes[1].y, 1e-3f);
            Assertions.assertTrue(axes[0].cross(axes[1]).distance(axes[2]) < 1e-3f);
        }
    }

    // ---- ground and masks ----

    @Test
    public void testHeightsOfTerrainQuad() throws IOException {
        int size = 65;
        float[] map = new float[size * size];
        Random random = new Random(1);
        for (int i = 0; i < map.length; i++) {
            map[i] = 10f * random.nextFloat();
        }
        TerrainQuad quad = new TerrainQuad("terrain", 33, size, map);
        quad.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Terrain/Terrain.j3md"));
        quad.setLocalScale(2f, 0.5f, 2f);
        quad.setLocalTranslation(30f, 7f, -20f);
        quad.updateGeometricState();

        VegetationGround.Reader reader = new HeightMapGround(quad.getHeightMap(),
                quad.getWorldTranslation(), quad.getWorldScale()).createReader();
        for (int i = 0; i < 500; i++) {
            float x = 30f + 126f * (random.nextFloat() - 0.5f);
            float z = -20f + 126f * (random.nextFloat() - 0.5f);
            // TerrainQuad leaves out its own position.
            Assertions.assertEquals(
                    quad.getHeight(new Vector2f(x, z)) + 7f, reader.getHeight(x, z), 1e-2f);
        }
        Assertions.assertTrue(Float.isNaN(reader.getHeight(30f + 65f, -20f)));
    }

    private StreamingTerrain createStreamingTerrain(Camera camera) {
        StreamingTerrain terrain = new StreamingTerrain("terrain",
                new NoiseTileSource(32, 3, 1, 200f, 40f), 8);
        terrain.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Terrain/Terrain.j3md"));
        terrain.setCamera(camera);
        terrain.setExecutor(Runnable::run);
        return terrain;
    }

    private static void load(StreamingTerrain terrain) {
        RenderManager renderManager = new RenderManager(new NullRenderer());
        for (int i = 0; i < 1000 && !terrain.isFullyLoaded(); i++) {
            terrain.updateLogicalState(0.1f);
            terrain.updateGeometricState();
            terrain.runControlRender(renderManager, null);
        }
        Assertions.assertTrue(terrain.isFullyLoaded());
    }

    @Test
    public void testHeightsOfStreamingTerrain() throws IOException {
        Camera camera = createCamera();
        StreamingTerrain terrain = createStreamingTerrain(camera);
        terrain.setLocalScale(0.5f, 2f, 0.5f);
        terrain.setLocalTranslation(5f, 3f, 1f);
        load(terrain);
        VegetationGround.Reader reader = new StreamingTerrainGround(terrain).createReader();
        Random random = new Random(1);
        int numCompared = 0;
        for (int i = 0; i < 300; i++) {
            // Farther away, the terrain only knows the heights of coarser tiles.
            float x = 20f * (random.nextFloat() - 0.5f);
            float z = 20f * (random.nextFloat() - 0.5f);
            float expected = terrain.getHeight(new Vector2f(x, z));
            if (!Float.isNaN(expected)) {
                Assertions.assertEquals(expected + 3f, reader.getHeight(x, z), 1e-2f);
                numCompared++;
            }
        }
        Assertions.assertTrue(numCompared > 200, "only " + numCompared);
    }

    @Test
    public void testImageMask() {
        ByteBuffer data = BufferUtils.createByteBuffer(4 * 4);
        // two rows from the bottom up, with different values in red and green
        for (int value : new int[]{0, 255, 255, 0}) {
            data.put((byte) value).put((byte) 51).put((byte) 0).put((byte) 255);
        }
        data.flip();
        Image image = new Image(Image.Format.RGBA8, 2, 2, data, ColorSpace.Linear);
        ImageMask mask = new ImageMask(image, 0, 100f);
        // The bottom of the image is at positive Z, as for the splat maps of TerrainQuad.
        Assertions.assertEquals(0f, mask.getDensity(-25f, 25f), 1e-3f);
        Assertions.assertEquals(1f, mask.getDensity(25f, 25f), 1e-3f);
        Assertions.assertEquals(1f, mask.getDensity(-25f, -25f), 1e-3f);
        Assertions.assertEquals(0.5f, mask.getDensity(0f, 0f), 1e-3f);
        Assertions.assertEquals(0f, mask.getDensity(51f, 0f), 0f);
        mask.setCenter(100f, 0f);
        Assertions.assertEquals(1f, mask.getDensity(125f, 25f), 1e-3f);
        Assertions.assertEquals(0.2f, new ImageMask(image, 1, 100f).getDensity(3f, 9f), 1e-3f);
    }

    // ---- loading ----

    private static Camera createCamera() {
        Camera camera = new Camera(640, 480);
        camera.setFrustumPerspective(60f, 4f / 3f, 1f, 1000f);
        camera.update();
        return camera;
    }

    private Vegetation createVegetation(VegetationGround ground, Camera camera) {
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), ground);
        VegetationType type = createType(0.25f);
        type.addModel(createBox("near", 2f), 40f);
        type.addModel(createBox("far", 2f), 100f);
        type.setShadowMode(ShadowMode.Receive);
        vegetation.addType(type);
        vegetation.setCamera(camera);
        vegetation.setSeed(SEED);
        return vegetation;
    }

    private static List<VegetationGeometry> getShown(Vegetation vegetation, int level) {
        List<VegetationGeometry> result = new ArrayList<>();
        for (Spatial child : ((Node) vegetation.getChild(level)).getChildren()) {
            VegetationGeometry geometry = (VegetationGeometry) child;
            if (geometry.getNumVisibleInstances() > 0) {
                result.add(geometry);
            }
        }
        return result;
    }

    private static int countShown(Vegetation vegetation, int level) {
        int result = 0;
        for (VegetationGeometry geometry : getShown(vegetation, level)) {
            result += geometry.getNumVisibleInstances();
        }
        return result;
    }

    /**
     * Verifies that plants show up from near to far while cells arrive one after the other, that
     * they fade in, and that the plants of the previous place are dropped.
     */
    @Test
    public void testBackgroundLoading() {
        Camera camera = createCamera();
        Vegetation vegetation = createVegetation(new Slope(0f), camera);
        Queue<Runnable> tasks = new ArrayDeque<>();
        vegetation.setExecutor(tasks::add);
        vegetation.updateLogicalState(0.01f);
        Assertions.assertFalse(vegetation.isFullyLoaded());
        Assertions.assertFalse(tasks.isEmpty());
        Assertions.assertEquals(0, countShown(vegetation, 0));

        int previous = 0;
        for (int i = 0; i < 2000 && !vegetation.isFullyLoaded(); i++) {
            if (!tasks.isEmpty()) {
                tasks.remove().run();
            }
            vegetation.updateLogicalState(0.01f);
            int count = countShown(vegetation, 0);
            Assertions.assertTrue(count >= previous);
            previous = count;
        }
        Assertions.assertTrue(vegetation.isFullyLoaded());
        // Every plant within the radius must be there, but only few beyond it.
        Assertions.assertTrue(previous >= 0.25f * FastMath.PI * 40f * 40f);
        Assertions.assertTrue(previous <= 0.25f * 110f * 110f);

        // After a short way, the plants stay until the new ones have arrived.
        camera.setLocation(new Vector3f(-30f, 0f, 0f));
        vegetation.updateLogicalState(0.01f);
        Assertions.assertFalse(vegetation.isFullyLoaded());
        Assertions.assertTrue(countShown(vegetation, 0) > 0);

        camera.setLocation(new Vector3f(-10000f, 0f, 0f));
        vegetation.updateLogicalState(0.01f);
        Assertions.assertEquals(0, countShown(vegetation, 0));
        while (!tasks.isEmpty()) {
            tasks.remove().run();
        }
        vegetation.updateLogicalState(0.01f);
        for (int level = 0; level < 2; level++) {
            for (Spatial child : ((Node) vegetation.getChild(level)).getChildren()) {
                Assertions.assertTrue(child.getWorldBound().getCenter().x < -9000f);
            }
        }
    }

    @Test
    public void testFullExecutor() {
        Vegetation vegetation = createVegetation(new Slope(0f), createCamera());
        vegetation.setFadeTime(0f);
        int[] numTasks = {0};
        vegetation.setExecutor(task -> {
            if (numTasks[0]++ % 3 == 2) {
                throw new RejectedExecutionException();
            }
            task.run();
        });
        for (int i = 0; i < 1000 && !vegetation.isFullyLoaded(); i++) {
            vegetation.updateLogicalState(0.01f);
        }
        Assertions.assertTrue(vegetation.isFullyLoaded());
        Assertions.assertTrue(countShown(vegetation, 0) >= 0.25f * FastMath.PI * 40f * 40f);
    }

    @Test
    public void testLoadNow() {
        Camera camera = createCamera();
        Vegetation vegetation = createVegetation(new Slope(0f), camera);
        Queue<Runnable> tasks = new ArrayDeque<>();
        vegetation.setExecutor(tasks::add);
        vegetation.updateLogicalState(0.01f);
        vegetation.loadNow();
        Assertions.assertTrue(vegetation.isFullyLoaded());
        int count = countShown(vegetation, 1);
        // What was still being placed must not appear twice.
        while (!tasks.isEmpty()) {
            tasks.remove().run();
        }
        vegetation.updateLogicalState(0.01f);
        Assertions.assertTrue(vegetation.isFullyLoaded());
        Assertions.assertEquals(count, countShown(vegetation, 1));
    }

    /**
     * Verifies that refreshing a small area doesn't hide that the whole terrain has moved.
     */
    @Test
    public void testRefreshAfterMove() {
        Camera camera = createCamera();
        TerrainQuad terrain = createQuad();
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        VegetationType type = createType(0.25f);
        type.addModel(createBox("plant", 2f), 25f);
        vegetation.addType(type);
        vegetation.setCamera(camera);
        vegetation.loadNow();

        terrain.setLocalTranslation(0f, 10f, 0f);
        terrain.updateGeometricState();
        vegetation.refresh(0f, 0f, 1f, 1f);
        vegetation.loadNow();
        List<VegetationGeometry> shown = getShown(vegetation, 0);
        Assertions.assertFalse(shown.isEmpty());
        for (VegetationGeometry geometry : shown) {
            Assertions.assertTrue(getTop(geometry) > 10f);
        }
    }

    /**
     * Verifies that a cell which is wider than the cache of tiles loads each tile only once.
     */
    @Test
    public void testWideCellsLoadTilesOnce() throws IOException {
        Map<String, Integer> loads = new HashMap<>();
        NoiseTileSource source = new NoiseTileSource(16, 1, 1, 200f, 40f) {
            @Override
            public boolean loadTile(int level, int x, int z, float[] heights) {
                loads.merge(x + " " + z, 1, Integer::sum);
                return super.loadTile(level, x, z, heights);
            }
        };
        StreamingTerrain terrain = new StreamingTerrain("terrain", source, 8);
        // 64 * 64 plants, 25 units apart, on more than 64 tiles in a row
        place(createType(1f / 625f), new StreamingTerrainGround(terrain), 0, 64);
        Assertions.assertTrue(loads.size() > 64 * 60, "only " + loads.size());
        for (int count : loads.values()) {
            Assertions.assertEquals(1, count);
        }
    }

    /**
     * Verifies that techniques can ask where each instance is, as MotionVectors does.
     */
    @Test
    public void testVisibleInstancesNeverMove() {
        Vegetation vegetation = createVegetation(new Slope(0f), createCamera());
        vegetation.loadNow();
        vegetation.updateGeometricState();
        VegetationGeometry geometry = getShown(vegetation, 0).get(0);
        for (int i = 0; i < geometry.getNumVisibleInstances(); i++) {
            Assertions.assertEquals(Matrix4f.IDENTITY, geometry.getVisibleInstance(i).getWorldMatrix());
        }
        Assertions.assertTrue(geometry.isIgnoreTransform());
    }

    private static float getTop(Geometry geometry) {
        return ((BoundingBox) geometry.getWorldBound()).getMax(null).y;
    }

    /**
     * Verifies that plants follow the edits of a terrain, and that the other cells stay as they are.
     */
    @Test
    public void testRefreshAfterEdit() {
        Camera camera = createCamera();
        StreamingTerrain terrain = createStreamingTerrain(camera);
        load(terrain);
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        VegetationType type = createType(0.25f);
        type.addModel(createBox("plant", 2f), 40f);
        vegetation.addType(type);
        vegetation.setCamera(camera);
        vegetation.loadNow();
        List<VegetationGeometry> before = getShown(vegetation, 0);
        float top = Float.NEGATIVE_INFINITY;
        for (VegetationGeometry geometry : before) {
            top = Math.max(top, getTop(geometry));
        }
        Assertions.assertTrue(top < 90f);

        for (int z = -2; z <= 2; z++) {
            for (int x = -2; x <= 2; x++) {
                terrain.setHeight(new Vector2f(x, z), 100f);
            }
        }
        vegetation.refresh(-2f, -2f, 2f, 2f);
        vegetation.loadNow();
        List<VegetationGeometry> after = getShown(vegetation, 0);
        Assertions.assertEquals(before.size(), after.size());
        after.removeAll(before);
        Assertions.assertTrue(!after.isEmpty() && after.size() <= 4);
        boolean raised = false;
        for (VegetationGeometry geometry : after) {
            raised |= getTop(geometry) > 100f;
        }
        Assertions.assertTrue(raised);
    }

    // ---- models ----

    @Test
    public void testModelConversion() {
        AssetManager assetManager = getAssetManager();
        Node model = new Node("model");
        Material wood = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        wood.setBoolean("UseMaterialColors", true);
        wood.setColor("Diffuse", ColorRGBA.Brown);
        Geometry trunk = createBox("trunk", 4f);
        trunk.setMaterial(wood);
        Geometry branch = createBox("branch", 1f);
        branch.setMaterial(wood);
        branch.setLocalTranslation(3f, 4f, 0f);
        Material leaf = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        leaf.setColor("BaseColor", ColorRGBA.Green);
        leaf.setFloat("AlphaDiscardThreshold", 0.5f);
        leaf.setTexture("BaseColorMap", assetManager.loadTexture("Common/Textures/MissingTexture.png"));
        Geometry leaves = createBox("leaves", 1f);
        leaves.setMaterial(leaf);
        model.attachChild(trunk);
        model.attachChild(branch);
        model.attachChild(leaves);
        model.setLocalScale(2f);

        PlantModel plant = PlantModel.create(assetManager, model, 0);
        Assertions.assertEquals(2, plant.parts.size());
        int numTriangles = 0;
        for (Geometry part : plant.parts) {
            Material material = part.getMaterial();
            Assertions.assertEquals("Common/MatDefs/Vegetation/Vegetation.j3md",
                    material.getMaterialDef().getAssetName());
            boolean isLeaf = PlantModel.isLeaf(material);
            Assertions.assertEquals(isLeaf ? ColorRGBA.Green : ColorRGBA.Brown,
                    material.getParamValue("BaseColor"));
            numTriangles += part.getTriangleCount();
        }
        Assertions.assertEquals(3 * 12, numTriangles);
        // The branch reaches from 5 to 7 along the X axis, once the model is scaled.
        Assertions.assertEquals(7f, plant.bounds.getMax(null).x, 1e-3f);
        // The model of the user stays as it was.
        Assertions.assertSame(wood, trunk.getMaterial());
        Assertions.assertEquals(3, model.getQuantity());
    }

    @Test
    public void testModelWithTextureTransforms() {
        AssetManager assetManager = getAssetManager();
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setTexture("BaseColorMap", assetManager.loadTexture("Common/Textures/MissingTexture.png"));
        material.setBoolean("UseTextureTransforms", true);
        material.setParam("BaseColorMapTransform", VarType.Matrix3,
                new Matrix3f(0.5f, 0f, 0.25f, 0f, -0.5f, 1f, 0f, 0f, 1f));
        material.setFloat("AlphaDiscardThreshold", 0.5f);
        material.setBoolean("IgnoreAlpha", true);
        Geometry box = createBox("trunk", 1f);
        box.setMaterial(material);

        Geometry part = PlantModel.create(assetManager, box, 0).parts.get(0);
        Assertions.assertFalse(PlantModel.isLeaf(part.getMaterial()));
        VertexBuffer before = box.getMesh().getBuffer(VertexBuffer.Type.TexCoord);
        VertexBuffer after = part.getMesh().getBuffer(VertexBuffer.Type.TexCoord);
        for (int i = 0; i < before.getNumElements(); i++) {
            Assertions.assertEquals(0.5f * (Float) before.getElementComponent(i, 0) + 0.25f,
                    (Float) after.getElementComponent(i, 0), 1e-6f);
            Assertions.assertEquals(1f - 0.5f * (Float) before.getElementComponent(i, 1),
                    (Float) after.getElementComponent(i, 1), 1e-6f);
        }
    }

    // ---- copies ----

    private TerrainQuad createQuad() {
        TerrainQuad terrain = new TerrainQuad("terrain", 33, 65, new float[65 * 65]);
        terrain.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Terrain/Terrain.j3md"));
        return terrain;
    }

    private static Object getField(Vegetation vegetation, String name)
            throws ReflectiveOperationException {
        Field field = Vegetation.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(vegetation);
    }

    @Test
    public void testCloneSharesTerrainOutside() throws ReflectiveOperationException {
        TerrainQuad terrain = createQuad();
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        Node group = new Node("group");
        group.attachChild(vegetation);
        Node scene = new Node("scene");
        scene.attachChild(terrain);
        scene.attachChild(group);

        Assertions.assertSame(terrain, getField((Vegetation) vegetation.clone(), "terrain"));
        Vegetation copy = (Vegetation) ((Node) group.clone()).getChild("vegetation");
        Assertions.assertSame(terrain, getField(copy, "terrain"));
        Node sceneCopy = (Node) scene.clone();
        copy = (Vegetation) sceneCopy.getChild("vegetation");
        Assertions.assertNotSame(terrain, getField(copy, "terrain"));
        Assertions.assertSame(sceneCopy.getChild("terrain"), getField(copy, "terrain"));

        terrain.removeFromParent();
        Assertions.assertSame(terrain, getField((Vegetation) vegetation.clone(), "terrain"));
    }

    @Test
    public void testCopiesKeepOverridesOfUser() {
        Vegetation original = new Vegetation("vegetation", getAssetManager(), createQuad());
        original.addMatParamOverride(new MatParamOverride(VarType.Float, "Roughness", 0.3f));
        for (Spatial copy : new Spatial[]{original.clone(),
            BinaryExporter.saveAndLoad(getAssetManager(), original)}) {
            List<String> names = new ArrayList<>();
            for (MatParamOverride override : copy.getLocalMatParamOverrides()) {
                names.add(override.getName());
            }
            Collections.sort(names);
            Assertions.assertEquals(Arrays.asList("Roughness", "VegetationCamera", "VegetationGust",
                    "VegetationPreviousGust", "VegetationPreviousWind", "VegetationWind"), names);
        }
    }

    /**
     * Motion vectors need the wind of the last picture of the same view port.
     */
    @Test
    public void testPreviousWind() {
        Vegetation vegetation = createVegetation(new Slope(0f), createCamera());
        vegetation.setExecutor(Runnable::run);
        ViewPort always = new ViewPort("always", createCamera());
        ViewPort sometimes = new ViewPort("sometimes", createCamera());
        vegetation.updateLogicalState(1f);
        vegetation.runControlRender(null, always);
        Assertions.assertEquals(1f, getWindTime(vegetation, "VegetationPreviousWind"), 0.001f);
        vegetation.runControlRender(null, sometimes);
        vegetation.updateLogicalState(1f);
        vegetation.runControlRender(null, always);
        Assertions.assertEquals(1f, getWindTime(vegetation, "VegetationPreviousWind"), 0.001f);
        vegetation.updateLogicalState(1f);
        vegetation.runControlRender(null, always);
        Assertions.assertEquals(2f, getWindTime(vegetation, "VegetationPreviousWind"), 0.001f);
        vegetation.runControlRender(null, sometimes);
        Assertions.assertEquals(1f, getWindTime(vegetation, "VegetationPreviousWind"), 0.001f);

        // Without a camera, the plants stand still.
        vegetation.setCamera(null);
        vegetation.updateLogicalState(1f);
        vegetation.runControlRender(null, always);
        Assertions.assertEquals(3f, getWindTime(vegetation, "VegetationWind"), 0.001f);
        Assertions.assertEquals(3f, getWindTime(vegetation, "VegetationPreviousWind"), 0.001f);
    }

    private static float getWindTime(Vegetation vegetation, String name) {
        for (MatParamOverride override : vegetation.getLocalMatParamOverrides()) {
            if (override.getName().equals(name)) {
                return ((Vector4f) override.getValue()).w;
            }
        }
        throw new AssertionError(name + " is missing");
    }

    @Test
    public void testTerrainGridIsRejected() {
        TerrainGrid grid = new TerrainGrid();
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new Vegetation("vegetation", getAssetManager(), grid));
    }

    @Test
    public void testImpostorHasFogOfModel() {
        Geometry box = createBox("box", 2f);
        box.getMaterial().setBoolean("UseFog", true);
        box.getMaterial().setColor("FogColor", ColorRGBA.Red);
        PlantModel model = PlantModel.create(getAssetManager(), box, 0);
        Texture2D texture = new Texture2D(4, 4, Image.Format.RGBA8);
        Impostor impostor = new Impostor(texture, texture, 9, new Vector3f(), 1f, 1f);
        Material material = PlantModel.createImpostor(getAssetManager(), impostor, model)
                .parts.get(0).getMaterial();
        Assertions.assertEquals(true, material.getParamValue("UseFog"));
        Assertions.assertEquals(ColorRGBA.Red, material.getParamValue("FogColor"));
    }

    @Test
    public void testCloneAndSave() {
        Camera camera = createCamera();
        TerrainQuad terrain = createQuad();
        Vegetation original = new Vegetation("vegetation", getAssetManager(), terrain);
        VegetationType type = createType(0.25f);
        type.addModel(createBox("near", 2f), 20f);
        type.addModel(createBox("far", 2f), 40f);
        type.setPatches(10f, 0.6f);
        type.setHeightRange(-1f, 1f, 0.1f);
        type.setScale(0.5f, 1.5f);
        original.addType(type);
        original.setSeed(77L);
        original.attachChild(new Node("other child"));
        Node scene = new Node("scene");
        scene.attachChild(terrain);
        scene.attachChild(original);
        original.setCamera(camera);
        scene.updateGeometricState();
        original.loadNow();
        int[] counts = {countShown(original, 1), countShown(original, 2)};
        Assertions.assertTrue(counts[0] > 100 && counts[1] > counts[0]);

        for (Node copy : new Node[]{(Node) scene.clone(),
            BinaryExporter.saveAndLoad(getAssetManager(), scene)}) {
            Vegetation vegetation = (Vegetation) copy.getChild("vegetation");
            // The plants are not part of the copy, but get placed again.
            Assertions.assertEquals(1, vegetation.getQuantity());
            Assertions.assertEquals(77L, vegetation.getSeed());
            vegetation.setCamera(camera);
            copy.updateGeometricState();
            vegetation.loadNow();
            Assertions.assertEquals(counts[0], countShown(vegetation, 1));
            Assertions.assertEquals(counts[1], countShown(vegetation, 2));
        }
        Assertions.assertEquals(counts[0], countShown(original, 1));
    }

    /**
     * Copies must read the layers of the copied terrain, where that one is.
     */
    @Test
    public void testMaskOfClonedTerrain() {
        HeightMapTileSource heights = new HeightMapTileSource(new float[129 * 129], 16);
        StreamingTerrain terrain = new StreamingTerrain("terrain", heights);
        Image map = new Image(Image.Format.RGBA8, 128, 128,
                BufferUtils.createByteBuffer(4 * 128 * 128), ColorSpace.Linear);
        for (int i = 2; i < 4 * 128 * 128; i += 4) {
            map.getData(0).put(i, (byte) 255);
        }
        terrain.setWeightSource(new ImageWeightSource(heights, map));
        VegetationType type = createType(0.5f);
        type.addModel(createBox("rock", 0.2f), 100f);
        type.addMask(new TerrainLayerMask(terrain, 2), false);
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        vegetation.addType(type);
        Node world = new Node("world");
        world.attachChild(terrain);
        world.attachChild(vegetation);

        Node copy = (Node) world.clone();
        copy.setLocalTranslation(5000f, 0f, 0f);
        for (Node node : new Node[]{world, copy}) {
            node.updateGeometricState();
            Vegetation plants = (Vegetation) node.getChild("vegetation");
            Camera camera = new Camera(640, 480);
            camera.setFrustumPerspective(60f, 4f / 3f, 1f, 1000f);
            camera.setLocation(new Vector3f(node.getLocalTranslation()));
            plants.setCamera(camera);
            plants.setExecutor(Runnable::run);
            plants.setFadeTime(0f);
            plants.loadNow();
            plants.updateLogicalState(0.1f);
            Assertions.assertTrue(countShown(plants, 0) > 100);
        }
    }

    @Test
    public void testMaskOfTerrainQuad() {
        TerrainQuad terrain = new TerrainQuad("terrain", 17, 65, new float[65 * 65]);
        terrain.setLocalScale(2f, 1f, 2f);
        terrain.setLocalTranslation(100f, 0f, 0f);
        Material material = new Material(getAssetManager(), "Common/MatDefs/Terrain/PBRTerrain.j3md");
        ByteBuffer data = BufferUtils.createByteBuffer(64 * 64 * 4);
        for (int i = 0; i < 64 * 64; i++) {
            // Green on the side with the greatest Z, blue on the side with the greatest X.
            data.put(4 * i + 1, (byte) (i / 64 < 32 ? 255 : 0));
            data.put(4 * i + 2, (byte) (i % 64 < 32 ? 0 : 255));
        }
        Texture2D white = new Texture2D(new Image(Image.Format.RGBA8, 1, 1,
                BufferUtils.createByteBuffer(4), ColorSpace.Linear));
        material.setTexture("AlbedoMap_0", white);
        material.setTexture("AlbedoMap_1", white);
        terrain.setMaterial(material);
        // Without an alpha map, there is only the first layer.
        Assertions.assertEquals(1f, new TerrainLayerMask(terrain, 0).getDensity(100f, 0f));
        Assertions.assertEquals(0f, new TerrainLayerMask(terrain, 1).getDensity(100f, 0f));
        material.setTexture("AlphaMap",
                new Texture2D(new Image(Image.Format.RGBA8, 64, 64, data, ColorSpace.Linear)));
        TerrainLayerMask mask = new TerrainLayerMask(terrain, 1);
        Assertions.assertEquals(1f, mask.getDensity(100f, 30f));
        Assertions.assertEquals(0f, mask.getDensity(100f, -30f));
        Assertions.assertEquals(0f, mask.getDensity(0f, 30f));
        // The material doesn't show the third layer yet.
        Assertions.assertEquals(0f, new TerrainLayerMask(terrain, 2).getDensity(130f, 0f));
        material.setTexture("AlbedoMap_2", white);
        Assertions.assertEquals(1f, new TerrainLayerMask(terrain, 2).getDensity(130f, 0f));

        VegetationType type = createType(1f);
        type.addModel(createBox("box", 1f), 20f);
        type.addMask(mask, false);
        Node scene = new Node("scene");
        scene.attachChild(terrain);
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        vegetation.addType(type);
        scene.attachChild(vegetation);
        Node saved = BinaryExporter.saveAndLoad(getAssetManager(), scene);
        for (Node copy : List.of(saved, (Node) scene.clone())) {
            VegetationType copied = ((Vegetation) copy.getChild("vegetation")).getTypes().get(0);
            TerrainLayerMask other = (TerrainLayerMask) copied.getMask(0);
            Assertions.assertSame(copy.getChild("terrain"), other.getTerrain());
            Assertions.assertEquals(1, other.getLayer());
            copy.updateGeometricState();
            Assertions.assertEquals(1f, other.getDensity(100f, 30f));
        }
    }

    @Test
    public void testModelWithoutIndex() {
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        mesh.updateCounts();
        Geometry triangle = new Geometry("triangle", mesh);
        triangle.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md"));
        PlantModel model = PlantModel.create(getAssetManager(), triangle, 0);
        IndexBuffer indices = model.parts.get(0).getMesh().getIndexBuffer();
        Assertions.assertEquals(3, indices.size());
        for (int i = 0; i < 3; i++) {
            Assertions.assertEquals(i, indices.get(i));
        }
        Assertions.assertNull(mesh.getBuffer(VertexBuffer.Type.Index));
    }

    /**
     * Refreshing must also remove the models in front of one that can't be used.
     */
    @Test
    public void testBrokenModelLeavesNothing() {
        TerrainQuad terrain = new TerrainQuad("terrain", 17, 65, new float[65 * 65]);
        Geometry good = new Geometry("good", new Box(1f, 1f, 1f));
        good.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md"));
        VegetationType broken = createType(0.1f);
        broken.addModel(good, 50f);
        broken.addModel(new Geometry("bad", new Box(1f, 1f, 1f)), 150f);
        Vegetation vegetation = new Vegetation("vegetation", getAssetManager(), terrain);
        vegetation.addType(broken);
        vegetation.setCamera(new Camera(64, 64));
        Assertions.assertThrows(RuntimeException.class, () -> vegetation.updateLogicalState(0.1f));
        vegetation.refresh();
        Assertions.assertEquals(0, vegetation.getQuantity());

        VegetationType repaired = createType(0.1f);
        repaired.addModel(good, 50f);
        vegetation.setTypes(Arrays.asList(repaired, createTypeWith(good)));
        vegetation.updateLogicalState(0.1f);
        Assertions.assertEquals(2, vegetation.getQuantity());
    }

    private static VegetationType createTypeWith(Geometry model) {
        VegetationType type = new VegetationType("others");
        type.setDensity(0.1f);
        type.addModel(model, 50f);
        return type;
    }
}
