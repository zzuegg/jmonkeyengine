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
package com.jme3.ui.game;

import com.jme3.input.KeyInput;
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.TrackSize;
import com.jme3.ui.widget.DragLabel;
import com.jme3.ui.widget.Tooltip;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Places for things, such as an inventory, a chest or a bar of skills. The
 * things can be dragged to other places, also of other grids with the same type.
 * With the keyboard or a gamepad, enter takes a thing and puts it down. Style
 * sheets call it "item-grid", and each place "item-slot", with the states
 * "empty" and "held".
 *
 * @param <T> the type of the things
 */
public class ItemGrid<T> extends UiElement {

    /**
     * Decides what happens when the user moves a thing.
     *
     * @param <T> the type of the things
     */
    @FunctionalInterface
    public interface Mover<T> {
        /**
         * Moves a thing. The implementation changes the grids with
         * {@link ItemGrid#setItem}.
         *
         * @param from where the thing is
         * @param fromIndex its place there, which is not empty
         * @param to where it goes
         * @param toIndex the place there, which can hold another thing
         */
        void move(ItemGrid<T> from, int fromIndex, ItemGrid<T> to, int toIndex);
    }

    /** What is dragged. */
    private static final class Held {
        private final ItemGrid<?> grid;
        private final int index;
        private final Object item;

        Held(ItemGrid<?> grid, int index) {
            this.grid = grid;
            this.index = index;
            item = grid.items.get(index);
        }
    }

    /** The thing that was taken with the keyboard, for all grids. */
    private static Held taken;

    private final Class<T> type;
    private final Function<? super T, ? extends UiElement> view;
    private final List<T> items = new ArrayList<>();
    private final List<IntConsumer> useListeners = new ArrayList<>();
    private Mover<T> mover = ItemGrid::swap;
    private BiPredicate<Integer, ? super T> filter = (index, item) -> true;
    private Function<? super T, ? extends UiElement> explanation;

    /**
     * Creates a grid.
     *
     * @param type the type of the things; they only move between grids of the
     *     same type
     * @param columns the number of places beside each other
     * @param count the number of places
     * @param view makes the element that shows a thing
     */
    public ItemGrid(Class<T> type, int columns, int count, Function<? super T, ? extends UiElement> view) {
        super("item-grid");
        this.type = type;
        this.view = view;
        css("display: grid");
        set(Styles.GRID_COLUMNS, Collections.nCopies(columns, TrackSize.of(Length.AUTO)));
        for (int i = 0; i < count; i++) {
            items.add(null);
            add(makeSlot(i));
        }
    }

    private UiElement makeSlot(int index) {
        UiElement slot =
                new UiElement("item-slot") {
                    private T told;
                    private String text = "";

                    @Override
                    protected String findSpokenName(Narrator narrator) {
                        return "";
                    }

                    @Override
                    protected String getSpokenValue(Narrator narrator) {
                        T item = items.get(index);
                        if (item == null) {
                            return narrator.translate("empty");
                        }
                        if (item != told) {
                            told = item;
                            UiElement words = explanation == null ? null : explanation.apply(item);
                            text = Narrator.textIn(words == null ? this : words);
                        }
                        return text;
                    }
                };
        slot.setState("empty", true);
        slot.getInteraction().setFocusable(true);
        slot.on(EventType.DRAG_START, e -> {
            T item = items.get(index);
            if (item != null && e.getButton() == PointerEvent.PRIMARY) {
                putBack();
                slot.setState("held", true);
                DragLabel.start(e, getRoot(), new Held(this, index), view.apply(item));
            }
        });
        slot.on(EventType.DRAG_END, e -> slot.setState("held", false));
        slot.on(EventType.POINTER_CANCEL, e -> slot.setState("held", false));
        slot.on(EventType.DRAG_OVER, e -> {
            if (canTake(e.getDragData(), index)) {
                e.consume();
            }
        });
        slot.on(EventType.DROP, e -> {
            if (canTake(e.getDragData(), index)) {
                e.consume();
                take((Held) e.getDragData(), index);
            }
        });
        slot.onClick(e -> {
            e.consume();
            if (e.getClickCount() == 2) {
                use(index);
            }
        });
        slot.on(EventType.CONTEXT_CLICK, e -> {
            e.consume();
            use(index);
        });
        slot.on(EventType.KEY_DOWN, e -> key(e, slot, index));
        Tooltip.attach(slot, () -> {
            T item = items.get(index);
            return item == null || explanation == null ? null : explanation.apply(item);
        });
        return slot;
    }

    private void key(KeyEvent e, UiElement slot, int index) {
        if (e.isRepeating()) {
            return;
        }
        if (e.getKeyCode() == KeyInput.KEY_RETURN) {
            e.consume();
            Held held = taken;
            if (held == null) {
                if (items.get(index) != null) {
                    taken = new Held(this, index);
                    slot.setState("held", true);
                }
            } else {
                putBack();
                if (canTake(held, index)) {
                    take(held, index);
                }
            }
        } else if (e.getKeyCode() == KeyInput.KEY_SPACE) {
            e.consume();
            use(index);
        } else if (e.getKeyCode() == KeyInput.KEY_ESCAPE && taken != null) {
            e.consume();
            putBack();
        }
    }

    private static void putBack() {
        if (taken != null) {
            taken.grid.getElements().get(taken.index).setState("held", false);
            taken = null;
        }
    }

    @Override
    protected void onDetached() {
        super.onDetached();
        if (taken != null && taken.grid == this) {
            putBack();
        }
    }

    private boolean canTake(Object data, int index) {
        if (!(data instanceof Held)) {
            return false;
        }
        Held held = (Held) data;
        if (held.grid.type != type || held.grid == this && held.index == index) {
            return false;
        }
        T item = type.cast(held.grid.items.get(held.index));
        // The game can have put something else there since.
        return item != null && item.equals(held.item) && filter.test(index, item);
    }

    @SuppressWarnings("unchecked")
    private void take(Held held, int index) {
        // The types are the same, see canTake().
        mover.move((ItemGrid<T>) held.grid, held.index, this, index);
    }

    private static <T> void swap(ItemGrid<T> from, int fromIndex, ItemGrid<T> to, int toIndex) {
        T other = to.getItem(toIndex);
        if (other == null || from.filter.test(fromIndex, other)) {
            to.setItem(toIndex, from.getItem(fromIndex));
            from.setItem(fromIndex, other);
        }
    }

    private void use(int index) {
        if (items.get(index) != null) {
            for (IntConsumer listener : new ArrayList<>(useListeners)) {
                listener.accept(index);
            }
        }
    }

    /**
     * Returns the number of places.
     *
     * @return the number
     */
    public int getCount() {
        return items.size();
    }

    /**
     * Returns the thing at a place.
     *
     * @param index the place
     * @return the thing, or null if the place is empty
     */
    public T getItem(int index) {
        return items.get(index);
    }

    /**
     * Puts a thing at a place. Call this again when the thing has changed, for
     * example its number.
     *
     * @param index the place
     * @param item the thing, or null to empty the place
     */
    public void setItem(int index, T item) {
        items.set(index, item);
        if (taken != null && taken.grid == this && taken.index == index && !taken.item.equals(item)) {
            putBack();
        }
        UiElement slot = getElements().get(index);
        slot.detachAllChildren();
        slot.setState("empty", item == null);
        if (item != null) {
            slot.add(view.apply(item));
        }
    }

    /**
     * Chooses which things can be where, for example only helmets on the head.
     *
     * @param filter gets the place and the thing
     * @return this grid
     */
    public ItemGrid<T> setFilter(BiPredicate<Integer, ? super T> filter) {
        this.filter = filter;
        return this;
    }

    /**
     * Chooses what happens when the user moves a thing. At first, the things
     * change places. Games use this to put equal things together.
     *
     * @param mover moves things into this grid
     * @return this grid
     */
    public ItemGrid<T> setMover(Mover<T> mover) {
        this.mover = mover;
        return this;
    }

    /**
     * Explains things while the pointer rests on them.
     *
     * @param explanation makes what the tooltip shows
     * @return this grid
     */
    public ItemGrid<T> setExplanation(Function<? super T, ? extends UiElement> explanation) {
        this.explanation = explanation;
        return this;
    }

    /**
     * Calls back when the user uses a thing: with a double click, the secondary
     * button or the space bar.
     *
     * @param listener gets the place, which is not empty
     * @return this grid
     */
    public ItemGrid<T> onUse(IntConsumer listener) {
        useListeners.add(listener);
        return this;
    }
}
