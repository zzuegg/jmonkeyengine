/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.navigation;

/**
 * Is told what a {@link NavAgent} does, for example to choose animations. The methods are called
 * on the thread that updates the scene, while the {@link NavigationState} is updated. They may
 * give the agent a new goal.
 */
public interface NavAgentListener {

    /**
     * Called when the agent has come as close to its goal as it can. It isn't called after
     * {@link NavAgent#stop()}.
     *
     * @param agent the agent (not null)
     * @param atGoal true if it is at its goal, false if there is no way to get there. Then it
     *     stands at the closest place that it can reach.
     */
    default void arrived(NavAgent agent, boolean atGoal) {
    }

    /**
     * Called when the agent begins to use a link, such as a ladder.
     *
     * @param agent the agent (not null)
     * @param link the link (not null)
     */
    default void linkStarted(NavAgent agent, NavLink link) {
    }

    /**
     * Called when the agent has left a link, at its end or because it was moved away.
     *
     * @param agent the agent (not null)
     * @param link the link (not null)
     */
    default void linkFinished(NavAgent agent, NavLink link) {
    }
}
