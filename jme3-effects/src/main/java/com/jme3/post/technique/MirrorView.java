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

import com.jme3.bounding.BoundingVolume;
import com.jme3.math.Matrix4f;
import com.jme3.math.Plane;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.technique.BucketSky;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.List;

/**
 * The view of the scene from behind a mirror: that of the camera, reflected at the plane of the
 * mirror. What is behind the mirror is cut off.
 */
final class MirrorView {

    /** Leaves out the mirror itself, and what is behind it. */
    private final class Filter implements SceneProcessor {

        private boolean initialized;

        MirrorView getMirror() {
            return MirrorView.this;
        }

        @Override
        public void initialize(RenderManager renderManager, ViewPort viewPort) {
            initialized = true;
        }

        @Override
        public void reshape(ViewPort viewPort, int width, int height) {
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void preFrame(float tpf) {
        }

        @Override
        public void postQueue(RenderQueue queue) {
            filter(queue.getList(Bucket.Opaque));
            filter(queue.getList(Bucket.Transparent));
            filter(queue.getList(Bucket.Translucent));
        }

        private void filter(GeometryList list) {
            visible.clear();
            for (int i = 0; i < list.size(); i++) {
                Geometry geometry = list.get(i);
                if (!isBehind(geometry) && !isMirror(geometry)) {
                    visible.add(geometry);
                }
            }
            if (visible.size() < list.size()) {
                list.clear();
                for (int i = 0; i < visible.size(); i++) {
                    list.add(visible.get(i));
                }
            }
            visible.clear();
        }

        private boolean isBehind(Geometry geometry) {
            BoundingVolume bound = geometry.getWorldBound();
            return bound != null && !geometry.isIgnoreTransform()
                    && bound.whichSide(clipPlane) == Plane.Side.Negative;
        }

        private boolean isMirror(Geometry geometry) {
            for (Spatial spatial = geometry; spatial != null; spatial = spatial.getParent()) {
                for (int i = 0; i < mirrors.size(); i++) {
                    if (mirrors.get(i).getSpatial() == spatial) {
                        return true;
                    }
                }
            }
            return false;
        }

        @Override
        public void postFrame(FrameBuffer out) {
        }

        @Override
        public void cleanup() {
            initialized = false;
        }

        @Override
        public void setProfiler(AppProfiler profiler) {
        }
    }

    /** Draws the sky without cutting it off, because it is close to the camera and not far away. */
    static final class Sky extends BucketSky {

        @Override
        protected void build(FrameGraphBuilder builder) {
            builder.addScenePass("Sky").execute(this::draw);
        }

        private void draw(PassContext context) {
            Camera camera = context.getCamera();
            Matrix4f clipped = camera.getProjectionMatrix().clone();
            MirrorView mirror = find(context.getViewPort());
            camera.setProjectionMatrix(mirror == null ? null : mirror.unclipped);
            context.getRenderManager().setCamera(camera, false);
            context.renderQueue(Bucket.Sky);
            camera.setProjectionMatrix(clipped);
            context.getRenderManager().setCamera(camera, false);
        }
    }

    final Plane plane = new Plane();
    float tolerance;
    /** From positions relative to {@link #location} to clip coordinates. */
    final Matrix4f viewProjection = new Matrix4f();
    /** The opposite, for depths of {@link #depth}. */
    final Matrix4f inverse = new Matrix4f();
    final Vector3f location = new Vector3f();
    Texture2D color;
    Texture2D depth;
    ViewPort viewPort;

    private final List<FlatMirror> mirrors = new ArrayList<>();
    private final List<Geometry> visible = new ArrayList<>();
    private final Plane clipPlane = new Plane();
    private final Matrix4f projection = new Matrix4f();
    /** The projection without cutting off what is behind the mirror. */
    private final Matrix4f unclipped = new Matrix4f();
    private Camera camera;

    /** Tests whether a view port shows what a mirror sees. */
    static boolean isMirror(ViewPort viewPort) {
        return find(viewPort) != null;
    }

    /** Returns the mirror that a view port belongs to, or null. */
    private static MirrorView find(ViewPort viewPort) {
        for (SceneProcessor processor : viewPort.getProcessors()) {
            if (processor instanceof Filter) {
                return ((Filter) processor).getMirror();
            }
        }
        return null;
    }

    /** Starts with a mirror. */
    void set(FlatMirror mirror, Plane plane) {
        mirrors.clear();
        mirrors.add(mirror);
        this.plane.setNormal(plane.getNormal());
        this.plane.setConstant(plane.getConstant());
        tolerance = mirror.getTolerance();
    }

    /** Adds a mirror if it is in the same plane, so that all tiles of a floor share a view. */
    boolean join(FlatMirror mirror, Plane other) {
        if (plane.getNormal().dot(other.getNormal()) < 0.99999f
                || Math.abs(plane.getConstant() - other.getConstant()) > 0.1f * Math.min(tolerance, mirror.getTolerance())) {
            return false;
        }
        mirrors.add(mirror);
        tolerance = Math.max(tolerance, mirror.getTolerance());
        return true;
    }

    /**
     * Creates the textures if the size has changed.
     *
     * @return true if there are new ones
     */
    boolean resize(int width, int height) {
        if (color != null && color.getImage().getWidth() == width && color.getImage().getHeight() == height) {
            return false;
        }
        dispose();
        color = new Texture2D(width, height, Format.RGBA16F);
        color.setMinFilter(Texture.MinFilter.Trilinear);
        color.setMagFilter(Texture.MagFilter.Bilinear);
        color.setWrap(Texture.WrapMode.EdgeClamp);
        depth = new Texture2D(width, height, Format.Depth);
        depth.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        depth.setMagFilter(Texture.MagFilter.Nearest);
        depth.setWrap(Texture.WrapMode.EdgeClamp);
        FrameBuffer frameBuffer = new FrameBuffer(width, height, 1);
        frameBuffer.setName("Mirror");
        frameBuffer.addColorTarget(FrameBufferTarget.newTarget(color));
        frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(depth));
        camera = new Camera(width, height);
        viewPort = new ViewPort("Mirror", camera);
        viewPort.setClearFlags(true, true, true);
        viewPort.setOutputFrameBuffer(frameBuffer);
        viewPort.addProcessor(new Filter());
        return true;
    }

    /**
     * Takes over the view of a camera.
     *
     * @param shift how far to move the picture, in pixels
     */
    void update(ViewPort original, Vector2f shift) {
        viewPort.clearScenes();
        for (Spatial scene : original.getScenes()) {
            viewPort.attachScene(scene);
        }
        viewPort.setBackgroundColor(original.getBackgroundColor());

        Camera viewer = original.getCamera();
        Vector3f normal = plane.getNormal();
        location.set(viewer.getLocation()).addLocal(normal.mult(-2f * plane.pseudoDistance(viewer.getLocation())));
        Vector3f direction = reflect(viewer.getDirection(), normal);
        Vector3f up = reflect(viewer.getUp(), normal);
        camera.setParallelProjection(viewer.isParallelProjection());
        // A reflection swaps left and right, but a camera can't.
        camera.setFrustum(viewer.getFrustumNear(), viewer.getFrustumFar(), -viewer.getFrustumRight(),
                -viewer.getFrustumLeft(), viewer.getFrustumTop(), viewer.getFrustumBottom());
        camera.setLocation(location);
        camera.setAxes(up.cross(direction), up, direction);

        projection.set(viewer.getProjectionMatrix());
        projection.m01 *= -1f;
        projection.m02 *= -1f;
        projection.m03 *= -1f;
        projection.m10 *= -1f;
        projection.m20 *= -1f;
        projection.m30 *= -1f;
        float x = 2f * shift.x / color.getImage().getWidth();
        float y = 2f * shift.y / color.getImage().getHeight();
        projection.m00 += x * projection.m30;
        projection.m01 += x * projection.m31;
        projection.m02 += x * projection.m32;
        projection.m03 += x * projection.m33;
        projection.m10 += y * projection.m30;
        projection.m11 += y * projection.m31;
        projection.m12 += y * projection.m32;
        projection.m13 += y * projection.m33;
        unclipped.set(projection);
        // Without the position, to stay precise far from the origin of the world
        Matrix4f rotation = camera.getViewMatrix().clone();
        rotation.m03 = 0f;
        rotation.m13 = 0f;
        rotation.m23 = 0f;
        viewProjection.set(projection).multLocal(rotation);

        // Without a gap where an object touches the mirror
        clipPlane.setNormal(normal);
        clipPlane.setConstant(plane.getConstant() - 0.1f * tolerance);
        clip(rotation.multNormal(normal, null), clipPlane.pseudoDistance(location));
        camera.setProjectionMatrix(projection);
        inverse.set(projection).multLocal(rotation).invertLocal();
    }

    private static Vector3f reflect(Vector3f direction, Vector3f normal) {
        return direction.subtract(normal.mult(2f * direction.dot(normal)));
    }

    /**
     * Makes a plane the near plane of the projection. See Eric Lengyel, "Oblique View Frustum Depth
     * Projection and Clipping". Works for all projections.
     *
     * @param normal the normal of the plane in view space
     * @param distance how far the camera is on the side that stays visible, less than 0
     */
    private void clip(Vector3f normal, float distance) {
        Vector4f side = new Vector4f(normal.x, normal.y, normal.z, distance);
        Matrix4f fromClip = projection.invert();
        Vector4f inClip = fromClip.transpose().mult(side);
        // The corner of the view that is the farthest from the plane
        Vector4f corner = fromClip.mult(new Vector4f(Math.signum(inClip.x), Math.signum(inClip.y), 1f, 1f));
        side.multLocal(2f / side.dot(corner));
        projection.m20 = side.x - projection.m30;
        projection.m21 = side.y - projection.m31;
        projection.m22 = side.z - projection.m32;
        projection.m23 = side.w - projection.m33;
    }

    void dispose() {
        if (color != null) {
            color.getImage().dispose();
            depth.getImage().dispose();
            viewPort.getOutputFrameBuffer().dispose();
            color = null;
            depth = null;
            viewPort = null;
        }
    }
}
