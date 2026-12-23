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
package com.jme3.post.technique;

import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;

/** The camera of the previous frame, for one view port. */
final class PreviousCamera {

    final Matrix4f viewProjection = new Matrix4f();
    final Vector3f location = new Vector3f();
    final Vector3f direction = new Vector3f();
    private final Vector2f jitter = new Vector2f();
    private final Vector2f currentJitter = new Vector2f();
    long frame = -2;

    /**
     * Returns how much the picture was shifted against that of the previous frame to smooth
     * edges, in texture coordinates. Motion vectors don't contain this.
     *
     * @param camera the camera of the pass
     * @param original the camera of the view port, which is never shifted
     */
    Vector2f getJitterChange(Camera camera, Camera original) {
        findJitter(camera, original);
        return jitter.subtract(currentJitter);
    }

    /**
     * Returns the point that distances are measured from. Parallel cameras can also see what is
     * behind their location, so for those it is as far in front of the near plane as the picture
     * is high.
     */
    static Vector3f getEye(Camera camera) {
        return camera.getLocation().add(camera.getDirection().multLocal(-getDistanceShift(camera)));
    }

    /** Returns how far the eye is behind the location of the camera. */
    static float getDistanceShift(Camera camera) {
        return camera.isParallelProjection()
                ? camera.getFrustumTop() - camera.getFrustumBottom() - camera.getFrustumNear() : 0f;
    }

    /** Returns the size of a pixel for each unit of the distance from the eye. */
    static float getPixelSize(Camera camera) {
        return camera.isParallelProjection() ? 1f / camera.getHeight()
                : (camera.getFrustumTop() - camera.getFrustumBottom()) / camera.getFrustumNear() / camera.getHeight();
    }

    private void findJitter(Camera camera, Camera original) {
        Matrix4f shifted = camera.getProjectionMatrix();
        Matrix4f p = original.getProjectionMatrix();
        // The shift is multiplied by w, which is a distance or, in a parallel projection, 1.
        float x = p.m32 != 0f ? (shifted.m02 - p.m02) / p.m32 : (shifted.m03 - p.m03) / p.m33;
        float y = p.m32 != 0f ? (shifted.m12 - p.m12) / p.m32 : (shifted.m13 - p.m13) / p.m33;
        currentJitter.set(0.5f * x, 0.5f * y);
    }

    void set(Camera camera, Camera original, long currentFrame) {
        findJitter(camera, original);
        jitter.set(currentJitter);
        viewProjection.set(camera.getViewProjectionMatrix());
        location.set(getEye(camera));
        camera.getDirection(direction);
        frame = currentFrame;
    }
}
