/*
 * Copyright (c) 2009-2022 jMonkeyEngine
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
package com.jme3.anim;

import com.jme3.anim.tween.action.Action;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.tween.action.ClipAction;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.scene.Spatial;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.JmeCloneable;
import java.io.IOException;

/**
 * A named portion of an AnimComposer that can run (at most) one Action at a
 * time.
 *
 * <p>A composer with multiple layers can run multiple actions simultaneously.
 * For instance, one layer could run a "wave" action on the model's upper body
 * while another ran a "walk" action on the model's lower body.
 *
 * <p>A layer cannot be shared between multiple composers.
 *
 * <p>Animation time may advance at a different rate from application time,
 * based on speedup factors in the composer and the current Action.
 */
public class AnimLayer implements JmeCloneable, Savable {
    /**
     * The Action currently running on this layer, or null if none.
     */
    private Action currentAction;
    /**
     * The name of Action currently running on this layer, or null if none.
     */
    private String currentActionName;
    /**
     * Counts the calls that set the current Action.
     */
    private int startCount;
    /**
     * The latest tracks that {@link #movesOnlyJoints(AnimClip)} looked at.
     */
    private transient AnimTrack<?>[] checkedTracks;
    private transient boolean onlyJoints;
    
    /**
     * Limits the portion of the model animated by this layer. If null, this
     * layer can animate the entire model.
     */
    private AnimationMask mask;
    /**
     * The current animation time, in scaled seconds. Always non-negative.
     */
    private double time;
    /**
     * The software object (such as an AnimEvent) that currently controls this
     * layer, or null if unknown.
     */
    private Object manager;
    /**
     * The name of this layer.
     */
    private String name;

    private boolean loop = true;
    
    /**
    * For serialization only. Do not use.
    */
    protected AnimLayer() {
        
    }

    /**
     * Instantiates a layer without a manager or a current Action, owned by the
     * specified composer.
     *
     * @param name the layer name (not null)
     * @param mask the AnimationMask (alias created) or null to allow this layer
     *     to animate the entire model
     */
    AnimLayer(String name, AnimationMask mask) {
        assert name != null;
        this.name = name;

        this.mask = mask;
    }

    /**
     * Returns the Action that's currently running.
     *
     * @return the pre-existing instance, or null if none
     */
    public Action getCurrentAction() {
        return currentAction;
    }

    /**
     * Returns the name of the Action that's currently running.
     *
     * @return the pre-existing instance, or null if none
     */
    public String getCurrentActionName() {
        return currentActionName;
    }

    /**
     * Returns the current manager.
     *
     * @return the pre-existing object (such as an AnimEvent) or null for
     *     unknown
     */
    public Object getManager() {
        return manager;
    }

    /**
     * Returns the animation mask.
     *
     * @return the pre-existing instance, or null if this layer can animate the
     *     entire model
     */
    public AnimationMask getMask() {
        return mask;
    }

    /**
     * Returns the layer name.
     *
     * @return the name of this layer
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the animation time, in scaled seconds.
     *
     * @return the current animation time (not negative)
     */
    public double getTime() {
        return time;
    }

    /**
     * Runs the specified Action, starting from time = 0. This cancels any
     * Action previously running on this layer. By default Action will loop.
     *
     * @param actionToRun the Action to run (alias created) or null for no
     *     action
     */
    public void setCurrentAction(Action actionToRun) {
        this.setCurrentAction(null, actionToRun);
    }

    /**
     * Runs the specified Action, starting from time = 0. This cancels any
     * Action previously running on this layer. By default Action will loop.
     *
     * @param actionName the Action name or null for no action name
     * @param actionToRun the Action to run (alias created) or null for no
     *     action
     */
    public void setCurrentAction(String actionName, Action actionToRun) {
        this.setCurrentAction(actionName, actionToRun, true);
    }

    /**
     * Runs the specified Action, starting from time = 0. This cancels any
     * Action previously running on this layer.
     *
     * @param actionName the Action name or null for no action name
     * @param actionToRun the Action to run (alias created) or null for no
     *     action
     * @param loop true if Action must loop. If it is false, Action will be
     *     removed after finished running
     */
    public void setCurrentAction(String actionName, Action actionToRun, boolean loop) {
        this.time = 0.0;
        this.currentAction = actionToRun;
        this.startCount++;
        this.currentActionName = actionName;
        this.loop = loop;
    }

    /**
     * Assigns the specified manager. This cancels any manager previously
     * assigned.
     *
     * @param manager the desired manager (such as an AnimEvent, alias created)
     *     or null for unknown manager
     */
    public void setManager(Object manager) {
        this.manager = manager;
    }

    /**
     * Changes the animation time, wrapping the specified time to fit the
     * current Action. An Action must be running.
     *
     * @param animationTime the desired time (in scaled seconds)
     */
    public void setTime(double animationTime) {
        double length = currentAction.getLength();
        if (animationTime >= 0.0) {
            time = animationTime % length;
        } else {
            time = (animationTime % length) + length;
        }
    }

    /**
     * @return True if the Action will keep looping after it is done playing,
     * otherwise, returns false
     */
    public boolean isLooping() {
        return loop;
    }

    /**
     * Sets the looping mode for this layer. The default is true.
     *
     * @param loop True if the action should keep looping after it is done
     * playing
     */
    public void setLooping(boolean loop) {
        this.loop = loop;
    }

    /**
     * Tests whether {@link #update(float, float)} only modifies joints and the
     * given branch of the scene.
     *
     * @param model the topmost spatial that may be modified
     */
    boolean canUpdateInParallel(Spatial model) {
        if (currentAction == null) {
            return true;
        }
        boolean isMaskKnown = mask == null
                || mask.getClass() == ArmatureMask.class
                || mask.getClass() == SingleLayerInfluenceMask.class;
        return isMaskKnown && currentAction.canInterpolateInParallel(model);
    }

    /**
     * Updates the animation time and the current Action during a
     * controlUpdate().
     *
     * @param appDeltaTimeInSeconds the amount application time to advance the
     *     current Action, in seconds
     * @param globalSpeed the global speed applied to all layers.
     * @param clipsApplied false to leave the joints alone while a clip runs
     */
    void update(float appDeltaTimeInSeconds, float globalSpeed, boolean clipsApplied) {
        Action action = currentAction;
        if (action == null) {
            return;
        }

        double speedup = action.getSpeed() * globalSpeed;
        double scaledDeltaTime = speedup * appDeltaTimeInSeconds;
        time += scaledDeltaTime;

        // wrap negative times to the [0, length] range:
        if (time < 0.0) {
            double length = action.getLength();
            time = (time % length + length) % length;
        }

        // update the current Action, filtered by this layer's mask:
        action.setMask(mask);
        int startCountBefore = startCount;
        boolean running;
        if (clipsApplied || action.getClass() != ClipAction.class) {
            running = action.interpolate(time);
        } else if (movesOnlyJoints(((ClipAction) action).getAnimClip())) {
            running = time < action.getLength();
        } else {
            action.setMask(new NoJointsMask(mask));
            running = action.interpolate(time);
        }
        action.setMask(null);

        if (startCount != startCountBefore) {
            // A callback tween started an Action, maybe the same one again.
            return;
        }

        if (!running) { // went past the end of the current Action
            double length = action.getLength();
            if (loop && action instanceof BlendableAction && length > 0.0) {
                // Carry the overshoot into the next cycle, so that the
                // duration of a loop doesn't depend on the frame rate.
                // Other actions may contain tweens that need to restart at 0.
                time %= length;
            } else {
                time = 0.0;
            }
            if (!loop) {
                // Clear the current action
                setCurrentAction(null);
            }
        }
    }

    /**
     * Converts this shallow-cloned layer into a deep-cloned one, using the
     * specified Cloner and original to resolve copied fields.
     *
     * <p>The clone's current Action gets nulled out. Its manager and mask get
     * aliased to the original's manager and mask.
     *
     * @param cloner the Cloner that's cloning this layer (not null)
     * @param original the instance from which this layer was shallow-cloned
     *     (not null, unaffected)
     */
    @Override
    public void cloneFields(Cloner cloner, Object original) {
        currentAction = null;
        currentActionName = null;
    }

    @Override
    public Object jmeClone() {
        try {
            AnimLayer clone = (AnimLayer) super.clone();
            return clone;
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError();
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(name, "name", null);
        if (mask instanceof Savable) {
            oc.write((Savable) mask, "mask", null);
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        name = ic.readString("name", null);
        mask = (AnimationMask) ic.readSavable("mask", null);
    }

    private boolean movesOnlyJoints(AnimClip clip) {
        AnimTrack<?>[] tracks = clip.getTracks();
        if (tracks != checkedTracks) {
            checkedTracks = tracks;
            onlyJoints = true;
            for (AnimTrack<?> track : tracks) {
                if (!(track instanceof TransformTrack) || !(((TransformTrack) track).getTarget() instanceof Joint)) {
                    onlyJoints = false;
                }
            }
        }
        return onlyJoints;
    }

    /**
     * Excludes all joints, and what another mask excludes.
     */
    private static final class NoJointsMask implements AnimationMask {

        private final AnimationMask mask;

        NoJointsMask(AnimationMask mask) {
            this.mask = mask;
        }

        @Override
        public boolean contains(Object target) {
            return !(target instanceof Joint) && (mask == null || mask.contains(target));
        }
    }
}
