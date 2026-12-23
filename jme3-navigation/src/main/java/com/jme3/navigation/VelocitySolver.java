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

/**
 * Finds the velocity that is closest to a preferred one and avoids collisions, for one agent at a
 * time. This is optimal reciprocal collision avoidance (ORCA) from the paper "Reciprocal n-body
 * collision avoidance" by van den Berg, Guy, Lin and Manocha (2011): each neighbor and each wall
 * forbids one half of all velocities, and a small linear program finds the best one of the rest.
 */
final class VelocitySolver {

    private static final float EPSILON = 1e-5f;

    /** Each line has the allowed velocities on its left side. */
    private float[] pointX = new float[32];
    private float[] pointY = new float[32];
    private float[] directionX = new float[32];
    private float[] directionY = new float[32];
    private int numLines;
    private int numWalls;
    /** For the case that not everything can be fulfilled. */
    private VelocitySolver relaxed;

    float x;
    float y;

    void clear() {
        numLines = 0;
        numWalls = 0;
    }

    private void addLine(float px, float py, float dx, float dy) {
        if (numLines == pointX.length) {
            int size = numLines * 2;
            pointX = java.util.Arrays.copyOf(pointX, size);
            pointY = java.util.Arrays.copyOf(pointY, size);
            directionX = java.util.Arrays.copyOf(directionX, size);
            directionY = java.util.Arrays.copyOf(directionY, size);
        }
        pointX[numLines] = px;
        pointY[numLines] = py;
        directionX[numLines] = dx;
        directionY[numLines] = dy;
        ++numLines;
    }

    /**
     * Limits the speed in a direction. Walls must be added before all neighbors.
     *
     * @param normalX the direction to the wall, of length 1
     * @param maxSpeed the maximum speed in this direction
     */
    void addWall(float normalX, float normalY, float maxSpeed) {
        addLine(normalX * maxSpeed, normalY * maxSpeed, -normalY, normalX);
        numWalls = numLines;
    }

    /**
     * Adds another agent.
     *
     * @param dx the position of the other one, relative to this one
     * @param velocityX the velocity of this one
     * @param otherX the velocity of the other one
     * @param radius the sum of both radii
     * @param share which part of the necessary change is up to this one (from 0 to 1)
     * @param horizon for how long there should be no collision, in seconds
     * @param tpf in which time agents that already touch should separate, in seconds
     */
    void addNeighbor(float dx, float dy, float velocityX, float velocityY, float otherX,
            float otherY, float radius, float share, float horizon, float tpf) {
        float relativeX = velocityX - otherX;
        float relativeY = velocityY - otherY;
        float distanceSquared = dx * dx + dy * dy;
        float radiusSquared = radius * radius;
        float lineX;
        float lineY;
        float changeX;
        float changeY;

        boolean apart = distanceSquared > radiusSquared;
        float inverseTime = 1f / (apart ? horizon : tpf);
        // From the center of the cut-off circle to the relative velocity
        float wx = relativeX - inverseTime * dx;
        float wy = relativeY - inverseTime * dy;
        float wSquared = wx * wx + wy * wy;
        float dot = wx * dx + wy * dy;
        if (!apart || dot < 0f && dot * dot > radiusSquared * wSquared) {
            // Closest to the round end of the forbidden cone
            float length = (float) Math.sqrt(wSquared);
            float unitX;
            float unitY;
            if (length > EPSILON) {
                unitX = wx / length;
                unitY = wy / length;
            } else {
                unitX = 1f;
                unitY = 0f;
            }
            lineX = unitY;
            lineY = -unitX;
            float change = radius * inverseTime - length;
            changeX = unitX * change;
            changeY = unitY * change;
        } else {
            // Closest to one of its sides
            float leg = (float) Math.sqrt(distanceSquared - radiusSquared);
            if (dx * wy - dy * wx > 0f) {
                lineX = (dx * leg - dy * radius) / distanceSquared;
                lineY = (dx * radius + dy * leg) / distanceSquared;
            } else {
                lineX = -(dx * leg + dy * radius) / distanceSquared;
                lineY = -(-dx * radius + dy * leg) / distanceSquared;
            }
            float along = relativeX * lineX + relativeY * lineY;
            changeX = along * lineX - relativeX;
            changeY = along * lineY - relativeY;
        }
        addLine(velocityX + share * changeX, velocityY + share * changeY, lineX, lineY);
    }

    /**
     * Finds the best velocity and stores it in {@link #x} and {@link #y}. If not everything can be
     * fulfilled, walls come first, and neighbors are violated as little as possible.
     */
    void solve(float preferredX, float preferredY, float maxSpeed) {
        int failed = solve(preferredX, preferredY, maxSpeed, false);
        if (failed < numLines) {
            relax(failed, maxSpeed);
        }
    }

    /**
     * @param directionOnly true if the preferred velocity is only a direction to go as far as
     *     possible
     * @return the first line that can't be fulfilled, or the number of lines
     */
    private int solve(float preferredX, float preferredY, float maxSpeed, boolean directionOnly) {
        if (directionOnly) {
            x = preferredX * maxSpeed;
            y = preferredY * maxSpeed;
        } else {
            float speed = (float) Math.sqrt(preferredX * preferredX + preferredY * preferredY);
            float scale = speed > maxSpeed ? maxSpeed / speed : 1f;
            x = preferredX * scale;
            y = preferredY * scale;
        }
        for (int i = 0; i < numLines; ++i) {
            if (getViolation(i, x, y) > 0f) {
                float oldX = x;
                float oldY = y;
                if (!solveOnLine(i, preferredX, preferredY, maxSpeed, directionOnly)) {
                    x = oldX;
                    y = oldY;
                    return i;
                }
            }
        }
        return numLines;
    }

    /**
     * Returns how far a velocity is on the wrong side of a line.
     */
    private float getViolation(int line, float vx, float vy) {
        return directionX[line] * (pointY[line] - vy) - directionY[line] * (pointX[line] - vx);
    }

    /**
     * Finds the best velocity on a line that fulfills all lines before it.
     */
    private boolean solveOnLine(int line, float preferredX, float preferredY, float maxSpeed,
            boolean directionOnly) {
        float px = pointX[line];
        float py = pointY[line];
        float dx = directionX[line];
        float dy = directionY[line];
        float dot = px * dx + py * dy;
        float discriminant = dot * dot + maxSpeed * maxSpeed - px * px - py * py;
        if (discriminant < 0f) {
            return false; // too fast everywhere
        }
        float root = (float) Math.sqrt(discriminant);
        float left = -dot - root;
        float right = -dot + root;
        for (int i = 0; i < line; ++i) {
            float denominator = dx * directionY[i] - dy * directionX[i];
            float numerator = directionX[i] * (py - pointY[i]) - directionY[i] * (px - pointX[i]);
            if (Math.abs(denominator) <= EPSILON) {
                if (numerator < 0f) {
                    return false;
                }
                continue; // parallel
            }
            float t = numerator / denominator;
            if (denominator >= 0f) {
                right = Math.min(right, t);
            } else {
                left = Math.max(left, t);
            }
            if (left > right) {
                return false;
            }
        }
        float t;
        if (directionOnly) {
            t = preferredX * dx + preferredY * dy > 0f ? right : left;
        } else {
            t = dx * (preferredX - px) + dy * (preferredY - py);
            t = Math.max(left, Math.min(right, t));
        }
        x = px + t * dx;
        y = py + t * dy;
        return true;
    }

    /**
     * Finds the velocity with the smallest violation, starting with a line that failed.
     */
    private void relax(int first, float maxSpeed) {
        float distance = 0f;
        if (relaxed == null) {
            relaxed = new VelocitySolver();
        }
        for (int i = Math.max(first, numWalls); i < numLines; ++i) {
            if (getViolation(i, x, y) <= distance) {
                continue;
            }
            relaxed.clear();
            for (int k = 0; k < numWalls; ++k) {
                relaxed.addLine(pointX[k], pointY[k], directionX[k], directionY[k]);
            }
            for (int k = numWalls; k < i; ++k) {
                // The velocities that violate both lines by the same amount
                float determinant = directionX[i] * directionY[k] - directionY[i] * directionX[k];
                float px;
                float py;
                if (Math.abs(determinant) <= EPSILON) {
                    if (directionX[i] * directionX[k] + directionY[i] * directionY[k] > 0f) {
                        continue;
                    }
                    px = 0.5f * (pointX[i] + pointX[k]);
                    py = 0.5f * (pointY[i] + pointY[k]);
                } else {
                    float t = (directionX[k] * (pointY[i] - pointY[k])
                            - directionY[k] * (pointX[i] - pointX[k])) / determinant;
                    px = pointX[i] + t * directionX[i];
                    py = pointY[i] + t * directionY[i];
                }
                float dx = directionX[k] - directionX[i];
                float dy = directionY[k] - directionY[i];
                float length = (float) Math.sqrt(dx * dx + dy * dy);
                if (length > EPSILON) {
                    relaxed.addLine(px, py, dx / length, dy / length);
                }
            }
            if (relaxed.solve(-directionY[i], directionX[i], maxSpeed, true) == relaxed.numLines) {
                x = relaxed.x;
                y = relaxed.y;
            } // otherwise only because of rounding, so the velocity stays as it is
            distance = getViolation(i, x, y);
        }
    }
}
