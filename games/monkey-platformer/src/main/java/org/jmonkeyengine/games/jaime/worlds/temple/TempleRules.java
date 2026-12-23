package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.asset.AssetManager;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/** Sunken Temple: gongs turn the water, so that it stands on walls and hangs from ceilings. */
public final class TempleRules extends WorldRules {

    private final boolean test;
    private final List<Pool> pools = new ArrayList<>();

    /** @param test true for the grey test level */
    public TempleRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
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

    /**
     * "strokeuntil 8" swims up a wall to a height, and "strokedown" down until he stands. "strokeover x z" swims below a
     * ceiling or in a pond to a place, "hanging" waits until the water has taken him to the ceiling, and "leap x z" jumps
     * out of the water towards a place. "dodge x z" flees from the aim of a fish, "column" rides what it spits to the top.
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
                return player.getWater() != null && player.getWater().getOut().y < 0 && !player.getWater().isRushing();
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
                if (player.getWater() != null && Math.abs(player.getWater().getOut().y) < .5f) {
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
                        if (c.contains(at.add(0, 1, 0))) {
                            Script.steer(session, in, at.x, at.z, 1);
                        }
                    }
                }
                return false;
            }
            case "dodge" -> {                                  // dodge x z: goes there as soon as a fish aims
                boolean aimed = session.getEntities().stream().anyMatch(e -> e instanceof Archerfish a && a.isAiming());
                boolean up = session.getEntities().stream().anyMatch(e -> e instanceof Column);
                return aimed && Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1) || up;
            }
            default -> {
                return super.follow(session, words, in);
            }
        }
    }
}
