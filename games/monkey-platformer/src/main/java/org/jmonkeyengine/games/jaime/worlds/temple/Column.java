package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Cylinder;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Water;

/** Water that stands in the air for a while after it shot up. Whoever steps in floats to its top. */
final class Column extends Entity implements Water {

    private static final float RADIUS = 1.05f;
    private static final float GROW = .35f;
    private static final float BURST = .3f;

    private final Vector3f base;
    private final float height;
    private final float seconds;
    private final Geometry shape;
    private float time;

    Column(Session session, Vector3f base, float height, float seconds) {
        this.base = base.clone();
        this.height = height;
        this.seconds = seconds;
        shape = new Geometry("Column", new Cylinder(2, 24, RADIUS, 1, true));
        shape.rotate(FastMath.HALF_PI, 0, 0);
        shape.setLocalTranslation(0, .5f, 0);
        Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", new ColorRGBA(.08f, .42f, .75f, .42f));
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        m.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        shape.setMaterial(m);
        shape.setQueueBucket(Bucket.Transparent);
        node.attachChild(shape);
        node.setLocalTranslation(base);
        node.setLocalScale(1, .01f, 1);
        session.getLevel().getWaters().add(this);
    }

    private float top() {
        float t = Math.min(1, time / GROW);
        float end = Math.min(1, (seconds - time) / GROW);
        return height * Math.max(0, Math.min(t * (2 - t), end));
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        Vector3f p = session.getPlayer().getPosition();
        if (time < BURST && session.isPlaying() && flat(p) < RADIUS && p.y - base.y < 2 && p.y > base.y - .5f) {
            session.getPlayer().hurt(base);
        }
        if (time >= seconds) {
            session.getLevel().getWaters().remove(this);
            remove();
        }
    }

    private float flat(Vector3f p) {
        return FastMath.sqrt((p.x - base.x) * (p.x - base.x) + (p.z - base.z) * (p.z - base.z));
    }

    @Override
    public boolean contains(Vector3f p) {
        return time > BURST && flat(p) < RADIUS && p.y > base.y && p.y < base.y + top();
    }

    @Override
    public Vector3f getOut() {
        return Vector3f.UNIT_Y;
    }

    @Override
    public float getDepth(Vector3f p) {
        return base.y + top() - p.y;
    }

    @Override
    public float getThickness() {
        return Math.max(1, top());
    }

    @Override
    public void hold(Vector3f p) {
        float d = flat(p);
        float most = RADIUS - .2f;
        if (d > most) {
            p.x = base.x + (p.x - base.x) * most / d;
            p.z = base.z + (p.z - base.z) * most / d;
        }
    }

    @Override
    public void getFlow(Vector3f p, Vector3f store) {
        store.set(0, 0, 0);
    }

    @Override
    public boolean isRushing() {
        return false;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalScale(1, Math.max(.01f, top()), 1);
        session.getEffects().dust(base.add(0, top(), 0), 1, 2, new ColorRGBA(.85f, .95f, 1, .8f));
    }
}
