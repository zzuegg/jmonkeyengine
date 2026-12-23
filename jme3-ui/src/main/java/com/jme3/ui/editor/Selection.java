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
package com.jme3.ui.editor;

import com.jme3.ui.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What is selected in an application. All views that show the selection share
 * one of these: they change it when the user selects something, and show what
 * the others have selected.
 *
 * @param <T> the type of the items
 */
public class Selection<T> {

    private final List<Consumer<? super List<T>>> listeners = new ArrayList<>();
    private Set<T> items = new LinkedHashSet<>();

    /**
     * Returns what is selected.
     *
     * @return the items in the order in which they were selected
     */
    public List<T> getItems() {
        return Collections.unmodifiableList(new ArrayList<>(items));
    }

    /**
     * Returns the item that was selected last. Others follow it, for example
     * when a panel can show the values of one item only.
     *
     * @return the item, or null if nothing is selected
     */
    public T getLast() {
        T last = null;
        for (T item : items) {
            last = item;
        }
        return last;
    }

    /**
     * Tells whether nothing is selected.
     *
     * @return true if it is empty
     */
    public boolean isEmpty() {
        return items.isEmpty();
    }

    /**
     * Tells whether an item is selected.
     *
     * @param item the item
     * @return true if it is
     */
    public boolean contains(T item) {
        return items.contains(item);
    }

    /**
     * Selects these items and nothing else.
     *
     * @param next the items
     */
    public void set(Collection<? extends T> next) {
        Set<T> changed = new LinkedHashSet<>(next);
        if (!changed.equals(items)) {
            items = changed;
            tell();
        }
    }

    /**
     * Selects one item and nothing else.
     *
     * @param item the item, or null for nothing
     */
    public void set(T item) {
        set(item == null ? List.<T>of() : List.of(item));
    }

    /**
     * Selects nothing.
     */
    public void clear() {
        set(List.<T>of());
    }

    /**
     * Changes the selection as users expect it from a click: the control key
     * adds an item or takes it out, the shift key adds it, and without keys
     * only this item is selected.
     *
     * @param clicked the items, or an empty list for a click beside everything
     * @param modifiers the keys, as in {@link KeyEvent#getModifiers()}
     */
    public void click(Collection<? extends T> clicked, int modifiers) {
        boolean toggle = (modifiers & (KeyEvent.CTRL | KeyEvent.META)) != 0;
        if (!toggle && (modifiers & KeyEvent.SHIFT) == 0) {
            set(clicked);
            return;
        }
        Set<T> next = new LinkedHashSet<>(items);
        // With several items it would be a surprise if some of them were taken out.
        if (toggle && next.containsAll(clicked)) {
            next.removeAll(clicked);
        } else {
            next.removeAll(clicked);
            next.addAll(clicked);
        }
        set(next);
    }

    /**
     * Calls back when something else is selected.
     *
     * @param listener gets the items
     * @return this selection
     */
    public Selection<T> onChange(Consumer<? super List<T>> listener) {
        listeners.add(listener);
        return this;
    }

    /**
     * Stops calling back.
     *
     * @param listener the listener
     */
    public void removeListener(Consumer<? super List<T>> listener) {
        listeners.remove(listener);
    }

    private void tell() {
        List<T> now = getItems();
        for (Consumer<? super List<T>> listener : new ArrayList<>(listeners)) {
            listener.accept(now);
        }
    }
}
