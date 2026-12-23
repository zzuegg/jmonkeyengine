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

import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import java.util.Arrays;

/**
 * The shadow map of a point or spot light. It has the six faces of a cube, or one if the
 * light is a narrow cone.
 */
final class LampShadowMap {

    static final int FACES = 6;
    /** The far distance divided by the near distance. The shader has the same number. */
    private static final float DEPTH_RATIO = 65536f;
    /** Wider cones use the faces of a cube. */
    private static final float WIDEST_FACE = 55f * FastMath.DEG_TO_RAD;
    /** Up to this angle from its middle, a face of a cube shows something. */
    private static final float FACE_CORNER = 65f * FastMath.DEG_TO_RAD;
    /**
     * The axes of the cube. They are turned, because the edges of upright objects would
     * otherwise be parallel to the texels, and jump by a whole texel along their full length
     * when the light moves.
     */
    private static final Vector3f[] CUBE = {
            new Vector3f(21f / 31f, -6f / 31f, 22f / 31f),
            new Vector3f(14f / 31f, 27f / 31f, -6f / 31f),
            new Vector3f(-18f / 31f, 14f / 31f, 21f / 31f)};
    /** Turns the single face of a cone for the same reason. */
    private static final Vector3f CONE_SIDE = new Vector3f(0.381966f, 0.618034f, 1f);

    /** Where a light is, and which part of the scene it reaches. */
    static final class Placement {
        final Vector3f position = new Vector3f();
        /** The direction of a cone, or zero. */
        final Vector3f direction = new Vector3f();
        float range;
        float near;
        /** The outer angle of a cone, or pi. */
        float angle;

        void set(Light light, float nearDistance) {
            direction.set(0f, 0f, 0f);
            angle = FastMath.PI;
            if (light instanceof SpotLight) {
                SpotLight spot = (SpotLight) light;
                position.set(spot.getPosition());
                range = spot.getSpotRange();
                direction.set(spot.getDirection()).normalizeLocal();
                angle = spot.getSpotOuterAngle();
            } else {
                PointLight point = (PointLight) light;
                position.set(point.getPosition());
                range = point.getRadius();
            }
            near = FastMath.clamp(nearDistance, range * 0.001f, range * 0.1f);
        }

        void set(Placement other) {
            position.set(other.position);
            direction.set(other.direction);
            range = other.range;
            near = other.near;
            angle = other.angle;
        }

        boolean matches(Placement other) {
            return position.equals(other.position) && direction.equals(other.direction)
                    && range == other.range && near == other.near && angle == other.angle;
        }

        boolean isCone() {
            return angle <= WIDEST_FACE;
        }

        /** Returns the tangent of the angle from the middle of a face to its side. */
        float getTangent() {
            return isCone() ? Math.max(0.01f, FastMath.tan(angle)) : 1f;
        }

        /** Tests whether the light shines through a face. */
        boolean usesFace(int face) {
            if (isCone()) {
                return face == 0;
            }
            float cosine = direction.dot(CUBE[face / 2]) * (face % 2 == 0 ? 1f : -1f);
            return angle >= FastMath.PI || FastMath.acos(cosine) < angle + FACE_CORNER;
        }
    }

    final Light light;
    /** Where the light is now. */
    final Placement placement = new Placement();
    /** Where it was when the map was rendered. */
    private final Placement rendered = new Placement();
    /** The position of each face in the texture, or -1. */
    private final int[] tiles = new int[FACES];
    /** The base 2 logarithm of the size of the faces in units, or -1 without a map. */
    private int level = -1;

    /** The objects of each face, and a number that is different if they changed. */
    final GeometryList[] casters = new GeometryList[FACES];
    final long[] states = new long[FACES];
    private final long[] renderedStates = new long[FACES];
    /** Which faces have to be rendered in this frame. */
    final boolean[] planned = new boolean[FACES];

    /** For shaders. */
    final float[] record = new float[LampShadowMaps.RECORD_LENGTH];
    /** The part of the screen that the light reaches, roughly. */
    float importance;
    /** The resolution that is needed, in texels between the borders of a face. */
    float wantedSize;
    /** For how many frames the map has been outdated. */
    int waiting;
    /** The last frame in which the view showed the light. */
    long visibleFrame;

    final Vector3f right = new Vector3f();
    final Vector3f up = new Vector3f();
    final Vector3f direction = new Vector3f();

    LampShadowMap(Light light) {
        this.light = light;
        Arrays.fill(tiles, -1);
        for (int i = 0; i < FACES; i++) {
            casters[i] = new GeometryList(new OpaqueComparator());
        }
    }

    boolean isAllocated() {
        return level >= 0;
    }

    int getLevel() {
        return level;
    }

    /**
     * Finds space for the faces that the light needs now, and gives back the old one.
     *
     * @return false if there is no space, which changes nothing
     */
    boolean allocate(TileAllocator allocator, int newLevel) {
        int[] found = new int[FACES];
        for (int i = 0; i < FACES; i++) {
            found[i] = -1;
            if (placement.usesFace(i)) {
                found[i] = allocator.allocate(newLevel);
                if (found[i] < 0) {
                    for (int j = 0; j < i; j++) {
                        if (found[j] >= 0) {
                            allocator.release(found[j], newLevel);
                        }
                    }
                    return false;
                }
            }
        }
        release(allocator);
        System.arraycopy(found, 0, tiles, 0, FACES);
        level = newLevel;
        return true;
    }

    void release(TileAllocator allocator) {
        for (int i = 0; i < FACES; i++) {
            if (tiles[i] >= 0) {
                allocator.release(tiles[i], level);
                tiles[i] = -1;
            }
        }
        level = -1;
    }

    /** Forgets the space, after it was given back in another way. */
    void forget() {
        Arrays.fill(tiles, -1);
        level = -1;
    }

    /** Tests whether the light needs other faces than the map has. */
    boolean hasOtherFaces() {
        for (int i = 0; i < FACES; i++) {
            if (placement.usesFace(i) != tiles[i] >= 0) {
                return true;
            }
        }
        return false;
    }

    boolean hasMoved() {
        return !placement.matches(rendered);
    }

    boolean isOutdated(int face) {
        return tiles[face] >= 0 && states[face] != renderedStates[face];
    }

    /**
     * Plans to render all faces for the current place of the light.
     */
    int planAll() {
        rendered.set(placement);
        int count = 0;
        for (int i = 0; i < FACES; i++) {
            if (tiles[i] >= 0) {
                plan(i);
                count++;
            }
        }
        return count;
    }

    void plan(int face) {
        planned[face] = true;
        renderedStates[face] = states[face];
    }

    /**
     * Finds the axes of a face of the light where it is now.
     */
    void setAxes(int face) {
        setAxes(placement, face);
    }

    private void setAxes(Placement place, int face) {
        if (place.isCone()) {
            direction.set(place.direction);
            direction.cross(CONE_SIDE, right);
            if (right.lengthSquared() < 1e-6f) {
                direction.cross(Vector3f.UNIT_X, right);
            }
            right.normalizeLocal();
            right.cross(direction, up);
        } else {
            float sign = face % 2 == 0 ? 1f : -1f;
            int axis = face / 2;
            direction.set(CUBE[axis]).multLocal(sign);
            right.set(CUBE[(axis + 1) % 3]).multLocal(-sign);
            up.set(CUBE[(axis + 2) % 3]);
        }
    }

    /**
     * Returns the size of a face without its border, which the filter of the shader reads.
     */
    static float getInnerSize(int size) {
        return size - 2f * Math.max(11f, size / 32f);
    }

    /** Returns the size of the faces in texels. */
    private int getSize(int mapSize) {
        return mapSize / TileAllocator.UNITS << level;
    }

    /**
     * Lets a camera look through a face, with a view port on its place in the texture.
     */
    void setCamera(Camera camera, int face, int mapSize) {
        if (camera.getWidth() != mapSize) {
            camera.resize(mapSize, mapSize, false);
        }
        setAxes(rendered, face);
        int size = getSize(mapSize);
        float half = rendered.near * rendered.getTangent() * size / getInnerSize(size);
        float length = (float) (1 << level) / TileAllocator.UNITS;
        float left = (float) (tiles[face] % TileAllocator.UNITS) / TileAllocator.UNITS;
        float bottom = (float) (tiles[face] / TileAllocator.UNITS) / TileAllocator.UNITS;
        camera.setViewPort(left, left + length, bottom, bottom + length);
        camera.setParallelProjection(false);
        camera.setFrustum(rendered.near, rendered.near * DEPTH_RATIO, -half, half, half, -half);
        camera.setLocation(rendered.position);
        right.negateLocal();
        camera.setAxes(right, up, direction);
    }

    /**
     * Updates {@link #record}, which describes the map in the layout of LampShadows.glsllib.
     *
     * @param lightRadius the size of the lamp
     */
    void updateRecord(int mapSize, float lightRadius) {
        record[0] = rendered.position.x;
        record[1] = rendered.position.y;
        record[2] = rendered.position.z;
        record[3] = rendered.near;
        for (int i = 0; i < 3; i++) {
            record[4 + i] = Math.max(0, tiles[i * 2])
                    + Math.max(0, tiles[i * 2 + 1]) * TileAllocator.UNITS * TileAllocator.UNITS;
        }
        int size = getSize(mapSize);
        record[7] = size + FastMath.clamp(wantedSize / getInnerSize(size), 0.01f, 0.99f);
        float tangent = rendered.isCone() ? rendered.getTangent() : 0f;
        record[8] = rendered.direction.x * tangent;
        record[9] = rendered.direction.y * tangent;
        record[10] = rendered.direction.z * tangent;
        record[11] = lightRadius;
    }
}
