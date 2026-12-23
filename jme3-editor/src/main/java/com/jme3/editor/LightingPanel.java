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

import com.jme3.light.DirectionalLight;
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
import com.jme3.ui.widget.Label;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Chooses the techniques and effects of the frame graph that is saved with the scene. */
final class LightingPanel {

    /** How lights reach surfaces. */
    enum Lighting {
        FORWARD("Forward"), FORWARD_PLUS("Forward+"), DEFERRED("Deferred");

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
        NONE("None"), SOFT("Soft"), LENS("Like a lens");

        private final String text;

        Glow(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private final SceneDocument document;
    private final Supplier<FrameGraph> creator;
    private final Renderer renderer;
    private final PropertyPanel panel = new PropertyPanel();
    /** The graph that is shown now. */
    private FrameGraph graph;
    private int shown = -1;

    /**
     * Creates it.
     *
     * @param creator makes the frame graph that a scene starts with
     * @param renderer tells what the hardware can do
     */
    LightingPanel(SceneDocument document, Supplier<FrameGraph> creator, Renderer renderer) {
        this.document = document;
        this.creator = creator;
        this.renderer = renderer;
        panel.setHistory(document.getHistory());
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Shows other rows if there are other techniques. Call it once a frame. */
    void update() {
        FrameGraph now = SceneDocument.lightingOf(document.getRoot());
        int state = now == null ? 0 : 1;
        if (now != null) {
            for (RenderSlot slot : now.getSlots()) {
                state = state * 31 + System.identityHashCode(now.getTechnique(slot));
            }
            state = state * 31 + (now.getTechnique(LampShadows.class) == null ? 0 : 1);
            state = state * 31 + (now.getTechnique(CascadedSunShadows.class) == null ? 0 : 1);
        }
        if (now == graph && state == shown) {
            return;
        }
        graph = now;
        shown = state;
        panel.clear();
        if (graph == null) {
            offer();
        } else {
            describe();
        }
    }

    private void offer() {
        panel.section("Lighting");
        panel.add(new Label("This scene has no lighting settings of its own. The view shows those of the editor.")
                .addClass("dim").css("padding: 10px 14px; white-space: normal"));
        Button create = new Button("Save settings with the scene");
        create.onClick(e -> {
            FrameGraph made = creator.get();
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
        panel.choice("Technique", () -> lighting(g), next -> setLighting(g, next));
        GroundTruthAmbientOcclusion occlusion = effect("Ambient occlusion", RenderSlots.AMBIENT_OCCLUSION,
                GroundTruthAmbientOcclusion.class, GroundTruthAmbientOcclusion::new);
        if (occlusion != null) {
            panel.number("Radius", occlusion::getRadius, v -> occlusion.setRadius(atLeast(v, 0.01f))).setStep(0.01);
            panel.number("Intensity", occlusion::getIntensity, v -> occlusion.setIntensity(atLeast(v, 0)));
            panel.choice("Quality", occlusion::getQuality, occlusion::setQuality);
        }
        ProbeGlobalIllumination bounced = effect("Bounced light", RenderSlots.GLOBAL_ILLUMINATION,
                ProbeGlobalIllumination.class, ProbeGlobalIllumination::new);
        if (bounced != null) {
            panel.number("Intensity", bounced::getIntensity, v -> bounced.setIntensity(atLeast(v, 0)));
            panel.number("Spacing", bounced::getSpacing, v -> bounced.setSpacing(atLeast(v, 0.1f)));
        }
        ScreenSpaceReflections reflections = effect("Reflections", RenderSlots.REFLECTIONS,
                ScreenSpaceReflections.class, ScreenSpaceReflections::new);
        if (reflections != null) {
            panel.number("Intensity", reflections::getIntensity,
                    v -> reflections.setIntensity(between(v, 0, 1))).setStep(0.01);
            panel.number("Max roughness", reflections::getMaxRoughness,
                    v -> reflections.setMaxRoughness(between(v, 0.01f, 1))).setStep(0.01);
        }

        panel.section("Shadows");
        CascadedSunShadows sun = effect("Sun", RenderSlots.SHADOWS, CascadedSunShadows.class,
                () -> new CascadedSunShadows(sun()));
        if (sun != null) {
            panel.number("Distance", sun::getDistance, v -> sun.setDistance(atLeast(v, 1)));
            panel.number("Sun angle", sun::getSunAngle, v -> sun.setSunAngle(between(v, 0, 10))).setStep(0.02);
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
            panel.number("Distance", fog::getDistance, v -> fog.setDistance(atLeast(v, 1)));
        }

        panel.section("Camera");
        panel.choice("Glow", () -> glow(g), next -> setGlow(g, next));
        if (g.getTechnique(RenderSlots.BLOOM) instanceof Bloom) {
            Bloom bloom = (Bloom) g.getTechnique(RenderSlots.BLOOM);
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
            panel.number("Exposure", tones::getExposure, v -> tones.setExposure(atLeast(v, 0))).setStep(0.01);
        }
        ColorGrading grading = effect("Color grading", RenderSlots.COLOR_GRADING, ColorGrading.class,
                ColorGrading::new);
        if (grading != null) {
            panel.number("Temperature", grading::getTemperature,
                    v -> grading.setTemperature(between(v, -1, 1))).setStep(0.01);
            panel.number("Tint", grading::getTint, v -> grading.setTint(between(v, -1, 1))).setStep(0.01);
            panel.number("Contrast", grading::getContrast, v -> grading.setContrast(atLeast(v, 0))).setStep(0.01);
            panel.number("Saturation", grading::getSaturation,
                    v -> grading.setSaturation(atLeast(v, 0))).setStep(0.01);
        }
        DepthOfField focus = effect("Depth of field", RenderSlots.DEPTH_OF_FIELD, DepthOfField.class,
                DepthOfField::new);
        if (focus != null) {
            panel.flag("Automatic focus", focus::isAutoFocus, focus::setAutoFocus);
            panel.number("Focus distance", focus::getFocusDistance, v -> focus.setFocusDistance(atLeast(v, 0.01f)));
            panel.number("F-stop", focus::getFStop, v -> focus.setFStop(atLeast(v, 0.1f)));
        }
        MotionBlur motion = effect("Motion blur", RenderSlots.MOTION_BLUR, MotionBlur.class, MotionBlur::new);
        if (motion != null) {
            panel.number("Exposure time", motion::getExposureTime,
                    v -> motion.setExposureTime(atLeast(v, 0))).setStep(0.001).setDecimals(4);
        }
        effect("Smooth edges", RenderSlots.ANTI_ALIASING, TemporalAntiAliasing.class, TemporalAntiAliasing::new);
    }

    /**
     * Adds a switch for an effect.
     *
     * @return the effect, or null if it is off
     */
    private <T extends RenderTechnique> T effect(String name, RenderSlot slot, Class<T> type, Supplier<T> maker) {
        FrameGraph g = graph;
        T before = g.getTechnique(type);
        // The same one again after undo, or else its values would be lost.
        RenderTechnique[] own = {before};
        Consumer<Boolean> setter = on -> {
            if (!on) {
                own[0] = g.getTechnique(type);
                g.removeTechnique(own[0]);
            } else if (g.getTechnique(type) == null) {
                own[0] = own[0] == null ? maker.get() : own[0];
                g.addTechnique(slot, own[0]);
            }
        };
        panel.flag(name, () -> g.getTechnique(type) != null, setter);
        if (before != null && !before.isSupported(renderer)) {
            hint("This computer can't show it.");
        }
        return before;
    }

    private void hint(String text) {
        panel.row("", new Label(text).addClass("quiet"));
    }

    private DirectionalLight sun() {
        DirectionalLight sun = document.getSun();
        // It follows as soon as there is one.
        return sun == null ? new DirectionalLight() : sun;
    }

    private static Lighting lighting(FrameGraph g) {
        RenderTechnique now = g.getTechnique(RenderSlots.LIGHTING);
        return now instanceof DeferredLighting ? Lighting.DEFERRED
                : now instanceof ForwardPlusLighting ? Lighting.FORWARD_PLUS : Lighting.FORWARD;
    }

    private static void setLighting(FrameGraph g, Lighting next) {
        g.setTechnique(RenderSlots.LIGHTING, next == Lighting.DEFERRED ? new DeferredLighting()
                : next == Lighting.FORWARD_PLUS ? new ForwardPlusLighting() : new ForwardLighting());
    }

    private static Glow glow(FrameGraph g) {
        RenderTechnique now = g.getTechnique(RenderSlots.BLOOM);
        return now == null ? Glow.NONE : now instanceof FftBloom ? Glow.LENS : Glow.SOFT;
    }

    private static void setGlow(FrameGraph g, Glow next) {
        g.setTechnique(RenderSlots.BLOOM, next == Glow.NONE ? null
                : next == Glow.LENS ? new FftBloom() : new MipBloom());
    }

    private static float atLeast(double value, float least) {
        return (float) Math.max(least, value);
    }

    private static float between(double value, float least, float most) {
        return (float) Math.max(least, Math.min(most, value));
    }
}
