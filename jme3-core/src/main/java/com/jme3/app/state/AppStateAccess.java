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
package com.jme3.app.state;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Collects what a {@link ParallelAppState} uses during its update.
 *
 * <p>Resources are identified by arbitrary objects. Two of them are the same if
 * they are equal. In addition, a class stands for all its instances, including
 * those of subclasses. If one of two states uses an interface, and an object
 * could be an instance of both types, they are treated as the same. Every state implicitly writes to itself, so to use the
 * data of another state, it is enough to declare a read of its class:
 *
 * <pre>access.reads(WeatherState.class).writes(windField);</pre>
 *
 * <p>Any number of states can read a resource at the same time, but nothing else
 * uses it while a state writes to it.
 */
public final class AppStateAccess {

    /**
     * Stands for the scenes of the application's viewports: all spatials
     * attached to them, with their controls and lights. Reading includes world
     * transforms and bounds.
     */
    public static final Object SCENE = new Object() {
        @Override
        public String toString() {
            return "SCENE";
        }
    };

    private final List<Object> reads = new ArrayList<>();
    private final List<Object> writes = new ArrayList<>();
    private boolean mainThread = false;

    AppStateAccess(AppState state) {
        writes.add(state);
    }

    /**
     * Declares resources that are used but not modified.
     *
     * @param resources objects or classes that identify the resources
     * @return this
     */
    public AppStateAccess reads(Object... resources) {
        Collections.addAll(reads, resources);
        return this;
    }

    /**
     * Declares resources that are modified, and possibly read.
     *
     * @param resources objects or classes that identify the resources
     * @return this
     */
    public AppStateAccess writes(Object... resources) {
        Collections.addAll(writes, resources);
        return this;
    }

    /**
     * Declares that the update has to run on the main thread. Other states can
     * still run at the same time on other threads.
     *
     * @return this
     */
    public AppStateAccess mainThread() {
        mainThread = true;
        return this;
    }

    boolean isMainThread() {
        return mainThread;
    }

    boolean readsScene() {
        return containsMatch(reads, SCENE);
    }

    boolean writesScene() {
        return containsMatch(writes, SCENE);
    }

    boolean conflictsWith(AppStateAccess other) {
        return overlap(writes, other.writes) || overlap(writes, other.reads) || overlap(reads, other.writes);
    }

    private static boolean overlap(List<Object> a, List<Object> b) {
        for (Object resource : a) {
            if (containsMatch(b, resource)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsMatch(List<Object> resources, Object resource) {
        for (Object candidate : resources) {
            if (matches(candidate, resource)) {
                return true;
            }
        }
        return false;
    }

    private static boolean canHaveCommonInstance(Class<?> a, Class<?> b) {
        return a.isAssignableFrom(b) || b.isAssignableFrom(a)
                // Some subclass of one can implement the other.
                || a.isInterface() && !Modifier.isFinal(b.getModifiers())
                || b.isInterface() && !Modifier.isFinal(a.getModifiers());
    }

    private static boolean matches(Object a, Object b) {
        if (a instanceof Class && b instanceof Class) {
            return canHaveCommonInstance((Class<?>) a, (Class<?>) b);
        }
        return a.equals(b)
                || a instanceof Class && ((Class<?>) a).isInstance(b)
                || b instanceof Class && ((Class<?>) b).isInstance(a);
    }
}
