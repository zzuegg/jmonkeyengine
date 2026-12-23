package org.jmonkeyengine.games.jaime.world;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;

/**
 * A level as the game sees it: the loaded scene, what is solid in it, and the markers that say where things
 * are. Markers are nodes with the user data "kind"; DESIGN.md and the level's source list what each needs.
 */
public final class Level {

    /** A place in the scene where the game puts something. */
    public record Marker(String kind, Vector3f position, Quaternion rotation, Spatial node) {
        public float number(String key, float fallback) {
            return Level.number(node, key, fallback);
        }

        public String text(String key, String fallback) {
            Object value = node.getUserData(key);
            return value == null ? fallback : value.toString();
        }

        /** The direction the marker faces, as an angle around the vertical axis; 0 is +Z. */
        public float yaw() {
            Vector3f f = rotation.mult(Vector3f.UNIT_Z);
            return FastMath.atan2(f.x, f.z);
        }
    }

    private final Node scene;
    private final CollisionWorld world = new CollisionWorld();
    private final CollisionMesh fixed;
    private final BoundingBox land;
    private final List<Marker> markers = new ArrayList<>();
    private final List<Vine> vines = new ArrayList<>();
    private final List<Hook> hooks = new ArrayList<>();
    private final List<Water> waters = new ArrayList<>();
    private final List<MovingPlatform> platforms = new ArrayList<>();
    private float seaLevel = Float.NEGATIVE_INFINITY;
    private float killHeight = -40;
    private Vector3f spawn = new Vector3f(0, 2, 0);
    private float spawnYaw;

    public Level(Node scene) {
        this.scene = scene;
        scene.updateGeometricState();
        List<Spatial> moving = new ArrayList<>();
        scene.depthFirstTraversal(s -> {
            Object kind = s.getUserData("kind");
            if (kind == null) {
                return;
            }
            Marker m = new Marker(kind.toString(), s.getWorldTranslation().clone(), s.getWorldRotation().clone(), s);
            markers.add(m);
            switch (m.kind()) {
                case "vine" -> vines.add(new Vine(m.position(), m.number("length", 5)));
                case "hook" -> hooks.add(new Hook(m.position(), m.number("radius", 9)));
                case "platform" -> moving.add(s);
                case "sea" -> seaLevel = m.number("height", m.position().y);
                case "killzone" -> killHeight = m.number("height", m.position().y);
                case "spawn" -> {
                    spawn = m.position();
                    spawnYaw = m.yaw();
                }
                default -> {
                }
            }
        });
        for (Spatial s : moving) {
            platforms.add(new MovingPlatform(s));
            s.setUserData("collide", false);                   // it is not part of the fixed scenery
        }
        fixed = CollisionMesh.of(scene, Matrix4f.IDENTITY);
        land = fixed.getBounds();
        world.add(fixed);
        for (MovingPlatform p : platforms) {
            world.add(p.getCollision());
        }
    }

    public void step(float dt) {
        for (MovingPlatform p : platforms) {
            p.step(dt);
        }
        for (Vine v : vines) {
            v.step(dt);
        }
    }

    public Node getScene() {
        return scene;
    }

    /**
     * How far a place is beyond the scenery and some space around it, as a way back on the ground. It is zero for a
     * place that is not too far away.
     */
    public Vector3f wayBack(Vector3f place, float space) {
        float x = place.x - land.getCenter().x;
        float z = place.z - land.getCenter().z;
        float wide = land.getXExtent() + space;
        float deep = land.getZExtent() + space;
        return new Vector3f(FastMath.clamp(x, -wide, wide) - x, 0, FastMath.clamp(z, -deep, deep) - z);
    }

    /** True for the scenery that never moves, and false for platforms, things of a world's rules, and null. */
    public boolean isFixed(CollisionMesh mesh) {
        return mesh == fixed;
    }

    public CollisionWorld getWorld() {
        return world;
    }

    public List<Marker> getMarkers() {
        return markers;
    }

    /** Everything the Tail Hook can hold. World rules may add to it. */
    public List<Hook> getHooks() {
        return hooks;
    }

    /** Water apart from the sea. World rules may add to it. */
    public List<Water> getWaters() {
        return waters;
    }

    public List<Vine> getVines() {
        return vines;
    }

    public List<MovingPlatform> getPlatforms() {
        return platforms;
    }

    public float getSeaLevel() {
        return seaLevel;
    }

    public float getKillHeight() {
        return killHeight;
    }

    public Vector3f getSpawn() {
        return spawn;
    }

    public float getSpawnYaw() {
        return spawnYaw;
    }

    /** Reads user data that may have been written by hand, by a script or by a glTF exporter. */
    static float number(Spatial node, String key, float fallback) {
        Object value = node.getUserData(key);
        if (value instanceof Number n) {
            return n.floatValue();
        }
        return value == null ? fallback : Float.parseFloat(value.toString());
    }

    static boolean flag(Spatial node, String key, boolean fallback) {
        Object value = node.getUserData(key);
        if (value instanceof Number n) {
            return n.floatValue() != 0;
        }
        return value == null ? fallback : Boolean.parseBoolean(value.toString());
    }

    /** Something that carries whoever stands on it back and forth. */
    public static final class MovingPlatform {
        private final Spatial node;
        private final CollisionMesh collision;
        private final Vector3f start;
        private final Vector3f way;
        private final float period;
        private float time;
        private final Vector3f previous = new Vector3f();
        private final Vector3f now = new Vector3f();
        private final Vector3f parentOffset;

        MovingPlatform(Spatial node) {
            this.node = node;
            start = node.getWorldTranslation().clone();
            parentOffset = start.subtract(node.getLocalTranslation());
            way = new Vector3f(number(node, "x", 0), number(node, "y", 0), number(node, "z", 0));
            period = Math.max(.5f, number(node, "period", 6));
            time = period * number(node, "phase", 0);
            // the triangles keep the rotation and scale of the scene; only the place changes
            Matrix4f toMesh = new Matrix4f();
            toMesh.setTranslation(start.negate());
            collision = CollisionMesh.of(node, toMesh);
            step(0);
            previous.set(now);
        }

        void step(float dt) {
            time += dt;
            previous.set(now);
            now.set(way).multLocal(.5f - .5f * FastMath.cos(FastMath.TWO_PI * time / period)).addLocal(start);
            collision.moveTo(now, Quaternion.IDENTITY, dt);
        }

        /** Shows the platform between the last two steps. */
        public void show(float alpha) {
            Vector3f p = new Vector3f().interpolateLocal(previous, now, alpha);
            node.setLocalTranslation(p.subtractLocal(parentOffset));
        }

        public CollisionMesh getCollision() {
            return collision;
        }

        public Vector3f getPosition() {
            return now;
        }
    }
}
