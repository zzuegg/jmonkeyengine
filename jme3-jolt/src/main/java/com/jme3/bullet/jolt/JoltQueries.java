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

import com.github.stephengold.joltjni.AllHitCastRayCollector;
import com.github.stephengold.joltjni.AllHitCastShapeCollector;
import com.github.stephengold.joltjni.AllHitCollideShapeCollector;
import com.github.stephengold.joltjni.BodyFilter;
import com.github.stephengold.joltjni.BroadPhaseLayerFilter;
import com.github.stephengold.joltjni.CollideShapeResult;
import com.github.stephengold.joltjni.CollideShapeSettings;
import com.github.stephengold.joltjni.IgnoreMultipleBodiesFilter;
import com.github.stephengold.joltjni.ObjectLayerFilter;
import com.github.stephengold.joltjni.RMat44;
import com.github.stephengold.joltjni.RRayCast;
import com.github.stephengold.joltjni.RShapeCast;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.RayCastResult;
import com.github.stephengold.joltjni.RayCastSettings;
import com.github.stephengold.joltjni.ShapeCastResult;
import com.github.stephengold.joltjni.ShapeCastSettings;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EBackFaceMode;
import com.github.stephengold.joltjni.readonly.ConstShape;
import com.jme3.bullet.util.Converter;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ray, sweep, and overlap tests.
 */
public final class JoltQueries {

    /**
     * A body hit by a ray or by a moving shape.
     */
    public static final class Hit implements Comparable<Hit> {

        /**
         * the body that was hit (not null)
         */
        public final JoltBody body;
        /**
         * where it was hit (&ge;0, &le;1)
         */
        public final float fraction;
        /**
         * the normal of the surface (in world coordinates, unit vector)
         */
        public final Vector3f normal;

        Hit(JoltBody body, float fraction, Vector3f normal) {
            this.body = body;
            this.fraction = fraction;
            this.normal = normal;
        }

        @Override
        public int compareTo(Hit other) {
            return Float.compare(fraction, other.fraction);
        }
    }

    private final JoltWorld world;
    private final RayCastSettings raySettings = new RayCastSettings();
    private final ShapeCastSettings sweepSettings = new ShapeCastSettings();
    private final CollideShapeSettings overlapSettings = new CollideShapeSettings();
    private final BroadPhaseLayerFilter allBroadPhaseLayers = new BroadPhaseLayerFilter();
    private final ObjectLayerFilter allLayers = new ObjectLayerFilter();
    private final BodyFilter allBodies = new BodyFilter();

    JoltQueries(JoltWorld world) {
        this.world = world;
        // As in Bullet, triangles have two sides and a ray that starts inside
        // of a convex shape doesn't hit it.
        raySettings.setBackFaceModeTriangles(EBackFaceMode.CollideWithBackFaces);
        raySettings.setTreatConvexAsSolid(false);
        sweepSettings.setBackFaceModeTriangles(EBackFaceMode.CollideWithBackFaces);
        overlapSettings.setBackFaceMode(EBackFaceMode.CollideWithBackFaces);
    }

    /**
     * Finds everything that lies between two points.
     *
     * @param from the start (in world coordinates, not null, unaffected)
     * @param to the end (in world coordinates, not null, unaffected)
     * @param ignore a body to ignore, or null for none
     * @return a new list, sorted by distance from the start
     */
    public List<Hit> castRay(Vector3f from, Vector3f to, JoltBody ignore) {
        Vector3f direction = to.subtract(from);
        if (direction.lengthSquared() == 0f || !Vector3f.isValidVector(direction)) {
            return Collections.emptyList();
        }
        List<Hit> result = new ArrayList<>();
        BodyFilter bodyFilter = ignoring(ignore);
        try (AllHitCastRayCollector collector = new AllHitCastRayCollector();
                RRayCast ray = new RRayCast(from.x, from.y, from.z, direction.x, direction.y, direction.z)) {
            world.system.getNarrowPhaseQuery().castRay(
                    ray, raySettings, collector, allBroadPhaseLayers, allLayers, bodyFilter);
            Vec3 normal = new Vec3();
            int numHits = collector.countHits();
            for (int i = 0; i < numHits; ++i) {
                RayCastResult hit = collector.get(i);
                JoltBody body = world.findBody(hit.getBodyId());
                if (body == null) {
                    continue;
                }
                float fraction = hit.getFraction();
                body.body.getWorldSpaceSurfaceNormal(hit.getSubShapeId2(),
                        from.x + (double) fraction * direction.x,
                        from.y + (double) fraction * direction.y,
                        from.z + (double) fraction * direction.z, normal);
                Vector3f worldNormal = new Vector3f(normal.getX(), normal.getY(), normal.getZ());
                if (worldNormal.dot(direction) > 0f) { // the back of a triangle
                    worldNormal.negateLocal();
                }
                result.add(new Hit(body, fraction, worldNormal));
            }
        }
        if (bodyFilter != allBodies) {
            bodyFilter.close();
        }
        Collections.sort(result);
        return result;
    }

    /**
     * Finds the bodies that a moving shape touches.
     *
     * @param shape a convex shape (not null)
     * @param start the initial transform (not null, unaffected)
     * @param end the final transform, whose rotation is ignored (not null,
     * unaffected)
     * @param ignore a body to ignore, or null for none
     * @return a new list with the first hit of each body, sorted by distance
     * from the start
     */
    public List<Hit> castShape(ConstShape shape, Transform start, Transform end, JoltBody ignore) {
        List<Hit> result = new ArrayList<>();
        Vector3f from = start.getTranslation();
        Vector3f direction = end.getTranslation().subtract(from);
        BodyFilter bodyFilter = ignoring(ignore);
        RVec3 base = new RVec3(from.x, from.y, from.z);
        try (AllHitCastShapeCollector collector = new AllHitCastShapeCollector();
                RMat44 matrix = RMat44.sRotationTranslation(Converter.toQuat(start.getRotation()), base);
                RShapeCast cast = RShapeCast.sFromWorldTransform(
                        shape, Converter.toVec3(start.getScale()), matrix, Converter.toVec3(direction))) {
            world.system.getNarrowPhaseQuery().castShape(cast, sweepSettings, base, collector,
                    allBroadPhaseLayers, allLayers, bodyFilter);
            int numHits = collector.countHits();
            for (int i = 0; i < numHits; ++i) {
                ShapeCastResult hit = collector.get(i);
                JoltBody body = world.findBody(hit.getBodyId2());
                if (body == null) {
                    continue;
                }
                Vec3 axis = hit.getPenetrationAxis();
                Vector3f normal = new Vector3f(-axis.getX(), -axis.getY(), -axis.getZ()).normalizeLocal();
                Hit candidate = new Hit(body, hit.getFraction(), normal);
                addClosest(result, candidate);
            }
        }
        if (bodyFilter != allBodies) {
            bodyFilter.close();
        }
        Collections.sort(result);
        return result;
    }

    private static void addClosest(List<Hit> list, Hit candidate) {
        for (int i = 0; i < list.size(); ++i) {
            Hit known = list.get(i);
            if (known.body == candidate.body) {
                if (candidate.fraction < known.fraction) {
                    list.set(i, candidate);
                }
                return;
            }
        }
        list.add(candidate);
    }

    /**
     * Finds the bodies that touch the specified one and may collide with it.
     *
     * @param body the body to test (not null, in this world)
     * @return a new list without duplicates
     */
    public List<JoltBody> findOverlaps(JoltBody body) {
        List<JoltBody> result = new ArrayList<>();
        Vector3f location = body.getLocation();
        RVec3 base = new RVec3(location.x, location.y, location.z);
        ConstShape shape = body.body.getShape();
        CollisionLayers layers = world.layers;
        int layer = body.body.getObjectLayer();
        try (AllHitCollideShapeCollector collector = new AllHitCollideShapeCollector();
                BodyFilter bodyFilter = ignoring(body);
                RMat44 matrix = body.body.getCenterOfMassTransform()) {
            world.system.getNarrowPhaseQuery().collideShape(shape, new Vec3(1f, 1f, 1f), matrix,
                    overlapSettings, base, collector, allBroadPhaseLayers, allLayers, bodyFilter);
            int numHits = collector.countHits();
            for (int i = 0; i < numHits; ++i) {
                CollideShapeResult hit = collector.get(i);
                JoltBody other = world.findBody(hit.getBodyId2());
                if (other != null && !result.contains(other)
                        && layers.getPairFilter().shouldCollide(layer, other.body.getObjectLayer())) {
                    result.add(other);
                }
            }
        }
        return result;
    }

    private BodyFilter ignoring(JoltBody body) {
        if (body == null || body.body == null) {
            return allBodies;
        }
        IgnoreMultipleBodiesFilter filter = new IgnoreMultipleBodiesFilter();
        filter.ignoreBody(body.id);
        return filter;
    }
}
