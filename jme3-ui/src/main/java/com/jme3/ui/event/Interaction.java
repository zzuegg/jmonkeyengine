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

import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.ui.UiElement;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The listeners and the state of something that can be used with the pointer,
 * the keyboard or a gamepad. This works for every spatial, not only for
 * elements of the user interface:
 * <pre>
 * Interaction.of(door)
 *         .onState("hover", on -&gt; highlight(door, on))
 *         .onClick(e -&gt; open(door));
 * </pre>
 * The spatial must be below a scene that has been added to the
 * {@link com.jme3.ui.UiInput}.
 */
public final class Interaction {

    private final Spatial spatial;
    private final Map<EventType<?>, List<Consumer<?>>> listeners = new IdentityHashMap<>();
    private final Map<String, List<Consumer<Boolean>>> stateListeners = new HashMap<>();
    private final Set<String> states = new HashSet<>();
    private boolean focusable;
    private UiAction action;
    private Runnable actionFollower;
    private String spokenName = "";
    private String spokenRole = "";
    private String spokenHint = "";

    /**
     * Keeps the interaction of a spatial that is not an element. Only public
     * because scenes are loaded with it. Listeners are neither saved nor
     * cloned, so what has been loaded or cloned starts without any.
     */
    public static final class Holder extends AbstractControl {
        private Interaction interaction;

        /**
         * For loading only. Use {@link Interaction#of(Spatial)}.
         */
        public Holder() {
        }

        private Interaction get() {
            if (interaction == null || interaction.spatial != spatial) {
                interaction = new Interaction(spatial);
            }
            return interaction;
        }

        @Override
        protected void controlUpdate(float tpf) {
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    /**
     * For elements only. Use {@link #of(Spatial)}.
     *
     * @param spatial the spatial that this belongs to
     */
    public Interaction(Spatial spatial) {
        this.spatial = spatial;
    }

    /**
     * Returns the interaction of a spatial, and creates it if needed.
     *
     * @param spatial an element or any other spatial
     * @return the interaction (not null)
     */
    public static Interaction of(Spatial spatial) {
        if (spatial instanceof UiElement) {
            return ((UiElement) spatial).getInteraction();
        }
        Interaction found = peek(spatial);
        if (found == null) {
            spatial.addControl(new Holder());
            found = peek(spatial);
        }
        return found;
    }

    /**
     * Returns the interaction of a spatial if it has one.
     *
     * @param spatial an element or any other spatial
     * @return the interaction, or null
     */
    public static Interaction peek(Spatial spatial) {
        if (spatial instanceof UiElement) {
            return ((UiElement) spatial).peekInteraction();
        }
        Holder holder = spatial.getControl(Holder.class);
        return holder == null ? null : holder.get();
    }

    /**
     * Returns the spatial that this belongs to.
     *
     * @return the spatial (not null)
     */
    public Spatial getSpatial() {
        return spatial;
    }

    /**
     * Adds a listener.
     *
     * @param <E> the class of the events
     * @param type the kind of event
     * @param listener called for each event of that kind
     * @return this interaction
     */
    public <E> Interaction on(EventType<E> type, Consumer<? super E> listener) {
        if (!isActive() && spatial instanceof UiElement) {
            // An element that shows nothing can be hit from now on.
            ((UiElement) spatial).requestPaint();
        }
        // Copied on each change, so that listeners can add and remove listeners.
        List<Consumer<?>> list = new ArrayList<>(listeners.getOrDefault(type, List.of()));
        list.add(listener);
        listeners.put(type, list);
        return this;
    }

    /**
     * Removes a listener.
     *
     * @param <E> the class of the events
     * @param type the kind of event
     * @param listener the listener
     */
    public <E> void off(EventType<E> type, Consumer<? super E> listener) {
        List<Consumer<?>> list = new ArrayList<>(listeners.getOrDefault(type, List.of()));
        list.remove(listener);
        if (list.isEmpty()) {
            listeners.remove(type);
        } else {
            listeners.put(type, list);
        }
    }

    /**
     * Calls back when the spatial is clicked, tapped or triggered by keyboard
     * or gamepad.
     *
     * @param listener called for each click
     * @return this interaction
     */
    public Interaction onClick(Consumer<? super PointerEvent> listener) {
        return on(EventType.CLICK, listener);
    }

    /**
     * Calls back when a state begins or ends.
     *
     * @param state "hover", "pressed", "focus" or "disabled", or another state
     * @param listener gets true when the state begins and false when it ends
     * @return this interaction
     */
    public Interaction onState(String state, Consumer<Boolean> listener) {
        stateListeners.computeIfAbsent(state, k -> new ArrayList<>()).add(listener);
        return this;
    }

    /**
     * Stops calling back for a state.
     *
     * @param state the state
     * @param listener the listener
     */
    public void offState(String state, Consumer<Boolean> listener) {
        List<Consumer<Boolean>> list = stateListeners.get(state);
        if (list != null) {
            list.remove(listener);
            if (list.isEmpty()) {
                stateListeners.remove(state);
            }
        }
    }

    /**
     * Tells whether there is a listener for a kind of event.
     *
     * @param type the kind of event
     * @return true if there is one
     */
    public boolean listensTo(EventType<?> type) {
        return listeners.containsKey(type);
    }

    /**
     * Tells whether the pointer has a reason to stop at this spatial.
     *
     * @return true if there are listeners, an action, or it can be focused
     */
    public boolean isActive() {
        return !listeners.isEmpty() || !stateListeners.isEmpty() || action != null || focusable;
    }

    /**
     * Calls the listeners for an event. The event does not go to the parents;
     * use {@link UiEvent#dispatch(EventType, UiEvent)} for that.
     *
     * @param <E> the class of the event
     * @param type the kind of event
     * @param event the event
     */
    @SuppressWarnings("unchecked")
    public <E> void fire(EventType<E> type, E event) {
        List<Consumer<?>> list = listeners.get(type);
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                ((Consumer<E>) list.get(i)).accept(event);
            }
        }
        if (type == EventType.CLICK && action != null) {
            action.run();
            ((UiEvent) event).consume();
        }
    }

    /**
     * Does an action when the spatial is clicked, and is disabled while the
     * action is.
     *
     * @param action the action, or null for none
     * @return this interaction
     */
    public Interaction setAction(UiAction action) {
        boolean had = this.action != null;
        follow(false);
        this.action = action;
        if (action != null) {
            followAction();
            if (!(spatial instanceof UiElement) || ((UiElement) spatial).getRoot() != null) {
                follow(true);
            }
        } else if (had) {
            setState("disabled", false);
            setState("checked", false);
        }
        return this;
    }

    /**
     * Elements call this when they become a part of a panel or leave it. An
     * action often lives longer than what shows it, and must not keep that in
     * memory.
     *
     * @param attached true if the element is in a panel now
     */
    public void attachedChanged(boolean attached) {
        if (action != null) {
            follow(attached);
            if (attached) {
                followAction();
            }
        }
    }

    private void follow(boolean on) {
        if (actionFollower != null) {
            action.removeListener(actionFollower);
            actionFollower = null;
        }
        if (on) {
            actionFollower = new Follower(this, action);
            action.addListener(actionFollower);
        }
    }

    /** Does not keep the spatial in memory, because nobody tells when it leaves the scene. */
    private static final class Follower implements Runnable {
        private final WeakReference<Interaction> interaction;
        private final UiAction action;

        Follower(Interaction interaction, UiAction action) {
            this.interaction = new WeakReference<>(interaction);
            this.action = action;
        }

        @Override
        public void run() {
            Interaction i = interaction.get();
            if (i == null) {
                action.removeListener(this);
            } else {
                i.followAction();
            }
        }
    }

    private void followAction() {
        setState("disabled", !action.isEnabled());
        setState("checked", action.isCheckable() && action.isChecked());
    }

    /**
     * Returns the action.
     *
     * @return the action, or null
     */
    public UiAction getAction() {
        return action;
    }

    /**
     * Lets the spatial get the keyboard.
     *
     * @param focusable true if clicks, tab and the arrow keys can focus it
     * @return this interaction
     */
    public Interaction setFocusable(boolean focusable) {
        this.focusable = focusable;
        return this;
    }

    /**
     * Tells whether the spatial can get the keyboard.
     *
     * @return true if it can
     */
    public boolean isFocusable() {
        return focusable && isEnabled();
    }

    /**
     * Sets the name that a {@link com.jme3.ui.Narrator} tells. Widgets with a text have one
     * already.
     *
     * @param name the name, or an empty string for the usual one
     * @return this interaction
     */
    public Interaction setSpokenName(String name) {
        spokenName = Objects.requireNonNull(name);
        return this;
    }

    /**
     * Returns the name for a narrator.
     *
     * @return the name, or an empty string if none was set
     */
    public String getSpokenName() {
        return spokenName;
    }

    /**
     * Sets the word that tells a user what this is, such as "door". Widgets have one already.
     *
     * @param role the word, or an empty string for the usual one
     * @return this interaction
     */
    public Interaction setSpokenRole(String role) {
        spokenRole = Objects.requireNonNull(role);
        return this;
    }

    /**
     * Returns the word for what this is.
     *
     * @return the word, or an empty string if none was set
     */
    public String getSpokenRole() {
        return spokenRole;
    }

    /**
     * Sets an explanation that is told at the end. Tooltips with text set it.
     *
     * @param hint the explanation, or an empty string for none
     * @return this interaction
     */
    public Interaction setSpokenHint(String hint) {
        spokenHint = Objects.requireNonNull(hint);
        return this;
    }

    /**
     * Returns the explanation for a narrator.
     *
     * @return the explanation, or an empty string if there is none
     */
    public String getSpokenHint() {
        return spokenHint;
    }

    /**
     * Tells whether the spatial gets input.
     *
     * @return false if it or an element around it is disabled
     */
    public boolean isEnabled() {
        return spatial instanceof UiElement ? ((UiElement) spatial).isEnabled() : !states.contains("disabled");
    }

    /**
     * Tells whether a state is on.
     *
     * @param state the name of the state
     * @return true if it is on
     */
    public boolean hasState(String state) {
        return spatial instanceof UiElement ? ((UiElement) spatial).hasState(state) : states.contains(state);
    }

    /**
     * Switches a state. For elements this also changes the style.
     *
     * @param state the name of the state
     * @param on true to switch it on
     */
    public void setState(String state, boolean on) {
        if (spatial instanceof UiElement) {
            ((UiElement) spatial).setState(state, on);
        } else if (on ? states.add(state) : states.remove(state)) {
            stateChanged(state, on);
        }
    }

    /**
     * Calls the listeners of a state. Elements call this when their state
     * changes.
     *
     * @param state the name of the state
     * @param on true if the state began
     */
    public void stateChanged(String state, boolean on) {
        List<Consumer<Boolean>> list = stateListeners.get(state);
        if (list != null) {
            for (Consumer<Boolean> listener : new ArrayList<>(list)) {
                listener.accept(on);
            }
        }
    }
}
