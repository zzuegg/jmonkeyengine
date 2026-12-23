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
package com.jme3.ui.editor;

import com.jme3.input.KeyInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.text.TextLayout;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Tooltip;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Shows what happens at which time: tracks with the keys of {@link Curve
 * curves} and with clips, such as animations and sounds. The user moves the
 * time by dragging in the ruler, and changes keys and clips by dragging them.
 * The wheel with the control key zooms, and the middle button moves the view.
 * Style sheets call it "timeline", its buttons "timeline-tools", the names
 * "track-list" and "track", and the rest "track-area".
 */
public class Timeline extends UiElement implements UiRoot.Updating {

    private static final float ROW = 28;
    private static final float RULER = 26;
    private static final float HIT = 7;
    private static final float EDGE = 6;

    /**
     * Something that lasts for a while, such as an animation or a sound.
     */
    public static final class Clip {
        private final String name;
        private float start;
        private float length;

        /**
         * Creates a clip.
         *
         * @param name the name
         * @param start the time at which it starts
         * @param length how long it lasts
         */
        public Clip(String name, float start, float length) {
            this.name = name;
            this.start = start;
            this.length = length;
        }

        /**
         * Returns the name.
         *
         * @return the name
         */
        public String getName() {
            return name;
        }

        /**
         * Returns when it starts.
         *
         * @return the time
         */
        public float getStart() {
            return start;
        }

        /**
         * Returns how long it lasts.
         *
         * @return the length
         */
        public float getLength() {
            return length;
        }
    }

    /**
     * A row of a timeline.
     */
    public static final class Track {
        private final String name;
        private final ColorRGBA color;
        private final Curve curve;
        private final List<Clip> clips = new ArrayList<>();
        private UiElement label;

        /**
         * Creates a track.
         *
         * @param name the name
         * @param color the color of its keys and clips
         * @param curve the curve whose keys it shows, or null for a track with
         *     clips only
         */
        public Track(String name, ColorRGBA color, Curve curve) {
            this.name = name;
            this.color = color;
            this.curve = curve;
        }

        /**
         * Adds a clip.
         *
         * @param clip the clip
         * @return this track
         */
        public Track add(Clip clip) {
            clips.add(clip);
            return this;
        }

        /**
         * Returns the name.
         *
         * @return the name
         */
        public String getName() {
            return name;
        }

        /**
         * Returns the curve.
         *
         * @return the curve, or null
         */
        public Curve getCurve() {
            return curve;
        }

        /**
         * Returns the clips.
         *
         * @return the clips
         */
        public List<Clip> getClips() {
            return Collections.unmodifiableList(clips);
        }

        private List<Object> save() {
            List<Float> places = new ArrayList<>();
            clips.forEach(clip -> Collections.addAll(places, clip.start, clip.length));
            return List.of(curve == null ? List.of() : curve.save(), new ArrayList<>(clips), places);
        }

        @SuppressWarnings("unchecked")
        private void load(List<Object> state) {
            if (curve != null) {
                curve.load((List<Float>) state.get(0));
            }
            clips.clear();
            clips.addAll((List<Clip>) state.get(1));
            List<Float> places = (List<Float>) state.get(2);
            for (int i = 0; i < clips.size(); i++) {
                clips.get(i).start = places.get(i * 2);
                clips.get(i).length = places.get(i * 2 + 1);
            }
        }
    }

    private enum Grab { NOTHING, TIME, MOVE, LEFT, RIGHT, BOX, VIEW }

    private final List<Track> tracks = new ArrayList<>();
    private final Set<Object> selected = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Track> chosen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Consumer<Float>> timeListeners = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private final Scale times = new Scale(0, 100);
    private final Area area = new Area();
    private final UiElement names = new UiElement("track-list");
    private final Label clock = new Label("");
    private final Icon playIcon = new Icon("play");
    private final Button repeatButton;
    private History history;
    private float duration = 10;
    private float frameRate = 30;
    private float time;
    private boolean playing;
    private boolean fit = true;
    private float down;

    private Grab grab = Grab.NOTHING;
    private Vector2f from;
    private Vector2f to;
    private final Map<Object, float[]> starts = new IdentityHashMap<>();
    private List<List<Object>> before;
    /** When the item that is dragged started. */
    private float held;
    /** The item that was pressed although others were selected with it. */
    private Object pressed;
    private long seen;

    /** Draws everything beside the names. */
    /** Returns the height of a track, which grows with the texts. */
    private float row() {
        return ROW * getTextScale();
    }

    /** Returns the height of the times above the tracks. */
    private float ruler() {
        return RULER * getTextScale();
    }

    private final class Area extends UiElement {
        Area() {
            super("track-area");
        }

        @Override
        protected void onResized() {
            super.onResized();
            if (fit && getWidth() > 0) {
                showAll();
            }
            setDown(down);
        }

        @Override
        protected void paintContent(Painter painter) {
            if (getWidth() > 0 && getHeight() > 0) {
                paintArea(painter, getWidth(), getHeight());
            }
        }
    }

    /**
     * Creates a timeline of ten seconds without tracks.
     */
    public Timeline() {
        super("timeline");
        area.set(Styles.POINTER_EVENTS, Styles.PointerEvents.ALL);
        area.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        names.set(Styles.OVERFLOW, Styles.Overflow.HIDDEN);
        area.on(EventType.POINTER_DOWN, this::press);
        area.on(EventType.DRAG_START, this::start);
        area.on(EventType.DRAG, this::drag);
        area.on(EventType.DRAG_END, e -> end());
        area.on(EventType.POINTER_CANCEL, e -> cancel());
        area.on(EventType.CLICK, this::click);
        area.on(EventType.SCROLL, this::scroll);
        names.on(EventType.SCROLL, this::scroll);
        getInteraction().setFocusable(true);
        on(EventType.KEY_DOWN, this::key);

        Button play = new Button("");
        play.add(playIcon).addClass("quiet").addClass("play");
        play.onClick(e -> setPlaying(!playing));
        repeatButton = button("repeat", "Start again at the end", () -> setRepeating(!isRepeating()));
        UiElement tools = new UiElement("timeline-tools").add(
                button("skip-start", "Go to the start", () -> enterTime(0)), play,
                button("skip-end", "Go to the end", () -> enterTime(duration)), repeatButton, clock,
                button("keyframe", "Add a key at this time to the chosen tracks", this::addKeys));
        add(tools, new UiElement("timeline-body").css("flex-direction: row; flex: 1; min-height: 0")
                .add(names, area.css("flex: 1; min-width: 0")));
        showTime();
    }

    private static Button button(String icon, String explanation, Runnable command) {
        Button button = new Button("");
        button.add(new Icon(icon)).addClass("quiet");
        button.onClick(e -> command.run());
        Tooltip.attach(button, explanation);
        return button;
    }

    /**
     * Adds a track below the others.
     *
     * @param track the track
     * @return this timeline
     */
    public Timeline add(Track track) {
        tracks.add(track);
        UiElement dot = new UiElement("track-color");
        dot.set(Styles.BACKGROUND, Paint.color(track.color));
        track.label = new UiElement("track").add(dot, new Label(track.name));
        track.label.css("height: " + ROW + "sp; flex-shrink: 0");
        track.label.onClick(e -> {
            e.consume();
            boolean alone = !CurveEditor.isCommand(e) && !e.isHeld(KeyEvent.SHIFT);
            boolean was = chosen.contains(track) && !alone;
            if (alone) {
                chosen.clear();
            }
            if (was) {
                chosen.remove(track);
            } else {
                chosen.add(track);
            }
            showChosen();
        });
        names.add(track.label);
        area.requestPaint();
        return this;
    }

    private void showChosen() {
        tracks.forEach(t -> t.label.setState("selected", chosen.contains(t)));
        area.requestPaint();
    }

    /**
     * Returns the tracks.
     *
     * @return the tracks, from top to bottom
     */
    public List<Track> getTracks() {
        return Collections.unmodifiableList(tracks);
    }

    /**
     * Takes all tracks out.
     */
    public void clear() {
        tracks.clear();
        selected.clear();
        chosen.clear();
        grab = Grab.NOTHING;
        names.detachAllChildren();
        setDown(0);
        area.requestPaint();
    }

    /**
     * Sets how long the whole is.
     *
     * @param duration the time at which it ends
     * @return this timeline
     */
    public Timeline setDuration(float duration) {
        this.duration = duration;
        setTime(time);
        if (fit && area.getWidth() > 0) {
            showAll();
        }
        showTime();
        area.requestPaint();
        return this;
    }

    /**
     * Returns how long the whole is.
     *
     * @return the time at which it ends
     */
    public float getDuration() {
        return duration;
    }

    /**
     * Sets the number of frames in a second. Keys, clips and the time snap to
     * frames unless the control key is held.
     *
     * @param frameRate the number of frames, or 0 for no snapping
     * @return this timeline
     */
    public Timeline setFrameRate(float frameRate) {
        this.frameRate = frameRate;
        showTime();
        return this;
    }

    /**
     * Remembers all changes so that they can be undone.
     *
     * @param history remembers the changes, or null
     * @return this timeline
     */
    public Timeline setHistory(History history) {
        this.history = history;
        return this;
    }

    /**
     * Calls back when the time changes because the user moves it or because the
     * timeline plays.
     *
     * @param listener gets the time
     * @return this timeline
     */
    public Timeline onTime(Consumer<Float> listener) {
        timeListeners.add(listener);
        return this;
    }

    /**
     * Calls back when the user changes keys or clips.
     *
     * @param listener called after each change
     * @return this timeline
     */
    public Timeline onChange(Runnable listener) {
        listeners.add(listener);
        return this;
    }

    // ------------------------------------------------------------------- time

    /**
     * Returns the time.
     *
     * @return the time
     */
    public float getTime() {
        return time;
    }

    /**
     * Goes to a time. Listeners are not told.
     *
     * @param time the time
     */
    public void setTime(float time) {
        float next = Math.max(0, Math.min(duration, time));
        if (next != this.time) {
            this.time = next;
            showTime();
            area.requestPaint();
        }
    }

    private void enterTime(float next) {
        float old = time;
        setTime(next);
        if (time != old) {
            for (Consumer<Float> listener : new ArrayList<>(timeListeners)) {
                listener.accept(time);
            }
        }
    }

    private void showTime() {
        // Counted in frames, as film cameras do it: with 23.976 of them in a second, 24 are one on the clock.
        int perSecond = frameRate > 0 ? Math.max(1, Math.round(frameRate)) : 100;
        int frame = Math.round(time * (frameRate > 0 ? frameRate : 100));
        clock.setText(String.format(Locale.ROOT, frameRate > 0 ? "%d:%02d:%02d" : "%d:%02d.%02d",
                frame / perSecond / 60, frame / perSecond % 60, frame % perSecond));
    }

    /**
     * Starts or stops moving the time.
     *
     * @param playing true to start
     */
    public void setPlaying(boolean playing) {
        if (playing && time >= duration) {
            enterTime(0);
        }
        this.playing = playing;
        playIcon.setSymbol(playing ? "pause" : "play");
    }

    /**
     * Tells whether the time moves.
     *
     * @return true while it plays
     */
    public boolean isPlaying() {
        return playing;
    }

    /**
     * Chooses whether it starts again when it reaches the end.
     *
     * @param repeating true to start again
     */
    public void setRepeating(boolean repeating) {
        repeatButton.setState("checked", repeating);
    }

    /**
     * Tells whether it starts again when it reaches the end.
     *
     * @return true if it does
     */
    public boolean isRepeating() {
        return repeatButton.hasState("checked");
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
    }

    @Override
    public void update(float tpf) {
        // Another editor or the application can change the curves too.
        long now = version();
        if (now != seen) {
            seen = now;
            keepSelection();
            area.requestPaint();
        }
        if (!playing || grab == Grab.TIME) {
            return;
        }
        float next = time + tpf;
        if (next >= duration) {
            if (isRepeating() && duration > 0) {
                next %= duration;
            } else {
                setPlaying(false);
            }
        }
        enterTime(next);
        float x = times.toView(time);
        if (x > area.getWidth() || x < 0) {
            // The next page.
            times.pan(area.getWidth() * 0.05f - x);
            area.requestPaint();
        }
    }

    // --------------------------------------------------------------- changing

    private List<List<Object>> save() {
        List<List<Object>> state = new ArrayList<>();
        tracks.forEach(track -> state.add(track.save()));
        return state;
    }

    private void changed() {
        if (history != null) {
            List<Track> changed = new ArrayList<>(tracks);
            history.changed("timeline", this, before, save(), state -> {
                for (int i = 0; i < changed.size(); i++) {
                    changed.get(i).load(state.get(i));
                }
                tell();
            });
        }
        tell();
    }

    private long version() {
        long sum = tracks.size();
        for (Track track : tracks) {
            sum += track.curve == null ? 0 : track.curve.getVersion();
        }
        return sum;
    }

    private void keepSelection() {
        Set<Object> all = Collections.newSetFromMap(new IdentityHashMap<>());
        tracks.forEach(track -> all.addAll(itemsOf(track)));
        selected.retainAll(all);
    }

    private void tell() {
        keepSelection();
        area.requestPaint();
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    private void once(Runnable change) {
        before = save();
        change.run();
        changed();
        finish();
    }

    private void finish() {
        if (history != null) {
            history.finish();
        }
        area.requestPaint();
    }

    /**
     * Adds a key at the current time to the tracks that the user has chosen, or
     * to all if none is. The curves keep their course.
     */
    public void addKeys() {
        once(() -> {
            for (Track track : tracks) {
                if (track.curve != null && (chosen.isEmpty() || chosen.contains(track))
                        && track.curve.getKeys().stream().noneMatch(key -> key.time == time)) {
                    track.curve.add(time, track.curve.evaluate(time));
                }
            }
        });
    }

    /**
     * Deletes the selected keys and clips.
     */
    public void deleteSelected() {
        if (!selected.isEmpty()) {
            once(() -> {
                for (Track track : tracks) {
                    track.clips.removeIf(selected::contains);
                    if (track.curve != null) {
                        new ArrayList<>(track.curve.getKeys()).stream().filter(selected::contains)
                                .forEach(track.curve::remove);
                    }
                }
            });
        }
    }

    /** Shows the whole time. */
    public void showAll() {
        times.show(-duration * 0.02, duration * 1.02, area.getWidth());
        fit = true;
        area.requestPaint();
    }

    // --------------------------------------------------------------- pointing

    private static List<Object> itemsOf(Track track) {
        List<Object> items = new ArrayList<>(track.clips);
        if (track.curve != null) {
            items.addAll(track.curve.getKeys());
        }
        return items;
    }

    private static float startOf(Object item) {
        return item instanceof Clip ? ((Clip) item).start : ((Curve.Key) item).time;
    }

    private static float lengthOf(Object item) {
        return item instanceof Clip ? ((Clip) item).length : 0;
    }

    private void setDown(float next) {
        float most = Math.max(0, tracks.size() * row() - (area.getHeight() - ruler()));
        down = Math.round(Math.max(0, Math.min(most, next)));
        names.setScroll(0, down);
        area.requestPaint();
    }

    private Object itemAt(Vector2f p) {
        int row = (int) Math.floor((p.y - ruler() + down) / row());
        if (p.y < ruler() || row >= tracks.size()) {
            return null;
        }
        Object best = null;
        float closest = HIT;
        // Keys lie over clips, and later ones over earlier ones.
        for (Object item : itemsOf(tracks.get(row))) {
            if (best instanceof Clip && item instanceof Curve.Key) {
                closest = Math.max(closest, HIT);
            }
            float left = times.toView(startOf(item));
            float right = times.toView(startOf(item) + lengthOf(item));
            float d = Math.max(0, Math.max(left - p.x, p.x - right));
            if (d < closest || d == closest && best != null || d == 0) {
                closest = d;
                best = item;
            }
        }
        return best;
    }

    private void press(PointerEvent e) {
        Vector2f p = e.getPoint(area);
        if (p == null || e.getButton() != PointerEvent.PRIMARY) {
            return;
        }
        if (p.y < ruler()) {
            enterTime(snap(times.toNumber(p.x), e));
            return;
        }
        Object item = itemAt(p);
        pressed = null;
        if (item != null) {
            boolean add = CurveEditor.isCommand(e) || e.isHeld(KeyEvent.SHIFT);
            if (add && selected.contains(item)) {
                selected.remove(item);
            } else if (selected.contains(item)) {
                pressed = item;
            } else {
                if (!add) {
                    selected.clear();
                }
                selected.add(item);
            }
            area.requestPaint();
        }
    }

    private void click(PointerEvent e) {
        Vector2f p = e.getPoint(area);
        if (e.getButton() == PointerEvent.PRIMARY && p != null) {
            e.consume();
            if (p.y >= ruler() && itemAt(p) == null && e.getModifiers() == 0) {
                selected.clear();
                area.requestPaint();
            } else if (pressed != null) {
                selected.clear();
                selected.add(pressed);
                area.requestPaint();
            }
        }
    }

    private float snap(float value, PointerEvent e) {
        return frameRate <= 0 || CurveEditor.isCommand(e) ? value : Math.round(value * frameRate) / frameRate;
    }

    /** Takes out what rounding adds to a time that is a frame. */
    private float exact(float value) {
        float frame = frameRate <= 0 ? value : Math.round(value * frameRate) / frameRate;
        return Math.abs(frame - value) < 1e-4f ? frame : value;
    }

    private void start(PointerEvent e) {
        Vector2f p = e.getPoint(area);
        if (p == null) {
            return;
        }
        e.consume();
        from = p;
        to = p;
        if (e.getButton() != PointerEvent.PRIMARY) {
            grab = Grab.VIEW;
            return;
        }
        if (p.y < ruler()) {
            grab = Grab.TIME;
            return;
        }
        Object item = itemAt(p);
        if (item == null) {
            grab = Grab.BOX;
            return;
        }
        grab = Grab.MOVE;
        if (item instanceof Clip) {
            float left = times.toView(startOf(item));
            float right = times.toView(startOf(item) + lengthOf(item));
            if (right - left > EDGE * 3) {
                grab = p.x < left + EDGE ? Grab.LEFT : p.x > right - EDGE ? Grab.RIGHT : Grab.MOVE;
            }
        }
        held = startOf(item);
        before = save();
        starts.clear();
        selected.forEach(x -> starts.put(x, new float[]{startOf(x), lengthOf(x)}));
    }

    private void drag(PointerEvent e) {
        Vector2f p = e.getPoint(area);
        if (grab == Grab.NOTHING || p == null) {
            return;
        }
        e.consume();
        to = p;
        if (grab == Grab.VIEW) {
            fit = false;
            times.pan(e.getDeltaX());
            setDown(down + e.getDeltaY());
        } else if (grab == Grab.TIME) {
            enterTime(snap(times.toNumber(p.x), e));
        } else if (grab != Grab.BOX) {
            move((float) ((p.x - from.x) / times.getUnit()), e);
            changed();
        }
        area.requestPaint();
    }

    private void move(float way, PointerEvent e) {
        float least = frameRate > 0 ? 1 / frameRate : 1e-3f;
        // All that is moved stays together, also at the start of the time.
        float first = Float.POSITIVE_INFINITY;
        for (float[] s : starts.values()) {
            first = Math.min(first, s[0]);
        }
        float together = Math.max(-first, snap(held + way, e) - held);
        for (Track track : tracks) {
            for (Object item : itemsOf(track)) {
                float[] s = starts.get(item);
                if (s == null) {
                    continue;
                }
                if (item instanceof Clip) {
                    Clip clip = (Clip) item;
                    float end = s[0] + s[1];
                    if (grab == Grab.RIGHT) {
                        clip.length = Math.max(least, snap(end + way, e) - s[0]);
                    } else if (grab == Grab.LEFT) {
                        clip.start = Math.max(0, Math.min(end - least, snap(s[0] + way, e)));
                        clip.length = end - clip.start;
                    } else {
                        clip.start = Math.max(0, exact(s[0] + together));
                    }
                } else if (grab == Grab.MOVE) {
                    Curve.Key key = (Curve.Key) item;
                    track.curve.move(key, Math.max(0, exact(s[0] + together)), key.value);
                }
            }
        }
    }

    private void end() {
        if (grab == Grab.BOX) {
            float left = times.toNumber(Math.min(from.x, to.x));
            float right = times.toNumber(Math.max(from.x, to.x));
            selected.clear();
            for (int i = 0; i < tracks.size(); i++) {
                float top = ruler() + i * row() - down;
                if (top + row() * 0.75f < Math.min(from.y, to.y) || top + row() * 0.25f > Math.max(from.y, to.y)) {
                    continue;
                }
                for (Object item : itemsOf(tracks.get(i))) {
                    if (startOf(item) <= right && startOf(item) + lengthOf(item) >= left) {
                        selected.add(item);
                    }
                }
            }
        }
        grab = Grab.NOTHING;
        finish();
    }

    private void cancel() {
        if (grab == Grab.MOVE || grab == Grab.LEFT || grab == Grab.RIGHT) {
            for (int i = 0; i < tracks.size(); i++) {
                tracks.get(i).load(before.get(i));
            }
            changed();
        }
        grab = Grab.NOTHING;
        finish();
    }

    private void scroll(PointerEvent e) {
        boolean overflows = tracks.size() * row() > area.getHeight() - ruler();
        e.consume();
        if (e.isHeld(KeyEvent.SHIFT) || e.getDeltaY() == 0) {
            fit = false;
            times.pan((e.getDeltaX() + e.getDeltaY()) * 60);
        } else if (overflows && !CurveEditor.isCommand(e)) {
            setDown(down - e.getDeltaY() * row() * 2);
        } else {
            Vector2f p = e.getPoint(area);
            fit = false;
            times.zoom(p == null ? 0 : p.x, Math.pow(1.15, e.getDeltaY()), 0.5, 1e5);
        }
        area.requestPaint();
    }

    private void key(KeyEvent e) {
        float step = frameRate > 0 ? 1 / frameRate : 0.1f;
        switch (e.getKeyCode()) {
            case KeyInput.KEY_SPACE:
                if (e.getTarget() != this) {
                    // It presses the button that has the focus.
                    return;
                }
                setPlaying(!playing);
                break;
            case KeyInput.KEY_HOME:
                enterTime(0);
                break;
            case KeyInput.KEY_END:
                enterTime(duration);
                break;
            case KeyInput.KEY_LEFT:
                enterTime(time - step);
                break;
            case KeyInput.KEY_RIGHT:
                enterTime(time + step);
                break;
            case KeyInput.KEY_DELETE:
            case KeyInput.KEY_BACK:
                deleteSelected();
                break;
            case KeyInput.KEY_F:
                if (e.isCommand()) {
                    return;
                }
                showAll();
                break;
            default:
                return;
        }
        e.consume();
    }

    // ---------------------------------------------------------------- drawing

    private void paintArea(Painter painter, float w, float h) {
        ColorRGBA grid = getStyle(Styles.GRID_COLOR);
        ColorRGBA text = getStyle(Styles.COLOR);
        double step = times.step(64);
        for (int i = 0; i < tracks.size(); i++) {
            float top = ruler() + i * row() - down;
            if (top > h || top + row() < ruler()) {
                continue;
            }
            painter.rect(0, top, w, row(), Paint.color(Scale.fade(grid,
                    chosen.contains(tracks.get(i)) ? 0.8f : i % 2 == 0 ? 0.25f : 0)));
        }
        double[] lines = times.lines(w, 64);
        for (double t : lines) {
            painter.rect(Math.round(times.toView((float) t)), ruler(), 1, h - ruler(), Paint.color(grid));
        }
        for (int i = 0; i < tracks.size(); i++) {
            float top = ruler() + i * row() - down;
            if (top < h && top + row() > ruler()) {
                paintTrack(painter, tracks.get(i), top, w);
            }
        }
        // What is outside of the time can't be seen when it plays.
        Paint shade = Paint.color(new ColorRGBA(0, 0, 0, 0.35f));
        float start = times.toView(0);
        float stop = times.toView(duration);
        painter.rect(0, ruler(), Math.min(w, start), h - ruler(), shade);
        painter.rect(Math.max(0, stop), ruler(), w - Math.max(0, stop), h - ruler(), shade);

        painter.rect(0, 0, w, ruler(), Paint.color(new ColorRGBA(0.1f, 0.11f, 0.135f, 1)));
        painter.rect(0, ruler() - 1, w, 1, Paint.color(grid));
        for (double t : lines) {
            float x = Math.round(times.toView((float) t));
            painter.rect(x, ruler() - 8, 1, 8, Paint.color(Scale.fade(text, 0.4f)));
            Scale.text(this, painter, Scale.text(t, step), x + 4, 5, Scale.fade(text, 0.65f));
        }
        if (grab == Grab.BOX) {
            ColorRGBA color = getStyle(Styles.SELECTION_COLOR);
            painter.box(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.abs(to.x - from.x),
                    Math.abs(to.y - from.y), new float[4], Paint.color(Scale.fade(color, 0.5f)),
                    new float[]{1, 1, 1, 1}, Scale.fade(color, 2));
        }
        float x = Math.round(times.toView(time));
        ColorRGBA now = new ColorRGBA(1, 0.36f, 0.33f, 1);
        painter.rect(x, 10, 1, h - 10, Paint.color(now));
        painter.triangle(x - 5.5f, 7, x + 6.5f, 7, x + 0.5f, 17, 1, Paint.color(now));
    }

    private void paintTrack(Painter painter, Track track, float top, float w) {
        for (Clip clip : track.clips) {
            float left = times.toView(clip.start);
            float right = times.toView(clip.start + clip.length);
            if (right < 0 || left > w) {
                continue;
            }
            boolean lit = selected.contains(clip);
            float width = Math.max(2, right - left);
            // Opaque, so that clips which overlap can be told apart.
            ColorRGBA body = new ColorRGBA(0.08f, 0.09f, 0.1f, 1).interpolateLocal(track.color, lit ? 0.75f : 0.45f);
            body.a = 1;
            float[] radii = {4, 4, 4, 4};
            painter.box(left, top + 3, width, row() - 6, radii, Paint.color(body),
                    new float[]{1, 1, 1, 1}, lit ? ColorRGBA.White : track.color);
            float inside = Math.max(0, left);
            if (right - inside > 24) {
                TextLayout name = Scale.layout(this, clip.name, 12, right - inside - 14);
                painter.text(name, Math.round(inside + 7), Math.round(top + (row() - name.getHeight()) / 2),
                        getStyle(Styles.COLOR));
            }
        }
        if (track.curve != null) {
            paintCurve(painter, track, top, w);
            for (Curve.Key key : track.curve.getKeys()) {
                float x = times.toView(key.time);
                if (x > -HIT && x < w + HIT) {
                    CurveEditor.diamond(painter, x, top + row() / 2, 6,
                            selected.contains(key) ? ColorRGBA.White : track.color);
                }
            }
        }
    }

    /** Hints at the course of a curve in its row. */
    private void paintCurve(Painter painter, Track track, float top, float w) {
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        List<Curve.Key> keys = track.curve.getKeys();
        for (Curve.Key key : keys) {
            min = Math.min(min, key.value);
            max = Math.max(max, key.value);
        }
        if (!(max > min)) {
            return;
        }
        float from = Math.max(0, times.toView(keys.get(0).time));
        float to = Math.min(w, times.toView(keys.get(keys.size() - 1).time));
        int count = (int) Math.ceil((to - from) / 4) + 1;
        if (count < 2) {
            return;
        }
        float[] points = new float[count * 2];
        for (int i = 0; i < count; i++) {
            float x = Math.min(to, from + i * 4);
            float part = (track.curve.evaluate(times.toNumber(x)) - min) / (max - min);
            points[i * 2] = x;
            points[i * 2 + 1] = top + row() - 5 - Math.max(0, Math.min(1, part)) * (row() - 10);
        }
        painter.polyline(points, count, false, 1.5f, Scale.fade(track.color, 0.4f));
    }

    /**
     * Returns what is selected.
     *
     * @return the selected keys and clips
     */
    public List<Object> getSelection() {
        List<Object> result = new ArrayList<>();
        for (Track track : tracks) {
            for (Object item : itemsOf(track)) {
                if (selected.contains(item)) {
                    result.add(item);
                }
            }
        }
        return result;
    }
}
