package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** A lantern that came home. It stands on a {@link Stand} or is carried, and pushes the fog back either way. */
final class HarborLantern extends Entity {

    /** In his hands the light reaches less far than on a stand. */
    static final float CARRIED_REACH = 4.6f;
    private static final float DIMMED = .4f;
    private static final float HELD_HEIGHT = 1.75f;
    private static final ColorRGBA FIRE = new ColorRGBA(1, .55f, .22f, 1);

    private final LightField.Light field;
    private final PointLight light;
    private final Vector3f position = new Vector3f();
    private final Vector3f previous = new Vector3f();
    private Stand stand;
    private final int number;
    private boolean held;
    private Wickmoth moth;
    private float time;

    /** @param number which of the great lanterns it is, or -1 for one that belongs to the level and is not remembered */
    HarborLantern(Session session, LightField fields, Stand stand, int number) {
        this.number = number;
        this.stand = stand;
        stand.setLantern(this);
        position.set(stand.top);
        previous.set(position);
        field = fields.add(position, stand.reach);
        field.reach = stand.reach;
        Spatial model = session.getAssets().loadModel("Models/Lantern/Lantern.gltf");
        model.setShadowMode(ShadowMode.Off);                   // it is the light
        node.attachChild(model);
        node.setLocalTranslation(position);
        light = new PointLight(position, FIRE.mult(9), 12);
        session.getScene().addLight(light);
    }

    void pickUp(Session session) {
        held = true;
        stand.setLantern(null);
        if (moth != null) {
            moth.scare(session, position);
        }
        field.wanted = CARRIED_REACH;
        session.getSounds().pitch(Sounds.Id.CHIME, position, 1.2f);
    }

    /** Puts it on a stand, which may also be the one it came from. */
    void place(Session session, Stand to) {
        held = false;
        stand = to;
        stand.setLantern(this);
        field.wanted = stand.reach;
        if (number >= 0 && stand.id != null) {
            session.getProgress().getNotes().put("lantern" + number, stand.id);
        }
        session.getSounds().play(Sounds.Id.CHECKPOINT, stand.top);
        session.getEffects().sparks(stand.top, 24, 4, new ColorRGBA(1, .7f, .3f, 1));
        session.getEffects().ring(stand.top.add(0, -1, 0), 3, 1.2f, new ColorRGBA(1, .8f, .4f, .8f));
    }

    /** It flies home by itself when he falls, sleeps or needs his hands. */
    void goHome(Session session) {
        place(session, stand);
    }

    /** A moth sits on it, or left. Its light is weak meanwhile. */
    void setMoth(Wickmoth moth) {
        this.moth = moth;
        field.wanted = held ? CARRIED_REACH : moth != null ? stand.reach * DIMMED : stand.reach;
    }

    Wickmoth getMoth() {
        return moth;
    }

    Stand getStand() {
        return stand;
    }

    boolean isHeld() {
        return held;
    }

    Vector3f getPosition() {
        return position;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        previous.set(position);
        PlayerBody player = session.getPlayer();
        Vector3f to = held ? player.getPosition().add(0, HELD_HEIGHT, 0) : stand.top;
        // it follows at once in his hands, and flies in a moment to a stand
        float d = position.distance(to);
        float step = held ? Math.max(18 * dt, d - .15f) : Math.max(5, d * 6) * dt;
        if (d <= step) {
            position.set(to);
        } else {
            position.interpolateLocal(to, step / d);
        }
        field.at.set(position);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Vector3f p = new Vector3f().interpolateLocal(previous, position, alpha);
        p.y += held ? 0 : .06f * FastMath.sin(time * 1.6f);
        node.setLocalTranslation(p);
        node.setLocalRotation(new Quaternion().fromAngleAxis(held ? session.getPlayer().getFacing() : time * .5f, Vector3f.UNIT_Y));
        float flicker = 1 + .05f * FastMath.sin(time * 7) + .03f * FastMath.sin(time * 17);
        light.setPosition(p.addLocal(0, .1f, 0));
        light.setColor(FIRE.mult((moth == null ? 9 : 3.5f) * flicker));
        light.setRadius(FastMath.clamp(field.reach * 1.5f, 6, 15));
    }
}
