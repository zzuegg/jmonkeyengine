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
 * Puts the feet on uneven ground, such as stairs and slopes. The animations are
 * expected to be made for flat ground at the height of the model's origin.
 *
 * <p>Each leg consists of the foot and the 2 joints above it. If the foot has
 * a joint for the toes, the ground is also checked there. The hips move
 * down until the lower foot reaches the ground, and the other leg bends.
 *
 * <p>Set the weight to 0 while the character is in the air. World Y is up.
 */
public class FootPlacementNode extends IkNode {

    private String hipsJointName;
    private String[] footJointNames;
    private float maxStep = 0.4f;
    private float maxFootAngle = 40f * FastMath.DEG_TO_RAD;
    private float smoothingTime = 0.15f;
    private Vector3f defaultBend = new Vector3f(0f, 0f, 1f);

    private transient GroundProbe probe;
    private transient int hips;
    private transient Foot[] feet;
    /**
     * how far the hips move, in world units
     */
    private transient float hipsOffset;
    private transient float previousOriginHeight;
    private transient boolean restarted;
    private transient ModelPose modelPose = new ModelPose();

    /**
     * Serialization-only. Do not use.
     */
    protected FootPlacementNode() {
    }

    /**
     * Creates a node. It doesn't change anything until it has a probe.
     *
     * @param input the node to adjust (not null, alias created)
     * @param hipsJointName the name of the joint that carries the body and all
     * legs (not null)
     * @param footJointNames the names of the feet, at the ankles (not null)
     */
    public FootPlacementNode(PoseNode input, String hipsJointName, String... footJointNames) {
        super(input);
        this.hipsJointName = hipsJointName;
        this.footJointNames = footJointNames.clone();
    }

    /**
     * Changes how to find the ground. The probe isn't saved with the model, and
     * clones share it.
     *
     * @param probe the probe to use (alias created), or null to return to the
     * animation
     */
    public void setGroundProbe(GroundProbe probe) {
        this.probe = probe;
    }

    /**
     * Changes how much higher or lower than the model's origin the ground may
     * be.
     *
     * @param height the largest difference (in world units, &gt;0, default=0.4)
     */
    public void setMaxStep(float height) {
        if (!(height > 0f)) {
            throw new IllegalArgumentException("The height must be greater than 0.");
        }
        this.maxStep = height;
    }

    /**
     * Limits how far a foot turns to lie flat on a slope.
     *
     * @param radians the largest angle (default=40 degrees)
     */
    public void setMaxFootAngle(float radians) {
        this.maxFootAngle = radians;
    }

    /**
     * Changes how quickly the feet and hips follow the ground.
     *
     * @param seconds about how long it takes to follow a step, or 0 to follow
     * immediately (default=0.15)
     */
    public void setSmoothingTime(float seconds) {
        this.smoothingTime = seconds;
    }

    /**
     * Changes where to bend a leg that is completely straight in the
     * animation.
     *
     * @param direction a direction in the space of the armature (not null,
     * unaffected, default=(0,0,1))
     */
    public void setDefaultBend(Vector3f direction) {
        this.defaultBend = direction.normalize();
    }

    /**
     * Returns how far the hips are currently moved.
     *
     * @return the height in world units, usually negative
     */
    public float getHipsOffset() {
        return hipsOffset;
    }

    /**
     * A probe reads other parts of the scene.
     */
    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == FootPlacementNode.class && probe == null && getInput().canUpdateInParallel();
    }

    @Override
    boolean hasTarget() {
        return probe != null;
    }

    @Override
    protected void bind(AnimationContext context) {
        super.bind(context);
        hips = findJoint(context, hipsJointName);
        feet = new Foot[footJointNames.length];
        ModelPose rest = new ModelPose().use(new Pose(context.getLayout()));
        for (int i = 0; i < feet.length; ++i) {
            int joint = findJoint(context, footJointNames[i]);
            feet[i] = new Foot(new LimbSolver(context.getLayout(), joint), findChild(context.getLayout(), joint));
            rest.getPosition(joint, feet[i].restPosition);
        }
    }

    /**
     * Finds the first joint below another one.
     *
     * @return the index of the joint, or -1 if there is none
     */
    private static int findChild(PoseLayout layout, int joint) {
        for (int i = 0; i < layout.getTargetCount(); ++i) {
            if (layout.getParent(i) == joint) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void restart() {
        restarted = true;
    }

    @Override
    protected void solve(Pose pose, float effect, float tpf) {
        modelPose.use(pose);
        float originHeight = toWorld(Vector3f.ZERO, new Vector3f()).y;
        float follow = restarted ? 1f : ModelPose.follow(tpf, smoothingTime);
        float originMovement = restarted ? 0f : originHeight - previousOriginHeight;
        previousOriginHeight = originHeight;
        restarted = false;

        float lowest = Float.POSITIVE_INFINITY;
        float compensation = 0f;
        for (Foot foot : feet) {
            compensation += findGround(foot, originHeight, originMovement, follow) / feet.length;
            lowest = Math.min(lowest, foot.offset);
        }
        // Without this, both legs would bend when all of the ground is higher.
        float wantedHips = FastMath.clamp(lowest, -maxStep, maxStep);
        hipsOffset = FastMath.clamp(hipsOffset - compensation, -maxStep, maxStep);
        hipsOffset += (wantedHips - hipsOffset) * follow;

        moveHips(hipsOffset * effect);
        for (Foot foot : feet) {
            Vector3f target = foot.worldPosition.add(0f, foot.offset * effect, 0f);
            toArmature(target, target);
            foot.solver.solve(modelPose, target, null, 0f, defaultBend);

            // Turn the foot from flat ground to the real ground.
            ModelPose.scaleAngle(foot.tmpRotation.set(foot.tilt), effect);
            Quaternion toArmature = toArmature(Quaternion.IDENTITY, new Quaternion());
            Quaternion tilt = toArmature.mult(foot.tmpRotation).multLocal(toArmature.inverse());
            modelPose.setRotation(foot.solver.getEnd(), tilt.multLocal(foot.rotation));
        }
    }


    /**
     * Moves the hips up or down in the world.
     */
    private void moveHips(float height) {
        Vector3f origin = toArmature(Vector3f.ZERO, new Vector3f());
        Vector3f offset = toArmature(new Vector3f(0f, height, 0f), new Vector3f()).subtractLocal(origin);
        modelPose.move(hips, offset);
    }

    /**
     * Updates the offset and tilt of a foot.
     *
     * @param originMovement how far the model's origin moved up
     * @return how much of that movement the foot must not follow
     */
    private float findGround(Foot foot, float originHeight, float originMovement, float follow) {
        int joint = foot.solver.getEnd();
        modelPose.getRotation(joint, foot.rotation);
        toWorld(modelPose.getPosition(joint, new Vector3f()), foot.worldPosition);

        float wantedOffset = 0f;
        Vector3f normal = Vector3f.UNIT_Y;
        Vector3f from = new Vector3f(foot.worldPosition.x, originHeight + maxStep, foot.worldPosition.z);
        if (probe != null && probe.findGround(from, 2f * maxStep, foot.point, foot.normal)) {
            wantedOffset = FastMath.clamp(foot.point.y - originHeight, -maxStep, maxStep);
            normal = foot.normal;
            wantedOffset = Math.min(maxStep, wantedOffset + findStepAtToes(foot, originHeight));
        }
        // When the character steps up a stair at once, a foot that stands on the
        // previous one must stay there. In an elevator, it moves along.
        float groundHeight = originHeight + wantedOffset;
        float compensation = originMovement - (groundHeight - foot.groundHeight);
        compensation = FastMath.clamp(compensation, Math.min(0f, originMovement), Math.max(0f, originMovement));
        foot.groundHeight = groundHeight;
        foot.offset = FastMath.clamp(foot.offset - compensation, -maxStep, maxStep);
        foot.offset += (wantedOffset - foot.offset) * follow;

        // A foot in the air keeps the rotation of the animation.
        float restHeight = toWorld(foot.restPosition, new Vector3f()).y - originHeight;
        float lifted = foot.worldPosition.y - originHeight - restHeight;
        float contact = FastMath.clamp(1f - lifted / (0.25f * maxStep), 0f, 1f);
        ModelPose.arc(Vector3f.UNIT_Y, normal, foot.tmpRotation);
        ModelPose.scaleAngle(ModelPose.limitAngle(foot.tmpRotation, maxFootAngle), contact);
        foot.tilt.nlerp(foot.tmpRotation, follow);
        return compensation;
    }

    /**
     * Calculates how much the ground at the toes is above the plane on which
     * the foot stands. Without this, the foot would cut into the edge of the
     * next step before it gets lifted.
     *
     * @return the height in world units (&ge;0)
     */
    private float findStepAtToes(Foot foot, float originHeight) {
        if (foot.toes < 0 || foot.normal.y < 0.1f) {
            return 0f;
        }
        Vector3f toes = toWorld(modelPose.getPosition(foot.toes, new Vector3f()), new Vector3f());
        toes.y = originHeight + maxStep;
        if (!probe.findGround(toes, 2f * maxStep, foot.toePoint, foot.toeNormal)) {
            return 0f;
        }
        float slope = -(foot.normal.x * (toes.x - foot.point.x) + foot.normal.z * (toes.z - foot.point.z))
                / foot.normal.y;
        return Math.max(0f, foot.toePoint.y - foot.point.y - slope);
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        defaultBend = cloner.clone(defaultBend);
        feet = null;
        modelPose = new ModelPose();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(hipsJointName, "hipsJointName", null);
        oc.write(footJointNames, "footJointNames", null);
        oc.write(maxStep, "maxStep", 0.4f);
        oc.write(maxFootAngle, "maxFootAngle", 40f * FastMath.DEG_TO_RAD);
        oc.write(smoothingTime, "smoothingTime", 0.15f);
        oc.write(defaultBend, "defaultBend", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        hipsJointName = ic.readString("hipsJointName", null);
        footJointNames = ic.readStringArray("footJointNames", new String[0]);
        maxStep = ic.readFloat("maxStep", 0.4f);
        maxFootAngle = ic.readFloat("maxFootAngle", 40f * FastMath.DEG_TO_RAD);
        smoothingTime = ic.readFloat("smoothingTime", 0.15f);
        defaultBend = (Vector3f) ic.readSavable("defaultBend", defaultBend);
    }

    private static final class Foot {
        private final LimbSolver solver;
        /**
         * the joint of the toes, or -1 if there is none
         */
        private final int toes;
        /**
         * in the space of the armature
         */
        private final Vector3f restPosition = new Vector3f();
        private final Quaternion rotation = new Quaternion();
        /**
         * where the animation puts the foot, in the world
         */
        private final Vector3f worldPosition = new Vector3f();
        private final Vector3f point = new Vector3f();
        private final Vector3f normal = new Vector3f();
        private final Vector3f toePoint = new Vector3f();
        private final Vector3f toeNormal = new Vector3f();
        /**
         * the smoothed height of the ground, relative to the model's origin
         */
        private float offset;
        /**
         * the height of the ground in the world, at the last update
         */
        private float groundHeight;
        /**
         * the smoothed rotation from flat ground to the real ground
         */
        private final Quaternion tilt = new Quaternion();
        private final Quaternion tmpRotation = new Quaternion();

        private Foot(LimbSolver solver, int toes) {
            this.solver = solver;
            this.toes = toes;
        }
    }
}
