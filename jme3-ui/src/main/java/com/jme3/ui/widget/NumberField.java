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
import com.jme3.ui.Narrator;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import java.util.Locale;

/**
 * A number that the user changes by dragging to the sides, or by typing after a
 * click, also something to work out, such as "3 * 0.25". The shift key makes
 * dragging finer and the control key coarser. Style sheets call it
 * "number-field".
 */
public class NumberField extends ValueElement<Double> {

    private final Label prefix = new Label("");
    private final Label shown = new Label("");
    private final TextField field = new TextField("");
    private double min = Double.NEGATIVE_INFINITY;
    private double max = Double.POSITIVE_INFINITY;
    private double step = 0.1;
    private int decimals = 3;
    private boolean typing;
    private boolean wrong;
    private boolean dragging;
    private double dragValue;

    /**
     * Creates a number field.
     *
     * @param value the first number
     */
    public NumberField(double value) {
        super("number-field", value);
        prefix.addClass("prefix");
        prefix.setShown(false);
        shown.addClass("number");
        field.setShown(false);
        field.setCheck(text -> {
            wrong = Double.isNaN(Arithmetic.evaluate(text));
            return wrong ? "This is not a number" : null;
        });
        add(prefix, shown, field);
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            startTyping();
        });
        on(EventType.DRAG_START, e -> {
            if (e.getButton() != PointerEvent.PRIMARY) {
                return;
            }
            e.consume();
            dragging = !typing;
            dragValue = getValue();
            finishEdit();
            setState("dragging", dragging);
        });
        on(EventType.DRAG, this::drag);
        on(EventType.DRAG_END, e -> letGo());
        on(EventType.POINTER_CANCEL, e -> {
            if (dragging) {
                letGo();
                revert();
            }
        });
        on(EventType.KEY_DOWN, this::key);
        field.on(EventType.BLUR, e -> stopTyping(true));
        field.onSubmit(text -> {
            stopTyping(true);
            getRoot().getContext().getInput().setFocus(this, true);
        });
        setValue(value);
    }

    /**
     * Shows a short text in front of the number, such as the name of an axis.
     *
     * @param text the text
     * @return this field
     */
    public NumberField setPrefix(String text) {
        prefix.setText(text);
        prefix.setShown(!text.isEmpty());
        return this;
    }

    /**
     * Sets the smallest and the largest number.
     *
     * @param min the smallest number
     * @param max the largest number
     * @return this field
     */
    public NumberField setRange(double min, double max) {
        this.min = min;
        this.max = max;
        setValue(getValue());
        return this;
    }

    /**
     * Sets how much the number changes for each pixel of dragging and each
     * press of an arrow key.
     *
     * @param step the change
     * @return this field
     */
    public NumberField setStep(double step) {
        this.step = step;
        return this;
    }

    /**
     * Sets how many digits are shown after the point. Zeros at the end are left
     * out.
     *
     * @param decimals the largest number of digits, or 0 for whole numbers only
     * @return this field
     */
    public NumberField setDecimals(int decimals) {
        this.decimals = decimals;
        setValue(getValue());
        onValueChanged();
        return this;
    }

    private double factor(int modifiers) {
        return (modifiers & KeyEvent.SHIFT) != 0 ? 0.1 : (modifiers & KeyEvent.CTRL) != 0 ? 10 : 1;
    }

    private void letGo() {
        dragging = false;
        setState("dragging", false);
    }

    private void drag(PointerEvent e) {
        if (dragging) {
            e.consume();
            // Collected apart from the value, so that rounding does not eat slow moves.
            dragValue += e.getDeltaX() * step * factor(e.getModifiers());
            dragValue = Math.max(min, Math.min(max, dragValue));
            edit(dragValue);
        }
    }

    private void key(KeyEvent e) {
        if (typing) {
            if (e.getKeyCode() == KeyInput.KEY_ESCAPE) {
                e.consume();
                stopTyping(false);
                getRoot().getContext().getInput().setFocus(this, true);
            }
            return;
        }
        if (e.getKeyCode() == KeyInput.KEY_UP || e.getKeyCode() == KeyInput.KEY_DOWN) {
            e.consume();
            double sign = e.getKeyCode() == KeyInput.KEY_UP ? 1 : -1;
            edit(getValue() + sign * step * factor(e.getModifiers()));
        }
    }

    private void startTyping() {
        if (typing) {
            return;
        }
        typing = true;
        wrong = false;
        field.setValue(isMixed() ? "" : format(getValue()));
        field.setShown(true);
        shown.setShown(false);
        // The field can only get the focus once its style is known.
        getRoot().update(0);
        field.requestFocus();
        field.select(0, field.getValue().length());
    }

    private void stopTyping(boolean keep) {
        if (!typing) {
            return;
        }
        typing = false;
        field.setShown(false);
        shown.setShown(true);
        // The number has more digits than the text, which must not get lost by looking at it.
        if (keep && !wrong && !field.getValue().equals(isMixed() ? "" : format(getValue()))) {
            edit(Arithmetic.evaluate(field.getValue()));
        }
    }

    private String format(double v) {
        String s = String.format(Locale.ROOT, "%." + decimals + "f", v);
        if (s.indexOf('.') >= 0) {
            int end = s.length();
            while (s.charAt(end - 1) == '0') {
                end--;
            }
            s = s.substring(0, s.charAt(end - 1) == '.' ? end - 1 : end);
        }
        return "-0".equals(s) ? "0" : s;
    }

    @Override
    protected Double accept(Double next) {
        double v = Double.isNaN(next) ? 0 : Math.max(min, Math.min(max, next));
        return decimals == 0 ? Math.rint(v) : v;
    }

    @Override
    protected boolean isEditing() {
        return typing || dragging;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return format(getValue());
    }

    @Override
    protected String findSpokenName(Narrator narrator) {
        return (super.findSpokenName(narrator) + ' ' + prefix.getText()).trim();
    }

    @Override
    protected void onValueChanged() {
        shown.setText(isMixed() ? MIXED : format(getValue()));
    }
}
