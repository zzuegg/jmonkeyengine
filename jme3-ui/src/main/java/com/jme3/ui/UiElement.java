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
package com.jme3.ui;

import com.jme3.export.JmeExporter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.layout.FlexLayout;
import com.jme3.ui.layout.GridLayout;
import com.jme3.ui.layout.StackLayout;
import com.jme3.ui.layout.UiLayout;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.InlineStyle;
import com.jme3.ui.style.Length;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Shadow;
import com.jme3.ui.style.StyleProperty;
import com.jme3.ui.style.Styleable;
import com.jme3.ui.style.Styles.Display;
import com.jme3.ui.style.Styles.ImageFit;
import com.jme3.ui.style.Styles.Position;
import com.jme3.ui.style.Styles;
import com.jme3.util.clone.Cloner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A box of the user interface, and the base of all widgets. Elements are nodes
 * of the scene graph: they can hold other elements, which are laid out and
 * drawn together, and also ordinary spatials such as a 3D model.
 *
 * <p>The origin of an element is its top left corner. As in the rest of the
 * scene graph y points up, so children have negative y. The methods of this
 * class count y down from the top instead, as style sheets do.
 *
 * <p>The layout sets the local transform of every element below a
 * {@link UiRoot}. Use the "translate", "scale" and "rotate" styles to move them
 * on top of that.
 */
public class UiElement extends Node implements Styleable {

    private static final int MEASURE_CACHE = 6;
    private static final int MEASURE_VALUES = 6;

    private final List<String> types = new ArrayList<>(3);
    private final Set<String> classes = new LinkedHashSet<>(4);
    private final Set<String> states = new LinkedHashSet<>(4);
    private final InlineStyle inline = new InlineStyle();
    private List<UiElement> elements;
    private List<UiElement> flow;
    private ComputedStyle style = ComputedStyle.INITIAL;
    private Interaction interaction;
    private UiLayout layout;

    private UiRoot root;
    private boolean styleDirty = true;
    private boolean skipsTransitions;
    private boolean deepStyleDirty = true;
    private boolean childStyleDirty = true;
    private boolean layoutDirty = true;
    private boolean paintDirty = true;

    private float x;
    private float y;
    private float width;
    private float height;
    private float scrollX;
    private float scrollY;
    private final float[] measured = new float[MEASURE_CACHE * MEASURE_VALUES];
    private int measuredCount;

    private final Painter painter = new Painter();
    private PlaneBatch batch;
    private Affine toPlane = Affine.IDENTITY;
    private PlaneBatch.Clip clip;

    /**
     * Creates an element.
     *
     * @param type the type name that style sheets use, for example "panel"
     */
    public UiElement(String type) {
        super(type);
        types.add(type);
        setRequiresUpdates(false);
    }

    /**
     * Creates a plain box, which style sheets call "panel".
     */
    public UiElement() {
        this("panel");
    }

    // ------------------------------------------------------------- the tree

    /**
     * Adds a type name, so that style sheets can address this widget by more
     * than the name of the widget that it extends.
     *
     * @param type the additional type name
     */
    protected final void addType(String type) {
        types.add(type);
        setName(type);
        requestStyle(true);
    }

    /**
     * Adds elements at the end.
     *
     * @param children the elements to add
     * @return this element
     */
    public UiElement add(UiElement... children) {
        for (UiElement child : children) {
            attachChild(child);
        }
        return this;
    }

    /**
     * Returns the elements in this one, without other spatials.
     *
     * @return an unmodifiable list, in order
     */
    public List<UiElement> getElements() {
        if (elements == null) {
            List<UiElement> list = new ArrayList<>();
            for (Spatial child : children) {
                if (child instanceof UiElement) {
                    list.add((UiElement) child);
                }
            }
            elements = Collections.unmodifiableList(list);
        }
        return elements;
    }

    /**
     * Returns the elements that the layout has to place: those that are
     * displayed and not positioned absolutely.
     *
     * @return the elements, in order; do not modify the list
     */
    public List<UiElement> getFlowElements() {
        if (flow == null) {
            flow = new ArrayList<>();
            for (UiElement e : getElements()) {
                if (e.isDisplayed() && e.style.get(Styles.POSITION) == Position.RELATIVE) {
                    flow.add(e);
                }
            }
        }
        return flow;
    }

    /**
     * Returns the root of the panel that this element is in.
     *
     * @return the root, or null if the element is not in a panel
     */
    public UiRoot getRoot() {
        return root;
    }

    /**
     * Returns the element around this one.
     *
     * @return the parent, or null for a root or a detached element
     */
    public UiElement getParentElement() {
        return parent instanceof UiElement ? (UiElement) parent : null;
    }

    @Override
    public int attachChildAt(Spatial child, int index) {
        boolean added = child != null && child.getParent() != this;
        int result = super.attachChildAt(child, index);
        if (added && child instanceof UiElement) {
            childrenChanged();
            ((UiElement) child).setRoot(root);
        }
        return result;
    }

    @Override
    public Spatial detachChildAt(int index) {
        Spatial child = super.detachChildAt(index);
        if (child instanceof UiElement) {
            ((UiElement) child).setRoot(null);
            childrenChanged();
        }
        return child;
    }

    @Override
    public void detachAllChildren() {
        // An element that goes can take others along, such as a menu of its own.
        while (!children.isEmpty()) {
            detachChildAt(children.size() - 1);
        }
    }

    @Override
    public void swapChildren(int index1, int index2) {
        super.swapChildren(index1, index2);
        childrenChanged();
    }

    /**
     * Makes this the last child of its parent, which is drawn over the others.
     */
    public void toFront() {
        UiElement p = getParentElement();
        if (p != null && p.getChild(p.getQuantity() - 1) != this) {
            p.children.remove(this);
            p.children.add(this);
            p.childrenChanged();
        } else if (p == null && parent != null) {
            for (int i = parent.getChildIndex(this); i + 1 < parent.getQuantity(); i++) {
                parent.swapChildren(i, i + 1);
            }
        }
    }

    private void childrenChanged() {
        elements = null;
        flow = null;
        if (root != null && root.getContext().isPositionStyled(false)) {
            // States such as :last-child can change for the siblings.
            boolean deep = root.getContext().isPositionStyled(true);
            for (UiElement e : getElements()) {
                e.requestStyle(deep);
            }
        }
        requestLayout();
    }

    void setRoot(UiRoot newRoot) {
        if (root == newRoot && root != this) {
            return;
        }
        UiRoot old = root;
        if (newRoot == null && old != null) {
            old.forget(this);
            if (interaction != null) {
                interaction.attachedChanged(false);
            }
            onDetached();
        }
        root = newRoot;
        if (newRoot != null) {
            styleDirty = true;
            deepStyleDirty = true;
            requestStyle(true);
            if (old == null) {
                if (interaction != null) {
                    interaction.attachedChanged(true);
                }
                onAttached();
            }
        }
        for (UiElement e : getElements()) {
            e.setRoot(newRoot);
        }
    }

    /** Lays out and paints everything again, after a font or a picture was replaced. */
    void refreshAll() {
        layoutDirty = true;
        paintDirty = true;
        measuredCount = 0;
        for (UiElement e : getElements()) {
            e.refreshAll();
        }
    }

    /**
     * Not possible: the listeners of the copy would still belong to the
     * original. Build the element again instead.
     *
     * @param cloner unused
     * @param original unused
     * @throws UnsupportedOperationException always
     */
    @Override
    public void cloneFields(Cloner cloner, Object original) {
        throw new UnsupportedOperationException("Elements can't be cloned, because the listeners of " + this
                + " belong to it. Take the panel out of the scene first, or build another one.");
    }

    /**
     * Not possible, because listeners can't be saved. Take panels out of a
     * scene before saving it.
     *
     * @param ex unused
     * @throws UnsupportedOperationException always
     */
    @Override
    public void write(JmeExporter ex) {
        throw new UnsupportedOperationException("Elements can't be saved, because their listeners can't. Take "
                + this + " out of the scene first.");
    }

    /**
     * Tells whether the user can type text while this has the keyboard.
     *
     * @return true if text goes here
     */
    protected boolean isTextWanted() {
        return getInteraction().listensTo(EventType.TEXT);
    }

    /**
     * Returns where the user types, so that the keyboard on the screen does not
     * cover it.
     *
     * @return the caret in this element as x, y, width and height, or null if
     *     this is no text input
     */
    protected float[] getTextInputArea() {
        return null;
    }

    /**
     * Called after the element became a part of a panel.
     */
    protected void onAttached() {
    }

    /**
     * Called before the element is taken out of its panel.
     */
    protected void onDetached() {
    }

    // --------------------------------------------------------------- styles

    @Override
    public boolean isStyleType(String type) {
        return types.contains(type);
    }

    List<String> getTypes() {
        return types;
    }

    @Override
    public String getStyleId() {
        return getName();
    }

    /**
     * Sets the name of the element, which style sheets match with "#name".
     *
     * @param name the name
     * @return this element
     */
    public UiElement id(String name) {
        setName(name);
        requestStyle(true);
        return this;
    }

    @Override
    public boolean hasStyleClass(String styleClass) {
        return classes.contains(styleClass);
    }

    /**
     * Adds style classes.
     *
     * @param names the names, without dots
     * @return this element
     */
    public UiElement addClass(String... names) {
        if (classes.addAll(Arrays.asList(names))) {
            requestStyle(true);
        }
        return this;
    }

    /**
     * Removes a style class.
     *
     * @param name the name, without the dot
     * @return this element
     */
    public UiElement removeClass(String name) {
        if (classes.remove(name)) {
            requestStyle(true);
        }
        return this;
    }

    @Override
    public boolean hasState(String state) {
        return states.contains(state);
    }

    /**
     * Switches a state on or off. Style sheets match it with ":state". The
     * states "hover", "pressed", "focus" and "disabled" are kept up to date by
     * the event system.
     *
     * @param state the name of the state, without the colon
     * @param on true to switch it on
     */
    public void setState(String state, boolean on) {
        if (on ? states.add(state) : states.remove(state)) {
            if (interaction != null) {
                interaction.stateChanged(state, on);
            }
            if (root == null || root.getContext().isStateStyled(state)) {
                requestStyle(root == null || root.getContext().isStateStyledForChildren(state));
            }
        }
    }

    @Override
    public Styleable getStyleParent() {
        return getParentElement();
    }

    @Override
    public int getStyleIndex() {
        UiElement p = getParentElement();
        return p == null ? 0 : p.getElements().indexOf(this);
    }

    @Override
    public int getStyleSiblingCount() {
        UiElement p = getParentElement();
        return p == null ? 1 : p.getElements().size();
    }

    /**
     * Sets a style value on this element only. It wins over style sheets.
     *
     * @param <T> the type of the value
     * @param property the property, for example {@link Styles#WIDTH}
     * @param value the value, or null to go back to the style sheets
     * @return this element
     */
    public <T> UiElement set(StyleProperty<T> property, T value) {
        T old = inline.get(property);
        // Nothing can be known about a property that comes from a declaration with variables.
        if (old == null || !old.equals(value)) {
            inline.set(property, value);
            requestStyle(false);
        }
        return this;
    }

    /**
     * Sets style values on this element only, from text such as "padding: 8px;
     * color: #fff".
     *
     * @param declarations the declarations, as in a style sheet
     * @return this element
     */
    public UiElement css(String declarations) {
        inline.set(declarations);
        requestStyle(true);
        return this;
    }

    InlineStyle getInline() {
        return inline;
    }

    /**
     * Returns the values of all style properties. They are up to date after the
     * panel has been updated.
     *
     * @return the style (not null)
     */
    public ComputedStyle getStyle() {
        return style;
    }

    /**
     * Returns the value of a style property.
     *
     * @param <T> the type of the value
     * @param property the property
     * @return the value (not null)
     */
    public <T> T getStyle(StyleProperty<T> property) {
        return style.get(property);
    }

    /** Tells whether the parent does not show this element for now. */
    boolean isHeldBack() {
        UiElement p = getParentElement();
        return p != null && !p.shows(this);
    }

    /**
     * Tells whether an element in this one can be seen and used. It keeps its
     * room in any case. Elements that show their content bit by bit override
     * this, and call {@link #requestPaint()} when the answer changes.
     *
     * @param child the element
     * @return false to hide it
     */
    protected boolean shows(UiElement child) {
        return true;
    }

    /** Tells whether the element is surely not displayed. New styles can still show it. */
    boolean isKnownHidden() {
        return !styleDirty && !isDisplayed();
    }

    boolean isDisplayed() {
        return style.get(Styles.DISPLAY) != Display.NONE;
    }

    /**
     * Shows or hides the element. A hidden element takes no space.
     *
     * @param shown true to show it
     */
    public void setShown(boolean shown) {
        set(Styles.DISPLAY, shown ? null : Display.NONE);
    }

    /**
     * Tells whether the element is hidden by {@link #setShown(boolean)}.
     *
     * @return false if it is hidden
     */
    public boolean isShown() {
        return inline.get(Styles.DISPLAY) != Display.NONE;
    }

    /**
     * Makes the panel find the style again before the next frame.
     *
     * @param deep true to do so for everything in this element too
     */
    void requestStyle(boolean deep) {
        styleDirty = true;
        deepStyleDirty |= deep;
        for (UiElement e = getParentElement(); e != null && !e.childStyleDirty; e = e.getParentElement()) {
            e.childStyleDirty = true;
        }
        if (root != null) {
            root.requestUpdate();
        }
    }

    /**
     * Makes the style changes that are waiting in this element and everything in
     * it happen at once, without transitions, and ends those that are running. Call it after an element that
     * exists already has been given something else to show, as the rows of a long
     * list are, so that it does not look as if that had just changed.
     */
    public void skipTransitions() {
        if (style.isAnimating()) {
            // Ends those that are running.
            requestStyle(false);
        }
        skipsTransitions |= styleDirty;
        List<UiElement> list = getElements();
        for (int i = 0; i < list.size(); i++) {
            list.get(i).skipTransitions();
        }
    }

    /** Finds the styles of the elements in this subtree that need it. */
    void updateStyles(boolean force) {
        boolean deep = force || deepStyleDirty;
        boolean skip = skipsTransitions;
        if (force || styleDirty) {
            ComputedStyle before = style;
            UiElement p = getParentElement();
            ComputedStyle next = root.getContext().resolve(this, p == null ? null : p.style, root);
            boolean fresh = before == ComputedStyle.INITIAL;
            Display shown = before.get(Styles.DISPLAY);
            Position position = before.get(Styles.POSITION);
            StyleProperty.Effect effect = next.startFrom(fresh ? null : before,
                    !skip && !root.getContext().isReducedMotion());
            deep |= root.getContext().passesOnMore(next, before);
            style = next;
            if (next.isAnimating()) {
                root.addAnimated(this);
            }
            if (p != null && (fresh || shown != next.get(Styles.DISPLAY)
                    || position != next.get(Styles.POSITION))) {
                p.flow = null;
            }
            apply(effect);
            onStyleChanged();
        }
        styleDirty = false;
        deepStyleDirty = false;
        skipsTransitions = false;
        if (deep || childStyleDirty) {
            childStyleDirty = false;
            List<UiElement> list = getElements();
            for (int i = 0; i < list.size(); i++) {
                list.get(i).skipsTransitions |= deep && skip;
                list.get(i).updateStyles(deep);
            }
        }
    }

    /**
     * Returns how much larger the user wants the texts, for sizes that style
     * sheets don't know.
     *
     * @return the factor, see {@link UiContext#setTextScale(float)}
     */
    protected final float getTextScale() {
        return root == null ? 1 : root.getContext().getTextScale();
    }

    // ------------------------------------------------------------- speaking

    /**
     * Finds the name that a {@link Narrator} tells. This is asked only if {@link
     * Interaction#setSpokenName(String)} was not used.
     *
     * @param narrator translates words
     * @return the texts in this element, or an empty string if it has no name
     */
    protected String findSpokenName(Narrator narrator) {
        return Narrator.textIn(this);
    }

    /**
     * Returns the value that a {@link Narrator} tells, and tells again when it
     * has changed. This is asked in each frame while the element has the focus.
     *
     * @param narrator translates words
     * @return the value, an empty string for none, or null if it is not known yet
     */
    protected String getSpokenValue(Narrator narrator) {
        return "";
    }

    /**
     * Tells whether a {@link Narrator} speaks single letters while the user types
     * them, and not the whole value.
     *
     * @return true for text
     */
    protected boolean isSpokenByLetter() {
        return false;
    }

    /**
     * Speaks a text if there is a {@link Narrator}, for example a message that
     * has appeared without having the focus.
     *
     * @param text the text
     * @param now true if the user has just done this, to speak it instead of what
     *     is spoken now
     */
    protected final void announce(String text, boolean now) {
        Narrator narrator = root == null ? null : root.getContext().getNarrator();
        if (narrator != null && now) {
            narrator.sayNow(text);
        } else if (narrator != null) {
            narrator.say(text);
        }
    }

    /**
     * Returns which part of a longer text {@link #getSpokenValue} is, such as the
     * number of the line. Another part is told as a whole.
     *
     * @return the number
     */
    protected int getSpokenLine() {
        return 0;
    }

    /**
     * Called after the style has been found again.
     */
    protected void onStyleChanged() {
    }

    void apply(StyleProperty.Effect effect) {
        switch (effect) {
            case LAYOUT:
                requestLayout();
                break;
            case PAINT:
                requestPaint();
                break;
            case TRANSFORM:
                updateTransform();
                if (root != null) {
                    root.requestBatch();
                }
                break;
            default:
                break;
        }
    }

    /** Moves transitions forward. Returns false when none is left. */
    boolean animate(float tpf) {
        if (style.isAnimating()) {
            boolean inherited = style.isAnimatingInherited();
            apply(style.animate(tpf));
            if (inherited) {
                for (UiElement e : getElements()) {
                    e.requestStyle(true);
                }
            }
        }
        return style.isAnimating();
    }

    // --------------------------------------------------------------- layout

    /**
     * Uses another layout for the children than the one that the "display"
     * style names.
     *
     * @param layout the layout, or null to go back to the style
     */
    public void setLayout(UiLayout layout) {
        this.layout = layout;
        requestLayout();
    }

    /**
     * Makes the panel find sizes and places again before the next frame. Call
     * this when the content got another size.
     */
    public void requestLayout() {
        paintDirty = true;
        for (UiElement e = this; e != null; e = e.getParentElement()) {
            e.layoutDirty = true;
            e.measuredCount = 0;
        }
        if (root != null) {
            root.requestUpdate();
        }
    }

    private UiLayout currentLayout() {
        if (layout != null) {
            return layout;
        }
        switch (style.get(Styles.DISPLAY)) {
            case GRID:
                return GridLayout.INSTANCE;
            case STACK:
                return StackLayout.INSTANCE;
            default:
                return FlexLayout.INSTANCE;
        }
    }

    private static float finite(float size) {
        return size < Float.POSITIVE_INFINITY ? size : Float.NaN;
    }

    /**
     * Returns the space that the margins take on the left and right.
     *
     * @param base the size that percentages refer to
     * @return the width of both margins
     */
    public float getHorizontalMargin(float base) {
        float b = finite(base);
        return style.get(Styles.MARGIN_LEFT).resolve(b, 0) + style.get(Styles.MARGIN_RIGHT).resolve(b, 0);
    }

    /**
     * Returns the space that the margins take at the top and bottom.
     *
     * @param base the size that percentages refer to
     * @return the height of both margins
     */
    public float getVerticalMargin(float base) {
        float b = finite(base);
        return style.get(Styles.MARGIN_TOP).resolve(b, 0) + style.get(Styles.MARGIN_BOTTOM).resolve(b, 0);
    }

    private float inset(StyleProperty<Length> padding, StyleProperty<Length> border, float base) {
        return style.get(padding).resolve(finite(base), 0) + style.get(border).resolve(finite(base), 0);
    }

    /**
     * Finds the size of the box. Layouts call this for the children.
     *
     * @param availableWidth the width that the box may take, or infinity
     * @param availableHeight the height that the box may take, or infinity
     * @param fixedWidth the width that the box must have, or NaN
     * @param fixedHeight the height that the box must have, or NaN
     * @param store receives the size, with padding and border
     */
    public final void measure(float availableWidth, float availableHeight, float fixedWidth, float fixedHeight,
            Vector2f store) {
        for (int i = 0; i < Math.min(measuredCount, MEASURE_CACHE); i++) {
            int o = i * MEASURE_VALUES;
            if (measured[o] == availableWidth && measured[o + 1] == availableHeight
                    && Float.compare(measured[o + 2], fixedWidth) == 0
                    && Float.compare(measured[o + 3], fixedHeight) == 0) {
                store.set(measured[o + 4], measured[o + 5]);
                return;
            }
        }
        measureBox(availableWidth, availableHeight, fixedWidth, fixedHeight, store);
        int o = measuredCount++ % MEASURE_CACHE * MEASURE_VALUES;
        measured[o] = availableWidth;
        measured[o + 1] = availableHeight;
        measured[o + 2] = fixedWidth;
        measured[o + 3] = fixedHeight;
        measured[o + 4] = store.x;
        measured[o + 5] = store.y;
    }

    private void measureBox(float availableWidth, float availableHeight, float fixedWidth, float fixedHeight,
            Vector2f store) {
        float w = Float.isNaN(fixedWidth) ? limitWidth(style.get(Styles.WIDTH).resolve(finite(availableWidth)),
                availableWidth) : fixedWidth;
        float h = Float.isNaN(fixedHeight) ? limitHeight(style.get(Styles.HEIGHT)
                .resolve(finite(availableHeight)), availableHeight) : fixedHeight;
        float ratio = style.get(Styles.ASPECT_RATIO);
        if (ratio > 0) {
            if (Float.isNaN(h) && !Float.isNaN(w)) {
                h = w / ratio;
            } else if (Float.isNaN(w) && !Float.isNaN(h)) {
                w = h * ratio;
            }
        }
        if (!Float.isNaN(w) && !Float.isNaN(h)) {
            store.set(Math.max(0, w), Math.max(0, h));
            return;
        }
        float maxWidth = style.get(Styles.MAX_WIDTH).resolve(finite(availableWidth), Float.POSITIVE_INFINITY);
        float maxHeight = style.get(Styles.MAX_HEIGHT).resolve(finite(availableHeight), Float.POSITIVE_INFINITY);
        measureContent(Float.isNaN(w) ? Math.min(availableWidth, maxWidth) : w,
                Float.isNaN(h) ? Math.min(availableHeight, maxHeight) : h, store);
        store.set(Float.isNaN(w) ? limitWidth(store.x, availableWidth) : w,
                Float.isNaN(h) ? limitHeight(store.y, availableHeight) : h);
        if (ratio > 0 && Float.isNaN(w) && Float.isNaN(h)) {
            store.x = Math.max(store.x, store.y * ratio);
            store.y = store.x / ratio;
        }
    }

    private float limitWidth(float value, float base) {
        float b = finite(base);
        return Math.max(style.get(Styles.MIN_WIDTH).resolve(b, 0),
                Math.min(style.get(Styles.MAX_WIDTH).resolve(b, Float.POSITIVE_INFINITY), value));
    }

    private float limitHeight(float value, float base) {
        float b = finite(base);
        return Math.max(style.get(Styles.MIN_HEIGHT).resolve(b, 0),
                Math.min(style.get(Styles.MAX_HEIGHT).resolve(b, Float.POSITIVE_INFINITY), value));
    }

    /**
     * Finds the size that the box has when only its content decides.
     *
     * @param boxWidth the width that the box may take, or infinity
     * @param boxHeight the height that the box may take, or infinity
     * @param store receives the size, with padding and border
     */
    public final void measureContent(float boxWidth, float boxHeight, Vector2f store) {
        float insetX = inset(Styles.PADDING_LEFT, Styles.BORDER_LEFT_WIDTH, boxWidth)
                + inset(Styles.PADDING_RIGHT, Styles.BORDER_RIGHT_WIDTH, boxWidth);
        float insetY = inset(Styles.PADDING_TOP, Styles.BORDER_TOP_WIDTH, boxWidth)
                + inset(Styles.PADDING_BOTTOM, Styles.BORDER_BOTTOM_WIDTH, boxWidth);
        measureInside(Math.max(0, boxWidth - insetX), Math.max(0, boxHeight - insetY), store);
        store.addLocal(insetX, insetY);
    }

    /**
     * Finds the size of the content. Widgets that draw something themselves,
     * such as text, override this.
     *
     * @param availableWidth the width that the content may take, or infinity
     * @param availableHeight the height that the content may take, or infinity
     * @param store receives the size of the content
     */
    protected void measureInside(float availableWidth, float availableHeight, Vector2f store) {
        currentLayout().measure(this, availableWidth, availableHeight, store);
    }

    /**
     * Gives the box its place in the parent and lays out what is in it. Layouts
     * call this for the children.
     *
     * @param left the left edge, in the parent
     * @param top the top edge, in the parent
     * @param boxWidth the width, with padding and border
     * @param boxHeight the height, with padding and border
     */
    public final void arrange(float left, float top, float boxWidth, float boxHeight) {
        UiElement p = getParentElement();
        float newX = left;
        float newY = top;
        if (p != null && style.get(Styles.POSITION) == Position.RELATIVE) {
            float shiftX = style.get(Styles.LEFT).resolve(p.width, 0);
            float shiftY = style.get(Styles.TOP).resolve(p.height, 0);
            newX += shiftX == 0 ? -style.get(Styles.RIGHT).resolve(p.width, 0) : shiftX;
            newY += shiftY == 0 ? -style.get(Styles.BOTTOM).resolve(p.height, 0) : shiftY;
        }
        // Edges on whole pixels stay sharp. Rounding both edges leaves no gaps between neighbors.
        float grid = root == null ? 1 : root.getPixelsPerUnit();
        float right = snap(newX + boxWidth, grid);
        float bottom = snap(newY + boxHeight, grid);
        newX = snap(newX, grid);
        newY = snap(newY, grid);
        float newWidth = Math.max(0, right - newX);
        float newHeight = Math.max(0, bottom - newY);

        boolean resized = newWidth != width || newHeight != height;
        x = newX;
        y = newY;
        width = newWidth;
        height = newHeight;
        if (resized) {
            paintDirty = true;
        }
        updateTransform();
        if (resized || layoutDirty) {
            layoutDirty = false;
            arrangeInside(getContentLeft(), getContentTop(), getContentWidth(), getContentHeight());
            arrangeAbsolute();
            onResized();
        }
    }

    private static float snap(float v, float grid) {
        return grid <= 0 ? v : Math.round(v * grid) / grid;
    }

    /**
     * Places the content. Widgets that draw something themselves override this.
     *
     * @param left the left edge of the content
     * @param top the top edge of the content
     * @param contentWidth the width of the content
     * @param contentHeight the height of the content
     */
    protected void arrangeInside(float left, float top, float contentWidth, float contentHeight) {
        currentLayout().arrange(this, left, top, contentWidth, contentHeight);
    }

    /**
     * Called after the box has been laid out.
     */
    protected void onResized() {
    }

    private void arrangeAbsolute() {
        Vector2f size = null;
        List<UiElement> list = getElements();
        for (int i = 0; i < list.size(); i++) {
            UiElement e = list.get(i);
            if (!e.isDisplayed() || e.style.get(Styles.POSITION) != Position.ABSOLUTE) {
                continue;
            }
            size = size == null ? new Vector2f() : size;
            float bl = style.get(Styles.BORDER_LEFT_WIDTH).resolve(width, 0);
            float bt = style.get(Styles.BORDER_TOP_WIDTH).resolve(width, 0);
            float w = width - bl - style.get(Styles.BORDER_RIGHT_WIDTH).resolve(width, 0);
            float h = height - bt - style.get(Styles.BORDER_BOTTOM_WIDTH).resolve(width, 0);
            float left = e.style.get(Styles.LEFT).resolve(w);
            float right = e.style.get(Styles.RIGHT).resolve(w);
            float top = e.style.get(Styles.TOP).resolve(h);
            float bottom = e.style.get(Styles.BOTTOM).resolve(h);
            float mx = e.getHorizontalMargin(w);
            float my = e.getVerticalMargin(w);
            boolean fillX = !Float.isNaN(left) && !Float.isNaN(right) && e.style.get(Styles.WIDTH).isAuto();
            boolean fillY = !Float.isNaN(top) && !Float.isNaN(bottom) && e.style.get(Styles.HEIGHT).isAuto();
            // An area without a size, such as a layer that is moved around, sets no limit.
            e.measure(w > 0 ? w : Float.POSITIVE_INFINITY, h > 0 ? h : Float.POSITIVE_INFINITY, fillX ? w - left - right - mx : Float.NaN, fillY ? h - top - bottom - my : Float.NaN,
                    size);
            float px = !Float.isNaN(left) ? left : !Float.isNaN(right) ? w - right - size.x - mx : 0;
            float py = !Float.isNaN(top) ? top : !Float.isNaN(bottom) ? h - bottom - size.y - my : 0;
            Vector2f place = e.placeFloating(px, py, size, w, h);
            px = place.x;
            py = place.y;
            e.arrange(bl + px + e.style.get(Styles.MARGIN_LEFT).resolve(w, 0),
                    bt + py + e.style.get(Styles.MARGIN_TOP).resolve(w, 0), size.x, size.y);
        }
    }

    /**
     * Chooses the place of an element with the style "position: absolute". The
     * size and everything that is not absolute are known at this point.
     * Elements that follow others, such as menus, override this.
     *
     * @param left the left edge that the styles ask for
     * @param top the top edge that the styles ask for
     * @param size the size of this element
     * @param areaWidth the width of the parent
     * @param areaHeight the height of the parent
     * @return the left and top edge to use
     */
    protected Vector2f placeFloating(float left, float top, Vector2f size, float areaWidth, float areaHeight) {
        return new Vector2f(left, top);
    }

    /**
     * Converts a point of this element to a point of another element of the
     * same panel. Both must have been laid out.
     *
     * @param px the point, from the left
     * @param py the point, from the top
     * @param other the other element
     * @return the point in the other element
     */
    public Vector2f convertPoint(float px, float py, UiElement other) {
        Vector3f p = other.worldToLocal(localToWorld(new Vector3f(px, -py, 0), null), null);
        return new Vector2f(p.x, -p.y);
    }

    /**
     * Returns the left edge of the box in its parent.
     *
     * @return the distance from the left
     */
    public float getX() {
        return x;
    }

    /**
     * Returns the top edge of the box in its parent.
     *
     * @return the distance from the top
     */
    public float getY() {
        return y;
    }

    /**
     * Returns the width of the box.
     *
     * @return the width, with padding and border
     */
    public float getWidth() {
        return width;
    }

    /**
     * Returns the height of the box.
     *
     * @return the height, with padding and border
     */
    public float getHeight() {
        return height;
    }

    /**
     * Returns the left edge of the content in this element.
     *
     * @return the width of the left border and padding
     */
    public float getContentLeft() {
        return inset(Styles.PADDING_LEFT, Styles.BORDER_LEFT_WIDTH, width);
    }

    /**
     * Returns the top edge of the content in this element.
     *
     * @return the height of the top border and padding
     */
    public float getContentTop() {
        return inset(Styles.PADDING_TOP, Styles.BORDER_TOP_WIDTH, width);
    }

    /**
     * Returns the width of the content area.
     *
     * @return the width without padding and border
     */
    public float getContentWidth() {
        return Math.max(0, width - getContentLeft() - inset(Styles.PADDING_RIGHT, Styles.BORDER_RIGHT_WIDTH, width));
    }

    /**
     * Returns the height of the content area.
     *
     * @return the height without padding and border
     */
    public float getContentHeight() {
        return Math.max(0, height - getContentTop()
                - inset(Styles.PADDING_BOTTOM, Styles.BORDER_BOTTOM_WIDTH, width));
    }

    /**
     * Moves the children, without a new layout. Scrolling uses this.
     *
     * @param left how far the children move to the left
     * @param top how far the children move up
     */
    public void setScroll(float left, float top) {
        if (left != scrollX || top != scrollY) {
            scrollX = left;
            scrollY = top;
            for (UiElement e : getElements()) {
                e.updateTransform();
            }
            if (root != null) {
                root.requestBatch();
            }
        }
    }

    /**
     * Returns how far the children are moved to the left.
     *
     * @return the horizontal scroll offset
     */
    public float getScrollX() {
        return scrollX;
    }

    /**
     * Returns how far the children are moved up.
     *
     * @return the vertical scroll offset
     */
    public float getScrollY() {
        return scrollY;
    }

    /** Writes the place from the layout and the transform styles into the scene graph. */
    void updateTransform() {
        UiElement p = getParentElement();
        if (p == null || root == null) {
            return;
        }
        float scale = style.get(Styles.SCALE);
        Quaternion rotation = new Quaternion().fromAngles(style.get(Styles.ROTATE_X) * FastMath.DEG_TO_RAD,
                style.get(Styles.ROTATE_Y) * FastMath.DEG_TO_RAD, 0);
        rotation = new Quaternion().fromAngleAxis(-style.get(Styles.ROTATE) * FastMath.DEG_TO_RAD,
                Vector3f.UNIT_Z).multLocal(rotation);
        // Rotate and scale around the center of the box.
        Vector3f corner = rotation.mult(new Vector3f(-width * 0.5f, height * 0.5f, 0)).multLocal(scale);
        setLocalRotation(rotation);
        setLocalScale(scale);
        setLocalTranslation(x - p.scrollX + style.get(Styles.TRANSLATE_X) + width * 0.5f + corner.x,
                -(y - p.scrollY + style.get(Styles.TRANSLATE_Y) + height * 0.5f) + corner.y,
                style.get(Styles.TRANSLATE_Z) + corner.z);
    }

    /** Tells whether this element leaves the plane of its parent. */
    boolean isTilted() {
        return style.get(Styles.ROTATE_X) != 0 || style.get(Styles.ROTATE_Y) != 0
                || style.get(Styles.TRANSLATE_Z) != 0;
    }

    /** The transform to the parent for an element that is not tilted, with y down. */
    private Affine localAffine() {
        UiElement p = getParentElement();
        float px = x + style.get(Styles.TRANSLATE_X) - (p == null ? 0 : p.scrollX);
        float py = y + style.get(Styles.TRANSLATE_Y) - (p == null ? 0 : p.scrollY);
        float scale = style.get(Styles.SCALE);
        float angle = style.get(Styles.ROTATE);
        if (scale == 1 && angle == 0) {
            return new Affine(1, 0, 0, 1, px, py);
        }
        float c = FastMath.cos(angle * FastMath.DEG_TO_RAD) * scale;
        float s = FastMath.sin(angle * FastMath.DEG_TO_RAD) * scale;
        float hw = width * 0.5f;
        float hh = height * 0.5f;
        return new Affine(c, -s, s, c, px + hw - c * hw + s * hh, py + hh - s * hw - c * hh);
    }

    // ------------------------------------------------------------- painting

    /**
     * Makes the element paint itself again before the next frame. Call this
     * when something that {@link #paint(Painter)} draws has changed.
     */
    public void requestPaint() {
        paintDirty = true;
        if (root != null) {
            root.requestBatch();
        }
    }

    @Override
    public void setCullHint(CullHint hint) {
        super.setCullHint(hint);
        requestPaint();
    }

    /**
     * Draws the element. By default this draws the box and then calls
     * {@link #paintContent(Painter)}.
     *
     * @param painter draws into this element
     */
    protected void paint(Painter painter) {
        paintBox(painter);
        paintContent(painter);
    }

    /**
     * Draws the content of the element, over its box and below its children.
     *
     * @param painter draws into this element
     */
    protected void paintContent(Painter painter) {
    }

    /**
     * Returns the radii of the corners.
     *
     * @return the radii: top left, top right, bottom right, bottom left
     */
    public final float[] getCornerRadii() {
        float base = Math.min(width, height);
        return new float[]{style.get(Styles.BORDER_TOP_LEFT_RADIUS).resolve(base, 0),
            style.get(Styles.BORDER_TOP_RIGHT_RADIUS).resolve(base, 0),
            style.get(Styles.BORDER_BOTTOM_RIGHT_RADIUS).resolve(base, 0),
            style.get(Styles.BORDER_BOTTOM_LEFT_RADIUS).resolve(base, 0)};
    }

    private float[] borderWidths() {
        return new float[]{style.get(Styles.BORDER_TOP_WIDTH).resolve(width, 0),
            style.get(Styles.BORDER_RIGHT_WIDTH).resolve(width, 0),
            style.get(Styles.BORDER_BOTTOM_WIDTH).resolve(width, 0),
            style.get(Styles.BORDER_LEFT_WIDTH).resolve(width, 0)};
    }

    /**
     * Draws the shadows, the background and the border.
     *
     * @param painter draws into this element
     */
    protected void paintBox(Painter painter) {
        float[] radii = getCornerRadii();
        List<Shadow> shadows = style.get(Styles.BOX_SHADOW);
        for (int i = shadows.size() - 1; i >= 0; i--) {
            if (!shadows.get(i).isInset()) {
                painter.boxShadow(0, 0, width, height, radii, shadows.get(i));
            }
        }
        Paint background = style.get(Styles.BACKGROUND);
        ColorRGBA borderColor = style.get(Styles.BORDER_COLOR);
        float[] border = borderWidths();
        boolean hasBorder = borderColor.a > 0 && border[0] + border[1] + border[2] + border[3] > 0;
        String image = style.get(Styles.BACKGROUND_IMAGE);
        if (background.isVisible() || hasBorder && image.isEmpty()) {
            painter.box(0, 0, width, height, radii, background, hasBorder && image.isEmpty() ? border : null,
                    borderColor);
        }
        if (!image.isEmpty() && root != null) {
            paintImage(painter, root.getContext().getTexture(image), radii);
            if (hasBorder) {
                painter.box(0, 0, width, height, radii, Paint.NONE, border, borderColor);
            }
        }
        for (int i = shadows.size() - 1; i >= 0; i--) {
            if (shadows.get(i).isInset()) {
                painter.boxShadow(border[3], border[0], width - border[1] - border[3],
                        height - border[0] - border[2], innerRadii(radii, border), shadows.get(i));
            }
        }
    }

    private static float[] innerRadii(float[] radii, float[] border) {
        return new float[]{Math.max(0, radii[0] - Math.max(border[0], border[3])),
            Math.max(0, radii[1] - Math.max(border[0], border[1])),
            Math.max(0, radii[2] - Math.max(border[2], border[1])),
            Math.max(0, radii[3] - Math.max(border[2], border[3]))};
    }

    private void paintImage(Painter painter, Texture texture, float[] radii) {
        ColorRGBA tint = style.get(Styles.IMAGE_TINT);
        float slice = style.get(Styles.IMAGE_SLICE);
        if (slice > 0) {
            painter.slicedImage(texture, 0, 0, width, height, slice, tint);
            return;
        }
        ImageFit fit = style.get(Styles.IMAGE_FIT);
        float imageRatio = texture.getImage().getWidth() / (float) texture.getImage().getHeight();
        float boxRatio = width / Math.max(height, 1e-6f);
        if (fit == ImageFit.CONTAIN) {
            float w = imageRatio > boxRatio ? width : height * imageRatio;
            float h = imageRatio > boxRatio ? width / imageRatio : height;
            painter.image(texture, (width - w) * 0.5f, (height - h) * 0.5f, w, h, 0, 1, 1, 0, radii, tint);
        } else {
            float cutU = 0;
            float cutV = 0;
            if (fit == ImageFit.COVER) {
                cutU = imageRatio > boxRatio ? (1 - boxRatio / imageRatio) * 0.5f : 0;
                cutV = imageRatio > boxRatio ? 0 : (1 - imageRatio / boxRatio) * 0.5f;
            }
            painter.image(texture, 0, 0, width, height, cutU, 1 - cutV, 1 - cutU, cutV, radii, tint);
        }
    }

    PlaneBatch getBatch() {
        if (batch == null) {
            batch = new PlaneBatch(this);
        }
        return batch;
    }

    /**
     * Adds this element and everything in it to the meshes of its plane.
     *
     * @param plane the batch of the plane that the parent is in
     * @param parentToPlane from the parent to that plane
     * @param opacity the opacity of the parent
     * @param outerClip the area that the parent is cut by, or null
     */
    void collect(PlaneBatch plane, Affine parentToPlane, float opacity, PlaneBatch.Clip outerClip) {
        // What hides the whole panel does not matter here, because it can change without notice.
        if (!isDisplayed() || this != root && getLocalCullHint() == CullHint.Always || isHeldBack()) {
            hideBatches();
            return;
        }
        boolean ownPlane = this == root || isTilted();
        PlaneBatch target = plane;
        PlaneBatch.Clip outside = outerClip;
        if (ownPlane) {
            target = getBatch();
            target.begin();
            toPlane = Affine.IDENTITY;
            // Areas of another plane can't cut this one.
            outside = null;
        } else {
            if (batch != null) {
                batch.begin();
                endBatch();
                batch = null;
            }
            toPlane = parentToPlane.multiply(localAffine());
        }
        if (paintDirty) {
            painter.clear();
            paint(painter);
            paintDirty = false;
        }
        float solid = opacity * Math.max(0, Math.min(1, style.get(Styles.OPACITY)));
        clip = outside;
        target.append(painter.getList(), toPlane, solid, outside);
        if (interaction != null && interaction.isActive() && painter.getList().size() == 0) {
            target.touch(toPlane, width, height);
        }

        PlaneBatch.Clip inside = outside;
        if (style.get(Styles.OVERFLOW) == Styles.Overflow.HIDDEN) {
            float[] border = borderWidths();
            float[] box = {border[3], border[0], width - border[1], height - border[2]};
            inside = new PlaneBatch.Clip(toPlane, box, innerRadii(getCornerRadii(), border), outside);
        }
        List<UiElement> list = inPaintOrder();
        for (int i = 0; i < list.size(); i++) {
            list.get(i).collect(target, toPlane, solid, inside);
        }
        if (ownPlane) {
            endBatch();
        }
    }

    private void endBatch() {
        batch.end(root.getContext().getAssetManager(), root.getContext().isLinearOutput());
    }

    private void hideBatches() {
        if (batch != null && batch.getPartCount() > 0) {
            batch.begin();
            endBatch();
        }
        for (UiElement e : getElements()) {
            e.hideBatches();
        }
    }

    private List<UiElement> inPaintOrder() {
        List<UiElement> list = getElements();
        for (int i = 1; i < list.size(); i++) {
            if (list.get(i).style.get(Styles.Z_INDEX) < list.get(i - 1).style.get(Styles.Z_INDEX)) {
                List<UiElement> sorted = new ArrayList<>(list);
                sorted.sort((a, b) -> Float.compare(a.style.get(Styles.Z_INDEX), b.style.get(Styles.Z_INDEX)));
                return sorted;
            }
        }
        return list;
    }

    // -------------------------------------------------------------- picking

    /**
     * Finds the topmost element at a point of a plane.
     *
     * @param planeElement the element whose plane is searched
     * @param px the point in that plane
     * @param py the point in that plane, counted down
     * @return the element, or null if nothing there reacts to the pointer
     */
    UiElement pick(UiElement planeElement, float px, float py) {
        if (!isDisplayed() || isHeldBack() || getCullHint() == CullHint.Always || this != planeElement && isTilted()
                || style.get(Styles.OPACITY) <= 0 || toPlane.isFlat()) {
            return null;
        }
        float[] p = new float[2];
        toPlane.invert().apply(px, py, p);
        boolean inside = p[0] >= 0 && p[1] >= 0 && p[0] < width && p[1] < height;
        if (inside || style.get(Styles.OVERFLOW) != Styles.Overflow.HIDDEN) {
            List<UiElement> list = inPaintOrder();
            for (int i = list.size() - 1; i >= 0; i--) {
                UiElement hit = list.get(i).pick(planeElement, px, py);
                if (hit != null) {
                    return hit;
                }
            }
        }
        if (!inside || clip != null && !clip.contains(px, py)) {
            return null;
        }
        switch (style.get(Styles.POINTER_EVENTS)) {
            case NONE:
                return null;
            case ALL:
                return this;
            default:
                return reactsAt(p[0], p[1]) ? this : null;
        }
    }

    /**
     * Tells whether the element catches the pointer at a point of its box. By
     * default it does if it has listeners or a visible background. Other
     * elements let the pointer through to what is behind them.
     *
     * @param localX the point, from the left
     * @param localY the point, from the top
     * @return true if it catches the pointer
     */
    protected boolean reactsAt(float localX, float localY) {
        boolean solid = interaction != null && interaction.isActive() || style.get(Styles.BACKGROUND).isVisible()
                || !style.get(Styles.BACKGROUND_IMAGE).isEmpty();
        if (!solid) {
            return false;
        }
        float[] r = getCornerRadii();
        boolean left = localX < width * 0.5f;
        boolean top = localY < height * 0.5f;
        float radius = top ? left ? r[0] : r[1] : left ? r[3] : r[2];
        radius = Math.min(radius, Math.min(width, height) * 0.5f);
        float dx = radius - (left ? localX : width - localX);
        float dy = radius - (top ? localY : height - localY);
        return dx <= 0 || dy <= 0 || dx * dx + dy * dy <= radius * radius;
    }

    /**
     * Converts a point of the plane that this element is drawn in to a point of
     * the element.
     *
     * @param px the point in the plane
     * @param py the point in the plane, counted down
     * @return the distances from the left and from the top
     */
    Vector2f fromPlane(float px, float py) {
        float[] p = new float[2];
        toPlane.invert().apply(px, py, p);
        return new Vector2f(p[0], p[1]);
    }

    // --------------------------------------------------------------- events

    /**
     * Returns the listeners and the interaction state of this element.
     *
     * @return the interaction (not null)
     */
    public Interaction getInteraction() {
        if (interaction == null) {
            interaction = new Interaction(this);
        }
        return interaction;
    }

    /**
     * Returns the interaction if there already is one.
     *
     * @return the interaction, or null if nothing listens to this element
     */
    public Interaction peekInteraction() {
        return interaction;
    }

    /**
     * Adds a listener.
     *
     * @param <E> the type of the event
     * @param type the kind of event
     * @param listener called for each event of that kind
     * @return this element
     */
    public <E> UiElement on(EventType<E> type, Consumer<? super E> listener) {
        getInteraction().on(type, listener);
        return this;
    }

    /**
     * Calls back when the element is clicked, tapped, or triggered with the
     * keyboard or a gamepad.
     *
     * @param listener called for each click
     * @return this element
     */
    public UiElement onClick(Consumer<? super PointerEvent> listener) {
        return on(EventType.CLICK, listener);
    }

    /**
     * Switches the element on or off. An element that is off, or that is in one
     * that is off, gets no input and has the state "disabled".
     *
     * @param enabled false to switch it off
     */
    public void setEnabled(boolean enabled) {
        setState("disabled", !enabled);
    }

    /**
     * Tells whether this element and everything around it is switched on.
     *
     * @return false if it gets no input
     */
    public boolean isEnabled() {
        for (UiElement e = this; e != null; e = e.getParentElement()) {
            if (e.hasState("disabled")) {
                return false;
            }
        }
        return true;
    }
}
