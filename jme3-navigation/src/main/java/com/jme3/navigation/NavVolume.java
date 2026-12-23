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

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import org.recast4j.recast.AreaModification;
import org.recast4j.recast.ConvexVolume;

/**
 * Gives all walkable ground inside a part of space another area, for example everything below the
 * surface of a lake. It doesn't make anything walkable.
 */
public class NavVolume {

    private final float[] corners;
    private final float minY;
    private final float maxY;
    private final int area;

    /**
     * Creates a volume in the shape of a box.
     *
     * @param box the box in world space (not null, unaffected)
     * @param area the area of the ground inside of it, see {@link NavArea}.
     *     {@link NavArea#NOT_WALKABLE} forbids to walk there.
     */
    public NavVolume(BoundingBox box, int area) {
        this(new Vector2f[] {
            new Vector2f(box.getMin(null).x, box.getMin(null).z),
            new Vector2f(box.getMax(null).x, box.getMin(null).z),
            new Vector2f(box.getMax(null).x, box.getMax(null).z),
            new Vector2f(box.getMin(null).x, box.getMax(null).z)
        }, box.getMin(null).y, box.getMax(null).y, area);
    }

    /**
     * Creates a volume with a convex outline.
     *
     * @param outline the X and Z coordinates of the corners in world space, in order (not null, at
     *     least 3, unaffected)
     * @param minY the lower end in world space
     * @param maxY the upper end in world space
     * @param area the area of the ground inside of it, see {@link NavArea}
     */
    public NavVolume(Vector2f[] outline, float minY, float maxY, int area) {
        if (outline.length < 3) {
            throw new IllegalArgumentException("The outline must have at least 3 corners");
        }
        corners = new float[outline.length * 3];
        for (int i = 0; i < outline.length; ++i) {
            corners[i * 3] = outline[i].x;
            corners[i * 3 + 1] = minY;
            corners[i * 3 + 2] = outline[i].y;
        }
        this.minY = minY;
        this.maxY = maxY;
        this.area = NavArea.check(area);
    }

    /**
     * Returns the bounds.
     *
     * @return a new box in world space
     */
    BoundingBox getBounds() {
        Vector3f min = new Vector3f(corners[0], minY, corners[2]);
        Vector3f max = new Vector3f(corners[0], maxY, corners[2]);
        for (int i = 3; i < corners.length; i += 3) {
            min.x = Math.min(min.x, corners[i]);
            min.z = Math.min(min.z, corners[i + 2]);
            max.x = Math.max(max.x, corners[i]);
            max.z = Math.max(max.z, corners[i + 2]);
        }
        return new BoundingBox(min, max);
    }

    ConvexVolume toConvexVolume() {
        ConvexVolume volume = new ConvexVolume();
        volume.verts = corners;
        volume.hmin = minY;
        volume.hmax = maxY;
        volume.areaMod = new AreaModification(area);
        return volume;
    }
}
