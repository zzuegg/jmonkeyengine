package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.world.Level;

/** One of the villagers' band. Everyone has one note, and hops while playing it. */
final class Musician extends Entity {

    private static final int[] NOTES = {0, 4, 7, 9};
    private static final float HOP = .32f;
    private static final ColorRGBA[] COLORS = {new ColorRGBA(1, .35f, .25f, 1), new ColorRGBA(1, .8f, .25f, 1), new ColorRGBA(.3f, 1, .8f, 1),
        new ColorRGBA(.5f, .6f, 1, 1)};

    private final Vector3f at;
    private final int place;
    private final Puppet puppet;
    private float hop = -1;
    private float cheer;

    Musician(Session session, Level.Marker marker) {
        at = marker.position().clone();
        place = (int) marker.number("place", 0);
        puppet = Villager.create(session, marker.text("who", "Skipper"), at);
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(at);
        node.setLocalRotation(new Quaternion().fromAngleAxis(marker.yaw(), Vector3f.UNIT_Y));
    }

    Vector3f getPosition() {
        return at;
    }

    int getPlace() {
        return place;
    }

    void play(Session session) {
        session.getSounds().pitch(Sounds.Id.CHIME, at, .7f * (float) Math.pow(2, NOTES[place % NOTES.length] / 12.0));
        hop(session);
    }

    /** Plays without a sound, for when the music has it already. */
    void hop(Session session) {
        hop = 0;
        session.getEffects().sparks(at.add(0, 1.6f, 0), 10, 2.5f, COLORS[place % COLORS.length]);
        cheer = HOP;
        puppet.replay("Cheer", .05f);
    }

    void cheer(float seconds) {
        cheer = seconds;
        puppet.replay("Cheer", .2f);
    }

    /** Everyone laughs about a wrong note, and nobody is angry. */
    void laugh() {
        cheer = .9f;
        puppet.replay("Wave", .1f);
    }

    @Override
    public void step(Session session, float dt) {
        cheer -= dt;
        hop = hop < 0 || hop > HOP ? -1 : hop + dt;
        if (cheer <= 0) {
            puppet.play("Idle", .2f);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = hop < 0 ? 0 : Math.min(1, hop / HOP);
        node.setLocalTranslation(at.x, at.y + 1.4f * t * (1 - t), at.z);
        node.setLocalScale(1, 1 + .1f * FastMath.sin(t * FastMath.PI), 1);
    }
}
