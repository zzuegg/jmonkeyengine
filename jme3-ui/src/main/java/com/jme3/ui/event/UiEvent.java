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
package com.jme3.ui.event;

import com.jme3.scene.Spatial;

/**
 * Something that happened to an element or another spatial. Most events go to
 * their target first and then to its parents, until a listener consumes them.
 */
public class UiEvent {

    private Spatial target;
    private Spatial currentTarget;
    private boolean consumed;

    /**
     * Creates an event.
     *
     * @param target the spatial that it is about, or null
     */
    public UiEvent(Spatial target) {
        this.target = target;
        this.currentTarget = target;
    }

    /**
     * Returns the spatial that the event is about.
     *
     * @return the innermost target, or null
     */
    public Spatial getTarget() {
        return target;
    }

    void setTarget(Spatial target) {
        this.target = target;
        this.currentTarget = target;
    }

    /**
     * Returns the spatial whose listener is being called.
     *
     * @return the target or one of its parents
     */
    public Spatial getCurrentTarget() {
        return currentTarget;
    }

    void setCurrentTarget(Spatial currentTarget) {
        this.currentTarget = currentTarget;
    }

    /**
     * Says that the event has been dealt with. It does not go to further
     * parents, and the game does not get the input behind it.
     */
    public void consume() {
        consumed = true;
    }

    /**
     * Tells whether a listener has dealt with the event.
     *
     * @return true if consumed
     */
    public boolean isConsumed() {
        return consumed;
    }

    /**
     * Sends an event to its target and, while nobody consumes it, to the
     * parents of the target.
     *
     * @param <E> the class of the event
     * @param type the kind of event
     * @param event the event
     * @return the event
     */
    public static <E extends UiEvent> E dispatch(EventType<E> type, E event) {
        for (Spatial s = event.getTarget(); s != null && !event.isConsumed(); s = s.getParent()) {
            Interaction interaction = Interaction.peek(s);
            if (interaction != null) {
                ((UiEvent) event).setCurrentTarget(s);
                interaction.fire(type, event);
            }
        }
        return event;
    }
}
