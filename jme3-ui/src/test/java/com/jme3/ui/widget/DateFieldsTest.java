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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.KeyEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Entering dates and times, and choosing a day.
 */
public class DateFieldsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);
    private final List<Object> events = new ArrayList<>();
    private TestPanel panel;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 500);
    }

    private <T extends ValueElement<?>> T show(T field) {
        field.onChange(events::add);
        panel.getRoot().add(field);
        panel.update(3);
        return field;
    }

    private void focus(UiElement e) {
        panel.getInput().setFocus(e, true);
        panel.update();
    }

    private static String shown(UiElement field) {
        StringBuilder sb = new StringBuilder();
        for (UiElement e : field.getElements()) {
            sb.append(e instanceof Label ? ((Label) e).getText() : "");
        }
        return sb.toString();
    }

    @Test
    public void formOfTheCountry() {
        assertEquals("23/12/2026", shown(new DateField(DAY).setLocale(Locale.UK)));
        assertEquals("12/23/2026", shown(new DateField(DAY).setLocale(Locale.US)));
        assertEquals("23.12.2026", shown(new DateField(DAY).setLocale(Locale.GERMANY)));
        assertEquals("2026-12-23", shown(new DateField(DAY).setLocale(Locale.ROOT)));
        LocalTime time = LocalTime.of(0, 5, 9);
        assertEquals("00:05", shown(new TimeField(time).setLocale(Locale.GERMANY)));
        assertEquals("12:05 AM", shown(new TimeField(time).setLocale(Locale.US)));
        assertEquals("00:05:09", shown(new TimeField(time).setLocale(Locale.US).setTwelveHours(false).setSeconds(true)));
    }

    @Test
    public void everyCountryHasAllParts() {
        for (Locale locale : Locale.getAvailableLocales()) {
            String date = shown(new DateField(DAY).setLocale(locale));
            assertTrue(date.contains("23") && date.contains("12") && date.contains("2026"), locale + " " + date);
            String time = shown(new TimeField(LocalTime.of(9, 41)).setLocale(locale));
            assertTrue(time.contains("09") && time.contains("41"), locale + " " + time);
        }
    }

    @Test
    public void typingADate() {
        DateField field = show(new DateField(LocalDate.of(2026, 2, 3)).setLocale(Locale.UK));
        focus(field);
        // February has no 31st, but the month comes next.
        panel.type("31");
        assertEquals(List.of(), events);
        assertEquals("31/02/2026", shown(field));
        panel.type("3");
        assertEquals("31/03/2026", shown(field));
        panel.type("2027");
        assertEquals(List.of(LocalDate.of(2027, 3, 31)), events);
        panel.key(KeyInput.KEY_HOME);
        // Short numbers, with what people write between them.
        panel.type("5.6.28");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(LocalDate.of(2028, 6, 5), field.getValue());
        panel.key(KeyInput.KEY_HOME);
        panel.type("3102");
        focus(null);
        assertEquals(LocalDate.of(2028, 2, 29), field.getValue());
        focus(field);
        panel.type("7");
        panel.key(KeyInput.KEY_ESCAPE);
        focus(null);
        assertEquals(LocalDate.of(2028, 2, 29), field.getValue());
    }

    @Test
    public void typingIntoAnEmptyField() {
        DateField field = show(new DateField(null).setLocale(Locale.UK).setOptional(true));
        assertEquals("dd/mm/yyyy", shown(field));
        focus(field);
        panel.type("12");
        focus(null);
        assertNull(field.getValue());
        assertEquals("dd/mm/yyyy", shown(field), "one number is not a date");
        focus(field);
        panel.type("01021999");
        assertEquals(LocalDate.of(1999, 2, 1), field.getValue());
        panel.key(KeyInput.KEY_DELETE);
        assertNull(field.getValue());
        assertEquals(Arrays.asList(LocalDate.of(1999, 2, 1), null), events);
        field.getCalendar().setToday(DAY);
        panel.key(KeyInput.KEY_UP);
        assertEquals(DAY, field.getValue());
    }

    @Test
    public void typingATime() {
        TimeField field = show(new TimeField(LocalTime.of(8, 30, 17)).setLocale(Locale.UK));
        focus(field);
        panel.type("9");
        panel.type("5");
        focus(null);
        assertEquals(LocalTime.of(9, 5, 17), field.getValue(), "seconds that are not shown stay");
        focus(field);
        // There is no hour 25, so the 5 is for the minutes.
        panel.type("25");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(LocalTime.of(2, 5, 17), field.getValue());
        focus(null);
        focus(field);
        field.setTwelveHours(true);
        panel.key(KeyInput.KEY_HOME);
        panel.type("1200a");
        assertEquals(LocalTime.of(0, 0, 17), field.getValue());
        panel.type("p");
        assertEquals(LocalTime.of(12, 0, 17), field.getValue());
        panel.key(KeyInput.KEY_DOWN);
        assertEquals(LocalTime.of(0, 0, 17), field.getValue());
    }

    @Test
    public void arrowsCountOn() {
        DateField date = show(new DateField(LocalDate.of(2026, 12, 31)).setLocale(Locale.UK));
        focus(date);
        panel.key(KeyInput.KEY_UP);
        assertEquals(LocalDate.of(2027, 1, 1), date.getValue());
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_DOWN);
        assertEquals(LocalDate.of(2026, 11, 30), date.getValue());
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_UP, KeyEvent.CTRL);
        assertEquals(LocalDate.of(2036, 11, 30), date.getValue());
        date.setRange(LocalDate.of(2030, 1, 1), LocalDate.of(2030, 12, 31));
        assertEquals(LocalDate.of(2030, 12, 31), date.getValue());
        TimeField time = show(new TimeField(LocalTime.of(23, 59)).setLocale(Locale.UK));
        focus(time);
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_UP);
        assertEquals(LocalTime.MIDNIGHT, time.getValue());
        time.setRange(LocalTime.MIDNIGHT, LocalTime.of(8, 0));
        panel.key(KeyInput.KEY_DOWN);
        assertEquals(LocalTime.MIDNIGHT, time.getValue(), "it stops at the start of the range");
    }

    @Test
    public void copyAndPaste() {
        DateField field = show(new DateField(DAY).setLocale(Locale.UK));
        focus(field);
        panel.key(KeyInput.KEY_C, KeyEvent.CTRL);
        assertEquals("2026-12-23", panel.getInput().getClipboard().getText());
        panel.getInput().getClipboard().setText(" 2025-01-31\n");
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        assertEquals(LocalDate.of(2025, 1, 31), field.getValue());
        panel.getInput().getClipboard().setText("2/5/2024");
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        assertEquals(LocalDate.of(2024, 5, 2), field.getValue());
        panel.getInput().getClipboard().setText("nonsense");
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        focus(null);
        assertEquals(LocalDate.of(2024, 5, 2), field.getValue());
    }

    @Test
    public void choosingInTheCalendar() {
        DateField field = show(new DateField(DAY).setLocale(Locale.UK));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        assertNotNull(panel.find("calendar-view", 0));
        assertEquals("December 2026", text("calendar-title", 0));
        assertEquals("30", text("calendar-day", 0));
        panel.click(panel.find("calendar-arrow", 1));
        assertEquals("January 2027", text("calendar-title", 0));
        panel.click(panel.find("calendar-title", 0));
        panel.click(panel.find("calendar-title", 0));
        assertEquals("2016 – 2027", text("calendar-title", 0));
        panel.click(panel.find("calendar-cell", 0));
        panel.click(panel.find("calendar-cell", 1));
        assertEquals("February 2016", text("calendar-title", 0));
        panel.click(panel.find("calendar-day", 28));
        panel.update(2);
        assertNull(panel.find("calendar-view", 0));
        assertEquals(List.of(LocalDate.of(2016, 2, 29)), events);
        // With the keyboard.
        assertEquals(field, panel.getInput().getFocus());
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_PGUP, KeyEvent.SHIFT);
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        assertEquals(LocalDate.of(2015, 3, 13), field.getValue());
        panel.key(KeyInput.KEY_F4);
        panel.key(KeyInput.KEY_RIGHT);
        panel.key(KeyInput.KEY_ESCAPE);
        panel.update(2);
        assertNull(panel.find("calendar-view", 0));
        assertEquals(2, events.size());
    }

    private String text(String type, int index) {
        return ((Label) panel.find(type, index).getElements().get(0)).getText();
    }

    @Test
    public void daysThatCantBeChosen() {
        CalendarView view = show(new CalendarView(DAY).setLocale(Locale.UK).setToday(DAY)
                .setAllowed(day -> day.getDayOfWeek() != DayOfWeek.SUNDAY)
                .setRange(LocalDate.of(2026, 11, 20), LocalDate.of(2027, 1, 10)));
        assertTrue(panel.find("calendar-day", 6).hasState("disabled"));
        panel.click(panel.find("calendar-day", 6));
        assertEquals(DAY, view.getValue());
        for (int i = 0; i < 5; i++) {
            panel.click(panel.find("calendar-arrow", 0));
        }
        assertEquals(YearMonth.of(2026, 11), view.getShownMonth());
        view.showMonth(YearMonth.of(2030, 1));
        assertEquals(YearMonth.of(2027, 1), view.getShownMonth());
        panel.click(panel.find("calendar-title", 0));
        assertFalse(panel.find("calendar-cell", 0).hasState("disabled"));
        assertTrue(panel.find("calendar-cell", 1).hasState("disabled"));
    }

    @Test
    public void everyMonthShowsItsDays() {
        CalendarView view = show(new CalendarView(DAY));
        Random random = new Random(4);
        Locale[] locales = {Locale.UK, Locale.US, new Locale("ar", "EG"), Locale.FRANCE};
        for (int i = 0; i < 300; i++) {
            YearMonth month = YearMonth.of(1 + random.nextInt(9998), 1 + random.nextInt(12));
            view.setLocale(locales[i % locales.length]);
            view.showMonth(month);
            int days = 0;
            for (int j = 0; j < 42; j++) {
                if (!panel.find("calendar-day", j).hasState("outside")) {
                    days++;
                    assertEquals("" + days, text("calendar-day", j));
                }
            }
            assertEquals(month.lengthOfMonth(), days, month.toString());
        }
    }

    @Test
    public void dateAndTime() {
        AtomicReference<LocalDateTime> model = new AtomicReference<>(LocalDateTime.of(2026, 12, 31, 23, 59, 30));
        DateTimeField field = show(new DateTimeField(null).setLocale(Locale.UK));
        field.bind(model::get, model::set);
        assertEquals("31/12/2026", shown(field.getDateField()));
        focus(field.getTimeField());
        panel.type("7");
        panel.update(3);
        assertEquals("07:59", shown(field.getTimeField()), "the bound value must not get in the way");
        panel.type("15");
        assertEquals(LocalDateTime.of(2026, 12, 31, 7, 15, 30), model.get());
        focus(field.getDateField());
        panel.type("01");
        focus(null);
        assertEquals(LocalDateTime.of(2026, 12, 1, 7, 15, 30), model.get());
        model.set(LocalDateTime.of(2000, 1, 2, 3, 4));
        panel.update(2);
        assertEquals("02/01/2000", shown(field.getDateField()));
        field.setMixed(true);
        focus(field.getDateField());
        panel.type("05");
        focus(null);
        assertTrue(field.isMixed(), "one number can't be the date of all");
        assertEquals(2, events.size());
        field.setMixed(false);
        field.setRange(LocalDateTime.of(2000, 1, 2, 3, 0), LocalDateTime.of(2000, 1, 2, 5, 0));
        focus(field.getTimeField());
        panel.type("2300");
        assertEquals(LocalDateTime.of(2000, 1, 2, 5, 0), model.get());
        assertEquals("05:00", shown(field.getTimeField()));
    }

    @Test
    public void arrowsSkipDaysThatCantBeChosen() {
        DateField field = show(new DateField(LocalDate.of(2026, 12, 25)).setLocale(Locale.UK));
        field.getCalendar().setAllowed(day -> day.getDayOfWeek().getValue() < 6);
        focus(field);
        panel.key(KeyInput.KEY_UP);
        assertEquals(LocalDate.of(2026, 12, 28), field.getValue());
        panel.key(KeyInput.KEY_DOWN);
        assertEquals(LocalDate.of(2026, 12, 25), field.getValue());
        field.getCalendar().setAllowed(day -> false);
        panel.key(KeyInput.KEY_UP);
        assertEquals(LocalDate.of(2026, 12, 25), field.getValue());
    }

    @Test
    public void aClickChoosesTheNumber() {
        DateField field = show(new DateField(DAY).setLocale(Locale.UK));
        UiElement month = field.getElements().get(2);
        panel.clickAt(panel.left(month) + 5, panel.top(month) + 5, 0);
        assertTrue(month.hasState("current"));
        panel.type("11");
        assertTrue(field.getElements().get(4).hasState("current"));
        focus(null);
        assertEquals(LocalDate.of(2026, 11, 23), field.getValue());
        assertFalse(field.getElements().get(4).hasState("current"));
    }
}
