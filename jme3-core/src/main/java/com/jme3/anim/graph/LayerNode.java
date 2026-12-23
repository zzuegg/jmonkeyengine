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

import com.jme3.anim.AnimationMask;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Set;

/**
 * Puts a second node on top of another one, for example to wave with one arm
 * while walking. The upper node either replaces the lower one, or only adds its
 * movement to it. Several layers can be stacked by using a LayerNode as the
 * base of the next one.
 */
public class LayerNode extends PoseNode {

    private PoseNode base;
    private PoseNode overlay;
    private float weight = 1f;
    private String weightParameterName;
    private float fadeTime = 0f;
    private boolean additive = false;
    private String referenceClipName;
    private AnimationMask animationMask;
    private String maskJointName;
    private int maskFeather;

    private transient AnimationParameter weightParameter;
    private transient float currentWeight;
    private transient boolean started;
    private transient PoseMask mask;
    private transient Pose reference;

    /**
     * Serialization-only. Do not use.
     */
    protected LayerNode() {
    }

    /**
     * Creates a layer that replaces the lower node completely. Use the setters
     * to change that.
     *
     * @param base the lower node (not null, alias created)
     * @param overlay the upper node (not null, alias created)
     */
    public LayerNode(PoseNode base, PoseNode overlay) {
        this.base = base;
        this.overlay = overlay;
    }

    /**
     * Restricts the upper node to some joints.
     *
     * @param mask the joints to affect (alias created), or null for all of
     * them. Must be Savable to save the model.
     * @return this
     */
    public LayerNode setMask(AnimationMask mask) {
        this.animationMask = mask;
        this.maskJointName = null;
        return this;
    }

    /**
     * Restricts the upper node to a joint and everything below it.
     *
     * @param jointName the name of the first joint (not null)
     * @param featherJoints over how many levels of joints the effect builds up,
     * to avoid a hard seam, or 0 to start with the full effect
     * @return this
     */
    public LayerNode setMask(String jointName, int featherJoints) {
        this.maskJointName = jointName;
        this.maskFeather = featherJoints;
        this.animationMask = null;
        return this;
    }

    /**
     * Changes how much the upper node affects the result. Can be changed
     * during playback.
     *
     * @param weight 0 for not at all, 1 for completely (default)
     * @return this
     */
    public LayerNode setWeight(float weight) {
        this.weight = weight;
        this.weightParameterName = null;
        this.weightParameter = null;
        return this;
    }

    /**
     * Lets a parameter decide how much the upper node affects the result.
     *
     * @param parameterName the name of the parameter (not null)
     * @return this
     */
    public LayerNode setWeightParameter(String parameterName) {
        this.weightParameterName = parameterName;
        this.weightParameter = null;
        return this;
    }

    /**
     * Makes the layer fade in and out when its weight changes.
     *
     * @param seconds how long it takes from 0 to 1, or 0 to change immediately
     * (default)
     * @return this
     */
    public LayerNode setFadeTime(float seconds) {
        this.fadeTime = seconds;
        return this;
    }

    /**
     * Adds the movement of the upper node to the lower one, instead of
     * replacing it. The movement is the difference from the first frame of a
     * reference clip.
     *
     * @param referenceClipName the name of the clip. This is often the clip of
     * the upper node itself, or null to use the rest pose of the model.
     * @return this
     */
    public LayerNode setAdditive(String referenceClipName) {
        this.additive = true;
        this.referenceClipName = referenceClipName;
        return this;
    }

    /**
     * Returns the current effect of the upper node, including fading.
     *
     * @return the weight, from 0 to 1
     */
    public float getCurrentWeight() {
        return currentWeight;
    }

    @Override
    protected void bind(AnimationContext context) {
        base.bind(context);
        overlay.bind(context);
        weightParameter = weightParameterName == null ? null : context.getParameter(weightParameterName);

        PoseLayout layout = context.getLayout();
        if (maskJointName != null) {
            mask = new PoseMask(layout).setBranch(maskJointName, 1f, maskFeather);
        } else {
            mask = animationMask == null ? null : new PoseMask(layout, animationMask);
        }

        reference = null;
        if (additive) {
            reference = new Pose(layout);
            if (referenceClipName != null) {
                ClipNode clip = new ClipNode(referenceClipName);
                clip.bind(context);
                clip.sample(context, 0.0, reference);
            }
        }
        started = false;
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == LayerNode.class && base.canUpdateInParallel() && overlay.canUpdateInParallel();
    }

    @Override
    protected void collectClips(Set<String> store) {
        base.collectClips(store);
        overlay.collectClips(store);
        if (additive && referenceClipName != null) {
            store.add(referenceClipName);
        }
    }

    @Override
    protected void reset() {
        base.reset();
        overlay.reset();
        started = false;
    }

    @Override
    protected void update(AnimationContext context, float tpf, float nodeWeight) {
        float target = weightParameterName == null ? weight : getParameter(context).get();
        if (!started || fadeTime <= 0f) {
            currentWeight = target;
        } else {
            float step = tpf / fadeTime;
            currentWeight += Math.max(-step, Math.min(step, target - currentWeight));
        }
        started = true;

        base.update(context, tpf, nodeWeight);
        overlay.update(context, tpf, nodeWeight * currentWeight);
    }

    private AnimationParameter getParameter(AnimationContext context) {
        if (weightParameter == null) {
            weightParameter = context.getParameter(weightParameterName);
        }
        return weightParameter;
    }

    @Override
    protected void evaluate(AnimationContext context, Pose store) {
        if (currentWeight >= 1f && !additive && mask == null) {
            overlay.evaluate(context, store);
            return;
        }
        base.evaluate(context, store);
        if (currentWeight <= 0f) {
            return;
        }

        Pose pose = context.acquirePose();
        overlay.evaluate(context, pose);
        if (additive) {
            pose.subtract(reference);
            store.add(pose, currentWeight, mask);
        } else if (mask == null) {
            store.blend(pose, currentWeight);
        } else {
            store.blend(pose, currentWeight, mask);
        }
        context.releasePose(pose);
    }

    @Override
    protected float getDuration() {
        return base.getDuration();
    }

    @Override
    protected float getProgress() {
        return base.getProgress();
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        base = cloner.clone(base);
        overlay = cloner.clone(overlay);
        // Masks refer to joints by their id, so clones can share them.
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(base, "base", null);
        oc.write(overlay, "overlay", null);
        oc.write(weight, "weight", 1f);
        oc.write(weightParameterName, "weightParameterName", null);
        oc.write(fadeTime, "fadeTime", 0f);
        oc.write(additive, "additive", false);
        oc.write(referenceClipName, "referenceClipName", null);
        if (animationMask != null && !(animationMask instanceof Savable)) {
            throw new IOException("The mask of a LayerNode can't be saved, because "
                    + animationMask.getClass().getName() + " isn't Savable.");
        }
        oc.write((Savable) animationMask, "animationMask", null);
        oc.write(maskJointName, "maskJointName", null);
        oc.write(maskFeather, "maskFeather", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        base = (PoseNode) ic.readSavable("base", null);
        overlay = (PoseNode) ic.readSavable("overlay", null);
        weight = ic.readFloat("weight", 1f);
        weightParameterName = ic.readString("weightParameterName", null);
        fadeTime = ic.readFloat("fadeTime", 0f);
        additive = ic.readBoolean("additive", false);
        referenceClipName = ic.readString("referenceClipName", null);
        animationMask = (AnimationMask) ic.readSavable("animationMask", null);
        maskJointName = ic.readString("maskJointName", null);
        maskFeather = ic.readInt("maskFeather", 0);
    }
}
