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
package com.jme3.ui;

import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.input.KeyInput;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.event.ComposeEvent;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.TextEvent;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.event.UiEvent;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Turns input into events for elements and for other spatials. It knows nothing
 * about devices: {@link UiState} feeds it from the input manager, and tests or
 * other sources, such as a VR controller, can feed it in the same way.
 *
 * <p>The methods that take input return whether the user interface used it. If
 * so, the game should ignore it.
 */
public class UiInput {

    /** How far the pointer moves, in pixels, before a press becomes a drag. */
    private static final float DRAG_DISTANCE = 4;
    private static final double MULTI_CLICK_TIME = 0.4;
    /** How far a ray has to turn (about 0.6 degrees) or move until it drags. */
    private static final float RAY_DRAG_COS = 0.99995f;
    private static final float RAY_DRAG_DISTANCE = 0.02f;

    private static final class Layer {
        private final Spatial scene;
        private final ViewPort viewPort;

        private Layer(Spatial scene, ViewPort viewPort) {
            this.scene = scene;
            this.viewPort = viewPort;
        }
    }

    private static final class Target {
        private Spatial spatial;
        private Ray ray;
        private Vector3f contact;
    }

    private static final class Overlay {
        private final UiElement element;
        private final Spatial owner;
        private final Runnable dismiss;

        private Overlay(UiElement element, Spatial owner, Runnable dismiss) {
            this.element = element;
            this.owner = owner;
            this.dismiss = dismiss;
        }
    }

    /**
     * Holds the text that was copied.
     */
    public interface Clipboard {
        /**
         * Returns the text.
         *
         * @return the text (not null)
         */
        String getText();

        /**
         * Replaces the text.
         *
         * @param text the new text
         * @return false if that was not possible, so that cut text must stay
         */
        boolean setText(String text);
    }

    private static final class LocalClipboard implements Clipboard {
        private String text = "";

        @Override
        public String getText() {
            return text;
        }

        @Override
        public boolean setText(String text) {
            this.text = text;
            return true;
        }
    }

    private final List<Overlay> overlays = new ArrayList<>();
    private Clipboard clipboard = new LocalClipboard();
    private List<Spatial> focusPath = new ArrayList<>();
    private final List<Layer> layers = new ArrayList<>();
    private final List<ScopedAction> actions = new ArrayList<>();
    private final List<Modal> modals = new ArrayList<>();
    private List<Spatial> hovered = new ArrayList<>();
    private Target over = new Target();
    private Layer captureLayer;
    private Spatial captured;
    private int capturedButton = -1;
    private int lostButton = -1;
    private boolean capturedWorks;
    private Spatial dragSource;
    private Spatial dropTarget;
    private boolean dropAccepted;
    private PointerEvent.Drag drag;
    private float pressX;
    private float pressY;
    private float lastX;
    private float lastY;
    private int clicks;
    private Spatial lastClicked;
    private double lastClickTime = -10;
    private double time;
    private int modifiers;
    private Spatial focus;
    private Ray customRay;
    private Ray pressRay;
    private boolean pointerPresent = true;
    private boolean focusedByClicks = true;
    private int lastButton;

    /**
     * Lets the pointer reach a scene. Scenes that are added later are on top.
     *
     * @param scene the root of the scene: a GUI node, the root node, or a part
     *     of it
     * @param viewPort the view that shows the scene
     */
    public void addScene(Spatial scene, ViewPort viewPort) {
        layers.add(new Layer(scene, viewPort));
    }

    /**
     * Stops the pointer from reaching a scene.
     *
     * @param scene the scene that was added
     */
    public void removeScene(Spatial scene) {
        layers.removeIf(layer -> layer.scene == scene);
    }

    /** An action whose shortcut works. */
    private static final class ScopedAction {
        private final UiAction action;
        private final Spatial scope;

        private ScopedAction(UiAction action, Spatial scope) {
            this.action = action;
            this.scope = scope;
        }
    }

    /** Something that keeps all input to itself. */
    private static final class Modal {
        private final Spatial spatial;
        private final Runnable dismiss;
        private Spatial focusBefore;

        private Modal(Spatial spatial, Runnable dismiss, Spatial focusBefore) {
            this.spatial = spatial;
            this.dismiss = dismiss;
            this.focusBefore = focusBefore;
        }
    }

    /**
     * Makes the shortcut of an action work, except while a dialog blocks
     * everything else. While the user types, only shortcuts with the control,
     * alt or meta key and the function keys work.
     *
     * @param action the action
     */
    public void addAction(UiAction action) {
        addAction(action, null);
    }

    /**
     * Makes the shortcut of an action work as long as a part of the interface
     * can be used, for example the actions of a dialog.
     *
     * @param action the action
     * @param scope what the action belongs to; the shortcut waits while this is
     *     not in a scene, or behind a dialog
     */
    public void addAction(UiAction action, Spatial scope) {
        actions.add(new ScopedAction(action, scope));
    }

    /**
     * Makes the shortcut of an action stop working.
     *
     * @param action the action
     */
    public void removeAction(UiAction action) {
        actions.removeIf(scoped -> scoped.action == action);
    }

    /**
     * Keeps all input inside of one spatial, for dialogs. Everything else acts
     * as if it were covered. If there are several, the last one gets the input.
     * It ends with {@link #removeModal(Spatial)}, or when the spatial is taken
     * out of the scene.
     *
     * @param spatial the only spatial that gets input
     * @param dismiss called when the user presses the escape key, or null to
     *     ignore it
     */
    public void addModal(Spatial spatial, Runnable dismiss) {
        removeModal(spatial);
        modals.add(new Modal(spatial, dismiss, focus));
        if (focus != null && !belongsTo(focus, spatial)) {
            setFocus(null, false);
        }
        update(0);
    }

    /**
     * Ends what {@link #addModal} started, and gives the keyboard back to what
     * had it before.
     *
     * @param spatial the spatial that got all input
     */
    public void removeModal(Spatial spatial) {
        for (int i = modals.size() - 1; i >= 0; i--) {
            Modal ended = modals.get(i);
            if (ended.spatial != spatial) {
                continue;
            }
            modals.remove(i);
            if (i < modals.size()) {
                // One that was opened later still has the input.
                Modal next = modals.get(i);
                if (next.focusBefore == null || isInside(next.focusBefore, spatial)) {
                    next.focusBefore = ended.focusBefore;
                }
            } else if (ended.focusBefore != null && isAttached(ended.focusBefore)) {
                setFocus(ended.focusBefore, false);
            }
        }
    }

    /**
     * Returns the spatial that all input is kept in.
     *
     * @return the spatial, or null if there is none
     */
    public Spatial getModal() {
        return modals.isEmpty() ? null : modals.get(modals.size() - 1).spatial;
    }

    private void dropDetachedModals() {
        for (int i = modals.size() - 1; i >= 0; i--) {
            if (i < modals.size() && !isAttached(modals.get(i).spatial)) {
                removeModal(modals.get(i).spatial);
            }
        }
    }

    private static boolean isInside(Spatial s, Spatial ancestor) {
        for (Spatial p = s; p != null; p = p.getParent()) {
            if (p == ancestor) {
                return true;
            }
        }
        return false;
    }

    private Overlay overlayOf(Spatial s) {
        for (Overlay overlay : overlays) {
            if (overlay.element == s) {
                return overlay;
            }
        }
        return null;
    }

    /** Like isInside, but an overlay counts as a part of what opened it. */
    private boolean belongsTo(Spatial s, Spatial ancestor) {
        Spatial p = s;
        while (p != null) {
            if (p == ancestor) {
                return true;
            }
            Overlay overlay = overlayOf(p);
            p = overlay == null ? p.getParent() : overlay.owner;
        }
        return false;
    }

    /**
     * Adds an element that floats above the others, such as a menu. A press
     * outside of it, or the escape key, dismisses it. While a modal element is
     * shown, its overlays get input too.
     *
     * @param element the floating element
     * @param owner the spatial that opened it, or null; a press on it does not
     *     dismiss the overlay
     * @param dismiss called to close it; has to call {@link
     *     #removeOverlay(UiElement)}
     */
    public void addOverlay(UiElement element, Spatial owner, Runnable dismiss) {
        removeOverlay(element);
        overlays.add(new Overlay(element, owner, dismiss));
    }

    /**
     * Ends what {@link #addOverlay} started.
     *
     * @param element the floating element
     */
    public void removeOverlay(UiElement element) {
        overlays.removeIf(overlay -> overlay.element == element);
    }

    /** Closes the overlays that a press lies outside of. */
    private boolean dismissOutside(Spatial target) {
        boolean dismissed = false;
        for (Overlay overlay : new ArrayList<>(overlays)) {
            if (overlays.contains(overlay) && !belongsTo(target, overlay.element)
                    && (overlay.owner == null || !isInside(target, overlay.owner))) {
                overlay.dismiss.run();
                dismissed = true;
            }
        }
        return dismissed;
    }

    /**
     * Returns the text that was copied.
     *
     * @return the clipboard (not null)
     */
    public Clipboard getClipboard() {
        return clipboard;
    }

    /**
     * Connects the clipboard of the operating system. Without one, copied text
     * stays in this user interface.
     *
     * @param clipboard the clipboard (not null)
     */
    public void setClipboard(Clipboard clipboard) {
        this.clipboard = clipboard;
    }

    /**
     * Returns the pointer shape that the element under the pointer asks for
     * with the "cursor" style.
     *
     * @return the name of the shape, for example "default" or "text"
     */
    public String getCursor() {
        Spatial s = captured != null ? captured : over.spatial;
        while (s != null && !(s instanceof UiElement)) {
            s = s.getParent();
        }
        return s == null ? "default" : ((UiElement) s).getStyle(Styles.CURSOR);
    }

    /**
     * Returns the place of the pointer in an element.
     *
     * @param element an element below the pointer, or one that holds it
     * @return the distances from the left and the top, or null if the pointer is
     *     not over the interface
     */
    public Vector2f getPointer(UiElement element) {
        return over.ray == null ? null : event(element, -1, 0, 0).getPoint(element);
    }

    /**
     * Returns what is dragged at the moment.
     *
     * @return the data of the drag, or null if nothing is dragged
     */
    public Object getDragData() {
        return dragSource == null ? null : event(null, capturedButton, 0, 0).getDragData();
    }

    /**
     * Tells whether what is dragged could be dropped here.
     *
     * @return true if something below the pointer takes it
     */
    public boolean isDropAccepted() {
        return dropAccepted;
    }

    /** Tells whether a spatial is still in one of the scenes. */
    private boolean isAttached(Spatial s) {
        for (Layer layer : layers) {
            if (isInside(s, layer.scene)) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------- pointer

    private Ray rayFor(Layer layer, float x, float y, boolean held) {
        Camera cam = layer.viewPort.getCamera();
        if (isScreenSpace(layer)) {
            return new Ray(new Vector3f(x, y, 1e4f), new Vector3f(0, 0, -1));
        }
        if (customRay != null) {
            return customRay;
        }
        if (!held && (x < cam.getViewPortLeft() * cam.getWidth() || x > cam.getViewPortRight() * cam.getWidth()
                || y < cam.getViewPortBottom() * cam.getHeight() || y > cam.getViewPortTop() * cam.getHeight())) {
            return null;
        }
        Vector2f screen = new Vector2f(x, y);
        Vector3f near = cam.getWorldCoordinates(screen, 0);
        Vector3f far = cam.getWorldCoordinates(screen, 1);
        return new Ray(near, far.subtractLocal(near).normalizeLocal());
    }

    private static boolean isScreenSpace(Layer layer) {
        return layer.scene.getQueueBucket() == Bucket.Gui;
    }

    /**
     * Points into 3D scenes with a ray instead of the mouse, for example from a
     * VR controller.
     *
     * @param ray the ray in world coordinates, or null to use the mouse again
     */
    public void setPointerRay(Ray ray) {
        customRay = ray == null ? null : ray.clone();
    }

    /**
     * Tells whether there is a pointer. Nothing is below it while the cursor is
     * hidden, for example because the mouse turns the camera.
     *
     * @param present false while there is none
     */
    public void setPointerPresent(boolean present) {
        pointerPresent = present;
    }

    /**
     * Chooses whether a click gives the keyboard to what was clicked. Turn it
     * off in games whose keys must keep working after a click on a button. Text
     * fields always get the keyboard.
     *
     * @param focused false to leave the keyboard alone
     */
    public void setFocusedByClicks(boolean focused) {
        focusedByClicks = focused;
    }

    /**
     * Tells whether a ray can hit something that reacts. This only looks at
     * bounding volumes, and most of a scene never needs an exact test.
     */
    private static boolean canReact(Spatial s, Ray ray) {
        if (s.getLocalCullHint() == Spatial.CullHint.Always) {
            return false;
        }
        BoundingVolume bound = s.getWorldBound();
        if (bound == null || !bound.intersects(ray)) {
            return false;
        }
        Interaction interaction = Interaction.peek(s);
        if (s instanceof UiElement || interaction != null && interaction.isActive()) {
            return true;
        }
        if (s instanceof Node) {
            for (Spatial child : ((Node) s).getChildren()) {
                if (canReact(child, ray)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Target find(float x, float y) {
        Target target = new Target();
        for (int i = layers.size() - 1; i >= 0 && (pointerPresent || customRay != null); i--) {
            Layer layer = layers.get(i);
            Ray ray = rayFor(layer, x, y, false);
            if (ray == null || !isScreenSpace(layer) && !canReact(layer.scene, ray)) {
                continue;
            }
            CollisionResults results = new CollisionResults();
            layer.scene.collideWith(ray, results);
            if (isScreenSpace(layer)) {
                // On the screen, what is drawn last is on top. The distances of
                // elements in one plane are equal, and sorting keeps their order.
                find(results, ray, true, target);
            } else {
                find(results, ray, false, target);
            }
            if (target.spatial != null) {
                target.ray = ray;
                return target;
            }
        }
        return target;
    }

    private void find(CollisionResults results, Ray ray, boolean lastWins, Target target) {
        float distance = Float.NaN;
        Spatial modal = getModal();
        for (CollisionResult result : results) {
            if (target.spatial != null && (!lastWins || result.getDistance() > distance + 1e-3f)) {
                return;
            }
            Geometry geometry = result.getGeometry();
            Spatial found;
            if (geometry.getCullHint() == Spatial.CullHint.Always || geometry.getQueueBucket() == Bucket.Sky) {
                continue;
            }
            if (geometry instanceof PlaneBatch.UiGeometry) {
                found = ((PlaneBatch.UiGeometry) geometry).pickElement(ray);
            } else {
                found = interactive(geometry);
                if (found == null) {
                    if (!lastWins && geometry.getQueueBucket() != Bucket.Transparent
                            && geometry.getQueueBucket() != Bucket.Translucent) {
                        // A wall in front of a panel protects it.
                        return;
                    }
                    continue;
                }
            }
            if (found != null && (modal == null || belongsTo(found, modal))) {
                target.spatial = found;
                target.contact = result.getContactPoint();
                distance = result.getDistance();
            }
        }
    }

    private static Spatial interactive(Spatial geometry) {
        for (Spatial s = geometry; s != null; s = s.getParent()) {
            Interaction interaction = Interaction.peek(s);
            if (interaction != null && interaction.isActive()) {
                return s;
            }
        }
        return null;
    }

    private PointerEvent event(Spatial target, int button, float dx, float dy) {
        return new PointerEvent(target, lastX, lastY, button, clicks, modifiers, dx, dy, over.ray, over.contact,
                drag);
    }

    /** Sends an event unless its target is disabled. */
    private PointerEvent send(EventType<PointerEvent> type, Spatial target, PointerEvent event) {
        if (isDisabled(target)) {
            // Disabled widgets still cover what is behind them.
            event.consume();
            return event;
        }
        return UiEvent.dispatch(type, event);
    }

    private static List<Spatial> pathOf(Spatial s) {
        List<Spatial> path = new ArrayList<>();
        for (Spatial p = s; p != null; p = p.getParent()) {
            if (p instanceof UiElement || Interaction.peek(p) != null) {
                path.add(p);
            }
        }
        Collections.reverse(path);
        return path;
    }

    private void setOver(Target target) {
        Spatial before = over.spatial;
        over = target;
        if (before == target.spatial) {
            return;
        }
        List<Spatial> path = pathOf(target.spatial);
        List<Spatial> old = hovered;
        hovered = path;
        for (int i = old.size() - 1; i >= 0; i--) {
            if (!path.contains(old.get(i))) {
                hover(old.get(i), false);
            }
        }
        for (Spatial s : path) {
            if (!old.contains(s)) {
                hover(s, true);
            }
        }
    }

    private void hover(Spatial s, boolean on) {
        setState(s, "hover", on);
        if (!on) {
            setState(s, "pressed", false);
        }
        Interaction interaction = Interaction.peek(s);
        if (interaction != null && (!on || interaction.isEnabled())) {
            interaction.fire(on ? EventType.POINTER_ENTER : EventType.POINTER_LEAVE, event(s, -1, 0, 0));
        }
    }

    private static void setState(Spatial s, String state, boolean on) {
        if (s instanceof UiElement) {
            ((UiElement) s).setState(state, on);
        } else {
            Interaction interaction = Interaction.peek(s);
            if (interaction != null) {
                interaction.setState(state, on);
            }
        }
    }

    /**
     * Takes a movement of the pointer.
     *
     * @param x the new place, from the left of the screen
     * @param y the new place, from the bottom of the screen
     * @return true if the user interface used it
     */
    public boolean pointerMoved(float x, float y) {
        float dx = x - lastX;
        float dy = y - lastY;
        lastX = x;
        lastY = y;
        setOver(find(x, y));
        if (captured != null) {
            return dragTo(dx, dy);
        }
        if (over.spatial == null) {
            return false;
        }
        send(EventType.POINTER_MOVE, over.spatial, event(over.spatial, -1, dx, dy));
        return true;
    }

    private boolean dragTo(float dx, float dy) {
        // Elements that hold the pointer get a ray even beyond their edges.
        Ray ray = rayFor(captureLayer, lastX, lastY, true);
        PointerEvent.Drag moved = drag == null ? new PointerEvent.Drag(pressX, pressY) : drag;
        Vector3f contact = over.spatial == captured ? over.contact : null;
        if (dragSource == null) {
            if (!isDraggedFar(ray) || drag != null) {
                send(EventType.POINTER_MOVE, captured, new PointerEvent(captured, lastX, lastY, capturedButton,
                        clicks, modifiers, dx, dy, ray, contact, moved));
                return true;
            }
            drag = moved;
            dragSource = listener(captured, EventType.DRAG_START, EventType.DRAG);
            if (dragSource != null) {
                // The event starts where the button went down, so nothing jumps.
                Ray start = pressRay;
                send(EventType.DRAG_START, dragSource, new PointerEvent(dragSource, pressX, pressY,
                        capturedButton, clicks, modifiers, 0, 0, start, contact, drag));
            }
        }
        send(EventType.POINTER_MOVE, captured, new PointerEvent(captured, lastX, lastY, capturedButton, clicks,
                modifiers, dx, dy, ray, contact, drag));
        if (dragSource != null) {
            send(EventType.DRAG, dragSource, new PointerEvent(dragSource, lastX, lastY, capturedButton, clicks,
                    modifiers, dx, dy, ray, contact, drag));
            updateDropTarget();
        }
        return true;
    }

    private boolean isDraggedFar(Ray ray) {
        if (customRay != null && pressRay != null && !isScreenSpace(captureLayer)) {
            return pressRay.getDirection().dot(ray.getDirection()) < RAY_DRAG_COS
                    || pressRay.getOrigin().distance(ray.getOrigin()) > RAY_DRAG_DISTANCE;
        }
        return Math.abs(lastX - pressX) + Math.abs(lastY - pressY) >= DRAG_DISTANCE;
    }

    private static Spatial listener(Spatial from, EventType<?>... types) {
        for (Spatial s = from; s != null; s = s.getParent()) {
            Interaction interaction = Interaction.peek(s);
            for (EventType<?> type : types) {
                if (interaction != null && interaction.listensTo(type)) {
                    return s;
                }
            }
        }
        return null;
    }

    private void updateDropTarget() {
        if (event(null, capturedButton, 0, 0).getDragData() == null) {
            return;
        }
        Spatial target = over.spatial == null ? null : listener(over.spatial, EventType.DRAG_OVER, EventType.DROP);
        boolean accepted = target != null;
        if (target != null && Interaction.of(target).listensTo(EventType.DRAG_OVER)) {
            PointerEvent asked = send(EventType.DRAG_OVER, target, event(target, capturedButton, 0, 0));
            accepted = asked.isConsumed();
            // What refuses the data can lie in something that takes it.
            target = accepted ? asked.getCurrentTarget() : target;
        }
        if (dropTarget != null && dropTarget != target) {
            setState(dropTarget, "drop", false);
            send(EventType.DRAG_LEAVE, dropTarget, event(dropTarget, capturedButton, 0, 0));
        }
        dropTarget = target;
        dropAccepted = accepted;
        if (target != null) {
            setState(target, "drop", accepted);
        }
    }

    /**
     * Takes a press or a release of a button.
     *
     * @param button the button, see {@link PointerEvent}
     * @param pressed true for a press
     * @param x the place, from the left of the screen
     * @param y the place, from the bottom of the screen
     * @return true if the user interface used it
     */
    public boolean pointerButton(int button, boolean pressed, float x, float y) {
        if (x != lastX || y != lastY) {
            pointerMoved(x, y);
        }
        if (pressed) {
            lostButton = -1;
            return press(button);
        }
        if (captured == null) {
            // The press was used, so the game must not see a release on its own.
            boolean lost = button == lostButton;
            lostButton = -1;
            return lost;
        }
        if (button == capturedButton) {
            release();
        }
        return true;
    }

    /**
     * Ends a press or a drag without its effect, for example when the window
     * loses the focus. What holds the pointer gets a {@link
     * EventType#POINTER_CANCEL}.
     */
    public void cancelPointer() {
        if (captured == null) {
            return;
        }
        Spatial target = captured;
        Spatial source = dragSource;
        Spatial drop = dropTarget;
        PointerEvent event = event(target, capturedButton, 0, 0);
        PointerEvent sourceEvent = event(source, capturedButton, 0, 0);
        lostButton = capturedButton;
        captured = null;
        dragSource = null;
        dropTarget = null;
        dropAccepted = false;
        capturedButton = -1;
        drag = null;
        for (Spatial s : hovered) {
            setState(s, "pressed", false);
        }
        if (drop != null) {
            setState(drop, "drop", false);
            send(EventType.DRAG_LEAVE, drop, event(drop, lostButton, 0, 0));
        }
        // Disabled elements have to hear this too, or they would stay as they are.
        UiEvent.dispatch(EventType.POINTER_CANCEL, event);
        if (source != null && !isInside(target, source)) {
            UiEvent.dispatch(EventType.POINTER_CANCEL, sourceEvent);
        }
    }

    private static boolean isDisabled(Spatial s) {
        Interaction interaction = Interaction.peek(s);
        return s instanceof UiElement ? !((UiElement) s).isEnabled() : interaction != null && !interaction.isEnabled();
    }

    private boolean press(int button) {
        dropDetachedModals();
        if (captured != null) {
            // Another button while one is down belongs to the same target.
            return true;
        }
        setOver(find(lastX, lastY));
        boolean dismissed = dismissOutside(over.spatial);
        if (dismissed) {
            setOver(find(lastX, lastY));
        }
        Spatial target = over.spatial;
        if (target == null) {
            setFocus(null, false);
            lostButton = dismissed ? button : -1;
            return dismissed;
        }
        boolean again = target == lastClicked && button == lastButton && time - lastClickTime < MULTI_CLICK_TIME
                && Math.abs(lastX - pressX) + Math.abs(lastY - pressY) < DRAG_DISTANCE;
        clicks = again ? clicks + 1 : 1;
        captured = target;
        capturedButton = button;
        capturedWorks = !isDisabled(target);
        captureLayer = layerOf(target);
        lastButton = button;
        pressX = lastX;
        pressY = lastY;
        pressRay = rayFor(captureLayer, lastX, lastY, true);
        if (button == PointerEvent.PRIMARY) {
            for (Spatial s : hovered) {
                setState(s, "pressed", true);
            }
        }
        Spatial focusable = target;
        while (focusable != null && !isFocusable(focusable)) {
            focusable = focusable.getParent();
        }
        if (focusedByClicks || focusable == null || Interaction.of(focusable).listensTo(EventType.TEXT)) {
            setFocus(focusable, false);
        }
        send(EventType.POINTER_DOWN, target, event(target, button, 0, 0));
        return true;
    }

    private Layer layerOf(Spatial s) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            if (isInside(s, layers.get(i).scene)) {
                return layers.get(i);
            }
        }
        return layers.get(0);
    }

    private void release() {
        if (isDisabled(captured)) {
            cancelPointer();
            lostButton = -1;
            return;
        }
        Spatial target = captured;
        Spatial source = dragSource;
        Spatial drop = dropAccepted ? dropTarget : null;
        int button = capturedButton;
        PointerEvent up = event(target, button, 0, 0);
        // Forget everything first, because listeners can change the scene.
        captured = null;
        dragSource = null;
        capturedButton = -1;
        if (dropTarget != null) {
            setState(dropTarget, "drop", false);
        }
        dropTarget = null;
        dropAccepted = false;
        for (Spatial s : hovered) {
            setState(s, "pressed", false);
        }
        send(EventType.POINTER_UP, target, up);
        if (source != null) {
            if (drop != null) {
                send(EventType.DROP, drop, event(drop, button, 0, 0));
            }
            send(EventType.DRAG_END, source, event(source, button, 0, 0));
        } else if (over.spatial != null) {
            Spatial clicked = commonParent(target, over.spatial);
            if (clicked != null && button != PointerEvent.MIDDLE) {
                lastClicked = target;
                lastClickTime = time;
                send(button == PointerEvent.PRIMARY ? EventType.CLICK : EventType.CONTEXT_CLICK, clicked,
                        event(clicked, button, 0, 0));
            }
        }
        drag = null;
    }

    private static Spatial commonParent(Spatial a, Spatial b) {
        for (Spatial s = a; s != null; s = s.getParent()) {
            if (isInside(b, s)) {
                return s;
            }
        }
        return null;
    }

    /**
     * Takes a turn of the wheel.
     *
     * @param x how far it scrolled to the right, in notches
     * @param y how far it scrolled up, in notches
     * @return true if the user interface used it
     */
    public boolean scrolled(float x, float y) {
        if (over.spatial == null) {
            return false;
        }
        return send(EventType.SCROLL, over.spatial, event(over.spatial, -1, x, y)).isConsumed();
    }

    float getPointerX() {
        return lastX;
    }

    float getPointerY() {
        return lastY;
    }

    /**
     * Returns what is under the pointer.
     *
     * @return the innermost element or spatial that reacts, or null
     */
    public Spatial getHovered() {
        return over.spatial;
    }

    /**
     * Returns the spatial that holds the pointer while a button is down.
     *
     * @return the spatial, or null
     */
    public Spatial getCaptured() {
        return captured;
    }

    /**
     * Moves the time forward and follows things that move under the pointer.
     * Call this once per frame, after the scenes have been updated.
     *
     * @param tpf the time since the last frame, in seconds
     */
    public void update(float tpf) {
        time += tpf;
        dropDetachedModals();
        if (captured != null && (!isAttached(captured) || isDisabled(captured) && capturedWorks)) {
            cancelPointer();
        }
        if (focus != null && (!isAttached(focus) || !isFocusable(focus) || isHidden(focus))) {
            setFocus(null, false);
        }
        setOver(find(lastX, lastY));
        if (captured != null && customRay != null) {
            dragTo(0, 0);
        }
    }

    // ------------------------------------------------------------- keyboard

    private static boolean isHidden(Spatial s) {
        for (Spatial p = s; p != null; p = p.getParent()) {
            if (p instanceof UiElement && ((UiElement) p).isKnownHidden()) {
                return true;
            }
        }
        return false;
    }

    /** Tells whether a shortcut would keep the user from typing. */
    boolean isForTyping(int keyCode) {
        return isTextWanted() && (modifiers & (KeyEvent.CTRL | KeyEvent.ALT | KeyEvent.META)) == 0
                && !(keyCode >= KeyInput.KEY_F1 && keyCode <= KeyInput.KEY_F10)
                && !(keyCode >= KeyInput.KEY_F11 && keyCode <= KeyInput.KEY_F15) && keyCode != KeyInput.KEY_ESCAPE;
    }

    private boolean runShortcut(KeyEvent event) {
        if (isForTyping(event.getKeyCode())) {
            return false;
        }
        Spatial modal = getModal();
        for (int i = actions.size() - 1; i >= 0; i--) {
            UiAction action = actions.get(i).action;
            Spatial scope = actions.get(i).scope;
            boolean reachable = scope == null ? modal == null
                    : isAttached(scope) && (modal == null || belongsTo(scope, modal));
            if (reachable && action.getShortcut() != null && action.getShortcut().matches(event)
                    && (!event.isRepeating() || !action.isCheckable()) && action.run()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFocusable(Spatial s) {
        Interaction interaction = Interaction.peek(s);
        return interaction != null && interaction.isFocusable();
    }

    /**
     * Gives the keyboard to a spatial.
     *
     * @param spatial the spatial, or null for none
     * @param visible true to show where the focus is, as after the tab key;
     *     adds the state "focus-visible"
     */
    public void setFocus(Spatial spatial, boolean visible) {
        if (focus == spatial) {
            if (focus != null && visible) {
                setState(focus, "focus-visible", true);
            }
            return;
        }
        Spatial old = focus;
        focus = spatial;
        if (old != null) {
            setState(old, "focus", false);
            setState(old, "focus-visible", false);
            List<Spatial> path = focusPath;
            focusPath = new ArrayList<>();
            for (Spatial s : path) {
                setState(s, "focus-within", false);
            }
            Interaction.of(old).fire(EventType.BLUR, new UiEvent(old));
        }
        // The listener above may have moved the focus on.
        if (spatial != null && focus == spatial) {
            setState(spatial, "focus", true);
            setState(spatial, "focus-visible", visible);
            focusPath = pathOf(spatial);
            for (Spatial s : focusPath) {
                setState(s, "focus-within", true);
            }
            Interaction.of(spatial).fire(EventType.FOCUS, new UiEvent(spatial));
        }
    }

    /**
     * Returns the spatial that has the keyboard.
     *
     * @return the spatial, or null
     */
    public Spatial getFocus() {
        return focus;
    }

    /**
     * Sets the modifier keys that are held.
     *
     * @param modifiers the modifiers of {@link KeyEvent}, added together
     */
    public void setModifiers(int modifiers) {
        this.modifiers = modifiers;
    }

    /**
     * Returns the modifier keys that are held.
     *
     * @return the modifiers of {@link KeyEvent}, added together
     */
    public int getModifiers() {
        return modifiers;
    }

    /**
     * Takes a press or a release of a key.
     *
     * @param keyCode the key, one of the constants of {@link KeyInput}
     * @param pressed true for a press
     * @param repeating true if the key was down before
     * @return true if the user interface used it
     */
    public boolean key(int keyCode, boolean pressed, boolean repeating) {
        if (pressed && keyCode == KeyInput.KEY_ESCAPE && dragSource != null) {
            cancelPointer();
            return true;
        }
        dropDetachedModals();
        KeyEvent event = new KeyEvent(focus != null ? focus : getModal(), keyCode, modifiers, repeating);
        UiEvent.dispatch(pressed ? EventType.KEY_DOWN : EventType.KEY_UP, event);
        if (event.isConsumed() || !pressed) {
            return event.isConsumed();
        }
        if (keyCode == KeyInput.KEY_ESCAPE && !overlays.isEmpty()) {
            overlays.get(overlays.size() - 1).dismiss.run();
            return true;
        }
        if (runShortcut(event)) {
            return true;
        }
        if (keyCode == KeyInput.KEY_ESCAPE && !repeating && !modals.isEmpty()
                && modals.get(modals.size() - 1).dismiss != null) {
            modals.get(modals.size() - 1).dismiss.run();
            return true;
        }
        if (focus == null) {
            return false;
        }
        switch (keyCode) {
            case KeyInput.KEY_TAB:
                return moveFocus((modifiers & KeyEvent.SHIFT) != 0 ? Move.PREVIOUS : Move.NEXT);
            case KeyInput.KEY_LEFT:
                return moveFocus(Move.LEFT);
            case KeyInput.KEY_RIGHT:
                return moveFocus(Move.RIGHT);
            case KeyInput.KEY_UP:
                return moveFocus(Move.UP);
            case KeyInput.KEY_DOWN:
                return moveFocus(Move.DOWN);
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
            case KeyInput.KEY_SPACE:
                return !repeating && activate();
            default:
                return false;
        }
    }

    /**
     * Takes a step of a gamepad. It works like the key for the same thing, but
     * only while there is something to use: a focus, a dialog or a menu.
     *
     * @param keyCode the arrow keys, return, escape or tab
     * @param pressed true for a press
     * @param repeating true if it was down before
     * @param backwards true to go to the previous element with tab
     * @return true if the user interface used it
     */
    public boolean navigate(int keyCode, boolean pressed, boolean repeating, boolean backwards) {
        dropDetachedModals();
        if (focus == null && modals.isEmpty() && overlays.isEmpty()) {
            return false;
        }
        if (focus == null && pressed && keyCode != KeyInput.KEY_ESCAPE) {
            return moveFocus(backwards ? Move.PREVIOUS : Move.NEXT);
        }
        modifiers = backwards ? KeyEvent.SHIFT : 0;
        boolean used = key(keyCode, pressed, repeating);
        modifiers = 0;
        if (pressed && focus != null) {
            // The user has to see where the focus is.
            setState(focus, "focus-visible", true);
        }
        return used;
    }

    /**
     * Takes typed text.
     *
     * @param text one or more characters
     * @return true if the user interface used it
     */
    public boolean text(String text) {
        return focus != null && UiEvent.dispatch(EventType.TEXT, new TextEvent(focus, text)).isConsumed();
    }

    /**
     * Takes text that an input method is still composing, for example for
     * Chinese. It is shown at the caret until the finished text arrives.
     *
     * @param text the text so far, or an empty string at the end
     * @param caret the place of the caret in it
     * @return true if the user interface used it
     */
    public boolean compose(String text, int caret) {
        return focus != null && UiEvent.dispatch(EventType.COMPOSE, new ComposeEvent(focus, text, caret)).isConsumed();
    }

    /**
     * Tells whether text can be entered now.
     *
     * @return true if a text field has the keyboard
     */
    public boolean isTextWanted() {
        if (focus instanceof UiElement) {
            return ((UiElement) focus).isTextWanted();
        }
        Interaction interaction = focus == null ? null : Interaction.peek(focus);
        return interaction != null && interaction.listensTo(EventType.TEXT);
    }

    /**
     * Returns where text is entered on the screen.
     *
     * @return the caret in pixels: the left edge, the bottom edge, the width and
     *     the height, or null if there is none
     */
    public float[] getTextArea() {
        float[] box = focus instanceof UiElement && isTextWanted() ? ((UiElement) focus).getTextInputArea() : null;
        if (box == null || ((UiElement) focus).getRoot() == null) {
            return null;
        }
        Layer layer = layerOf(focus);
        Vector3f a = ((UiElement) focus).localToWorld(new Vector3f(box[0], -box[1] - box[3], 0), null);
        Vector3f b = ((UiElement) focus).localToWorld(new Vector3f(box[0] + box[2], -box[1], 0), null);
        if (!isScreenSpace(layer)) {
            a = layer.viewPort.getCamera().getScreenCoordinates(a);
            b = layer.viewPort.getCamera().getScreenCoordinates(b);
        }
        return new float[]{Math.min(a.x, b.x), Math.min(a.y, b.y), Math.abs(a.x - b.x), Math.abs(a.y - b.y)};
    }

    /**
     * Forgets everything that is held: buttons, keys and drags. Call this when
     * events stop coming, for example because the interface is switched off.
     */
    public void reset() {
        cancelPointer();
        lostButton = -1;
        modifiers = 0;
        setOver(new Target());
    }

    /**
     * Clicks the spatial that has the keyboard.
     *
     * @return true if there was one
     */
    public boolean activate() {
        if (focus == null || !isFocusable(focus)) {
            return false;
        }
        UiEvent.dispatch(EventType.CLICK, new PointerEvent(focus, lastX, lastY, PointerEvent.PRIMARY, 1, modifiers,
                0, 0, null, null, null));
        return true;
    }

    /**
     * A way to move the focus.
     */
    public enum Move {
        /** To the next one in the order of the scene graph. */
        NEXT,
        /** To the previous one in the order of the scene graph. */
        PREVIOUS,
        /** To the closest one on the left. */
        LEFT,
        /** To the closest one on the right. */
        RIGHT,
        /** To the closest one above. */
        UP,
        /** To the closest one below. */
        DOWN
    }

    /**
     * Moves the focus, for the keyboard or a gamepad.
     *
     * @param move where to
     * @return true if the focus moved
     */
    public boolean moveFocus(Move move) {
        List<Spatial> all = new ArrayList<>();
        Overlay top = overlays.isEmpty() ? null : overlays.get(overlays.size() - 1);
        if (top != null && focus != null && isInside(focus, top.element)) {
            collectFocusable(top.element, all);
        } else if (getModal() != null) {
            collectFocusable(getModal(), all);
        } else if (focus != null) {
            collectFocusable(layerOf(focus).scene, all);
        } else {
            for (int i = layers.size() - 1; i >= 0 && all.isEmpty(); i--) {
                collectFocusable(layers.get(i).scene, all);
            }
        }
        if (all.isEmpty()) {
            return false;
        }
        int index = all.indexOf(focus);
        Spatial next;
        if (index < 0) {
            next = all.get(move == Move.PREVIOUS ? all.size() - 1 : 0);
        } else if (move == Move.NEXT || move == Move.PREVIOUS) {
            next = all.get((index + (move == Move.NEXT ? 1 : all.size() - 1)) % all.size());
        } else {
            next = closest(all, move);
        }
        if (next == null || next == focus) {
            return false;
        }
        setFocus(next, true);
        return true;
    }

    private static void collectFocusable(Spatial s, List<Spatial> out) {
        if (s.getCullHint() == Spatial.CullHint.Always
                || s instanceof UiElement && (!((UiElement) s).isDisplayed() || ((UiElement) s).isHeldBack())) {
            return;
        }
        if (isFocusable(s)) {
            out.add(s);
        }
        if (s instanceof Node) {
            for (Spatial child : ((Node) s).getChildren()) {
                collectFocusable(child, out);
            }
        }
    }

    /** The middle of a spatial and half its size on the screen. */
    private float[] screenBox(Spatial s) {
        Layer layer = layerOf(s);
        Vector3f a;
        Vector3f b;
        if (s instanceof UiElement) {
            UiElement e = (UiElement) s;
            a = e.localToWorld(new Vector3f(0, 0, 0), null);
            b = e.localToWorld(new Vector3f(e.getWidth(), -e.getHeight(), 0), null);
        } else {
            Vector3f center = s.getWorldBound() == null ? s.getWorldTranslation() : s.getWorldBound().getCenter();
            a = center.clone();
            b = center.clone();
        }
        if (!isScreenSpace(layer)) {
            a = layer.viewPort.getCamera().getScreenCoordinates(a);
            b = layer.viewPort.getCamera().getScreenCoordinates(b);
        }
        return new float[]{(a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, Math.abs(a.x - b.x) * 0.5f,
            Math.abs(a.y - b.y) * 0.5f};
    }

    private Spatial closest(List<Spatial> all, Move move) {
        float[] from = screenBox(focus);
        boolean horizontal = move == Move.LEFT || move == Move.RIGHT;
        float sign = move == Move.RIGHT || move == Move.UP ? 1 : -1;
        int along = horizontal ? 0 : 1;
        int across = 1 - along;
        Spatial best = null;
        float bestScore = Float.POSITIVE_INFINITY;
        for (Spatial s : all) {
            float[] to = screenBox(s);
            float ahead = (to[along] - from[along]) * sign;
            if (s == focus || ahead <= 0.5f) {
                continue;
            }
            // Things in the same row or column win over closer ones beside it.
            float gap = Math.max(0, ahead - to[along + 2] - from[along + 2]);
            float side = Math.max(0, Math.abs(to[across] - from[across]) - to[across + 2] - from[across + 2]);
            float score = gap + side * 4 + Math.abs(to[across] - from[across]) * 0.2f + ahead * 0.1f;
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }
}
