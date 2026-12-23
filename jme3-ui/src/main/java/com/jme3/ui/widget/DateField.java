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
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import java.time.LocalDate;
import java.time.YearMonth;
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
 * A date. The user types day, month and year one after the other, changes them
 * with the arrow keys, or chooses a day in a calendar, which opens with the
 * button, the return key or F4. Style sheets call it "date-field", its numbers
 * are labels with the class "part", and the one that is entered has the state
 * "current".
 */
public class DateField extends PartField<LocalDate> {

    private static final Pattern TIME_BEHIND = Pattern.compile("(.*\\d)[T\\s]+\\d{1,2}:.*");

    private final Popup popup = new Popup();
    private final CalendarView calendar = new CalendarView(null);
    private final UiElement button = new UiElement("date-button").add(new Icon("calendar"));

    /**
     * Creates a date field in the usual form of the user's country.
     *
     * @param value the first date, or null for none
     */
    public DateField(LocalDate value) {
        super("date-field", value);
        popup.addClass("calendar-popup").add(calendar);
        calendar.onChoose(day -> {
            popup.close();
            edit(day);
            finishEdit();
        });
        button.onClick(e -> {
            e.consume();
            if (popup.isOpen()) {
                popup.close();
            } else {
                open();
            }
        });
        on(EventType.POINTER_DOWN, e -> {
            // The user goes on with the numbers.
            Vector2f p = e.getPoint(button);
            if (popup.isOpen() && (p == null || p.x < 0)) {
                popup.close();
            }
        });
        rebuild();
        setValue(value);
    }

    /**
     * Uses the form of another country, also in the calendar.
     *
     * @param locale the country
     * @return this field
     */
    public DateField setLocale(Locale locale) {
        setLanguage(locale);
        calendar.setLocale(locale);
        return this;
    }

    /**
     * Sets the first and the last day.
     *
     * @param min the first day, or null for any
     * @param max the last day, or null for any
     * @return this field
     */
    public DateField setRange(LocalDate min, LocalDate max) {
        setLimits(min, max);
        calendar.setRange(min, max);
        return this;
    }

    /**
     * Lets the user take the value out with the delete key, which makes it null.
     *
     * @param optional true to allow it
     * @return this field
     */
    public DateField setOptional(boolean optional) {
        setClearable(optional);
        return this;
    }

    /**
     * Returns the calendar that opens below the field, for example to mark days in
     * it. Days that can't be chosen there can't be typed either.
     *
     * @return the calendar (not null)
     */
    public CalendarView getCalendar() {
        return calendar;
    }

    private void open() {
        finishTyping();
        calendar.setValue(isMixed() ? null : getValue());
        calendar.showValue();
        getRoot().getContext().getInput().setFocus(this, false);
        popup.open(this, Popup.Side.BELOW);
        // The calendar can only get the focus once its style is known.
        getRoot().update(0);
        getRoot().getContext().getInput().setFocus(calendar, true);
    }

    @Override
    void key(KeyEvent e) {
        super.key(e);
        boolean enter = e.getKeyCode() == KeyInput.KEY_RETURN || e.getKeyCode() == KeyInput.KEY_NUMPADENTER;
        if (!e.isConsumed() && !e.isRepeating() && (enter || e.getKeyCode() == KeyInput.KEY_F4)) {
            e.consume();
            open();
        }
    }

    @Override
    void build(Locale language) {
        String pattern = clean(DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null,
                IsoChronology.INSTANCE, language));
        int parts = 0;
        StringBuilder between = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            boolean known = "yuMLd".indexOf(c) >= 0;
            if (known && i > 0 && pattern.charAt(i - 1) == c) {
                continue;
            }
            if (!known) {
                between.append(Character.isLetter(c) ? "" : c);
                continue;
            }
            between(parts > 0 ? between.toString() : "");
            between.setLength(0);
            parts++;
            if (c == 'd') {
                part(new Part(ChronoField.DAY_OF_MONTH, ChronoUnit.DAYS, 2, "dd"));
            } else if (c == 'y' || c == 'u') {
                part(new Part(ChronoField.YEAR, ChronoUnit.YEARS, 4, "yyyy"));
            } else {
                part(new Part(ChronoField.MONTH_OF_YEAR, ChronoUnit.MONTHS, 2, "mm"));
            }
        }
        // It stays behind the numbers.
        button.removeFromParent();
        add(button);
    }

    @Override
    LocalDate now() {
        return calendar.getToday();
    }

    @Override
    LocalDate compose(LocalDate base, List<Part> typed) {
        int year = base.getYear();
        int month = base.getMonthValue();
        int day = base.getDayOfMonth();
        for (Part part : typed) {
            int number = Math.max(1, part.getTyped());
            year = part.getField() == ChronoField.YEAR ? number : year;
            month = part.getField() == ChronoField.MONTH_OF_YEAR ? number : month;
            day = part.getField() == ChronoField.DAY_OF_MONTH ? number : day;
        }
        YearMonth of = YearMonth.of(year, month);
        return of.atDay(Math.min(day, of.lengthOfMonth()));
    }

    @Override
    String describe(LocalDate value, Locale language) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
                .withLocale(language)
                .format(value);
    }

    @Override
    LocalDate parse(String text) {
        // A time behind the date does not matter.
        Matcher time = TIME_BEHIND.matcher(text);
        String[] numbers = (time.matches() ? time.group(1) : text).trim().split("\\s*[-/.\\s]\\s*");
        if (numbers.length != 3) {
            return null;
        }
        int[] order = {1, 2, 3};
        for (int i = 0; i < 3; i++) {
            if (!numbers[i].matches("\\d{1,4}")) {
                return null;
            }
            ChronoField field = getParts().get(i).getField();
            order[i] = field == ChronoField.YEAR ? 0 : field == ChronoField.MONTH_OF_YEAR ? 1 : 2;
        }
        if (numbers[0].length() == 4) {
            order = new int[]{0, 1, 2};
        }
        int[] parts = new int[3];
        for (int i = 0; i < 3; i++) {
            parts[order[i]] = Integer.parseInt(numbers[i]);
            if (order[i] == 0 && numbers[i].length() != 4) {
                if (numbers[i].length() != 2) {
                    return null;
                }
                parts[0] += 2000;
            }
        }
        return LocalDate.of(parts[0], parts[1], parts[2]);
    }

    @Override
    LocalDate find(LocalDate next, int way) {
        LocalDate day = next;
        for (int i = 0; i < 366; i++) {
            if (!CalendarView.limit(day).equals(day)) {
                return null;
            }
            if (isAllowed(day)) {
                return day;
            }
            day = day.plusDays(way);
        }
        return null;
    }

    @Override
    boolean isAllowed(LocalDate next) {
        return calendar.isAllowed(accept(next));
    }

    @Override
    protected void onValueChanged() {
        super.onValueChanged();
        if (popup.isOpen()) {
            calendar.setValue(isMixed() ? null : getValue());
        }
    }

    @Override
    protected void onDetached() {
        popup.close();
        super.onDetached();
    }
}
