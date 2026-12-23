package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A stone eye that cannot sleep in the light, or one that wakes up in it. While it has what it wants, a ring and a column
 * of light stand around it and it hums a tone, higher with every eye of the group; when it loses it, both go out.
 */
final class ShadeEye extends Entity {

    private static final float PATIENCE = .6f;
    private static final int[] SCALE = {0, 4, 7, 12, 14, 16};
    private static final ColorRGBA AWAKE = new ColorRGBA(1.7f, .95f, .25f, 1);
    private static final ColorRGBA ASLEEP = new ColorRGBA(1.05f, .45f, 1.9f, 1);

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
    private final Spatial halo;
    private float shownHalo;
    private float time;

    ShadeEye(DunesRules rules, Session session, Level.Marker m, String light) {
        this.rules = rules;
        this.light = light;
        at = m.position();
        group = m.text("group", "eyes");
        wantsLight = m.text("wants", "shade").equals("light");
        Node model = rules.getProps().load(wantsLight ? "SunEye" : "NightEye");
        lid = (Node) model.getChild("Lid");
        node.attachChild(model);
        halo = rules.getProps().halo(1.25f, 3.2f, wantsLight ? AWAKE : ASLEEP);
        halo.setCullHint(Spatial.CullHint.Always);
        node.attachChild(halo);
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
        if (rules.isOpen(group)) {
            return;
        }
        if (isContent() && !before) {
            int count = Math.min(rules.countContent(group), SCALE.length);
            session.getSounds().pitch(Sounds.Id.CHIME, at, (float) Math.pow(2, (SCALE[count - 1] - 5) / 12.0));
            session.getEffects().sparks(at.add(0, .9f, 0), 14, 2.5f, wantsLight ? AWAKE : ASLEEP);
        } else if (!isContent() && before) {
            session.getSounds().pitch(Sounds.Id.BONK, at, .55f);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shownLid += (shade - shownLid) * (1 - (float) Math.exp(-7 * tpf));
        boolean lit = isContent() || rules.isOpen(group);     // once the riddle is solved, it stays bright
        shownHalo += ((lit ? 1 : 0) - shownHalo) * (1 - (float) Math.exp(-(lit ? 5 : 9) * tpf));
        time += tpf;
        halo.setCullHint(shownHalo < .02f ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        float wide = .75f + .25f * shownHalo;
        halo.setLocalScale(wide, Math.max(.01f, shownHalo) * (1 + .05f * FastMath.sin(time * 2.4f)), wide);
        lid.setLocalRotation(q.fromAngleAxis(FastMath.interpolateLinear(shownLid, -1.5f, 0), Vector3f.UNIT_X));
    }

    boolean isContent() {
        return content > PATIENCE;
    }

    String getGroup() {
        return group;
    }
}
