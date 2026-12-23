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
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Arrays;

/**
 * Turns the head toward a position, and joints below it, such as the neck and
 * the spine, a part of the way.
 */
public class LookAtNode extends IkNode {

    private String[] jointNames = new String[0];
    private float[] shares = new float[0];
    private Vector3f target;
    private Vector3f forward = new Vector3f(0f, 0f, 1f);
    private float maxAngle = 80f * FastMath.DEG_TO_RAD;
    private float smoothingTime = 0.3f;

    private transient int[] joints;
    /**
     * the direction in which the last joint looks, in its own space
     */
    private transient Vector3f localForward;
    /**
     * the smoothed turn away from the direction of the animation
     */
    private transient Quaternion turn = new Quaternion();
    private transient boolean restarted;
    private transient ModelPose modelPose = new ModelPose();
    private transient Vector3f goal = new Vector3f();
    private transient Vector3f position = new Vector3f();
    private transient Vector3f direction = new Vector3f();
    private transient Quaternion rotation = new Quaternion();

    /**
     * Serialization-only. Do not use.
     */
    protected LookAtNode() {
    }

    /**
     * Creates a node without a target, which doesn't change anything yet.
     *
     * @param input the node to adjust (not null, alias created)
     * @param headJointName the name of the joint that should look at the target
     * (not null)
     */
    public LookAtNode(PoseNode input, String headJointName) {
        super(input);
        jointNames = new String[]{headJointName};
        shares = new float[]{1f};
    }

    /**
     * Adds a joint that helps the head to turn. Add the joint closest to the
     * head first.
     *
     * @param jointName the name of a joint above the previous one in the
     * hierarchy, for example the neck (not null)
     * @param share how much this joint turns, compared to 1 for the head
     * @return this
     */
    public LookAtNode addHelper(String jointName, float share) {
        jointNames = Arrays.copyOf(jointNames, jointNames.length + 1);
        jointNames[jointNames.length - 1] = jointName;
        shares = Arrays.copyOf(shares, shares.length + 1);
        shares[shares.length - 1] = share;
        return this;
    }

    /**
     * Changes where to look. Can be changed in each frame.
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
     * Changes the direction in which the model looks in its rest pose.
     *
     * @param direction a direction in the space of the armature (not null,
     * unaffected, default=(0,0,1))
     */
    public void setForward(Vector3f direction) {
        this.forward = direction.normalize();
    }

    /**
     * Limits how far the character can look away from the direction of the
     * animation.
     *
     * @param radians the largest angle (default=80 degrees)
     */
    public void setMaxAngle(float radians) {
        this.maxAngle = radians;
    }

    /**
     * Changes how quickly the head follows the target.
     *
     * @param seconds about how long it takes to turn, or 0 to follow
     * immediately (default=0.3)
     */
    public void setSmoothingTime(float seconds) {
        this.smoothingTime = seconds;
    }

    @Override
    boolean hasTarget() {
        return target != null;
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == LookAtNode.class && getInput().canUpdateInParallel();
    }

    @Override
    protected void bind(AnimationContext context) {
        super.bind(context);
        joints = new int[jointNames.length];
        for (int i = 0; i < joints.length; ++i) {
            joints[i] = findJoint(context, jointNames[i]);
        }
        ModelPose rest = new ModelPose().use(new Pose(context.getLayout()));
        localForward = rest.getRotation(joints[0], new Quaternion()).inverseLocal().mult(forward);
    }

    @Override
    protected void restart() {
        turn.loadIdentity();
        restarted = true;
    }

    @Override
    protected void solve(Pose pose, float effect, float tpf) {
        modelPose.use(pose);
        modelPose.getPosition(joints[0], position);
        modelPose.getRotation(joints[0], rotation).mult(localForward, direction);
        Vector3f toTarget = toArmature(goal, new Vector3f()).subtractLocal(position);
        if (Vector3f.isValidVector(toTarget) && toTarget.lengthSquared() > 1e-8f) {
            Quaternion wanted = ModelPose.limitAngle(ModelPose.arc(direction, toTarget, rotation), maxAngle);
            // The weight fades in at the start, so there is no need to turn slowly.
            turn.nlerp(wanted, restarted ? 1f : ModelPose.follow(tpf, smoothingTime));
            restarted = false;
        }
        // Where to look now, starting from the direction of the animation.
        Vector3f wantedDirection = ModelPose.scaleAngle(rotation.set(turn), effect).mult(direction);

        float remainingShares = 0f;
        for (float share : shares) {
            remainingShares += share;
        }
        for (int i = joints.length - 1; i >= 0; --i) {
            modelPose.getRotation(joints[0], rotation).mult(localForward, direction);
            ModelPose.arc(direction, wantedDirection, rotation);
            // The head comes last and does everything that remains.
            float part = i == 0 ? 1f : shares[i] / remainingShares;
            modelPose.rotate(joints[i], ModelPose.scaleAngle(rotation, part));
            remainingShares -= shares[i];
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        target = cloner.clone(target);
        forward = cloner.clone(forward);
        joints = null;
        turn = new Quaternion();
        modelPose = new ModelPose();
        goal = goal.clone();
        position = new Vector3f();
        direction = new Vector3f();
        rotation = new Quaternion();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(jointNames, "jointNames", null);
        oc.write(shares, "shares", null);
        oc.write(forward, "forward", null);
        oc.write(maxAngle, "maxAngle", 80f * FastMath.DEG_TO_RAD);
        oc.write(smoothingTime, "smoothingTime", 0.3f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        jointNames = ic.readStringArray("jointNames", new String[0]);
        shares = ic.readFloatArray("shares", new float[0]);
        forward = (Vector3f) ic.readSavable("forward", forward);
        maxAngle = ic.readFloat("maxAngle", 80f * FastMath.DEG_TO_RAD);
        smoothingTime = ic.readFloat("smoothingTime", 0.3f);
    }
}
