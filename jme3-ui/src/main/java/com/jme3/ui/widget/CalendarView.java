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
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The days of a month, to choose one. A click on the title shows the months of
 * the year, and another one the years. Style sheets call it "calendar-view", and
 * what is in it "calendar-title", "calendar-arrow", "calendar-weekday",
 * "calendar-day" with a "calendar-mark", and "calendar-cell" for months and years. Days have the states
 * "checked", "today", "outside" for those of other months, "marked", "disabled",
 * and "lit" for the one that the arrow keys start from.
 */
public class CalendarView extends ValueElement<LocalDate> {

    private static final int DAYS = 0;
    private static final int MONTHS = 1;
    private static final int YEARS = 2;
    private static final int CELLS = 12;
    /** Years have four digits everywhere here. */
    private static final LocalDate FIRST = LocalDate.of(1, 1, 1);
    private static final LocalDate LAST = LocalDate.of(9999, 12, 31);

    private final Label title = new Label("");
    private final UiElement dayGrid = new UiElement("calendar-grid").addClass("days");
    private final UiElement cellGrid = new UiElement("calendar-grid").addClass("cells");
    private final List<Label> weekdays = new ArrayList<>();
    private final List<Label> days = new ArrayList<>();
    private final List<Label> cells = new ArrayList<>();
    private final List<Consumer<LocalDate>> chooseListeners = new ArrayList<>();
    private Locale locale = Locale.getDefault();
    private LocalDate min;
    private LocalDate max;
    private LocalDate today;
    private Predicate<LocalDate> allowed = day -> true;
    private Predicate<LocalDate> marked = day -> false;
    private int level = DAYS;
    /** The day that the arrow keys start from. Its month is shown. */
    private LocalDate cursor;

    /**
     * Creates a calendar.
     *
     * @param value the day that is chosen at first, or null for none
     */
    public CalendarView(LocalDate value) {
        super("calendar-view", value);
        cursor = value == null ? getToday() : value;
        UiElement name = new UiElement("calendar-title").add(title);
        name.onClick(e -> {
            e.consume();
            show(cursor, Math.min(YEARS, level + 1));
        });
        add(new UiElement("calendar-head").add(arrow("chevron-left", -1), name, arrow("chevron-right", 1)), dayGrid,
                cellGrid);
        for (int i = 0; i < 7; i++) {
            Label label = new Label("");
            weekdays.add(label);
            dayGrid.add(new UiElement("calendar-weekday").add(label));
        }
        // Always six weeks, so that the size does not change with the month.
        for (int i = 0; i < 42; i++) {
            int index = i;
            dayGrid.add(cell("calendar-day", days, () -> choose(firstShown().plusDays(index)))
                    .add(new UiElement("calendar-mark")));
        }
        for (int i = 0; i < CELLS; i++) {
            int index = i;
            cellGrid.add(cell("calendar-cell", cells, () -> chooseCell(index)));
        }
        getInteraction().setFocusable(true);
        on(EventType.KEY_DOWN, this::key);
        on(EventType.FOCUS, e -> showAll());
        on(EventType.BLUR, e -> showAll());
        setValue(value);
        showAll();
    }

    private UiElement arrow(String icon, int way) {
        UiElement arrow = new UiElement("calendar-arrow").add(new Icon(icon));
        arrow.onClick(e -> {
            e.consume();
            turn(way);
        });
        return arrow;
    }

    private static UiElement cell(String type, List<Label> list, Runnable click) {
        Label label = new Label("");
        list.add(label);
        UiElement cell = new UiElement(type).add(label);
        cell.onClick(e -> {
            e.consume();
            click.run();
        });
        return cell;
    }

    /**
     * Uses the names of another language and the first day of the week there.
     *
     * @param locale the language and country
     * @return this calendar
     */
    public CalendarView setLocale(Locale locale) {
        this.locale = locale;
        showAll();
        return this;
    }

    /**
     * Sets the first and the last day.
     *
     * @param min the first day, or null for any
     * @param max the last day, or null for any
     * @return this calendar
     */
    public CalendarView setRange(LocalDate min, LocalDate max) {
        this.min = min;
        this.max = max;
        setValue(getValue());
        show(cursor, level);
        return this;
    }

    /**
     * Sets which days can be chosen, for example only working days.
     *
     * @param allowed tells whether a day can be chosen
     * @return this calendar
     */
    public CalendarView setAllowed(Predicate<LocalDate> allowed) {
        this.allowed = allowed;
        showAll();
        return this;
    }

    /**
     * Sets which days are marked, for example those with an event. Call it again
     * when they change.
     *
     * @param marked tells whether a day is marked
     * @return this calendar
     */
    public CalendarView setMarked(Predicate<LocalDate> marked) {
        this.marked = marked;
        showAll();
        return this;
    }

    /**
     * Sets the day that counts as today, for a game with a time of its own.
     *
     * @param today the day, or null for the real one
     * @return this calendar
     */
    public CalendarView setToday(LocalDate today) {
        this.today = today;
        if (getValue() == null) {
            cursor = inRange(getToday());
        }
        showAll();
        return this;
    }

    /**
     * Returns the day that counts as today.
     *
     * @return the day (not null)
     */
    public LocalDate getToday() {
        return today == null ? LocalDate.now() : today;
    }

    /**
     * Shows another month.
     *
     * @param month the month
     */
    public void showMonth(YearMonth month) {
        show(month.atDay(Math.min(cursor.getDayOfMonth(), month.lengthOfMonth())), DAYS);
    }

    /**
     * Returns the month that is shown.
     *
     * @return the month
     */
    public YearMonth getShownMonth() {
        return YearMonth.from(cursor);
    }

    /** Calls back when the user has chosen a day, even if it was chosen before. */
    void onChoose(Consumer<LocalDate> listener) {
        chooseListeners.add(listener);
    }

    /** Shows the month of the value, or that of today. */
    void showValue() {
        show(getValue() == null ? getToday() : getValue(), DAYS);
    }

    static LocalDate limit(LocalDate day) {
        return day.isBefore(FIRST) ? FIRST : day.isAfter(LAST) ? LAST : day;
    }

    private LocalDate inRange(LocalDate day) {
        return limit(min != null && day.isBefore(min) ? min : max != null && day.isAfter(max) ? max : day);
    }

    private void show(LocalDate day, int newLevel) {
        cursor = inRange(day);
        level = newLevel;
        showAll();
    }

    private LocalDate firstShown() {
        LocalDate first = cursor.withDayOfMonth(1);
        return first.minusDays((first.getDayOfWeek().getValue() - firstWeekday().getValue() + 7) % 7);
    }

    private DayOfWeek firstWeekday() {
        return WeekFields.of(locale).getFirstDayOfWeek();
    }

    private int firstYear() {
        return Math.floorDiv(cursor.getYear(), CELLS) * CELLS;
    }

    boolean isAllowed(LocalDate day) {
        return inRange(day).equals(day) && allowed.test(day);
    }

    private void choose(LocalDate day) {
        if (isAllowed(day)) {
            show(day, DAYS);
            edit(day);
            finishEdit();
            for (Consumer<LocalDate> listener : new ArrayList<>(chooseListeners)) {
                listener.accept(day);
            }
        }
    }

    private void chooseCell(int index) {
        LocalDate day = dayOfCell(index);
        if (isReachable(day)) {
            show(day, level - 1);
        }
    }

    private LocalDate dayOfCell(int index) {
        return level == MONTHS ? move(cursor, index + 1 - cursor.getMonthValue(), ChronoUnit.MONTHS)
                : move(cursor, firstYear() + index - cursor.getYear(), ChronoUnit.YEARS);
    }

    /** Tells whether a month or a year has a day in the range. */
    private boolean isReachable(LocalDate day) {
        LocalDate near = inRange(day);
        return near.getYear() == day.getYear() && (level == YEARS || near.getMonth() == day.getMonth());
    }

    private void turn(int way) {
        show(level == DAYS ? move(cursor, way, ChronoUnit.MONTHS)
                : move(cursor, level == MONTHS ? way : way * CELLS, ChronoUnit.YEARS), level);
    }

    private static LocalDate move(LocalDate day, int amount, ChronoUnit unit) {
        return day.plus(amount, unit);
    }

    private void key(KeyEvent e) {
        int across = level == DAYS ? 7 : 3;
        ChronoUnit unit = level == DAYS ? ChronoUnit.DAYS : level == MONTHS ? ChronoUnit.MONTHS : ChronoUnit.YEARS;
        switch (e.getKeyCode()) {
            case KeyInput.KEY_LEFT:
                show(move(cursor, -1, unit), level);
                break;
            case KeyInput.KEY_RIGHT:
                show(move(cursor, 1, unit), level);
                break;
            case KeyInput.KEY_UP:
                show(move(cursor, -across, unit), level);
                break;
            case KeyInput.KEY_DOWN:
                show(move(cursor, across, unit), level);
                break;
            case KeyInput.KEY_PGUP:
            case KeyInput.KEY_PGDN:
                int way = e.getKeyCode() == KeyInput.KEY_PGUP ? -1 : 1;
                if (e.isHeld(KeyEvent.SHIFT) && level == DAYS) {
                    show(move(cursor, way, ChronoUnit.YEARS), level);
                } else {
                    turn(way);
                }
                break;
            case KeyInput.KEY_HOME:
            case KeyInput.KEY_END:
                int since = (cursor.getDayOfWeek().getValue() - firstWeekday().getValue() + 7) % 7;
                if (level == DAYS) {
                    show(cursor.plusDays(e.getKeyCode() == KeyInput.KEY_HOME ? -since : 6 - since), level);
                }
                break;
            case KeyInput.KEY_RETURN:
            case KeyInput.KEY_NUMPADENTER:
            case KeyInput.KEY_SPACE:
                if (e.isRepeating()) {
                    break;
                }
                if (level == DAYS) {
                    choose(cursor);
                } else {
                    show(cursor, level - 1);
                }
                break;
            case KeyInput.KEY_ESCAPE:
                if (level == DAYS) {
                    return;
                }
                show(cursor, DAYS);
                break;
            default:
                return;
        }
        e.consume();
    }

    private String nameOf(Month month, TextStyle style) {
        return month.getDisplayName(style, locale);
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        String pattern =
                level == DAYS ? "EEEE d MMMM yyyy" : level == MONTHS ? "LLLL yyyy" : "yyyy";
        String text = DateTimeFormatter.ofPattern(pattern, locale).format(cursor);
        boolean chosen = !isMixed() && cursor.equals(getValue()) && level == DAYS;
        return text
                + (chosen ? ", " + narrator.translate("chosen") : "")
                + (level == DAYS && !isAllowed(cursor)
                        ? ", " + narrator.translate("not available")
                        : "");
    }

    private void showAll() {
        dayGrid.setShown(level == DAYS);
        cellGrid.setShown(level != DAYS);
        title.setText(level == DAYS ? nameOf(cursor.getMonth(), TextStyle.FULL_STANDALONE) + " " + cursor.getYear()
                : level == MONTHS ? String.valueOf(cursor.getYear())
                : Math.max(1, firstYear()) + " – " + Math.min(9999, firstYear() + CELLS - 1));
        boolean focused = hasState("focus");
        if (level == DAYS) {
            for (int i = 0; i < 7; i++) {
                weekdays.get(i).setText(firstWeekday().plus(i).getDisplayName(TextStyle.SHORT_STANDALONE, locale));
            }
            LocalDate first = firstShown();
            for (int i = 0; i < days.size(); i++) {
                LocalDate day = first.plusDays(i);
                UiElement cell = days.get(i).getParentElement();
                days.get(i).setText(String.valueOf(day.getDayOfMonth()));
                cell.setState("outside", day.getMonth() != cursor.getMonth());
                cell.setState("today", day.equals(getToday()));
                cell.setState("checked", !isMixed() && day.equals(getValue()));
                cell.setState("marked", marked.test(day));
                cell.getElements().get(1).setShown(marked.test(day));
                cell.setState("disabled", !isAllowed(day));
                cell.setState("lit", focused && day.equals(cursor));
            }
            return;
        }
        for (int i = 0; i < CELLS; i++) {
            LocalDate day = dayOfCell(i);
            UiElement cell = cells.get(i).getParentElement();
            boolean months = level == MONTHS;
            cells.get(i).setText(months ? nameOf(Month.of(i + 1), TextStyle.SHORT_STANDALONE)
                    : limit(day).equals(day) ? String.valueOf(firstYear() + i) : "");
            cell.setState("today", isSame(day, getToday()));
            cell.setState("checked", !isMixed() && isSame(day, getValue()));
            cell.setState("disabled", !isReachable(day));
            cell.setState("lit", focused && isSame(day, cursor));
        }
    }

    private boolean isSame(LocalDate a, LocalDate b) {
        return b != null && a.getYear() == b.getYear() && (level == YEARS || a.getMonth() == b.getMonth());
    }

    @Override
    protected LocalDate accept(LocalDate next) {
        return next == null ? null : inRange(next);
    }

    @Override
    protected void onValueChanged() {
        if (getValue() != null) {
            cursor = getValue();
        }
        showAll();
    }
}
