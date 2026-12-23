package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Cylinder;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Bursts on one beat of every bar and throws Jaime up. The geysers of one "group" play a melody: once each bursts
 * on the beat of its "order", they carry him from one to the next, and a lantern of the same group appears.
 *
 * <p>Marker "geyser": "group", "order" from 1, "beat" from 1 (where it starts), "up" (speed of the throw).
 */
final class Geyser extends Entity implements Beating {

    private static final float HEIGHT = 4;
    private static final int[] SCALE = {0, 3, 7, 12};

    private final Vector3f at;
    private final String group;
    private final int order;
    private final float up;
    private final Geometry column;
    private int beat;
    private boolean bursting;
    private boolean thrown;
    private float shown;

    Geyser(Session session, Level.Marker marker) {
        at = marker.position().clone();
        group = marker.text("group", "geysers");
        order = (int) marker.number("order", 1);
        beat = (int) marker.number("beat", order);
        up = marker.number("up", 16);
        session.getQuests().add(group, false);
        column = new Geometry("Column", new Cylinder(2, 16, .7f, HEIGHT));
        column.rotate(FastMath.HALF_PI, 0, 0);
        column.setLocalTranslation(0, HEIGHT / 2, 0);
        Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", new ColorRGBA(.9f, .95f, 1, 1));
        column.setMaterial(m);
        column.setShadowMode(ShadowMode.Off);
        node.attachChild(column);
        node.setLocalTranslation(at);
    }

    String getGroup() {
        return group;
    }

    int getOrder() {
        return order;
    }

    /** On which beat of the bar it bursts, from 1. */
    int getBeat() {
        return beat;
    }

    boolean isInTune() {
        return beat == order;
    }

    void shift() {
        beat = beat % Heart.BAR + 1;
    }

    /** The pitch of its note. */
    float getPitch() {
        return .75f * (float) Math.pow(2, SCALE[(order - 1) % SCALE.length] / 12.0);
    }

    @Override
    public void beat(Session session, Heart heart) {
        boolean now = heart.getBeat() % Heart.BAR + 1 == beat && heart.getPhase() < .45f;
        if (now && !bursting) {
            thrown = false;
            if (session.getPlayer().getPosition().distanceSquared(at) < 1600) {
                session.getSounds().pitch(Sounds.Id.CHIME, at, getPitch());
                session.getSounds().play(Sounds.Id.SPLASH, at, .4f, .03f);
            }
        }
        bursting = now;
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - at.x;
        float dz = p.z - at.z;
        if (!bursting || thrown || !session.isPlaying() || dx * dx + dz * dz > 1.3f * 1.3f || p.y < at.y - .4f || p.y > at.y + HEIGHT
                || player.getMove() == Move.WINGS) {
            return;
        }
        thrown = true;
        player.bounce(true);
        Vector3f v = player.getVelocity();
        float calm = Math.min(1, 3 / Math.max(.01f, player.horizontalSpeed()));
        v.set(v.x * calm, up, v.z * calm);                     // so that he can decide where to go
        session.getEffects().dust(p, 10, 2, new ColorRGBA(.95f, .97f, 1, .8f));
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shown += ((bursting ? 1 : 0) - shown) * (1 - (float) Math.exp((bursting ? -30 : -9) * tpf));
        column.setLocalScale(.4f + .6f * shown, .4f + .6f * shown, Math.max(.02f, shown));
        column.setLocalTranslation(0, HEIGHT / 2 * shown, 0);
    }
}
