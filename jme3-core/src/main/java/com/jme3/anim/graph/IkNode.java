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
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Set;

/**
 * A node that adjusts the pose of another one to the surroundings, usually with
 * inverse kinematics.
 *
 * <p>Targets are in world coordinates. If the graph has root motion, put these
 * nodes on top of everything else.
 */
public abstract class IkNode extends PoseNode {

    private PoseNode input;
    private float weight = 1f;
    private float fadeTime = 0.2f;

    private transient float currentWeight;
    private transient boolean started;
    /**
     * true if the last evaluation adjusted the pose
     */
    private transient boolean solving;
    /**
     * the time since the last evaluation (in seconds)
     */
    private transient float elapsed;
    /**
     * how the armature is placed in the world
     */
    private transient Transform armatureToWorld = new Transform();

    /**
     * Serialization-only. Do not use.
     */
    protected IkNode() {
    }

    /**
     * Creates a node.
     *
     * @param input the node to adjust (not null, alias created)
     */
    protected IkNode(PoseNode input) {
        if (input == null) {
            throw new IllegalArgumentException("The input can't be null.");
        }
        this.input = input;
    }

    /**
     * Returns the node that is adjusted.
     *
     * @return the pre-existing instance (not null)
     */
    public PoseNode getInput() {
        return input;
    }

    /**
     * Changes how much the pose is adjusted. Changes during playback fade in
     * and out.
     *
     * @param weight 0 for not at all, 1 for completely (default)
     */
    public void setWeight(float weight) {
        this.weight = weight;
    }

    /**
     * Returns how much the pose is to be adjusted.
     *
     * @return the weight, from 0 to 1
     */
    public float getWeight() {
        return weight;
    }

    /**
     * Returns how much the pose is adjusted at the moment, while fading.
     *
     * @return the weight, from 0 to 1
     */
    public float getCurrentWeight() {
        return currentWeight;
    }

    /**
     * Changes how long it takes to fade in or out.
     *
     * @param seconds the time in seconds, or 0 to change immediately
     * (default=0.2)
     */
    public void setFadeTime(float seconds) {
        this.fadeTime = seconds;
    }

    /**
     * Adjusts a pose.
     *
     * @param pose the pose to adjust (not null, modified)
     * @param effect how much to adjust it, more than 0 and up to 1
     * @param tpf the time since the last adjustment (in seconds)
     */
    protected abstract void solve(Pose pose, float effect, float tpf);

    /**
     * Forgets everything that is remembered for smooth changes. Invoked before
     * the first adjustment, and before the next one after the weight was 0.
     */
    protected abstract void restart();

    /**
     * Tests whether there is anything to adjust to. If not, the node fades
     * out.
     */
    boolean hasTarget() {
        return true;
    }

    /**
     * Finds a joint, or throws an exception if it doesn't exist.
     */
    static int findJoint(AnimationContext context, String name) {
        int result = context.getLayout().indexOf(name);
        if (result < 0) {
            throw new IllegalArgumentException("Cannot find joint " + name);
        }
        return result;
    }

    /**
     * Converts a position from the world to the armature.
     */
    Vector3f toArmature(Vector3f world, Vector3f store) {
        return armatureToWorld.transformInverseVector(world, store);
    }

    /**
     * Converts a position from the armature to the world.
     */
    Vector3f toWorld(Vector3f position, Vector3f store) {
        return armatureToWorld.transformVector(position, store);
    }

    /**
     * Converts a rotation from the world to the armature.
     */
    Quaternion toArmature(Quaternion world, Quaternion store) {
        return armatureToWorld.getRotation().inverse().mult(world, store);
    }

    /**
     * Returns the size of the armature in the world.
     */
    float getArmatureScale() {
        Vector3f scale = armatureToWorld.getScale();
        return (Math.abs(scale.x) + Math.abs(scale.y) + Math.abs(scale.z)) / 3f;
    }

    @Override
    protected void bind(AnimationContext context) {
        input.bind(context);
        started = false;
        solving = false;
    }

    @Override
    protected void collectClips(Set<String> store) {
        input.collectClips(store);
    }

    @Override
    protected void reset() {
        input.reset();
        started = false;
        solving = false;
    }

    @Override
    protected void update(AnimationContext context, float tpf, float nodeWeight) {
        input.update(context, tpf, nodeWeight);
        float target = hasTarget() ? weight : 0f;
        if (!started || fadeTime <= 0f) {
            currentWeight = target;
        } else {
            float step = context.getFrameTime() / fadeTime;
            currentWeight += Math.max(-step, Math.min(step, target - currentWeight));
        }
        started = true;
        elapsed += context.getFrameTime();
    }

    @Override
    protected void evaluate(AnimationContext context, Pose store) {
        input.evaluate(context, store);
        context.getArmatureToWorld(store, armatureToWorld);
        Vector3f scale = armatureToWorld.getScale();
        boolean isVisible = scale.x != 0f && scale.y != 0f && scale.z != 0f;
        if (currentWeight <= 0f || !isVisible) {
            solving = false;
        } else {
            if (!solving) {
                restart();
            }
            solving = true;
            // smooth start and end
            float effect = currentWeight * currentWeight * (3f - 2f * currentWeight);
            solve(store, effect, elapsed);
        }
        elapsed = 0f;
    }

    @Override
    protected float getDuration() {
        return input.getDuration();
    }

    @Override
    protected float getProgress() {
        return input.getProgress();
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        input = cloner.clone(input);
        armatureToWorld = new Transform();
        started = false;
        solving = false;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(input, "input", null);
        oc.write(weight, "weight", 1f);
        oc.write(fadeTime, "fadeTime", 0.2f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        input = (PoseNode) ic.readSavable("input", null);
        weight = ic.readFloat("weight", 1f);
        fadeTime = ic.readFloat("fadeTime", 0.2f);
    }
}
