/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.navigation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * A way between two places that isn't walking: a jump, a ladder, a zip line, a teleporter. Paths
 * use a link if it is allowed by the {@link NavFilter} and the shorter way.
 *
 * <pre>
 * NavLink jump = new NavLink("jump", new Vector3f(3f, 0f, 0f), new Vector3f(6f, 0f, 0f));
 * </pre>
 */
public class NavLink implements Savable {

    private String type;
    private Vector3f start;
    private Vector3f end;
    private float radius;
    private boolean twoWay = true;
    private int area = NavArea.GROUND;
    private boolean enabled = true;

    /**
     * For serialization only. Do not use.
     */
    protected NavLink() {
    }

    /**
     * Creates a link that can be used in both directions.
     *
     * @param type what kind of link it is, for example to choose an animation. The names are up to
     *     the game.
     * @param start the first end in world space (not null, unaffected)
     * @param end the other end in world space (not null, unaffected)
     */
    public NavLink(String type, Vector3f start, Vector3f end) {
        if (!Vector3f.isValidVector(start) || !Vector3f.isValidVector(end)) {
            throw new IllegalArgumentException("Both ends must be valid positions");
        }
        this.type = type;
        this.start = start.clone();
        this.end = end.clone();
    }

    /**
     * Returns what kind of link this is.
     *
     * @return the name that was given to the constructor
     */
    public String getType() {
        return type;
    }

    /**
     * Returns where the link starts.
     *
     * @return a new vector in world space
     */
    public Vector3f getStart() {
        return start.clone();
    }

    /**
     * Returns where the link ends.
     *
     * @return a new vector in world space
     */
    public Vector3f getEnd() {
        return end.clone();
    }

    /**
     * Sets how far each end may be from the navigation mesh. Set it before the link is added.
     *
     * @param radius the distance in world units, or 0 for twice the radius of the characters
     *     (default=0)
     */
    public void setRadius(float radius) {
        if (!(radius >= 0f)) {
            throw new IllegalArgumentException("The radius must not be negative");
        }
        this.radius = radius;
    }

    /**
     * Returns how far each end may be from the navigation mesh.
     *
     * @return the distance in world units, or 0 for twice the radius of the characters
     */
    public float getRadius() {
        return radius;
    }

    /**
     * Sets whether the link can be used in both directions. Set it before the link is added.
     *
     * @param twoWay true for both directions (default), false for start to end only, such as a
     *     jump from a roof
     */
    public void setTwoWay(boolean twoWay) {
        this.twoWay = twoWay;
    }

    /**
     * Returns whether the link can be used in both directions.
     *
     * @return true for both directions, false for start to end only
     */
    public boolean isTwoWay() {
        return twoWay;
    }

    /**
     * Sets the area, so that filters can forbid the link or make it more expensive. Set it before
     * the link is added.
     *
     * @param area the area, see {@link NavArea} (default=GROUND)
     */
    public void setArea(int area) {
        if (area == NavArea.NOT_WALKABLE) {
            throw new IllegalArgumentException("Use setEnabled(false) to close a link");
        }
        this.area = NavArea.check(area);
    }

    /**
     * Returns the area.
     *
     * @return the area, see {@link NavArea}
     */
    public int getArea() {
        return area;
    }

    /**
     * Returns whether the link can be used at the moment. To change it, use
     * {@link NavMesh#setLinkEnabled(NavLink, boolean)}.
     *
     * @return true if it can be used
     */
    public boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String toString() {
        return "NavLink[" + type + ", " + start + (twoWay ? " <-> " : " -> ") + end + "]";
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule out = ex.getCapsule(this);
        out.write(type, "type", null);
        out.write(start, "start", null);
        out.write(end, "end", null);
        out.write(radius, "radius", 0f);
        out.write(twoWay, "twoWay", true);
        out.write(area, "area", NavArea.GROUND);
        out.write(enabled, "enabled", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule in = im.getCapsule(this);
        type = in.readString("type", null);
        start = (Vector3f) in.readSavable("start", null);
        end = (Vector3f) in.readSavable("end", null);
        radius = in.readFloat("radius", 0f);
        twoWay = in.readBoolean("twoWay", true);
        area = in.readInt("area", NavArea.GROUND);
        enabled = in.readBoolean("enabled", true);
    }
}
