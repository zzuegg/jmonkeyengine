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

import com.jme3.asset.AssetManager;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudParameters;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.atmosphere.NightSky;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.TimeField;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Adds a sky to the scene, and changes the time of day, the clouds and the haze. */
final class SkyPanel {

    private static final int MINUTES = 24 * 60;

    private final SceneDocument document;
    private final SceneLook look;
    private final AssetManager assetManager;
    private final Renderer renderer;
    private final PropertyPanel panel = new PropertyPanel();
    /** What the rows are for. */
    private List<Object> shown;

    SkyPanel(SceneDocument document, SceneLook look, AssetManager assetManager, Renderer renderer) {
        this.document = document;
        this.look = look;
        this.assetManager = assetManager;
        this.renderer = renderer;
        panel.setHistory(document.getHistory());
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Adds a sky if there is none. */
    void add() {
        if (isTaken()) {
            return;
        }
        if (SceneSky.of(document) == null) {
            SceneSky.add(document, SceneSky.create(document, () -> new Atmosphere(assetManager)));
        }
    }

    private boolean isTaken() {
        return document.getRoot().getUserData(SceneSky.ATMOSPHERE) != null && SceneSky.of(document) == null;
    }

    /** Shows other rows if there is something else to change. Call it once a frame. */
    void update() {
        Atmosphere sky = SceneSky.of(document);
        FrameGraph graph = SceneDocument.lightingOf(document.getRoot());
        CloudsTechnique clouds = find(graph, CloudsTechnique.class);
        AerialPerspectiveTechnique air = find(graph, AerialPerspectiveTechnique.class);
        CloudShadowTechnique shadows = find(graph, CloudShadowTechnique.class);
        List<Object> state = Arrays.asList(sky, isTaken(), graph, clouds, air, shadows,
                SceneSky.sunOf(document.getRoot()), SceneSky.hasSun(document), SceneSky.findSun(document),
                sky == null ? null : sky.getNightSky());
        if (state.equals(shown)) {
            return;
        }
        shown = state;
        panel.clear();
        panel.section("Sky");
        if (isTaken()) {
            note("This scene uses the user data \"" + SceneSky.ATMOSPHERE
                    + "\" for something else, so it can't have a sky.");
            return;
        }
        if (sky == null) {
            Button add = new Button("Add a sky");
            add.onClick(e -> add());
            panel.row("", add);
            return;
        }
        describe(sky);
        describeNight(sky);
        describeClouds(sky, clouds, shadows, graph);
        effect("Haze far away", AerialPerspectiveTechnique.class, air, RenderSlots.ATMOSPHERE, () -> new AerialPerspectiveTechnique(sky));
        if (clouds != null || air != null) {
            panel.number("Units in 1 km", sky::getUnitsPerKilometer,
                    v -> sky.setUnitsPerKilometer((float) v)).setRange(1, 1e6);
        }
    }

    /** Returns a technique that is on, or null. */
    private static <T extends RenderTechnique> T find(FrameGraph graph, Class<T> type) {
        T technique = graph == null ? null : graph.getTechnique(type);
        return technique != null && technique.isEnabled() ? technique : null;
    }

    private void describe(Atmosphere sky) {
        Button remove = new Button("Remove the sky");
        remove.onClick(e -> SceneSky.remove(document));
        panel.row("", remove);
        if (!Atmosphere.isSupported(renderer)) {
            panel.row("", new Label("This computer can't show it.").addClass("quiet"));
        }
        if (!SceneSky.hasSun(document)) {
            DirectionalLight sun = SceneSky.findSun(document);
            if (sun != null) {
                Button use = new Button("Use the sun of the scene");
                use.onClick(e -> SceneSky.useSun(document, sun));
                panel.row("", use);
            }
            note("No light of the scene follows the sun of this sky.");
        }
        BooleanSupplier present = () -> SceneSky.of(document) == sky;
        History history = document.getHistory();
        panel.row("Time of day", StateRow.bind(history, "Time of day", new Slider(0, 24, SceneSky.getTime(document)),
                present, () -> SceneSky.getTime(document), v -> SceneSky.setTime(document, v),
                () -> SceneSky.getPlace(document), place -> SceneSky.setPlace(document, place)));
        panel.row("", StateRow.bind(history, "Time of day", new TimeField(getClock()), present, this::getClock,
                v -> SceneSky.setTime(document, v.toSecondOfDay() / 3600f),
                () -> SceneSky.getPlace(document), place -> SceneSky.setPlace(document, place)));
        panel.row("Sun at noon", StateRow.bind(history, "Sun at noon", new NumberField(0), present,
                () -> (double) SceneSky.getNoon(document), v -> SceneSky.setNoon(document, v.floatValue()),
                () -> SceneSky.getPlace(document), place -> SceneSky.setPlace(document, place)).setRange(1, 179));
        panel.row("Turned by", StateRow.bind(history, "Turned by", new NumberField(0), present,
                () -> (double) SceneSky.getTurn(document), v -> SceneSky.setTurn(document, v.floatValue()),
                () -> SceneSky.getPlace(document), place -> SceneSky.setPlace(document, place)).setRange(-360, 360));
        panel.row("Brightness", StateRow.bind(history, "Brightness", new NumberField(0), present,
                () -> (double) sky.getSunIlluminance(null).getColorArray()[1], v -> scale(sky, v.floatValue()),
                () -> sky.getSunIlluminance(null), sky::setSunIlluminance).setRange(0.001, 1000).setStep(0.02));
        panel.row("Haze", StateRow.bind(history, "Haze", new NumberField(0), present,
                () -> (double) SceneSky.getHaze(sky.getParameters()), v -> sky.getParameters().setHaze(v.floatValue()),
                () -> SceneSky.getDust(sky.getParameters()), dust -> SceneSky.setDust(sky.getParameters(), dust))
                .setRange(0, 50).setStep(0.02));
    }

    private void describeNight(Atmosphere sky) {
        NightSky night = sky.getNightSky();
        CheckBox box = new CheckBox("", night != null);
        box.onChange(next -> {
            if (SceneSky.of(document) == sky) {
                SceneSky.setNight(document, next);
            }
        });
        panel.row("Moon and stars", box);
        if (night == null) {
            return;
        }
        BooleanSupplier present = () -> SceneSky.of(document) == sky && sky.getNightSky() == night;
        panel.row("Age of the moon", StateRow.bind(document.getHistory(), "Age of the moon",
                new NumberField(0), present, () -> (double) SceneSky.getMoonAge(document),
                v -> SceneSky.setMoonAge(document, v.floatValue()),
                () -> SceneSky.getPlace(document), place -> SceneSky.setPlace(document, place))
                .setRange(0, SceneSky.MONTH));
        // Without any light, it would not be the light of the night, and the sun would be needed again.
        panel.number("Moonlight", night::getMoonBrightness, v -> night.setMoonBrightness((float) v))
                .setRange(0.0001, 1).setStep(0.0005);
        panel.number("Size of the moon", () -> 2 * night.getMoonAngularRadius() * FastMath.RAD_TO_DEG,
                v -> night.setMoonAngularRadius((float) v / 2 * FastMath.DEG_TO_RAD)).setRange(0.1, 60).setStep(0.05);
        panel.number("Starlight", night::getStarBrightness, v -> night.setStarBrightness((float) v))
                .setRange(0, 100).setStep(0.02);
    }

    /** Changes the brightness, but not the color. */
    private static void scale(Atmosphere sky, float brightness) {
        ColorRGBA color = sky.getSunIlluminance(null);
        sky.setSunIlluminance(color.g > 0 ? color.mult(brightness / color.g)
                : new ColorRGBA(brightness, brightness, brightness, 1));
    }

    private LocalTime getClock() {
        int minutes = Math.round(SceneSky.getTime(document) * 60) % MINUTES;
        return LocalTime.of(minutes / 60, minutes % 60);
    }

    private void describeClouds(Atmosphere sky, CloudsTechnique clouds, CloudShadowTechnique shadows,
            FrameGraph graph) {
        effect("Clouds", CloudsTechnique.class, clouds, RenderSlots.CLOUDS, () -> new CloudsTechnique(sky));
        if (clouds == null) {
            return;
        }
        CloudParameters weather = clouds.getParameters();
        panel.number("Covered", weather::getCoverage, v -> weather.setCoverage((float) v)).setRange(0, 1)
                .setStep(0.005);
        panel.number("Towering", weather::getDevelopment, v -> weather.setDevelopment((float) v)).setRange(0, 1)
                .setStep(0.005);
        panel.number("Height in km", weather::getBaseAltitude, v -> weather.setBaseAltitude((float) v))
                .setRange(0.1, 12).setStep(0.01);
        panel.number("Thickness in km", weather::getThickness, v -> weather.setThickness((float) v))
                .setRange(0.1, 12).setStep(0.01);
        panel.number("Wind along X", () -> weather.getWind(null).x,
                v -> weather.setWind(new Vector2f((float) v, weather.getWind(null).y))).setStep(0.1);
        panel.number("Wind along Z", () -> weather.getWind(null).y,
                v -> weather.setWind(new Vector2f(weather.getWind(null).x, (float) v))).setStep(0.1);
        // They come to the ground together with the other shadows of the sun.
        if (shadows != null || graph.getTechnique(CascadedSunShadows.class) != null) {
            effect("Their shadows", CloudShadowTechnique.class, shadows, RenderSlots.SHADOWS,
                    () -> new CloudShadowTechnique(clouds));
        }
    }

    /** Adds a switch for a technique. */
    private <T extends RenderTechnique> void effect(String name, Class<T> type, T now, RenderSlot slot,
            Supplier<T> maker) {
        CheckBox box = new CheckBox("", now != null);
        box.onChange(next -> {
            RenderTechnique made = maker.get();
            SceneSky.change(document, "change " + name.toLowerCase(Locale.ROOT), look::create, graph -> {
                // One that is only switched off would be there twice.
                for (RenderTechnique old : new TechniqueChoices(graph).getWanted()) {
                    if (type.isInstance(old)
                            || type == CloudsTechnique.class && old instanceof CloudShadowTechnique) {
                        graph.removeTechnique(old);
                    }
                }
            }, slot, next ? made : null);
        });
        panel.row(name, box);
        if (now != null && !now.isSupported(renderer)) {
            panel.row("", new Label("This computer can't show it.").addClass("quiet"));
        }
    }

    private void note(String text) {
        panel.add(new Label(text).addClass("dim").css("padding: 10px 14px; white-space: normal"));
    }
}
