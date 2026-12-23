package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;

/** Shows the water of a hall. While it turns, it flows out of one box and into another one, with a lot of spray. */
final class PoolView {

    private static final ColorRGBA SPRAY = new ColorRGBA(.8f, .93f, 1, .8f);
    private static final float CALM = .12f;

    private final Pool pool;
    private final WaterShape here;
    private final WaterShape there;
    private final Vector3f low = new Vector3f();
    private final Vector3f high = new Vector3f();
    private float time;
    private float spray;

    PoolView(Session session, Pool pool, Vector3f tint, float sky) {
        this.pool = pool;
        here = WaterShape.box(session).light(tint, sky);
        there = WaterShape.box(session).light(tint, sky);
    }

    void show(Session session, float tpf) {
        time += tpf;
        float t = pool.isRushing() ? pool.getProgress() : 1;
        float wild = pool.isRushing() ? 1 - .7f * t : pool.isTrembling() ? .4f + .2f * FastMath.sin(time * 40) : CALM;
        place(here, pool.getSide(), Math.max(0, t * 1.6f - .6f), wild);
        place(there, pool.getBefore(), Math.max(0, 1 - t * 1.6f), wild);
        spray = pool.isRushing() ? spray + tpf * 240 : 0;
        for (; spray > 1; spray--) {
            pool.box(pool.getBefore(), 1, low, high);
            Vector3f p = new Vector3f(mix(low.x, high.x), mix(low.y, high.y), mix(low.z, high.z));
            session.getEffects().dust(pool.new Path(p).at(t, new Vector3f()), 3, 2, SPRAY);
        }
    }

    private static float mix(float a, float b) {
        return a + (b - a) * FastMath.nextRandomFloat();
    }

    private void place(WaterShape shape, Side side, float share, float wild) {
        shape.show(share > .01f);
        shape.setRoughness(wild);
        pool.box(side, Math.max(.01f, share), low, high);
        if (pool.isTrembling()) {
            float shake = .05f * FastMath.sin(time * 45);
            high.addLocal(side.out.x * shake, side.out.y * shake, side.out.z * shake);
            low.addLocal(side.out.x * shake, side.out.y * shake, side.out.z * shake);
        }
        shape.place(low, high, side.out);
    }
}
