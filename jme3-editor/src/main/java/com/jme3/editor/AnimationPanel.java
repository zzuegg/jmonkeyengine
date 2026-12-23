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
package com.jme3.editor;

import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.Slider;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** Plays the clips of the model that is selected. */
final class AnimationPanel extends UiElement {

    private final ScenePlayer player;
    private final Runnable prepare;
    private final Runnable stop;
    private final BiConsumer<String, Exception> fail;
    private final Label nothing = new Label("Select a model with animations to play them.");
    private final Label title = new Label("");
    private final UiElement controls = new UiElement().css("gap: 10px");
    private final Dropdown<String> clips = new Dropdown<>(List.of(""), "", name -> name);
    private final Button play = new Button("Play");
    private final Label time = new Label("");
    private Spatial animated;

    /**
     * Creates it.
     *
     * @param prepare makes the scene ready to be copied
     * @param stop ends playing and shows the scene again
     * @param fail tells the user what went wrong
     */
    AnimationPanel(ScenePlayer player, Runnable prepare, Runnable stop, BiConsumer<String, Exception> fail) {
        super("animation-panel");
        this.player = player;
        this.prepare = prepare;
        this.stop = stop;
        this.fail = fail;
        css("padding: 12px; gap: 10px");
        nothing.addClass("quiet");
        clips.css("width: 220px");
        clips.onChange(name -> {
            if (player.isPlayingClip() && !name.equals(player.getClip())) {
                start();
            }
        });
        play.onClick(e -> toggle());
        Button end = new Button("Stop");
        end.onClick(e -> stop.run());
        CheckBox repeat = new CheckBox("Repeat", true);
        repeat.css("align-self: center");
        repeat.bind(player::isRepeating, player::setRepeating);
        NumberField speed = new NumberField(1);
        speed.setRange(0, 10).setStep(0.05).setDecimals(2).setPrefix("Speed").css("width: 110px");
        speed.bind(() -> (double) player.getSpeed(), value -> player.setSpeed(value.floatValue()));
        Slider place = new Slider(0, 1, 0);
        place.css("flex: 1");
        place.bind(() -> player.getLength() == 0 ? 0f : (float) (player.getTime() / player.getLength()),
                part -> {
                    if (!player.isPlayingClip()) {
                        start();
                    }
                    player.setTime(part * player.getLength());
                });
        time.css("width: 110px");
        controls.add(new UiElement().css("flex-direction: row; gap: 8px; align-items: center")
                .add(clips, play, end, repeat, speed));
        controls.add(new UiElement().css("flex-direction: row; gap: 12px; align-items: center").add(place, time));
        add(nothing, title, controls);
        show(null);
    }

    /** Shows the clips of what was selected. */
    void show(Spatial selected) {
        animated = ScenePlayer.findAnimated(selected);
        nothing.setShown(animated == null);
        title.setShown(animated != null);
        controls.setShown(animated != null);
        if (animated != null) {
            List<String> names = ScenePlayer.clipsOf(animated);
            title.setText(animated.getName() + ", " + names.size() + (names.size() == 1 ? " clip" : " clips"));
            clips.setOptions(names);
            if (!names.contains(clips.getValue())) {
                clips.setValue(names.get(0));
            }
        }
    }

    private void toggle() {
        if (player.isPlayingClip()) {
            player.setPaused(!player.isPaused());
        } else {
            start();
        }
    }

    private void start() {
        try {
            prepare.run();
            player.playClip(animated, clips.getValue());
        } catch (IOException | RuntimeException | LinkageError ex) {
            stop.run();
            fail.accept("The clip can't be played", ex instanceof Exception ? (Exception) ex : new IOException(ex));
        }
    }

    /** Call it once a frame. */
    void refresh() {
        play.setText(player.isPlayingClip() && !player.isPaused() ? "Pause" : "Play");
        time.setText(player.isPlayingClip()
                ? String.format(Locale.ROOT, "%.2f / %.2f s", player.getTime(), player.getLength()) : "");
    }
}
