package org.jmonkeyengine.games.jaime;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jmonkeyengine.games.jaime.entity.Lantern;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Vine;

/**
 * Finds out where Jaime can get to in a level. It moves the real {@link PlayerBody} from place to place: it walks in
 * all directions, and where walking ends at a wall or an edge it tries every kind of jump, wall kicks, vines and rides
 * on moving platforms. What it reaches can be reached in the game. What it misses may still be possible for a person.
 */
final class Explorer {

    private static final float DT = Session.STEP;
    private static final int DIRECTIONS = 16;
    private static final float CELL = 1.25f;
    private static final float SEA_CELL = 4;
    private static final float BORDER = 74;
    private static final int LONGEST_FLIGHT = 240;

    /** Something to pick up. */
    static final class Goal {
        final Level.Marker marker;
        final boolean lantern;
        boolean reached;
        Vector3f from;                                         // where he was when he got it

        Goal(Level.Marker marker) {
            this.marker = marker;
            lantern = marker.kind().equals("lantern");
        }

        /** The same rules as in the entities, only a little stricter for flowers and chimes. */
        boolean touches(Vector3f body) {
            float dx = body.x - marker.position().x;
            float dy = body.y + .6f - marker.position().y;
            float dz = body.z - marker.position().z;
            return lantern ? dx * dx + dz * dz < 1 && Math.abs(dy) < 1.15f : dx * dx + dy * dy + dz * dz < 1;
        }

        @Override
        public String toString() {
            return marker.text("id", marker.kind()) + " at " + marker.position() + (from == null ? "" : " from " + from);
        }
    }

    /** How to leave a place. */
    private enum Way { WALK, JUMP, DOUBLE, LONG, FLIP, KICK }

    private record Cell(int x, int y, int z, boolean sea) {
    }

    /** A place he stood or swam at. */
    static final class Place {
        final Vector3f at;
        final boolean sea;
        final List<Place> next = new ArrayList<>();
        boolean edge;
        boolean deadly;                                        // he can fall from here, and starts again elsewhere

        Place(Vector3f at, boolean sea) {
            this.at = at;
            this.sea = sea;
        }

        @Override
        public String toString() {
            return at.toString();
        }
    }

    private final Level level;
    private final PlayerBody body;
    private final InputFrame in = new InputFrame();
    private final CollisionWorld.Hit hit = new CollisionWorld.Hit();
    private final Map<Cell, Place> places = new HashMap<>();
    private final Deque<Place> toWalk = new ArrayDeque<>();
    private final Set<Place> toJump = new LinkedHashSet<>();
    private final List<Vector3f> holes = new ArrayList<>();
    private final Set<Place> trapsTried = new HashSet<>();
    private final List<Goal> goals = new ArrayList<>();
    private final Set<Vine> vinesTried = new HashSet<>();
    private final Set<Level.MovingPlatform> platformsTried = new HashSet<>();
    private Place start;
    private Place from;
    private boolean dead;
    private long steps;

    Explorer(Level level) {
        this.level = level;
        body = new PlayerBody(level.getWorld(), level.getVines(), (event, strength) -> { });
        body.setSeaLevel(level.getSeaLevel());
        for (Level.Marker m : level.getMarkers()) {
            if (List.of("mango", "lantern", "chime", "glowflower").contains(m.kind())) {
                goals.add(new Goal(m));
            }
        }
    }

    /**
     * Explores until everything is found and no place without a way back is left, or there is nothing new to try.
     * Jumps take long to try, so they start from the places that are closest to something that is still missing.
     *
     * @param limit gives up after this many steps
     */
    void run(long limit) {
        put(level.getSpawn());
        settle();
        start = visit();
        walkEverywhere();
        while (steps < limit) {
            Place next = nearestToMissing();
            if (next == null) {
                next = firstTrap();
            }
            if (next == null) {
                return;
            }
            toJump.remove(next);
            jumpFrom(next);
            walkEverywhere();
        }
    }

    private void walkEverywhere() {
        while (!toWalk.isEmpty()) {
            from = toWalk.poll();
            for (int i = 0; i < DIRECTIONS; i += 2) {
                go(Way.WALK, i);
            }
            if (from.edge) {
                toJump.add(from);
            }
        }
    }

    private void jumpFrom(Place place) {
        from = place;
        for (int i = 0; i < DIRECTIONS; i++) {
            for (Way way : Way.values()) {
                if (way != Way.WALK && (way == Way.JUMP || !from.sea)) {
                    go(way, i);
                }
            }
        }
        boardPlatforms();
    }

    private Place nearestToMissing() {
        Place best = null;
        float bestDistance = Float.POSITIVE_INFINITY;
        for (Goal goal : goals) {
            if (goal.reached) {
                continue;
            }
            for (Place p : toJump) {
                float d = p.at.distanceSquared(goal.marker.position());
                if (d < bestDistance) {
                    bestDistance = d;
                    best = p;
                }
            }
        }
        return best;
    }

    private Place firstTrap() {
        for (Place p : findTraps()) {
            if (trapsTried.add(p)) {
                return p;
            }
        }
        return null;
    }

    private void go(Way way, int direction) {
        put(from.at);
        settle();
        visit();                                               // he may have slid off to somewhere else
        if (dead || !from.sea && !body.isGrounded()) {
            return;
        }
        float yaw = direction * FastMath.TWO_PI / DIRECTIONS;
        if (way == Way.FLIP) {
            body.place(body.getPosition().clone(), yaw + FastMath.PI);   // a backflip goes backwards
            settle();
        }
        in.clear();
        in.moveY = 1;
        switch (way) {
            case WALK -> {
                int length = from.sea ? 75 : 18;
                boolean left = false;
                for (int i = 0; i < length && !dead; i++) {
                    step(yaw);
                    if (!body.isGrounded() && body.getMove() != Move.SWIM) {
                        left = true;
                        break;
                    }
                    visit();
                }
                float gone = body.getPosition().distance(from.at);
                from.edge |= left || gone < length * DT * (from.sea ? 2.6f : 3.5f) || !from.sea && body.getMove() == Move.SWIM
                        || from.sea && body.isGrounded();
                if (left) {
                    fly(yaw, false);
                }
            }
            case JUMP, KICK -> {
                runUp(yaw, 8);
                press(yaw);
                fly(yaw, way == Way.KICK);
            }
            case DOUBLE -> {
                // hops away first, so that the second jump starts where he stood
                float back = yaw + FastMath.PI;
                runUp(back, 6);
                press(back);
                for (int i = 0; i < LONGEST_FLIGHT && !dead && !body.isGrounded(); i++) {
                    step(yaw);
                }
                if (body.isGrounded()) {
                    runUp(yaw, 2);
                    press(yaw);
                    fly(yaw, false);
                }
            }
            case LONG -> {
                runUp(yaw, 20);
                in.crouchHeld = true;
                step(yaw);
                press(yaw);
                in.crouchHeld = false;
                fly(yaw, false);
            }
            case FLIP -> {
                in.moveY = 0;
                in.crouchHeld = true;
                step(yaw);
                step(yaw);
                press(yaw);
                in.crouchHeld = false;
                in.moveY = 1;
                fly(yaw, false);
            }
        }
    }

    private void runUp(float yaw, int length) {
        for (int i = 0; i < length && !dead && (body.isGrounded() || body.getMove() == Move.SWIM); i++) {
            step(yaw);
        }
    }

    private void press(float yaw) {
        in.jump = true;
        in.jumpHeld = true;
        step(yaw);
        in.jump = false;
    }

    /** Steers until he lands. With wall kicks he jumps from wall to wall. */
    private void fly(float yaw, boolean kick) {
        for (int i = 0; i < LONGEST_FLIGHT && !dead; i++) {
            if (kick && body.getMove() == Move.WALL_SLIDE) {
                yaw = body.getFacing();                        // he looks away from the wall already
                press(yaw);
            } else {
                step(yaw);
            }
            if (body.getMove() == Move.CLIMB) {
                climb(body.getVine());
                return;
            }
            if (body.isGrounded() || body.getMove() == Move.SWIM) {
                arrive();
                return;
            }
        }
    }

    private void arrive() {
        for (Level.MovingPlatform p : level.getPlatforms()) {
            if (standsOn(p)) {
                ride(p);
                return;
            }
        }
        in.clear();
        for (int i = 0; i < 12 && !dead; i++) {
            step(0);
        }
        in.moveY = 1;
        visit();
    }

    private void climb(Vine vine) {
        if (!vinesTried.add(vine)) {
            return;
        }
        Vector3f grabbed = body.getPosition().clone();
        for (int i = 0; i < DIRECTIONS; i++) {
            put(grabbed);
            in.clear();
            for (int k = 0; k < 30 && body.getMove() != Move.CLIMB; k++) {
                step(0);
            }
            in.moveY = 1;
            float height = -1000;
            while (body.getMove() == Move.CLIMB && body.getPosition().y > height + .01f) {
                height = body.getPosition().y;
                for (int k = 0; k < 20 && body.getMove() == Move.CLIMB; k++) {
                    step(0);
                }
            }
            float yaw = i * FastMath.TWO_PI / DIRECTIONS;
            press(yaw);
            fly(yaw, false);
        }
    }

    private boolean standsOn(Level.MovingPlatform platform) {
        return body.isGrounded() && level.getWorld().ray(body.getPosition().add(0, .3f, 0), Vector3f.UNIT_Y.negate(), .8f, hit)
                && hit.mesh == platform.getCollision();
    }

    /** Waits on a platform for different times and then jumps off in all directions. */
    private void ride(Level.MovingPlatform platform) {
        if (!platformsTried.add(platform)) {
            return;
        }
        Vector3f stand = body.getPosition().subtract(platform.getPosition());
        for (int wait = 0; wait < 12; wait++) {
            for (Way way : new Way[] {Way.JUMP, Way.LONG}) {
                for (int i = 0; i < DIRECTIONS; i++) {
                    put(platform.getPosition().add(stand));
                    in.clear();
                    for (int k = 0; k < 20 + wait * 37 + i; k++) {
                        step(0);
                    }
                    if (!standsOn(platform)) {
                        continue;
                    }
                    float yaw = i * FastMath.TWO_PI / DIRECTIONS;
                    in.moveY = 1;
                    runUp(yaw, 6);
                    in.crouchHeld = way == Way.LONG;
                    press(yaw);
                    in.crouchHeld = false;
                    fly(yaw, false);
                }
            }
        }
    }

    private void boardPlatforms() {
        for (Level.MovingPlatform p : level.getPlatforms()) {
            for (int wait = 0; wait < 14 && !platformsTried.contains(p) && p.getPosition().distance(from.at) < 14; wait++) {
                put(from.at);
                in.clear();
                for (int k = 0; k < 10 + wait * 31; k++) {
                    step(0);
                }
                Vector3f to = p.getPosition().subtract(body.getPosition());
                float yaw = FastMath.atan2(to.x, to.z);
                in.moveY = 1;
                runUp(yaw, 8);
                press(yaw);
                for (int i = 0; i < LONGEST_FLIGHT && !dead && !body.isGrounded() && body.getMove() != Move.SWIM; i++) {
                    to = p.getPosition().subtract(body.getPosition());
                    in.moveY = to.x * to.x + to.z * to.z > .25f ? 1 : 0;
                    step(FastMath.atan2(to.x, to.z));
                }
                in.moveY = 1;
                if (standsOn(p)) {
                    ride(p);
                }
            }
        }
    }

    private void put(Vector3f at) {
        body.place(at, 0);
        dead = false;
    }

    private void settle() {
        in.clear();
        for (int i = 0; i < LONGEST_FLIGHT && !dead && !(body.isGrounded() || body.getMove() == Move.SWIM); i++) {
            step(0);
        }
    }

    private void step(float yaw) {
        steps++;
        level.step(DT);
        body.step(in, yaw, DT);
        in.jump = false;
        Vector3f p = body.getPosition();
        if (p.y < level.getKillHeight()) {
            holes.add(p.clone());
        }
        if (p.y < level.getKillHeight() || Math.abs(p.x) > BORDER || Math.abs(p.z) > BORDER) {
            dead = true;
            if (from != null) {
                from.deadly = true;
            }
            return;
        }
        for (Goal goal : goals) {
            if (!goal.reached && goal.touches(p) && !(goal.lantern && Lantern.isBehindWall(level.getWorld(), p, .6f, goal.marker.position()))) {
                goal.reached = true;
                goal.from = p.clone();
            }
        }
    }

    /** Remembers where he is, and that it can be reached from where he started. */
    private Place visit() {
        boolean sea = body.getMove() == Move.SWIM;
        if (dead || !sea && !body.isGrounded()) {
            return null;
        }
        for (Level.MovingPlatform p : level.getPlatforms()) {
            if (standsOn(p)) {
                return null;
            }
        }
        Vector3f p = body.getPosition();
        if (sea && Math.max(Math.abs(p.x), Math.abs(p.z)) > BORDER - 3) {
            return null;                                       // no room to turn around before the border
        }
        float size = sea ? SEA_CELL : CELL;
        Cell cell = new Cell(Math.round(p.x / size), sea ? 0 : Math.round(p.y), Math.round(p.z / size), sea);
        Place place = places.get(cell);
        if (place == null) {
            place = new Place(p.clone(), sea);
            places.put(cell, place);
            toWalk.add(place);
        }
        if (from != null && place != from) {
            from.next.add(place);
        }
        return place;
    }

    List<Goal> getGoals() {
        return goals;
    }

    /** Where he fell out of the world. */
    List<Vector3f> getHoles() {
        return holes;
    }

    /** Places without a way back to the start, where a player would be stuck. */
    List<Place> findTraps() {
        Map<Place, List<Place>> back = new HashMap<>();
        for (Place p : places.values()) {
            for (Place q : p.next) {
                back.computeIfAbsent(q, k -> new ArrayList<>()).add(p);
            }
        }
        Set<Place> home = new HashSet<>();
        Deque<Place> open = new ArrayDeque<>();
        open.add(start);
        while (!open.isEmpty()) {
            Place p = open.poll();
            if (home.add(p)) {
                open.addAll(back.getOrDefault(p, List.of()));
            }
        }
        List<Place> traps = new ArrayList<>();
        for (Place p : places.values()) {
            if (!home.contains(p) && !p.deadly) {
                traps.add(p);
            }
        }
        return traps;
    }
}
