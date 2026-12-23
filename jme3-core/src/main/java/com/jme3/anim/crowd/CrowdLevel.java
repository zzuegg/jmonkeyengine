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

/**
 * How much work a {@link CrowdNode} spends on characters from a certain distance
 * on.
 *
 * @see CrowdNode#setLevels(com.jme3.renderer.Camera, CrowdLevel...)
 */
public final class CrowdLevel {

    private final float startDistance;
    private final int updateInterval;
    private final boolean bakedClips;

    /**
     * Creates a level.
     *
     * @param startDistance the distance from the camera at which this level
     * starts, in world units (&ge;0)
     * @param updateInterval the number of frames from one update of the joints
     * to the next: 1, 2, 4, 8 and so on. In between, the shaders blend the last
     * two poses, so the motion stays smooth, but it lags behind by one frame
     * less than the interval.
     * @param bakedClips true to play baked clips instead of moving the joints,
     * for characters that have some, see
     * {@link CrowdNode#setBakedClips(com.jme3.scene.Spatial, BakedClips)}. The
     * interval then only matters while they can't be used.
     */
    public CrowdLevel(float startDistance, int updateInterval, boolean bakedClips) {
        if (!(startDistance >= 0f)) {
            throw new IllegalArgumentException("startDistance must be 0 or higher");
        }
        if (updateInterval < 1 || Integer.bitCount(updateInterval) != 1) {
            throw new IllegalArgumentException("updateInterval must be a power of two");
        }
        this.startDistance = startDistance;
        this.updateInterval = updateInterval;
        this.bakedClips = bakedClips;
    }

    /**
     * @return the distance from the camera at which this level starts
     */
    public float getStartDistance() {
        return startDistance;
    }

    /**
     * @return the number of frames from one update of the joints to the next
     */
    public int getUpdateInterval() {
        return updateInterval;
    }

    /**
     * @return true if baked clips are played instead of moving the joints
     */
    public boolean isBakedClips() {
        return bakedClips;
    }
}
