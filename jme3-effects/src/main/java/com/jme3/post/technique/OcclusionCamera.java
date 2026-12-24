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

import com.jme3.material.Material;
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;

/**
 * Sets the parameters that Occlusion.glsllib and OcclusionNormal.glsllib need to turn pixels
 * into positions.
 */
final class OcclusionCamera {

    /** Where the camera was when a view port was rendered the last time. */
    static final class State {
        private final Vector3f location = new Vector3f();
        private final Matrix3f worldToView = new Matrix3f();
        private final Vector4f viewScaleOffset = new Vector4f();
    }

    private Format distanceFormat = Format.R32F;
    private final State current = new State();
    private final Matrix4f viewToPreviousView = new Matrix4f();
    private final Matrix3f rotation = new Matrix3f();
    private final Matrix3f viewToWorld = new Matrix3f();
    private final Vector2f texelOffset = new Vector2f();
    private final Vector2f pixelsPerUnit = new Vector2f();
    private final Vector3f direction = new Vector3f();
    private final Vector3f translation = new Vector3f();

    void initialize(Renderer renderer) {
        distanceFormat = renderer.getCaps().contains(Caps.FloatColorBufferR) ? Format.R32F : Format.R16F;
    }

    /** Returns the best format for distances that the hardware can render to. */
    Format getDistanceFormat() {
        return distanceFormat;
    }

    static int half(int size) {
        return (size + 1) / 2;
    }

    /**
     * Sets the parameters of Occlusion.glsllib, from the camera of the running pass.
     *
     * @param depth the depth buffer of the scene
     * @param radius how far away occluders can be, in world units
     * @param texelX which of the four pixels below a small texel is used (0 or 1)
     * @param texelY the same from bottom to top
     */
    void apply(Material material, PassContext context, FrameTexture depth, float radius, int texelX, int texelY) {
        Camera camera = context.getCamera();
        Matrix4f projection = camera.getProjectionMatrix();
        boolean orthographic = projection.m33 != 0f;
        if (orthographic) {
            current.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (-1f - projection.m03) / projection.m00, (-1f - projection.m13) / projection.m11);
        } else {
            current.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (projection.m02 - 1f) / projection.m00, (projection.m12 - 1f) / projection.m11);
        }
        current.location.set(camera.getLocation());
        if (orthographic) {
            // Distances start at the near plane, which can be far from the camera.
            float near = (projection.m23 + 1f) / projection.m22;
            current.location.addLocal(camera.getDirection(direction).multLocal(near));
            float range = 2f / Math.abs(projection.m22);
            material.setFloat("DepthRange", range);
            material.setFloat("DepthError", range * (distanceFormat == Format.R16F ? 1e-3f : 4e-7f));
        }
        camera.getViewMatrix().toRotationMatrix(current.worldToView);

        texelOffset.set(texelX, texelY);
        material.setVector4("ViewScaleOffset", current.viewScaleOffset);
        material.setVector2("TexelOffset", texelOffset);
        material.setBoolean("Orthographic", orthographic);
        material.setFloat("Radius", radius);
        material.setFloat("PixelSize", current.viewScaleOffset.y / depth.getHeight());
    }

    /** Sets the parameters of OcclusionNormal.glsllib. Needs {@link #apply} first. */
    void applyNormals(Material material, PassContext context) {
        material.setParam("WorldToView", VarType.Matrix3, current.worldToView);
        pixelsPerUnit.set(context.getWidth() / current.viewScaleOffset.x,
                context.getHeight() / current.viewScaleOffset.y);
        material.setVector2("PixelsPerUnit", pixelsPerUnit);
    }

    /** Returns the rotation of the camera. Needs {@link #apply} first. */
    Matrix3f getViewToWorld() {
        return viewToWorld.set(current.worldToView).transposeLocal();
    }

    /** Sets where positions were seen from an earlier camera. Needs {@link #apply} first. */
    void applyPrevious(Material material, State previous) {
        // Relative to the camera, to stay precise far from the origin of the world.
        previous.worldToView.mult(getViewToWorld(), rotation);
        previous.worldToView.mult(current.location.subtract(previous.location, translation), translation);
        viewToPreviousView.setTransform(translation, Vector3f.UNIT_XYZ, rotation);
        material.setMatrix4("ViewToPreviousView", viewToPreviousView);
        material.setVector4("PreviousViewScaleOffset", previous.viewScaleOffset);
    }

    /** Remembers the current camera for the next frame. */
    void store(State state) {
        state.location.set(current.location);
        state.worldToView.set(current.worldToView);
        state.viewScaleOffset.set(current.viewScaleOffset);
    }
}
