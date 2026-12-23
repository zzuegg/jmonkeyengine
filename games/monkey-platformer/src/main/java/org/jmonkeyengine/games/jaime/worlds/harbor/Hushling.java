package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A wisp of the Hush. In the fog it drifts to Jaime and yawns at him, which makes him sleepy. It never enters light,
 * and light that reaches it blows it away until the fog is back.
 */
final class Hushling extends Entity {

    private static final float SEES = 13;
    private static final float SPEED = 2.6f;
    private static final float YAWN = 3;
    private static final ColorRGBA PALE = new ColorRGBA(.5f, .62f, .8f, .7f);

    private final HarborRules rules;
    private final Vector3f home;
    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity = new Vector3f();
    private float body = 1;
    private float shy;
    private float time;
    private float yaw;

    Hushling(Session session, Level.Marker marker, HarborRules rules) {
        this.rules = rules;
        home = marker.position().clone();
        position = home.clone();
        previous = home.clone();
        time = home.x * 3;
        node.attachChild(model(session.getAssets()));
    }

    private static Node model(AssetManager assets) {
        Node n = new Node("Hushling");
        part(assets, n, 0, 0, 0, .42f, .46f, new ColorRGBA(.35f, .42f, .55f, 1), new ColorRGBA(.12f, .18f, .29f, 1));
        part(assets, n, 0, -.34f, -.16f, .28f, .26f, new ColorRGBA(.35f, .42f, .55f, 1), new ColorRGBA(.09f, .14f, .24f, 1));
        part(assets, n, 0, -.54f, -.34f, .15f, .14f, new ColorRGBA(.35f, .42f, .55f, 1), new ColorRGBA(.06f, .10f, .18f, 1));
        for (int side = -1; side <= 1; side += 2) {
            part(assets, n, side * .16f, .06f, .36f, .07f, .10f, new ColorRGBA(.01f, .01f, .03f, 1), ColorRGBA.Black);
        }
        return n;
    }

    private static void part(AssetManager assets, Node to, float x, float y, float z, float wide, float high, ColorRGBA color, ColorRGBA shine) {
        Geometry g = new Geometry("Part", new Sphere(12, 18, 1));
        g.setLocalTranslation(x, y, z);
        g.setLocalScale(wide, high, wide);
        Material m = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", color);
        m.setColor("Emissive", shine);
        m.setFloat("Metallic", 0);
        m.setFloat("Roughness", 1);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.Off);
        to.attachChild(g);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        shy -= dt;
        previous.set(position);
        LightField field = rules.getField();
        boolean lit = field.isLit(position);
        if (lit && body == 1) {
            session.getSounds().pitch(Sounds.Id.SLEEP, position, 1.8f);
            session.getEffects().dust(position, 16, 1.8f, PALE);
        }
        body = FastMath.clamp(body + (lit ? -2.4f : .5f) * dt, 0, 1);
        if (body == 0) {
            position.set(home);                                // forms again where it came from, once the fog is back
            previous.set(home);
            velocity.set(0, 0, 0);
            return;
        }
        Vector3f player = session.getPlayer().getPosition().add(0, .9f, 0);
        float d = player.distance(position);
        boolean hunts = shy <= 0 && d < SEES && session.isPlaying() && !field.isLit(player) && home.distance(player) < SEES * 1.5f;
        Vector3f goal = hunts ? player : home.add(FastMath.sin(time * .5f) * 1.6f, FastMath.sin(time * 1.3f) * .25f, FastMath.cos(time * .4f) * 1.6f);
        Vector3f way = goal.subtract(position);
        float far = way.length();
        if (far > .01f) {
            way.multLocal(Math.min(SPEED, far * 1.5f) / far);
        }
        // it turns back before it gets into the light
        Vector3f ahead = position.add(velocity.mult(.5f));
        if (field.clear(ahead.x, ahead.z) > .3f) {
            way.set(home).subtractLocal(position).normalizeLocal().multLocal(SPEED);
        }
        velocity.interpolateLocal(way, Math.min(1, 2.2f * dt));
        position.addLocal(velocity.mult(dt));
        if (hunts && d < .75f) {
            shy = 3.5f;
            rules.addSleepiness(YAWN);
            velocity.set(position).subtractLocal(player).setY(.4f).normalizeLocal().multLocal(3.5f);
            session.getSounds().pitch(Sounds.Id.SLEEP, position, 1.35f);
            session.getEffects().dust(player, 14, 1.2f, PALE);
        }
        if (velocity.x * velocity.x + velocity.z * velocity.z > .05f) {
            float turn = FastMath.normalize(FastMath.atan2(velocity.x, velocity.z) - yaw, -FastMath.PI, FastMath.PI);
            yaw += turn * Math.min(1, 5 * dt);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(new Quaternion().fromAngles(.12f * FastMath.sin(time * 1.7f), yaw, .1f * FastMath.sin(time * 1.1f)));
        float stretch = 1 + .07f * FastMath.sin(time * 2.3f);
        node.setLocalScale(Math.max(.01f, body) / stretch, Math.max(.01f, body) * stretch, Math.max(.01f, body) / stretch);
    }
}
