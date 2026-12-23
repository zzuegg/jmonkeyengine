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

import com.jme3.math.Vector2f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.RichText;
import com.jme3.ui.widget.Span;
import com.jme3.ui.widget.ValueElement;
import com.jme3.ui.widget.Window;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Speaks what has the focus or is below the pointer, for people who can't see the screen well. It
 * tells the name, the kind of the widget, its value and its state, and later only what has changed:
 *
 * <pre>
 * uiState.getContext().setNarrator(new Narrator(new SystemSpeech()));
 * </pre>
 *
 * <p>Names come from the text of a widget, from the label before it, or from its tooltip if it only
 * has an icon. {@link Interaction#setSpokenName(String)} gives a name to anything else, also to
 * objects of the game. The name of an element around the widget, such as that of a window, is told
 * when the focus gets there.
 */
public class Narrator {

    /**
     * How long a value or the pointer has to stay before it is told, so that a drag is not a flood.
     */
    private static final float PAUSE = 0.25f;

    /** How long to wait until a list has scrolled to its item. */
    private static final float PATIENCE = 0.5f;
    private static final int MOST_MESSAGES = 5;

    private static final Map<String, String> ROLES = new HashMap<>();

    /** These hold too much to be named by all the texts in them. */
    private static final Set<String> LARGE =
            Set.of(
                    "timeline",
                    "curve-editor",
                    "node-graph",
                    "scene-view",
                    "list-view",
                    "code-editor",
                    "radial-menu",
                    "scroll-pane",
                    "gradient-bar");

    static {
        String[] names = {
            "button",
            "button",
            "checkbox",
            "check box",
            "switch",
            "switch",
            "radio",
            "radio button",
            "slider",
            "slider",
            "thumb",
            "slider",
            "number-field",
            "number field",
            "text-field",
            "text field",
            "text-area",
            "text area",
            "code-editor",
            "code editor",
            "dropdown",
            "drop-down list",
            "option",
            "option",
            "color-button",
            "color",
            "date-field",
            "date",
            "time-field",
            "time",
            "calendar-view",
            "calendar",
            "list-view",
            "list",
            "menu-item",
            "menu item",
            "menu-title",
            "menu",
            "tab",
            "tab",
            "link",
            "link",
            "section-title",
            "section",
            "table-group",
            "group",
            "item-slot",
            "slot",
            "key-field",
            "key",
            "asset-field",
            "file",
            "window",
            "window",
            "timeline",
            "timeline",
            "curve-editor",
            "curves",
            "node-graph",
            "node graph",
            "scene-view",
            "scene",
            "radial-menu",
            "menu",
            "gradient-bar",
            "color gradient"
        };
        for (int i = 0; i < names.length; i += 2) {
            ROLES.put(names[i], names[i + 1]);
        }
    }

    private final Speech speech;
    private UnaryOperator<String> translator = UnaryOperator.identity();
    private boolean followsPointer = true;
    private boolean enabled = true;
    private Spatial focus;

    /** What is around the focus and was told, from the outside to the inside. */
    private List<Spatial> around = List.of();

    /** Whether the element with the focus still has to be told. */
    private boolean pending;

    private float waited;
    private String value = "";
    private int line;
    private String state = "";
    private String changed;
    private float unchanged;
    private Spatial hovered;
    private boolean hoverTold = true;
    private float hoverTime;
    private float pointerX;
    private float pointerY;
    private float sinceMoved = PAUSE * 2;
    /** Texts of others that the voice has probably not finished, and how long it needs. */
    private final List<String> messages = new ArrayList<>();
    private float messageTime;

    /**
     * Creates a narrator.
     *
     * @param speech speaks the texts (not null)
     */
    public Narrator(Speech speech) {
        this.speech = Objects.requireNonNull(speech);
    }

    /**
     * Switches it on or off, for a setting of the application.
     *
     * @param enabled false to be silent
     */
    public void setEnabled(boolean enabled) {
        if (this.enabled && !enabled) {
            leave();
        }
        this.enabled = enabled;
    }

    /** Stops speaking, and starts from the beginning the next time. */
    void leave() {
        speech.stop();
        focus = null;
        hovered = null;
        around = List.of();
        messages.clear();
    }

    /**
     * Tells whether it speaks.
     *
     * @return true if it is on
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sets whether it tells what is below the pointer too. This is on at first.
     *
     * @param follows false for the focus only
     */
    public void setFollowsPointer(boolean follows) {
        followsPointer = follows;
    }

    /**
     * Translates the words that are not in the user interface, such as "button", "checked" or "{0}
     * of {1}". They are English at first.
     *
     * @param translator gets the English words and returns those to speak
     */
    public void setTranslator(UnaryOperator<String> translator) {
        this.translator = Objects.requireNonNull(translator);
    }

    /**
     * Translates words that are not in the user interface.
     *
     * @param english the English words, where "{0}" is the first argument
     * @param arguments what to insert
     * @return the text to speak
     */
    public String translate(String english, Object... arguments) {
        String text = english.isEmpty() ? "" : translator.apply(english);
        for (int i = 0; i < arguments.length; i++) {
            text = text.replace("{" + i + "}", String.valueOf(arguments[i]));
        }
        return text;
    }

    /**
     * Speaks a text after what is spoken now, for example a message that has appeared. If the user
     * goes on before it can be heard, it is told again behind what they do.
     *
     * @param text the text
     */
    public void say(String text) {
        if (enabled && !text.isBlank() && !messages.contains(text)) {
            if (messages.size() == MOST_MESSAGES) {
                messages.remove(0);
            }
            messages.add(text);
            messageTime = Math.max(messageTime, 0) + timeFor(text);
            speech.speak(text, false);
        }
    }

    /**
     * Speaks a text at once, instead of what is spoken now.
     *
     * @param text the text
     */
    public void sayNow(String text) {
        if (enabled) {
            interrupt(text);
        }
    }

    /** Guesses how long a voice needs. */
    private static float timeFor(String text) {
        return 0.8f + text.length() * 0.075f;
    }

    private void interrupt(String text) {
        if (text.isBlank()) {
            return;
        }
        speech.speak(text, true);
        messageTime = messages.isEmpty() ? 0 : timeFor(text);
        for (String message : messages) {
            messageTime += timeFor(message);
            speech.speak(message, false);
        }
    }

    /** Looks for something new. Called once in each frame. */
    void update(UiInput input, float tpf) {
        if (!enabled) {
            return;
        }
        if (input.getFocus() != focus) {
            focus = input.getFocus();
            pending = focus != null;
            waited = 0;
            changed = null;
            hoverTold = true;
        }
        messageTime -= tpf;
        if (messageTime <= 0) {
            messages.clear();
        }
        if (pending) {
            waited += tpf;
            tellFocus();
        } else if (focus != null) {
            tellChanges(tpf);
        }
        sinceMoved = input.getPointerX() == pointerX && input.getPointerY() == pointerY ? sinceMoved + tpf : 0;
        pointerX = input.getPointerX();
        pointerY = input.getPointerY();
        Spatial below = followsPointer ? findUseful(input) : null;
        if (below != hovered) {
            hovered = below;
            hoverTime = 0;
            // What moves below a pointer that rests is not what the user looks for.
            hoverTold = below == null || sinceMoved > PAUSE;
        }
        hoverTime += tpf;
        if (!hoverTold && hoverTime >= PAUSE) {
            hoverTold = true;
            // A click tells it with the focus.
            if (hovered != focus) {
                interrupt(withHint(hovered));
            }
        }
    }

    /** Finds what the pointer is at: something that can be used, that has a name, or a text. */
    private static Spatial findUseful(UiInput input) {
        Spatial s = input.getHovered();
        for (Spatial p = s; p != null; p = p.getParent()) {
            Interaction interaction = Interaction.peek(p);
            if (interaction != null
                    && (interaction.isFocusable()
                            || !interaction.isEnabled()
                            || !interaction.getSpokenName().isEmpty()
                            || !interaction.getSpokenHint().isEmpty())) {
                return p;
            }
            if (p.getParent() instanceof UiElement
                    && ((UiElement) p.getParent()).isStyleType("list-body")) {
                return p;
            }
        }
        return s instanceof UiElement ? findText((UiElement) s, input) : null;
    }

    /**
     * Finds a text below the pointer. Texts let the pointer through, so only what is behind them is
     * known.
     */
    private static UiElement findText(UiElement e, UiInput input) {
        if (e instanceof Label || e instanceof RichText) {
            return e;
        }
        List<UiElement> children = e.getElements();
        for (int i = children.size() - 1; i >= 0; i--) {
            UiElement child = children.get(i);
            Vector2f p = child.isShown() ? input.getPointer(child) : null;
            if (p != null
                    && p.x >= 0
                    && p.y >= 0
                    && p.x < child.getWidth()
                    && p.y < child.getHeight()) {
                UiElement found = findText(child, input);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void tellFocus() {
        String now = valueOf(focus);
        if (now == null) {
            if (waited < PATIENCE) {
                return;
            }
            now = "";
        }
        pending = false;
        value = now;
        line = lineOf(focus);
        state = stateOf(focus);
        List<Spatial> path = new ArrayList<>();
        for (Spatial p = focus; p != null; p = p.getParent()) {
            path.add(0, p);
        }
        List<String> parts = new ArrayList<>();
        for (Spatial p : path) {
            if (p != focus && !around.contains(p)) {
                parts.add(ownNameOf(p));
            }
        }
        around = path;
        parts.add(withHint(focus));
        interrupt(join(parts));
    }

    private void tellChanges(float tpf) {
        String now = valueOf(focus);
        String nowState = stateOf(focus);
        int nowLine = lineOf(focus);
        if (now == null || nowLine == line && now.equals(value) && nowState.equals(state)) {
            changed = null;
            return;
        }
        String letter =
                nowLine == line && focus instanceof UiElement && ((UiElement) focus).isSpokenByLetter()
                        ? difference(value, now)
                        : null;
        if (letter == null) {
            String next = nowLine + "\n" + now + '\n' + nowState;
            unchanged = next.equals(changed) ? unchanged + tpf : 0;
            changed = next;
            if (unchanged < PAUSE) {
                return;
            }
        }
        List<String> parts = new ArrayList<>();
        parts.add(
                letter != null
                        ? letter
                        : now.equals(value) && nowLine == line ? "" : now.isEmpty() ? translate("empty") : now);
        parts.add(nowState.equals(state) ? "" : nowState);
        value = now;
        line = nowLine;
        state = nowState;
        changed = null;
        interrupt(join(parts));
    }

    /** Returns the text that was typed or deleted, or null if nothing of the old one is left. */
    private String difference(String before, String after) {
        int shorter = Math.min(before.length(), after.length());
        int start = 0;
        while (start < shorter && before.charAt(start) == after.charAt(start)) {
            start++;
        }
        int end = 0;
        while (end < shorter - start
                && before.charAt(before.length() - 1 - end) == after.charAt(after.length() - 1 - end)) {
            end++;
        }
        // Two chars can be one letter, and only one of them can differ.
        if (start > 0 && Character.isHighSurrogate(before.charAt(start - 1))) {
            start--;
        }
        if (end > 0 && Character.isLowSurrogate(before.charAt(before.length() - end))) {
            end--;
        }
        String typed = after.substring(start, after.length() - end);
        String deleted = before.substring(start, before.length() - end);
        String text = typed.isEmpty() ? deleted : typed;
        if (before.equals(after) || start == 0 && end == 0 && text.codePointCount(0, text.length()) != 1
                && !before.isEmpty()) {
            return null;
        }
        return textOfLetter(text);
    }

    /**
     * Returns what to speak for a letter, because spaces can't be heard.
     *
     * @param letter one letter or a longer text
     * @return the text
     */
    public String textOfLetter(String letter) {
        return letter.equals(" ") ? translate("space") : letter.equals("\n") ? translate("new line") : letter;
    }

    // --------------------------------------------------------- description

    /**
     * Returns what is spoken when something gets the focus, without its tooltip and the names
     * around it.
     *
     * @param s an element or an object of the game
     * @return the text
     */
    public String describe(Spatial s) {
        return describe(s, nameOf(s));
    }

    private String describe(Spatial s, String name) {
        String now = valueOf(s);
        return join(List.of(name, roleOf(s), now == null ? "" : now, stateOf(s)));
    }

    private String withHint(Spatial s) {
        Interaction interaction = Interaction.peek(s);
        String hint = interaction == null ? "" : interaction.getSpokenHint();
        String name = nameOf(s);
        return name.isEmpty()
                ? describe(s, hint)
                : join(List.of(describe(s, name), name.equalsIgnoreCase(hint) ? "" : hint));
    }

    /** Returns the name that something was given, the label of a value, or the title of a window. */
    private String ownNameOf(Spatial s) {
        Interaction interaction = Interaction.peek(s);
        if (interaction != null && !interaction.getSpokenName().isEmpty()) {
            return interaction.getSpokenName();
        }
        return s instanceof ValueElement || s instanceof Window ? ((UiElement) s).findSpokenName(this) : "";
    }

    private String nameOf(Spatial s) {
        String own = ownNameOf(s);
        if (!own.isEmpty()) {
            return own;
        }
        if (s instanceof UiElement) {
            UiElement e = (UiElement) s;
            for (String type : e.getTypes()) {
                if (LARGE.contains(type)) {
                    return "";
                }
            }
            return e.findSpokenName(this);
        }
        return s.getName() == null ? "" : s.getName();
    }

    private String roleOf(Spatial s) {
        Interaction interaction = Interaction.peek(s);
        if (interaction != null && !interaction.getSpokenRole().isEmpty()) {
            return interaction.getSpokenRole();
        }
        String role = "";
        if (s instanceof UiElement) {
            for (String type : ((UiElement) s).getTypes()) {
                role = ROLES.getOrDefault(type, role);
            }
        }
        return translate(role);
    }

    private static int lineOf(Spatial s) {
        return s instanceof UiElement ? ((UiElement) s).getSpokenLine() : 0;
    }

    private String valueOf(Spatial s) {
        if (!(s instanceof UiElement)) {
            return "";
        }
        return ((UiElement) s).hasState("mixed")
                ? translate("different values")
                : ((UiElement) s).getSpokenValue(this);
    }

    private String stateOf(Spatial s) {
        List<String> parts = new ArrayList<>();
        if (s instanceof UiElement) {
            UiElement e = (UiElement) s;
            if (e.isStyleType("switch")) {
                parts.add(e.hasState("mixed") ? "" : translate(e.hasState("checked") ? "on" : "off"));
            } else if (e.isStyleType("checkbox")) {
                parts.add(
                        e.hasState("mixed")
                                ? ""
                                : translate(e.hasState("checked") ? "checked" : "not checked"));
            } else if (e.hasState("checked")
                    || e.hasState("selected") && !e.isStyleType("table-row")) {
                parts.add(translate("chosen"));
            }
            String[] others = {
                "expanded",
                "expanded",
                "collapsed",
                "collapsed",
                "invalid",
                "not valid",
                "read-only",
                "read only",
                "listening",
                "press a key"
            };
            for (int i = 0; i < others.length; i += 2) {
                parts.add(e.hasState(others[i]) ? translate(others[i + 1]) : "");
            }
        }
        Interaction interaction = Interaction.peek(s);
        parts.add(interaction == null || interaction.isEnabled() ? "" : translate("not available"));
        return join(parts);
    }

    /**
     * Writes a number the way it should be spoken, without endless decimals.
     *
     * @param number the number
     * @return the text
     */
    public static String textOf(double number) {
        if (Double.isNaN(number) || Double.isInfinite(number)) {
            return String.valueOf(number);
        }
        BigDecimal rounded =
                BigDecimal.valueOf(number).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.signum() == 0 ? "0" : rounded.toPlainString();
    }

    /**
     * Returns all texts that can be seen in something, with commas between them.
     *
     * @param s an element or any other spatial
     * @return the texts
     */
    public static String textIn(Spatial s) {
        List<String> parts = new ArrayList<>();
        collect(s, parts);
        return join(parts);
    }

    private static void collect(Spatial s, List<String> parts) {
        if (s instanceof UiElement && !((UiElement) s).isShown()) {
            return;
        }
        if (s instanceof Label) {
            parts.add(((Label) s).getText());
        } else if (s instanceof RichText || s instanceof Span) {
            StringBuilder sb = new StringBuilder();
            collectSpans(s, sb);
            parts.add(sb.toString());
        } else if (s instanceof Node) {
            for (Spatial child : ((Node) s).getChildren()) {
                collect(child, parts);
            }
        }
    }

    /** The parts of a sentence have no commas between them. */
    private static void collectSpans(Spatial s, StringBuilder sb) {
        if (s instanceof Span) {
            sb.append(((Span) s).getText());
        } else if (!(s instanceof RichText)) {
            sb.append(textIn(s));
            return;
        }
        for (Spatial child : ((Node) s).getChildren()) {
            collectSpans(child, sb);
        }
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isBlank()) {
                sb.append(sb.length() == 0 ? "" : ", ").append(part.trim());
            }
        }
        return sb.toString();
    }
}
