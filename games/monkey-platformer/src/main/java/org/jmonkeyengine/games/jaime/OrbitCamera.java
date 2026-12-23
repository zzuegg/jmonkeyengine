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
    private static final float PORTRAIT_SIDE = 1;

    private float yaw;
    private float pitch = .30f;
    private float distance = 5f;
    private float shownDistance = 5f;
    private float far;                            // extra distance while flying
    private float small = 1;                      // comes closer when he is small
    private float handled = 9;                    // seconds since the player last turned it
    private final Vector3f focus = new Vector3f();
    private boolean placed;
    private boolean follows = true;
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

    /** @param follows false if it should only turn when the player turns it */
    public void setFollows(boolean follows) {
        this.follows = follows;
    }

    /** Shows him from the front, on one side of the picture, for the title screen. It sways a little. */
    public void portrait(Camera cam, Vector3f target, float facing, float time) {
        float sway = facing + .42f + .22f * FastMath.sin(time * .21f);
        at.set(FastMath.sin(sway), 0, FastMath.cos(sway)).multLocal(3.1f + .35f * FastMath.sin(time * .13f)).addLocal(target);
        at.y += .62f + .12f * FastMath.sin(time * .17f);
        cam.setLocation(at);
        from.set(target).addLocal(0, .82f, 0);
        back.set(from).subtractLocal(at).normalizeLocal();
        // looks past him, so that he stands to the right of the menu
        from.addLocal(back.z * PORTRAIT_SIDE, 0, -back.x * PORTRAIT_SIDE);
        cam.lookAt(from, Vector3f.UNIT_Y);
        placed = false;
    }

    public void placeBehind(float facing) {
        yaw = facing;
        pitch = .30f;
        placed = false;
    }

    public void update(Camera cam, CollisionWorld world, PlayerBody body, Vector3f target, float tpf) {
        handled += tpf;
        boolean flying = body.getMove() == Move.WINGS;
        far += ((flying ? 1.3f + body.getVelocity().length() * .06f : 0) - far) * (1 - (float) Math.exp(-2 * tpf));
        small += ((body.getSize() < 1 ? .52f : 1) - small) * (1 - (float) Math.exp(-4 * tpf));
        float distance = (this.distance + far) * small;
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
        boolean settled = flying || body.isGrounded() || body.getMove() == Move.CLIMB || body.getMove() == Move.SWIM || body.getMove() == Move.FLOAT;
        float slack = settled ? 0 : 1.1f;
        float excess = dy > slack ? dy - slack : dy < -.4f ? dy + .4f : settled ? dy : 0;
        focus.y += excess * (1 - (float) Math.exp((dy < -.4f || !settled ? -9 : -5) * tpf));

        float speed = body.horizontalSpeed();
        if (follows && flying && handled > .8f) {
            float diff = FastMath.normalize(body.getFacing() - yaw, -FastMath.PI, FastMath.PI);
            yaw += diff * (1 - (float) Math.exp(-3 * tpf));
            pitch += (.22f - body.getFlyPitch() * .55f - pitch) * (1 - (float) Math.exp(-2.5f * tpf));
        } else if (body.getWater() != null && body.getWater().isRushing()) {
            // the world turns enough by itself
        } else if (body.getWater() != null && Math.abs(body.getWater().getOut().y) < .5f) {
            // the stick means up and sideways on a wall, so he has to see it from the front
            Vector3f out = body.getWater().getOut();
            float diff = FastMath.normalize(FastMath.atan2(-out.x, -out.z) - yaw, -FastMath.PI, FastMath.PI);
            yaw += diff * (1 - (float) Math.exp(-(handled > 1.2f ? 5 : 0) * tpf));
            pitch += (.05f - pitch) * (1 - (float) Math.exp(-(handled > 1.2f ? 2.5f : 0) * tpf));
        } else if (follows && handled > 1.2f && speed > 1.5f && body.getMove() != Move.CLIMB && body.getMove() != Move.HURT) {
            float heading = FastMath.atan2(body.getVelocity().x, body.getVelocity().z);
            float diff = FastMath.normalize(heading - yaw, -FastMath.PI, FastMath.PI);
            // strongest when he runs sideways; running towards the camera does not turn it around
            yaw += FastMath.sin(diff) * (Math.abs(diff) > 2.4f ? .15f : 1) * 1.15f * Math.min(1, speed / 6) * tpf;
            boolean below = body.getWater() != null && body.getWater().getOut().y < 0;
            pitch += ((below ? -.32f : .30f) - pitch) * (1 - (float) Math.exp((below ? -4f : -.6f) * tpf));
        }

        float cp = FastMath.cos(pitch);
        back.set(-FastMath.sin(yaw) * cp, FastMath.sin(pitch), -FastMath.cos(yaw) * cp);
        from.set(focus).addLocal(0, HEIGHT * small, 0);
        // Looks back along three columns and takes the middle result: a wall blocks at least two of them, while a post
        // blocks only one and is not worth coming closer for.
        float left = reach(world, 1, 0, cp, distance);
        float right = reach(world, -1, 0, cp, distance);
        float middle = Math.min(reach(world, 0, 0, cp, distance), Math.min(
                reach(world, 0, 1, cp, distance), reach(world, 0, -1, cp, distance)));
        float free = Math.max(Math.min(left, right), Math.min(Math.max(left, right), middle));
        free = Math.max(free, .9f);
        shownDistance = free < shownDistance ? free : shownDistance + (free - shownDistance) * (1 - (float) Math.exp(-4 * tpf));
        at.set(back).multLocal(shownDistance).addLocal(from);
        cam.setLocation(at);
        cam.lookAtDirection(back.negate(), Vector3f.UNIT_Y);
    }

    /** How far back the camera can go from a point beside the focus. */
    private float reach(CollisionWorld world, int side, int up, float cp, float distance) {
        float across = side * CLEARANCE / Math.max(cp, .2f);
        at.set(from).addLocal(back.z * across, up * CLEARANCE, -back.x * across);
        return world.ray(at, back, distance + CLEARANCE, hit) ? hit.distance - CLEARANCE : distance;
    }

    public float getYaw() {
        return yaw;
    }
}
