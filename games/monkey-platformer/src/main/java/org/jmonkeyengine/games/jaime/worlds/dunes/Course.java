package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

/**
 * The way that a light travels, from 0 to 1. The sun goes from noon to dusk: shadows swing from +X over +Z to -X
 * and grow from half to three and a half times the height of what casts them. A lamp slides along a rail.
 */
final class Course {

    private static final float NOON = 60 * FastMath.DEG_TO_RAD;
    private static final float DUSK = 16 * FastMath.DEG_TO_RAD;

    private final Light light;
    private final Vector3f start;
    private final Vector3f way;
    private float place;
    private float from;
    private float to;
    private float seconds;
    private float time = -1;                                   // since an hourglass was turned; -1 while none runs

    private Course(Light light, Vector3f start, Vector3f way) {
        this.light = light;
        this.start = start;
        this.way = way;
        move(0);
    }

    static Course sun() {
        return new Course(Light.sun(), null, null);
    }

    static Course rail(Vector3f start, Vector3f way) {
        return new Course(Light.lamp(), start, way);
    }

    /** The direction of sunlight at a time of the day. */
    static Vector3f sunlight(float day) {
        float height = FastMath.interpolateLinear(day, NOON, DUSK);
        float yaw = FastMath.HALF_PI - FastMath.PI * day;
        return new Vector3f(FastMath.sin(yaw) * FastMath.cos(height), -FastMath.sin(height), FastMath.cos(yaw) * FastMath.cos(height));
    }

    void move(float to) {
        place = FastMath.clamp(to, 0, 1);
        light.set(way == null ? sunlight(place) : new Vector3f().scaleAdd(place, way, start));
    }

    /** Lets the light travel on its own: to the start, to the end and back. */
    void run(float from, float to, float seconds) {
        this.from = from;
        this.to = to;
        this.seconds = seconds;
        time = 0;
    }

    void step(float dt) {
        if (time < 0) {
            return;
        }
        time += dt;
        float lead = 1;
        if (time < lead) {
            move(place + (from - place) * Math.min(1, 6 * dt));
            return;
        }
        float t = (time - lead) / seconds;
        if (t >= 2) {
            time = -1;
            t = 2;
        }
        t = t > 1 ? 2 - t : t;
        t = t * t * (3 - 2 * t);
        move(from + (to - from) * t);
    }

    void stop() {
        time = -1;
    }

    boolean isRunning() {
        return time >= 0;
    }

    float getPlace() {
        return place;
    }

    Light getLight() {
        return light;
    }
}
