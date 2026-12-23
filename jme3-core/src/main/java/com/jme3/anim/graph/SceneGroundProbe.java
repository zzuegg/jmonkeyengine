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
package com.jme3.anim.graph;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;

/**
 * Finds the ground with rays against the triangles of a part of the scene. That
 * part must not contain the character itself. Triangles seen from behind are
 * ignored, such as the bottom of a box in which the ray starts.
 */
public class SceneGroundProbe implements GroundProbe {

    private final Spatial ground;
    private final CollisionResults results = new CollisionResults();
    private final Ray ray = new Ray();

    /**
     * Creates a probe.
     *
     * @param ground everything on which feet can stand (not null, alias
     * created)
     */
    public SceneGroundProbe(Spatial ground) {
        this.ground = ground;
    }

    @Override
    public boolean findGround(Vector3f from, float maxDistance, Vector3f storePoint, Vector3f storeNormal) {
        ray.setOrigin(from);
        ray.setDirection(new Vector3f(0f, -1f, 0f));
        ray.setLimit(maxDistance);
        results.clear();
        ground.collideWith(ray, results);
        for (CollisionResult result : results) { // sorted by distance
            if (result.getDistance() > maxDistance) {
                break;
            }
            if (result.getContactNormal().y > 0f) {
                storePoint.set(result.getContactPoint());
                storeNormal.set(result.getContactNormal()).normalizeLocal();
                return true;
            }
        }
        return false;
    }
}
