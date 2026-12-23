package org.jmonkeyengine.games.jaime;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/**
 * Follows Jaime at a distance. The player can turn it at any time; when left alone it drifts behind him, and it
 * moves closer instead of going through walls.
 */
public final class OrbitCamera {

    private static final float HEIGHT = .95f;
    private static final float CLEARANCE = .25f;

    private float yaw;
    private float pitch = .30f;
    private float distance = 5f;
    private float shownDistance = 5f;
    private float handled = 9;                    // seconds since the player last turned it
    private final Vector3f focus = new Vector3f();
    private boolean placed;
    private final CollisionWorld.Hit hit = new CollisionWorld.Hit();
    private final Vector3f back = new Vector3f();
    private final Vector3f from = new Vector3f();
    private final Vector3f at = new Vector3f();

    /** Turns by an angle in radians. */
    public void turn(float yawBy, float pitchBy) {
        if (yawBy != 0 || pitchBy != 0) {
            handled = 0;
        }
        yaw = FastMath.normalize(yaw + yawBy, -FastMath.PI, FastMath.PI);
        pitch = FastMath.clamp(pitch + pitchBy, -.55f, 1.25f);
    }

    public void zoom(float by) {
        distance = FastMath.clamp(distance + by, 3, 11);
    }

    public void placeBehind(float facing) {
        yaw = facing;
        pitch = .30f;
        placed = false;
    }

    public void update(Camera cam, CollisionWorld world, PlayerBody body, Vector3f target, float tpf) {
        handled += tpf;
        if (!placed) {
            focus.set(target);
            shownDistance = distance;
            placed = true;
        }
        // sideways it stays close to him; up and down it waits, so that jumps do not shake the picture
        float k = 1 - (float) Math.exp(-14 * tpf);
        focus.x += (target.x - focus.x) * k;
        focus.z += (target.z - focus.z) * k;
        float dy = target.y - focus.y;
        boolean settled = body.isGrounded() || body.getMove() == Move.CLIMB || body.getMove() == Move.SWIM;
        float slack = settled ? 0 : 1.1f;
        float excess = dy > slack ? dy - slack : dy < -.4f ? dy + .4f : settled ? dy : 0;
        focus.y += excess * (1 - (float) Math.exp((dy < -.4f || !settled ? -9 : -5) * tpf));

        float speed = body.horizontalSpeed();
        if (handled > 1.2f && speed > 1.5f && body.getMove() != Move.CLIMB && body.getMove() != Move.HURT) {
            float heading = FastMath.atan2(body.getVelocity().x, body.getVelocity().z);
            float diff = FastMath.normalize(heading - yaw, -FastMath.PI, FastMath.PI);
            // strongest when he runs sideways; running towards the camera does not turn it around
            yaw += FastMath.sin(diff) * (Math.abs(diff) > 2.4f ? .15f : 1) * 1.15f * Math.min(1, speed / 6) * tpf;
            pitch += (.30f - pitch) * (1 - (float) Math.exp(-.6f * tpf));
        }

        float cp = FastMath.cos(pitch);
        back.set(-FastMath.sin(yaw) * cp, FastMath.sin(pitch), -FastMath.cos(yaw) * cp);
        from.set(focus).addLocal(0, HEIGHT, 0);
        float free = distance;
        // the centre and four corners, so that the edge of the picture does not cut into walls either
        for (int i = 0; i < 5; i++) {
            float side = i == 1 ? CLEARANCE : i == 2 ? -CLEARANCE : 0;
            float up = i == 3 ? CLEARANCE : i == 4 ? -CLEARANCE : 0;
            at.set(from).addLocal(back.z * side / Math.max(cp, .2f), up, -back.x * side / Math.max(cp, .2f));
            if (world.ray(at, back, distance + CLEARANCE, hit)) {
                free = Math.min(free, hit.distance - CLEARANCE);
            }
        }
        free = Math.max(free, .9f);
        shownDistance = free < shownDistance ? free : shownDistance + (free - shownDistance) * (1 - (float) Math.exp(-4 * tpf));
        at.set(back).multLocal(shownDistance).addLocal(from);
        cam.setLocation(at);
        cam.lookAtDirection(back.negate(), Vector3f.UNIT_Y);
    }

    public float getYaw() {
        return yaw;
    }
}
