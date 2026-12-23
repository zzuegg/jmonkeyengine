package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Scrap;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A giant's horn on the peak, far too big for a monkey's lungs. Only a fan behind its funnel can blow it, and that takes
 * Nana Orang's Quick Fix.
 *
 * <p>Marker "horn" at the mouthpiece, "group" the quest that is done when it sounds.
 */
final class Horn extends Entity {

    private static final float REACH = 3.5f;                    // how far away the fan may be
    private static final float[] NOTES = {.5f, .75f, .5f, 1};
    private static final float NOTE = .75f;

    private final Vector3f at;
    private final Vector3f bell;
    private final String group;
    private float played = -1;
    private int note;
    private float shake;
    private boolean told;

    Horn(Session session, Level.Marker m) {
        at = m.position().clone();
        group = m.text("group", "horn");
        session.getQuests().add(group, false);
        node.attachChild(Shapes.model(session.getAssets(), "Horn"));
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
        bell = at.add(m.rotation().mult(new Vector3f(0, 3, 7)));
    }

    @Override
    public void step(Session session, float dt) {
        if (!told && session.getPlayer().getPosition().distance(at) < 3) {
            told = true;
            session.hint("This horn needs more wind than a monkey has.");
        }
        boolean windy = session.getEntities().stream()
                .anyMatch(e -> e instanceof Scrap s && s.getGadget() == Scrap.Gadget.FAN && s.getPosition().distance(at) < REACH);
        if (!windy) {
            played = -1;
            note = 0;
            return;
        }
        played += played < 0 ? 1 + dt : dt;
        if (note < NOTES.length && played > note * NOTE + .4f) {
            session.getSounds().pitch(Sounds.Id.CHECKPOINT, bell, NOTES[note]);
            session.getEffects().ring(bell, 6, new ColorRGBA(1, .85f, .5f, .9f));
            session.getEffects().dust(bell, 10, 3, Snowball.POWDER);
            shake = 1;
            note++;
            if (note == NOTES.length) {
                session.getQuests().advance(group, 0);
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shake *= (float) Math.exp(-4 * tpf);
        node.getChild(0).setLocalScale(1 + .02f * shake * FastMath.sin(session.getTime() * 55));
        node.getChild(0).setLocalRotation(new Quaternion().fromAngles(0, 0, .01f * shake * FastMath.sin(session.getTime() * 43)));
    }
}
