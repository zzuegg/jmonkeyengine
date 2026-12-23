package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Vector3f;

/** Where light comes from: a direction for the sun, a place for a lamp. */
final class Light {

    private final boolean lamp;
    private final Vector3f vector = new Vector3f();
    private int version;

    private Light(boolean lamp) {
        this.lamp = lamp;
    }

    /** The direction is the way that the light travels. */
    static Light sun() {
        return new Light(false);
    }

    static Light lamp() {
        return new Light(true);
    }

    void set(Vector3f value) {
        if (!vector.equals(value)) {
            vector.set(value);
            version++;
        }
    }

    boolean isLamp() {
        return lamp;
    }

    Vector3f get() {
        return vector;
    }

    /** Changes whenever the light does. */
    int getVersion() {
        return version;
    }

    /** The direction in which light arrives at a place. */
    Vector3f at(Vector3f place) {
        return lamp ? place.subtract(vector).normalizeLocal() : vector.clone();
    }
}
