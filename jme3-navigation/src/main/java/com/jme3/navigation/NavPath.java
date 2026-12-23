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
import java.util.AbstractList;
import java.util.Collections;
import java.util.List;

/**
 * A way from one place to another, as straight lines between corners.
 *
 * <p>The corners lie on the ground. The lines between them may pass above or below it, for example
 * across a hill, so a character should take its height from the ground.
 */
public final class NavPath {

    /**
     * One corner of a path.
     */
    public static final class Waypoint {
        private final Vector3f position;
        private final NavLink link;

        Waypoint(Vector3f position, NavLink link) {
            this.position = position;
            this.link = link;
        }

        /**
         * Returns where the corner is.
         *
         * @return a new vector in world space
         */
        public Vector3f getPosition() {
            return position.clone();
        }

        /**
         * Returns the link that leads from here to the next corner.
         *
         * @return the link, or null to walk
         */
        public NavLink getLink() {
            return link;
        }

        @Override
        public String toString() {
            return link == null ? position.toString() : position + " " + link.getType();
        }
    }

    private final List<Waypoint> waypoints;
    private final boolean complete;

    NavPath(List<Waypoint> waypoints, boolean complete) {
        this.waypoints = Collections.unmodifiableList(waypoints);
        this.complete = complete;
    }

    /**
     * Returns whether the path leads to the goal. If the goal can't be reached, the path ends in
     * the reachable place next to it.
     *
     * @return true if it leads to the goal
     */
    public boolean isComplete() {
        return complete;
    }

    /**
     * Returns the corners, from the start to the end.
     *
     * @return an unmodifiable list of at least one corner
     */
    public List<Waypoint> getWaypoints() {
        return waypoints;
    }

    /**
     * Returns the positions of the corners, for example to draw the path.
     *
     * @return an unmodifiable list that creates a new vector for each access
     */
    public List<Vector3f> getPositions() {
        return new AbstractList<Vector3f>() {
            @Override
            public Vector3f get(int index) {
                return waypoints.get(index).getPosition();
            }

            @Override
            public int size() {
                return waypoints.size();
            }
        };
    }

    /**
     * Returns the length, including links.
     *
     * @return the distance in world units
     */
    public float getLength() {
        float length = 0f;
        for (int i = 1; i < waypoints.size(); ++i) {
            length += waypoints.get(i - 1).position.distance(waypoints.get(i).position);
        }
        return length;
    }

    @Override
    public String toString() {
        return "NavPath" + waypoints + (complete ? "" : " (incomplete)");
    }
}
