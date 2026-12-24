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
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.FogTechnique;
import com.jme3.post.technique.HeightFog;
import com.jme3.post.technique.LensBlur;
import com.jme3.post.technique.LocalToneMapping;
import com.jme3.post.technique.ScreenSpaceGlobalIllumination;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.LocalReflections;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/** Chooses the techniques and effects of the frame graph that is saved with the scene. */
final class LightingPanel {

    /** The quality of one stage. */
    enum StageQuality {
        PICTURE("As the picture", null), LOW("Low", Quality.LOW), MEDIUM("Medium", Quality.MEDIUM),
        HIGH("High", Quality.HIGH), ULTRA("Ultra", Quality.ULTRA);

        private final String text;
        private final Quality quality;

        StageQuality(String text, Quality quality) {
            this.text = text;
            this.quality = quality;
        }

        static StageQuality of(RenderTechnique technique) {
            return technique.hasOwnQuality() ? values()[technique.getQuality().ordinal() + 1] : PICTURE;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static final String NONE = "None";
    private static final float TINY = 1e-6f;

    private final SceneDocument document;
    private final SceneLook look;
    private final Renderer renderer;
    private final PropertyPanel panel = new PropertyPanel();
    private final TechniqueStages stages = new TechniqueStages();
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
            LensBlur focus = ((FrameGraph) now).getTechnique(LensBlur.class);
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
        panel.choice("Picture quality", g::getQuality, g::setQuality);
        // The stage for smooth edges makes the picture large again.
        panel.number("Resolution in %", () -> g.getRenderScale() * 100.0, v -> g.setRenderScale((float) (v / 100)))
                .setRange(25, 200).setDecimals(0).setStep(1);
        stage("Technique", RenderSlots.LIGHTING);
        stage("Ambient occlusion", RenderSlots.AMBIENT_OCCLUSION);
        helper("Near things too", RenderSlots.GLOBAL_ILLUMINATION, stage("Bounced light",
                RenderSlots.GLOBAL_ILLUMINATION), ScreenSpaceGlobalIllumination::new);
        helper("Other surfaces too", RenderSlots.REFLECTIONS, stage("Reflections", RenderSlots.REFLECTIONS),
                ScreenSpaceReflections::new);
        describe(effect("Room reflections", RenderSlots.LOCAL_REFLECTIONS, LocalReflections.class,
                LocalReflections::new));
        stage("Skin and wax", RenderSlots.SUBSURFACE_SCATTERING);
        effect("Decals", RenderSlots.DECALS, DecalTechnique.class, DecalTechnique::new);

        panel.section("Shadows");
        CascadedSunShadows sun = effect("Sun", RenderSlots.SHADOWS, CascadedSunShadows.class,
                look::createSunShadows);
        if (sun != null) {
            details(() -> chooseSun(sun));
        }
        describe(sun);
        describe(effect("Lamps", RenderSlots.SHADOWS, LampShadows.class, LampShadows::new));

        panel.section("Air");
        RenderTechnique fog = stage("Fog and beams", RenderSlots.VOLUMETRICS);
        if (fog instanceof FogTechnique) {
            details(() -> panel.color("Color", ((FogTechnique) fog)::getColor, ((FogTechnique) fog)::setColor));
        }
        if (fog instanceof HeightFog) {
            details(() -> panel.choice("Beams", ((HeightFog) fog)::getShafts, ((HeightFog) fog)::setShafts));
        }

        panel.section("Camera");
        stage("Exposure", RenderSlots.EXPOSURE);
        RenderTechnique blur = stage("Depth of field", RenderSlots.DEPTH_OF_FIELD);
        if (blur instanceof LensBlur) {
            details(() -> describeFocus((LensBlur) blur));
        }
        stage("Motion blur", RenderSlots.MOTION_BLUR);
        stage("Glow", RenderSlots.BLOOM);
        stage("Lens flares", RenderSlots.LENS_FLARES);

        panel.section("Picture");
        RenderTechnique tones = stage("Tone curve", RenderSlots.TONE_MAPPING);
        if (tones instanceof LocalToneMapping) {
            details(() -> panel.choice("Curve shape", ((ToneMapping) tones)::getCurve,
                    ((ToneMapping) tones)::setCurve));
        }
        describe(effect("Color grading", RenderSlots.COLOR_GRADING, ColorGrading.class, ColorGrading::new));
        stage("Smooth edges", RenderSlots.ANTI_ALIASING);
        stage("Sharpening", RenderSlots.SHARPENING);
        stage("Lens and film", RenderSlots.LENS_EFFECTS);
        List<String> others = new ArrayList<>();
        for (RenderTechnique technique : choices.getWanted()) {
            if (!described.contains(technique) && !SceneSky.isPartOf(technique)) {
                others.add(technique.getClass().getSimpleName());
            }
        }
        if (!others.isEmpty()) {
            panel.section("Other techniques");
            note("These are in the scene too, and stay as they are: " + String.join(", ", others) + ".");
        }
    }

    /**
     * Adds the choice between the techniques of a stage, and what can be set for the chosen one.
     *
     * @return the technique that is used, or null
     */
    private RenderTechnique stage(String name, RenderSlot slot) {
        FrameGraph g = graph;
        RenderTechnique main = stages.getMain(choices, slot);
        if (main != null) {
            described.add(main);
        }
        RenderTechnique now = main != null && main.isEnabled() ? main : null;
        TechniqueCatalog.Choice chosen = stages.find(slot, now);
        List<String> options = new ArrayList<>();
        // The picture would have no light, or colors that no screen can show.
        if (slot != RenderSlots.LIGHTING && slot != RenderSlots.TONE_MAPPING || now == null) {
            options.add(NONE);
        }
        stages.getCatalog().getChoices(slot).forEach(choice -> options.add(choice.getName()));
        String text = now == null ? NONE : chosen != null ? chosen.getName() : now.getClass().getSimpleName();
        if (!options.contains(text)) {
            options.add(text);
        }
        Dropdown<String> choice = new Dropdown<>(options, text, option -> option);
        choice.onChange(next -> {
            TechniqueCatalog.Choice wanted = stages.getCatalog().find(slot, next);
            if (!next.equals(text) && (wanted != null || next.equals(NONE))) {
                change(name, () -> stages.use(g, slot, wanted));
            }
        });
        panel.row(name, choice);
        if (now != null && !now.isSupported(renderer)) {
            RenderTechnique instead = choices.getReplacement(now, renderer);
            TechniqueCatalog.Choice other = stages.find(slot, instead);
            hint(instead == null ? "This computer can't show it."
                    : "This computer shows \"" + (other == null ? instead.getClass().getSimpleName() : other.getName())
                    + "\" instead.");
        }
        if (now != null && TechniqueStages.needsDeferredLighting(slot, now)
                && !(stages.getMain(choices, RenderSlots.LIGHTING) instanceof DeferredLighting)) {
            hint("It needs deferred lighting.");
        }
        describe(now);
        return now;
    }

    /** Adds a switch for what fills the gaps of a technique. */
    private <T extends RenderTechnique> void helper(String name, RenderSlot slot, RenderTechnique main,
            Supplier<T> maker) {
        Class<? extends RenderTechnique> type = main == null ? null : TechniqueStages.getHelper(main);
        if (type != null) {
            effect(name, slot, type.asSubclass(RenderTechnique.class), maker::get);
        }
    }

    /** Adds the quality and the numbers of a technique. */
    private void describe(RenderTechnique technique) {
        if (technique != null) {
            details(() -> describeValues(technique));
        }
    }

    /** Moves the names of the rows that are added to the right, so that they are seen to belong to the one above. */
    private void details(Runnable rows) {
        List<UiElement> sections = panel.getElements();
        List<UiElement> parts = sections.get(sections.size() - 1).getElements();
        UiElement body = parts.get(parts.size() - 1);
        int before = body.getElements().size();
        rows.run();
        List<UiElement> all = body.getElements();
        for (UiElement row : all.subList(before, all.size())) {
            row.getElements().get(0).css("padding-left: 12px");
        }
    }

    private void describeValues(RenderTechnique technique) {
        // A fallback should look the same, so it follows as long as it has the same values.
        List<RenderTechnique> fallbacks = choices.getFallbacks(technique);
        if (TechniqueStages.hasQuality(technique)) {
            List<RenderTechnique> all = new ArrayList<>(fallbacks);
            all.removeIf(other -> StageQuality.of(other) != StageQuality.of(technique));
            all.add(technique);
            panel.choice("Quality", () -> StageQuality.of(technique),
                    next -> all.forEach(one -> one.setQuality(next.quality)));
        }
        for (TechniqueStages.Value value : TechniqueStages.getValues(technique)) {
            List<TechniqueStages.Value> all = new ArrayList<>();
            for (RenderTechnique fallback : fallbacks) {
                for (TechniqueStages.Value other : TechniqueStages.getValues(fallback)) {
                    if (other.getName().equals(value.getName()) && other.get() == value.get()) {
                        all.add(other);
                    }
                }
            }
            all.add(value);
            panel.number(value.getName(), value::get, next -> all.forEach(one -> one.set(next)))
                    .setStep(value.getStep()).setDecimals(value.getStep() < 0.005 ? 4 : 3);
        }
    }

    private void describeFocus(LensBlur focus) {
        panel.flag("Automatic focus", focus::isAutoFocus, focus::setAutoFocus);
        if (!focus.isAutoFocus()) {
            panel.number("Focus distance", focus::getFocusDistance, v -> {
                // It switches automatic focus off, but undo can get here after that is on again.
                boolean auto = focus.isAutoFocus();
                focus.setFocusDistance((float) Math.max(TINY, v));
                focus.setAutoFocus(auto);
            });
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

    private void hint(String text) {
        panel.row("", new Label(text).addClass("quiet"));
    }

    private void note(String text) {
        panel.add(new Label(text).addClass("dim").css("padding: 10px 14px; white-space: normal"));
    }
}
