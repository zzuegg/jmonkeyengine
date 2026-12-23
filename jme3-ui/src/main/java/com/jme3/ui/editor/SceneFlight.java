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
package com.jme3.ui.editor;

import com.jme3.input.KeyInput;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.ui.event.KeyEvent;
import java.util.HashSet;
import java.util.Set;

/**
 * Flies the camera of a {@link SceneView} with the keys while the secondary
 * button is held.
 */
final class SceneFlight {

    private static final float FASTER = 4;
    private static final Set<Integer> KEYS = Set.of(KeyInput.KEY_W, KeyInput.KEY_A, KeyInput.KEY_S, KeyInput.KEY_D,
            KeyInput.KEY_Q, KeyInput.KEY_E);

    private final Camera camera;
    private final Vector3f center;
    private final Set<Integer> held = new HashSet<>();
    private final Vector3f velocity = new Vector3f();
    private float speed = 6;
    private boolean ready;
    private boolean flying;
    private boolean fast;

    /**
     * Creates a flight.
     *
     * @param camera the camera to move
     * @param center what the camera turns around at other times, which has to
     *     stay in front of it
     */
    SceneFlight(Camera camera, Vector3f center) {
        this.camera = camera;
        this.center = center;
    }

    /** The button went down, so keys fly from now on. */
    void begin() {
        ready = true;
        flying = false;
    }

    void end() {
        ready = false;
        flying = false;
        held.clear();
    }

    /** Stops at once, instead of softly. */
    void stop() {
        end();
        velocity.set(0, 0, 0);
    }

    /** Tells whether a key was used since the button went down. */
    boolean isFlying() {
        return flying;
    }

    float getSpeed() {
        return speed;
    }

    void setSpeed(float speed) {
        this.speed = Math.max(0.01f, Math.min(10_000, speed));
    }

    boolean key(KeyEvent e, boolean down) {
        fast = e.isHeld(KeyEvent.SHIFT);
        if (!ready || !KEYS.contains(e.getKeyCode())) {
            return false;
        }
        if (down) {
            held.add(e.getKeyCode());
            flying = true;
        } else {
            held.remove(e.getKeyCode());
        }
        return true;
    }

    /** Turns the camera where it is, by angles in radians. */
    void look(float right, float up) {
        Vector3f d = camera.getDirection();
        double yaw = Math.atan2(d.x, d.z) - right;
        double pitch = Math.asin(Math.max(-1, Math.min(1, d.y))) + up;
        // Straight up or down has no clear direction for the picture.
        pitch = Math.max(-1.55, Math.min(1.55, pitch));
        double flat = Math.cos(pitch);
        d.set((float) (Math.sin(yaw) * flat), (float) Math.sin(pitch), (float) (Math.cos(yaw) * flat));
        float distance = center.distance(camera.getLocation());
        camera.lookAtDirection(d, Vector3f.UNIT_Y);
        center.set(camera.getLocation()).addLocal(d.multLocal(distance));
    }

    private float axis(int forwards, int backwards) {
        return (held.contains(forwards) ? 1 : 0) - (held.contains(backwards) ? 1 : 0);
    }

    void update(float tpf) {
        Vector3f wanted = camera.getDirection().multLocal(axis(KeyInput.KEY_W, KeyInput.KEY_S));
        wanted.addLocal(camera.getLeft().multLocal(axis(KeyInput.KEY_A, KeyInput.KEY_D)));
        wanted.addLocal(0, axis(KeyInput.KEY_E, KeyInput.KEY_Q), 0);
        if (wanted.lengthSquared() > 0) {
            wanted.normalizeLocal().multLocal(fast ? speed * FASTER : speed);
        }
        // It starts and stops softly, at the same pace for any frame rate.
        velocity.interpolateLocal(wanted, 1 - (float) Math.exp(-12 * tpf));
        if (velocity.length() < speed * 1e-3f) {
            velocity.set(0, 0, 0);
            return;
        }
        Vector3f move = velocity.mult(tpf);
        camera.setLocation(camera.getLocation().add(move));
        center.addLocal(move);
    }
}
