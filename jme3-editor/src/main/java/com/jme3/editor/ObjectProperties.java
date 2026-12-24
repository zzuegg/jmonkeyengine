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
import com.jme3.asset.ModelKey;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalLayers;
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.light.ProbeArea;
import com.jme3.light.SphereProbeArea;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector4f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shows and changes the properties of what is selected.
 */
final class ObjectProperties {

    /** More than this would take seconds to list. */

    private static final Logger LOGGER = Logger.getLogger(ObjectProperties.class.getName());

    private final SceneDocument document;
    private final SceneCommands commands;
    private Consumer<List<LightProbe>> baker;
    private final MaterialFiles materialFiles;
    private final Map<Decal, Map<List<Integer>, Vector4f>> grids = new WeakHashMap<>();
    private final Mirrors mirrors = new Mirrors();
    private Consumer<Material> editor;
    private Consumer<List<Spatial>> materialSaver;
    private Runnable fileSaver;
    private final AssetManager assetManager;
    private final PropertyPanel panel = new PropertyPanel();
    private final Label empty = new Label("Select something in the view or in the hierarchy.");
    /** Parameters that a material does not use yet, but the user wants to change. */
    private final Map<Material, Set<String>> opened = new WeakHashMap<>();
    private long shown;

    ObjectProperties(SceneDocument document, AssetLibrary library, SceneCommands commands,
            MaterialFiles materialFiles) {
        this.document = document;
        this.commands = commands;
        this.materialFiles = materialFiles;
        assetManager = library.getAssetManager();
        panel.setHistory(document.getHistory()).setAssets(library);
        empty.addClass("dim").css("padding: 14px; white-space: normal");
    }

    /** Sets what bakes light probes. */
    void setBaker(Consumer<List<LightProbe>> baker) {
        this.baker = baker;
    }

    /** Sets what begins to edit the file of a material, what makes a new material file for objects, and what saves the material files that were edited. */
    void setMaterialSaver(Consumer<Material> editor, Consumer<List<Spatial>> creator, Runnable saver) {
        this.editor = editor;
        materialSaver = creator;
        fileSaver = saver;
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Fills the panel again if something else has to be shown. Call it once a frame. */
    void update() {
        long now = state();
        if (now == shown) {
            return;
        }
        shown = now;
        List<Spatial> items = document.getSelection().getItems();
        panel.clear();
        if (items.isEmpty()) {
            panel.add(empty);
        } else {
            panel.each(items, this::describe);
        }
    }

    /** Changes when there are other rows, and not when only a value is different. */
    private long state() {
        // A sun under a sky has no color of its own.
        long hash = 17 + System.identityHashCode(SceneSky.sunOf(document.getRoot()));
        for (Spatial item : document.getSelection().getItems()) {
            hash = hash * 31 + System.identityHashCode(item);
            hash = hash * 31 + item.getNumControls();
            hash = hash * 31 + (Mirrors.isShown(document.getShownLighting()) ? 1 : 0);
            Material material = Materials.of(item);
            if (material != null) {
                hash = hash * 31 + System.identityHashCode(material);
                hash = hash * 31 + (material.getAssetName() == null ? 0 : material.getAssetName().hashCode());
                hash = hash * 31 + (!materialFiles.isEdited(material) ? 0 : materialFiles.isChanged(material) ? 2 : 1);
                for (MatParam param : material.getParams()) {
                    // The order of the parameters can change.
                    hash += param.getName().hashCode() * 131L;
                }
                hash = hash * 31 + opened.getOrDefault(material, Set.of()).hashCode();
            }
            for (String key : item.getUserDataKeys()) {
                hash += key.hashCode() * 31L;
            }
        }
        return hash;
    }

    private void describe(Spatial item) {
        if (item instanceof LightHandle) {
            light((LightHandle) item);
        } else {
            spatial(item);
        }
    }

    // -------------------------------------------------------------- objects

    private void spatial(Spatial s) {
        boolean single = document.getSelection().getItems().size() == 1;
        panel.section(s.getClass().getSimpleName());
        boolean unnamed = s.getName() == null;
        panel.text("Name", () -> s.getName() == null ? "" : s.getName(),
                v -> s.setName(unnamed && v.isEmpty() ? null : v));
        if (single && s instanceof AssetLinkNode) {
            for (ModelKey key : ((AssetLinkNode) s).getAssetLoaderKeys()) {
                panel.row("Linked file", new Label(key.getName()));
            }
            Button own = new Button("Make own copy");
            own.onClick(e -> commands.unlink());
            panel.row("", own);
        } else if (single && SceneDocument.isSealed(s)) {
            hint("The parts inside can't be changed here.");
        }
        panel.section("Transform");
        panel.vector("Position", 0.02, s::getLocalTranslation, s::setLocalTranslation);
        panel.rotation("Rotation", s::getLocalRotation, s::setLocalRotation);
        panel.vector("Scale", 0.01, s::getLocalScale, s::setLocalScale);
        panel.section("Rendering");
        panel.choice("Culling", s::getLocalCullHint, s::setCullHint);
        panel.choice("Shadows", s::getLocalShadowMode, (ShadowMode mode) -> s.setShadowMode(mode));
        panel.choice("Bucket", s::getLocalQueueBucket, (Bucket bucket) -> s.setQueueBucket(bucket));
        if (Mirrors.isPossible(s)) {
            panel.flag("Flat mirror", () -> Mirrors.isMirror(s), v -> mirrors.set(s, v));
            if (single && Mirrors.isMirror(s) && !Mirrors.isShown(document.getShownLighting())) {
                hint("To see it, choose \"Flat mirrors\" for the reflections in the panel \"Lighting\".");
            }
        }
        if (s instanceof Geometry) {
            geometry((Geometry) s, single);
        } else if (s instanceof Decal) {
            decal((Decal) s);
        }
        material(s, single);
        userData(s, single);
        if (single && s.getNumControls() > 0) {
            panel.section("Controls");
            for (int i = 0; i < s.getNumControls(); i++) {
                panel.row(String.valueOf(i + 1), new Label(s.getControl(i).getClass().getSimpleName()));
            }
        }
    }

    private void hint(String text) {
        panel.row("", new Label(text).addClass("dim").css("white-space: normal"));
    }

    private void geometry(Geometry g, boolean single) {
        Mesh mesh = g.getMesh();
        if (single && mesh != null) {
            panel.section("Mesh");
            panel.row("Triangles", new Label(String.format("%,d", mesh.getTriangleCount())));
            panel.row("Vertices", new Label(String.format("%,d", mesh.getVertexCount())));
        }
    }

    private void decal(Decal d) {
        panel.section("Projection");
        panel.vector("Size", 0.01, d::getSize, v -> d.setSize(positive(v.x), positive(v.y), positive(v.z)));
        panel.color("Color", d::getColor, d::setColor);
        // The picture can be one of several in the same file.
        panel.number("Columns", () -> columns(d), v -> grid(d, (int) v, rows(d))).setRange(1, 64).setDecimals(0).setStep(0.1);
        panel.number("Rows", () -> rows(d), v -> grid(d, columns(d), (int) v)).setRange(1, 64).setDecimals(0).setStep(0.1);
        panel.number("Picture", () -> index(d) + 1, v -> picture(d, (int) v - 1))
                .setRange(1, 64 * 64).setDecimals(0).setStep(0.1);
        panel.number("Order", d::getSortOrder, v -> d.setSortOrder((int) v)).setDecimals(0).setStep(0.1);
        panel.number("Layer", d::getLayer, v -> d.setLayer((int) v)).setRange(0, DecalLayers.COUNT - 1).setDecimals(0).setStep(0.1);
        // Each one stops at the other, because undo only brings back one of them.
        panel.number("Fades from", () -> Math.toDegrees(d.getFadeStartAngle()), v -> {
            float start = (float) Math.toRadians(v);
            float end = d.getFadeEndAngle();
            d.setAngleFade(start < end ? start : Math.max(0, end - 0.01f), end);
        }).setRange(0, 180).setDecimals(1);
        panel.number("Hidden from", () -> Math.toDegrees(d.getFadeEndAngle()), v -> {
            float start = d.getFadeStartAngle();
            float end = (float) Math.toRadians(v);
            d.setAngleFade(start, end > start ? end : Math.min(FastMath.PI, start + 0.01f));
        }).setRange(0, 180).setDecimals(1);
        panel.number("Visible up to", d::getMaxDistance, v -> d.setMaxDistance((float) Math.max(0, v)));
    }

    private static float positive(float size) {
        // Files can have smaller ones than anybody would choose.
        return size > 0 ? size : 0.001f;
    }

    private static int columns(Decal d) {
        return Math.max(1, Math.round(1 / Math.abs(d.getAtlasRect().z)));
    }

    private static int rows(Decal d) {
        return Math.max(1, Math.round(1 / Math.abs(d.getAtlasRect().w)));
    }

    /** Counted from the upper left. */
    private static int index(Decal d) {
        int column = Math.round(d.getAtlasRect().x * columns(d));
        int row = rows(d) - 1 - Math.round(d.getAtlasRect().y * rows(d));
        return Math.max(0, row * columns(d) + column);
    }

    /** Divides the file in another way. Going back to one that was there before also brings back its picture. */
    private void grid(Decal d, int columns, int rows) {
        Map<List<Integer>, Vector4f> before = grids.computeIfAbsent(d, key -> new HashMap<>());
        remember(d, before);
        Vector4f known = before.get(List.of(columns, rows));
        if (known != null) {
            d.setAtlasRect(known.x, known.y, known.z, known.w);
        } else {
            tile(d, columns, rows, index(d));
        }
    }

    /** Chooses a picture. Undo also brings back parts of the file that are not a picture of the grid. */
    private void picture(Decal d, int index) {
        Map<List<Integer>, Vector4f> before = grids.computeIfAbsent(d, key -> new HashMap<>());
        remember(d, before);
        Vector4f known = before.get(List.of(columns(d), rows(d), index));
        if (known != null) {
            d.setAtlasRect(known.x, known.y, known.z, known.w);
        } else {
            tile(d, columns(d), rows(d), index);
        }
    }

    private static void remember(Decal d, Map<List<Integer>, Vector4f> before) {
        Vector4f part = d.getAtlasRect().clone();
        before.put(List.of(columns(d), rows(d)), part);
        before.put(List.of(columns(d), rows(d), index(d)), part);
    }

    private static void tile(Decal d, int columns, int rows, int index) {
        d.setAtlasTile(columns, rows, Math.max(0, Math.min(columns * rows - 1, index)));
    }

    private void material(Spatial item, boolean single) {
        Material material = Materials.of(item);
        if (material == null) {
            return;
        }
        boolean linked = material.getAssetName() != null;
        panel.section("Material");
        // The material that was in the scene before can't be loaded again, so it is kept.
        Material[] own = {linked ? null : material};
        panel.asset("Material file", Asset.Kind.MATERIAL, () -> {
            Material now = Materials.of(item);
            if (now.getAssetName() == null) {
                own[0] = now;
                return "";
            }
            return now.getAssetName();
        }, name -> {
            if (name.isEmpty()) {
                Materials.set(item, own[0] == null ? copyOf(Materials.of(item)) : own[0]);
            } else {
                load(item, name);
            }
        });
        boolean edited = linked && materialFiles.isEdited(material);
        if (single && edited) {
            hint("Everything that uses this file changes with it.");
            if (materialFiles.isChanged(material)) {
                Button save = new Button("Save the file");
                save.onClick(e -> fileSaver.run());
                panel.row("", save);
            }
        } else if (single && linked) {
            if (materialFiles.canEdit(material)) {
                Button edit = new Button("Edit the file");
                edit.onClick(e -> editor.accept(material));
                panel.row("Comes from a file", edit);
            }
            // The engine always takes the file, so changes of this object alone would be gone after saving.
            Button copy = new Button("Edit a copy");
            copy.onClick(e -> {
                Material before = Materials.of(item);
                Material after = copyOf(before);
                document.getHistory().run("copy material", () -> Materials.set(item, after), () -> Materials.set(item, before));
            });
            panel.row(materialFiles.canEdit(material) ? "" : "Comes from a file", copy);
            return;
        }
        if (single && !linked) {
            Button create = new Button("Make a material file");
            create.onClick(e -> materialSaver.accept(List.of(item)));
            panel.row("", create);
        }
        if (!linked || edited) {
            MaterialProperties parameters = new MaterialProperties(panel, assetManager, document.getHistory(), opened);
            parameters.show(materialFiles.shownFor(material), single);
        }
    }

    private static Material copyOf(Material material) {
        Material copy = material.clone();
        copy.setKey(null);
        return copy;
    }

    private void load(Spatial item, String name) {
        try {
            Materials.set(item, assetManager.loadMaterial(name));
        } catch (RuntimeException ex) {
            // A damaged file must not stop the editor. The field shows the old one again.
            LOGGER.log(Level.WARNING, "Cannot use the material " + name, ex);
        }
    }

    private void userData(Spatial s, boolean single) {
        List<String> keys = new ArrayList<>();
        for (String key : s.getUserDataKeys()) {
            Object value = s.getUserData(key);
            if (value instanceof String || value instanceof Boolean || value instanceof Number) {
                keys.add(key);
            }
        }
        if (keys.isEmpty() && !single) {
            return;
        }
        keys.sort(null);
        panel.section("User data");
        for (String key : keys) {
            Object value = s.getUserData(key);
            if (value instanceof String) {
                panel.text(key, () -> valueOf(s, key, (String) value), v -> s.setUserData(key, v));
            } else if (value instanceof Boolean) {
                panel.flag(key, () -> valueOf(s, key, (Boolean) value), v -> s.setUserData(key, v));
            } else if (value instanceof Integer) {
                panel.number(key, () -> valueOf(s, key, (Integer) value), v -> s.setUserData(key, (int) v)).setDecimals(0);
            } else if (value instanceof Long) {
                // A field can't hold all digits of very large ones.
                long first = (Long) value;
                panel.number(key, () -> valueOf(s, key, (Long) value),
                        v -> s.setUserData(key, v == (double) first ? first : (long) v)).setDecimals(0);
            } else if (value instanceof Short) {
                panel.number(key, () -> valueOf(s, key, (Short) value), v -> s.setUserData(key, (short) v))
                        .setRange(Short.MIN_VALUE, Short.MAX_VALUE).setDecimals(0);
            } else if (value instanceof Byte) {
                panel.number(key, () -> valueOf(s, key, (Byte) value), v -> s.setUserData(key, (byte) v))
                        .setRange(Byte.MIN_VALUE, Byte.MAX_VALUE).setDecimals(0);
            } else if (value instanceof Float) {
                panel.number(key, () -> valueOf(s, key, (Float) value), v -> s.setUserData(key, (float) v));
            } else if (value instanceof Double) {
                panel.number(key, () -> valueOf(s, key, (Double) value), v -> s.setUserData(key, v));
            }
        }
        if (single) {
            userDataEditor(s, keys);
        }
    }

    /** Returns a value, or the one before it was taken away until the panel is made again. */
    @SuppressWarnings("unchecked")
    private static <T> T valueOf(Spatial s, String key, T before) {
        Object value = s.getUserData(key);
        return before.getClass().isInstance(value) ? (T) value : before;
    }

    /** Lets the user add values, with which games find out what something is for, and take them away. */
    private void userDataEditor(Spatial s, List<String> keys) {
        TextField name = new TextField("");
        name.setPlaceholder("Name");
        panel.row("New value", name);
        UiElement kinds = new UiElement().css("flex-direction: row; gap: 4px");
        kinds.add(adder(s, name, "Text", ""), adder(s, name, "Number", 0.0), adder(s, name, "Switch", true));
        panel.row("", kinds);
        if (!keys.isEmpty()) {
            String title = "Choose...";
            List<String> names = new ArrayList<>(keys);
            names.add(0, title);
            Dropdown<String> remove = new Dropdown<>(names, title, key -> key);
            remove.onChange(key -> {
                Object value = s.getUserData(key);
                if (value != null) {
                    document.getHistory().run("remove " + key, () -> s.setUserData(key, null),
                            () -> s.setUserData(key, value));
                }
            });
            panel.row("Remove value", remove);
        }
    }

    private Button adder(Spatial s, TextField name, String title, Object value) {
        Button button = new Button(title);
        button.onClick(e -> {
            String key = name.getValue().trim();
            if (!key.isEmpty() && s.getUserData(key) == null) {
                document.getHistory().run("add " + key, () -> s.setUserData(key, value),
                        () -> s.setUserData(key, null));
            }
        });
        return button;
    }

    // --------------------------------------------------------------- lights

    private void light(LightHandle handle) {
        Light light = handle.getLight();
        panel.section(LightHandle.describe(light));
        panel.text("Name", handle::getName, handle::setName);
        panel.flag("Enabled", light::isEnabled, light::setEnabled);
        if (light == SceneSky.sunOf(document.getRoot())) {
            hint("The sky gives it its color, and it moves the sun in the sky. At night with a moon, it is the light "
                    + "of the moon, which you turn in the panel Lighting.");
        } else if (!(light instanceof LightProbe)) {
            // Lights can be brighter than white, which a color field can't show.
            panel.color("Color", handle::getHue, handle::setHue);
            panel.number("Brightness", handle::getBrightness, v -> handle.setBrightness(positive(v))).setStep(0.02);
        }
        if (handle.hasPlace()) {
            panel.vector("Position", 0.02, handle::getLocalTranslation, handle::setLocalTranslation);
        }
        if (light instanceof DirectionalLight || light instanceof SpotLight || light instanceof AreaLight) {
            panel.rotation("Rotation", handle::getLocalRotation, handle::setLocalRotation);
        }
        if (light instanceof PointLight) {
            PointLight point = (PointLight) light;
            panel.number("Radius", point::getRadius, v -> point.setRadius(positive(v))).setStep(0.05);
        } else if (light instanceof SpotLight) {
            SpotLight spot = (SpotLight) light;
            panel.number("Range", spot::getSpotRange, v -> spot.setSpotRange(positive(v))).setStep(0.05);
            panel.number("Inner angle", () -> spot.getSpotInnerAngle() * FastMath.RAD_TO_DEG,
                    v -> spot.setSpotInnerAngle(angle(v))).setStep(0.2);
            panel.number("Outer angle", () -> spot.getSpotOuterAngle() * FastMath.RAD_TO_DEG,
                    v -> spot.setSpotOuterAngle(angle(v))).setStep(0.2);
        } else if (light instanceof AreaLight) {
            AreaLight area = (AreaLight) light;
            panel.choice("Shape", area::getShape, area::setShape);
            panel.number("Width", area::getWidth, v -> area.setSize(Math.max(0.01f, (float) v), area.getHeight()))
                    .setStep(0.01);
            panel.number("Height", area::getHeight, v -> area.setSize(area.getWidth(), Math.max(0.01f, (float) v)))
                    .setStep(0.01);
            panel.number("Range", area::getRange, v -> area.setRange(positive(v))).setStep(0.05);
            panel.flag("Two-sided", area::isTwoSided, area::setTwoSided);
        } else if (light instanceof LightProbe) {
            LightProbe probe = (LightProbe) light;
            ProbeArea area = probe.getArea();
            Button bake = new Button("Look at the scene again");
            bake.onClick(e -> baker.accept(List.of(probe)));
            panel.row("", bake);
            if (area instanceof SphereProbeArea) {
                panel.number("Radius", area::getRadius, v -> area.setRadius(positive(v))).setStep(0.05);
            } else if (area instanceof OrientedBoxProbeArea) {
                OrientedBoxProbeArea box = (OrientedBoxProbeArea) area;
                panel.vector("Extent", 0.02, box::getExtent, box::setExtent);
            }
        }
        if (light instanceof AmbientLight) {
            hint("Shines equally on everything.");
        }
    }

    private static float positive(double value) {
        return (float) Math.max(0, value);
    }

    /** Angles are measured from the middle, and the engine only takes those below a right angle. */
    private static float angle(double degrees) {
        return (float) Math.max(0, Math.min(89, degrees)) * FastMath.DEG_TO_RAD;
    }
}
