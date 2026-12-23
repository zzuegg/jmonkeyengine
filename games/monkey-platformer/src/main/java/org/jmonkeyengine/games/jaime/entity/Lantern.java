package org.jmonkeyengine.games.jaime.entity;

import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;

/** What it is all about: a lost sky lantern. */
public final class Lantern extends Entity {

    private static final ColorRGBA LIGHT = new ColorRGBA(5, 2.75f, 1.1f, 1);

    private final String id;
    private final String title;
    private final String group;
    private final boolean known;
    private boolean hidden;
    private final Vector3f home;
    private final PointLight light;
    private float time;
    private float takenTime = -1;
    private float shownSize = 1;

    /** @param group the quest that has to be complete before the lantern appears, or null */
    public Lantern(Session session, String id, String title, String group, Vector3f at) {
        this.group = group;
        this.id = id;
        this.title = title;
        home = at.clone();
        Spatial model = session.getAssets().loadModel("Models/Lantern/Lantern.gltf");
        known = session.isFound(id);
        if (known) {
            putOut(model);
        }
        model.setShadowMode(ShadowMode.Cast);
        node.attachChild(model);
        node.setLocalTranslation(at);
        light = new PointLight(at, LIGHT, 7);
        hidden = group != null;
        if (!hidden && !known) {
            session.getScene().addLight(light);
        }
    }

    /** One that was found on an earlier visit is only a pale memory of itself. It can be found again. */
    private static void putOut(Spatial model) {
        model.breadthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geometry) {
                Material pale = geometry.getMaterial().clone();
                pale.setColor("BaseColor", new ColorRGBA(.45f, .75f, 1, 1));
                pale.setColor("Emissive", new ColorRGBA(.05f, .12f, .2f, 1));
                geometry.setMaterial(pale);
            }
        });
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (hidden) {
            if (!session.getQuests().isComplete(group)) {
                return;
            }
            hidden = false;
            if (!known) {
                session.getScene().addLight(light);       // not before, because every light costs time
            }
            time = 0;
            session.getSounds().play(Sounds.Id.CHECKPOINT, session.getPlayer().getPosition());
            session.getEffects().sparks(home, 40, 5, new ColorRGBA(1, .7f, .3f, 1));
        }
        if (takenTime >= 0) {
            takenTime += dt;
            return;
        }
        Vector3f p = session.getPlayer().getPosition();
        float dx = p.x - home.x;
        float dz = p.z - home.z;
        boolean tiny = session.getPlayer().isTiny();
        float dy = p.y + (tiny ? .1f : .6f) - home.y;
        float reach = tiny ? .45f : 1;
        if (session.isPlaying() && dx * dx + dz * dz < reach * reach && Math.abs(dy) < (tiny ? .7f : 1.15f)
                && !isBehindWall(session.getLevel().getWorld(), p, tiny ? .1f : .6f, home)) {
            takenTime = 0;
            session.collectLantern(this);
        }
    }

    /** Nobody reaches through walls: whether something solid is between the chest of Jaime and a lantern. */
    public static boolean isBehindWall(CollisionWorld world, Vector3f feet, float chest, Vector3f lantern) {
        Vector3f from = feet.add(0, chest, 0);
        Vector3f way = lantern.subtract(from);
        float distance = way.length();
        return distance > .3f && world.ray(from, way.divideLocal(distance), distance - .25f, new CollisionWorld.Hit());
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f at = new Vector3f(home.x, home.y + .12f * FastMath.sin(time * 1.5f), home.z);
        float spin = time * .7f;
        // half as big for tiny Jaime, or the camera behind him would end up inside
        shownSize += ((session.getPlayer().isTiny() ? .5f : 1) - shownSize) * Math.min(1, 6 * tpf);
        float scale = shownSize;
        if (takenTime >= 0) {
            // rises above his raised hands, then flies away into the sky
            Vector3f p = session.getPlayer().getPosition();
            float t = FastMath.clamp(takenTime / .5f, 0, 1);
            t = t * t * (3 - 2 * t);
            float size = session.getPlayer().isTiny() ? session.getPlayer().getSize() : 1;
            at.interpolateLocal(new Vector3f(p.x, p.y + 1.95f * size, p.z), t);
            scale = shownSize + (Math.min(1, size * 1.5f) - shownSize) * t;
            if (takenTime > 2.1f) {
                float up = takenTime - 2.1f;
                at.y += up * up * 5;
                scale *= Math.max(.01f, 1 - up * .5f);
            }
            spin += takenTime * 3;
        }
        node.setCullHint(hidden ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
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
