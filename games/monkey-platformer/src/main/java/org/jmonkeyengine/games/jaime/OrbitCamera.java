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
    private static final float CROWDED = 2.6f;    // closer than this, he would hide everything else
    private static final float ROOM = 1.3f;       // without this much room behind him, it goes around him to a free side
    private static final float NEAREST = .35f;
    private static final float BESIDE = 1.8f;     // closer than this to a sight, it does not turn towards it
    private static final float TALK_ROOM = 1.6f;
    private static final float OVER = .8f;        // how much steeper it looks down when a wall is right behind it

    private float yaw;
    private float pitch = .30f;
    private float distance = 5f;
    private float shownDistance = 5f;
    private float aside;                          // -1 or 1 while it goes around him, or 0
    private float turned;                         // how far it went that way
    private float over;                           // 0 to 1, looks down from above because a wall is behind it
    private float extra;                          // that the world asks for
    private final Vector3f partner = new Vector3f();
    private boolean talking;
    private float talkShare;                      // 1 shows him and his partner from the side
    private float talkSide;
    private final Vector3f talkAt = new Vector3f();
    private final Vector3f talkLook = new Vector3f();
    private float far;                            // extra distance while flying
    private float small = 1;                      // comes closer when he is small
    private float tiny = 1;                       // the same, but only for sizes at which the world grows around him
    private float handled = 9;                    // seconds since the player last turned it
    private final Vector3f focus = new Vector3f();
    private final Vector3f lift = new Vector3f(0, 1, 0);
    private boolean placed;
    private boolean follows = true;
    private final Vector3f sight = new Vector3f();
    private boolean sightWanted;
    private float sightShare;                     // 0 is his own view, 1 is turned towards the sight
    private float sightYaw;
    private float sightPitch;
    private float sightHeading;                   // towards the sight
    private float evaded;                         // eases to the next one
    private float evade;                          // how far it turns away from the sight, past something that is in the way
    private final CollisionWorld.Hit hit = new CollisionWorld.Hit();
    private final Vector3f back = new Vector3f();
    private final Vector3f from = new Vector3f();
    private final Vector3f at = new Vector3f();

    /** Turns by an angle in radians. */
    public void turn(float yawBy, float pitchBy) {
        if (yawBy != 0 || pitchBy != 0) {
            handled = 0;
            yaw = getYaw();                       // the player goes on from what he sees
            pitch = shownPitch();
            sightShare = 0;
        }
        yaw = FastMath.normalize(yaw + yawBy, -FastMath.PI, FastMath.PI);
        pitch = FastMath.clamp(pitch + pitchBy, -.55f, 1.25f);
    }

    /** The next one of three distances, for a gamepad without a wheel. */
    public void changeDistance() {
        distance = distance < 4.9f ? 5 : distance < 7.9f ? 8 : 3.5f;
    }

    public void zoom(float by) {
        distance = FastMath.clamp(distance + by, 3, 11);
    }

    /**
     * @param follows false if it should only turn when the player turns it
     * It still turns towards a wall that he swims on, because the stick means up there.
     */
    public void setFollows(boolean follows) {
        this.follows = follows;
    }

    /**
     * Turns towards a place, so that Jaime and the place are both in the picture. Has to be called for every picture
     * as long as it matters; the camera eases there, and back afterwards. A player who turns the camera is stronger.
     */
    public void keepInView(Vector3f place) {
        sight.set(place);
        sightWanted = true;
    }

    /**
     * Shows Jaime and somebody he talks to from the side. Has to be called for every picture as long as they talk.
     *
     * @param who the feet of the other one
     */
    public void talkTo(Vector3f who) {
        partner.set(who);
        talking = true;
    }

    /** @param extra how much further back than the player set it, for a world with something big in front of him */
    public void setExtraDistance(float extra) {
        this.extra = extra;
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
        sightShare = 0;
        talkShare = 0;
        aside = 0;
    }

    /** Jumps along with somebody who is suddenly somewhere else, so that he stays at the same place in the picture. */
    public void shift(Vector3f by) {
        focus.addLocal(by);
    }

    public void update(Camera cam, CollisionWorld world, PlayerBody body, Vector3f target, float tpf) {
        handled += tpf;
        boolean flying = body.getMove() == Move.WINGS;
        far += ((flying ? 1.3f + body.getVelocity().length() * .06f : 0) - far) * (1 - (float) Math.exp(-2 * tpf));
        small += ((body.isTiny() ? body.getSize() * 1.15f : body.getSize() < 1 ? .52f : 1) - small) * (1 - (float) Math.exp(-4 * tpf));
        tiny += ((body.isTiny() ? body.getSize() * 1.15f : 1) - tiny) * (1 - (float) Math.exp(-4 * tpf));
        float distance = (this.distance + far + extra) * small;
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
        boolean settled = flying || body.isGrounded() || body.getMove() == Move.CLIMB || body.getMove() == Move.SWIM
                || body.getMove() == Move.FLOAT || body.getMove() == Move.WIND;
        float slack = settled ? 0 : 1.1f * tiny;
        float drop = -.4f * tiny;
        float excess = dy > slack ? dy - slack : dy < drop ? dy - drop : settled ? dy : 0;
        focus.y += excess * (1 - (float) Math.exp((dy < drop || !settled ? -9 : -5) * tpf));

        // in water on a wall or a ceiling, above him is away from it
        Vector3f out = body.getWaterOut();
        lift.interpolateLocal(out == null || body.getWater().isRushing() ? Vector3f.UNIT_Y : out, 1 - (float) Math.exp(-4 * tpf));
        float speed = body.toOwnSpeed(body.horizontalSpeed());
        if (follows && flying && handled > .8f) {
            float diff = FastMath.normalize(body.getFacing() - yaw, -FastMath.PI, FastMath.PI);
            yaw += diff * (1 - (float) Math.exp(-3 * tpf));
            pitch += (.22f - body.getFlyPitch() * .55f - pitch) * (1 - (float) Math.exp(-2.5f * tpf));
        } else if (body.getWater() != null && body.getWater().isRushing()) {
            // the world turns enough by itself
        } else if (body.isInStream()) {
            float diff = FastMath.normalize(FastMath.atan2(body.getVelocity().x, body.getVelocity().z) - yaw, -FastMath.PI, FastMath.PI);
            yaw += diff * (1 - (float) Math.exp(-4 * tpf));
            pitch += (.16f * lift.y - pitch) * (1 - (float) Math.exp(-3 * tpf));
        } else if (out != null && Math.abs(out.y) < .5f) {
            // the stick means up and sideways on a wall, so he has to see it from the front
            float diff = FastMath.normalize(FastMath.atan2(-out.x, -out.z) - yaw, -FastMath.PI, FastMath.PI);
            float ease = handled > 1.2f ? tpf : 0;
            yaw += diff * (1 - (float) Math.exp(-5 * ease));
            pitch += (.05f - pitch) * (1 - (float) Math.exp(-2.5f * ease));
        } else if (follows && handled > 1.2f && speed > 1.5f && body.getMove() != Move.CLIMB && body.getMove() != Move.HURT) {
            float heading = FastMath.atan2(body.getVelocity().x, body.getVelocity().z);
            float diff = FastMath.normalize(heading - yaw, -FastMath.PI, FastMath.PI);
            // strongest when he runs sideways; running towards the camera does not turn it around
            yaw += FastMath.sin(diff) * (Math.abs(diff) > 2.4f ? .15f : 1) * 1.15f * Math.min(1, speed / 6) * tpf;
            boolean below = out != null && out.y < 0;
            pitch += ((below ? -.32f : .30f) - pitch) * (1 - (float) Math.exp((below ? -4f : -.6f) * tpf));
        }

        turnToSight(world, small, tpf);
        distance *= 1 + .5f * sightShare;
        float yaw = getYaw();
        float pitch = shownPitch();
        float cp = FastMath.cos(pitch);
        aim(yaw, pitch);
        from.set(focus).addLocal(lift.x * HEIGHT * small, lift.y * HEIGHT * small, lift.z * HEIGHT * small);
        // with a wall right behind it, it rises and looks down on him, if there is room above
        float crowded = CROWDED * small;
        float level = reach(world, 0, 0, cp, distance);
        float wantedOver = 0;
        if (level < crowded && pitch > -.1f && lift.y > .9f) {
            float steep = Math.min(pitch + OVER, 1.25f);
            aim(yaw, steep);
            if (reach(world, 0, 0, FastMath.cos(steep), distance) > level * 1.15f) {
                wantedOver = Math.min(1, (crowded - level) / (crowded * .6f));
            }
        }
        over += (wantedOver - over) * (1 - (float) Math.exp((wantedOver > over ? -7 : -2.5f) * tpf));
        if (pitch > -.1f) {
            pitch = Math.max(pitch, Math.min(pitch + OVER * over, 1.25f));
        }
        if (lift.y > .9f && sightShare == 0 && talkShare == 0) {
            goAround(world, yaw, pitch, small, tpf);
        }
        cp = FastMath.cos(pitch);
        aim(yaw, pitch);
        float free = room(world, cp, distance);
        free = Math.max(free, NEAREST * tiny);
        shownDistance = free < shownDistance ? free : shownDistance + (free - shownDistance) * (1 - (float) Math.exp(-4 * tpf));
        at.set(back).multLocal(shownDistance).addLocal(from);
        back.negateLocal();
        watchTalk(world, target, tpf);
        cam.setLocation(at);
        cam.lookAtDirection(back, Vector3f.UNIT_Y);
    }

    private void aim(float yaw, float pitch) {
        float cp = FastMath.cos(pitch);
        back.set(-FastMath.sin(yaw) * cp, FastMath.sin(pitch), -FastMath.cos(yaw) * cp);
    }

    /** With a wall so close behind him that nothing could be seen, it turns to the nearest side that is free. */
    private void goAround(CollisionWorld world, float yaw, float pitch, float small, float tpf) {
        float cp = FastMath.cos(pitch);
        aim(yaw, pitch);
        if (room(world, cp, ROOM * small) >= ROOM * small) {
            aside = 0;
            turned = 0;
            return;
        }
        float side = freeSide(world, yaw, pitch, small);
        aside = aside != 0 && side != 0 && turned < FastMath.TWO_PI ? aside : side;     // no swinging between two sides
        turned = side == 0 ? 0 : turned + 3 * tpf;
        this.yaw = FastMath.normalize(this.yaw + aside * 3 * tpf, -FastMath.PI, FastMath.PI);
    }

    /** Returns the side, -1 or 1, on which the way to a free view is shorter, or 0 if there is none. */
    private float freeSide(CollisionWorld world, float yaw, float pitch, float small) {
        for (float turn = .3f; turn < 2.8f; turn += .3f) {
            for (int side = -1; side <= 1; side += 2) {
                if (isFree(world, yaw + side * turn, pitch, small)) {
                    return side;
                }
            }
        }
        return 0;
    }

    private boolean isFree(CollisionWorld world, float yaw, float pitch, float small) {
        aim(yaw, pitch);
        return room(world, FastMath.cos(pitch), 2 * ROOM * small) >= 2 * ROOM * small;
    }

    /** Eases between the usual view in {@link #at} and {@link #back}, and the one from the side on two who talk. */
    private void watchTalk(CollisionWorld world, Vector3f target, float tpf) {
        if (talking && talkShare == 0) {
            talkSide = 0;
        }
        if (talking) {
            talking = prepareTalk(world, target);
        }
        talkShare = FastMath.clamp(talkShare + (talking ? tpf : -tpf) / .8f, 0, 1);
        talking = false;
        float share = talkShare * talkShare * (3 - 2 * talkShare);
        at.interpolateLocal(talkAt, share);
        back.interpolateLocal(talkLook, share).normalizeLocal();
    }

    /** Finds the place beside the two. Returns false if there is no room, and the usual view has to do. */
    private boolean prepareTalk(CollisionWorld world, Vector3f target) {
        Vector3f line = partner.subtract(target);
        line.y = 0;
        float apart = line.length();
        line.divideLocal(Math.max(apart, .01f));
        Vector3f across = new Vector3f(line.z, 0, -line.x);
        from.set(target).addLocal(partner).multLocal(.5f).addLocal(0, 1, 0);
        float away = 2.3f + apart;
        if (talkSide == 0) {
            talkSide = at.subtract(from).dot(across) < 0 ? -1 : 1;
            if (talkRoom(world, line, across, talkSide, away) < .6f * away
                    && talkRoom(world, line, across, -talkSide, away) > talkRoom(world, line, across, talkSide, away)) {
                talkSide = -talkSide;
            }
        }
        float room = talkRoom(world, line, across, talkSide, away);
        if (room < TALK_ROOM) {
            return false;
        }
        talkAt.set(talkLook).multLocal(room).addLocal(from);
        talkLook.set(from).addLocal(0, -.25f, 0).subtractLocal(talkAt).normalizeLocal();
        return true;
    }

    /** Fills {@link #talkLook} with the way to the camera, and returns how far it can go. */
    private float talkRoom(CollisionWorld world, Vector3f line, Vector3f across, float side, float away) {
        talkLook.set(line).multLocal(-.55f).addLocal(across.mult(side * .8f)).addLocal(0, .16f, 0).normalizeLocal();
        return world.view(from, talkLook, away + CLEARANCE, hit) ? hit.distance - CLEARANCE : away;
    }

    /** True if it is so close that it would look into his head. */
    public boolean isInside() {
        return shownDistance < .7f * tiny && talkShare < .3f;
    }

    private void turnToSight(CollisionWorld world, float small, float tpf) {
        boolean wanted = sightWanted && follows && handled > .8f;
        sightWanted = false;
        if (wanted) {
            float x = sight.x - focus.x;
            float z = sight.z - focus.z;
            float away = FastMath.sqrt(x * x + z * z);
            float wantedYaw = FastMath.atan2(x, z);
            float up = FastMath.atan2(sight.y - focus.y, away);
            // Jaime stays in the lower half of the picture, so it looks a little below the place
            // and never so low that the ground comes into the lens of a camera that is close to someone small
            float wantedPitch = FastMath.clamp(.30f - up * .6f, small < .9f ? -.04f : -.15f, .7f);
            float k = sightShare == 0 ? 1 : 1 - (float) Math.exp(-3 * tpf);
            // right below or above the place there is no direction to it, and the picture would spin
            float clear = sightShare == 0 ? 1 : FastMath.clamp(away / (BESIDE * small) - 1, 0, 1);
            sightHeading += FastMath.normalize(wantedYaw - sightHeading, -FastMath.PI, FastMath.PI) * k * clear;
            evaded += (findEvade(world, sightHeading, wantedPitch, small) - evaded) * k;
            sightYaw = FastMath.normalize(sightHeading + evaded, -FastMath.PI, FastMath.PI);
            sightPitch += (wantedPitch - sightPitch) * k;
        }
        sightShare = FastMath.clamp(sightShare + (wanted ? tpf : -tpf) / 1.1f, 0, 1);
    }

    /** Returns the smallest turn that brings the camera out of a rock behind him. It keeps the last one while it helps. */
    private float findEvade(CollisionWorld world, float yaw, float pitch, float small) {
        from.set(focus).addLocal(lift.x * HEIGHT * small, lift.y * HEIGHT * small, lift.z * HEIGHT * small);
        if (isFree(world, yaw, pitch, small)) {
            evade = 0;
        } else if (evade == 0 || !isFree(world, yaw + evade, pitch, small)) {
            evade = 0;
            for (float turn = .3f; turn < 1.6f && evade == 0; turn += .3f) {
                evade = isFree(world, yaw + turn, pitch, small) ? turn : isFree(world, yaw - turn, pitch, small) ? -turn : 0;
            }
        }
        return evade;
    }

    private float smoothShare() {
        return sightShare * sightShare * (3 - 2 * sightShare);
    }

    private float shownPitch() {
        return pitch + (sightPitch - pitch) * smoothShare();
    }

    /**
     * How far back the camera can go. Looks along three columns and takes the middle result: a wall blocks at least two
     * of them, while a post blocks only one and is not worth coming closer for.
     */
    private float room(CollisionWorld world, float cp, float distance) {
        float left = reach(world, 1, 0, cp, distance);
        float right = reach(world, -1, 0, cp, distance);
        float middle = Math.min(reach(world, 0, 0, cp, distance), Math.min(
                reach(world, 0, 1, cp, distance), reach(world, 0, -1, cp, distance)));
        return Math.max(Math.min(left, right), Math.min(Math.max(left, right), middle));
    }

    /** How far back the camera can go from a point beside the focus. */
    private float reach(CollisionWorld world, int side, int up, float cp, float distance) {
        float across = side * CLEARANCE * tiny / Math.max(cp, .2f);
        at.set(from).addLocal(back.z * across, up * CLEARANCE * tiny, -back.x * across);
        return world.view(at, back, distance + CLEARANCE * tiny, hit) ? hit.distance - CLEARANCE * tiny : distance;
    }

    /** 1, or less while everything has to be seen from close by because he is tiny. */
    public float getScale() {
        return tiny;
    }

    /** Where the camera looks; 0 is +Z. */
    public float getYaw() {
        float turn = FastMath.normalize(sightYaw - yaw, -FastMath.PI, FastMath.PI) * smoothShare();
        return FastMath.normalize(yaw + turn, -FastMath.PI, FastMath.PI);
    }
}
