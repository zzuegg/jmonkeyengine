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
import com.jme3.asset.TextureKey;
import com.jme3.collision.CollisionResult;
import com.jme3.decal.Decal;
import com.jme3.editor.SceneFiles.Loaded;
import com.jme3.editor.SceneFiles.SceneFileException;
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.UiState;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetBrowser;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.DockPane;
import com.jme3.ui.editor.DockPane.Side;
import com.jme3.ui.editor.SceneSelector;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.editor.TransformGizmo;
import com.jme3.ui.editor.TransformGizmo.Mode;
import com.jme3.ui.editor.ViewGizmo;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.game.WorldMarkers;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.FileDialog;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Menu;
import com.jme3.ui.widget.MenuBar;
import com.jme3.ui.widget.MessageBox;
import com.jme3.ui.widget.MessageKind;
import com.jme3.ui.widget.Notifications;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.ScrollPane;
import com.jme3.ui.widget.StatusBar;
import com.jme3.ui.widget.TabPane.Tab;
import com.jme3.ui.widget.Toolbar;
import com.jme3.ui.widget.Tooltip;
import com.jme3.ui.widget.TreeView;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The window of the editor: its panels, its menus, and what they do.
 */
final class EditorWindow {

    private static final Logger LOGGER = Logger.getLogger(EditorWindow.class.getName());
    private static final long AUTOSAVE_NANOS = 120_000_000_000L;
    /** How far away empty nodes are shown. */
    private static final float EMPTY_RANGE = 80;
    private static final String[] MODELS = {"j3o", "gltf", "glb", "obj", "scene"};

    /** One for all jars, because their classes can need each other. */
    private static final class GameClasses extends URLClassLoader {
        private GameClasses(ClassLoader parent) {
            super(new URL[0], parent);
        }

        @Override
        protected void addURL(URL url) {
            super.addURL(url);
        }
    }

    private final SceneEditor app;
    private final UiRoot screen;
    private final AssetManager assetManager;
    private final SceneFiles files;
    /** The root that the tree has shown last. */
    private Spatial shownRoot;
    private final SceneDocument document = new SceneDocument();
    private final SceneCommands commands;
    private final AssetLibrary library;
    private final AssetBrowser browser;
    private final ObjectProperties properties;
    private final SceneView view;
    private final TransformGizmo gizmo;
    private final RadioGroup<Mode> modes = new RadioGroup<>(Mode.MOVE);
    private final SceneLook look;
    private final WorldMarkers markers;
    private final Map<Spatial, WorldMarkers.Marker> shownMarkers = new IdentityHashMap<>();
    private final TreeView<Spatial> tree;
    private final DockPane dock = new DockPane();
    private final StatusBar status = new StatusBar();
    private final Label counts = new Label("");
    private final Label studioNote = new Label("Studio light: the scene has no lights of its own");
    private final Notifications messages = new Notifications();
    private final List<UiAction> needSelection = new ArrayList<>();
    private final GameClasses gameClasses = new GameClasses(getClass().getClassLoader());
    private final AssetFolders folders;
    private final ScenePlayer player;
    private final UiInput input;
    private final AnimationPanel animation;
    private final MaterialFiles materialFiles;
    private final LightingPanel lighting;
    private final ProbeBaker baker;
    private final SkyPanel sky;
    private final Tab lightingTab;
    private final TerrainBrush brush;
    private final TerrainPanel terrain;
    private final Tab terrainTab;
    private final PlantPanel plants;
    private final Tab plantTab;
    private final SceneSelector selector;
    private final Label playNote = new Label("This is a copy that moves. F5 goes back to the scene.");
    private final Label brushNote = new Label("");
    private final List<UiAction> needPlaying = new ArrayList<>();
    /** The file that is open, or null if it was never saved. */
    private Path file;
    private long autosaved = System.nanoTime();
    /** The automatic backup of the scene that is open, or null if there is none yet. */
    private Path ownBackup;
    private final UiAction asLinks = new UiAction("Insert models as links", () -> { }).checkable(true);
    private final UiAction showEmpty = new UiAction("Empty nodes", () -> { }).checkable(true);
    private final UiAction showNames = new UiAction("Names of empty nodes", () -> { }).checkable(false);
    private String title;

    EditorWindow(SceneEditor app, UiState ui) {
        this.app = app;
        screen = ui.getScreen();
        input = ui.getInput();
        ui.getContext().addStyleSheet("com/jme3/editor/editor.jss");
        assetManager = app.getAssetManager();
        files = new SceneFiles(assetManager);
        folders = new AssetFolders(assetManager);
        player = new ScenePlayer(document, files);
        commands = new SceneCommands(document, assetManager);
        RenderManager renderManager = app.getRenderManager();
        materialFiles = new MaterialFiles(assetManager, folders);
        library = new AssetLibrary(assetManager, renderManager, folders::list);
        browser = new AssetBrowser(library).setFilter(asset -> asset.getKind() != Asset.Kind.OTHER);
        browser.onOpen(this::openAsset);
        properties = new ObjectProperties(document, library, commands, materialFiles);
        properties.setMaterialSaver(this::editMaterialFile, this::createMaterialFile, this::saveMaterialFiles);

        view = new SceneView(renderManager, document.getStage(), 1);
        look = new SceneLook(document, view.getViewPort(), renderManager, assetManager,
                () -> StudioSky.createProbe(renderManager, assetManager),
                world -> StudioSky.see(world, renderManager, assetManager));
        lighting = new LightingPanel(document, look, app.getRenderer());
        sky = new SkyPanel(document, look, assetManager, app.getRenderer());
        baker = new ProbeBaker(document, files, renderManager, assetManager, look.getSky()::createForProbes);
        properties.setBaker(this::bake);
        gizmo = new TransformGizmo(view.getCamera());
        gizmo.setHistory(document.getHistory());
        markers = new WorldMarkers(view.getCamera());
        animation = new AnimationPanel(player, this::finishTyping, this::stopPlaying, this::fail);
        selector = new SceneSelector(view, document.getSelection());
        brush = new TerrainBrush(view, document);
        terrain = new TerrainPanel(document, library, brush, (cells, cell, ground) -> {
            stopPlaying();
            check(commands.addTerrain(cells, cell, ground));
            // The camera can be inside of a hill.
            document.updateGeometry();
            focus();
        }, this::fail);
        terrainTab = new Tab("Terrain", new ScrollPane(terrain.getContent()).css("flex: 1"));
        plants = new PlantPanel(document, library, renderManager, this::loadPlant,
                text -> messages.show(MessageKind.WARNING, "Not added", text));
        plantTab = new Tab("Plants", plants.getPanel().scrolling());
        fillView();

        tree = new TreeView<>(document::childrenOf, item -> item.getName() == null ? "(no name)" : item.getName());
        tree.setIcons(EditorWindow::iconOf).setMover(commands.new Mover());
        tree.setParents(item -> SceneDocument.parentOf(item, document.getRoot()));
        tree.onSelect(document.getSelection()::set);
        tree.getList().setMultiple(true);

        dock.css("flex: 1; padding: 4px");
        dock.dock("Scene", view, Side.CENTER, 1);
        Tab assets = dock.dock("Assets", browser, Side.BOTTOM, 0.27f);
        dock.dock(new Tab("Animation", animation), assets.getPane(), Side.CENTER, 1);
        assets.getPane().choose(assets);
        dock.dock("Hierarchy", tree, Side.LEFT, 0.17f);
        Tab details = dock.dock("Properties", properties.getPanel().scrolling(), Side.RIGHT, 0.24f);
        lightingTab = new Tab("Lighting", new ScrollPane(new UiElement("lighting-panel").css("flex-direction: column")
                .add(sky.getPanel(), lighting.getPanel())).css("flex: 1"));
        dock.dock(lightingTab, details.getPane(), Side.CENTER, 1);
        dock.dock(terrainTab, details.getPane(), Side.CENTER, 1);
        dock.dock(plantTab, details.getPane(), Side.CENTER, 1);
        details.getPane().choose(details);
        screen.css("background: var(--background)");
        MenuBar menus = new MenuBar();
        Toolbar tools = new Toolbar();
        addActions(ui, menus, tools);
        screen.add(menus, tools, dock, status.add(counts), messages);
        status.setText("Hold the right button and use W A S D to fly. Drag models from the assets into the scene.");

        document.onSelect(items -> selected());
        document.onChange(this::sceneChanged);
        sceneChanged();
        selected();
    }

    private void fillView() {
        modes.option(Mode.MOVE, "Move").option(Mode.ROTATE, "Rotate").option(Mode.SCALE, "Scale");
        modes.addClass("segmented").css("position: absolute; left: 10px; top: 10px");
        studioNote.addClass("studio-note");
        playNote.addClass("play-note").setShown(false);
        brushNote.addClass("play-note").setShown(false);
        view.on(EventType.DRAG_OVER, e -> {
            if (canDrop(e.getDragData())) {
                e.consume();
            }
        });
        view.on(EventType.DROP, this::drop);
        view.add(selector.setResolver(document::selectable), markers, gizmo,
                brush, new ViewGizmo(view), modes, studioNote, playNote, brushNote);
    }

    private static String iconOf(Spatial item) {
        if (item instanceof LightHandle) {
            return "light";
        } else if (item instanceof TerrainQuad || item instanceof Vegetation) {
            return "cube";
        } else if (SceneDocument.isSealed(item)) {
            return "link";
        }
        return item instanceof Decal ? "image" : item instanceof Node ? "folder" : "cube";
    }

    // -------------------------------------------------------------- actions

    private void addActions(UiState ui, MenuBar menus, Toolbar tools) {
        UiAction create = action(ui, "New scene", "file", "ctrl+n", () -> unlessModified(this::startScene));
        UiAction open = action(ui, "Open...", "folder", "ctrl+o", () -> unlessModified(this::chooseScene));
        UiAction save = freeAction(ui, "Save", "save", "ctrl+s", () -> save(() -> { }));
        UiAction saveAs = action(ui, "Save as...", null, "ctrl+shift+s", () -> saveAs(() -> { }));
        UiAction undo = document.getHistory().getUndoAction();
        UiAction redo = document.getHistory().getRedoAction();
        ui.getInput().addAction(undo);
        ui.getInput().addAction(redo);
        // Or else nobody could see what is undone.
        undo.addListener(this::stopPlaying);
        UiAction playAction = freeAction(ui, "Play the scene", "play", "f5", this::togglePlaying);
        UiAction pause = freeAction(ui, "Pause", "pause", "f6", () -> player.setPaused(!player.isPaused()));
        UiAction stop = freeAction(ui, "Stop playing", "stop", "shift+f5", this::stopPlaying);
        needPlaying.addAll(List.of(pause, stop));
        needPlaying.forEach(action -> action.setEnabled(false));
        UiAction copy = forSelection(action(ui, "Duplicate", "copy", "ctrl+d", commands::duplicate));
        UiAction delete = forSelection(action(ui, "Delete", "trash", "delete", commands::delete));
        UiAction toClipboard = forSelection(action(ui, "Copy", null, "ctrl+c", commands::copy));
        UiAction cut = forSelection(action(ui, "Cut", null, "ctrl+x", () -> {
            commands.copy();
            commands.delete();
        }));
        UiAction paste = action(ui, "Paste", null, "ctrl+v", () -> check(commands.paste()));
        UiAction putDown = forSelection(action(ui, "Put on what is below", null, "end", commands::putDown));
        UiAction group = forSelection(action(ui, "Group", null, "ctrl+g", () -> check(commands.group())));
        UiAction parent = forSelection(action(ui, "Select parent", null, "p", this::selectParent));
        UiAction focus = freeAction(ui, "Show selection", "search", "f", this::focus);
        UiAction move = action(ui, "Move", null, "w", () -> chooseMode(Mode.MOVE));
        UiAction rotate = action(ui, "Rotate", null, "e", () -> chooseMode(Mode.ROTATE));
        freeAction(ui, "Put the brush away", null, "escape", () -> brush.setTool(TerrainShaper.Tool.OFF));
        UiAction scale = action(ui, "Scale", null, "r", () -> chooseMode(Mode.SCALE));

        menus.addMenu("File", new Menu().add(create).add(open).addSeparator().add(save).add(saveAs).addSeparator()
                .add("Asset folder...", () -> unlessModified(() -> chooseFolder(this::startScene)))
                .add("Add another asset folder...", this::addFolder)
                .add("Add classes of the game...", this::chooseJar).addSeparator()
                .add("Quit", this::quit));
        menus.addMenu("Edit", new Menu().add(undo).add(redo).addSeparator().add(cut).add(toClipboard)
                .add(paste).add(copy).add(delete).addSeparator().add(group).add(parent).add(putDown).addSeparator().add(move).add(rotate).add(scale));
        menus.addMenu("Add", new Menu()
                .add("Empty node", () -> check(commands.add(new Node("Node"), place())))
                .addMenu("Shape", new Menu()
                        .add("Box", () -> addShape("Box", new Box(0.5f, 0.5f, 0.5f)))
                        .add("Rounded box", () -> addShape("Rounded box", RoundedBox.make(0.06f, 4)))
                        .add("Sphere", () -> addShape("Sphere", new Sphere(32, 48, 0.5f)))
                        .add("Cylinder", () -> addShape("Cylinder", new Cylinder(2, 48, 0.5f, 1, true)))
                        .add("Floor", () -> addShape("Floor", new Box(5, 0.05f, 5))))
                .add("Decal", this::addDecal)
                .add("Sky", () -> {
                    stopPlaying();
                    finishTyping();
                    lightingTab.getPane().choose(lightingTab);
                    sky.add();
                })
                .add("Terrain...", () -> terrainTab.getPane().choose(terrainTab))
                .add("Plants...", () -> plantTab.getPane().choose(plantTab))
                .addMenu("Light", new Menu()
                        .add("Sun", () -> commands.addLight(sun()))
                        .add("Point", () -> commands.addLight(new PointLight(above(), ColorRGBA.White.mult(3), 10)))
                        .add("Spot", () -> commands.addLight(spot()))
                        .add("Area", () -> commands.addLight(area()))
                        .add("Ambient", () -> commands.addLight(
                                new AmbientLight(new ColorRGBA(0.3f, 0.32f, 0.36f, 1))))
                        .add("Light probe", this::addProbe)
                        .addSeparator().add("Bake all light probes", this::bakeAll))
                .addSeparator().add(asLinks));

        UiAction modern = new UiAction("Modern lighting", () -> look.setModern(!look.isModern())).checkable(true);
        UiAction grid = new UiAction("Grid", () -> { }).checkable(true);
        grid.addListener(() -> look.setGridShown(grid.isChecked()));
        UiAction studio = new UiAction("Light scenes without lights", () -> { }).checkable(true);
        studio.addListener(() -> look.setStudio(studio.isChecked()));
        UiAction local = new UiAction("Handles along the object", () -> { }).checkable(false);
        local.addListener(() -> gizmo.setLocal(local.isChecked()));
        showEmpty.addListener(this::showMarkers);
        showNames.addListener(this::showMarkers);
        String layout = dock.save();
        menus.addMenu("View", new Menu().add(focus).addSeparator().add(playAction).add(pause).add(stop).addSeparator().add(modern).add(studio).add(grid)
                .add(showEmpty).add(showNames)
                .add(local)
                .addSeparator().add("Reset panels", () -> resetLayout(layout)));
        tools.add(open).add(save).addSeparator().add(undo).add(redo).addSeparator().add(copy).add(delete)
                .addSeparator().add(focus).addSeparator().add(playAction).add(pause).add(stop);
    }

    /** Creates an action that works on the scene itself, so it ends playing. */
    private UiAction action(UiState ui, String text, String icon, String keys, Runnable command) {
        return freeAction(ui, text, icon, keys, () -> {
            stopPlaying();
            brush.finish();
            command.run();
        });
    }

    private static UiAction freeAction(UiState ui, String text, String icon, String keys, Runnable command) {
        UiAction action = new UiAction(text, command).shortcut(keys);
        if (icon != null) {
            action.icon(icon);
        }
        ui.getInput().addAction(action);
        return action;
    }

    private void chooseMode(Mode mode) {
        brush.setTool(TerrainShaper.Tool.OFF);
        modes.setValue(mode);
    }

    private UiAction forSelection(UiAction action) {
        needSelection.add(action);
        return action;
    }

    private void resetLayout(String layout) {
        List<Tab> tabs = new ArrayList<>();
        dock.groups().forEach(group -> tabs.addAll(group.getTabs()));
        dock.restore(layout, name -> tabs.stream().filter(tab -> tab.getTitle().equals(name)).map(Tab::getContent)
                .findFirst().orElse(null));
    }

    // --------------------------------------------------------------- adding

    /** Tells the user why nothing was added. */
    private void check(boolean done) {
        if (!done) {
            messages.show(MessageKind.WARNING, "Nothing can be added here",
                    "This file holds a single object. Make a new scene, and drag the file into it.");
        }
    }

    private void addShape(String name, Mesh mesh) {
        check(commands.addShape(name, mesh, place()));
    }

    /** Where new parts go: on the point that the camera turns around. */
    private Vector3f place() {
        return view.getCenter();
    }

    private void editMaterialFile(Material material) {
        try {
            materialFiles.edit(material);
        } catch (IOException | RuntimeException ex) {
            fail("The material file can't be read", ex);
        }
    }

    private void saveMaterialFiles() {
        try {
            finishTyping();
            Map<String, Exception> failures = materialFiles.save();
            refreshAssets();
            if (failures.isEmpty()) {
                messages.show(MessageKind.SUCCESS, "Saved", "The material file is saved.");
            } else {
                offerDiscard(failures, () -> { });
            }
        } catch (RuntimeException ex) {
            fail("The material was not saved", ex);
        }
    }

    /** Tells which material files were not saved, and lets the user give up what was changed in them. */
    private void offerDiscard(Map<String, Exception> failures, Runnable next) {
        StringBuilder text = new StringBuilder();
        failures.forEach((name, ex) -> {
            LOGGER.log(Level.WARNING, "Cannot save " + name, ex);
            text.append(text.length() == 0 ? "" : "\n\n").append(name).append(": ").append(ex.getMessage());
        });
        new MessageBox(MessageKind.ERROR, failures.size() == 1 ? "A material file was not saved"
                : "Material files were not saved", text.toString())
                .option("Discard my changes to " + (failures.size() == 1 ? "it" : "them"), () -> {
                    try {
                        for (String name : failures.keySet()) {
                            materialFiles.discard(name);
                        }
                    } catch (IOException | RuntimeException ex) {
                        fail("The file can't be read", ex);
                        return;
                    }
                    next.run();
                }).cancel("Keep editing").openModal(screen);
    }

    /** Asks for a name, writes the material of some objects there, and lets them use the file. */
    private void createMaterialFile(List<Spatial> targets) {
        stopPlaying();
        if (folders.isEmpty()) {
            chooseFolder(() -> createMaterialFile(targets));
            return;
        }
        Path materials = folders.getFirst().resolve("Materials");
        new FileDialog(FileDialog.Mode.SAVE, Files.isDirectory(materials) ? materials : folders.getFirst())
                .filter("Materials", "j3m").setFileName(targets.get(0).getName() + MaterialFiles.ENDING)
                .onChoose(chosen -> {
                    String given = chosen.get(0).getFileName().toString();
                    Path target = chosen.get(0).resolveSibling(
                            given.endsWith(MaterialFiles.ENDING) ? given : given + MaterialFiles.ENDING);
                    String name = nameOf(target);
                    if (name != null) {
                        writeMaterial(targets, name, target);
                    }
                }).openModal(screen);
    }

    void writeMaterial(List<? extends Spatial> targets, String name, Path target) {
        try {
            finishTyping();
            if (isUsed(name)) {
                messages.show(MessageKind.WARNING, "Not saved", "Other objects of the scene use " + name
                        + ". Edit that file, or choose another name.");
                return;
            }
            Material before = Materials.of(targets.get(0));
            Material after = materialFiles.create(name, target, before);
            document.getHistory().run("make a material file", () -> targets.forEach(item -> Materials.set(item, after)),
                    () -> targets.forEach(item -> Materials.set(item, before)));
            refreshAssets();
            messages.show(MessageKind.SUCCESS, "Saved", name);
        } catch (IOException | RuntimeException ex) {
            fail("The material was not saved", ex);
        }
    }

    private boolean isUsed(String material) {
        boolean[] used = new boolean[1];
        document.getRoot().depthFirstTraversal(part -> {
            Material of = Materials.of(part);
            used[0] |= of != null && material.equals(of.getAssetName());
        });
        return used[0];
    }

    private void refreshAssets() {
        library.refresh();
        browser.refresh();
    }

    private void bakeAll() {
        stopPlaying();
        List<LightProbe> probes = new ArrayList<>();
        for (LightHandle handle : document.getHandles()) {
            if (handle.getLight() instanceof LightProbe) {
                probes.add((LightProbe) handle.getLight());
            }
        }
        if (probes.isEmpty()) {
            messages.show(MessageKind.INFO, "Light probes", "The scene has none.");
        } else {
            bake(probes);
        }
    }

    private void bake(List<LightProbe> probes) {
        try {
            finishTyping();
            baker.bake(probes);
        } catch (IOException | RuntimeException | Error ex) {
            fail("The light probes can't be baked", ex);
        }
    }

    private void addProbe() {
        stopPlaying();
        try {
            finishTyping();
            commands.addLight(baker.create(above(), 10));
        } catch (IOException | RuntimeException | Error ex) {
            fail("The light probe can't be baked", ex);
        }
    }

    private Vector3f above() {
        return view.getCenter().addLocal(0, 2, 0);
    }

    private static Light sun() {
        return new DirectionalLight(new Vector3f(0.7f, -1, -0.3f).normalizeLocal(), ColorRGBA.White.mult(2));
    }

    private Light spot() {
        return new SpotLight(above(), new Vector3f(0, -1, 0), 15, ColorRGBA.White.mult(5), 20 * FastMath.DEG_TO_RAD,
                30 * FastMath.DEG_TO_RAD);
    }

    private Light area() {
        AreaLight light = new AreaLight(AreaLight.Shape.Rectangle, 1, 1);
        light.setPosition(above());
        light.setDirection(new Vector3f(0, -1, 0), Vector3f.UNIT_Z);
        light.setColor(ColorRGBA.White.mult(5));
        return light;
    }

    private static boolean canDrop(Object data) {
        return data instanceof Asset && (((Asset) data).getKind() == Asset.Kind.MODEL
                || ((Asset) data).getKind() == Asset.Kind.MATERIAL || ((Asset) data).getKind() == Asset.Kind.IMAGE);
    }

    private void drop(PointerEvent e) {
        if (!canDrop(e.getDragData())) {
            return;
        }
        e.consume();
        // Or else it would land on the copy.
        stopPlaying();
        document.updateGeometry();
        Asset asset = (Asset) e.getDragData();
        if (asset.getKind() == Asset.Kind.MODEL) {
            Vector3f point = view.pickPoint(e);
            insert(asset.getName(), point == null ? place() : point);
        } else if (asset.getKind() == Asset.Kind.IMAGE) {
            Material material = pictureMaterial(asset.getName());
            if (material != null) {
                addDecal(asset.getName(), material, view.getRay(e));
            }
        } else {
            Material material = loadMaterial(asset.getName());
            Geometry hit = view.pick(e);
            if (material != null && Materials.isForDecals(material)) {
                addDecal(asset.getName(), material, view.getRay(e));
            } else if (material != null && hit != null && document.selectable(hit) == hit) {
                paint(hit, asset.getName());
            }
        }
    }

    private Material loadMaterial(String name) {
        try {
            return assetManager.loadMaterial(name);
        } catch (RuntimeException ex) {
            fail("The material can't be used", ex);
            return null;
        }
    }

    /** Makes a material for decals that shows a picture. */
    private Material pictureMaterial(String name) {
        try {
            TextureKey key = new TextureKey(name);
            key.setGenerateMips(true);
            Material material = new Material(assetManager, Decal.MATERIAL);
            material.setTexture("ColorMap", assetManager.loadTexture(key));
            return material;
        } catch (RuntimeException ex) {
            fail("The picture can't be used", ex);
            return null;
        }
    }

    /** Adds a decal without a picture on what is in the middle of the view. */
    private void addDecal() {
        stopPlaying();
        Camera camera = view.getCamera();
        addDecal("Decal", new Material(assetManager, Decal.MATERIAL),
                new Ray(camera.getLocation().clone(), camera.getDirection()));
    }

    /**
     * Adds a decal to the first surface that a ray hits.
     *
     * @param name of its file
     */
    void addDecal(String name, Material material, Ray ray) {
        document.updateGeometry();
        CollisionResult hit = ray == null ? null : commands.surfaceOn(ray, List.of());
        if (hit == null) {
            messages.show(MessageKind.INFO, "Not added", "Decals need a surface. Aim at one.");
            return;
        }
        check(commands.addDecal(name.substring(name.lastIndexOf('/') + 1).replaceFirst("\\.[^.]*$", ""), material,
                hit.getContactPoint(), hit.getContactNormal()));
        if (!look.showsDecals()) {
            messages.show(MessageKind.WARNING, "Decals are off",
                    "The lighting settings of this scene don't show them. Switch \"Decals\" on in the panel Lighting.");
        }
    }

    void paint(Geometry target, String name) {
        stopPlaying();
        try {
            Material before = target.getMaterial();
            Material after = assetManager.loadMaterial(name);
            document.getHistory().run("material", () -> target.setMaterial(after), () -> target.setMaterial(before));
            document.getSelection().set(target);
        } catch (RuntimeException ex) {
            fail("The material can't be used", ex);
        }
    }

    /** Adds a model to the scene, as a link to its file or as a copy. */
    void insert(String name, Vector3f point) {
        stopPlaying();
        try {
            Spatial model;
            if (asLinks.isChecked()) {
                model = loadLink(name);
                if (model == null) {
                    return;
                }
            } else {
                model = files.openPart(name);
            }
            checkDrawing(model);
            check(commands.add(model, SceneCommands.standOn(model, point)));
        } catch (SceneFileException ex) {
            fail("The model can't be added", ex);
        }
    }

    /** Loads a model as a link to its file, or tells the user why that is not possible and returns null. */
    private Spatial loadLink(String name) throws SceneFileException {
        if (name.equals(document.getName())) {
            messages.show(MessageKind.WARNING, "Not added", "A scene can't be a part of itself.");
            return null;
        }
        ModelKey key = new ModelKey(name);
        AssetLinkNode link = new AssetLinkNode(name.substring(name.lastIndexOf('/') + 1)
                .replaceFirst("\\.[^.]*$", ""), key);
        Spatial linked = files.openLinked(key);
        if (document.getName() != null && SceneFiles.hasLink(linked, document.getName())) {
            messages.show(MessageKind.WARNING, "Not added", name + " has a link to this scene.");
            return null;
        }
        link.attachLinkedChild(linked, key);
        return link;
    }

    private Spatial loadPlant(String name) {
        stopPlaying();
        try {
            return loadLink(name);
        } catch (SceneFileException ex) {
            fail("The model can't be added", ex);
            return null;
        }
    }

    // ------------------------------------------------------------ selecting

    private void selected() {
        List<Spatial> items = document.getSelection().getItems();
        needSelection.forEach(action -> action.setEnabled(!items.isEmpty()));
        gizmo.setTargets(items);
        animation.show(document.getSelection().getLast());
        if (!items.isEmpty()) {
            tree.reveal(document.getSelection().getLast());
        }
        tree.setSelection(items);
        highlightMarkers();
    }

    private void highlightMarkers() {
        Set<Spatial> items = Collections.newSetFromMap(new IdentityHashMap<>());
        items.addAll(document.getSelection().getItems());
        shownMarkers.forEach((item, marker) -> {
            if (items.contains(item)) {
                marker.addClass("chosen");
            } else {
                marker.removeClass("chosen");
            }
        });
    }

    private void selectParent() {
        Spatial parent = SceneDocument.parentOf(document.getSelection().getLast(), document.getRoot());
        if (parent != null) {
            document.getSelection().set(parent);
        }
    }

    private void focus() {
        Spatial target = document.getSelection().getLast();
        view.focusOn(target == null || !isVisible(target) ? document.getRoot() : target);
    }

    private static boolean isVisible(Spatial item) {
        return item instanceof LightHandle || item.getWorldBound() != null;
    }

    private void sceneChanged() {
        tree.setRoots(List.of(document.getRoot()));
        if (shownRoot != document.getRoot()) {
            shownRoot = document.getRoot();
            tree.setExpanded(shownRoot, true);
        }
        tree.setSelection(document.getSelection().getItems());
        int[] numbers = document.count();
        counts.setText(String.format("%,d %s, %,d triangles", numbers[0], numbers[0] == 1 ? "object" : "objects",
                numbers[1]));
        showMarkers();
    }

    /** Lets the user see and click what has no shape. */
    private void showMarkers() {
        Set<Spatial> wanted = new LinkedHashSet<>(document.getHandles());
        if (showEmpty.isChecked()) {
            wanted.addAll(document.getEmptyNodes());
        }
        shownMarkers.entrySet().removeIf(shown -> {
            boolean old = !wanted.contains(shown.getKey());
            if (old) {
                shown.getValue().remove();
            }
            return old;
        });
        for (Spatial item : wanted) {
            WorldMarkers.Marker shown = shownMarkers.computeIfAbsent(item, i -> {
                Button button = new Button("");
                if (item instanceof LightHandle) {
                    button.add(new Icon("light")).addClass("light-marker");
                } else {
                    button.addClass(item instanceof Decal ? "decal-marker" : "empty-marker");
                    Tooltip.attach(button, () -> new Label(String.valueOf(item.getName())));
                }
                button.onClick(e -> document.getSelection().click(List.of(item), e.getModifiers()));
                WorldMarkers.Marker marker = markers.follow(item, 0, button);
                return item instanceof LightHandle ? marker : marker.setRange(0, EMPTY_RANGE);
            });
            if (!(item instanceof LightHandle)) {
                Button button = (Button) shown.getChild(0);
                boolean named = showNames.isChecked() && item.getName() != null;
                button.setText(named ? item.getName() : "");
                if (named) {
                    button.addClass("named");
                } else {
                    button.removeClass("named");
                }
            }
        }
        highlightMarkers();
    }

    // ---------------------------------------------------------------- files

    /** Shows the first scene. */
    void start(List<Path> first, String scene, List<Path> jars) {
        jars.forEach(this::addJar);
        newScene();
        assetManager.addClassLoader(gameClasses);
        if (first.isEmpty()) {
            chooseFolder(this::offerUnnamed);
            return;
        }
        folders.set(first);
        showFolders();
        if (SceneEditor.getMissingFolders().isEmpty()) {
            SceneEditor.rememberFolders(first);
        } else {
            messages.show(MessageKind.WARNING, "Folder not found",
                    String.join("\n", SceneEditor.getMissingFolders()));
        }
        if (scene != null) {
            open(scene);
        } else {
            offerUnnamed();
        }
    }

    void setFolders(List<Path> next) {
        folders.set(next);
        foldersChanged();
    }

    private void foldersChanged() {
        showFolders();
        SceneEditor.rememberFolders(folders.getAll());
    }

    private void showFolders() {
        browser.refresh();
        browser.setFolder(new Asset(""));
    }

    private void chooseFolder(Runnable next) {
        new FileDialog(FileDialog.Mode.FOLDER, folders.getFirst()).onChoose(chosen -> {
            setFolders(List.of(chosen.get(0)));
            next.run();
        }).openModal(screen);
    }

    private void addFolder() {
        new FileDialog(FileDialog.Mode.FOLDER, folders.getFirst()).onChoose(chosen -> {
            folders.add(chosen.get(0));
            foldersChanged();
        }).openModal(screen);
    }

    private void chooseJar() {
        new FileDialog(FileDialog.Mode.OPEN_SEVERAL, folders.getFirst()).filter("Java archives", "jar")
                .onChoose(chosen -> chosen.forEach(this::addJar)).openModal(screen);
    }

    /** Makes the classes of a game known, because scenes can hold its controls. */
    private void addJar(Path jar) {
        try {
            if (!Files.isRegularFile(jar)) {
                throw new IOException("There is no file " + jar);
            }
            gameClasses.addURL(jar.toUri().toURL());
            messages.show(MessageKind.SUCCESS, "Classes added", jar.getFileName().toString());
        } catch (IOException ex) {
            fail("The archive can't be used", ex);
        }
    }

    private boolean isModified() {
        return document.isModified() || materialFiles.isAnyChanged();
    }

    /** Asks before changes get lost. */
    private void unlessModified(Runnable command) {
        if (!isModified()) {
            command.run();
            return;
        }
        new MessageBox(MessageKind.QUESTION, "Save the changes?", "The scene has changes that are not saved.")
                .option("Save", () -> save(command)).option("Don't save", () -> {
                    deleteAutosave();
                    command.run();
                }).cancel("Cancel")
                .openModal(screen);
    }

    private void startScene() {
        newScene();
        offerUnnamed();
    }

    void newScene() {
        stopPlaying();
        Node scene = new Node("Scene");
        scene.setShadowMode(ShadowMode.CastAndReceive);
        materialFiles.clear();
        document.open(scene, null, List.of(), null);
        file = null;
        ownBackup = null;
        view.getCamera().setLocation(new Vector3f(6, 5, 9));
        view.lookAt(Vector3f.ZERO);
    }

    private void chooseScene() {
        if (folders.isEmpty()) {
            chooseFolder(this::chooseScene);
            return;
        }
        new FileDialog(FileDialog.Mode.OPEN, folderOfScene()).filter("Scenes and models", MODELS)
                .onChoose(chosen -> {
                    String name = nameOf(chosen.get(0));
                    if (name != null) {
                        open(name);
                    }
                }).openModal(screen);
    }

    private void openAsset(Asset asset) {
        if (asset.getKind() == Asset.Kind.MODEL) {
            unlessModified(() -> open(asset.getName()));
        }
    }

    private Path folderOfScene() {
        return file == null ? folders.getFirst() : file.getParent();
    }

    /** Returns the name for the asset manager, or tells the user that games could not load the file. */
    private String nameOf(Path chosen) {
        String name = folders.nameOf(chosen);
        if (name == null) {
            messages.show(MessageKind.WARNING, "Outside of the asset folders",
                    "Games can only load what is in " + folders.getFirst() + '.');
            return null;
        }
        Path other = folders.hiding(name, chosen);
        if (other != null) {
            messages.show(MessageKind.WARNING, "Hidden by another file",
                    "Games would load " + other + ", because its asset folder comes first.");
            return null;
        }
        return name;
    }

    void open(String name) {
        Path found = folders.fileOf(name);
        List<String> losses = List.of();
        try {
            FileTime time = AssetFolders.timeOf(found);
            Loaded loaded = files.open(name);
            losses = loaded.losses;
            show(loaded.scene, losses, name, found, time);
        } catch (SceneFileException ex) {
            fail("The scene can't be opened", ex);
        }
        offerAutosave(name, found, losses);
    }

    /**
     * Controls also run while something is drawn. If one fails then, the editor could not go on.
     *
     * @throws SceneFileException if one does
     */
    private void checkDrawing(Spatial scene) throws SceneFileException {
        Map<Spatial, Transform> before = new IdentityHashMap<>();
        scene.depthFirstTraversal(part -> before.put(part, part.getLocalTransform().clone()));
        try {
            scene.updateGeometricState();
            scene.depthFirstTraversal(part -> part.runControlRender(app.getRenderManager(), view.getViewPort()));
        } catch (RuntimeException | Error ex) {
            throw new SceneFileException("One of its controls fails while it is drawn: " + ex, List.of(), ex);
        }
        before.forEach((part, transform) -> {
            if (!part.getLocalTransform().equals(transform)) {
                part.setLocalTransform(transform);
            }
        });
    }

    private void show(Spatial scene, List<String> losses, String name, Path from, FileTime time)
            throws SceneFileException {
        checkDrawing(scene);
        stopPlaying();
        materialFiles.clear();
        document.open(scene, name, losses, time);
        file = from;
        ownBackup = null;
        autosaved = System.nanoTime();
        view.focusOn(document.getRoot());
        if (!losses.isEmpty()) {
            new MessageBox(MessageKind.WARNING, "Some of the scene can't be read", describe(losses)
                    + "\n\nTo keep it, the editor will not replace this file. You can save under another name.")
                    .option("OK", () -> { }).openModal(screen);
        }
    }

    // ---------------------------------------------------- automatic backups

    /** Offers the backup of a scene that never had a name, if nothing would be lost by opening it. */
    private void offerUnnamed() {
        if (!folders.isEmpty() && file == null && !document.isModified()) {
            offerAutosave(null, null, List.of());
        }
    }

    /**
     * Asks whether to go on with what was not saved, for example after a power failure.
     *
     * @param losses what the scene itself has lost, which its backup does not have either
     */
    private void offerAutosave(String name, Path of, List<String> losses) {
        Path backup = backupOf(of);
        FileTime time = AssetFolders.timeOf(backup);
        if (time == null) {
            return;
        }
        FileTime scene = AssetFolders.timeOf(of);
        boolean old = scene != null && scene.compareTo(time) > 0;
        new MessageBox(MessageKind.QUESTION, "Open the automatic backup?",
                "The editor was closed before the last changes of " + (name == null ? "a new scene" : name)
                + " were saved." + (old ? " The file has been changed since then." : ""))
                .option("Open backup", () -> {
                    try {
                        Loaded loaded = files.openAutosave(name == null ? "New scene" : name, backup);
                        List<String> all = new ArrayList<>(losses);
                        all.addAll(loaded.losses);
                        show(loaded.scene, all, name, of, scene);
                        document.setUnsaved();
                        ownBackup = backup;
                    } catch (SceneFileException ex) {
                        fail("The backup can't be opened", ex);
                    }
                })
                .option("Delete backup", () -> delete(backup)).cancel("Later").openModal(screen);
    }

    private Path backupOf(Path of) {
        return of == null ? folders.getFirst().resolve(".unnamed.autosave") : SceneFiles.autosaveOf(of);
    }

    /** Keeps the changes every few minutes, but not while the user is moving something. */
    /** Makes the backup in the next frame, for tests. */
    void autosaveSoon() {
        autosaved = System.nanoTime() - 2 * AUTOSAVE_NANOS;
    }

    private void autosave() {
        if (!document.isModified()) {
            // Everything was undone or saved.
            deleteAutosave();
        } else if (!folders.isEmpty() && !gizmo.isActive() && !brush.isActive() && System.nanoTime() - autosaved > AUTOSAVE_NANOS) {
            autosaveNow();
        }
    }

    /** This must not fail, whatever happens, because the editor also calls it when it has to stop. */
    void autosaveNow() {
        autosaved = System.nanoTime();
        try {
            prepareToWrite();
            Path backup = backupOf(file);
            if (!backup.equals(ownBackup) && Files.exists(backup)) {
                keepOlder(backup);
            }
            SceneFiles.autosave(document.getRoot(), backup);
            ownBackup = backup;
        } catch (IOException | RuntimeException | Error ex) {
            LOGGER.log(Level.WARNING, "The automatic backup failed", ex);
        }
    }

    /** The user has not decided about this backup yet, so it becomes a scene of its own. */
    private void keepOlder(Path backup) throws IOException {
        String name = file == null ? "New scene" : file.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        Path to = null;
        for (int number = 1; to == null || Files.exists(to); number++) {
            to = backup.resolveSibling(name + " backup " + number + SceneFiles.ENDING);
        }
        Files.move(backup, to);
        browser.refresh();
        messages.show(MessageKind.INFO, "The older backup is kept", to.getFileName().toString());
    }

    /** Only deletes what belongs to this scene, and not a backup that the user has not decided about. */
    private void deleteAutosave() {
        if (ownBackup != null) {
            delete(ownBackup);
            ownBackup = null;
        }
    }

    private static void delete(Path backup) {
        try {
            Files.deleteIfExists(backup);
        } catch (IOException ex) {
            LOGGER.log(Level.WARNING, "Cannot delete " + backup, ex);
        }
    }

    // -------------------------------------------------------------- saving

    private static String describe(List<String> losses) {
        int most = Math.min(4, losses.size());
        return String.join("\n", losses.subList(0, most))
                + (losses.size() > most ? "\nand " + (losses.size() - most) + " more" : "");
    }

    /**
     * Saves the scene in its file.
     *
     * @param next what to do after it was saved
     */
    void save(Runnable next) {
        brush.finish();
        String name = document.getName();
        if (name == null || !SceneFiles.isScene(name) || !document.getLosses().isEmpty()) {
            saveAs(next);
        } else if (!Objects.equals(AssetFolders.timeOf(file), document.getFileTime())) {
            new MessageBox(MessageKind.WARNING, "Replace the file?",
                    "Another program has changed " + name + " since it was opened.")
                    .option("Replace", () -> write(name, file, next)).dangerous().cancel("Cancel").openModal(screen);
        } else {
            write(name, file, next);
        }
    }

    private void saveAs(Runnable next) {
        if (folders.isEmpty()) {
            chooseFolder(() -> saveAs(next));
            return;
        }
        String name = document.getName();
        String suggestion = name == null ? "Scene.j3o"
                : name.substring(name.lastIndexOf('/') + 1).replaceFirst("\\.[^.]*$", "") + SceneFiles.ENDING;
        new FileDialog(FileDialog.Mode.SAVE, folderOfScene()).filter("Scenes", "j3o").setFileName(suggestion)
                .onChoose(chosen -> {
                    String given = chosen.get(0).getFileName().toString();
                    Path target = chosen.get(0).resolveSibling(
                            SceneFiles.isScene(given) ? given : given + SceneFiles.ENDING);
                    String wanted = nameOf(target);
                    if (wanted == null) {
                        return;
                    }
                    if (!document.getLosses().isEmpty() && AssetFolders.isSame(target, file)) {
                        messages.show(MessageKind.WARNING, "Not saved",
                                "Parts of this file could not be read and would be lost. Choose another name.");
                        return;
                    }
                    write(wanted, target, next);
                }).openModal(screen);
    }

    void write(String name, Path target, Runnable next) {
        brush.finish();
        if (SceneFiles.hasLink(document.getRoot(), name)) {
            // Loading it would never end.
            messages.show(MessageKind.WARNING, "Not saved",
                    "The scene has a link to " + name + ". Choose another name.");
            return;
        }
        try {
            prepareToWrite();
            // First, because the scene is compared with what it is after loading. One that fails must not keep the
            // user from saving the scene.
            Map<String, Exception> failures = materialFiles.save();
            files.save(document.getRoot(), target, document.getAccepted());
            deleteAutosave();
            document.saved(name, AssetFolders.timeOf(target));
            file = target;
            refreshAssets();
            messages.show(MessageKind.SUCCESS, "Saved", name);
            if (failures.isEmpty()) {
                next.run();
            } else {
                offerDiscard(failures, next);
            }
        } catch (IllegalArgumentException ex) {
            fail("The scene was not saved", ex);
        } catch (SceneFileException ex) {
            if (ex.missingFiles.isEmpty()) {
                fail("The scene was not saved", ex);
                return;
            }
            new MessageBox(MessageKind.WARNING, "Save although files are missing?", describe(ex.missingFiles)
                    + "\n\nThe scene keeps their names, and is complete again when they are back.")
                    .option("Save", () -> {
                        document.getAccepted().addAll(ex.missingFiles);
                        write(name, target, next);
                    }).cancel("Cancel").openModal(screen);
        }
    }

    private void fail(String what, Throwable ex) {
        LOGGER.log(Level.WARNING, what, ex);
        new MessageBox(MessageKind.ERROR, what, String.valueOf(ex.getMessage())).option("OK", () -> { })
                .openModal(screen);
    }

    /** Keeps the changes when the editor has to stop. They are offered when the scene is opened again. */
    void rescue() {
        brush.finish();
        if (!folders.isEmpty() && document.isModified()) {
            autosaveNow();
        }
    }

    void quit() {
        unlessModified(app::stop);
    }

    // -------------------------------------------------------------- playing

    private void togglePlaying() {
        if (player.isRunning()) {
            stopPlaying();
            return;
        }
        try {
            finishTyping();
            player.playScene();
            // Before any control runs.
            materialFiles.update(document.getStage(), true);
        } catch (IOException | RuntimeException | LinkageError ex) {
            stopPlaying();
            fail("The scene can't be played", ex);
        }
    }

    /** What is being typed now belongs to the scene too. */
    private void finishTyping() {
        input.setFocus(null, false);
        brush.finish();
        prepareToWrite();
    }

    /** Takes everything out of the scene that belongs to the editor, and puts everything in that belongs to it. */
    private void prepareToWrite() {
        document.syncLights();
        look.release();
    }

    void stopPlaying() {
        player.stop();
        showPlaying();
    }

    /** While a copy moves, nothing that would change the scene can be clicked. */
    private void showPlaying() {
        boolean playing = player.isRunning();
        if (playing == playNote.isShown()) {
            return;
        }
        playNote.setShown(playing);
        needPlaying.forEach(action -> action.setEnabled(playing));
        for (UiElement tool : List.of(markers, modes)) {
            tool.setShown(!playing);
        }
        if (playing) {
            // It listens to the view, and would select parts of the copy.
            selector.removeFromParent();
        } else {
            view.attachChildAt(selector, view.getChildIndex(markers));
        }
        tree.setEnabled(!playing);
        properties.getPanel().setEnabled(!playing);
        lighting.getPanel().setEnabled(!playing);
        sky.getPanel().setEnabled(!playing);
        terrain.setEnabled(!playing);
        plants.getPanel().setEnabled(!playing);
    }

    private void play(float tpf) {
        try {
            player.update(tpf, app.getRenderManager(), view.getViewPort());
        } catch (RuntimeException | Error ex) {
            stopPlaying();
            fail("Playing has stopped, because a part of the scene has failed", ex);
        }
        showPlaying();
        animation.refresh();
    }

    // --------------------------------------------------------------- frames

    void update(float tpf) {
        play(tpf);
        document.update();
        look.update();
        // A light has no size to scale.
        boolean onlyLights = document.getSelection().getItems().stream().allMatch(item -> item instanceof LightHandle);
        Mode mode = modes.getValue() == Mode.SCALE && onlyLights ? Mode.MOVE : modes.getValue();
        if (gizmo.getMode() != mode && !gizmo.isActive()) {
            gizmo.setMode(mode);
        }
        updateBrush(tpf);
        properties.update();
        sky.update();
        lighting.update();
        materialFiles.update(document.getStage(), player.isRunning());
        // Writing a terrain changes it for a moment, so its boxes have to be made again before it is drawn.
        autosave();
        RuntimeException bare = document.updatePlants(view.getCamera(), tpf,
                player.isRunning() && !player.isPlayingClip());
        if (bare != null) {
            fail("Some plants can't be drawn, so they are not shown", bare);
        }
        document.updateGeometry();
        if (studioNote.isShown() != look.isStudioShown()) {
            studioNote.setShown(look.isStudioShown());
        }
        String name = document.getName() == null ? "New scene" : document.getName();
        String now = name + (isModified() ? " *" : "") + " - Scene editor";
        if (!now.equals(title)) {
            title = now;
            app.getContext().setTitle(now);
        }
    }

    /** While there is a brush, a click changes the ground and selects nothing. */
    private void updateBrush(float tpf) {
        terrain.update();
        plants.update();
        boolean painting = brush.getTool() != TerrainShaper.Tool.OFF && !player.isRunning();
        brush.setShown(painting);
        // Plants stand where the terrain is.
        boolean movable = document.getSelection().getItems().stream().anyMatch(item -> !(item instanceof Vegetation));
        gizmo.setShown(!painting && !player.isRunning() && movable);
        brushNote.setShown(painting);
        if (painting) {
            brushNote.setText("Brush: " + brush.getTool() + ". Esc puts it away.");
        }
        brush.update(tpf);
    }

    SceneDocument getDocument() {
        return document;
    }

    SceneView getView() {
        return view;
    }

    UiRoot getScreen() {
        return screen;
    }
}
