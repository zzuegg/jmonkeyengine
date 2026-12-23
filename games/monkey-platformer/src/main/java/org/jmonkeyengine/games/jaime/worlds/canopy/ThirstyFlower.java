package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A flower that hangs its head until small Jaime brings it a drop of dew. Extra: group, the lantern that then appears. */
final class ThirstyFlower extends Entity {

    private static final float NEAR = .75f;

    private final CanopyRules rules;
    private final Spatial body;
    private final Vector3f at;
    private final String group;
    private final Material petals;
    private boolean watered;
    private float fresh;
    private float time;

    ThirstyFlower(Session session, CanopyRules rules, Level.Marker m) {
        this.rules = rules;
        body = m.node();
        at = m.position();
        group = m.text("group", "thirsty");
        petals = Blossom.own(body, "Canopy/Bloom");
        session.getQuests().add(group, false);
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (watered) {
            return;
        }
        Vector3f d = session.getPlayer().getPosition().subtract(at);
        if (d.x * d.x + d.z * d.z > NEAR * NEAR || Math.abs(d.y) > .7f) {
            return;
        }
        for (CarriedDrop drop : rules.getDrops()) {
            if (drop.isCarried()) {
                drop.leave();
                watered = true;
                session.getQuests().advance(group, 0);
                session.getSounds().pitch(Sounds.Id.SPLASH, at, 1.4f);
                CanopyRules.celebrate(session, at.add(0, .6f, 0));
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        fresh = Math.min(1, fresh + (watered ? tpf * .6f : 0));
        float t = fresh * fresh * (3 - 2 * fresh);
        float spring = watered && fresh < 1 ? .12f * FastMath.sin(fresh * 14) * (1 - fresh) : 0;
        float droop = 1.05f * (1 - t) + spring + .02f * FastMath.sin(time * 1.3f);
        body.setLocalRotation(new Quaternion().fromAngles(droop, 0, -droop * .35f));
        body.setLocalScale(.82f + .18f * t);
        if (petals != null) {
            ColorRGBA c = new ColorRGBA(.30f, .20f, .12f, 1).interpolateLocal(new ColorRGBA(.85f, .10f, .38f, 1), t);
            petals.setColor("BaseColor", c);
            petals.setColor("TipColor", new ColorRGBA(.42f, .30f, .18f, 1).interpolateLocal(new ColorRGBA(1, .45f, .62f, 1), t));
            petals.setColor("Transmission", c);
        }
    }
}
