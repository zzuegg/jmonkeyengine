package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A stone eye that cannot sleep in the light, or one that wakes up in it. */
final class ShadeEye extends Entity {

    private static final float PATIENCE = .6f;

    private final DunesRules rules;
    private final Vector3f at;
    private final String group;
    private final String light;
    private final boolean wantsLight;
    private final Node lid;
    private final Quaternion q = new Quaternion();
    private float shade;
    private float content;
    private float shownLid;

    ShadeEye(DunesRules rules, Session session, Level.Marker m, String light) {
        this.rules = rules;
        this.light = light;
        at = m.position();
        group = m.text("group", "eyes");
        wantsLight = m.text("wants", "shade").equals("light");
        Node model = rules.getProps().load(wantsLight ? "SunEye" : "NightEye");
        lid = (Node) model.getChild("Lid");
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
    }

    @Override
    public void step(Session session, float dt) {
        shade = Shade.share(rules.getCasters(light), rules.getCourse(light).getLight(), at.add(0, .5f, 0), .45f);
        for (MirrorScarab s : rules.getScarabs()) {
            if (s.lights(at)) {
                shade = 0;
            }
        }
        boolean pleased = wantsLight ? shade < .3f : shade > .9f;
        boolean before = isContent();
        content = pleased ? content + dt : 0;
        if (isContent() && !before) {
            session.getSounds().play(Sounds.Id.CHIME, at);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shownLid += (shade - shownLid) * (1 - (float) Math.exp(-7 * tpf));
        lid.setLocalRotation(q.fromAngleAxis(FastMath.interpolateLinear(shownLid, -1.5f, 0), Vector3f.UNIT_X));
    }

    boolean isContent() {
        return content > PATIENCE;
    }

    String getGroup() {
        return group;
    }
}
