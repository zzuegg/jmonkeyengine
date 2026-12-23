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
import com.jme3.export.Savable;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Lets joints swing when the character moves, for tails, hair, ears and loose
 * clothing. The joints spring back to the pose of the animation.
 *
 * <p>The result hardly depends on the frame rate, and is stable at any. For
 * parts that should behave differently, use one node for each.
 */
public class SpringNode extends IkNode {

    /**
     * the longest time to simulate (in seconds). After a longer pause, the
     * joints start at the pose of the animation.
     */
    private static final float MAX_TIME = 0.5f;
    /**
     * the approximate length of a simulation step (in seconds)
     */
    private static final float STEP = 1f / 120f;
    private static final int COLLISION_ITERATIONS = 4;

    private String[] startJointNames = new String[0];
    private float frequency = 4f;
    private float damping = 0.5f;
    private float drag = 0.2f;
    private float maxAngle = 45f * FastMath.DEG_TO_RAD;
    private float teleportDistance = 5f;
    private float radius = 0f;
    private Vector3f acceleration = new Vector3f();
    private List<Collider> colliders = new ArrayList<>();

    private transient AnimationContext context;
    private transient Bone[] bones;
    private transient boolean restarted;
    private transient Vector3f previousOrigin = new Vector3f();
    private transient ModelPose modelPose = new ModelPose();
    private transient Transform tmpTransform = new Transform();
    private transient Quaternion rotation = new Quaternion();

    /**
     * Serialization-only. Do not use.
     */
    protected SpringNode() {
    }

    /**
     * Creates a node.
     *
     * @param input the node to adjust (not null, alias created)
     * @param startJointNames the names of the joints that swing, along with all
     * joints below them (not null)
     */
    public SpringNode(PoseNode input, String... startJointNames) {
        super(input);
        this.startJointNames = startJointNames.clone();
    }

    /**
     * Changes how fast the joints swing.
     *
     * @param hertz how often they would swing back and forth in a second
     * (&gt;0, default=4). Stiff parts have a high frequency.
     */
    public void setFrequency(float hertz) {
        if (!(hertz > 0f)) {
            throw new IllegalArgumentException("The frequency must be greater than 0.");
        }
        this.frequency = hertz;
    }

    /**
     * Changes how quickly the joints stop swinging.
     *
     * @param ratio from 0 to swing forever, to 1 to return without swinging to
     * the other side (default=0.5)
     */
    public void setDamping(float ratio) {
        this.damping = FastMath.clamp(ratio, 0f, 1f);
    }

    /**
     * Changes how much the joints trail behind during a steady movement.
     *
     * @param drag from 0 to only react when the speed or direction changes, to
     * 1 for as much air resistance as damping (default=0.2)
     */
    public void setDrag(float drag) {
        this.drag = drag;
    }

    /**
     * Limits how far each joint can turn away from the animation.
     *
     * @param radians the largest angle (default=45 degrees)
     */
    public void setMaxAngle(float radians) {
        this.maxAngle = radians;
    }

    /**
     * Changes from which distance on a movement in one update doesn't make the
     * joints swing, because the character was put somewhere else.
     *
     * @param distance the distance in world units (default=5)
     */
    public void setTeleportDistance(float distance) {
        this.teleportDistance = distance;
    }

    /**
     * Adds a constant pull, such as gravity or wind. Can be changed in each
     * frame. Animations usually include gravity already.
     *
     * @param worldAcceleration the acceleration in world units per second
     * squared (not null, unaffected, default=(0,0,0))
     */
    public void setAcceleration(Vector3f worldAcceleration) {
        acceleration.set(worldAcceleration);
    }

    /**
     * Changes how thick the swinging parts are, to keep them away from the
     * colliders.
     *
     * @param radius the radius in units of the armature (default=0)
     */
    public void setRadius(float radius) {
        this.radius = radius;
    }

    /**
     * Adds a sphere or capsule that the swinging joints can't enter, for
     * example the body.
     *
     * @param jointName the name of the joint that carries the shape (not null)
     * @param start one end of the axis in the space of the joint (not null,
     * unaffected)
     * @param end the other end, or the same position for a sphere (not null,
     * unaffected)
     * @param radius the radius in units of the armature
     */
    public void addCollider(String jointName, Vector3f start, Vector3f end, float radius) {
        Collider collider = new Collider(jointName, start.clone(), end.clone(), radius);
        if (context != null) {
            collider.joint = findJoint(context, jointName);
            restarted = true; // The shape has no previous position yet.
        }
        colliders.add(collider);
    }

    /**
     * Puts the joints back to the pose of the animation at the next update.
     */
    public void resetMotion() {
        restarted = true;
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == SpringNode.class && getInput().canUpdateInParallel();
    }

    @Override
    protected void bind(AnimationContext context) {
        super.bind(context);
        this.context = context;
        PoseLayout layout = context.getLayout();
        ModelPose rest = new ModelPose().use(new Pose(layout));
        boolean[] swinging = new boolean[layout.getTargetCount()];
        for (String name : startJointNames) {
            swinging[findJoint(context, name)] = true;
        }
        List<Bone> list = new ArrayList<>();
        Bone[] closest = new Bone[swinging.length];
        for (int i = 0; i < swinging.length; ++i) { // parents first
            int joint = layout.getUpdateOrder(i);
            int parent = layout.getParent(joint);
            swinging[joint] |= parent >= 0 && swinging[parent];
            if (swinging[joint]) {
                Bone parentBone = parent < 0 ? null : closest[parent];
                Bone bone = createBone(layout, rest, joint, parentBone);
                if (bone == null) {
                    closest[joint] = parentBone;
                } else {
                    closest[joint] = bone;
                    list.add(bone);
                }
            }
        }
        bones = list.toArray(new Bone[0]);
        for (Collider collider : colliders) {
            collider.joint = findJoint(context, collider.jointName);
        }
    }

    /**
     * Creates a bone from a joint to its first child. The last joint gets a
     * bone like the one before.
     *
     * @return a new instance, or null if the bone would have no length
     */
    private static Bone createBone(PoseLayout layout, ModelPose rest, int joint, Bone parentBone) {
        int child = FootPlacementNode.findChild(layout, joint);
        Vector3f tail = new Vector3f();
        if (child < 0) {
            int parent = layout.getParent(joint);
            Vector3f start = rest.getPosition(joint, new Vector3f());
            if (parent >= 0) {
                rest.getPosition(parent, tail).subtractLocal(start).negateLocal().addLocal(start);
            }
            rest.getTransform(joint, new Transform()).transformInverseVector(tail, tail);
            if (!(tail.length() > 1e-6f)) {
                return null;
            }
        }
        return new Bone(joint, child, tail, parentBone);
    }

    @Override
    protected void restart() {
        restarted = true;
    }

    @Override
    protected void solve(Pose pose, float effect, float tpf) {
        modelPose.use(pose);
        Vector3f origin = toWorld(Vector3f.ZERO, new Vector3f());
        if (tpf > MAX_TIME || origin.distance(previousOrigin) > teleportDistance) {
            restarted = true;
        }
        previousOrigin.set(origin);
        for (Collider collider : colliders) {
            modelPose.getTransform(collider.joint, tmpTransform);
            collider.previousStart.set(collider.animatedStart);
            collider.previousEnd.set(collider.animatedEnd);
            toWorld(tmpTransform.transformVector(collider.start, collider.animatedStart), collider.animatedStart);
            toWorld(tmpTransform.transformVector(collider.end, collider.animatedEnd), collider.animatedEnd);
        }

        for (Bone bone : bones) {
            bone.previousStart.set(bone.animatedStart);
            bone.previousEnd.set(bone.animatedEnd);
            toWorld(modelPose.getPosition(bone.joint, bone.animatedStart), bone.animatedStart);
            toWorld(getEnd(bone, bone.animatedEnd), bone.animatedEnd);
            if (tpf > 0f) {
                bone.bodyVelocity.set(bone.animatedEnd).subtractLocal(bone.previousEnd).divideLocal(tpf);
            }
            if (restarted || !Vector3f.isValidVector(bone.position) || !Vector3f.isValidVector(bone.velocity)) {
                bone.position.set(bone.animatedEnd);
                bone.previousStart.set(bone.animatedStart);
                bone.previousEnd.set(bone.animatedEnd);
                bone.previousTarget.set(bone.animatedEnd);
                bone.velocity.set(0f, 0f, 0f);
                bone.bodyVelocity.set(0f, 0f, 0f);
            }
        }
        for (Collider collider : colliders) {
            collider.previousStart.set(restarted ? collider.animatedStart : collider.previousStart);
            collider.previousEnd.set(restarted ? collider.animatedEnd : collider.previousEnd);
        }
        if (restarted) {
            tpf = 0f; // Start at the pose of the animation.
        }
        restarted = false;

        // Small steps of a similar size give similar results at any frame rate.
        int steps = Math.max(1, Math.round(tpf / STEP));
        for (int i = 1; i <= steps; ++i) {
            for (Collider collider : colliders) {
                collider.moveTo((float) i / steps);
            }
            for (Bone bone : bones) {
                simulate(bone, (float) i / steps, tpf / steps);
            }
        }

        Vector3f start = new Vector3f();
        Vector3f end = new Vector3f();
        Vector3f direction = new Vector3f();
        for (Bone bone : bones) {
            // Includes how far the joints above have swung.
            modelPose.getPosition(bone.joint, start);
            getEnd(bone, end).subtractLocal(start);
            toArmature(bone.start, start);
            toArmature(bone.position, direction).subtractLocal(start);
            ModelPose.arc(end, direction, rotation);
            modelPose.rotate(bone.joint, ModelPose.scaleAngle(rotation, effect));
        }
    }

    private Vector3f getEnd(Bone bone, Vector3f store) {
        if (bone.child >= 0) {
            return modelPose.getPosition(bone.child, store);
        }
        return modelPose.getTransform(bone.joint, tmpTransform).transformVector(bone.tail, store);
    }

    /**
     * Simulates a bone for one step, after the bones above it.
     *
     * @param time how much of the animation's movement in this update to use,
     * from 0 to 1
     */
    private void simulate(Bone bone, float time, float tpf) {
        Vector3f start = bone.start;
        Vector3f end = bone.previousEnd.clone().interpolateLocal(bone.animatedEnd, time);
        start.set(bone.previousStart).interpolateLocal(bone.animatedStart, time);
        bone.stepStart.set(start);
        Vector3f animated = end.subtract(start);
        if (bone.parent != null) {
            // Follow the swinging of the bones above.
            start.subtractLocal(bone.parent.stepStart);
            bone.parent.swing.multLocal(start).addLocal(bone.parent.start);
            bone.parent.swing.multLocal(animated);
            bone.swing.set(bone.parent.swing);
        } else {
            bone.swing.loadIdentity();
        }
        if (!(animated.length() > 1e-6f)) {
            bone.position.set(start);
            bone.previousTarget.set(start);
            bone.velocity.set(bone.bodyVelocity);
            return;
        }
        Vector3f target = start.add(animated);
        swing(bone, target, tpf);
        constrain(bone, start, target);
        ModelPose.arc(animated, bone.position.subtract(start), rotation).mult(bone.swing, bone.swing);
    }

    /**
     * Moves the end of a bone like a mass on a spring, using the exact solution
     * for a target that moves at a constant speed during the step.
     */
    private void swing(Bone bone, Vector3f target, float tpf) {
        Vector3f x = bone.position;
        Vector3f v = bone.velocity;
        if (tpf < 1e-6f) {
            x.addLocal(target).subtractLocal(bone.previousTarget);
            bone.previousTarget.set(target);
            return;
        }
        float omega = FastMath.TWO_PI * frequency;
        float dampedOmega = omega * FastMath.sqrt(Math.max(1e-6f, 1f - damping * damping));
        float decay = FastMath.exp(-damping * omega * tpf);
        float cos = FastMath.cos(dampedOmega * tpf);
        float sin = FastMath.sin(dampedOmega * tpf) / dampedOmega;
        for (int i = 0; i < 3; ++i) {
            float targetVelocity = (target.get(i) - bone.previousTarget.get(i)) / tpf;
            // Damp the movement relative to the body, not to the joint above,
            // or else the swinging would grow from joint to joint.
            float dampedVelocity = targetVelocity - (1f - drag) * bone.bodyVelocity.get(i);
            float balance = acceleration.get(i) / (omega * omega) - 2f * damping * dampedVelocity / omega;
            float y = x.get(i) - bone.previousTarget.get(i) - balance;
            float w = v.get(i) - targetVelocity;
            x.set(i, target.get(i) + balance + decay * (y * cos + (w + damping * omega * y) * sin));
            v.set(i, targetVelocity + decay * (w * cos - (omega * omega * y + damping * omega * w) * sin));
        }
        bone.targetVelocity.set(target).subtractLocal(bone.previousTarget).divideLocal(tpf);
        bone.previousTarget.set(target);
    }

    /**
     * Keeps the length of a bone, its largest angle, and its distance from the
     * colliders.
     */
    private void constrain(Bone bone, Vector3f start, Vector3f target) {
        Vector3f x = bone.position;
        Vector3f animated = target.subtract(start);
        float length = animated.length();
        Vector3f direction = x.subtract(start);

        ModelPose.arc(animated, direction, rotation);
        float angle = 2f * FastMath.acos(Math.min(1f, Math.abs(rotation.getW())));
        if (angle > maxAngle) {
            ModelPose.limitAngle(rotation, maxAngle).mult(animated, direction);
            bone.velocity.set(bone.targetVelocity);
        }
        setLength(direction, length, animated);
        start.add(direction, x);

        boolean moved = !colliders.isEmpty();
        for (int i = 0; i < COLLISION_ITERATIONS && moved; ++i) {
            moved = false;
            for (Collider collider : colliders) {
                if (pushOut(collider, bone)) {
                    x.subtract(start, direction);
                    setLength(direction, length, animated);
                    start.add(direction, x);
                    moved = true;
                }
            }
        }

        // The bone doesn't get longer, so movement along it has no effect.
        direction.divideLocal(length);
        float along = bone.velocity.subtract(bone.targetVelocity).dot(direction);
        bone.velocity.subtractLocal(direction.multLocal(along));
    }

    private static void setLength(Vector3f vector, float length, Vector3f fallback) {
        float current = vector.length();
        if (current > 1e-6f * length) {
            vector.multLocal(length / current);
        } else {
            vector.set(fallback);
        }
    }

    private boolean pushOut(Collider collider, Bone bone) {
        Vector3f axis = collider.worldEnd.subtract(collider.worldStart);
        Vector3f outward = bone.position.subtract(collider.worldStart);
        float axisLength = axis.lengthSquared();
        if (axisLength > 0f) {
            float part = FastMath.clamp(outward.dot(axis) / axisLength, 0f, 1f);
            outward.subtractLocal(axis.multLocal(part));
        }
        float distance = outward.length();
        float smallest = (collider.radius + radius) * getArmatureScale();
        if (distance >= smallest || distance < 1e-6f) {
            return false;
        }
        outward.divideLocal(distance);
        bone.position.addLocal(outward.x * (smallest - distance), outward.y * (smallest - distance),
                outward.z * (smallest - distance));
        float inward = bone.velocity.subtract(bone.targetVelocity).dot(outward);
        if (inward < 0f) {
            bone.velocity.subtractLocal(outward.multLocal(inward));
        }
        return true;
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        acceleration = cloner.clone(acceleration);
        List<Collider> originalColliders = colliders;
        colliders = new ArrayList<>();
        for (Collider c : originalColliders) {
            colliders.add(new Collider(c.jointName, c.start.clone(), c.end.clone(), c.radius));
        }
        bones = null;
        context = null;
        previousOrigin = new Vector3f();
        modelPose = new ModelPose();
        tmpTransform = new Transform();
        rotation = new Quaternion();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(startJointNames, "startJointNames", null);
        oc.write(frequency, "frequency", 4f);
        oc.write(damping, "damping", 0.5f);
        oc.write(drag, "drag", 0.2f);
        oc.write(maxAngle, "maxAngle", 45f * FastMath.DEG_TO_RAD);
        oc.write(teleportDistance, "teleportDistance", 5f);
        oc.write(radius, "radius", 0f);
        oc.write(acceleration, "acceleration", null);
        oc.writeSavableArrayList(new ArrayList<>(colliders), "colliders", null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        startJointNames = ic.readStringArray("startJointNames", new String[0]);
        frequency = ic.readFloat("frequency", 4f);
        damping = ic.readFloat("damping", 0.5f);
        drag = ic.readFloat("drag", 0.2f);
        maxAngle = ic.readFloat("maxAngle", 45f * FastMath.DEG_TO_RAD);
        teleportDistance = ic.readFloat("teleportDistance", 5f);
        radius = ic.readFloat("radius", 0f);
        acceleration = (Vector3f) ic.readSavable("acceleration", acceleration);
        colliders = ic.readSavableArrayList("colliders", new ArrayList<>());
    }

    private static final class Bone {
        private final int joint;
        /**
         * the joint at the end, or -1 if there is none
         */
        private final int child;
        /**
         * where the bone ends if there is no child, in the space of the joint
         */
        private final Vector3f tail;
        /**
         * the end of the bone in the world
         */
        private final Vector3f position = new Vector3f();
        private final Vector3f velocity = new Vector3f();
        private final Vector3f previousTarget = new Vector3f();
        private final Vector3f targetVelocity = new Vector3f();
        /**
         * where the animation alone would put the bone, in this update and the
         * one before
         */
        private final Vector3f animatedStart = new Vector3f();
        private final Vector3f animatedEnd = new Vector3f();
        private final Vector3f previousStart = new Vector3f();
        private final Vector3f previousEnd = new Vector3f();
        private final Vector3f bodyVelocity = new Vector3f();
        /**
         * the start in the current step: from the animation, and with swinging
         */
        private final Vector3f stepStart = new Vector3f();
        private final Vector3f start = new Vector3f();
        /**
         * how far this bone and those above have turned away from the animation
         */
        private final Quaternion swing = new Quaternion();
        /**
         * the closest swinging bone above, or null
         */
        private final Bone parent;

        private Bone(int joint, int child, Vector3f tail, Bone parent) {
            this.parent = parent;
            this.joint = joint;
            this.child = child;
            this.tail = tail;
        }
    }

    /**
     * Used internally.
     */
    public static final class Collider implements Savable {
        private String jointName;
        private Vector3f start;
        private Vector3f end;
        private float radius;
        private transient int joint;
        /**
         * the ends in the world, in this update and the one before
         */
        private final transient Vector3f animatedStart = new Vector3f();
        private final transient Vector3f animatedEnd = new Vector3f();
        private final transient Vector3f previousStart = new Vector3f();
        private final transient Vector3f previousEnd = new Vector3f();
        /**
         * the ends in the current step
         */
        private final transient Vector3f worldStart = new Vector3f();
        private final transient Vector3f worldEnd = new Vector3f();

        /**
         * Serialization-only. Do not use.
         */
        protected Collider() {
        }

        private Collider(String jointName, Vector3f start, Vector3f end, float radius) {
            this.jointName = jointName;
            this.start = start;
            this.end = end;
            this.radius = radius;
        }

        private void moveTo(float time) {
            worldStart.set(previousStart).interpolateLocal(animatedStart, time);
            worldEnd.set(previousEnd).interpolateLocal(animatedEnd, time);
        }

        @Override
        public void write(JmeExporter ex) throws IOException {
            OutputCapsule oc = ex.getCapsule(this);
            oc.write(jointName, "jointName", null);
            oc.write(start, "start", null);
            oc.write(end, "end", null);
            oc.write(radius, "radius", 0f);
        }

        @Override
        public void read(JmeImporter im) throws IOException {
            InputCapsule ic = im.getCapsule(this);
            jointName = ic.readString("jointName", null);
            start = (Vector3f) ic.readSavable("start", new Vector3f());
            end = (Vector3f) ic.readSavable("end", new Vector3f());
            radius = ic.readFloat("radius", 0f);
        }
    }
}
