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

/**
 * Gets notified about the events in the clips that an
 * {@link AnimationGraphControl} plays, such as footsteps.
 */
public interface AnimationEventListener {

    /**
     * Invoked when a clip has passed an event. This happens on the thread that
     * updates the scene, after the new pose has been applied, so the listener
     * may change the scene and the control.
     *
     * @param control the control that plays the clip (not null)
     * @param clip the clip with the event (not null)
     * @param event the name of the event (not null)
     * @param weight how much the clip contributes to the pose, from 0 to 1. Can
     * be used to ignore the footsteps of a clip that is barely visible.
     */
    void onAnimationEvent(AnimationGraphControl control, AnimClip clip, String event, float weight);

    /**
     * Invoked when a clip that doesn't loop has reached its end. This happens
     * at the same time as {@link #onAnimationEvent}.
     *
     * @param control the control that plays the clip (not null)
     * @param clip the clip that has ended (not null)
     */
    default void onClipFinished(AnimationGraphControl control, AnimClip clip) {
        // do nothing
    }
}
