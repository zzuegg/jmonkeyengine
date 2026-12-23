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
package com.jme3.ui.editor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Spatial;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;

/**
 * Shows a 3D scene in a panel. The scene is rendered at the size of the element
 * and with its own camera, so an application can have several views. Other
 * elements, such as a {@link TransformGizmo}, can lie on top. Style sheets call
 * it "scene-view".
 *
 * <p>The user looks around by dragging with the secondary button, moves the
 * view with the middle button, and comes closer with the wheel.
 */
public class SceneView extends UiElement {

    private final RenderManager renderManager;
    private final Spatial scene;
    private final Camera camera;
    private final int samples;
    private final Vector3f center = new Vector3f();
    private ViewPort viewPort;
    /** Runs after the view port and turns the samples into pixels. */
    private ViewPort resolvePort;
    private FrameBuffer frameBuffer;
    private FrameBuffer sampleBuffer;
    private Texture2D texture;
    private boolean linear;
    private float fov = 45;

    /**
     * Creates a view.
     *
     * @param renderManager renders the scene
     * @param scene the root of the scene; the application has to update it
     * @param samples the number of samples for smooth edges, or 1 for none
     */
    public SceneView(RenderManager renderManager, Spatial scene, int samples) {
        super("scene-view");
        this.renderManager = renderManager;
        this.scene = scene;
        this.samples = Math.max(1, samples);
        camera = new Camera(1, 1);
        camera.setLocation(new Vector3f(6, 5, 9));
        camera.lookAt(center, Vector3f.UNIT_Y);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        getInteraction().setFocusable(true);
        on(EventType.DRAG_START, e -> {
            if (e.getButton() != PointerEvent.PRIMARY) {
                e.consume();
            }
        });
        on(EventType.DRAG, e -> {
            if (e.getButton() != PointerEvent.PRIMARY) {
                e.consume();
                if (e.getButton() == PointerEvent.SECONDARY) {
                    orbit(e.getDeltaX() * 0.008f, e.getDeltaY() * 0.008f);
                } else {
                    pan(e.getDeltaX(), e.getDeltaY());
                }
            }
        });
        on(EventType.SCROLL, e -> {
            e.consume();
            zoom((float) Math.pow(0.88, e.getDeltaY()));
        });
    }

    /**
     * Returns the camera of this view.
     *
     * @return the camera (not null)
     */
    public Camera getCamera() {
        return camera;
    }

    /**
     * Sets how much of the scene fits into the view.
     *
     * @param degrees the angle between the upper and the lower edge
     */
    public void setFieldOfView(float degrees) {
        fov = degrees;
        camera.setFrustumPerspective(fov, camera.getWidth() / (float) camera.getHeight(), 0.1f, 2000);
    }

    /**
     * Returns the view port, to add filters or change the background.
     *
     * @return the view port, or null while the view is not shown
     */
    public ViewPort getViewPort() {
        return viewPort;
    }

    /**
     * Returns the point that the camera turns around.
     *
     * @return the point in the world; use {@link #lookAt} to change it
     */
    public Vector3f getCenter() {
        return center.clone();
    }

    /**
     * Turns the camera to a point, and turns around it from now on.
     *
     * @param point the point in the world
     */
    public void lookAt(Vector3f point) {
        center.set(point);
        camera.lookAt(center, Vector3f.UNIT_Y);
    }

    /**
     * Moves the camera so that a part of the scene fills the view.
     *
     * @param target the part of the scene
     */
    public void focusOn(Spatial target) {
        Vector3f back = camera.getDirection().negate();
        float size = 1;
        if (target.getWorldBound() != null) {
            center.set(target.getWorldBound().getCenter());
            float volume = target.getWorldBound().getVolume();
            size = Float.isInfinite(volume) ? 1 : Math.max(0.1f, (float) Math.cbrt(volume));
        } else {
            center.set(target.getWorldTranslation());
        }
        camera.setLocation(center.add(back.multLocal(size * 3)));
    }

    /** Turns around the center. */
    private void orbit(float right, float up) {
        Vector3f offset = camera.getLocation().subtract(center);
        float radius = Math.max(1e-3f, offset.length());
        double yaw = Math.atan2(offset.x, offset.z) - right;
        double pitch = Math.asin(Math.max(-1, Math.min(1, offset.y / radius))) - up;
        // Straight up or down has no clear direction for the picture.
        pitch = Math.max(-1.55, Math.min(1.55, pitch));
        double flat = Math.cos(pitch) * radius;
        camera.setLocation(center.add((float) (Math.sin(yaw) * flat), (float) (Math.sin(pitch) * radius),
                (float) (Math.cos(yaw) * flat)));
        camera.lookAt(center, Vector3f.UNIT_Y);
    }

    private void pan(float right, float up) {
        float distance = camera.getLocation().distance(center);
        // The point under the pointer stays under it.
        float unit = 2 * distance * camera.getFrustumTop() / camera.getFrustumNear() / Math.max(1, getHeight());
        Vector3f move = camera.getLeft().mult(right * unit).addLocal(camera.getUp().mult(-up * unit));
        center.addLocal(move);
        camera.setLocation(camera.getLocation().add(move));
    }

    private void zoom(float factor) {
        Vector3f offset = camera.getLocation().subtract(center).multLocal(factor);
        if (offset.length() > camera.getFrustumNear()) {
            camera.setLocation(center.add(offset));
        }
    }

    /**
     * Returns the ray into the scene below the pointer.
     *
     * @param event an event of this element or one in it
     * @return the ray in the world, or null if there is none
     */
    public Ray getRay(PointerEvent event) {
        Vector2f p = event.getPoint(this);
        return p == null || getWidth() <= 0 || getHeight() <= 0 ? null
                : rayAt(camera, p.x / getWidth(), p.y / getHeight());
    }

    /** The ray at a point of the picture, from 0 to 1, with y down. */
    static Ray rayAt(Camera camera, float x, float y) {
        Vector2f screen = new Vector2f((camera.getViewPortLeft() + x * (camera.getViewPortRight()
                - camera.getViewPortLeft())) * camera.getWidth(), (camera.getViewPortTop() - y
                * (camera.getViewPortTop() - camera.getViewPortBottom())) * camera.getHeight());
        Vector3f near = camera.getWorldCoordinates(screen, 0);
        Vector3f far = camera.getWorldCoordinates(screen, 1);
        return new Ray(near, far.subtractLocal(near).normalizeLocal());
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        linear = getRoot().getContext().isLinearOutput();
        viewPort = renderManager.createPreView("UI scene view", camera);
        viewPort.setClearFlags(true, true, true);
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.022f, 0.028f, 1));
        viewPort.attachScene(scene);
        if (samples > 1) {
            resolvePort = renderManager.createPreView("UI scene view resolve", camera);
            resolvePort.setClearFlags(false, false, false);
            resolvePort.addProcessor(new Resolver());
        }
        resizeBuffer();
    }

    @Override
    protected void onDetached() {
        renderManager.removePreView(viewPort);
        viewPort = null;
        if (resolvePort != null) {
            renderManager.removePreView(resolvePort);
            resolvePort = null;
        }
        disposeBuffers();
        super.onDetached();
    }

    private void disposeBuffers() {
        if (frameBuffer != null) {
            frameBuffer.dispose();
            texture.getImage().dispose();
            frameBuffer = null;
            texture = null;
        }
        if (sampleBuffer != null) {
            sampleBuffer.dispose();
            sampleBuffer = null;
        }
    }

    /** Copies the picture with several samples per pixel into the texture. */
    private final class Resolver implements SceneProcessor {
        private boolean initialized;

        @Override
        public void initialize(RenderManager rm, ViewPort vp) {
            initialized = true;
        }

        @Override
        public void reshape(ViewPort vp, int w, int h) {
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void preFrame(float tpf) {
        }

        @Override
        public void postQueue(RenderQueue rq) {
        }

        @Override
        public void postFrame(FrameBuffer out) {
            renderManager.getRenderer().copyFrameBuffer(sampleBuffer, frameBuffer, true, false);
        }

        @Override
        public void cleanup() {
        }

        @Override
        public void setProfiler(AppProfiler profiler) {
        }
    }

    @Override
    protected void onResized() {
        super.onResized();
        resizeBuffer();
    }

    private void resizeBuffer() {
        if (viewPort == null) {
            return;
        }
        // One pixel of the picture for each pixel of the screen.
        float scale = Math.max(1, getRoot().getPixelsPerUnit());
        int w = Math.max(1, Math.round(getWidth() * scale));
        int h = Math.max(1, Math.round(getHeight() * scale));
        if (frameBuffer != null && frameBuffer.getWidth() == w && frameBuffer.getHeight() == h) {
            return;
        }
        disposeBuffers();
        texture = new Texture2D(w, h, Format.RGBA8);
        texture.getImage().setColorSpace(linear ? ColorSpace.sRGB : ColorSpace.Linear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        frameBuffer = new FrameBuffer(w, h, 1);
        frameBuffer.addColorTarget(FrameBufferTarget.newTarget(texture));
        frameBuffer.setSrgb(linear);
        if (samples > 1) {
            sampleBuffer = new FrameBuffer(w, h, samples);
            sampleBuffer.addColorTarget(FrameBufferTarget.newTarget(Format.RGBA8));
            sampleBuffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            sampleBuffer.setSrgb(linear);
            viewPort.setOutputFrameBuffer(sampleBuffer);
            resolvePort.setOutputFrameBuffer(frameBuffer);
        } else {
            frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setOutputFrameBuffer(frameBuffer);
        }
        camera.resize(w, h, false);
        camera.setFrustumPerspective(fov, w / (float) h, 0.1f, 2000);
        requestPaint();
    }

    @Override
    protected void paintContent(Painter painter) {
        if (texture != null) {
            painter.image(texture, 0, 0, getWidth(), getHeight(), 0, 1, 1, 0, getCornerRadii(), ColorRGBA.White);
        }
    }
}
