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

import java.time.LocalTime;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A time of the day. The user types hours and minutes one after the other, or
 * changes them with the arrow keys. Style sheets call it "time-field", its
 * numbers are labels with the class "part", and the one that is entered has the
 * state "current".
 */
public class TimeField extends PartField<LocalTime> {

    /** A time in most forms, with an optional date or half of the day in front. */
    private static final Pattern TIME = Pattern.compile("(?:\\d+-\\d+-\\d+[T ])?(\\p{L}[\\p{L}.]*)?\\s*(\\d{1,2})"
            + "[:.](\\d{2})(?:[:.](\\d{2})(?:[.,]\\d+)?)?\\s*(\\p{L}[\\p{L}.]*)?");

    private boolean seconds;
    /** Whether there is a half of the day, or null for what is usual in the language. */
    private Boolean halves;

    /**
     * Creates a time field in the usual form of the user's country.
     *
     * @param value the first time, or null for none
     */
    public TimeField(LocalTime value) {
        super("time-field", value);
        rebuild();
        setValue(value);
    }

    /**
     * Shows seconds too. Without them, those of the value stay as they are.
     *
     * @param seconds true to show them
     * @return this field
     */
    public TimeField setSeconds(boolean seconds) {
        this.seconds = seconds;
        rebuild();
        return this;
    }

    /**
     * Chooses between 24 hours and two times 12. Without this call, it is as usual
     * in the language.
     *
     * @param twelve true for 12 hours, with AM and PM
     * @return this field
     */
    public TimeField setTwelveHours(boolean twelve) {
        halves = twelve;
        rebuild();
        return this;
    }

    /**
     * Uses the form of another country.
     *
     * @param locale the country
     * @return this field
     */
    public TimeField setLocale(Locale locale) {
        setLanguage(locale);
        return this;
    }

    /**
     * Sets the earliest and the latest time.
     *
     * @param min the earliest time, or null for any
     * @param max the latest time, or null for any
     * @return this field
     */
    public TimeField setRange(LocalTime min, LocalTime max) {
        setLimits(min, max);
        return this;
    }

    /**
     * Lets the user take the value out with the delete key, which makes it null.
     *
     * @param optional true to allow it
     * @return this field
     */
    public TimeField setOptional(boolean optional) {
        setClearable(optional);
        return this;
    }

    @Override
    void build(Locale language) {
        String pattern = clean(DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT,
                IsoChronology.INSTANCE, language));
        boolean twelve = halves != null ? halves : pattern.matches(".*[aBb].*");
        String between = pattern.replaceAll(".*[hHkK]([^hHkKm]+)m.*", "$1").trim();
        between = between.length() == 1 ? between : ":";
        boolean first = pattern.matches("[aBb].*");
        if (twelve && first) {
            part(new Part(ChronoField.AMPM_OF_DAY, ChronoUnit.HALF_DAYS, 2, "--"));
            between(" ");
        }
        part(new Part(twelve ? ChronoField.CLOCK_HOUR_OF_AMPM : ChronoField.HOUR_OF_DAY, ChronoUnit.HOURS, 2, "--"));
        between(between);
        part(new Part(ChronoField.MINUTE_OF_HOUR, ChronoUnit.MINUTES, 2, "--"));
        if (seconds) {
            between(between);
            part(new Part(ChronoField.SECOND_OF_MINUTE, ChronoUnit.SECONDS, 2, "--"));
        }
        if (twelve && !first) {
            between(" ");
            part(new Part(ChronoField.AMPM_OF_DAY, ChronoUnit.HALF_DAYS, 2, "--"));
        }
    }

    @Override
    LocalTime now() {
        return LocalTime.now().truncatedTo(seconds ? ChronoUnit.SECONDS : ChronoUnit.MINUTES);
    }

    @Override
    LocalTime compose(LocalTime base, List<Part> typed) {
        LocalTime result = getValue() == null ? LocalTime.MIDNIGHT : base;
        for (Part part : typed) {
            int number = part.getTyped();
            if (part.getField() == ChronoField.CLOCK_HOUR_OF_AMPM && number == 0) {
                number = 12;
            }
            if (part.getField() == ChronoField.CLOCK_HOUR_OF_AMPM && number > 12) {
                // The half that is behind it can't be meant any more.
                return compose(result.withHour(number), typed, number);
            }
            result = result.with(part.getField(), number);
        }
        return result;
    }

    private static LocalTime compose(LocalTime base, List<Part> typed, int hour) {
        LocalTime result = base;
        for (Part part : typed) {
            boolean ofHour = part.getField() == ChronoField.CLOCK_HOUR_OF_AMPM
                    || part.getField() == ChronoField.AMPM_OF_DAY;
            result = ofHour ? result : result.with(part.getField(), part.getTyped());
        }
        return result.withHour(hour);
    }

    @Override
    String describe(LocalTime value, Locale language) {
        return DateTimeFormatter.ofLocalizedTime(
                        value.getSecond() == 0 ? FormatStyle.SHORT : FormatStyle.MEDIUM)
                .withLocale(language)
                .format(value);
    }

    @Override
    LocalTime parse(String text) {
        Matcher m = TIME.matcher(text);
        if (!m.matches()) {
            return null;
        }
        int hour = Integer.parseInt(m.group(2));
        String word = m.group(1) != null ? m.group(1) : m.group(5);
        if (word != null) {
            int half = findHalf(word);
            if (half < 0 || hour < 1 || hour > 12) {
                return null;
            }
            hour = hour % 12 + half * 12;
        }
        return LocalTime.of(hour, Integer.parseInt(m.group(3)), m.group(4) == null ? 0 : Integer.parseInt(m.group(4)));
    }
}
