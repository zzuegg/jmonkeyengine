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

import com.jme3.math.Vector3f;
import java.util.Arrays;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.Poly;
import org.recast4j.detour.QueryFilter;

/**
 * Tells which areas a character may enter, and which ones it avoids if there is a better way.
 *
 * <pre>
 * NavFilter goblin = new NavFilter();
 * goblin.setCost(MUD, 3f);       // goes around if that is less than 3 times as long
 * goblin.setAllowed(WATER, false); // can't swim
 * </pre>
 *
 * <p>One filter can be shared by many characters. Don't change it while another thread uses it.
 */
public class NavFilter implements Cloneable {

    private static final int ENABLED = 1;

    private float[] costs = new float[NavArea.MAX + 1];
    private boolean[] allowed = new boolean[NavArea.MAX + 1];
    private final QueryFilter detourFilter = new DetourFilter();

    /**
     * Creates a filter that allows everything, at the same cost.
     */
    public NavFilter() {
        Arrays.fill(costs, 1f);
        Arrays.fill(allowed, true);
    }

    /**
     * Sets how much longer a way through an area feels.
     *
     * @param area the area, see {@link NavArea}
     * @param cost the factor for the distance (&ge;1, default=1). To make something attractive,
     *     such as a road, raise the cost of everything else.
     */
    public void setCost(int area, float cost) {
        if (!(cost >= 1f) || Float.isInfinite(cost)) {
            throw new IllegalArgumentException("The cost must be a number of at least 1");
        }
        costs[NavArea.check(area)] = cost;
    }

    /**
     * Returns how much longer a way through an area feels.
     *
     * @param area the area, see {@link NavArea}
     * @return the factor for the distance
     */
    public float getCost(int area) {
        return costs[NavArea.check(area)];
    }

    /**
     * Allows or forbids to enter an area.
     *
     * @param area the area, see {@link NavArea}
     * @param allow true to allow it (default), false to forbid it
     */
    public void setAllowed(int area, boolean allow) {
        allowed[NavArea.check(area)] = allow;
    }

    /**
     * Returns whether an area may be entered.
     *
     * @param area the area, see {@link NavArea}
     * @return true if it may be entered
     */
    public boolean isAllowed(int area) {
        return allowed[NavArea.check(area)];
    }

    @Override
    public NavFilter clone() {
        NavFilter copy = new NavFilter(); // not super.clone(), because of the inner class
        copy.costs = costs.clone();
        copy.allowed = allowed.clone();
        return copy;
    }

    /**
     * Returns whether all areas that may be entered have the same cost.
     */
    boolean isUniform() {
        float cost = -1f;
        for (int area = 0; area < costs.length; ++area) {
            if (allowed[area]) {
                if (cost >= 0f && costs[area] != cost) {
                    return false;
                }
                cost = costs[area];
            }
        }
        return true;
    }

    QueryFilter getDetourFilter() {
        return detourFilter;
    }

    static int flags(boolean enabled) {
        return enabled ? ENABLED : 0;
    }

    private class DetourFilter implements QueryFilter {
        @Override
        public boolean passFilter(long ref, MeshTile tile, Poly poly) {
            return (poly.flags & ENABLED) != 0 && allowed[poly.getArea()];
        }

        @Override
        public float getCost(float[] from, float[] to, long previousRef, MeshTile previousTile,
                Poly previousPoly, long ref, MeshTile tile, Poly poly, long nextRef,
                MeshTile nextTile, Poly nextPoly) {
            float x = to[0] - from[0];
            float y = to[1] - from[1];
            float z = to[2] - from[2];
            return (float) Math.sqrt(x * x + y * y + z * z) * costs[poly.getArea()];
        }
    }

    static float[] toArray(Vector3f vector) {
        return new float[] {vector.x, vector.y, vector.z};
    }

    static Vector3f toVector(float[] array) {
        return new Vector3f(array[0], array[1], array[2]);
    }
}
