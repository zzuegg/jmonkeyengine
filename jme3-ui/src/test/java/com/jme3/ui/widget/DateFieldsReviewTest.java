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

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.input.KeyInput;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.event.KeyEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Every test asserts the right behavior. */
public class DateFieldsReviewTest {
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

    private String text(String type, int index) {
        return ((Label) panel.find(type, index).getElements().get(0)).getText();
    }

    private void paste(String text) {
        panel.getInput().getClipboard().setText(text);
        panel.key(KeyInput.KEY_V, KeyEvent.CTRL);
        panel.update(2);
    }

    private LocalDate pasteDate(Locale locale, String text) {
        DateField f = show(new DateField(DAY).setLocale(locale));
        focus(f);
        paste(text);
        focus(null);
        f.removeFromParent();
        return f.getValue();
    }

    // ---- clamped by the range of the whole field
    @Test
    public void refusedTimeIsNotShown() {
        DateTimeField f =
                show(
                        new DateTimeField(LocalDateTime.of(2026, 1, 2, 9, 0))
                                .setLocale(Locale.UK)
                                .setRange(
                                        LocalDateTime.of(2026, 1, 2, 9, 0),
                                        LocalDateTime.of(2026, 1, 5, 17, 0)));
        focus(f.getTimeField());
        panel.type("0700");
        focus(null);
        panel.update(3);
        assertEquals(LocalDateTime.of(2026, 1, 2, 9, 0), f.getValue());
        assertEquals("09:00", shown(f.getTimeField()));
    }

    @Test
    public void refusedArrowIsNotShown() {
        AtomicReference<LocalDateTime> model =
                new AtomicReference<>(LocalDateTime.of(2026, 1, 2, 9, 0));
        DateTimeField f =
                show(
                        new DateTimeField(null)
                                .setLocale(Locale.UK)
                                .setRange(
                                        LocalDateTime.of(2026, 1, 2, 9, 0),
                                        LocalDateTime.of(2026, 1, 5, 17, 0)));
        f.bind(model::get, model::set);
        focus(f.getTimeField());
        for (int i = 0; i < 3; i++) panel.key(KeyInput.KEY_DOWN);
        focus(null);
        panel.update(3);
        assertEquals("09:00", shown(f.getTimeField()));
    }

    // ---- pasting
    @Test
    public void pasteIsoWithTime() {
        LocalDate d = pasteDate(Locale.UK, "2024-05-02T10:30");
        assertTrue(d.equals(DAY) || d.equals(LocalDate.of(2024, 5, 2)), "" + d);
    }

    @Test
    public void pasteDateWithTimeBehind() {
        LocalDate d = pasteDate(Locale.UK, "02/05/2024 10:30");
        assertTrue(d.equals(DAY) || d.equals(LocalDate.of(2024, 5, 2)), "" + d);
    }

    @Test
    public void pasteWithMonthName() {
        LocalDate d = pasteDate(Locale.UK, "15 Jan 2025");
        assertTrue(d.equals(DAY) || d.equals(LocalDate.of(2025, 1, 15)), "" + d);
    }

    @Test
    public void pasteWrongDate() {
        assertEquals(DAY, pasteDate(Locale.UK, "2024-13-45"));
    }

    @Test
    public void pasteOtherOrder() {
        assertEquals(DAY, pasteDate(Locale.US, "31/12/2025"));
    }

    @Test
    public void pasteTimeWithSeconds() {
        TimeField f = show(new TimeField(LocalTime.of(1, 2)).setLocale(Locale.UK));
        focus(f);
        paste("9:05:33");
        focus(null);
        assertEquals(LocalTime.of(9, 5), f.getValue().withSecond(0));
    }

    @Test
    public void controlpasteAmericanTime() {
        TimeField f = show(new TimeField(LocalTime.of(1, 2)).setLocale(Locale.US));
        focus(f);
        paste("9:05 PM");
        assertEquals(LocalTime.of(21, 5), f.getValue());
    }

    // ---- years 1 and 9999
    @Test
    public void lastYear() {
        DateField f = show(new DateField(LocalDate.of(9999, 6, 1)).setLocale(Locale.UK));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_UP);
        assertEquals("01/06/9999", shown(f));
    }

    @Test
    public void firstYear() {
        DateField f = show(new DateField(LocalDate.of(1, 6, 1)).setLocale(Locale.UK));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.key(KeyInput.KEY_DOWN);
        panel.key(KeyInput.KEY_DOWN);
        assertEquals("01/06/0001", shown(f));
    }

    private String lit(LocalDate day) {
        CalendarView v = show(new CalendarView(day).setLocale(Locale.UK).setToday(DAY));
        panel.click(panel.find("calendar-title", 0));
        panel.click(panel.find("calendar-title", 0));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (panel.find("calendar-cell", i).hasState("checked"))
                sb.append(text("calendar-cell", i)).append(' ');
        }
        return sb.toString().trim();
    }

    @Test
    public void yearCellsAtTheEnd() {
        assertEquals("9998", lit(LocalDate.of(9998, 1, 1)));
    }

    @Test
    public void yearCellsAtTheStart() {
        assertEquals("5", lit(LocalDate.of(5, 1, 1)));
    }

    @Test
    public void lastYearsCanBeReached() {
        lit(LocalDate.of(9990, 1, 1));
        panel.click(panel.find("calendar-arrow", 1));
        assertTrue(text("calendar-title", 0).startsWith("9996"), text("calendar-title", 0));
    }

    @Test
    public void endKeyInTheLastWeek() {
        CalendarView v = show(new CalendarView(LocalDate.of(9999, 12, 31)).setLocale(Locale.UK));
        focus(v);
        panel.key(KeyInput.KEY_END);
        assertEquals(9999, v.getShownMonth().getYear());
    }

    // ---- halves of the day
    @Test
    public void koreanDigitsFirst() {
        TimeField f = show(new TimeField(LocalTime.of(8, 0)).setLocale(Locale.KOREA));
        focus(f);
        panel.type("930");
        focus(null);
        assertEquals(LocalTime.of(9, 30), f.getValue());
    }

    @Test
    public void taiwanOrder() {
        String s = shown(new TimeField(LocalTime.of(9, 41)).setLocale(Locale.TAIWAN));
        assertFalse(Character.isDigit(s.charAt(0)), s);
    }

    @Test
    public void bembaAfternoon() {
        Locale l = new Locale("bem");
        TimeField f = show(new TimeField(LocalTime.of(8, 0)).setLocale(l));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.type("a");
        focus(null);
        assertEquals(20, f.getValue().getHour(), shown(f));
    }

    @Test
    public void sorbianSeparator() {
        assertEquals(
                "09:41", shown(new TimeField(LocalTime.of(9, 41)).setLocale(new Locale("hsb"))));
    }

    @Test
    public void typing24HoursInto12() {
        TimeField f = show(new TimeField(LocalTime.of(8, 0)).setLocale(Locale.US));
        focus(f);
        panel.type("1545");
        focus(null);
        assertEquals(LocalTime.of(15, 45), f.getValue());
    }

    @Test
    public void typing9p() {
        TimeField f = show(new TimeField(LocalTime.of(8, 0)).setLocale(Locale.US));
        focus(f);
        panel.type("9p");
        focus(null);
        assertEquals(LocalTime.of(21, 0), f.getValue());
    }

    @Test
    public void typingWithSpacesAroundSeparators() {
        DateField f = show(new DateField(DAY).setLocale(Locale.UK));
        focus(f);
        panel.type("5. 6. 28");
        focus(null);
        assertEquals(LocalDate.of(2028, 6, 5), f.getValue());
    }

    // ---- empty, mixed
    private AtomicReference<LocalDate> a, b;
    private History history;
    private DateField field;

    private void two(LocalDate x, LocalDate y) {
        a = new AtomicReference<>(x);
        b = new AtomicReference<>(y);
        history = new History();
        PropertyPanel p = new PropertyPanel().setHistory(history);
        p.each(
                List.of(a, b),
                o -> {
                    DateField f =
                            p.date("Day", o::get, o::set).setOptional(true).setLocale(Locale.UK);
                    field = field == null ? f : field;
                });
        panel.getRoot().add(p);
        panel.update(3);
        field = (DateField) panel.find("date-field", 0);
    }

    @Test
    public void deleteWhenTheFirstIsEmpty() {
        two(null, DAY);
        assertTrue(field.isMixed());
        focus(field);
        panel.key(KeyInput.KEY_DELETE);
        focus(null);
        assertNull(b.get());
    }

    @Test
    public void deleteWhenTheSecondIsEmpty() {
        two(DAY, null);
        assertTrue(field.isMixed());
        focus(field);
        panel.key(KeyInput.KEY_DELETE);
        focus(null);
        assertNull(a.get());
    }

    @Test
    public void controlmixedTypingAndUndo() {
        two(LocalDate.of(2000, 1, 1), DAY);
        focus(field);
        panel.type("05");
        focus(null);
        assertEquals(DAY, b.get());
        focus(field);
        panel.type("05062020");
        focus(null);
        panel.update(2);
        assertEquals(LocalDate.of(2020, 6, 5), a.get());
        assertEquals(a.get(), b.get());
        history.undo();
        panel.update(2);
        assertEquals(LocalDate.of(2000, 1, 1), a.get());
        assertEquals(DAY, b.get());
        assertTrue(field.isMixed());
    }

    @Test
    public void arrowsAndTypingAreTwoSteps() {
        two(DAY, DAY);
        focus(field);
        panel.key(KeyInput.KEY_UP);
        panel.type("05062020");
        focus(null);
        history.undo();
        panel.update(2);
        assertEquals(DAY.plusDays(1), a.get());
    }

    @Test
    public void controlundoOfTheCalendar() {
        two(DAY, LocalDate.of(2000, 1, 1));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        panel.click(panel.find("calendar-day", 10));
        panel.update(2);
        assertEquals(a.get(), b.get());
        history.undo();
        panel.update(2);
        assertEquals(DAY, a.get());
        assertEquals(LocalDate.of(2000, 1, 1), b.get());
    }

    @Test
    public void halfTypedYear() {
        DateField f = show(new DateField(DAY).setLocale(Locale.UK));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.type("202");
        focus(null);
        assertTrue(f.getValue().getYear() > 1000, "" + f.getValue());
    }

    @Test
    public void enterWithEmptyFieldHalfTyped() {
        DateField f = show(new DateField(null).setLocale(Locale.UK));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.type("27");
        panel.key(KeyInput.KEY_RETURN);
        panel.key(KeyInput.KEY_HOME);
        panel.type("0506");
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(LocalDate.of(2027, 6, 5), f.getValue());
    }

    @Test
    public void allPartsTypedFromTheEnd() {
        DateField f = show(new DateField(null).setLocale(Locale.UK));
        focus(f);
        panel.key(KeyInput.KEY_END);
        panel.type("2027");
        panel.key(KeyInput.KEY_HOME);
        panel.type("0506");
        focus(null);
        assertEquals(LocalDate.of(2027, 6, 5), f.getValue());
    }

    // ---- popup and focus
    @Test
    public void buttonCloses() {
        show(new DateField(DAY).setLocale(Locale.UK));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        assertNotNull(panel.find("calendar-view", 0));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        assertNull(panel.find("calendar-view", 0));
    }

    @Test
    public void removedWhileOpen() {
        DateField f = show(new DateField(DAY).setLocale(Locale.UK));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        f.removeFromParent();
        panel.update(2);
        assertNull(panel.find("calendar-view", 0));
        assertNull(panel.getInput().getFocus(), "" + panel.getInput().getFocus());
    }

    @Test
    public void typingBesideTheOpenCalendar() {
        DateField f = show(new DateField(DAY).setLocale(Locale.UK));
        panel.click(panel.find("date-button", 0));
        panel.update(2);
        panel.clickAt(panel.left(f) + 12, panel.top(f) + 15, 0);
        panel.update(2);
        panel.type("01022020");
        panel.update(2);
        assertTrue(
                panel.find("calendar-view", 0) == null
                        || text("calendar-title", 0).equals("February 2020"));
    }

    @Test
    public void typedDayMustBeAllowed() {
        DateField f = show(new DateField(DAY).setLocale(Locale.UK));
        f.getCalendar().setAllowed(d -> d.getDayOfWeek() != DayOfWeek.SUNDAY);
        focus(f);
        panel.type("27122026");
        focus(null);
        assertNotEquals(DayOfWeek.SUNDAY, f.getValue().getDayOfWeek());
    }

    @Test
    public void afternoonRangeDown() {
        TimeField f =
                show(
                        new TimeField(LocalTime.of(17, 0))
                                .setLocale(Locale.UK)
                                .setRange(LocalTime.of(8, 0), LocalTime.of(17, 30)));
        focus(f);
        panel.key(KeyInput.KEY_UP, KeyEvent.CTRL);
        assertEquals(LocalTime.of(17, 30), f.getValue());
    }

    @Test
    public void controlboundValueWaitsWhileTyping() {
        AtomicReference<LocalTime> m = new AtomicReference<>(LocalTime.of(8, 0));
        TimeField f = show(new TimeField(null).setLocale(Locale.UK));
        f.bind(m::get, m::set);
        focus(f);
        panel.type("0");
        m.set(LocalTime.of(10, 44));
        panel.update(3);
        panel.key(KeyInput.KEY_ESCAPE);
        panel.update(3);
        assertEquals("10:44", shown(f));
    }

    @Test
    public void randomTyping() {
        Random r = new Random(7);
        for (Locale l : List.of(Locale.UK, Locale.US, Locale.JAPAN, Locale.KOREA, Locale.GERMANY)) {
            DateField f = show(new DateField(DAY).setLocale(l));
            for (int i = 0; i < 200; i++) {
                LocalDate d =
                        LocalDate.of(1000 + r.nextInt(9000), 1 + r.nextInt(12), 1)
                                .plusDays(r.nextInt(28));
                String s = shown(new DateField(d).setLocale(l));
                focus(f);
                panel.type(r.nextBoolean() ? s : s.replaceAll("[^0-9]", ""));
                focus(null);
                assertEquals(d, f.getValue(), l + " " + s);
            }
        }
    }
}
