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

import com.jme3.ui.*;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.*;

import org.junit.jupiter.api.*;

import java.lang.reflect.Field;
import java.util.*;

/** What a review of rich text has found. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class RichReviewTest {
    final List<String> events = new ArrayList<>();
    TestPanel panel;
    UiFont font, bold;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(TestPanel.ASSETS, 600, 400);
        font = panel.getRoot().getContext().getFont("Interface/Fonts/Inter/Inter-Regular.ttf");
        bold = panel.getRoot().getContext().getFont("Interface/Fonts/Inter/Inter-Bold.ttf");
    }

    static Object get(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ex) {
                /* above */
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        throw new IllegalStateException(name);
    }

    RichText show(String markup, String css) {
        RichText t = new RichText(markup);
        t.onLink(events::add);
        t.css(css);
        panel.getRoot().add(t);
        panel.update(3);
        return t;
    }

    TextFlow.Run run(String text, UiFont f, float size, float spacing) {
        return new TextFlow.Run(text, f, size, 1, spacing);
    }

    // ------------------------------------------------------------ lines
    static final String[] WORDS = {
        "To ",
        "AV",
        "Wave, ",
        "fi",
        "ly ",
        "Yo. ",
        "T",
        "a",
        "long-word ",
        "  ",
        "x ",
        "(ok) ",
        "\u65e5\u672c\u8a9e",
        "\n",
        "\u05d0\u05d1\u05d2 ",
        "\u05d3\u05d4",
        "12 ",
        "3.5",
        "! ",
        "-",
        ") ",
        "\u0627\u0644\u0633 "
    };

    String random(Random r, int from, int to, int words) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words; i++) sb.append(WORDS[from + r.nextInt(to - from)]);
        return sb.toString();
    }

    /**
     * RichText.measureInside gives the rounded width, and arrangeInside makes the lines again for
     * that width.
     */
    @Test
    public void linesStayTheSameInTheMeasuredWidth() {
        Random r = new Random(1);
        int wrong = 0;
        String example = "";
        for (int n = 0; n < 20_000; n++) {
            List<TextFlow.Run> runs = new ArrayList<>();
            StringBuilder all = new StringBuilder();
            int count = 1 + r.nextInt(4);
            for (int i = 0; i < count; i++) {
                String t = random(r, 0, 14, 1 + r.nextInt(4));
                all.append(t).append('|');
                runs.add(run(t, r.nextBoolean() ? font : bold, 12 + r.nextInt(6), 0));
            }
            float max = 30 + r.nextInt(150);
            TextFlow a = new TextFlow(runs, max);
            float w = (float) Math.ceil(a.getWidth());
            TextFlow b = new TextFlow(runs, w);
            if (w <= max && a.getLineCount() != b.getLineCount()) {
                wrong++;
                example =
                        all.toString().replace("\n", "\\n")
                                + " in "
                                + max
                                + ": "
                                + a.getLineCount()
                                + " lines, then "
                                + b.getLineCount()
                                + " in "
                                + w;
            }
        }
        assertEquals(0, wrong, example);
    }

    @Test
    public void spacesAtTheEndDontWidenTheText() {
        float max =
                (float)
                        Math.ceil(
                                new TextLayout("some words", font, 14, 1, 0, 1e6f, false, false)
                                        .getWidth());
        TextFlow f = new TextFlow(List.of(run("some words    ", font, 14, 0)), max);
        TextLayout l = new TextLayout("some words    ", font, 14, 1, 0, max, true, false);
        assertTrue(f.getWidth() <= max, f.getWidth() + " in " + max);
    }

    @Test
    public void spacesAtTheEndDontMoveRightAlignedText() {
        RichText t = show("some words    ", "width: 81px; text-align: right; line-height: 1");
        TextFlow f = (TextFlow) get(t, "flow");
        assertEquals(1, f.getLineCount());
        assertTrue(
                f.getPieces().get(0).getX() >= 0,
                "the text starts outside, at " + f.getPieces().get(0).getX());
    }

    @Test
    public void letterSpacingBreaksLikeALabel() {
        int wrong = 0;
        for (int w = 30; w < 200; w++) {
            if (new TextFlow(List.of(run("The quick brown fox jumps over it", font, 14, 0.3f)), w)
                            .getLineCount()
                    != new TextLayout(
                                    "The quick brown fox jumps over it",
                                    font,
                                    14,
                                    1,
                                    0.3f,
                                    w,
                                    true,
                                    false)
                            .getLineCount()) wrong++;
        }
        assertEquals(0, wrong, "widths with other lines");
    }

    /** The chars in the order in which they stand on the screen, line by line. */
    static String seen(TextLayout l) {
        StringBuilder sb = new StringBuilder();
        TreeMap<Float, TreeMap<Float, String>> lines = new TreeMap<>();
        for (int g = 0; g < l.getGlyphCount(); g++)
            lines.computeIfAbsent((float) l.getCaretLine(l.getGlyphChar(g)), k -> new TreeMap<>())
                    .merge(
                            l.getGlyphX(g),
                            "" + l.getText().charAt(l.getGlyphChar(g)),
                            String::concat);
        for (TreeMap<Float, String> x : lines.values())
            sb.append(String.join("", x.values())).append('/');
        return sb.toString();
    }

    static String seen(TextFlow f) {
        TreeMap<Float, TreeMap<Float, String>> lines = new TreeMap<>();
        for (TextFlow.Piece p : f.getPieces())
            for (int g = 0; g < p.getLayout().getGlyphCount(); g++)
                lines.computeIfAbsent(p.getY(), k -> new TreeMap<>())
                        .merge(
                                p.getX() + p.getLayout().getGlyphX(g),
                                "" + p.getLayout().getText().charAt(p.getLayout().getGlyphChar(g)),
                                String::concat);
        StringBuilder sb = new StringBuilder();
        for (TreeMap<Float, String> x : lines.values())
            sb.append(String.join("", x.values())).append('/');
        return sb.toString();
    }

    void directions(boolean split, float max) {
        Random r = new Random(2);
        int wrong = 0;
        String example = "";
        for (int n = 0; n < 5000; n++) {
            String t =
                    random(r, 10, 21, 1 + r.nextInt(6))
                            .replace("\n", "")
                            .replaceAll("[\u65e5\u672c\u8a9e]", "b")
                            .strip();
            if (t.isEmpty()) continue;
            int cut = split ? r.nextInt(t.length()) : 0;
            List<TextFlow.Run> runs =
                    split
                            ? List.of(
                                    run(t.substring(0, cut), font, 14, 0),
                                    run(t.substring(cut), font, 14, 0))
                            : List.of(run(t, font, 14, 0));
            String a = seen(new TextLayout(t, font, 14, 1, 0, max, true, false)),
                    b = seen(new TextFlow(runs, max));
            if (!a.equals(b)) {
                wrong++;
                if (example.isEmpty() || t.length() < example.length() / 3)
                    example = t + " cut at " + cut + ": label " + a + " flow " + b;
            }
        }
        StringBuilder codes = new StringBuilder();
        example.chars()
                .forEach(
                        c ->
                                codes.append(
                                        c < 128 ? "" + (char) c : "\\u" + Integer.toHexString(c)));
        assertEquals(0, wrong, codes.toString());
    }

    @Test
    public void directionsLikeALabel() {
        directions(false, 1e6f);
    }

    @Test
    public void directionsLikeALabelInTwoSpans() {
        directions(true, 1e6f);
    }

    @Test
    public void labelOrdersSeveralLinesLikeTheFlow() {
        directions(false, 60);
    }

    // ------------------------------------------------------------ typing
    @Test
    public void iconHiddenWhileTyping() {
        RichText t = new RichText("a long text ");
        Icon icon = new Icon("check");
        t.add(icon);
        panel.getRoot().add(t);
        panel.update(2);
        t.typeOut(1, null);
        panel.update(2);
        icon.setShown(false);
        panel.update(2);
        t.showAll();
        icon.setShown(true);
        panel.update(3);
        assertFalse(t.isTypingOut());
        assertEquals(1, icon.getStyle(Styles.OPACITY));
    }

    @Test
    public void iconHiddenBeforeTheFirstLayout() {
        RichText t = new RichText("ab ");
        Icon icon = new Icon("check");
        icon.setShown(false);
        t.add(icon);
        t.typeOut(10, null);
        panel.getRoot().add(t);
        panel.update(40);
        assertFalse(t.isTypingOut());
        icon.setShown(true);
        panel.update(3);
        assertEquals(1, icon.getStyle(Styles.OPACITY));
    }

    @Test
    public void iconTakenOutWhileTyping() {
        RichText t = new RichText("a long text ");
        Icon icon = new Icon("check");
        t.add(icon);
        panel.getRoot().add(t);
        panel.update(2);
        t.typeOut(1, null);
        panel.update(2);
        icon.removeFromParent();
        panel.getRoot().add(icon);
        panel.update(2);
        t.showAll();
        panel.update(3);
        assertEquals(1, icon.getStyle(Styles.OPACITY));
    }

    @Test
    public void typingKeepsTheOpacityOfAnIcon() {
        RichText t = new RichText("a ");
        Icon icon = new Icon("check");
        icon.css("opacity: 0.4");
        t.add(icon);
        panel.getRoot().add(t);
        panel.update(2);
        assertEquals(0.4f, icon.getStyle(Styles.OPACITY));
        t.typeOut(100, null);
        panel.update(30);
        assertEquals(0.4f, icon.getStyle(Styles.OPACITY));
    }

    @Test
    public void linkThatIsNotTypedYet() {
        RichText t = show("some words <a href=x>link</a>", "");
        t.typeOut(1, null);
        panel.update(1);
        UiElement link = panel.find("link", 0);
        panel.clickAt(panel.left(link) + 5, panel.top(link) + 5, 0);
        assertTrue(t.isTypingOut());
        assertEquals(List.of(), events);
    }

    @Test
    public void typingRestsBetweenLetters() {
        RichText t = show("a<icon name=check/> and a much longer text", "");
        t.typeOut(20, null);
        panel.update(15);
        t.typeOut(0.02f, null);
        UiElement icon = panel.find("icon", 0);
        set(t, 3);
        panel.update(5);
        int dirty = 0;
        for (int i = 0; i < 10; i++) {
            t.update(0);
            dirty += (boolean) get(icon, "styleDirty") ? 1 : 0;
            panel.update();
        }
        assertEquals(1, icon.getStyle(Styles.OPACITY));
        assertEquals(0, dirty, "frames in which the icon gets its style again");
    }

    static void set(RichText t, float typed) {
        try {
            Field f = RichText.class.getDeclaredField("typed");
            f.setAccessible(true);
            f.setFloat(t, typed);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    public void typingPaintsOnlyWhatChanges() {
        RichText t = show("<b>first</b> second <b>third</b>", "");
        t.typeOut(0.02f, null);
        set(t, 7);
        panel.update(3);
        Span first = (Span) panel.find("span", 0).getElements().get(0);
        set(t, 8);
        t.update(0);
        assertFalse(
                (boolean) get(first, "paintDirty"),
                "a word that could be seen before is painted again");
    }

    @Test
    public void newTextInTheDoneCallback() {
        RichText t = show("one", "");
        t.typeOut(
                100,
                () -> {
                    events.add("done");
                    t.setMarkup("two words");
                    t.typeOut(100, () -> events.add("again"));
                });
        panel.update(10);
        panel.update(40);
        assertEquals(List.of("done", "again"), events);
        assertFalse(t.isTypingOut());
    }

    @Test
    public void newMarkupWhileTyping() {
        RichText t = show("one", "");
        t.typeOut(0.1f, () -> events.add(t.getPlainText()));
        panel.update(2);
        t.setMarkup("two");
        panel.update(2);
        assertFalse(t.isTypingOut());
    }

    @Test
    public void typeOutTwice() {
        RichText t = show("one", "");
        t.typeOut(1, () -> events.add("first"));
        panel.update(2);
        t.typeOut(1000, () -> events.add("second"));
        panel.update(5);
        assertTrue(events.contains("second"));
    }

    // ------------------------------------------------------------ tags
    String target(String markup) {
        return ((Link) new RichText(markup).getElements().get(0)).getTarget();
    }

    @Test
    public void signsInAttributes() {
        assertEquals("a?x=1&y=2", target("<a href=\"" + RichText.escape("a?x=1&y=2") + "\">t</a>"));
    }

    @Test
    public void greaterThanInAttributes() {
        assertEquals("a>b", target("<a href=\"a>b\">t</a>"));
    }

    @Test
    public void quotesOfForeignNames() {
        String name = "Joe \"X\" O'Neil";
        assertEquals(name, target("<a href=\"" + RichText.escape(name) + "\">t</a>"));
    }

    @Test
    public void slashAtTheEndOfATarget() {
        assertEquals("http://a.b/c/", target("<a href=http://a.b/c/>t</a>"));
    }

    @Test
    public void classOfALink() {
        assertTrue(
                new RichText("<a href=x class=warn>t</a>")
                        .getElements()
                        .get(0)
                        .hasStyleClass("warn"));
    }

    @Test
    public void classOfAColor() {
        assertTrue(
                new RichText("<color value=#ff0000 class=warn>t</color>")
                        .getElements()
                        .get(0)
                        .hasStyleClass("warn"));
    }

    @Test
    public void emptyClass() {
        assertDoesNotThrow(() -> show("<span class=''>t</span>", ""));
    }

    @Test
    public void wrongValues() {
        for (String s :
                new String[] {
                    "<color=nocolor>x</color>",
                    "<size=huge>x</size>",
                    "<size=1.2.3>x</size>",
                    "<color=''>x</color>"
                }) assertThrows(IllegalArgumentException.class, () -> show(s, ""), s);
    }

    // ------------------------------------------------------------ links and spans
    @Test
    public void linkInALink() {
        show("<a href=out>outer <a href=in>inner</a> end</a>", "");
        UiElement in = panel.find("link", 1);
        panel.clickAt(panel.left(in) + 5, panel.top(in) + 5, 0);
        assertEquals(List.of("in"), events);
        UiElement out = panel.find("link", 0);
        panel.clickAt(panel.left(out) + 5, panel.top(out) + 5, 0);
        assertEquals(List.of("in", "out"), events);
    }

    @Test
    public void iconInALink() {
        show("go <a href=x><icon name=check/></a>", "");
        panel.click(panel.find("icon", 0));
        assertEquals(List.of("x"), events);
    }

    @Test
    public void linkInRightToLeftText() {
        show(
                "\u05d0\u05d1\u05d2 <a href=x>\u05d3\u05d4\u05d5 \u05d3\u05d4\u05d5"
                    + " \u05d3\u05d4\u05d5</a> \u05d0\u05d1",
                "width: 90px; text-align: end; padding: 7px");
        UiElement l = panel.find("link", 0);
        for (Object a : (List<?>) get(l, "areas")) {
            float[] b = (float[]) a;
            UiElement t = l.getParentElement();
            panel.clickAt(
                    panel.left(t) + 7 + b[0] + b[2] / 2, panel.top(t) + 7 + b[1] + b[3] / 2, 0);
        }
        assertEquals(((List<?>) get(l, "areas")).size(), events.size());
    }

    static Object get0(Object o) {
        return o;
    }

    @Test
    public void spanTakenOutInTheMiddle() {
        RichText t = show("a <b>bold</b> c", "padding: 5px");
        float w = t.getWidth();
        panel.find("span", 1).removeFromParent();
        panel.update(2);
        assertTrue(t.getWidth() < w);
        assertEquals("a  c", t.getPlainText());
    }

    @Test
    public void emptiedLinkIsGone() {
        RichText t = show("x <a href=x>link</a> y", "");
        UiElement l = panel.find("link", 0);
        float x = panel.left(l) + 5, y = panel.top(l) + 5;
        ((Span) l.getElements().get(0)).setText("");
        panel.update(2);
        panel.clickAt(x, y, 0);
        assertEquals(List.of(), events);
    }

    @Test
    public void rowWithASpeaker() {
        UiElement row = new UiElement("row").css("flex-direction: row; width: 200px");
        RichText t = new RichText("A longer text that needs some lines in this row");
        row.add(new Label("Name").css("flex-shrink: 0"), t);
        panel.getRoot().add(row);
        panel.update(3);
        TextFlow f = (TextFlow) get(t, "flow");
        assertTrue(t.getWidth() < 190);
        assertEquals(Math.ceil(f.getHeight()), Math.ceil(t.getHeight()), 1);
        assertTrue(row.getHeight() >= t.getHeight());
    }

    @Test
    public void underlineIsNotBelowSpacesAtALineEnd() {
        TextLayout l = new TextLayout("some   words", font, 14, 1, 0, 40, true, false);
        float[] r = l.getDecorationRanges(0, 99);
        assertTrue(r[r.length - 1] <= l.getWidth() + 0.1f);
    }
}
