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
import com.jme3.texture.Texture;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.Styles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A map from above that follows the player. North is -Z of the world, and up in
 * the picture. Style sheets call it "minimap", for example with a round border,
 * and what is on it "map-icon", with the state "outside" while it waits at the
 * edge.
 */
public class Minimap extends UiElement implements UiRoot.Updating {

    /** Shows the picture of the whole world. */
    private final class Picture extends UiElement {
        Picture() {
            super("map-picture");
            css("position: absolute; left: 0; top: 0");
        }

        @Override
        protected void paintContent(Painter painter) {
            painter.image(texture, 0, 0, getWidth(), getHeight());
        }
    }

    /** Something on the map. */
    private static final class Place {
        private final UiElement element;
        private final Supplier<Vector3f> place;
        private final boolean kept;

        Place(UiElement element, Supplier<Vector3f> place, boolean kept) {
            this.element = element;
            this.place = place;
            this.kept = kept;
        }
    }

    private final Texture texture;
    private final float minX;
    private final float minZ;
    private final float sizeX;
    private final float sizeZ;
    private final UiElement picture = new Picture();
    private final List<Place> places = new ArrayList<>();
    private Supplier<Vector3f> center = () -> Vector3f.ZERO;
    private Supplier<Vector3f> direction;
    private float zoom = 2;

    /**
     * Creates a map.
     *
     * @param texture the world from above
     * @param minX the left edge of the picture in the world
     * @param minZ the top edge of the picture in the world
     * @param maxX the right edge of the picture in the world
     * @param maxZ the bottom edge of the picture in the world
     */
    public Minimap(Texture texture, float minX, float minZ, float maxX, float maxZ) {
        super("minimap");
        this.texture = texture;
        this.minX = minX;
        this.minZ = minZ;
        sizeX = maxX - minX;
        sizeZ = maxZ - minZ;
        set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        add(picture);
        setZoom(zoom);
    }

    /**
     * Chooses what is in the middle.
     *
     * @param center returns the place of the player in the world, or null to
     *     leave the map where it is
     * @return this map
     */
    public Minimap follow(Supplier<Vector3f> center) {
        this.center = center;
        return this;
    }

    /**
     * Turns the map so that the player always looks up.
     *
     * @param direction returns where the player looks, or null to keep north up
     * @return this map
     */
    public Minimap turnWith(Supplier<Vector3f> direction) {
        this.direction = direction;
        return this;
    }

    /**
     * Sets how much of the world is seen.
     *
     * @param zoom the number of units of the user interface for one unit of the
     *     world
     */
    public final void setZoom(float zoom) {
        this.zoom = zoom;
        picture.css(String.format(java.util.Locale.ROOT, "size: %.3fpx %.3fpx", sizeX * zoom, sizeZ * zoom));
    }

    /**
     * Adds something to the map.
     *
     * @param icon what to show, for example an icon
     * @param place returns its place in the world, or null while it is hidden
     * @param kept true to keep it at the edge while it is farther away
     * @return this map
     */
    public Minimap addPlace(UiElement icon, Supplier<Vector3f> place, boolean kept) {
        UiElement element = new UiElement("map-icon").add(icon);
        element.css("position: absolute; left: 0; top: 0");
        places.add(new Place(element, place, kept));
        add(element);
        return this;
    }

    /**
     * Takes something from the map.
     *
     * @param icon what was given to {@link #addPlace}
     */
    public void removePlace(UiElement icon) {
        for (Place place : new ArrayList<>(places)) {
            if (place.element == icon.getParentElement()) {
                places.remove(place);
                place.element.removeFromParent();
            }
        }
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        if (getWidth() == 0) {
            return;
        }
        Vector3f middle = center.get();
        if (middle == null) {
            return;
        }
        Vector3f look = direction == null ? null : direction.get();
        float angle = look == null ? 0 : -FastMath.atan2(look.x, -look.z);
        float cos = FastMath.cos(angle);
        float sin = FastMath.sin(angle);
        // The picture turns around its own middle.
        float dx = (minX + sizeX / 2 - middle.x) * zoom;
        float dy = (minZ + sizeZ / 2 - middle.z) * zoom;
        picture.set(Styles.TRANSLATE_X, getWidth() / 2 + dx * cos - dy * sin - picture.getWidth() / 2);
        picture.set(Styles.TRANSLATE_Y, getHeight() / 2 + dx * sin + dy * cos - picture.getHeight() / 2);
        picture.set(Styles.ROTATE, angle * FastMath.RAD_TO_DEG);
        for (Place place : places) {
            update(place, middle, cos, sin);
        }
    }

    private void update(Place place, Vector3f middle, float cos, float sin) {
        Vector3f world = place.place.get();
        UiElement e = place.element;
        if (e.isShown() != (world != null)) {
            e.setShown(world != null);
        }
        if (world == null) {
            return;
        }
        float dx = (world.x - middle.x) * zoom;
        float dy = (world.z - middle.z) * zoom;
        float x = dx * cos - dy * sin;
        float y = dx * sin + dy * cos;
        float halfWidth = Math.max(1, (getWidth() - e.getWidth()) / 2 - 2);
        float halfHeight = Math.max(1, (getHeight() - e.getHeight()) / 2 - 2);
        boolean round = getCornerRadii()[0] >= Math.min(getWidth(), getHeight()) * 0.45f;
        float over = round ? FastMath.sqrt(x * x / halfWidth / halfWidth + y * y / halfHeight / halfHeight)
                : Math.max(Math.abs(x) / halfWidth, Math.abs(y) / halfHeight);
        boolean outside = over > 1;
        if (outside && place.kept) {
            x /= over;
            y /= over;
        }
        e.setState("outside", outside && place.kept);
        e.set(Styles.TRANSLATE_X, (getWidth() - e.getWidth()) / 2 + x);
        e.set(Styles.TRANSLATE_Y, (getHeight() - e.getHeight()) / 2 + y);
    }
}
