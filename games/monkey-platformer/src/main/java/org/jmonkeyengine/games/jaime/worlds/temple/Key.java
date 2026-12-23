package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Torus;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.Level;

/** A key that floats wherever the water takes it. Marker "key": the "group" of the gate that it opens. */
final class Key extends Drifter {

    private static final float REACH = 1.25f;

    private final String group;

    Key(Session session, Level.Marker m) {
        super(m.position(), .35f, .35f, true);
        group = m.text("group", "key");
        session.getQuests().add(group, false);
        Geometry ring = new Geometry("Key", new Torus(16, 24, .1f, .3f));
        Material gold = new Material(session.getAssets(), "Common/MatDefs/Light/PBRLighting.j3md");
        gold.setColor("BaseColor", new ColorRGBA(1, .7f, .2f, 1));
        gold.setColor("Emissive", new ColorRGBA(.5f, .3f, .05f, 1));
        gold.setFloat("Metallic", 1);
        gold.setFloat("Roughness", .3f);
        ring.setMaterial(gold);
        ring.setShadowMode(ShadowMode.Cast);
        node.attachChild(ring);
        node.setLocalTranslation(position);
    }

    @Override
    public void step(Session session, float dt) {
        drift(session, null, dt);
        if (session.isPlaying() && session.getPlayer().getPosition().add(0, .55f, 0).distance(position) < REACH) {
            session.getQuests().advance(group, 0);
            session.getSounds().play(Sounds.Id.CHECKPOINT, position);
            session.getEffects().sparks(position, 24, 4, new ColorRGBA(1, .8f, .35f, 1));
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(shown(alpha));
        node.setLocalRotation(new Quaternion().fromAngles(0, session.getTime() * 1.5f, 0));
    }
}
