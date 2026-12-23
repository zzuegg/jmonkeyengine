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

import com.jme3.scene.Spatial;

/**
 * Kinds of ground. An area is a number that a game gives a meaning to, such as mud or a road.
 * {@link NavFilter} decides what an area costs, and who may enter it.
 *
 * <p>Where surfaces of different areas are at the same height, or less than a step apart, the
 * higher number wins, and {@link #NOT_WALKABLE} wins over all of them.
 */
public final class NavArea {

    /**
     * Name of the user data that stores the area of a spatial, as an Integer. It is saved with the
     * scene.
     */
    public static final String USER_DATA = "NavArea";
    /** The spatial doesn't exist for the navigation mesh: characters walk through it. */
    public static final int IGNORED = -1;
    /** The spatial is in the way, but nobody can walk on it. */
    public static final int NOT_WALKABLE = 0;
    /** Ordinary ground, the default. Areas of your own range from 2 to {@link #MAX}. */
    public static final int GROUND = 1;
    /** The highest number that an area can have. */
    public static final int MAX = 62;

    private NavArea() {
    }

    /**
     * Sets the area of a spatial and everything below it, except for spatials that have an area
     * of their own. It takes effect when the navigation mesh is built.
     *
     * @param spatial the spatial to change (not null)
     * @param area {@link #IGNORED}, {@link #NOT_WALKABLE}, {@link #GROUND} or an area of your own
     */
    public static void set(Spatial spatial, int area) {
        if (area < IGNORED || area > MAX) {
            throw new IllegalArgumentException("The area must be between " + IGNORED + " and " + MAX);
        }
        spatial.setUserData(USER_DATA, area);
    }

    /**
     * Returns the area that was set for a spatial, or else for the closest of its parents.
     *
     * @param spatial the spatial to look at (not null, unaffected)
     * @return the area, or null if none was set
     */
    public static Integer get(Spatial spatial) {
        for (Spatial current = spatial; current != null; current = current.getParent()) {
            Object area = current.getUserData(USER_DATA);
            if (area instanceof Integer) {
                return (Integer) area;
            }
        }
        return null;
    }

    static int check(int area) {
        if (area < NOT_WALKABLE || area > MAX) {
            throw new IllegalArgumentException(
                    "The area must be between " + NOT_WALKABLE + " and " + MAX);
        }
        return area;
    }
}
