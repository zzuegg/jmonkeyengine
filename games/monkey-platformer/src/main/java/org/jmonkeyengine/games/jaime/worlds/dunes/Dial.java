package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** A sundial that Jaime holds on to and turns, and the light turns with it. */
final class Dial extends Entity {

    private static final float REACH = 2.1f;
    private static final float SPEED = .16f;                   // of the whole way per second

    private final DunesRules rules;
    private final Vector3f at;
    private final Course course;
    private final Node plate;
    private final Quaternion q = new Quaternion();
    private float speed;
    private float clicked;
    private final Vector3f sight;                              // what the light changes, or null

    Dial(DunesRules rules, Session session, Level.Marker m, Course course) {
        this.rules = rules;
        at = m.position();
        sight = sight(m);
        this.course = course;
        Node model = rules.getProps().load("Dial");
        plate = (Node) model.getChild("Plate");
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    /** Dials and hourglasses can say what to look at: "lookX", "lookY" and "lookZ" away from them. */
    static Vector3f sight(Level.Marker m) {
        Vector3f away = new Vector3f(m.number("lookX", 0), m.number("lookY", 0), m.number("lookZ", 0));
        return away.lengthSquared() == 0 ? null : away.addLocal(m.position());
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (rules.getHeld() == null && session.getInput().interact && player.isGrounded() && player.getPosition().distance(at) < REACH) {
            session.getInput().interact = false;
            speed = 0;
            clicked = course.getPlace();
            course.stop();
            rules.hold(this);
            session.getSounds().play(Sounds.Id.VINE, at);
        }
    }

    /** Reads the stick instead of Jaime's feet. Any button lets go. */
    void steer(Session session, float dt) {
        InputFrame in = session.getInput();
        float wanted = in.moveX * SPEED;
        boolean away = in.jump || in.interact || in.attack || in.crouch || in.ability
                || session.getPlayer().getPosition().distance(at) > REACH + .5f || !session.isPlaying();
        in.clear();
        if (away) {
            rules.hold(null);
            return;
        }
        if (sight != null) {
            session.keepInView(sight);
        }
        speed += FastMath.clamp(wanted - speed, -.5f * dt, .5f * dt);
        course.move(course.getPlace() + speed * dt);
        if (Math.abs(course.getPlace() - clicked) > .025f) {
            clicked = course.getPlace();
            session.getSounds().pitch(Sounds.Id.VINE, at, .8f + clicked);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        plate.setLocalRotation(q.fromAngleAxis(-course.getPlace() * FastMath.PI, Vector3f.UNIT_Y));
    }

    Course getCourse() {
        return course;
    }
}
