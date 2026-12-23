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
package com.jme3.ui.game;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Elements on the screen that follow things of the world, such as names, health
 * bars or goals. Add it to the screen; it covers all of it and lets the pointer
 * through. Style sheets call it "world-markers" and each marker "world-marker".
 *
 * <p>For panels that get smaller with the distance, attach a {@link UiRoot} to
 * the scene instead.
 */
public class WorldMarkers extends UiElement implements UiRoot.Updating {

    private final Camera camera;
    private final List<Marker> markers = new ArrayList<>();

    /**
     * Something that follows a thing. The middle of its lower edge is at the
     * place. It has the state "outside" while it waits at the edge of the
     * screen.
     */
    public final class Marker extends UiElement {
        private final Supplier<Vector3f> place;
        private float edge = -1;
        private float near;
        private float far = Float.POSITIVE_INFINITY;
        private float distance;
        private float left;
        private float top;
        private UiElement arrow;

        private Marker(Supplier<Vector3f> place, UiElement content) {
            super("world-marker");
            this.place = place;
            set(Styles.POSITION, Styles.Position.ABSOLUTE);
            add(content);
        }

        /**
         * Keeps the marker on the screen: it waits at the edge while its place
         * can't be seen, with an arrow that points there. Style sheets call it
         * "marker-arrow".
         *
         * @param margin the smallest distance from the edge of the screen
         * @return this marker
         */
        public Marker keepOnScreen(float margin) {
            edge = margin;
            if (arrow == null) {
                arrow = new UiElement("marker-arrow").add(new Icon("chevron-right"));
                arrow.set(Styles.POSITION, Styles.Position.ABSOLUTE);
                add(arrow);
            }
            return this;
        }

        /**
         * Hides the marker outside of a range of distances from the camera.
         *
         * @param near the smallest distance
         * @param far the largest distance
         * @return this marker
         */
        public Marker setRange(float near, float far) {
            this.near = near;
            this.far = far;
            return this;
        }

        /**
         * Returns how far the thing is from the camera.
         *
         * @return the distance in the world
         */
        public float getDistance() {
            return distance;
        }

        /** Takes the marker away. */
        public void remove() {
            markers.remove(this);
            removeFromParent();
        }
    }

    /**
     * Creates a layer without markers.
     *
     * @param camera sees the world
     */
    public WorldMarkers(Camera camera) {
        super("world-markers");
        this.camera = camera;
        css("position: absolute; inset: 0; pointer-events: none");
    }

    /**
     * Lets an element follow a spatial. The marker is hidden while the spatial
     * or a group that it is in is taken out of the world.
     *
     * @param target the spatial
     * @param height how far above its origin the marker is, in the world
     * @param content what the marker shows
     * @return the marker
     */
    public Marker follow(Spatial target, float height, UiElement content) {
        List<Spatial> path = new ArrayList<>();
        return add(() -> {
            if (target.getParent() == null || isTakenOut(target, path)) {
                return null;
            }
            Vector3f p = target.getWorldTranslation().clone();
            p.y += height;
            return p;
        }, content);
    }

    /**
     * Tells whether the spatial or a group that it is in has lost its parent.
     *
     * @param path the spatial and all groups that it was in, which is kept up
     *     to date
     */
    private static boolean isTakenOut(Spatial target, List<Spatial> path) {
        Spatial top = target;
        while (top.getParent() != null) {
            top = top.getParent();
        }
        int known = path.indexOf(top);
        if (known >= 0 && known < path.size() - 1) {
            return true;
        }
        path.clear();
        for (Spatial s = target; s != null; s = s.getParent()) {
            path.add(s);
        }
        return false;
    }

    /**
     * Lets an element follow a place.
     *
     * @param place returns the place in the world, or null to hide the marker
     * @param content what the marker shows
     * @return the marker
     */
    public Marker add(Supplier<Vector3f> place, UiElement content) {
        Marker marker = new Marker(place, content);
        markers.add(marker);
        add(marker);
        return marker;
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        List<Marker> all = new ArrayList<>(markers);
        for (Marker marker : all) {
            update(marker);
        }
        // Closer ones are drawn over those behind them.
        all.sort((a, b) -> Float.compare(b.distance, a.distance));
        for (int i = 0; i < all.size(); i++) {
            all.get(i).set(Styles.Z_INDEX, (float) i);
        }
    }

    private void update(Marker marker) {
        Vector3f world = marker.place.get();
        marker.distance = world == null ? Float.POSITIVE_INFINITY : world.distance(camera.getLocation());
        boolean shown = world != null && marker.distance >= marker.near && marker.distance <= marker.far;
        if (shown && getWidth() > 0) {
            Vector3f p = camera.getScreenCoordinates(world);
            Vector3f there = world.subtract(camera.getLocation());
            boolean behind = camera.getDirection().dot(there) <= 0 || !Vector3f.isValidVector(p);
            float x = p.x / camera.getWidth() * getWidth();
            float y = (1 - p.y / camera.getHeight()) * getHeight();
            if (marker.edge >= 0) {
                // Behind the camera and beside it there is no place on the screen, only a direction.
                float dx = behind ? -camera.getLeft().dot(there) : x - getWidth() / 2;
                float dy = behind ? Math.abs(camera.getUp().dot(there))
                        : y - marker.getHeight() / 2 - getHeight() / 2;
                keepInside(marker, dx, dy, behind);
            } else {
                shown = !behind;
                if (shown) {
                    place(marker, x, y);
                }
            }
        }
        if (marker.isShown() != shown) {
            marker.setShown(shown);
        }
    }

    private static void place(Marker marker, float x, float y) {
        float left = x - marker.getWidth() / 2;
        float top = y - marker.getHeight();
        // Whole pixels make the text sharp, but slow movements would become jumps.
        boolean moves = Math.abs(left - marker.left) + Math.abs(top - marker.top) > 1e-3f;
        marker.left = left;
        marker.top = top;
        marker.set(Styles.TRANSLATE_X, moves ? left : (float) Math.round(left));
        marker.set(Styles.TRANSLATE_Y, moves ? top : (float) Math.round(top));
    }

    /** Places a marker, given from the middle of the screen to the middle of the marker. */
    private void keepInside(Marker marker, float dx, float dy, boolean behind) {
        float halfWidth = Math.max(1, getWidth() / 2 - marker.edge - marker.getWidth() / 2);
        float halfHeight = Math.max(1, getHeight() / 2 - marker.edge - marker.getHeight() / 2);
        float over = Math.max(Math.abs(dx) / halfWidth, Math.abs(dy) / halfHeight);
        boolean outside = behind || over > 1;
        if (outside) {
            float scale = over == 0 ? 0 : 1 / over;
            dx *= scale;
            dy *= scale;
        }
        place(marker, getWidth() / 2 + dx, getHeight() / 2 + dy + marker.getHeight() / 2);
        marker.setState("outside", outside);
        UiElement arrow = marker.arrow;
        if (arrow.isShown() != outside) {
            arrow.setShown(outside);
        }
        if (outside) {
            float angle = FastMath.atan2(dy, dx);
            // Around the marker, on the side that it points to.
            float w = marker.getWidth() / 2 + arrow.getWidth() / 2;
            float h = marker.getHeight() / 2 + arrow.getHeight() / 2;
            float cos = FastMath.cos(angle);
            float sin = FastMath.sin(angle);
            float reach = 1 / Math.max(Math.abs(cos) / w, Math.abs(sin) / h);
            arrow.set(Styles.TRANSLATE_X, marker.getWidth() / 2 + cos * reach - arrow.getWidth() / 2);
            arrow.set(Styles.TRANSLATE_Y, marker.getHeight() / 2 + sin * reach - arrow.getHeight() / 2);
            arrow.set(Styles.ROTATE, angle * FastMath.RAD_TO_DEG);
        }
    }
}
