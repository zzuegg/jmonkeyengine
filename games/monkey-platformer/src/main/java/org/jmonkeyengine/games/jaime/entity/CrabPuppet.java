package org.jmonkeyengine.games.jaime.entity;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

/** Moves the legs, claws and eyes of the coconut crab and its relatives. */
public final class CrabPuppet {

    /** How it feels, which shows in the claws and eyes. */
    public enum Mood { CALM, ANGRY, RUSHING, TIRED }

    private final Node model;
    private final Node body;
    private final Vector3f bodyRest;
    private final Spatial[] legs = new Spatial[6];
    private final Spatial[] claws = new Spatial[2];
    private final Spatial[] jaws = new Spatial[2];
    private final Spatial[] eyes = new Spatial[2];

    public CrabPuppet(AssetManager assets) {
        model = (Node) assets.loadModel("Models/Creatures/Crab/Crab.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        body = (Node) model.getChild("Body");
        bodyRest = body.getLocalTranslation().clone();
        for (int s = 0; s < 2; s++) {
            String side = s == 0 ? "L" : "R";
            claws[s] = model.getChild("Claw" + side);
            jaws[s] = model.getChild("Claw" + side + "Jaw");
            eyes[s] = model.getChild("Eye" + side);
            for (int i = 0; i < 3; i++) {
                legs[s * 3 + i] = model.getChild("Leg" + side + i);
            }
        }
    }

    /**
     * Poses the model for one picture.
     *
     * @param walked how far it has walked in all
     * @param t the time of the level
     */
    public void show(Mood mood, float walked, float t) {
        boolean angry = mood == Mood.RUSHING || mood == Mood.ANGRY;
        float pace = walked * (mood == Mood.RUSHING ? 5 : 9);
        for (int i = 0; i < 6; i++) {
            float ph = pace + i * 2.1f;
            float side = i < 3 ? 1 : -1;
            legs[i].setLocalRotation(new Quaternion().fromAngles(0, .35f * FastMath.sin(ph), side * .28f * Math.max(0, FastMath.cos(ph))));
        }
        float bob = mood == Mood.TIRED ? .02f * FastMath.sin(t * 9) - .06f : .025f * FastMath.sin(pace * 2);
        body.setLocalTranslation(bodyRest.x, bodyRest.y + bob, bodyRest.z);
        body.setLocalRotation(new Quaternion().fromAngles(mood == Mood.RUSHING ? -.16f : 0, 0, .06f * FastMath.sin(pace)));
        for (int s = 0; s < 2; s++) {
            float side = s == 0 ? 1 : -1;
            float raise = angry ? -.75f + .2f * FastMath.sin(t * 14 + s) : mood == Mood.TIRED ? .25f : -.1f + .07f * FastMath.sin(t * 2 + s);
            claws[s].setLocalRotation(new Quaternion().fromAngles(raise, side * -.25f, 0));
            float snap = angry ? .35f + .35f * FastMath.sin(t * 22 + s * 2) : .12f;
            jaws[s].setLocalRotation(new Quaternion().fromAngles(snap, 0, 0));
            eyes[s].setLocalRotation(new Quaternion().fromAngles(.08f * FastMath.sin(t * 1.7f + s), 0,
                    side * (mood == Mood.TIRED ? -.35f : -.05f + .06f * FastMath.sin(t * 2.3f + s))));
        }
    }

    /** Holds both claws up over the shell, to carry something there. Call it after {@link #show}. */
    public void raiseClaws() {
        for (int s = 0; s < 2; s++) {
            claws[s].setLocalRotation(new Quaternion().fromAngles(-1.5f, s == 0 ? .2f : -.2f, 0));
        }
    }

    public Node getModel() {
        return model;
    }

    /** The part that carries the shell, for things that it wears. */
    public Node getBody() {
        return body;
    }
}
