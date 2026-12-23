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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.tween.action.ClipAction;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Transform;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.control.Control;
import com.jme3.scene.control.ParallelControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Animates a model with a graph of nodes that play and mix its clips. Use it
 * instead of the actions of the model's {@link AnimComposer}, from which it
 * gets the clips:
 *
 * <pre>{@code
 * StateMachineNode states = new StateMachineNode()
 *         .addState("move", new BlendSpace1D("speed")
 *                 .add(0f, "Idle").add(1.5f, "Walk").add(5f, "Run"))
 *         .addState("jump", "Jump", false);
 * states.addTransition("move", "jump", 0.1f).when("jump");
 * states.addTransition("jump", "move", 0.2f);
 *
 * AnimationGraphControl animation = new AnimationGraphControl(states);
 * model.addControl(animation);
 *
 * animation.setParameter("speed", velocity.length());
 * animation.trigger("jump");
 * }</pre>
 *
 * <p>The clips may belong to the spatial of this control or to anything below
 * it. While this control is enabled, the AnimComposer shouldn't run any
 * actions.
 *
 * <p>Controls that change joints afterwards, such as ragdolls, must be added
 * after this one, and before the {@link SkinningControl} if possible.
 */
public class AnimationGraphControl extends AbstractControl implements ParallelControl {

    private PoseNode root;
    private String rootMotionJoint;
    private boolean verticalRootMotion = false;
    private boolean applyingRootMotion = true;
    private float speed = 1f;

    private Map<String, AnimationParameter> parameters = new LinkedHashMap<>();
    private List<AnimationEventListener> listeners = new CopyOnWriteArrayList<>();
    private Transform rootMotion = new Transform();
    /**
     * how animated spatials and morph targets were before the first update
     */
    private Map<HasLocalTransform, Transform> restSpatials = new IdentityHashMap<>();
    private Map<Geometry, float[]> restWeights = new IdentityHashMap<>();
    /**
     * the properties that clips have changed, such as colors, and their values
     * from before
     */
    private List<PropertySlot> propertySlots = new ArrayList<>();

    /**
     * null until the graph is bound to the model
     */
    private AnimationContext context;
    private Pose pose;
    private SkinningControl skinningControl;
    /**
     * the clips, to find out what they animate
     */
    private List<ClipAction> clipActions = new ArrayList<>();

    /**
     * Serialization-only. Do not use.
     */
    protected AnimationGraphControl() {
    }

    /**
     * Creates a control.
     *
     * @param root the node that calculates the final pose (not null, alias
     * created)
     */
    public AnimationGraphControl(PoseNode root) {
        setRoot(root);
    }

    /**
     * Returns the node that calculates the final pose.
     *
     * @return the pre-existing instance (not null)
     */
    public PoseNode getRoot() {
        return root;
    }

    /**
     * Replaces the graph.
     *
     * @param root the node that calculates the final pose (not null, alias
     * created)
     */
    public final void setRoot(PoseNode root) {
        if (root == null) {
            throw new IllegalArgumentException("The root can't be null.");
        }
        this.root = root;
        invalidate();
    }

    /**
     * Restarts the graph at the next update and looks up its clips, joints and
     * parameters again. Must be invoked after adding nodes to a graph that is
     * already playing, or clips to the model.
     */
    public final void invalidate() {
        context = null;
    }

    /**
     * Finds or creates a parameter. The returned object can be kept, which
     * saves looking it up in each frame.
     *
     * @param name the name of the parameter (not null)
     * @return the pre-existing or new instance (not null)
     */
    public AnimationParameter getParameter(String name) {
        return parameters.computeIfAbsent(name, AnimationParameter::new);
    }

    /**
     * Changes a parameter.
     *
     * @param name the name of the parameter (not null)
     * @param value the desired value
     */
    public void setParameter(String name, float value) {
        getParameter(name).set(value);
    }

    /**
     * Changes a yes-or-no parameter.
     *
     * @param name the name of the parameter (not null)
     * @param value the desired value
     */
    public void setParameter(String name, boolean value) {
        getParameter(name).set(value);
    }

    /**
     * Sets a parameter until a transition uses it.
     *
     * @param name the name of the parameter (not null)
     */
    public void trigger(String name) {
        getParameter(name).trigger();
    }

    /**
     * Changes the speed of all animations.
     *
     * @param speed the desired speed (&ge;0), 1 for normal speed (default). To
     * play a clip backward, use {@link ClipNode#setSpeed(float)}.
     */
    public void setSpeed(float speed) {
        if (!(speed >= 0f)) {
            throw new IllegalArgumentException("The speed can't be negative.");
        }
        this.speed = speed;
    }

    /**
     * Returns the speed of all animations.
     *
     * @return the speed, 1 for normal speed
     */
    public float getSpeed() {
        return speed;
    }

    /**
     * Moves the character by the movement in its clips, so that its feet don't
     * slide. The horizontal movement and the turning around the Y axis are
     * taken from one joint. The Y axis is that of this control's spatial.
     *
     * @param jointName the name of the joint, usually the root of the armature
     * or the hips, or null to disable root motion (default)
     * @param vertical true to also take movement along the Y axis, for example
     * for climbing
     */
    public void setRootMotion(String jointName, boolean vertical) {
        this.rootMotionJoint = jointName;
        this.verticalRootMotion = vertical;
        invalidate();
    }

    /**
     * Selects whether root motion moves the spatial. Disable this to move the
     * character in another way, such as with physics, using
     * {@link #getRootMotion(Transform)}.
     *
     * @param apply true to move the spatial (default), false to leave it alone
     */
    public void setApplyingRootMotion(boolean apply) {
        this.applyingRootMotion = apply;
    }

    /**
     * Tests whether root motion moves the spatial.
     *
     * @return true if it does
     */
    public boolean isApplyingRootMotion() {
        return applyingRootMotion;
    }

    /**
     * Returns the root motion of the last update.
     *
     * @param store storage for the result, or null for a new instance
     * @return how far the character moved and turned, relative to where it was
     * before (either store or a new instance)
     */
    public Transform getRootMotion(Transform store) {
        Transform result = store == null ? new Transform() : store;
        return result.set(rootMotion);
    }

    /**
     * Adds a listener for the events in clips.
     *
     * @param listener the listener to add (not null, alias created)
     */
    public void addListener(AnimationEventListener listener) {
        listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener to remove
     */
    public void removeListener(AnimationEventListener listener) {
        listeners.remove(listener);
    }

    /**
     * Returns the last pose, for example to inspect it.
     *
     * @return the pre-existing instance, or null before the first update
     */
    public Pose getPose() {
        return pose;
    }

    @Override
    public void setSpatial(Spatial spatial) {
        super.setSpatial(spatial);
        invalidate();
    }

    private void bind() {
        Map<String, AnimClip> clips = new LinkedHashMap<>();
        skinningControl = null;
        collect(spatial, clips);
        Armature armature = skinningControl == null ? null : skinningControl.getArmature();
        // Leave alone what is animated only by clips that aren't used here.
        Set<String> usedClips = new HashSet<>();
        root.collectClips(usedClips);
        clips.keySet().retainAll(usedClips);
        clipActions.clear();
        for (AnimClip clip : clips.values()) {
            clipActions.add(new ClipAction(clip));
        }
        PoseLayout layout = new PoseLayout(armature, clips.values(), restSpatials, restWeights);
        for (PropertySlot old : propertySlots) {
            PropertySlot slot = PropertySlot.find(layout.getPropertySlots(), old.getProperty());
            if (slot == null) {
                old.restore();
            } else {
                slot.continueFrom(old);
            }
        }
        propertySlots = layout.getPropertySlots();
        layout.updateRestProperties();

        AnimationContext.RootMotionSettings settings = null;
        if (rootMotionJoint != null) {
            if (armature == null) {
                throw new IllegalStateException("Root motion needs a model with a SkinningControl.");
            }
            Transform armatureToSpatial = new Transform();
            for (Spatial s = skinningControl.getSpatial(); s != spatial; s = s.getParent()) {
                armatureToSpatial.combineWithParent(s.getLocalTransform());
            }
            settings = new AnimationContext.RootMotionSettings(
                    layout, rootMotionJoint, verticalRootMotion, armatureToSpatial);
        }

        AnimationContext newContext = new AnimationContext(layout, clips, parameters, settings);
        root.bind(newContext);
        pose = new Pose(layout);
        context = newContext;
    }

    /**
     * Finds the clips and the armature. The ones closest to the top win.
     */
    private void collect(Spatial from, Map<String, AnimClip> clips) {
        AnimComposer composer = from.getControl(AnimComposer.class);
        if (composer != null) {
            for (AnimClip clip : composer.getAnimClips()) {
                clips.putIfAbsent(clip.getName(), clip);
            }
        }
        if (skinningControl == null) {
            skinningControl = from.getControl(SkinningControl.class);
        }
        if (from instanceof Node) {
            for (Spatial child : ((Node) from).getChildren()) {
                collect(child, clips);
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>This is the case unless there are listeners, or nodes that use other
     * parts of the scene.
     */
    @Override
    public boolean canUpdateInParallel() {
        if (getClass() != AnimationGraphControl.class || context == null
                || !listeners.isEmpty() || !root.canUpdateInParallel()) {
            return false;
        }
        if (!(spatial instanceof Node) && isAfterSkinning()) {
            return false; // Objects attached to joints aren't below a geometry.
        }
        for (ClipAction action : clipActions) {
            if (!action.canInterpolateInParallel(spatial)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void controlUpdate(float tpf) {
        if (context == null) {
            bind();
        }
        Spatial armatureSpatial = skinningControl == null ? spatial : skinningControl.getSpatial();
        boolean moving = applyingRootMotion && rootMotionJoint != null;
        context.setPlacement(spatial, armatureSpatial, moving);
        context.setFrameTime(tpf);
        root.update(context, tpf * speed, 1f);
        context.getLayout().updateRestProperties();
        root.evaluate(context, pose);
        context.getLayout().apply(pose);
        pose.getRootMotion(rootMotion);
        if (moving) {
            Transform local = spatial.getLocalTransform().clone();
            AnimationContext.applyRootMotion(rootMotion, local);
            spatial.setLocalTransform(local);
        }
        if (isAfterSkinning()) {
            // Without this, the mesh would be one frame late.
            skinningControl.getArmature().update();
        }
        context.deliverEvents(this, listeners);
    }

    /**
     * Tests whether the SkinningControl gets updated before this control.
     */
    private boolean isAfterSkinning() {
        if (skinningControl == null || skinningControl.getSpatial() != spatial) {
            return false; // Children are updated later.
        }
        for (int i = 0; i < spatial.getNumControls(); ++i) {
            Control control = spatial.getControl(i);
            if (control == skinningControl) {
                return true;
            } else if (control == this) {
                return false;
            }
        }
        return false;
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // do nothing
    }

    /**
     * Copies this control along with its graph. The copy starts at the
     * beginning, has its own parameters, and has no listeners.
     */
    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        root = cloner.clone(root);
        rootMotion = new Transform();
        listeners = new CopyOnWriteArrayList<>();
        context = null;
        clipActions = new ArrayList<>();
        pose = null;
        skinningControl = null;
        Map<String, AnimationParameter> originalParameters = parameters;
        parameters = new LinkedHashMap<>();
        for (AnimationParameter parameter : originalParameters.values()) {
            getParameter(parameter.getName()).copyFrom(parameter);
        }

        Map<HasLocalTransform, Transform> originalSpatials = restSpatials;
        restSpatials = new IdentityHashMap<>();
        for (Map.Entry<HasLocalTransform, Transform> entry : originalSpatials.entrySet()) {
            restSpatials.put(cloner.clone(entry.getKey()), entry.getValue().clone());
        }
        Map<Geometry, float[]> originalWeights = restWeights;
        restWeights = new IdentityHashMap<>();
        for (Map.Entry<Geometry, float[]> entry : originalWeights.entrySet()) {
            restWeights.put(cloner.clone(entry.getKey()), entry.getValue().clone());
        }
        List<PropertySlot> originalSlots = propertySlots;
        propertySlots = new ArrayList<>();
        for (PropertySlot slot : originalSlots) {
            if (slot.isActive()) {
                propertySlots.add(PropertySlot.createActive(cloner.clone(slot.getProperty()), slot.getRest()));
            }
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(root, "root", null);
        oc.write(rootMotionJoint, "rootMotionJoint", null);
        oc.write(verticalRootMotion, "verticalRootMotion", false);
        oc.write(applyingRootMotion, "applyingRootMotion", true);
        oc.write(speed, "speed", 1f);
        // The model gets saved with the animated values.
        List<AnimatedProperty> properties = new ArrayList<>();
        List<float[]> values = new ArrayList<>();
        for (PropertySlot slot : propertySlots) {
            if (slot.isActive()) {
                properties.add(slot.getProperty());
                values.add(slot.getRest());
            }
        }
        oc.write(properties.toArray(new AnimatedProperty[0]), "restProperties", null);
        oc.write(values.toArray(new float[0][]), "restPropertyValues", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        root = (PoseNode) ic.readSavable("root", null);
        rootMotionJoint = ic.readString("rootMotionJoint", null);
        verticalRootMotion = ic.readBoolean("verticalRootMotion", false);
        applyingRootMotion = ic.readBoolean("applyingRootMotion", true);
        speed = ic.readFloat("speed", 1f);
        Savable[] properties = ic.readSavableArray("restProperties", new Savable[0]);
        float[][] values = ic.readFloatArray2D("restPropertyValues", null);
        for (int i = 0; i < properties.length; ++i) {
            propertySlots.add(PropertySlot.createActive((AnimatedProperty) properties[i], values[i]));
        }
    }
}
