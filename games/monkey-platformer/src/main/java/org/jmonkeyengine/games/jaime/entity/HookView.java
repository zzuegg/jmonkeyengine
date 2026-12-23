package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Hook;

/** A brass ring that lights up when the Tail Hook can reach it. */
public final class HookView extends Entity {

    private final Hook hook;
    private final Quaternion q = new Quaternion();
    private float time;
    private float ready;
    private boolean told;

    public HookView(Session session, Hook hook) {
        this.hook = hook;
        Spatial model = session.getAssets().loadModel("Models/HookRing/HookRing.gltf");
        model.setShadowMode(ShadowMode.Cast);
        node.attachChild(model);
        node.setLocalTranslation(hook.position);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        PlayerBody player = session.getPlayer();
        if (!told && session.isPlaying() && !player.getAbilities().contains(Ability.TAIL_HOOK)
                && player.getPosition().distance(hook.position) < hook.reach) {
            told = true;
            session.tellAboutHooks();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        PlayerBody player = session.getPlayer();
        boolean aimed = player.getHook() == hook || player.findHook() == hook;
        ready += ((aimed ? 1 : 0) - ready) * Math.min(1, 10 * tpf);
        node.setLocalTranslation(new Vector3f(hook.position));
        node.setLocalRotation(q.fromAngles(0, time * (.4f + 2.6f * ready), 0));
        node.setLocalScale(1 + ready * (.22f + .06f * FastMath.sin(time * 9)));
    }
}
