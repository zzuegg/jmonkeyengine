package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Keeps a friend asleep who only wakes when the ground shakes: three ground pounds close to him. The tree above
 * shows the idea without words, as three fruits thump down beside him again and again, each too light to wake him.
 */
final class HeavySleeper extends Entity {

    static final int POUNDS = 3;
    private static final float REACH = 4.5f;
    private static final float HIGH = 3.2f;
    private static final float GRAVITY = 12;
    /** From one round of falling fruits to the next, and from one fruit to the next. */
    private static final float ROUND = 6;
    private static final float BEAT = .75f;
    private static final ColorRGBA DUST = new ColorRGBA(.95f, .85f, .65f, .7f);
    private static final ColorRGBA STARS = new ColorRGBA(1, .85f, .4f, 1);

    private final Vector3f at;
    private final Vector3f under;
    private final String group;
    private final Spatial[] fruits = new Spatial[POUNDS];
    private float time;
    private boolean pounding;

    HeavySleeper(Session session, Level.Marker marker) {
        at = marker.position().clone();
        group = marker.text("group", "sleeper");
        under = new Vector3f(marker.number("x", 1), 0, marker.number("z", 0));
        for (int i = 0; i < POUNDS; i++) {
            session.getQuests().add(group, false);
            fruits[i] = session.getAssets().loadModel("Models/Mango/Mango.gltf");
            fruits[i].setShadowMode(ShadowMode.Cast);
            node.attachChild(fruits[i]);
        }
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        float before = time;
        time += dt;
        for (int i = 0; i < POUNDS; i++) {
            float lands = i * BEAT + FastMath.sqrt(2 * HIGH / GRAVITY);
            if (before % ROUND < lands && time % ROUND >= lands) {
                Vector3f place = at.add(place(i));
                session.getSounds().play(Sounds.Id.LAND, place, .8f, .05f);
                session.getEffects().ring(place, .8f, DUST);
                session.getEffects().dust(place, 5, .7f, DUST);
            }
        }
        boolean now = session.getPlayer().getMove() == Move.POUND_LAND;
        if (now && !pounding && session.getPlayer().getPosition().distance(at) < REACH) {
            shake(session);
        }
        pounding = now;
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (from.distance(at) < radius) {
            shake(session);
        }
    }

    private void shake(Session session) {
        session.getQuests().advance(group, 0);
        int done = session.getQuests().getDone(group);
        session.getSounds().pitch(Sounds.Id.CHIME, at, 1 + .25f * (done - 1));
        session.getEffects().sparks(at.add(0, 1, 0), 8 * done, 3, STARS);
        session.getEffects().ring(at, 1 + done * .6f, STARS);
        if (session.getQuests().isComplete(group)) {
            remove();
        }
    }

    private Vector3f place(int fruit) {
        return under.add(FastMath.sin(fruit * 2.1f) * .35f, 0, FastMath.cos(fruit * 2.1f) * .35f);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        for (int i = 0; i < POUNDS; i++) {
            float t = time % ROUND - i * BEAT;
            float lands = FastMath.sqrt(2 * HIGH / GRAVITY);
            float fall = FastMath.clamp(t, 0, lands);
            // grows on the branch, falls, hops once and shrinks away
            float hop = FastMath.clamp((t - lands) / .4f, 0, 1);
            float size = t < 0 ? FastMath.clamp(1 + t / .5f, 0, 1) : FastMath.clamp((lands + 2.2f - t) / .3f, 0, 1);
            fruits[i].setLocalTranslation(place(i).addLocal(0, HIGH - GRAVITY * fall * fall / 2 + .9f * hop * (1 - hop), 0));
            fruits[i].setLocalScale(Math.max(size, .001f));
        }
    }
}
