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
package com.jme3.ui.widget;

import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The base of widgets that show a value and let the user change it.
 *
 * <p>Listeners are told about changes that the user makes, and not about calls
 * of {@link #setValue(Object)}, so that two values can follow each other
 * without a loop.
 *
 * @param <T> the type of the value
 */
public abstract class ValueElement<T> extends UiElement implements UiRoot.Updating {

    /** What is shown instead of values that differ. */
    static final String MIXED = "\u2014";

    private final List<Consumer<? super T>> listeners = new ArrayList<>();
    private T value;
    private Supplier<? extends T> source;
    private boolean ready;
    private boolean mixed;
    private final List<Runnable> finishListeners = new ArrayList<>();
    private final List<Runnable> cancelListeners = new ArrayList<>();
    /** What was there before the change that is not finished yet. */
    private boolean changing;
    private T start;
    private boolean startMixed;

    /**
     * Creates the widget.
     *
     * @param type the type name that style sheets use
     * @param value the first value
     */
    protected ValueElement(String type, T value) {
        super(type);
        this.value = value;
    }

    /**
     * Returns the value.
     *
     * @return the value
     */
    public T getValue() {
        return value;
    }

    /**
     * Shows another value. Listeners are not told.
     *
     * @param value the new value, which the widget can bring into its range
     */
    public void setValue(T value) {
        T next = accept(value);
        if (!ready || !Objects.equals(next, this.value)) {
            ready = true;
            this.value = next;
            onValueChanged();
        }
    }

    /**
     * Calls back when the user changes the value.
     *
     * @param listener gets the new value
     * @return this widget
     */
    public ValueElement<T> onChange(Consumer<? super T> listener) {
        listeners.add(listener);
        return this;
    }

    /**
     * Shows a value that lives somewhere else, such as a property of a light.
     * The widget reads it in every frame and writes what the user enters.
     *
     * @param getter reads the value
     * @param setter writes the value
     * @return this widget
     */
    public ValueElement<T> bind(Supplier<? extends T> getter, Consumer<? super T> setter) {
        source = getter;
        listeners.add(setter);
        setValue(getter.get());
        if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
        return this;
    }

    /**
     * Tells the widget that it stands for several values that differ, for
     * example those of all selected objects. It shows a dash instead of its
     * value and has the state "mixed" until the user enters something.
     *
     * @param mixed true if the values differ
     */
    public void setMixed(boolean mixed) {
        if (mixed != this.mixed) {
            this.mixed = mixed;
            setState("mixed", mixed);
            onValueChanged();
        }
    }

    /**
     * Tells whether the widget stands for several values that differ.
     *
     * @return true if they differ
     */
    public boolean isMixed() {
        return mixed;
    }

    /**
     * Takes a value from the user and tells the listeners if it is new.
     *
     * @param next the value
     */
    protected final void edit(T next) {
        T before = value;
        // The others get the value even if the shown one had it already.
        boolean all = mixed;
        if (!changing) {
            changing = true;
            start = value;
            startMixed = mixed;
        }
        setMixed(false);
        setValue(next);
        if (all || !Objects.equals(before, value)) {
            for (Consumer<? super T> listener : new ArrayList<>(listeners)) {
                // Widgets with a value that can be changed give a copy.
                listener.accept(getValue());
            }
        }
    }

    /**
     * Calls back when a change is complete, so that the next one is a step of
     * its own for undoing. A drag or some typed letters are one change. Widgets
     * that change at once don't need to tell this.
     *
     * @param listener called after the listeners for the value
     * @return this widget
     */
    public ValueElement<T> onFinish(Runnable listener) {
        finishListeners.add(listener);
        return this;
    }

    /**
     * Calls back when the user gives up a change, for example with the escape
     * key during a drag. The listener can restore more than the widget knows.
     * If the values differed, it has to restore all of them, since the widget
     * knows only one; without such a listener, all get the one that was shown.
     * Otherwise the other listeners get the old value before.
     *
     * @param listener restores the values
     * @return this widget
     */
    public ValueElement<T> onCancel(Runnable listener) {
        cancelListeners.add(listener);
        return this;
    }

    /**
     * Ends a change. Widgets whose changes the user can give up call this
     * before each of them too.
     */
    protected final void finishEdit() {
        changing = false;
        start = null;
        new ArrayList<>(finishListeners).forEach(Runnable::run);
    }

    /**
     * Gives up everything that was entered since the last {@link
     * #finishEdit()}, and ends the change.
     */
    protected final void revert() {
        if (changing) {
            T old = start;
            if (startMixed && !cancelListeners.isEmpty()) {
                setValue(old);
                setMixed(true);
            } else {
                edit(old);
            }
            new ArrayList<>(cancelListeners).forEach(Runnable::run);
        }
        finishEdit();
    }

    /**
     * Brings a value into the allowed range.
     *
     * @param next the wanted value
     * @return the value to use
     */
    protected T accept(T next) {
        return next;
    }

    /**
     * Tells whether the user is in the middle of a change, so that the bound
     * value must not replace what is shown.
     *
     * @return true to keep the shown value
     */
    protected boolean isEditing() {
        return false;
    }

    /**
     * Called after the value has changed, to show it.
     */
    protected abstract void onValueChanged();

    @Override
    protected String findSpokenName(Narrator narrator) {
        // The texts inside are the value.
        UiElement parent = getParentElement();
        List<UiElement> all = parent == null ? List.of() : parent.getElements();
        int index = all.indexOf(this);
        return index > 0 && all.get(index - 1) instanceof Label && all.get(index - 1).isShown()
                ? ((Label) all.get(index - 1)).getText()
                : "";
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        if (source != null) {
            getRoot().addUpdating(this);
        }
    }

    @Override
    public void update(float tpf) {
        if (source != null && !isEditing()) {
            setValue(source.get());
        }
    }
}
