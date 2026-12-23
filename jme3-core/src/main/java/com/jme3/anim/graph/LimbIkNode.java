/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.anim.graph;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Moves the end of an arm or leg to a position, for example a hand to a door
 * handle. The limb consists of the joint at the end and the 2 joints above it.
 */
public class LimbIkNode extends IkNode {

    private String endJointName;
    private Vector3f target;
    private Quaternion targetRotation;
    private Vector3f pole;
    private Vector3f defaultBend = new Vector3f(0f, 0f, 1f);

    /**
     * the last settings while there was a target, for fading out
     */
    private transient Vector3f usedPole;
    private transient Quaternion usedRotation;
    private transient LimbSolver solver;
    private transient ModelPose modelPose = new ModelPose();
    private transient Vector3f goal = new Vector3f();
    private transient Vector3f animated = new Vector3f();
    private transient Vector3f localPole = new Vector3f();
    private transient Quaternion endRotation = new Quaternion();
    private transient Quaternion goalRotation = new Quaternion();

    /**
     * Serialization-only. Do not use.
     */
    protected LimbIkNode() {
    }

    /**
     * Creates a node without a target, which doesn't change anything yet.
     *
     * @param input the node to adjust (not null, alias created)
     * @param endJointName the name of the joint at the end of the limb, for
     * example the hand (not null)
     */
    public LimbIkNode(PoseNode input, String endJointName) {
        super(input);
        this.endJointName = endJointName;
    }

    /**
     * Changes where the end of the limb should be. Can be changed in each
     * frame.
     *
     * @param worldPosition the position in the world (unaffected), or null to
     * return to the animation
     */
    public void setTarget(Vector3f worldPosition) {
        if (worldPosition == null) {
            target = null;
        } else {
            target = worldPosition.clone();
            goal.set(worldPosition); // used while fading out
        }
    }

    /**
     * Changes how the end of the limb should be turned.
     *
     * @param worldRotation the rotation in the world (unaffected), or null to
     * keep the rotation of the animation (default)
     */
    public void setTargetRotation(Quaternion worldRotation) {
        this.targetRotation = worldRotation == null ? null : worldRotation.clone();
    }

    /**
     * Changes to which side the knee or elbow points.
     *
     * @param worldPosition a position toward which to bend the limb
     * (unaffected), or null to bend it as in the animation (default)
     */
    public void setPole(Vector3f worldPosition) {
        this.pole = worldPosition == null ? null : worldPosition.clone();
    }

    /**
     * Changes where to bend a limb that is completely straight in the
     * animation. A knee bends forward, and an elbow backward.
     *
     * @param direction a direction in the space of the armature (not null,
     * unaffected, default=(0,0,1))
     */
    public void setDefaultBend(Vector3f direction) {
        this.defaultBend = direction.normalize();
    }

    @Override
    boolean hasTarget() {
        return target != null;
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == LimbIkNode.class && getInput().canUpdateInParallel();
    }

    @Override
    protected void bind(AnimationContext context) {
        super.bind(context);
        solver = new LimbSolver(context.getLayout(), findJoint(context, endJointName));
    }

    @Override
    protected void restart() {
        // nothing to forget
    }

    @Override
    protected void solve(Pose pose, float effect, float tpf) {
        modelPose.use(pose);
        int end = solver.getEnd();
        modelPose.getRotation(end, endRotation);
        modelPose.getPosition(end, animated);

        Vector3f position = toArmature(goal, new Vector3f());
        position.interpolateLocal(animated, 1f - effect);
        if (target != null) {
            usedPole = pole;
            usedRotation = targetRotation;
        }
        solver.solve(modelPose, position, usedPole == null ? null : toArmature(usedPole, localPole),
                effect, defaultBend);

        if (usedRotation != null) {
            toArmature(usedRotation, goalRotation);
            endRotation.nlerp(goalRotation, effect);
        }
        modelPose.setRotation(end, endRotation);
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        target = cloner.clone(target);
        targetRotation = cloner.clone(targetRotation);
        pole = cloner.clone(pole);
        defaultBend = cloner.clone(defaultBend);
        usedPole = null;
        usedRotation = null;
        solver = null;
        modelPose = new ModelPose();
        goal = goal.clone();
        animated = new Vector3f();
        localPole = new Vector3f();
        endRotation = new Quaternion();
        goalRotation = new Quaternion();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(endJointName, "endJointName", null);
        oc.write(defaultBend, "defaultBend", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        endJointName = ic.readString("endJointName", null);
        defaultBend = (Vector3f) ic.readSavable("defaultBend", defaultBend);
    }
}
