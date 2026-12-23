package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** Falls, and bursts where it lands. A ring on the ground shows where that will be. */
final class Gourd extends Entity {

    static final float GRAVITY = 13;
    private static final float BURST = 1.25f;
    private static final ColorRGBA PULP = new ColorRGBA(1, .55f, .12f, .9f);

    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f velocity;
    private float time;
    private float ringTime;

    Gourd(Session session, Vector3f at, Vector3f speed) {
        position = at;
        previous = at.clone();
        velocity = speed;
        Spatial model = session.getAssets().loadModel("Models/Creatures/Toucan/Gourd.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(at);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        ringTime -= dt;
        previous.set(position);
        velocity.y -= GRAVITY * dt;
        CollisionWorld.Hit hit = session.getHit();
        CollisionWorld world = session.getLevel().getWorld();
        if (ringTime <= 0 && world.ray(position, new Vector3f(0, -1, 0), 20, hit)) {
            ringTime = .3f;
            float fall = hit.distance;
            float t = (velocity.y + (float) Math.sqrt(velocity.y * velocity.y + 2 * GRAVITY * fall)) / GRAVITY;
            session.getEffects().ring(new Vector3f(position.x + velocity.x * t, position.y - fall + .03f, position.z + velocity.z * t), BURST, PULP);
        }
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        Vector3f body = session.getPlayer().getPosition().add(0, .6f, 0);
        boolean direct = body.distance(position) < .65f;
        if (direct || world.sphere(position, .24f, null, hit) || position.y < session.getLevel().getSeaLevel()) {
            if (session.isPlaying() && body.distance(position) < BURST + .3f) {
                session.getPlayer().hurt(position);
            }
            session.getEffects().dust(position, 16, 2.4f, PULP);
            session.getEffects().sparks(position, 10, 4, PULP);
            session.getSounds().pitch(Sounds.Id.SPLASH, position, 1.4f);
            remove();
        } else if (time > 6) {
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(new Quaternion().fromAngles(time * 4, time * 2, 0));
    }
}
