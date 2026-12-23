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
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.NullRenderer;
import com.jme3.terrain.collision.BaseAWTTest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests StreamingTerrain without a GPU.
 */
public class StreamingTerrainTest extends BaseAWTTest {

    private static final int TILE_SIZE = 32;
    private static final int PATCH_SIZE = 8;

    private final RenderManager renderManager = new RenderManager(new NullRenderer());
    private Camera camera;

    @BeforeEach
    public void createCamera() {
        camera = new Camera(640, 480);
        camera.setFrustumPerspective(60f, 4f / 3f, 1f, 10000f);
    }

    private StreamingTerrain createTerrain(TerrainTileSource source) {
        StreamingTerrain terrain = new StreamingTerrain("terrain", source, PATCH_SIZE);
        prepare(terrain);
        return terrain;
    }

    private void prepare(StreamingTerrain terrain) {
        terrain.setMaterial(new Material(getAssetManager(), "Common/MatDefs/Terrain/Terrain.j3md"));
        terrain.setCamera(camera);
        terrain.setExecutor(Runnable::run);
    }

    private static HeightMapTileSource createHeightMapSource() {
        int samples = 257;
        float[] map = new float[samples * samples];
        for (int z = 0; z < samples; z++) {
            for (int x = 0; x < samples; x++) {
                map[z * samples + x] = 20f * FastMath.sin(x * 0.1f) * FastMath.cos(z * 0.07f);
            }
        }
        return new HeightMapTileSource(map, TILE_SIZE);
    }

    private void updateOnce(StreamingTerrain terrain) {
        terrain.updateLogicalState(1f / 60f);
        terrain.updateGeometricState();
        terrain.runControlRender(renderManager, null);
    }

    private void updateUntilLoaded(StreamingTerrain terrain) {
        for (int i = 0; i < 2000; i++) {
            updateOnce(terrain);
            if (terrain.isFullyLoaded()) {
                return;
            }
        }
        Assertions.fail("The terrain was never fully loaded.");
    }

    private static List<PatchGeometry> getPatches(StreamingTerrain terrain) {
        List<PatchGeometry> result = new ArrayList<>();
        for (Spatial patch : ((Node) terrain.getChild("Terrain patches")).getChildren()) {
            result.add((PatchGeometry) patch);
        }
        return result;
    }

    private static TileStreamer getStreamer(StreamingTerrain terrain)
            throws ReflectiveOperationException {
        java.lang.reflect.Field field = StreamingTerrain.class.getDeclaredField("streamer");
        field.setAccessible(true);
        return (TileStreamer) field.get(terrain);
    }

    /**
     * Verifies that the visible patches cover each spot once, and that they meet without gaps.
     */
    private static void assertSeamless(StreamingTerrain terrain, TileStreamer streamer) {
        List<PatchGeometry> patches = getPatches(terrain);
        double area = 0;
        double topArea = 0;
        int topLevel = terrain.getMaxLod();
        for (PatchGeometry patch : patches) {
            double width = streamer.getPatchWidth(patch.level);
            area += width * width;
        }
        double topWidth = streamer.getPatchWidth(topLevel);
        for (Tile tile : streamer.getTiles()) {
            if (tile.key.level == topLevel && tile.state == Tile.State.READY) {
                int count = TILE_SIZE / PATCH_SIZE;
                for (int i = 0; i < count * count; i++) {
                    double x = (tile.key.x * (double) count + i % count) * topWidth;
                    double z = (tile.key.z * (double) count + i / count) * topWidth;
                    if (streamer.getDistance(x, z, (float) topWidth) < streamer.getRadius(topLevel)) {
                        topArea += topWidth * topWidth;
                    }
                }
            }
        }
        Assertions.assertEquals(topArea, area, topArea * 1e-9);

        for (PatchGeometry fine : patches) {
            double width = streamer.getPatchWidth(fine.level);
            double x = fine.patchX * width;
            double z = fine.patchZ * width;
            for (PatchGeometry other : patches) {
                if (other.level <= fine.level) {
                    continue;
                }
                double otherWidth = streamer.getPatchWidth(other.level);
                double otherX = other.patchX * otherWidth;
                double otherZ = other.patchZ * otherWidth;
                double minX = Math.max(x, otherX);
                double maxX = Math.min(x + width, otherX + otherWidth);
                double minZ = Math.max(z, otherZ);
                double maxZ = Math.min(z + width, otherZ + otherWidth);
                if (maxX < minX || maxZ < minZ) {
                    continue;
                }
                // They touch, so they may differ by a single level only. Along the shared edge,
                // the finer one must have become the coarser one, which must not have changed yet.
                Assertions.assertEquals(fine.level + 1, other.level);
                for (int i = 0; i <= PATCH_SIZE; i++) {
                    double pointX = minX + (maxX - minX) * i / PATCH_SIZE;
                    double pointZ = minZ + (maxZ - minZ) * i / PATCH_SIZE;
                    float distance = streamer.getDistance(pointX, pointZ, 0f);
                    Assertions.assertTrue(distance >= streamer.getMorphEnd(fine.level));
                    if (other.level < topLevel) {
                        Assertions.assertTrue(distance <= streamer.getMorphStart(other.level));
                    }
                }
            }
        }
    }

    /**
     * Moves quickly while tiles arrive late and in random order.
     */
    @Test
    public void testSeamlessWhileLoading() throws ReflectiveOperationException {
        Random random = new Random(5);
        List<Runnable> tasks = new ArrayList<>();
        StreamingTerrain terrain
                = createTerrain(new NoiseTileSource(TILE_SIZE, 5, 1, 400f, 50f));
        terrain.setExecutor(tasks::add);

        float[] previous = null;
        int numMixed = 0;
        for (int frame = 0; frame < 600; frame++) {
            float speed = frame < 400 ? 2.5f : 0f;
            camera.setLocation(camera.getLocation().add(speed, 0f, 0.7f * speed));
            updateOnce(terrain);
            while (!tasks.isEmpty() && random.nextInt(3) > 0) {
                tasks.remove(random.nextInt(tasks.size())).run();
            }

            TileStreamer streamer = getStreamer(terrain);
            if (frame % 5 == 0) {
                assertSeamless(terrain, streamer);
            }
            float[] radii = new float[5];
            for (int level = 0; level < 5; level++) {
                radii[level] = streamer.getRadius(level);
                float full = 6f * streamer.getPatchWidth(level);
                if (radii[level] > 0f && radii[level] < 0.9f * full) {
                    numMixed++;
                }
                if (previous != null && frame > 400) {
                    // Detail must blend in gradually.
                    Assertions.assertTrue(radii[level] - previous[level] <= full / 60f + 0.01f);
                }
            }
            previous = radii;
        }
        Assertions.assertTrue(numMixed > 100, "The test never had to wait for tiles.");
    }

    /**
     * With too few tiles, the ones near the camera must replace those farther away.
     */
    @Test
    public void testExecutorThatIsFull() {
        StreamingTerrain terrain
                = createTerrain(new NoiseTileSource(TILE_SIZE, 5, 1, 400f, 50f));
        int[] numTasks = {0};
        terrain.setExecutor(task -> {
            if (++numTasks[0] % 3 != 0) {
                throw new RejectedExecutionException();
            }
            task.run();
        });
        updateUntilLoaded(terrain);
        Assertions.assertFalse(getPatches(terrain).isEmpty());
    }

    @Test
    public void testFewTiles() throws ReflectiveOperationException {
        StreamingTerrain terrain
                = createTerrain(new NoiseTileSource(TILE_SIZE, 5, 1, 400f, 50f));
        terrain.setMaxTiles(60);
        updateUntilLoaded(terrain);
        for (int frame = 0; frame < 600; frame++) {
            camera.setLocation(camera.getLocation().add(2.5f, 0f, 1f));
            updateOnce(terrain);
            if (frame % 5 == 0) {
                assertSeamless(terrain, getStreamer(terrain));
            }
        }
        updateUntilLoaded(terrain);

        TileStreamer streamer = getStreamer(terrain);
        assertSeamless(terrain, streamer);
        Assertions.assertEquals(6f * streamer.getPatchWidth(4), streamer.getRadius(4), 1f);
        Assertions.assertTrue(streamer.getRadius(0) > 0f, "no detail near the camera");
        Assertions.assertTrue(streamer.getRadius(0) < 6f * PATCH_SIZE, "too many tiles");

        // While the camera rests, no tile may be loaded over and over.
        List<Runnable> tasks = new ArrayList<>();
        terrain.setExecutor(task -> {
            tasks.add(task);
            task.run();
        });
        updateUntilLoaded(terrain);
        tasks.clear();
        for (int frame = 0; frame < 20; frame++) {
            updateOnce(terrain);
        }
        Assertions.assertEquals(0, tasks.size());
    }

    @Test
    public void testSmallTextureLimit() throws ReflectiveOperationException {
        StreamingTerrain terrain
                = createTerrain(new NoiseTileSource(TILE_SIZE, 5, 1, 400f, 50f));
        // room for 8 x 8 tiles
        renderManager.getRenderer().getLimits().put(Limits.TextureSize, 8 * (TILE_SIZE + 3) + 1);
        java.util.logging.Logger logger
                = java.util.logging.Logger.getLogger(StreamingTerrain.class.getName());
        logger.setLevel(java.util.logging.Level.OFF);
        try {
            updateUntilLoaded(terrain);
        } finally {
            logger.setLevel(null);
        }
        Assertions.assertEquals(64, getStreamer(terrain).getMaxTiles());
        assertSeamless(terrain, getStreamer(terrain));
    }

    @Test
    public void testUpdateWithoutTime() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        updateUntilLoaded(terrain);
        int numPatches = getPatches(terrain).size();
        for (int i = 0; i < 3; i++) {
            terrain.updateLogicalState(0f);
        }
        Assertions.assertEquals(numPatches, getPatches(terrain).size());
        updateOnce(terrain);
        Assertions.assertEquals(numPatches, getPatches(terrain).size());
    }

    @Test
    public void testRemoveCameraWhileLoading() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        for (int i = 0; i < 2; i++) {
            terrain.updateLogicalState(1f / 60f);
            terrain.updateGeometricState();
        }
        terrain.setCamera(null);
        terrain.setLocalTranslation(1f, 2f, 3f);
        terrain.updateLogicalState(1f / 60f);
        terrain.updateGeometricState();

        terrain.setCamera(camera);
        updateUntilLoaded(terrain);
    }

    @Test
    public void testFarEdge() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        camera.setLocation(new Vector3f(100f, 50f, 100f));
        updateUntilLoaded(terrain);
        for (Vector2f edge : new Vector2f[]{new Vector2f(128f, 90f), new Vector2f(90f, 128f),
            new Vector2f(128f, 128f)}) {
            terrain.setHeight(edge, 12f);
            Assertions.assertEquals(12f, terrain.getHeight(edge), 1e-3f);
            Assertions.assertEquals(12f, terrain.getHeightmapHeight(edge), 1e-3f);
            Assertions.assertNotNull(terrain.getNormal(edge));
        }
        Assertions.assertTrue(Float.isNaN(terrain.getHeight(new Vector2f(128.1f, 90f))));
    }

    @Test
    public void testHeights() {
        HeightMapTileSource source = createHeightMapSource();
        float[] heights = new float[(TILE_SIZE + 3) * (TILE_SIZE + 3)];
        source.loadTile(0, 0, -1, heights);
        StreamingTerrain terrain = createTerrain(source);
        Assertions.assertTrue(Float.isNaN(terrain.getHeight(new Vector2f(0f, 0f))));
        terrain.setLocalTranslation(100f, 7f, 0f);
        terrain.setLocalScale(2f, 3f, 2f);
        camera.setLocation(new Vector3f(100f, 50f, 0f));
        updateUntilLoaded(terrain);

        // the sample at (5, -3), and the middle between it and the next one
        float left = heights[(29 + 1) * (TILE_SIZE + 3) + 6];
        float right = heights[(29 + 1) * (TILE_SIZE + 3) + 7];
        Assertions.assertEquals(3f * left, terrain.getHeight(new Vector2f(110f, -6f)), 1e-3f);
        Assertions.assertEquals(
                1.5f * (left + right), terrain.getHeight(new Vector2f(111f, -6f)), 1e-3f);
        Assertions.assertEquals(
                left, terrain.getHeightmapHeight(new Vector2f(110.4f, -6.3f)), 1e-3f);
        Assertions.assertTrue(Float.isNaN(terrain.getHeight(new Vector2f(5000f, 0f))));

        Vector3f normal = terrain.getNormal(new Vector2f(110f, -6f));
        float slope = 3f * (right - heights[(29 + 1) * (TILE_SIZE + 3) + 5]) / 4f;
        Assertions.assertEquals(-slope, normal.x / normal.y, 1e-3f);
        Assertions.assertEquals(1f, normal.length(), 1e-5f);
    }

    @Test
    public void testBoundsContainHeights() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        camera.setLocation(new Vector3f(30f, 50f, -20f));
        updateUntilLoaded(terrain);

        // 256 cells plus nothing else, since no upload is pending
        BoundingBox bound = (BoundingBox) terrain.getWorldBound();
        Assertions.assertEquals(128f, bound.getXExtent(), 1e-3f);
        Assertions.assertEquals(128f, bound.getZExtent(), 1e-3f);
        for (int i = -120; i < 120; i += 7) {
            float height = terrain.getHeight(new Vector2f(i, -i));
            Assertions.assertTrue(bound.contains(new Vector3f(i, height, -i)));
        }
    }

    /**
     * New tiles can only reach the GPU while the terrain is being rendered.
     */
    @Test
    public void testLoadsWhileOutOfView() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        Node root = new Node("root");
        root.attachChild(terrain);
        camera.setLocation(new Vector3f(0f, 500f, 0f));
        camera.lookAtDirection(Vector3f.UNIT_Y, Vector3f.UNIT_Z);
        camera.update();
        for (int i = 0; i < 500; i++) {
            root.updateLogicalState(1f / 60f);
            root.updateGeometricState();
            camera.setPlaneState(0);
            if (root.checkCulling(camera)) {
                camera.setPlaneState(0);
                if (terrain.checkCulling(camera)) {
                    terrain.runControlRender(renderManager, null);
                }
            }
        }
        Assertions.assertTrue(terrain.isFullyLoaded());
        camera.setPlaneState(0);
        Assertions.assertFalse(root.checkCulling(camera), "The terrain isn't in view.");
    }

    @Test
    public void testEditing() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        camera.setLocation(new Vector3f(0f, 50f, 0f));
        updateUntilLoaded(terrain);

        // on the corner of four tiles
        Vector2f corner = new Vector2f(32f, 32f);
        terrain.setHeight(corner, 60f);
        Assertions.assertEquals(60f, terrain.getHeight(corner), 1e-3f);
        terrain.adjustHeight(corner, -10f);
        Assertions.assertEquals(50f, terrain.getHeight(corner), 1e-3f);
        for (Vector2f near : new Vector2f[]{new Vector2f(31.99f, 31.98f), new Vector2f(32.01f, 31.98f),
            new Vector2f(31.99f, 32.02f), new Vector2f(32.01f, 32.02f)}) {
            Assertions.assertEquals(50f, terrain.getHeight(near), 2f);
        }
        updateOnce(terrain);
        Assertions.assertTrue(((BoundingBox) terrain.getWorldBound()).getMax(null).y >= 50f);

        // far from the camera, where no tile of level 0 is in memory
        Vector2f far = new Vector2f(-101f, 99f);
        terrain.setHeight(far, 33f);

        StreamingTerrain copy = BinaryExporter.saveAndLoad(getAssetManager(), terrain);
        prepare(copy);
        StreamingTerrain clone = (StreamingTerrain) terrain.clone();
        prepare(clone);
        terrain.adjustHeight(corner, 5f);
        for (StreamingTerrain other : new StreamingTerrain[]{copy, clone}) {
            camera.setLocation(new Vector3f(0f, 50f, 0f));
            updateUntilLoaded(other);
            Assertions.assertEquals(50f, other.getHeight(corner), 1e-3f);
            camera.setLocation(new Vector3f(-100f, 50f, 100f));
            updateUntilLoaded(other);
            Assertions.assertEquals(33f, other.getHeight(far), 1e-3f);
        }
    }

    /**
     * Where the source has no detail, the next coarser level must be used.
     */
    @Test
    public void testMissingTiles() {
        HeightMapTileSource complete = createHeightMapSource();
        TerrainTileSource source = new HeightMapTileSource(
                new float[129 * 129], TILE_SIZE) {
            @Override
            public boolean loadTile(int level, int x, int z, float[] heights) {
                return level > 0 && complete.loadTile(level, x, z, heights);
            }
        };
        StreamingTerrain terrain = createTerrain(source);
        Vector2f edited = new Vector2f(3f, 5f);
        terrain.setHeight(edited, 44f);
        camera.setLocation(new Vector3f(0f, 50f, 0f));
        updateUntilLoaded(terrain);

        float[] coarse = new float[(TILE_SIZE + 3) * (TILE_SIZE + 3)];
        complete.loadTile(1, 0, 0, coarse);
        float left = coarse[(5 + 1) * (TILE_SIZE + 3) + 7 + 1];
        float right = coarse[(5 + 1) * (TILE_SIZE + 3) + 8 + 1];
        Assertions.assertEquals(left, terrain.getHeight(new Vector2f(14f, 10f)), 1e-3f);
        Assertions.assertEquals(
                (left + right) / 2f, terrain.getHeight(new Vector2f(15f, 10f)), 1e-3f);
        Assertions.assertEquals(44f, terrain.getHeight(edited), 1e-3f);
    }

    @Test
    public void testFailingSource() {
        TerrainTileSource source = new NoiseTileSource(TILE_SIZE, 3, 1, 100f, 10f) {
            @Override
            public boolean loadTile(int level, int x, int z, float[] heights) {
                throw new IllegalStateException("expected by the test");
            }
        };
        StreamingTerrain terrain = createTerrain(source);
        java.util.logging.Logger logger
                = java.util.logging.Logger.getLogger(TileStreamer.class.getName());
        logger.setLevel(java.util.logging.Level.OFF);
        try {
            updateUntilLoaded(terrain);
        } finally {
            logger.setLevel(null);
        }
        Assertions.assertEquals(0f, terrain.getHeight(new Vector2f(3f, 3f)), 0f);
    }

    @Test
    public void testPicking() {
        StreamingTerrain terrain = createTerrain(createHeightMapSource());
        terrain.setLocalTranslation(3f, -4f, 5f);
        terrain.setLocalScale(1.5f, 2f, 1.5f);
        camera.setLocation(new Vector3f(0f, 60f, 0f));
        updateUntilLoaded(terrain);

        Random random = new Random(3);
        for (int i = 0; i < 200; i++) {
            // short enough to stay where the finest level is shown, which getHeight() uses
            Vector3f origin = new Vector3f(random.nextFloat() * 40f - 20f, 60f,
                    random.nextFloat() * 40f - 20f);
            Vector3f direction = new Vector3f(random.nextFloat() - 0.5f,
                    i % 2 == 0 ? -2f : -3f, random.nextFloat() - 0.5f).normalizeLocal();
            if (i < 20) {
                direction.set(0f, -1f, 0f);
            }
            CollisionResults results = new CollisionResults();
            Assertions.assertTrue(terrain.collideWith(new Ray(origin, direction), results) > 0);
            CollisionResult closest = results.getClosestCollision();
            Vector3f point = closest.getContactPoint();
            float height = terrain.getHeight(new Vector2f(point.x, point.z)) - 4f;
            Assertions.assertEquals(height, point.y, 0.01f);
            Assertions.assertEquals(origin.distance(point), closest.getDistance(), 1e-3f);
            Assertions.assertTrue(closest.getContactNormal().y > 0f);

            // The ray must not have passed through the ground before.
            for (float t = 0f; t < closest.getDistance() - 0.1f; t += 0.5f) {
                Vector3f step = direction.mult(t).addLocal(origin);
                Assertions.assertTrue(
                        step.y >= terrain.getHeight(new Vector2f(step.x, step.z)) - 4f);
            }
        }
        Assertions.assertEquals(0, terrain.collideWith(
                new Ray(new Vector3f(0f, 80f, 0f), Vector3f.UNIT_Y), new CollisionResults()));

        float ground = terrain.getHeight(new Vector2f(10f, 10f)) - 4f;
        CollisionResults results = new CollisionResults();
        terrain.collideWith(new BoundingBox(new Vector3f(10f, ground, 10f), 1f, 1f, 1f), results);
        Assertions.assertTrue(results.size() > 0);
        results = new CollisionResults();
        terrain.collideWith(new BoundingBox(new Vector3f(10f, 60f, 10f), 1f, 1f, 1f), results);
        Assertions.assertEquals(0, results.size());
    }

    @Test
    public void testSaveAndClone() throws IOException {
        StreamingTerrain terrain = createTerrain(new NoiseTileSource(TILE_SIZE, 3, 1, 100f, 10f));
        terrain.setLodDistance(5f);
        terrain.attachChild(new Node("tree"));
        updateUntilLoaded(terrain);
        int numPatches = getPatches(terrain).size();

        StreamingTerrain copy = BinaryExporter.saveAndLoad(getAssetManager(), terrain);
        StreamingTerrain clone = (StreamingTerrain) terrain.clone();
        for (StreamingTerrain other : new StreamingTerrain[]{copy, clone}) {
            // the tree and the parent of the patches, which haven't been created yet
            Assertions.assertEquals(2, other.getQuantity());
            Assertions.assertNotNull(other.getChild("tree"));
            Assertions.assertEquals(0, getPatches(other).size());
            Assertions.assertNotNull(other.getMaterial());
            Assertions.assertEquals(5f, other.getLodDistance(), 0f);
            prepare(other);
            updateUntilLoaded(other);
            Assertions.assertEquals(numPatches, getPatches(other).size());
        }
        Assertions.assertEquals(2, terrain.getQuantity());
        Assertions.assertEquals(numPatches, getPatches(terrain).size());
    }

    @Test
    public void testRejectsOtherMaterials() {
        StreamingTerrain terrain
                = new StreamingTerrain("terrain", new NoiseTileSource(TILE_SIZE, 3, 1, 100f, 10f));
        Material unshaded = new Material(getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        Assertions.assertThrows(
                IllegalArgumentException.class, () -> terrain.setMaterial(unshaded));
    }
}
