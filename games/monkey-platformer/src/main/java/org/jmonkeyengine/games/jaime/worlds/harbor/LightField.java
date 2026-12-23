package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.shared.world.FogBankFilter;

/**
 * Where lanterns push the fog back. The picture and the rules of the game use the same field, so that what looks lit
 * is lit. Seen from above only: a light reaches as far down as up.
 */
final class LightField implements FogBankFilter.Source {

    /** One light. Its reach grows and shrinks over time. With a length it is a beam, as wide as twice its reach. */
    static final class Light {
        final Vector3f at = new Vector3f();
        float reach;
        float wanted;
        /** Where a beam goes, as a heading. */
        float heading;
        float length;
        private float drawnHeading;
        private float drawnLength;
        private float drawnX;
        private float drawnZ;
        private float drawnReach;
    }

    /** What is brighter than this counts as lit. */
    private static final float LIT = .5f;
    private static final float GROW = 1.8f;

    private final List<Light> lights = new ArrayList<>();
    private boolean changed = true;

    Light add(Vector3f at, float reach) {
        Light l = new Light();
        l.at.set(at);
        l.wanted = reach;
        lights.add(l);
        return l;
    }

    void step(float dt) {
        for (Light l : lights) {
            float speed = Math.max(4, Math.abs(l.wanted - l.reach) * GROW) * dt;
            l.reach += FastMath.clamp(l.wanted - l.reach, -speed, speed);
            if (Math.abs(l.at.x - l.drawnX) + Math.abs(l.at.z - l.drawnZ) + Math.abs(l.reach - l.drawnReach)
                    + Math.abs(l.heading - l.drawnHeading) + Math.abs(l.length - l.drawnLength) > .02f) {
                l.drawnHeading = l.heading;
                l.drawnLength = l.length;
                l.drawnX = l.at.x;
                l.drawnZ = l.at.z;
                l.drawnReach = l.reach;
                changed = true;
            }
        }
    }

    /** True once after something changed. */
    boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    boolean isLit(float x, float z) {
        return clear(x, z) > LIT;
    }

    boolean isLit(Vector3f p) {
        return isLit(p.x, p.z);
    }

    /** Half of the fog is gone at the reach of a light. */
    @Override
    public float clear(float x, float z) {
        float fog = 1;
        for (Light l : lights) {
            fog *= 1 - share(l, x, z, .8f, 1.2f);
        }
        return 1 - fog;
    }

    @Override
    public float glow(float x, float z) {
        float glow = 0;
        for (Light l : lights) {
            // the halo of a large light is not larger, only its hole in the fog
            float s = share(l, x, z, .3f, l.reach > 20 ? 1 : 1.7f) * Math.min(1, 14 / Math.max(1, l.reach));
            glow = Math.max(glow, s * s);
        }
        return glow;
    }

    private static float share(Light l, float x, float z, float from, float to) {
        if (l.reach < .1f) {
            return 0;
        }
        float dx = x - l.at.x;
        float dz = z - l.at.z;
        if (l.length > 0) {                                    // measured from the nearest point of the beam
            float sin = FastMath.sin(l.heading);
            float cos = FastMath.cos(l.heading);
            float along = FastMath.clamp(dx * sin + dz * cos, 0, l.length);
            dx -= sin * along;
            dz -= cos * along;
        }
        float d2 = dx * dx + dz * dz;
        if (d2 > l.reach * l.reach * to * to) {
            return 0;
        }
        float t = FastMath.saturate((to - FastMath.sqrt(d2) / l.reach) / (to - from));
        return t * t * (3 - 2 * t);
    }
}
