package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.entity.CrabPuppet;

/** What Big Pinch looks like: for now a coconut crab, pulled up to his size. */
final class PinchView {

    private static final Vector3f BIG = new Vector3f(5.6f, 4.3f, 5.6f);
    private static final float SMALL = 1.9f;

    private final CrabPuppet puppet;
    private final Node body;
    private final Spatial shell;
    private final Spatial claw;

    PinchView(AssetManager assets, Node node) {
        puppet = new CrabPuppet(assets);
        body = puppet.getModel();
        claw = body.getChild("ClawR");
        shell = assets.loadModel("Models/Shell/Shell.gltf");
        ((Node) shell).getChild("Solid").removeFromParent();
        shell.setLocalScale(4.85f, 6.4f, 4.85f);
        shell.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(body);
        node.attachChild(shell);
    }

    void show(BigPinch pinch, float yaw, float walked, float t) {
        BigPinch.Act act = pinch.getAct();
        float at = pinch.getActTime();
        boolean naked = act == BigPinch.Act.POP || act == BigPinch.Act.FLEE || act == BigPinch.Act.BEATEN;
        CrabPuppet.Mood mood = switch (act) {
            case WAIT, DIZZY, BEATEN -> CrabPuppet.Mood.TIRED;
            case SPIN_UP, AIM, FLEE, CRACK -> CrabPuppet.Mood.RUSHING;
            default -> CrabPuppet.Mood.ANGRY;
        };
        puppet.show(mood, walked * (naked ? .8f : .3f), t);
        float lean = act == BigPinch.Act.DIZZY ? .10f * FastMath.sin(at * 5) : act == BigPinch.Act.CRACK ? .15f * FastMath.sin(at * 25) : 0;
        float down = act == BigPinch.Act.CROUCH ? .75f + .05f * FastMath.sin(at * 40) : 1;
        boolean high = act == BigPinch.Act.STAND || act == BigPinch.Act.CROUCH || act == BigPinch.Act.HOP;
        body.setLocalRotation(new Quaternion().fromAngles(lean, yaw, 0));
        body.setLocalScale(naked ? new Vector3f(SMALL, SMALL, SMALL) : new Vector3f(BIG.x, BIG.y * down, BIG.z));
        body.setLocalTranslation(0, high ? BigPinch.BELLY * down : 0, 0);
        float swing = switch (act) {
            case AIM -> -1.5f * Math.min(1, at / .4f);
            case SLAM -> -1.5f + 2 * Math.min(1, at / BigPinch.SLAM_TIME);
            case STUCK -> .5f + .05f * FastMath.sin(at * 30);
            case STAND -> -1.2f + 1.7f * Math.max(0, 1 - at * 3);
            default -> Float.NaN;
        };
        boolean slams = !Float.isNaN(swing);
        if (slams) {
            claw.setLocalRotation(new Quaternion().fromAngles(swing, -.25f, 0));
        }
        claw.setLocalScale(slams ? 1.5f : 1);
    }

    /** @param at relative to him */
    void showShell(BigPinch pinch, Vector3f at, float yaw) {
        boolean empty = pinch.getAct() == BigPinch.Act.FLEE || pinch.getAct() == BigPinch.Act.BEATEN;
        shell.setCullHint(empty ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        shell.setLocalTranslation(at);
    }
}
