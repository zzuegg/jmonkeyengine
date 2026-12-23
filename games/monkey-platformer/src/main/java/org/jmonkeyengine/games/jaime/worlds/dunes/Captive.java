package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.anim.AnimComposer;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.monkey.Cast;
import org.jmonkeyengine.games.shared.monkey.Fur;

/** Kiki the capuchin in a cage. She lends Jaime her mask, the Tail Hook, once she is free. */
final class Captive extends Entity {

    private final DunesRules rules;
    private final String group;
    private final Vector3f at;
    private final Spatial door;
    private final AnimComposer composer;
    private final Quaternion q = new Quaternion();
    private float free = -1;
    private float shownDoor;

    Captive(DunesRules rules, Session session, Level.Marker m) {
        this.rules = rules;
        group = m.text("group", "cat");
        at = m.position();
        Node cage = rules.getProps().load("Cage");
        door = cage.getChild("Door");
        node.attachChild(cage);
        Spatial kiki = Cast.load(session.getAssets()).get("Kiki").loadModel(session.getAssets());
        kiki.addControl(new Fur(session.getAssets(), session.getCamera()));
        kiki.setShadowMode(ShadowMode.CastAndReceive);
        kiki.setLocalTranslation(0, .06f, 0);
        composer = findComposer(kiki);
        composer.setCurrentAction("Idle");
        node.attachChild(kiki);
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
    }

    private static AnimComposer findComposer(Spatial model) {
        AnimComposer[] found = new AnimComposer[1];
        model.depthFirstTraversal(s -> found[0] = s.getControl(AnimComposer.class) != null ? s.getControl(AnimComposer.class) : found[0]);
        return found[0];
    }

    @Override
    public void step(Session session, float dt) {
        if (free < 0 && rules.isOpen(group)) {
            free = 0;
            composer.setCurrentAction("Victory");
            session.getEffects().sparks(at.add(0, 1, 0), 30, 4, Props.GOLD);
            if (session.getPlayer().getAbilities().contains(Ability.TAIL_HOOK)) {
                session.getSounds().play(Sounds.Id.LANTERN, at, .8f, 0);
                session.hint("Kiki is free!");
            } else {
                session.teach(Ability.TAIL_HOOK);              // its explanation must stay on the screen
            }
        } else if (free >= 0) {
            free += dt;
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shownDoor += ((free >= 0 ? 1 : 0) - shownDoor) * (1 - (float) Math.exp(-3 * tpf));
        door.setLocalRotation(q.fromAngleAxis(shownDoor * -.2f * FastMath.PI, Vector3f.UNIT_Y));
        door.setLocalTranslation(0, shownDoor * 2.4f, 0);
    }
}
