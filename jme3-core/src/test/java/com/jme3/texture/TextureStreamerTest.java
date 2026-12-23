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
package com.jme3.texture;

import com.jme3.app.Application;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLocator;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryImporter;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.opengl.GL;
import com.jme3.renderer.opengl.GL2;
import com.jme3.renderer.opengl.GLExt;
import com.jme3.renderer.opengl.GLFbo;
import com.jme3.renderer.opengl.GLRenderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.VarType;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.texture.plugins.ktx.KTX2Loader;
import com.jme3.util.BufferUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests streamed textures: {@link TextureKey#setStreamed(boolean)}, {@link TextureStreamer}
 * and what {@link GLRenderer} uploads.
 */
@Timeout(60)
public class TextureStreamerTest {

    private static final int VK_RGBA8 = 37;

    /**
     * The files that assets are loaded from. Counts the bytes that are read.
     */
    public static final class Locator implements AssetLocator {

        private static final Map<String, byte[]> files = new HashMap<>();
        private static volatile long bytesRead;

        @Override
        public void setRootPath(String rootPath) {
        }

        @Override
        public AssetInfo locate(AssetManager manager, AssetKey key) {
            byte[] file = files.get(key.getName());
            return file == null ? null : new AssetInfo(manager, key) {
                @Override
                public InputStream openStream() {
                    return new ByteArrayInputStream(file) {
                        @Override
                        public synchronized int read(byte[] target, int offset, int length) {
                            int count = super.read(target, offset, length);
                            bytesRead += Math.max(0, count);
                            return count;
                        }
                    };
                }
            };
        }
    }

    /**
     * Remembers which data each texture on the "GPU" has.
     */
    private static final class Gpu {

        private final Map<Integer, Map<String, byte[]>> levels = new HashMap<>();
        private final Map<Integer, Map<Integer, Float>> parameters = new HashMap<>();
        private final Map<Integer, Integer> bound = new HashMap<>();
        private int unit;
        private int nextId = 1;
        private long bytes;

        GLRenderer createRenderer() {
            Object proxy = Proxy.newProxyInstance(Gpu.class.getClassLoader(),
                    new Class<?>[]{GL.class, GL2.class, GLExt.class, GLFbo.class},
                    (self, method, arguments) -> call(method.getName(), method.getReturnType(), arguments));
            GLRenderer renderer = new GLRenderer((GL) proxy, (GLExt) proxy, (GLFbo) proxy);
            renderer.initialize();
            return renderer;
        }

        private int current() {
            return bound.get(unit);
        }

        private void upload(int target, int level, int slice, Object data, int width) {
            byte[] content = new byte[0];
            if (data != null) {
                ByteBuffer buffer = ((ByteBuffer) data).duplicate();
                content = new byte[buffer.remaining()];
                buffer.get(content);
                bytes += content.length;
            }
            Map<String, byte[]> texture = levels.computeIfAbsent(current(), id -> new TreeMap<>());
            String name = level + "/" + (slice >= 0 ? slice : Math.max(0, target - GL.GL_TEXTURE_CUBE_MAP_POSITIVE_X));
            if (width == 0) {
                texture.remove(name);
            } else {
                texture.put(name, content);
            }
        }

        private Object call(String name, Class<?> type, Object[] a) {
            switch (name) {
                case "glGetString":
                    int parameter = (Integer) a[0];
                    return parameter == GL.GL_VERSION ? "2.1" : parameter == GL.GL_SHADING_LANGUAGE_VERSION ? "1.20"
                            : parameter == GL.GL_EXTENSIONS ? "GL_EXT_texture_array" : "test";
                case "glGetInteger":
                    ((IntBuffer) a[1]).put(0, 4096);
                    break;
                case "glGenTextures":
                    ((IntBuffer) a[0]).put(0, nextId++);
                    break;
                case "glActiveTexture":
                    unit = (Integer) a[0] - GL.GL_TEXTURE0;
                    break;
                case "glBindTexture":
                    bound.put(unit, (Integer) a[1]);
                    break;
                case "glTexParameteri":
                case "glTexParameterf":
                    parameters.computeIfAbsent(current(), id -> new HashMap<>())
                            .put((Integer) a[1], ((Number) a[2]).floatValue());
                    break;
                case "glTexImage2D":
                    upload((Integer) a[0], (Integer) a[1], -1, a[8], (Integer) a[3]);
                    break;
                case "glCompressedTexImage2D":
                    upload((Integer) a[0], (Integer) a[1], -1, a[6], (Integer) a[3]);
                    break;
                case "glTexSubImage3D":
                    upload((Integer) a[0], (Integer) a[1], (Integer) a[4], a[10], (Integer) a[5]);
                    break;
                default:
                    break;
            }
            return type == boolean.class ? (Object) false : type == int.class ? (Object) 0
                    : type == float.class ? (Object) 0f : type == long.class ? (Object) 0L : null;
        }

        float getParameter(Image image, int parameter) {
            return parameters.get(image.getId()).getOrDefault(parameter, 0f);
        }

        /** Checks that the GPU has exactly the same levels as another image. */
        void check(Image image, Image expected) {
            int slices = expected.getData().size();
            int numLevels = expected.getMipMapSizes().length;
            Map<String, byte[]> actual = levels.get(image.getId());
            assertEquals((numLevels - image.getFirstLevel()) * slices, actual.size());
            assertEquals(image.getFirstLevel(), getParameter(image, GL2.GL_TEXTURE_BASE_LEVEL));
            assertEquals(numLevels - 1, getParameter(image, GL2.GL_TEXTURE_MAX_LEVEL));
            int offset = 0;
            for (int level = 0; level < numLevels; level++) {
                byte[] content = new byte[expected.getMipMapSizes()[level]];
                for (int slice = 0; slice < slices && level >= image.getFirstLevel(); slice++) {
                    ByteBuffer source = expected.getData(slice).duplicate();
                    source.clear();
                    source.position(offset);
                    source.get(content);
                    assertArrayEquals(content, actual.get(level + "/" + slice), "level " + level + " of " + slice);
                }
                offset += content.length;
            }
        }
    }

    private final Gpu gpu = new Gpu();
    private final Node rootNode = new Node("root");
    private AssetManager assetManager;
    private RenderManager renderManager;
    private Camera camera;
    private TextureStreamer streamer;

    @BeforeEach
    public void setUp() throws IOException {
        Locator.files.clear();
        Locator.files.put("plain.ktx2", createFile(1024, 512, 0, 1));
        Locator.files.put("array.ktx2", createFile(512, 512, 3, 2));
        Locator.files.put("small.ktx2", createFile(128, 64, 0, 3));
        try (InputStream in = KTX2Loader.class.getResourceAsStream("etc1s-cube-256.ktx2")) {
            Locator.files.put("cube.ktx2", in.readAllBytes());
        }
        assetManager = new DesktopAssetManager();
        assetManager.registerLocator("", Locator.class);
        assetManager.registerLoader(KTX2Loader.class, "ktx2");
        renderManager = new RenderManager(gpu.createRenderer());
        assertTrue(renderManager.getRenderer().getCaps().contains(Caps.TextureLevelStreaming));
        CompressedTextureSupport.register(assetManager, renderManager.getRenderer().getCaps());
        camera = new Camera(1000, 1000);
        camera.setFrustumPerspective(90f, 1f, 0.1f, 1000f);
        camera.lookAtDirection(new Vector3f(0f, 0f, -1f), Vector3f.UNIT_Y);
        ViewPort viewPort = renderManager.createMainView("main", camera);
        viewPort.attachScene(rootNode);
        streamer = new TextureStreamer();
        Application application = (Application) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Application.class},
                (self, method, arguments) -> method.getName().equals("getRenderManager") ? renderManager : null);
        streamer.initialize(null, application);
    }

    /**
     * Creates a file with random RGBA8 pixels.
     */
    private static byte[] createFile(int width, int height, int layers, int seed) {
        int levels = 32 - Integer.numberOfLeadingZeros(Math.max(width, height));
        int start = 80 + levels * 24 + 44;
        int size = 0;
        for (int level = 0; level < levels; level++) {
            size += Math.max(1, width >> level) * Math.max(1, height >> level) * 4 * Math.max(1, layers);
        }
        byte[] result = new byte[start + size];
        new Random(seed).nextBytes(result);
        ByteBuffer out = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[]{(byte) 0xAB, 'K', 'T', 'X', ' ', '2', '0', (byte) 0xBB, '\r', '\n', 0x1A, '\n'});
        out.putInt(VK_RGBA8).putInt(1).putInt(width).putInt(height).putInt(0).putInt(layers).putInt(1)
                .putInt(levels).putInt(0).putInt(start - 44).putInt(44).putInt(0).putInt(0).putLong(0).putLong(0);
        int end = result.length;
        for (int level = 0; level < levels; level++) {
            int length = Math.max(1, width >> level) * Math.max(1, height >> level) * 4 * Math.max(1, layers);
            end -= length;
            out.putLong(80 + level * 24, end).putLong(88 + level * 24, length).putLong(96 + level * 24, length);
        }
        out.putInt(start - 44, 44).put(start - 32, (byte) 1).put(start - 30, (byte) 1);
        return result;
    }

    private Texture load(String name, boolean streamed) {
        TextureKey key = new TextureKey(name);
        key.setStreamed(streamed);
        return assetManager.loadTexture(key);
    }

    /** Shows a texture on a square of one unit, in front of the camera. */
    private Geometry show(Texture texture, float distance) {
        MaterialDef def = new MaterialDef(assetManager, "test");
        def.addMaterialParamTexture(VarType.Texture2D, "Map", ColorSpace.Linear, null);
        Material material = new Material(def);
        material.setTexture("Map", texture);
        Geometry geometry = new Geometry("square", new Quad(1f, 1f));
        geometry.setMaterial(material);
        geometry.setLocalTranslation(-0.5f, -0.5f, -distance);
        rootNode.attachChild(geometry);
        return geometry;
    }

    private void nextFrame() {
        assetManager.updateAsyncLoading(renderManager);
        streamer.update(0.02f);
        rootNode.updateLogicalState(0.02f);
        rootNode.updateGeometricState();
        streamer.render(renderManager);
    }

    private void finish() throws InterruptedException {
        // A changed scene is noticed after 0.1 seconds.
        for (int i = 0; i < 8; i++) {
            nextFrame();
        }
        while (!streamer.isFinished()) {
            Thread.sleep(1L);
            nextFrame();
        }
    }

    private void upload(Texture texture) throws Exception {
        renderManager.getRenderer().setTexture(0, texture);
    }

    @Test
    public void testStartsWithSmallLevels() throws Exception {
        Image complete = load("plain.ktx2", false).getImage();
        assertEquals(0, complete.getFirstLevel());
        assertFalse(complete.isStreamed());
        Locator.bytesRead = 0L;
        Texture texture = load("plain.ktx2", true);
        Image image = texture.getImage();
        assertEquals(3, image.getFirstLevel());
        assertEquals(1024, image.getWidth());
        assertArrayEquals(complete.getMipMapSizes(), image.getMipMapSizes());
        // 128 x 64 pixels and the smaller levels
        assertTrue(Locator.bytesRead < 50000L, "read " + Locator.bytesRead);
        upload(texture);
        gpu.check(image, complete);

        assertEquals(0, load("small.ktx2", true).getImage().getFirstLevel());
    }

    @Test
    public void testUnsupportedRenderer() {
        CompressedTextureSupport.register(assetManager, Arrays.asList(Caps.NonPowerOfTwoTextures));
        Image image = load("plain.ktx2", true).getImage();
        assertEquals(0, image.getFirstLevel());
        assertFalse(image.isStreamed());
    }

    @Test
    public void testLoadsWhatIsVisible() throws Exception {
        Image complete = load("plain.ktx2", false).getImage();
        Texture texture = load("plain.ktx2", true);
        Image image = texture.getImage();
        upload(texture);
        // One unit has 500 pixels at a distance of 1, and the texture 512 rows.
        Geometry geometry = show(texture, 2.2f);
        finish();
        assertEquals(1, image.getFirstLevel());
        gpu.check(image, complete);
        gpu.bytes = 0L;
        geometry.setLocalTranslation(-0.5f, -0.5f, -0.9f);
        finish();
        assertEquals(0, image.getFirstLevel());
        gpu.check(image, complete);
        assertEquals(1024 * 512 * 4, gpu.bytes, "only the new level is uploaded");
        // Nothing is removed while there is enough memory.
        geometry.setLocalTranslation(-0.5f, -0.5f, -100f);
        finish();
        assertEquals(0, image.getFirstLevel());
    }

    @Test
    public void testViewIntoTexture() throws Exception {
        Texture texture = load("plain.ktx2", true);
        Node mirrored = new Node("mirrored");
        mirrored.attachChild(show(texture, 0.5f));
        mirrored.updateGeometricState();
        ViewPort preView = renderManager.createPreView("mirror", camera.clone());
        preView.attachScene(mirrored);
        finish();
        assertEquals(0, texture.getImage().getFirstLevel());
    }

    @Test
    public void testScaledInstances() throws Exception {
        Texture texture = load("plain.ktx2", true);
        Geometry small = show(texture, 100f);
        small.getMaterial().getMaterialDef().addMaterialParam(VarType.Boolean, "UseInstancing", null);
        small.getMaterial().setBoolean("UseInstancing", true);
        Geometry large = small.clone();
        InstancedNode instances = new InstancedNode("instances");
        instances.attachChild(small);
        instances.attachChild(large);
        instances.instance();
        rootNode.attachChild(instances);
        finish();
        assertEquals(3, texture.getImage().getFirstLevel());

        large.setLocalScale(60f);
        large.setLocalTranslation(-30f, -30f, -100f);
        finish();
        // 5 pixels for each unit, 60 times as large
        assertEquals(0, texture.getImage().getFirstLevel());
    }

    @Test
    public void testInstancesWithOwnData() {
        Geometry square = show(load("plain.ktx2", true), 10f);
        InstancedGeometry instanced = new InstancedGeometry("instanced");
        instanced.setMesh(square.getMesh());
        FloatBuffer data = BufferUtils.createFloatBuffer(2 * 16);
        data.put(0, 1f).put(5, 1f).put(10, 1f);
        data.put(16, 1f).put(21, 5f).put(26, 1f);
        VertexBuffer transforms = new VertexBuffer(VertexBuffer.Type.InstanceData);
        transforms.setInstanced(true);
        transforms.setupData(VertexBuffer.Usage.Stream, 16, VertexBuffer.Format.Float, data);
        instanced.setTransformUserInstanceData(transforms);
        assertEquals(5f, instanced.getMaxInstanceScale(), 0.0001f);
        rootNode.attachChild(instanced);
        rootNode.updateGeometricState();
        // The bounds are a point at the camera, so the near plane counts.
        assertEquals(5f * 5000f, TextureDetail.getPixelsPerUnit(instanced, camera), 1f);
    }

    @Test
    public void testScaledJoints() {
        Geometry geometry = show(load("plain.ktx2", true), 10f);
        rootNode.updateGeometricState();
        assertEquals(50f, TextureDetail.getPixelsPerUnit(geometry, camera), 0.5f);
        Matrix4f joint = new Matrix4f();
        joint.setScale(100f, 100f, 100f);
        geometry.addMatParamOverride(new MatParamOverride(VarType.Matrix4Array, "BoneMatrices",
                new Matrix4f[]{new Matrix4f(), joint}));
        rootNode.updateGeometricState();
        assertEquals(5000f, TextureDetail.getPixelsPerUnit(geometry, camera), 50f);
    }

    @Test
    public void testArraysAndCubeMaps() throws Exception {
        for (String file : new String[]{"array.ktx2", "cube.ktx2"}) {
            Image complete = load(file, false).getImage();
            Texture texture = load(file, true);
            Image image = texture.getImage();
            assertTrue(image.getFirstLevel() > 0);
            upload(texture);
            gpu.check(image, complete);
            streamer.setLevel(texture, 0);
            finish();
            assertEquals(0, image.getFirstLevel());
            gpu.check(image, complete);
        }
    }

    @Test
    public void testLevelsFadeIn() throws Exception {
        Texture texture = load("plain.ktx2", true);
        Image image = texture.getImage();
        upload(texture);
        streamer.setLevel(texture, 0);
        float previous = 3f;
        assertEquals(previous, image.getMinLod());
        do {
            Thread.sleep(1L);
            nextFrame();
            upload(texture);
            assertTrue(image.getMinLod() <= previous);
            assertTrue(previous - image.getMinLod() < 0.15f, "no sudden changes");
            assertEquals(Math.max(0f, image.getMinLod() - image.getFirstLevel()),
                    gpu.getParameter(image, GL2.GL_TEXTURE_MIN_LOD));
            previous = image.getMinLod();
        } while (!streamer.isFinished());
        assertEquals(0f, previous);
    }

    @Test
    public void testUploadLimit() throws Exception {
        Texture texture = load("plain.ktx2", true);
        upload(texture);
        streamer.setUploadLimit(1L);
        streamer.setLevel(texture, 0);
        int level = 3;
        while (level > 0) {
            Thread.sleep(1L);
            nextFrame();
            assertTrue(texture.getImage().getFirstLevel() >= level - 1, "one level in each frame");
            level = texture.getImage().getFirstLevel();
        }
        finish();
        gpu.check(texture.getImage(), load("plain.ktx2", false).getImage());
    }

    @Test
    public void testMemoryLimit() throws Exception {
        Locator.files.put("other.ktx2", createFile(1024, 512, 0, 4));
        Texture first = load("plain.ktx2", true);
        Texture second = load("other.ktx2", true);
        upload(first);
        upload(second);
        // Enough for one complete texture and a small one
        streamer.setMemoryLimit(1024 * 512 * 4 * 3 / 2);
        Geometry near = show(first, 0.5f);
        finish();
        assertEquals(0, first.getImage().getFirstLevel());

        near.removeFromParent();
        Geometry other = show(second, 0.5f);
        finish();
        assertEquals(0, second.getImage().getFirstLevel());
        assertNotEquals(0, first.getImage().getFirstLevel());
        gpu.check(first.getImage(), load("plain.ktx2", false).getImage());
        assertTrue(streamer.getMemoryUsage() <= streamer.getMemoryLimit());

        // Both don't fit, so both lose detail.
        rootNode.attachChild(near);
        finish();
        assertTrue(streamer.getMemoryUsage() <= streamer.getMemoryLimit());
        assertEquals(1, first.getImage().getFirstLevel());

        streamer.setMemoryLimit(0L);
        other.setLocalTranslation(0f, 0f, 10f);
        finish();
        assertEquals(3, first.getImage().getFirstLevel());
        assertEquals(3, second.getImage().getFirstLevel());
        gpu.check(first.getImage(), load("plain.ktx2", false).getImage());
    }

    @Test
    public void testReload() throws Exception {
        Texture texture = load("plain.ktx2", true);
        Image image = texture.getImage();
        upload(texture);
        streamer.setLevel(texture, 0);
        finish();

        // The new version has a different size.
        Locator.files.put("plain.ktx2", createFile(512, 512, 0, 9));
        ((DesktopAssetManager) assetManager).clearCache();
        Texture changed = load("plain.ktx2", true);
        texture.reloadFrom(texture, changed, renderManager);
        assertEquals(512, image.getWidth());
        assertEquals(2, image.getFirstLevel());
        assertEquals(2f, image.getMinLod());
        upload(texture);
        gpu.check(image, load("plain.ktx2", false).getImage());
        finish();
        assertEquals(0, image.getFirstLevel());
        upload(texture);
        gpu.check(image, load("plain.ktx2", false).getImage());
    }

    @Test
    public void testReloadWhileLoading() throws Exception {
        Texture texture = load("plain.ktx2", true);
        streamer.setLevel(texture, 0);
        nextFrame();
        // The old levels must not be mixed with the new ones.
        Locator.files.put("plain.ktx2", createFile(1024, 512, 0, 9));
        ((DesktopAssetManager) assetManager).clearCache();
        texture.reloadFrom(texture, load("plain.ktx2", true), renderManager);
        finish();
        upload(texture);
        gpu.check(texture.getImage(), load("plain.ktx2", false).getImage());
    }

    @Test
    public void testChangedFileWithoutReload() throws Exception {
        Texture texture = load("plain.ktx2", true);
        Locator.files.put("plain.ktx2", createFile(512, 512, 0, 9));
        streamer.setLevel(texture, 0);
        finish();
        assertEquals(3, texture.getImage().getFirstLevel());
        assertThrows(IllegalStateException.class, texture.getImage()::loadAllLevels);
    }

    @Test
    public void testSaveIncompleteImage() throws Exception {
        Image complete = load("plain.ktx2", false).getImage();
        Texture texture = load("plain.ktx2", true);
        texture.setKey(null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(texture, out);
        assertEquals(3, texture.getImage().getFirstLevel());
        Texture copy = (Texture) BinaryImporter.getInstance().load(out.toByteArray());
        assertEquals(complete, copy.getImage());

        Locator.files.clear();
        assertThrows(IOException.class, () -> BinaryExporter.getInstance().save(texture, new ByteArrayOutputStream()));
    }

    @Test
    public void testSaveKey() throws Exception {
        TextureKey key = new TextureKey("plain.ktx2");
        TextureKey streamed = new TextureKey("plain.ktx2");
        streamed.setStreamed(true);
        assertNotEquals(key, streamed);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryExporter.getInstance().save(streamed, out);
        assertEquals(streamed, BinaryImporter.getInstance().load(out.toByteArray()));
    }

    @Test
    public void testReadPixels() {
        Image complete = load("plain.ktx2", false).getImage();
        Image image = load("plain.ktx2", true).getImage();
        assertThrows(IllegalStateException.class, () -> ImageRaster.create(image));
        assertEquals(ImageRaster.create(complete, 0, 4, false).getPixel(5, 7),
                ImageRaster.create(image, 0, 4, false).getPixel(5, 7));
        image.loadAllLevels();
        assertEquals(0f, image.getMinLod());
        assertEquals(ImageRaster.create(complete).getPixel(500, 7), ImageRaster.create(image).getPixel(500, 7));
    }

    @Test
    public void testOwnDataReplacesLevels() {
        Image image = load("plain.ktx2", true).getImage();
        image.setData(BufferUtils.createByteBuffer(1024 * 512 * 4));
        image.setMipMapSizes(null);
        assertEquals(0, image.getFirstLevel());
        assertFalse(image.isStreamed());
    }

    @Test
    public void testLevelOfGeometry() {
        Geometry geometry = show(load("plain.ktx2", true), 10f);
        geometry.setLocalScale(2f);
        geometry.setLocalTranslation(-1f, -1f, -10f);
        rootNode.updateGeometricState();
        assertEquals(1f, TextureDetail.getTexCoordsPerUnit(geometry.getMesh()), 0.0001f);
        assertEquals(100f, TextureDetail.getPixelsPerUnit(geometry, camera), 1f);
        Quad repeated = new Quad(1f, 1f);
        repeated.scaleTextureCoordinates(new Vector2f(4f, 4f));
        assertEquals(4f, TextureDetail.getTexCoordsPerUnit(repeated), 0.0001f);

        Material material = geometry.getMaterial();
        material.getMaterialDef().addMaterialParam(VarType.Boolean, "UseTextureTransforms", null);
        material.getMaterialDef().addMaterialParam(VarType.Matrix3, "MapTransform", null);
        material.setParam("MapTransform", new Matrix3f(0f, 0.5f, 3f, -0.5f, 0f, 1f, 0f, 0f, 1f));
        assertEquals(1f, TextureDetail.getScale(material, "Map"));
        material.setBoolean("UseTextureTransforms", true);
        assertEquals(0.5f, TextureDetail.getScale(material, "Map"), 0.0001f);
        assertEquals(1f, TextureDetail.getScale(material, "OtherMap"));

        camera.setParallelProjection(true);
        camera.setFrustum(1f, 100f, -5f, 5f, 5f, -5f);
        assertEquals(200f, TextureDetail.getPixelsPerUnit(geometry, camera), FastMath.FLT_EPSILON * 1000f);
        Image image = load("plain.ktx2", true).getImage();
        assertEquals(1, TextureDetail.getLevel(image, 1f, 200f));
        assertEquals(0, TextureDetail.getLevel(image, 0f, 200f));
        assertEquals(List.of(0, 2), List.of(TextureDetail.getLevel(image, 1f, 600f),
                TextureDetail.getLevel(image, 1f, 100f)));
    }
}
