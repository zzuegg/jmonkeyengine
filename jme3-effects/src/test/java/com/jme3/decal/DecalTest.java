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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLocator;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.collision.CollisionResults;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryImporter;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.plugins.J3MLoader;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import com.jme3.util.TangentBinormalGenerator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecalTest {

    /** Works without a desktop. */
    public static class ResourceLocator implements AssetLocator {
        @Override
        public void setRootPath(String rootPath) {
        }

        @Override
        @SuppressWarnings("rawtypes")
        public AssetInfo locate(AssetManager manager, AssetKey key) {
            InputStream stream = DecalTest.class.getResourceAsStream("/" + key.getName());
            return stream == null ? null : new AssetInfo(manager, key) {
                @Override
                public InputStream openStream() {
                    return stream;
                }
            };
        }
    }

    private final AssetManager assetManager = new DesktopAssetManager();
    private final Node root = new Node("Root");
    private Material material;
    private Camera camera;
    private RenderManager renderManager;
    private ViewPort viewPort;

    @BeforeEach
    void setUp() {
        assetManager.registerLocator("/", ResourceLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
        material = new Material(assetManager, Decal.MATERIAL);
        camera = new Camera(640, 480);
        camera.setFrustumPerspective(45f, 640f / 480f, 0.1f, 1000f);
        camera.setLocation(new Vector3f(0f, 0f, 10f));
        camera.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        renderManager = new RenderManager(new NullRenderer());
        viewPort = renderManager.createMainView("View", camera);
        viewPort.attachScene(root);
    }

    private Decal attach(Decal decal, float x, float y, float z) {
        decal.setLocalTranslation(x, y, z);
        root.attachChild(decal);
        return decal;
    }

    private Decal decal(Material material) {
        return new Decal("Decal", material, 1f, 1f, 1f);
    }

    private DecalQueue collect() {
        DecalQueue queue = DecalQueue.open(viewPort);
        queue.begin();
        root.updateGeometricState();
        viewPort.getQueue().clear();
        renderManager.renderScene(root, viewPort);
        queue.finish(viewPort.getQueue());
        return queue;
    }

    private static void assertClose(Vector3f expected, Vector3f actual) {
        assertTrue(expected.distance(actual) < 1e-5f, "expected " + expected + " but was " + actual);
    }

    @Test
    void isSavedWithTheScene() {
        Decal decal = new Decal("Sign", material, 1f, 2f, 3f);
        material.setFloat("Roughness", 0.3f);
        decal.setColor(new ColorRGBA(0.1f, 0.2f, 0.3f, 0.4f));
        decal.setAtlasTile(4, 2, 1);
        decal.setAngleFade(0.1f, 0.2f);
        decal.setMaxDistance(50f);
        decal.setSortOrder(-3);
        decal.setLayer(2);
        decal.setLifetime(10f, 2f);
        decal.setFadeInTime(1f);
        decal.setAge(5f);
        attach(decal, 1f, 2f, 3f);
        attach(decal(material), 0f, 0f, 0f);

        Node loaded = BinaryExporter.saveAndLoad(assetManager, root);

        Decal copy = (Decal) loaded.getChild(0);
        assertEquals("Sign", copy.getName());
        assertClose(new Vector3f(1f, 2f, 3f), copy.getSize());
        assertClose(new Vector3f(1f, 2f, 3f), copy.getLocalTranslation());
        assertEquals(decal.getColor(), copy.getColor());
        assertEquals(new Vector4f(0.25f, 0.5f, 0.25f, 0.5f), copy.getAtlasRect());
        assertEquals(0.1f, copy.getFadeStartAngle());
        assertEquals(0.2f, copy.getFadeEndAngle());
        assertEquals(50f, copy.getMaxDistance());
        assertEquals(-3, copy.getSortOrder());
        assertEquals(2, copy.getLayer());
        assertEquals(10f, copy.getLifetime());
        assertEquals(2f, copy.getFadeOutTime());
        assertEquals(1f, copy.getFadeInTime());
        assertEquals(5f, copy.getAge());
        assertEquals(0.3f, copy.getMaterial().<Float>getParamValue("Roughness").floatValue());
        // Otherwise they could not be drawn together.
        assertSame(copy.getMaterial(), ((Decal) loaded.getChild(1)).getMaterial());
        assertSame(copy.materialOrder, ((Decal) loaded.getChild(1)).materialOrder);
    }

    @Test
    void clonesAreIndependent() {
        Decal decal = attach(decal(material), 0f, 0f, 0f);
        Decal shared = (Decal) decal.clone(false);
        Decal full = (Decal) decal.clone(true);
        shared.setSize(5f, 5f, 5f);
        shared.getColor().set(ColorRGBA.Red);
        assertClose(new Vector3f(1f, 1f, 1f), decal.getSize());
        assertEquals(ColorRGBA.White, decal.getColor());
        assertSame(material, shared.getMaterial());
        assertNotSame(material, full.getMaterial());
        assertTrue(shared.sequence.compareTo(decal.sequence) > 0);
        assertNotSame(full.materialOrder, decal.materialOrder);
    }

    /** The names of the decals from the lowest to the highest, for a scene in place of the current one. */
    private List<String> drawOrder(Node scene) {
        root.detachAllChildren();
        root.attachChild(scene);
        return collect().getDecals().stream().map(Decal::getName).collect(Collectors.toList());
    }

    @Test
    void copiesOverlapInTheSameOrder() {
        Material second = new Material(assetManager, Decal.MATERIAL);
        Node scene = new Node("Scene");
        // Attached in another order than created, with both materials in both halves
        int[] order = {4, 1, 5, 0, 3, 2};
        Decal[] decals = new Decal[order.length];
        for (int i = 0; i < decals.length; i++) {
            decals[i] = new Decal("Decal " + i, i % 2 == 0 ? material : second, 1f, 1f, 1f);
        }
        for (int i : order) {
            scene.attachChild(decals[i]);
        }
        List<String> expected = List.of("Decal 0", "Decal 2", "Decal 4", "Decal 1", "Decal 3", "Decal 5");
        assertEquals(expected, drawOrder(scene));
        assertEquals(expected, drawOrder((Node) scene.clone(true)));
        assertEquals(expected, drawOrder((Node) scene.clone(false)));
        Node loaded = BinaryExporter.saveAndLoad(assetManager, scene);
        assertEquals(expected, drawOrder(loaded));
        // The asset manager hands out clones of what it has loaded.
        assertEquals(expected, drawOrder((Node) loaded.clone()));
        Node again = BinaryExporter.saveAndLoad(assetManager, loaded);
        assertEquals(expected, drawOrder(again));

        // Something new is on top.
        again.attachChildAt(new Decal("New", ((Decal) again.getChild("Decal 1")).getMaterial(), 1f, 1f, 1f), 0);
        assertEquals("New", drawOrder(again).get(6));
        again.attachChildAt(again.getChild("Decal 1").clone(false), 0);
        again.getChild(0).setName("Copy");
        assertEquals("Copy", drawOrder(again).get(7));
    }

    private static byte[] save(Node scene) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(scene, out);
        return out.toByteArray();
    }

    /** The asset manager uses the same importer for all files, and hands out clones that share the materials. */
    @Test
    void filesLoadedLaterAreOnTop() throws IOException {
        Node older = new Node("Older");
        older.attachChild(new Decal("A", material, 1f, 1f, 1f));
        Node newer = new Node("Newer");
        newer.attachChild(new Decal("B", new Material(assetManager, Decal.MATERIAL), 1f, 1f, 1f));
        byte[] olderFile = save(older);
        byte[] newerFile = save(newer);

        BinaryImporter importer = BinaryImporter.getInstance();
        importer.setAssetManager(assetManager);
        Node scene = new Node("Scene");
        scene.attachChild(((Node) importer.load(newerFile)).clone(false));
        scene.attachChild(new Decal("Between", new Material(assetManager, Decal.MATERIAL), 1f, 1f, 1f));
        scene.attachChild(((Node) importer.load(olderFile)).clone(false));
        List<String> expected = List.of("B", "Between", "A");
        assertEquals(expected, drawOrder(scene));
        assertEquals(expected, drawOrder(BinaryExporter.saveAndLoad(assetManager, scene)));

        // Nobody has asked for the order of the first one before the next one is loaded.
        Node direct = new Node("Direct");
        direct.attachChild((Node) importer.load(newerFile));
        direct.attachChild(new Decal("Between", new Material(assetManager, Decal.MATERIAL), 1f, 1f, 1f));
        direct.attachChild((Node) importer.load(olderFile));
        assertEquals(expected, drawOrder(direct));
    }

    /** What is read first is not always the oldest of its file. */
    @Test
    void wholeCopyIsOnTopOfWhatExists() {
        Node scene = new Node("Scene");
        Decal[] decals = new Decal[4];
        for (int i = 0; i < decals.length; i++) {
            decals[i] = new Decal("Decal " + i, new Material(assetManager, Decal.MATERIAL), 1f, 1f, 1f);
        }
        for (int i = decals.length - 1; i >= 0; i--) {
            scene.attachChild(decals[i]);
        }
        Node loaded = BinaryExporter.saveAndLoad(assetManager, scene);
        Node copy = (Node) scene.clone(true);
        for (Spatial child : loaded.getChildren()) {
            child.setName("Loaded " + child.getName());
        }
        for (Spatial child : copy.getChildren()) {
            child.setName("Copied " + child.getName());
        }
        Node all = new Node("All");
        all.attachChild(copy);
        all.attachChild(loaded);
        all.attachChild(scene);
        List<String> expected = new ArrayList<>();
        for (String prefix : new String[]{"", "Loaded ", "Copied "}) {
            for (int i = 0; i < decals.length; i++) {
                expected.add(prefix + "Decal " + i);
            }
        }
        assertEquals(expected, drawOrder(all));
        assertEquals(expected, drawOrder(BinaryExporter.saveAndLoad(assetManager, all)));
    }

    @Test
    void toolsForScenesAcceptDecals() {
        Decal decal = attach(decal(material), 0f, 0f, 0f);
        Geometry box = geometry();
        root.attachChild(box);
        List<Spatial> visited = new ArrayList<>();
        SceneGraphVisitorAdapter visitor = new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geom) {
                visited.add(geom);
            }

            @Override
            public void visit(Node node) {
                visited.add(node);
            }
        };
        root.depthFirstTraversal(visitor);
        root.breadthFirstTraversal(visitor);
        assertEquals(2, visited.stream().filter(spatial -> spatial == decal).count());
        assertEquals(6, visited.size());

        TangentBinormalGenerator.generate(root);
        assertNotNull(box.getMesh().getBuffer(VertexBuffer.Type.Tangent));
        root.setModelBound(new BoundingSphere());
        root.updateModelBound();
        root.updateGeometricState();
        assertClose(new Vector3f(0.5f, 0.5f, 0.5f), ((BoundingBox) decal.getWorldBound()).getExtent(null));
        assertEquals(box.getTriangleCount(), root.getTriangleCount());
        assertEquals(0, decal.collideWith(new Ray(new Vector3f(0f, 0f, 5f), new Vector3f(0f, 0f, -1f)),
                new CollisionResults()));
    }

    @Test
    void attachedObjectsBelongToTheDecal() {
        Decal decal = attach(decal(material), 5f, 0f, 0f);
        Geometry box = geometry();
        box.setLocalTranslation(2f, 0f, 0f);
        decal.attachChild(box);
        root.updateGeometricState();
        BoundingBox bound = (BoundingBox) decal.getWorldBound();
        assertClose(new Vector3f(8f, 1f, 1f), bound.getMax(null));
        assertClose(new Vector3f(4.5f, -1f, -1f), bound.getMin(null));
        Material other = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        decal.setMaterial(other);
        assertSame(other, box.getMaterial());
        assertSame(material, decal.getMaterial());
        Decal loaded = (Decal) BinaryExporter.saveAndLoad(assetManager, root).getChild(0);
        assertEquals(1, loaded.getQuantity());
    }

    @Test
    void placeOnFacesTheSurface() {
        Decal decal = decal(material);
        Vector3f[] normals = {Vector3f.UNIT_X, Vector3f.UNIT_Y, Vector3f.UNIT_Z, new Vector3f(0f, -1f, 0f),
            new Vector3f(1f, 2f, 3f)};
        for (Vector3f normal : normals) {
            decal.placeOn(new Vector3f(4f, 5f, 6f), normal, 0.7f);
            assertClose(normal.normalize(), decal.getLocalRotation().mult(Vector3f.UNIT_Z));
            assertClose(new Vector3f(4f, 5f, 6f), decal.getLocalTranslation());
        }
        decal.placeOn(Vector3f.ZERO, Vector3f.UNIT_X, 0f);
        assertClose(Vector3f.UNIT_Y, decal.getLocalRotation().mult(Vector3f.UNIT_Y));
        decal.placeOn(Vector3f.ZERO, Vector3f.UNIT_Y, 0f);
        assertClose(new Vector3f(0f, 0f, -1f), decal.getLocalRotation().mult(Vector3f.UNIT_Y));
        // Counterclockwise when looking at the wall
        decal.placeOn(Vector3f.ZERO, Vector3f.UNIT_Z, FastMath.HALF_PI);
        assertClose(Vector3f.UNIT_Y, decal.getLocalRotation().mult(Vector3f.UNIT_X));
    }

    @Test
    void boundFollowsSizeAndTransform() {
        Decal decal = new Decal("Decal", material, 2f, 4f, 6f);
        decal.setLocalScale(2f);
        attach(decal, 10f, 0f, 0f);
        root.updateGeometricState();
        BoundingBox bound = (BoundingBox) decal.getWorldBound();
        assertClose(new Vector3f(10f, 0f, 0f), bound.getCenter());
        assertClose(new Vector3f(2f, 4f, 6f), bound.getExtent(null));
        decal.setSize(1f, 1f, 1f);
        root.updateGeometricState();
        assertClose(new Vector3f(1f, 1f, 1f), ((BoundingBox) root.getWorldBound()).getExtent(null));
    }

    @Test
    void fadesAndDisappears() {
        Decal decal = decal(material);
        decal.setFadeInTime(2f);
        decal.setLifetime(10f, 4f);
        attach(decal, 0f, 0f, 0f);
        assertEquals(0f, decal.getAgeOpacity());
        root.updateLogicalState(1f);
        assertEquals(0.5f, decal.getAgeOpacity());
        root.updateLogicalState(3f);
        assertEquals(1f, decal.getAgeOpacity());
        root.updateLogicalState(5f);
        assertEquals(0.25f, decal.getAgeOpacity());
        root.updateLogicalState(1f);
        assertNull(decal.getParent());

        Decal forever = attach(decal(material), 0f, 0f, 0f);
        root.updateLogicalState(1000f);
        assertSame(root, forever.getParent());
        assertEquals(1f, forever.getAgeOpacity());
    }

    @Test
    void otherMaterials() {
        Material other = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        assertThrows(IllegalArgumentException.class, () -> decal(other));
        // A decal on a model whose material is changed
        Decal decal = attach(decal(material), 0f, 0f, 0f);
        root.setMaterial(other);
        assertSame(material, decal.getMaterial());
    }

    @Test
    void onlyVisibleDecalsAreCollectedInOrder() {
        Material second = new Material(assetManager, Decal.MATERIAL);
        Decal a = decal(material);
        Decal b = decal(second);
        Decal c = decal(material);
        Decal below = decal(second);
        below.setSortOrder(-1);
        attach(c, 0f, 0f, 0f);
        attach(b, 0f, 0f, 0f);
        attach(a, 0f, 0f, 0f);
        attach(below, 0f, 0f, 0f);
        attach(decal(material), 1000f, 0f, 0f);
        List<Decal> decals = collect().getDecals();
        assertEquals(4, decals.size());
        assertSame(below, decals.get(0));
        assertTrue(decals.indexOf(a) < decals.indexOf(c));
        // Those with the same material are next to each other.
        assertEquals(1, Math.abs(decals.indexOf(a) - decals.indexOf(c)));
    }

    @Test
    void closedQueueCollectsNothing() {
        DecalQueue queue = DecalQueue.open(viewPort);
        queue.close(viewPort);
        attach(decal(material), 0f, 0f, 0f);
        root.updateGeometricState();
        renderManager.renderScene(root, viewPort);
        assertEquals(0, queue.getDecals().size());
        assertNull(DecalQueue.find(viewPort));
    }

    @Test
    void disabledEffectCollectsNothing() {
        attach(decal(material), 0f, 0f, 0f);
        DecalQueue queue = collect();
        // The next frames are drawn without the effect.
        renderManager.renderScene(root, viewPort);
        renderManager.renderScene(root, viewPort);
        assertEquals(1, queue.getDecals().size());
    }

    @Test
    void thousandsNeedOneDrawCallPerMaterial() {
        Material second = new Material(assetManager, Decal.MATERIAL);
        for (int i = 0; i < 5000; i++) {
            attach(decal(i % 2 == 0 ? material : second), i % 7 - 3f, i % 5 - 2f, 0f);
        }
        Decal far = decal(material);
        far.setMaxDistance(9f);
        attach(far, 0f, 0f, 0f);
        Decal tiny = new Decal("Tiny", material, 0.001f, 0.001f, 1f);
        attach(tiny, 0f, 0f, -100f);
        Decal invisible = decal(material);
        invisible.getColor().a = 0f;
        attach(invisible, 0f, 0f, 0f);

        DecalQueue queue = collect();
        assertEquals(5003, queue.getDecals().size());
        DecalRenderer renderer = new DecalRenderer(assetManager);
        renderer.fillBatches(queue.getDecals(), camera, 480);
        assertEquals(2, renderer.getBatchCount());
        assertEquals(5000, renderer.getDrawnCount());
    }

    @Test
    void lightsAreCollectedOnce() {
        AmbientLight ambient = new AmbientLight();
        DirectionalLight sun = new DirectionalLight();
        DirectionalLight off = new DirectionalLight();
        off.setEnabled(false);
        root.addLight(ambient);
        root.addLight(off);
        Node inner = new Node("Inner");
        inner.addLight(sun);
        root.attachChild(inner);
        attach(decal(material), 0f, 0f, 0f);
        inner.attachChild(decal(material));
        inner.attachChild(decal(material));
        LightList lights = new LightList(root);
        collect().getLights(lights);
        assertEquals(2, lights.size());
    }

    private static LightProbe probe(float x, float radius) {
        LightProbe probe = new LightProbe();
        probe.setPosition(new Vector3f(x, 0f, 0f));
        probe.getArea().setRadius(radius);
        probe.setReady(true);
        return probe;
    }

    @Test
    void usesTheLightProbesOfTheDecals() {
        attach(decal(material), 0f, 0f, 0f);
        attach(decal(material), 2f, 0f, 0f);
        LightProbe far = probe(100f, 5f);
        LightProbe both = probe(1f, 5f);
        LightProbe one = probe(4f, 2f);
        LightProbe other = probe(-1f, 1f);
        LightProbe notReady = probe(0f, 5f);
        notReady.setReady(false);
        root.addLight(notReady);
        root.addLight(far);
        root.addLight(one);
        root.addLight(other);
        root.addLight(both);
        LightList lights = new LightList(root);
        collect().getLights(lights);
        assertEquals(3, lights.size());
        assertSame(both, lights.get(0));
        assertSame(one, lights.get(1));
        assertSame(other, lights.get(2));
    }

    @Test
    void forcedStatesOfTheSceneAreRestored() {
        Predicate<Geometry> filter = geometry -> false;
        RenderState state = new RenderState();
        renderManager.setRenderFilter(filter);
        renderManager.setForcedMaterial(material);
        renderManager.setForcedTechnique("Glow");
        renderManager.setForcedRenderState(state);
        assertThrows(IllegalStateException.class, () -> DecalRenderer.withoutSceneState(renderManager, () -> {
            assertNull(renderManager.getRenderFilter());
            assertNull(renderManager.getForcedMaterial());
            assertNull(renderManager.getForcedTechnique());
            assertNull(renderManager.getForcedRenderState());
            throw new IllegalStateException();
        }));
        assertSame(filter, renderManager.getRenderFilter());
        assertSame(material, renderManager.getForcedMaterial());
        assertEquals("Glow", renderManager.getForcedTechnique());
        assertSame(state, renderManager.getForcedRenderState());
    }

    @Test
    void maskLeavesOutWhatTheSceneLeavesOut() {
        attach(decal(material), 0f, 0f, 0f);
        Geometry shown = geometry();
        Geometry hidden = geometry();
        root.attachChild(shown);
        root.attachChild(hidden);
        DecalLayers.receiveNone(root);
        DecalQueue queue = collect();
        assertEquals(2, queue.getExcluded().size());
        List<Geometry> tested = new ArrayList<>();
        renderManager.setRenderFilter(geometry -> {
            tested.add(geometry);
            return false;
        });
        new DecalRenderer(assetManager).drawMask(renderManager, queue);
        assertEquals(2, tested.size());
    }

    @Test
    void layersAreInheritedAndSaved() {
        Node model = new Node("Model");
        Geometry part = geometry();
        Geometry special = geometry();
        Geometry other = geometry();
        model.attachChild(part);
        model.attachChild(special);
        root.attachChild(model);
        root.attachChild(other);
        DecalLayers.receive(root, 0, 1, 2);
        DecalLayers.receiveNone(model);
        DecalLayers.receive(special, 0);
        // The last call counts.
        DecalLayers.receive(special, 0, 3);
        root.updateGeometricState();
        assertEquals(0b1000, DecalLayers.getExcluded(other));
        assertEquals(0b1111, DecalLayers.getExcluded(part));
        assertEquals(0b0110, DecalLayers.getExcluded(special));

        Node loaded = BinaryExporter.saveAndLoad(assetManager, root);
        loaded.updateGeometricState();
        assertEquals(0b1111, DecalLayers.getExcluded((Geometry) ((Node) loaded.getChild(0)).getChild(0)));

        attach(decal(material), 0f, 0f, 0f);
        assertEquals(3, collect().getExcluded().size());
        DecalLayers.reset(root);
        assertEquals(2, collect().getExcluded().size());
        assertThrows(IllegalArgumentException.class, () -> DecalLayers.receive(root, 4));
    }

    private Geometry geometry() {
        Geometry geometry = new Geometry("Box", new Box(1f, 1f, 1f));
        geometry.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
        geometry.setQueueBucket(Bucket.Opaque);
        return geometry;
    }

    @Test
    void renderingDoesNotChangeTheMaterial() {
        attach(decal(material), 0f, 0f, 0f);
        DecalQueue queue = collect();
        DecalRenderer renderer = new DecalRenderer(assetManager);
        int before = material.getParams().size();
        renderer.fillBatches(queue.getDecals(), camera, 480);
        assertEquals(before, material.getParams().size());
        assertNull(material.getParam("DepthTexture"));
    }
}
