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

import com.jme3.input.KeyInput;
import com.jme3.math.Vector2f;
import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.TextEvent;
import java.time.DateTimeException;
import java.time.temporal.ChronoField;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A date or a time whose numbers are entered one after the other. What is typed
 * becomes the value when the last number is complete, when the user goes on with
 * return or an arrow key, or when the keyboard goes elsewhere.
 */
abstract class PartField<T extends Temporal & Comparable<? super T>> extends ValueElement<T> {

    /** One of the numbers. */
    static final class Part {
        private final ChronoField field;
        private final TemporalUnit unit;
        private final int digits;
        private final String hint;
        private final Label label;
        /** What was typed since the last change of the value, or -1. */
        private int typed = -1;
        /** How many digits of it were typed. */
        private int count;

        Part(ChronoField field, TemporalUnit unit, int digits, String hint) {
            this.field = field;
            this.unit = unit;
            this.digits = digits;
            this.hint = hint;
            label = new Label(hint);
            label.addClass("part").addClass(digits > 2 ? "long" : "short");
        }

        ChronoField getField() {
            return field;
        }

        int getTyped() {
            return typed;
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private final List<Label> betweens = new ArrayList<>();
    private Locale locale = Locale.getDefault();
    private String[] halves = {"AM", "PM"};
    private T min;
    private T max;
    private boolean optional;
    private int current;
    /** The next digit starts the current number again. */
    private boolean fresh = true;

    PartField(String type, T value) {
        super(type, value);
        getInteraction().setFocusable(true);
        on(EventType.POINTER_DOWN, this::press);
        on(EventType.KEY_DOWN, this::key);
        on(EventType.TEXT, this::text);
        on(EventType.FOCUS, e -> showParts());
        on(EventType.BLUR, e -> {
            finishTyping();
            forget();
            current = 0;
            showParts();
            finishEdit();
        });
    }

    /** Makes the parts in the order of a language, and what stands between them, with {@link #part} and {@link #between}. */
    abstract void build(Locale language);

    /** Returns what to start from if there is no value yet. */
    abstract T now();

    /** Returns a value with the numbers that were typed. Those of the base are for the others. */
    abstract T compose(T base, List<Part> typed);

    /**
     * Reads a pasted text, in the format that is the same in all countries or in
     * that of this field. Returns null if it is not exactly that, because a wrong
     * date is worse than none.
     */
    abstract T parse(String text);

    /** Writes a value in words. */
    abstract String describe(T value, Locale language);

    /** Returns the next value that can be shown and entered, on the way of the arrow keys, or null. */
    T find(T next, int way) {
        return next;
    }

    /** Tells whether the user can enter a value. */
    boolean isAllowed(T next) {
        return true;
    }

    final List<Part> getParts() {
        return parts;
    }

    final String[] getHalves() {
        return halves;
    }

    final void part(Part part) {
        parts.add(part);
        add(part.label);
    }

    final void between(String text) {
        if (!text.isEmpty()) {
            Label label = new Label(text);
            label.addClass("between");
            betweens.add(label);
            add(label);
        }
    }

    final void rebuild() {
        forget();
        parts.forEach(part -> part.label.removeFromParent());
        parts.clear();
        betweens.forEach(UiElement::removeFromParent);
        betweens.clear();
        current = 0;
        String[] names = java.text.DateFormatSymbols.getInstance(locale).getAmPmStrings();
        halves = names.length == 2 ? names : halves;
        build(locale);
        showParts();
    }

    final Locale getLanguage() {
        return locale;
    }

    final void setLanguage(Locale language) {
        locale = language;
        rebuild();
    }

    final T getMin() {
        return min;
    }

    final T getMax() {
        return max;
    }

    final void setLimits(T smallest, T largest) {
        min = smallest;
        max = largest;
        setValue(getValue());
    }

    final void setClearable(boolean clearable) {
        optional = clearable;
    }

    // --------------------------------------------------------------- input

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(this);
        if (p == null || e.getButton() != PointerEvent.PRIMARY) {
            return;
        }
        int nearest = 0;
        float closest = Float.POSITIVE_INFINITY;
        for (int i = 0; i < parts.size(); i++) {
            Label label = parts.get(i).label;
            float distance = Math.max(label.getX() - p.x, p.x - label.getX() - label.getWidth());
            if (distance < closest) {
                closest = distance;
                nearest = i;
            }
        }
        goTo(nearest);
    }

    private void goTo(int index) {
        current = Math.max(0, Math.min(parts.size() - 1, index));
        fresh = true;
        showParts();
    }

    /** Handles a key. The arrows at the ends and return without typing are left to others. */
    void key(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
            case KeyInput.KEY_RIGHT:
                int next = current + (e.getKeyCode() == KeyInput.KEY_LEFT ? -1 : 1);
                if (next >= 0 && next < parts.size()) {
                    e.consume();
                    goTo(next);
                } else if (isTyping()) {
                    e.consume();
                }
                break;
            case KeyInput.KEY_HOME:
            case KeyInput.KEY_END:
                e.consume();
                goTo(e.getKeyCode() == KeyInput.KEY_HOME ? 0 : parts.size() - 1);
                break;
            case KeyInput.KEY_UP:
            case KeyInput.KEY_DOWN:
                e.consume();
                finishTyping();
                forget();
                step((e.getKeyCode() == KeyInput.KEY_UP ? 1 : -1) * (e.isHeld(KeyEvent.CTRL) ? 10 : 1));
                break;
            case KeyInput.KEY_BACK:
            case KeyInput.KEY_DELETE:
                e.consume();
                erase();
                break;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
                if (isTyping()) {
                    e.consume();
                    finishTyping();
                    fresh = true;
                    showParts();
                }
                break;
            case KeyInput.KEY_ESCAPE:
                if (isTyping()) {
                    e.consume();
                    forget();
                    showParts();
                }
                break;
            case KeyInput.KEY_C:
                if (e.isCommand() && getValue() != null && !isMixed()) {
                    e.consume();
                    getRoot().getContext().getInput().getClipboard().setText(getValue().toString());
                }
                break;
            case KeyInput.KEY_V:
                if (e.isCommand()) {
                    e.consume();
                    paste(getRoot().getContext().getInput().getClipboard().getText());
                }
                break;
            default:
                break;
        }
    }

    private void paste(String text) {
        T pasted;
        try {
            pasted = parse(text.trim());
        } catch (DateTimeException ex) {
            // For example the 31st of June.
            return;
        }
        if (pasted != null && isAllowed(pasted)) {
            forget();
            finishEdit();
            edit(pasted);
            finishEdit();
            showParts();
        }
    }

    private void erase() {
        Part part = parts.get(current);
        if (part.typed >= 0) {
            part.typed = -1;
            part.count = 0;
            fresh = true;
        } else if (optional && (isMixed() || getValue() != null)) {
            forget();
            edit(null);
            finishEdit();
        }
        showParts();
    }

    private void step(int amount) {
        Part part = parts.get(current);
        T old = getValue();
        if (old == null) {
            edit(now());
        } else if (part.field == ChronoField.AMPM_OF_DAY) {
            edit(add(old, Integer.signum(amount), part.unit));
        } else {
            edit(add(old, amount, part.unit));
        }
        showParts();
    }

    @SuppressWarnings("unchecked")
    private T add(T old, int amount, TemporalUnit unit) {
        T next;
        try {
            next = (T) old.plus(amount, unit);
        } catch (DateTimeException ex) {
            // The end of all years.
            return old;
        }
        if (next.compareTo(old) < 0 == amount > 0 && (min != null || max != null)) {
            // With a range, a time must not jump from its start to its end.
            T end = amount > 0 ? max : min;
            return end == null ? old : end;
        }
        next = find(next, Integer.signum(amount));
        return next == null ? old : next;
    }

    private void text(TextEvent e) {
        e.consume();
        enter(e.getText());
    }

    private void enter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                enterHalf(c);
            } else if (Character.digit(c, 10) >= 0) {
                enterDigit(Character.digit(c, 10));
            } else if (!fresh && current < parts.size() - 1) {
                goTo(current + 1);
            }
        }
        showParts();
    }

    /** Finds the half of the day that a word means, or returns -1. */
    final int findHalf(String word) {
        String start = word.toLowerCase(locale);
        boolean first = !start.isEmpty() && halves[0].toLowerCase(locale).startsWith(start);
        boolean second = !start.isEmpty() && halves[1].toLowerCase(locale).startsWith(start);
        if (first != second) {
            return first ? 0 : 1;
        }
        // Languages whose words start alike have these.
        return start.startsWith("a") ? 0 : start.startsWith("p") ? 1 : -1;
    }

    /** Takes a letter for the half of the day, also if a number is entered now, as in "9p". */
    private void enterHalf(char c) {
        int half = findHalf(String.valueOf(c));
        for (int i = 0; i < parts.size() && half >= 0; i++) {
            if (parts.get(i).field == ChronoField.AMPM_OF_DAY) {
                startTyping();
                parts.get(i).typed = half;
                current = i;
                complete();
                return;
            }
        }
    }

    /** Ends what was done with the arrow keys, which is a step of its own for undoing. */
    private void startTyping() {
        if (!isTyping()) {
            finishEdit();
        }
    }

    private void enterDigit(int digit) {
        if (parts.get(current).field == ChronoField.AMPM_OF_DAY) {
            if (current == parts.size() - 1) {
                return;
            }
            goTo(current + 1);
        }
        startTyping();
        Part part = parts.get(current);
        // Many people type 15 for 3 PM.
        int largest = part.field == ChronoField.CLOCK_HOUR_OF_AMPM ? 19 : (int) part.field.range().getMaximum();
        int all = fresh || part.typed < 0 ? digit : part.typed * 10 + digit;
        if (all > largest && part.digits <= 2) {
            // Such as 5 after 2 for hours, which must be the next number then.
            boolean last = current == parts.size() - 1;
            complete();
            if (!last) {
                enterDigit(digit);
            }
            return;
        }
        part.count = fresh ? 1 : part.count + 1;
        part.typed = all;
        fresh = false;
        if (part.count >= part.digits || part.digits <= 2 && all * 10 > largest) {
            complete();
        }
    }

    /** Goes on after a number that can't get longer. */
    private void complete() {
        fresh = true;
        if (current < parts.size() - 1) {
            current++;
        } else {
            finishTyping();
        }
    }

    private boolean isTyping() {
        for (Part part : parts) {
            if (part.typed >= 0) {
                return true;
            }
        }
        return false;
    }

    private void forget() {
        for (Part part : parts) {
            part.typed = -1;
            part.count = 0;
        }
        fresh = true;
    }

    /** Makes a value of what was typed, unless something is missing. */
    final void finishTyping() {
        if (!isTyping()) {
            return;
        }
        List<Part> typed = new ArrayList<>();
        for (Part part : parts) {
            if (part.field == ChronoField.YEAR && part.count == 3) {
                // Not finished, and hardly ever meant.
                part.typed = -1;
                part.count = 0;
            }
            if (part.typed >= 0) {
                typed.add(part);
            }
            if (part.field == ChronoField.YEAR && part.typed >= 0 && part.count <= 2) {
                part.typed += 2000;
                part.count = 4;
            }
        }
        T base = getValue();
        if (typed.isEmpty()) {
            showParts();
            return;
        }
        if ((base == null || isMixed()) && typed.size() < parts.size()) {
            return;
        }
        T next = compose(base == null ? now() : base, typed);
        forget();
        if (isAllowed(next)) {
            edit(next);
            finishEdit();
        }
        showParts();
    }

    // --------------------------------------------------------------- shown

    @Override
    protected String getSpokenValue(Narrator narrator) {
        String value =
                getValue() == null ? narrator.translate("empty") : describe(getValue(), locale);
        return hasState("focus")
                ? value + ", " + parts.get(current).field.getDisplayName(locale)
                : value;
    }

    private void showParts() {
        boolean focused = hasState("focus");
        T value = isMixed() ? null : getValue();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            int number = part.typed >= 0 ? part.typed : value == null ? -1 : value.get(part.field);
            part.label.setText(number < 0 ? isMixed() ? MIXED : part.hint
                    : part.field == ChronoField.AMPM_OF_DAY ? halves[number]
                    : String.format(Locale.ROOT, "%0" + part.digits + "d", number));
            part.label.setState("empty", number < 0);
            part.label.setState("current", focused && i == current);
        }
    }

    /** Returns the order of the parts in a language, such as "dd.MM.y". */
    static String clean(String pattern) {
        // Some have invisible marks for the direction, or quoted words.
        return pattern.replaceAll("'[^']*'", "").replaceAll("[\\u200e\\u200f\\u061c]", "")
                .replaceAll("[\\u00a0\\u202f]", " ").trim();
    }


    @Override
    protected float[] getTextInputArea() {
        Label label = parts.get(current).label;
        return new float[]{label.getX(), label.getY(), label.getWidth(), label.getHeight()};
    }

    @Override
    protected T accept(T next) {
        if (next == null) {
            return null;
        }
        return min != null && next.compareTo(min) < 0 ? min : max != null && next.compareTo(max) > 0 ? max : next;
    }

    @Override
    protected boolean isEditing() {
        return isTyping();
    }

    @Override
    protected void onValueChanged() {
        forget();
        showParts();
    }
}
