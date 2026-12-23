package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Fog so thick that it carries a monkey. It exists only in the fog: any light melts it. With a way to go it is a mist ray,
 * which swims back and forth, and forms again at its end of the way after light has melted it.
 */
final class FogStone extends Entity {

    private static final ColorRGBA SHINE = new ColorRGBA(.07f, .11f, .19f, 1);

    private final LightField field;
    private final Vector3f at;
    private final CollisionMesh collision;
    private final Geometry shape;
    private float there = 1;
    private final Vector3f start;
    private final Vector3f way;
    private final float period;
    private final boolean swims;
    private float swum;
    private float sag;
    private float turn;
    private float time;

    FogStone(Session session, Level.Marker marker, LightField field) {
        this.field = field;
        at = marker.position().clone();
        start = at.clone();
        way = new Vector3f(marker.number("x", 0), marker.number("y", 0), marker.number("z", 0));
        period = marker.number("period", 9);
        swims = way.lengthSquared() > .01f;
        time = at.x + at.z;
        Node model = (Node) marker.node();
        Spatial solid = model.getChild("Solid");
        Matrix4f toMesh = new Matrix4f();
        toMesh.setTranslation(at.negate());
        collision = CollisionMesh.of(solid, toMesh);
        collision.moveTo(at, Quaternion.IDENTITY, 0);
        session.getLevel().getWorld().add(collision);
        solid.removeFromParent();
        model.removeFromParent();
        model.setLocalTranslation(Vector3f.ZERO);
        node.attachChild(model);
        node.setLocalTranslation(at);
        shape = model.descendantMatches(Geometry.class).get(0);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (swims) {
            swum = there <= 0 ? 0 : swum + dt;
            at.set(way).multLocal(.5f - .5f * FastMath.cos(FastMath.TWO_PI * swum / period)).addLocal(start);
        }
        boolean lit = field.isLit(at);
        float was = there;
        there = FastMath.clamp(there + (lit ? -2.2f : 1.4f) * dt, 0, 1);
        if (was == 1 && there < 1) {
            session.getSounds().pitch(Sounds.Id.SPLASH, at, .6f);
            session.getEffects().dust(at, 14, 1.4f, new ColorRGBA(.6f, .72f, .9f, .6f));
        }
        collision.setEnabled(there > .45f);
        boolean stood = session.getPlayer().isGrounded() && session.getPlayer().getGround() == collision;
        sag += ((stood ? .16f : 0) - sag) * Math.min(1, 7 * dt);
        collision.moveTo(at.add(0, -sag, 0), Quaternion.IDENTITY, dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(there <= 0 ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        node.setLocalTranslation(at.x, at.y - sag, at.z);
        if (swims) {
            boolean back = swum % period > period / 2;
            float heading = FastMath.atan2(way.x, way.z) + (back ? FastMath.PI : 0);
            turn += FastMath.normalize(heading - turn, -FastMath.PI, FastMath.PI) * Math.min(1, 3 * tpf);
            node.setLocalRotation(new Quaternion().fromAngleAxis(turn, Vector3f.UNIT_Y));
        }
        float breath = 1 + .025f * FastMath.sin(time * 1.4f);
        float size = Math.max(.01f, there);
        node.setLocalScale(size * breath, size / breath, size * breath);
        Material m = shape.getMaterial();
        if (m != null) {
            m.setColor("Emissive", SHINE.mult(.8f + .2f * FastMath.sin(time * 1.1f)));
        }
    }
}
