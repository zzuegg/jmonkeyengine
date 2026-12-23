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
package com.jme3.anim.crowd;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;

/**
 * One geometry of one character.
 */
final class CrowdPart {

    final Geometry geometry;
    /**
     * The armature that deforms the geometry, or null for rigid geometries.
     */
    final CrowdMember member;
    /**
     * The mesh that is counted as in use, even if the geometry has a new one.
     */
    final Mesh mesh;
    CrowdGeometry group;
    /**
     * The position in the list of the group.
     */
    int index;
    /**
     * True if the instance data of the current frame contains this part.
     */
    boolean included;
    private final BoundingBox modelBound;
    /**
     * The box of the latest pose, while poses are blended.
     */
    private final BoundingBox latestBound;
    private BoundingVolume worldBound;

    CrowdPart(Geometry geometry, CrowdMember member) {
        this.geometry = geometry;
        this.member = member;
        this.mesh = geometry.getMesh();
        this.modelBound = member == null ? null : new BoundingBox();
        this.latestBound = member == null ? null : new BoundingBox();
    }

    void updateModelBound() {
        if (!member.isBaked()) {
            group.getJointBounds().computeBound(member.getSkinningMatrices(), latestBound);
            latestBound.clone(modelBound);
            return;
        }
        ClipFollower follower = member.getFollower();
        group.getClipBound(member.getSkeleton(), follower.getClip()).clone(modelBound);
        if (follower.getPreviousClip() != null) {
            modelBound.mergeLocal(group.getClipBound(member.getSkeleton(), follower.getPreviousClip()));
        }
    }

    /**
     * Blending two poses can't move a vertex out of the box around both.
     */
    void blendModelBound() {
        latestBound.clone(modelBound);
        group.getJointBounds().computeBound(member.getSkinningMatrices(), latestBound);
        modelBound.mergeLocal(latestBound);
    }

    BoundingVolume updateWorldBound() {
        if (member == null) {
            worldBound = geometry.getWorldBound();
        } else {
            worldBound = modelBound.transform(geometry.getWorldTransform(), worldBound);
        }
        return worldBound;
    }

    BoundingVolume getWorldBound() {
        return worldBound == null ? updateWorldBound() : worldBound;
    }
}
