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

import com.jme3.post.technique.AdaptiveExposure;
import com.jme3.post.technique.CameraExposure;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.FastAmbientOcclusion;
import com.jme3.post.technique.FftBloom;
import com.jme3.post.technique.FogTechnique;
import com.jme3.post.technique.Fxaa;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.LensBlur;
import com.jme3.post.technique.LensEffects;
import com.jme3.post.technique.LensFlares;
import com.jme3.post.technique.LocalToneMapping;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.post.technique.RayTracedAmbientOcclusion;
import com.jme3.post.technique.RayTracedReflections;
import com.jme3.post.technique.ScreenSpaceGlobalIllumination;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.Sharpening;
import com.jme3.post.technique.ShutterBlur;
import com.jme3.post.technique.SubsurfaceTechnique;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.ThresholdBloom;
import com.jme3.post.technique.ToneMapping;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The techniques that the user can choose for each stage of the picture, and how one takes the
 * place of another.
 */
final class TechniqueStages {

    /** For values that must be more than nothing. */
    private static final float TINY = 1e-6f;

    /** A number that belongs to a technique. */
    static final class Value {
        private final String name;
        private final Supplier<Float> getter;
        private final Consumer<Float> setter;
        private final float least;
        private final float most;
        private final double step;

        private Value(String name, Supplier<Float> getter, Consumer<Float> setter, float least, float most,
                double step) {
            this.name = name;
            this.getter = getter;
            this.setter = setter;
            this.least = least;
            this.most = most;
            this.step = step;
        }

        String getName() {
            return name;
        }

        float get() {
            return getter.get();
        }

        /** Takes the closest one that is possible. */
        void set(double value) {
            setter.accept((float) Math.max(least, Math.min(most, value)));
        }

        /** Returns how much it changes when the mouse moves by a pixel. */
        double getStep() {
            return step;
        }
    }

    private final TechniqueCatalog catalog = new TechniqueCatalog();
    /** One of each, to find out which choice a technique belongs to. */
    private final Map<TechniqueCatalog.Choice, RenderTechnique> samples = new IdentityHashMap<>();

    TechniqueStages() {
        catalog.add(RenderSlots.LIGHTING, "Forward", ForwardLighting::new);
        catalog.add(RenderSlots.LIGHTING, "Forward+", ForwardPlusLighting::new);
        catalog.add(RenderSlots.LIGHTING, "Deferred", DeferredLighting::new);
        catalog.add(RenderSlots.TONE_MAPPING, "Cut off", () -> new ToneMapping(ToneMapping.Curve.CLAMP));
        for (RenderSlot slot : catalog.getSlots()) {
            for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
                samples.put(choice, choice.create());
            }
        }
    }

    TechniqueCatalog getCatalog() {
        return catalog;
    }

    /** Finds the choice that a technique belongs to, or null if it is none of them. */
    TechniqueCatalog.Choice find(RenderSlot slot, RenderTechnique technique) {
        for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
            RenderTechnique sample = samples.get(choice);
            if (technique != null && sample.getClass() == technique.getClass()
                    && (sample.getClass() != ToneMapping.class
                    || ((ToneMapping) sample).getCurve() == ((ToneMapping) technique).getCurve())) {
                return choice;
            }
        }
        return null;
    }

    /**
     * Returns the technique that a stage is shown with, also if it is off, or null. Games can put techniques of
     * their own beside it.
     */
    RenderTechnique getMain(TechniqueChoices choices, RenderSlot slot) {
        RenderTechnique result = null;
        int best = -1;
        for (RenderTechnique technique : getAll(choices, slot)) {
            // What only fills the gaps of another one comes last, wherever it stands.
            boolean helps = technique instanceof ScreenSpaceReflections
                    || technique instanceof ScreenSpaceGlobalIllumination;
            int rank = (technique.isEnabled() ? 4 : 0) + (find(slot, technique) != null ? 2 : 0) + (helps ? 0 : 1);
            if (rank > best) {
                best = rank;
                result = technique;
            }
        }
        return result;
    }

    /** Clouds and the like use the same slots, but they belong to the sky. */
    private static List<RenderTechnique> getAll(TechniqueChoices choices, RenderSlot slot) {
        List<RenderTechnique> result = choices.getAllWanted(slot);
        result.removeIf(SceneSky::isPartOf);
        return result;
    }

    /**
     * Uses another technique for a stage. It keeps the values that both have.
     *
     * @param next the choice, or null for none
     */
    void use(FrameGraph graph, RenderSlot slot, TechniqueCatalog.Choice next) {
        TechniqueChoices choices = new TechniqueChoices(graph);
        RenderTechnique old = getMain(choices, slot);
        if (next != null && find(slot, old) == next) {
            old.setEnabled(true);
            return;
        }
        List<RenderTechnique> wanted = new ArrayList<>();
        if (next != null) {
            RenderTechnique technique = next.create();
            keepValues(old, technique);
            wanted.add(technique);
            RenderTechnique replacement = createReplacement(old, technique);
            if (replacement != null) {
                wanted.add(replacement);
            }
        }
        List<RenderTechnique> gone = getAll(choices, slot);
        gone.removeIf(technique -> technique != old && find(slot, technique) == null);
        choices.replace(slot, gone, wanted);
        choices.restore();
    }

    /** Computers that can't show a technique use this one instead, so that nobody has to go without it. */
    private static RenderTechnique createReplacement(RenderTechnique old, RenderTechnique next) {
        RenderTechnique result;
        if (next instanceof DeferredLighting || next instanceof ForwardPlusLighting) {
            return new ForwardLighting();
        } else if (next instanceof RayTracedAmbientOcclusion) {
            result = new GroundTruthAmbientOcclusion();
            if (old instanceof FastAmbientOcclusion || old instanceof GroundTruthAmbientOcclusion) {
                result = old;
            }
        } else if (next instanceof RayTracedReflections) {
            result = old instanceof PlanarReflections || old instanceof ScreenSpaceReflections ? old
                    : new ScreenSpaceReflections();
        } else {
            return null;
        }
        // One that is off would not replace anything.
        return result.isEnabled() ? result : null;
    }

    private static void keepValues(RenderTechnique from, RenderTechnique to) {
        if (from == null) {
            return;
        }
        if (from.hasOwnQuality()) {
            to.setQuality(from.getQuality());
        }
        if (from instanceof FogTechnique && to instanceof FogTechnique) {
            FogTechnique a = (FogTechnique) from;
            FogTechnique b = (FogTechnique) to;
            b.setColor(a.getColor());
            b.setAnisotropy(a.getAnisotropy());
            b.setSeaLevel(a.getSeaLevel());
        } else if (from instanceof LensBlur && to instanceof LensBlur) {
            LensBlur a = (LensBlur) from;
            LensBlur b = (LensBlur) to;
            b.setFocusDistance(a.getFocusDistance());
            b.setAutoFocus(a.isAutoFocus());
            b.setFocusPoint(a.getFocusPoint().x, a.getFocusPoint().y);
            b.setFocusTime(a.getFocusTime());
            b.setUnitsPerMeter(a.getUnitsPerMeter());
            b.setMaxRadius(a.getMaxRadius());
        } else if (from instanceof ShutterBlur && to instanceof ShutterBlur) {
            ((ShutterBlur) to).setMaxLength(((ShutterBlur) from).getMaxLength());
        } else if (from instanceof AdaptiveExposure && to instanceof AdaptiveExposure) {
            AdaptiveExposure a = (AdaptiveExposure) from;
            AdaptiveExposure b = (AdaptiveExposure) to;
            b.setLimits(a.getMinExposure(), a.getMaxExposure());
            b.setAdaptationTime(a.getDarkeningTime(), a.getBrighteningTime());
        } else if (from instanceof SubsurfaceTechnique && to instanceof SubsurfaceTechnique) {
            SubsurfaceTechnique a = (SubsurfaceTechnique) from;
            SubsurfaceTechnique b = (SubsurfaceTechnique) to;
            for (int i = 0; i < 8; i++) {
                b.setProfile(i, a.getProfile(i));
            }
        } else if (from instanceof ToneMapping && to instanceof ToneMapping) {
            ((ToneMapping) to).setDithered(((ToneMapping) from).isDithered());
        }
        // What has the same name means the same.
        Map<String, Value> old = new HashMap<>();
        getValues(from).forEach(value -> old.put(value.name, value));
        for (Value value : getValues(to)) {
            if (old.containsKey(value.name)) {
                value.setter.accept(old.get(value.name).get());
            }
        }
    }

    /** Tells whether a technique does something else if its quality changes. */
    static boolean hasQuality(RenderTechnique technique) {
        return !(technique instanceof AdaptiveExposure || technique instanceof CameraExposure
                || technique instanceof ColorGrading
                || technique instanceof ForwardLighting || technique instanceof DeferredLighting
                || technique instanceof RayTracedAmbientOcclusion || technique.getClass() == ToneMapping.class);
    }

    /** Tells whether a technique only sees what deferred lighting writes down about surfaces. */
    static boolean needsDeferredLighting(RenderSlot slot, RenderTechnique technique) {
        return slot == RenderSlots.REFLECTIONS || slot == RenderSlots.SUBSURFACE_SCATTERING
                || technique instanceof ScreenSpaceGlobalIllumination;
    }

    /** Returns what can fill the gaps of a technique in the same stage, or null. */
    static Class<? extends RenderTechnique> getHelper(RenderTechnique technique) {
        return technique instanceof PlanarReflections ? ScreenSpaceReflections.class
                : technique instanceof ProbeGlobalIllumination ? ScreenSpaceGlobalIllumination.class : null;
    }

    /** Returns the numbers that the user can change, in the order they are shown. */
    static List<Value> getValues(RenderTechnique technique) {
        List<Value> result = new ArrayList<>();
        if (technique instanceof FastAmbientOcclusion) {
            FastAmbientOcclusion of = (FastAmbientOcclusion) technique;
            result.add(new Value("Radius", of::getRadius, of::setRadius, TINY, Float.MAX_VALUE, 0.01));
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof GroundTruthAmbientOcclusion) {
            GroundTruthAmbientOcclusion of = (GroundTruthAmbientOcclusion) technique;
            result.add(new Value("Radius", of::getRadius, of::setRadius, TINY, Float.MAX_VALUE, 0.01));
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof RayTracedAmbientOcclusion) {
            RayTracedAmbientOcclusion of = (RayTracedAmbientOcclusion) technique;
            result.add(new Value("Radius", of::getRadius, of::setRadius, TINY, Float.MAX_VALUE, 0.01));
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof ProbeGlobalIllumination) {
            ProbeGlobalIllumination of = (ProbeGlobalIllumination) technique;
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, Float.MAX_VALUE, 0.01));
            result.add(new Value("Spacing", of::getSpacing, of::setSpacing, TINY, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof ScreenSpaceGlobalIllumination) {
            ScreenSpaceGlobalIllumination of = (ScreenSpaceGlobalIllumination) technique;
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, Float.MAX_VALUE, 0.01));
            result.add(new Value("Radius", of::getRadius, of::setRadius, TINY, Float.MAX_VALUE, 0.05));
            result.add(new Value("Thickness", of::getThickness, of::setThickness, TINY, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof SubsurfaceTechnique) {
            SubsurfaceTechnique of = (SubsurfaceTechnique) technique;
            result.add(new Value("Scale", of::getScale, of::setScale, TINY, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof ScreenSpaceReflections) {
            ScreenSpaceReflections of = (ScreenSpaceReflections) technique;
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, 1, 0.01));
            result.add(new Value("Max roughness", of::getMaxRoughness, of::setMaxRoughness, TINY, 1, 0.01));
        }
        if (technique instanceof PlanarReflections) {
            PlanarReflections of = (PlanarReflections) technique;
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, 1, 0.01));
            result.add(new Value("Max roughness", of::getMaxRoughness, of::setMaxRoughness, TINY, 1, 0.01));
        }
        if (technique instanceof RayTracedReflections) {
            RayTracedReflections of = (RayTracedReflections) technique;
            result.add(new Value("Intensity", of::getIntensity, of::setIntensity, 0, 1, 0.01));
            result.add(new Value("Max roughness", of::getMaxRoughness, of::setMaxRoughness, TINY, 1, 0.01));
        }
        if (technique instanceof FogTechnique) {
            FogTechnique of = (FogTechnique) technique;
            result.add(new Value("Density", of::getDensity, of::setDensity, 0, Float.MAX_VALUE, 0.001));
            result.add(new Value("Ground fog", of::getHeightFogDensity,
                    v -> of.setHeightFog(v, of.getHeightFogGround(), of.getHeightFogFalloff()),
                    0, Float.MAX_VALUE, 0.001));
            result.add(new Value("Ground height", of::getHeightFogGround,
                    v -> of.setHeightFog(of.getHeightFogDensity(), v, of.getHeightFogFalloff()),
                    -Float.MAX_VALUE, Float.MAX_VALUE, 0.05));
            result.add(new Value("Fades over", of::getHeightFogFalloff,
                    v -> of.setHeightFog(of.getHeightFogDensity(), of.getHeightFogGround(), v),
                    TINY, Float.MAX_VALUE, 0.05));
            result.add(new Value("Distance", of::getDistance, of::setDistance, TINY, Float.MAX_VALUE, 0.1));
        }
        if (technique instanceof Fxaa) {
            Fxaa of = (Fxaa) technique;
            result.add(new Value("Smoothing", of::getSmoothing, of::setSmoothing, 0, 1, 0.01));
        }
        if (technique instanceof LensBlur) {
            LensBlur of = (LensBlur) technique;
            result.add(new Value("F-stop", of::getFStop, of::setFStop, TINY, Float.MAX_VALUE, 0.01));
        }
        if (technique instanceof ShutterBlur) {
            ShutterBlur of = (ShutterBlur) technique;
            result.add(new Value("Exposure time", of::getExposureTime, of::setExposureTime, 0, Float.MAX_VALUE, 0.001));
        }
        if (technique instanceof AdaptiveExposure) {
            AdaptiveExposure of = (AdaptiveExposure) technique;
            result.add(new Value("Strength", of::getStrength, of::setStrength, 0, 1, 0.01));
        }
        if (technique instanceof CameraExposure) {
            CameraExposure of = (CameraExposure) technique;
            result.add(new Value("F-stop", of::getFStop, of::setFStop, TINY, Float.MAX_VALUE, 0.01));
            result.add(new Value("Exposure time", of::getExposureTime, of::setExposureTime, TINY, Float.MAX_VALUE, 0.001));
            result.add(new Value("ISO", of::getSensitivity, of::setSensitivity, TINY, Float.MAX_VALUE, 1));
            result.add(new Value("Neutral value", of::getNeutralValue, of::setNeutralValue, -24, 24, 0.05));
        }
        if (technique instanceof MipBloom) {
            MipBloom of = (MipBloom) technique;
            result.add(new Value("Glow intensity", of::getIntensity, of::setIntensity, 0, 1, 0.005));
            result.add(new Value("Spread", of::getSpread, of::setSpread, 0, 1, 0.01));
        }
        if (technique instanceof FftBloom) {
            FftBloom of = (FftBloom) technique;
            result.add(new Value("Glow intensity", of::getIntensity, of::setIntensity, 0, 1, 0.005));
            result.add(new Value("Glow radius", of::getRadius, of::setRadius, 0.05f, 1, 0.01));
            result.add(new Value("Streaks", of::getStreakStrength,
                    v -> of.setStreaks(of.getStreakCount(), v, of.getStreakRotation()), 0, 1, 0.01));
        }
        if (technique instanceof ThresholdBloom) {
            ThresholdBloom of = (ThresholdBloom) technique;
            result.add(new Value("Glow strength", of::getIntensity, of::setIntensity, 0, 100, 0.01));
            result.add(new Value("Threshold", of::getThreshold, of::setThreshold, 0, Float.MAX_VALUE, 0.01));
            result.add(new Value("Reach", of::getRadius, of::setRadius, 0.005f, 0.5f, 0.001));
        }
        if (technique instanceof LensFlares) {
            LensFlares of = (LensFlares) technique;
            result.add(new Value("Flare intensity", of::getIntensity, of::setIntensity, 0, 1, 0.001));
        }
        if (technique instanceof ToneMapping) {
            ToneMapping of = (ToneMapping) technique;
            result.add(new Value("Exposure (EV)", of::getExposure, of::setExposure, -32, 32, 0.01));
        }
        if (technique instanceof LocalToneMapping) {
            LocalToneMapping of = (LocalToneMapping) technique;
            result.add(new Value("Lift shadows", of::getShadows, of::setShadows, 0, 6, 0.02));
            result.add(new Value("Dim lights", of::getHighlights, of::setHighlights, 0, 6, 0.02));
        }
        if (technique instanceof Sharpening) {
            Sharpening of = (Sharpening) technique;
            result.add(new Value("Sharpness", of::getStrength, of::setStrength, 0, 1, 0.01));
        }
        if (technique instanceof LensEffects) {
            LensEffects of = (LensEffects) technique;
            result.add(new Value("Dark corners", of::getVignette, of::setVignette, 0, 0.95f, 0.01));
            result.add(new Value("Color fringes", of::getFringes, of::setFringes, 0, 0.02f, 0.0001));
            result.add(new Value("Grain", of::getGrain, of::setGrain, 0, 0.1f, 0.001));
        }
        if (technique instanceof CascadedSunShadows) {
            CascadedSunShadows of = (CascadedSunShadows) technique;
            result.add(new Value("Distance", of::getDistance, of::setDistance, TINY, Float.MAX_VALUE, 0.1));
            result.add(new Value("Sun angle", of::getSunAngle, of::setSunAngle, 0, 20, 0.02));
        }
        if (technique instanceof LampShadows) {
            LampShadows of = (LampShadows) technique;
            result.add(new Value("Lamp radius", of::getLampRadius, of::setLampRadius, 0, Float.MAX_VALUE, 0.005));
        }
        if (technique instanceof ColorGrading) {
            ColorGrading of = (ColorGrading) technique;
            result.add(new Value("Temperature", of::getTemperature, of::setTemperature, 2000, 15000, 20));
            result.add(new Value("Tint", of::getTint, of::setTint, -1, 1, 0.01));
            result.add(new Value("Contrast", of::getContrast, of::setContrast, 0.5f, 2, 0.01));
            result.add(new Value("Saturation", of::getSaturation, of::setSaturation, 0, 2, 0.01));
        }
        return result;
    }
}
