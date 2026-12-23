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
package com.jme3.editor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;
import java.util.List;

/**
 * Lies over the view while a brush is chosen: shows a circle on the ground, and
 * changes the ground while the button is held.
 */
final class TerrainBrush extends UiElement {

    private static final int POINTS = 64;
    static final float SMALLEST = 0.1f;
    static final float LARGEST = 500;

    private final SceneView view;
    private final SceneDocument document;
    private TerrainShaper.Tool tool = TerrainShaper.Tool.OFF;
    private float radius = 10;
    private float strength = 0.5f;
    /** Where the pointer is, or null. */
    private Vector2f pointer;
    private boolean pressed;
    private boolean turned;
    private int layer = 1;
    private TerrainShaper.Change stroke;
    /** Where the stroke has been, in the world. */
    private final Vector2f least = new Vector2f();
    private final Vector2f most = new Vector2f();
    private TerrainGround ground;
    private Vector3f point;

    TerrainBrush(SceneView view, SceneDocument document) {
        super("terrain-brush");
        this.view = view;
        this.document = document;
        css("position: absolute; inset: 0");
        setShown(false);
        listen();
    }

    private void listen() {
        on(EventType.POINTER_MOVE, this::follow);
        on(EventType.POINTER_LEAVE, e -> {
            if (!pressed) {
                pointer = null;
            }
        });
        on(EventType.POINTER_DOWN, e -> {
            if (e.getButton() == PointerEvent.PRIMARY) {
                follow(e);
                pressed = true;
            }
        });
        on(EventType.POINTER_UP, e -> finish());
        on(EventType.POINTER_CANCEL, e -> finish());
        for (EventType<PointerEvent> type : List.of(EventType.CLICK, EventType.DRAG_START, EventType.DRAG,
                EventType.DRAG_END)) {
            on(type, e -> {
                follow(e);
                if (e.getButton() == PointerEvent.PRIMARY) {
                    // The view would select what is there.
                    e.consume();
                }
            });
        }
        on(EventType.SCROLL, e -> {
            if (e.isHeld(KeyEvent.CTRL)) {
                e.consume();
                setRadius(radius * (float) Math.pow(1.15, e.getDeltaY()));
            }
        });
    }

    private void follow(PointerEvent e) {
        pointer = e.getPoint(this);
        turned = e.isHeld(KeyEvent.SHIFT);
    }

    TerrainShaper.Tool getTool() {
        return tool;
    }

    void setTool(TerrainShaper.Tool tool) {
        finish();
        this.tool = tool;
        pointer = null;
    }

    float getRadius() {
        return radius;
    }

    void setRadius(double radius) {
        this.radius = (float) Math.max(SMALLEST, Math.min(LARGEST, radius));
    }

    float getStrength() {
        return strength;
    }

    void setStrength(double strength) {
        this.strength = (float) Math.max(0, Math.min(1, strength));
    }

    /** Tells whether the ground is changing now. */
    boolean isActive() {
        return stroke != null;
    }

    /** Ends the stroke, which is then one step that can be undone. */
    void finish() {
        pressed = false;
        TerrainShaper.Change done = stroke;
        stroke = null;
        if (done != null && !done.isEmpty()) {
            document.getHistory().run(isPainting() ? "paint the terrain" : "shape the terrain",
                    withPlants(done.getRedo(), done.getGround()), withPlants(done.getUndo(), done.getGround()));
        }
    }

    private Runnable withPlants(Runnable change, TerrainGround where) {
        Vector2f from = least.clone();
        Vector2f to = most.clone();
        return () -> {
            change.run();
            Plants.refresh(where, document, from.x, from.y, to.x, to.y);
        };
    }

    private static TerrainShaper.Tool opposite(TerrainShaper.Tool tool) {
        switch (tool) {
            case RAISE:
                return TerrainShaper.Tool.LOWER;
            case LOWER:
                return TerrainShaper.Tool.RAISE;
            case PAINT:
                return TerrainShaper.Tool.ERASE;
            case ERASE:
                return TerrainShaper.Tool.PAINT;
            default:
                return tool;
        }
    }

    private boolean isPainting() {
        return tool == TerrainShaper.Tool.PAINT || tool == TerrainShaper.Tool.ERASE;
    }

    private boolean canChange(TerrainGround next) {
        return next.getTerrain().getCullHint() != CullHint.Always && next.isUsable()
                && (!isPainting() || TerrainLayers.isReady(next, document.getTerrains())
                        && layer < TerrainLayers.count(next.getMaterial()));
    }

    int getLayer() {
        return layer;
    }

    /** Chooses what is painted. */
    void setLayer(int layer) {
        finish();
        this.layer = layer;
    }

    /** Changes the ground. Call it once a frame. */
    void update(float seconds) {
        if (!isShown()) {
            return;
        }
        aim();
        if (pressed && point != null) {
            if (stroke == null) {
                stroke = isPainting() ? new TerrainLayers.Stroke(ground, layer) : new TerrainShaper.Stroke(ground, point);
                least.set(point.x, point.z);
                most.set(point.x, point.z);
            }
            least.set(Math.min(least.x, point.x - radius), Math.min(least.y, point.z - radius));
            most.set(Math.max(most.x, point.x + radius), Math.max(most.y, point.z + radius));
            // After a slow frame, one step would be too large.
            stroke.apply(turned ? opposite(tool) : tool, point, radius, strength, Math.min(seconds, 0.05f));
            if (!stroke.isEmpty()) {
                // The end of the stroke, which is a step of its own, makes them available again.
                document.getHistory().getUndoAction().setEnabled(false);
                document.getHistory().getRedoAction().setEnabled(false);
            }
        }
        requestPaint();
    }

    /** Finds the ground under the pointer. A stroke stays on the terrain on which it began. */
    private void aim() {
        point = null;
        if (pointer == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        Camera camera = view.getCamera();
        Vector2f screen = new Vector2f(pointer.x / getWidth() * camera.getWidth(),
                (1 - pointer.y / getHeight()) * camera.getHeight());
        Vector3f near = camera.getWorldCoordinates(screen, 0);
        Ray ray = new Ray(near, camera.getWorldCoordinates(screen, 1).subtractLocal(near).normalizeLocal());
        float nearest = Float.POSITIVE_INFINITY;
        for (TerrainGround next : document.getTerrains()) {
            if (stroke != null ? stroke.getGround() != next : !canChange(next)) {
                continue;
            }
            float distance = next.hit(ray);
            if (distance < nearest) {
                nearest = distance;
                ground = next;
                point = ray.getOrigin().add(ray.getDirection().mult(distance));
            }
        }
    }

    @Override
    protected void paintContent(Painter painter) {
        if (point == null) {
            return;
        }
        ColorRGBA color = getStyle(Styles.COLOR);
        ring(painter, 1, 2, color);
        // Half of the effect ends about here.
        ColorRGBA faint = color.clone();
        faint.a *= 0.4f;
        ring(painter, 0.54f, 1, faint);
    }

    private void ring(Painter painter, float share, float width, ColorRGBA color) {
        Camera camera = view.getCamera();
        Vector2f last = null;
        for (int i = 0; i <= POINTS; i++) {
            float angle = FastMath.TWO_PI * i / POINTS;
            Vector3f world = onGround(FastMath.cos(angle) * radius * share, FastMath.sin(angle) * radius * share);
            boolean seen = world != null && world.subtract(camera.getLocation()).dot(camera.getDirection())
                    > camera.getFrustumNear();
            Vector2f next = null;
            if (seen) {
                Vector3f p = camera.getScreenCoordinates(world);
                next = new Vector2f(p.x / camera.getWidth() * getWidth(), (1 - p.y / camera.getHeight()) * getHeight());
            }
            if (last != null && next != null) {
                painter.line(last.x, last.y, next.x, next.y, width, color);
            }
            last = next;
        }
    }

    /** Returns the place on the ground beside the middle of the brush, or null outside of the terrain. */
    private Vector3f onGround(float right, float back) {
        Vector3f scale = ground.getScale();
        Vector3f middle = ground.toGrid(point);
        return ground.toWorld(middle.x + right / scale.x, middle.z + back / scale.z);
    }
}
