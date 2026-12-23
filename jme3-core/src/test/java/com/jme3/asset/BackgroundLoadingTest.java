package com.jme3.asset;

import com.jme3.asset.cache.AssetCache;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.RendererException;
import com.jme3.scene.Geometry;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link AssetManager#loadAssetAsync(com.jme3.asset.AssetKey, float)}.
 */
@Timeout(20)
public class BackgroundLoadingTest {

    /**
     * What to load for each asset name.
     */
    private static final Map<String, AssetLoader> content = new ConcurrentHashMap<>();
    private static final List<String> loaded = Collections.synchronizedList(new ArrayList<>());

    public static class TestLocator implements AssetLocator {

        @Override
        public void setRootPath(String rootPath) {
        }

        @Override
        public AssetInfo locate(AssetManager manager, AssetKey key) {
            return content.containsKey(key.getName()) ? new StreamAssetInfo(manager, key, null) : null;
        }
    }

    public static class TestLoader implements AssetLoader {

        @Override
        public Object load(AssetInfo assetInfo) throws IOException {
            loaded.add(assetInfo.getKey().getName());
            return content.get(assetInfo.getKey().getName()).load(assetInfo);
        }
    }

    private static class UncachedKey extends AssetKey<Object> {

        UncachedKey(String name) {
            super(name);
        }

        @Override
        public Class<? extends AssetCache> getCacheType() {
            return null;
        }
    }

    private DesktopAssetManager assetManager;

    @BeforeEach
    public void setUp() {
        content.clear();
        loaded.clear();
        assetManager = new DesktopAssetManager();
        assetManager.registerLocator("", TestLocator.class);
        assetManager.registerLoader(TestLoader.class, "x");
        assetManager.getBackgroundLoader().setNumThreads(1);
    }

    private static <T> AssetKey<T> key(String name) {
        return new AssetKey<>(name);
    }

    /**
     * Occupies the only loading thread until the latch is released.
     */
    private CountDownLatch blockLoadingThread() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        content.put("block.x", info -> {
            started.countDown();
            await(release);
            return "block";
        });
        assetManager.loadAssetAsync(key("block.x"), Float.POSITIVE_INFINITY);
        started.await();
        return release;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Image image(int size) {
        return new Image(Image.Format.RGBA8, size, size, BufferUtils.createByteBuffer(size * size * 4),
                null, ColorSpace.sRGB);
    }

    @Test
    public void testLoadsOnOtherThreadAndCallsBackInUpdate() throws Exception {
        AtomicReference<Thread> loadThread = new AtomicReference<>();
        content.put("a.x", info -> {
            loadThread.set(Thread.currentThread());
            return "A";
        });
        CountDownLatch release = blockLoadingThread();
        AssetRequest<String> request = assetManager.loadAssetAsync(key("a.x"));
        List<String> ready = new ArrayList<>();
        request.onReady(ready::add).onFailed(ex -> ready.add("failed"));
        assertFalse(request.isDone());
        assertEquals(0f, request.getProgress());
        assertThrows(TimeoutException.class, () -> request.get(1, TimeUnit.MILLISECONDS));

        release.countDown();
        assertEquals("A", request.get(10, TimeUnit.SECONDS));
        assertNotSame(Thread.currentThread(), loadThread.get());
        assertTrue(ready.isEmpty());
        assertFalse(request.isReady());

        waitUntilReady(request, null);
        assertEquals(Arrays.asList("A"), ready);
        assertEquals(1f, request.getProgress());
        assertFalse(request.cancel());

        // A late callback is also called, once
        request.onReady(ready::add);
        assetManager.updateAsyncLoading(null);
        assetManager.updateAsyncLoading(null);
        assertEquals(Arrays.asList("A", "A"), ready);
    }

    private void waitUntilReady(AssetRequest<?> request, RenderManager renderManager)
            throws InterruptedException {
        while (!request.isReady()) {
            assetManager.updateAsyncLoading(renderManager);
            Thread.sleep(1L);
        }
    }

    @Test
    public void testPriorityOrder() throws Exception {
        for (String name : new String[]{"a.x", "b.x", "c.x", "d.x"}) {
            content.put(name, info -> name);
        }
        CountDownLatch release = blockLoadingThread();
        List<AssetRequest<?>> requests = new ArrayList<>();
        requests.add(assetManager.loadAssetAsync(key("a.x"), 1f));
        requests.add(assetManager.loadAssetAsync(key("b.x"), 1f));
        requests.add(assetManager.loadAssetAsync(key("c.x"), 5f));
        AssetRequest<?> last = assetManager.loadAssetAsync(key("d.x"), -5f);
        requests.add(last);
        last.setPriority(10f);
        requests.get(2).setPriority(0f);

        release.countDown();
        for (AssetRequest<?> request : requests) {
            request.get(10, TimeUnit.SECONDS);
        }
        assertEquals(Arrays.asList("block.x", "d.x", "a.x", "b.x", "c.x"), loaded);
        assertThrows(IllegalArgumentException.class, () -> last.setPriority(Float.NaN));
    }

    @Test
    public void testEqualKeysShareOneLoad() throws Exception {
        content.put("m.x", info -> new Geometry("m", new Box(1f, 1f, 1f)));
        content.put("u.x", info -> new Object());
        CountDownLatch release = blockLoadingThread();
        AssetRequest<?> model1 = assetManager.loadAssetAsync(new ModelKey("m.x"));
        AssetRequest<?> model2 = assetManager.loadAssetAsync(new ModelKey("m.x"));
        AssetRequest<?> cancelled = assetManager.loadAssetAsync(new ModelKey("m.x"));
        AssetRequest<?> uncached1 = assetManager.loadAssetAsync(new UncachedKey("u.x"));
        AssetRequest<?> uncached2 = assetManager.loadAssetAsync(new UncachedKey("u.x"));
        assertTrue(cancelled.cancel());
        release.countDown();

        Geometry geometry1 = (Geometry) model1.get();
        Geometry geometry2 = (Geometry) model2.get();
        assertNotSame(geometry1, geometry2);
        assertSame(geometry1.getMesh(), geometry2.getMesh());
        assertEquals(1, Collections.frequency(loaded, "m.x"));
        assertThrows(CancellationException.class, cancelled::get);

        assertNotSame(uncached1.get(), uncached2.get());
        assertEquals(2, Collections.frequency(loaded, "u.x"));
    }

    /**
     * For example the parts of a large world, which must not fill the cache.
     */
    @Test
    public void testUncachedKeysCanShareOneLoad() throws Exception {
        class TileKey extends UncachedKey {

            TileKey(String name) {
                super(name);
            }

            @Override
            public boolean isLoadShared() {
                return true;
            }
        }
        content.put("t.x", info -> new Object());
        CountDownLatch release = blockLoadingThread();
        AssetRequest<?> first = assetManager.loadAssetAsync(new TileKey("t.x"));
        AssetRequest<?> cancelled = assetManager.loadAssetAsync(new TileKey("t.x"));
        AssetRequest<?> second = assetManager.loadAssetAsync(new TileKey("t.x"));
        cancelled.cancel();
        release.countDown();
        Object tile = first.get();
        assertSame(tile, second.get());
        assertEquals(1, Collections.frequency(loaded, "t.x"));

        // Nothing is kept after the load has ended
        waitUntilReady(first, null);
        waitUntilReady(second, null);
        assertNotSame(tile, assetManager.loadAssetAsync(new TileKey("t.x")).get());
    }

    @Test
    public void testCancelWaiting() throws Exception {
        content.put("a.x", info -> "A");
        CountDownLatch release = blockLoadingThread();
        AssetRequest<?> request = assetManager.loadAssetAsync(key("a.x"));
        List<Object> calls = new ArrayList<>();
        request.onReady(calls::add).onFailed(calls::add);
        assertTrue(request.cancel(true));
        assertTrue(request.isCancelled());
        assertTrue(request.isDone());
        assertFalse(request.cancel());
        AssetRequest<?> again = assetManager.loadAssetAsync(key("a.x"));
        release.countDown();
        assertEquals("A", again.get());
        assetManager.updateAsyncLoading(null);
        assertTrue(calls.isEmpty());
        assertEquals(1, Collections.frequency(loaded, "a.x"));
    }

    @Test
    public void testCancelStopsRunningLoadAtNextDependency() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        content.put("part.x", info -> "part");
        content.put("whole.x", info -> {
            if (runs.getAndIncrement() == 0) {
                started.countDown();
                await(release);
            }
            return info.getManager().loadAsset("part.x") + "!";
        });
        AssetRequest<?> request = assetManager.loadAssetAsync(key("whole.x"));
        started.await();
        assertTrue(request.cancel());
        // A new request must not be affected by the cancelled one
        AssetRequest<?> again = assetManager.loadAssetAsync(key("whole.x"));
        assertTrue(loaded.indexOf("part.x") < 0);
        release.countDown();
        assertEquals("part!", again.get());
        assertEquals(Arrays.asList("whole.x", "whole.x", "part.x"), loaded);
    }

    /**
     * Some loaders, such as the one for J3O files, go on without a part that
     * failed to load.
     */
    @Test
    public void testCancelledLoadDoesNotLeaveIncompleteAssetInCache() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        content.put("part.x", info -> "part");
        content.put("whole.x", info -> {
            if (runs.getAndIncrement() == 0) {
                started.countDown();
                await(release);
            }
            try {
                return info.getManager().loadAsset("part.x") + "!";
            } catch (RuntimeException ex) {
                return "incomplete";
            }
        });
        AssetRequest<?> request = assetManager.loadAssetAsync(key("whole.x"));
        started.await();
        request.cancel();
        AssetRequest<?> again = assetManager.loadAssetAsync(key("whole.x"));
        release.countDown();
        assertEquals("part!", again.get());
        assertEquals("part!", assetManager.loadAsset("whole.x"));
    }

    /**
     * The DDS loader does this when it finds a cube map.
     */
    @Test
    public void testLoaderMayModifyKey() throws Exception {
        content.put("sky.x", info -> {
            ((TextureKey) info.getKey()).setTextureTypeHint(Texture.Type.CubeMap);
            Image image = image(1);
            for (int i = 1; i < 6; i++) {
                image.addData(BufferUtils.createByteBuffer(4));
            }
            return image;
        });
        for (int i = 0; i < 2; i++) {
            Texture texture = assetManager.loadAssetAsync(new TextureKey("sky.x")).get(5, TimeUnit.SECONDS);
            assertEquals(Texture.Type.CubeMap, texture.getType());
            assertSame(texture.getImage(), assetManager.loadTexture((TextureKey) texture.getKey()).getImage());
        }
    }

    @Test
    public void testCancelClosesStream() throws Exception {
        class Stream implements Closeable {

            private boolean closed;

            @Override
            public void close() {
                closed = true;
            }
        }
        Stream stream = new Stream();
        content.put("s.x", info -> stream);
        AssetRequest<?> request = assetManager.loadAssetAsync(new UncachedKey("s.x"));
        request.get();
        assertFalse(stream.closed);
        assertTrue(request.cancel());
        assertTrue(stream.closed);
    }

    @Test
    public void testFailure() throws Exception {
        content.put("bad.x", info -> {
            throw new IOException("broken");
        });
        AssetRequest<?> missing = assetManager.loadAssetAsync(key("missing.x"));
        AssetRequest<?> bad = assetManager.loadAssetAsync(key("bad.x"));
        List<Throwable> failures = new ArrayList<>();
        missing.onFailed(failures::add);
        bad.onFailed(failures::add);
        ExecutionException missingReason = assertThrows(ExecutionException.class, missing::get);
        ExecutionException badReason = assertThrows(ExecutionException.class, bad::get);
        assertInstanceOf(AssetNotFoundException.class, missingReason.getCause());
        assertInstanceOf(AssetLoadException.class, badReason.getCause());
        assertTrue(bad.isFailed());
        while (failures.size() < 2) {
            assetManager.updateAsyncLoading(null);
        }
        assertFalse(bad.isReady());
    }

    @Test
    public void testGetRunsWaitingLoadOnCallingThread() throws Exception {
        content.put("part.x", info -> "part");
        // Would never end if the only loading thread waited for itself.
        content.put("whole.x", info -> {
            try {
                return info.getManager().loadAssetAsync(key("part.x")).get() + "!";
            } catch (InterruptedException | ExecutionException ex) {
                throw new IOException(ex);
            }
        });
        assertEquals("part!", assetManager.loadAssetAsync(key("whole.x")).get(10, TimeUnit.SECONDS));
        CountDownLatch release = blockLoadingThread();
        content.put("own.x", info -> Thread.currentThread());
        assertSame(Thread.currentThread(), assetManager.loadAssetAsync(key("own.x")).get());
        release.countDown();
    }

    @Test
    public void testProgressCountsDependencies() throws Exception {
        CountDownLatch halfway = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        content.put("part.x", info -> "part");
        content.put("whole.x", info -> {
            info.getManager().loadAsset("part.x");
            halfway.countDown();
            await(release);
            return "whole";
        });
        AssetRequest<?> request = assetManager.loadAssetAsync(key("whole.x"));
        halfway.await();
        assertEquals(0.4f, request.getProgress(), 0.001f);
        release.countDown();
        request.get();
        assertEquals(0.8f, request.getProgress(), 0.001f);
    }

    @Test
    public void testThreadsLoadSameAssetOnce() throws Exception {
        content.put("a.x", info -> {
            try {
                Thread.sleep(50L);
            } catch (InterruptedException ex) {
                throw new IOException(ex);
            }
            return new Object();
        });
        List<Object> results = Collections.synchronizedList(new ArrayList<>());
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Thread thread = new Thread(() -> results.add(assetManager.loadAsset("a.x")));
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertEquals(1, loaded.size());
        assertEquals(8, results.size());
        assertEquals(1, new HashSet<>(results).size());
    }

    /**
     * Two assets which refer to each other, each loaded by its own thread.
     */
    @Test
    public void testNoDeadlockWithMutualDependency() throws Exception {
        CountDownLatch bothStarted = new CountDownLatch(2);
        ThreadLocal<Boolean> nested = ThreadLocal.withInitial(() -> false);
        for (String[] names : new String[][]{{"a.x", "b.x"}, {"b.x", "a.x"}}) {
            content.put(names[0], info -> {
                if (!nested.get()) {
                    nested.set(true);
                    bothStarted.countDown();
                    await(bothStarted);
                    info.getManager().loadAsset(names[1]);
                }
                return names[0];
            });
        }
        assetManager.getBackgroundLoader().setNumThreads(2);
        AssetRequest<?> a = assetManager.loadAssetAsync(key("a.x"));
        AssetRequest<?> b = assetManager.loadAssetAsync(key("b.x"));
        assertEquals("a.x", a.get(10, TimeUnit.SECONDS));
        assertEquals("b.x", b.get(10, TimeUnit.SECONDS));
    }

    /**
     * Counts uploads like a real renderer.
     */
    private static class CountingRenderer extends NullRenderer {

        private final List<Object> uploads = new ArrayList<>();

        @Override
        public void setTexture(int unit, Texture texture) {
            uploads.add(texture.getImage());
            texture.getImage().clearUpdateNeeded();
        }

        @Override
        public void updateBufferData(VertexBuffer buffer) {
            uploads.add(buffer);
            buffer.clearUpdateNeeded();
        }
    }

    @Test
    public void testUploadIsSpreadOverFrames() throws Exception {
        CountingRenderer renderer = new CountingRenderer();
        RenderManager renderManager = new RenderManager(renderer);
        List<AssetRequest<Texture>> requests = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            content.put(i + ".x", info -> image(16));
            AssetRequest<Texture> request = assetManager.loadAssetAsync(new TextureKey(i + ".x"), i);
            requests.add(request);
            request.get();
        }
        requests.get(1).cancel();
        // Two textures per frame
        assetManager.getBackgroundLoader().setUploadLimit(16 * 16 * 4 + 1, 1000f);

        assetManager.updateAsyncLoading(renderManager);
        assertEquals(2, renderer.uploads.size());
        assertTrue(requests.get(3).isReady());
        assertTrue(requests.get(2).isReady());
        assertFalse(requests.get(0).isReady());
        // Without a renderer, the upload waits
        assetManager.updateAsyncLoading(null);
        assertFalse(requests.get(0).isFailed());
        assetManager.updateAsyncLoading(renderManager);
        assertTrue(requests.get(0).isReady());
        assertEquals(3, renderer.uploads.size());
        assetManager.updateAsyncLoading(renderManager);
        assertEquals(3, renderer.uploads.size());
    }

    @Test
    public void testUploadsModelOnce() throws Exception {
        CountingRenderer renderer = new CountingRenderer();
        RenderManager renderManager = new RenderManager(renderer);
        Texture texture = new Texture2D(image(4));
        content.put("m.x", info -> {
            Geometry geometry = new Geometry("m", new Box(1f, 1f, 1f));
            MaterialDef def = new MaterialDef(info.getManager(), "def");
            def.addMaterialParamTexture(VarType.Texture2D, "Map", ColorSpace.sRGB, null);
            Material material = new Material(def);
            material.setTexture("Map", texture);
            geometry.setMaterial(material);
            return geometry;
        });
        AssetRequest<?> first = assetManager.loadAssetAsync(new ModelKey("m.x"));
        AssetRequest<?> second = assetManager.loadAssetAsync(new ModelKey("m.x"));
        waitUntilReady(first, renderManager);
        waitUntilReady(second, renderManager);
        int buffers = ((Geometry) first.get()).getMesh().getBufferList().size();
        assertEquals(buffers + 1, renderer.uploads.size());
        assertTrue(renderer.uploads.contains(texture.getImage()));
    }

    @Test
    public void testFailedUploadIsReported() throws Exception {
        Renderer renderer = new NullRenderer() {
            @Override
            public void setTexture(int unit, Texture texture) {
                throw new RendererException("too large");
            }
        };
        content.put("t.x", info -> image(4));
        AssetRequest<Texture> request = assetManager.loadAssetAsync(new TextureKey("t.x"));
        List<Throwable> failures = new ArrayList<>();
        request.onFailed(failures::add);
        request.get();
        assetManager.updateAsyncLoading(new RenderManager(renderer));
        assertTrue(request.isFailed());
        assetManager.updateAsyncLoading(null);
        assertEquals("too large", failures.get(0).getMessage());
    }

    /**
     * Many threads, cancellations and priorities at once. Each request must end.
     */
    @Test
    public void testStress() throws Exception {
        for (int i = 0; i < 50; i++) {
            int part = i / 5;
            content.put("part" + part + ".x", info -> new Object());
            content.put(i + ".x", info -> {
                info.getManager().loadAsset("part" + part + ".x");
                return new Geometry("g", new Box(1f, 1f, 1f));
            });
        }
        assetManager.getBackgroundLoader().setNumThreads(8);
        Random random = new Random(1);
        for (int round = 0; round < 20; round++) {
            List<AssetRequest<?>> requests = new ArrayList<>();
            AtomicInteger callbacks = new AtomicInteger();
            int cancelled = 0;
            for (int i = 0; i < 300; i++) {
                ModelKey key = new ModelKey(random.nextInt(50) + ".x");
                AssetRequest<?> request = assetManager.loadAssetAsync(key, random.nextInt(5));
                request.onReady(asset -> callbacks.incrementAndGet());
                requests.add(request);
                AssetRequest<?> other = requests.get(random.nextInt(requests.size()));
                if (random.nextInt(4) == 0) {
                    if (other.cancel()) {
                        cancelled++;
                    }
                } else {
                    other.setPriority(random.nextInt(5));
                }
            }
            for (AssetRequest<?> request : requests) {
                if (!request.isCancelled()) {
                    request.get(10, TimeUnit.SECONDS);
                }
            }
            while (callbacks.get() < 300 - cancelled) {
                assetManager.updateAsyncLoading(null);
            }
            assetManager.clearCache();
        }
        assertEquals(10L, loaded.stream().filter(name -> name.startsWith("part")).distinct().count());
    }

    @Test
    public void testDefaultMethodLoadsImmediately() throws Exception {
        content.put("a.x", info -> "A");
        AssetRequest<String> request = AssetRequest.loadNow(assetManager, key("a.x"), 0f);
        List<Object> calls = new ArrayList<>();
        request.onReady(calls::add);
        assertEquals(Arrays.asList("A"), calls);
        assertEquals("A", request.get());
        AssetRequest.loadNow(assetManager, key("missing.x"), 0f).onFailed(calls::add);
        assertEquals(2, calls.size());
    }
}
