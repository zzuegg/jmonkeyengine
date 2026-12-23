package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/**
 * Bees that take small Jaime for one of theirs and fly after him; when he is big they wait. They get a color from the
 * flowers that they pass, mix it with the one they have, and leave it on white flowers.
 * Extra: group, the lantern that appears when all white flowers have the color of their pots.
 */
final class BeeSwarm extends Entity {

    private static final int COUNT = 22;
    private static final float SIZE = .62f;
    private static final float SIGHT = 11;
    private static final float SPEED = 2.1f;                   // a little slower than he runs
    private static final float AHEAD = .7f;                    // they fly where he looks, so that they do not hide him
    private static final float TOUCH = .95f;
    private static final float LEFT = 1.7f;                    // farther away, they have left a flower

    private static final float LOST = 16;                      // this far from home, or this deep, they turn back alone
    private static final float DEEP = 3;

    private final CanopyRules rules;
    private final String group;
    private final Vector3f at;
    private final Vector3f before;
    private final Vector3f home;
    private final Spatial[] bees = new Spatial[COUNT];
    private final Vector3f[] places = new Vector3f[COUNT];
    private Material fur;
    private final ColorRGBA look = new ColorRGBA(.95f, .50f, .02f, 1);
    private Paint.Hue hue;
    private Paint last;                                        // the flower where they are now
    private boolean done;
    private boolean following;
    private float time;
    private float dust;
    private float hum;

    BeeSwarm(Session session, CanopyRules rules, Level.Marker m) {
        this.rules = rules;
        at = m.position().clone();
        before = at.clone();
        home = at.clone();
        group = m.text("group", "garden");
        session.getQuests().add(group, false);
        Node pattern = new LevelLoader(session.getAssets()).loadModel("Models/Canopy/Bee.gltf");
        pattern.setShadowMode(ShadowMode.Off);
        fur = Blossom.own(pattern, "Canopy/Bee");
        for (int i = 0; i < COUNT; i++) {
            bees[i] = pattern.clone(false);
            places[i] = at.clone();
            node.attachChild(bees[i]);
        }
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }

    Paint.Hue getHue() {
        return hue;
    }

    @Override
    public void step(Session session, float dt) {
        before.set(at);
        PlayerBody player = session.getPlayer();
        Vector3f way = player.getPosition().add(AHEAD * FastMath.sin(player.getFacing()), .6f, AHEAD * FastMath.cos(player.getFacing())).subtractLocal(at);
        float distance = way.length();
        boolean follows = player.isTiny() && distance < SIGHT && session.isPlaying();
        if (follows && !following) {
            session.getSounds().pitch(Sounds.Id.SPIN, at, 1.9f);
        }
        following = follows;
        if (follows && distance > .01f) {
            at.addLocal(way.multLocal(Math.min(SPEED * dt, distance) / distance));
        }
        if (!follows && (at.y < home.y - DEEP || at.distanceSquared(home) > LOST * LOST)) {
            at.set(home);                                      // nobody would find them there; the bees themselves need a moment
        }
        hum -= dt;
        if (following && hum < 0) {
            hum = .5f;
            session.getSounds().play(Sounds.Id.VINE, at, .10f, .2f);
        }
        Paint here = null;
        for (Paint p : rules.getPaints()) {
            if (touches(p.getMiddle())) {
                here = p;
            }
        }
        if (here != null && here != last) {
            hue = hue == null ? here.getHue() : hue.with(here.getHue());
            session.getSounds().pitch(Sounds.Id.MANGO, at, 1.6f);
            session.getEffects().sparks(at, 24, 2, hue.color);
        }
        if (here != null || last != null && !touches(last.getMiddle(), LEFT)) {
            last = here;                                       // hovering at the edge of a flower is one visit
        }
        if (hue == null) {
            return;
        }
        List<Blossom> blossoms = rules.getBlossoms();
        for (Blossom b : blossoms) {
            if (touches(b.getMiddle())) {
                b.paint(session, hue);
            }
        }
        if (!done && blossoms.stream().allMatch(Blossom::isRight)) {
            done = true;
            session.getQuests().advance(group, 0);
            for (Blossom b : blossoms) {
                CanopyRules.celebrate(session, b.getMiddle());
            }
        }
    }

    private boolean touches(Vector3f p) {
        return touches(p, TOUCH);
    }

    private boolean touches(Vector3f p, float reach) {
        return FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < reach * reach && Math.abs(p.y - at.y) < 1.4f;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (session.getPlayer().getPosition().distanceSquared(at) > 60 * 60) {
            return;
        }
        time += tpf;
        Vector3f middle = new Vector3f().interpolateLocal(before, at, alpha);
        for (int i = 0; i < COUNT; i++) {
            // every bee has its own loop around the middle of the swarm, and is a little late when the swarm moves
            float k = i * 2.39996f;
            float speed = 1.3f + .5f * FastMath.sin(k * 3);
            float r = .22f + .34f * ((i * .618f) % 1);
            Vector3f wanted = middle.add(FastMath.sin(time * speed + k) * r, .26f * FastMath.sin(time * speed * 1.7f + k * 2),
                    FastMath.cos(time * speed * (i % 2 == 0 ? 1 : -1) + k) * r);
            Vector3f p = places[i];
            Vector3f move = wanted.subtract(p).multLocal(1 - (float) Math.exp(-(4 + i % 5) * tpf));
            p.addLocal(move);
            bees[i].setLocalTranslation(p);
            // whoever flies into the camera gets out of the way
            float close = p.distance(session.getCamera().getLocation());
            bees[i].setLocalScale(SIZE * FastMath.clamp((close - .35f) / .5f, .001f, 1));
            if (move.lengthSquared() > 1e-9f) {
                Quaternion turn = new Quaternion().fromAngleAxis(FastMath.atan2(move.x, move.z), Vector3f.UNIT_Y);
                bees[i].setLocalRotation(new Quaternion().slerp(bees[i].getLocalRotation(), turn, Math.min(1, 12 * tpf)));
            }
        }
        if (hue != null) {
            look.interpolateLocal(hue.color, 1 - (float) Math.exp(-4 * tpf));
            if (fur != null) {
                fur.setColor("BaseColor", look);
            }
            dust -= tpf;
            if (dust < 0) {
                dust = .09f;
                session.getEffects().sparks(places[(int) (time * 60) % COUNT], 1, .25f, hue.color);
            }
        }
    }
}
