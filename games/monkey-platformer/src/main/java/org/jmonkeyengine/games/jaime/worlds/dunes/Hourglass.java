package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** Hit it, and the light travels on its own for a while, with everyone who stands on a shadow. */
final class Hourglass extends Entity {

    private final Vector3f at;
    private final Course course;
    private final float from;
    private final float to;
    private final float seconds;
    private final Node glass;
    private final Vector3f sight;
    private final Quaternion q = new Quaternion();
    private float turned = 9;

    Hourglass(DunesRules rules, Level.Marker m, Course course) {
        at = m.position();
        this.course = course;
        from = m.number("from", 0);
        to = m.number("to", 1);
        seconds = m.number("seconds", 10);
        sight = Dial.sight(m);
        Node model = rules.getProps().load("Hourglass");
        glass = (Node) model.getChild("Turning");
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        turned += dt;
        PlayerBody player = session.getPlayer();
        boolean near = player.getPosition().distance(at) < 1.7f;
        if (turned > .8f && near && (player.isAttacking() || session.getInput().interact)) {
            turn(session);
        }
        if (sight != null && course.isRunning() && turned < seconds * .5f && player.getPosition().distance(at) < 12) {
            session.keepInView(sight);
        }
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (from.distance(at) < radius) {
            turn(session);
        }
    }

    private void turn(Session session) {
        turned = 0;
        course.run(from, to, seconds);
        session.getSounds().play(Sounds.Id.BONK, at);
        session.getEffects().sparks(at.add(0, 1, 0), 14, 3, Props.GOLD);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = FastMath.clamp(turned / .5f, 0, 1);
        glass.setLocalRotation(q.fromAngleAxis(FastMath.PI * t * t * (3 - 2 * t), Vector3f.UNIT_Z));
    }
}
