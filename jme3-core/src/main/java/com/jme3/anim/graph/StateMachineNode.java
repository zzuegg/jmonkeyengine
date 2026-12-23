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
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;

/**
 * Plays one of several nodes at a time, called states, and blends smoothly when
 * the state changes. Changes come from transitions, which watch the parameters
 * of the {@link AnimationGraphControl}, or from {@link #enter(String, float)}.
 *
 * <p>A transition that gets interrupted by another one continues from the pose
 * it has reached, and its movement dies down gradually, so the character
 * neither jumps nor freezes.
 */
public class StateMachineNode extends PoseNode {

    private ArrayList<PoseNode> nodes = new ArrayList<>();
    private ArrayList<StateTransition> transitions = new ArrayList<>();
    private String[] names = new String[0];

    private transient int current;
    /**
     * the state to blend from, -1 if there is no transition, or
     * {@link #SNAPSHOT}
     */
    private transient int previous = NONE;
    private transient float transitionTime;
    private transient float transitionDuration;
    private transient boolean interruptible;
    private transient String requestedState;
    private transient float requestedDuration;
    /**
     * the last result, to blend from if a transition is interrupted
     */
    private transient Pose lastPose;
    /**
     * the result before the last one, to know how fast the pose was changing
     */
    private transient Pose earlierPose;
    /**
     * how many of the 2 results above are valid
     */
    private transient int validPoses;
    /**
     * true if the last update was followed by an evaluation
     */
    private transient boolean evaluated;
    private transient float lastTpf;
    /**
     * the pose to blend from after an interruption, and how it changed in the
     * last update before that
     */
    private transient Pose snapshot;
    private transient Pose snapshotMotion;
    private transient float snapshotTpf;
    private transient float motionTime;

    private static final int NONE = -1;
    /**
     * blend from the pose at which the previous transition was interrupted
     */
    private static final int SNAPSHOT = -2;
    /**
     * how quickly the movement of an interrupted transition dies down (in
     * seconds)
     */
    private static final float MOTION_DECAY = 0.08f;

    /**
     * Creates a state machine without states.
     */
    public StateMachineNode() {
    }

    /**
     * Adds a state. The first one is active at the start.
     *
     * @param name a unique name (not null)
     * @param node what to play in this state (not null, alias created)
     * @return this
     */
    public StateMachineNode addState(String name, PoseNode node) {
        if (indexOf(name) >= 0) {
            throw new IllegalArgumentException("There is already a state named " + name);
        }
        String[] newNames = new String[names.length + 1];
        System.arraycopy(names, 0, newNames, 0, names.length);
        newNames[names.length] = name;
        names = newNames;
        nodes.add(node);
        return this;
    }

    /**
     * Adds a state that plays a clip.
     *
     * @param name a unique name (not null)
     * @param clipName the name of the clip (not null)
     * @param looping true to loop the clip, false to play it once
     * @return this
     */
    public StateMachineNode addState(String name, String clipName, boolean looping) {
        return addState(name, new ClipNode(clipName).setLooping(looping));
    }

    /**
     * Adds a transition between 2 states. If several are possible at the same
     * time, the one that was added first is used.
     *
     * @param from the state to leave (not null)
     * @param to the state to enter (not null)
     * @param duration how long to blend both states (in seconds)
     * @return a new transition, to which conditions can be added
     */
    public StateTransition addTransition(String from, String to, float duration) {
        requireState(from);
        requireState(to);
        StateTransition result = new StateTransition(from, to, duration);
        transitions.add(result);
        return result;
    }

    /**
     * Adds a transition from any other state.
     *
     * @param to the state to enter (not null)
     * @param duration how long to blend both states (in seconds)
     * @return a new transition, to which conditions can be added
     */
    public StateTransition addTransitionFromAny(String to, float duration) {
        requireState(to);
        StateTransition result = new StateTransition(null, to, duration);
        transitions.add(result);
        return result;
    }

    /**
     * Enters a state at the next update, regardless of any conditions. If the
     * state is already active, it starts again.
     *
     * @param name the name of the state (not null)
     * @param duration how long to blend from the current pose (in seconds)
     */
    public void enter(String name, float duration) {
        requireState(name);
        requestedState = name;
        requestedDuration = duration;
    }

    /**
     * Returns the active state. During a transition, this is the new one.
     *
     * @return the name of the state, or null if there are no states
     */
    public String getCurrentState() {
        return names.length == 0 ? null : names[current];
    }

    /**
     * Tests whether a transition is going on.
     *
     * @return true during a transition
     */
    public boolean isInTransition() {
        return previous != NONE;
    }

    /**
     * Returns what is played in a state.
     *
     * @param name the name of the state (not null)
     * @return the pre-existing instance (not null)
     */
    public PoseNode getState(String name) {
        return nodes.get(requireState(name));
    }

    private int indexOf(String name) {
        for (int i = 0; i < names.length; ++i) {
            if (names[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private int requireState(String name) {
        int result = indexOf(name);
        if (result < 0) {
            throw new IllegalArgumentException("There is no state named " + name);
        }
        return result;
    }

    @Override
    protected void bind(AnimationContext context) {
        if (nodes.isEmpty()) {
            throw new IllegalStateException("The state machine has no states.");
        }
        for (PoseNode node : nodes) {
            node.bind(context);
        }
        for (StateTransition transition : transitions) {
            transition.bind(context);
        }
        lastPose = new Pose(context.getLayout());
        earlierPose = new Pose(context.getLayout());
        snapshot = new Pose(context.getLayout());
        snapshotMotion = new Pose(context.getLayout());
        reset();
    }

    @Override
    protected boolean canUpdateInParallel() {
        if (getClass() != StateMachineNode.class) {
            return false;
        }
        for (PoseNode node : nodes) {
            if (!node.canUpdateInParallel()) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void collectClips(Set<String> store) {
        for (PoseNode node : nodes) {
            node.collectClips(store);
        }
    }

    @Override
    protected void reset() {
        current = 0;
        previous = NONE;
        // Don't forget a requested state: it may have been requested along with
        // the state of an outer state machine that causes this reset.
        validPoses = 0;
        nodes.get(current).reset();
    }

    @Override
    protected void update(AnimationContext context, float tpf, float weight) {
        if (!evaluated) {
            // The last results are from an earlier time.
            validPoses = 0;
        }
        evaluated = false;

        if (previous != NONE && transitionTime + tpf >= transitionDuration) {
            previous = NONE; // The transition is complete, so the next one may start.
        }
        if (requestedState != null) {
            start(requireState(requestedState), requestedDuration, true);
            requestedState = null;
        } else if (previous == NONE || interruptible) {
            checkTransitions(context);
        }

        if (previous != NONE) {
            // A new transition starts right away, so its state gets a weight.
            transitionTime += tpf;
            if (transitionTime >= transitionDuration) {
                previous = NONE;
            }
        }

        float blend = getBlend();
        nodes.get(current).update(context, tpf, weight * blend);
        if (previous >= 0) {
            nodes.get(previous).update(context, tpf, weight * (1f - blend));
        } else if (previous == SNAPSHOT && snapshotTpf > 0f) {
            // Integrating the decay makes this independent of the frame rate.
            float moved = MOTION_DECAY * (FastMath.exp(-motionTime / MOTION_DECAY)
                    - FastMath.exp(-(motionTime + tpf) / MOTION_DECAY));
            snapshot.add(snapshotMotion, moved / snapshotTpf, null);
            motionTime += tpf;
        }
        lastTpf = tpf;
    }

    private void checkTransitions(AnimationContext context) {
        PoseNode node = nodes.get(current);
        for (StateTransition transition : transitions) {
            boolean applies = transition.getFrom() == null
                    ? !transition.getTo().equals(names[current])
                    : transition.getFrom().equals(names[current]);
            if (applies && transition.isReady(context, node)) {
                transition.consumeTriggers();
                start(requireState(transition.getTo()), transition.getDuration(), transition.isInterruptible());
                return;
            }
        }
    }

    private void start(int state, float duration, boolean canInterrupt) {
        boolean sameNode = state == current || state == previous;
        if (duration <= 0f) {
            previous = NONE;
        } else if ((previous != NONE || sameNode) && validPoses > 0) {
            // A node can't play 2 positions at once, so blend from its last pose.
            takeSnapshot();
            previous = SNAPSHOT;
        } else {
            previous = sameNode ? NONE : current;
        }
        current = state;
        transitionTime = 0f;
        transitionDuration = duration;
        interruptible = canInterrupt;
        nodes.get(current).reset();
    }

    private void takeSnapshot() {
        snapshot.set(lastPose);
        snapshot.clearRootMotion();
        snapshotTpf = 0f;
        motionTime = 0f;
        if (validPoses > 1 && lastTpf > 0f) {
            snapshotMotion.set(lastPose);
            snapshotMotion.subtract(earlierPose);
            // Colors may jump, and must not continue beyond their range.
            Arrays.fill(snapshotMotion.propertyWeights, 0f);
            snapshotTpf = lastTpf;
        }
    }

    /**
     * Returns how much the current state contributes: from 0 to 1 during a
     * transition, starting and ending gently.
     */
    private float getBlend() {
        if (previous == NONE) {
            return 1f;
        }
        float t = Math.min(1f, transitionTime / transitionDuration);
        return t * t * (3f - 2f * t);
    }

    @Override
    protected void evaluate(AnimationContext context, Pose store) {
        float blend = getBlend();
        if (blend >= 1f) {
            nodes.get(current).evaluate(context, store);
        } else {
            if (previous == SNAPSHOT) {
                store.set(snapshot);
            } else {
                nodes.get(previous).evaluate(context, store);
            }
            if (blend > 0f) {
                Pose pose = context.acquirePose();
                nodes.get(current).evaluate(context, pose);
                store.blend(pose, blend);
                context.releasePose(pose);
            }
        }
        Pose oldest = earlierPose;
        earlierPose = lastPose;
        lastPose = oldest;
        lastPose.set(store);
        validPoses = Math.min(2, validPoses + 1);
        evaluated = true;
    }

    @Override
    protected float getDuration() {
        return nodes.get(current).getDuration();
    }

    @Override
    protected float getProgress() {
        return nodes.get(current).getProgress();
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        nodes = cloner.clone(nodes);
        transitions = cloner.clone(transitions);
        lastPose = null;
        earlierPose = null;
        snapshot = null;
        snapshotMotion = null;
        previous = NONE;
        current = 0;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.writeSavableArrayList(nodes, "nodes", null);
        oc.writeSavableArrayList(transitions, "transitions", null);
        oc.write(names, "names", null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        nodes = ic.readSavableArrayList("nodes", new ArrayList<>());
        transitions = ic.readSavableArrayList("transitions", new ArrayList<>());
        names = ic.readStringArray("names", new String[0]);
    }
}
