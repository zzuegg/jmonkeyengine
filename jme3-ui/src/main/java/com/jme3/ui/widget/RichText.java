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

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.Styles;
import com.jme3.ui.style.Styles.WhiteSpace;
import com.jme3.ui.text.TextFlow;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Text with several looks, links, and icons or other elements in its lines, for
 * dialogs, help and messages. Style sheets call it "rich-text".
 *
 * <p>It can be put together from {@link Span}s and other elements with {@link
 * #add}, or written with tags:
 *
 * <pre>Press &lt;key name="E"/&gt; to &lt;b&gt;open&lt;/b&gt; the &lt;color=#ffcc44&gt;golden&lt;/color&gt; door,
 * or read the &lt;a href="notes"&gt;notes&lt;/a&gt;.</pre>
 *
 * <p>These tags are known: <code>a</code> for links, <code>color</code>, <code>size</code>, <code>icon</code>
 * and <code>key</code> with a name, <code>br</code>, and what {@link #define} adds. All other names are style
 * classes, and the default style has <code>b</code>, <code>u</code>, <code>s</code> and <code>code</code>. Write
 * <code>&amp;lt;</code> for a "&lt;" in the text, or use {@link #escape} for the names of players and
 * other foreign text.
 */
public class RichText extends UiElement implements UiRoot.Updating {

    private final List<Consumer<String>> linkListeners = new ArrayList<>();
    private TextFlow flow;
    /** The spans and elements that the runs of the flow are from. */
    private final List<UiElement> sources = new ArrayList<>();
    private float flowWidth;
    /** Whether the flow was made after the last change. */
    private boolean measured;
    /** Icons and other elements whose turn has not come yet. */
    private final Set<UiElement> untyped = Collections.newSetFromMap(new IdentityHashMap<>());
    private int visible = Integer.MAX_VALUE;
    private float typed;
    private float speed;
    private Runnable onTyped;

    /**
     * Creates an empty text, to {@link #add} spans to.
     */
    public RichText() {
        super("rich-text");
    }

    /**
     * Creates a text.
     *
     * @param markup the text with tags
     * @throws IllegalArgumentException if a tag is not closed or not right
     */
    public RichText(String markup) {
        this();
        setMarkup(markup);
    }

    /**
     * Replaces everything, and shows it at once. What {@link #typeOut} should
     * call at the end of the old text is not called any more.
     *
     * @param markup the text with tags
     * @throws IllegalArgumentException if a tag is not closed or not right. The
     *     old text stays then
     */
    public void setMarkup(String markup) {
        List<UiElement> parts = new Markup(markup).parse();
        detachAllChildren();
        flow = null;
        add(parts.toArray(new UiElement[0]));
        onTyped = null;
        showAll();
    }

    /**
     * Makes a text safe to be a part of markup, also in the quotes of an
     * attribute.
     *
     * @param text any text
     * @return the text, which shows as it is
     */
    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    /**
     * Adds a tag for all rich texts, or replaces one. It stands alone, such as
     * <code>&lt;coin/&gt;</code> or <code>&lt;item id="sword"/&gt;</code>.
     *
     * @param tag the name of the tag
     * @param maker makes the element for it. It gets a function that returns the
     *     value of an attribute, or null
     */
    public static void define(String tag, Function<Function<String, String>, UiElement> maker) {
        Markup.define(tag, maker);
    }

    /**
     * Calls back when the user has clicked a link.
     *
     * @param listener receives the target of the link
     * @return this text
     */
    public RichText onLink(Consumer<String> listener) {
        linkListeners.add(listener);
        return this;
    }

    void follow(String target) {
        for (Consumer<String> listener : new ArrayList<>(linkListeners)) {
            listener.accept(target);
        }
    }

    /**
     * Returns the text without tags.
     *
     * @return the text, where the char U+FFFC stands for each icon or other
     *     element
     */
    public String getPlainText() {
        StringBuilder sb = new StringBuilder();
        for (UiElement e : getFlowElements()) {
            addPlain(e, sb);
        }
        return sb.toString();
    }

    private static void addPlain(UiElement e, StringBuilder sb) {
        if (e instanceof Span) {
            sb.append(((Span) e).getText());
            for (UiElement child : e.getFlowElements()) {
                addPlain(child, sb);
            }
        } else {
            sb.append('\ufffc');
        }
    }

    // --------------------------------------------------------------- typing

    /**
     * Shows the text letter by letter, as if someone was speaking. The room for
     * all of it is taken at once, so that nothing moves. Links and icons can be
     * used once they can be seen. Calling this again starts anew, with another
     * callback.
     *
     * @param lettersPerSecond the speed, for example 40
     * @param done called when everything can be seen, or null
     * @return this text
     */
    public RichText typeOut(float lettersPerSecond, Runnable done) {
        speed = Math.max(0.01f, lettersPerSecond);
        typed = 0;
        onTyped = done;
        setVisible(0);
        if (getRoot() != null && getRoot().getContext().isReducedMotion()) {
            showAll();
        } else if (getRoot() != null) {
            getRoot().addUpdating(this);
        }
        return this;
    }

    /**
     * Tells whether some of the text is still to come.
     *
     * @return true while {@link #typeOut} goes on
     */
    public boolean isTypingOut() {
        return visible != Integer.MAX_VALUE;
    }

    /**
     * Shows everything at once, for players who are in a hurry.
     */
    public void showAll() {
        if (isTypingOut()) {
            setVisible(Integer.MAX_VALUE);
            Runnable done = onTyped;
            onTyped = null;
            if (done != null) {
                done.run();
            }
        }
    }

    private void setVisible(int count) {
        visible = count;
        if (flow != null) {
            showVisible();
        }
        requestPaint();
    }

    private void showVisible() {
        for (UiElement e : sources) {
            if (e instanceof Span) {
                ((Span) e).setVisible(visible);
            }
        }
        untyped.clear();
        for (TextFlow.Piece p : flow.getPieces()) {
            if (p.getLayout() == null && p.getVisible(visible) == 0) {
                untyped.add(sources.get(p.getRun()));
            }
        }
    }

    /** Tells whether an element in the text can be seen already. */
    boolean isTyped(UiElement e) {
        return !isTypingOut() || (e instanceof Span ? ((Span) e).isBegun() : !untyped.contains(e));
    }

    @Override
    protected boolean shows(UiElement child) {
        return isTyped(child);
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        if (isTypingOut()) {
            getRoot().addUpdating(this);
        }
    }

    @Override
    public void update(float tpf) {
        if (!isTypingOut()) {
            getRoot().removeUpdating(this);
            return;
        }
        typed += tpf * speed;
        if (flow != null && typed >= flow.getText().length()) {
            showAll();
        } else if ((int) typed != visible) {
            setVisible((int) typed);
        }
    }

    // --------------------------------------------------------------- layout

    private void makeFlow(float width) {
        sources.clear();
        List<TextFlow.Run> runs = new ArrayList<>();
        Vector2f size = new Vector2f();
        for (UiElement e : getFlowElements()) {
            addRuns(e, runs, width, size);
        }
        boolean wrap = getStyle(Styles.WHITE_SPACE) == WhiteSpace.NORMAL;
        flow = new TextFlow(runs, wrap ? width : Float.POSITIVE_INFINITY);
        flowWidth = width;
    }

    private void addRuns(UiElement e, List<TextFlow.Run> runs, float width, Vector2f size) {
        if (e instanceof Span) {
            ComputedStyle s = e.getStyle();
            sources.add(e);
            runs.add(new TextFlow.Run(((Span) e).getText(), getRoot().getContext().getFont(s.get(Styles.FONT)),
                    s.get(Styles.FONT_SIZE).getValue(), s.get(Styles.LINE_HEIGHT), s.get(Styles.LETTER_SPACING)));
            for (UiElement child : e.getFlowElements()) {
                addRuns(child, runs, width, size);
            }
            return;
        }
        e.measure(width, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, size);
        sources.add(e);
        runs.add(new TextFlow.Run(size.x + e.getHorizontalMargin(width), size.y + e.getVerticalMargin(width),
                e.getParentElement().getStyle(Styles.FONT_SIZE).getValue()));
    }

    @Override
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        makeFlow(availableWidth);
        measured = true;
        // Rounded up, so that the lines do not break differently when they get this width.
        store.set((float) Math.ceil(flow.getWidth()), flow.getHeight());
    }

    @Override
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        if (!measured || flowWidth != contentWidth) {
            makeFlow(contentWidth);
        }
        measured = false;
        flow.align(getStyle(Styles.TEXT_ALIGN), contentWidth);
        for (UiElement e : sources) {
            if (e instanceof Span) {
                ((Span) e).clearPieces();
            }
        }
        for (TextFlow.Piece p : flow.getPieces()) {
            UiElement e = sources.get(p.getRun());
            if (p.getLayout() != null) {
                ((Span) e).addPiece(p);
            }
            for (UiElement s = e; s != this; s = s.getParentElement()) {
                if (s instanceof Span) {
                    ((Span) s).addArea(p);
                }
            }
        }
        for (UiElement e : sources) {
            UiElement parent = e.getParentElement();
            if (e instanceof Span) {
                Span outer = parent instanceof Span ? (Span) parent : null;
                ((Span) e).place(this, outer == null ? -left : outer.getOriginX(),
                        outer == null ? -top : outer.getOriginY(), visible);
            }
        }
        for (TextFlow.Piece p : flow.getPieces()) {
            UiElement e = sources.get(p.getRun());
            if (p.getLayout() == null) {
                boolean inside = e.getParentElement() instanceof Span;
                float x = p.getX() - (inside ? ((Span) e.getParentElement()).getOriginX() : -left);
                float y = p.getY() - (inside ? ((Span) e.getParentElement()).getOriginY() : -top);
                x += e.getStyle(Styles.MARGIN_LEFT).resolve(contentWidth, 0);
                y += e.getStyle(Styles.MARGIN_TOP).resolve(contentWidth, 0);
                e.arrange(x, y, p.getWidth() - e.getHorizontalMargin(contentWidth),
                        p.getHeight() - e.getVerticalMargin(contentWidth));
            }
        }
        if (isTypingOut()) {
            showVisible();
        }
    }
}
