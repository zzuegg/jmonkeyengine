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

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * An asset that is being loaded in the background. Returned by
 * {@link AssetManager#loadAssetAsync(com.jme3.asset.AssetKey, float)}.
 *
 * <p>A request goes through two stages. It is {@link #isDone() done} when the
 * asset is in memory, and {@link #isReady() ready} when the textures, meshes
 * and shaders it uses have also been sent to the GPU. The upload is spread over
 * several frames, so an asset which is attached to the scene once it is ready
 * does not cause a pause.
 *
 * <pre>
 * assetManager.loadModelAsync("Models/Tank/tank.j3o")
 *         .onReady(tank -&gt; rootNode.attachChild(tank));
 * </pre>
 *
 * <p>All methods may be called from any thread. The {@link #onReady onReady} and
 * {@link #onFailed onFailed} callbacks run on the application thread.
 *
 * @param <T> the type of the asset
 */
public final class AssetRequest<T> implements Future<T> {

    private static final Logger logger = Logger.getLogger(AssetRequest.class.getName());

    private enum Stage {
        Loading, Loaded, Ready, Failed, Cancelled
    }

    /**
     * The share of the progress that is assigned to loading. The rest is for
     * the upload to the GPU.
     */
    private static final float LOAD_SHARE = 0.8f;

    private final AssetKey<T> key;
    /**
     * null if the asset was loaded immediately, without a background loader
     */
    private final BackgroundAssetLoader loader;
    private volatile float priority;

    // Written by the loader, while holding the loader's lock.
    volatile BackgroundAssetLoader.Job job;

    private Stage stage = Stage.Loading;
    private T asset;
    private Throwable failure;
    private AssetUpload upload;
    private List<Consumer<? super T>> readyCallbacks;
    private List<Consumer<? super Throwable>> failedCallbacks;

    AssetRequest(AssetKey<T> key, float priority, BackgroundAssetLoader loader) {
        this.key = key;
        this.priority = priority;
        this.loader = loader;
    }

    /**
     * Loads an asset immediately, for asset managers which have no background
     * loader.
     */
    static <T> AssetRequest<T> loadNow(AssetManager assetManager, AssetKey<T> key, float priority) {
        AssetRequest<T> request = new AssetRequest<>(key, priority, null);
        try {
            request.asset = assetManager.loadAsset(key);
            request.stage = Stage.Ready;
        } catch (RuntimeException ex) {
            request.failure = ex;
            request.stage = Stage.Failed;
        }
        return request;
    }

    /**
     * @return the key of the requested asset
     */
    public AssetKey<T> getKey() {
        return key;
    }

    /**
     * @return the current priority
     * @see #setPriority(float)
     */
    public float getPriority() {
        return priority;
    }

    /**
     * Changes the order in which waiting requests are handled. Requests with a
     * higher priority are loaded and uploaded first. Has no effect on an asset
     * whose loading has already begun, except for the order of its upload.
     *
     * <p>This is fast enough to be called every frame, for example to sort the
     * parts of a large world by their distance to the camera.
     *
     * @param priority the new priority, not NaN (default=0)
     */
    public void setPriority(float priority) {
        checkPriority(priority);
        if (this.priority == priority) {
            return;
        }
        this.priority = priority;
        if (loader != null) {
            loader.priorityChanged(this);
        }
    }

    static void checkPriority(float priority) {
        if (Float.isNaN(priority)) {
            throw new IllegalArgumentException("priority cannot be NaN");
        }
    }

    /**
     * Returns the estimated progress. The files that an asset depends on are only
     * found while it is being loaded, so this is not proportional to time. It
     * is suited for a progress bar.
     *
     * @return the progress, from 0 (waiting) to 1 (ready, failed or cancelled)
     */
    public float getProgress() {
        BackgroundAssetLoader.Job currentJob;
        synchronized (this) {
            switch (stage) {
                case Loading:
                    currentJob = job;
                    break;
                case Loaded:
                    float uploaded = upload == null ? 0f : upload.getProgress();
                    return LOAD_SHARE + (1f - LOAD_SHARE) * uploaded;
                default:
                    return 1f;
            }
        }
        return currentJob == null ? 0f : LOAD_SHARE * currentJob.getProgress();
    }

    /**
     * Tests whether loading has ended: the asset is in memory, or it failed to
     * load, or the request was cancelled. {@link #get()} does not wait then.
     *
     * @return true if loading has ended
     */
    @Override
    public synchronized boolean isDone() {
        return stage != Stage.Loading;
    }

    /**
     * Tests whether the asset is loaded and was sent to the GPU.
     *
     * @return true if the asset can be used without a pause
     */
    public synchronized boolean isReady() {
        return stage == Stage.Ready;
    }

    /**
     * @return true if the asset could not be loaded or uploaded
     */
    public synchronized boolean isFailed() {
        return stage == Stage.Failed;
    }

    @Override
    public synchronized boolean isCancelled() {
        return stage == Stage.Cancelled;
    }

    /**
     * Gives up this request. No callback is called afterwards. Loading stops,
     * unless another request needs the same asset. If the asset is currently
     * being loaded, it stops at the next file that the asset depends on.
     *
     * @return false if the request had already been ready, failed or cancelled,
     * otherwise true
     */
    public boolean cancel() {
        synchronized (this) {
            if (stage != Stage.Loading && stage != Stage.Loaded) {
                return false;
            }
            end(Stage.Cancelled);
            close(asset);
            asset = null;
        }
        if (loader != null) {
            loader.cancelled(this);
        }
        return true;
    }

    /**
     * Same as {@link #cancel()}.
     *
     * @param mayInterruptIfRunning ignored. Threads are never interrupted,
     * because that can close files which are in use by other loads.
     */
    @Override
    public boolean cancel(boolean mayInterruptIfRunning) {
        return cancel();
    }

    /**
     * Returns the asset, and waits for it to be loaded if necessary. If loading
     * has not begun yet, the asset is loaded on the calling thread. This does not
     * wait for the upload to the GPU, so it can be used on the application
     * thread.
     *
     * @return the asset
     * @throws CancellationException if the request was cancelled
     * @throws ExecutionException if the asset could not be loaded
     * @throws InterruptedException if interrupted while waiting
     */
    @Override
    public T get() throws InterruptedException, ExecutionException {
        if (loader != null && !isDone()) {
            loader.runIfWaiting(this);
        }
        synchronized (this) {
            while (stage == Stage.Loading) {
                wait();
            }
            return result();
        }
    }

    @Override
    public synchronized T get(long timeout, TimeUnit unit)
            throws InterruptedException, ExecutionException, TimeoutException {
        long end = System.nanoTime() + unit.toNanos(timeout);
        while (stage == Stage.Loading) {
            long nanos = end - System.nanoTime();
            if (nanos <= 0L) {
                throw new TimeoutException();
            }
            TimeUnit.NANOSECONDS.timedWait(this, nanos);
        }
        return result();
    }

    private T result() throws ExecutionException {
        if (stage == Stage.Cancelled) {
            throw new CancellationException("Request was cancelled: " + key);
        }
        if (stage == Stage.Failed) {
            throw new ExecutionException(failure);
        }
        return asset;
    }

    /**
     * Calls the given function once the asset is {@link #isReady() ready}. It
     * runs on the application thread. If the asset is ready already, it runs
     * at the beginning of the next frame.
     *
     * @param callback receives the asset (not null)
     * @return this request
     */
    public AssetRequest<T> onReady(Consumer<? super T> callback) {
        synchronized (this) {
            if (loader != null || stage != Stage.Ready) {
                if (readyCallbacks == null) {
                    readyCallbacks = new ArrayList<>(2);
                }
                readyCallbacks.add(callback);
                if (stage == Stage.Ready) {
                    loader.deliverLater(this);
                }
                return this;
            }
        }
        callback.accept(asset);
        return this;
    }

    /**
     * Calls the given function if the asset can't be loaded or uploaded. It runs
     * on the application thread. Failures are written to the log if
     * there is no such function.
     *
     * @param callback receives the reason (not null)
     * @return this request
     */
    public AssetRequest<T> onFailed(Consumer<? super Throwable> callback) {
        synchronized (this) {
            if (loader != null || stage != Stage.Failed) {
                if (failedCallbacks == null) {
                    failedCallbacks = new ArrayList<>(2);
                }
                failedCallbacks.add(callback);
                if (stage == Stage.Failed) {
                    loader.deliverLater(this);
                }
                return this;
            }
        }
        callback.accept(failure);
        return this;
    }

    /**
     * Called on the loading thread.
     */
    void loaded(T value, AssetUpload upload) {
        synchronized (this) {
            if (stage != Stage.Loading) {
                close(value);
                return;
            }
            this.asset = value;
            this.upload = upload;
            end(Stage.Loaded);
        }
        loader.deliverLater(this);
    }

    /**
     * Closes an asset that nobody else can have, such as an audio stream.
     */
    private void close(T value) {
        if (value instanceof Closeable && key.getCacheType() == null && !key.isLoadShared()) {
            try {
                ((Closeable) value).close();
            } catch (IOException ex) {
                logger.log(Level.WARNING, "Failed to close " + key, ex);
            }
        }
    }

    /**
     * Called on any thread.
     */
    void failed(Throwable reason) {
        synchronized (this) {
            if (stage != Stage.Loading && stage != Stage.Loaded) {
                return;
            }
            failure = reason;
            asset = null;
            end(Stage.Failed);
            if (failedCallbacks == null) {
                logger.log(Level.WARNING, "Failed to load in the background: " + key, reason);
            }
        }
        loader.deliverLater(this);
    }

    synchronized void uploaded() {
        if (stage == Stage.Loaded) {
            end(Stage.Ready);
        }
    }

    private void end(Stage newStage) {
        stage = newStage;
        if (newStage != Stage.Loaded) {
            upload = null;
        }
        notifyAll();
    }

    /**
     * @return the remaining upload, or null if there is nothing to upload
     */
    synchronized AssetUpload getUpload() {
        return stage == Stage.Loaded ? upload : null;
    }

    /**
     * Calls the callbacks that are due, and forgets them. Must be called on the
     * application thread.
     */
    void runCallbacks() {
        List<Consumer<? super T>> ready = null;
        List<Consumer<? super Throwable>> failed = null;
        synchronized (this) {
            if (stage == Stage.Ready) {
                ready = readyCallbacks;
                readyCallbacks = null;
            } else if (stage == Stage.Failed) {
                failed = failedCallbacks;
                failedCallbacks = null;
            }
        }
        if (ready != null) {
            for (Consumer<? super T> callback : ready) {
                callback.accept(asset);
            }
        }
        if (failed != null) {
            for (Consumer<? super Throwable> callback : failed) {
                callback.accept(failure);
            }
        }
    }

    @Override
    public synchronized String toString() {
        return "AssetRequest[" + key + ", " + stage + "]";
    }
}
