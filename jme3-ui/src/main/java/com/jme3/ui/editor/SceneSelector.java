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
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.Spatial;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Lets the user select parts of a scene in a {@link SceneView} by clicking them
 * or drawing a box around them, and shows the corners of what is selected. The
 * control key adds a part or takes it out, and the shift key adds it. Style
 * sheets call it "scene-selector", and the box "selection-box".
 *
 * <p>Add it to the view before the gizmo, so that the gizmo lies over it. The
 * color of the corners is the style "color".
 */
public class SceneSelector extends UiElement implements UiRoot.Updating {

    /** The sign of each axis for the eight corners of a box. */
    private static final int CORNERS = 8;

    private final SceneView view;
    private final Selection<Spatial> selection;
    private final UiElement box = new UiElement("selection-box").css("position: absolute");
    private final Consumer<List<Spatial>> follower = items -> seen = 0;
    private final Consumer<PointerEvent> click = this::click;
    private final Consumer<PointerEvent> start = this::start;
    private final Consumer<PointerEvent> drag = this::drag;
    private final Consumer<PointerEvent> end = this::end;
    private final Consumer<PointerEvent> cancel = e -> stop();
    private UnaryOperator<Spatial> resolver = spatial -> spatial;
    private Vector2f from;
    private Vector2f to;
    private long seen;

    /**
     * Creates a selector.
     *
     * @param view the view to select in
     * @param selection what is selected
     */
    public SceneSelector(SceneView view, Selection<Spatial> selection) {
        super("scene-selector");
        this.view = view;
        this.selection = selection;
        css("position: absolute; inset: 0; pointer-events: none");
        box.setShown(false);
        add(box);
    }

    /**
     * Chooses what a click on a geometry selects, for example the whole car
     * instead of one of its wheels.
     *
     * @param resolver gets the geometry, and returns what to select or null for
     *     things that can't be selected
     * @return this selector
     */
    public SceneSelector setResolver(UnaryOperator<Spatial> resolver) {
        this.resolver = resolver;
        return this;
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
        selection.onChange(follower);
        view.on(EventType.CLICK, click);
        view.on(EventType.DRAG_START, start);
        view.on(EventType.DRAG, drag);
        view.on(EventType.DRAG_END, end);
        view.on(EventType.POINTER_CANCEL, cancel);
    }

    @Override
    protected void onDetached() {
        stop();
        selection.removeListener(follower);
        view.getInteraction().off(EventType.CLICK, click);
        view.getInteraction().off(EventType.DRAG_START, start);
        view.getInteraction().off(EventType.DRAG, drag);
        view.getInteraction().off(EventType.DRAG_END, end);
        view.getInteraction().off(EventType.POINTER_CANCEL, cancel);
        super.onDetached();
    }

    // ------------------------------------------------------------- selecting

    private void click(PointerEvent e) {
        if (e.getButton() != PointerEvent.PRIMARY || e.isConsumed()) {
            // Something in the scene can have taken it.
            return;
        }
        e.consume();
        Geometry hit = view.pick(e);
        Spatial item = hit == null ? null : resolver.apply(hit);
        selection.click(item == null ? List.<Spatial>of() : List.of(item), e.getModifiers());
    }

    private void start(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        // Only drags beside the gizmo and other elements in the view.
        if (e.getButton() == PointerEvent.PRIMARY && e.getTarget() == view && p != null && !e.isConsumed()) {
            e.consume();
            from = p;
            to = p;
        }
    }

    private void drag(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (from != null && p != null) {
            e.consume();
            to = new Vector2f(Math.max(0, Math.min(getWidth(), p.x)), Math.max(0, Math.min(getHeight(), p.y)));
            box.setShown(true);
            box.css("left: " + Math.min(from.x, to.x) + "px; top: " + Math.min(from.y, to.y) + "px; width: "
                    + Math.abs(to.x - from.x) + "px; height: " + Math.abs(to.y - from.y) + "px");
        }
    }

    private void end(PointerEvent e) {
        if (from != null) {
            e.consume();
            List<Spatial> inside = new ArrayList<>();
            collect(view.getScene(), inside);
            stop();
            selection.click(inside, e.getModifiers());
        }
    }

    private void stop() {
        from = null;
        box.setShown(false);
    }

    /** Finds everything whose middle is in the box. A floor below the objects should not be selected with them. */
    private void collect(Spatial s, List<Spatial> inside) {
        if (s.getLocalCullHint() == CullHint.Always) {
            return;
        }
        if (s instanceof Node) {
            for (Spatial child : ((Node) s).getChildren()) {
                collect(child, inside);
            }
        } else if (s instanceof Geometry && s.getWorldBound() != null && s.getQueueBucket() != Bucket.Sky) {
            Vector3f middle = s.getWorldBound().getCenter();
            Vector2f p = SceneView.project(view.getCamera(), middle, getWidth(), getHeight());
            boolean in = depth(middle) > 0 && p.x >= Math.min(from.x, to.x) && p.x <= Math.max(from.x, to.x)
                    && p.y >= Math.min(from.y, to.y) && p.y <= Math.max(from.y, to.y);
            Spatial item = in ? resolver.apply(s) : null;
            if (item != null && !inside.contains(item)) {
                inside.add(item);
            }
        }
    }

    // --------------------------------------------------------------- drawing

    @Override
    public void update(float tpf) {
        // The hash is never 0, so setting that draws again.
        long now = 1 + view.getCamera().getViewProjectionMatrix().hashCode() * 31L;
        now = now * 31 + Float.floatToIntBits(getWidth()) * 17L + Float.floatToIntBits(getHeight());
        for (Spatial s : selection.getItems()) {
            now = now * 31 + s.getWorldTransform().hashCode();
            now = now * 31 + (s.getWorldBound() == null ? 0 : s.getWorldBound().getCenter().hashCode());
        }
        if (now != seen) {
            seen = now;
            requestPaint();
        }
    }

    /** How far a point is behind the plane at which the camera starts to see. */
    private float depth(Vector3f world) {
        Camera camera = view.getCamera();
        return world.subtract(camera.getLocation()).dot(camera.getDirection()) - camera.getFrustumNear();
    }

    @Override
    protected void paintContent(Painter painter) {
        List<Spatial> items = selection.getItems();
        for (int i = 0; i < items.size(); i++) {
            ColorRGBA color = getStyle(Styles.COLOR).clone();
            // The last one is what others follow.
            color.a *= i == items.size() - 1 ? 1 : 0.55f;
            paintCorners(painter, items.get(i), color);
        }
    }

    private void paintCorners(Painter painter, Spatial s, ColorRGBA color) {
        // The box of a geometry turns with it, and that of a node lies along the axes of the world.
        BoundingVolume bound = s instanceof Geometry ? ((Geometry) s).getModelBound() : s.getWorldBound();
        Vector3f half = new Vector3f();
        if (bound instanceof BoundingBox) {
            ((BoundingBox) bound).getExtent(half);
        } else if (bound instanceof BoundingSphere) {
            float r = ((BoundingSphere) bound).getRadius();
            half.set(r, r, r);
        } else {
            return;
        }
        if (Float.isInfinite(half.x) || Float.isNaN(half.x)) {
            return;
        }
        Matrix4f matrix = s instanceof Geometry ? ((Geometry) s).getWorldMatrix() : Matrix4f.IDENTITY;
        Vector3f[] corners = new Vector3f[CORNERS];
        for (int i = 0; i < CORNERS; i++) {
            Vector3f p = new Vector3f((i & 1) == 0 ? -half.x : half.x, (i & 2) == 0 ? -half.y : half.y,
                    (i & 4) == 0 ? -half.z : half.z);
            corners[i] = matrix.mult(p.addLocal(bound.getCenter()));
        }
        for (int i = 0; i < CORNERS; i++) {
            for (int axis = 0; axis < 3; axis++) {
                Vector3f other = corners[i ^ (1 << axis)];
                line(painter, corners[i], corners[i].clone().interpolateLocal(other, 0.22f), color);
            }
        }
    }

    private void line(Painter painter, Vector3f a, Vector3f b, ColorRGBA color) {
        float da = depth(a);
        float db = depth(b);
        if (da <= 0 && db <= 0) {
            return;
        }
        // The part behind the camera would be drawn upside down.
        Vector3f first = da > 0 ? a : b.clone().interpolateLocal(a, db / (db - da) * 0.999f);
        Vector3f second = db > 0 ? b : a.clone().interpolateLocal(b, da / (da - db) * 0.999f);
        Vector2f p = SceneView.project(view.getCamera(), first, getWidth(), getHeight());
        Vector2f q = SceneView.project(view.getCamera(), second, getWidth(), getHeight());
        painter.line(p.x, p.y, q.x, q.y, 1.5f, color);
    }
}
