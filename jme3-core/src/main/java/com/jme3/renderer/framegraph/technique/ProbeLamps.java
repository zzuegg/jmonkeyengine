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
package com.jme3.renderer.framegraph.technique;

import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.Vector3f;
import java.util.Arrays;
import java.util.List;

/**
 * Remembers how far the light of lamps gets, so that light does not bounce behind walls.
 * Each lamp has a tile like that of a light probe, below those of the grid. It is captured
 * when the lamp moves, or something in its range.
 */
final class ProbeLamps {

    static final int MAX_LAMPS = 64;
    /** The largest distance whose square fits into the texture. */
    private static final float MAX_RANGE = 250f;

    private final int firstTile;
    private final Light[] lamps = new Light[MAX_LAMPS];
    /** Where the tile was captured. */
    private final Vector3f[] places = new Vector3f[MAX_LAMPS];
    /** How far the tile knows what is in the way. */
    private final float[] ranges = new float[MAX_LAMPS];
    private final boolean[] captured = new boolean[MAX_LAMPS];
    private final boolean[] outdated = new boolean[MAX_LAMPS];
    private final long[] captureTime = new long[MAX_LAMPS];
    private long time;

    ProbeLamps(int firstTile) {
        this.firstTile = firstTile;
        for (int i = 0; i < MAX_LAMPS; i++) {
            places[i] = new Vector3f();
        }
    }

    /** Tests whether a light comes from a place. */
    static boolean isLamp(Light light) {
        return light instanceof PointLight || light instanceof SpotLight || light instanceof AreaLight;
    }

    static Vector3f getPosition(Light lamp) {
        if (lamp instanceof AreaLight) {
            return ((AreaLight) lamp).getPosition();
        }
        return lamp instanceof PointLight ? ((PointLight) lamp).getPosition() : ((SpotLight) lamp).getPosition();
    }

    /** Returns from where the shadows of a lamp are seen. */
    private static Vector3f getCapturePosition(Light lamp) {
        Vector3f position = getPosition(lamp);
        if (lamp instanceof AreaLight && ((AreaLight) lamp).getShape().ordinal() <= AreaLight.Shape.Disk.ordinal()
                && !((AreaLight) lamp).isTwoSided()) {
            // Such a light often lies on a wall or in a frame.
            AreaLight area = (AreaLight) lamp;
            float offset = 0.1f * Math.min(1f, Math.min(area.getWidth(), area.getHeight()));
            return area.getRotation().mult(new Vector3f(0f, 0f, offset)).addLocal(position);
        }
        return position;
    }

    /** Returns how far a lamp shines, at most what a tile can hold. */
    private static float getRange(Light lamp) {
        float range;
        if (lamp instanceof AreaLight) {
            range = ((AreaLight) lamp).getRange();
        } else {
            range = lamp instanceof PointLight ? ((PointLight) lamp).getRadius() : ((SpotLight) lamp).getSpotRange();
        }
        return range > 0f ? Math.min(range, MAX_RANGE) : MAX_RANGE;
    }

    /**
     * Captures all lamps again, after their textures were lost.
     */
    void reset() {
        Arrays.fill(captured, false);
        Arrays.fill(outdated, true);
    }

    /**
     * Finds the lamps that have to be captured.
     *
     * @param current at most {@value #MAX_LAMPS} lamps that have a position
     */
    void update(List<Light> current, List<ProbeScene.Change> changes) {
        time++;
        for (int i = 0; i < MAX_LAMPS; i++) {
            if (lamps[i] != null && !containsSame(current, lamps[i])) {
                lamps[i] = null;
            }
        }
        for (int i = 0; i < current.size(); i++) {
            Light lamp = current.get(i);
            int slot = getSlot(lamp);
            if (slot < 0) {
                slot = getSlot(null);
                lamps[slot] = lamp;
                captured[slot] = false;
                outdated[slot] = true;
            }
            Vector3f position = getCapturePosition(lamp);
            float range = getRange(lamp);
            if (!position.equals(places[slot]) || range > ranges[slot]) {
                outdated[slot] = true;
            }
            for (int j = 0; j < changes.size() && !outdated[slot]; j++) {
                ProbeScene.Change change = changes.get(j);
                // Also true for objects without bounds.
                outdated[slot] = !(change.center.distance(position) - change.radius > range);
            }
        }
    }

    private static boolean containsSame(List<Light> list, Light light) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == light) {
                return true;
            }
        }
        return false;
    }

    private int getSlot(Light lamp) {
        for (int i = 0; i < MAX_LAMPS; i++) {
            if (lamps[i] == lamp) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Adds outdated lamps to a batch, first new ones and then those that have waited longest.
     */
    void select(ProbeBatch batch, int limit) {
        for (int count = 0; count < limit; count++) {
            int best = -1;
            for (int i = 0; i < MAX_LAMPS; i++) {
                if (lamps[i] != null && outdated[i] && !batch.contains(firstTile + i)
                        && (best < 0 || getAge(i) > getAge(best))) {
                    best = i;
                }
            }
            if (best < 0) {
                return;
            }
            Vector3f position = getCapturePosition(lamps[best]);
            batch.add(firstTile + best, position.x, position.y, position.z, 0);
        }
    }

    private long getAge(int slot) {
        return captured[slot] ? time - captureTime[slot] : Long.MAX_VALUE;
    }

    boolean isLamp(int tile) {
        return tile >= firstTile;
    }

    void markCaptured(int tile, Vector3f place) {
        int slot = tile - firstTile;
        places[slot].set(place);
        ranges[slot] = getRange(lamps[slot]);
        captured[slot] = true;
        outdated[slot] = false;
        captureTime[slot] = time;
    }

    /** Returns the range that the lamp had when its tile was captured. */
    float getTileRange(int tile) {
        return ranges[tile - firstTile];
    }

    /** Returns the tile of a lamp, or -1 if it has none that is ready. */
    int getTile(Light lamp) {
        int slot = getSlot(lamp);
        return slot >= 0 && captured[slot] ? firstTile + slot : -1;
    }

    /** Returns where the lamp was when its tile was captured. */
    Vector3f getPlace(int tile) {
        return places[tile - firstTile];
    }
}
