package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import org.jmonkeyengine.games.jaime.Session;

/** Shows the water of a hall as plain blue boxes, and as spray while it turns. */
final class PoolView {

    private static final ColorRGBA BLUE = new ColorRGBA(.08f, .42f, .75f, .42f);
    private static final ColorRGBA SPRAY = new ColorRGBA(.8f, .93f, 1, .8f);

    private final Node node = new Node("Water");
    private final Pool pool;
    private final Geometry here;
    private final Geometry there;
    private final Vector3f low = new Vector3f();
    private final Vector3f high = new Vector3f();
    private float time;

    PoolView(Session session, Pool pool) {
        this.pool = pool;
        here = block(session);
        there = block(session);
    }

    private Geometry block(Session session) {
        Geometry g = new Geometry("Pool", new Box(.5f, .5f, .5f));
        Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", BLUE);
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        m.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        g.setMaterial(m);
        g.setQueueBucket(Bucket.Transparent);
        node.attachChild(g);
        return g;
    }

    Node getNode() {
        return node;
    }

    void show(Session session, float tpf) {
        time += tpf;
        float t = pool.isRushing() ? pool.getProgress() : 1;
        place(here, pool.getSide(), Math.max(0, t * 1.6f - .6f));
        place(there, pool.getBefore(), Math.max(0, 1 - t * 1.6f));
        if (pool.isRushing()) {
            for (int i = 0; i < 5; i++) {
                pool.box(pool.getBefore(), 1, low, high);
                Vector3f p = new Vector3f(mix(low.x, high.x), mix(low.y, high.y), mix(low.z, high.z));
                Vector3f q = pool.new Path(p).at(t, new Vector3f());
                session.getEffects().dust(q, 3, 2, SPRAY);
            }
        }
    }

    private static float mix(float a, float b) {
        return a + (b - a) * com.jme3.math.FastMath.nextRandomFloat();
    }

    private void place(Geometry g, Side side, float share) {
        g.setCullHint(share < .01f ? Geometry.CullHint.Always : Geometry.CullHint.Inherit);
        pool.box(side, Math.max(.01f, share), low, high);
        if (pool.isTrembling()) {
            float shake = .06f * com.jme3.math.FastMath.sin(time * 45);
            high.addLocal(shake, shake, shake);
            low.subtractLocal(shake, shake, shake);
        }
        g.setLocalTranslation(low.add(high).multLocal(.5f));
        g.setLocalScale(high.subtract(low));
    }
}
