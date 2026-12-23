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
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Transform;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Handles to move, turn and scale parts of a scene. It is an element that lies
 * over the view of the scene, so its lines are as smooth as all others, it is
 * never hidden by the scene, and it has the same size at any distance. Style
 * sheets call it "gizmo".
 *
 * <p>Add it to the {@link SceneView}, or to the panel of the screen, and give
 * it the camera that shows the scene. The control key makes the changes snap
 * to the steps that {@link #setSnap} sets.
 */
public class TransformGizmo extends UiElement implements UiRoot.Updating {

    /**
     * What the handles do.
     */
    public enum Mode {
        /** Arrows and squares to move. */
        MOVE,
        /** Rings to turn. */
        ROTATE,
        /** Boxes to scale. */
        SCALE
    }

    /**
     * What several targets turn around and grow from.
     */
    public enum Pivot {
        /** The middle between all targets. */
        CENTER,
        /** The target that was selected last. */
        LAST,
        /** Each target has its own origin. */
        EACH
    }

    private static final float SIZE = 90;
    private static final float HIT = 9;
    private static final int RING_POINTS = 64;
    private static final int NONE = -1;
    /** Handles 0 to 2 are the axes, 3 to 5 the planes across them, and 6 is the middle. */
    private static final int PLANE = 3;
    private static final int MIDDLE = 6;
    private static final ColorRGBA[] COLORS = {new ColorRGBA(1, 0.33f, 0.36f, 1),
        new ColorRGBA(0.45f, 0.83f, 0.3f, 1), new ColorRGBA(0.3f, 0.56f, 1, 1)};
    private static final ColorRGBA ACTIVE = new ColorRGBA(1, 0.85f, 0.3f, 1);

    private final Camera camera;
    private List<Spatial> targets = List.of();
    private Pivot pivot = Pivot.CENTER;
    private History history;
    private Mode mode = Mode.MOVE;
    private boolean local;
    private float moveSnap = 0.5f;
    private float angleSnap = 15;
    private float scaleSnap = 0.1f;

    private int hovered = NONE;
    private int active = NONE;
    private final Vector3f origin = new Vector3f();
    private final Vector3f[] axes = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};
    /** The length in the world that is SIZE long on the screen. */
    private float unit = 1;
    private boolean visible;
    private long seen;

    private List<Transform> startLocal;
    private List<Transform> startWorld;
    private Vector3f startOrigin;
    private Vector3f grab;
    private float turned;
    private float lastAngle;
    private Vector2f grabPoint;
    private String readout = "";

    /**
     * Creates a gizmo without a target.
     *
     * @param camera the camera whose picture this element covers
     */
    public TransformGizmo(Camera camera) {
        super("gizmo");
        this.camera = camera;
        css("position: absolute; inset: 0");
        on(EventType.POINTER_MOVE, e -> {
            if (active == NONE) {
                setHovered(handleAt(e.getPoint(this)));
            }
        });
        on(EventType.POINTER_LEAVE, e -> setHovered(NONE));
        on(EventType.DRAG_START, this::start);
        on(EventType.DRAG, this::drag);
        on(EventType.DRAG_END, e -> end());
        on(EventType.POINTER_CANCEL, e -> cancel());
        // A click on a handle must not select what is behind it.
        onClick(PointerEvent::consume);
    }

    /**
     * Chooses what the handles change.
     *
     * @param target a part of the scene, or null to hide the gizmo
     */
    public void setTarget(Spatial target) {
        setTargets(target == null ? List.of() : List.of(target));
    }

    /**
     * Chooses several parts of the scene that the handles change together.
     * Those that lie in others are left out, because they move with them.
     *
     * @param next the parts of the scene; the axes of the last one are used
     *     when the handles are not those of the world
     */
    public void setTargets(Collection<? extends Spatial> next) {
        end();
        List<Spatial> list = new ArrayList<>();
        for (Spatial s : next) {
            Spatial above = s.getParent();
            while (above != null && !next.contains(above)) {
                above = above.getParent();
            }
            if (above == null) {
                list.add(s);
            }
        }
        targets = list;
        seen = 0;
        requestPaint();
    }

    /**
     * Chooses what several targets turn around and grow from. At first this is
     * the middle between them.
     *
     * @param pivot the pivot
     */
    public void setPivot(Pivot pivot) {
        end();
        this.pivot = pivot;
        seen = 0;
    }

    /**
     * Returns what the handles change.
     *
     * @return the last part of the scene, or null
     */
    public Spatial getTarget() {
        return targets.isEmpty() ? null : targets.get(targets.size() - 1);
    }

    /**
     * Returns everything that the handles change.
     *
     * @return the parts of the scene
     */
    public List<Spatial> getTargets() {
        return Collections.unmodifiableList(targets);
    }

    /**
     * Chooses what the handles do.
     *
     * @param mode the mode
     */
    public void setMode(Mode mode) {
        end();
        this.mode = mode;
        seen = 0;
        requestPaint();
    }

    /**
     * Returns what the handles do.
     *
     * @return the mode
     */
    public Mode getMode() {
        return mode;
    }

    /**
     * Chooses the directions of the handles. Scaling always uses those of the
     * target.
     *
     * @param local true for the axes of the target, false for those of the
     *     world
     */
    public void setLocal(boolean local) {
        this.local = local;
        seen = 0;
    }

    /**
     * Remembers each drag as a step that can be undone.
     *
     * @param history remembers the steps, or null
     */
    public void setHistory(History history) {
        this.history = history;
    }

    /**
     * Sets the steps that changes snap to while the control key is held.
     *
     * @param move the distance, in world units
     * @param degrees the angle
     * @param scale the factor
     */
    public void setSnap(float move, float degrees, float scale) {
        moveSnap = move;
        angleSnap = degrees;
        scaleSnap = scale;
    }

    /**
     * Tells whether the user is dragging a handle.
     *
     * @return true during a drag
     */
    public boolean isActive() {
        return active != NONE;
    }

    private void setHovered(int handle) {
        if (handle != hovered) {
            hovered = handle;
            requestPaint();
        }
    }

    // --------------------------------------------------------------- placing

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        if (targets.isEmpty()) {
            return;
        }
        // Only draw again when the camera, the targets or the size has changed.
        long now = camera.getViewProjectionMatrix().hashCode();
        for (Spatial target : targets) {
            now = now * 31L + target.getWorldTransform().hashCode();
        }
        now = now * 31 + Float.floatToIntBits(getWidth()) * 17L + Float.floatToIntBits(getHeight()) + 1;
        if (now != seen) {
            seen = now;
            place();
            requestPaint();
        }
    }

    private void place() {
        Spatial target = getTarget();
        origin.set(target.getWorldTranslation());
        if (pivot == Pivot.CENTER && targets.size() > 1) {
            Vector3f min = origin.clone();
            Vector3f max = origin.clone();
            for (Spatial s : targets) {
                min.minLocal(s.getWorldTranslation());
                max.maxLocal(s.getWorldTranslation());
            }
            origin.interpolateLocal(min, max, 0.5f);
        }
        boolean own = local || mode == Mode.SCALE;
        for (int i = 0; i < 3; i++) {
            axes[i].set(0, 0, 0).set(i, 1);
            if (own) {
                target.getWorldRotation().mult(axes[i], axes[i]);
            }
        }
        float depth = origin.subtract(camera.getLocation()).dot(camera.getDirection());
        visible = depth > camera.getFrustumNear() || camera.isParallelProjection();
        Vector2f a = project(origin);
        Vector2f b = project(origin.add(camera.getUp()));
        unit = SIZE / Math.max(1e-4f, a.distance(b));
    }

    /** Converts a point in the world to a point of this element. */
    private Vector2f project(Vector3f world) {
        return SceneView.project(camera, world, getWidth(), getHeight());
    }

    private Vector2f at(float x, float y, float z) {
        return project(origin.add(axes[0].mult(x * unit)).addLocal(axes[1].mult(y * unit))
                .addLocal(axes[2].mult(z * unit)));
    }

    private Vector2f alongAxis(int axis, float length) {
        return at(axis == 0 ? length : 0, axis == 1 ? length : 0, axis == 2 ? length : 0);
    }

    /** The corners of the square across an axis. */
    private Vector2f[] square(int axis) {
        Vector2f[] corners = new Vector2f[4];
        float[][] at = {{0.26f, 0.26f}, {0.5f, 0.26f}, {0.5f, 0.5f}, {0.26f, 0.5f}};
        for (int i = 0; i < 4; i++) {
            float[] c = new float[3];
            c[(axis + 1) % 3] = at[i][0];
            c[(axis + 2) % 3] = at[i][1];
            corners[i] = at(c[0], c[1], c[2]);
        }
        return corners;
    }

    /** How directly the camera looks along an axis, from 0 to 1. */
    private float facing(int axis) {
        Vector3f view = camera.isParallelProjection() ? camera.getDirection()
                : origin.subtract(camera.getLocation()).normalizeLocal();
        return Math.abs(view.dot(axes[axis]));
    }

    private boolean isUsable(int handle) {
        // An arrow that points at the viewer, or a square seen from its edge, can't be dragged.
        if (handle < PLANE) {
            return mode == Mode.ROTATE || facing(handle) < 0.985f;
        }
        return handle == MIDDLE || facing(handle - PLANE) > 0.15f;
    }

    private Vector2f[] ring(int axis) {
        Vector2f[] points = new Vector2f[RING_POINTS];
        for (int i = 0; i < RING_POINTS; i++) {
            float a = i * FastMath.TWO_PI / RING_POINTS;
            float[] c = new float[3];
            c[(axis + 1) % 3] = FastMath.cos(a);
            c[(axis + 2) % 3] = FastMath.sin(a);
            points[i] = at(c[0], c[1], c[2]);
        }
        return points;
    }

    /** Tells whether a point of a ring is on the side that faces the camera. */
    private boolean isFront(int axis, int index) {
        float a = index * FastMath.TWO_PI / RING_POINTS;
        Vector3f p = axes[(axis + 1) % 3].mult(FastMath.cos(a)).addLocal(axes[(axis + 2) % 3].mult(FastMath.sin(a)));
        Vector3f view = camera.isParallelProjection() ? camera.getDirection()
                : origin.subtract(camera.getLocation()).normalizeLocal();
        return p.dot(view) < 0.03f;
    }

    // --------------------------------------------------------------- picking

    @Override
    protected boolean reactsAt(float x, float y) {
        return active != NONE || handleAt(new Vector2f(x, y)) != NONE;
    }

    private static float distance(Vector2f p, Vector2f a, Vector2f b) {
        Vector2f ab = b.subtract(a);
        float t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / Math.max(1e-6f, ab.lengthSquared())));
        return p.distance(a.add(ab.multLocal(t)));
    }

    private int handleAt(Vector2f p) {
        if (targets.isEmpty() || !visible || p == null) {
            return NONE;
        }
        if (mode != Mode.ROTATE && p.distance(project(origin)) < HIT) {
            return MIDDLE;
        }
        int best = NONE;
        float closest = HIT;
        for (int axis = 0; axis < 3; axis++) {
            if (mode == Mode.ROTATE) {
                Vector2f[] ring = ring(axis);
                for (int i = 0; i < RING_POINTS; i++) {
                    float d = isFront(axis, i) ? distance(p, ring[i], ring[(i + 1) % RING_POINTS]) : HIT;
                    if (d < closest) {
                        closest = d;
                        best = axis;
                    }
                }
            } else if (isUsable(axis)) {
                float d = distance(p, alongAxis(axis, 0.15f), alongAxis(axis, 1.15f));
                if (d < closest) {
                    closest = d;
                    best = axis;
                }
            }
        }
        for (int axis = 0; axis < 3 && best == NONE && mode == Mode.MOVE; axis++) {
            if (isUsable(PLANE + axis) && isInside(p, square(axis))) {
                best = PLANE + axis;
            }
        }
        return best;
    }

    private static boolean isInside(Vector2f p, Vector2f[] corners) {
        int sides = 0;
        for (int i = 0; i < 4; i++) {
            Vector2f a = corners[i];
            Vector2f b = corners[(i + 1) % 4];
            sides += (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) > 0 ? 1 : -1;
        }
        return Math.abs(sides) == 4;
    }

    // -------------------------------------------------------------- dragging

    private Ray rayAt(Vector2f p) {
        return SceneView.rayAt(camera, p.x / getWidth(), p.y / getHeight());
    }

    private static Vector3f hitPlane(Ray ray, Vector3f point, Vector3f normal) {
        float slope = ray.getDirection().dot(normal);
        if (Math.abs(slope) < 1e-4f) {
            return null;
        }
        float t = point.subtract(ray.getOrigin()).dot(normal) / slope;
        return t < 0 ? null : ray.getOrigin().add(ray.getDirection().mult(t));
    }

    /** The point of the handle that is below the pointer. */
    private Vector3f hit(Vector2f p) {
        Vector3f start = startOrigin;
        if (active >= PLANE) {
            return hitPlane(rayAt(p), start, active == MIDDLE ? camera.getDirection() : axes[active - PLANE]);
        }
        // The plane through the axis that faces the camera best.
        Vector3f axis = axes[active];
        Vector3f view = start.subtract(camera.getLocation());
        Vector3f normal = axis.cross(view).crossLocal(axis).normalizeLocal();
        Vector3f h = hitPlane(rayAt(p), start, normal);
        return h == null ? null : start.add(axis.mult(h.subtractLocal(start).dot(axis)));
    }

    private void start(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        int handle = handleAt(p);
        if (handle == NONE || e.getButton() != PointerEvent.PRIMARY) {
            return;
        }
        e.consume();
        active = handle;
        startOrigin = origin.clone();
        startLocal = locals();
        startWorld = new ArrayList<>();
        targets.forEach(s -> startWorld.add(s.getWorldTransform().clone()));
        grabPoint = p;
        turned = 0;
        lastAngle = angleAt(p);
        grab = mode == Mode.ROTATE ? null : hit(p);
        setState("dragging", true);
        requestPaint();
    }

    /** The angle of the pointer around the middle, counted against the clock as seen on the screen. */
    private float angleAt(Vector2f p) {
        // The middle of a group can move while it turns.
        Vector2f c = project(startOrigin);
        return FastMath.atan2(-(p.y - c.y), p.x - c.x);
    }

    private static float snap(float value, float step) {
        return step <= 0 ? value : Math.round(value / step) * step;
    }

    private void drag(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (active == NONE || p == null) {
            return;
        }
        e.consume();
        boolean snap = e.isHeld(KeyEvent.CTRL);
        if (mode == Mode.ROTATE) {
            rotate(p, snap);
        } else {
            Vector3f now = hit(p);
            if (now == null || grab == null) {
                return;
            }
            if (mode == Mode.MOVE) {
                move(now.subtract(grab), snap);
            } else {
                scale(p, now, snap);
            }
        }
        seen = 0;
        changed();
    }

    private List<Transform> locals() {
        List<Transform> result = new ArrayList<>();
        targets.forEach(s -> result.add(s.getLocalTransform().clone()));
        return result;
    }

    private static void apply(List<Spatial> spatials, List<Transform> transforms) {
        for (int i = 0; i < spatials.size(); i++) {
            spatials.get(i).setLocalTransform(transforms.get(i).clone());
        }
    }

    /** Puts the targets back to where the drag began. */
    private void cancel() {
        if (active != NONE) {
            apply(targets, startLocal);
            changed();
            end();
        }
    }

    /** Remembers that the targets have changed since the drag began. */
    private void changed() {
        if (history != null) {
            List<Spatial> moved = targets;
            history.changed(mode == Mode.MOVE ? "move" : mode == Mode.ROTATE ? "rotation" : "scale", this,
                    startLocal, locals(), transforms -> apply(moved, transforms));
        }
    }

    private static void setWorldPlace(Spatial s, Vector3f place) {
        s.setLocalTranslation(s.getParent() == null ? place : s.getParent().worldToLocal(place, null));
    }

    private void move(Vector3f offset, boolean snap) {
        Vector3f way = offset;
        if (snap) {
            way = new Vector3f();
            for (Vector3f axis : axes) {
                way.addLocal(axis.mult(snap(offset.dot(axis), moveSnap)));
            }
        }
        for (int i = 0; i < targets.size(); i++) {
            setWorldPlace(targets.get(i), startWorld.get(i).getTranslation().add(way));
        }
        readout = active < 3 ? String.format(Locale.ROOT, "%+.2f", way.dot(axes[active]))
                : String.format(Locale.ROOT, "%.2f, %.2f, %.2f", way.x, way.y, way.z);
    }

    private void rotate(Vector2f p, boolean snap) {
        float angle = angleAt(p);
        float step = angle - lastAngle;
        step -= FastMath.TWO_PI * Math.round(step / FastMath.TWO_PI);
        lastAngle = angle;
        // A ring that faces away turns the other way on the screen.
        Vector3f view = startOrigin.subtract(camera.getLocation());
        turned += view.dot(axes[active]) < 0 ? step : -step;
        float degrees = turned * FastMath.RAD_TO_DEG;
        degrees = snap ? snap(degrees, angleSnap) : degrees;
        Quaternion turn = new Quaternion().fromAngleAxis(degrees * FastMath.DEG_TO_RAD, axes[active]);
        for (int i = 0; i < targets.size(); i++) {
            Spatial target = targets.get(i);
            Quaternion world = turn.mult(startWorld.get(i).getRotation());
            if (target.getParent() != null) {
                world = target.getParent().getWorldRotation().inverse().multLocal(world);
            }
            target.setLocalRotation(world.normalizeLocal());
            if (isMovedAround(i)) {
                Vector3f offset = startWorld.get(i).getTranslation().subtract(startOrigin);
                setWorldPlace(target, startOrigin.add(turn.multLocal(offset)));
            }
        }
        readout = String.format(Locale.ROOT, "%.1f\u00b0", degrees);
    }

    /** Tells whether a target is away from the pivot. */
    private boolean isMovedAround(int index) {
        return pivot != Pivot.EACH && targets.size() > 1
                && !startWorld.get(index).getTranslation().equals(startOrigin);
    }

    private void scale(Vector2f p, Vector3f now, boolean snap) {
        float factor;
        if (active == MIDDLE) {
            factor = (float) Math.exp((p.x - grabPoint.x - p.y + grabPoint.y) * 0.008f);
        } else {
            float before = grab.subtract(startOrigin).dot(axes[active]);
            factor = Math.abs(before) < 1e-5f ? 1 : now.subtract(startOrigin).dot(axes[active]) / before;
        }
        factor = snap ? snap(factor, scaleSnap) : factor;
        // A size of zero could never be scaled back.
        factor = Math.abs(factor) < 0.01f ? 0.01f : factor;
        for (int i = 0; i < targets.size(); i++) {
            Vector3f size = startLocal.get(i).getScale().clone();
            Vector3f offset = startWorld.get(i).getTranslation().subtract(startOrigin);
            if (active == MIDDLE) {
                size.multLocal(factor);
                offset.multLocal(factor);
            } else {
                size.set(active, size.get(active) * factor);
                offset.addLocal(axes[active].mult(offset.dot(axes[active]) * (factor - 1)));
            }
            targets.get(i).setLocalScale(size);
            if (isMovedAround(i)) {
                setWorldPlace(targets.get(i), startOrigin.add(offset));
            }
        }
        readout = String.format(Locale.ROOT, "\u00d7%.2f", factor);
    }

    private void end() {
        if (active != NONE) {
            active = NONE;
            hovered = NONE;
            seen = 0;
            setState("dragging", false);
            if (history != null) {
                history.finish();
            }
            requestPaint();
        }
    }

    // --------------------------------------------------------------- drawing

    private ColorRGBA colorOf(int handle, float opacity) {
        ColorRGBA c = handle == active || active == NONE && handle == hovered ? ACTIVE
                : handle == MIDDLE ? ColorRGBA.White : COLORS[handle % 3];
        boolean dim = active != NONE && active != handle;
        return new ColorRGBA(c.r, c.g, c.b, opacity * (dim ? 0.35f : 1));
    }

    @Override
    protected void paintContent(Painter p) {
        if (targets.isEmpty() || !visible || getWidth() <= 0) {
            return;
        }
        if (mode == Mode.ROTATE) {
            paintRings(p);
        } else {
            paintAxes(p);
        }
        if (active != NONE && !readout.isEmpty()) {
            Vector2f c = project(origin);
            paintReadout(p, c.x, c.y + SIZE * 0.5f);
        }
    }

    private void paintReadout(Painter p, float x, float y) {
        TextLayout text = new TextLayout(readout,
                getRoot().getContext().getFont(getStyle(Styles.FONT)), getStyle(Styles.FONT_SIZE).getValue(), 1, 0,
                Float.POSITIVE_INFINITY, false, false);
        float left = Math.round(x - text.getWidth() * 0.5f);
        float top = Math.round(y);
        p.roundRect(left - 7, top - 3, text.getWidth() + 14, text.getHeight() + 6, 5,
                Paint.color(new ColorRGBA(0.05f, 0.06f, 0.08f, 0.85f)));
        p.text(text, left, top, getStyle(Styles.COLOR));
    }

    private void paintAxes(Painter p) {
        Vector2f c = project(origin);
        if (mode == Mode.MOVE) {
            for (int axis = 0; axis < 3; axis++) {
                int handle = PLANE + axis;
                if (isUsable(handle)) {
                    Vector2f[] q = square(axis);
                    Paint fill = Paint.color(colorOf(handle, handle == hovered || handle == active ? 0.55f : 0.3f));
                    float[] line = new float[8];
                    for (int i = 0; i < 4; i++) {
                        line[i * 2] = q[i].x;
                        line[i * 2 + 1] = q[i].y;
                    }
                    p.quad(line, fill);
                    p.polyline(line, 4, true, 1.5f, colorOf(handle, 0.9f));
                }
            }
        }
        Integer[] order = {0, 1, 2};
        // The axis that points away the most is drawn first.
        Arrays.sort(order, (a, b) -> Float.compare(axes[b].dot(camera.getDirection()),
                axes[a].dot(camera.getDirection())));
        for (int axis : order) {
            if (!isUsable(axis)) {
                continue;
            }
            ColorRGBA color = colorOf(axis, 1);
            Vector2f from = alongAxis(axis, 0.12f);
            Vector2f to = alongAxis(axis, 0.94f);
            p.line(from.x, from.y, to.x, to.y, 3, color);
            Vector2f tip = alongAxis(axis, 1.15f);
            if (mode == Mode.SCALE) {
                p.roundRect(to.x - 6, to.y - 6, 12, 12, 2, Paint.color(color));
            } else {
                arrow(p, to, tip, color);
            }
        }
        p.circle(c.x, c.y, 6, Paint.color(new ColorRGBA(0.05f, 0.06f, 0.08f, 0.6f)));
        p.circle(c.x, c.y, 4.5f, Paint.color(colorOf(MIDDLE, 1)));
    }

    private static void arrow(Painter p, Vector2f from, Vector2f to, ColorRGBA color) {
        Vector2f d = to.subtract(from);
        float length = d.length();
        if (length < 1e-3f) {
            return;
        }
        d.divideLocal(length);
        float half = 6.5f;
        p.triangle(to.x, to.y, from.x - d.y * half, from.y + d.x * half, from.x + d.y * half, from.y - d.x * half, 1,
                Paint.color(color));
    }

    private void paintRings(Painter p) {
        for (int pass = 0; pass < 2; pass++) {
            boolean front = pass == 1;
            for (int axis = 0; axis < 3; axis++) {
                Vector2f[] ring = ring(axis);
                boolean lit = axis == active || active == NONE && axis == hovered;
                float width = front ? lit ? 4 : 3 : 1.5f;
                ColorRGBA color = colorOf(axis, front ? 1 : 0.28f);
                int first = 0;
                // Start where a visible part begins, so that it is drawn in one piece.
                while (first < RING_POINTS && !(isFront(axis, first) == front
                        && isFront(axis, (first + RING_POINTS - 1) % RING_POINTS) != front)) {
                    first++;
                }
                boolean whole = first == RING_POINTS;
                if (whole && isFront(axis, 0) != front) {
                    continue;
                }
                float[] line = new float[(RING_POINTS + 1) * 2];
                int n = 0;
                for (int i = 0; i <= RING_POINTS; i++) {
                    int k = (first + i) % RING_POINTS;
                    if (i < RING_POINTS && (whole || isFront(axis, k) == front)) {
                        line[n * 2] = ring[k].x;
                        line[n * 2 + 1] = ring[k].y;
                        n++;
                    } else if (n > 1) {
                        p.polyline(line, n, whole, width, color);
                        n = 0;
                    } else {
                        n = 0;
                    }
                }
            }
        }
    }
}
