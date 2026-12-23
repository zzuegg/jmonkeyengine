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
package com.jme3.editor;

import com.jme3.ui.UiElement;
import com.jme3.ui.editor.History;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.ValueElement;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Connects a widget to something that changes more than the value that it shows.
 * Undoing brings back all of it, exactly as it was.
 */
final class StateRow {

    private StateRow() {
    }

    /**
     * Connects a widget.
     *
     * @param name what undo is called
     * @param widget the widget
     * @param present tells whether what it changes is still there. A widget can finish what was typed after undo has
     *     taken it away
     * @param getter reads the value of the widget
     * @param setter changes everything that depends on the value
     * @param saver reads everything that the setter changes. Equal states must be equal objects
     * @param restorer brings back such a state
     * @return the widget
     */
    static <T, S, W extends ValueElement<T>> W bind(History history, String name, W widget, BooleanSupplier present,
            Supplier<T> getter, Consumer<T> setter, Supplier<S> saver, Consumer<S> restorer) {
        // What there was before the change that is not finished yet.
        AtomicReference<S> first = new AtomicReference<>();
        Consumer<Runnable> change = action -> {
            if (!present.getAsBoolean()) {
                return;
            }
            S before = saver.get();
            first.compareAndSet(null, before);
            action.run();
            history.changed(name, widget, before, saver.get(), restorer);
        };
        Runnable finish = () -> {
            first.set(null);
            history.finish();
        };
        widget.bind(getter, value -> change.accept(() -> setter.accept(value)));
        widget.onFinish(finish);
        widget.onCancel(() -> {
            S old = first.get();
            if (old != null) {
                change.accept(() -> restorer.accept(old));
            }
        });
        UiElement element = widget;
        element.on(EventType.POINTER_CANCEL, e -> finish.run());
        element.on(EventType.POINTER_UP, e -> finish.run());
        element.on(EventType.BLUR, e -> finish.run());
        return widget;
    }
}
