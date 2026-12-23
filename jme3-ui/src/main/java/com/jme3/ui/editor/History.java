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

import com.jme3.ui.event.UiAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The changes that can be undone.
 */
public final class History {

    private static final class Step {
        private final String name;
        private Object source;
        private final Object before;
        private final Runnable undo;
        private Runnable redo;

        private Step(String name, Object source, Object before, Runnable undo, Runnable redo) {
            this.name = name;
            this.before = before;
            this.source = source;
            this.undo = undo;
            this.redo = redo;
        }
    }

    private final List<Step> steps = new ArrayList<>();
    private final UiAction undoAction = new UiAction("Undo", this::undo).icon("undo").shortcut("ctrl+z");
    private final UiAction redoAction = new UiAction("Redo", this::redo).icon("redo").shortcut("ctrl+shift+z");
    private final int limit;
    private int done;
    private int saved;
    private boolean open;

    /**
     * Creates an empty history that keeps 500 steps.
     */
    public History() {
        this(500);
    }

    /**
     * Creates an empty history.
     *
     * @param limit the largest number of steps to keep
     */
    public History(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("The limit must be positive");
        }
        this.limit = limit;
        changed();
    }

    /**
     * Does something and remembers how to undo it.
     *
     * @param name what it does, for the menu
     * @param redo does it
     * @param undo takes it back
     */
    public void run(String name, Runnable redo, Runnable undo) {
        redo.run();
        add(name, null, null, undo, redo);
        finish();
    }

    /**
     * Remembers that a value has changed. Changes of the same source become one
     * step until {@link #finish()}, so that a drag is undone at once.
     *
     * @param <T> the type of the value
     * @param name what has changed, for the menu
     * @param source what the change belongs to, for example a widget, or null
     *     to never join it with others
     * @param before the old value
     * @param after the new value
     * @param setter sets the value
     */
    public <T> void changed(String name, Object source, T before, T after, Consumer<? super T> setter) {
        if (open && source != null && done == steps.size() && done > 0 && steps.get(done - 1).source == source) {
            if (Objects.equals(steps.get(done - 1).before, after)) {
                // Back to where it was, so there is nothing to undo.
                done--;
                steps.remove(done);
            } else {
                steps.get(done - 1).redo = () -> setter.accept(after);
            }
            changed();
        } else if (!Objects.equals(before, after)) {
            add(name, source, before, () -> setter.accept(before), () -> setter.accept(after));
        }
        open = true;
    }

    /**
     * Ends a step: the next change is one of its own.
     */
    public void finish() {
        open = false;
        if (done > 0) {
            // The widget can go away while the step stays.
            steps.get(done - 1).source = null;
        }
    }

    private void add(String name, Object source, Object before, Runnable undo, Runnable redo) {
        while (steps.size() > done) {
            steps.remove(steps.size() - 1);
        }
        if (saved > done) {
            // The saved state was undone and can't come back.
            saved = -1;
        }
        steps.add(new Step(name, source, before, undo, redo));
        done++;
        if (steps.size() > limit) {
            steps.remove(0);
            done--;
            saved--;
        }
        changed();
    }

    private void changed() {
        undoAction.setEnabled(done > 0);
        undoAction.setText(done > 0 ? "Undo " + steps.get(done - 1).name : "Undo");
        redoAction.setEnabled(done < steps.size());
        redoAction.setText(done < steps.size() ? "Redo " + steps.get(done).name : "Redo");
    }

    /**
     * Takes back the last step.
     */
    public void undo() {
        finish();
        if (done > 0) {
            done--;
            steps.get(done).undo.run();
            changed();
        }
    }

    /**
     * Does the last step that was taken back again.
     */
    public void redo() {
        finish();
        if (done < steps.size()) {
            done++;
            steps.get(done - 1).redo.run();
            changed();
        }
    }

    /**
     * Forgets everything.
     */
    public void clear() {
        steps.clear();
        done = 0;
        saved = 0;
        finish();
        changed();
    }

    /**
     * Remembers that the current state has been saved.
     */
    public void markSaved() {
        finish();
        saved = done;
    }

    /**
     * Tells whether something has changed since {@link #markSaved()}.
     *
     * @return true if there is something to save
     */
    public boolean isModified() {
        return saved != done;
    }

    /**
     * Returns an action for menus and buttons that undoes the last step.
     *
     * @return the action, with the shortcut Ctrl+Z
     */
    public UiAction getUndoAction() {
        return undoAction;
    }

    /**
     * Returns an action for menus and buttons that does a step again.
     *
     * @return the action, with the shortcut Ctrl+Shift+Z
     */
    public UiAction getRedoAction() {
        return redoAction;
    }
}
