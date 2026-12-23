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

import com.jme3.decal.DecalTechnique;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.Bloom;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.DepthOfField;
import com.jme3.post.technique.FftBloom;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.MotionBlur;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Chooses the techniques and effects of the frame graph that is saved with the scene. */
final class LightingPanel {

    /** How lights reach surfaces. */
    enum Lighting {
        FORWARD("Forward"), FORWARD_PLUS("Forward+"), DEFERRED("Deferred"), OTHER("Other");

        private final String text;

        Lighting(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /** Which light of bright places spreads. */
    enum Glow {
        NONE("None"), SOFT("Soft"), LENS("Like a lens"), OTHER("Other");

        private final String text;

        Glow(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /** For values that must be more than nothing. */
    private static final float TINY = 1e-6f;

    private final SceneDocument document;
    private final SceneLook look;
    private final Renderer renderer;
    private final PropertyPanel panel = new PropertyPanel();
    /** The graph that is shown now. */
    private FrameGraph graph;
    /** What the rows are for: the techniques, and what else decides which rows there are. */
    private TechniqueChoices choices;
    private List<Object> shown;
    /** The techniques that have a row. */
    private final Set<RenderTechnique> described = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Creates it.
     *
     * @param look makes the frame graph that a scene starts with
     * @param renderer tells what the hardware can do
     */
    LightingPanel(SceneDocument document, SceneLook look, Renderer renderer) {
        this.document = document;
        this.look = look;
        this.renderer = renderer;
        panel.setHistory(document.getHistory());
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Shows other rows if there are other techniques. Call it once a frame. */
    void update() {
        Object now = document.getRoot().getUserData(SceneDocument.LIGHTING);
        TechniqueChoices next = null;
        List<Object> state = new ArrayList<>();
        state.add(now);
        if (now instanceof FrameGraph) {
            next = new TechniqueChoices((FrameGraph) now);
            state.addAll(suns());
            DepthOfField focus = ((FrameGraph) now).getTechnique(DepthOfField.class);
            state.add(focus != null && focus.isAutoFocus());
        }
        if (state.equals(shown) && (next == null || next.isSame(choices))) {
            return;
        }
        shown = state;
        choices = next;
        graph = next == null ? null : (FrameGraph) now;
        described.clear();
        panel.clear();
        if (graph != null) {
            describe();
        } else if (now == null) {
            offer();
        } else {
            panel.section("Lighting");
            note("This scene uses the user data \"" + SceneDocument.LIGHTING
                    + "\" for something else, so it can't have lighting settings.");
        }
    }

    private void offer() {
        panel.section("Lighting");
        note("This scene has no lighting settings of its own. The view shows those of the editor.");
        Button create = new Button("Save settings with the scene");
        create.onClick(e -> {
            FrameGraph made = look.create();
            document.getHistory().run("add lighting", () -> document.setLighting(made),
                    () -> document.setLighting(null));
        });
        panel.row("", create);
    }

    private void describe() {
        FrameGraph g = graph;
        panel.section("Lighting");
        Button remove = new Button("Remove these settings");
        remove.onClick(e -> document.getHistory().run("remove lighting", () -> document.setLighting(null),
                () -> document.setLighting(g)));
        panel.row("", remove);
        select("Technique", lighting(), Lighting.OTHER, RenderSlots.LIGHTING, LightingPanel::createLighting);
        GroundTruthAmbientOcclusion occlusion = effect("Ambient occlusion", RenderSlots.AMBIENT_OCCLUSION,
                GroundTruthAmbientOcclusion.class, GroundTruthAmbientOcclusion::new);
        if (occlusion != null) {
            panel.number("Radius", occlusion::getRadius, v -> occlusion.setRadius(atLeast(v, TINY))).setStep(0.01);
            panel.number("Intensity", occlusion::getIntensity, v -> occlusion.setIntensity(atLeast(v, 0)));
            panel.choice("Quality", occlusion::getQuality, occlusion::setQuality);
        }
        ProbeGlobalIllumination bounced = effect("Bounced light", RenderSlots.GLOBAL_ILLUMINATION,
                ProbeGlobalIllumination.class, ProbeGlobalIllumination::new);
        if (bounced != null) {
            panel.number("Intensity", bounced::getIntensity, v -> bounced.setIntensity(atLeast(v, 0)));
            panel.number("Spacing", bounced::getSpacing, v -> bounced.setSpacing(atLeast(v, TINY)));
        }
        ScreenSpaceReflections reflections = effect("Reflections", RenderSlots.REFLECTIONS,
                ScreenSpaceReflections.class, ScreenSpaceReflections::new);
        if (reflections != null) {
            panel.number("Intensity", reflections::getIntensity,
                    v -> reflections.setIntensity(between(v, 0, 1))).setStep(0.01);
            panel.number("Max roughness", reflections::getMaxRoughness,
                    v -> reflections.setMaxRoughness(between(v, TINY, 1))).setStep(0.01);
        }

        effect("Decals", RenderSlots.DECALS, DecalTechnique.class, DecalTechnique::new);

        panel.section("Shadows");
        CascadedSunShadows sun = effect("Sun", RenderSlots.SHADOWS, CascadedSunShadows.class,
                look::createSunShadows);
        if (sun != null) {
            chooseSun(sun);
            panel.number("Distance", sun::getDistance, v -> sun.setDistance(atLeast(v, TINY)));
            panel.number("Sun angle", sun::getSunAngle, v -> sun.setSunAngle(between(v, 0, 20))).setStep(0.02);
        }
        LampShadows lamps = effect("Lamps", RenderSlots.SHADOWS, LampShadows.class, LampShadows::new);
        if (lamps != null) {
            panel.number("Lamp radius", lamps::getLampRadius, v -> lamps.setLampRadius(atLeast(v, 0))).setStep(0.005);
        }

        panel.section("Air");
        VolumetricLight fog = effect("Fog and beams", RenderSlots.VOLUMETRICS, VolumetricLight.class,
                VolumetricLight::new);
        if (fog != null) {
            panel.color("Color", fog::getColor, fog::setColor);
            panel.number("Density", fog::getDensity, v -> fog.setDensity(atLeast(v, 0))).setStep(0.001).setDecimals(4);
            panel.number("Distance", fog::getDistance, v -> fog.setDistance(atLeast(v, TINY)));
        }

        panel.section("Camera");
        select("Glow", glow(), Glow.OTHER, RenderSlots.BLOOM, LightingPanel::createGlow);
        if (choices.getWanted(RenderSlots.BLOOM) instanceof Bloom) {
            Bloom bloom = (Bloom) choices.getWanted(RenderSlots.BLOOM);
            panel.number("Glow intensity", bloom::getIntensity,
                    v -> bloom.setIntensity(between(v, 0, 1))).setStep(0.005);
        }
        AutoExposure exposure = effect("Automatic exposure", RenderSlots.EXPOSURE, AutoExposure.class,
                AutoExposure::new);
        if (exposure != null) {
            panel.number("Strength", exposure::getStrength, v -> exposure.setStrength(between(v, 0, 1))).setStep(0.01);
        }
        ToneMapping tones = g.getTechnique(ToneMapping.class);
        if (tones != null) {
            panel.choice("Tone curve", tones::getCurve, tones::setCurve);
            panel.number("Exposure", tones::getExposure, v -> tones.setExposure(between(v, -32, 32))).setStep(0.01);
        }
        ColorGrading grading = effect("Color grading", RenderSlots.COLOR_GRADING, ColorGrading.class,
                ColorGrading::new);
        if (grading != null) {
            panel.number("Temperature", grading::getTemperature,
                    v -> grading.setTemperature(between(v, 2000, 15000))).setStep(20);
            panel.number("Tint", grading::getTint, v -> grading.setTint(between(v, -1, 1))).setStep(0.01);
            panel.number("Contrast", grading::getContrast,
                    v -> grading.setContrast(between(v, 0.5f, 2))).setStep(0.01);
            panel.number("Saturation", grading::getSaturation,
                    v -> grading.setSaturation(between(v, 0, 2))).setStep(0.01);
        }
        DepthOfField focus = effect("Depth of field", RenderSlots.DEPTH_OF_FIELD, DepthOfField.class,
                DepthOfField::new);
        if (focus != null) {
            panel.flag("Automatic focus", focus::isAutoFocus, focus::setAutoFocus);
            if (!focus.isAutoFocus()) {
                panel.number("Focus distance", focus::getFocusDistance, v -> {
                    // It switches automatic focus off, but undo can get here after that is on again.
                    boolean auto = focus.isAutoFocus();
                    focus.setFocusDistance(atLeast(v, TINY));
                    focus.setAutoFocus(auto);
                });
            }
            panel.number("F-stop", focus::getFStop, v -> focus.setFStop(atLeast(v, TINY)));
        }
        MotionBlur motion = effect("Motion blur", RenderSlots.MOTION_BLUR, MotionBlur.class, MotionBlur::new);
        if (motion != null) {
            panel.number("Exposure time", motion::getExposureTime,
                    v -> motion.setExposureTime(atLeast(v, 0))).setStep(0.001).setDecimals(4);
        }
        effect("Smooth edges", RenderSlots.ANTI_ALIASING, TemporalAntiAliasing.class, TemporalAntiAliasing::new);
        List<String> others = new ArrayList<>();
        for (RenderTechnique technique : choices.getWanted()) {
            if (technique != tones && !described.contains(technique) && !SceneSky.isPartOf(technique)) {
                others.add(technique.getClass().getSimpleName());
            }
        }
        if (!others.isEmpty()) {
            panel.section("Other techniques");
            note("These are in the scene too, and stay as they are: " + String.join(", ", others) + ".");
        }
    }

    /** If there are several suns, only one of them casts shadows. */
    private void chooseSun(CascadedSunShadows shadows) {
        List<DirectionalLight> suns = suns();
        if (suns.size() < 2) {
            return;
        }
        Dropdown<DirectionalLight> choice = new Dropdown<>(suns, shadows.getLight(), light ->
                light.getName() == null || light.getName().isEmpty() ? "Light " + (suns.indexOf(light) + 1)
                        : light.getName());
        choice.bind(shadows::getLight, next -> {
            DirectionalLight before = shadows.getLight();
            document.getHistory().run("change sun", () -> shadows.setLight(next), () -> shadows.setLight(before));
        });
        panel.row("Light", choice);
    }

    private List<DirectionalLight> suns() {
        List<DirectionalLight> result = new ArrayList<>();
        for (Light light : document.getLights()) {
            if (light instanceof DirectionalLight) {
                result.add((DirectionalLight) light);
            }
        }
        return result;
    }

    /**
     * Adds a switch for an effect.
     *
     * @return the effect, or null if it is off
     */
    private <T extends RenderTechnique> T effect(String name, RenderSlot slot, Class<T> type, Supplier<T> maker) {
        FrameGraph g = graph;
        T now = g.getTechnique(type);
        boolean on = now != null && now.isEnabled();
        CheckBox box = new CheckBox("", on);
        box.onChange(next -> change(name, () -> {
            if (!next) {
                g.removeTechnique(now);
            } else if (now != null) {
                now.setEnabled(true);
            } else {
                g.addTechnique(slot, maker.get());
            }
        }));
        panel.row(name, box);
        if (now != null) {
            described.add(now);
        }
        if (on && !now.isSupported(renderer)) {
            hint("This computer can't show it.");
        }
        return on ? now : null;
    }

    /** Changes the techniques. Undo brings back all that were there, with their values, fallbacks and order. */
    private void change(String name, Runnable action) {
        TechniqueChoices before = new TechniqueChoices(graph);
        action.run();
        TechniqueChoices after = new TechniqueChoices(graph);
        document.getHistory().run("change " + name.toLowerCase(Locale.ROOT), after::restore, before::restore);
    }

    /**
     * Adds a choice between the techniques for a slot.
     *
     * @param other stands for a technique that this panel does not know, and is only shown if there is one
     */
    private <E extends Enum<E>> void select(String name, E now, E other, RenderSlot slot,
            Function<E, RenderTechnique> maker) {
        List<E> options = new ArrayList<>(Arrays.asList(other.getDeclaringClass().getEnumConstants()));
        if (now != other) {
            options.remove(other);
            described.add(choices.getWanted(slot));
        }
        FrameGraph g = graph;
        Dropdown<E> choice = new Dropdown<>(options, now, E::toString);
        choice.onChange(next -> {
            if (next != now && next != other) {
                change(name, () -> g.setTechnique(slot, maker.apply(next)));
            }
        });
        panel.row(name, choice);
    }

    private void hint(String text) {
        panel.row("", new Label(text).addClass("quiet"));
    }

    private void note(String text) {
        panel.add(new Label(text).addClass("dim").css("padding: 10px 14px; white-space: normal"));
    }

    private Lighting lighting() {
        RenderTechnique now = choices.getWanted(RenderSlots.LIGHTING);
        return now instanceof DeferredLighting ? Lighting.DEFERRED
                : now instanceof ForwardPlusLighting ? Lighting.FORWARD_PLUS
                : now == null || now instanceof ForwardLighting ? Lighting.FORWARD : Lighting.OTHER;
    }

    private static RenderTechnique createLighting(Lighting next) {
        return next == Lighting.DEFERRED ? new DeferredLighting()
                : next == Lighting.FORWARD_PLUS ? new ForwardPlusLighting() : new ForwardLighting();
    }

    private Glow glow() {
        RenderTechnique now = choices.getWanted(RenderSlots.BLOOM);
        return now == null ? Glow.NONE : now instanceof FftBloom ? Glow.LENS
                : now instanceof MipBloom ? Glow.SOFT : Glow.OTHER;
    }

    private static RenderTechnique createGlow(Glow next) {
        return next == Glow.NONE ? null : next == Glow.LENS ? new FftBloom() : new MipBloom();
    }

    private static float atLeast(double value, float least) {
        return (float) Math.max(least, value);
    }

    private static float between(double value, float least, float most) {
        return (float) Math.max(least, Math.min(most, value));
    }
}
