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
package com.jme3.asset;

import com.jme3.renderer.RenderManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Loads assets on background threads and hands them over to the application
 * thread. Each {@link DesktopAssetManager} has one, see
 * {@link DesktopAssetManager#getBackgroundLoader()}. Applications normally use
 * {@link AssetManager#loadAssetAsync(com.jme3.asset.AssetKey, float)} instead, and
 * only need this class to change the settings.
 *
 * <p>Loading often waits for the disk or the network. It has its own few
 * threads, so that it never blocks threads that are needed to finish a frame.
 * They are started when needed and end after some seconds without work.
 */
public final class BackgroundAssetLoader {

    private static final AtomicInteger nextThreadId = new AtomicInteger();
    /**
     * The job which the current thread is working on.
     */
    private static final ThreadLocal<Job> currentJob = new ThreadLocal<>();

    private final AssetManager assetManager;
    private final ThreadPoolExecutor threads;

    // Guarded by "lock"
    private final Object lock = new Object();
    private final TreeSet<Job> waiting = new TreeSet<>();
    private final Map<SharedKey, Job> sharedJobs = new HashMap<>();
    private long nextJobId;

    /**
     * Requests whose stage has changed, on their way to the application thread.
     */
    private final ConcurrentLinkedQueue<AssetRequest<?>> delivery = new ConcurrentLinkedQueue<>();
    /**
     * Only used by the application thread.
     */
    private final List<AssetRequest<?>> uploading = new ArrayList<>();

    private volatile long uploadBytesPerFrame = 16L * 1024L * 1024L;
    private volatile long uploadNanosPerFrame = 2_000_000L;

    BackgroundAssetLoader(AssetManager assetManager) {
        this.assetManager = assetManager;
        int cores = Runtime.getRuntime().availableProcessors();
        int numThreads = Math.max(1, Math.min(4, cores / 4));
        threads = new ThreadPoolExecutor(numThreads, numThreads, 10L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> {
                    Thread thread = new Thread(task, "jME3-assetloader-" + nextThreadId.getAndIncrement());
                    thread.setDaemon(true);
                    thread.setPriority(Thread.MIN_PRIORITY);
                    return thread;
                });
        threads.allowCoreThreadTimeOut(true);
    }

    /**
     * Identifies loads that can be shared. Asset keys of different classes may
     * be equal to each other although they load different things.
     */
    static final class SharedKey {

        private final AssetKey<?> key;

        SharedKey(AssetKey<?> key) {
            // Some loaders modify the key, which would change its hash code.
            this.key = key.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof SharedKey
                    && key.getClass() == ((SharedKey) other).key.getClass()
                    && key.equals(((SharedKey) other).key);
        }

        @Override
        public int hashCode() {
            return key.hashCode();
        }
    }

    /**
     * Loads one asset for one or more requests.
     */
    static final class Job implements Comparable<Job> {

        private final AssetKey<?> key;
        private final long id;

        // Guarded by the lock of the loader
        private float priority;
        /**
         * null if the job can't be shared (any more)
         */
        private SharedKey sharedKey;
        private final List<AssetRequest<?>> requests = new ArrayList<>(1);
        private AssetRequest<?> current;
        /**
         * The asset of a shared job without a cache. Only used by the thread
         * that runs the job.
         */
        private Object uncachedAsset;

        private volatile boolean cancelled;
        /**
         * True if loading was stopped by an exception. Only used by the thread
         * that runs the job.
         */
        private boolean stopped;
        // Only written by the thread that runs the job
        private volatile int found;
        private volatile int finished;
        private volatile float progress;

        Job(AssetKey<?> key, long id) {
            this.key = key;
            this.id = id;
        }

        float getProgress() {
            return progress;
        }

        private void updateProgress() {
            // Never goes back, although more files are found over time.
            progress = Math.max(progress, (float) finished / Math.max(1, found));
        }

        /**
         * Highest priority first, then in the order of the requests.
         */
        @Override
        public int compareTo(Job other) {
            int result = Float.compare(other.priority, priority);
            return result != 0 ? result : Long.compare(id, other.id);
        }
    }

    /**
     * Sets how many assets can be loaded at the same time.
     *
     * @param numThreads the number of threads (at least 1, default=a quarter of
     * the processor cores, but at least 1 and at most 4)
     */
    public void setNumThreads(int numThreads) {
        if (numThreads < 1) {
            throw new IllegalArgumentException("At least one thread is required");
        }
        synchronized (threads) {
            if (numThreads > threads.getMaximumPoolSize()) {
                threads.setMaximumPoolSize(numThreads);
                threads.setCorePoolSize(numThreads);
            } else {
                threads.setCorePoolSize(numThreads);
                threads.setMaximumPoolSize(numThreads);
            }
        }
    }

    /**
     * @return the number of assets that can be loaded at the same time
     */
    public int getNumThreads() {
        return threads.getMaximumPoolSize();
    }

    /**
     * Limits the uploads to the GPU in each frame. The next texture or buffer is
     * started only while both limits are kept. At least one is uploaded in
     * each frame, and it is not divided, so a single large texture can exceed
     * the limits.
     *
     * @param bytes the maximum number of bytes (at least 1, default=16 MiB)
     * @param milliseconds the maximum time in milliseconds (&gt;0, default=2)
     */
    public void setUploadLimit(long bytes, float milliseconds) {
        if (bytes < 1L || !(milliseconds > 0f)) {
            throw new IllegalArgumentException("The limits must be positive");
        }
        uploadBytesPerFrame = bytes;
        uploadNanosPerFrame = (long) (milliseconds * 1_000_000.0);
    }

    <T> AssetRequest<T> load(AssetKey<T> key, float priority) {
        if (key == null) {
            throw new IllegalArgumentException("key cannot be null");
        }
        AssetRequest.checkPriority(priority);

        AssetRequest<T> request = new AssetRequest<>(key, priority, this);
        SharedKey sharedKey = key.isLoadShared() ? new SharedKey(key) : null;
        synchronized (lock) {
            Job job = sharedKey == null ? null : sharedJobs.get(sharedKey);
            if (job != null) {
                job.requests.add(request);
                request.job = job;
                updatePriority(job);
                return request;
            }
            job = new Job(key, nextJobId++);
            job.priority = priority;
            job.sharedKey = sharedKey;
            job.requests.add(request);
            request.job = job;
            if (sharedKey != null) {
                sharedJobs.put(sharedKey, job);
            }
            waiting.add(job);
        }
        threads.execute(this::runNext);
        return request;
    }

    private void updatePriority(Job job) {
        float priority = Float.NEGATIVE_INFINITY;
        for (AssetRequest<?> request : job.requests) {
            priority = Math.max(priority, request.getPriority());
        }
        if (priority != job.priority) {
            // Must not change while the job is part of the sorted set
            boolean isWaiting = waiting.remove(job);
            job.priority = priority;
            if (isWaiting) {
                waiting.add(job);
            }
        }
    }

    void priorityChanged(AssetRequest<?> request) {
        synchronized (lock) {
            if (request.job != null && waiting.contains(request.job)) {
                updatePriority(request.job);
            }
        }
    }

    void cancelled(AssetRequest<?> request) {
        synchronized (lock) {
            Job job = request.job;
            if (job == null) {
                return;
            }
            request.job = null;
            job.requests.remove(request);
            if (job.current == request) {
                job.current = null;
            }
            if (!job.requests.isEmpty()) {
                updatePriority(job);
            } else if (job.current == null) {
                job.cancelled = true;
                waiting.remove(job);
                close(job);
            }
        }
    }

    /**
     * Later requests for the same key get a new job.
     */
    private void close(Job job) {
        if (job.sharedKey != null) {
            sharedJobs.remove(job.sharedKey);
            job.sharedKey = null;
        }
    }

    private void runNext() {
        Job job;
        synchronized (lock) {
            // Can be empty, if a job was cancelled or done by another thread
            job = waiting.pollFirst();
        }
        if (job != null) {
            run(job);
        }
    }

    /**
     * Loads the asset on the current thread if that has not begun yet.
     */
    void runIfWaiting(AssetRequest<?> request) {
        Job job;
        synchronized (lock) {
            job = request.job;
            if (job == null || !waiting.remove(job)) {
                return;
            }
        }
        run(job);
    }

    private void run(Job job) {
        Job outerJob = currentJob.get();
        currentJob.set(job);
        try {
            for (AssetRequest<?> request; (request = nextRequest(job)) != null;) {
                load(job, request);
            }
        } catch (Throwable ex) {
            // Includes errors such as running out of memory. If they weren't
            // reported, the application would wait for the asset forever.
            List<AssetRequest<?>> failed;
            synchronized (lock) {
                close(job);
                failed = new ArrayList<>(job.requests);
                if (job.current != null) {
                    failed.add(0, job.current);
                }
                job.requests.clear();
                job.current = null;
                for (AssetRequest<?> request : failed) {
                    request.job = null;
                }
            }
            for (AssetRequest<?> request : failed) {
                request.failed(ex);
            }
        } finally {
            if (outerJob == null) {
                currentJob.remove();
            } else {
                currentJob.set(outerJob);
            }
        }
    }

    private AssetRequest<?> nextRequest(Job job) {
        synchronized (lock) {
            if (job.current != null) {
                job.current.job = null;
                job.current = null;
            }
            if (job.requests.isEmpty()) {
                close(job);
                return null;
            }
            job.current = job.requests.remove(0);
            return job.current;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> void load(Job job, AssetRequest<T> request) {
        T asset = (T) job.uncachedAsset;
        if (asset == null) {
            // From the second request on, this gets the asset from the cache
            // and makes a clone if necessary.
            asset = assetManager.loadAsset(request.getKey());
            if (request.getKey().getCacheType() == null) {
                job.uncachedAsset = asset;
            }
        }
        request.loaded(asset, AssetUpload.create(asset));
    }

    /**
     * Called by the asset manager for each asset, including those that another
     * asset depends on. Stops the current job if it is no longer needed.
     */
    static void assetRequested() {
        Job job = currentJob.get();
        if (job != null) {
            if (job.cancelled) {
                job.stopped = true;
                throw new CancellationException("No longer needed: " + job.key);
            }
            job.found++;
        }
    }

    /**
     * Called by the asset manager after a loader has returned an asset. Some
     * loaders continue without a part that can't be loaded. If the reason is that
     * the job was stopped, the incomplete asset must not get into the cache.
     */
    static void checkNotStopped() {
        Job job = currentJob.get();
        if (job != null && job.stopped) {
            throw new CancellationException("No longer needed: " + job.key);
        }
    }

    /**
     * Called by the asset manager after an asset was loaded or has failed.
     */
    static void assetFinished() {
        Job job = currentJob.get();
        if (job != null) {
            job.finished++;
            job.updateProgress();
        }
    }

    void deliverLater(AssetRequest<?> request) {
        delivery.add(request);
    }

    /**
     * Uploads loaded assets and calls the callbacks. Must be called once per
     * frame on the application thread.
     *
     * @param renderManager used for the upload, or null to skip it
     */
    void update(RenderManager renderManager) {
        // Callbacks can add new requests. They have to wait for the next frame.
        for (int i = delivery.size(); i > 0; i--) {
            AssetRequest<?> request = delivery.poll();
            if (request.getUpload() != null && renderManager != null) {
                uploading.add(request);
            } else {
                request.uploaded();
                request.runCallbacks();
            }
        }

        if (uploading.isEmpty() || renderManager == null) {
            return;
        }
        long start = System.nanoTime();
        long bytes = 0L;
        do {
            AssetRequest<?> request = nextUpload();
            if (request == null) {
                return;
            }
            AssetUpload upload = request.getUpload();
            try {
                if (!upload.isFinished()) {
                    bytes += upload.uploadNext(renderManager);
                }
            } catch (RuntimeException ex) {
                uploading.remove(request);
                request.failed(ex);
                continue;
            }
            if (upload.isFinished()) {
                uploading.remove(request);
                request.uploaded();
                request.runCallbacks();
            }
        } while (bytes < uploadBytesPerFrame && System.nanoTime() - start < uploadNanosPerFrame);
    }

    /**
     * @return the most important request, or null if there is none
     */
    private AssetRequest<?> nextUpload() {
        AssetRequest<?> next = null;
        for (int i = uploading.size() - 1; i >= 0; i--) {
            AssetRequest<?> request = uploading.get(i);
            if (request.getUpload() == null) {
                uploading.remove(i); // cancelled
            } else if (next == null || request.getPriority() >= next.getPriority()) {
                next = request;
            }
        }
        return next;
    }
}
