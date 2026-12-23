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
package com.jme3.atmosphere;

import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;

/**
 * The world space directions through a view, scaled to a view depth of 1.
 */
final class ViewRays {

    private final Vector3f corner = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();

    /**
     * Calculates the rays of a camera. All rays of a parallel projection are equal.
     */
    void set(Camera camera) {
        float scale = camera.isParallelProjection() ? 0f : 1f / camera.getFrustumNear();
        camera.getLeft(right).negateLocal();
        camera.getUp(up);
        corner.set(camera.getDirection());
        corner.addLocal(right.mult(camera.getFrustumLeft() * scale));
        corner.addLocal(up.mult(camera.getFrustumBottom() * scale));
        right.multLocal((camera.getFrustumRight() - camera.getFrustumLeft()) * scale);
        up.multLocal((camera.getFrustumTop() - camera.getFrustumBottom()) * scale);
    }

    void applyTo(Material material) {
        material.setVector3("RayCorner", corner.clone());
        material.setVector3("RayRight", right.clone());
        material.setVector3("RayUp", up.clone());
    }

    /**
     * Passes the coefficients that convert a depth buffer's values to view depth.
     */
    static void applyDepthTo(Material material, Camera camera) {
        float near = camera.getFrustumNear();
        float far = camera.getFrustumFar();
        material.setVector4("DepthToView", camera.isParallelProjection()
                ? new Vector4f(near, far - near, 1f, 0f)
                : new Vector4f(near * far, 0f, far, near - far));
    }
}
