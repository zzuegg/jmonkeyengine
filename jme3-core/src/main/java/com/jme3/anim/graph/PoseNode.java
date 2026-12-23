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

import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.Savable;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.JmeCloneable;
import java.io.IOException;
import java.util.Set;

/**
 * A part of an animation graph, which calculates a {@link Pose}, often from the
 * poses of other nodes. Each node belongs to one {@link AnimationGraphControl},
 * because it keeps its playback state. Cloning a model also clones its graph.
 *
 * <p>In each frame, the control first updates all nodes and then evaluates the
 * ones that contribute to the result.
 */
public abstract class PoseNode implements Savable, JmeCloneable {

    /**
     * Looks up everything this node needs from the model. Invoked before the
     * first update, and again if the graph or the model changes. Nodes must
     * bind their inputs.
     *
     * @param context the shared state of the graph (not null)
     */
    protected abstract void bind(AnimationContext context);

    /**
     * Lists the clips that this node and its inputs use. Only joints, and what
     * these clips animate, are part of the pose.
     *
     * @param store where to add the names of the clips (not null, modified)
     */
    protected abstract void collectClips(Set<String> store);

    /**
     * Restarts the playback, for example when a state is entered. Nodes must
     * reset their inputs.
     */
    protected abstract void reset();

    /**
     * Advances the playback. Nodes must update all their inputs, also those
     * that don't contribute to the pose at the moment, with a weight of 0.
     *
     * @param context the shared state of the graph (not null)
     * @param tpf the time to advance (in seconds)
     * @param weight how much this node contributes to the final pose, from 0
     * to 1
     */
    protected abstract void update(AnimationContext context, float tpf, float weight);

    /**
     * Calculates the pose for the current playback position.
     *
     * @param context the shared state of the graph (not null)
     * @param store storage for the result (not null, all of it modified)
     */
    protected abstract void evaluate(AnimationContext context, Pose store);

    /**
     * Returns how long one cycle of this node takes at the moment. Blend
     * spaces use it to keep their inputs in step.
     *
     * @return the duration in seconds, or 0 if this node doesn't move
     */
    protected abstract float getDuration();

    /**
     * Returns how much was played since the last {@link #reset()}.
     *
     * @return the number of cycles: 1 after the first one, 2.5 in the middle
     * of the third
     */
    protected abstract float getProgress();

    /**
     * Tests whether this node and its inputs only use the graph, its clips and
     * the model, so that several models can be updated at the same time. See
     * {@link com.jme3.scene.control.ParallelControl}.
     *
     * <p>Subclasses of nodes that return true have to do so again themselves,
     * after checking everything they add.
     *
     * @return true if they do, false (default) if they may use anything else
     */
    protected boolean canUpdateInParallel() {
        return false;
    }

    @Override
    public PoseNode jmeClone() {
        try {
            return (PoseNode) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        // nothing to clone
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        // nothing to write
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        // nothing to read
    }
}
