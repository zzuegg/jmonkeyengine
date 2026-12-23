package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/** Hidden, but it plays its note every few seconds, so that it can be found by ear. Five of them earn a lantern. */
public final class WindChime extends Entity {

    /** The group of the lantern that appears when all chimes of a level are found. */
    public static final String GROUP = "chimes";
    private static final int[] SCALE = {0, 2, 4, 7, 9};

    private final Vector3f at;
    private final float pitch;
    private final Quaternion q = new Quaternion();
    private float time;
    private float ring;
    private float swing;

    public WindChime(Session session, Level.Marker marker) {
        at = marker.position().clone();
        int note = Math.max(1, Math.min(SCALE.length, (int) marker.number("note", 1)));
        pitch = (float) Math.pow(2, SCALE[note - 1] / 12.0);
        ring = note * .7f;
        session.getQuests().add(GROUP, false);
        Spatial model = session.getAssets().loadModel("Models/WindChime/WindChime.gltf");
        model.setShadowMode(ShadowMode.Cast);
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        ring -= dt;
        float distance = session.getPlayer().getPosition().add(0, .6f, 0).distance(at);
        if (ring <= 0) {
            ring = 3.5f;
            swing = 1;
            if (distance < 45) {
                session.getSounds().pitch(Sounds.Id.CHIME, at, pitch);
            }
        }
        if (distance < 1.1f && session.isPlaying()) {
            session.getQuests().advance(GROUP, 0);
            session.getSounds().pitch(Sounds.Id.CHIME, at, pitch);
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
            session.getEffects().sparks(at, 24, 4, new ColorRGBA(.6f, .9f, 1, 1));
            int found = session.getQuests().getDone(GROUP);
            int all = session.getQuests().getTotal(GROUP);
            session.hint(found == all ? "All wind chimes sing together. Somewhere a lantern answers!" : "Wind chime " + found + " of " + all);
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        swing *= (float) Math.exp(-1.2f * tpf);
        node.setLocalRotation(q.fromAngles(FastMath.sin(time * 5) * (.04f + .25f * swing), time * .4f, FastMath.cos(time * 4.1f) * (.04f + .2f * swing)));
    }
}
