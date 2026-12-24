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
package jme3test.post;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.DirectionalLight;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.DepthOfField;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares all techniques for each part of the picture, in all qualities. The menu is made from
 * the {@link TechniqueCatalog}, like the settings of a game could be.
 */
public class TestTechniqueCatalog extends SimpleApplication implements ActionListener {

    private final TechniqueCatalog catalog = new TechniqueCatalog();
    private final List<RenderSlot> slots = new ArrayList<>();
    /** The names of the techniques, null for none. */
    private Map<RenderSlot, String> used = new HashMap<>();
    /** What was used before the last change, to look at both in turn. */
    private Map<RenderSlot, String> before = new HashMap<>();
    private Quality quality = Quality.MEDIUM;
    private Quality qualityBefore = Quality.MEDIUM;
    private int selected;
    private boolean paused;
    private FrameGraph graph;
    private NightStreet street;
    private BitmapText text;

    public static void main(String[] args) {
        new TestTechniqueCatalog().start();
    }

    @Override
    public void simpleInitApp() {
        street = new NightStreet(assetManager);
        rootNode.attachChild(street);
        viewPort.setBackgroundColor(NightStreet.SKY_COLOR);
        flyCam.setMoveSpeed(4f);
        cam.setFrustumPerspective(40f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 200f);
        cam.setLocation(new Vector3f(-0.5f, 1.35f, 3.6f));
        cam.lookAt(new Vector3f(0f, 1.3f, 0f), Vector3f.UNIT_Y);

        // These need to know something about the scene, so the catalog doesn't have them.
        DirectionalLight moon = (DirectionalLight) street.getLocalLightList().get(0);
        catalog.add(RenderSlots.SHADOWS, "Moon", () -> new CascadedSunShadows(moon));
        catalog.add(RenderSlots.SHADOWS, "Lamps", LampShadows::new);
        catalog.add(RenderSlots.DEPTH_OF_FIELD, "Lens", () -> {
            DepthOfField depthOfField = new DepthOfField();
            depthOfField.setFStop(0.5f);
            return depthOfField;
        });

        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        viewPort.setPipeline(graph);
        for (RenderSlot slot : graph.getSlots()) {
            if (!catalog.getChoices(slot).isEmpty()) {
                slots.add(slot);
            }
        }
        use(RenderSlots.TONE_MAPPING, "AgX");
        use(RenderSlots.ANTI_ALIASING, "Temporal");
        use(RenderSlots.BLOOM, "Soft");
        before = new HashMap<>(used);
        selected = slots.indexOf(RenderSlots.BLOOM);

        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("up", new KeyTrigger(KeyInput.KEY_UP));
        inputManager.addMapping("down", new KeyTrigger(KeyInput.KEY_DOWN));
        inputManager.addMapping("left", new KeyTrigger(KeyInput.KEY_LEFT));
        inputManager.addMapping("right", new KeyTrigger(KeyInput.KEY_RIGHT));
        inputManager.addMapping("quality", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("swap", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("pause", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addListener(this, "up", "down", "left", "right", "quality", "swap", "pause");
        updateText();
    }

    /** Uses a technique, or none if the name is null. */
    private void use(RenderSlot slot, String name) {
        if (name == null) {
            graph.setTechnique(slot, null);
        } else {
            catalog.find(slot, name).use(graph);
        }
        used.put(slot, name);
    }

    private void change(int step) {
        RenderSlot slot = slots.get(selected);
        List<String> names = new ArrayList<>();
        names.add(null);
        for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
            names.add(choice.getName());
        }
        remember();
        use(slot, names.get(Math.floorMod(names.indexOf(used.get(slot)) + step, names.size())));
    }

    private void remember() {
        before = new HashMap<>(used);
        qualityBefore = quality;
    }

    private void swap() {
        Map<RenderSlot, String> wanted = before;
        Quality wantedQuality = qualityBefore;
        remember();
        for (RenderSlot slot : slots) {
            String name = wanted.get(slot);
            if (name == null ? used.get(slot) != null : !name.equals(used.get(slot))) {
                use(slot, name);
            }
        }
        quality = wantedQuality;
        graph.setQuality(quality);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "up":
                selected = Math.floorMod(selected - 1, slots.size());
                break;
            case "down":
                selected = (selected + 1) % slots.size();
                break;
            case "left":
                change(-1);
                break;
            case "right":
                change(1);
                break;
            case "quality":
                remember();
                quality = Quality.values()[(quality.ordinal() + 1) % Quality.values().length];
                graph.setQuality(quality);
                break;
            case "swap":
                swap();
                break;
            default:
                paused = !paused;
                break;
        }
        updateText();
    }

    private void updateText() {
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < slots.size(); i++) {
            RenderSlot slot = slots.get(i);
            RenderTechnique technique = graph.getTechnique(slot);
            lines.append(i == selected ? "> " : "   ").append(slot).append(": ")
                    .append(used.get(slot) == null ? "-" : used.get(slot));
            if (technique != null && !technique.isSupported(renderer)) {
                lines.append(" (not on this computer)");
            }
            lines.append('\n');
        }
        text.setText(lines + "\nArrow keys: choose\n1: quality (" + quality + ")\n2: before and after\n"
                + "3: " + (paused ? "go on" : "pause"));
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (!paused) {
            street.update(tpf);
        }
    }
}
