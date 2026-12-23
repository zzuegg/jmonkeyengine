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
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.ui.UiElement;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetField;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Adds grass and other plants to a terrain, and changes where and how they grow. */
final class PlantPanel {

    private static final Logger LOGGER = Logger.getLogger(PlantPanel.class.getName());

    private final PropertyPanel panel = new PropertyPanel();
    private final SceneDocument document;
    private final AssetLibrary library;
    private final AssetManager assetManager;
    private final RenderManager renderManager;
    /** Loads a model as a link to its file, or tells the user why not and returns null. */
    private final Function<String, Spatial> loader;
    /** Tells the user something. */
    private final Consumer<String> messages;
    private VegetationType chosen;
    /** What the rows are for. */
    private List<Object> shown;

    PlantPanel(SceneDocument document, AssetLibrary library, RenderManager renderManager, Function<String, Spatial> loader,
            Consumer<String> messages) {
        this.document = document;
        this.library = library;
        this.assetManager = library.getAssetManager();
        this.renderManager = renderManager;
        this.loader = loader;
        this.messages = messages;
        panel.setHistory(document.getHistory()).setAssets(library);
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Shows other rows if there is something else to change. Call it once a frame. */
    void update() {
        Vegetation selected = findSelected();
        TerrainGround ground = selected == null ? TerrainPanel.find(document) : groundOf(selected);
        Vegetation plants = selected != null ? selected : ground == null ? null : Plants.of(ground, document);
        List<VegetationType> types = plants == null ? List.of() : plants.getTypes();
        if (chosen == null || !types.contains(chosen)) {
            chosen = types.isEmpty() ? null : types.get(types.size() - 1);
        }
        int layers = ground != null && TerrainLayers.isReady(ground, document.getTerrains())
                ? TerrainLayers.count(ground.getMaterial()) : 0;
        List<Object> state = Arrays.asList(ground, plants, types, chosen, layers,
                chosen == null ? 0 : Plants.getLayer(chosen, plants.getTerrain()),
                isTurned(ground), chosen == null ? null : chosen.getImpostor());
        if (state.equals(shown)) {
            return;
        }
        shown = state;
        panel.clear();
        panel.section("Plants");
        if (ground == null && plants == null) {
            note("Plants grow on a terrain. Add one in the panel Terrain.");
            return;
        }
        if (ground != null) {
            describeAdding(ground, plants, types);
        }
        if (chosen != null) {
            if (types.size() > 1) {
                Dropdown<VegetationType> choice = new Dropdown<>(types, chosen, VegetationType::getName);
                choice.onChange(type -> chosen = type);
                panel.row("Show", choice);
            }
            describe(plants, chosen, layers);
        }
    }

    /** Returns the plants that were selected last, or null. */
    private Vegetation findSelected() {
        List<Spatial> items = document.getSelection().getItems();
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i) instanceof Vegetation && document.getPlants().contains(items.get(i))) {
                return (Vegetation) items.get(i);
            }
        }
        return null;
    }

    /** Returns the terrain of plants, or null if they grow on something that only a game knows. */
    private TerrainGround groundOf(Vegetation plants) {
        for (TerrainGround next : document.getTerrains()) {
            if (next.getTerrain() == plants.getTerrain()) {
                return next;
            }
        }
        return null;
    }

    private static boolean isTurned(TerrainGround ground) {
        return ground != null && !ground.getTerrain().getWorldRotation().isIdentity();
    }

    private void describeAdding(TerrainGround ground, Vegetation plants, List<VegetationType> types) {
        if (isTurned(ground)) {
            note("This terrain is turned. Plants don't turn with it, so they stand in the wrong places.");
        }
        Button grass = new Button("Add grass");
        grass.onClick(e -> add(ground, plants, Plants.createGrass(assetManager, unique("Grass", types))));
        panel.row("", grass);
        AssetField model = new AssetField(library, Asset.Kind.MODEL, "");
        model.onChange(name -> {
            if (!name.isEmpty()) {
                addModel(ground, plants, name, types);
                // An empty field again, because the next one can be the same.
                shown = null;
            }
        });
        panel.row("Add a model", model);
    }

    private void add(TerrainGround ground, Vegetation plants, VegetationType type) {
        if (Plants.add(ground, plants, type, document, assetManager)) {
            chosen = type;
        } else {
            messages.accept("This scene is only a terrain. Plants need a scene with the terrain in it.");
        }
    }

    private void addModel(TerrainGround ground, Vegetation plants, String name, List<VegetationType> types) {
        Spatial model = loader.apply(name);
        if (model == null) {
            return;
        }
        boolean[] visible = new boolean[1];
        model.depthFirstTraversal(part -> visible[0] |= part instanceof Geometry && ((Geometry) part).getMesh() != null
                && ((Geometry) part).getTriangleCount() > 0);
        if (visible[0]) {
            VegetationType type = Plants.create(model, unique(model.getName(), types));
            try {
                Plants.check(type, assetManager);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Cannot use " + name + " as a plant", ex);
                messages.accept(name + " can't be used as a plant.");
                return;
            }
            add(ground, plants, type);
        } else {
            messages.accept("There is nothing to see in " + name + ".");
        }
    }

    /** The name also decides where each plant stands, so no two may have the same. */
    private static String unique(String name, List<VegetationType> types) {
        List<String> names = new ArrayList<>();
        types.forEach(type -> names.add(type.getName()));
        String result = name;
        for (int i = 2; names.contains(result); i++) {
            result = name + " " + i;
        }
        return result;
    }

    private void describe(Vegetation plants, VegetationType type, int layers) {
        panel.section(type.getName());
        int layer = Plants.getLayer(type, plants.getTerrain());
        if (layers > 0 || layer != Plants.EVERYWHERE) {
            List<Integer> places = new ArrayList<>(List.of(Plants.EVERYWHERE));
            for (int i = 0; i < Math.max(layers, layer + 1); i++) {
                places.add(i);
            }
            if (layer == Plants.OTHER) {
                places.add(layer);
            }
            Dropdown<Integer> choice = new Dropdown<>(places, layer, i -> i == Plants.EVERYWHERE ? "Everywhere"
                    : i == Plants.OTHER ? "As the game says" : "Layer " + (i + 1));
            choice.onChange(next -> {
                if (next != Plants.OTHER) {
                    Plants.moveToLayer(plants, type, next, document);
                }
            });
            panel.row("Grows on", choice);
        }
        if (Plants.isGrass(type)) {
            panel.number("Height", () -> Plants.getGrassHeight(type), changing(plants, v -> Plants.setGrass(type,
                    assetManager, (float) v, Plants.getGrassColor(type), Plants.getDistance(type)))).setRange(0.05, 10);
            panel.color("Color", () -> Plants.getGrassColor(type), color -> {
                Plants.setGrass(type, assetManager, Plants.getGrassHeight(type), color, Plants.getDistance(type));
                plants.refresh();
            });
        }
        panel.number("Density", type::getDensity, changing(plants, v -> type.setDensity((float) v)))
                .setRange(0.0001, 30);
        panel.number("Smallest size", type::getMinScale,
                changing(plants, v -> type.setScale((float) Math.min(v, type.getMaxScale()), type.getMaxScale())))
                .setRange(0.01, 100);
        panel.number("Largest size", type::getMaxScale,
                changing(plants, v -> type.setScale(type.getMinScale(), (float) Math.max(v, type.getMinScale()))))
                .setRange(0.01, 100);
        panel.number("Steepest slope", () -> Math.toDegrees(type.getMaxSlope()), changing(plants, v ->
                type.setSlopeRange(type.getMinSlope(), (float) Math.toRadians(v), type.getSlopeFade()))).setRange(0, 90);
        panel.number("Size of groups", type::getPatchSize,
                changing(plants, v -> type.setPatches((float) v, type.getPatchCoverage()))).setRange(0, 10000);
        panel.number("Covered by groups", type::getPatchCoverage,
                changing(plants, v -> type.setPatches(type.getPatchSize(), (float) v))).setRange(0, 1).setStep(0.01);
        panel.number("Depth in ground", type::getSinkDepth, changing(plants, v -> type.setSinkDepth((float) v)))
                .setRange(0, 100);
        panel.number("Bends in wind", type::getBend,
                changing(plants, v -> type.setWindResponse((float) v, type.getSway(), type.getFlutter()))).setRange(0, 2);
        // Searching for grass that is farther away would take all the time.
        distance(plants, type, "Seen from", () -> Plants.getDistance(type), Plants.isGrass(type) ? 1000 : 5000,
                (distances, factor) -> {
                    for (int i = 0; i < distances.length; i++) {
                        distances[i] *= factor;
                    }
                });
        boolean pictures = type.getImpostor() != null;
        if (pictures && type.getNumModels() > 0) {
            distance(plants, type, "Models up to", () -> Plants.getModelDistance(type), 5000, (distances, factor) -> {
                // The pictures have to begin somewhere.
                double most = distances[distances.length - 1] * 0.9 / distances[distances.length - 2];
                for (int i = 0; i < distances.length - 1; i++) {
                    distances[i] *= Math.min(factor, most);
                }
            });
        }
        if (type.getNumModels() > 0 && !Plants.isGrass(type)) {
            Button far = new Button(pictures ? "No flat pictures" : "Flat pictures far away");
            far.onClick(e -> {
                if (pictures) {
                    Plants.removePictures(plants, type, document);
                } else {
                    addPictures(plants, type);
                }
            });
            panel.row("", far);
        }
        Button remove = new Button("Remove these plants");
        remove.onClick(e -> Plants.remove(plants, type, document));
        panel.row("", remove);
        note("The density is how many there are on one square unit. With 0 as the size of groups, they stand everywhere. Games have to give the plants a camera, see the README.");
    }

    private void addPictures(Vegetation plants, VegetationType type) {
        try {
            Plants.addPictures(plants, type, Plants.bake(type, assetManager, renderManager), document);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Cannot take pictures of " + type.getName(), ex);
            messages.accept("The pictures of " + type.getName() + " can't be made.");
        }
    }

    /** Changes distances by a factor. */
    private interface Stretch {
        void apply(float[] distances, double factor);
    }

    /** Adds a row for a distance that others depend on. Undoing brings back all of them, exactly as they were. */
    private void distance(Vegetation plants, VegetationType type, String name, DoubleSupplier getter, double most,
            Stretch stretch) {
        NumberField field = new NumberField(getter.getAsDouble());
        History history = document.getHistory();
        AtomicReference<List<Float>> first = new AtomicReference<>();
        Consumer<List<Float>> setter = distances -> {
            float[] values = new float[distances.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = distances.get(i);
            }
            Plants.setDistances(type, values);
            plants.refresh();
        };
        Consumer<List<Float>> change = next -> {
            List<Float> before = distances(type);
            first.compareAndSet(null, before);
            setter.accept(next);
            history.changed(name, field, before, distances(type), setter);
        };
        field.bind(getter::getAsDouble, value -> {
            float[] next = Plants.getDistances(type);
            stretch.apply(next, value / getter.getAsDouble());
            change.accept(list(next));
        });
        Runnable finish = () -> {
            first.set(null);
            history.finish();
        };
        field.onFinish(finish);
        field.onCancel(() -> {
            if (first.get() != null) {
                change.accept(first.get());
            }
        });
        field.on(EventType.POINTER_CANCEL, e -> finish.run());
        field.on(EventType.POINTER_UP, e -> finish.run());
        field.on(EventType.BLUR, e -> finish.run());
        field.setRange(5, most);
        panel.row(name, field);
    }

    private static List<Float> distances(VegetationType type) {
        return list(Plants.getDistances(type));
    }

    /** Unlike arrays, lists with the same values are equal. */
    private static List<Float> list(float[] values) {
        List<Float> result = new ArrayList<>();
        for (float value : values) {
            result.add(value);
        }
        return result;
    }

    private static DoubleConsumer changing(Vegetation plants, DoubleConsumer setter) {
        return value -> {
            setter.accept(value);
            plants.refresh();
        };
    }

    private void note(String text) {
        UiElement label = new Label(text).addClass("dim").css("white-space: normal");
        panel.row("", label);
    }
}
