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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Locale;

/**
 * A date and a time beside each other. Style sheets call it "date-time-field".
 */
public class DateTimeField extends ValueElement<LocalDateTime> {

    private final DateField date = new DateField(null);
    private final TimeField time = new TimeField(null);
    private LocalDateTime min;
    private LocalDateTime max;

    /**
     * Creates a field in the usual form of the user's country.
     *
     * @param value the first date and time, or null for none
     */
    public DateTimeField(LocalDateTime value) {
        super("date-time-field", value);
        add(date, time);
        date.onChange(day -> enter(day == null ? null
                : day.atTime(time.getValue() == null ? LocalTime.MIDNIGHT : time.getValue())));
        time.onChange(clock -> enter(clock == null ? null
                : clock.atDate(date.getValue() == null ? date.getCalendar().getToday() : date.getValue())));
        date.onFinish(this::finishEdit);
        time.onFinish(this::finishEdit);
        setValue(value);
    }

    private void enter(LocalDateTime next) {
        edit(next);
        // The range can have brought it back to the value from before.
        onValueChanged();
    }

    /**
     * Returns the part for the date.
     *
     * @return the field (not null)
     */
    public DateField getDateField() {
        return date;
    }

    /**
     * Returns the part for the time.
     *
     * @return the field (not null)
     */
    public TimeField getTimeField() {
        return time;
    }

    /**
     * Uses the form of another country.
     *
     * @param locale the country
     * @return this field
     */
    public DateTimeField setLocale(Locale locale) {
        date.setLocale(locale);
        time.setLocale(locale);
        return this;
    }

    /**
     * Sets the first and the last moment.
     *
     * @param min the first moment, or null for any
     * @param max the last moment, or null for any
     * @return this field
     */
    public DateTimeField setRange(LocalDateTime min, LocalDateTime max) {
        this.min = min;
        this.max = max;
        LocalDate first = min == null ? null : min.toLocalDate();
        LocalDate last = max == null ? null : max.toLocalDate();
        date.setRange(first, last);
        setValue(getValue());
        return this;
    }

    /**
     * Lets the user take the value out with the delete key, which makes it null.
     *
     * @param optional true to allow it
     * @return this field
     */
    public DateTimeField setOptional(boolean optional) {
        date.setOptional(optional);
        time.setOptional(optional);
        return this;
    }

    @Override
    protected LocalDateTime accept(LocalDateTime next) {
        if (next == null) {
            return null;
        }
        return min != null && next.isBefore(min) ? min : max != null && next.isAfter(max) ? max : next;
    }

    @Override
    protected boolean isEditing() {
        return date.isEditing() || time.isEditing();
    }

    @Override
    protected void onValueChanged() {
        LocalDateTime now = getValue();
        date.setMixed(isMixed());
        time.setMixed(isMixed());
        date.setValue(now == null ? null : now.toLocalDate());
        time.setValue(now == null ? null : now.toLocalTime());
    }
}
