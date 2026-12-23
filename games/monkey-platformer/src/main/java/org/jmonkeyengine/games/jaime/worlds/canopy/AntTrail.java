package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Worker ants that walk in a line, always the same way round. Small Jaime stands on their backs and rides along.
 * The node of the marker is one ant. Extras: path, the corners of the closed way as "x y z, x y z" in the world with
 * Y up; count; speed.
 */
final class AntTrail extends Entity {

    /** One of the workers. */
    private static final class Worker extends Mover {
        private final AntTrail trail;
        private final float offset;

        Worker(Session session, Spatial body, AntTrail trail, float offset) {
            super(session, body);
            this.trail = trail;
            this.offset = offset;
            solid().setHidingView(false);
            go(0);
        }

        private void go(float dt) {
            Vector3f place = new Vector3f();
            Vector3f ahead = new Vector3f();
            trail.at(offset + trail.walked, place);
            trail.at(offset + trail.walked + .12f, ahead);
            ahead.subtractLocal(place);
            moveTo(place, new Quaternion().fromAngleAxis(FastMath.atan2(ahead.x, ahead.z), Vector3f.UNIT_Y), dt);
        }

        @Override
        void run(Session session, float dt) {
            go(dt);
        }
    }

    private final Vector3f[] corners;
    private final float[] distances;
    private final float speed;
    private final List<Worker> workers = new ArrayList<>();
    private float walked;

    AntTrail(Session session, Level.Marker m) {
        String[] places = m.text("path", "").split(",");
        corners = new Vector3f[places.length + 1];
        distances = new float[places.length + 1];
        for (int i = 0; i <= places.length; i++) {
            String[] xyz = places[i % places.length].trim().split("\\s+");
            corners[i] = new Vector3f(Float.parseFloat(xyz[0]), Float.parseFloat(xyz[1]), Float.parseFloat(xyz[2]));
            distances[i] = i == 0 ? 0 : distances[i - 1] + corners[i].distance(corners[i - 1]);
        }
        speed = m.number("speed", 1.2f);
        int count = (int) m.number("count", 8);
        Spatial pattern = m.node();
        Node parent = pattern.getParent();
        for (int i = 0; i < count; i++) {
            Spatial body = i == 0 ? pattern : pattern.clone(false);
            if (i > 0) {
                body.updateGeometricState();                   // only possible before it has a parent
                parent.attachChild(body);
            }
            workers.add(new Worker(session, body, this, getLength() * i / count));
        }
    }

    private float getLength() {
        return distances[distances.length - 1];
    }

    private void at(float way, Vector3f store) {
        way = (way % getLength() + getLength()) % getLength();
        int i = 1;
        while (i < distances.length - 1 && distances[i] < way) {
            i++;
        }
        store.interpolateLocal(corners[i - 1], corners[i], (way - distances[i - 1]) / (distances[i] - distances[i - 1]));
    }

    void run(Session session, float dt) {
        walked = (walked + speed * dt) % getLength();
        for (Worker w : workers) {
            w.run(session, dt);
        }
    }

    @Override
    public void step(Session session, float dt) {
        // see run
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        for (Worker w : workers) {
            w.show(session, alpha, tpf);
        }
    }

    /** For tests: the ants no longer carry anybody. */
    void makeGhosts() {
        workers.forEach(w -> w.solid().setEnabled(false));
    }

    /** Where the ants are now. */
    List<Vector3f> getPlaces() {
        return getPlaces(0);
    }

    /** Where the ants will be after some seconds. */
    List<Vector3f> getPlaces(float seconds) {
        return workers.stream().map(w -> {
            Vector3f place = new Vector3f();
            at(w.offset + walked + speed * seconds, place);
            return place;
        }).toList();
    }
}
