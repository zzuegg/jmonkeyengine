package org.jmonkeyengine.games.jaime.world;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

/** A hanging vine that can be climbed. It swings as a stiff pendulum when someone grabs it. */
public final class Vine {

    private static final float DAMPING = .35f;

    public final Vector3f top;
    public final float length;
    /** Horizontal displacement per metre of vine, and how fast it changes. */
    private float x;
    private float z;
    private float vx;
    private float vz;

    public Vine(Vector3f top, float length) {
        this.top = top.clone();
        this.length = length;
    }

    public void step(float dt) {
        float k = 9.81f * 1.6f / Math.max(length, 1);
        vx += (-k * x - DAMPING * vx) * dt;
        vz += (-k * z - DAMPING * vz) * dt;
        x += vx * dt;
        z += vz * dt;
        float lean = FastMath.sqrt(x * x + z * z);
        if (lean > .9f) {
            x *= .9f / lean;
            z *= .9f / lean;
        }
    }

    /** Pushes the vine at a distance from the top. */
    public void push(float speedX, float speedZ, float down) {
        vx += speedX / Math.max(down, 1);
        vz += speedZ / Math.max(down, 1);
    }

    /** The point at a distance from the top. */
    public Vector3f point(float down, Vector3f store) {
        float c = 1 / FastMath.sqrt(1 + x * x + z * z);
        return store.set(top.x + x * down * c, top.y - down * c, top.z + z * down * c);
    }

    public Vector3f velocity(float down, Vector3f store) {
        return store.set(vx * down, 0, vz * down);
    }

    public float getLeanX() {
        return x;
    }

    public float getLeanZ() {
        return z;
    }
}
