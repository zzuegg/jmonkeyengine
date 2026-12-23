package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import org.jmonkeyengine.games.jaime.entity.Puppet;

/** What Big Pinch looks like, and the shell that he leaves behind. */
final class PinchView {

    /** How long the clip Slam takes until the claw hits the ground. */
    private static final float SLAM_HITS = .8f;
    private static final float SPIN_TURN = .7f;                // seconds for one turn in the clip Spin

    private final Puppet puppet;
    private final Spatial model;
    private final Spatial[] worn = new Spatial[3];
    private final Node empty;
    private float walked;

    PinchView(AssetManager assets, Camera camera, Node node) {
        puppet = new Puppet(assets, camera, "BigPinch");
        model = puppet.getModel();
        for (int i = 0; i < worn.length; i++) {
            worn[i] = ((Node) model).getChild("Shell" + i);
        }
        empty = new Node("Empty shell");
        Node other = (Node) puppet.getMember().loadModel(assets);
        empty.attachChild(other.getChild("Shell2"));
        empty.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.attachChild(empty);
    }

    void show(BigPinch pinch, float yaw, float walkedNow, float tpf) {
        BigPinch.Act act = pinch.getAct();
        float at = pinch.getActTime();
        float speed = tpf > 0 ? (walkedNow - walked) / tpf : 0;
        walked = walkedNow;
        switch (act) {
            case WAIT -> {
                puppet.play(pinch.isBare() ? "Flee" : "Idle", .3f);
                puppet.setSpeed(pinch.isBare() ? .5f : 1);
            }
            case STAND -> {
                if (pinch.getSwing() >= 0) {
                    puppet.play("TallSlam", .1f);
                } else if (at > .5f || puppet.isFinished()) {
                    puppet.play("Tall", .2f);
                }
            }
            case STEP, BOWL, SPIN_UP -> walk(speed, "Guard");
            case AIM -> {
                if (at > BigPinch.AIM_TIME + BigPinch.SLAM_TIME - SLAM_HITS) {
                    puppet.play("Slam", .15f);
                } else {
                    walk(speed, "Guard");
                }
            }
            case SLAM -> puppet.play("Slam", .1f);
            case CROUCH -> puppet.play("Tall", .1f);
            case HOP -> puppet.play("Hop", .05f);
            case STUCK -> {
                if (puppet.isFinished() || at > .7f) {
                    puppet.play("Stuck", .1f);
                }
            }
            case SPIN -> {
                puppet.play("Spin", .15f);
                puppet.setSpeed(1.6f * SPIN_TURN);
            }
            case DIZZY -> puppet.play("Dizzy", .15f);
            case CRACK -> puppet.play("Hurt", .08f);
            case POP -> puppet.play("LoseShell", .1f);
            case FLEE -> {
                puppet.play("Flee", .2f);
                puppet.setSpeed(speed > .5f ? Math.min(3, speed / 1.4f) : .5f);
            }
            case BEATEN -> puppet.play("Beaten", .1f);
        }
        boolean naked = pinch.isBare();
        for (int i = 0; i < worn.length; i++) {
            worn[i].setCullHint(!naked && i == Math.min(pinch.getRound(), 3) - 1 ? CullHint.Inherit : CullHint.Always);
        }
        empty.setCullHint(naked ? CullHint.Inherit : CullHint.Always);
        // the clip turns him while he spins
        model.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        float down = act == BigPinch.Act.CROUCH ? .8f + .03f * FastMath.sin(at * 40) : 1;
        model.setLocalScale(1, down, 1);
    }

    private void walk(float speed, String otherwise) {
        if (Math.abs(speed) > .3f) {
            puppet.play("Walk", .2f);
            puppet.setSpeed(Math.min(3, speed / 1.9f));
        } else {
            puppet.play(otherwise, .2f);
        }
    }

    /** @param at relative to him */
    void showShell(Vector3f at) {
        empty.setLocalTranslation(at);
    }
}
