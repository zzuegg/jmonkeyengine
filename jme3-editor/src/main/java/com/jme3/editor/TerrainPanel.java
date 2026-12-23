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
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.RadioGroup;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Adds terrains, chooses the brush that changes them, and shows their layers. */
final class TerrainPanel {

    private static final Logger LOGGER = Logger.getLogger(TerrainPanel.class.getName());

    /** Adds a terrain to the scene. */
    interface Adder {
        void add(int cells, float cell, TerrainShaper.Ground ground);
    }

    private final UiElement content = new UiElement("terrain-panel").css("flex-direction: column");
    /** What only the editor knows, which nobody has to undo. */
    private final PropertyPanel brushes = new PropertyPanel();
    /** What belongs to the scene. */
    private final PropertyPanel layers = new PropertyPanel();
    private final PropertyPanel maker = new PropertyPanel();
    private final SceneDocument document;
    private final AssetManager assetManager;
    private final TerrainBrush brush;
    private final Adder adder;
    private final BiConsumer<String, Exception> failure;
    private RadioGroup<TerrainShaper.Tool> tools = new RadioGroup<>(TerrainShaper.Tool.OFF);
    private RadioGroup<Integer> choice = new RadioGroup<>(0);
    private int cells = 256;
    private double cell = 1;
    private TerrainShaper.Ground ground = TerrainShaper.Ground.HILLS;
    /** What the rows are for. */
    private List<Object> shown;

    TerrainPanel(SceneDocument document, AssetLibrary library, TerrainBrush brush, Adder adder,
            BiConsumer<String, Exception> failure) {
        this.document = document;
        this.assetManager = library.getAssetManager();
        this.brush = brush;
        this.adder = adder;
        this.failure = failure;
        layers.setHistory(document.getHistory()).setAssets(library);
        content.add(brushes, layers, maker);
        describeMaker();
    }

    UiElement getContent() {
        return content;
    }

    void setEnabled(boolean enabled) {
        content.setEnabled(enabled);
    }

    /** Returns the terrain that was selected last, or else the first one, or null. */
    static TerrainGround find(SceneDocument document) {
        List<TerrainGround> all = document.getTerrains();
        List<Spatial> selected = document.getSelection().getItems();
        for (int i = selected.size() - 1; i >= 0; i--) {
            for (TerrainGround next : all) {
                if (next.getTerrain() == selected.get(i)) {
                    return next;
                }
            }
        }
        return all.isEmpty() ? null : all.get(0);
    }

    /** Shows other rows if there is something else to change. Call it once a frame. */
    void update() {
        TerrainGround now = find(document);
        boolean ready = now != null && TerrainLayers.isReady(now, document.getTerrains());
        boolean tooMany = !ready && now != null && TerrainLayers.hasTooMany(now);
        int count = ready ? TerrainLayers.count(now.getMaterial()) : 0;
        if (ready && brush.getLayer() >= count) {
            // It was removed, or the terrain is another one.
            brush.setLayer(count - 1);
        }
        boolean flat = ready && isFlat(now.getMaterial(), brush.getLayer());
        if (tools.getValue() != brush.getTool()) {
            tools.setValue(brush.getTool());
        }
        if (choice.getValue() != brush.getLayer()) {
            choice.setValue(brush.getLayer());
        }
        List<Object> state = Arrays.asList(now, ready ? now.getMaterial() : null, count, ready ? brush.getLayer() : 0, flat,
                tooMany);
        if (state.equals(shown)) {
            return;
        }
        shown = state;
        brushes.clear();
        layers.clear();
        if (now == null) {
            brush.setTool(TerrainShaper.Tool.OFF);
            return;
        }
        describeBrush();
        if (ready) {
            describeLayers(now, count);
        } else if (tooMany) {
            layers.section("Layers");
            note(layers, "This terrain has more than four layers. The brushes can shape it, but not paint it.");
        } else {
            layers.section("Layers");
            Button give = new Button("Give it layers");
            give.onClick(e -> {
                try {
                    TerrainLayers.use(now, TerrainLayers.prepare(now, assetManager), document);
                } catch (RuntimeException ex) {
                    failure.accept("The layers of this terrain can't be read", ex);
                }
            });
            note(layers, "This terrain can't be painted as it is. With layers, it gets a material of its own.");
            layers.row("", give);
        }
    }

    private static boolean isFlat(Material material, int layer) {
        return TerrainLayers.colorOf(material.getParamValue(TerrainLayers.picture(layer))) != null;
    }

    private void describeBrush() {
        brushes.section("Brush");
        tools = new RadioGroup<>(brush.getTool());
        for (TerrainShaper.Tool tool : TerrainShaper.Tool.values()) {
            tools.option(tool, tool.toString());
        }
        tools.addClass("segmented").css("flex-wrap: wrap");
        tools.onChange(brush::setTool);
        brushes.row("Tool", tools);
        brushes.number("Radius", brush::getRadius, brush::setRadius)
                .setRange(TerrainBrush.SMALLEST, TerrainBrush.LARGEST);
        brushes.number("Strength", brush::getStrength, brush::setStrength).setRange(0, 1).setStep(0.01);
        note(brushes, "Hold the left button on the terrain. Shift does the opposite: lower instead of raise, erase "
                + "instead of paint. Ctrl and the wheel change the radius.");
    }

    private void describeLayers(TerrainGround of, int count) {
        Material material = of.getMaterial();
        layers.section("Layers");
        choice = new RadioGroup<>(brush.getLayer());
        for (int i = 0; i < count; i++) {
            choice.option(i, String.valueOf(i + 1));
        }
        choice.addClass("segmented");
        choice.onChange(brush::setLayer);
        layers.row("Layer to paint", choice);
        int layer = brush.getLayer();
        picture(material, "Picture", TerrainLayers.picture(layer), () -> TerrainLayers.flat(ColorRGBA.Gray));
        if (isFlat(material, layer)) {
            ColorRGBA[] last = {ColorRGBA.Gray};
            layers.color("Color", () -> {
                ColorRGBA color = TerrainLayers.colorOf(material.getParamValue(TerrainLayers.picture(layer)));
                last[0] = color == null ? last[0] : color;
                return last[0];
            }, color -> material.setTexture(TerrainLayers.picture(layer), TerrainLayers.flat(color)));
        }
        picture(material, "Normal map", TerrainLayers.normals(layer), null);
        // From three sides, the scale is for one unit and not for the whole terrain.
        double size = TerrainLayers.isFromThreeSides(material, layer) ? Math.abs(of.getScale().x) : sizeOf(of);
        layers.number("Size", () -> size / number(material, TerrainLayers.scale(layer), 1),
                v -> material.setFloat(TerrainLayers.scale(layer), (float) (size / v))).setRange(0.001, 1e6);
        layers.number("Roughness", () -> number(material, TerrainLayers.roughness(layer), 0),
                v -> material.setFloat(TerrainLayers.roughness(layer), (float) v)).setRange(0, 1).setStep(0.01);
        Button add = new Button("Add a layer");
        add.setEnabled(count < TerrainLayers.MOST);
        add.onClick(e -> {
            brush.finish();
            TerrainLayers.change(of, document, true);
            brush.setLayer(count);
        });
        Button remove = new Button("Remove the last");
        remove.setEnabled(count > 1);
        remove.onClick(e -> {
            brush.finish();
            TerrainLayers.change(of, document, false);
        });
        layers.row("", new UiElement().css("flex-direction: row; gap: 4px").add(add, remove));
    }

    private static double sizeOf(TerrainGround of) {
        return (of.getSize() - 1) * (double) Math.abs(of.getScale().x);
    }

    /** Undoing can take away a value while its row is still there. */
    private static double number(Material material, String name, float usual) {
        Float value = material.getParamValue(name);
        return value == null || value == 0 && usual != 0 ? usual : value;
    }

    /**
     * Adds a row for a texture.
     *
     * @param nothing makes what is there if the user chooses no file, or null to have none
     */
    private void picture(Material material, String label, String name, Supplier<Texture> nothing) {
        // What is inside of the scene can't be loaded again, so all that were used are kept.
        Map<String, Texture> known = new HashMap<>();
        layers.asset(label, Asset.Kind.IMAGE, () -> {
            Texture texture = material.getParamValue(name);
            if (texture == null || TerrainLayers.colorOf(texture) != null) {
                known.put("", texture);
                return "";
            }
            String key = texture.getKey() == null ? label + " (no file)" : texture.getKey().getName();
            known.put(key, texture);
            return key;
        }, asset -> {
            Texture texture = known.get(asset);
            try {
                if (texture == null && !asset.isEmpty()) {
                    TextureKey key = new TextureKey(asset);
                    key.setGenerateMips(true);
                    texture = assetManager.loadTexture(key);
                    texture.setWrap(Texture.WrapMode.Repeat);
                } else if (texture == null && nothing != null) {
                    texture = nothing.get();
                }
            } catch (RuntimeException ex) {
                // A damaged file must not stop the editor. The field shows the old one again.
                LOGGER.log(Level.WARNING, "Cannot use the texture " + asset, ex);
                return;
            }
            if (texture == null) {
                material.clearParam(name);
            } else {
                material.setTexture(name, texture);
            }
        });
    }

    private void describeMaker() {
        maker.section("New terrain");
        Dropdown<Integer> squares = new Dropdown<>(List.of(64, 128, 256, 512, 1024), cells, n -> n + " x " + n);
        squares.onChange(value -> cells = value);
        maker.row("Squares", squares);
        maker.number("Size of each", () -> cell, v -> cell = v).setRange(0.01, 1000);
        maker.choice("Ground", () -> ground, value -> ground = value);
        Button add = new Button("Add");
        add.onClick(e -> adder.add(cells, (float) cell, ground));
        maker.row("", add);
    }

    private static void note(PropertyPanel panel, String text) {
        UiElement label = new Label(text).addClass("dim").css("white-space: normal");
        panel.row("", label);
    }
}
