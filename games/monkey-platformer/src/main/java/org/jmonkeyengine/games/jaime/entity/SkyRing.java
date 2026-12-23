package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Quests;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.world.Level;

/** A wreath to fly through. The next one is big and bright; landing before the last one starts over. */
public final class SkyRing extends Entity {

    private final Vector3f at;
    private final Vector3f axis;
    private final float radius;
    private final String group;
    private final int order;
    private final boolean wings;
    private final Spatial model;
    private final Quaternion rotation;
    private final Quaternion turn = new Quaternion();
    private float side;
    private float shown = .3f;
    private float time;
    private float gone;

    public SkyRing(Session session, Level.Marker marker) {
        at = marker.position().clone();
        rotation = marker.rotation().clone();
        axis = rotation.mult(Vector3f.UNIT_Z);
        radius = marker.number("radius", 1.8f);
        group = marker.text("group", "rings");
        order = (int) marker.number("order", 1);
        wings = marker.number("wings", 1) > 0;                 // 0 for rings that he is shot through
        session.getQuests().add(group, true);
        model = session.getAssets().loadModel("Models/SkyRing/SkyRing.gltf");
        model.setShadowMode(ShadowMode.Off);
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    private boolean isDone(Quests quests) {
        return quests.getDone(group) >= order;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        Quests quests = session.getQuests();
        Vector3f d = session.getPlayer().getPosition().add(0, .5f, 0).subtractLocal(at);
        float now = d.dot(axis);
        boolean crossed = now * side < 0 && d.lengthSquared() - now * now < radius * radius && Math.abs(now - side) < 3;
        side = now;
        if (session.getPlayer().isGrounded() && order == 1 && quests.getDone(group) > 0 && !quests.isComplete(group)) {
            quests.reset(group);
        }
        if (crossed && (!wings || session.getPlayer().getMove() == Move.WINGS) && quests.advance(group, order)) {
            gone = 0;
            session.getPlayer().addGlow(.25f);
            session.getSounds().pitch(Sounds.Id.CHIME, at, (float) Math.pow(2, Math.min(order - 1, 12) / 12.0));
            session.getEffects().sparks(at, 24, 4, new ColorRGBA(1, .8f, .35f, 1));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        boolean done = isDone(session.getQuests());
        boolean next = session.getQuests().isNext(group, order);
        gone += tpf;
        float wanted = done ? 0 : next ? 1 + .04f * FastMath.sin(time * 5) : .55f;
        shown += (wanted - shown) * (1 - (float) Math.exp(-7 * tpf));
        node.setCullHint(shown < .03f ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        node.setLocalScale(radius * shown);
        turn.fromAngleAxis(time * (next ? 1.2f : .3f) + (done ? gone * 9 : 0), Vector3f.UNIT_Z);
        node.setLocalRotation(rotation.mult(turn));
    }
}
