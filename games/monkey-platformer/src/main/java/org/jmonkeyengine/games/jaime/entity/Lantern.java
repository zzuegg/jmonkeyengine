package org.jmonkeyengine.games.jaime.entity;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;

/** What it is all about: a lost sky lantern. */
public final class Lantern extends Entity {

    private final String id;
    private final String title;
    private final Vector3f home;
    private final PointLight light;
    private float time;
    private float takenTime = -1;

    public Lantern(Session session, String id, String title, Vector3f at) {
        this.id = id;
        this.title = title;
        home = at.clone();
        Spatial model = session.getAssets().loadModel("Models/Lantern/Lantern.gltf");
        model.setShadowMode(ShadowMode.Cast);
        node.attachChild(model);
        node.setLocalTranslation(at);
        light = new PointLight(at, new ColorRGBA(1, .55f, .22f, 1).multLocal(5), 7);
        session.getScene().addLight(light);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (takenTime >= 0) {
            takenTime += dt;
            return;
        }
        Vector3f p = session.getPlayer().getPosition();
        float dx = p.x - home.x;
        float dz = p.z - home.z;
        float dy = p.y + .6f - home.y;
        if (session.isPlaying() && dx * dx + dz * dz < 1 && Math.abs(dy) < 1.15f) {
            takenTime = 0;
            session.collectLantern(this);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f at = new Vector3f(home.x, home.y + .12f * FastMath.sin(time * 1.5f), home.z);
        float spin = time * .7f;
        float scale = 1;
        if (takenTime >= 0) {
            // rises above his raised hands, then flies away into the sky
            Vector3f p = session.getPlayer().getPosition();
            float t = FastMath.clamp(takenTime / .5f, 0, 1);
            t = t * t * (3 - 2 * t);
            at.interpolateLocal(new Vector3f(p.x, p.y + 1.95f, p.z), t);
            if (takenTime > 2.1f) {
                float up = takenTime - 2.1f;
                at.y += up * up * 5;
                scale = Math.max(.01f, 1 - up * .5f);
            }
            spin += takenTime * 3;
        }
        node.setLocalTranslation(at);
        node.setLocalRotation(new Quaternion().fromAngleAxis(spin, Vector3f.UNIT_Y));
        node.setLocalScale(scale);
        light.setPosition(at);
    }

    @Override
    public void remove() {
        super.remove();
        light.setColor(ColorRGBA.Black);
    }

    public PointLight getLight() {
        return light;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }
}
