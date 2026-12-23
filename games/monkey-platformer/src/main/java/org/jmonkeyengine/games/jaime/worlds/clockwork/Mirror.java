package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial.CullHint;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * One mirror of the hall. It is a window into an empty box, and in the box stands a second Jaime with left and right
 * exchanged. The marker is at the foot of the glass and looks away from the viewer. Extras: group, width.
 */
final class Mirror extends Entity {

    private static final float DEPTH = 5.6f;

    private final Vector3f foot;
    private final Vector3f into;
    private final float width;
    private final Figure figure;
    private int late;

    Mirror(Session session, Level.Marker m) {
        foot = m.position().clone();
        into = m.rotation().mult(Vector3f.UNIT_Z);
        width = m.number("width", 3);
        figure = new Figure(session);
        figure.getModel().setShadowMode(ShadowMode.Receive);
        figure.getModel().depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                g.setMaterial(g.getMaterial().clone());
                g.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Front);
            }
        });
        figure.getNode().setCullHint(CullHint.Always);
        node.attachChild(figure.getNode());
    }

    /** @param steps how far behind this reflection is */
    void setLate(int steps) {
        late = steps;
    }

    int getLate() {
        return late;
    }

    /** True if somebody at this place, who looks this way, can hit the glass. */
    boolean isWithinReach(Vector3f p) {
        Vector3f d = p.subtract(foot);
        float deep = -d.dot(into);
        float side = Math.abs(d.x * into.z - d.z * into.x);
        return deep > -.2f && deep < 1.7f && side < width / 2 + .2f && Math.abs(d.y) < 2.5f;
    }

    Vector3f getFoot() {
        return foot;
    }

    /** Where the glass throws back whoever hits it. */
    Vector3f getInto() {
        return into;
    }

    @Override
    public void step(Session session, float dt) {
        // it shows, and does nothing
    }

    void reflect(Tape tape, float alpha) {
        Moment b = tape.moment(tape.ago(late));
        Moment a = tape.moment(tape.ago(late + 1));
        Vector3f p = new Vector3f().interpolateLocal(a.position(), b.position(), alpha);
        float deep = -p.subtract(foot).dot(into);
        if (deep < 0 || deep > DEPTH) {
            figure.getNode().setCullHint(CullHint.Always);
            return;
        }
        figure.getNode().setCullHint(CullHint.Inherit);
        figure.getNode().setLocalTranslation(p.addLocal(into.x * 2 * deep, 0, into.z * 2 * deep));
        // a reflection in the glass is one from left to right, turned around
        float yaw = a.facing() + FastMath.normalize(b.facing() - a.facing(), -FastMath.PI, FastMath.PI) * alpha;
        float glass = FastMath.atan2(into.x, into.z);
        figure.getNode().setLocalRotation(new Quaternion().fromAngleAxis(2 * glass + FastMath.PI - yaw, Vector3f.UNIT_Y));
        figure.getNode().setLocalScale(-b.size(), b.size(), b.size());
        figure.hold(tape.pose(tape.ago(late)));
    }
}
