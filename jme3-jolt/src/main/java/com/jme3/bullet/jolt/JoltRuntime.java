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
package com.jme3.bullet.jolt;

import com.github.stephengold.joltjni.JobSystem;
import com.github.stephengold.joltjni.JobSystemThreadPool;
import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.JoltPhysicsObject;
import com.jme3.system.JmeSystem;
import com.jme3.system.NativeLibraryLoader;
import com.jme3.system.Platform;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads the Jolt Physics native library and owns the worker threads, which all
 * physics spaces share.
 */
public final class JoltRuntime {

    private static final Logger logger = Logger.getLogger(JoltRuntime.class.getName());
    private static final String LIBRARY_NAME = "joltjni";
    private static boolean initialized = false;
    private static JobSystemThreadPool jobSystem;
    private static int maxBodies = 65536;
    private static int numThreads = Math.max(0, Runtime.getRuntime().availableProcessors() - 1);

    private JoltRuntime() {
    }

    /**
     * Loads and initializes the native library. Does nothing after the first
     * successful call.
     */
    public static synchronized void initialize() {
        if (initialized) {
            return;
        }
        if (JmeSystem.getPlatform().getOs() == Platform.Os.Android) {
            System.loadLibrary(LIBRARY_NAME);
        } else {
            DesktopLibrary.load();
        }

        // Native objects are freed once their Java objects are unreachable.
        JoltPhysicsObject.startCleaner();
        Jolt.registerDefaultAllocator();
        Jolt.installDefaultAssertCallback();
        Jolt.installDefaultTraceCallback();
        if (!Jolt.newFactory()) {
            throw new IllegalStateException("Jolt Physics could not create its type factory.");
        }
        Jolt.registerTypes();
        initialized = true;
        logger.log(Level.INFO, "Jolt Physics {0}, {1} worker threads",
                new Object[]{Jolt.versionString(), numThreads});
    }

    /**
     * Returns the job system that runs the simulation.
     *
     * @return the shared instance (not null)
     */
    public static synchronized JobSystem getJobSystem() {
        if (jobSystem == null) {
            initialize();
            jobSystem = new JobSystemThreadPool(
                    Jolt.cMaxPhysicsJobs, Jolt.cMaxPhysicsBarriers, numThreads);
        }
        return jobSystem;
    }

    /**
     * Returns how many objects a new physics space can hold.
     *
     * @return the maximum number of bodies (&gt;0)
     */
    public static synchronized int getMaxBodies() {
        return maxBodies;
    }

    /**
     * Alters how many objects a physics space can hold, and with it the number
     * of contacts. Doesn't affect physics spaces that exist already.
     *
     * @param count the desired maximum number of bodies (&gt;0, default=65536)
     */
    public static synchronized void setMaxBodies(int count) {
        if (count <= 0 || count > (1 << 23)) {
            throw new IllegalArgumentException("The maximum number of bodies must be between 1 and 8388608.");
        }
        maxBodies = count;
    }

    /**
     * Returns the number of worker threads. The thread that updates a physics
     * space works too, and is not included.
     *
     * @return the number of threads (&ge;0)
     */
    public static synchronized int getNumThreads() {
        return numThreads;
    }

    /**
     * Alters the number of worker threads for all physics spaces. The result of
     * a simulation doesn't depend on it. Must not be called while a physics
     * space is updating.
     *
     * @param count the desired number of threads, in addition to the one that
     * updates a physics space (&ge;0, default=number of processors - 1)
     */
    public static synchronized void setNumThreads(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("The number of threads can't be negative.");
        }
        numThreads = count;
        if (jobSystem != null) {
            jobSystem.setNumThreads(count);
        }
    }

    /**
     * Keeps the desktop classes away from Android.
     */
    private static final class DesktopLibrary {

        static void load() {
            String suffix = "/com/github/stephengold/";
            register(Platform.Linux64, "linux/x86-64" + suffix + "libjoltjni.so");
            register(Platform.Linux_ARM64, "linux/aarch64" + suffix + "libjoltjni.so");
            register(Platform.Windows64, "windows/x86-64" + suffix + "joltjni.dll");
            register(Platform.Windows_ARM64, "windows/aarch64" + suffix + "joltjni.dll");
            register(Platform.MacOSX64, "osx/x86-64" + suffix + "libjoltjni.dylib");
            register(Platform.MacOSX_ARM64, "osx/aarch64" + suffix + "libjoltjni.dylib");
            NativeLibraryLoader.loadNativeLibrary(LIBRARY_NAME, true);
        }

        private static void register(Platform platform, String path) {
            NativeLibraryLoader.registerNativeLibrary(LIBRARY_NAME, platform, path);
        }
    }
}
