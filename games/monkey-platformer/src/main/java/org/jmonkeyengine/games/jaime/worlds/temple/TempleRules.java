package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/** Sunken Temple: gongs turn the water, so that it stands on walls and hangs from ceilings. */
public final class TempleRules extends WorldRules {

    private final boolean test;
    private final List<Pool> pools = new ArrayList<>();
    private final List<WaterShape> shapes = new ArrayList<>();
    private River river;
    private HangingWaterFilter filter;
    private boolean launched;                                  // by a script

    /** @param test true for the grey test level */
    public TempleRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    /** A high sun, which reaches the bottom of the cenote. */
    @Override
    public void light(DaylightState daylight) {
        ColorRGBA sun = new ColorRGBA(5.6f, 4.9f, 3.9f, 1);
        ColorRGBA zenith = new ColorRGBA(.10f, .30f, .62f, 1);
        ColorRGBA horizon = new ColorRGBA(.52f, .74f, .80f, 1);
        Vector3f direction = new Vector3f(-.38f, -.86f, .34f);
        daylight.setSun(direction, sun);
        daylight.setSkyColors(zenith, horizon, new ColorRGBA(.10f, .20f, .16f, 1));
        filter = new HangingWaterFilter(shapes, direction, sun, zenith, horizon, daylight.getQuality() != DaylightState.Quality.LOW);
        daylight.addFilter(filter);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (filter != null) {
            filter.setCamera(session.getCamera());
        }
    }

    @Override
    public String music() {
        return "Sounds/SunkenTemple.ogg";
    }

    boolean isTest() {
        return test;
    }

    /** All water that is drawn. */
    List<WaterShape> getShapes() {
        return shapes;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        return switch (marker.kind()) {
            case "pool" -> {
                Pool pool = new Pool(session, marker);
                pools.add(pool);
                yield pool;
            }
            case "gong" -> new Gong(session, marker);
            case "key" -> new Key(session, marker);
            case "gate" -> new Gate(session, marker);
            case "jelly" -> new Jelly(session, marker);
            case "drop" -> new Drop(session, marker);
            case "spout" -> Column.standing(session, marker);
            case "river" -> {
                river = new River(session, marker);
                yield river;
            }
            case "pearl" -> new Pearl(session, marker, river);  // the river comes first in the level
            case "school" -> new School(session, marker);
            case "feeder" -> new Feeder(session, marker);
            case "spray" -> new Cascade(session, marker);
            case "archerfish" -> new Archerfish(session, marker);
            default -> null;
        };
    }

    @Override
    public void step(Session session, float dt) {
        for (Pool pool : pools) {
            pool.run(session, dt);
        }
    }

    Pool getPool(String name) {
        for (Pool pool : pools) {
            if (pool.getName().equals(name)) {
                return pool;
            }
        }
        throw new IllegalStateException("No pool named " + name);
    }

    /** The settled water at a point, or null. */
    Pool findPool(Vector3f p) {
        for (Pool pool : pools) {
            if (!pool.isRushing() && pool.contains(p)) {
                return pool;
            }
        }
        return null;
    }

    @Override
    public float patience(String word) {
        return word.equals("pearls") ? 40 : super.patience(word);
    }

    /**
     * "strokeuntil 8" swims up a wall to a height, and "strokedown" down until he stands. "strokeover x z" swims below a
     * ceiling or in a pond to a place, "hanging" waits until the water has taken him to the ceiling, and "leap x z" jumps
     * out of the water towards a place. "well x z y" rides a standing column up, "balloon x z" goes from drop to drop, and
     * "pearls" rides the river. "dodge x z" flees from the aim of a fish, "column" rides what it spits to the top.
     */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        PlayerBody player = session.getPlayer();
        switch (words[0]) {
            case "strokeuntil" -> {
                in.moveY = 1;
                return player.getPosition().y >= Float.parseFloat(words[1]);
            }
            case "strokedown" -> {
                in.moveY = -1;
                return player.isGrounded();
            }
            case "hanging" -> {                                // waits until the water has carried him to the ceiling
                return player.getWater() != null && player.getWaterOut().y < 0 && !player.getWater().isRushing();
            }
            case "strokeover" -> {
                return Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
            }
            case "dip" -> {                                    // jumps towards a place until he is in the water
                in.jump = player.isGrounded();
                in.jumpHeld = true;
                Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                return player.getWater() != null;
            }
            case "leap" -> {                                   // out of the water, and on until he stands
                in.jumpHeld = true;
                in.jump = player.getWater() != null;
                if (player.getWater() != null && Math.abs(player.getWaterOut().y) < .5f) {
                    in.moveY = 1;
                } else {
                    Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                }
                return player.isGrounded();
            }
            case "column" -> {                                 // waits next to a mark, steps in, and rides to the top
                if (player.getWater() instanceof Column c) {
                    in.moveY = 0;
                    return c.getDepth(player.getPosition().add(0, PlayerBody.MIDDLE, 0)) < .7f;
                }
                for (Entity e : session.getEntities()) {
                    if (e instanceof Column c) {
                        Vector3f at = c.getNode().getLocalTranslation();
                        if (c.contains(at.add(0, 1, 0)) && at.distance(player.getPosition()) < 12) {
                            Script.steer(session, in, at.x, at.z, 1);
                        }
                    }
                }
                return false;
            }
            case "dodge" -> {                                  // dodge x z: goes there as soon as a fish aims
                boolean aimed = session.getEntities().stream().anyMatch(e -> e instanceof Archerfish a && a.isAiming());
                boolean up = session.getEntities().stream().anyMatch(e -> e instanceof Column
                        && e.getNode().getLocalTranslation().distance(player.getPosition()) < 12);
                return aimed && Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1) || up;
            }
            case "dive" -> {                                   // dive x z: down to the bed there, and stays for a moment
                in.crouchHeld = true;
                Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                return player.getMoveTime() > 6;
            }
            case "swoop" -> {                                  // like "swing", but jumps off only if it takes him there
                if (player.getMove() != Move.HOOKED) {
                    player.wear(Ability.TAIL_HOOK);
                    in.ability = player.findHook() != null;
                    Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                    return false;
                }
                float dx = Float.parseFloat(words[1]) - player.getPosition().x;
                float dz = Float.parseFloat(words[2]) - player.getPosition().z;
                Vector3f v = player.getVelocity();
                float straight = (v.x * dx + v.z * dz) / (player.horizontalSpeed() * FastMath.sqrt(dx * dx + dz * dz) + .01f);
                in.jump = player.getMoveTime() > .3f && v.y > 2 && straight > .93f && player.horizontalSpeed() > 5;
                Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                return in.jump;
            }
            case "plunge" -> {                                 // lets go of the ceiling
                in.jump = player.getWater() != null;
                return player.isGrounded();
            }
            case "well" -> {                                   // steps into the standing column at x z, and rides it to height y
                in.moveY = 0;
                if (player.getWater() == null) {
                    Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                }
                return player.getWater() != null && player.getPosition().y > Float.parseFloat(words[3]);
            }
            case "pearls" -> {                                 // rides the river to its end, from pearl to pearl
                in.moveX = river.steerToPearl(player.getPosition().add(0, PlayerBody.MIDDLE, 0));
                return player.isGrounded() && river.getFound() > 0;
            }
            case "balloon" -> {                                // balloon x z: holds his breath and floats into the next drop
                if (player.getWater() != null) {
                    in.jump = player.getMoveTime() > 1;
                    boolean arrived = launched;
                    launched = false;
                    return arrived;
                }
                in.jump = player.isGrounded();
                in.jumpHeld = true;
                in.ability = !player.isGrounded() && player.getVelocity().y < 4 && player.getMove() != Move.BALLOON;
                in.abilityHeld = true;
                launched |= player.getMove() == Move.BALLOON;
                Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
                return launched && player.isGrounded();
            }
            default -> {
                return super.follow(session, words, in);
            }
        }
    }
}
