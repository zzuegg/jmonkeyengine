package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

/** Copies how Jaime holds himself into numbers, and from there into a double. */
final class Pose {

    private static final int PER_JOINT = 10;

    private final Armature armature;
    private final Node lean;

    /** @param view a node like that of PlayerView, with the model below a node called "Lean" */
    Pose(Node view) {
        lean = (Node) view.getChild("Lean");
        armature = skin(view).getArmature();
    }

    static SkinningControl skin(Spatial model) {
        SkinningControl[] found = new SkinningControl[1];
        model.depthFirstTraversal(s -> {
            if (s.getControl(SkinningControl.class) != null) {
                found[0] = s.getControl(SkinningControl.class);
            }
        });
        return found[0];
    }

    float[] read() {
        float[] out = new float[(armature.getJointCount() + 1) * PER_JOINT];
        put(out, 0, lean.getLocalTranslation(), lean.getLocalRotation(), lean.getLocalScale());
        for (int i = 0; i < armature.getJointCount(); i++) {
            Joint j = armature.getJoint(i);
            put(out, (i + 1) * PER_JOINT, j.getLocalTranslation(), j.getLocalRotation(), j.getLocalScale());
        }
        return out;
    }

    private static void put(float[] out, int at, Vector3f p, Quaternion q, Vector3f s) {
        out[at] = p.x;
        out[at + 1] = p.y;
        out[at + 2] = p.z;
        out[at + 3] = q.getX();
        out[at + 4] = q.getY();
        out[at + 5] = q.getZ();
        out[at + 6] = q.getW();
        out[at + 7] = s.x;
        out[at + 8] = s.y;
        out[at + 9] = s.z;
    }

    void write(float[] in) {
        Vector3f p = new Vector3f();
        Quaternion q = new Quaternion();
        Vector3f s = new Vector3f();
        take(in, 0, p, q, s);
        lean.setLocalRotation(q);
        for (int i = 0; i < armature.getJointCount(); i++) {
            take(in, (i + 1) * PER_JOINT, p, q, s);
            Joint j = armature.getJoint(i);
            j.setLocalTranslation(p);
            j.setLocalRotation(q);
            j.setLocalScale(s);
        }
    }

    private static void take(float[] in, int at, Vector3f p, Quaternion q, Vector3f s) {
        p.set(in[at], in[at + 1], in[at + 2]);
        q.set(in[at + 3], in[at + 4], in[at + 5], in[at + 6]);
        s.set(in[at + 7], in[at + 8], in[at + 9]);
    }
}
