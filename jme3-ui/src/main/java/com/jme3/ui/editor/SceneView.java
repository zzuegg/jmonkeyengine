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

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Plane;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;
import java.util.List;

/**
 * Shows a 3D scene in a panel. The scene is rendered at the size of the element
 * and with its own camera, so an application can have several views. Other
 * elements, such as a {@link TransformGizmo}, can lie on top. Style sheets call
 * it "scene-view".
 *
 * <p>The user looks around by dragging with the secondary button, moves the
 * view with the middle button, and comes closer with the wheel. While the
 * secondary button is held, the keys W, A, S and D fly through the scene, E and
 * Q go up and down, the shift key makes it faster, and the wheel changes the
 * speed. {@link #setInput} lets the user try what is in the scene.
 */
public class SceneView extends UiElement implements UiRoot.Updating {

    private final RenderManager renderManager;
    private final Spatial scene;
    private final Camera camera;
    private final int samples;
    private final Vector3f center = new Vector3f();
    private final SceneFlight flight;
    /** What reacts in the scene, or null. */
    private SceneInput input;
    /** Keeps its settings and filters while the view is not shown. */
    private final ViewPort viewPort;
    /** Renders the view port while the view is in a panel. */
    private ViewPort hostPort;
    private FrameBuffer frameBuffer;
    private FrameBuffer sampleBuffer;
    private Texture2D texture;
    private boolean linear;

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
        flight = new SceneFlight(camera, center);
        setFieldOfView(45);
        viewPort = new ViewPort("UI scene view", camera);
        viewPort.setClearFlags(true, true, true);
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.022f, 0.028f, 1));
        viewPort.attachScene(scene);
        camera.setLocation(new Vector3f(6, 5, 9));
        camera.lookAt(center, Vector3f.UNIT_Y);
        set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        getInteraction().setFocusable(true);
        listen();
        SceneInput.listen(this);
    }

    private void listen() {
        on(EventType.POINTER_MOVE, e -> {
            if (input != null) {
                input.move(e);
            }
        });
        on(EventType.POINTER_LEAVE, e -> {
            if (input != null) {
                input.leave();
            }
        });
        on(EventType.POINTER_DOWN, e -> {
            if (input != null && input.press(e)) {
                e.consume();
            } else if (e.getButton() == PointerEvent.SECONDARY) {
                flight.begin();
            }
        });
        on(EventType.POINTER_UP, e -> {
            flight.end();
            if (input != null) {
                input.release(e);
            }
        });
        on(EventType.POINTER_CANCEL, e -> {
            flight.end();
            if (input != null) {
                input.cancel();
            }
        });
        on(EventType.BLUR, e -> {
            flight.end();
            if (input != null) {
                input.blur();
            }
        });
        for (EventType<PointerEvent> type : List.of(EventType.CLICK, EventType.CONTEXT_CLICK, EventType.DRAG_START,
                EventType.DRAG, EventType.DRAG_END)) {
            on(type, e -> {
                if (input != null && input.isPressed()) {
                    // The scene has got it already.
                    e.consume();
                }
            });
        }
        on(EventType.DRAG_START, e -> {
            if (e.getButton() != PointerEvent.PRIMARY) {
                e.consume();
            }
        });
        on(EventType.DRAG, e -> {
            if (e.getButton() != PointerEvent.PRIMARY && !e.isConsumed()) {
                e.consume();
                if (e.getButton() == PointerEvent.SECONDARY && flight.isFlying()) {
                    flight.look(e.getDeltaX() * 0.004f, e.getDeltaY() * 0.004f);
                } else if (e.getButton() == PointerEvent.SECONDARY) {
                    orbit(e.getDeltaX() * 0.008f, e.getDeltaY() * 0.008f);
                } else {
                    pan(e.getDeltaX(), e.getDeltaY());
                }
            }
        });
        on(EventType.SCROLL, e -> {
            e.consume();
            if (flight.isFlying()) {
                flight.setSpeed(flight.getSpeed() * (float) Math.pow(1.2, e.getDeltaY()));
            } else if (input == null || !input.scroll(e)) {
                zoom((float) Math.pow(0.88, e.getDeltaY()));
            }
        });
        on(EventType.KEY_DOWN, e -> key(e, true));
        on(EventType.KEY_UP, e -> key(e, false));
    }

    private void key(KeyEvent e, boolean down) {
        if (flight.key(e, down) || input != null && input.key(e, down)) {
            e.consume();
        }
    }

    /**
     * Lets the user click, drag and type in the scene, as in the finished
     * program: in panels that are a part of it, and on all spatials with an
     * {@link com.jme3.ui.event.Interaction}. What nothing in the scene takes
     * still moves the view or selects.
     *
     * @param input the input of the panels in the scene, see {@link
     *     com.jme3.ui.UiContext#getInput()}, or any other one if there are none.
     *     Nothing else must feed or update it, so it can't be that of the panel
     *     around this view. Null turns this off again
     */
    public void setInput(UiInput input) {
        if (input == getInput()) {
            return;
        }
        UiInput outer = getRoot() == null ? null : getRoot().getContext().getInput();
        if (outer != null) {
            SceneInput.check(input, outer);
        }
        if (this.input != null) {
            this.input.end();
        }
        this.input = input == null ? null : new SceneInput(this, input);
        if (this.input != null && outer != null) {
            this.input.connect(outer);
        }
    }

    /**
     * Returns what reacts in the scene.
     *
     * @return the input from {@link #setInput}, or null
     */
    public UiInput getInput() {
        return input == null ? null : input.getInput();
    }

    SceneInput getSceneInput() {
        return input;
    }

    /**
     * Sets how fast the keys fly through the scene. The user can change it with
     * the wheel while flying.
     *
     * @param speed the speed in units per second, 6 at first
     */
    public void setFlySpeed(float speed) {
        flight.setSpeed(speed);
    }

    /**
     * Returns how fast the keys fly through the scene.
     *
     * @return the speed in units per second
     */
    public float getFlySpeed() {
        return flight.getSpeed();
    }

    @Override
    protected boolean isTextWanted() {
        return input != null && input.getInput().isTextWanted();
    }

    @Override
    protected float[] getTextInputArea() {
        return input == null ? null : input.getTextArea();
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
     * Shows the scene in perspective, from 0.1 to 2000 units away. For
     * anything else change the frustum of the {@link #getCamera() camera},
     * which only follows the shape of the view.
     *
     * @param degrees the angle between the upper and the lower edge
     */
    public final void setFieldOfView(float degrees) {
        camera.setParallelProjection(false);
        camera.setFrustumPerspective(degrees, camera.getWidth() / (float) camera.getHeight(), 0.1f, 2000);
    }

    /**
     * Returns the view port, to add filters or change the background. It stays
     * the same while the view exists.
     *
     * @return the view port (not null)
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
        BoundingVolume bound = target.getWorldBound();
        float radius = 1;
        if (bound instanceof BoundingBox) {
            radius = ((BoundingBox) bound).getExtent(null).length();
        } else if (bound instanceof BoundingSphere) {
            radius = ((BoundingSphere) bound).getRadius();
        }
        radius = Float.isInfinite(radius) || Float.isNaN(radius) ? 1 : Math.max(0.05f, radius) * 1.1f;
        center.set(bound == null ? target.getWorldTranslation() : bound.getCenter());
        float narrow = Math.min(camera.getFrustumTop(), camera.getFrustumRight());
        float distance;
        if (camera.isParallelProjection()) {
            float grow = radius / narrow;
            camera.setFrustumTop(camera.getFrustumTop() * grow);
            camera.setFrustumBottom(camera.getFrustumBottom() * grow);
            camera.setFrustumLeft(camera.getFrustumLeft() * grow);
            camera.setFrustumRight(camera.getFrustumRight() * grow);
            distance = radius * 2 + camera.getFrustumNear();
        } else {
            distance = radius / FastMath.sin(FastMath.atan(narrow / camera.getFrustumNear()));
        }
        camera.setLocation(center.add(back.multLocal(distance)));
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
        float half = camera.isParallelProjection() ? camera.getFrustumTop()
                : distance * camera.getFrustumTop() / camera.getFrustumNear();
        float unit = 2 * half / Math.max(1, getHeight());
        Vector3f move = camera.getLeft().mult(right * unit).addLocal(camera.getUp().mult(-up * unit));
        center.addLocal(move);
        camera.setLocation(camera.getLocation().add(move));
    }

    private void zoom(float factor) {
        if (camera.isParallelProjection()) {
            camera.setFrustumTop(camera.getFrustumTop() * factor);
            camera.setFrustumBottom(camera.getFrustumBottom() * factor);
            camera.setFrustumLeft(camera.getFrustumLeft() * factor);
            camera.setFrustumRight(camera.getFrustumRight() * factor);
            return;
        }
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

    /**
     * Finds what is below the pointer.
     *
     * @param event an event of this element or one in it
     * @return the closest geometry, or null if there is none
     */
    public Geometry pick(PointerEvent event) {
        CollisionResult hit = hit(event);
        return hit == null ? null : hit.getGeometry();
    }

    /**
     * Finds where something that is dropped into the view should be.
     *
     * @param event an event of this element or one in it
     * @return the closest point of the scene below the pointer, else a point on
     *     the ground around the center, or null if there is neither
     */
    public Vector3f pickPoint(PointerEvent event) {
        CollisionResult hit = hit(event);
        if (hit != null) {
            return hit.getContactPoint().clone();
        }
        Ray ray = getRay(event);
        Vector3f point = new Vector3f();
        return ray != null && ray.intersectsWherePlane(new Plane(Vector3f.UNIT_Y, 0), point) ? point : null;
    }

    private CollisionResult hit(PointerEvent event) {
        Ray ray = getRay(event);
        CollisionResults hits = new CollisionResults();
        if (ray != null) {
            scene.collideWith(ray, hits);
        }
        for (CollisionResult hit : hits) {
            if (hit.getGeometry().getCullHint() != CullHint.Always
                    && hit.getGeometry().getQueueBucket() != RenderQueue.Bucket.Sky) {
                return hit;
            }
        }
        return null;
    }

    /**
     * Returns the scene.
     *
     * @return the root of the scene that is shown
     */
    public Spatial getScene() {
        return scene;
    }

    /** Converts a point in the world to a point of an element with the picture of a camera. */
    static Vector2f project(Camera camera, Vector3f world, float width, float height) {
        Vector3f p = camera.getScreenCoordinates(world);
        float w = camera.getWidth() * (camera.getViewPortRight() - camera.getViewPortLeft());
        float h = camera.getHeight() * (camera.getViewPortTop() - camera.getViewPortBottom());
        return new Vector2f((p.x - camera.getViewPortLeft() * camera.getWidth()) / w * width,
                (camera.getViewPortTop() * camera.getHeight() - p.y) / h * height);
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
        if (input != null) {
            input.connect(getRoot().getContext().getInput());
        }
        hostPort = renderManager.createPreView("UI scene view host", camera);
        hostPort.setClearFlags(false, false, false);
        hostPort.addProcessor(new Host());
        getRoot().addUpdating(this);
        resizeBuffer();
    }

    @Override
    protected void onDetached() {
        flight.stop();
        if (input != null) {
            input.reset();
        }
        renderManager.removePreView(hostPort);
        hostPort = null;
        cleanProcessors();
        disposeBuffers();
        super.onDetached();
    }

    @Override
    public void update(float tpf) {
        boolean shown = getWidth() > 0 && getHeight() > 0;
        for (Spatial s = this; s != null && shown; s = s.getParent()) {
            shown = s.getLocalCullHint() != CullHint.Always
                    && !(s instanceof UiElement && ((UiElement) s).getStyle(Styles.DISPLAY) == Styles.Display.NONE);
        }
        viewPort.setEnabled(shown);
        hostPort.setEnabled(shown);
        flight.update(tpf);
        if (input != null) {
            input.update(tpf);
        }
    }

    private void cleanProcessors() {
        for (SceneProcessor processor : viewPort.getProcessors()) {
            if (processor.isInitialized()) {
                processor.cleanup();
            }
        }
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

    /**
     * Renders the view port, and then turns its samples into pixels. The render
     * manager can only make view ports of its own, and one that is made again
     * would lose everything that the application has set.
     */
    private final class Host implements SceneProcessor {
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
            renderManager.renderViewPort(viewPort, tpf);
            if (sampleBuffer != null) {
                renderManager.getRenderer().copyFrameBuffer(sampleBuffer, frameBuffer, true, false);
            }
        }

        @Override
        public void postQueue(RenderQueue rq) {
        }

        @Override
        public void postFrame(FrameBuffer out) {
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
        if (hostPort == null) {
            return;
        }
        // One pixel of the picture for each pixel of the screen.
        float scale = Math.max(1, getRoot().getPixelsPerUnit());
        int w = Math.max(1, Math.round(getWidth() * scale));
        int h = Math.max(1, Math.round(getHeight() * scale));
        if (frameBuffer != null && frameBuffer.getWidth() == w && frameBuffer.getHeight() == h) {
            return;
        }
        // Filters keep the frame buffer that they found when they were made ready.
        cleanProcessors();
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
        } else {
            frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            viewPort.setOutputFrameBuffer(frameBuffer);
        }
        hostPort.setOutputFrameBuffer(frameBuffer);
        camera.resize(w, h, true);
        for (SceneProcessor processor : viewPort.getProcessors()) {
            // The render manager makes the others ready again.
            if (processor.isInitialized()) {
                processor.reshape(viewPort, w, h);
            }
        }
        requestPaint();
    }

    @Override
    protected void paintContent(Painter painter) {
        if (texture != null) {
            painter.image(texture, 0, 0, getWidth(), getHeight(), 0, 1, 1, 0, getCornerRadii(), ColorRGBA.White);
        }
    }
}
