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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.ui.TestPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextFlow;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lines, tags, links and typing of rich text.
 */
public class RichTextTest {

    private final List<String> events = new ArrayList<>();
    private TestPanel panel;
    private UiFont font;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
        font = panel.getRoot().getContext().getFont("Interface/Fonts/Inter/Inter-Regular.ttf");
    }

    private RichText show(String markup, String css) {
        RichText text = new RichText(markup);
        text.onLink(events::add);
        text.css(css);
        panel.getRoot().add(text);
        panel.update(3);
        return text;
    }

    private TextFlow.Run run(String text) {
        return new TextFlow.Run(text, font, 14, 1, 0);
    }

    /** What each line says, from the left. */
    private static List<String> lines(TextFlow flow) {
        List<String> lines = new ArrayList<>();
        float bottom = -1;
        for (TextFlow.Piece p : flow.getPieces()) {
            String s = p.getLayout() == null ? "#" : p.getLayout().getText().replace("\u200f", "");
            if (p.getY() >= bottom) {
                lines.add(s);
                bottom = p.getY() + p.getHeight();
            } else {
                lines.set(lines.size() - 1, lines.get(lines.size() - 1) + "|" + s);
            }
        }
        return lines;
    }

    @Test
    public void linesBreakLikeThoseOfALabel() {
        String text = "The quick brown fox jumps over the lazy dog, and then it runs back home again.";
        RichText rich = show(RichText.escape(text), "width: 150px; line-height: 1");
        Label label = new Label(text);
        label.css("width: 150px");
        panel.getRoot().add(label);
        panel.update(2);
        assertEquals(label.getHeight(), rich.getHeight());
        assertTrue(rich.getHeight() > 60);
    }

    @Test
    public void wordsStayTogetherAcrossSpans() {
        TextFlow flow = new TextFlow(List.of(run("one two thr"), run("ee"), run(" four")), 60);
        assertEquals(List.of("one two", "thr|ee", "four"), lines(flow));
    }

    @Test
    public void boxesBreakButKeepTheirComma() {
        TextFlow flow = new TextFlow(List.of(run("aaaa"), new TextFlow.Run(20, 10, 14), run(", bbbb")), 45);
        assertEquals(List.of("aaaa", "#|,", "bbbb"), lines(flow));
        flow = new TextFlow(List.of(run("aaaa"), new TextFlow.Run(20, 60, 14), run(" b\n\nc")), 500);
        assertEquals(3, flow.getLineCount());
        TextFlow.Piece box = flow.getPieces().get(1);
        assertEquals(0, box.getY(), "the tall box makes the line taller");
        assertTrue(flow.getPieces().get(0).getY() > 15);
        assertTrue(flow.getPieces().get(3).getY() > 70, "an empty line has a height");
    }

    @Test
    public void textFromRightToLeft() {
        // Two spans of Hebrew: the first is at the right, and the comma of it at its left.
        TextFlow flow = new TextFlow(List.of(run("\u05d0\u05d1, "), run("\u05d2\u05d3"), run("!")), 500);
        assertEquals(List.of("!|\u05d2\u05d3|\u05d0\u05d1, "), lines(flow));
        flow.align(Styles.TextAlign.START, 300);
        TextFlow.Piece first = flow.getPieces().get(2);
        assertEquals(300, first.getX() + first.getWidth(), 1);
        flow = new TextFlow(List.of(run("say \u05d0\u05d1 "), run("\u05d2\u05d3 now")), 500);
        assertEquals(List.of("say |\u05d2\u05d3|\u05d0\u05d1 | now"), lines(flow));
    }

    @Test
    public void emptyTextsAreFine() {
        assertEquals(0, new TextFlow(List.of(), 100).getHeight());
        assertTrue(new TextFlow(List.of(run("")), 100).getHeight() > 10);
        assertEquals(2, new TextFlow(List.of(run(""), run("a\n"), run("")), 100).getLineCount());
        show("", "");
        show("<b></b><icon name=check/>", "width: 0px");
    }

    @Test
    public void tags() {
        RichText text = show("a &lt;b&gt; <b class='x y'>bold <color=#ff0000>red</color></b><br/><icon name=\"check\"/> "
                + "<size=30>big</size>", "");
        assertEquals("a <b> bold red\n\ufffc big", text.getPlainText());
        UiElement red = panel.find("span", 3);
        assertEquals("red", ((Span) red.getElements().get(0)).getText());
        assertEquals(1, red.getStyle(Styles.COLOR).r);
        assertTrue(red.getStyle(Styles.FONT).contains("Bold"));
        assertEquals(red.getStyle(Styles.COLOR), red.getElements().get(0).getStyle(Styles.COLOR));
        assertTrue(red.getParentElement().hasStyleClass("y"));
        RichText.define("coin", a -> new UiElement("coin").css("size: " + a.apply("size")));
        text.setMarkup("<coin size='9px'/>");
        panel.update(2);
        assertEquals(9, panel.find("coin", 0).getWidth());
    }

    @Test
    public void wrongTagsAreReported() {
        RichText text = new RichText("fine");
        for (String wrong : new String[]{"<b>a", "a</b>", "<b><u>x</b></u>", "1 < 2", "<icon/>", "<icon name='none'/>",
            "<color>x</color>", "<a href>x</a>"}) {
            assertThrows(IllegalArgumentException.class, () -> text.setMarkup(wrong), wrong);
        }
        assertEquals("fine", text.getPlainText());
        text.setMarkup(RichText.escape("<b> & &lt;"));
        assertEquals("<b> & &lt;", text.getPlainText());
    }

    @Test
    public void linksOnSeveralLines() {
        RichText text = show("Some words <a href=\"far\">a link that is <b>much</b> too long</a> end", "width: 130px");
        UiElement link = panel.find("link", 0);
        assertTrue(link.getHeight() > 40);
        // The end of the last line is in the box of the link, but not in the link.
        float bottom = panel.top(text) + text.getHeight() - 5;
        panel.clickAt(panel.left(text) + 45, bottom, 0);
        assertEquals(List.of(), events);
        panel.clickAt(panel.left(text) + 5, bottom, 0);
        assertEquals(List.of("far"), events);
        UiElement bold = panel.find("span", 2);
        panel.clickAt(panel.left(text) + 65, panel.top(text) + 25, 0);
        assertEquals(2, events.size());
        assertTrue(link.hasState("hover"));
        assertEquals("much", ((Span) bold.getElements().get(0)).getText());
        assertTrue(bold.getX() >= 0 && bold.getY() > 0);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(3, events.size(), "the keyboard follows it too");
    }

    @Test
    public void typing() {
        RichText text = new RichText("ab<icon name='check'/>cd");
        text.typeOut(60, () -> events.add("done"));
        panel.getRoot().add(text);
        panel.update(1);
        UiElement icon = panel.find("icon", 0);
        assertEquals(0, icon.getStyle(Styles.OPACITY));
        assertTrue(text.isTypingOut());
        float width = text.getWidth();
        for (int i = 0; i < 100 && icon.getStyle(Styles.OPACITY) == 0; i++) {
            panel.update(1);
        }
        assertEquals(1, icon.getStyle(Styles.OPACITY));
        assertTrue(text.isTypingOut());
        panel.update(20);
        assertFalse(text.isTypingOut());
        assertEquals(List.of("done"), events);
        assertEquals(width, text.getWidth());
        text.typeOut(1, () -> events.add("again"));
        panel.update(2);
        text.showAll();
        text.showAll();
        panel.update(2);
        assertEquals(List.of("done", "again"), events);
        assertEquals(1, icon.getStyle(Styles.OPACITY));
    }

    @Test
    public void changesAreShown() {
        Span name = new Span("Jo");
        RichText text = new RichText();
        text.add(new Span("Hello "), name, new Span("!"));
        panel.getRoot().css("align-items: start").add(text);
        panel.update(2);
        float before = text.getWidth();
        name.setText("Josephine");
        panel.update(2);
        assertTrue(text.getWidth() > before + 30);
        assertEquals("Hello Josephine!", text.getPlainText());
        name.setShown(false);
        panel.update(2);
        assertTrue(text.getWidth() < before);
    }
}
