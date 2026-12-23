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
package com.jme3.scene;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Describes how a class of spatials customizes scene updates, and thereby which
 * threads may update its instances.
 */
final class SpatialUpdateTraits {

    private static final Set<String> GEOMETRIC_METHODS = new HashSet<>(Arrays.asList(
            "updateGeometricState", "updateWorldBound", "updateWorldTransforms", "updateWorldLightList",
            "updateMatParamOverrides", "getWorldBound", "computeWorldMatrix",
            "onTransformChange", "onBoundChange"));

    /**
     * In a native image, methods are only visible to reflection if registered.
     */
    private static final boolean REFLECTION_INCOMPLETE
            = System.getProperty("org.graalvm.nativeimage.imagecode") != null;

    private static final ConcurrentMap<Class<?>, SpatialUpdateTraits> CACHE = new ConcurrentHashMap<>();

    /**
     * True if updateLogicalState() is overridden.
     */
    final boolean customLogicalUpdate;
    /**
     * True if all overrides of updateLogicalState() are declared safe.
     */
    final boolean logicalUpdateSafe;
    /**
     * True if updateGeometricState() is overridden.
     */
    final boolean customGeometricUpdate;
    /**
     * True if everything that is overridden and used by updateGeometricState()
     * is declared safe.
     */
    final boolean geometricUpdateSafe;

    private SpatialUpdateTraits(Class<?> type) {
        boolean customLogical = false;
        boolean logicalSafe = true;
        boolean customGeometric = false;
        boolean geometricSafe = true;

        for (Class<?> c = type; !isBase(c); c = c.getSuperclass()) {
            boolean declaredSafe = c.isAnnotationPresent(ParallelUpdateSafe.class);
            if (REFLECTION_INCOMPLETE && !declaredSafe) {
                customLogical = true;
                logicalSafe = false;
                customGeometric = true;
                geometricSafe = false;
                break;
            }
            for (Method method : c.getDeclaredMethods()) {
                String name = method.getName();
                if (name.equals("updateLogicalState")) {
                    customLogical = true;
                    logicalSafe &= declaredSafe;
                } else if (GEOMETRIC_METHODS.contains(name)) {
                    customGeometric |= name.equals("updateGeometricState");
                    geometricSafe &= declaredSafe;
                }
            }
        }

        customLogicalUpdate = customLogical;
        logicalUpdateSafe = logicalSafe;
        customGeometricUpdate = customGeometric;
        geometricUpdateSafe = geometricSafe;
    }

    static SpatialUpdateTraits of(Class<?> type) {
        SpatialUpdateTraits traits = CACHE.get(type);
        if (traits == null) {
            traits = new SpatialUpdateTraits(type);
            CACHE.put(type, traits);
        }
        return traits;
    }

    private static boolean isBase(Class<?> type) {
        return type == Node.class || type == Geometry.class || type == Spatial.class;
    }
}
