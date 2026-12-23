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

/**
 * Bends a chain of any number of joints, such as a tail, a tentacle or a spine,
 * so that its end reaches a position. For arms and legs, use
 * {@link LimbIkNode}.
 */
public class ChainIkNode extends IkNode {

    private String startJointName;
    private String endJointName;
    private int iterations = 10;
    private Vector3f target;

    /**
     * from the start of the chain to its end
     */
    private transient int[] joints;
    private transient Vector3f[] positions;
    private transient float[] lengths;
    private transient ModelPose modelPose = new ModelPose();
    private transient Vector3f goal = new Vector3f();
    private transient Quaternion rotation = new Quaternion();

    /**
     * Serialization-only. Do not use.
     */
    protected ChainIkNode() {
    }

    /**
     * Creates a node without a target, which doesn't change anything yet.
     *
     * @param input the node to adjust (not null, alias created)
     * @param startJointName the name of the first joint that turns (not null)
     * @param endJointName the name of the joint that should reach the target,
     * somewhere below the first one (not null)
     */
    public ChainIkNode(PoseNode input, String startJointName, String endJointName) {
        super(input);
        this.startJointName = startJointName;
        this.endJointName = endJointName;
    }

    /**
     * Changes where the end of the chain should be. Can be changed in each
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
     * Changes how precisely the chain reaches the target.
     *
     * @param count how often to improve the result in each frame (&ge;1,
     * default=10)
     */
    public void setIterations(int count) {
        this.iterations = count;
    }

    @Override
    boolean hasTarget() {
        return target != null;
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == ChainIkNode.class && getInput().canUpdateInParallel();
    }

    @Override
    protected void bind(AnimationContext context) {
        super.bind(context);
        PoseLayout layout = context.getLayout();
        int start = findJoint(context, startJointName);
        int end = findJoint(context, endJointName);
        int count = 1;
        for (int joint = end; joint != start; joint = layout.getParent(joint)) {
            if (joint < 0) {
                throw new IllegalArgumentException(endJointName + " isn't below " + startJointName);
            }
            ++count;
        }
        joints = new int[count];
        positions = new Vector3f[count];
        lengths = new float[count];
        int joint = end;
        for (int i = count - 1; i >= 0; --i) {
            joints[i] = joint;
            positions[i] = new Vector3f();
            joint = layout.getParent(joint);
        }
    }

    @Override
    protected void restart() {
        // nothing to forget
    }

    @Override
    protected void solve(Pose pose, float effect, float tpf) {
        modelPose.use(pose);
        int last = joints.length - 1;
        float totalLength = 0f;
        for (int i = 0; i <= last; ++i) {
            modelPose.getPosition(joints[i], positions[i]);
            if (i > 0) {
                lengths[i] = positions[i].distance(positions[i - 1]);
                totalLength += lengths[i];
            }
        }
        if (!(totalLength > 0f)) {
            return;
        }
        Vector3f wanted = toArmature(goal, new Vector3f());
        wanted.interpolateLocal(positions[last], 1f - effect);
        Vector3f root = positions[0].clone();
        float tolerance = 1e-4f * totalLength;
        if (positions[last].distance(wanted) <= tolerance) {
            return;
        }
        leaveStraightLine(root, wanted, totalLength);

        // FABRIK: drag the chain to the target and back to its root, in turns.
        for (int n = 0; n < iterations && positions[last].distance(wanted) > tolerance; ++n) {
            positions[last].set(wanted);
            for (int i = last - 1; i >= 0; --i) {
                keepDistance(positions[i + 1], positions[i], lengths[i + 1]);
            }
            positions[0].set(root);
            for (int i = 1; i <= last; ++i) {
                keepDistance(positions[i - 1], positions[i], lengths[i]);
            }
        }

        // Turn the joints so that the next one gets to its position.
        Vector3f here = new Vector3f();
        Vector3f next = new Vector3f();
        for (int i = 0; i < last; ++i) {
            modelPose.getPosition(joints[i], here);
            modelPose.getPosition(joints[i + 1], next).subtractLocal(here);
            Vector3f direction = positions[i + 1].subtract(here);
            modelPose.rotate(joints[i], ModelPose.arc(next, direction, rotation));
        }
    }

    /**
     * A straight chain that points at the target, or away from it, can't
     * decide where to bend. Move its middle aside a little.
     */
    private void leaveStraightLine(Vector3f root, Vector3f wanted, float totalLength) {
        Vector3f axis = wanted.subtract(root);
        if (axis.length() < 1e-6f * totalLength) {
            axis.set(positions[positions.length - 1]).subtractLocal(root);
        }
        float slack = totalLength - wanted.distance(root);
        if (slack <= 0f) {
            return; // It stays straight.
        }
        axis.normalizeLocal();
        float aside = 0f;
        for (Vector3f position : positions) {
            aside = Math.max(aside, position.subtract(root).crossLocal(axis).length());
        }
        if (aside < 1e-3f * totalLength) {
            Vector3f side = axis.cross(Math.abs(axis.y) < 0.9f ? Vector3f.UNIT_Y : Vector3f.UNIT_X);
            side.normalizeLocal().multLocal(Math.min(0.01f * totalLength, 0.5f * FastMath.sqrt(slack * totalLength)));
            for (int i = 1; i < positions.length - 1; ++i) {
                positions[i].addLocal(side);
            }
        }
    }

    /**
     * Moves a position along the line to a fixed one.
     */
    private static void keepDistance(Vector3f fixed, Vector3f moved, float length) {
        moved.subtractLocal(fixed);
        float distance = moved.length();
        if (distance > 0f) {
            moved.multLocal(length / distance);
        }
        moved.addLocal(fixed);
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        target = cloner.clone(target);
        joints = null;
        positions = null;
        lengths = null;
        modelPose = new ModelPose();
        goal = goal.clone();
        rotation = new Quaternion();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(startJointName, "startJointName", null);
        oc.write(endJointName, "endJointName", null);
        oc.write(iterations, "iterations", 10);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        startJointName = ic.readString("startJointName", null);
        endJointName = ic.readString("endJointName", null);
        iterations = ic.readInt("iterations", 10);
    }
}
